# Thot — architettura

Thot è un'applicazione JavaFX local-first. Il vault è una cartella di file
Markdown e allegati; l'unica fonte di verità è il testo su disco. L'indice e gli
snapshot sono cache/versioni ricostruibili.

## Moduli

| Modulo | Responsabilità | Dipendenze |
|---|---|---|
| `thot-core` | dominio, file, parser, task, link, ricerca, snapshot, export | Java 21, CommonMark, SQLite, PDFBox |
| `thot-platform` | capability e file chooser nativi | JavaFX |
| `thot-ui` | shell adattiva, editor, renderer, pannelli, tema, i18n | thot-core, thot-platform, JavaFX, RichTextFX, Ikonli |
| `thot-desktop` | entry point desktop | thot-ui |
| `thot-mobile` | entry point GluonFX e Attach storage | thot-ui, Gluon Attach |

Il package base è `app.thot`. `thot-core` non importa `javafx.*`; la UI non
conosce i dettagli di persistenza oltre ai servizi del core.

## Core

```text
app.thot.core
├── vault/       VaultService, NoteMeta, SnapshotService, VaultConfig
├── markdown/    NoteScanner, MarkdownModel, FrontMatterParser, ImageSpec
├── task/        TaskListMutator
├── parser/      WikilinkParser
├── rename/      LinkRefactorer
├── search/      SearchService, SearchIndex, SqliteSearchIndex, MemorySearchIndex
├── graph/       LinkGraph
├── template/    NoteTemplates, TemplateEngine
├── export/      ExportService
├── settings/    AppSettings
├── security/    PinLock (PBKDF2-HMAC-SHA256)
└── storage/     AtomicFileWriter
```

### File e concorrenza

Ogni scrittura passa da `AtomicFileWriter`: file temporaneo nella stessa
cartella, `fsync`, poi `ATOMIC_MOVE` con fallback. `NoteSession` mantiene testo,
revisione e hash dell'ultima scrittura, applica un debounce di 450 ms e salva
subito le mutazioni strutturali (task). Le modifiche esterne passano dallo
stesso percorso di revisione, quindi non sovrascrivono silenziosamente il testo
più recente.

`VaultService` espone le operazioni su note e allegati. Gli allegati vengono
copiati nella cartella `attachments/` con un nome univoco; i link sono relativi
al vault e funzionano anche se la cartella viene spostata.

### Parser e rendering

`NoteScanner` costruisce `NoteMeta` (titolo, front-matter, tag, heading, task,
link, parole) da una singola lettura del file. Il renderer di Lettura usa
CommonMark con estensioni GFM, task list, tabelle, note, YAML e matematica.
`WikilinkParser` riconosce `[[nota]]`, alias, heading, blocchi ed embed.

`ImageSpec` interpreta l'alias di un'immagine:

```text
![[foto.jpg]]
![[foto.jpg|320]]
![[foto.jpg|320x200]]
![[foto.jpg|320x200|Didascalia|center]]
```

Larghezza e altezza sono limiti massimi, l'aspect ratio è conservato. La
didascalia è testo semplice; l'allineamento è `left`, `center` o `right`.

### Task

`TaskListMutator` è l'unica implementazione della mutazione:

- `tasks(source)` restituisce `(linea, inizio riga, inizio marcatore, inizio
  contenuto, checked)` con offset assoluti nel sorgente;
- `toggleTaskAtLine` modifica solo i tre caratteri `[ ]`/`[x]`, preservando
  prefissi di lista/citazione, indentazione, CRLF e contenuto;
- `toggleTaskAtIndex` mappa l'ordine del renderer alla riga sorgente;
- le righe dentro i blocchi di codice recintati non sono task.

La UI non cerca mai la stringa del marcatore: usa gli offset del parser.

### Ricerca

La ricerca usa SQLite FTS5 quando il driver è disponibile. Se il driver non è
compatibile con la native image o fallisce, `SearchService` usa
`MemorySearchIndex`, serializzato su file. Entrambi sono cache: cancellare
`.thot/index/` non perde note. L'indicizzazione è incrementale per file
modificato e c'è un rescan esplicito.

## UI

`ThotApp` crea un solo `AppShell`. `Breakpoint` calcola la larghezza in dp:

- `< 600`: telefono, una colonna, barra inferiore;
- `600–1024`: tablet, elenco + nota, pannello info laterale;
- `> 1024`: desktop, rail + nota + pannello info.

Il resize non ricrea le schermate: cambia il contenitore e conserva nota,
cursore, selezione e scroll. `OverlayHost` gestisce sheet, dialoghi, palette e
viewer fullscreen in un unico layer, con chiusura Escape/back coerente.

### Creazione del vault

