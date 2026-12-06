# Documentación del proyecto Anime Music (traspaso de trabajo)

Documento para que otra IA (o persona) continúe el trabajo sin necesidad del historial del chat.
Fecha del traspaso: 2026-12-05. Repositorio: https://github.com/coxs421/AnimeMusic

## 1. Objetivo

App Android que usa el micrófono (o un archivo de audio) para identificar una canción y, una vez
identificada, indica si pertenece a algún animé y en qué opening/ending se usó. Además mantiene una
biblioteca local de canciones ya analizadas con: nombre de la canción, nombre del animé y miniatura.

## 2. Estado actual (resumen honesto)

| Parte | Estado |
|---|---|
| Grabación con micrófono (20 s) y selección de archivo de audio | Implementada |
| Reconocimiento de la canción (AudD) | **Funciona** (probado en teléfono real: reconoce "Duvet" de BoA) |
| Búsqueda del animé/opening/ending (AnimeThemes) | **NO funciona** (ver sección 5) |
| Biblioteca local (canción, animé, miniatura) | Implementada, **sin probar** porque nunca llega a haber resultados de animé |
| Compilación/CI | Funciona (GitHub Actions genera el APK) |

Lo único que impide completar el objetivo es la etapa de búsqueda del animé.

## 3. Arquitectura

Kotlin + Jetpack Compose (Material 3). Un solo módulo `app`, paquete `com.ercris.animemusic`.

```
app/src/main/java/com/ercris/animemusic/
├── MainActivity.kt     UI Compose: pestañas "Escuchar" y "Biblioteca", pantalla de token, resultados
├── MainViewModel.kt    Estado (UiState), flujo grabar -> AudD -> AnimeThemes, biblioteca, token
├── Api.kt              AudD (identify) y AnimeThemes (findAnimeThemes: REST + GraphQL de respaldo)
├── Recorder.kt         Grabación con MediaRecorder (m4a/AAC, 44.1 kHz) en cacheDir
└── Library.kt          LibraryEntry, LibraryStore (JSON en filesDir/library.json), kindLabel()
```

Dependencias (ver `app/build.gradle.kts`): OkHttp 4.12, Coil 2.7 (miniaturas), Compose BOM 2024.10.01,
activity-compose, lifecycle-viewmodel-compose, coroutines. AGP 8.7.3, Kotlin 2.0.21 (plugin compose),
compileSdk/targetSdk 35, minSdk 23, JDK 17.

### Flujo de datos

1. `MainViewModel.listen()` graba 20 s (o `identifyFile(uri)` copia el archivo a caché, máx. ~10 MB).
2. `Api.identify(file, token)` envía el audio a AudD (`https://api.audd.io/`, multipart, campo `file`)
   y devuelve `Song(title, artist, album)` o `null` si no reconoce.
3. `MainViewModel.lookupThemes(song)` llama a `Api.findAnimeThemes(song)`:
   - Primero REST (`findViaRest`), luego GraphQL (`findViaGraphql`) si la REST falla.
   - Si ambas fallan, `UiState.ThemesUnavailable(song, msg)` conserva la canción y permite
     "Reintentar búsqueda del animé" sin volver a grabar ni gastar otra consulta de AudD.
4. Si hay temas, `addToLibrary` guarda una entrada por cada animé/opening/ending (sin duplicados,
   clave = título|artista|animé|tipo|secuencia) y se muestra `UiState.Result`.

### Estados de UI (`UiState`)

`Idle`, `Listening(secondsLeft)`, `Searching(msg)`, `Result(song, themes)`,
`ThemesUnavailable(song, msg)`, `NotFound(msg)`, `Failure(msg)`.

### Modelo de datos

- `Song(title, artist, album?)`
- `ThemeMatch(anime, type "OP"/"ED", sequence?, slug, thumbnail?)`
- `LibraryEntry(songTitle, artist, anime, type, sequence?, thumbnail?, savedAt)`

### Coincidencia título/artista

`norm()` pasa a minúsculas y deja solo letras/dígitos. En REST se filtran las canciones cuyo título
normalizado es igual al de AudD y, si alguna coincide también por artista (contiene en cualquier
sentido), se usan solo esas; si ninguna coincide por artista, se usan las de igual título. En GraphQL
solo se compara por título (no se pidió el artista en la consulta).

## 4. Secretos y seguridad

- El repositorio es **público** y los APK del CI se pueden descargar, así que **el token de AudD NO va
  en el código, ni en `BuildConfig`, ni en secretos del CI**. El usuario lo escribe en la app
  (SharedPreferences `settings`, clave `audd_token`) y queda solo en su teléfono.
