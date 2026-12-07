# Anime Music — documentación funcional y técnica

> Documento de referencia compartido para desarrollo asistido por IA y mantenimiento humano.
> **Regla de sincronización:** cualquier cambio funcional, visual, de arquitectura, seguridad o dependencias debe reflejarse en este archivo dentro del mismo cambio de código. Claude y ChatGPT deben leer primero esta documentación y verificar el código fuente cuando exista una diferencia.

- Repositorio: https://github.com/coxs421/AnimeMusic
- Paquete Android: `com.ercris.animemusic`
- Versión de aplicación en el código base: **0.41** (`versionCode = 41`)
- Plataforma: Android nativo, Kotlin + Jetpack Compose + Material 3
- SDK: `minSdk 23`, `compileSdk 35`, `targetSdk 35`
- JDK: 17
- Estado de referencia de esta documentación: 2026-12-06

---

## 1. Propósito de la aplicación

Anime Music identifica canciones mediante el micrófono del teléfono y determina si la canción aparece asociada a uno o más openings/endings de anime. Los resultados pueden guardarse en una biblioteca local para consultarlos después y abrir búsquedas de la canción en servicios de streaming.

La aplicación debe conservar los metadatos originales que entrega AudD. Las variantes de búsqueda para plataformas externas son consultas auxiliares: nunca deben modificar el título o artista guardado.

## 2. Diseño visual aprobado

Las maquetas de referencia están versionadas en el repositorio:

- `docs/diseno/referencia-inicio-biblioteca.png`: propuesta de pantalla de inicio y biblioteca.
- `docs/diseno/referencia-resultado.png`: propuesta de pantalla de resultado.
- `docs/diseno/README.md`: breve descripción de esos recursos.

### 2.1 Lenguaje visual

- Tema oscuro, con fondos azul noche y degradados azul/violeta.
- Cian y violeta neón para bordes, estados activos, botones y acentos.
- Tipografía de alto contraste, títulos destacados y tarjetas con esquinas redondeadas.
- Mascota anime con cabello violeta, reflejos cian y audífonos. El recurso principal está en `app/src/main/res/drawable-nodpi/mascot.png`; los recursos de launcher se encuentran en `res/drawable-nodpi` y `res/mipmap-*`.
- Fondos, ondas y ecualizadores se dibujan con Compose en `Components.kt`.

### 2.2 Pantalla Inicio

La pantalla de inicio debe mantener:
- Marca/título Anime Music y acceso rápido al menú.
- Mascota como elemento visual protagonista.
- Botón central circular para iniciar la identificación por micrófono.
- Animación/ondas durante la captura y estado de progreso durante las consultas.
- Selector de duración de escucha.
- Resumen de las capacidades: canción, artista, anime y opening/ending.
- Ecualizador decorativo animado.
- Navegación inferior: **Inicio**, **Biblioteca** y **Ajustes**.

**Diferencia intencional respecto de la maqueta:** la imagen de referencia incluye un botón para seleccionar archivos de audio y muestra 20 segundos. La versión funcional actual identifica únicamente por micrófono y permite elegir **6 o 12 segundos** (12 segundos por defecto). No volver a añadir selección de archivos ni cambiar las duraciones sin una solicitud explícita del usuario.

### 2.3 Biblioteca

La biblioteca debe presentar:
- Título “Mi Biblioteca” y cantidad de canciones/temas guardados.
- Búsqueda por título, artista, anime o tipo de tema.
- Dos vistas: **Canciones encontradas** y **Favoritos**.
- Tarjetas con miniatura, título, artista, anime y etiqueta Opening/Ending con secuencia cuando existe.
- Acción para marcar/desmarcar favorito.
- Acción para eliminar una entrada.
- Acceso desplegable a los enlaces de búsqueda de streaming.

La pestaña Favoritos es un filtro de las entradas guardadas, no una segunda biblioteca independiente. El estado favorito se persiste junto con cada entrada en el archivo cifrado.

### 2.4 Resultado de identificación

Debe mostrar:
- Título de la canción y artista identificados.
- Anime asociado y tipo de tema (Opening o Ending) cuando AnimeThemes entrega coincidencias.
- Miniatura del anime, si existe; si no, un recurso de respaldo.
- Estado de identificación y de guardado.
- Otras apariciones de la canción en otros animes/openings/endings.
- Enlaces de búsqueda a YouTube, Spotify, Apple Music y Tidal.
- Selector de variante de consulta para las plataformas externas.
- Acción “Nueva identificación” y acceso a la biblioteca.

