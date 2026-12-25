# PitLane

Application autonome pour montre Android Wear 1.x (API 20 minimum) qui se connecte
directement, en Bluetooth Classic (SPP) ou en Bluetooth Low Energy (BLE), à un
adaptateur ELM327 et affiche les paramètres moteur en direct. Interface en
français, sans application téléphone compagnon, sans AndroidX/Play Services et
sans permission Internet.

## Fonctionnalités

- Tableau de bord pleine page, adapté aux écrans ronds et carrés :
  - page 1 : jauge de régime (0–8000 tr/min, zone rouge configurable) + vitesse (km/h ou mph) ;
  - pages suivantes : valeurs sélectionnées dans le menu « Personnaliser
    l'affichage » parmi liquide de refroidissement, air admis, charge, papillon,
    tension batterie, débit d'air (MAF), huile moteur (PID 015C), pression
    d'admission (MAP), avance, corrections de mélange courtes et longues et
    niveau de carburant (les PID non pris en charge affichent `--`). Par défaut :
    7 tuiles moteur puis 5 tuiles capteurs, réparties automatiquement par pages
    de 7 maximum ;
  - page trajet optionnelle : distance, carburant consommé, consommation moyenne
    et durée, réinitialisable depuis le menu ;
  - balayer horizontalement pour changer de page ; les pages et tuiles choisies
    sont mémorisées dans les préférences.
- Unités commutables depuis le menu : km/h + °C (ou mph + °F, psi, gal, mpg).
- Alerte de régime configurable (5000 à 7500 tr/min, pas de 500) avec
  vibration lorsque le seuil est atteint.
- Journal CSV local optionnel, activable/désactivable depuis le menu : une ligne
  par seconde dans `logs/pitlane.csv` (stockage externe de l'application, sans
  permission supplémentaire), valeurs en unités métriques.
- Bandeau d'état : `EN DIRECT` (vert), `SIGNAL PERDU` (orange après 3 s sans
  donnée valide, par exemple contact coupé), `DÉMO` (cyan).
- Connexion automatique au dernier adaptateur mémorisé. Menu (toucher l'écran) :
  diagnostics, changer d'adaptateur, personnaliser l'affichage, unités, alerte
  régime, réinitialiser le trajet, journal CSV, mode démo, déconnecter.
- Recherche d'adaptateurs : liste des appareils associés + découverte Bluetooth
  Classic et BLE, association directement depuis la montre (PIN habituel `1234`
  ou `0000` pour le Classic ; les adaptateurs BLE se connectent généralement sans
  association).
- Diagnostics : lecture des codes défaut mémorisés (Mode 03), en attente
  (Mode 07), permanents (Mode 0A), VIN (Mode 09), état du voyant moteur (MIL),
  nombre de codes, moniteurs de disponibilité (PID 0101), description courte en
  français des codes courants, effacement des codes mémorisés (Mode 04) avec
  confirmation puis relecture automatique.
- Mode démo : cycle de conduite synthétique, sans voiture ni ELM327.
- L'écran reste allumé uniquement quand le tableau de bord ou le démo est affiché ;
  la session OBD est fermée dès que l'application quitte le premier plan.

## Matériel et compatibilité

- Montre Android Wear 1.x ou plus récente, avec Bluetooth Classic (et BLE pour
  les adaptateurs BLE).
- Adaptateur ELM327 **Bluetooth Classic / SPP** ou **BLE (GATT)**. Pour le BLE,
  l'application utilise le premier service/caractéristique inscriptible et
  notifiable exposé par l'adaptateur (les modèles génériques FFF0/FFF1/FFF2 ou
  FFE0/FFE1 sont reconnus). Les clones ELM327 v2.1 sont parfois capricieux.
- Associer l'adaptateur **directement à la montre** (Réglages → Bluetooth de la
  montre), pas au téléphone. Code d'association courant pour le Classic : `1234`
  ou `0000`. En cas d'échec, désassocier les appareils inutiles puis réessayer.
- Contact mis (moteur tournant ou non) pour que le véhicule réponde. La première
  requête après `ATSP0` peut prendre 10 à 15 secondes (recherche du protocole).

## Compiler et installer

