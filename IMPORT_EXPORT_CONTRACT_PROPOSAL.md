# Mi Cultivo | Contrato de importación y exportación de datos

**Contrato 1.0 · Revisión documental 14 · Diseño aprobado para el MVP**

El Product Owner aprobó las reglas RN-01 a RN-08, la prioridad diaria y las decisiones de diseño A1 a A12, incluidas sus ampliaciones. El contrato 1.0 comprende el esquema de la sección 4 y las reglas de dominio y de intercambio de las secciones 3 y 6 a 8. La sección 1 describe la implementación al inicio del diseño. El resto define el comportamiento que deberá tener el producto. La API actual todavía no admite los archivos de ejemplo.

**Alcance de la aprobación.** Queda cerrado el diseño del MVP. Consultá el [estado de la fase 1](FASE_1_PENDIENTES.md) para distinguir el diseño aprobado de lo ya implementado. Los ejemplos son ficticios. La aprobación del diseño no atribuye fechas, zonas horarias, estados ni tiempos a registros personales.

## Reglas aprobadas por el Product Owner

| Regla | Comportamiento exigido |
|---|---|
| RN-01 | Registrar la duración informada como `totalMinutes`, salvo indicación expresa de tiempo efectivo. Conservar origen y precisión. Una pausa desconocida sigue siendo desconocida. El efectivo puede informarse o calcularse a partir del total y las pausas conocidas. Preservar los históricos ya identificados como efectivos. |
| RN-02 | Un día activo requiere al menos una sesión realizada con `totalMinutes > 0`. |
| RN-03 | Un descanso planificado mantiene la racha sin sumar días activos ni incrementar la racha. |
| RN-04 | Calcular la constancia global e individual por cultivo. |
| RN-05 | Se puede planificar antes o durante el día civil local objetivo. Una vez finalizado ese día, queda prohibido planificar retroactivamente. |
| RN-06 | Admitir descansos globales e individuales. Según la decisión aprobada A9, un descanso global protege la racha global y las rachas individuales de todos los cultivos activos en esa fecha, sin incrementarlas. |
| RN-07 | La actividad realizada prevalece automáticamente sobre el descanso planificado en el ámbito correspondiente. |
| RN-08 | Si se conoce el conjunto completo de cultivos activos de la fecha, existe al menos uno y todos tienen descanso individual planificado, la racha global se mantiene sin sumar un día activo. |

**A10 aprobada.** Cada cultivo tiene períodos de actividad. Se puede pausar y reactivar sin perder su historial. Para determinar qué cultivos estaban activos en una fecha se consultan los períodos correspondientes a ese día.

**A10a aprobada.** Al reactivar un cultivo, su racha individual comienza desde cero. La racha anterior queda asociada a su período y se conserva como logro histórico consultable, sin sumar sus días a la nueva racha. La reactivación por sí sola no reinicia la racha global ni las de otros cultivos.

**A10b aprobada.** Si no se conoce la totalidad de los cultivos activos de la fecha o no hay ninguno activo, no se concede descanso global automático. Esta condición solo afecta a RN-08. Se siguen reconociendo los descansos explícitos y la actividad realizada.

**A11 aprobada · Cancelación de descansos.** Se puede cancelar un descanso global o individual hasta que termine el día civil local de la fecha objetivo. Conservar la planificación original y el momento de la cancelación en el historial. El plan cancelado deja de proteger la racha. En RN-03, RN-07, RN-08 y A9 solo cuentan los planes vigentes.

**A11a aprobada · Volver a planificar.** Tras cancelar un descanso se puede crear otro para la misma fecha y el mismo ámbito antes de que finalice el día objetivo. Conservar el plan cancelado con sus dos instantes y registrar la nueva planificación por separado. Solo el plan vigente puede proteger la racha.

**A11b aprobada · Restauración de descansos históricos.** Solo se pueden restaurar descansos históricos y sus cancelaciones desde respaldos generados por Mi Cultivo cuyo origen e integridad se puedan verificar. Si falta esa verificación, los planes del archivo no pueden modificar el historial ni las rachas.

**A12 aprobada · Compatibilidad histórica.** Aceptar archivos de versiones anteriores del contrato como historial parcial. Conservar los datos disponibles y su significado original. Informar las ausencias sin inventar valores ni borrar información local. La restauración de descansos históricos sigue sujeta a A11b.

**A1 aprobada · Formato canónico.** Mi Cultivo usará JSON para importar, exportar y respaldar los datos. Markdown y CSV quedan como formatos complementarios para lectura y análisis. Ambos formatos complementarios quedan para después del MVP.

**A1a aprobada · Restauración completa.** Solo se permite restaurar un respaldo completo en una base de datos vacía. Si existen datos, se rechaza la restauración y se conserva el contenido del destino. Para combinar historiales se usa la importación con vista previa y resolución de conflictos.

**A2 aprobada · Identidad estable.** Cada registro independiente tiene un UUID público único y permanente. El mismo registro conserva su UUID al editarlo, importarlo, exportarlo o restaurarlo. Los vínculos entre registros usan esos UUID. Un UUID retirado no se reutiliza.

**A2a aprobada · Cultivos independientes.** Un cultivo puede crearse, consultarse, editarse, pausarse, reactivarse y exportarse antes de registrar su primera sesión. Eliminar su última sesión conserva la ficha, los objetivos, los períodos y el UUID. Si está activo en una fecha, cuenta para RN-08 aunque nunca haya tenido sesiones.

**Prioridad aprobada por fecha y ámbito.** Primero, activo suma uno a la racha y a los días activos. Después, descanso planificado conserva ambos contadores. Por último, inactivo rompe la racha al finalizar el día. Cada fecha se cuenta una sola vez por ámbito, aunque haya varias sesiones o coincidan distintas causas de descanso.

**Guía de lectura.** Las secciones 1 y 2 describen el sistema y las diferencias. Las secciones 3 a 5 contienen las reglas de intercambio, el esquema y los ejemplos. Las secciones 6 a 9 detallan la importación, la constancia, el respaldo y los cambios técnicos. La sección 10 incluye la instrucción para ChatGPT y la 11, la matriz de pruebas.

## Decisiones técnicas y alcance aprobados

Los archivos JSON usan UTF-8 y organizan los datos en cultivos, jornadas opcionales, sesiones, entradas de bitácora, referencias y descansos planificados. La sesión es la unidad de registro y la fecha civil es la unidad de constancia. El MVP usa archivos revisables, vista previa y confirmación transaccional.

El principal obstáculo es la unicidad por cultivo, actividad y fecha. Dos prácticas de la misma actividad el mismo día pueden ser legítimas. Dividir una sesión en varias filas también alteraría los recuentos y podría multiplicar los minutos. Para importar fielmente hay que cambiar esa restricción y admitir sesiones incompletas.

| Decisión | Diseño aprobado | Consecuencia para la implementación |
|---|---|---|
| Contrato JSON 1.0 | Un esquema con cuatro tipos de archivo | `full` incorpora un historial, `incremental` aporta novedades, `selection` reúne un subconjunto y `backup` permite restaurar en vacío. |
| A2a. Modelo y datos existentes | Catálogo independiente, jornadas opcionales por cultivo y actividades ordenadas dentro de la sesión | Migrar las filas existentes sin fusionarlas. Retirar `uk_session_identity` y admitir varias prácticas de la misma actividad en un día. |
| A3. Fidelidad del historial | Admitir sesiones con fecha, actividad o duración desconocidas. Conservar procedencia, precisión y detalles | Mostrar ausencias y cobertura en la aplicación y en las estadísticas. |
| A4. Calendario | Zona IANA elegida por el usuario y fija durante el MVP. Día de inicio para sesiones nocturnas | En viajes convertir los instantes inequívocos a la zona del calendario. Preservar las fechas locales sin zona e indicar su limitación. |
| A5. Seguridad de las actualizaciones | Revisar toda diferencia, aplicar el lote de forma atómica y recordar IDs eliminados | Más revisión manual a cambio de evitar sobrescrituras y reapariciones involuntarias. |
| A6. Compatibilidad | Introducir lectura y edición enriquecidas y migrar la UI antes de habilitar la carga | Retirar la API antigua con aviso a los consumidores una vez comprobada la transición. |
| A7. Alcance del MVP | Archivos manuales, respaldo y restauración, importación completa e incremental, planificación de descansos, constancia y reporte | Posponer sincronización de bajas, exportación automática de cambios, Markdown, CSV y conexión directa. |
| A8. Historial de sesiones | Estado de realización explícito, clasificación del legado por fuente y efectivo calculado en lectura | Conservar los tiempos ya identificados como efectivos y separar los casos dudosos para revisión. |
| Verificación de A11b | En el MVP, contrastar el archivo con una huella que Mi Cultivo registró al generar el respaldo | Custodiar la evidencia por separado. Si se pierde, solo se podrá recuperar información por la vía ordinaria de importación, con las exclusiones de la sección 6.5. |

La zona concreta del calendario se configura antes del primer uso. Para cada carga real, comprobar la cobertura del catálogo y el origen de los minutos antiguos. Conservar la numeración de jornadas por cultivo cuando esté documentada. La numeración puede repetirse y nunca sustituye al UUID.

## 1. Diagnóstico verificable

Análisis estático de `cultivation-api` sobre el árbol de trabajo con base `5d66bfd` y del frontend vecino `../cultivation-ui`. Se revisaron código, configuración, documentación y pruebas. No se abrió la base personal, no se arrancó Spring ni se consultaron conversaciones anteriores. El esquema físico se deduce de JPA. Hay que contrastarlo con los metadatos reales antes de migrar.

### Dominio, persistencia y restricciones

- [pom.xml](pom.xml) define Java 21, Maven, Spring Boot 3.5.16, Web MVC, Data JPA, Validation, H2, springdoc y Spring Boot Test. La aplicación es de un solo usuario, sin autenticación ni columna de propietario.
- [Configuración principal](src/main/resources/application.properties) usa `jdbc:h2:file:./data/cultivation`, Hibernate `ddl-auto=update`, `open-in-view=false` y desactiva la conversión de flotantes a enteros de Jackson. [Pruebas](src/test/resources/application-test.properties) usan H2 en memoria con UUID y `create-drop`. No se encontraron scripts de migración versionados.
- [CultivationSession](src/main/java/com/micultivo/cultivationapi/session/persistence/CultivationSession.java) es la única entidad. No hay relaciones JPA ni claves foráneas declaradas. La tabla esperada es `cultivation_session` por convención. Solo `session_date` tiene nombre de columna explícito.

| Propiedad Java | Columna y tipo esperados en H2 | Reglas observadas |
|---|---|---|
| `id` · `Long` | `id BIGINT IDENTITY`, PK | Generado por la base. Identifica una fila local. |
| `cultivation` · `String` | `cultivation VARCHAR(255) NOT NULL` | Texto obligatorio, sin catálogo. |
| `activity` · `String` | `activity VARCHAR(255) NOT NULL` | Un texto obligatorio por sesión. |
| `date` · `LocalDate` | `session_date DATE NOT NULL` | Día sin hora ni zona. Se admiten fechas futuras. |
| `durationInMinutes` · `Integer` | `duration_in_minutes INTEGER NOT NULL` | Positivo en los DTO. La entidad no declara un `CHECK` de positividad. |
| `notes` · `String` | `notes CLOB` opcional | `@Lob`, sin límite explícito en los DTO. |

La restricción **`uk_session_identity(cultivation, activity, session_date)`** permite varias sesiones del mismo cultivo y día si cambia la actividad. Bloquea repetir el mismo trío aunque cambien hora, duración o notas. Según el [README](README.md), se distinguen mayúsculas y espacios. El servicio no normaliza nombres. No hay ID externo, marca de modificación, versión optimista, historial de bajas ni procedencia.

### Contrato REST y validación

El [controlador](src/main/java/com/micultivo/cultivationapi/session/api/CultivationSessionController.java) delega por constructor en [CultivationSessionService](src/main/java/com/micultivo/cultivationapi/session/service/CultivationSessionService.java), que usa [JpaRepository](src/main/java/com/micultivo/cultivationapi/session/persistence/CultivationSessionRepository.java). Las lecturas son transacciones de solo lectura. Las escrituras tienen su propia transacción y los guardados usan `saveAndFlush`. Se traduce específicamente la violación de la restricción nombrada a conflicto.

| Método y ruta | Entrada | Salida actual |
|---|---|---|
| `POST /api/sessions` | [CreateSessionRequest](src/main/java/com/micultivo/cultivationapi/session/api/CreateSessionRequest.java) | 201, `Location` y [SessionResponse](src/main/java/com/micultivo/cultivationapi/session/api/SessionResponse.java) con los cinco campos e `id` |
| `GET /api/sessions` | Sin filtros ni paginación | 200, arreglo por ID ascendente |
| `GET /api/sessions/{id}` | ID local `long` | 200 y sesión |
| `PATCH /api/sessions/{id}` | [PatchSessionRequest](src/main/java/com/micultivo/cultivationapi/session/api/PatchSessionRequest.java) | 200 y sesión actualizada |
| `DELETE /api/sessions/{id}` | ID local | 204, eliminación física |

En alta, cultivo y actividad usan `@NotBlank` y `@Size(max=255)`, fecha `@NotNull` en formato `YYYY-MM-DD` y duración `@NotNull @Positive`. Las notas admiten texto vacío. En PATCH todos los campos son opcionales. Omitir o enviar `null` conserva el valor. Cultivo y actividad informados deben contener algún carácter no blanco y respetar 255. La duración informada sigue siendo positiva. Notas vacías o en blanco conservan las anteriores. El PATCH no permite borrarlas.

[ApiExceptionHandler](src/main/java/com/micultivo/cultivationapi/error/ApiExceptionHandler.java) responde con `application/problem+json`, 400 para cuerpo o ID inválidos y validación con `errors[{field,message}]`, 404 si falta la sesión y 409 por duplicado. Hay OpenAPI en `/v3/api-docs` y Swagger UI en `/swagger-ui.html`. Las [pruebas unitarias](src/test/java/com/micultivo/cultivationapi/session/service/CultivationSessionServiceTest.java) cubren conservación de notas y ausencias. Las [de integración](src/test/java/com/micultivo/cultivationapi/session/api/CultivationSessionIntegrationTest.java) cubren CRUD, conflictos, errores y documentación.

**Capacidad actual de intercambio.** Se puede leer la lista JSON y crear o editar de a una sesión. No existe carga de archivos, validación de lotes, conciliación, respaldo portable, restauración ni exportación incremental. Reenviar la lista al POST no restaura identidades ni ofrece una transacción de conjunto.

### Frontend observado