**No representar como datos reales los elementos ficticios de la maqueta:**
- No mostrar porcentajes de coincidencia (96 %, 78 %, 64 %). AudD y la consulta actual de AnimeThemes no entregan un porcentaje verificable.
- No mostrar temporada si no se obtiene explícitamente de una fuente.
- No mostrar un botón de reproducción de opening si no existe una URL de video válida y una implementación real.
- No inventar canciones, artistas, animes, miniaturas ni coincidencias de ejemplo en producción.

### 2.5 Ajustes

La pantalla Ajustes contiene:
- Configuración del token personal de AudD.
- Estado de configuración del token (sin mostrar el secreto).
- Selector de duración de escucha (6 o 12 segundos).
- Información de versión de la aplicación.

---

## 3. Funcionalidades y flujos

### 3.1 Configuración inicial

1. El usuario obtiene su token desde el panel de AudD: https://dashboard.audd.io/
2. Introduce el token desde Ajustes o cuando intenta identificar sin haber configurado uno.
3. La aplicación cifra el token antes de persistirlo.
4. El permiso `RECORD_AUDIO` se solicita al iniciar la primera captura, no al instalar la aplicación.
5. El permiso `INTERNET` permite las consultas HTTPS a los servicios externos.

El token nunca debe estar escrito en el código fuente, en `BuildConfig`, en el APK, en archivos versionados ni en variables de CI.

### 3.2 Identificación por micrófono

1. El usuario pulsa el botón Identificar.
2. Si no existe token, se abre el diálogo de configuración.
3. Si falta permiso de micrófono, Android solicita autorización.
4. `MainViewModel.listen()` inicia `Recorder` y actualiza la cuenta regresiva.
5. El tiempo de captura es el seleccionado por el usuario: 6 o 12 segundos.
6. El audio se graba como M4A/AAC, 44.1 kHz y 128 kbps en `cacheDir/sample.m4a`.
7. El archivo se envía a AudD por HTTPS.
8. El audio temporal se elimina al terminar el análisis, incluso si la petición falla o se cancela. Si la grabación falla o se aborta, también se elimina el archivo parcial.

La aplicación actual **no permite importar un archivo de audio**. Esa opción fue retirada deliberadamente de la versión funcional.

### 3.3 Reconocimiento con AudD

- Endpoint: `https://api.audd.io/`
- Método: POST multipart.
- Campos: `api_token` y `file`.
- Cliente HTTP: OkHttp.
- Resultado normalizado: `Song(title, artist, album?)`.
- Si AudD devuelve una canción, se conserva el título y artista tal como fueron recibidos.
- Si no hay coincidencia, la UI muestra el mensaje:
  “Tuvimos problemas para identificar tu canción, es probable que aún no la conozcamos, intenta otra vez.”
- Los errores de red/API se presentan como estado de fallo, sin inventar resultados.

### 3.4 Búsqueda de openings/endings con AnimeThemes

- Fuente principal: GraphQL en `https://graphql.animethemes.moe/`.
- Respaldo: REST en `https://api.animethemes.moe/song`, si GraphQL falla.
- GraphQL usa `search(search: ..., first: 20)` y consulta canciones, actuaciones/artistas, animethemes, anime e imágenes.
- El título se normaliza para comparar letras y dígitos sin distinguir mayúsculas/minúsculas.
- Se exige coincidencia de título normalizado; cuando hay coincidencia de artista, se prioriza.
- Se extraen anime, tipo OP/ED, secuencia, slug y miniatura.
- La selección de miniatura prioriza la faceta Small Cover cuando está disponible y utiliza una imagen alternativa si no.
- Se aplican reintentos limitados ante errores temporales de red/HTTP.

Si AnimeThemes falla después de que AudD reconoció la canción:
- La aplicación conserva la canción identificada.
- Muestra el detalle del error.
- Permite reintentar únicamente la búsqueda de anime, sin volver a grabar audio ni consumir otra consulta de AudD.

Si la consulta se completa pero no encuentra coincidencias, se muestra la canción identificada sin anime y no se guarda en biblioteca como opening/ending.

### 3.5 Biblioteca local

Cada entrada contiene:
- `songTitle`
- `artist`
- `anime`
- `type` (OP o ED)
- `sequence` (opcional)
- `thumbnail` (opcional)
- `savedAt` (timestamp)
- `isFavorite` (booleano)

La clave lógica para evitar duplicados se construye con título, artista, anime, tipo y secuencia. Reidentificar una canción no debe borrar el estado favorito que ya tenía una entrada equivalente.

Acciones disponibles:
- Buscar por título, artista, anime o etiqueta.
- Mostrar todas las entradas.
- Filtrar favoritos.
- Marcar/desmarcar favoritos.
- Eliminar entradas.
- Expandir enlaces de streaming.

### 3.6 Búsqueda en plataformas de streaming

Plataformas disponibles:
- YouTube
- Spotify
- Apple Music
- Tidal

