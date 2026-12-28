# Pareja Widget («Naranjita»)

App Android de Miguel y su pareja: la foto de la otra persona en un widget, dibujos tipo Noteit y galería.
Plan original en `~/.claude/plans/quiero-hacer-una-app-rosy-grove-of-*.md`.

- applicationId `com.miguel.parejawidget`; Kotlin + Compose + Glance, minSdk 29, target 37. Misma toolchain que `../LimpiaEspacio`.
- Firebase (proyecto `naranjita-dfbde`, plan gratuito): Auth anónima + Firestore. Sin Storage. FCM solo para el aviso «hay algo nuevo» (ver `push/`).
- `app/google-services.json` está fuera de git.
- Repo público: `jugandomiguel/naranjita_widget_app`, rama `main`.
- Se llama «Naranjita»; el icono es media naranja con un corazón (propuesta B, elegida el 2026-12-14).

## Código (`app/src/main/java/com/miguel/parejawidget/`)

| Archivo | Qué hace |
|---|---|
| `MainActivity.kt`, `ParejaApp.kt` | Arranque, tema, caché de Firestore (20 MB), programa los workers |
| `ui/PairingScreen.kt` | Crear pareja (muestra QR) o unirse (escanea) |
| `ui/HomeScreen.kt` | Pestañas deslizables, menú flotante, escucha en vivo (fotos y perfiles) y publicación del perfil |
| `ui/UsTab.kt`, `data/Profile.kt` | Pestaña «Nosotros»: cabecera (fotos, estados, días juntos), «Pienso en ti», fechas propias |
| `ui/UsEdit.kt`, `ui/UsDialogs.kt` | «Mis datos» (lápiz de la pestaña) y diálogos de estado (con selector de emojis) y de fecha |
| `ui/UsHistory.kt`, `data/Nudges.kt` | Historial de estados y toques; tipos de toque |
| `ui/UsWishes.kt` | Tarjeta y pantalla de la lista de deseos |
| `widget/UsWidget.kt` | Widget «Nosotros»; al tocarlo, acción `OPEN_US` en `MainActivity` |
| `ui/DrawScreen.kt`, `data/Drawing.kt` | Editor de dibujos; modelo, deshacer y pintado (igual en pantalla y al exportar) |
| `res/drawable/sticker_*.xml` | Stickers propios (vectores 100×100 con borde blanco); se pasan a imagen al ponerlos |
| `ui/TextDialog.kt`, `data/Text.kt` | Escribir y reeditar textos: fuentes (`res/font`, licencias en `assets/licencias`), color y adorno |
| `data/Drafts.kt`, `ui/DraftsDialog.kt` | Borradores: el dibujo en curso se guarda solo en `filesDir/drafts/<id>/`; lista al pulsar «Dibujar» |
| `ui/LayersSheet.kt` | Panel «Capas»: miniaturas, subir, bajar y borrar |
| `ui/PhotoEdit.kt`, `data/Crop.kt` | Menú de la foto y recorte (rectángulo libre, no destruye la imagen) |
| `data/Viewport.kt` | Zoom y desplazamiento del lienzo (solo pantalla) |
| `ui/ColorPicker.kt`, `data/Colors.kt` | Paleta, selector libre, fila de recientes |
| `data/Brushes.kt`, `data/Geometry.kt`, `ui/StrokeCache.kt` | Estilos de lápiz; caché de los trazos terminados (solo pantalla) |
| `ui/UpdateCard.kt` | Tarjeta «Nueva versión», arriba de todas las pestañas |
| `ui/FloatingMenu.kt`, `ui/Sender.kt` | Píldora flotante con botón ＋; cámara, video y selector |
| `ui/Theme.kt` | Naranja sobre crema o índigo oscuro, formas redondeadas; `themeMode` (Sistema/Claro/Oscuro) |
| `ui/PhotoTab.kt`, `GalleryTab.kt`, `SettingsTab.kt` | Una pestaña por archivo. Galería: barra segmentada Todo/Fotos/Dibujos, tarjeta «Borradores · N» (abre `DraftsDialog`), vista por filtro calculada bajo demanda en segundo plano (`GalleryView`) y caché de miniaturas (`ThumbCache`) |
| `ui/MediaViewer.kt` | Visor de la Galería: foto/dibujo con zoom o video (Media3 ExoPlayer), «Ver en la galería» y «Dibujar encima» |
| `data/Videos.kt` | Compresión a 720p/30 s (Media3 Transformer) y fotograma de portada |
| `data/Vault.kt` | Copia interna de fotos y dibujos (`filesDir/vault/`), a salvo de «Liberar espacio» |
| `data/PartnerRestore.kt`, `ui/RestoreUi.kt` | «Recuperar del teléfono de…» (Ajustes): pedir a la pareja lo borrado; permiso, envío y recogida |
| `data/Dates.kt` | Fecha desde el nombre de archivo, encabezados, recuerdos y horario del recordatorio |
| `data/Network.kt` | Si la red actual es de uso medido |
| `data/Cloud.kt` | Todo lo de Firestore: enviar y recibir fotos, videos y dibujos |
| `data/LocalFiles.kt` | Miniaturas, outbox, MediaStore (`Pictures/Naranjita`, `Pictures/Naranjita Notas`) |
| `crypto/Crypto.kt` | AES-256-GCM, troceado, formato del QR (`pw1.<coupleId>.<clave>`) |
| `crypto/KeyWrap.kt` | Envuelve la clave de pareja con Android Keystore |
| `data/Backup.kt`, `ui/BackupUi.kt` | Copia del emparejamiento cifrada con contraseña: guardar (Ajustes) y restaurar (inicio) |
| `Store.kt` | SharedPreferences `pw`: pareja, clave envuelta (`wkey`), ids procesados, ajustes |
| `data/Push.kt`, `work/PushService.kt` | Avisar a la pareja al enviar y despertar la recogida al recibir el aviso |
| `push/worker.js` | Servidor de avisos en Cloudflare Workers; pruebas con `node --test` dentro de `push/` |
| `work/Workers.kt` | `SyncWorker` (15 min), `SendWorker` (tag `send`), `ReminderWorker` |
| `widget/Widgets.kt`, `WidgetConfigActivity.kt` | Widgets de lo último recibido; cada uno elige Todo, fotos o dibujos (Glance; el de dibujos sigue llamándose `NotesWidget`) |
| `update/` | Auto-update desde GitHub Releases, verificando SHA-256 |

