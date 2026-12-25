# PitLane

Application autonome pour montre Android Wear 1.x (API 20 minimum) qui se connecte
directement, en Bluetooth Classic (SPP), à un adaptateur ELM327 et affiche les
paramètres moteur en direct. Interface en français, sans application téléphone
compagnon, sans AndroidX/Play Services et sans permission Internet.

## Fonctionnalités

- Tableau de bord pleine page, adapté aux écrans ronds et carrés :
  - page 1 : jauge de régime (0–8000 tr/min, zone rouge) + vitesse (km/h ou mph) ;
  - page 2 : liquide de refroidissement, air admis, charge, papillon, tension
    batterie, débit d'air (MAF) et huile moteur (PID 015C, si le véhicule le
    prend en charge, sinon `--`) ; balayer horizontalement pour changer de page.
- Bandeau d'état : `EN DIRECT` (vert), `SIGNAL PERDU` (orange après 3 s sans
  donnée valide, par exemple contact coupé), `DÉMO` (cyan).
- Connexion automatique au dernier adaptateur mémorisé. Menu (toucher l'écran) :
  diagnostics, changer d'adaptateur, unités km/h ↔ mph, mode démo, déconnecter.
- Recherche d'adaptateurs : liste des appareils associés + découverte Bluetooth
  Classic, association directement depuis la montre (PIN habituel `1234` ou `0000`).
- Diagnostics : lecture des codes défaut mémorisés (Mode 03), état du voyant
  moteur (MIL), nombre de codes, moniteurs de disponibilité (PID 0101), effacement
  des codes (Mode 04) avec confirmation puis relecture automatique.
- Mode démo : cycle de conduite synthétique, sans voiture ni ELM327.
- L'écran reste allumé uniquement quand le tableau de bord ou le démo est affiché ;
  la session OBD est fermée dès que l'application quitte le premier plan.

## Matériel et compatibilité

- Montre Android Wear 1.x ou plus récente, avec Bluetooth Classic.
- Adaptateur ELM327 **Bluetooth Classic / SPP** (les adaptateurs BLE uniquement ne
  fonctionnent pas ; les clones ELM327 v2.1 sont parfois capricieux).
- Associer l'adaptateur **directement à la montre** (Réglages → Bluetooth de la
  montre), pas au téléphone. Code d'association courant : `1234` ou `0000`. En cas
  d'échec, désassocier les appareils inutiles puis réessayer.
- Contact mis (moteur tournant ou non) pour que le véhicule réponde. La première
  requête après `ATSP0` peut prendre 10 à 15 secondes (recherche du protocole).

## Compiler et installer

Prérequis : JDK 17 ou 21, Android SDK avec la plateforme `android-34` et les
build-tools `34.0.0` (`ANDROID_HOME` ou `local.properties`).

```sh
./gradlew assembleDebug testDebugUnitTest lintDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Sans SDK Android configuré, la compilation échoue : renseigner `sdk.dir` dans
`local.properties` ou la variable `ANDROID_HOME`.

## Vie privée

- Aucune permission `INTERNET`, aucun service ni bibliothèque tierce à l'exécution.
- Aucune donnée n'est collectée ni transmise. Seuls le dernier adaptateur choisi
  (nom, adresse MAC) et le choix d'unité sont stockés localement dans les
  préférences privées de l'application ; désinstaller l'application les efface.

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
  des réponses OBD (`ObdParser`), session Bluetooth (`ObdSession`), boucle de
  polling et commandes de diagnostic (`ObdPoller`).
- `app/src/main/java/com/pitlane/model/` : PID, instantané véhicule, moniteurs,
  rapport de diagnostic, cycle de démo.
- `app/src/main/java/com/pitlane/ui/` : vue tableau de bord dessinée sur Canvas,
  plein écran.
- `app/src/main/java/com/pitlane/` : activités (`MainActivity`,
  `DeviceListActivity`, `DiagnosticsActivity`), permissions, application.
- `app/src/test/` : tests unitaires JUnit du parseur OBD, du client ELM327 et de
  la boucle de polling (flux simulé) et du mode démo.