En `../cultivation-ui/src`, React y TypeScript consumen ese contrato con TanStack Query. `features/sessions/api.ts` tipa fecha, actividad y minutos como obligatorios. `SessionForm.tsx` restringe minutos a 1–2147483647. `features/cultivations/selectors.ts` agrupa por nombre exacto y deduplica actividades con un conjunto. Un cultivo sin sesiones no aparece por esa vía.

`features/statistics/statistics.ts` cuenta una vez cada ID, descarta fechas posteriores a hoy y duraciones no positivas, suma por semana de lunes a domingo y calcula rachas por días activos. El README de la UI interpreta los minutos como efectivos sin pausas. La API no garantiza que todos los valores históricos tengan ese sentido. `api/client.ts` traduce cualquier 409 al mensaje de duplicado actual. Un conflicto de revisión requerirá un mensaje propio.

**Impacto de RN-01 a RN-08.** Hoy no se distingue una sesión realizada de una prevista, ni el total del efectivo. El selector de constancia usa un conjunto global de fechas con minutos positivos y retrocede por días consecutivos. No conoce planes, vigencia de cultivos ni cierres por zona configurada. Reutilizar el calendario visual es viable. Su cálculo actual no implementa las nuevas reglas.

## 2. Correspondencia con el historial

El contrato admite cultivos de cualquier ámbito. Los ejemplos de esta propuesta son ficticios y no asignan identificadores ni valores a registros personales.

| Información | Compatibilidad actual | Destino en el contrato 1.0 |
|---|---|---|
| Nombre de cultivo y actividad | Directa si caben en 255 y hay una sola actividad | `cultivations[].name`, `sessions[].activities[].name` |
| Descripción, propósito, creación, preferencias, objetivos y compromisos | Sin campos propios | `description`, `purpose`, `createdOn` y listas de texto del cultivo |
| Número y reflexión común a una jornada | Sin agrupación explícita | `days[]` por cultivo, con fecha y número opcionales, enlace `dayId` |
| Fecha de sesión | Directa si se conoce | `date`, independiente de la numeración |
| Inicio, fin, zona, cruce de día | Ausentes | `startedAt`, `endedAt`, `timeZone` |
| Duración informada y tiempo efectivo | `durationInMinutes` contiene un único número sin etiqueta persistida | `totalMinutes` por defecto. Si era efectivo explícito, conservarlo solo como `effectiveMinutes` salvo que también haya un total documentado. |
| Pausas dentro de una sesión y minutos por actividad | Ausentes | `breakMinutes` y `activities[].effectiveMinutes` opcionales |
| Realización | No hay estado. La UI presupone sesiones completadas y admite fechas futuras | `sessions[].status` para distinguir lo realizado de lo previsto |
| Descansos planificados | Sin representación | `plannedRests[]`, con fecha, instantes de alta y eventual cancelación, zona y ámbito |
| Cultivos activos por fecha | Solo hay nombres en sesiones | `cultivations[].activePeriods` y cobertura de catálogo en el respaldo |
| Varias actividades y repeticiones diarias | Una actividad por fila y unicidad del trío | Lista ordenada dentro de una sesión con ID propio |
| Emociones, aprendizajes, reflexión, dificultades, resultados y próximos pasos | Solo caben mezclados en `notes` | `journal` con texto por momento o tema. Preservar `notes` original |
| Ejercicio, lenguaje, dificultad, ayuda 0–4, resolución y conceptos | Sin estructura | Campos opcionales de cada actividad |
| Entrenamiento, disciplina, herramientas y otras particularidades | Sin estructura | `trainingType`, `danceStyle`, `tools`, `attributes` |
| Evolución, patrones, metodologías, preferencias y planes transversales | Sin registro independiente | `entries[]` globales o por cultivo, fechadas cuando proceda |
| Acumulados y cifras en disputa | Sin representación | `references[]`, separadas de hechos y estadísticas |
| Identidad portable, origen y grado de certeza | Ausentes | `id`, `meta.source`, `meta.reference`, `meta.quality` |

Estructurar lo que sirve para enlazar, filtrar, contar o validar. Mantener la voz personal en texto. Por ejemplo, distinguir antes, durante y después permite localizar emociones sin imponer escalas psicológicas. El estado de resolución y la dificultad se dejan como texto hasta conocer el vocabulario real. No extraer etiquetas de las notas antiguas automáticamente.

## 3. Estructura del contrato JSON

JSON permite representar listas y objetos anidados, separar tipos y validar el archivo antes de persistirlo. Encaja con los DTO y Jackson existentes. CSV exigiría varias tablas y claves para reconstruir sesiones. Markdown conserva bien el relato y dificulta validar identidades y tiempos. YAML agrega reglas de interpretación que aquí no aportan una ventaja. JSON por líneas sería una opción si el volumen exigiera procesamiento por flujo. Para un archivo personal conviene un único documento legible.

### 3.1 Sobre y alcance

Un objeto JSON UTF-8, sin comentarios, claves duplicadas ni conversiones de cadenas a números. Nombres en inglés, contenido en el idioma original. `schemaVersion` es la cadena exacta `"1.0"`, independiente de la versión de Spring y de la API REST. Cada lector anuncia las versiones que acepta. Rechazar versiones desconocidas con un mensaje accionable. Una revisión menor puede añadir campos opcionales tras actualizar los lectores. Cambios de significado o de estructura obligatoria requieren versión mayor y conversión explícita.

**Lectura de versiones anteriores (A12).** El esquema de la sección 4 describe el contrato 1.0. Para un historial del borrador anterior con las cinco colecciones originales y la misma etiqueta `1.0`, se admiten las ausencias previstas de campos opcionales. Si incluye identificadores antiguos que no son UUID, aplicar la conversión de la sección 6.1 solo tras reconocer el formato anterior y confirmar su origen. Para otras versiones conocidas, validar primero con el esquema de origen, convertir en memoria los campos con correspondencia documentada y validar el resultado con el esquema actual. Si la versión es desconocida o la correspondencia es ambigua, detener la confirmación e indicar qué debe revisarse.

La vista previa debe identificar la versión de origen, los campos convertidos y las limitaciones de cobertura. Por ejemplo, conservar un efectivo histórico sin deducir el total ni la realización de la sesión. La falta de períodos y planes no acredita descansos. Un respaldo antiguo incompleto puede aportar registros mediante la importación parcial del historial, sin garantizar que se reproduzcan las rachas. Aplicar las restricciones de la sección 6.5 a los datos protegidos. La confirmación del lote sigue siendo atómica.

| `kind` | Contenido | Uso permitido |
|---|---|---|
| `full` | Las cinco colecciones originales del historial aportado, incluso vacías. Referencias internas completas | Incorporar el conjunto disponible. Ausencias nunca eliminan datos locales. |
| `incremental` | Una o más colecciones con al menos un registro en total | Añadir o proponer correcciones. Puede referir IDs ya guardados. Una sesión usa el mismo formato. |
| `selection` | Las cinco colecciones originales para una selección autocontenida con sus dependencias | Portar un subconjunto por cultivo o período. Se incorpora como `full`. |
| `backup` | Las cinco colecciones originales, `plannedRests`, `calendar`, `generatedAt` y `retiredIds`, incluidos los arreglos vacíos | Restaurar el estado lógico completo en un destino vacío mediante operación separada. Para restaurar descansos históricos rige A11b. |

`producer` identifica quién armó el archivo. `generatedAt` es el instante de generación con desplazamiento, opcional salvo en respaldo. No es la fecha de las sesiones ni una prueba de confianza. El usuario elige la operación en la app. El contenido del archivo por sí solo nunca autoriza una restauración.

Las colecciones originales son `cultivations`, `days`, `sessions`, `entries` y `references`. La sexta, `plannedRests`, es opcional salvo en `backup`. Una exportación completa actual la incluye aunque esté vacía. La ausencia en un archivo antiguo significa que no aporta información de planificación. `calendar` solo se acepta en respaldos. Su contenido no puede cambiar el calendario local mediante una importación ordinaria.

### 3.2 Registros y relaciones

- Todo registro de primer nivel exige `id` y `meta`. Usar un UUID en formato textual de 36 caracteres con guiones para `id`, `cultivationId`, `dayId` y cada elemento de `retiredIds`. La unicidad abarca las seis colecciones. Conservar los `Long` locales para la base y las rutas antiguas.
- `cultivations` requiere `name` además del UUID y los metadatos comunes. Puede importarse un cultivo por sí solo en un incremento. Las listas describen el estado actual. Guardar la evolución de los compromisos en entradas fechadas. La sección 3.5 define cómo representar los períodos de actividad. Si faltan en un archivo histórico, la vigencia se considera desconocida.
- `days` representa jornadas, no todos los días del calendario. Una jornada pertenece a un cultivo y tiene al menos número positivo, fecha, bitácora o notas. Puede existir sin sesiones. No crear una por cada fecha ni usar el número como clave. Una sesión pertenece a un solo cultivo y puede enlazar una sola jornada del mismo cultivo. Varias sesiones pueden compartir jornada. Si falta el enlace no se presume.
- `sessions` requiere `cultivationId` y al menos un dato descriptivo de la sesión según el esquema. Si solo se conoce un acumulado, corresponde una referencia. Las actividades son elementos ordenados, sin identidad independiente, editados como conjunto dentro de la sesión. Si se conoce una actividad indicar su nombre. Si se desconoce, omitir la lista y conservar el relato. No inventar una actividad para cumplir una restricción. Usar `status` con `completed` para una práctica realizada y `planned` para una intención. Omitirlo si no se sabe. La fecha por sí sola nunca convierte un plan en práctica realizada.
- `journal` puede pertenecer a jornada o sesión. Las notas complementan cualquier registro y admiten el texto original incluso vacío para preservar datos legados. Los demás textos deben tener contenido. Una narración específica de actividad puede ir en sus `notes`.
- `entries` requiere `topic` y `text`. Sin `cultivationId` su alcance es global. `references` requiere `metric` y `value` entero no negativo. Sin cultivo representa el conjunto y sin límite temporal deja ese extremo sin precisar. Conservar la formulación original en `notes` si importa el alcance. Las cifras no comparables o sin métrica identificable se guardan como texto en una entrada.
- `attributes` admite claves nuevas de actividad con valores simples o listas de texto. Reservarlo para conceptos que no tengan campo propio. Por ejemplo, el nombre de una técnica musical. No duplicar columnas estándar. Los campos desconocidos fuera de esta extensión se informan como errores para evitar perderlos al reexportar.

### 3.3 Procedencia, precisión y ausencias

`meta.source` expresa el origen del registro, por ejemplo `chatgpt`, `manual` o `legacy-api`. `meta.reference` puede ser una etiqueta de conversación o documento aportada por el usuario. Evitar enlaces privados por defecto. Conservar el origen al reexportar. El productor del archivo puede cambiar. La procedencia es declarativa, sin garantía de autenticidad.

`meta.quality` es un mapa opcional de rutas JSON Pointer relativas al registro, fuera de `meta`. Cada ruta debe señalar un valor escalar existente, nunca un ID. Los índices de listas comienzan en cero. Por ejemplo, `/activities/0/helpLevel` identifica la ayuda de la primera actividad. En claves con caracteres especiales se escapa `~` como `~0` y `/` como `~1`.

| Situación | Representación y efecto |
|---|---|
| Valor explícito y preciso | `exact` en su ruta si se conoce su precisión |
| Aproximación expresada por la fuente | `estimated`, con intervalo o matiz original en notas si corresponde |
| Deducción a partir de otros datos | `inferred`, con fundamento en notas. Requiere revisión |
| Hay valor, se desconoce su precisión | Omitir esa ruta. Nunca tratarlo automáticamente como exacto |
| No se conoce el valor | Omitir la propiedad y su ruta. Si se sabe que faltaba o era contradictoria, explicarlo en notas |
| Se conoce que no hubo pausa durante la sesión o ayuda | `0` es un dato explícito en esos campos |

No se admite `null`. La ausencia en una corrección conserva lo existente. Los arreglos de contenido presentes son completos y no vacíos. El borrado de campos, elementos o registros debe ser una acción explícita en la app. No sustituir lo desconocido por ceros, fechas actuales, cadenas vacías o duraciones mínimas.

### 3.4 Tiempo y reglas semánticas

1. Las fechas son días civiles `YYYY-MM-DD`. `startedAt` y `endedAt` llevan fecha completa y hora a precisión de minuto, con segundos opcionales y desplazamiento opcional `Z` o `±HH:MM`. Un valor sin desplazamiento representa hora local. `timeZone` admite un identificador regional de zona IANA verificado por el servidor. No asignar automáticamente la zona del dispositivo. Si solo se sabe una hora sin día, conservarla en notas.
2. Si hay inicio, su fecha local determina la fecha de origen. Si también hay `date`, debe coincidir. Sin inicio usar `date` si existe. El fin por sí solo no fija el día de inicio. Para una sesión nocturna escribir la fecha del día siguiente en el fin. Si la jornada fechada difiere del día de inicio, pedir revisión y preservar la agrupación explícita.
3. Validar calendario y zona, verificar cada desplazamiento contra la zona si se informan ambos. Rechazar horas inexistentes o desplazamientos contradictorios. Una hora ambigua necesita desplazamiento para calcular un intervalo. Con dos instantes inequívocos exigir fin posterior al inicio. Sin información suficiente conservar los valores locales y advertir si el orden o la duración no se pueden comprobar. Nunca sumar 24 horas para corregir un fin dudoso.
4. **Duración de sesión (RN-01).** “Practiqué 30 minutos” se registra como `totalMinutes: 30`. “30 minutos efectivos” se registra como `effectiveMinutes: 30`. Si se informan ambos, preservar ambos. No copiar un único valor en dos campos ni reclasificar un efectivo histórico por defecto. Minutos enteros, total positivo si se informa, pausas y efectivo no negativos. Un total ausente se omite. Para un total cero explícito informar error y conservar la aclaración en notas. En ningún caso activa la fecha.
5. **Cálculo.** `breakMinutes` mide pausas internas. Si se conoce el efectivo declarado, usarlo una sola vez. Si falta y se conocen total y pausas, calcular `totalMinutes − breakMinutes`. Si falta algún operando, dejar el efectivo desconocido. Solo una pausa explícita de cero permite esta resta con cero. Tampoco deducir automáticamente pausas de total y efectivo, ni total de efectivo y pausas. Un plan de descanso diario no aporta minutos.
6. **Procedencia.** Guardar en el archivo los minutos declarados y su `meta.quality`. `meta.source` es el origen por defecto. Cuando los valores procedan de distintas fuentes, usar `minuteSources` con los nombres de los campos informados y sus fuentes. La API de lectura puede devolver `resolvedEffectiveMinutes` y `effectiveOrigin` con `reported`, `calculated` o `unknown`. El cálculo conserva la referencia a los dos operandos y se rehace al editarlos. Para la precisión calculada usar `exact` solo si ambos son exactos, sin clasificar si falta alguna precisión y, en los demás casos, `inferred` si intervino inferencia o `estimated` si intervino estimación. No exportar un resultado calculado como declaración original.
7. **Coherencia.** Rechazar componentes mayores que el total y exigir `totalMinutes = breakMinutes + effectiveMinutes` si se informan los tres. Contrastar total con el intervalo real cuando sea calculable. No inventar un total a partir de horas incompletas. Si el intervalo tiene fracciones de minuto o discrepa por aproximaciones, pedir revisión sin redondear ni sobrescribir. Conservar las cifras incompatibles originales en notas si debe omitirse algún campo. La discrepancia entre datos exactos bloquea la confirmación.
8. Los minutos por actividad son opcionales y pueden ser parciales o solaparse. Advertir si superan el efectivo de sesión. No repartir automáticamente ni derivar el efectivo sumando actividades. Los intervalos de referencias son inclusivos, con `from <= through` cuando ambos existen.

