# Despliegue en Render

El Blueprint de la raíz crea la API y PostgreSQL 16 en la misma región. La aplicación recibe host, puerto, base, usuario y contraseña mediante referencias `fromDatabase`; no se copian credenciales de la base manualmente.

## Crear el entorno

1. En Render selecciona **New > Blueprint** y conecta este repositorio.
2. Selecciona la rama `main` y conserva `render.yaml` como ruta del Blueprint.
3. Completa los valores solicitados durante la creación:

| Variable | Valor esperado |
|---|---|
| `BOOTSTRAP_SUPERVISOR_EMAIL` | Correo del supervisor inicial. |
| `BOOTSTRAP_SUPERVISOR_PASSWORD` | Contraseña inicial de al menos 12 caracteres. |
| `RESEND_API_KEY` | API key privada de Resend. |
| `RESEND_FROM_EMAIL` | Remitente verificado, por ejemplo `Opervia <invitations@jeanarias.dev>`. |
| `FIELD_PHOTO_STORAGE_URL` | URL base del proyecto Supabase, sin `/storage/v1`. |
| `FIELD_PHOTO_STORAGE_SERVICE_KEY` | Service role key; nunca debe enviarse a Android. |
| `FIELD_PHOTO_STORAGE_BUCKET` | Nombre de un bucket privado existente. |

Render genera `JWT_SECRET`, configura el acceso a PostgreSQL y usa `opervia://invitations/accept` para los enlaces de invitación. No agregues secretos al archivo `render.yaml` ni a archivos `.env` versionados.

## Primer arranque

El contenedor escucha el `PORT` asignado por Render. Durante el arranque, Flyway aplica en orden las migraciones de `src/main/resources/db/migration` y Hibernate valida el esquema. Cuando el contexto está listo, Render comprueba `GET /health`.

Verifica después del primer despliegue:

```text
https://<servicio>.onrender.com/health
https://<servicio>.onrender.com/swagger-ui.html
```

La respuesta de salud esperada es `{"status":"UP"}`. Revisa los logs si Flyway, Hibernate o alguna variable obligatoria impiden que la instancia quede disponible.

## Seguridad y operación

- PostgreSQL tiene `ipAllowList: []`: solo los recursos autorizados de la red privada de Render pueden conectarse. Para usar una herramienta local, habilita temporalmente una regla externa desde Render y exige TLS; retírala al terminar.
- Los despliegues automáticos usan `checksPass`, por lo que requieren que el repositorio esté conectado a GitHub y que sus checks finalicen correctamente.
- Cambiar un valor solicitado con `sync: false` se realiza en **Environment** dentro del servicio. Un cambio guardado necesita un nuevo despliegue para entrar en vigor.
- El supervisor bootstrap se crea solo si el correo aún no existe. Después del primer acceso, rota la contraseña o retira ambas variables juntas.

## Límites del Blueprint gratuito

El Blueprint usa planes `free` para evitar crear cargos automáticamente. Es apropiado para demostración, no para producción:

- el servicio web se suspende después de 15 minutos sin tráfico y tarda en despertar;
- PostgreSQL gratuito expira 30 días después de crearse, no incluye backups y tiene 1 GB;
- el sistema de archivos del contenedor es efímero, por eso las evidencias se almacenan en Supabase.

Antes de operar datos reales, cambia el servicio a `0.5c-512mb` o superior y PostgreSQL a `0.1c-256mb` o superior desde una revisión explícita del Blueprint. Realiza un respaldo y verifica el costo vigente en Render antes de aplicar el cambio.
