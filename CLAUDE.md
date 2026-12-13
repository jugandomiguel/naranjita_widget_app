# Pareja Widget («Naranjita»)

App Android de Miguel y su pareja: la foto de la otra persona en un widget, notas compartidas y galería.
Plan original en `~/.claude/plans/quiero-hacer-una-app-rosy-grove-of-*.md`.

- applicationId `com.miguel.parejawidget`; Kotlin + Compose + Glance, minSdk 29, target 37. Misma toolchain que `../LimpiaEspacio`.
- Firebase (proyecto `naranjita-dfbde`, plan gratuito): Auth anónima + Firestore. Sin Storage ni FCM.
- `app/google-services.json` está fuera de git.
- Repo público: `jugandomiguel/naranjita_widget_app`, rama `main`.
- Dentro de la app se llama «Naranjita»; la etiqueta de Android todavía es «Pareja Widget».

## Código (`app/src/main/java/com/miguel/parejawidget/`)

| Archivo | Qué hace |
|---|---|
| `MainActivity.kt`, `ParejaApp.kt` | Arranque, tema, caché de Firestore (20 MB), programa los workers |
| `ui/PairingScreen.kt` | Crear pareja (muestra QR) o unirse (escanea) |
| `ui/HomeScreen.kt` | Pestañas Foto, Notas, Galería, Ajustes; estado del envío; tarjeta de actualización |
| `data/Cloud.kt` | Todo lo de Firestore: enviar y recibir fotos, notas |
| `data/LocalFiles.kt` | Miniaturas, outbox, MediaStore (`Pictures/Naranjita`), caché de notas |
| `crypto/Crypto.kt` | AES-256-GCM, troceado, formato del QR (`pw1.<coupleId>.<clave>`) |
| `crypto/KeyWrap.kt` | Envuelve la clave de pareja con Android Keystore |
| `Store.kt` | SharedPreferences `pw`: pareja, clave envuelta (`wkey`), ids procesados, ajustes |
| `work/Workers.kt` | `SyncWorker` (15 min), `SendWorker` (tag `send`), `ReminderWorker` |
| `widget/Widgets.kt` | Widgets de foto y de notas (Glance) |
| `update/` | Auto-update desde GitHub Releases, verificando SHA-256 |

## Compilar, probar y publicar

- `export JAVA_HOME=~/.local/jdk/jdk-21.0.13.1+2` (el Java 25 del sistema no tiene `javac`).
- `./gradlew testDebugUnitTest assembleDebug`
- Publicar: subir `versionCode` y `versionName` en `app/build.gradle.kts`, commit, push y `./release.sh "notas"`.
  El release etiqueta `main` del remoto, así que hay que hacer push antes.
- Firma en `~/.config/parejawidget/` (fuera del repo). Sin ella las actualizaciones no se instalan encima.
- Pruebas: teléfono real (APK release) + emulador AVD `pareja_test` (Android 35, build debug), emparejados entre sí.
  `~/Android/Sdk/emulator/emulator -avd pareja_test -no-snapshot -no-audio -gpu swiftshader_indirect`
  No desinstalar la app en ninguno: se pierde el emparejamiento.
- El emulador no puede actualizarse desde la app (firma distinta): instalar con `adb -s emulator-5554 install -r`.
- La cámara del emulador da imágenes de prueba. Para mandar otra imagen: con `adb shell run-as`, copiar un JPG a
  `files/outbox/<uuid>.jpg`, abrir la app y pulsar «Reintentar».

## Decisiones

- Fotos: el original se parte en trozos de 900 KiB cifrados (`couples/{id}/photos/{photoId}/chunks`) y la ficha
  lleva una miniatura cifrada. El receptor guarda el original y borra trozos y ficha: Firestore es solo un buzón.
  Si falla el guardado, la foto queda pendiente; si falla el descifrado, se marca y no se reintenta.
- La consulta trae las 30 fichas más recientes; una foto atrasada no sustituye a la más nueva en el widget.
- Historial: vive en cada teléfono (`Pictures/Naranjita`, `naranjita_enviada_*` / `naranjita_recibida_*`).
  Tras reinstalar, la app no ve las fotos anteriores (no pide permiso de lectura).
- Sin push: con la app abierta llega al instante; cerrada, el widget se refresca cada ~15 min o más
  (la optimización de batería lo retrasa).
- Seguridad: `firestore.rules` se pega a mano en la consola (la versión actual ya está publicada). El acceso
  depende del `coupleId` secreto del QR; el contenido va cifrado de extremo a extremo.
- La clave AES se guarda envuelta (`Store.key` migra la antigua sin envolver).

## Estado

- [x] Emparejamiento QR, fotos, notas, widgets, recordatorios; probado en teléfono + emulador
- [x] Reglas Firestore publicadas, releases públicos, auto-update probado en el teléfono
- [x] 0.1.2 clave en Keystore y estado de envío; 0.1.3 arreglo del botón de actualizar
- [x] 0.1.4 pestaña Galería y Firestore como buzón

## Pendiente

- [ ] Respaldar `~/.config/parejawidget/` fuera de esta máquina
- [ ] Nombre «Naranjita» en el manifest e icono de naranjita (aplazado)
- [ ] Instalar y emparejar en el teléfono de la pareja
- [ ] Widget más rápido con la app cerrada: servicio en primer plano, o push con un servidor gratuito
      (p. ej. Cloudflare Workers)
- [ ] Idea: enviar fotos desde la galería, no solo desde la cámara
