# serviceComplianceAPI

API REST para gestionar el cumplimiento de obligaciones operativas, sus ejecuciones y sus evidencias.

## Contrato de detalle para Android

La primera ampliación de Field Operations agrega pasos, requisitos fotográficos y ventana de
ejecución a la creación directa de obligaciones, junto con `GET /api/v1/obligations/{id}`.
Consulte [el contrato, permisos, compatibilidad y límites del incremento](docs/field-operations/obligation-detail.md).
El [contrato del flujo del operario](docs/field-operations/operator-flow.md) agrega inicio,
avance, fotografías privadas, impedimentos, envío y vencimiento. La conexión a la instancia
compartida y la configuración del almacenamiento real se verifican por separado.
El flujo de Compliance Management continúa con la
[revisión consistente](docs/compliance/review.md) y el
[registro versionado de resultados](docs/compliance/decision.md). El feedback posterior queda en
[observaciones del cliente](docs/compliance/client-observations.md) sin reescribir decisiones previas.
El [timeline del caso](docs/compliance/timeline.md) reúne esas fuentes con paginación estable.
El [reporte de cumplimiento](docs/reporting/compliance-report.md) consolida resultados,
excepciones y acciones correctivas por sede, servicio y periodo.

`GET /api/v1/obligations/{id}` también incluye `evidenceRequirements` antes de iniciar: ID real del requisito, tipo PHOTO/QR_CODE/LOCATION/SIGNATURE, obligatoriedad, cantidades mínima/máxima, orden y restricciones. La lista describe requisitos configurados; no inventa capturas ni modifica la asignación, permisos o vencimiento. Permite descargar el detalle necesario para capturar evidencias offline, conservando `photoRequirements` para el formato anterior. No requiere migración de base de datos.

## Sincronización offline del operario

`POST /api/v1/sync/batches` recibe un `manifest` JSON y archivos multipart para sincronizar
inicio, pasos, evidencias, impedimentos y envío. Cada operación conserva un `clientOperationId`
UUID y devuelve `SYNCED`, `RETRYABLE` o `REQUIRES_ATTENTION`; HTTP 200 no implica éxito de todos
los elementos. El lote admite hasta 50 operaciones, 10 archivos y 25 MiB en total.

En `ATTACH_EVIDENCE` debe indicarse exactamente uno de estos campos:

- `evidenceRequirementId`: requisito configurable PHOTO, QR_CODE, LOCATION o SIGNATURE.
- `photoRequirementId`: requisito fotográfico del formato anterior; requiere `fileKey`,
  `capturedAt` y `expectedVersion`, y acepta una imagen JPEG/PNG de hasta 5 MiB.

`photoRequirementId` es opcional para los clientes existentes. Las solicitudes que no lo usan
mantienen la misma huella de idempotencia y las rutas online siguen disponibles. Los IDs de
ambos formatos pertenecen a colecciones distintas y no son intercambiables. La fotografía
tradicional no acepta texto QR ni coordenadas; esas evidencias usan `evidenceRequirementId`.

Los reintentos reutilizan el mismo ID, contenido y archivo. Una operación ya aceptada puede
recuperar su confirmación; un cambio nuevo recibido después del vencimiento devuelve
`REQUIRES_ATTENTION / OBLIGATION_OVERDUE`. Este contrato no aprueba resultados de cumplimiento.

La aplicación móvil debe conservar localmente el trabajo que todavía no esté confirmado.

## Tecnologías

