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

- **Hallazgo adicional (regresión de iteración 58):** el sufijo `[2021]` no era la única causa. AudD devuelve `KISIDA KYODAN & THE AKEBOSI ROCKETS`, mientras AnimeThemes acredita `Kishida Kyoudan & The Akeboshi Rockets`. La diferencia de romanización impedía validar al artista, incluso después de normalizar el título.
- **Severidad:** alta — una identificación correcta quedaba sin asociación con el anime.
- **Corrección adicional:** se añadieron alias de romanización específicos y conservadores para `KISIDA/KISHIDA`, `KYODAN/KYOUDAN` y `AKEBOSI/AKEBOSHI`. No se relajó la obligación de validar el artista ni el umbral general de similitud.
- **Pruebas añadidas:** título AudD `HIGHSCHOOL OF THE DEAD[2021]` + artista AudD debe coincidir con título AnimeThemes `HIGHSCHOOL OF THE DEAD` + crédito `Kishida Kyoudan & The Akeboshi Rockets`; artista distinto debe seguir siendo rechazado.
- **Validación:** pruebas unitarias y CI pendientes; requiere prueba en dispositivo.
- **Lección aprendida:** la normalización de metadatos debe contemplar variantes conocidas de romanización entre proveedores, sin convertir el artista en un criterio permisivo.
- **Validación en dispositivo (confirmada por el usuario):** la búsqueda ya reconoce correctamente la canción y su asociación con el anime.
- **Estado:** corrección funcional confirmada por el usuario; PR pendiente de CI final y aprobación para merge.
- **Nota:** esta confirmación valida el caso reportado; no implica que todos los casos de búsqueda estén cubiertos.

## Iteración 59 — 0.59-beta
- **Objetivo:** desacoplar el reconocimiento acústico de la consulta de metadatos de anime para permitir evaluar e incorporar proveedores alternativos sin alterar la lógica de AnimeThemes, biblioteca o interfaz.
- **Hallazgo:** la llamada HTTP de AudD estaba implementada dentro de `Api.kt`, junto con las consultas GraphQL/REST de AnimeThemes. `MainViewModel` dependía directamente de ese método y de la configuración específica del token AudD.
- **Severidad:** media — el acoplamiento dificultaba sustituir o comparar arquitecturas de reconocimiento y ampliaba el impacto de futuros cambios.
- **Cambios:** crear el contrato `MusicRecognitionProvider`; encapsular AudD en `AudDRecognitionProvider`; mover la consulta de anime a `AnimeThemesApi`; inyectar el proveedor actual en `MainViewModel` manteniendo el token local y el comportamiento de usuario.
- **Alcance excluido:** no se incorpora otro proveedor, no se cambia el formato de audio, la duración de captura, la interfaz, biblioteca ni la asociación canción-anime.
- **Pruebas:** pendientes de Android CI y revisión del diff. Debe verificarse que AudD conserva el mismo multipart, tratamiento de respuestas y metadatos.
- **Validación en dispositivo:** pendiente.
- **Estado:** refactorización en rama `refactor/music-recognition-providers`; no integrada en `main`.
- **Lección aprendida:** cada motor de reconocimiento debe implementar un contrato común y entregar el mismo modelo `Song`; la consulta AnimeThemes debe permanecer independiente del proveedor que identificó el audio.

## Iteración 60 — 0.60-beta
- **Objetivo:** recuperar asociaciones de AnimeThemes cuando una canción no tiene créditos de artista y comunicar explícitamente esa limitación.
- **Hallazgo:** el comparador exigía artista acreditado en todas las coincidencias; por ello descartaba entradas cuyo título coincidía exactamente pero AnimeThemes devolvía la lista de artistas vacía.
- **Severidad:** media — canciones reconocidas correctamente por AudD podían quedar sin asociación a su anime.
- **Corrección:** se habilita una excepción únicamente si AnimeThemes no devuelve ningún artista y el título normalizado coincide exactamente. Si existe cualquier artista acreditado, se mantiene la validación estricta contra AudD. Se priorizan coincidencias con artista y, solo si no hay ninguna, se toma la primera entrada sin artista con título exacto.
- **Interfaz:** se agrega una advertencia en el resultado: “Coincidencia con información incompleta”. Se informa que AnimeThemes no contiene el artista y que se muestra el artista identificado por AudD.
- **Alcance excluido:** no se cambia AudD, la captura de audio, los enlaces de streaming, la biblioteca ni la navegación.
- **Pruebas añadidas:** seis pruebas unitarias para título exacto sin artista, normalización Unicode/case/puntuación, título distinto, artista acreditado diferente, sufijo de versión y conservación del rechazo del comparador normal cuando falta artista. La prueba de integración real contra AnimeThemes y el caso Wind — Akeboshi — Naruto siguen pendientes.
- **Validación en dispositivo:** el usuario confirmó que la versión funciona correctamente.
- **Integración:** PR #25 fusionada en `main` (merge commit `ccf35fa2c5b7b3144898c66cab69a9afd15cf250`).
- **Lección aprendida:** la ausencia de metadatos puede tratarse como una excepción acotada, pero nunca debe equipararse a una coincidencia de artista ni permitir aproximaciones por título.