### 3.5 Descansos y vigencia histórica

Un **descanso planificado** es la decisión de reservar una fecha civil. Existe aunque luego haya actividad. Es independiente de la jornada de bitácora y de las pausas de una sesión.

| Campo de `plannedRests[]` | Significado y validación |
|---|---|
| `id`, `meta` | ID estable y origen. Una etiqueta de origen no demuestra cuándo se hizo el plan. |
| `targetDate` | Fecha local reservada, sin hora. |
| `plannedAt` | Instante original de confirmación asignado por el servidor, con segundos y desplazamiento o `Z`. Nunca estimado. |
| `cancelledAt` | Instante opcional de cancelación, con el mismo formato que `plannedAt`. Ausente mientras el plan está vigente. |
| `timeZone` | Zona IANA del calendario vigente al planificar. Preservarla junto con el instante. |
| `scope` | `global` excluye `cultivationId`. `cultivation` exige el ID de un cultivo. |

**Corte temporal (RN-05).** Obtener el instante de un reloj del servidor durante la escritura y convertirlo a la zona configurada. Exigir `fechaLocal(plannedAt, timeZone) ≤ targetDate`. El día termina al comenzar el día civil siguiente en esa zona, incluso si dura 23 o 25 horas. Revalidar al confirmar, aunque la vista previa se haya hecho antes de medianoche. El cliente no elige el instante ni la zona. En el MVP mantener fija la zona del calendario y verificar que sea una zona regional válida. Un cambio futuro requeriría conservar la vigencia de cada zona sin reescribir los días anteriores.

**Cancelación (A11).** Asignar `cancelledAt` una sola vez con el reloj del servidor. Comprobar al confirmar que `plannedAt ≤ cancelledAt` como instantes y que `fechaLocal(cancelledAt, timeZone) ≤ targetDate` en la zona original. Se puede cancelar antes del día objetivo o durante ese día. Desde la medianoche siguiente se rechaza una nueva cancelación. Conservar ID, ámbito, fecha y sello de alta. Un reintento de una cancelación ya registrada devuelve el mismo resultado. El descanso global derivado de RN-08 se recalcula al cancelar los planes individuales que lo sustentan.

**Nueva planificación (A11a).** Crear otro registro con ID propio y un nuevo `plannedAt` del servidor. Validar de nuevo RN-05 al confirmar. Para la misma fecha y ámbito exigir que el plan anterior esté cancelado y que su `cancelledAt` sea anterior o igual al nuevo `plannedAt`. Mantener intactos los registros anteriores. La validación entre registros corresponde al servicio de dominio.

**Calendario de sesiones.** Con un instante inequívoco, convertir el inicio a la zona del calendario para asignar el día de constancia. Con solo fecha local usarla tal cual. Si solo hay hora local con fecha sin zona, respetar el día registrado y señalar la limitación. Conservar siempre el inicio original y su zona. La fecha de origen de 3.4 puede diferir de la fecha del calendario al viajar. Aplicar la misma política a filtros y métricas.

**Cultivos activos en una fecha D.** Usar `activePeriods` con intervalos `[from, until)`, inicio incluido y fin opcional excluido. Un cultivo pertenece al conjunto de D si algún intervalo contiene D. Validar orden, fin posterior al inicio, ausencia de solapamientos y como máximo un intervalo abierto, al final. Archivar o suspender un cultivo cierra el intervalo. La reactivación abre otro. Conservar intervalos cerrados incluso en cultivos archivados. Una pausa del cultivo no equivale a un descanso planificado.

Por ejemplo, con `"activePeriods": [{"from":"2001-03-01","until":"2001-03-05"},{"from":"2001-03-08"}]`, el cultivo cuenta para RN-08 hasta el 4 de marzo inclusive y de nuevo desde el 8. Durante la pausa del 5 al 7, los demás cultivos activos determinan si se cumple RN-08. Se conserva el historial de ambos períodos bajo el mismo ID. Si la racha era de 5 días antes de la pausa, el 8 comienza en cero. Un descanso planificado la mantiene en cero y una sesión válida ese día la lleva a 1.

`calendar.timeZone` identifica la zona del respaldo. `calendar.catalogKnownFrom` indica el primer día desde el que se dispone de un catálogo completo y verificable, incluidas altas y bajas. Omitirlo si se desconoce. No reconstruir períodos a partir de la primera o la última sesión, la fecha de creación o los cultivos activos hoy. Para iniciar la cobertura, revisar el catálogo y registrar desde cuándo es fiable. Antes de esa fecha, o si falta algún intervalo necesario, advertir de cobertura incompleta y no conceder descanso global automático. Un período confirmado que empieza después de D permite excluir ese cultivo de D.

Las altas, suspensiones y reactivaciones ordinarias solo afectan al presente o al futuro. Las correcciones históricas de vigencia requieren evidencia, auditoría y revisión separada del efecto sobre RN-08. En el MVP bloquear cambios que reconstruyan descansos en días cerrados por una importación ordinaria. Mantener la actividad real ya registrada aunque falte evidencia de vigencia y señalar incoherencias para revisión.

## 4. JSON Schema 1.0

Esquema autocontenido según JSON Schema Draft 2020-12. El futuro validador deberá habilitar comprobaciones de formato. Además se aplican las reglas de las secciones 3, 6 y 7, incluidas unicidad por ID, claves duplicadas en el JSON original, integridad entre objetos, calendario, precisión y aritmética. La longitud de nombres también debe comprobarse contra el límite Java y de persistencia antes de guardar. El esquema valida la forma de un plan. La comprobación de RN-05 requiere conocer el reloj, la zona y el origen verificable del dato.

```json
{
  "$schema": "https://json-schema.org/draft/2020-12/schema",
  "title": "Mi Cultivo 1.0",
  "type": "object",
  "additionalProperties": false,
  "required": ["schemaVersion", "kind", "producer"],
  "properties": {
    "schemaVersion": { "const": "1.0" },
    "kind": { "enum": ["full", "incremental", "selection", "backup"] },
    "producer": { "$ref": "#/$defs/text" },
    "generatedAt": { "type": "string", "format": "date-time" },
    "cultivations": { "type": "array", "items": { "$ref": "#/$defs/cultivation" } },
    "days": { "type": "array", "items": { "$ref": "#/$defs/day" } },
    "sessions": { "type": "array", "items": { "$ref": "#/$defs/session" } },
    "entries": { "type": "array", "items": { "$ref": "#/$defs/entry" } },
    "references": { "type": "array", "items": { "$ref": "#/$defs/reference" } },
    "plannedRests": { "type": "array", "items": { "$ref": "#/$defs/plannedRest" } },
    "calendar": { "$ref": "#/$defs/calendar" },
    "retiredIds": { "type": "array", "uniqueItems": true, "items": { "$ref": "#/$defs/id" } }
  },
  "allOf": [
    {
      "if": { "properties": { "kind": { "const": "incremental" } } },
      "then": {
        "anyOf": [
          { "required": ["cultivations"], "properties": { "cultivations": { "type": "array", "minItems": 1 } } },
          { "required": ["days"], "properties": { "days": { "type": "array", "minItems": 1 } } },
          { "required": ["sessions"], "properties": { "sessions": { "type": "array", "minItems": 1 } } },
          { "required": ["entries"], "properties": { "entries": { "type": "array", "minItems": 1 } } },
          { "required": ["references"], "properties": { "references": { "type": "array", "minItems": 1 } } },
          { "required": ["plannedRests"], "properties": { "plannedRests": { "type": "array", "minItems": 1 } } }
        ]
      },
      "else": { "required": ["cultivations", "days", "sessions", "entries", "references"] }
    },
    {
      "if": { "properties": { "kind": { "const": "backup" } } },
      "then": { "required": ["generatedAt", "retiredIds", "calendar", "plannedRests"] },
      "else": { "not": { "anyOf": [{ "required": ["retiredIds"] }, { "required": ["calendar"] }] } }
    }
  ],
  "$defs": {
    "id": { "type": "string", "format": "uuid", "pattern": "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$" },
    "text": { "type": "string", "pattern": "\\S" },
    "name": { "type": "string", "pattern": "\\S", "maxLength": 255 },
    "texts": { "type": "array", "minItems": 1, "items": { "$ref": "#/$defs/text" } },
    "date": { "type": "string", "format": "date", "pattern": "^[0-9]{4}-[0-9]{2}-[0-9]{2}$" },
    "moment": {
      "type": "string",
      "pattern": "^[0-9]{4}-[0-9]{2}-[0-9]{2}T([01][0-9]|2[0-3]):[0-5][0-9](:[0-5][0-9])?(Z|[+-]([01][0-9]|2[0-3]):[0-5][0-9])?$"
    },
    "minutes": { "type": "integer", "minimum": 0, "maximum": 2147483647 },
    "meta": {
      "type": "object",
      "additionalProperties": false,
      "required": ["source"],
      "properties": {
        "source": { "$ref": "#/$defs/text" },
        "reference": { "$ref": "#/$defs/text" },
        "quality": {
          "type": "object",
          "propertyNames": { "pattern": "^/([^~/]|~[01])+(/([^~/]|~[01])+)*$" },
          "additionalProperties": { "enum": ["exact", "estimated", "inferred"] }
        }
      }
    },
    "journal": {
      "type": "object",
      "additionalProperties": false,
      "minProperties": 1,
      "properties": {
        "emotionsBefore": { "$ref": "#/$defs/text" },
        "emotionsDuring": { "$ref": "#/$defs/text" },
        "emotionsAfter": { "$ref": "#/$defs/text" },
        "learnings": { "$ref": "#/$defs/text" },
        "reflection": { "$ref": "#/$defs/text" },
        "difficulties": { "$ref": "#/$defs/text" },
        "results": { "$ref": "#/$defs/text" },
        "nextSteps": { "$ref": "#/$defs/text" }
      }
    },
    "calendar": {
      "type": "object",
      "additionalProperties": false,
      "required": ["timeZone"],
      "properties": {
        "timeZone": { "$ref": "#/$defs/text" },
        "catalogKnownFrom": { "$ref": "#/$defs/date" }
      }
    },
    "activePeriod": {
      "type": "object",
      "additionalProperties": false,
      "required": ["from"],
      "properties": {
        "from": { "$ref": "#/$defs/date" },
        "until": { "$ref": "#/$defs/date" }
      }
    },
    "plannedRest": {
      "type": "object",
      "additionalProperties": false,
      "required": ["id", "meta", "targetDate", "plannedAt", "timeZone", "scope"],
      "properties": {
        "id": { "$ref": "#/$defs/id" },
        "meta": { "$ref": "#/$defs/meta" },
        "targetDate": { "$ref": "#/$defs/date" },
        "plannedAt": {
          "type": "string",
          "format": "date-time",
          "pattern": "T([01][0-9]|2[0-3]):[0-5][0-9]:[0-5][0-9]([.][0-9]+)?(Z|[+-][0-9]{2}:[0-9]{2})$"
        },
        "cancelledAt": { "$ref": "#/$defs/plannedRest/properties/plannedAt" },
        "timeZone": { "$ref": "#/$defs/text" },
        "scope": { "enum": ["global", "cultivation"] },
        "cultivationId": { "$ref": "#/$defs/id" }
      },
      "if": { "properties": { "scope": { "const": "cultivation" } } },
      "then": { "required": ["cultivationId"] },
      "else": { "not": { "required": ["cultivationId"] } }
    },
    "cultivation": {
      "type": "object",
      "additionalProperties": false,
      "required": ["id", "meta", "name"],
      "properties": {
        "id": { "$ref": "#/$defs/id" },
        "meta": { "$ref": "#/$defs/meta" },
        "name": { "$ref": "#/$defs/name" },
        "description": { "$ref": "#/$defs/text" },
        "purpose": { "$ref": "#/$defs/text" },
        "createdOn": { "$ref": "#/$defs/date" },
        "activePeriods": { "type": "array", "minItems": 1, "items": { "$ref": "#/$defs/activePeriod" } },
        "goals": { "$ref": "#/$defs/texts" },
        "preferences": { "$ref": "#/$defs/texts" },
        "commitments": { "$ref": "#/$defs/texts" },
        "notes": { "type": "string" }
      }
    },
    "day": {
      "type": "object",
      "additionalProperties": false,
      "required": ["id", "meta", "cultivationId"],
      "anyOf": [
        { "required": ["number"] }, { "required": ["date"] },
        { "required": ["journal"] }, { "required": ["notes"], "properties": { "notes": { "$ref": "#/$defs/text" } } }
      ],
      "properties": {
        "id": { "$ref": "#/$defs/id" },
        "meta": { "$ref": "#/$defs/meta" },
        "cultivationId": { "$ref": "#/$defs/id" },
        "number": { "type": "integer", "minimum": 1 },
        "date": { "$ref": "#/$defs/date" },
        "journal": { "$ref": "#/$defs/journal" },
        "notes": { "type": "string" }
      }
    },
    "activity": {
      "type": "object",
      "additionalProperties": false,
      "required": ["name"],
      "properties": {
        "name": { "$ref": "#/$defs/name" },
        "type": { "$ref": "#/$defs/text" },
        "effectiveMinutes": { "$ref": "#/$defs/minutes" },
        "exercise": { "$ref": "#/$defs/text" },
        "language": { "$ref": "#/$defs/text" },
        "difficulty": { "$ref": "#/$defs/text" },
        "helpLevel": { "type": "integer", "minimum": 0, "maximum": 4 },
        "resolutionStatus": { "$ref": "#/$defs/text" },
        "concepts": { "$ref": "#/$defs/texts" },
        "trainingType": { "$ref": "#/$defs/text" },
        "danceStyle": { "$ref": "#/$defs/text" },
        "tools": { "$ref": "#/$defs/texts" },
        "attributes": {
          "type": "object",
          "propertyNames": { "pattern": "^[a-zA-Z][a-zA-Z0-9_]{0,63}$" },
          "additionalProperties": {
            "anyOf": [
              { "$ref": "#/$defs/text" }, { "type": "boolean" },
              { "type": "number" }, { "$ref": "#/$defs/texts" }
            ]
          }
        },
        "notes": { "type": "string" }
      }
    },
    "session": {
      "type": "object",
      "additionalProperties": false,
      "required": ["id", "meta", "cultivationId"],
      "anyOf": [
        { "required": ["date"] }, { "required": ["startedAt"] }, { "required": ["endedAt"] },
        { "required": ["activities"] }, { "required": ["journal"] },
        { "required": ["totalMinutes"] }, { "required": ["effectiveMinutes"] },
        { "required": ["notes"], "properties": { "notes": { "$ref": "#/$defs/text" } } }
      ],
      "properties": {
        "id": { "$ref": "#/$defs/id" },
        "meta": { "$ref": "#/$defs/meta" },
        "cultivationId": { "$ref": "#/$defs/id" },
        "dayId": { "$ref": "#/$defs/id" },
        "status": { "enum": ["completed", "planned"] },
        "minuteSources": {
          "type": "object",
          "additionalProperties": false,
          "minProperties": 1,
          "properties": {
            "totalMinutes": { "$ref": "#/$defs/text" },
            "breakMinutes": { "$ref": "#/$defs/text" },
            "effectiveMinutes": { "$ref": "#/$defs/text" }
          }
        },
        "date": { "$ref": "#/$defs/date" },
        "startedAt": { "$ref": "#/$defs/moment" },
        "endedAt": { "$ref": "#/$defs/moment" },
        "timeZone": { "$ref": "#/$defs/text" },
        "totalMinutes": { "type": "integer", "minimum": 1, "maximum": 2147483647 },
        "breakMinutes": { "$ref": "#/$defs/minutes" },
        "effectiveMinutes": { "$ref": "#/$defs/minutes" },
        "activities": { "type": "array", "minItems": 1, "items": { "$ref": "#/$defs/activity" } },
        "journal": { "$ref": "#/$defs/journal" },
        "notes": { "type": "string" }
      }
    },
    "entry": {
      "type": "object",
      "additionalProperties": false,
      "required": ["id", "meta", "topic", "text"],
      "properties": {
        "id": { "$ref": "#/$defs/id" },
        "meta": { "$ref": "#/$defs/meta" },
        "cultivationId": { "$ref": "#/$defs/id" },
        "date": { "$ref": "#/$defs/date" },
        "topic": { "$ref": "#/$defs/text" },
        "text": { "$ref": "#/$defs/text" },
        "notes": { "type": "string" }
      }
    },
    "reference": {
      "type": "object",
      "additionalProperties": false,
      "required": ["id", "meta", "metric", "value"],
      "properties": {
        "id": { "$ref": "#/$defs/id" },
        "meta": { "$ref": "#/$defs/meta" },
        "cultivationId": { "$ref": "#/$defs/id" },
        "from": { "$ref": "#/$defs/date" },
        "through": { "$ref": "#/$defs/date" },
        "metric": { "enum": ["effectiveMinutes", "totalMinutes", "sessionCount", "activeDays"] },
        "value": { "type": "integer", "minimum": 0 },
        "notes": { "type": "string" }
      }
    }
  }
}
```

