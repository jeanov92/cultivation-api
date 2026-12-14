# Importar historial de Mi Cultivo

La API incorpora documentos [JSON 1.0](src/main/resources/contract/mi-cultivo-1.0.schema.json) a una base existente o vacía. Cada confirmación válida aplica el archivo entero con las omisiones elegidas. Las ausencias nunca borran registros locales.

Antes de combinar historiales, guardá un [respaldo](BACKUP_RESTORE.md). Trabajá en un equipo de confianza. Las respuestas pueden incluir textos privados del archivo y de la base. Evitá publicarlas o guardarlas en Git.

## Preparar el documento

- Consultá `GET /api/v2/backups/index` y reutilizá los UUID conocidos. Para altas nuevas, asigná un UUID estable por registro y conservalo en todas las entregas. Las claves antiguas sin UUID requieren conciliación previa. La [migración inicial](FASE_1_PENDIENTES.md) es independiente.
- Usá `kind: "incremental"` para enviar solo altas o correcciones. Puede referirse a registros locales. Tanto `full` como `selection` requieren las cinco colecciones originales y los vínculos internos completos.
- Enviá JSON UTF-8 con `Content-Type: application/json`. El máximo por petición es de 10 MiB, incluidos los datos de confirmación. Se admiten hasta 5000 registros y 32 niveles de anidamiento. Dividí lotes grandes respetando los vínculos.
- Los archivos `backup` tienen su [propia ruta de restauración](BACKUP_RESTORE.md). El importador ordinario bloquea el calendario, los UUID retirados como lista de control y las altas o cambios de períodos y descansos. Un plan idéntico se omite. Un plan pasado nuevo recibe `RETROACTIVE_REST`. Para hoy o el futuro, planificá desde la API local.
- Con `cultivation.legacy-compatibility=true` se rechazan las sesiones que la interfaz anterior no puede mostrar. Mantené esa protección mientras dependas de ella. Los ejemplos completos 5.1 a 5.3 se prueban en una base aislada con esa opción desactivada.

## Revisar y confirmar

Ejemplo ficticio para `POST /api/imports/preview` en una base de prueba. Se puede enviar el documento directamente.

```json
{
  "schemaVersion": "1.0",
  "kind": "incremental",
  "producer": "chatgpt",
  "cultivations": [
    {
      "id": "c6cef364-6ee7-4499-825a-2d508dc61285",
      "name": "Taller de ejemplo",
      "meta": { "source": "chatgpt" }
    }
  ]
}
```

1. Revisá `items`, `warnings`, `totals`, `byCollection` e `impact`. Un 200 en la vista previa indica que se pudo evaluar el documento. Antes de confirmar, comprobá `canConfirm`.
2. Para ensayar decisiones, reenviá a `preview` un objeto con `document`, `decisions` y `acceptWarnings`. Cada clave de `decisions` es el UUID del archivo. Revisá los cambios y las nuevas advertencias que aparezcan. Aceptá las advertencias solo después de leerlas.
3. Enviá a `POST /api/imports/confirm` el mismo documento, la huella `previewHash` devuelta y las decisiones revisadas. El ejemplo siguiente supone que el cultivo es nuevo, que no hay coincidencias y que revisaste las advertencias. Reemplazá la cadena de la huella por el valor recibido.

```json
{
  "document": {
    "schemaVersion": "1.0",
    "kind": "incremental",
    "producer": "chatgpt",
    "cultivations": [
      {
        "id": "c6cef364-6ee7-4499-825a-2d508dc61285",
        "name": "Taller de ejemplo",
        "meta": { "source": "chatgpt" }
      }
    ]
  },
  "previewHash": "REEMPLAZAR",
  "decisions": {},
  "acceptWarnings": true
}
```

La huella depende del documento, los datos y versiones locales, la instancia del servicio y el día civil del calendario. Cambiar el orden de las claves JSON conserva la revisión. Reiniciar la aplicación o cambiar el archivo o el estado local requiere otra vista previa. Las decisiones se validan de nuevo al confirmar.

| Resultado | Decisión |
|---|---|
| `NEW` | Alta propuesta. Para omitirla, usá `skip`. Un padre omitido debe existir en destino si sigue referenciado. |
| `UNCHANGED` | Omisión automática. |
| `LOCAL_DIFFERENCE` | Compará `local` y `proposed`. Elegí `keepLocal` o `acceptChanges` para ese UUID. |
| `POSSIBLE_DUPLICATE` | Revisá los UUID de `candidates` (hasta 20). Elegí `create` si es otro registro o `skip` para omitirlo. Para vincular, corregí el UUID y todas sus referencias en una copia del archivo y repetí la vista previa. |
| `RETIRED_ID` | La baja local se conserva. Solo se admite `skip`. |
| `reject` en `action` | Corregí el dato en la ruta indicada y volvé a revisar el archivo. Una decisión no puede anular un rechazo. |

Cada corrección debe cumplir el esquema mínimo. Se conservan propiedades omitidas y se reemplazan listas completas. Si cambia un valor, se descartan su precisión y fuente específica anteriores salvo que se reafirmen. Si cambia una lista, se revisan todas sus precisiones por índice.

## Interpretar el resultado

- `impact.before` y `impact.after` muestran el estado inicial y la simulación por UUID de cultivo y para `global`. Las coincidencias sin resolver quedan fuera de las escrituras propuestas. En un lote bloqueado, la simulación no representa cambios guardados.
- `sessions` y `undated` cuentan el inventario. Para el progreso se consideran prácticas `completed` fechadas hasta hoy. `withTotal` y `withEffective` indican cuántas tienen cada magnitud. Un efectivo calculable se suma una vez. Solo un total positivo activa el día. Sin calendario, el progreso queda sin determinar. `streak` indica la racha a día de hoy y `completeCoverage` si el catálogo actual permite evaluar descansos globales derivados.
- `committed: true` confirma la transacción. Ante rechazos o conflictos sin resolver, la confirmación devuelve 422 con altas y actualizaciones efectivas en cero. `notApplied` cuenta las escrituras pendientes. Si falla la persistencia durante la aplicación, el reporte de reversión devuelve 500 con `IMPORT_ROLLED_BACK`.
- Un 400 indica una petición mal formada o una versión no admitida. Un 413 indica exceso de tamaño o cantidad. Ante 409, obtené otra vista previa y revisá las decisiones. Si se pierde la respuesta, volvé a previsualizar el mismo archivo con sus UUID originales. Los registros ya aplicados sin cambios aparecerán como omitidos.