## Iteración 61 — 0.61-beta
- **Objetivo:** incorporar una bienvenida inicial que explique el requisito del token de AudD y facilite su configuración.
- **Interfaz:** al iniciar sin token guardado, se muestra un diálogo con dos acciones: **«Ya lo Tengo»** cierra la bienvenida y abre el formulario existente para ingresar el token; **«Solicitar»** abre el panel oficial de AudD en el navegador.
- **Persistencia:** el diálogo de bienvenida se muestra únicamente mientras no exista un token guardado. Al guardar el token, no vuelve a aparecer en los siguientes inicios. Si el usuario abre el panel de AudD y regresa sin token, la bienvenida permanece disponible.
- **Seguridad y alcance:** se conserva el almacenamiento local del token en el dispositivo. No se modifica la autenticación, el proveedor AudD, la captura, AnimeThemes, la biblioteca ni el flujo de reconocimiento.
- **Versionado:** `versionCode = 61`, `versionName = 0.61-beta`.
- **Validación:** pendiente de CI, compilación APK y prueba en dispositivo.
- **Estado:** implementado en rama `feature/audd-welcome-popup`; pendiente de revisión y aprobación del usuario.
- **Lección aprendida:** los requisitos de configuración de un proveedor externo deben explicarse antes de la primera identificación y ofrecer un acceso directo a su portal oficial.


## Iteración 62 — 0.62-beta
- **Objetivo:** persistir la biblioteca y el token de AudD en una carpeta compartida elegida por el usuario, para conservar los archivos tras desinstalar y reinstalar la aplicación.
- **Identificador de paquete:** se cambia `applicationId` a `com.ercris.animemusic.next`. Android tratará esta edición como una aplicación independiente; la instalación anterior puede permanecer instalada y no se migran automáticamente sus datos privados.
- **Acceso al almacenamiento:** antes de la bienvenida se muestra un diálogo que explica el uso de la carpeta y abre el selector SAF de Android. No se solicitan permisos generales de almacenamiento. Tras reinstalar, el usuario debe volver a seleccionar la carpeta compartida para conceder acceso.
- **Biblioteca:** se persiste como `library.json` en la carpeta seleccionada. Se conserva la lectura de la biblioteca privada antigua como migración de respaldo cuando esté disponible.
- **Token AudD:** se guarda como `audd_token.enc`, cifrado con AES-256-GCM y una clave derivada mediante PBKDF2-HMAC-SHA256. La contraseña de recuperación no se almacena; debe recordarse e ingresarse al iniciar la app para desbloquear el token. Si se olvida, se puede eliminar únicamente el token y conservar la biblioteca.
- **Bienvenida:** solo se presenta cuando no existe un token guardado. Si existe, primero se solicita la contraseña de recuperación; tras desbloquearlo se omite la bienvenida.
- **Eliminación:** Ajustes incorpora «Eliminar todos los datos» con confirmación explícita; borra biblioteca y token cifrado. La carpeta compartida y el permiso concedido no se eliminan.
- **Seguridad/privacidad:** el token no se almacena en texto plano ni se guarda la contraseña. El contenido compartido permanece accesible según los permisos que el usuario otorgue a otras aplicaciones y al sistema de archivos.
- **Firma APK:** el workflow admite una keystore persistente mediante GitHub Secrets. Si esos secretos no están configurados, el APK CI usa la clave debug efímera del runner y no garantiza actualizaciones in-place entre compilaciones. Antes de instalar la primera APK de esta nueva identidad y para poder actualizarla posteriormente, se deben configurar los cuatro secretos indicados en `SIGNING_SETUP.md`.
- **Alcance excluido:** no se modifica AudD, el reconocimiento acústico, AnimeThemes, la normalización de títulos, las duraciones de captura ni la interfaz de resultados.
- **Validación:** pendiente de CI, inspección del APK y pruebas del usuario en dispositivo (selección de carpeta, persistencia, desbloqueo, restauración tras reinstalación y borrado).
- **Estado:** implementado en rama independiente `feature/persistent-user-storage`; no integrado en `main`. El merge queda a cargo del usuario.
- **Lecciones aprendidas:** los permisos SAF se deben volver a conceder después de reinstalar; una credencial cifrada persistente necesita un secreto de recuperación externo a Android Keystore si debe sobrevivir a la desinstalación. La firma estable del APK es independiente de la persistencia de los datos.