## 5. Ejemplos de archivos

**Datos de prueba enteramente sintéticos.** Los nombres, fechas, cifras, textos, zonas e IDs siguientes solo ilustran el contrato. No describen la historia del usuario. Cada bloque se guarda por separado.

### 5.1 Historial completo autocontenido

```json
{
  "schemaVersion": "1.0",
  "kind": "full",
  "producer": "example",
  "cultivations": [
    {
      "id": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "meta": { "source": "synthetic" },
      "name": "Laboratorio de ejemplo",
      "description": "Cultivo simulado de pruebas.",
      "purpose": "Ensayar el registro.",
      "goals": ["Comparar dos estrategias."],
      "preferences": ["Ejemplos breves."],
      "commitments": ["Revisar un caso límite."]
    },
    {
      "id": "7229942d-88ad-48df-b566-61f8f3a47c11",
      "meta": { "source": "synthetic" },
      "name": "Taller de ejemplo"
    }
  ],
  "days": [
    {
      "id": "6eb4ae1d-a11e-43b7-bf40-aa9bc7821a3a",
      "meta": { "source": "synthetic" },
      "cultivationId": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "number": 1,
      "date": "2001-02-03",
      "journal": { "reflection": "Dos prácticas independientes." }
    },
    {
      "id": "29577579-8b2e-4861-839f-c4bfcdb297af",
      "meta": { "source": "synthetic" },
      "cultivationId": "7229942d-88ad-48df-b566-61f8f3a47c11",
      "date": "2001-02-04"
    }
  ],
  "sessions": [
    {
      "id": "deec14b3-7638-4b5b-b6a5-650061922955",
      "meta": {
        "source": "synthetic",
        "reference": "example-a",
        "quality": {
          "/date": "exact",
          "/totalMinutes": "exact",
          "/breakMinutes": "exact",
          "/effectiveMinutes": "exact",
          "/activities/0/helpLevel": "exact"
        }
      },
      "cultivationId": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "dayId": "6eb4ae1d-a11e-43b7-bf40-aa9bc7821a3a",
      "status": "completed",
      "date": "2001-02-03",
      "startedAt": "2001-02-03T10:00-03:00",
      "endedAt": "2001-02-03T10:30-03:00",
      "timeZone": "America/Argentina/Buenos_Aires",
      "totalMinutes": 30,
      "breakMinutes": 5,
      "effectiveMinutes": 25,
      "activities": [
        {
          "name": "Ejercicio de prueba",
          "type": "programming",
          "exercise": "Invertir una lista",
          "language": "Java",
          "difficulty": "Inicial",
          "helpLevel": 0,
          "resolutionStatus": "Resuelto",
          "concepts": ["Iteración"],
          "tools": ["Editor"],
          "effectiveMinutes": 20
        },
        { "name": "Revisión", "effectiveMinutes": 5 }
      ],
      "journal": {
        "emotionsBefore": "Curiosidad",
        "emotionsDuring": "Concentración",
        "emotionsAfter": "Calma",
        "learnings": "Probar listas vacías.",
        "difficulties": "Elegir el límite del ciclo.",
        "results": "Ejemplo verificado.",
        "nextSteps": "Comparar enfoques."
      }
    },
    {
      "id": "84a33414-862f-495c-bd51-ac03e2a80e1b",
      "meta": {
        "source": "synthetic",
        "quality": { "/effectiveMinutes": "estimated" }
      },
      "cultivationId": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "dayId": "6eb4ae1d-a11e-43b7-bf40-aa9bc7821a3a",
      "status": "completed",
      "date": "2001-02-03",
      "startedAt": "2001-02-03T23:50-03:00",
      "endedAt": "2001-02-04T00:10-03:00",
      "totalMinutes": 20,
      "effectiveMinutes": 15,
      "activities": [{ "name": "Ejercicio de prueba" }],
      "notes": "El tiempo efectivo es aproximado. Se desconoce el descanso."
    },
    {
      "id": "140cd233-78ff-4494-bd7b-28ec517096d0",
      "status": "completed",
      "meta": {
        "source": "synthetic",
        "quality": { "/date": "inferred" }
      },
      "cultivationId": "7229942d-88ad-48df-b566-61f8f3a47c11",
      "dayId": "29577579-8b2e-4861-839f-c4bfcdb297af",
      "date": "2001-02-04",
      "activities": [
        { "name": "Movilidad", "trainingType": "Suave" },
        { "name": "Secuencia", "danceStyle": "Libre", "attributes": { "tempoBpm": 80 } }
      ],
      "notes": "Fecha deducida de la jornada de prueba. Duración desconocida."
    }
  ],
  "entries": [
    {
      "id": "e83ad785-8608-42bc-b732-a2a979ee08a5",
      "meta": { "source": "synthetic" },
      "topic": "Metodología",
      "text": "Alternar práctica y revisión en este ejemplo."
    }
  ],
  "references": [
    {
      "id": "21bfd22b-43a6-43b5-a010-4516da32e933",
      "meta": { "source": "synthetic", "quality": { "/value": "estimated" } },
      "cultivationId": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "from": "2001-02-03",
      "through": "2001-02-03",
      "metric": "effectiveMinutes",
      "value": 45
    }
  ]
}
```

En destino vacío, tras revisar advertencias y confirmar que las prácticas son distintas, deben quedar **9 registros** de primer nivel. Hay dos cultivos, dos jornadas, tres sesiones, una entrada y una referencia. Para el laboratorio se observan 25 minutos efectivos exactos y 15 estimados. El acumulado calculado de 40 difiere en −5 de la referencia de 45. El cruce de medianoche no añade un segundo día activo. La tercera sesión cuenta como sesión sin duración conocida. El 3 de febrero hay un único día activo global y del laboratorio. El 4, esa sesión carece de total y no activa el día. Se usa el calendario de Buenos Aires solo para estos ejemplos.

### 5.2 Incremental de una sola sesión

Requiere que el cultivo del laboratorio ya exista, por ejemplo tras la carga anterior. Este archivo no vuelve a enviar el catálogo.

```json
{
  "schemaVersion": "1.0",
  "kind": "incremental",
  "producer": "example",
  "sessions": [
    {
      "id": "7a158772-c950-48c9-976f-e5df905bc734",
      "meta": {
        "source": "synthetic",
        "reference": "example-b",
        "quality": { "/date": "exact", "/effectiveMinutes": "exact" }
      },
      "cultivationId": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "status": "completed",
      "date": "2001-02-05",
      "effectiveMinutes": 12,
      "activities": [{ "name": "Lectura", "tools": ["Manual de ejemplo"] }],
      "journal": { "reflection": "Comparar con el ejercicio anterior." }
    }
  ]
}
```

En esa secuencia se espera un alta. Quedan cuatro sesiones en total y 52 minutos efectivos informados para el laboratorio en todo el historial. La referencia del 3 de febrero permanece igual. Repetir este incremento omite una sesión. Si llega primero a un destino vacío se rechaza por falta del cultivo. Para corregir sus minutos se reutiliza el UUID de la sesión de lectura y se revisa la diferencia. Los 12 minutos se identificaron expresamente como efectivos. Al faltar el total, el 5 de febrero no suma un día activo por RN-02.

### 5.3 Incremento con duración genérica y con pausas conocidas

```json
{
  "schemaVersion": "1.0",
  "kind": "incremental",
  "producer": "example",
  "sessions": [
    {
      "id": "457afefe-27d9-490d-9867-4dbea4e7ee0f",
      "meta": { "source": "synthetic", "quality": { "/totalMinutes": "exact" } },
      "cultivationId": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "status": "completed",
      "date": "2001-02-06",
      "totalMinutes": 30
    },
    {
      "id": "47520295-885a-4aa5-b1c1-f0c66efb271c",
      "meta": {
        "source": "synthetic",
        "quality": { "/totalMinutes": "exact", "/breakMinutes": "estimated" }
      },
      "minuteSources": { "breakMinutes": "synthetic-note" },
      "cultivationId": "cd4edd3c-ebb9-4869-8d9c-87089224e0f9",
      "status": "completed",
      "date": "2001-02-06",
      "totalMinutes": 40,
      "breakMinutes": 10
    }
  ]
}
```

Se registran 70 minutos totales en una sola fecha activa. La primera sesión queda sin efectivo conocido. La segunda aporta 30 minutos efectivos calculados de precisión estimada. Mostrar cobertura de una sesión sobre dos para el efectivo. La exportación conserva ambos operandos sin añadir un efectivo declarado.

### 5.4 Respaldo independiente con planes y actividad posterior

Ejemplo sintético de la estructura de un respaldo. Para reproducir los resultados de la tabla se presupone que Mi Cultivo exportó estos datos de prueba y se verificó el respaldo según A11b. Copiar el JSON del documento no acredita su origen.

```json
{
  "schemaVersion": "1.0",
  "kind": "backup",
  "producer": "example",
  "generatedAt": "2001-03-05T12:00:00Z",
  "calendar": {
    "timeZone": "America/Argentina/Buenos_Aires",
    "catalogKnownFrom": "2001-03-01"
  },
  "cultivations": [
    {
      "id": "10c15dee-fe9d-4fca-828c-a6646c2ed7ff",
      "meta": { "source": "synthetic" },
      "name": "Ejemplo A",
      "activePeriods": [{ "from": "2001-03-01" }]
    },
    {
      "id": "15bf1d4a-a654-4054-8cf3-3efa1aba5de5",
      "meta": { "source": "synthetic" },
      "name": "Ejemplo B",
      "activePeriods": [{ "from": "2001-03-01", "until": "2001-03-05" }]
    }
  ],
  "days": [],
  "sessions": [
    {
      "id": "cf77069b-ca64-4333-95d4-b016acd8426e",
      "meta": { "source": "synthetic" },
      "cultivationId": "10c15dee-fe9d-4fca-828c-a6646c2ed7ff",
      "status": "completed",
      "date": "2001-03-01",
      "totalMinutes": 20
    },
    {
      "id": "e94a6381-320e-45cc-9c67-de069d854f9e",
      "meta": { "source": "synthetic" },
      "cultivationId": "10c15dee-fe9d-4fca-828c-a6646c2ed7ff",
      "status": "completed",
      "startedAt": "2001-03-04T14:00-03:00",
      "totalMinutes": 15
    }
  ],
  "plannedRests": [
    {
      "id": "b0afd92a-361d-4f4a-ae51-afda958fa49e",
      "meta": { "source": "synthetic" },
      "targetDate": "2001-03-02",
      "plannedAt": "2001-03-01T20:00:00-03:00",
      "timeZone": "America/Argentina/Buenos_Aires",
      "scope": "global"
    },
    {
      "id": "b4a3b78e-e4d7-48c8-a246-677102f77d86",
      "meta": { "source": "synthetic" },
      "targetDate": "2001-03-03",
      "plannedAt": "2001-03-03T08:00:00-03:00",
      "timeZone": "America/Argentina/Buenos_Aires",
      "scope": "cultivation",
      "cultivationId": "10c15dee-fe9d-4fca-828c-a6646c2ed7ff"
    },
    {
      "id": "254b8682-1329-43d0-b3e4-5d57b370711d",
      "meta": { "source": "synthetic" },
      "targetDate": "2001-03-03",
      "plannedAt": "2001-03-04T02:30:00Z",
      "timeZone": "America/Argentina/Buenos_Aires",
      "scope": "cultivation",
      "cultivationId": "15bf1d4a-a654-4054-8cf3-3efa1aba5de5"
    },
    {
      "id": "09d8ffc2-4866-4644-b53d-1f1f5338aa23",
      "meta": { "source": "synthetic" },
      "targetDate": "2001-03-04",
      "plannedAt": "2001-03-04T09:00:00-03:00",
      "timeZone": "America/Argentina/Buenos_Aires",
      "scope": "cultivation",
      "cultivationId": "10c15dee-fe9d-4fca-828c-a6646c2ed7ff"
    },
    {
      "id": "5bb1195d-2933-4278-beef-36dc63c7df9d",
      "meta": { "source": "synthetic" },
      "targetDate": "2001-03-04",
      "plannedAt": "2001-03-03T16:00:00-03:00",
      "cancelledAt": "2001-03-04T08:15:00-03:00",
      "timeZone": "America/Argentina/Buenos_Aires",
      "scope": "cultivation",
      "cultivationId": "15bf1d4a-a654-4054-8cf3-3efa1aba5de5"
    },
    {
      "id": "717897bd-5a38-4e90-8b85-f1cddffa26ce",
      "meta": { "source": "synthetic" },
      "targetDate": "2001-03-04",
      "plannedAt": "2001-03-04T11:30:00-03:00",
      "timeZone": "America/Argentina/Buenos_Aires",
      "scope": "cultivation",
      "cultivationId": "15bf1d4a-a654-4054-8cf3-3efa1aba5de5"
    }
  ],
  "entries": [],
  "references": [],
  "retiredIds": []
}
```