`StreamingSearch.kt` genera consultas de respaldo para títulos complejos, en especial títulos japoneses:
1. Título original + artista.
2. Original + artista + anime.
3. Variante con puntuación normalizada.
4. Palabras latinas ya presentes en el título.
5. Romanización de hiragana/katakana cuando el dispositivo soporta ICU (Android 10+).

Los kanji se conservan; no se intenta adivinar su lectura. El selector permite elegir manualmente la variante. Las variantes se usan solo para las búsquedas externas, no para AudD ni para alterar los datos de la canción.

---

## 4. Arquitectura del proyecto

Un único módulo Android: `app`. Código Kotlin en `app/src/main/java/com/ercris/animemusic/`.

| Archivo | Responsabilidad |
|---|---|
| `MainActivity.kt` | Navegación Compose, pantallas Inicio/Biblioteca/Ajustes/Resultado, diálogos y enlaces de streaming. |
| `MainViewModel.kt` | Estado de UI, captura, coordinación AudD/AnimeThemes, guardado, favoritos y eliminación. |
| `Api.kt` | Cliente OkHttp para AudD y AnimeThemes (GraphQL principal, REST de respaldo), parseo y miniaturas. |
| `Recorder.kt` | Ciclo de vida de MediaRecorder, grabación M4A/AAC, abortar y limpiar archivos temporales. |
| `Library.kt` | Modelo `LibraryEntry`, etiquetas OP/ED y almacenamiento cifrado de biblioteca. |
| `SecureStorage.kt` | Cifrado AES-GCM y gestión de clave mediante Android Keystore; token seguro. |
| `StreamingSearch.kt` | Generación de variantes de consulta para plataformas externas. |
| `Components.kt` | Paleta, fondo, ecualizador e iconografía dibujada con Compose. |
| `res/drawable-nodpi/mascot.png` | Ilustración de la mascota. |
| `res/mipmap-*` | Iconos de launcher por densidad y formato. |

### 4.1 Estados de interfaz

`UiState` incluye:
- `Idle`: listo para escuchar.
- `Listening(secondsLeft)`: captura de audio y cuenta regresiva.
- `Searching(msg)`: consulta a AudD o AnimeThemes.
- `Result(song, themes)`: canción identificada y búsqueda AnimeThemes completada.
- `ThemesUnavailable(song, msg)`: AudD tuvo éxito, AnimeThemes no está disponible; permite reintentar solo esa etapa.
- `NotFound(msg)`: AudD no encontró coincidencia.
- `Failure(msg)`: fallo de configuración, grabación, almacenamiento u operación.

### 4.2 Dependencias principales

Consultar siempre `app/build.gradle.kts` para las versiones exactas. Dependencias principales actuales:
- AndroidX Core KTX.
- Activity Compose.
- Lifecycle ViewModel Compose.
- Jetpack Compose UI y Material 3.
- Material Icons Core.
- OkHttp 4.12.0.
- Coil Compose 2.7.0.
- Kotlinx Coroutines Android.

Configuración actual: Android Gradle Plugin 8.7.3, Kotlin 2.0.21, Compose compiler plugin, Java 17, compile/target SDK 35 y min SDK 23.

---

## 5. Seguridad y privacidad

### 5.1 Token de AudD

- El token lo proporciona el usuario en la aplicación.
- Se cifra con AES-256-GCM (`AES/GCM/NoPadding`).
- La clave se genera y conserva en Android Keystore con alias `anime_music_local_aes_v1`; no se exporta como dato normal de la app.
- El valor cifrado se almacena en SharedPreferences bajo `audd_token_encrypted`.
- Se migran instalaciones antiguas desde `audd_token` en texto plano y se elimina la preferencia antigua tras una migración correcta.
- El token nunca se debe imprimir en logs ni incluir en mensajes de error.

### 5.2 Biblioteca

- La biblioteca se serializa como JSON en memoria, pero se guarda cifrada en `filesDir/library.enc`.
- Se usa AES-256-GCM y AAD `anime-library-v1`.
- La migración desde `library.json` cifra el contenido antes de eliminar el archivo antiguo.
- Si falla el descifrado, la aplicación conserva el archivo cifrado y presenta un error; no debe sustituir los datos por una biblioteca vacía ni sobrescribir el archivo dañado.
- Los favoritos se guardan dentro del mismo contenido cifrado.

### 5.3 Audio temporal y permisos

- El audio capturado se almacena temporalmente en caché y se elimina al completar o fallar el análisis.
- `Recorder.abort()` libera MediaRecorder y elimina cualquier archivo parcial.
- Permisos declarados: `RECORD_AUDIO` e `INTERNET`.
- Las llamadas a servicios externos utilizan HTTPS.