## Compilar, probar y publicar

- `export JAVA_HOME=~/.local/jdk/jdk-21.0.13.1+2` (el Java 25 del sistema no tiene `javac`).
- `./gradlew testDebugUnitTest assembleDebug`
- Publicar: subir `versionCode` y `versionName` en `app/build.gradle.kts`, commit, push y `./release.sh "notas"`.
  El release etiqueta `main` del remoto, así que hay que hacer push antes.
- Firma en `~/.config/parejawidget/` (fuera del repo). Sin ella las actualizaciones no se instalan encima.
- Pruebas: «Naranjita Pruebas» en el teléfono de Miguel + emulador AVD `pareja_test` (Android 35, build debug),
  emparejados entre sí. La app real (release) está emparejada con su pareja: no usarla para probar ni desvincularla.
  `~/Android/Sdk/emulator/emulator -avd pareja_test -no-snapshot -no-audio -gpu swiftshader_indirect`
  No desinstalar la app en ninguno: se pierde el emparejamiento.
- App de pruebas: tipo de compilación `pruebas` (`./gradlew assemblePruebas`), paquete
  `com.miguel.parejawidget.pruebas`, «Naranjita Pruebas», icono azul, álbumes `Naranjita Pruebas`, sin
  auto-update. Convive con la app real en el teléfono de Miguel y se empareja con el emulador, porque la real
  ya está emparejada con su pareja. Necesita ese paquete registrado en Firebase (`app/google-services.json`).
  No se publica en releases.
- El emulador no puede actualizarse desde la app (firma distinta): instalar con `adb -s emulator-5554 install -r`.
- La cámara del emulador da imágenes de prueba. Para mandar otra imagen: con `adb shell run-as`, copiar un JPG a
  `files/outbox/<uuid>.jpg`, abrir la app y pulsar «Reintentar».

## Decisiones

- Fotos: el original se parte en trozos de 900 KiB cifrados (`couples/{id}/photos/{photoId}/chunks`) y la ficha
  lleva una miniatura cifrada. El receptor guarda el original y borra trozos y ficha: Firestore es solo un buzón.
  Si falla el guardado, la foto queda pendiente; si falla el descifrado, se marca y no se reintenta.
- La consulta trae las 30 fichas más recientes; una foto atrasada no sustituye a la más nueva en el widget.
- Videos: mismo buzón con `kind=video` y `parts` en vez de `n` (las versiones < 0.3.0 los ignoran). Outbox:
  `<id>.video` (sin comprimir) → `<id>.mp4`; subida y descarga se reanudan. El original se guarda en
  `Movies/Naranjita` salvo que se apague en Ajustes (entonces queda la copia de 720p).
- Para probar la recepción solo con el emulador: cambiar temporalmente `device` en `shared_prefs/pw.xml` (run-as)
  y restaurarlo.
- Historial: vive en cada teléfono (`Pictures/Naranjita`, `naranjita_enviada_*` / `naranjita_recibida_*`).
  Tras reinstalar, la app no ve las fotos anteriores (no pide permiso de lectura).
- «Guardar la foto original» (0.24.0, apagado por defecto): al enviar una foto de cámara, galería o borrador con retoques,
  guarda también la original en `Pictures/Naranjita Originales`. Álbum aparte: en `Pictures/Naranjita` la Galería de la app la
  tomaría por recibida. «Dibujar encima» no guarda nada extra.
- Copia interna (0.25.0): cada foto y dibujo se guarda también en `Vault` (los videos no, por espacio; decisión de Miguel). La
  Galería junta álbum y copia por nombre canónico (`canonicalName`), así que borrar desde la galería del teléfono ya no la
  quita de la app: para eso está «Borrar» en el visor. `Vault.backfill` completa lo que falte en cada arranque.
