# Pareja Widget

App Android de Miguel y su pareja: foto de la otra persona en un widget + notas compartidas. Plan completo en `~/.claude/plans/quiero-hacer-una-app-rosy-grove-of-*.md`.

- applicationId `com.miguel.parejawidget`, Kotlin + Compose + Glance (widgets), minSdk 29, target 37. Misma toolchain que `../LimpiaEspacio`.
- Transporte: Firebase (Auth anónima, Firestore, Storage, FCM) con cifrado E2E AES-GCM; la clave se comparte por QR al emparejar. Firebase solo ve bytes cifrados.
- Auto-update: `update/Updater.kt` consulta GitHub Releases (`BuildConfig.UPDATE_REPO`, en `app/build.gradle.kts`), verifica SHA-256 e instala con PackageInstaller. `./release.sh "notas"` compila, firma y publica.
- Firma: `~/.config/parejawidget/` (fuera del repo). **Respaldarla**: sin ella las actualizaciones no se instalan encima.
- Compilar: `export JAVA_HOME=~/.local/jdk/jdk-21.0.13.1+2; ./gradlew assembleRelease`. Subir `versionCode` en cada release.

## Decisiones
- Fotos originales: se parten en trozos de 900 KiB, cada uno cifrado con AES-GCM, en Firestore (`couples/{id}/photos/{photoId}/chunks`). El receptor borra trozos y ficha tras bajarlos (Firestore es solo un buzón); el historial vive en cada teléfono, en Imágenes/Naranjita, y se ve en la pestaña Galería. Sin Firebase Storage (exige plan Blaze).
- **Sin push FCM**: enviarlo entre móviles necesita Cloud Functions (Blaze). El widget se refresca por WorkManager cada ~15 min y al instante con la app abierta (listener Firestore).
- Seguridad: `firestore.rules` (pegar en consola Firebase). El acceso depende del `coupleId` secreto del QR + cifrado E2E.
- La clave AES se guarda en SharedPreferences envuelta con una clave de Android Keystore (`crypto/KeyWrap.kt`); `Store.key` migra la antigua sin envolver.

## Estado
- [x] Esqueleto, firma, auto-update, release.sh
- [x] Emparejamiento QR, cifrado (tests JVM), envío/recepción de fotos, notas, 2 widgets Glance, recordatorios
- [x] Probado en teléfono real + emulador (emparejamiento QR, notas y fotos sincronizan; 2026-12-12)
- [x] Repo de releases público y release v0.1.0
- [x] Estado de envío de fotos (pendiente, enviada, reintentar)
- [x] Reglas Firestore publicadas en la consola
