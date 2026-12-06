# Anime Music

Proyecto Android inicial para identificar canciones de anime.

## Estado actual

Esta primera versión contiene una pantalla inicial y la selección de archivos de audio. El botón de micrófono es todavía un marcador de posición. **Aún no existe reconocimiento musical real ni una base de datos de canciones/anime**; tampoco se deben interpretar coincidencias de demostración como detecciones reales.

## Requisitos

- Android Studio / JDK 17
- Android Gradle Plugin 8.7.3
- Gradle 8.9
- Android SDK 35

## Compilar

En Android Studio: abrir la carpeta del repositorio y ejecutar **Build > Build APK(s)**. El APK de depuración se genera en `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions compila automáticamente en cada push a `main` y permite descargar el APK como artefacto cuando la compilación termina correctamente.
