# WearOBD — récapitulatif de livraison

L'application est construite et compile : `app/build/outputs/apk/debug/app-debug.apk`.

## Ce qui est en place

- `obd/` : client ELM327 (`ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATH0`, `ATSP0`, socket SPP + repli canal 1), parseur OBD (PID, codes défaut, MIL, moniteurs de disponibilité), session Bluetooth avec polling (RPM/vitesse rapides, un PID lent en rotation, diagnostic intercalé, 3 timeouts → erreur).
- `ui/DashboardView` : jauge RPM + vitesse, 6 tuiles moteur, bandeau `EN DIRECT` / `SIGNAL PERDU` / `DÉMO`, navigation par balayage, mise à l'échelle rond/carré.
- Activités : tableau de bord (connexion auto, menu, démo, unités, arrêt de l'écran), liste d'adaptateurs (associés + découverte, association PIN, permissions API 23+ et 31+), diagnostics (lecture, effacement avec confirmation, relecture, moniteurs en français).
- Manifest montre autonome, sans `INTERNET`, sans AndroidX ; icônes PNG ; `README.md` en français (association montre ↔ ELM327, sécurité, vie privée).
- Vérifié : `assembleDebug`, `testDebugUnitTest` (21 tests, 0 échec), `lintDebug` (0 erreur, 7 avertissements mineurs : icône pleine, `allowBackup`, etc.).

## Non testé / limites

- Aucun essai sur vraie montre Wear 1.x, vrai ELM327 ni vrai véhicule : comportement Bluetooth, consommation et rendu réel (paddings sur écran rond 160 dp) restent à valider.
- Seuls les adaptateurs ELM327 Bluetooth Classic (SPP) sont gérés ; les clones v2.1 et les adaptateurs BLE ne fonctionneront pas toujours.
- Le premier lancement de `./gradlew` télécharge Gradle 8.7 ; utiliser JDK 17 ou 21 et `ANDROID_HOME` (ou `local.properties`).


 Objective

     - Build an autonomous Android Wear 1.x app (French UI, no phone companion) that connects directly over Bluetooth Classic SPP to an ELM327 adapter and displays live car parameters (RPM, speed, etc.) on an old watch.
     - User asked to take inspiration from https://apps.apple.com/fr/app/wearobd/id6829513473 and https://zbd.com.tr/wearobd/privacy (live gauges, DTC read/clear, readiness monitors, saved adapter/vehicle settings, demo mode, local-only privacy,
       safety warnings).

     Requirements

     - Target Wear 1.x: minSdk 20, framework widgets only (no AndroidX/Play Services/third-party runtime deps), no INTERNET permission.
     - Use Bluetooth Classic RFCOMM/SPP directly to ELM327; BLE-only adapters out of scope.
     - French UI; watch-sized layouts must fit ~150–160dp screens and round displays.
     - Ponytail full mode: smallest complete implementation, no unrequested abstraction, include small tests for non-trivial logic, end final reply with what was skipped/not checked and risks.

     Decisions

     - Pure Java, package root com.wearobd; planned classes: MainActivity, DeviceListActivity, DiagnosticsActivity, WearObdApp, obd.Elm327Client, obd.ObdParser, obd.ObdSession, ui.DashboardView, model classes.
     - Standalone watch-only manifest: android.hardware.type.watch required, com.google.android.wearable.standalone=true, theme parent @android:style/Theme.Holo.NoActionBar (API 20 safe), launcher PNG icons (no adaptive/vector icons).
     - Bluetooth permissions: BLUETOOTH/BLUETOOTH_ADMIN maxSdk 30, ACCESS_FINE_LOCATION maxSdk 30, BLUETOOTH_CONNECT, BLUETOOTH_SCAN (neverForLocation); runtime requests on API 23+ for location (discovery) and API 31+ for connect/scan.
     - ELM327: standard SPP UUID 00001101-0000-1000-8000-00805F9B34FB; fallbacks insecure socket then reflection createRfcommSocket(1); init ATZ, ATE0, ATL0, ATS0, ATH0, ATSP0; first 0100 query needs ~12–15s timeout for protocol search; subsequent
       PID timeout ~1.5s; 3 consecutive timeouts => error.
     - Polling: modern clean parse via pure Elm327Client(InputStream, OutputStream) with available() polling loop, drain before send, prompt > framing, TimeoutException extends IOException; fast PIDs RPM/SPEED every cycle, one slow PID rotating
       among COOLANT/INTAKE_TEMP/LOAD/THROTTLE/VOLTAGE/MAF; supported mask from 0100 (mask 0 => poll all); publish snapshot ~10Hz.
     - ObdSession owned by WearObdApp, state enum DISCONNECTED, CONNECTING, INITIALIZING, CONNECTED, ERROR; Attempt object with generation/current check, cancel closes socket; callbacks posted to main Handler; listener interface onStateChanged/
       onData; activity-lifecycle counter in Application disconnects when last activity stops; diagnostics command queue runs between poll cycles with readDiagnostics(DiagnosticsCallback)/clearTroubleCodes(...), report DiagnosticReport (MIL, count,
       codes, MonitorStatus), clear expects 44 ack.
     - Dashboard: custom DashboardView drawing 2 swipeable pages (page 0 RPM arc gauge 0–8000 + digital RPM + speed km/h/mph; page 1 six tiles COOLANT, INTAKE_TEMP, LOAD, THROTTLE, VOLTAGE, MAF), top status pill (EN DIRECT green / SIGNAL PERDU
       amber after 3s stale / DÉMO cyan), 2 page dots, tap opens menu, fling changes page, layout scaled by min(w,h) for round/square; colors bg #000000, accent #00E5FF, secondary #90A4AE, success #2EE6A6, warning #FFB300, danger #FF5252.
     - Main UX: XML connection panel shown when not connected (primary button + secondary/demo row), auto-connect saved adapter (SharedPreferences name wearobd, keys planned adapter_mac, adapter_name, unit_mph), menu actions Diagnostics / Changer
       d'adaptateur / Unités km/h↔mph / Mode démo / Déconnecter, keep screen on only while dashboard/demo visible, demo via DemoDrive.frame(elapsedMs) ticker.
     - DeviceList: bonded devices list + Classic discovery, tapping bonded connects/saves, tapping unbonded calls createBond() and status mentions PIN 1234/0000; runtime permission flow; location-services check API 23–30; bottom buttons action (
       Rechercher/Arrêter/Activer Bluetooth) + Retour; handheld alert-dialog fallback.
     - DiagnosticsActivity: read/clear DTC + MIL + readiness summary (French monitor names), confirm dialog before clear, auto re-read after clear; bottom buttons Relire/Effacer/Retour.
     - Gradle: AGP 8.5.2, Gradle 8.7, compileSdk 34, minSdk 20, targetSdk 34, JUnit 4.13.2 only for unit tests; generate Gradle wrapper in repo.

     Work State

     Completed

     - Read existing skeleton: only root build.gradle (AGP 8.5.2 plugin), settings.gradle, gradle.properties, gradle/wrapper/gradle-wrapper.properties (8.7, no jar/scripts), app/proguard-rules.pro; no git repo.
     - Fetched and reviewed App Store/privacy references; confirmed via Pulta OBDII watchface listing that direct ELM327 Classic works on Wear 1.x watches (LG G Watch, Asus ZenWatch, ZenWatch 3) if paired watch-to-adapter.
     - Verified OBD formulas and PID 0101 readiness bit layout (Wikipedia raw saved at /private/var/folders/p8/kx4h6j4x04nbx_7r2ytttrq40000gn/T/opencode/obd-pids.wiki).
     - Installed build toolchain under /private/var/folders/p8/kx4h6j4x04nbx_7r2ytttrq40000gn/T/opencode/wearobd-build: sdk/ (platforms android-34, build-tools 34.0.0, platform-tools, cmdline-tools), gradle/gradle-8.7/bin/gradle, local.properties.
       Repo itself has no local.properties yet; pass ANDROID_HOME=.../sdk when building.
     - Created all directories and first model files:
       - app/src/main/java/com/wearobd/model/ObdPid.java (enum RPM, SPEED, COOLANT, INTAKE_TEMP, LOAD, THROTTLE, VOLTAGE, MAF with command/pid/dataBytes/French label/unit).
       - .../model/VehicleData.java (float[] snapshot, NaN missing, set/get/has/copy).
       - .../model/MonitorStatus.java.
       - .../model/DiagnosticReport.java.
       - .../model/DemoDrive.java (frame(elapsedMs) synthetic cycle).

                                                                                                                                                                                                                                                        Context
     Active                                                                                                                                                                                                                                                 117,868 tokens
                                                                                                                                                                                                                                                            59% used
     - No other app source/resource/build files written yet.                                                                                                                                                                                                99.2% cached
                                                                                                                                                                                                                                                            $0.01 spent
     Blocked

     - Nothing blocking; hardware (real watch + ELM327 + car) unavailable, so runtime Bluetooth/car behavior cannot be tested locally.

     Next Move

     1. Write pure OBD layer: obd/ObdParser.java (line/frame tokenization handling echo, 0: ELM line prefixes, 3-hex CAN headers/odd-token skip, compact hex, multiline DTC groups, duplicate dedupe; parsePid, parseVoltage, parseSupportedMask,
        isPidSupported, parseTroubleCodes, parseMonitors/readiness, isMilOn, parseDtcCount, parseServiceAck, isAdapterError) and obd/Elm327Client.java (request, initialize, TimeoutException, close).
     2. Write obd/ObdSession.java and WearObdApp.java per decisions.
     3. Write BluetoothPermissions helper, ui/DashboardView.java, MainActivity.java, DeviceListActivity.java, DiagnosticsActivity.java.
     4. Write resources: AndroidManifest.xml, res/values/strings.xml (French), colors.xml, styles.xml, drawables (bg_button_primary/secondary/danger.xml selectors), layouts (activity_main.xml, activity_device_list.xml, activity_diagnostics.xml,
        item_device.xml), generate PNG launcher icons via Python stdlib (draw gauge icon at 48/72/96/144 px in mipmap-mdpi/hdpi/xhdpi/xxhdpi).
     5. Write app/build.gradle (namespace com.wearobd, applicationId com.wearobd, UTF-8 Java compile, debug/release, JUnit test dep), keep/adjust proguard-rules.pro; write unit tests ObdParserTest, Elm327ClientTest (fake ByteArray/piped streams),
        maybe DemoDriveTest.
     6. Generate wrapper in repo using temp gradle wrapper --gradle-version 8.7; build/test with ANDROID_HOME=.../sdk gradle assembleDebug testDebugUnitTest; fix compile/lint/AGP minSdk issues (if AGP rejects minSdk 20, investigate before raising).
     7. Optionally inspect APK contents via aapt2/apkanalyzer or unzip; write French README.md (pairing adapter directly with watch, PIN 1234/0000, Classic ELM327 only, installation via adb install, safety/ignition caveats, no data collection/
        internet permission, hardware not tested, screen/battery notes).
     8. Final French reply concise, ending with skipped/unverified items and risks.

     Relevant Files

     - /Users/sylvain/Developer/wearobd/build.gradle: root AGP 8.5.2 skeleton (unchanged).
     - /Users/sylvain/Developer/wearobd/settings.gradle: module :app; repos config (unchanged).
     - /Users/sylvain/Developer/wearobd/gradle.properties: AndroidX/Jetifier settings (unchanged).
     - /Users/sylvain/Developer/wearobd/app/proguard-rules.pro: existing keep rules referencing com.wearobd.obd.**, com.wearobd.model.**, BluetoothSocket reflection.
     - /Users/sylvain/Developer/wearobd/app/src/main/java/com/wearobd/model/: five model classes already written.
     - /private/var/folders/p8/kx4h6j4x04nbx_7r2ytttrq40000gn/T/opencode/wearobd-build/: installed Android SDK + Gradle 8.7 + local.properties.
     - /private/var/folders/p8/kx4h6j4x04nbx_7r2ytttrq40000gn/T/opencode/obd-pids.wiki: OBD PID/readiness reference.

     Important Context

     - Environment: macOS, Java 21 (/usr/bin/java), no system gradle/adb/sdkmanager on PATH; gradle binary at /private/var/folders/p8/kx4h6j4x04nbx_7r2ytttrq40000gn/T/opencode/wearobd-build/gradle/gradle-8.7/bin/gradle, SDK at .../wearobd-build/
       sdk.
     - No gradlew, wrapper jar, app build.gradle, manifest, sources, resources, tests, README exist yet (except the five model files).
     - Watch XML layouts must use tiny dp paddings (~6–8dp) and 10–14sp text because Wear 240px screens are often 160dp wide; custom Canvas scales by pixels.
     - ELM first OBD request after ATSP0 can take seconds for protocol search: use ~12–15s timeout for initial 0100; if 0100 fails/timeouts or returns adapter error/mask 0 => ERROR “Pas de réponse du véhicule. Mettez le contact et réessayez.”
     - Stale data after ignition off usually yields NO DATA responses without prompt timeout; keep previous values and let MainActivity show SIGNAL PERDU after 3s.
     - Put standardCharsets usage is API 19+ safe; avoid java.util.function/lambdas if worried? D8 desugars Java 8; lambdas and default interface methods are not both needed—anonymous classes safer for API 20.
     - Verified Pulta listing notes pairing must be done watch-side, unpairing other devices can help, ELM327 v2.1 clones may be flaky.

     + 28 commands, 8 edits, 31 thoughts, 2 reads

     L'application est construite et compile : app/build/outputs/apk/debug/app-debug.apk.

     Ce qui est en place