- Recuperar desde la pareja (0.25.0; Miguel no quiso la vía de Google Fotos): va por `couples/{id}/photos` sin cambiar reglas ni
  servidor. Sus fichas **no llevan `ts`**, así `photosQuery` no las ve (tampoco en versiones viejas). Pedido en
  `restore-<deviceId>` con lo que ya se tiene (nombres y SHA-256, cifrado); la otra persona acepta en un diálogo y el permiso
  queda en su teléfono (`files/restore-plan.json`). `RestoreSendWorker` manda por Wi‑Fi, con 40 MB en espera como máximo y 1500
  trozos al día. Al guardar se invierte quién envió (`mirrorName`). Fotos y dibujos van solo a la copia interna; los videos, a
  `Movies/Naranjita`. También vuelve lo que se borró a propósito. Hace falta la 0.25.0 en los dos.
- Tras un rato en segundo plano Firestore se da por desconectado y falla al momento con `UNAVAILABLE` aunque haya red:
  `Cloud.reconnecting` lo reconecta y reintenta. Lo usan la recuperación y la recogida normal (`fetchNewPhotos`, que además
  lee del servidor: de la caché saldría «nada nuevo»). Era intermitente.
- Dibujos: mismo buzón con `kind=drawing`, como JPEG de 1080×1080 (así una versión anterior los ve como foto).
  Outbox `<id>.draw`. Se guardan en `Pictures/Naranjita Notas`.
- Capas: `Drawing.layers` es una sola lista de abajo arriba, con `Strokes` (una tanda de trazos) y `Sticker`
  (texto, sticker o foto con `isPhoto`). Lo nuevo va encima; el fondo queda siempre debajo. El borrador se añade a
  todas las capas de trazos y no toca lo demás. Fotos, textos y stickers se mueven con toque largo, para poder
  pintar encima deslizando. `StrokeCache` hay uno por capa de trazos (una imagen de pantalla cada uno).
- Borradores (0.21.0): `DrawSession.autosave` guarda 0,8 s después de cada cambio y en `onStop`;
  hasta 10 (`Drafts.MAX`), el deshacer no se guarda. Se borran al enviar o con «Descartar»; «Guardar y salir» los
  conserva. Tras reiniciarse la app con el editor abierto, `HomeScreen` recupera el último. Causa del fallo que lo
  motivó: `DrawSession` solo vivía en memoria. Probado en el emulador (guardar, cerrar a la fuerza, abrir desde la
  lista); sin probar con fotos, textos ni stickers, ni la recuperación automática tras que Android mate la app.
- Con 10 borradores (`Drafts.MAX`), empezar uno nuevo avisa («Ya tienes 10 borradores…», `HomeScreen.startNew`): al guardarse se
  borra el más viejo. Probado en el emulador (2026-12-15): trazos, texto, sticker, foto, fondo, recuperación tras matar la app,
  dibujar encima de una foto y «Descartar». Sin probar: girar/agrandar un sticker con dos dedos.
- Textos: `Sticker` sin imagen, con `font`, `typeface` y `decor` (ninguno, fondo, contorno, sombra, neón,
  arcoíris, purpurina o brillos; uno a la vez, pintados en `drawLabel`, sin animación porque se envía un JPEG). Con
  fondo, el color elegido es el de la etiqueta; las letras sobre fondo y el contorno salen en negro o blanco
  (`contrast`), así que un contorno blanco no se ve sobre lienzo blanco. Un texto nuevo más ancho que el lienzo
  entra reducido. Se reedita manteniendo pulsado y soltando. Fuentes OFL incluidas en el APK.
- Color: `ColorSheet` (pinceles, fondo y textos) tiene paleta, selector libre y código hex `RRGGBB`; la opacidad va
  aparte. El color escrito se usa tal cual, sin pasar por tono y saturación.
- Foto o dibujo: cámara y galería abren el editor con la imagen de fondo y el lienzo toma su forma (lado largo
  1080). Sin retoques se envía el original; con retoques sale como **foto** (JPEG de hasta 2160 px). Solo lo que
  nace de un lienzo en blanco es **dibujo**, y «Dibujar encima» conserva el tipo de la imagen.
- Pestañas: Foto (lo último recibido, foto o dibujo), Galería (todo junto, con filtro) y Ajustes. No hay «Notas».
- Las notas de texto se quitaron en la 0.4.0; sus datos siguen en Firestore (`notes`), sin interfaz.
- Widgets: leer los archivos dentro de `provideContent` y refrescar con `refreshWidgets`,
  nunca con `updateAll` a secas (la composición de Glance sigue viva y se queda con lo viejo).