El instante del plan de B para el día 3 corresponde al 3 de marzo a las 23:30 locales. El calendario de B todavía incluye el día 3 aunque ya esté archivado al exportar. Con A9 aprobada, el descanso global del día 2 conserva la racha de A en uno y la de B en cero. La tabla muestra las rachas al cierre de cada día.

| Marzo de 2001 | Estado global | Racha global | A | B |
|---|---|---:|---|---|
| 1 | Activo | 1 | Activo, racha 1 | Inactivo, racha 0 |
| 2 | Descanso global explícito | 1 | Descanso global, racha 1 | Descanso global, racha 0 |
| 3 | Descanso por los dos planes individuales | 1 | Descanso, racha 1 | Descanso, racha 0 |
| 4 | Activo | 2 | Activo, racha 2. Se conserva su plan | Descanso por el nuevo plan, racha 0 |

Hay dos fechas activas globales y seis planes originales. El día 3, RN-08 se aplica sin almacenar un plan global adicional. El día 4, B canceló su primer plan a las 08:15 y volvió a planificar a las 11:30. Solo el segundo plan protege su racha. Ambos registros se conservan. La actividad de A prevaleció sobre su propio plan sin cancelarlo y activó el día global.

**Verificación documental.** El servicio de lenguaje JSON de VS Code aceptó los cuatro ejemplos contra el esquema adjunto, incluido el respaldo independiente. También aceptó un historial con UUID y sin estados. Detectó variantes inválidas con ámbito incoherente, sello sin desplazamiento, zona ausente y estado desconocido. La verificación del esquema no acredita el origen de un plan ni sustituye las pruebas de dominio de la sección 11.

## 6. Importación, identidad y conflictos

### 6.1 Identificar antes de comparar

La app asigna una sola vez un UUID a cada alta local y registro migrado. Usar UUID v4 para registros nuevos. Al importar, respetar el UUID recibido. Conservar un índice descargable de UUID, nombres de cultivo y referencias mínimas de sesiones ya aceptadas. En futuras conversaciones entregar solo el subconjunto necesario de ese índice. No depender de que ChatGPT recuerde el archivo anterior.

**Identificadores de versiones anteriores (A12).** Para convertir claves antiguas, generar un UUID v5 reproducible usando un espacio de nombres estable por origen confirmado y, como nombre, la combinación inequívoca del tipo de registro y la clave original. Usar el mismo origen en todas las entregas de ese historial. Convertir también las referencias antes de validar el nuevo esquema y mostrar la correspondencia en la vista previa. Si no hay clave estable u origen reconocible, pedir asociación explícita y conservar la copia convertida. Nunca asignar un UUID nuevo en cada reintento ni reinterpretar un UUID mal formado de un archivo actual como clave antigua.

El ID identifica al registro a través de archivos y productores. Ni el nombre, ni el número de jornada, ni la posición en la lista, ni la fecha, ni una huella de contenido identifican a una persona o sesión de forma fiable. El ID tampoco autoriza cambios. Comparar los UUID por valor y exportarlos en minúsculas. Rechazar duplicados en el lote aunque solo difiera el uso de mayúsculas. No reutilizarlos aunque se borre una sesión.

**Asociación de cultivos.** Antes de extraer el historial, exportar el catálogo disponible. Si ya existe el cultivo, reutilizar su ID. Si llega un ID nuevo con un nombre coincidente o parecido, ofrecer vincular o crear otro cultivo. Usar espacios y mayúsculas normalizados solo para sugerir candidatos. Para vincular, corregir el ID y todas sus referencias en la copia de trabajo del archivo, mostrar el resultado, descargarla y volver a previsualizar. Si el cultivo ya está descrito en el archivo, comparar sus campos con el destino. En un incremental se puede omitir el objeto del cultivo existente. Evitar mantener dos IDs para el mismo registro. Al repetir un original sin corregir se vuelve a pedir asociación, sin alta automática.

### 6.2 Decisiones por registro

Primero aplicar las restricciones de la sección 6.5 a los planes y al calendario. Las decisiones genéricas de alta, vinculación y actualización solo se ofrecen para registros y campos editables. Aplicar estas reglas en orden, tanto sobre el archivo como contra lo persistido. Comparar los valores tipados, incluidos procedencia, precisión y notas. Ignorar el orden de claves JSON, el formato del archivo y el sobre al comparar registros. Conservar espacios de textos, orden de listas y la diferencia entre ausencia y valor explícito.

| Situación | Resultado de la vista previa | Efecto permitido |
|---|---|---|
| ID repetido dentro del archivo, tipo incorrecto, vínculo inválido o dato imposible | Rechazado con ruta | Corregir y repetir. Nunca elegir la última aparición. |
| ID retirado por borrado local | Conflicto de baja | Mantener la baja. La reactivación deliberada queda fuera del importador inicial. |
| ID conocido, propuesta sin cambios | Omitido por igualdad | Ninguna escritura, incluso si cambió el productor o el nombre del archivo. |
| ID conocido, diferencias en uno o más campos | Conflicto con valor local y propuesta | Conservar local, aceptar los cambios revisados o corregir el archivo y volver a validar. |
| ID nuevo con posible equivalente | Posible duplicado | Vincular al ID canónico, omitir o confirmar que es otro registro. |
| ID nuevo, válido y sin indicios de duplicado | Alta propuesta | Crear una vez tras confirmar. |

Ante IDs distintos, buscar candidatos dentro del lote y en la base. Para sesiones comparar cultivo resuelto, fecha local, actividades, horarios y minutos disponibles. Una coincidencia del antiguo trío merece revisión, aunque los horarios difieran. Si falta la fecha, usar referencias de origen o jornada y advertir de la menor fiabilidad. Para jornadas comparar cultivo, fecha y número. Para entradas y referencias comparar ámbito, fecha o intervalo y contenido. Una coincidencia aproximada nunca fusiona por sí sola.

**Correcciones.** Cada registro recibido debe cumplir su esquema mínimo. Para un ID existente construir la propuesta sobre el dato actual. Combinar propiedades de objetos, conservar las omitidas y tratar cada lista enviada como reemplazo completo. Mostrar también los elementos que desaparecerían. Si cambia un valor, retirar su precisión anterior salvo que se reafirme. Si cambia una lista, renovar todas sus rutas de precisión por índice. Validar el resultado combinado, incluidos vínculos anteriores y dependientes. No cambiar de tipo, reasignar relaciones ni sustituir la procedencia sin identificar explícitamente el cambio en la revisión. Si el usuario quiere conservar solo parte del cambio, puede corregir la copia y repetir la vista previa. Al corregir minutos, revisar también su fuente específica. No arrastrar la procedencia de un valor sustituido. Rechazar claves de `minuteSources` sin su magnitud correspondiente. Mostrar antes de confirmar cualquier cambio de estado diario o racha que resulte de corregir la sesión.

Por ejemplo, si se editaron las notas en la app y vuelve el archivo original, la diferencia queda bloqueada. Si el nuevo archivo omite las notas, se conservan. Si se acepta una corrección de minutos, repetir la corrección idéntica no cambia nada. Un archivo antiguo que revierta esos minutos vuelve a producir conflicto. No hace falta guardar una copia de cada versión entrante para garantizar esta protección.

**Garantía de idempotencia.** Repetir un archivo aceptado con los mismos IDs y sin cambios posteriores no genera altas, duplicados ni actualizaciones. Las omisiones elegidas manualmente pueden volver a solicitar decisión. Si otra extracción inventa IDs diferentes, solo hay detección asistida. Conviene conservar el archivo aceptado y el índice de IDs. Para datos incompletos no existe una deduplicación infalible por semejanza.

### 6.3 Secuencia operativa

1. **Preparar.** Inventariar los registros locales y respaldarlos antes de la primera carga. Revisar los nombres de los cultivos. Extraer el historial disponible en un archivo o en lotes manejables. Una sesión individual sigue exactamente el mismo camino.
2. **Validar sin escribir.** Comprobar tamaño, profundidad, UTF-8, sintaxis, claves repetidas, versión y esquema. Aplicar la compatibilidad de la sección 3.1 antes de comparar los registros. Resolver IDs con independencia del orden, validar fechas, minutos, precisiones, duplicados y referencias. Para `full`, `selection` y `backup` exigir cierre interno. Solo `incremental` puede depender de datos locales. Un registro omitido no satisface una dependencia si no existe en destino.
3. **Previsualizar.** Mostrar altas, omisiones, conflictos, rechazos, avisos y diferencia prevista en estadísticas. Incluir ubicación por ruta e ID. Ninguna escritura en tablas de negocio o de control. Pedir una decisión explícita para cada conflicto y aceptación de advertencias relevantes.
4. **Confirmar.** Reenviar archivo, decisiones y huella de la vista previa. Recalcular el plan en una única transacción, comprobar la misma versión de los datos locales y proteger escrituras concurrentes. Si cambió el archivo, una fila, una relación o el conjunto de candidatos, invalidar la vista previa y responder 409. Una huella liga la revisión al contenido y al estado leído. No sustituye la validación ni funciona como identidad. Incluir en la comprobación el día civil vigente, los planes, la zona y los períodos de actividad relevantes.
5. **Aplicar y verificar.** Resolver padres antes de dependientes, hacer `flush` y confirmar el conjunto. Ante rechazo, conflicto sin resolver o error de persistencia, revertir todo. Informar resultados efectivos solo tras la confirmación. Si se perdió la respuesta, repetir la vista previa con el mismo archivo es seguro.

**Atomicidad del MVP.** La unidad es el archivo confirmado. Una omisión explícita y válida forma parte del plan y no equivale a ignorar errores. Para un historial grande, dividir por cultivo o período con dependencias incluidas o cargadas antes. Cada lote tendrá reporte propio. Una importación parcial automática complicaría los vínculos y la recuperación. Evaluarla solo si el volumen lo justifica.

### 6.4 API y reporte de importación

Las rutas del MVP son independientes de la versión del archivo. `POST /api/imports/preview` recibe el documento. `POST /api/imports/confirm` recibe el mismo documento, la huella y decisiones por ID. Para restaurar usar una operación explícita separada con su propia previsualización. La descarga de selecciones se realiza mediante `GET /api/exports` con los [filtros de la fase 4](README.md).

- Vista previa procesable con 200, `canConfirm`, `previewHash`, recuentos propuestos y lista de incidencias. Por elemento incluir `collection`, `id` cuando se conozca, `path`, `action`, `code` y `message`. Un nivel de ayuda fuera de rango en la primera actividad de la primera sesión se señala en `/sessions/0/activities/0/helpLevel`.
- Confirmación con `committed`, contadores totales y por colección de `imported`, `updated`, `skipped`, `rejected` y `conflicts`. Un único resultado principal por registro, advertencias aparte. Las actividades no inflan el número de sesiones. Si hubo reversión, altas y actualizaciones efectivas son cero. Distinguir las operaciones válidas pendientes como `notApplied`.
- Reutilizar `ProblemDetail` para errores de petición. Usar 400 para sintaxis, versión o estructura ilegible, 413 para tamaño excesivo, 409 para estado o decisiones obsoletas y 422 al intentar confirmar datos inválidos. Incluir las rutas de validación que se puedan obtener sin registrar contenido íntimo. Los errores internos no deben exponer trazas o textos del archivo.

### 6.5 Evitar descansos retroactivos

El esquema puede distinguir un plan global de uno individual, pero un JSON editable permite escribir cualquier instante. Tampoco prueban el momento real el nombre del archivo, `generatedAt`, una huella enviada junto al archivo o el valor `producer`. El MVP aplica estas reglas.

| Vía de entrada | Regla de tratamiento |
|---|---|
| Planificación local | Confirmación explícita para hoy o una fecha futura. El servidor aporta ID, instante y zona. Verificar el ámbito y, para un cultivo, que esté activo en la fecha objetivo. |
| Archivo ordinario con plan idéntico ya registrado | Omitir por igualdad, incluso si el día ya pasó. No reemplazar su sello original. |
| Archivo ordinario con plan nuevo | Impedir el alta directa. Si el día sigue abierto o es futuro, ofrecer crear un plan independiente en la app con la hora real de confirmación. Si ya cerró, rechazar con `RETROACTIVE_REST`. |
| Cambio de fecha, ámbito, cultivo, sello o zona de un plan existente | Rechazar con `IMMUTABLE_REST`. Los planes no pasan por la actualización genérica. Conservar el plan original. Volver a planificar requiere una nueva alta local tras la cancelación. |
| Archivo ordinario que agrega, modifica u omite una cancelación existente para reactivar un plan | Bloquear el cambio. Solo la operación local de cancelación puede añadir el sello. Reimportar un archivo anterior nunca reactiva el plan. |
| Cambios de `activePeriods` o del calendario por archivo ordinario | Omitir períodos idénticos. Bloquear diferencias y altas de intervalos no verificadas, incluidas las que excluirían un cultivo para forzar RN-08. Gestionar la vigencia en la app. |
| Respaldo generado por Mi Cultivo con origen e integridad verificados (A11b) | Restaurar en vacío los planes y períodos originales tras verificar el respaldo por un medio independiente. Validar `plannedAt ≤ generatedAt` y, cuando corresponda, `plannedAt ≤ cancelledAt ≤ generatedAt`, los límites locales de RN-05 y A11, la zona, el ámbito, las referencias y la secuencia de altas y cancelaciones de A11a. Admitir varios registros para una fecha y ámbito solo si sus vigencias no se solapan. |
| Archivo de otra fuente, sin evidencia, manipulado o con fechas incompatibles | Bloquear la restauración sin aplicar cambios. Ofrecer una copia para importación ordinaria que excluya los datos protegidos y deje constancia de las exclusiones. |

