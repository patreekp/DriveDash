# DriveDash

Launcher Android per head unit auto (schermi 10.1", Android 5.0+), con due stili di home screen intercambiabili — ispirati a CarPlay e Android Auto — e una dashboard OBD-II su una seconda pagina.

## Screenshot

Schermate reali dal head unit (1024×600).

| Dashboard OBD — scura | Dashboard OBD — chiara |
|---|---|
| ![Dashboard OBD, tema scuro](docs/screenshots/dash_dark.png) | ![Dashboard OBD, tema chiaro](docs/screenshots/dash_light.png) |

![Home in stile CarPlay](docs/screenshots/carplay.png)

## Caratteristiche

**Home in stile CarPlay**
- Griglia paginata di icone (2×5, squircle), sidebar scura con dock delle app preferite
- Tile integrate per Mappa, Musica, Calendario e Impostazioni, riordinabili con tieni-premuto-e-trascina
- Icone personalizzabili per slot: dal pacchetto integrato "iOS 27" (con abbinamento automatico chiaro/scuro) o dal dispositivo
- Sfondi personalizzabili: catalogo CarPlay integrato (organizzato per versione iOS, con varianti chiaro/scuro automatiche), catalogo Android Auto integrato, oppure immagine propria
- Dimensione icone regolabile, slot rimovibili

**Home in stile Android Auto**
- Sidebar "a pillola", mappa vettoriale 3D (MapLibre, stile OpenFreeMap, nessuna API key) con edifici in prospettiva e supporto offline
- Widget data/ora, card controlli media (qualunque sessione attiva sul device, incluso audio Bluetooth)

**Tema**
- Chiaro, scuro, oppure automatico — alba/tramonto calcolati in locale dall'ultima posizione nota, nessuna connessione a internet richiesta

**Navigazione**
- Pagina di avvio configurabile: home oppure dashboard OBD (vale anche per il tasto Home)
- Indicatore a puntini unico per pagine home + dashboard, così lo swipe tra le schermate è evidente

**Dashboard OBD-II**
- Seconda pagina raggiungibile con swipe, layout a immagine (sfondo + valori testuali), marcia in evidenza
- Riconnessione automatica all'adattatore (es. Bluetooth acceso dopo l'avvio del head unit)
- Avviso stile DDU da gara "LOW WATER TEMP — PREHEAT CYCLE ACTIVE": motore freddo, veicolo fermo e minimo sopra 900 giri; si chiude da solo a fine ciclo, tap per ignorarlo
- Dati **simulati di default** per prudenza verso il veicolo — nessuna comunicazione con la centralina finché non si disattiva esplicitamente dalle Impostazioni
- Modalità reale: Bluetooth classico (ELM327/SPP), PID OBD-II standard (SAE J1979), lettura/azzeramento codici diagnostici

**Aggiornamenti**
- Release pubblicate su GitHub Releases (APK firmati per ABI); l'app le trova da Impostazioni → Info → "Controlla aggiornamenti"

## Build

Richiede JDK 17 e Android SDK (compileSdk 35).

```bash
./gradlew assembleDebug
```

Per varianti per singola architettura (file più piccoli, utili per installazione diretta su head unit):

```bash
./gradlew assembleDebug
# genera app-armeabi-v7a-debug.apk, app-arm64-v8a-debug.apk, app-x86-debug.apk, app-x86_64-debug.apk, app-universal-debug.apk
# in app/build/outputs/apk/debug/
```

Molte head unit economiche (es. AC8227L) sono solo 32-bit: in quel caso serve `app-armeabi-v7a-debug.apk`. Per installare via adb su Wi-Fi:

```bash
adb connect <IP_headunit>:5555
adb install -r app/build/outputs/apk/debug/app-armeabi-v7a-debug.apk
```

## Stack tecnico

Kotlin, Views + ViewBinding (nessun Jetpack Compose), DI manuale (`ServiceLocator`, nessun framework pesante), Room per la configurazione della griglia, MapLibre GL per la mappa vettoriale.

## Nota sulla sicurezza OBD

La lettura dati reale dalla centralina è **disattivata di default**. Va abilitata esplicitamente dalle Impostazioni, dopo aver collegato un adattatore ELM327 via Bluetooth. I PID usati sono quelli dello standard OBD-II (mode 01), applicabili a qualunque veicolo conforme — alcuni campi (es. temperatura olio) non sono garantiti su tutti i veicoli e restano "non disponibili" se la centralina non risponde. Il campo "marcia" è una stima euristica calcolata da velocità/RPM, non un dato reale di trasmissione.

## Licenza

Da definire.