## Iteración 63 — 0.63-beta
- **Objetivo:** incorporar una pantalla de presentación visual al iniciar Anime Music.
- **Imagen:** reutilizar exactamente la imagen Splash_Screen/SScreen.jpg aportada en la rama agrega-splash-screen, copiándola como recurso Android app/src/main/res/drawable-nodpi/sscreen.jpg.
- **Comportamiento:** mostrar la imagen a pantalla completa durante 3 segundos en cada inicio en frío y después continuar con el flujo habitual de la aplicación.
- **Implementación:** pantalla Compose independiente, temporizada con LaunchedEffect y delay(3_000). La inicialización de datos y el flujo existente permanecen sin cambios funcionales; los diálogos de selección de carpeta/token aparecen después de la presentación.
- **Alcance excluido:** no se modifica reconocimiento AudD, asociación AnimeThemes, captura, biblioteca, almacenamiento persistente ni navegación.
- **Versionado:** versionCode = 63, versionName = 0.63-beta.
- **Pruebas:** pendiente de Android CI, generación del APK y prueba del usuario en dispositivo. Verificar duración percibida de 3 segundos, visualización completa en distintas relaciones de aspecto y aparición posterior del selector SAF/bienvenida/desbloqueo según corresponda.
- **Estado:** implementado en rama independiente; pendiente de CI y revisión del usuario. El usuario realizará personalmente el merge.
- **Lección aprendida:** la imagen de presentación se mantiene como recurso local empaquetado para no depender de red durante el arranque.


## Iteración 64 — 0.64-beta
- **Objetivos:** establecer firma APK persistente obligatoria para las compilaciones futuras y evitar solicitar la contraseña de recuperación del token AudD en cada inicio de la misma instalación.
- **Firma y hallazgo:** las iteraciones anteriores permitían que GitHub Actions continuara con la clave debug efímera cuando faltaban secretos. Los APK 0.62-beta y 0.63-beta fueron firmados con certificados distintos, por lo que Android rechazó la actualización in-place.
- **Severidad:** alta — la firma cambiante impide instalar actualizaciones sobre la aplicación existente.
- **Implementación:** exigir los cuatro secretos de firma, validar el archivo JKS y el alias antes de compilar, firmar variantes debug/release con la misma keystore y comparar el SHA-256 del certificado incluido en el APK con el certificado exportado de esa keystore. No habrá fallback a firma temporal.
- **Persistencia del token:** tras guardar un token o desbloquearlo correctamente, la clave derivada de la contraseña se cifra con una clave AES del Android Keystore y se conserva el envoltorio cifrado en preferencias privadas. En los siguientes inicios, se intenta desbloquear automáticamente. La contraseña en texto plano no se almacena.
- **Límite de reinstalación:** Android puede eliminar las claves de Android Keystore al desinstalar la app. En ese caso, el usuario deberá volver a seleccionar la carpeta SAF e introducir la contraseña de recuperación. No se almacenará una copia de la contraseña ni una clave descifrable junto al archivo compartido.
- **Alcance excluido:** no modificar reconocimiento AudD, proveedor musical, asociación AnimeThemes, captura, biblioteca ni navegación.
- **Versionado:** versionCode = 64, versionName = 0.64-beta.
- **Validación pendiente:** confirmar los cuatro GitHub Actions Secrets, ejecutar pruebas unitarias y compilación, comprobar que el SHA-256 del APK coincide con la keystore, y probar en dispositivo: guardar token, cerrar/reabrir, reiniciar teléfono, cambiar de carpeta, restablecer token y reinstalar.
- **Migración de firma:** los APK anteriores se generaron con claves temporales. La primera instalación firmada con la nueva keystore no podrá actualizar esos APK; será necesario desinstalar la versión temporal e instalar la 0.64-beta firmada de forma estable. Los archivos de la carpeta SAF deben conservarse, pero habrá que conceder nuevamente el permiso de carpeta y desbloquear el token con la contraseña.
- **Estado:** implementado en rama independiente `feature/0.64-persistent-signing-token-unlock`; pendiente de CI y pruebas del usuario. El usuario realizará el merge.
- **Lecciones aprendidas:** la clave de firma debe tratarse como parte permanente de la identidad de distribución; la persistencia segura tras reinicios y la recuperación tras reinstalación son problemas distintos y requieren mecanismos diferentes.

