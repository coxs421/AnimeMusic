# Configurar firma persistente de APK

Anime Music 0.62-beta cambia a un nuevo identificador de aplicación. Para que Android acepte las futuras versiones como actualizaciones, todos los APK deben conservar exactamente el mismo certificado de firma.

El workflow de GitHub Actions admite una keystore persistente. Si no se configuran los secretos, la compilación usa la clave debug temporal del runner y **no debe instalarse como versión de uso continuo**, porque una compilación posterior podría tener otra firma.

## 1. Crear una keystore

En un equipo con Java/Android SDK o en Termux para Android, ejecuta:

```bash
keytool -genkeypair -v \
  -keystore animemusic-signing.jks \
  -alias animemusic \
  -keyalg RSA -keysize 2048 -validity 10000
```

Guarda en un lugar seguro la contraseña del almacén, la contraseña de la clave y el alias. No pierdas el archivo `animemusic-signing.jks`: sin él no podrás firmar futuras actualizaciones compatibles.

Convierte el archivo a Base64 en una sola línea:

```bash
base64 -w 0 animemusic-signing.jks
```

En Termux, si `-w 0` no está disponible, usa:

```bash
base64 animemusic-signing.jks | tr -d '\n'
```

## 2. Crear GitHub Actions Secrets

En el repositorio, abre **Settings → Secrets and variables → Actions → New repository secret** y crea estos cuatro secretos:

| Nombre | Valor |
|---|---|
| `ANIMEMUSIC_KEYSTORE_BASE64` | Contenido Base64 completo del archivo JKS |
| `ANIMEMUSIC_KEYSTORE_PASSWORD` | Contraseña del almacén |
| `ANIMEMUSIC_KEY_ALIAS` | `animemusic` (o el alias que elegiste) |
| `ANIMEMUSIC_KEY_PASSWORD` | Contraseña de la clave |

No publiques el JKS, las contraseñas ni el contenido Base64 en el repositorio, issues, PR o registros de Actions.

## 3. Validar antes de instalar

1. Configura los cuatro secretos antes de descargar e instalar el APK 0.62-beta.
2. Ejecuta el workflow desde **Actions → Android CI → Run workflow** o vuelve a ejecutar el workflow de la PR.
3. Comprueba que el paso **Configure persistent APK signing** indique que la firma persistente está configurada.
4. Descarga el artefacto `AnimeMusic-debug-apk`.
5. Conserva una copia segura de la keystore y sus contraseñas.

No instales un APK compilado con firma temporal si pretendes actualizarlo con versiones posteriores firmadas con la keystore persistente. Si ya instalaste uno temporal, Android puede rechazar la actualización cuando cambie el certificado; en ese caso habrá que exportar los datos o reinstalar.

## 4. Identidad de la aplicación

La versión nueva utiliza `com.ercris.animemusic.next`. La app anterior `com.ercris.animemusic` se considera independiente y puede permanecer instalada. Las actualizaciones de 0.62-beta en adelante deben mantener el nuevo identificador y la misma keystore.