![Java](https://img.shields.io/badge/Java-17-2d2d2d)
![Spring%20Boot](https://img.shields.io/badge/Spring%20Boot-4.1.1-2d2d2d)
![Gradle%20Wrapper](https://img.shields.io/badge/Gradle%20Wrapper-9.7.1-2d2d2d)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-2d2d2d)
![Docker](https://img.shields.io/badge/Docker-Compatible-2d2d2d)
![Spring%20Security](https://img.shields.io/badge/Spring%20Security-Enabled-2d2d2d)
![Spring%20Data%20JPA](https://img.shields.io/badge/Spring%20Data%20JPA-Enabled-2d2d2d)
![Flyway](https://img.shields.io/badge/Flyway-Enabled-2d2d2d)
![OpenAPI%2FSwagger](https://img.shields.io/badge/OpenAPI%2FSwagger-Enabled-2d2d2d)
![JWT](https://img.shields.io/badge/JWT-Enabled-2d2d2d)

## Características principales

- API REST construida con Spring Boot.
- Autenticación y autorización con Spring Security.
- Manejo de sesiones autenticadas mediante JWT.
- Persistencia con Spring Data JPA y PostgreSQL.
- Migraciones automáticas con Flyway.
- Documentación de API con OpenAPI/Swagger.
- Ejecución local con Gradle Wrapper y despliegue con Docker/Render.

## Estructura del proyecto

```text
serviceComplianceAPI/
├── Dockerfile
├── build.gradle
├── gradle/wrapper/gradle-wrapper.properties
├── gradlew
├── render.yaml
└── src/
    ├── main/
    │   ├── java/com/api/servicecompliance/
    │   │   ├── authentication/
    │   │   ├── compliance/
    │   │   ├── obligations/
    │   │   ├── executions/
    │   │   ├── reporting/
    │   │   └── shared/
    │   └── resources/
    │       ├── application.properties
    │       └── db/migration/
    │           └── V1__create_core_schema.sql
    └── test/
```

## Requisitos

- Java 17.
- PostgreSQL 16 (o compatible para desarrollo local).
- Gradle local no obligatorio (se usa `./gradlew`, wrapper 9.7.1).
- Docker (opcional, para ejecución en contenedor).

## Variables de entorno

La aplicación usa las siguientes variables (según `application.properties` y `render.yaml`):

| Variable | Descripción | Ejemplo local |
|---|---|---|
| `PORT` | Puerto HTTP de la API | `8080` |
| `DB_HOST` | Host de PostgreSQL | `localhost` |
| `DB_PORT` | Puerto de PostgreSQL | `5432` |
| `DB_NAME` | Nombre de la base de datos | `service_compliance` |
| `DB_USERNAME` | Usuario de PostgreSQL | `service_user` |
| `DB_PASSWORD` | Contraseña de PostgreSQL | `service_password` |
| `JDBC_DATABASE_URL` | URL JDBC completa (opcional, alternativa a `DB_*`) | `jdbc:postgresql://localhost:5432/service_compliance` |
| `JWT_SECRET` | Clave de firma para JWT | `cambiar-en-entorno-real` |
| `JWT_EXPIRATION_MS` | Expiración del token de acceso en milisegundos (30 minutos por defecto) | `1800000` |
| `BOOTSTRAP_SUPERVISOR_EMAIL` | Email del supervisor inicial | `supervisor@empresa.com` |
| `BOOTSTRAP_SUPERVISOR_PASSWORD` | Contraseña del supervisor inicial | `cambiar-en-entorno-real` |
| `APP_INVITATION_BASE_URL` | URL de la página de aceptación de invitaciones | Definir según el cliente de invitaciones |
| `RESEND_API_KEY` | Clave del proveedor de correo, solo en el backend | Configuración privada |
| `RESEND_FROM_EMAIL` | Remitente autorizado en el proveedor | Configuración privada |
| `FIELD_PHOTO_STORAGE_URL` | URL de Supabase para el almacenamiento privado normal | Configuración privada |
| `FIELD_PHOTO_STORAGE_SERVICE_KEY` | Clave del almacenamiento privado, solo en el backend | Configuración privada |
| `FIELD_PHOTO_STORAGE_BUCKET` | Bucket privado para evidencias | Configuración privada |
| `ALERT_GENERATION_ENABLED` | Habilita el escáner durable de alertas | `true` |
| `ALERT_GENERATION_DELAY_MS` | Intervalo entre escaneos | `30000` |
| `ALERT_DELIVERY_ENABLED` | Habilita la entrega de emails de alertas | `true` |
| `ALERT_DELIVERY_DELAY_MS` | Intervalo del outbox de emails | `30000` |

## Configuración de base de datos local

Ejemplo de creación en PostgreSQL:

```sql
CREATE DATABASE service_compliance;
CREATE USER service_user WITH PASSWORD 'service_password';
GRANT ALL PRIVILEGES ON DATABASE service_compliance TO service_user;
```

Si aplica en tu instalación, otorga permisos sobre el esquema `public`:

```sql
\c service_compliance

GRANT ALL ON SCHEMA public TO service_user;
GRANT ALL PRIVILEGES ON ALL TABLES IN SCHEMA public TO service_user;
GRANT ALL PRIVILEGES ON ALL SEQUENCES IN SCHEMA public TO service_user;
```

## Ejecutar localmente

Clona y entra al proyecto:

```bash
git clone https://github.com/OperviaStartup/serviceComplianceAPI.git
cd serviceComplianceAPI
```

Configura variables de entorno.

### Linux / macOS

```bash
export PORT=8080
export DB_HOST=localhost
export DB_PORT=5432
export DB_NAME=service_compliance
export DB_USERNAME=service_user
export DB_PASSWORD=service_password
export JWT_SECRET=REEMPLAZAR_CON_UN_SECRETO_LOCAL_DE_AL_MENOS_32_CARACTERES
export JWT_EXPIRATION_MS=1800000
```

### Windows PowerShell

```powershell
$env:PORT="8080"
$env:DB_HOST="localhost"
$env:DB_PORT="5432"
$env:DB_NAME="service_compliance"
$env:DB_USERNAME="service_user"
$env:DB_PASSWORD="service_password"
$env:JWT_SECRET="REEMPLAZAR_CON_UN_SECRETO_LOCAL_DE_AL_MENOS_32_CARACTERES"
$env:JWT_EXPIRATION_MS="1800000"
```

Da permisos al wrapper (Unix) y ejecuta:

```bash
chmod +x gradlew
./gradlew bootRun
```

En Windows:

```powershell
.\gradlew.bat bootRun
```

La API queda disponible en `http://localhost:8080`.

### Prueba del operario con Android Studio y PostgreSQL local

Para revisar el avance offline, usa `feature/operator-offline-flow` tanto en este repositorio como en el frontend Kotlin. Esta versión incluye el campo `photoRequirementId` en el batch y `evidenceRequirements` en el detalle. La app debug del emulador consulta `http://10.0.2.2:8080/`.

Cada integrante conserva sus propias cuentas y actividades en PostgreSQL. No se incluye una copia de la base de datos, usuarios de demostración, contraseñas, imágenes ni sesiones. El flujo requiere un operario activo y una obligación asignada a ese usuario, dentro de su ventana de ejecución. El bootstrap opcional crea únicamente un supervisor; no crea un administrador, operarios ni obligaciones, y no sustituye los datos locales que ya tiene el equipo.

El perfil existente `field-local` usa `LocalPhotoStorage` para guardar los bytes reales de fotografías y firmas en un directorio privado del equipo, manteniendo la consulta autenticada por la API. Permite probar el flujo sin configurar Supabase. Solo se selecciona de manera explícita para desarrollo; la configuración normal del almacenamiento privado permanece disponible.

En la raíz del backend, crea **localmente** `application-local.properties`, archivo excluido por `.gitignore`. Ajusta los valores `REEMPLAZAR_...` y el nombre y puerto de tu base existente antes de ejecutar. El secreto de ejemplo es un marcador: cada integrante debe definir su propio valor de al menos 32 caracteres.

```properties
server.address=127.0.0.1
server.port=8080
spring.profiles.active=field-local
spring.datasource.url=jdbc:postgresql://localhost:5432/REEMPLAZAR_BASE_LOCAL
spring.datasource.username=REEMPLAZAR_USUARIO_LOCAL
spring.datasource.password=REEMPLAZAR_PASSWORD_LOCAL
app.jwt.secret=REEMPLAZAR_CON_UN_SECRETO_LOCAL_DE_AL_MENOS_32_CARACTERES
app.field-operations.local-directory=${user.home}/.opervia/service-compliance-local/photos
app.bootstrap.supervisor-email=
app.bootstrap.supervisor-password=
app.invitation.base-url=http://localhost:8080
app.resend.api-key=
app.resend.from-email=
app.alerts.generation-enabled=false
app.alerts.delivery-enabled=false
```

Esta configuración permite probar cuentas existentes sin envío de correos ni generación automática de alertas. Crear o reenviar invitaciones requiere configurar el proveedor y una URL real de aceptación. La ruta de evidencias debe ser propia de esa base local y se conserva entre reinicios; los archivos de evidencias existentes en Supabase no se trasladan automáticamente al disco. Para consultar esas evidencias anteriores, conserva su configuración de almacenamiento original.

Con PostgreSQL disponible, ejecuta desde CMD o PowerShell en la raíz del backend:

```bat
.\gradlew.bat bootRun --args="--spring.config.additional-location=file:./application-local.properties"
```

Flyway aplica las migraciones pendientes a la base indicada y Hibernate valida el esquema; realiza un respaldo previo si esa base contiene datos que deban conservarse. No se debe borrar la base ni su historial para ejecutar esta prueba. Si el puerto 8080 ya está ocupado, identifica el servicio antes de iniciar otra copia.

En otra ventana de CMD comprueba:

```bat
curl.exe --fail http://localhost:8080/health
```

La respuesta esperada es `{"status":"UP"}`. Esta ruta confirma disponibilidad HTTP; después verifica login, obligaciones y evidencias desde Android Studio. Mantén la terminal del backend y PostgreSQL disponibles durante la prueba. Abrir el frontend antes del backend permite ver el login; el primer acceso y la descarga del detalle necesitan la API. Tras descargarlo, desactiva la conexión del emulador para registrar trabajo offline y vuelve a activarla para comprobar la sincronización y el Historial. WorkManager puede diferir el envío; también puede solicitarse desde «Sincronizar ahora».

No incluyas `application-local.properties`, `.env`, archivos de `build/`, respaldos ni el directorio privado de fotos en el commit. Las pruebas automatizadas de `src/test` sí forman parte del código compartido.

## Pruebas y build

Los pull requests hacia `develop` ejecutan la suite completa con PostgreSQL 16 y un gate HTTP E2E
independiente mediante [backend-e2e.yml](.github/workflows/backend-e2e.yml). Consulte
[la guía de verificación](docs/testing/backend-e2e.md) para el alcance y la ejecución local.

El flujo de creación y consulta de acciones correctivas está documentado en
[Corrective actions](docs/compliance/corrective-actions.md).

El operario también dispone de `GET /api/v1/corrective-actions?cursor=&limit=20`.
Devuelve `items`, `nextCursor`, `hasMore` y `asOf`, ordenados por ID descendente;
`limit` admite 1–100. Solo incluye sus asignaciones dentro de su empresa y centro
actuales, con los mismos campos de detalle y eventos de la consulta individual.
El cursor está vinculado a esa cuenta y alcance; un cursor ajeno o inválido devuelve
`400`. La consulta incluye correctivas anteriores a la activación de avisos, sin
alterar su regla de generación ni las rutas existentes utilizadas por Flutter.
V29 agrega únicamente el índice de esta consulta. Las transiciones y evidencias
se siguen registrando mediante los contratos anteriores.

La configuración, deduplicación y recuperación de alertas está documentada en
[Supervisor alerts](docs/reporting/supervisor-alerts.md).

Linux/macOS:

```bash
./gradlew test
./gradlew clean build
```

Windows:

```powershell
.\gradlew.bat test
.\gradlew.bat clean build
```

## Docker

Construcción de imagen:

```bash
docker build -t service-compliance-api .
```

Ejecución (ejemplo):

```bash
docker run --rm \
  -p 8080:10000 \
  -e DB_HOST=host.docker.internal \
  -e DB_PORT=5432 \
  -e DB_NAME=service_compliance \
  -e DB_USERNAME=service_user \
  -e DB_PASSWORD=service_password \
  -e JWT_SECRET=local-development-secret-change-this \
  -e JWT_EXPIRATION_MS=1800000 \
  service-compliance-api
```

En Linux, también puedes usar `--network host` cuando corresponda.

## Migraciones

Flyway está habilitado (`spring.flyway.enabled=true`) y ejecuta migraciones al iniciar.

Migración inicial:

```text
src/main/resources/db/migration/V1__create_core_schema.sql
```

Además, Hibernate valida esquema (`spring.jpa.hibernate.ddl-auto=validate`), por lo que las migraciones deben aplicarse correctamente.

## Documentación OpenAPI

- JSON OpenAPI: `http://localhost:8080/api-docs`
- Swagger UI: `http://localhost:8080/swagger-ui.html`

## Administración de usuarios

`GET /api/v1/user-administration` reúne las cuentas, sedes, invitaciones vigentes y cupos de la empresa del administrador autenticado. Las reservas incluyen invitaciones pendientes que todavía no vencen. Las cuentas suspendidas siguen visibles y dejan de ocupar cupo.

El panel usa `POST /api/v1/invitations` para invitar, `POST /api/v1/invitations/{id}/resend` para reenviar y `DELETE /api/v1/invitations/{id}` para cancelar. Las operaciones de usuario permiten suspender, reactivar y cambiar rol o sede. El backend verifica los cupos al ejecutar cada operación que los necesita.

## Despliegue con Render

El archivo `render.yaml` permite crear el entorno completo como un Blueprint:

- Servicio web Docker con Java 17 y health check en `/health`.
- PostgreSQL 16 conectado por red privada mediante `fromDatabase`.
- Migraciones Flyway automáticas al iniciar.
- `JWT_SECRET` generado por Render y despliegues posteriores solo cuando CI termina correctamente.
- Solicitud segura de las credenciales externas, sin guardarlas en Git.

Consulta [la guía de despliegue](docs/deployment/render.md) para crear el Blueprint y conocer los únicos valores que debes ingresar.