**Método del MVP para A11b.** Al exportar, Mi Cultivo calcula una huella de los bytes finales del respaldo y la registra en un archivo de confianza separado, protegido contra modificaciones e independiente de la base que se va a restaurar. Conservar una copia protegida de ese registro para recuperar la evidencia tras cambiar de dispositivo. Al restaurar, comparar la huella del archivo recibido con la referencia genuina y verificar de nuevo el mismo contenido al confirmar. Si falta la referencia, no se puede acreditar su procedencia o hay una discrepancia, bloquear la restauración. Una huella adjunta a un JSON de origen desconocido no demuestra que Mi Cultivo lo haya generado. Una firma verificable con una clave de confianza previa queda como alternativa futura.

Un rechazo bloquea el lote. Para rescatar el resto, preparar una copia sin los elementos rechazados, revisarla y volver a previsualizar. Un relato histórico de descanso puede conservarse como entrada de bitácora sin efecto sobre la racha. Una sesión real incorporada tarde sí puede cambiar el estado de su fecha. Recalcularlo sin inventar, trasladar ni borrar planes. Si se corrige o elimina la última sesión válida, volver a evaluar solo los planes que sigan vigentes para esa fecha.

## 7. Estadísticas, constancia y conciliación

### 7.1 Evaluación diaria

Para cada fecha civil D y ámbito (global o un cultivo), evaluar las sesiones guardadas de ese ámbito y los planes válidos sin `cancelledAt`. En el ámbito global intervienen todas las prácticas realizadas del día. El catálogo histórico determina qué cultivos deben tener plan para RN-08. Nunca sustituir ese catálogo por el conjunto de cultivos con sesiones ese día.

| Orden | Condición | Estado y efecto |
|---|---|---|
| 1 | Al menos una sesión `completed` en D con `totalMinutes > 0` | `active`. Sumar un día activo y uno a la racha, aunque coincidan varios planes, prácticas o cultivos. |
| 2 | Sin actividad válida en ese ámbito y con plan global o, al evaluar un cultivo, con plan propio | `plannedRest`. Mantener ambos contadores una sola vez aunque coincidan ambos planes. |
| 3 | Solo para el ámbito global, sin actividad ni plan global, catálogo fiable, al menos un cultivo activo en D y plan individual para cada uno | `plannedRest` por RN-08. Mantener ambos contadores sin crear otro plan. |
| 4 | Ninguna condición anterior al cierre del día | `inactive`. Reiniciar la racha en cero. El total histórico de días activos se conserva. |

Mientras hoy siga abierto y aún no haya actividad o plan, mostrar «en curso» y conservar la racha de ayer. Es una presentación provisional, sin crear un cuarto estado definitivo. El futuro solo muestra planificación. No acumula progreso ni rompe rachas. Los descansos consecutivos conservan el valor previo, incluido cero. Para calcular una racha al inicio de un rango, recuperar el valor anterior o retroceder hasta el último día inactivo. Para una racha individual, detener el cálculo al inicio del período de actividad vigente en la fecha consultada. Partir de cero antes de evaluar su primer día. El límite visual de 14 días no limita la racha.

- **Realización y duración.** Un registro futuro, previsto o de realización desconocida no genera progreso. Pedir revisión de fechas futuras marcadas como realizadas. Una sesión realizada con total positivo y efectivo cero o desconocido sí activa el día. Un efectivo positivo sin total no lo activa. Mantener la precisión visible, sin imponer a RN-02 una exigencia adicional de exactitud.
- **Ámbitos (A9 aprobada).** Si hay un plan global y solo A realiza una práctica válida, A y el conjunto suman un día activo. B conserva su racha por el mismo plan global, aunque no tenga plan individual. Evaluar cada ámbito por separado a partir del plan original. No crear copias individuales ni cancelar el plan al registrar actividad.
- **Vigencia (A10 y A10a).** Al pausar un cultivo, se conserva su historial y se lo excluye del conjunto activo durante la pausa. Al reactivarlo vuelve a participar en RN-08 con una nueva racha individual que parte de cero. Mostrar «en pausa» entre períodos.
- **Cobertura (A10b).** Sin un conjunto completo y no vacío de cultivos activos, omitir el paso 3. Si tampoco hubo actividad válida ni plan global explícito, el día global queda inactivo al cierre.
- **Cancelaciones (A11).** Recalcular el día global y los cultivos afectados. Cancelar el plan global conserva los individuales y viceversa. Si siguen cubiertos todos los cultivos activos, aplicar RN-08. La actividad siempre prevalece. Si no queda actividad ni descanso aplicable, la racha se rompe al cierre del día, nunca al pulsar «Cancelar».
- **Trazabilidad.** Calcular el estado al consultar. Devolver también la causa, IDs de planes coincidentes y sesiones que determinaron el resultado. Si gana la actividad, seguir mostrando «descanso previsto, hubo actividad». No almacenar una copia del descanso global derivado ni un indicador mutable de plan consumido. Recalcular desde la fecha afectada tras una corrección.

### 7.2 Indicadores

Usar una lectura consistente de sesiones persistidas y únicas. Distinguir el inventario de registros del progreso de sesiones realizadas hasta hoy. La vista previa puede simular el resultado. Agrupar por ID de cultivo. Nunca sumar jornadas, planes, actividades, referencias ni entradas como sesiones.

| Indicador | Regla de cálculo |
|---|---|
| Sesiones | Contar cada ID una vez, incluso si falta su duración. Mostrar aparte las sin fecha para todo el historial. |
| Minutos efectivos | Sumar una vez por sesión el efectivo informado o, en su ausencia, el calculable. Mostrar origen, precisión y cobertura. |
| Total y pausas | Sumar cada magnitud disponible con su propia cobertura. No restar totales de conjuntos distintos para estimar el efectivo. |
| Días activos y racha | Aplicar 7.1 una vez por fecha y ámbito. No sumar entre sí los días activos de varios cultivos para obtener el global. Mantener la semana lunes–domingo. |
| Períodos y actividades | Excluir sesiones sin día de los rangos fechados. Mostrar fechas dudosas como tales. Por actividad contar participaciones y minutos atribuidos explícitamente, sin repetir la duración de la sesión. |

Un total informado incluye valores con distinta precisión. Mostrar el desglose y permitir una lectura estricta solo con datos exactos. Para legados mantener los minutos visibles bajo `legacy-api` sin atribuir exactitud. Si una sesión carece de efectivo, contabilizar su existencia y mostrar “tiempo efectivo desconocido”. No convertir una suma sin observaciones en un cero medido. Diferenciar el historial completo de la vista de progreso hasta hoy. Mostrar por separado cuántas sesiones realizadas carecen de total y, por tanto, no pueden acreditar constancia. Un historial con menor cobertura puede producir una racha menor que la UI anterior.

Para cada referencia comparar la misma métrica, cultivo, período y política temporal. Informar **diferencia = calculado − declarado**, cobertura, registros dudosos y faltantes. Si un extremo del período o la semántica de la cifra es incierto, mostrarla como pendiente de conciliación. Si el propio acumulado es estimado, conservar esa indicación. Investigar sesiones omitidas, solapamientos, dobles registros y pausas antes de aceptar una corrección. Nunca crear sesiones de ajuste ni repartir una diferencia entre sesiones.

## 8. Exportación y restauración

Usar el mismo vocabulario en ambas direcciones. Exportar desde una lectura coherente, conservar IDs, enlaces, contenido libre, precisión, origen, extensiones y orden de actividades. Generar las colecciones en orden estable por ID para facilitar comparación. Nunca reemplazar el origen por el nombre del exportador.

| Caso | Selección y tratamiento |
|---|---|
| Respaldo completo | `backup` con todos los cultivos, incluidos los que aún no tengan sesiones, sus períodos, calendario y cobertura, todos los planes con sus cancelaciones y cualquier actividad posterior, jornadas, sesiones, entradas, referencias e IDs retirados. Incluir registros incompletos o futuros. |
| Cultivo específico | `selection` con su ficha, períodos y planes individuales. Ofrecer incluir los planes globales aplicables para reproducir su racha y advertir si se omiten. Conservar el ámbito original. Excluir registros de otros cultivos. Una selección individual no permite reconstruir por sí sola RN-08. |
| Rango de fechas | `selection` por día de inicio en el calendario de constancia, con ambos límites incluidos, aunque el fin cruce medianoche. Seleccionar planes por `targetDate`, aunque se hayan creado antes del rango. Incluir cultivos y jornadas referidos aunque estén fuera del rango, jornadas independientes y entradas fechadas dentro de él. Referencias solo si su período está contenido. Informar lo omitido por falta de fecha y ofrecer incluirlo aparte. |
| Cambios desde una exportación | `incremental` con registros nuevos o modificados y padres necesarios. Incluir correcciones sobre fechas antiguas. Exportar planes que se hayan creado o cancelado desde el último corte y períodos modificados como información protegida sujeta a 6.5. El filtro de fecha de actividad no sirve como cursor de cambios. |
| Contexto para ChatGPT | Preferir resumen Markdown con período, métricas, cobertura y extractos seleccionados. Para preparar correcciones usar IDs y registros seleccionados en JSON. Revisar notas, emociones y referencias antes de compartir. |
| Restauración | Solo `backup` generado por Mi Cultivo y verificado según A11b, operación deliberada, validación integral, destino vacío y comprobación posterior. Para combinar con datos existentes usar la importación normal de una selección revisada. |

**Exportación incremental por fases.** Al principio se puede exportar manualmente una sesión o conjunto elegido como incremento con sus IDs. Para automatizarlo, añadir una revisión monotónica de cambios confirmados en todas las escrituras, también las manuales. Capturar un límite superior consistente, exportar el intervalo posterior al último cursor hasta ese límite inclusive y devolver el siguiente cursor como metadato de la descarga. Conservar el cursor anterior hasta verificar el archivo. Si falta continuidad o se restauró la base, iniciar una nueva línea de respaldo completo. El formato 1.0 no propaga eliminaciones por incremento. Señalar si hubo bajas y exigir un respaldo nuevo para reconstruir el estado exacto. Una sincronización bidireccional necesitaría reglas adicionales.

**Comprobación de destino vacío (A1a).** Pueden existir las tablas y los metadatos técnicos de la aplicación. Bloquear la restauración si hay datos personales, incluso un cultivo sin sesiones, planes cancelados, configuración personal del calendario o IDs retirados. Comprobar el destino en la vista previa y volver a comprobarlo dentro de la transacción de confirmación, protegiendo la operación frente a escrituras concurrentes. Si hay datos, devolver 409 con `RESTORE_TARGET_NOT_EMPTY` sin borrar ni sobrescribir registros.

**Restauración verificable.** Aplicar primero la verificación independiente de 6.5. Verificar los enlaces y comprobar que ningún ID retirado esté activo. Restaurar primero el calendario, cultivos y períodos, después planes, jornadas, sesiones, entradas, referencias y reservas de IDs. Preservar incluso los registros similares con IDs distintos ya aceptados. Regenerar las PK internas si procede. Reexportar y comparar contenido por ID, relaciones, textos, precisión, actividades, reservas, recuentos, totales y estados por ámbito para el mismo corte temporal. Ignorar solo el sobre técnico, el orden de claves y el orden de colecciones independientes. Si falla la comparación, mantener la base anterior y descartar el destino de prueba. Antes de sustituir un entorno con datos, respaldarlo y verificar la restauración en otro destino.

El respaldo lógico cubre los datos personales definidos por el contrato y la protección frente a reimportar bajas. No conserva rutas antiguas por ID numérico, configuración del servidor, preferencias visuales locales, auditoría técnica ni conversaciones externas que nunca se entregaron. Incluir en la UI una advertencia sobre esos límites. Conservar copias privadas separadas y comprobar periódicamente que se puedan leer.

**Formatos derivados.** Markdown para bitácora y CSV para análisis con una fila por sesión y, si hace falta, otro archivo por actividad con ID de sesión y posición. Dejar celdas desconocidas vacías y conservar columnas de precisión. Escapar campos y neutralizar fórmulas para hojas de cálculo. Etiquetarlos como vistas derivadas. Un resumen redactado o anonimizado no es apto para restaurar ni corregir automáticamente el original.

## 9. Cambios mínimos por componente

### Backend y base de datos

Continuar con Java 21, Spring Boot, Maven, JPA, H2, controladores REST, DTO, validación, servicios transaccionales e inyección por constructor. Incorporar DTO de intercambio separados de `CreateSessionRequest` y `PatchSessionRequest`. Compartir la validación de dominio entre edición e importación. Separar lectura y validación del archivo, preparación del plan y aplicación transaccional. Reutilizar el mismo plan en vista previa y confirmación. Evaluar un validador compatible con el esquema durante la primera fase técnica. Jackson y las restricciones de los DTO actuales por sí solos no comprueban este documento.

| Área | Cambio previsto |
|---|---|
| Identidad | Conservar PK locales. Asignar un UUID público único por registro. Un registro mínimo de IDs con tipo y estado activo o retirado permite garantizar unicidad global y recordar bajas sin guardar textos eliminados. |
| Cultivos y jornadas | Persistir cada cultivo con su propio UUID, aunque no tenga sesiones. Crear jornadas con FK a cultivo. Enlazar cada sesión al cultivo y, opcionalmente, a una jornada del mismo cultivo. Eliminar sesiones nunca elimina su cultivo. |
| Sesiones | Evolucionar `CultivationSession`. Conservar fecha, notas y valor original legado durante la migración. Incorporar estado, total, pausas y efectivo declarado como campos opcionales diferenciados, procedencia, precisión, horarios, desplazamientos y zona. Evitar duplicar el efectivo calculado en otra columna. |
| Calendario y vigencia | Una configuración local con zona y cobertura. Tabla de períodos con FK a cultivo, inicio y fin opcional. Validar intervalos en la transacción. Conservar el cultivo y sus vínculos al archivarlo. |
| Planes | Tabla `planned_rest` con ID, fecha objetivo, instante de planificación y campo opcional `cancelled_at`, zona original, ámbito, FK de cultivo opcional y origen. Dejar el campo vacío para planes sin cancelación. Validar el orden temporal, el ámbito y la FK. Impedir borrado en cascada al retirar un cultivo. |
| Actividades | Colección ordenada dependiente de sesión, por ejemplo con `@ElementCollection` y orden persistido. Guardar nombre, tipo, minutos y detalles. No crear un catálogo universal ni tablas por disciplina. |
| Datos narrativos | Entradas independientes y referencias con ámbito opcional. Columnas para datos consultados y conciliados. Para bitácora, metadatos y detalles poco consultados, considerar JSON validado en texto largo mediante mapeo tipado. Evitar copias divergentes de un mismo campo y conservar `notes` intacto. |
| Concurrencia | Versión optimista en registros editables, incluida la modificación de colecciones. Para el uso personal, serializar la confirmación con las demás escrituras durante la comprobación final. Probar altas concurrentes y proteger la unicidad en la base. |

