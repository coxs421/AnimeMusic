# DEVELOPMENT_LOG

## Iteración 56 — 0.56-beta
- **Hallazgo:** la búsqueda de AnimeThemes aceptaba candidatos por título aunque el artista no coincidiera o estuviera ausente. En GraphQL y REST, `withArtist.ifEmpty { bestCandidates }` permitía recuperar los candidatos sin validar el intérprete.
- **Severidad:** alta — podía atribuir una canción a un anime incorrecto y guardar esa asociación en la biblioteca.
- **Corrección:** el artista acreditado pasa a ser requisito para coincidencias exactas, normalizadas y aproximadas. Se elimina el fallback que aceptaba candidatos solo por título.
- **Pruebas:** títulos iguales con artistas distintos, artista ausente, artista vacío, variantes instrumentales, TOGE/AKASAKI, coincidencias exactas y aproximadas, normalización Unicode y títulos japoneses.
- **Validación pendiente:** ejecutar pruebas unitarias y compilación Android CI en el PR.
- **Estado:** implementado en rama; pendiente de CI y revisión del usuario.
- **Lección aprendida:** nunca inferir la relación canción-anime únicamente a partir del título; exigir validación de los créditos del intérprete.

## Iteración 58 — 0.58-beta
- **Hallazgo:** AudD puede devolver títulos con un año añadido al final entre corchetes, por ejemplo `HIGHSCHOOL OF THE DEAD[2021]`. El comparador no retiraba esa etiqueta y no encontraba la entrada cuyo título canónico es `HIGHSCHOOL OF THE DEAD`.
- **Severidad:** media — la canción se identifica, pero la asociación con su anime queda sin resolver y no se guarda en biblioteca.
- **Corrección:** se incorpora eliminación conservadora de sufijos de año entre paréntesis/corchetes (1900–2099) al calcular el título base. No se eliminan números sin delimitadores ni sufijos numéricos que no sean años plausibles. Se mantiene la exigencia de coincidencia del artista.
- **Pruebas:** variantes `[2021]`, ` [2021]`, `(2021)`, combinación con etiquetas de versión y protección de títulos con números que no son sufijos de año.
- **Validación:** pendiente de CI y prueba en dispositivo con `HIGHSCHOOL OF THE DEAD` — KISIDA KYODAN & THE AKEBOSI ROCKETS.
- **Estado:** implementado en rama; pendiente de validación.
- **Lección aprendida:** normalizar metadatos añadidos por proveedores sin relajar la validación del intérprete ni eliminar números que formen parte del título.
