# Pareja Widget

App Android de Miguel y su pareja: foto de la otra persona en un widget + notas compartidas. Plan completo en `~/.claude/plans/quiero-hacer-una-app-rosy-grove-of-*.md`.

- applicationId `com.miguel.parejawidget`, Kotlin + Compose + Glance (widgets), minSdk 29, target 37. Misma toolchain que `../LimpiaEspacio`.
- Transporte: Firebase (Auth anónima, Firestore, Storage, FCM) con cifrado E2E AES-GCM; la clave se comparte por QR al emparejar. Firebase solo ve bytes cifrados.
- Auto-update: `update/Updater.kt` consulta GitHub Releases (`BuildConfig.UPDATE_REPO`, en `app/build.gradle.kts`), verifica SHA-256 e instala con PackageInstaller. `./release.sh "notas"` compila, firma y publica.
- Firma: `~/.config/parejawidget/` (fuera del repo). **Respaldarla**: sin ella las actualizaciones no se instalan encima.
- Compilar: `export JAVA_HOME=~/.local/jdk/jdk-21.0.13.1+2; ./gradlew assembleRelease`. Subir `versionCode` en cada release.

## Decisiones
- Fotos originales: se parten en trozos de 900 KiB, cada uno cifrado con AES-GCM, en Firestore (`couples/{id}/photos/{photoId}/chunks`). El receptor los borra tras bajarlos. Sin Firebase Storage (exige plan Blaze).
- **Sin push FCM**: enviarlo entre móviles necesita Cloud Functions (Blaze). El widget se refresca por WorkManager cada ~15 min y al instante con la app abierta (listener Firestore).
- Seguridad: `firestore.rules` (pegar en consola Firebase). El acceso depende del `coupleId` secreto del QR + cifrado E2E.
- La clave AES se guarda en SharedPreferences (sandbox de la app, allowBackup=false); pendiente envolverla con Android Keystore.

## Estado
- [x] Esqueleto, firma, auto-update, release.sh
- [x] Emparejamiento QR, cifrado (tests JVM), envío/recepción de fotos, notas, 2 widgets Glance, recordatorios
- [ ] Probado en teléfono real (nada se ha probado aún fuera de compilación + tests de cifrado)
- [ ] Reglas Firestore publicadas, repo de releases accesible sin token, primer release
