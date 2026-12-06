# Anime Music

App Android para identificar canciones de anime: graba con el micrófono (5, 10, 15 o 20 s a elegir), reconoce la canción y muestra en qué animé y en qué opening/ending se usó.

## Qué hace

- **Reconocimiento de audio** con [AudD](https://audd.io) (solo micrófono; el tiempo de escucha se elige en la pantalla de inicio).
- **Animé, opening/ending y carátula** desde la API pública de [AnimeThemes](https://api.animethemes.moe) (sin clave).
- **Biblioteca** local con las canciones ya analizadas: nombre de la canción, nombre del animé, tipo (Opening/Ending) y miniatura. Se puede borrar con ✕.

Solo se guardan en la biblioteca las canciones que figuran como opening/ending en AnimeThemes. Las coincidencias dependen de que esa base de datos tenga el tema; si no está, la app lo indica.

## Token de AudD

Consigue un token gratuito en <https://dashboard.audd.io> y escríbelo la primera vez que abras la app. Se guarda **solo en el teléfono**: no está en el código, ni en el repositorio, ni dentro del APK (importante porque el repositorio es público y los APK del CI se pueden descargar).

## Requisitos

- Android Studio / JDK 17
- Android Gradle Plugin 8.7.3
- Gradle 8.9
- Android SDK 35

## Compilar

En Android Studio: abrir la carpeta del repositorio y ejecutar **Build > Build APK(s)**. El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions compila automáticamente en cada push a `main` y permite descargar el APK como artefacto (`AnimeMusic-debug-apk`) cuando la compilación termina correctamente.
