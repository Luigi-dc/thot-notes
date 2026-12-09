# Granito e sabbia: tempi di apertura e chiusura

Misurati con `StartupTiming` (`-Dthot.timing=true`, righe `thot.timing <etichetta> <ms dall'avvio JVM>` su stderr).

## Prima (prima di ogni modifica visiva)

Desktop, Linux (Wayland/XWayland, JavaFX con Glass GTK), 5 avvii a freddo, vault di prova con 200 note
(fuori dal repo), impostazioni separate con `-Dthot.data.dir`.

| Avvio | start | fonts | shell | shown | first-frame | close-request | stopped | stopped - close-request |
|-------|------:|------:|------:|------:|------------:|--------------:|--------:|------------------------:|
| 1 | 311 | 384 | 623 | 810 | 1039 | 6046 | 6062 | 16 |
| 2 | 338 | 390 | 668 | 869 | 1080 | 6053 | 6069 | 16 |
| 3 | 289 | 329 | 548 | 730 | 923 | 6052 | 6063 | 11 |
| 4 | 321 | 364 | 600 | 786 | 1016 | 6054 | 6067 | 13 |
| 5 | 298 | 342 | 556 | 743 | 998 | 6054 | 6069 | 15 |
| **mediana** | 311 | 364 | 600 | 786 | **1016** | | | **15** |

Valori in ms. Mediane da usare come riferimento nel Task 10: apertura (`first-frame`) 1016 ms,
chiusura (`stopped - close-request`) 15 ms.

Cosa significano:

- `first-frame`: primo pulse disegnato dopo la fine di `start()`. `openVaultFolder` apre il vault e riempie
  l'elenco in modo sincrono sul thread JavaFX (salvo il percorso Android che chiede "Accesso a tutti i file"),
  quindi quel pulse e' il primo frame con le note in elenco.
- chiusura: da `close-request` (inizio di `onCloseRequest`) alla fine di `stop()`, cioe' `stopped - close-request`.

Come sono state fatte le misure:

- JVM lanciata a mano dal classpath di `thot-desktop` (non `javafx:run`), con
  `-Dthot.timing=true -Dthot.data.dir=<cartella temporanea> -Dprism.lcdtext=false`.
- Nessuno strumento per cliccare la finestra (xdotool, ydotool, wtype assenti, Wayland): la chiusura e'
  avviata da un lanciatore di prova fuori dal repo che, 6 s dopo l'avvio, manda `WINDOW_CLOSE_REQUEST` a
  ogni finestra. E' lo stesso evento che genera il clic sulla X: esegue `onCloseRequest`, poi la finestra
  si chiude e JavaFX chiama `stop()`.
- Gli avvii non sono "freddi" per il disco (la cache di sistema era calda); la JVM e' stata riavviata ogni volta.
- Su stderr compare un'eccezione `NoSuchElementException` dal lanciatore di prova (scorre
  `Window.getWindows()` mentre la finestra si chiude): non viene dall'app.

## Android

Non misurato: nessun dispositivo collegato (`adb devices` vuoto; adb in `~/android-sdk/platform-tools`).
Da rifare con un dispositivo: 5 volte `adb shell am force-stop thot.notes; adb shell am start -W -n thot.notes/<activity>`,
annotando `TotalTime`.

## Dopo (fine del Task 10)

Stesso metodo, stesso vault da 200 note, impostazioni nuove a ogni avvio (finestra 1180x820). Il
computer era piu' lento di quando e' stata presa la tabella "Prima" (stesso codice: 1156 ms contro 1016),
quindi la tabella ripete anche il codice del Task 0 (commit 30d5ac9) nelle condizioni di oggi.
Il confronto onesto e' `first-frame - start`, che toglie l'avvio della JVM.

