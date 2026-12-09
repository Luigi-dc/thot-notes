# Thot

Thot è un'app local-first per prendere appunti in Markdown. Il vault è una
normale cartella di file `.md` con gli allegati accanto alle note: nessun
account, nessun database obbligatorio e nessun formato di esportazione
proprietario. L'indice di ricerca è una cache ricostruibile.

L'interfaccia è JavaFX, touch-first e adattiva su telefono, tablet e desktop.
Tutte le viste usano la stessa logica di dominio; il breakpoint cambia solo il
contenitore, non lo stato della nota.

L'aspetto è "granito e sabbia": superfici morbide e arrotondate, icone sottili
Feather, Inter per l'interfaccia e per il testo delle note, JetBrains Mono per il
codice e Noto Serif Medium solo per il titolo del documento (su Android Thot Text).
Cartelle e categorie finanziarie hanno ciascuna una tinta, senza ripetizioni fino a
sei. Sul desktop l'app è a tre colonne; su telefono e tablet il "+" è un bottone
flottante.

## Requisiti

- JDK 17+ (il progetto compila con `--release 17`)
- Maven 3.8.x (la 3.10 non è supportata dal plugin GluonFX)
- Linux, macOS o Windows per l'esecuzione desktop
- Android SDK, Xcode e GluonFX solo per compilare i pacchetti mobile

## Avvio

```bash
export JAVA_HOME=/percorso/jdk-21
export PATH="$JAVA_HOME/bin:$PATH"

mvn -q -DskipTests install
mvn -q -pl thot-desktop javafx:run
```

Per eseguire tutti i test, inclusi quelli JavaFX headless:

```bash
mvn test \
  -Dtestfx.headless=true \
  -Dtestfx.robot=glass \
  -Dglass.platform=Monocle \
  -Dmonocle.platform=Headless \
  -Dprism.order=sw \
  -Dprism.text=t2k \
  -Djava.awt.headless=true
```

I test core verificano vault, parser, task, link, ricerca, snapshot, export,
immagini, finanze e sicurezza del PIN. I test UI aprono una vera scena JavaFX e
verificano la mutazione delle checkbox in Lettura e Scrittura, il target 44×44,
caret, selezione, contenuto salvato su disco e il percorso di protezione
(lock, PIN errato/corretto, finance nascoste, widget, toast e breakpoint).

## Cosa c'è

- **Creazione guidata del vault**: “Crea un vault” apre una pagina dedicata con
  nome, posizione della cartella, anteprima del percorso e creazione della
  cartella. È raggiungibile anche da Impostazioni → “Nuovo vault”, così resta
  disponibile quando un vault è già aperto. Thot rifiuta cartelle già piene o
  vault esistenti senza toccarne i file.
- **Scrittura e Lettura** sullo stesso file Markdown. In Scrittura il sorgente
  resta modificabile; in Lettura viene renderizzato l'AST CommonMark.
- **Task GFM** con un unico `TaskCheckBox` condiviso. In Scrittura il marcatore
  `[ ]`/`[x]` resta nel testo con la larghezza originale ma è trasparente; una
  checkbox 44×44 viene ancorata all'offset esatto del parser. Un click modifica
  solo il carattere di stato, conserva caret, selezione e scroll e produce una
  sola voce di undo. Funziona anche con task annidati e nei callout.
- **Markdown GFM**: titoli, liste, task, citazioni, callout, codice, matematica,
  tabelle, note a piè di pagina, link, wikilink, embed di note e allegati.
- **Immagini**: `![[foto.jpg]]`, ridimensionamento
  `![[foto.jpg|320x200]]`, didascalia e allineamento
  `![[foto.jpg|320x200|Schema|center]]`, apertura a schermo intero con zoom,
  pan, tastiera e accesso al file originale. Le immagini mancanti mostrano un
  segnaposto, non un errore silenzioso.
- **Allegati**: copia nella cartella del vault, apertura con il programma di
  sistema, paste di immagini dagli appunti, drag-and-drop nella Scrittura.
- **Ricerca** incrementale con SQLite FTS5 e fallback automatico in memoria.
- **Albero del vault**: cartelle, note e altri file, con creazione di cartelle, rinomina,
  spostamento ed eliminazione nel cestino; i collegamenti seguono i file rinominati.
- **Grafo dei link**, pannello informazioni con outline, backlink, proprietà
  front-matter e tag.
- **Snapshot** locali, autosave con debounce, scrittura atomica e rilevamento
  delle modifiche esterne.