- Aviso push (decidido el 2026-12-14, mejor que un servicio fijo: XOS congela apps). Cada teléfono deja su token FCM
  en `couples/{id}/tokens/{deviceId}`; tras enviar o publicar el perfil, la app llama a `BuildConfig.PUSH_URL` con
  su token de Firebase, y el servidor manda al otro un mensaje de datos sin contenido. La revisión de ~15 min queda
  de respaldo. La clave de la cuenta de servicio va solo como secreto `SERVICE_ACCOUNT` en Cloudflare.
- Seguridad: `firestore.rules` se pega a mano en la consola (la versión actual ya está publicada). El acceso
  depende del `coupleId` secreto del QR; el contenido va cifrado de extremo a extremo.
- La clave AES se guarda envuelta (`Store.key` migra la antigua sin envolver).

- «Nosotros» (0.19.0): todo viaja en `info` del perfil, sin cambios de reglas ni de servidor. Lo compartido va en
  `Profile.items` (`Item`: `PLAN` = una vez, `DATE` = cada año), unido por `id` con el `at` más nuevo; borrar deja la
  marca `deleted`. La cuenta atrás antigua (`plan*`) se lee como el ítem de id `plan` (`visibleItems`). Una sola
  tarjeta «Fechas» (pedido de Miguel). Máximo 50 a la vista; las de una vez que ya pasaron se ocultan. Los deseos
  son ítems `WISH` con `done` (máximo 100); a igual `at` gana el cumplido, porque la 0.19/0.20 guarda el ítem sin
  `done`.
- Pregunta del día: **quitada de la app el 2026-12-15, por decidir** (código y 365 preguntas en
  `../preguntas-parejawidget/`, con `LEEME.md` para volver a ponerla). Salía de la fecha (`questionOf`) y la pregunta
  iba guardada con cada respuesta (`Profile.answers`); la de la pareja se veía solo tras contestar la propia.
- Wi‑Fi y datos (0.6.0): por teléfono, para fotos/dibujos y videos, al subir y al bajar. Subida: restricción
  `UNMETERED` en el worker. Bajada: `processPhotos` no pide los trozos y deja la ficha sin procesar; la miniatura
  llega siempre. «Enviar ya» / «Descargar ya» fuerzan con la red que haya.
- Al probar la recepción cambiando `device`, el emulador ve como ajeno lo que envió y el otro teléfono aún no
  recogió: si lo descarga, lo borra de Firestore. Poner antes las bajadas en «Solo Wi‑Fi» y apagar el Wi‑Fi
  (`adb shell svc wifi disable`, usa datos móviles).
- Perfiles: `couples/{id}/profiles/{deviceId}` con `enc` (foto) e `info` (JSON de `Profile`, AAD `info:{deviceId}`), ambos
  cifrados; el de la pareja es el más reciente que no sea el propio. Se sube entero cada vez (`publishProfile`).
  Fecha de inicio y cuenta atrás son de los dos: vale el último cambio (`Profile.adopt`). Una app < 0.14.0 borra `info`
  al cambiar su foto. El toque es la hora `nudge` y su tipo `nudgeKind` (una app vieja los ve todos como «Pienso
  en ti»); avisa si es nuevo y de las últimas 24 h. Cada quien publica su `log` (últimos 30 estados y toques) y el
  historial junta los dos.

## Estado (2026-12-29)

Publicada la **0.25.1** (2026-12-29): la app se cerraba si llegaba una foto con el visor abierto (visto en el teléfono de Miguel
al recuperar). En `MediaViewer` el estado del pager va **dentro** del `Dialog`: fuera, el número de páginas cambia antes que la
lista. Reproducido y comprobado en el emulador, también con la release.

Publicada la **0.25.0** (2026-12-28): copia interna, «Borrar» en el visor, recuperar desde el teléfono de la pareja y recogida
en segundo plano más fiable. Probada entre el emulador (con la release) y «Naranjita Pruebas»: 116 archivos con el mismo contenido,
autor, fecha y tipo; corte de red, rechazar, cancelar por los dos lados y sin conexión, y espera al Wi‑Fi al mandar y al recibir.
Sin probar: el tope diario de subida y la recuperación entre las apps reales. **Pendiente: que Miguel recupere sus fotos.**

Publicada la **0.24.0** (2026-12-16): «Guardar la foto original». Antes, la **0.23.0** (fechas que se repiten cada mes) y la **0.22.0** (2026-12-16): deslizar entre fotos y videos en el visor, misma hora de publicación en los dos,
fechas de la app resaltadas y «Sincronizar ahora» con estado. La release (R8) se probó en el emulador antes de publicar.
En el emulador un video sin reproducir sale en negro (igual en debug); no es un fallo de R8.

Antes, la **0.21.0**: visor de fotos y videos en la Galería (`ui/MediaViewer.kt`; el video de la pestaña Foto sigue
abriendo fuera), lista de deseos, widget «Nosotros», borradores del editor, y hora de publicación y duración de videos.
La release (R8) se probó en el emulador antes de publicar: visor, borradores y «Nosotros».