| Codice | Avvio | start | fonts | shell | shown | first-frame | stopped - close-request | first-frame - start |
|--------|------:|------:|------:|------:|------:|------------:|------------------------:|--------------------:|
| Task 0 (30d5ac9), oggi | 1 | 357 | 396 | 651 | 883 | 1108 | 15 | 751 |
| | 2 | 350 | 387 | 672 | 930 | 1149 | 16 | 799 |
| | 3 | 373 | 418 | 684 | 949 | 1178 | 18 | 805 |
| | 4 | 403 | 440 | 703 | 943 | 1185 | 17 | 782 |
| | 5 | 392 | 434 | 696 | 922 | 1156 | 14 | 764 |
| | **mediana** | 373 | 418 | 684 | 930 | **1156** | **16** | **782** |
| Granito e sabbia, prima delle ottimizzazioni | 1 | 459 | 525 | 846 | 1056 | 1296 | 14 | 837 |
| | 2 | 383 | 438 | 704 | 929 | 1159 | 13 | 776 |
| | 3 | 385 | 437 | 725 | 978 | 1209 | 12 | 824 |
| | 4 | 426 | 484 | 756 | 986 | 1227 | 15 | 801 |
| | 5 | 418 | 471 | 730 | 976 | 1213 | 13 | 795 |
| | **mediana** | 418 | 471 | 730 | 978 | **1213** | **13** | **801** |
| Granito e sabbia, finale | 1 | 304 | 370 | 627 | 876 | 1051 | 14 | 747 |
| | 2 | 395 | 463 | 716 | 942 | 1098 | 15 | 703 |
| | 3 | 318 | 401 | 658 | 886 | 1042 | 12 | 724 |
| | 4 | 403 | 466 | 733 | 978 | 1175 | 13 | 772 |
| | 5 | 333 | 415 | 665 | 884 | 1037 | 12 | 704 |
| | **mediana** | 333 | 415 | 665 | 886 | **1051** | **13** | **724** |

Mediane: apertura (`first-frame - start`) 782 -> 801 -> 724 ms; chiusura 16 -> 13 -> 13 ms (Task 0, prima, finale).
Il restyle non ha peggiorato nulla in modo misurabile (801 contro 782 ms, dentro il rumore tra avvii); la chiusura
e' invariata. Rispetto alla tabella "Prima" (1016 ms / 15 ms) il valore finale e' 1051 ms / 13 ms, ma su un
computer piu' lento: il confronto valido e' quello nella stessa tabella.

### Voci piu' costose dell'apertura (mediane, ms dal marcatore precedente)

shell ~270 (costruzione di AppContext e AppShell: pulsanti e icone, prima schermata), shown ~220 (finestra
nativa e primo pulse CSS, interno a JavaFX), first-frame ~230 (`openVaultFolder`: vault ~40, indice di ricerca ~100,
finanze ~40, schermata note ~50), fonts ~55. Chiusura: 13 ms in tutto, senza attese di thread
(`shutdownNow`, nessun `awaitTermination`).

### Candidati valutati

| Candidato | Misura | Decisione |
|-----------|--------|-----------|
| Caricare il driver SQLite in un thread mentre si costruisce la finestra | `first-frame - shown` 231 -> 156 ms; `first-frame - start` 795 -> 724 (-9%) | applicato (`SearchService.warmUp`) |
| Apertura lazy di `SearchService` (nel solo costruttore) | il costo passa a `FinanceService`, che apre SQLite subito dopo: nessun guadagno | scartato, sostituito dal precedente |
| Non costruire la schermata di benvenuto se c'e' un vault da aprire | `first-frame - start` 724 -> 681 ms (-43 ms, 3,5%, sotto il 5%) | scartato |
| Non caricare `NotoEmoji-Regular.ttf` sul desktop | `fonts` 55-65 ms in entrambi i casi, nessuna differenza; l'editor la usa come font di riserva per le emoji | scartato |
| Attese di thread in `shutdown`/`context.close()` | non ce ne sono; la chiusura intera e' 13 ms | nulla da fare |
