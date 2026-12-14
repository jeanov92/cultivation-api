# Historial de cambios

## Sin publicar

### Fase 1 de preservación del historial

- Nuevo catálogo con UUID, períodos de actividad, jornadas y sesiones con varias actividades ordenadas.
- API v2 con tiempos declarados y calculados, procedencia, control de versiones y descansos planificados por día y ámbito.
- Migración de sesiones anteriores con verificación y recuperación documentadas. Se mantiene la API que usa la interfaz actual.
- Contrato de intercambio 1.0 documentado. Las operaciones generales de importación y exportación siguen pendientes.

### Documentación OpenAPI

- Swagger UI permite consultar y probar las cinco operaciones de sesiones desde el navegador.
- La especificación OpenAPI documenta los cuerpos, las respuestas HTTP, la actualización parcial y los conflictos por sesiones duplicadas.
- El README incluye los enlaces a Swagger UI y a la especificación. Una prueba de integración comprueba ambos recursos.

### MC-001 — Cultivation Sessions REST API

- API de un solo usuario para crear, listar, consultar, actualizar con `PATCH` y eliminar sesiones.
- Validación de campos obligatorios y duración positiva. Se admiten fechas futuras y se conservan las notas cuando una actualización las omite o las envía en blanco.
- Restricción de unicidad por cultivo, actividad y fecha. Respuestas de error con `application/problem+json`.
- H2 en archivo para desarrollo local y H2 en memoria para las pruebas. Los datos locales se excluyen de Git.
- Pruebas unitarias con JUnit 5 y Mockito, pruebas de integración y un README con los comandos de ejecución y verificación.