- **Export HTML e PDF** dal desktop.
- **Finanze local-first**: conti, categorie, budget, ricorrenze, panoramiche
  mensili/annuali e blocco `thot-finance` nelle note. Import CSV/TSV con
  anteprima, deduplica e regole salvate; export CSV su tutte le piattaforme e
  PDF su desktop; backup ZIP con ripristino e snapshot di sicurezza.
- **Privacy e sicurezza**: sezione Finanze nascondibile, blocco PIN opzionale
  con avvio protetto e auto-lock per inattività, lock screen opaca e
  soppressione di anteprime, widget e notifiche finanziarie.
- **Tema chiaro/scuro**, dimensione del testo, lingua italiana/inglese e CSS
  personalizzato.
- **Interfaccia**: tema granito (scuro) e sabbia (chiaro), icone sottili Feather,
  colore per cartella e per categoria, tre colonne sul desktop, "+" flottante su
  telefono e tablet; testo in Inter / JetBrains Mono, titolo del documento in
  Noto Serif Medium. Logo: la stele di Thot, con una versione piccola per le icone minime.
- **Comandi e quick switcher** da tastiera sul desktop.

## Struttura

```text
thot-core/      dominio, file, parser, ricerca, export, snapshot
thot-platform/  servizi di piattaforma (file chooser, capability)
thot-ui/        JavaFX, editor, renderer, schermate, tema e i18n
thot-desktop/   launcher desktop
thot-mobile/    launcher GluonFX e configurazione Android/iOS
docs/           architettura e inventario QA
```

Il package Java di base è `app.thot`; l'`applicationId` Android è `thot.notes`.
I metadati del vault stanno in `.thot/`, mai dentro il contenuto delle note.

## Vault

```text
Il mio vault/
├── .thot/
│   ├── vault.properties
│   ├── index/
│   └── snapshots/
├── Note.md
├── Cartella/
│   └── Progetto.md
└── attachments/
    ├── foto.png
    └── documento.pdf
```

Le note possono essere spostate o modificate anche con altri editor. Al riavvio
Thot ricostruisce l'indice dai file; nessun dato vive solo nel database.

## Privacy e sicurezza

Thot non crea account, non invia telemetria e non richiede un server. La
protezione locale è composta da due controlli indipendenti:

- **Finanze nascoste**: in `Impostazioni → Privacy e sicurezza` si può
  nascondere la sezione Finanze. Spariscono la voce di navigazione, la CTA di
  nuova transazione e i widget `thot-finance`; la schermata Finanze non legge i
  dati finché il flag è spento. I CSV restano nel vault e **non** vengono cifrati.
- **Blocco PIN**: un PIN opzionale di 4–12 cifre protegge l'accesso
  all'interfaccia. Viene salvato solo come hash PBKDF2-HMAC-SHA256 (salt
  casuale, 210.000 iterazioni, confronto constant-time), mai in chiaro. Il
  blocco può essere richiesto all'avvio, attivato manualmente con `Ctrl+L` o
  dopo un timeout di inattività configurabile (1, 5, 15 o 30 minuti). La lock
  screen è opaca, la schermata sottostante viene staccata dallo scene graph e
  overlay e toast vengono chiusi e sospesi.

Il PIN è un **blocco di accesso, non cifratura**: chi ha accesso alla cartella
del vault può leggere Markdown, CSV e allegati con un altro programma. Per
questo non viene presentato come protezione crittografica. Su Android 9+ è
disponibile anche lo **sblocco biometrico** tramite il `BiometricPrompt` di
sistema, con il PIN sempre disponibile come fallback; la biometria richiede un
PIN configurato e viene disattivata se il PIN viene rimosso. Su desktop e su
API < 28 il toggle è disabilitato. Nessun dato viene inviato fuori dal
dispositivo.

## Test e verifica

```bash
mvn test
mvn -q -pl thot-ui test -Dtest=ThotEditorUiTest
```