Antes, la **0.20.0** (estado con cualquier emoji, toques e historial). Antes, la **0.19.0** (rediseño de «Nosotros» y
fechas propias), la **0.18.0** (aviso de versión nueva arriba
en todas las pestañas), la **0.17.0** (copia del
emparejamiento), la **0.16.0** (nombre «Naranjita» e icono nuevo), la **0.15.0** (aviso push; ver «Siguiente») y la
**0.14.1**: el botón de actualizar ya no queda bloqueado tras entregar el APK
(«Reintentar instalación»: reabre la confirmación si el intento sigue vivo; si no, crea otro) y los APK de la versión
instalada o anteriores se borran al abrir. Probada solo en el emulador (Android 35), sin una instalación que termine
bien. Allí «Cancel» y «Don't install app» sí avisaron a la app, así que la causa del atasco de la pareja sigue sin
confirmar. El paso 0.14.0 → 0.14.1 todavía usa el código viejo. No crear una sesión nueva con otra pendiente de
confirmar: se reabre el aviso viejo y la nueva queda en espera.

La **0.14.0** (pestaña «Nosotros») la probó Miguel en «Naranjita Pruebas». No se ha visto si los dos teléfonos ya actualizaron la app real (ver «Siguiente»).

Sobre la fluidez de la 0.14.0: Miguel la notó lenta al cambiar de pestaña. Quedó así: el pager deja las cuatro pestañas
armadas, el perfil de la pareja se descifra fuera del hilo de la interfaz y tocar un icono cambia **al instante** (un
fundido no le gustó; la animación de deslizar al tocar se sentía tosca). Deslizar con el dedo va bien.

Sin probar: el aviso de «Pienso en ti» con la app en segundo plano.

Respaldo de la firma **hecho y comprobado**: `naranjita-firma.tar.gz.gpg` en la raíz del Drive de Miguel (copia local en
`~/`); la contraseña la tiene Miguel, que verificó que abre (`gpg -d naranjita-firma.tar.gz.gpg | tar tz`).

| Fase | Estado |
|---|---|
| Fallos conocidos (0.13.1) | Publicada |
| Pestaña «Nosotros» (0.14.0) | Publicada |
| Respaldo de la firma | Hecho |
| Actualización atascada con Play Protect (0.14.1) | Publicada |
| Widget más rápido con la app cerrada, aviso push (0.15.0) | Publicada |
| Nombre «Naranjita» e icono (0.16.0) | Publicada |
| Copia del emparejamiento con contraseña (0.17.0) | Publicada |

Plan antiguo (0.6.0): `~/.claude/plans/que-caracteristicas-se-pueden-delegated-globe-of-5f706781-*.md` (incluye
ajustes para después).

Hecho:

- [x] Emparejamiento QR, fotos, widgets, recordatorios, releases y auto-update
- [x] 0.2.0 enviar desde la galería, fotos de perfil, galería por fechas
- [x] 0.3.0 videos (confirmado en el teléfono de Miguel)
- [x] 0.3.1 barras de carga, botón «Actualizar» bloqueado mientras trabaja, pestañas deslizables, video
      reproducible desde Foto y arreglo del widget que no se refrescaba (Miguel actualizó; widget sin probar)
- [x] 0.4.0 menú abajo y dibujos tipo Noteit
- [x] 0.5.0 menú flotante con botón ＋ y tema naranja
- [x] 0.5.1 girar textos y emojis en los dibujos

## Siguiente

**«Nosotros», en 6 fases** (plan aprobado el 2026-12-14:
`~/.claude/plans/modificaciones-para-la-pagina-valiant-walrus-of-cb41eac6-*.md`). Cada entrega se publica solo con el
visto bueno de Miguel, después de que la pruebe en «Naranjita Pruebas».

- [x] Fase 1 (rediseño) y fase 3 (fechas), que Miguel pidió adelantar: publicadas juntas en la **0.19.0**.
- [x] Fase 2 (estado y toques): publicada en la **0.20.0** (2026-12-14); Miguel la probó en «Naranjita Pruebas».
- [x] Fase 4 (deseos), fase 6 (widget «Nosotros») y borradores del editor: publicadas en la **0.21.0** (2026-12-16).
- [ ] Fase 5 (pregunta del día): **quitada de la app, por decidir** (ver «Decisiones»; todo en `../preguntas-parejawidget/`).

Por probar de la 0.21.0: el widget «Nosotros» en el teléfono de Miguel, que los dos teléfonos actualicen, y que deseos
y fechas lleguen entre la app real de los dos.

Hora y duración (0.21.0): `publishedTime` y `durationLabel` en `data/Dates.kt`; la duración sale de MediaStore, así que
un video recibido no la muestra hasta descargarse. La hora de lo enviado es la de darle a enviar y la de lo recibido la
`ts` de la subida: difieren si se envió sin red o esperando Wi‑Fi (ofrecido a Miguel que coincidan, sin respuesta).

**0.22.0** (publicada el 2026-12-16). Por probar en los teléfonos reales; la hora igual necesita la versión en los dos.

