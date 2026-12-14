# Fase 1 · Preservación del historial

El backend incorpora el modelo de la [propuesta aprobada](IMPORT_EXPORT_CONTRACT_PROPOSAL.md), la migración puntual y las [operaciones REST de la fase 1](README.md). La interfaz actual sigue consumiendo la API anterior. La compatibilidad está habilitada por defecto.

## Verificación de la migración

- Se comprobó la huella SHA-256 del respaldo físico de H2 con el servicio detenido. La versión anterior recuperó todas las sesiones desde una copia independiente.
- En otra copia se ejecutó la migración y se reinició sin el archivo de conciliación. La API anterior conservó los ID locales, nombres, actividades, fechas, notas y duraciones. La API v2 conservó todos los campos del historial normalizado. Se verificó la secuencia del siguiente ID y la ausencia de duplicados.
- Pasaron las 20 pruebas con Java 21. Se cubrieron la reversión de escrituras por discrepancias, el reintento sin duplicados, la concurrencia de descansos, el cierre civil, los períodos y la edición de sesiones con control de versión.
- Tras la migración local se volvieron a comprobar ambas respuestas y el acceso mediante el proxy de la interfaz. Se conservaron los valores desconocidos sin inferir períodos, descansos diarios ni estados de realización.

## Migración y recuperación

Conservá el respaldo físico original, la respuesta anterior de sesiones y el ejecutable correspondiente en un lugar privado. El directorio `data/` está excluido de Git. Las copias en el mismo equipo no protegen ante la pérdida del dispositivo.

1. Antes de convertir otra base, detener la aplicación, copiar el archivo H2 cerrado y verificar su huella. Probar la recuperación en un directorio aparte con otra copia y el ejecutable correspondiente. Usar un puerto local distinto y una URL H2 que apunte expresamente a la copia con `IFEXISTS=TRUE`.
2. La revisión 1 mantiene la tabla antigua. Las filas con marca UUID al final de las notas requieren el historial normalizado revisado en el primer arranque. Indicá su ubicación con `--cultivation.migration.history=data/historial-1.0.json` y ajustá la ruta al archivo revisado. Esta opción vincula registros ya existentes. No está preparada para recibir archivos arbitrarios.
3. Una discrepancia de identidad, cultivo, actividad, fecha o minutos detiene la conversión. H2 confirma el DDL y la preparación de la secuencia aparte. La transacción de datos incluye la verificación de filas y la marca de revisión. Las filas antiguas sin identidad conservan sus minutos sin clasificarlos hasta revisar el origen.
4. Tras la conversión los arranques son normales. La tabla antigua queda congelada y contiene información personal previa, incluso si después se borra una sesión nueva. No usarla para sincronizar ni ejecutar el JAR anterior contra la base en uso.
5. Si se necesita recuperar el estado previo, detener los escritores, preservar por separado la base actual y abrir una nueva copia de `original.mv.db` con el JAR anterior. Verificar la lista completa frente a `sessions.json`. Conciliar por separado cualquier edición posterior al respaldo antes de cambiar la base de trabajo.

## Pendientes

- Adaptar la interfaz al catálogo y a las sesiones v2 antes de desactivar la compatibilidad. La UI actual agrega minutos sin distinguir su procedencia y no edita todos los campos estructurados.
- Confirmar con el usuario la zona, los períodos, la cobertura fiable y los estados de realización. Los datos históricos no se completan automáticamente.
- En fase 2 preparar respaldo portable, índice, custodia de evidencia y restauración en destino vacío. En fase 3 implementar el importador con validación, vista previa y confirmación. En fase 4 integrar la experiencia de uso y las estadísticas, incluidas rachas por período. Definir límites de archivo y validar el esquema antes de aceptar entradas externas.
