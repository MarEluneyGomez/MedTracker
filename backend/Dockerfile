# --- Etapa de build: compila el jar con el JDK 21 ---
FROM eclipse-temurin:21-jdk AS build
WORKDIR /build

# Primero solo el wrapper y el pom, para cachear las dependencias en su propia capa
COPY mvnw pom.xml ./
COPY .mvn .mvn

# mvnw puede venir con finales de linea de Windows: normalizar y dar permiso
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw
RUN ./mvnw -B dependency:go-offline

# Despues el codigo fuente, y se genera el jar ejecutable
COPY src src
RUN ./mvnw -B -DskipTests package

# --- Etapa final: solo el JRE y el jar ---
FROM eclipse-temurin:21-jre
WORKDIR /app

# Usuario sin privilegios para correr la aplicacion
RUN useradd --system --uid 10001 --no-create-home app

# El patron *.jar no incluye el .jar.original
COPY --from=build /build/target/*.jar app.jar
USER 10001

# Puerto por defecto; Spring lo lee como server.port
ENV SERVER_PORT=10000
EXPOSE 10000

# Debe coincidir con MEDTRACKER_TIMEZONE; evita guardar fechas en UTC mezcladas con las existentes
ENV TZ=America/Argentina/Buenos_Aires

# Limita el heap para el plan de 512 MB y termina el proceso si se queda sin memoria, para que se reinicie.
# No redefinir JAVA_TOOL_OPTIONS en Render: reemplaza este valor completo
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"

# Las credenciales llegan por variables de entorno en Render, nunca en la imagen
ENTRYPOINT ["java","-jar","/app/app.jar"]
