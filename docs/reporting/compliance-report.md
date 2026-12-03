# Reporte de cumplimiento

`GET /api/v1/operational-obligations/compliance-report` requiere una sesión de supervisor. El alcance es la empresa y la sede de esa cuenta. `siteId` es opcional y, si se envía, debe coincidir con la sede autorizada.

`fromDate` y `toDate` son fechas inclusivas en formato `YYYY-MM-DD`, en la zona `America/Lima`. La fecha de la obligación se toma de su inicio programado o de su vencimiento cuando no tiene inicio. El filtro opcional `serviceId` usa el servicio del plan que originó cada obligación. Un reporte sin filtro también incluye las obligaciones sin plan y sin asignación.

El objeto `report` contiene estos datos.

| Campo | Contenido |
| --- | --- |
| `siteName`, `services` | Nombre de la sede y servicios con obligaciones en el periodo para esa sede. |
| `obligations` | Total de obligaciones en el alcance seleccionado. |
| `evaluations` | Última decisión de cada caso, separada en conformes, excepciones aceptadas y no conformes. Los envíos sin decisión y las obligaciones sin envío tienen conteos propios. |
| `exceptions` | Excepciones registradas y número de obligaciones afectadas. |
| `correctiveActions` | Totales de acciones abiertas, por verificar y cerradas. Las asignadas o devueltas fuera de plazo se incluyen en vencidas. |

Los metadatos devuelven la sede, el filtro de servicio, el periodo y el instante en que se generó la consulta. Las decisiones y las acciones reflejan su estado al generar el reporte de las obligaciones del periodo.
