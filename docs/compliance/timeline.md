# Timeline del Compliance Case

BE-US-14 expone una proyección histórica, ordenada e inmutable del caso mediante:

```http
GET /api/v1/compliance-cases/{caseId}/timeline?limit=50&cursor=...
```

Solo un `SUPERVISOR` activo de la empresa y sede del caso puede consultarlo. Un caso inexistente o
fuera del alcance devuelve `404`. El límite permitido es de 1 a 100 eventos.

## Snapshot y orden

La primera página fija un `asOf`. Todas las páginas siguientes conservan ese instante mediante un
cursor opaco ligado al caso y al supervisor. Los eventos se ordenan por:

1. `occurredAt` ascendente;
2. nombre de `eventType` en orden lexicográfico;
3. `eventId` lexicográfico.

El cursor utiliza exactamente esa posición keyset. No usa offsets y no duplica ni omite eventos
del snapshot. Los eventos creados después de `asOf` aparecen al iniciar una navegación nueva.

## Envelope de evento

Cada evento contiene un ID determinístico, `eventType`, `eventVersion`, actor, timestamp,
referencias de recursos y atributos versionados. `eventVersion` comienza en `1`. Los datos legacy
sin autor persistido usan `actor.kind = LEGACY_UNKNOWN`; nunca se infiere un usuario.

La proyección incluye inicio/envío de Execution, Evidence, Exceptions, Compliance Results,
observaciones y enmiendas, asignación/retorno/verificación de acciones correctivas y sus envíos de
atención. El encabezado incluye el resumen del caso y de la obligación. La respuesta no expone
storage keys ni contenido binario; los IDs se consumen mediante sus endpoints autorizados.

El timeline se deriva de las fuentes auditadas existentes dentro de una lectura
`REPEATABLE_READ`. No introduce una segunda tabla de eventos ni modifica registros históricos.