- No cambiar esto a un token embebido en el APK.
- `.gitignore` excluye `local.properties`, `build/`, `.gradle/`, `*.apk`.

## 5. PROBLEMA PENDIENTE: la búsqueda en AnimeThemes falla

Resultado real de la última prueba en el teléfono (canción "Duvet" – BoA, álbum "Twilight"):

```
No se pudo buscar el animé:
REST: HTTP 503 <html> <head><title>503 Service Temporarily Unavailable</title></head> <body>
<center><h1>503 Service Temporarily Unavailable</h1></center> <hr><center>nginx/1.
GraphQL: Unknown argument "filter" on field "songPagination" of type "Query".
```

### 5.1 REST (`https://api.animethemes.moe/song?q=...&include=animethemes.anime.images,artists&page[size]=15`)

- Responde **503 con una página HTML de nginx** (no JSON, no Cloudflare). Persiste tras 3 reintentos
  con espera y en pruebas separadas por ~15 minutos y más de media hora.
- La documentación oficial (https://api-docs.beta.animethemes.moe/intro/) advierte que
  **"The JSON:API is deprecated and it will be removed"** y recomienda GraphQL.
- Conclusión probable: la REST antigua está caída o siendo retirada. No se pudo comprobar desde el
  entorno del asistente (ver sección 7), solo desde el teléfono del usuario.

### 5.2 GraphQL (`POST https://graphql.animethemes.moe/`)

- El endpoint **sí responde** y devuelve errores de validación GraphQL, o sea que la URL es correcta.
- Mi consulta estaba basada en una página de terceros (mintlify.com, posiblemente autogenerada) y
  **es incorrecta**: el servidor dice que `songPagination` **no tiene el argumento `filter`**.
- Consulta actual (en `Api.findViaGraphql`), que hay que reemplazar:

```graphql
query($title: String!) {
  songPagination(first: 15, filter: { title: { contains: $title } }) {
    data { title animethemes { type sequence slug anime { name images { link facet } } } }
  }
}
```

### 5.3 Qué hacer a continuación (en este orden)

1. **No adivinar el esquema.** Descubrirlo con introspección o con el explorador oficial:
   - GraphiQL: https://graphql.animethemes.moe/graphiql  ·  Sandbox: https://graphql.animethemes.moe/sandbox
   - Introspección: `{ __type(name: "Query") { fields { name args { name type { name kind ofType { name } } } } } }`
   - Ver con exactitud los argumentos de `songPagination` y de `search`, y la forma de la respuesta.
2. Pistas (sin verificar, de documentación de terceros): otras consultas de paginación usaban
   `where: [{ field: "...", value: "..." }]` en lugar de `filter`; existe una consulta
   `search(query: "...")` que agrupa `anime`, `artists`, `series` (puede no incluir canciones);
   la consulta `anime(slug: "...") { name images { link facet } themes { type sequence slug song { title } } }`
   parecía válida. Una estrategia posible: buscar por título de canción y, si la búsqueda directa
   de canciones no existe, resolver anime -> temas y comparar `song.title`.
3. Reemplazar la consulta en `findViaGraphql`, **conservando el parseo defensivo** y la comprobación de
   `errors`. Pedir también los artistas para poder comparar por artista (hoy solo se compara por título).
4. Considerar **quitar o dejar en segundo lugar la REST**: si sigue devuelta 503, hace esperar al
   usuario ~3 s de reintentos antes de probar GraphQL. Lo ideal es GraphQL primero y REST como respaldo.
5. Mantener el mensaje de error con detalle (`HTTP código + inicio del cuerpo`): es lo que permitió
   diagnosticar esto desde capturas del teléfono.
6. Verificar de punta a punta con "Duvet" (BoA), que es el opening de *Serial Experiments Lain*
   (dato de conocimiento general, confirmar en AnimeThemes): debería aparecer el animé, "Opening 1"
   y la miniatura, y guardarse en la Biblioteca.
7. Caso alternativo si AnimeThemes no sirve: buscar otra fuente de datos de openings/endings y
   adaptar `ThemeMatch`. Las APIs de MyAnimeList (Jikan) devuelven temas por animé, no permiten buscar
   por canción de forma directa; habría que evaluar.

## 6. Notas de UI y comportamiento

- Miniatura: del animé, preferencia por la faceta `"Small Cover"`; si no hay, la primera imagen;
  si no hay imagen, se muestra un ícono 🎵. Se carga con Coil `AsyncImage`.
- Solo se guardan en la biblioteca canciones que figuran como OP/ED de algún animé (si no hay animé,
  no habría nombre de animé ni miniatura).
- Botones deshabilitados hasta que exista el token de AudD.
- Con `targetSdk 35` se fuerza edge-to-edge; el `Scaffold` aplica los insets.
- Tema oscuro propio (fondo `#090C1F`, cian `#30DCFF`) conservando el estilo original del repo.

## 7. Cómo se desarrolla y se prueba (restricciones importantes)

- El asistente que escribió esto **no puede compilar localmente**: su entorno no tiene Android SDK y
  su red solo alcanza registros de paquetes y GitHub (no `api.animethemes.moe`, no
  `graphql.animethemes.moe`, no los servidores de Google). Por eso **nada se ha ejecutado salvo en
  el CI de GitHub y en el teléfono del usuario**.
- Ciclo de trabajo real: cambiar código -> push -> GitHub Actions (*Android CI*) compila -> el usuario
  descarga el APK -> lo prueba -> comparte capturas con el mensaje de error.
- El workflow `.github/workflows/android.yml` usa `gradle assembleDebug` (no hay Gradle wrapper en el
  repo) y sube el artefacto `AnimeMusic-debug-apk`. Se ejecuta en push a `main` y en PRs hacia `main`.
- Descarga del APK (el usuario, con sesión de GitHub): Actions -> ejecución del CI -> Artifacts ->
  `AnimeMusic-debug-apk` (zip con `app-debug.apk`). El asistente no pudo bajar el artefacto por
  restricciones de red.

## 8. Historial de Git / PRs

- `main`: contiene el proyecto original (marcador de posición) + PR #1 (reconocimiento, búsqueda de
  animé, biblioteca) + PR #2 (reintentos ante 5xx, User-Agent, botón de reintentar solo la búsqueda).
