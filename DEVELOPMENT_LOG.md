# DEVELOPMENT_LOG

## Iteración 56 — 0.56-beta
- **Hallazgo:** la búsqueda de AnimeThemes aceptaba candidatos por título aunque el artista no coincidiera o estuviera ausente. En GraphQL y REST, `withArtist.ifEmpty { bestCandidates }` permitía recuperar los candidatos sin validar el intérprete.
- **Severidad:** alta — podía atribuir una canción a un anime incorrecto y guardar esa asociación en la biblioteca.
- **Corrección:** el artista acreditado pasa a ser requisito para coincidencias exactas, normalizadas y aproximadas. Se elimina el fallback que aceptaba candidatos solo por título.
- **Pruebas:** títulos iguales con artistas distintos, artista ausente, artista vacío, variantes instrumentales, TOGE/AKASAKI, coincidencias exactas y aproximadas, normalización Unicode y títulos japoneses.
- **Validación pendiente:** ejecutar pruebas unitarias y compilación Android CI en el PR.
- **Estado:** implementado en rama; pendiente de CI y revisión del usuario.
- **Lección aprendida:** nunca inferir la relación canción-anime únicamente a partir del título; exigir validación de los créditos del intérprete.


## Iteración 57 — 0.57-beta
- **Objetivo:** mostrar las plataformas donde puede visualizarse el anime asociado a una canción identificada.
- **Referencia funcional:** “Mixed Nuts” — Official HIGE DANdism → SPY×FAMILY; región inicial Chile (CL).
- **Fuente de disponibilidad:** TMDB Watch Providers, cuyos datos de disponibilidad se basan en JustWatch. La integración requiere una clave API v3 de TMDB, guardada localmente en el dispositivo.
- **Comportamiento:** buscar la serie por el título de AnimeThemes con coincidencia exacta normalizada; consultar proveedores de la región seleccionada; mostrar únicamente nombres de servicios con streaming incluido, gratuito o con anuncios. Se excluyen alquiler y compra. No se atribuye disponibilidad si no hay coincidencia exacta o el proveedor no está confirmado para la región.
- **Interfaz:** sección de plataformas de anime en Resultado de identificación y dentro de la expansión de cada canción de Biblioteca. Ajustes incorpora clave TMDB y país de catálogo; Chile es el valor inicial. Se conserva la búsqueda musical existente (YouTube, Spotify, Apple Music y Tidal).
- **Atribución:** se incorpora el aviso de uso de API TMDB y la referencia a JustWatch, junto con el enlace regional de TMDB cuando está disponible.
- **Pruebas:** normalización de SPY×FAMILY, selección exacta de serie, inclusión de streaming/free/ads, exclusión de rent/buy y eliminación de proveedores duplicados.
- **Incidencia de CI:** la primera ejecución falló en `selectsOnlyAnExactTvTitleMatch` porque la aserción negativa consultaba “Spy Family”, que era precisamente el título exacto de otro resultado de la fixture. Se corrigió el dato de prueba para usar un título cercano pero distinto (“SPY FAMILIY”); no se modificó la lógica de producción.
- **Validación pendiente:** repetir CI, pruebas unitarias y compilación APK después de la corrección.
- **Estado:** implementado en rama `feature/anime-streaming-availability`; pendiente de CI y revisión del usuario.
- **Lección aprendida:** los tests de coincidencia exacta deben usar casos negativos realmente distintos de todos los títulos presentes en la fixture.