Entró:
- [x] «Sincronizar ahora» dice en qué va (trabajo `sync-manual`, aparte para que un aviso push no lo cancele).
- [x] El video de la pestaña Foto se abre en `MediaViewer`.
- [x] Misma hora de publicación en los dos: la ficha lleva `at` (cuándo se le dio a enviar); `ts` sigue siendo la subida
      y decide qué es lo último. Necesita la versión nueva en los dos teléfonos y no corrige lo ya recibido.
- [x] Deslizar entre fotos y videos dentro del visor (con zoom, el dedo mueve la foto). Los videos no arrancan solos (pedido de Miguel): quedan en el primer cuadro hasta darle play, y
      conservan ese cuadro encima hasta `onRenderedFirstFrame`: ExoPlayer es negro ~0,5–0,8 s en el teléfono de Miguel.
- [x] Las fechas que trae la app salen resaltadas; los cumpleaños y el aniversario muestran día y mes. El cumpleaños
      de la pareja es solo lectura (decisión de Miguel: no se pone desde el otro teléfono).

**0.23.0** (publicada el 2026-12-16): fechas «Cada mes» (`Item.MONTH`, `daysUntilMonthly`), probadas por Miguel. Es un tipo
nuevo y no un campo, porque la 0.22 reescribe los ítems sin lo que no conoce; un teléfono con la 0.22 la trata como fecha de
una vez (si ya pasó, no la muestra).

**Para retomar (2026-12-16):** no hay nada a medias; la 0.24.0 está publicada. Lo que queda (lista dada a Miguel):
- Decidir qué hacer con la pregunta del día (fase 5).
- Probar con la pareja en la app real: que los dos actualicen, aviso push con la app cerrada, «Pienso en ti» en segundo
  plano, que lleguen fechas y deseos, y que la hora de una foto sea la misma en los dos.
- Probar en el teléfono de Miguel: widget «Nosotros», guardar la copia del emparejamiento en la app real, icono temático.
- Casos sin probar: corte de red a mitad de un video, «Guardar el video original» apagado, restaurar la copia tras desinstalar.

Sin elegir todavía: qué hacer con la pregunta del día (fase 5).

Para probar la release en el emulador sin publicarla: `assembleRelease`, re-firmar una copia del APK con
`apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android` e instalarla con `-r` (conserva el emparejamiento).

Sin probar de la 0.19.0: la compilación release en un dispositivo, y que las fechas propias lleguen entre la app real de
los dos (la de la pareja no las ve hasta actualizar).

Por probar (anotado el 2026-12-14, Miguel pidió dejarlo para después):
- Que los dos teléfonos actualizaron la app real a la 0.19.0. El de la pareja venía de ≤0.10.0 (ver «Incidencias»):
  mirar que el instalador no se atasque.
- El aviso push en la compilación release (solo se probó en «pruebas», sin R8): mandarse algo con la app cerrada.
- El aviso tras horas en reposo; si tarda, mirar los ajustes de batería de XOS.
- La copia del emparejamiento: guardarla en la app real, restaurar tras desinstalar (en pruebas), que vuelva la
  foto de perfil y que abra en la compilación release.
- La tarjeta de versión nueva arriba en todas las pestañas: se ve al pasar de la 0.18.0 a la 0.19.0.
- El icono temático (un solo color) y el icono nuevo en XOS.

**Aviso push (0.15.0).** Servidor en `https://naranjita-avisos.miguelyellow232.workers.dev` (redesplegar con
`npx wrangler deploy` en `push/`; la clave de la cuenta de servicio se borró del disco, el secreto vive solo en
Cloudflare; para cambiarla, generar otra en Firebase y `npx wrangler secret put SERVICE_ACCOUNT`). Probado con
«Naranjita Pruebas» en el teléfono de Miguel: ~2 s con la app cerrada, y al momento con el teléfono bloqueado y sin
cable unos 4 min después de usarlo. Los avisos entre la pareja necesitan 0.15.0 o más en los dos teléfonos.

## Historial de funciones

**Mejoras del modo de dibujo**, publicadas juntas en la **0.10.0** (2026-12-13; plan:
`~/.claude/plans/quiero-un-plan-de-jaunty-wall-of-b49202d4-702e-4e3a-a8c0-ddfba8b0c126.md`). La pareja de Miguel
ya se actualizó.

- [x] Zoom y colores (probados por Miguel).
- [x] Lápices; foto como sticker movible (toque largo), iconos y 20 stickers propios, y menú de la foto (recortar,
      voltear, duplicar, al frente, borrar). Probado en el emulador; Miguel pidió publicar.
      Por mirar en el teléfono: spray tenue, tirones con muchos trazos, un primer trazo que en el emulador salió
      cortado una vez justo después de poner una foto (arreglado en la 0.12.0), y la opinión sobre los stickers.

**Editor de capas**: publicado en la **0.12.0** (2026-12-13). Probado en el emulador; Miguel lo probó en
«Naranjita Pruebas» y dijo que va bien.
De paso se arregló el trazo que podía salir cortado cuando la pantalla iba atrasada (no contaba el punto donde se
levanta el dedo).