### 5.4 Copias de seguridad y límites

- `AndroidManifest.xml` define `android:allowBackup="false"` para evitar que los archivos cifrados y las preferencias se restauren separados de la clave local del Keystore.
- Consecuencia: la biblioteca y el token no se transfieren automáticamente al cambiar de teléfono ni se recuperan automáticamente tras reinstalar.
- El cifrado protege datos en reposo, pero no evita que un dispositivo rooteado/comprometido inspeccione memoria mientras la aplicación está abierta o después de obtener control del sistema.
- No prometer protección absoluta contra un atacante con control del dispositivo.

---

## 6. Compilación, CI y pruebas

Workflow: `.github/workflows/android.yml`.

El flujo de integración continua ejecuta la compilación Android y publica el APK de depuración como artefacto de GitHub Actions. Revisar el resultado de la ejecución asociada al commit actual antes de afirmar que una versión compila correctamente. Una modificación enviada al repositorio no equivale a una compilación verificada.

### 6.1 Verificación funcional recomendada

- [ ] Compilar APK Debug en GitHub Actions.
- [ ] Instalar/actualizar desde una versión anterior con token y biblioteca existentes.
- [ ] Confirmar migración del token a `audd_token_encrypted`.
- [ ] Confirmar migración de `library.json` a `library.enc`.
- [ ] Reiniciar la app y comprobar que la biblioteca se descifra correctamente.
- [ ] Identificar canción por micrófono con 6 y 12 segundos.
- [ ] Probar token ausente, token inválido, falta de permiso y falta de conexión.
- [ ] Confirmar que el audio temporal se elimina en éxito, fallo y cancelación.
- [ ] Confirmar búsqueda AnimeThemes, resultados OP/ED, miniaturas y reintento.
- [ ] Confirmar biblioteca, búsqueda, favoritos, persistencia de favoritos y eliminación.
- [ ] Confirmar enlaces de YouTube, Spotify, Apple Music y Tidal.
- [ ] Confirmar que el diseño se adapta a pantallas pequeñas y a insets del sistema.
- [ ] Confirmar que no hay datos de ejemplo ni porcentajes de coincidencia inventados.

No marcar pruebas como completadas sin resultados observables en CI o en un dispositivo.

---

## 7. Reglas para futuras modificaciones (Claude / ChatGPT / colaboradores)

1. Leer este archivo y revisar el estado real de la rama antes de editar.
2. Trabajar en una rama nueva basada en la versión más reciente que contenga las funcionalidades y correcciones de seguridad aprobadas.
3. No revertir ni duplicar búsqueda inteligente, búsqueda AnimeThemes, enlaces de streaming, cifrado, migraciones ni limpieza de audio.
4. No introducir tokens, claves ni datos personales en el repositorio.
5. No añadir porcentajes, temporadas, reproducción de video u otros datos que las APIs no proporcionen.
6. Mantener la identificación por micrófono y las duraciones 6/12 segundos, salvo solicitud explícita de cambio.
7. Mantener la biblioteca cifrada; cualquier campo nuevo debe incluirse en la serialización/deserialización cifrada y tener migración compatible.
8. Al cambiar la UI, conservar los flujos de estado, accesibilidad, navegación atrás, permisos y estados de error.
9. Actualizar este archivo en el mismo PR cuando cambie el comportamiento, la interfaz, la arquitectura, la seguridad, las dependencias o el proceso de pruebas.
10. En la documentación, separar claramente lo implementado, lo probado y lo pendiente. No presentar una propuesta visual como funcionalidad ya implementada.

## 8. Historial reciente relevante

- **0.41 / versionCode 41:** búsqueda inteligente de títulos para plataformas de streaming y limpieza de la rama de funcionalidad.
- **Seguridad local:** cifrado AES-256-GCM de biblioteca y token con Android Keystore; migración desde almacenamiento anterior en texto plano; desactivación de backup Android; limpieza robusta de audio temporal.
- **Diseño de referencia:** se incorporan las dos maquetas de `docs/diseno/`; se ajusta Inicio, navegación inferior, Ajustes y Biblioteca con búsqueda y favoritos persistentes.
- Los cambios de seguridad y diseño deben verificarse en CI y dispositivo antes de etiquetar una nueva versión estable.

---

## 9. Fuente de verdad

Cuando haya discrepancias:
1. El código fuente y el manifiesto determinan lo que la aplicación realmente hace.
2. Este documento debe actualizarse para reflejar el código aprobado.
3. Las imágenes de `docs/diseno/` son referencias visuales, no especificaciones de datos ni autorización para inventar funciones.
4. Los cambios no fusionados en otras ramas no se consideran parte de `main` hasta que el PR correspondiente se integre.
