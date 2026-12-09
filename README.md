# Cultivation API

API REST de Mi Cultivo para registrar sesiones de desarrollo personal. La versión actual está pensada para un solo usuario y carece de autenticación. Para incorporar varios usuarios habrá que asignar un propietario a cada sesión, filtrar las operaciones por propietario e incluirlo en la restricción de unicidad.

## Ejecutar

Instala JDK 21 y Maven 3.6.3 o posterior. Comprueba con `mvn -v` que Maven usa Java 21. Desde la raíz del proyecto ejecuta:

```sh
mvn spring-boot:run
```

La API escucha en `http://localhost:8080`. H2 guarda los datos en `./data/cultivation.mv.db` y los conserva entre reinicios. Hibernate actualiza el esquema local al arrancar. El directorio `data/` está excluido de Git.

## Documentación interactiva

Con la aplicación en ejecución, abre [Swagger UI](http://localhost:8080/swagger-ui.html) para consultar y probar los endpoints. La especificación OpenAPI está disponible [en formato JSON](http://localhost:8080/v3/api-docs).

Consulta el historial del proyecto en [CHANGELOG.md](CHANGELOG.md).

## Sesiones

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

La combinación exacta de `cultivation`, `activity` y `date` debe ser única. Se distinguen mayúsculas y espacios en los valores. Los duplicados devuelven `409`, las sesiones inexistentes `404` y las solicitudes inválidas `400`. Los errores usan `application/problem+json`. Los errores de validación de campos incluyen `errors` con el campo y su mensaje.

## Pruebas

```sh
mvn verify
```

La suite ejecuta pruebas unitarias con JUnit 5 y Mockito y pruebas de integración con MockMvc. Las pruebas de integración usan H2 en memoria con una base aislada por contexto.