- Rama `mejora-animethemes-reintentos` / **PR #3** (abierto, sin fusionar): agrega la alternativa
  GraphQL y el mensaje de error detallado. Contiene también este documento. El CI de esta rama
  compila correctamente.
- Flujo usado: rama nueva -> commit -> push -> PR (REST de GitHub, `gh api`; GraphQL de `gh` no
  disponible en la sesión del asistente).

## 9. Lista de verificación al continuar

- [ ] Descubrir el esquema GraphQL real (introspección/GraphiQL).
- [ ] Corregir `findViaGraphql` y poner GraphQL antes que REST.
- [ ] Probar en teléfono con "Duvet" (BoA) y al menos otra canción de anime conocida.
- [ ] Confirmar que se guardan entradas en la Biblioteca con miniatura y que ✕ las elimina.
- [ ] Probar el caso "canción sin animé" (mensaje y que no se guarde).
- [ ] Probar sin internet y con token inválido (mensajes de error claros).
- [ ] Actualizar `README.md` si cambia la fuente de datos.
- [ ] Fusionar el PR #3 (o su sucesor) y comprobar el CI en `main`.


## 10. Corrección aplicada: búsqueda GraphQL (2026-12-06)

Se revisó el esquema fuente del servidor oficial `AnimeThemes/animethemes-server` (graphql/schema.graphql,
search.graphql y los modelos Song, AnimeTheme, Anime, Image, Artist y Performance).

Hallazgos confirmados en el esquema:
- La consulta raíz disponible es `search(search: String!, first: Int, page: Int)`; no existe `songPagination`
  con argumento `filter`.
- `Search.songs` devuelve canciones.
- `Song.title` es un objeto `SongTitle` con `romaji` y `native`, no una cadena.
- `Song.performances` permite llegar a `artist.name.main`.
- `Song.animethemes` contiene `type`, `sequence`, `slug` y `anime`.
- `Anime.title.romaji` y `Anime.images { link facet }` entregan título y miniaturas.

Cambios aplicados en `Api.kt` en la rama `mejora-animethemes-reintentos`:
1. GraphQL pasa a ser la fuente principal; REST queda como respaldo solo si GraphQL falla.
2. Se reemplaza la consulta inválida por `search(search: $search, first: 20)` y se leen `search.songs`.
3. Se adapta el parseo a `SongTitle.romaji/native` y `Anime.title.romaji`.
4. Se consultan las actuaciones para priorizar coincidencias de artista, sin descartar una coincidencia válida por título si no hay artista coincidente.
5. Se conserva el manejo de errores GraphQL/HTTP y el parseo defensivo.
6. Los reintentos se reducen a dos intentos para no prolongar demasiado la espera.

**Importante:** el esquema se verificó leyendo el código fuente oficial en GitHub, pero no se pudo ejecutar una petición POST al endpoint GraphQL desde este entorno. La compilación de CI y la prueba real en el teléfono siguen siendo necesarias para confirmar la respuesta en producción. La búsqueda REST sigue siendo un respaldo y puede continuar fallando con HTTP 503.