“Crea un vault” apre `NewVaultScreen` sulla route `NEW_VAULT`, fuori dalla
navigazione normale (`showNavigation` restituisce `false`). La pagina raccoglie
nome e cartella contenitrice, mostra in anteprima il percorso finale e crea la
cartella con `VaultService.create()`: config `.thot/config.yml`, snapshot e
trash. La validazione blocca nomi vuoti, percorsi non validi, posizioni non
scrivibili e cartelle già non vuote; una cartella vuota esistente può essere
adottata. Il nome della cartella passa da `VaultService.safeName`, mentre il
nome visualizzato del vault conserva il testo inserito. Dopo la creazione,
`AppContext.openVault` e `AppShell.afterVaultOpened` aprono le note e
richiudono la pagina. La pagina si apre dalla schermata di benvenuto (anche su Android, che al primo
avvio non crea più un vault da solo) e da Impostazioni → “Nuovo vault”;
“Annulla” torna alla schermata di provenienza senza chiudere il vault corrente.
Se la cartella scelta è nella memoria condivisa di Android, Thot chiede prima
“Accesso a tutti i file”.

### Protezione e blocco

`AppContext` è l'unico punto di verità per due flag distinti:

- `financeVisible` nasconde la sezione Finanze (persistito in
  `settings.properties` come `finance.visible`);
- `locked` rappresenta il blocco di accesso in memoria.

`canShowFinance()` è il gate obbligatorio per schermata Finanze,
`FinanceBlock`/`thot-finance`, anteprime e comandi rapidi. Quando il flag è
spento, la navigazione Finanze e la CTA “nuova transazione” vengono anche
nascoste e non riservano spazio. I file CSV restano leggibili: la visibilità non
è una cifratura.

Il PIN è memorizzato solo come `security.pinHash` con formato
`pbkdf2-sha256$210000$<salt>$<hash>` (16 byte di salt casuale, 256 bit di hash,
confronto constant-time). `AppShell` gestisce:

- blocco all'avvio quando `security.lockOnStart` è attivo e il PIN esiste;
- auto-lock con `PauseTransition` riarmata da mouse, tastiera, touch e scroll;
- blocco manuale dalla schermata Impostazioni e con `Ctrl+L`;
- lock screen in `lockHost`, fuori da `OverlayHost`; quando il blocco sale, la
  schermata attiva viene staccata da `screenHost`, `OverlayHost` viene sospeso e
  i toast vengono cancellati. Il titolo della finestra torna al nome dell'app.

Dentro `AppContext` le notifiche (`notifyInfo`, `notifyError`) vengono scartate
mentre `locked` è vero; `OverlayHost.setSuspended(true)` impedisce anche a
callback asincrone di riaprire sheet o toast sopra la lock screen. Il PIN non
cifra il vault: AES-GCM non fa parte di questa revisione. Su Android 9+ è
disponibile lo sblocco biometrico tramite il `BiometricPrompt` di sistema, con
il PIN come fallback; la biometria richiede un PIN configurato e viene
disattivata quando il PIN viene rimosso. Su desktop e API < 28 il toggle è
disabilitato.

### Stile dell'interfaccia

L'aspetto è "granito e sabbia": granito scuro e sabbia chiara, superfici
arrotondate, icone sottili e un solo accento. Il tipo di carattere è Inter per
tutta l'interfaccia e per il corpo delle note, JetBrains Mono per il codice;
l'unico serif è **Noto Serif Medium** sul titolo del documento (`.md-h1`), su
Android **Thot Text**, che contiene anche i glifi delle emoji. Lo stile vive in
un foglio separato:

- `ThemeManager.apply` inserisce `thot-theme.css` all'indice 0 e
  `thot-style.css` all'indice 1, quindi il CSS utente viene sempre dopo;
- gli importi usano **Thot Figures** (Inter con cifre tabulari): JavaFX non può
  attivare `tnum` e su Android non ha uno shaper;
- le icone sono disegnate da `LineIcon` (`Region` + `SVGPath`) a partire dai
  contorni di Feather (MIT) in `icons/line-icons.txt`, generati dal font di Ikonli
  con `scripts/BuildLineIcons.java`. Per un'icona nuova va rigenerato il file.
  L'enum `Feather` resta l'unica API pubblica; nessun font di icone a run time;
- i colori sono nei token di `thot-style.css` (`-fx-cat-N` per le sei tinte di
  cartelle e categorie). `Palette` è l'unica fonte dei colori usati dal codice
  Java (il canvas di `FinanceChart` non legge il CSS); `PaletteTest` la tiene
  allineata ai token;
- **colore per cartella**: `FolderColors` assegna una tinta a ogni cartella di
  primo livello (le sottocartelle prendono quella della cartella madre), ripartendo le
  sei tinte sull'insieme delle cartelle, così fino a sei cartelle non ne
  condividono una. **Colore per categoria**: `CategoryColors` assegna le tinte alle
  categorie che hanno spese nel mese in vista, in ordine di categoria: dentro un
  mese striscia, barre e righe concordano, da un mese all'altro una categoria può
  cambiare tinta;
