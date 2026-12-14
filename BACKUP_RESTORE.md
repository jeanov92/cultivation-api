# Respaldo y restauración de Mi Cultivo

El respaldo lógico de la fase 2 permite recuperar los datos del contrato 1.0 en otra base vacía. La aplicación es de uso local y no tiene autenticación. Mantené tanto la API como los archivos en un entorno privado. Los ejemplos usan PowerShell desde la raíz del proyecto.

## Guardar un respaldo

El calendario debe tener una zona IANA elegida explícitamente. Consultala con `GET /api/v2/calendar`. Si falta, configurala desde la [API del calendario](README.md). La fecha de cobertura es opcional. El servidor bloquea el respaldo si queda una duración heredada sin clasificar para evitar perder su valor.

Con el servicio iniciado, descargá los bytes originales y el índice reducido en dos archivos separados. Usá una carpeta privada y nombres nuevos en cada ejecución.

```powershell
$base = 'http://127.0.0.1:8080/api/v2/backups'
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$file = "data/mi-cultivo-backup-$stamp.json"
$index = "data/mi-cultivo-index-$stamp.json"
Invoke-WebRequest -UseBasicParsing -Method Post -Uri $base -OutFile $file
Invoke-WebRequest -UseBasicParsing -Uri "$base/index" -OutFile $index
Get-FileHash -Algorithm SHA256 -LiteralPath $file
```

- El archivo `backup` incluye calendario, cultivos, períodos, jornadas, sesiones, actividades ordenadas, planes y cancelaciones, entradas narrativas, referencias y UUID retirados. Conserva los tiempos declarados y su precisión. El efectivo calculado se vuelve a calcular al leer.
- El índice funciona aunque falte el calendario. Contiene UUID, nombres de cultivo, fechas, números de jornada, asociaciones y nombres de actividades. Revisá el contenido y seleccioná solo lo necesario antes de compartirlo. No permite restaurar datos.
- La versión 1.0 conserva las identidades públicas. Los ID numéricos de la API anterior, versiones de edición, claves de reintento, proyecciones antiguas de notas y demás metadatos técnicos quedan fuera. Para volver exactamente a una instalación anterior, conservá además una copia física de H2 con el servicio detenido.

## Custodia de la evidencia

El servidor calcula SHA-256 sobre los bytes finales y guarda la huella en `.backup-trust/<huella>.sha256`, fuera de H2 y de Git. Al crear la carpeta asigna permisos de propietario. Podés configurar otra carpeta dedicada con `--cultivation.backup.trust-directory=RUTA`. Si la carpeta ya existe, revisá sus permisos y el acceso de la cuenta del servicio.

Conservá una copia protegida del registro de huellas separada del JSON y de la base. Para recuperar en otra máquina, transferí esa copia por una vía de confianza antes de iniciar la restauración. Una persona con permiso de escritura sobre el registro podría fabricar evidencia. El diseño presupone el control de esa cuenta y del directorio padre. No registres huellas recibidas junto con un archivo externo. El encabezado `X-Backup-SHA256` sirve para contrastar una descarga. La restauración exige el registro independiente.

Los archivos contienen texto legible. Evitá publicarlos en Git, volcarlos en logs o enviarlos a validadores externos. Conservar varias copias en el mismo dispositivo deja abierta la posibilidad de perderlas todas.

## Probar la recuperación sin tocar el origen

Usá un destino nuevo. Con el JAR creado por `mvn verify`, abrí otra terminal desde la misma raíz para que ambas instancias encuentren el mismo registro de confianza.

```powershell
java -jar target/cultivation-api-0.0.1-SNAPSHOT.jar --server.address=127.0.0.1 --server.port=18084 --spring.datasource.url=jdbc:h2:file:./data/recovery-test
```

Dejá el destino sin configurar. Un calendario, un cultivo sin sesiones, un plan cancelado, una identidad retirada o cualquier registro personal impiden restaurar. En la terminal inicial, conservá la variable `$file` de la descarga o asignale la ruta del respaldo original.

```powershell
$target = 'http://127.0.0.1:18084/api/v2/backups'
$preview = Invoke-RestMethod -Method Post -Uri "$target/restore/preview" -ContentType 'application/json' -InFile $file
$preview.counts
$preview.timeZone
$preview.generatedAt
```

Revisá los recuentos y el destino antes de confirmar. El token dura diez minutos, se usa una sola vez y se invalida al generar otra vista previa o reiniciar la aplicación. Usá el mismo archivo sin reformatear ni recodificar.

```powershell
$headers = @{ 'X-Restore-Token' = $preview.token }
Invoke-RestMethod -Method Post -Uri "$target/restore/confirm" -Headers $headers -ContentType 'application/json' -InFile $file
```

La confirmación vuelve a comprobar el destino bajo bloqueo, la huella y los datos. Guarda en una transacción, vuelve a leer el modelo y compara el contenido por UUID antes de confirmar. Un fallo revierte las escrituras personales. Al volver a exportar cambia la hora de generación. Verificá los datos lógicos y conservá el origen hasta finalizar la revisión.

## Errores y límites

| Respuesta | Cómo proceder |
|---|---|
| 409 `RESTORE_TARGET_NOT_EMPTY` | Usar una base nueva sin ninguna configuración personal. No borrar el destino para combinar historiales. |
| 409 por token | Repetir la vista previa en la misma instancia con los bytes originales. |
| 413 `BACKUP_TOO_LARGE` | El límite actual es 10 MiB por archivo. Conservar el original completo. |
| 422 `UNVERIFIED_BACKUP` | Recuperar el registro genuino o los bytes originales. Modificar espacios o saltos de línea cambia la huella. |
| 422 `INVALID_BACKUP` | Revisar versión, productor, campos, referencias y reglas de dominio. El lector limita el anidamiento a 32 niveles. |
| 503 `EVIDENCE_UNAVAILABLE` | Verificar permisos de la cuenta del servicio y disponibilidad de la carpeta de confianza. |

La operación acepta exclusivamente respaldos 1.0 generados y verificados por Mi Cultivo. Se aplican validaciones de tipos, reconstrucción del modelo y reglas semánticas. El validador general de JSON Schema, la importación de archivos de ChatGPT o versiones anteriores, la conciliación de conflictos, el cálculo de rachas y la interfaz de intercambio quedan para fases siguientes.
