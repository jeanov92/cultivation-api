# Cultivation API

API REST de Mi Cultivo para uso personal. Carece de autenticación. Usala en un entorno local de confianza.

## Ejecutar

Instala JDK 21 y Maven 3.6.3 o posterior. Comprueba con `mvn -v` que Maven usa Java 21. Desde la raíz del proyecto ejecuta el siguiente comando para limitar el acceso al equipo local.

```sh
mvn spring-boot:run "-Dspring-boot.run.arguments=--server.address=127.0.0.1"
```

La API escucha en `http://localhost:8080`. H2 guarda los datos en `./data/cultivation.mv.db`. Al arrancar, Spring aplica el DDL idempotente de `V1__domain.sql` y `V2__backup.sql`. Hibernate valida el esquema. El directorio `data/` está excluido de Git. Antes de abrir una base de la versión anterior, consultá el [procedimiento de migración y recuperación](FASE_1_PENDIENTES.md).

## Documentación interactiva

Con la aplicación en ejecución, abre [Swagger UI](http://localhost:8080/swagger-ui.html) para consultar y probar los endpoints. La especificación OpenAPI está disponible [en formato JSON](http://localhost:8080/v3/api-docs).

Consulta el historial del proyecto en [CHANGELOG.md](CHANGELOG.md).

## API v2

Las altas locales reciben UUID del servidor. Las importaciones conservan los UUID del archivo. Las fechas se expresan como `YYYY-MM-DD`.

| Ruta bajo `/api/v2` | Operaciones |
|---|---|
| `/cultivations` | POST con `name` y ficha opcional. GET con filtro opcional `activeOn`. GET o PATCH por `/{id}`. Los campos omitidos del PATCH conservan su valor. |
| `/calendar` | GET, o PUT con zona IANA `timeZone` y, si se conoce, `catalogKnownFrom`. El primer valor de cada campo queda fijo. Sin configuración, GET devuelve 404. |
| `/cultivations/{id}/activate` y `/cultivations/{id}/pause` | POST con `date` desde hoy en la zona configurada. La fecha de pausa es el primer día fuera del período. La reactivación abre otro período. |
| `/days` | GET, opcionalmente con `cultivationId`. POST con `cultivationId` y uno o más de `number`, `date`, `journal` y `notes`. |
| `/sessions` | GET, GET por `/{id}` y POST. PUT o DELETE en `/{id}?version=N` exigen la versión leída. Una versión desactualizada devuelve 409. |
| `/planned-rests` | GET con filtros opcionales `from`, `through`, `scope` y, para un cultivo, `cultivationId`. POST con `Idempotency-Key`, fecha `targetDate` y `scope` igual a `global` o `cultivation`. Solo el segundo requiere `cultivationId` y vigencia en la fecha objetivo. |
| `/planned-rests/{id}/cancel` | POST sin cuerpo. El servidor sella tanto el alta como la cancelación. Pasada la medianoche local solo se admiten reintentos de operaciones ya realizadas. |

Repetir una planificación con la misma clave y datos devuelve el plan original, incluso si se canceló. Una nueva planificación necesita otra clave. La actividad posterior conserva el plan. El cálculo de rachas queda para otra fase.

Ejemplo ficticio para POST de sesión. Sustituí el UUID por el de un cultivo del catálogo.

```json
{
  "cultivationId": "1ebce68b-4997-4861-a770-e56586faac8e",
  "date": "2026-05-01",
  "status": "completed",
  "totalMinutes": 40,
  "breakMinutes": 5,
  "meta": {"source":"manual","quality":{"/totalMinutes":"exact","/breakMinutes":"estimated"}},
  "activities": [{"name":"Lectura"},{"name":"Práctica","helpLevel":0}]
}
```

Permite repetir fecha y actividades. El efectivo resuelto es 35 minutos estimados en este ejemplo. Si no se informa el descanso ni el efectivo, se desconoce el efectivo. PUT reemplaza la sesión completa. Incluí los campos que quieras conservar y revisá su procedencia y precisión. Excluí los campos de respuesta `id`, `version`, `resolvedEffectiveMinutes`, `effectiveOrigin`, `effectiveQuality` y `warnings`.

La interfaz de la fase 4 consume la API v2. El valor predeterminado `cultivation.legacy-compatibility=false` permite sesiones parciales. La lista anterior responde 409 si alguna sesión es imposible de representar. Si todavía usás la interfaz antigua, iniciá el servicio con `--cultivation.legacy-compatibility=true` antes de admitir nuevos registros. Esa opción no transforma datos ya guardados.

## Calendario, estadísticas y selección

En una base nueva, configurá la zona en Calendario. Si vas a restaurar un respaldo, hacelo antes de configurar la base. El calendario determina el día civil de cada sesión con inicio inequívoco. La fecha de origen se conserva. Confirmá la cobertura solo después de revisar los períodos del catálogo. Un cultivo sin períodos conocidos impide derivar el descanso global de planes individuales.

| Consulta | Resultado |
|---|---|
| `GET /api/v2/calendar/today` | Fecha actual según el reloj del servidor y la zona configurada. |
| `GET /api/v2/statistics/consistency` | 14 días hasta hoy por defecto. Acepta `from` y `through` inclusivos, hasta 3660 días, y `scope=global` o `scope=cultivation&cultivationId=UUID`. Incluye evidencia diaria, racha al corte, tiempos y cobertura. Cada referencia se concilia en su propio período. |
| `GET /api/exports` | JSON 1.0 de tipo `selection`. Requiere al menos un filtro entre `cultivationId`, `sessionId`, `from` y `through`. El archivo conserva los padres de cada registro. Una sesión individual solo incluye su jornada y cultivo asociados. |

Al filtrar por cultivo, `includeGlobalPlans=true` agrega los planes globales. En rangos, `includeUndated=true` incorpora registros sin fecha salvo referencias con período incompleto. La cabecera `X-Omitted-Undated-Sessions` indica cuántas sesiones sin fecha se excluyeron. Revisá textos y datos protegidos antes de compartir o reimportar una selección.

El progreso considera sesiones realizadas hasta hoy. Un total positivo activa el día. El efectivo se cuenta una sola vez y puede desconocerse. Un descanso conserva la racha sin incrementarla. Si hubo actividad, prevalece sobre el plan. La racha individual reinicia al reactivar el cultivo. El día abierto sin actividad conserva provisionalmente la racha anterior.

## Respaldo y restauración

La [guía de la fase 2](BACKUP_RESTORE.md) explica cómo descargar un respaldo JSON 1.0, custodiar la evidencia independiente y probar la restauración en una base vacía. Estas operaciones están disponibles en Datos.

| Método y ruta | Resultado |
|---|---|
| `POST /api/v2/backups` | Respaldo completo y registro local de su SHA-256 |
| `GET /api/v2/backups/index` | Índice reducido de cultivos, jornadas y sesiones para seleccionar contexto |
| `POST /api/v2/backups/restore/preview` | Verificación del archivo y del destino, recuentos y token temporal |
| `POST /api/v2/backups/restore/confirm` | Restauración transaccional del mismo archivo con `X-Restore-Token` |

## Importar historial de ChatGPT

Usá la [guía de importación](IMPORT.md) para revisar un documento JSON 1.0, comparar cambios y resolver coincidencias. Conservá una copia del archivo aceptado con sus UUID.

| Método y ruta | Resultado |
|---|---|
| `POST /api/imports/preview` | Revisión sin escrituras, coincidencias, advertencias, impacto y huella |
| `POST /api/imports/confirm` | Confirmación del mismo documento con la huella y las decisiones por UUID |

## Sesiones de la API anterior

| Método | Ruta | Éxito |
|---|---|---|
| POST | `/api/sessions` | `201 Created` con la sesión y el encabezado `Location` |
| GET | `/api/sessions` | `200 OK` con un arreglo ordenado por ID ascendente |
| GET | `/api/sessions/{id}` | `200 OK` con la sesión |
| PATCH | `/api/sessions/{id}` | `200 OK` con la sesión actualizada |
| DELETE | `/api/sessions/{id}` | `204 No Content` |

Ejemplo de cuerpo JSON para crear una sesión:

```json
{
  "cultivation": "Learning",
  "activity": "Reading",
  "date": "2030-01-01",
  "durationInMinutes": 30,
  "notes": "First chapter"
}
```

`cultivation` y `activity` son textos obligatorios de hasta 255 caracteres. `date` usa el formato `YYYY-MM-DD` y admite fechas futuras. `durationInMinutes` es un entero positivo. `notes` es opcional. El servidor genera `id`.

Para cambiar solo la duración envía `{"durationInMinutes":45}` en un PATCH. Los campos omitidos o enviados como `null` conservan su valor. Las notas vacías o compuestas solo por espacios también conservan el valor previo.

Esta API comprueba duplicados por cultivo, actividad y fecha. Devuelve 409 ante duplicados, nombres ambiguos o cambios que comprometan datos estructurados. Los nombres de las actividades se muestran juntos en su orden original. Las duraciones nuevas se registran como totales. Las sesiones inexistentes devuelven 404 y las solicitudes inválidas 400. Los errores de dominio de v2 pueden devolver 422. Los errores de validación de campos incluyen `errors` con el campo y su mensaje.

## Pruebas

```sh
mvn verify
```

La suite ejecuta pruebas unitarias con JUnit 5 y Mockito y pruebas de integración con MockMvc. Las pruebas de integración usan H2 en memoria con una base aislada por contexto.