- **layout**: sul desktop (>= 1025 px) tre colonne, barra laterale, elenco e nota
  affiancati (`DesktopWorkspace`); su telefono e tablet una colonna, con il "+" di
  nuova nota/movimento come bottone flottante (`#fab-new`) al posto della voce
  nella barra inferiore. Il padding sotto l'ultima riga lascia l'ultima nota
  raggiungibile e un clic in quella fascia non apre nulla;
- **logo**: la stele di Thot, in `assets/thot-logo*.svg|png` (generati da
  `scripts/build-logo.py`), con una versione "piccola" semplificata per le icone sotto i
  48 px; schermata di blocco e saluto usano `thot-128.png`;
- `AppShell.applyChrome()` marca il nodo radice con `bp-phone`, `bp-tablet` o
  `bp-desktop`, così il CSS adatta la chrome al breakpoint (per esempio le
  etichette della barra inferiore più piccole sul telefono).

Tempi di apertura e chiusura (`-Dthot.timing=true`, mediane di 5 avvii a freddo con
un vault di 200 note): vedi `docs/superpowers/plans/2026-11-27-granito-sabbia-tempi.md`.

`SplashScreen` è il saluto del primo avvio: la parola e una fila di blocchi
compaiono a scatti, un click o un tasto salta subito all'app e con "riduci
movimento" il marchio viene mostrato già completo. La scena dello splash vive
nella stessa finestra della scena principale; al termine `ThotApp` la sostituisce
e riapplica il tema, così il watcher live punta di nuovo alla scena visibile.

### Editor

L'editor è un `StyleClassedTextArea` RichTextFX. L'evidenziazione è un
`StyleSpans` calcolato sul testo e non sostituisce mai il documento. La barra di
formattazione e il menu contestuale chiamano operazioni reali sul testo o sul
`NoteSession`.

Le checkbox dei task non sono un `ParagraphGraphic` e non cambiano la larghezza
del testo:

1. `TaskListMutator.tasks` fornisce gli offset;
2. il testo del marcatore resta nel documento con `-fx-fill: transparent`, così
   caret, selezione e offset restano quelli del Markdown;
3. un layer `Pane` sopra l'editor contiene `TaskCheckBox` 44×44, posizionato con
   `getCharacterBoundsOnScreen` sui caratteri assoluti;
4. il paragrafo task riceve padding verticale CSS per creare una riga di 44 px
   reale, senza allargare il marcatore;
5. il click chiama `NoteSession`, non muove il focus e non crea una nuova voce
   di undo oltre alla mutazione minima.

Il layer viene riposizionato su scroll, resize e cambio testo. Le checkbox fuori
viewport vengono nascoste e ricreate/riposizionate quando tornano visibili.

### Lettura

`MarkdownReader` produce nodi JavaFX dall'AST. I task usano lo stesso
`TaskCheckBox` dell'editor. Link, wikilink, tag, callout, allegati e immagini
hanno handler reali. Le immagini aprono `ImageViewer`, che supporta zoom,
fit, pan, tastiera e apertura esterna.

## Test

- JUnit 5 per core: parser, offset task, CRLF, code fence, immagini, vault,
  link, ricerca, snapshot, export HTML/PDF, finanze e PBKDF2.
- TestFX con Monocle headless per la scena JavaFX: mutazione task in Lettura e
  Scrittura, target 44 px, caret/selezione, file su disco, lock screen,
  protezione da leak, PIN e auto-lock.
- `mvn test` (con `DISPLAY=:0`) esegue **104 test** (66 core e 38 UI TestFX),
  tutti verdi. `NewVaultUiTest` verifica creazione reale della cartella e
  rifiuto di una cartella non vuota; i test biometrici coprono persistenza,
  requisito del PIN e disattivazione alla rimozione del PIN.
- Il packaging verifica anche l'avvio: l'AppImage parte da una cartella dati
  vuota con **stderr vuoto**, quindi nessun avviso di parsing CSS.
- I test di packaging e i servizi nativi non sono eseguibili su questa macchina
  Linux senza SDK, firma e dispositivi.

## Limiti dichiarati

Non ci sono schermate finte. Le funzioni non disponibili su una piattaforma
vengono nascoste. In questa revisione non sono inclusi PDF incorporati con
annotazioni, canvas `.thot-canvas`, viste database, plugin desktop e sincronia
E2E: il relativo codice e i relativi controlli non esistono nell'interfaccia.
Non è inclusa neppure la cifratura AES-GCM del vault: il PIN protegge
l'accesso all'interfaccia, non i file su disco. Lo sblocco biometrico è
disponibile solo su Android 9+ con hardware e iscrizioni configurate; il PIN
resta sempre il fallback e la biometria viene disattivata se il PIN viene
rimosso.