## 11. Diagnóstico de prueba en teléfono: ImageConnection (2026-12-06)

Las dos capturas más recientes muestran que AudD reconoce correctamente las canciones, pero AnimeThemes devuelve:

`Cannot query field "link" on type "ImageConnection".`

La causa es que `Anime.images` no devuelve directamente una lista de `Image`, sino una conexión GraphQL. Se verificó en el esquema oficial y en el consumidor de referencia ToshY/animethemes-moe-tracker, cuyo query usa `images(first: 100) { nodes { id facet path } }`.

Corrección aplicada en `Api.kt` en la rama `fix-animethemes-graphql-search`:
- La selección de imágenes ahora usa `images(first: 10) { nodes { link facet } }`.
- `pickThumbnail()` ahora admite la conexión GraphQL por `nodes` y `edges.node`, además del array REST antiguo.
- La selección prioriza la faceta `SMALL_COVER` / `Small Cover` y luego la primera imagen disponible.

Fuentes verificadas:
- Esquema oficial AnimeThemes: `Anime.images` está declarado como conexión.
- Consumidor de referencia: `ToshY/animethemes-moe-tracker`, `Taskfile.yml`, consulta `ANIME_QUERY`, que usa `images(first: 100) { nodes { ... } }`.

Pendiente: ejecutar CI y probar de nuevo en el teléfono. No se ha confirmado todavía la respuesta de producción ni la miniatura.


## 12. Rediseño según las imágenes de referencia (2026-12-06)

Se aplicó el diseño neón/anime de las tres imágenes que envió el usuario.

- **Ícono:** la tercera imagen (chico con audífonos). Ícono adaptativo (API 26+, fondo `#0B1030`) más PNG clásicos
  (cuadrado redondeado y redondo) en todas las densidades. Generados con Pillow a partir de la imagen original;
  recortan ~12 % del borde para quitar las esquinas negras.
- **Inicio:** cielo nocturno (degradado, luna con brillo, torii tenue, pétalos), logotipo "Anime Music", mascota,
  botón circular grande "Comenzar a identificar" con ondas laterales (se animan al escuchar), panel con las cuatro
  características y barras de ecualizador animadas. El menú (☰) abre: Biblioteca, Identificar desde archivo y Token de AudD.
- **Resultado:** carátula real del animé, CANCIÓN / ARTISTA / ANIME / TIPO, panel "¡Canción identificada!" y la lista
  "Otras apariciones" con los demás openings/endings donde figura la misma canción. Botón "Nueva identificación".
- **Biblioteca:** tarjetas con miniatura, canción, artista, animé y chip Opening/Ending.
- **Archivos nuevos:** `Components.kt` (fondo, ecualizador, íconos dibujados), recursos en `res/` (íconos, `mascot.png`,
  colores y tema). `MainActivity.kt` reescrito. Dependencia añadida: `material-icons-core`.

### Diferencias deliberadas respecto a las imágenes
- **No hay porcentaje de coincidencia (96 %, 78 %, 64 %):** AudD y AnimeThemes no entregan ese dato; mostrarlo sería
  inventarlo. En su lugar el panel dice "¡Canción identificada!" y si se guardó en la biblioteca.
- **No hay "Temporada":** AnimeThemes no la devuelve en la consulta actual. Se podría pedir `anime.year/season`.
- **No hay botón de reproducir:** requeriría el video del opening (AnimeThemes lo ofrece; pendiente).
- **Ilustraciones de fondo:** el personaje de las imágenes de referencia está horneado junto con los textos, así que no
  se pudo reutilizar como fondo; el fondo se dibuja con Compose y se usa la ilustración del ícono como mascota.
  Si el usuario entrega el personaje y el fondo como imágenes sueltas (PNG), se pueden integrar tal cual.


## 13. Ajustes: sin archivo de audio y tiempo de escucha elegible (2026-12-06)

- Se eliminó la opción "Identificar desde archivo" (menú, selector de archivos, `identifyFile` y `copyToCache`).
  Ahora el reconocimiento es solo por micrófono. Las secciones anteriores que mencionan el archivo (límite de ~10 MB,
  botón "Seleccionar archivo") quedan obsoletas.
- Nuevo selector **TIEMPO DE ESCUCHA** en la pantalla de inicio (5, 10, 15 o 20 s). Se guarda en SharedPreferences
  (`listen_seconds`, por defecto 20 s) y se aplica a la siguiente grabación. Solo se puede cambiar en reposo.
- Nota: AudD indica que el endpoint estándar procesa unos 12 s de audio por solicitud; las opciones de 15 y 20 s podrían
  no aportar más precisión que 10-12 s (sin verificar).