Su questa macchina la suite completa (`DISPLAY=:0 mvn test`) esegue 104 test
(66 core e 38 UI TestFX), tutti verdi. I test del blocco 8 sono `PinLockTest`
(PBKDF2 e persistenza), `ProtectionUiTest` (leak di finanze, notifiche, overlay
e lock screen), `ProtectionStartupUiTest` (blocco all'avvio) e `AutoLockUiTest`
(timer e riarmo per attività). `NewVaultUiTest` copre la pagina di creazione del
vault, la cartella su disco e il rifiuto di una cartella non vuota. Il dettaglio
del blocco è in [`docs/RAPPORTO-BLOCCO-8.md`](docs/RAPPORTO-BLOCCO-8.md); la
pagina di creazione è in
[`docs/RAPPORTO-NUOVO-VAULT.md`](docs/RAPPORTO-NUOVO-VAULT.md). Il collaudo
Android sull'S25 Ultra è in
[`docs/RAPPORTO-ANDROID.md`](docs/RAPPORTO-ANDROID.md).

La suite TestFX usa Monocle headless su CI. L'avviso
`Too small int buffer size` di Monocle è un limite del framebuffer headless, non
un fallimento del test; la suite termina con exit code 0.

## Packaging

I pacchetti nativi richiedono il toolchain della piattaforma di destinazione.
Le configurazioni stanno in `scripts/`, `flatpak/` e nei POM:

```bash
# desktop AppImage, sulla macchina di destinazione
./scripts/package-appimage.sh

# Flatpak (richiede flatpak-builder e org.freedesktop.Sdk//26.08)
./scripts/package-flatpak.sh            # oppure --stage-only senza flatpak-builder

# Windows e macOS, da Linux, senza quei sistemi (richiede podman: gli strumenti girano in un container)
./scripts/package-cross.sh              # oppure: windows, mac

# Android APK (richiede GraalVM Gluon JDK 17 + Android SDK/NDK)
./scripts/package-android.sh            # debug
./scripts/package-android.sh --release  # release (firma debug senza keystore)
```

La CI di riferimento è in `.github/workflows/`: `build.yml` (test + AppImage),
`android.yml` (APK debug/release) e `flatpak.yml` (bundle Flatpak).

Gli APK Android debug e release vengono compilati su questa macchina con GraalVM
Gluon 22.1 e Android SDK/NDK. Non è invece disponibile una firma di produzione:
la variante release usa la chiave debug e non va pubblicata. L'IPA richiede macOS e Xcode. I pacchetti
Windows e macOS non hanno una firma a pagamento: al primo avvio SmartScreen e Gatekeeper avvisano. Le
funzioni che dipendono da un servizio nativo non disponibile vengono nascoste,
non simulate.

## Stato piattaforme

- **Desktop**: build, avvio e test UI verificati su Linux. AppImage ricostruita
  con il blocco 8 e avviata da una cartella dati vuota con **stderr vuoto**.
- **Flatpak**: bundle ricostruito, installato e avviato sul runtime Freedesktop 26.08;
  l'unico messaggio su stderr è il noto avviso canberra del runtime host.
- **Android**: APK debug e release compilati (arm64-v8a, minSdk 21, targetSdk
  33), senza permesso INTERNET. La release è firmata con la chiave debug perché
  manca un keystore di produzione. Nessun dispositivo ADB era collegato: avvio
  su S25 Ultra, touch, IME e aree sicure restano da verificare su hardware.
- **iOS**: launcher e configurazione presenti, build non verificata (serve
  macOS/Xcode).
- **Windows**: installer provato su Windows 11 in macchina virtuale (installazione,
  aggiornamento, disinstallazione, note, Finanze, ricerca); la sincronizzazione non è provata.
- **macOS**: app Apple Silicon e Intel costruite da Linux con firma ad hoc, controllate
  nella struttura ma mai avviate su un Mac.
- **PDF incorporati, canvas e database viste**: non fanno parte di questa
  revisione; non sono mostrati come controlli finti nell'interfaccia.

## Licenza

Thot è software libero: puoi ridistribuirlo e modificarlo secondo i termini
della GNU General Public License, versione 3 o (a tua scelta) successiva.
Il testo completo è in `LICENSE`. Thot è fornito senza alcuna garanzia.

Copyright © 2026 gli autori di Thot.

La licenza riguarda il codice. Il nome "Thot" e il logo identificano l'app
ufficiale: chi pubblica una versione modificata la chiami con un altro nome.

Le librerie, i font e le icone usati da Thot, con le loro licenze e le note di
copyright, sono elencati in `THIRD-PARTY-NOTICES.md`.

## Licenze di terze parti

I font e le icone dell'interfaccia sono ridistribuiti con le rispettive
licenze, accanto ai file:

- **Inter**, **JetBrains Mono** — SIL Open Font License (`INTER-LICENSE.txt`,
  `JETBRAINS-MONO-LICENSE.txt`).
- **Thot Figures** — Inter con le cifre tabulari come predefinite, versione
  modificata sotto SIL Open Font License (`scripts/build-figures-font.py`).
- **Noto Serif** — SIL Open Font License (`NotoSerif-OFL.txt`), per il titolo del documento.
- **Feather** — MIT (`FEATHER-LICENSE.txt`); i percorsi usati stanno in
  `thot-ui/src/main/resources/app/thot/ui/icons/line-icons.txt`
  (`scripts/BuildLineIcons.java`).
