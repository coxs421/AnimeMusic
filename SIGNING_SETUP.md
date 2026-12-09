# Firma persistente de Anime Music

Desde 0.64-beta, GitHub Actions y Gradle exigen una keystore persistente. Si falta algún secreto o no coincide el certificado, la compilación falla: no se genera un APK con una clave debug temporal.

## 1. Crear una keystore permanente

En Termux (Android) o en un equipo con Java, instala/dispón de OpenJDK y ejecuta:

```bash
keytool -genkeypair -v \
  -keystore animemusic-signing.jks \
  -alias animemusic \
  -keyalg RSA -keysize 2048 -validity 10000
```

Usa contraseñas robustas y diferentes para el almacén y la clave si lo prefieres. Anota el alias y ambas contraseñas en un gestor de contraseñas. No compartas esos valores en el chat ni los subas al repositorio.

La keystore es irremplazable para las actualizaciones futuras. Conserva al menos dos copias de respaldo cifradas en ubicaciones seguras. No guardes la única copia en el teléfono donde se compila.

Convierte el archivo a Base64 en una sola línea:

```bash
base64 animemusic-signing.jks | tr -d '\n'
```

Copia la salida completa de forma privada. No la publiques en archivos, issues, PR o logs.

## 2. Configurar GitHub Actions Secrets

En el repositorio abre **Settings → Secrets and variables → Actions → New repository secret** y crea:

| Nombre | Valor |
|---|---|
| `ANIMEMUSIC_KEYSTORE_BASE64` | Contenido Base64 completo del JKS |
| `ANIMEMUSIC_KEYSTORE_PASSWORD` | Contraseña del almacén |
| `ANIMEMUSIC_KEY_ALIAS` | Alias creado (por ejemplo, `animemusic`) |
| `ANIMEMUSIC_KEY_PASSWORD` | Contraseña de la clave |

No envíes las contraseñas ni el Base64 al asistente. Configúralos directamente en GitHub.

## 3. Validación automática

El workflow:
1. Rechaza la compilación si falta cualquiera de los cuatro secretos.
2. Decodifica el JKS y valida contraseña y alias.
3. Configura Gradle para firmar las variantes debug y release con esa keystore.
4. Comprueba que el SHA-256 del certificado dentro del APK coincide con el certificado exportado del JKS.
5. Publica el SHA-256 en el resumen de GitHub Actions.

Mientras se utilice el mismo JKS y alias, el certificado será el mismo en las compilaciones posteriores. No generes otra keystore para una actualización.

## 4. Migración desde APK temporales 0.62/0.63

Los APK anteriores se firmaron con claves temporales distintas. Android no permite actualizarlos con el certificado nuevo. Para la primera instalación estable:
1. Configura los cuatro secretos.
2. Descarga el APK 0.64-beta generado con firma persistente.
3. Respalda la keystore y sus contraseñas.
4. Desinstala la instalación temporal anterior e instala el APK 0.64-beta.
5. Selecciona nuevamente la carpeta SAF compartida.
6. Introduce la contraseña de recuperación del token una vez. Después, esta instalación recordará el acceso usando Android Keystore.

Los archivos de la carpeta SAF (biblioteca y token cifrado) no son datos privados de la app y normalmente permanecen al desinstalar, pero el permiso SAF debe concederse otra vez.

## 5. Recuperación y respaldo

- Guarda el archivo JKS original y sus contraseñas en un gestor seguro.
- Mantén dos copias cifradas del JKS en ubicaciones independientes.
- Si se pierde el JKS o alguna contraseña, no será posible firmar actualizaciones compatibles con las instalaciones existentes.
- Nunca regeneres una keystore para sustituir la anterior.

## 6. Almacenamiento del token AudD

Desde 0.65-beta, los tokens nuevos se guardan sin contraseña en el archivo `audd_token.txt`, dentro de la carpeta compartida SAF seleccionada por el usuario y junto a `library.json`. Después de reinstalar, basta con volver a conceder acceso a esa misma carpeta para recuperar ambos datos.

**Importante:** el token queda en texto legible dentro de la carpeta. Cualquier aplicación o persona con acceso de lectura a esa carpeta podría obtenerlo. Esta decisión prioriza la recuperación sencilla frente al cifrado con contraseña.

Los tokens cifrados creados en versiones anteriores (`audd_token.enc`) se migran al nuevo formato cuando Android Keystore todavía permite el desbloqueo automático. Si no, se solicitará la contraseña antigua una única vez para completar la migración.