**Editor de texto**: publicado en la **0.13.0** (2026-12-13), con efectos, paleta y código hex. Miguel lo probó en
«Naranjita Pruebas» y dijo que funciona. Después, lo de «Lo demás» y los fallos conocidos.

La variante `pruebas` está en `main`; no requiere release.

**Aviso al recibir: confirmado** (2026-12-13, teléfono de Miguel): con «Naranjita Pruebas» en segundo plano, el dibujo
se recogió solo en ~3 min y salió «Tu pareja te mandó un dibujo 🎨». En XOS (Infinix) `dumpsys jobscheduler` puede no
listar los trabajos porque su congelador «Hiber» los retiene; aun así se ejecutan. Con el `SyncWorker` puede tardar
15 min o más. Sin probar «Descargar ya».

Fallos conocidos: arreglados y publicados en la **0.13.1** (2026-12-14).
- Desvincular ya no borra la foto de perfil propia; se vuelve a subir a la pareja siguiente. Sin probar en un
  dispositivo (habría que desvincular el emulador).
- Lo recibido lleva la marca de la pareja en el nombre (`naranjita_recibida_<ts>_<marca>`); lo de una pareja
  anterior sale con «?». Lo recibido antes cuenta como de la pareja que había al actualizar (`legacyTag`). La
  galería se probó en el emulador cambiando `legacyTag`.

Se descartaron los perfiles múltiples dentro de la app en favor de la variante `pruebas`.

Por confirmar en el teléfono real:
- Girar un texto y un emoji, y que el dibujo llegue igual. Si el imán a 0/90/180/270° (5°) estorba, ajustarlo
  en `snapAngle` (`data/Drawing.kt`).

Los widgets siguen como antes del rediseño.

Sin probar tampoco: «Guardar el video original» apagado, corte de red a mitad de envío/descarga de video, HDR y
la barra de la foto de perfil.

## Pendiente

Funciones nuevas (anotadas el 2026-12-13, sin empezar y por diseñar):

- [x] Editor de capas: ver «Historial de funciones» y «Decisiones».
- [x] Unir foto/galería y dibujo: publicado en la **0.11.0** (2026-12-13; ver «Decisiones»). Miguel probó en
      «Naranjita Pruebas» y confirmó que funciona todo, widgets incluidos.
- [x] Editor de texto: ver «Historial de funciones» y «Decisiones».

Lo demás:

- [x] Respaldar `~/.config/parejawidget/` fuera de esta máquina: cifrado en Drive (ver «Estado»)
- [x] Copia del emparejamiento con contraseña (ver «Reinstalar»)
- [x] Nombre «Naranjita» e icono de media naranja (0.16.0)
- [x] Instalar y emparejar en el teléfono de la pareja
- [x] Que la actualización no se quede atascada (0.14.1; ver «Estado» e «Incidencias»)
- [x] Widget más rápido con la app cerrada: aviso push con Cloudflare Workers (0.15.0)

## Reinstalar y volver a emparejar

Con **copia del emparejamiento** (`data/Backup.kt`): `NJB1` + sal + JSON en AES-256-GCM con clave PBKDF2 de la
contraseña (mínimo 8). Lleva `coupleId`, clave, `deviceId`, los dos perfiles, apodo y foto de perfil propia; no
fotos recibidas ni ajustes. Es para reinstalar o cambiar de teléfono, no para dos a la vez con la misma identidad.
Probado en el emulador desvinculando y restaurando (sin foto de perfil); sin probar desinstalando. Sin copia:

El emparejamiento es `coupleId` + clave AES (lo que lleva el QR). No sobrevive a desinstalar: `allowBackup="false"`
y la clave del Keystore se borra. Mientras un teléfono lo conserve se recupera: Ajustes → «Mostrar QR» en ese, y
«Unirme» en el reinstalado. Si lo pierden los dos, hay que crear otra pareja.

Al reinstalar (deducido del código, sin probar):
- Las fotos siguen en la galería del teléfono, pero la app no las ve; se pierden los ajustes y la foto de perfil.
- El `deviceId` cambia: el perfil antiguo propio puede tomarse por el de la pareja hasta que ella cambie el suyo, y
  lo enviado que la pareja aún no recogió se descargaría como ajeno (y se borraría de Firestore).

## Incidencias

**2026-12-13, actualización a 0.10.0 en el teléfono de la pareja de Miguel (resuelta).** Al pulsar «Actualizar»
salió el aviso de Play Protect, eligió no analizar la app y dejó de actualizarse. El mismo día quedó instalada;
no se anotó con cuál de los pasos ni se vieron registros de ese teléfono.

- Causa probable (sin confirmar): la instalación quedó cancelada; si Android no avisa a `InstallResultReceiver`,
  `Updater.busy` se queda en `true` y el botón sigue bloqueado hasta que muere el proceso.
- Si se repite: forzar detención (o reiniciar), abrir, «Actualizar» y aceptar el análisis. Si no, instalar a mano
  `releases/latest/download/app-release.apk` encima. **No desinstalar**: se pierde el emparejamiento.

