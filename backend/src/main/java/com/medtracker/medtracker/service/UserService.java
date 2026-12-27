package com.medtracker.medtracker.service;

import com.medtracker.medtracker.dto.DoctorApplicationRequestDTO;
import com.medtracker.medtracker.model.User;
import com.medtracker.medtracker.repository.UserRepository;
import com.medtracker.medtracker.security.AuthenticatedUser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptService loginAttemptService;
    private final AccessPolicy accessPolicy;
    private final Clock clock;

    // Roles que se pueden elegir al registrarse. DOCTOR no: lo da de alta
    // un operador (ver "Alta de médicos" en docs/flujos-especiales.md), si no cualquiera
    // podría auto-asignarse médico y la RN-09 no tendría sentido.
    private static final Set<User.Role> SELF_REGISTRATION_ROLES = Set.of(User.Role.PATIENT, User.Role.CAREGIVER);

    private static final int MAX_SPECIALTY_LENGTH = 100;

    // Número de matrícula tal como llega (recortado, antes de pasar a mayúsculas):
    // hasta 20 caracteres, letras A-Z y dígitos con guiones sueltos entre ellos,
    // y al menos un dígito del 1 al 9 (si no, la forma canónica que compara el
    // índice quedaría vacía). El formato real está sin verificar: si resulta
    // otro, se cambia acá.
    private static final Pattern LICENSE_NUMBER =
            Pattern.compile("(?=.{1,20}$)(?=.*[1-9])[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*");

    // Hash BCrypt de relleno, calculado la primera vez que se necesita
    private volatile String dummyHash;

    // Registrar un nuevo usuario (CU-01). Llega la contraseña en texto plano
    // en "passwordHash" y se guarda hasheada (RNF-04); el email debe ser único.
    public User register(User user) {
        // Sin rol, el menos privilegiado
        if (user.getRole() == null) {
            user.setRole(User.Role.PATIENT);
        }
        if (!SELF_REGISTRATION_ROLES.contains(user.getRole())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "El rol " + user.getRole() + " no se puede asignar en el auto-registro");
        }
        if (user.getPasswordHash() == null || user.getPasswordHash().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La contraseña es obligatoria");
        }
        user.setEmail(normalizeEmail(user.getEmail()));
        if (userRepository.existsByEmail(user.getEmail())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "El email ya está registrado");
        }
        // El controller ya arma la entidad desde un DTO sin id; igual se limpia
        // por si otro llamador pasara uno existente: save() haría merge y
        // pisaría la cuenta de otro usuario
        user.setId(null);
        user.setDeletedAt(null);
        user.setPasswordHash(passwordEncoder.encode(user.getPasswordHash()));
        // El token se guarda recortado; vacío o solo espacios es "sin token"
        String fcmToken = user.getFcmToken() == null ? "" : user.getFcmToken().trim();
        user.setFcmToken(fcmToken.isEmpty() ? null : fcmToken);
        User saved = userRepository.save(user);
        // Mejor esfuerzo posterior al guardado (register no es transaccional, para
        // no cambiar el manejo del email duplicado): los otros usuarios con ese
        // mismo token lo pierden. Si la limpieza falla el usuario ya está guardado:
        // se registra solo el nombre de la clase de la excepción (sin mensaje, id
        // ni token) y el registro responde igual, para que el cliente no vea un
        // 500 y al reintentar un 409 por email duplicado.
        if (saved.getFcmToken() != null) {
            try {
                userRepository.clearFcmTokenFromOthers(saved.getId(), saved.getFcmToken(), LocalDateTime.now(clock));
            } catch (RuntimeException e) {
                log.warn("No se pudo quitar el token push a otros usuarios al registrar ({})",
                        e.getClass().getSimpleName());
            }
        }
        return saved;
    }

    // Buscar usuario por ID
    public Optional<User> findById(UUID id) {
        return userRepository.findById(id);
    }

    // Obtener el usuario referenciado y verificar que tenga el rol esperado
    // (ej. que el "doctor" de una cita sea realmente un DOCTOR). Un usuario
    // inexistente, eliminado o con otro rol responde igual (400): si no, el
    // mensaje permitiría averiguar qué ids existen y qué rol tienen.
    public User getWithRole(User reference, User.Role role) {
        if (reference == null || reference.getId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Falta el usuario con rol " + role);
        }
        return userRepository.findById(reference.getId())
                .filter(found -> found.getDeletedAt() == null)
                .filter(found -> found.getRole() == role)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "El usuario indicado no existe o no tiene el rol requerido (" + role + ")"));
    }

    // Usuario que el solicitante puede ver: él mismo, un usuario vinculado
    // (cuidador-paciente) o la contraparte de una cita compartida según la regla
    // asimétrica de AccessPolicy.shareAppointment (según la fila de la cita, el médico ve al
    // paciente solo con una cita CONFIRMED; el paciente ve al médico con una PENDING o
    // CONFIRMED). Cualquier
    // otro caso es un 404, igual que un usuario inexistente.
    public User findVisible(AuthenticatedUser principal, UUID id) {
        ResponseStatusException notFound = new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Usuario no encontrado: " + id);
        if (!principal.id().equals(id)
                && !accessPolicy.areLinked(principal.id(), id)
                && !accessPolicy.shareAppointment(principal.id(), id)) {
            throw notFound;
        }
        return userRepository.findById(id)
                .filter(user -> user.getDeletedAt() == null)
                .orElseThrow(() -> notFound);
    }

    // Reemplaza el fcmToken del usuario autenticado (el token de FCM rota). El
    // id sale del JWT, nunca del cliente. Se guarda sin espacios en los
    // extremos y solo cambia ese campo. Si el token normalizado queda vacío
    // (por ejemplo solo caracteres de control, que pasan @NotBlank pero trim()
    // recorta) responde 400 como el resto de las validaciones. Si es igual al
    // que ya tiene no se guarda, para no tocar updated_at. El valor del token
    // no se loguea ni va en ningún mensaje. Después de guardarlo (o de comprobar
    // que ya era el suyo) se lo quita a los demás usuarios: el dispositivo es de
    // quien lo registró último. Se guarda con un UPDATE condicional (no con save de
    // la entidad leída), así una baja concurrente no queda pisada: 0 filas es 404.
    // Los UPDATE masivos vacían el contexto de persistencia: después no se usa la
    // entidad cargada.
    @Transactional
    public void updateFcmToken(AuthenticatedUser principal, String fcmToken) {
        String normalized = fcmToken == null ? "" : fcmToken.trim();
        if (normalized.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campos inválidos: fcmToken");
        }
        Supplier<ResponseStatusException> notFound = () -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Usuario no encontrado: " + principal.id());
        User user = userRepository.findById(principal.id())
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(notFound);
        UUID userId = user.getId();
        LocalDateTime now = LocalDateTime.now(clock);
        if (!normalized.equals(user.getFcmToken())
                && userRepository.updateFcmTokenIfActive(userId, normalized, now) == 0) {
            throw notFound.get();
        }
        userRepository.clearFcmTokenFromOthers(userId, normalized, now);
    }

    // Pedido de un paciente para ser médico. El id sale del JWT; la vigencia y el
    // rol se leen de la base. Reenviarlo pisa los datos y lo vuelve a PENDING; el
    // rol lo cambia un operador al aprobarlo. Un body inválido no cuenta en el
    // limitador; cada envío aceptado, sí. Se guarda con un UPDATE condicional: una
    // baja o un cambio de rol concurrente no quedan pisados. No se loguea nada de
    // lo enviado. Sin @Transactional: el UPDATE confirma antes de contar el envío.
    public void requestDoctor(AuthenticatedUser principal, DoctorApplicationRequestDTO request) {
        UUID userId = principal.id();
        requireActivePatient(userId);
        String limiterKey = "doctor-request-user:" + userId;
        loginAttemptService.ensureNotLocked(limiterKey);

        String specialty = normalizeSpecialty(request.getSpecialty());
        User.LicenseType licenseType = request.getLicenseType();
        if (licenseType == null) {
            throw invalidField("licenseType");
        }
        String licenseNumber = normalizeLicenseNumber(request.getLicenseNumber());
        String licenseProvince = normalizeLicenseProvince(licenseType, request.getLicenseProvince());

        int updated = userRepository.updateDoctorRequestIfPatient(userId, specialty, licenseType, licenseNumber,
                licenseProvince, User.DoctorRequestStatus.PENDING, LocalDateTime.now(clock), User.Role.PATIENT);
        if (updated == 0) {
            // Responde 401 o 403 según lo que haya cambiado en el medio
            requireActivePatient(userId);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "No se pudo guardar el pedido. Probá de nuevo");
        }
        loginAttemptService.recordFailure(limiterKey);
    }

    private void requireActivePatient(UUID userId) {
        User user = userRepository.findById(userId)
                .filter(found -> found.getDeletedAt() == null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                        RefreshTokenService.INVALID_SESSION));
        if (user.getRole() != User.Role.PATIENT) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Solo un paciente puede pedir ser médico");
        }
    }

    private static String normalizeSpecialty(String specialty) {
        String normalized = specialty == null ? "" : specialty.trim();
        if (normalized.isEmpty() || normalized.length() > MAX_SPECIALTY_LENGTH
                || normalized.codePoints().anyMatch(UserService::isForbiddenInSpecialty)
                || normalized.codePoints().noneMatch(Character::isLetter)) {
            throw invalidField("specialty");
        }
        return normalized;
    }

    // Controles, caracteres de formato (ancho cero, bidi), separadores de línea y
    // párrafo, y cualquier espacio que no sea el común
    private static boolean isForbiddenInSpecialty(int codePoint) {
        int type = Character.getType(codePoint);
        return Character.isISOControl(codePoint)
                || type == Character.FORMAT
                || type == Character.LINE_SEPARATOR
                || type == Character.PARAGRAPH_SEPARATOR
                || (type == Character.SPACE_SEPARATOR && codePoint != ' ');
    }

    // Se valida antes de pasar a mayúsculas: si no, letras como "ß" o "ı" se
    // convertirían en letras A-Z y se aceptarían
    private static String normalizeLicenseNumber(String licenseNumber) {
        String trimmed = licenseNumber == null ? "" : licenseNumber.trim();
        if (!LICENSE_NUMBER.matcher(trimmed).matches()) {
            throw invalidField("licenseNumber");
        }
        return trimmed.toUpperCase(Locale.ROOT);
    }

    // Nacional: sin provincia (se guarda null). Provincial: obligatoria y de la lista.
    private static String normalizeLicenseProvince(User.LicenseType licenseType, String province) {
        String normalized = province == null ? "" : province.trim();
        if (licenseType == User.LicenseType.NATIONAL) {
            if (!normalized.isEmpty()) {
                throw invalidField("licenseProvince");
            }
            return null;
        }
        return ArgentineProvinces.canonicalName(normalized)
                .orElseThrow(() -> invalidField("licenseProvince"));
    }

    private static ResponseStatusException invalidField(String field) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Campos inválidos: " + field);
    }

    // Médicos vigentes, para elegir con quién agendar una cita (CU-09)
    public List<User> findDoctors() {
        return userRepository.findByRoleAndDeletedAtIsNull(User.Role.DOCTOR);
    }

    // El propio usuario y sus vinculados, opcionalmente filtrados por rol
    public List<User> findRelated(AuthenticatedUser principal, User.Role role) {
        return userRepository.findByIdInAndDeletedAtIsNull(accessPolicy.relatedUserIds(principal)).stream()
                .filter(user -> role == null || user.getRole() == role)
                .toList();
    }

    // Iniciar sesión (CU-02). Devuelve el usuario autenticado; el
    // controller emite el JWT con su id y rol.
    // Todo fallo de credenciales responde igual (401) para no revelar si el
    // email existe, y se limita por email y por IP para frenar fuerza bruta.
    public User login(String email, String password, String clientIp) {
        String normalizedEmail = normalizeEmail(email);
        String emailKey = "email:" + (normalizedEmail == null ? "" : normalizedEmail);
        String ipKey = "ip:" + clientIp;
        loginAttemptService.ensureNotLocked(emailKey);
        loginAttemptService.ensureNotLocked(ipKey);

        Optional<User> userOpt = userRepository.findByEmail(normalizedEmail)
                .filter(user -> user.getDeletedAt() == null);
        // Si el usuario no existe se compara igual contra un hash ficticio, así
        // el tiempo de respuesta no delata qué emails están registrados
        boolean valid = passwordEncoder.matches(password,
                userOpt.map(User::getPasswordHash).orElseGet(this::dummyHash));
        if (userOpt.isEmpty() || !valid) {
            loginAttemptService.recordFailure(emailKey);
            loginAttemptService.recordFailure(ipKey);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credenciales incorrectas");
        }
        // Solo se limpia el contador del email: si un éxito también limpiara el
        // de la IP, quien tenga una cuenta propia podría intercalar logins
        // válidos y nunca llegar al bloqueo. El de la IP decae solo con el tiempo.
        loginAttemptService.recordSuccess(emailKey);
        return userOpt.get();
    }

    private String dummyHash() {
        String hash = dummyHash;
        if (hash == null) {
            hash = passwordEncoder.encode("dummy-password-for-timing");
            dummyHash = hash;
        }
        return hash;
    }

    // Buscar usuario por email (para login)
    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmail(normalizeEmail(email));
    }

    // "Juan@Mail.com " y "juan@mail.com" son la misma cuenta
    static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }
}
