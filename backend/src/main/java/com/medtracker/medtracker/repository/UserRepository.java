package com.medtracker.medtracker.repository;

import com.medtracker.medtracker.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    // Buscar usuario por email (para login)
    Optional<User> findByEmail(String email);

    // Verificar si el email ya está registrado
    boolean existsByEmail(String email);

    // Buscar usuarios por rol
    List<User> findByRole(User.Role role);

    // Usuarios vigentes (sin borrado lógico), con o sin filtro de rol
    List<User> findByDeletedAtIsNull();

    List<User> findByRoleAndDeletedAtIsNull(User.Role role);

    List<User> findByIdInAndDeletedAtIsNull(Collection<UUID> ids);

    // Usuario vigente con ese email (ya normalizado) y rol; para buscar un tutor
    Optional<User> findByEmailAndRoleAndDeletedAtIsNull(String email, User.Role role);

    // Verificar si el usuario existe y no está dado de baja (filtro JWT)
    boolean existsByIdAndDeletedAtIsNull(UUID id);

    // Candado de escritura sobre la fila del usuario, hasta el fin de la transacción del que
    // llama (exige una abierta). El alta de citas lo toma sobre el médico para que dos altas
    // simultáneas no pasen a la vez el chequeo de superposición.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> lockById(@Param("id") UUID id);

    // Pone el fcmToken en null solo si el usuario todavía tiene ese token (ya
    // recortado): si la app registró uno nuevo mientras tanto, no se pisa. Un
    // UPDATE masivo no dispara @UpdateTimestamp, por eso se setea updatedAt.
    // Devuelve las filas afectadas.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.fcmToken = null, u.updatedAt = :now where u.id = :id and trim(u.fcmToken) = :token")
    int clearFcmTokenIfEquals(@Param("id") UUID id, @Param("token") String token, @Param("now") LocalDateTime now);

    // El dispositivo es de quien registró el token último: los demás usuarios
    // que lo tengan (comparado ya recortado) lo pierden, así los avisos de uno
    // no llegan al teléfono de otro. Un UPDATE masivo no dispara
    // @UpdateTimestamp, por eso se setea updatedAt. Devuelve las filas afectadas.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.fcmToken = null, u.updatedAt = :now where u.id <> :exceptId and trim(u.fcmToken) = :token")
    int clearFcmTokenFromOthers(@Param("exceptId") UUID exceptId, @Param("token") String token,
                                @Param("now") LocalDateTime now);

    // Logout: el dispositivo deja de recibir avisos de este usuario. Un UPDATE
    // masivo no dispara @UpdateTimestamp, por eso se setea updatedAt. Devuelve
    // las filas afectadas.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.fcmToken = null, u.updatedAt = :now where u.id = :id")
    int clearFcmToken(@Param("id") UUID id, @Param("now") LocalDateTime now);

    // Baja lógica, solo si todavía está vigente; también quita el token push.
    // Devuelve las filas afectadas (0 = ya estaba dado de baja).
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.deletedAt = :now, u.fcmToken = null, u.updatedAt = :now "
            + "where u.id = :id and u.deletedAt is null")
    int deactivateIfActive(@Param("id") UUID id, @Param("now") LocalDateTime now);

    // Guarda el token push solo si el usuario sigue vigente, para que una baja
    // concurrente no quede pisada. Devuelve las filas afectadas.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.fcmToken = :token, u.updatedAt = :now where u.id = :id and u.deletedAt is null")
    int updateFcmTokenIfActive(@Param("id") UUID id, @Param("token") String token, @Param("now") LocalDateTime now);

    // Guarda el pedido de alta como médico solo si el usuario sigue vigente y es
    // paciente; "now" queda como fecha del pedido y como updatedAt (un UPDATE
    // masivo no dispara @UpdateTimestamp). Borra el motivo de un rechazo
    // anterior: la base solo lo admite con el pedido REJECTED. User.role es un
    // enum nativo (user_role): por eso va como parámetro y no como literal, igual que en
    // DoseRepository. Devuelve las filas afectadas.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update User u set u.doctorSpecialty = :specialty, u.doctorLicenseType = :licenseType,
                u.doctorLicenseNumber = :licenseNumber, u.doctorLicenseProvince = :licenseProvince,
                u.doctorRequestStatus = :status, u.doctorRequestedAt = :now, u.updatedAt = :now,
                u.doctorRequestRejectionReason = null
            where u.id = :id and u.deletedAt is null and u.role = :patient
            """)
    int updateDoctorRequestIfPatient(@Param("id") UUID id,
                                     @Param("specialty") String specialty,
                                     @Param("licenseType") User.LicenseType licenseType,
                                     @Param("licenseNumber") String licenseNumber,
                                     @Param("licenseProvince") String licenseProvince,
                                     @Param("status") User.DoctorRequestStatus status,
                                     @Param("now") LocalDateTime now,
                                     @Param("patient") User.Role patient);

    // Usuarios con una decisión sobre su pedido de médico todavía sin avisar:
    // vigentes, con fcmToken, aprobados con rol médico o rechazados con rol
    // paciente, y con el par (estado, fecha del pedido) distinto del ya avisado
    // ("is distinct from" compara también los null). Los pedidos más viejos
    // primero. Son dos consultas porque no se pasa una colección vacía como
    // parámetro: esta es para todos.
    @Query("""
            select u from User u
            where u.deletedAt is null
              and u.fcmToken is not null and length(trim(u.fcmToken)) > 0
              and ((u.doctorRequestStatus = :approved and u.role = :doctor)
                or (u.doctorRequestStatus = :rejected and u.role = :patient))
              and (u.doctorRequestNotifiedStatus is distinct from u.doctorRequestStatus
                or u.doctorRequestNotifiedFor is distinct from u.doctorRequestedAt)
            order by u.doctorRequestedAt asc, u.id asc
            """)
    List<User> findDoctorRequestPushCandidates(@Param("approved") User.DoctorRequestStatus approved,
                                               @Param("rejected") User.DoctorRequestStatus rejected,
                                               @Param("doctor") User.Role doctor,
                                               @Param("patient") User.Role patient,
                                               Pageable pageable);

    // Igual que findDoctorRequestPushCandidates, limitada a los usuarios
    // indicados (no vacíos)
    @Query("""
            select u from User u
            where u.deletedAt is null
              and u.fcmToken is not null and length(trim(u.fcmToken)) > 0
              and ((u.doctorRequestStatus = :approved and u.role = :doctor)
                or (u.doctorRequestStatus = :rejected and u.role = :patient))
              and (u.doctorRequestNotifiedStatus is distinct from u.doctorRequestStatus
                or u.doctorRequestNotifiedFor is distinct from u.doctorRequestedAt)
              and u.id in :userIds
            order by u.doctorRequestedAt asc, u.id asc
            """)
    List<User> findDoctorRequestPushCandidatesForUsers(@Param("approved") User.DoctorRequestStatus approved,
                                                       @Param("rejected") User.DoctorRequestStatus rejected,
                                                       @Param("doctor") User.Role doctor,
                                                       @Param("patient") User.Role patient,
                                                       @Param("userIds") Collection<UUID> userIds,
                                                       Pageable pageable);

    // Reserva el aviso: marca el par como avisado solo si el usuario sigue
    // vigente, con ese rol, estado y fecha de pedido, y las marcas son todavía
    // las leídas. No toca updatedAt: las marcas son internas del aviso.
    // Devuelve las filas afectadas (0 = algo cambió, no se envía).
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update User u set u.doctorRequestNotifiedStatus = :status, u.doctorRequestNotifiedFor = :requestedAt
            where u.id = :id and u.deletedAt is null and u.role = :role
              and u.doctorRequestStatus = :status and u.doctorRequestedAt = :requestedAt
              and u.doctorRequestNotifiedStatus is not distinct from :previousStatus
              and u.doctorRequestNotifiedFor is not distinct from :previousFor
            """)
    int claimDoctorRequestPush(@Param("id") UUID id,
                               @Param("role") User.Role role,
                               @Param("status") User.DoctorRequestStatus status,
                               @Param("requestedAt") LocalDateTime requestedAt,
                               @Param("previousStatus") User.DoctorRequestStatus previousStatus,
                               @Param("previousFor") LocalDateTime previousFor);

    // Libera una reserva sin entrega: vuelve a las marcas anteriores solo si
    // siguen siendo las que puso la reserva. Devuelve las filas afectadas.
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update User u set u.doctorRequestNotifiedStatus = :previousStatus,
                u.doctorRequestNotifiedFor = :previousFor
            where u.id = :id and u.doctorRequestNotifiedStatus = :status
              and u.doctorRequestNotifiedFor = :requestedAt
            """)
    int restoreDoctorRequestPush(@Param("id") UUID id,
                                 @Param("status") User.DoctorRequestStatus status,
                                 @Param("requestedAt") LocalDateTime requestedAt,
                                 @Param("previousStatus") User.DoctorRequestStatus previousStatus,
                                 @Param("previousFor") LocalDateTime previousFor);
}