**2026-12-14, teléfono de la pareja: `INSTALL_FAILED_INTERNAL_ERROR: Session destroyed`** al actualizar a la 0.14.1.
La captura muestra la pestaña «Notas» (lápiz), que solo existe de la 0.5.0 a la 0.10.0: no había pasado a la 0.11.0 ni
posteriores. Miguel le pasó el APK para instalarlo a mano (sin confirmar que quedara). Causa del error sin averiguar;
si se repite ya con la 0.14.1, mirar `logcat` de ese teléfono.

**2026-12-28, «Liberar espacio» de Google Fotos borró los álbumes de Naranjita del teléfono de Miguel.** Siguen en Google
Fotos. Al descargarlas la app no las veía (sin permiso de lectura solo ve lo que creó ella): motivó la 0.25.0. Pendiente
recuperarlas del teléfono de su pareja cuando los dos tengan la 0.25.0.

## Notas de trabajo

- El emulador quedó con la 0.25.1 y «Naranjita Pruebas» del teléfono con la 0.25.0 (el emulador, con la release re-firmada). En las dos hay
  fechas, fotos y borradores de prueba.
- En el emulador, escribir con `adb shell input text` en un diálogo saca del modo táctil y el pager puede saltar a
  Galería (el foco va a sus filtros).
- Probar en el emulador: tras `install -r`, abrir con `am start -n com.miguel.parejawidget/.MainActivity`. Botón ＋
  en (540, 2215) y «Enviar» del editor en (901, 223) con la pantalla de 1080×2400.
- Widgets: mantener pulsado → lápiz abre `WidgetConfigActivity`. Funcionó en el emulador y en el teléfono de Miguel.
- Para poner un widget en el emulador sin arrastrarlo: llamar temporalmente a `requestPinAppWidget` desde
  `MainActivity` y pulsar «Add to home screen». El emulador ya tiene los dos puestos.

- Play Protect rechazó una vez la actualización (`INSTALL_FAILED_VERIFICATION_FAILURE`); reintentando o instalando
  el APK del release a mano se resuelve, sin desinstalar.
- El emulador tiene de foto de perfil un círculo naranja sobre verde de prueba y archivos de prueba en su galería.
- El emulador puede estar ya abierto (`adb devices`); los widgets están en la segunda página del inicio.
- Lo que se envía desde el emulador le llega a «Naranjita Pruebas», no a la app real.
- Con la app en segundo plano Android la deja en caché y la escucha en vivo se para: lo nuevo (y su aviso) llega
  con el `SyncWorker`, cada ~15 min o más.
- Para probar la barra de actualización: instalar en el emulador un debug con `versionCode` menor
  (`adb install -r -d`); la instalación falla al final por la firma distinta, es lo esperado. Al pulsar «Update» en la
  confirmación sale Play Protect en el emulador, así que se puede probar también («Don't install app»). Sesiones
  vivas: `adb shell dumpsys package installer`. El emulador quedó con la debug de la 0.14.1.
- Para ver las barras de envío/recepción: `adb -s emulator-5554 emu network speed umts` (restaurar con `full`).
- Gestos de dos dedos en el emulador: `adb -s emulator-5554 emu event send EV_ABS:ABS_MT_SLOT:0
  EV_ABS:ABS_MT_TRACKING_ID:10 EV_ABS:ABS_MT_POSITION_X:<x*32767/1080> EV_ABS:ABS_MT_POSITION_Y:<y*32767/2400>
  EV_ABS:ABS_MT_PRESSURE:200 EV_SYN:0:0` (otro `SLOT` para el segundo dedo; `TRACKING_ID:-1` lo levanta).
  `sendevent` por shell da «Permission denied».
- Para manejar el editor en el emulador: buscar los botones con `uiautomator dump` por `text`/`content-desc` (las
  etiquetas con emoji no salen; ir por coordenadas) y esperar ~2 s antes de capturar. El envío de un dibujo desde
  ahí queda en `Pictures/Naranjita Notas`, útil para comparar lo exportado con la pantalla.
- Para tocar por texto en el emulador: `uiautomator dump` y buscar `text`/`content-desc`. No poner como texto de
  prueba el nombre de un botón (se toca la caja de texto). «Enviar» no sale así: ir a (901, 223).
- Para juzgar fluidez, «pruebas» (debug) engaña: compilarla temporalmente con `isDebuggable=false` y R8 (mismas
  líneas que `release`, sin cambiar la firma) e instalar con `-r`; no commitearlo. Así no sirve `run-as`.
- `run-as com.miguel.parejawidget.pruebas cat shared_prefs/pw.xml` (con la debug) permite comprobar qué llegó al teléfono
  sin capturar la pantalla.
- El selector de fecha sigue el idioma del sistema (en el emulador sale en inglés) y sus días se tocan por coordenadas.
- Las apps de prueba tienen datos inventados en «Nosotros» (p. ej. cuenta atrás «Cine»).
- Mobbin no sirve las capturas a una lectura automática: pedirle a Miguel la captura.