- **Resultado CI inicial:** ejecución 48218160724 se detuvo correctamente en la validación de firma porque los cuatro secretos aún no están configurados; Gradle y las pruebas no llegaron a ejecutarse. No se generó APK.


## Ajuste de alcance — Iteración 64 (desbloqueo automático AudD)
- **Decisión del usuario:** se pospone la firma persistente de APK mediante GitHub Actions hasta disponer de Android Studio. La keystore generada durante la preparación fue descartada por el usuario; no se utilizará ni se solicitarán secretos de firma.
- **Alcance activo:** conservar exclusivamente el desbloqueo automático del token AudD después de la primera recuperación correcta en una misma instalación.
- **Implementación conservada:** tras guardar o desbloquear el token, la clave derivada se envuelve con AES-GCM mediante una clave de Android Keystore y se almacena el envoltorio cifrado en preferencias privadas. En inicios posteriores se intenta recuperar automáticamente el token.
- **Límite conocido:** Android puede eliminar la clave de Android Keystore al desinstalar la aplicación. Tras reinstalar, se debe volver a seleccionar la carpeta SAF y puede ser necesario introducir la contraseña de recuperación. La contraseña en texto plano no se guarda.
- **Firma/CI:** se retira de esta iteración la exigencia de firma persistente. El workflow vuelve al comportamiento previo: si no existen secretos opcionales, genera un APK con la clave debug temporal, que no garantiza actualización in-place entre builds. La gestión de firma queda aplazada para una etapa posterior con Android Studio.
- **Alcance excluido:** no se modifican el reconocimiento acústico, AudD como proveedor, AnimeThemes, la biblioteca, la captura ni la interfaz musical.
- **Validación pendiente:** ejecutar CI (pruebas unitarias y assembleDebug) y probar en dispositivo: guardar token, cerrar/reabrir la app, reiniciar el dispositivo, desbloqueo manual tras pérdida de clave local y conservación de biblioteca.
- **Estado:** ajuste de alcance aplicado en rama de la PR #30; pendiente de CI y validación del usuario. No integrado en `main`.
- **Lección aprendida:** el desbloqueo automático entre reinicios de una instalación es distinto de la recuperación tras reinstalación; la clave del Android Keystore no debe tratarse como mecanismo de recuperación portable.

## Iteración 65 — 0.65-beta
- **Objetivo:** simplificar la recuperación del token AudD y eliminar la contraseña de recuperación, guardando el token directamente en la carpeta compartida SAF junto a `library.json`.
- **Decisión del usuario:** adoptar almacenamiento sin contraseña. Al reinstalar, basta con volver a seleccionar la misma carpeta para recuperar el token y la biblioteca. Se prioriza la facilidad de uso considerando que el token tiene un ciclo de vida y límites de consultas definidos por AudD.
- **Implementación:** los tokens nuevos se guardan como texto en `audd_token.txt`; no se cifran ni se solicita contraseña. La selección de carpeta SAF y la persistencia de `library.json` se mantienen.
- **Compatibilidad/migración:** si existe el formato anterior `audd_token.enc`, la aplicación intenta descifrarlo con la clave local Android Keystore recordada. Si no está disponible, conserva el diálogo de contraseña únicamente para desbloquear ese token antiguo una vez; después lo migra a `audd_token.txt` y elimina el archivo cifrado. Los tokens nuevos nunca requieren contraseña.
- **Privacidad:** se informa al usuario que cualquier aplicación con acceso a la carpeta compartida podría leer el token. No se almacena la contraseña ni se mantiene el cifrado para tokens nuevos.
- **Alcance excluido:** no se modifican AudD como proveedor, reconocimiento acústico, AnimeThemes, captura, biblioteca, resultados ni navegación.
- **Versionado:** `versionCode = 65`, `versionName = 0.65-beta`.
- **Validación:** pendiente de CI y prueba del usuario en dispositivo. Verificar token nuevo, cierre/reapertura, reinstalación seleccionando la misma carpeta, persistencia de biblioteca, migración de token legado y renovación del token vencido.
- **Estado:** implementado en rama independiente `fix/plaintext-token-recovery`; pendiente de CI y revisión. El usuario realizará personalmente el merge.
- **Lección aprendida:** la recuperación de credenciales debe ser proporcional al riesgo y al ciclo de vida del servicio; una contraseña que el usuario debe recordar puede convertirse en un punto de fallo para una credencial temporal.