Prérequis : JDK 17 ou 21, Android SDK avec la plateforme `android-34` et les
build-tools `34.0.0` (`ANDROID_HOME` ou `local.properties`).

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
```

Sans SDK Android configuré, la compilation échoue : renseigner `sdk.dir` dans
`local.properties` ou la variable `ANDROID_HOME`.

### Installer sur la montre par ADB (USB)

Prérequis : `adb` (`brew install --cask android-platform-tools` sur macOS), un
câble ou un socle USB de données, et le débogage ADB activé sur la montre
(Paramètres → À propos → taper sur le numéro de build 7 fois, puis Options pour
les développeurs → Débogage ADB).

```sh
adb devices                        # autoriser l'ordinateur sur la montre si demandé
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Pour récupérer le journal CSV après l'avoir activé dans le menu :

```sh
adb pull /sdcard/Android/data/com.pitlane/files/logs/pitlane.csv
```

Pour désinstaller une ancienne version ou l'ancienne application :

```sh
adb uninstall com.wearobd
adb uninstall com.pitlane
```

### Installer par ADB via Bluetooth

ADB ne passe pas directement par Bluetooth : le téléphone associé à la montre
sert de relais. Prérequis : l'application **Android Wear** (compagnon) sur le
téléphone, le débogage USB activé sur le téléphone, et sur la montre
Options pour les développeurs → **Débogage ADB** + **Débogage via Bluetooth**.
Dans l'application Android Wear du téléphone, activer aussi **Débogage via
Bluetooth** (Paramètres avancés).

Connecter le téléphone à l'ordinateur en USB, puis :

```sh
adb devices                        # le téléphone doit apparaître
adb forward tcp:4444 localabstract:/adb-hub
adb connect localhost:4444
adb devices                        # la montre apparaît comme localhost:4444
adb -s localhost:4444 install -r app/build/outputs/apk/debug/app-debug.apk
```

En cas d'échec (`unauthorized` ou `offline`) : `adb kill-server`, réactiver le
débogage Bluetooth sur la montre et le téléphone, puis refaire `adb forward` et
`adb connect`. Cette méthode dépend de l'ancienne application Android Wear et
peut varier selon la montre ; le câble USB reste plus fiable.

Pour désinstaller via Bluetooth :

```sh
adb -s localhost:4444 uninstall com.wearobd
```

## Vie privée

- Aucune permission `INTERNET`, aucun service ni bibliothèque tierce à l'exécution.
- Aucune donnée n'est collectée ni transmise. Seuls le dernier adaptateur choisi
  (nom, adresse MAC), les choix d'unité, d'alerte de régime, d'affichage (tuiles
  et page trajet) et de journal CSV sont stockés localement dans les préférences
  privées de l'application ; le journal CSV reste sur la montre. Désinstaller
  l'application efface le tout.

## Sécurité et limites

- Ne manipulez pas la montre en conduisant : arrêtez-vous pour changer de page,
  lire les diagnostics ou effacer des codes.
- Les valeurs affichées sont indicatives et ne remplacent pas un diagnostic
  professionnel. Un voyant moteur allumé ne doit pas être ignoré.
- Effacer les codes n'efface pas une panne et réinitialise les moniteurs de
  diagnostic (un contrôle technique peut alors refuser le véhicule tant qu'ils ne
  sont pas revenus à « prêts »). Selon le véhicule, couper puis remettre le contact
  peut être nécessaire pour que l'effacement soit pris en compte.
- Laisser un ELM327 branché en permanence peut décharger la batterie du véhicule.
- L'application n'a pas pu être testée sur une vraie montre, un vrai ELM327 ni un
  vrai véhicule : le comportement Bluetooth, la consommation et le rendu réel
  restent à valider sur matériel.

## Structure

- `app/src/main/java/com/pitlane/obd/` : client ELM327 (`Elm327Client`), décodage
  des réponses OBD (`ObdParser`), session et transports Bluetooth Classic/BLE
  (`ObdSession`, `ObdTransport`, `BleElm327Transport`), boucle de polling et
  commandes de diagnostic (`ObdPoller`).
- `app/src/main/java/com/pitlane/model/` : PID, instantané véhicule, moniteurs,
  rapport de diagnostic, descriptions DTC, cycle de démo, calculs de trajet
  (`TripComputer`), configuration du tableau de bord (`DashboardConfig`) et
  journal CSV (`CsvLogger`).
- `app/src/main/java/com/pitlane/ui/` : vue tableau de bord dessinée sur Canvas,
  plein écran (jauge, tuiles moteur/capteurs, trajet).
- `app/src/main/java/com/pitlane/` : activités (`MainActivity`,
  `DeviceListActivity`, `DiagnosticsActivity`), permissions, application.
- `app/src/test/` : tests unitaires JUnit du parseur OBD, du client ELM327 et de
  la boucle de polling (flux simulé) et du mode démo.