**Unicidad de planes.** Como máximo un plan vigente por fecha y ámbito concreto. Usar una clave de ámbito no nula generada a partir de `global` o del prefijo `cultivation:` más ID estable y garantizar unicidad por fecha y ámbito entre planes vigentes. Conservar los cancelados fuera de esa restricción y asignar un nuevo ID a cada alta. Evitar que una FK nula permita duplicados globales. Bajo concurrencia, un reintento de la misma operación debe devolver el plan original sin cambiar el instante. Probar el comportamiento en H2. Usar un reloj inyectado por constructor en los servicios de planificación y constancia para poder probar el corte civil.

**Migración futura.** Ensayar primero sobre una copia, inventariar esquema y filas, verificar respaldo y acordar el mapeo de nombres. Crear estructuras nuevas, asignar UUID estables una sola vez y producir un cultivo por nombre exacto como punto de partida. Revisar variantes sin fusionarlas automáticamente. Convertir cada fila en una sesión con una actividad y conservar valores, notas e ID local. No deducir jornadas, zona, pausas ni horas. Marcar origen `legacy-api`. Comparar fila por fila y por totales antes del cambio de lectura. Retirar la restricción antigua y columnas redundantes solo tras verificar la transición. Reemplazar la unicidad del trío por un índice de búsqueda no único y la identidad pública. No confiar en `ddl-auto=update` para renombrar, separar datos o quitar restricciones. Preparar una migración versionada y ensayar la recuperación desde copia antes del primer cambio.

**Tratamiento del legado bajo RN-01.** Conservar `durationInMinutes` y su evidencia durante la conciliación. Primero identificar filas o lotes que ya se registraron como efectivos, por ejemplo los adscritos al flujo de la UI documentado como tiempo efectivo. Mantenerlos en `effectiveMinutes`, incluso si falta el total. No cambiar su interpretación para conservar una racha. En las demás duraciones genéricas aplicar el valor por defecto `totalMinutes`. Si la fuente es dudosa y puede tratarse de un efectivo anterior, separar para revisión antes de migrar. No asumir que todas las filas de la API tienen el mismo origen. Acreditar `completed` solo cuando el historial respalde la realización. Dejar sin clasificar las dudosas. No generar pausas cero, planes diarios ni intervalos históricos para rellenar vacíos.

Ensayar el antes y después por ID, procedencia y suma de cada magnitud compatible. Informar cambios de cobertura, días activos y rachas antes del corte. Mantener una copia recuperable hasta verificar los resultados. El esquema nuevo puede admitir sesiones incompletas sin relajar las validaciones del DTO antiguo durante la transición.

**Compatibilidad.** Conservar los cinco endpoints y sus pruebas durante la transición. Introducir lectura y edición enriquecidas en `/api/v2/sessions`. Migrar y verificar la UI, avisar a los consumidores y retirar la versión antigua antes de habilitar la importación de registros incompatibles con ella. No truncar listas de actividades ni ocultar registros incompletos. Sustituir la prueba de 409 por repetición del trío en la nueva API por pruebas que distingan sesiones legítimas con UUID diferentes de conflictos reales de identidad.

### API REST del MVP

| Operación | Contrato y garantías |
|---|---|
| Alta y edición de `/api/v2/sessions` | Aceptar los tres tiempos opcionales, estado, origen y precisión. Mostrar total por defecto en la nueva captura. Validar RN-01 y distinguir el efectivo declarado del resuelto al leer. El DTO del archivo no incluye resultados calculados. |
| `POST /api/v2/planned-rests` | Recibir solo `targetDate`, `scope` y, si procede, `cultivationId`. Rechazar campos de reloj o zona suministrados por el cliente. Devolver 201 con el plan sellado o 200 con el existente para un reintento idéntico. Usar una clave de idempotencia por operación en el encabezado `Idempotency-Key`. Un reintento de la operación original devuelve su plan aunque esté cancelado. Una nueva planificación usa otra clave. Una solicitud de alta retroactiva se rechaza con 422. |
| `POST /api/v2/planned-rests/{id}/cancel` | Cancelar el plan por ID sin recibir fechas del cliente. Responder 200 con ambos instantes, también en reintentos. Responder 404 si no existe y 422 si el día ya cerró y se solicita una cancelación nueva. |
| `GET /api/v2/planned-rests` | Filtrar por rango de fechas objetivo y ámbito. Devolver el plan original y su eventual cancelación incluso si después hubo actividad. Sin edición de sellos ni borrado físico. |
| `POST /api/v2/cultivations` y `PATCH /api/v2/cultivations/{id}` | Crear o editar la ficha, los objetivos y las preferencias sin exigir sesiones. Asignar UUID al crear y conservarlo al editar. |
| `GET /api/v2/cultivations` | Consultar el catálogo completo, incluso cultivos sin sesiones. Filtrar por vigencia con `activeOn`. Gestionar suspensión y reactivación mediante operaciones de catálogo separadas de la importación. |
| `GET /api/v2/statistics/consistency` | Aceptar `from`, `through`, `scope` y, si procede, `cultivationId`. Devolver zona, día de corte, cobertura, días activos del rango, racha al corte, estado diario, carácter provisional, causa e IDs de evidencia. |
| Vista previa y confirmación de importaciones | Informar cambios de cobertura y constancia, así como rechazos de planificación. Revalidar permisos, estado y fecha del servidor al confirmar. |

Centralizar las reglas de constancia en el backend. Reutilizar el mismo cálculo en la consulta, la vista previa y la conciliación. Usar 400 para estructuras inválidas, 404 para cultivo inexistente, 409 para una revisión obsoleta y 422 para incumplimiento de reglas de negocio, con código y ruta en `ProblemDetail`.

### Frontend

1. Añadir una sección de datos para elegir archivo o pegar JSON, mostrar su alcance y distinguir importación de restauración. Mostrar vista previa por cultivo, conflictos con valores enfrentados, advertencias, resumen de cambios y confirmación. Permitir descargar reporte e índice de IDs.
2. Adaptar formularios para actividades, jornadas y estado de realización. Etiquetar la entrada rápida como «Tiempo total» y permitir indicar explícitamente «Tiempo efectivo». Dejar pausas vacías si se desconocen y aceptar cero explícito. Distinguir visualmente el efectivo calculado del informado y mostrar procedencia y precisión. No completar una fecha desconocida con hoy al editar. Permitir crear y editar una ficha de cultivo desde el catálogo. Mostrar «Sin sesiones» y ofrecer registrar la primera práctica sin generar datos de ejemplo.
3. Añadir planificación con selector de fecha y ámbito, zona y día local visibles. Deshabilitar fechas pasadas y explicar rechazos por cambio de día. Mostrar vigencia de cultivos, suspensiones y reactivaciones. Al reactivar, distinguir la nueva racha de las anteriores en el historial. Evitar que la interfaz sea la única defensa de RN-05. Mostrar «Cancelar descanso» para planes vigentes dentro del plazo y ambas fechas en el historial de cancelaciones. Actualizar las rachas afectadas tras confirmar. Ofrecer «Volver a planificar» si se canceló el descanso, no hay otro vigente y el plazo sigue abierto.
4. Ofrecer vistas global y por cultivo con racha y días activos separados. Usar texto e iconos para activo, descanso e inactivo, y distinguir hoy pendiente de cierre del futuro. Distinguir planes propios, planes globales que protegen al cultivo y descansos globales derivados de RN-08. Conservar acceso al plan original cuando prevalezca la actividad. Advertir si el catálogo histórico es incompleto.
5. Actualizar historial, atajos y estadísticas. Invalidar consultas afectadas tras editar, importar o planificar y refrescar al cambio de día en la zona configurada o al volver a la aplicación.
6. Permitir exportar y revisar la selección antes de compartirla. Mostrar errores por código y ruta en lugar del mensaje fijo de duplicado para todos los 409. Renderizar los textos importados como contenido inerte.

## 10. Flujo de trabajo con ChatGPT

El flujo manual planteado es suficiente para empezar. Para una práctica sencilla, la opción de menor esfuerzo es registrarla directamente en la app y llevar a ChatGPT solo lo que se desea analizar. Cuando el detalle ya está en una conversación, generar un archivo evita volver a transcribirlo.

**Carga inicial.** Reunir las conversaciones o fragmentos realmente disponibles. Facilitar el esquema y el índice de cultivos existentes. Extraer por períodos pequeños si la conversación es extensa, verificar el primer lote contra la fuente y registrar los tramos cubiertos y sus lagunas. Usar `full` para un historial autocontenido o incrementos sucesivos con dependencias conocidas. Revisar el reporte y conservar cada archivo aceptado. La memoria de un chat no acredita exhaustividad.

**Rutina posterior.** Al cerrar la conversación, pedir un incremento. Importar mediante vista previa, revisar las dudas, confirmar y consultar el tablero. Para el siguiente análisis exportar únicamente las métricas y fragmentos pertinentes. Si el contexto compartido se resume o redacta, conservar el original en Mi Cultivo.

### Instrucción reutilizable para ChatGPT

Adjuntar el JSON Schema de la sección 4, las reglas de la sección 3, el índice disponible y los fragmentos relevantes. Elegir el alcance antes de enviar este texto.

> Prepará un único documento JSON UTF-8 de Mi Cultivo 1.0 a partir de las fuentes que te compartí. Usá `producer` igual a `chatgpt`. Devolvé únicamente JSON válido, sin cercas Markdown ni comentarios, cuando tengas los datos mínimos.
>
> Para una sesión o corrección usá `kind` igual a `incremental`. Para el historial completo solicitado usá `full` con `cultivations`, `days`, `sessions`, `entries` y `references`, aunque alguna lista esté vacía. Nunca declares un respaldo.
>
> Reutilizá literalmente los IDs conocidos. Si vas a corregir un registro, pedime el ID cuando falte. Para registros nuevos generá un UUID distinto por registro, preferentemente v4, y reutilizalo en sus referencias y en todas las revisiones. No uses nombres, posiciones ni claves numéricas locales como ID. Si el cultivo existe y no sabés su ID, pedime el índice antes de generar el archivo. No inventes una asociación. Incluí un cultivo nuevo solo si está confirmado.
>
> Registrá una sesión por práctica real y una lista de sus actividades. Conservá prácticas separadas aunque coincidan cultivo, actividad y fecha. Usá jornadas solo si están documentadas. No dupliques minutos entre actividades. No deduzcas sesiones de un acumulado. Usá `status` igual a `completed` solo si consta que la práctica se realizó. Un plan futuro se identifica con `planned`. Si no sabés si se realizó, omití el estado.
>
> Indicá `meta.source` para cada registro y una referencia solo si la conocés. En `meta.quality` marcá las rutas de valores exactos, estimados e inferidos según las reglas adjuntas. Explicá las inferencias en notas. Si un valor es desconocido, omitilo. Nunca uses `null`, cero de relleno o la fecha de hoy por defecto. No generes fechas de creación o exportación si no las conocés.
>
> Una duración genérica va en `totalMinutes`. Usá `effectiveMinutes` solo si la fuente la identifica como efectiva. Conservá la clasificación de los efectivos históricos. Si se desconocen las pausas, omití `breakMinutes`. Si sabés el total y las pausas, enviá ambos y dejá que la app calcule el efectivo, salvo que se haya informado explícitamente. Conservá precisión y origen de cada valor. No deduzcas minutos para completar una racha.
>
> No generes `plannedRests`, `activePeriods` ni `calendar` a partir de menciones en la conversación. Si hay una reflexión sobre descansos, podés conservarla en `entries`. Para planificar o cancelar un descanso, indicame que use la app. Nunca presentes una intención histórica como un plan verificado.
>
> Preservá el relato, las emociones y los matices sin agregar interpretaciones como hechos. Usá fechas completas en ambos extremos, con zona o desplazamiento solo cuando se conozcan. No asumas un cambio de día para resolver horarios dudosos. Separá los acumulados en `references` y las reflexiones longitudinales en `entries`.
>
> Si una duda impide identificar el registro o hay datos exactos incompatibles, preguntame antes de entregar el JSON. Si solo faltan datos opcionales, omitilos y seguí. Revisá claves, enlaces, ayuda de 0 a 4, minutos y rutas de precisión. No afirmes haber validado el archivo con una herramienta si no lo hiciste.

**Más adelante.** Una API directa o un conector MCP podría consultar el índice con permisos de lectura y preparar una vista previa. Mantener la confirmación en la app. Antes de exponer la API actual se necesitarían autenticación, autorización delimitada, protección del transporte, revisión de los datos enviados y controles de acceso. Para uso local, el archivo sigue siendo una opción auditable y fácil de respaldar.

## 11. Plan por fases y criterios de aceptación

El diseño y la secuencia de fases están aprobados. La implementación queda fuera de esta etapa documental. En cada fase técnica escribir pruebas unitarias y de integración, ejecutar `mvn verify` tras cada implementación de backend y las pruebas y compilación del frontend cuando cambie. Usar H2 aislada y datos sintéticos para pruebas.

| Fase | Alcance | Criterio para avanzar |
|---|---|---|
| 0 · Diseño aprobado | Contrato JSON 1.0, ejemplos, reglas de negocio, decisiones A1–A12 y matriz de aceptación consolidados en este documento. | Fase documental completa. Las pruebas de aplicación y de recuperación se ejecutarán en las fases posteriores. |
| 1 · Preservación | Inventariar consumidores, verificar el esquema físico, fijar límites operativos y ensayar la migración en una copia. Incorporar UUID, catálogo, calendario, períodos y planes. Adaptar API y UI antes de admitir el nuevo modelo. | Todas las filas antiguas recuperables con sus notas y minutos. Sin fusiones implícitas. Recuperación comprobada. |
| 2 · Lectura y respaldo | Implementar la custodia separada de la evidencia y exportar respaldo e índice. Preparar restauración a destino vacío. | Exportar, restaurar y volver a exportar conserva todos los datos lógicos incluidos planes, períodos y bajas. |
| 3 · Importación MVP | Esquema, validación semántica, vista previa, decisiones, transacción y reporte para historial e incrementos. | Los ejemplos 5.1 a 5.3 se procesan en orden. El 5.4 se prueba en un destino independiente con evidencia de prueba. Repetir las importaciones ordinarias no cambia el estado. Ningún fallo escribe parcialmente. |
| 4 · Uso personal MVP | Carga y descarga desde la UI, planificación, constancia por ámbito, progreso por ID, cobertura, conciliación, selección por cultivo, fechas o sesión. | Revisar una práctica en la UI, corregirla y comprobar que reimportar una versión anterior pide decisión. |
| 5 · Opcional | Markdown, CSV, cursor de cambios, manejo avanzado de conflictos y, si se justifica, API o MCP. | Añadir cada capacidad solo si simplifica el flujo real y se prueban privacidad y recuperación. |

