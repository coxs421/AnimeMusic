# DEVELOPMENT_LOG

## Iteración 56 — 0.56-beta
- **Hallazgo:** la búsqueda de AnimeThemes aceptaba candidatos por título aunque el artista no coincidiera o estuviera ausente. En GraphQL y REST, `withArtist.ifEmpty { bestCandidates }` permitía recuperar los candidatos sin validar el intérprete.
- **Severidad:** alta — podía atribuir una canción a un anime incorrecto y guardar esa asociación en la biblioteca.
- **Corrección:** el artista acreditado pasa a ser requisito para coincidencias exactas, normalizadas y aproximadas. Se elimina el fallback que aceptaba candidatos solo por título.
- **Pruebas:** títulos iguales con artistas distintos, artista ausente, artista vacío, variantes instrumentales, TOGE/AKASAKI, coincidencias exactas y aproximadas, normalización Unicode y títulos japoneses.
- **Validación pendiente:** ejecutar pruebas unitarias y compilación Android CI en el PR.
- **Estado:** implementado en rama; pendiente de CI y revisión del usuario.
- **Lección aprendida:** nunca inferir la relación canción-anime únicamente a partir del título; exigir validación de los créditos del intérprete.