### Casos de prueba prioritarios

- Aceptar los ejemplos de la sección 5. Rechazar una versión no admitida, ayuda 5, ID repetido, clave JSON duplicada, jornada de otro cultivo, puntero inexistente y fecha imposible.
- Probar dos prácticas iguales el mismo día, sesión con varias actividades, medianoche, cambios de desplazamiento, ausencia de zona, duración desconocida, descanso cero y contradicción entre tiempos.
- Confirmar que un `dry run` no escribe. Reenviar el mismo archivo con distinto orden de claves. Verificar que IDs nuevos con coincidencias pasan por revisión. Probar cambios manuales, eliminaciones, confirmaciones concurrentes y fallos tras guardar el primer padre.
- Verificar exportación de una selección sin referencias rotas ni filtración de otros cultivos. Restaurar en vacío, preservar texto Unicode, notas vacías y extensiones, detectar IDs retirados en uso y rechazar restauración sobre datos existentes.
- Contrastar conteos, racha y minutos de la UI con las sesiones persistidas. La referencia de 45 del ejemplo nunca altera los 40 minutos calculados para ese día.

### Matriz de pruebas de aceptación

**U** indica prueba unitaria del dominio con reloj fijo, **I** indica integración HTTP y persistencia con MockMvc y H2 aislada, **UI** indica interacción o presentación en el frontend. Esta matriz describe pruebas futuras.

| Caso | RN | Nivel | Condición o acción | Resultado esperado |
|---|---|---|---|---|
| T01 | 01 | U, I, UI | Duración genérica de 30, sin pausas informadas | Total 30, pausas y efectivo desconocidos. El JSON omite los dos últimos. |
| T02 | 01 | U, I | Total 30 y pausas 0 o 5 | Efectivo calculado 30 o 25. Si se corrige la pausa, cambia el cálculo. |
| T03 | 01 | U, I | Total exacto 40 y pausa estimada 10 con otra fuente | Efectivo calculado 30 estimado. Exportar conserva fuentes y precisión de los operandos. |
| T04 | 01 | U, I | Total 30, pausa 5 y efectivo declarado 25 | Contar 25 una sola vez y conservar su origen declarado. |
| T05 | 01 | U, I | Pausa superior al total o tres valores incompatibles | Rechazo sin escritura. No corregir en silencio. |
| T06 | 01, 02 | I | Migrar dos sesiones realizadas en fechas distintas, una de 12 minutos efectivos y otra de 12 minutos sin calificación | La primera mantiene efectivo sin total. La segunda conserva total sin efectivo. Solo la segunda activa su fecha. |
| C01 | 02 | U, I | Realizada, total 20 y efectivo cero o desconocido | Día activo en su cultivo y global. |
| C02 | 02 | U, I | Total ausente, cero o negativo | No activa. Los dos últimos se rechazan en el contrato 1.0. |
| C03 | 02 | U, I | Total positivo pero práctica prevista, sin estado o futura | No activa mientras falte evidencia de realización en fecha válida. |
| C04 | 02, 04 | U, I | Dos sesiones de A y una de B el mismo día | Un día activo en A, uno en B y uno global. |
| C05 | 03 | U, UI | Racha 3, dos descansos y un día activo | Rachas sucesivas 3, 3 y 4. Solo un nuevo día activo. |
| C06 | 03 | U, UI | Descanso con racha cero | Continúa en cero sin iniciar una racha. |
| C07 | 03, 04 | U, I, UI | Racha 3, hoy sin actividad ni plan. Avanzar hasta el siguiente día local | Antes del cierre sigue en 3. Al cierre queda en cero. |
| C08 | 03, 04, 06 | U, I, UI | Solo plan global y ninguna actividad. Rachas previas de 5 global, 3 en A y 2 en B | Conservar 5, 3 y 2 sin sumar días activos ni crear planes individuales. |
| C09 | 04, 07 | U, I, UI | Plan global y planes de A y B. Se realiza una práctica válida en A | Global y A activos. B descansa. Todos los planes siguen consultables. |
| C09b | 04, 06, 07 | U, I, UI | Solo plan global. A realiza una práctica válida y B no registra actividad | Global y A suman un día activo cada uno. B mantiene su racha sin incrementarla gracias al plan global. |
| C10 | 07 | I | Importar una sesión real posterior al plan y luego corregirla a otra fecha | Primero prevalece la práctica. Al retirarla de la fecha reaparece el descanso original con el mismo ID e instante. |
| C11 | 08 | U, I | A y B activos, ambos con descanso individual, sin actividad global | Mantener racha global sin sumar días ni persistir un plan global ficticio. |
| C12 | 08 | U, I | Solo A con descanso, B activo sin plan y sin sesiones | Descansa A. B y global quedan inactivos al cierre. |
| C13 | 08, A10b | U, I | Catálogo completo sin cultivos activos, sin actividad ni plan global | No conceder descanso automático. El día global queda inactivo al cierre. |
| C13b | 08, A10b | U, I, UI | Todos los cultivos activos conocidos tienen plan individual, pero el catálogo está incompleto | Advertir de la cobertura incompleta. Conservar los planes individuales sin inferir un descanso global. |
| C13c | 06, 08, A10b | U, I | Catálogo incompleto, plan global explícito y sin actividad | Mantener la racha global por el plan explícito. |
| C14 | 08 | U, I | B termina su período en D y C comienza en D. Consultar D y D−1 después de archivar A | Exigir B en D−1 y C en D. Evaluar A por sus intervalos históricos. |
| C14b | 08, A10 | U, I, UI | Pausar un cultivo del 5 al 7 y reactivarlo el 8. Exportar y restaurar | Conservar ID, períodos y sesiones. Exigir su plan individual para RN-08 el 4 y el 8, y excluirlo del cálculo del 5 al 7. |
| C14c | A10a, 02, 03 | U, I, UI | Reactivar un cultivo con una racha anterior de 5 días. Registrar un descanso y luego una sesión válida el mismo día | La racha empieza en 0, sigue en 0 con el descanso y pasa a 1 con la sesión. La racha histórica de 5 días sigue consultable por separado. |
| C15 | 02, 04 | U, UI | Práctica nocturna y racha que empezó antes del rango visible | Contar solo el día de inicio del calendario y conservar la racha anterior al rango. |
| P01 | 05, 06 | U, I, UI | Alta anticipada o a las 23:59 locales de D, global o individual | Aceptar en ambos ámbitos y sellar con el reloj de la app. |
| P02 | 05 | U, I | Confirmar para D a las 00:00 de D+1 tras abrir el formulario el día anterior | Rechazar. El día objetivo ya cerró. |
| P03 | 05 | U, I | Día UTC distinto del local, día civil de 23 o 25 horas | Decidir por conversión a la zona configurada. No sumar 24 horas fijas. |
| P04 | 05, 06 | I | Ámbito individual sin cultivo, global con cultivo o cliente que aporta `plannedAt` al POST | Rechazo. No crear ningún plan. |
| P05 | 05, 06 | I | Dos altas concurrentes de un mismo plan global | Una fila y un único sello original. Un plan individual del mismo día puede coexistir. |
| P06 | 05 | I | Incremento con fecha pasada y sello inventado, aunque declare origen de la app | Bloquear el lote. Sin cambios de racha ni de datos. |
| P07 | 05, 08 | I | Importación intenta acortar el período de B para que baste el plan de A | Bloquear la alteración protegida. Sin descanso global artificial. |
| P08 | 05, 07, 08, A11b | I | Restaurar un respaldo verificado que Mi Cultivo generó con los datos de 5.4 y después probar una copia alterada | La primera reproduce la tabla, los seis planes, incluida la cancelación y la nueva alta de B para el día 4 con UUID distintos. La alterada se rechaza. |
| P09 | 05 | I | Reenviar un plan pasado idéntico y luego intentar moverlo a otra fecha | El idéntico se omite. El cambio se rechaza. |
| P10 | A12, 01, 04 | I, UI | Importar archivo anterior sin estados, períodos ni descansos | Conservar datos y clasificación conocida. Avisar de cobertura insuficiente sin inventar estados ni planes. |
| P10b | A12, 01 | I | Importar dos veces una versión anterior con ID estable y tiempo efectivo explícito | Conservar un único registro, sin duplicar los minutos ni completar el total. |
| P10c | A12, A11b | I, UI | Recuperar sesiones de un respaldo anterior sin evidencia verificable de origen | Mostrar las exclusiones. Permitir revisar e importar las sesiones por separado sin restaurar planes históricos. |
| P11 | A11 | U, I, UI | Cancelar antes de la fecha objetivo o a las 23:59 locales del mismo día. Repetir la solicitud | Mantener una sola cancelación y el sello de alta original. |
| P12 | A11 | U, I | Confirmar una primera cancelación a las 00:00 del día siguiente | Rechazar sin alterar el plan ni la racha. |
| P13 | A11, 08 | U, I | Cancelar el único descanso de B cuando A y B cubrían el conjunto activo, sin plan global ni actividad | Deja de aplicar RN-08. A conserva su descanso. B y global quedan inactivos al cierre si nada cambia. |
| P14 | A11, 07 | U, I | Cancelar el plan global con actividad en A y descanso individual en B | A y global siguen activos. B mantiene su racha. |
| P15 | A11 | I | Reimportar un archivo anterior a la cancelación o intentar restaurar una cancelación anterior al alta | Impedir la reactivación por archivo y rechazar el intervalo inválido. |
| P16 | A11a, 05 | U, I, UI | Cancelar y volver a planificar para la misma fecha y ámbito dentro del plazo | Dos IDs y dos instantes de alta. El anterior sigue cancelado. Solo el nuevo protege la racha. |
| P17 | A11a, 05 | U, I | Intentar volver a planificar tras el cierre del día objetivo | Rechazar el alta. Conservar la cancelación y el resultado diario. |
| P18 | A11a | I | Reintentar la primera alta después de cancelarla y luego confirmar dos nuevas altas simultáneas | El reintento no crea un plan. Las altas concurrentes dejan como máximo un plan vigente. |
| P19 | A11b | I, UI | Presentar un JSON válido que declara a Mi Cultivo como productor y trae su propia huella, sin evidencia de confianza independiente | Rechazar la restauración. No crear descansos ni alterar rachas. |
| P20 | A11b | I | Intentar restaurar un archivo de otra aplicación cuyo origen se puede verificar | Rechazar la restauración de descansos históricos porque el respaldo no fue generado por Mi Cultivo. |
| P21 | A1a | I | Intentar restaurar en una base sin sesiones que conserva un cultivo o un ID retirado | Rechazar la restauración y conservar todos los datos del destino. |
| P22 | A1a | I | Registrar una sesión entre la vista previa en vacío y la confirmación | Detectar el cambio, conservar la sesión y no aplicar ninguna parte del respaldo. |
| P23 | A2 | I | Editar, exportar, restaurar en vacío y volver a importar los mismos registros | Mantener los UUID y vínculos aunque cambien las claves locales. Sin altas duplicadas. |
| P24 | A2, A12 | U, I | Convertir dos veces las mismas claves históricas de un origen confirmado | Obtener los mismos UUID y conservar los enlaces entre cultivo, jornada y sesiones. |
| P25 | A2 | U, I | Recibir dos veces el mismo UUID en un lote con distinto uso de mayúsculas | Rechazar el duplicado antes de escribir. |
| P26 | A2a | I, UI | Crear un cultivo con objetivos y sin sesiones, exportar el respaldo y restaurarlo en vacío | Recuperar la ficha, el mismo UUID y los objetivos sin generar sesiones. |
| P27 | A2a, 08 | I, UI | Eliminar la última sesión de un cultivo activo | Conservar el cultivo, sus períodos y su participación en RN-08. La ficha muestra «Sin sesiones». |
| P28 | A2a, A5 | I | Importar dos veces un incremento que solo contiene un cultivo nuevo | Crear un único cultivo y omitir la repetición. Mantener el total de sesiones en cero. |

## 12. Riesgos, límites y alternativas

| Riesgo | Tratamiento |
|---|---|
| Historial incompleto, resúmenes o duplicados con nuevas claves | Conservar origen, tramos cubiertos, archivos revisados e índice de IDs. Documentar incertidumbre y pedir revisión humana. |
| Exposición de información personal | Operar localmente mientras no haya autenticación. Evitar incluir archivos en Git, logs, telemetría o servicios externos de validación. Proteger respaldos y seleccionar lo que se comparte. |
| Archivos grandes o contenido no confiable | Definir y probar límites de bytes, registros y profundidad. Validar localmente sin resolver referencias externas. Tratar las notas como datos, incluso si parecen instrucciones. |
| Cambios incompatibles con clientes actuales | Inventariar consumidores y coordinar el cambio antes de retirar la unicidad o permitir campos ausentes. |
| Consultas difíciles sobre detalles JSON | Extraer un campo a columna solo cuando exista una necesidad real de búsqueda, validación o estadísticas. |
| Volumen de revisión manual | Pilotear con un lote pequeño. Si hay muchas correcciones, evaluar versiones de origen y comparación de tres versiones antes de automatizar actualizaciones. |

**Alternativa de menor intervención.** Si se pospone la evolución de la base, se puede diseñar primero una exportación del CRUD y un diagnóstico de compatibilidad que identifique filas representables. Su límite sería una actividad, fecha conocida, minutos positivos y el trío único. Conservar el resto en el archivo canónico para una fase posterior. No sería una importación histórica íntegra. Tampoco conviene esconder un segundo modelo completo dentro de `notes`.

**Seguimiento.** El esquema y los ejemplos de este documento describen el contrato objetivo. El [README](README.md) documenta la API anterior y la API v2 disponibles. La [guía de respaldo y restauración](BACKUP_RESTORE.md) explica el alcance operativo de la fase 2. La [guía de importación](IMPORT.md) explica el alcance de la fase 3 y sus diferencias con la migración puntual.
