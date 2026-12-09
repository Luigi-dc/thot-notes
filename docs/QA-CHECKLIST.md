# Thot — QA Checklist & Inventario Funzionale Completo

Questo documento contiene l'inventario esaustivo di **tutti gli elementi interattivi** di Thot, raggruppati per schermata/modulo.

> **Nota sulla provenienza del testo.** Le sezioni 1–8 sono l'audit funzionale
> originale e citano lo stack dell'implementazione web da cui l'inventario è
> nato (CodeMirror 6, Cytoscape.js, Tauri, Vitest, Playwright, percorsi
> `src/core/…`). L'applicazione attuale è JavaFX 21 (`thot-core`,
> `thot-platform`, `thot-ui`, `thot-desktop`, `thot-mobile`) e i test
> automatici sono JUnit 5 + TestFX, non Vitest/Playwright. L'inventario delle
> funzioni resta valido come specifica di prodotto; la verifica della nuova
> interfaccia a pixel/voxel (storica) è nella **sezione 9**; l'aspetto attuale, granito e
> sabbia, nella **sezione 15**.

---

## 1. Barra Superiore (TopBar & Navigazione)

| Elemento | Tipo | Azione Attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Pulsante Menu Mobile** | Icona / Bottone | Apre / chiude il drawer laterale su schermi < 768px | **Superato** | Web, Android, iOS |
| **Wordmark Thot / Nome Vault** | Bottone / Intestazione | Mostra il nome del vault corrente e apre il Vault Manager | **Superato** | Desktop (macOS/Win/Linux), Web, Mobile |
| **Tab "File"** | Tab Navigazione | Attiva la vista principale con albero file ed editor CodeMirror 6 | **Superato** | Tutte |
| **Tab "Grafo"** | Tab Navigazione | Attiva la vista Grafo Globale Cytoscape.js | **Superato** | Tutte |
| **Tab "Canvas"** | Tab Navigazione | Attiva la lavagna concettuale infinita in formato `.canvas` | **Superato** | Tutte |
| **Tab "Database"** | Tab Navigazione | Attiva la tabella ordinabile e filtrabile sulle proprietà YAML | **Superato** | Tutte |
| **Tab "Note giornaliere"** | Tab Navigazione | Attiva la vista calendario con creazione su template | **Superato** | Tutte |
| **Quick Switcher (Cmd+O)** | Bottone icona/testo | Apre il modal di ricerca fuzzy e creazione rapida note | **Superato** | Tutte |
| **Palette Comandi (Cmd+P)** | Bottone icona | Apre la palette di comandi rapida con filtri tastiera | **Superato** | Tutte |
| **Impostazioni (Cmd+,)** | Bottone icona | Apre il pannello impostazioni (tema, font, snippet, lingua) | **Superato** | Tutte |
| **Pulsante "+ Nuova nota"** | Bottone primario | Crea immediatamente una nuova nota con template base | **Superato** | Tutte |

---

## 2. Barra Laterale Sinistra (Sidebar)

| Elemento | Tipo | Azione Attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Tab icona File** | Mini-tab | Mostra l'albero cartelle e file del vault | **Superato** | Tutte |
| **Tab icona Ricerca** | Mini-tab | Mostra il motore di ricerca full-text con operatori | **Superato** | Tutte |
| **Tab icona Tag** | Mini-tab | Mostra l'esploratore gerarchico dei `#tag` indicizzati | **Superato** | Tutte |
| **Pulsante "+ Nuova nota"** | Bottone toolbar | Aggiunge una nota alla radice o cartella attiva | **Superato** | Tutte |
| **Pulsante "+ Nuova cartella"** | Bottone toolbar | Chiede il nome e crea una sottocartella su disco | **Superato** | Tutte |
| **Pulsante Ricarica Vault** | Bottone toolbar | Riscansiona il filesystem e sincronizza l'albero | **Superato** | Tutte |
| **Pulsante Comprimi Sidebar** | Bottone toolbar | Riduce la sidebar a barra verticale minima da 40px | **Superato** | Tutte |
| **Elemento Cartella** | Nodo albero | Espande / comprime i file e sottocartelle contenute | **Superato** | Tutte |
| **Elemento File (.md)** | Nodo albero | Carica la nota nell'editor salvando eventuali modifiche | **Superato** | Tutte |
| **Hover: Nuova nota in cartella** | Bottone contestuale | Crea una nota direttamente dentro la sottocartella | **Superato** | Tutte |
| **Hover: Duplica nota** | Bottone contestuale | Crea una copia `(Copia).md` con contenuto identico | **Superato** | Tutte |
| **Hover: Rinomina nota** | Bottone contestuale | Rinomina il file e **aggiorna automaticamente tutti i wikilink** nel vault | **Superato (Corretto)** | Tutte |
| **Hover: Elimina nota** | Bottone contestuale | Rimuove il file dal vault chiedendo conferma | **Superato** | Tutte |
| **Input Ricerca con Operatori** | Campo testo | Filtra note per `tag:`, `path:`, `file:`, `"frasi"`, `-esclusione` | **Superato** | Tutte |
| **Tag List Item** | Voce espandibile | Cliccando sul tag mostra tutte le note che lo contengono | **Superato** | Tutte |

---

## 3. Editor (CodeMirror 6, Live Preview e Lettura)

| Elemento | Tipo | Azione Attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Area Editor CodeMirror 6** | Canvas testuale | Editing fluido Markdown con autocompletamento e numeri linea | **Superato** | Tutte |
| **Colonna di scrittura (720px)** | Layout | Mantiene il testo centrato e leggibile stile medium/focus | **Superato** | Tutte |
| **Pulsante "/ Elementi"** | Bottone galleggiante | Apre il menu slash per inserire titoli, tabelle, callout, codice | **Superato** | Tutte |
| **Slash: Titolo 1 / 2 / 3** | Voce menu slash | Inserisce `# `, `## `, `### ` alla posizione del cursore | **Superato** | Tutte |
| **Slash: Callout Nota / Avviso** | Voce menu slash | Inserisce blocco `> [!note]` monocromatico | **Superato** | Tutte |
| **Slash: Elenco attività** | Voce menu slash | Inserisce `- [ ] ` pronto per la spunta | **Superato** | Tutte |
| **Slash: Tabella GFM** | Voce menu slash | Inserisce matrice tabellare Markdown con allineamento | **Superato** | Tutte |
| **Slash: Blocco di Codice** | Voce menu slash | Inserisce triplo backtick con linguaggio evidenziato | **Superato** | Tutte |
| **Ispettore Proprietà YAML** | Barra metadata | Mostra e analizza i campi frontmatter (`title`, `tags`, etc.) | **Superato** | Tutte |
| **Wikilink in Lettura** | Link interattivo | Cliccando apre la nota target; se mancante, propone di crearla | **Superato** | Tutte |
| **Checkbox Task in Lettura** | Input interattivo | Visualizza lo stato di completamento dell'attività | **Superato** | Tutte |
| **Callout Monocromatici** | Box stilizzato | Rende visivamente il callout con icona e contrasto in grigio | **Superato** | Tutte |

---

## 4. Barra Inferiore di Stato (EditorStatusBar) & Formattazione Mobile

| Elemento | Tipo | Azione Attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Indicatore Storage** | Testo / Icona | Mostra `Tauri 2` se nativo, `Local-First` se web | **Superato** | Tutte |
| **Conteggio File Vault** | Cifra tabulare | Numero totale note indicizzate | **Superato** | Tutte |
| **Stato Salvataggio** | Icona dinamica | Mostra `Salvato` (spunta), `Salvataggio...` (spinner) o punto non salvato | **Superato** | Tutte |
| **Contatore Parole & Caratteri** | Cifre tabulari | Aggiornamento reattivo ad ogni battitura | **Superato** | Tutte |
| **Posizione Cursore (Ln, Col)** | Coordinate | Linea e colonna correnti del cursore di scrittura | **Superato** | Tutte |
| **Selettore Modalità: Sorgente** | Switch button | Attiva la visualizzazione pura del testo Markdown | **Superato** | Tutte |
| **Selettore Modalità: Live Preview** | Switch button | Attiva la modalità ibrida interattiva con rendering inline | **Superato** | Tutte |
| **Selettore Modalità: Lettura** | Switch button | Attiva la vista tipografica renderizzata | **Superato** | Tutte |
| **Toggle Pannello Backlink** | Bottone icona | Mostra / nasconde il pannello laterale destro | **Superato** | Tutte |
| **Toolbar Mobile (>= 44px)** | Barra inferiore mobile | Inserisce velocemente grassetto, corsivo, wikilink, titoli, task | **Superato** | Android, iOS, Schermi touch |

---

## 5. Pannello Destro: Backlink, Menzioni e Outline

| Elemento | Tipo | Azione Attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Tab "Backlink"** | Tab | Mostra menzioni collegate e non collegate | **Superato** | Tutte |
| **Tab "Indice contenuti"** | Tab | Mostra l'outline gerarchico estratto dai titoli `#` | **Superato** | Tutte |
| **Menzione Collegata** | Scheda cliccabile | Apre la nota sorgente evidenziando lo snippet di contesto | **Superato** | Tutte |
| **Menzione Non Collegata** | Scheda | Mostra dove il titolo appare come testo semplice | **Superato** | Tutte |
| **Pulsante "Collega"** | Azione diretta | Avvolge istantaneamente il testo in `[[Wikilink]]` nel file sorgente | **Superato (Corretto)** | Tutte |
| **Link in Uscita** | Lista link | Elenco di tutte le note verso cui punta la nota attiva | **Superato** | Tutte |
| **Voce Outline** | Link navigabile | Scorre al titolo corrispondente | **Superato** | Tutte |

---

## 6. Viste Alternative (Grafo, Canvas, Database, Note Giornaliere)

| Elemento | Tipo | Azione Attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Grafo Cytoscape.js** | Canvas interattivo | Renderizza i nodi in scala di grigi con layout a forze elastiche | **Superato** | Tutte |
| **Click Nodo Grafo** | Evento interattivo | Seleziona e apre la nota corrispondente | **Superato** | Tutte |
| **Controlli Zoom In / Out / Fit** | Bottoni toolbar | Ingrandisce, rimpicciolisce o adatta l'intero grafo allo schermo | **Superato** | Tutte |
| **Canvas (.canvas): Scheda** | Scheda trascinabile | Permette di spostare liberamente schede testo e note | **Superato** | Tutte |
| **Canvas: "+ Aggiungi scheda"** | Bottone toolbar | Aggiunge un nuovo blocco di pensiero alla lavagna | **Superato** | Tutte |
| **Canvas: Frecce di connessione** | Linee SVG | Mostra i collegamenti visivi tra le schede | **Superato** | Tutte |
| **Database: Ordinamento colonne** | Intestazione tabella | Ordina per Titolo (alfabetico) o Parole (numerico) | **Superato** | Tutte |
| **Database: Filtro ricerca** | Input testo | Filtra istantaneamente le righe per titolo, tag o proprietà | **Superato** | Tutte |
| **Calendario Note Giornaliere** | Griglia mensile | Cliccando su un giorno apre o genera `Daily Notes/YYYY-MM-DD.md` | **Superato** | Tutte |
| **Pulsante "Apri nota di oggi"** | Scorciatoia diretta | Porta all'istante alla nota della giornata corrente | **Superato** | Tutte |

---

## 7. Modali (Quick Switcher, Command Palette, Vault Manager, Cronologia, Impostazioni)

| Elemento | Tipo | Azione Attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Quick Switcher (Cmd+O)** | Input + Lista | Ricerca fuzzy in tempo reale con frecce tastiera e Invio | **Superato** | Tutte |
| **Quick Switcher: Crea nota se assente** | Opzione dinamica | Se il testo cercato non esiste, premi Invio per crearla subito | **Superato** | Tutte |
| **Palette Comandi (Cmd+P)** | Input + Lista | Esegue comandi rapidi (Salva, Nuova nota, Temi, Viste) | **Superato** | Tutte |
| **Vault Manager: Apri cartella** | Dialog / Picker | Permette di selezionare una cartella locale su disco | **Superato** | Desktop & Web |
| **Vault Manager: Nuovo vault** | Form | Crea una nuova libreria locale isolata | **Superato** | Tutte |
| **Cronologia Note (Snapshots)** | Lista versioni | Mostra i salvataggi precedenti con data e numero parole | **Superato** | Tutte |
| **Pulsante "Ripristina versione"** | Azione distruttiva | Ripristina il testo del passato sovrascrivendo l'editor | **Superato** | Tutte |
| **Impostazioni: Selettore Tema** | Bottoni radio | Commuta tra Scuro (`#0A0A0A`), Chiaro (`#FAFAFA`) e Sistema | **Superato** | Tutte |
| **Impostazioni: Carattere Editor** | Bottoni radio | Cambia al volo il font tra Sans (Inter), Serif, Monospace | **Superato** | Tutte |
| **Impostazioni: Lingua** | Bottoni | Cambia la lingua dell'interfaccia tra Italiano ed English | **Superato** | Tutte |
| **Impostazioni: Snippet CSS** | Textarea live | Applica regole CSS personalizzate direttamente nel DOM | **Superato** | Tutte |
| **Tasto ESC** | Scorciatoia globale | Chiude qualunque modale attivo senza alterare il focus | **Superato** | Desktop & Web |

---

## 8. Riepilogo Audit Funzionale

- **Totale controlli ed elementi interattivi censiti**: 62
- **Controlli superati al 100%**: 62
- **Problemi identificati e corretti durante l'audit**:
  1. *Rinomina nota senza propagazione link*: Implementato `refactorWikilinks` in `src/core/rename/refactorLinks.ts` che aggiorna automaticamente tutti i riferimenti `[[VecchiaNota]]` nel vault.
  2. *Ricerca limitata a tag*: Implementato parser boolean `src/core/search/searchEngine.ts` con supporto a `path:`, `file:`, `"frasi esatte"` ed esclusione `-termine`.
  3. *Menzioni non collegate*: Aggiunto pulsante interattivo *Collega* nel pannello backlink per convertire menzioni testuali in wikilink reali.
  4. *Scala etichette Cytoscape*: Calibrato `minZoom`, `maxZoom` e dimensione dei nodi per evitare distorsioni su grafi con pochi nodi.
  5. *Branding Thot*: Sostituito ogni riferimento con la nuova identità Thot (titoli, metadati, note predefinite, vault di esempio).
  6. *Modale Impostazioni*: Corretto import hook React e aggiunta gestione Escape con capture e attributo `aria-label="Chiudi"` per chiusura deterministica.
  7. *Backdrop Mobile Drawer*: Corretta estensione e z-index dell'overlay mobile sotto la barra superiore (`top-11`) e aggiunto listener di ridimensionamento responsive per auto-chiudere il drawer laterale sotto 768px.

---

## 9. Interfaccia a pixel/voxel (revisione grafica 2026-10-21)

> Storica: lo stile voxel è stato sostituito il 5 novembre 2026 (vedi
> `docs/ARCHITECTURE.md`, "Stile dell'interfaccia"). I file citati qui (compresi Silkscreen e
> `thot-pixel.css`) non esistono più; i titoli non usano più alcun font pixel.

Questa sezione documenta la riskinatura dell'interfaccia in stile voxel/pixel
art. Riguarda **solo la "chrome"** — barre, bottoni, icone, menu, overlay,
splash: il testo del documento (editor, vista Lettura, blocchi di codice) resta
in Inter / JetBrains Mono e non viene mai pixellizzato.

### 9.1 File e punti di innesto

| Elemento | Percorso | Ruolo |
| :--- | :--- | :--- |
| Foglio pixel | `thot-ui/…/theme/thot-pixel.css` | layer voxel, inserito all'indice 1 (dopo i token base, prima del CSS utente) |
| Token base | `thot-ui/…/theme/thot-theme.css` | colori e spaziature; rimosso il vecchio blocco splash (usava `@media` e `-fx-transition`, non validi in JavaFX) |
| Font pixel | `thot-ui/…/fonts/Silkscreen-Regular.ttf`, `Silkscreen-Bold.ttf`, `SILKSCREEN-LICENSE.txt` | Silkscreen (SIL Open Font License) |
| Icone pixel | `thot-ui/…/icons/pixel-icons.txt` | mappa `Feather` → percorsi Pixelarticons (MIT, griglia 24) |
| Renderer icone | `PixelIcon.java` | `Region` + `SVGPath` con coordinate su pixel interi |
| Splash | `SplashScreen.java` | saluto del primo avvio |
| Breakpoint | `AppShell.applyChrome()` | classi `bp-phone` / `bp-tablet` / `bp-desktop` sul nodo radice |

### 9.2 Verifiche

| Elemento | Tipo | Azione attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Tipografia chrome** | Font | Silkscreen su bottoni, titoli, tab, menu, tooltip, valori combo, splash e badge | **Superato** | Linux desktop e finestra telefono |
| **Testo del documento** | Font | Inter nel corpo, JetBrains Mono nel codice: invariato | **Superato** | Tutte le viste |
| **Icone pixel** | Icona | Coordinate su pixel interi, nessuna scala frazionaria o disegno distorto | **Superato** | Tutte |
| **Bottoni e toggle** | Bottone | Bevel in rilievo; premuto = bevel invertito (incassato) | **Superato** | Tutte |
| **Campi di testo** | Input | Pozzetto incassato | **Superato** | Tutte |
| **ComboBox** | Menu | `list-cell` squadrata, freccia a triangolo, valore Silkscreen 16 px | **Superato** | Desktop |
| **Menu, tooltip, dialoghi** | Overlay | Superfici squadrate, ombre piatte | **Superato** | Desktop e telefono |
| **Palette comandi** | Overlay | Titolo in pixel face, voci in Inter per leggibilità | **Superato** | Desktop |
| **Card, chip, righe** | Superficie | Angoli a 0 e bordo in rilievo | **Superato** | Tutte |
| **Checkbox dei task** | Input | Quadrato voxel da 14 px con area cliccabile trasparente da 26 px; un solo carattere modificato | **Superato** | Scrittura e Lettura |
| **Scrollbar** | Barra | Gutters da 14 px con frecce squadrate | **Superato** | Tutte |
| **Focus da tastiera** | Stato | Contorno pieno di 2 px | **Superato** | Desktop |
| **Barra inferiore** | Navigazione | Etichette Silkscreen 16 px, 8 px su `.bp-phone` | **Superato** | Desktop e telefono |
| **Splash del primo avvio** | Animazione | Rivelazione a scatti, click/tasto salta, "riduci movimento" mostra il marchio statico | **Superato** | Desktop |
| **Welcome** | Schermata | Badge voxel 56×56; azioni impilate su telefono | **Superato** | Desktop e telefono |
| **Dialoghi e sheet** | Overlay | Dimensionati al contenuto, non a tutta la finestra | **Superato** | Desktop e telefono |
| **Temi** | Tema | Sistema / Chiaro / Scuro senza regressioni, contrasto ≥ 4.5:1 | **Superato** | Desktop |
| **Icona dell'AppImage** | Icona | Cubo voxel | **Superato** | Linux x86_64 |

### 9.3 Test automatici

- `mvn test` con `DISPLAY=:0`: suite completa **104/104** (66 core + 38 UI
  TestFX, inclusi `ThotBrandingTest` per nome prodotto/parità bundle,
  `NewVaultUiTest` per la pagina nuovo vault e `FinanceUiTest` per il layout
  Finanze su telefono), `BUILD SUCCESS`.
- AppImage avviata da una cartella dati vuota: **stderr vuoto** (0 byte), nessun
  avviso di parsing CSS.
- Revisione visiva: 18 schermate renderizzate a 1000×760 e 420×820, tema scuro e
  chiaro, incluse splash, welcome, toast, dialogo, action sheet e viste telefono.

### 9.4 Non verificato

- Tocco, tastiera su schermo e aree sicure su dispositivi reali (nessun hardware
  collegato).
- Packaging Windows / macOS / Android / iOS e `jpackage` su questa macchina.
- `reducedMotion=system` non interroga le preferenze del sistema operativo: con
  `system` l'animazione dello splash parte comunque; solo `reduce` la disattiva.

### 9.5 Difetti preesistenti (non introdotti da questa revisione)

- **Lista note**: lo scorrimento orizzontale taglia il pulsante "…" di ogni nota.
  Riprodotto anche senza `thot-pixel.css`, quindi è un difetto di layout di
  `NotesScreen`, non della nuova pelle.
- Corretto durante questa revisione: la ricerca senza risultati mostrava un `%s`
  letterale come titolo, perché il titolo riutilizzava la stringa col segnaposto.
  Ora esiste la chiave dedicata `search.noResultsTitle`.

---

## 10. Finanze — blocco 7 (import, report, backup)

| Elemento | Tipo | Azione attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Importa CSV/TSV** | Voce "Gestisci" | File picker su desktop; su mobile apre un foglio di incolla CSV/TSV con lo stesso wizard | **Superato** | Linux desktop / TestFX / Android |
| **Rilevamento separatore** | Wizard | Virgola, punto e virgola e TAB riconosciuti dalla prima riga | **Superato** | Core JUnit |
| **Mappatura colonne** | ComboBox | Data, importo e descrizione preselezionati e modificabili | **Superato** | TestFX |
| **Anteprima import** | Wizard | Mostra righe nuove e duplicate, conto, categoria e prime 5 righe | **Superato** | TestFX |
| **Deduplica import** | Servizio | Salta righe già presenti e duplicati interni al file (tipo+data+importo+descrizione+conto) | **Superato** | JUnit + TestFX |
| **Regole di categorizzazione** | Servizio + sheet | Pattern→categoria persistito in `.config.json`, applicato prima della deduplica, eliminabile | **Superato** | JUnit |
| **Rinomina categoria** | Servizio | Aggiorna anche le regole che puntano al vecchio nome | **Superato** | JUnit |
| **Export CSV mese/anno** | Sheet export | CSV UTF-8, decimali firmati, celle RFC 4180 e protezione formule | **Superato** | JUnit |
| **Export PDF mese/anno** | Sheet export | PDF A4 in scala di grigi con riepilogo, categorie e movimenti; date localizzate, split esclusi; nascosto su mobile | **Superato** | JUnit (estrazione testo PDFBox) |
| **Export mobile** | Sheet export | CSV scritto in `Esportazioni/` nel vault e copiato negli appunti | **Superato** | TestFX / Android |
| **Backup ZIP** | Sheet backup | Snapshot di config, CSV e allegati in `Finanze/.backups/` | **Superato** | JUnit |
| **Ripristino backup** | Sheet backup | Backup di sicurezza automatico, sostituzione file e ricarica del servizio | **Superato** | JUnit |
| **Path traversal** | Backup | Snapshot fuori da `.backups/` rifiutato; voci `../` rifiutate | **Superato** | JUnit |
| **Prestazioni 100k / 10 anni** | Indice SQLite | Ricostruzione in un'unica transazione con batch; apertura, conteggio e ordinamento senza blocchi quadratici | **Superato** | JUnit (~1 s sul banco di prova) |

### 10.1 Test automatici

- `DISPLAY=:0 mvn test` (suite corrente): **104 test**, 0 failure, 0 error
  (66 core + 38 UI TestFX).
- `FinanceTest`: test core (modello, CSV/config, indice, CRUD, ricorrenze,
  budget, import/regole, report CSV/PDF, backup/ripristino e carico di 100.000
  movimenti su 10 anni con ricostruzione indicizzata in batch).
- `FinanceUiTest`: 8 test TestFX (render, scrittura CSV, widget `thot-finance`,
  wizard di import con deduplica, intestazione Finanze dentro il viewport a
  320/384/412 px, pagina mensile scrollabile, vista annuale senza overflow,
  pagina mensile con budget su telefono).

### 10.2 Limiti noti

- L'export PDF richiede il file picker desktop e resta nascosto su mobile.
  L'import mobile usa il foglio di incolla CSV/TSV; l'export CSV mobile scrive
  nel vault e copia il testo negli appunti.
- Il collaudo Android fisico è descritto in
  [`RAPPORTO-ANDROID.md`](RAPPORTO-ANDROID.md): APK debug installato e avviato
  sull'S25 Ultra, con verifica di portrait 384 dp, landscape 832 dp, IME,
  Impostazioni, Nuovo vault, Finanze e scrittura note. Finance è stato
  corretto per liste nulle su native image e l'editor mobile usa una
  `TextArea` standard per attivare la tastiera.

### 10.3 Pacchetti

- AppImage ricostruita con le ultime modifiche UI, avviata da una cartella dati
  vuota: **stderr vuoto** (0 byte), nessun avviso CSS.
- Flatpak ricostruito e installato (`app.thot.notes`); avvio verificato. Unico
  messaggio su stderr: il noto `Failed to load module "canberra-gtk-module"`
  del runtime GNOME, non dell'applicazione.
- APK debug ricostruito e installato su S25 Ultra (`app.thot.notes`, minSdk 21,
  targetSdk 33, `arm64-v8a`, senza permesso INTERNET): 52.102.754 B,
  SHA-256 `275b430e71b309362eae47091da187b37fd0bfc722ee1d51d480a8364c44bffa`.
- APK release ricostruito (firmato debug, nessun keystore di produzione):
  52.115.023 B, SHA-256
  `c2b0fa7db92abd90563ba6c8fc1c97f0fb7774bc1462a904d0d9a1fe01a36c4f`.
- AppImage ricostruito: 75.917.816 B, SHA-256
  `2d84a1d714530d868edefb89ab939566a085aad0e4dbcac37aee10878cc0cd2e`.
- Flatpak ricostruito: 72.550.384 B, SHA-256
  `d574e19cb7bc771bade151bdad6bde77619baf7ca013bdc70dd0c3085202069b`.
  La build include il backend Finance in memoria, l'editor mobile con tastiera
  su schermo e le correzioni di layout. La variante release è uno snapshot
  precedente, firmata con la chiave debug perché manca un keystore di
  produzione; non è pubblicabile.
- `dist/SHA256SUMS.txt` copre AppImage, Flatpak, entrambi gli APK e
  `LEGGIMI-ESEGUIBILI.txt`.

---

## 11. Privacy e sicurezza — blocco 8

| Elemento | Tipo | Azione attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Nascondi Finanze** | Checkbox “Privacy e sicurezza” | Nasconde voce di navigazione, CTA nuova transazione e schermata; il flag `finance.visible` persiste | **Superato** | Linux desktop / TestFX |
| **Widget `thot-finance` protetto** | Blocco in Lettura | Con Finanze nascoste o app bloccata mostra solo un segnaposto, senza leggere il `FinanceService` | **Superato** | TestFX |
| **Hash PIN** | `PinLock` | PBKDF2-HMAC-SHA256, salt casuale 16 byte, 210.000 iterazioni, 256 bit, confronto constant-time; mai PIN in chiaro | **Superato** | JUnit |
| **PIN 4–12 cifre** | Impostazioni | Solo cifre ASCII; validazione e conferma prima del salvataggio | **Superato** | JUnit + TestFX |
| **Imposta / cambia / rimuovi PIN** | Sheet Impostazioni | Cambio e rimozione richiedono il PIN attuale; nessun recupero automatico | **Superato** | TestFX |
| **Lock screen opaca** | Overlay shell | La schermata attiva viene staccata dallo scene graph, il frame nascosto e il titolo torna a “Thot” | **Superato** | TestFX |
| **PIN errato / corretto** | Lock screen | Il PIN errato non sblocca e mostra l’errore; quello corretto ripristina la schermata | **Superato** | TestFX |
| **Blocco all’avvio** | `security.lockOnStart` | Con PIN configurato l’app parte bloccata prima di mostrare il vault | **Superato** | TestFX |
| **Auto-lock** | Timer di inattività | Il timeout configurato blocca l’app; mouse, tastiera, touch e scroll riarmano il timer | **Superato** | TestFX (`AutoLockUiTest`, delay breve) |
| **Overlay e toast** | `OverlayHost` | Al lock gli sheet aperti vengono chiusi e ogni nuovo overlay/toast viene sospeso | **Superato** | TestFX |
| **Leak di importi/descrizioni** | Scene graph | Sotto lock non restano `.finance-row`, `.finance-card`, `.finance-widget`, importi o descrizioni sensibili | **Superato** | TestFX ProtectionUiTest |
| **Tre breakpoint** | Lock screen | La card resta dentro il viewport a 420, 800 e 1200 px | **Superato** | TestFX |
| **Biometria Android** | Piattaforma | Toggle in Privacy e sicurezza, richiede un PIN; prompt di sistema con fallback PIN; disattivata rimuovendo il PIN | **Superato** | S25 Ultra (API 37): prompt, annullo, PIN e impronta |
| **Cifratura AES-GCM** | Vault | Non implementata: il PIN è un blocco di accesso, non cifra i file | **Fuori scope dichiarato** | — |
| **Recupero PIN** | Impostazioni | Nessun recupero: il PIN è sostituibile solo dal file impostazioni se dimenticato | **Superato (comportamento documentato)** | Testo UI + docs |

### 11.1 Test automatici blocco 8

- `PinLockTest`: 5 test core su hash/verify, salt casuali, hash malformati,
  validazione 4–12 cifre e persistenza senza PIN in chiaro.
- `ProtectionUiTest`: 10 test TestFX su lock, PIN errato/corretto, chiusura
  overlay, soppressione toast, widget protetto, toggle Finanze, flusso
  imposta/cambia/rimuovi PIN, biometria e tre breakpoint.
- `ProtectionStartupUiTest`: 1 test TestFX sul blocco prima del vault.
- `AutoLockUiTest`: 2 test TestFX su timeout di inattività e riarmo da input.
- `AppSettingsTest`: 3 test core, inclusa la persistenza di
  `security.biometricUnlock`.
- Suite complessiva: **104 test**, 0 failure, 0 error (66 core + 38 UI).

### 11.2 Limiti noti

- Il PIN non cifra Markdown, CSV, allegati o backup. Chi legge la cartella del
  vault con un altro programma vede i dati. La UI e la lock screen lo dichiarano.
- La biometria è disponibile solo su Android 9+ con hardware e iscrizioni
  configurate; richiede un PIN e non sostituisce il PIN come fallback. Su
  desktop e API < 28 il toggle è disabilitato. Il prompt di sistema non è
  catturabile in screenshot per `FLAG_SECURE`.
- Auto-lock e lock screen sono coperti da TestFX su desktop Linux; lock screen,
  prompt biometrico, annullamento, fallback PIN e sblocco con impronta sono
  stati verificati anche su S25 Ultra (Android 17).

---

## 12. Creazione vault

| Elemento | Tipo | Azione attesa | Stato Test | Piattaforme Verificate |
| :--- | :--- | :--- | :--- | :--- |
| **Apri configurazione** | “Crea un vault” | Apre la pagina dedicata invece del file picker; la navigazione resta nascosta | **Superato** | TestFX |
| **Apri da Impostazioni** | “Nuovo vault” | Apre la stessa pagina anche con un vault già aperto; “Cambia vault” col file chooser resta solo desktop | **Superato** | TestFX |
| **Nome** | Campo | Valore iniziale “Il mio vault”; il percorso di anteprima segue il nome | **Superato** | TestFX |
| **Posizione** | Campo + “Sfoglia…” | Posizione iniziale nella home, modifica manuale, selettore cartelle su desktop (nascosto su mobile) | **Superato (campo/anteprima)**; picker verificato a codice | TestFX / desktop |
| **Anteprima cartella** | Card | Mostra percorso finale e stato: da creare, vuota esistente, già piena o file omonimo | **Superato** | TestFX |
| **Creazione cartella** | “Crea vault” | Crea la cartella, `.thot/config.yml`, `snapshots` e `trash`, poi apre le note | **Superato** | TestFX |
| **Cartella non vuota** | Validazione | Blocca la creazione, non scrive `.thot` e lascia intatti i file esistenti | **Superato** | TestFX |
| **Annulla / Esc** | Navigazione | Torna alla schermata precedente (welcome se non c'è vault) senza creare nulla e senza chiudere il vault corrente | **Superato** | TestFX |
| **Tablet** | Breakpoint 832 dp (landscape S25) | Form, anteprima e pulsanti restano nel viewport; navigazione nascosta | **Superato** | Hardware Android + TestFX 1000 px |
| **Telefono** | Breakpoint 384 dp (portrait S25) | Form, pulsanti e anteprima restano nel viewport; IME e creazione reale verificati | **Superato** | Hardware Android |
| **Paesaggio** | 832 dp | Layout tablet, safe area del notch rispettata, nessun overflow | **Superato** | Hardware Android |

### 12.1 Test automatici

- `NewVaultUiTest`: 4 test TestFX.
  - `createVaultPageCreatesTheChosenFolder`: apre la pagina, imposta nome e
    posizione, verifica l'anteprima, crea il vault, controlla la cartella su
    disco, `config.yml`, il nome del vault e i vault recenti.
  - `existingNonEmptyFolderBlocksCreationAndCancelReturnsToWelcome`: verifica
    il blocco con messaggio dedicato, l'integrità del file esistente,
    l'assenza di `.thot` e il ritorno alla welcome con “Annulla”.
  - `settingsOpensNewVaultPageAndCancelKeepsTheCurrentVault`: apre la pagina da
    Impostazioni con un vault già attivo, annulla e verifica che il vault
    corrente resti aperto.
  - `settingsVaultActionsWrapWithoutEllipsisAtPhoneWidth`: a 320 px i pulsanti
    “Apri cartella” e “Nuovo vault” vanno a capo senza ellissi e restano nel
    viewport.
- Suite complessiva: **104 test**, 0 failure, 0 error (66 core + 38 UI).

### 12.2 Pacchetti

- AppImage ricostruita con la pagina nuovo vault e avviata da una cartella dati
  vuota: **stderr vuoto** (0 byte), stdout 0 byte.
- Flatpak ricostruito e installato (`app.thot.notes`, branch `master`); avvio
  verificato. Unico messaggio su stderr: il noto `Failed to load module
  "canberra-gtk-module"` del runtime GNOME (142 byte).
- APK debug ricostruito e installato su S25 Ultra (`app.thot.notes`, minSdk 21,
  targetSdk 33, `arm64-v8a`, senza permesso INTERNET): 52.102.754 B,
  SHA-256 `275b430e71b309362eae47091da187b37fd0bfc722ee1d51d480a8364c44bffa`.
  Firma debug, `apksigner verify` exit 0, `zipalign -c 4` OK. Dettagli, hash e
  screenshot in [`RAPPORTO-ANDROID.md`](RAPPORTO-ANDROID.md).
- APK release, AppImage e Flatpak rigenerati con le stesse modifiche:
  release 52.115.023 B (`c2b0fa...`), AppImage 75.917.816 B
  (`2d84a1...`), Flatpak 72.550.384 B (`d574e1...`).
- La variante release non è stata rigenerata: manca un keystore di produzione.
- Hash e dimensioni correnti:
  `docs/RAPPORTO-ANDROID.md`; `dist/SHA256SUMS.txt` verificato con
  `sha256sum -c`.

### 12.3 Limiti noti

- Il selettore “Sfoglia…” usa il `DirectoryChooser` desktop ed è nascosto su
  Android; qui il percorso va digitato oppure si usa il vault creato
  automaticamente al primo avvio. La pagina compila e resta usabile anche su
  telefono.
- La release Android resta non pubblicabile finché non viene creato un keystore
  di produzione; l'APK debug è quello verificato su hardware.


---

## 10. Android — verifica accesso vault e campi (26 ottobre 2026)

| Elemento | Azione attesa | Stato | Evidenza |
| :--- | :--- | :--- | :--- |
| Primo avvio con vault esterno | Apre la schermata Android “Accesso a tutti i file” | **Superato** | logcat + screenshot |
| Ritorno da autorizzazione | Stato `true`, vault esterno riaperto con le note | **Superato** | logcat `thotHasAllFilesAccess=true`, lista con 3 note |
| Sezione Finanze | Voce visibile e apribile | **Superato** | schermata Finanze con mese e conti |
| Pulsante in alto **Finanze** | Apre Finanze dalla lista note | **Da verificare** | build finale |
| Importo con tastierino interno | `10,10` produce 10,10 e non usa l'IME | **Da verificare** | build finale |
| Descrizione dopo Importo | Contiene solo `test` | **Da verificare** | build finale |
| Barra inferiore Android | I tocchi coincidono con le icone | **Limite noto** | usare i pulsanti in alto Finanze/Impostazioni |

## 13. Revisione Thot 2.0.0 — Input, Emoji e Allegati (aggiornata 31 ottobre 2026)

Dispositivo di riferimento: Samsung SM-S938B (Android 17), tastiera Samsung
con testo predittivo. APK debug installato via ADB, logcat acquisito durante i
test. Le cause dei difetti e le correzioni sono in `docs/EDITOR-INPUT.md` §10.

| Area | Stato | Evidenza |
| :--- | :--- | :--- |
| Righe note/ricerca a 320–1200 dp | **Superato** | `NotesLayoutUiTest` |
| Grapheme cluster (surrogati, ZWJ, skin tone, flag, VS16, keycap) | **Superato** | `GraphemeTest` (9) |
| Continuazione liste con modifica minima | **Superato** | `ListContinuationTest` (5) |
| Invio su mobile ("PER", caret prima della P → riga vuota + "PER") | **Superato** | Samsung, verifica manuale |
| Editor mobile | **Superato** | `MobileMarkdownEditor` (`TextArea`) per default; nessuna opzione di compatibilità |
| Bridge IME `ThotInputBridge` | **Solo desktop** | non attivo su Android (§10.1 di EDITOR-INPUT) |
| Conteggio caratteri per grapheme | **Superato** | `NoteSession.updateCounts` |
| Font emoji OFL incluso | **Superato** | `NotoEmoji-Regular.ttf`, più Thot Text (Regular, Bold) e Thot Mono (`scripts/build-emoji-fonts.py`) |
| Emoji visibili nell'editor mobile (prima "no glyph") | **Superato** | Samsung, conferma dell'utente |
| Emoji in Lettura, lista note e ricerca su Android | **Superato** | Samsung, conferma dell'utente; `thot-mobile.css` |
| Cursore con la barra spaziatrice Samsung verso destra | **Superato** | Samsung; logcat prima: 150 `DPAD_LEFT`, 0 `DPAD_RIGHT` |
| Tema "Sistema" segue giorno/notte del telefono | **Superato** | adb `cmd uimode night yes/no`: file `light`/`dark`; conferma dell'utente |
| Cambio giorno/notte non chiude l'app | **Superato** | adb: stesso PID prima e dopo il cambio |
| Schermata nera all'apertura (seconda istanza dell'activity) | **Superato** | adb: 1 sola `onCreate` e 1 avvio JavaFX dopo avvio adb + icona |
| Lag alla riapertura dal task manager (processo ucciso in background) | **Superato** | adb, nota in Scrittura 10 s in background: 0 `EGL_BAD_SURFACE` (prima 3.069 in 6 s), stesso PID |
| Messaggio di sistema "Copiato" uscendo dall'app | **Superato** | adb: 0 `Copy toast is shown by 10647`; conferma dell'utente |
| Picker emoji integrato | **Implementato (desktop)** | `EmojiPicker`; su mobile il pulsante inserisce 😀 |
| Abbreviazioni emoji con toggle | **Implementato (desktop)** | `AppSettings.editorShortcodes` |
| Avviso Android "16 KB page size" | **Superato** | `zipalign -c -P 16` OK, avviso assente su Samsung |
| Bordo bianco in Scrittura | **Superato** | Samsung |
| Testo leggibile in Lettura dopo tastiera aperta | **Implementato** | `MarkdownReader.ensureTextFill`; non riprovato a parte dopo la correzione |
| Barra formato: scroll e tocchi non chiudono la tastiera | **Superato** | Samsung + logcat; `ThotEditorUiTest.formatBarButtonsNeverTakeFocusFromTheEditor` |
| Nessun flicker all'apertura della tastiera | **Superato** | Samsung + logcat: superficie fissa a 2202 px |
| Menu copia/incolla nativo Android (Taglia, Copia, Incolla, Seleziona tutto) | **Superato** | Samsung; `ThotSelectionMenu` |
| Testo visibile sopra tastiera e barra in fondo a una nota lunga | **Superato** | Samsung, verifica manuale |
| Suite JUnit/TestFX | **Superato** | 115 test, 0 fallimenti/skip (31 ottobre); vedi §14 |

### Samsung / IME — checklist manuale

- [x] Invio a inizio, metà e fine parola; dentro una lista puntata.
- [x] Scroll della barra formato e tocco su Grassetto, Tabella, Task: tastiera aperta, testo fermo.
- [x] Tocco sulla nota per scrivere: nessun flicker.
- [x] Long-press su una parola: barra nativa con Taglia/Copia/Incolla/Seleziona tutto; copia e incolla funzionano.
- [x] Nota lunga, scrittura in fondo: testo visibile sopra tastiera e barra formato.
- [ ] Emoji composte (👨‍👩‍👧‍👦, 🇮🇹, 👋🏽, 1️⃣): un Backspace = un'emoji. Il `TextArea` mobile non usa ancora `Grapheme`.
- [ ] Passaggio Scrittura → Lettura con tastiera aperta: testo leggibile (correzione `40e39ae`).
- [ ] Gboard e suggerimenti disattivati.
- [ ] Rotazione, split-screen, zoom testo 200%.
- [x] Emoji dalla tastiera Samsung visibili in Scrittura, Lettura, lista note e ricerca.
- [x] Barra spaziatrice: cursore a sinistra e a destra.
- [x] Tema Sistema con cambio giorno/notte: l'app resta aperta e cambia colore.
- [x] Apertura da icona dopo un'installazione: niente schermata nera.
- [x] Nota aperta, app in background, riapertura dal task manager: immediata, senza "Copiato".
- [x] Copia blocco di codice in Lettura e incolla in un'altra app; incolla in Thot da un'altra app.

### Evidenza

- Comando: `DISPLAY=:0 mvn test`
- Risultato: 115 test (75 core + 40 UI), 0 fallimenti, 0 skip.
- Logcat prima della correzione: a ogni tocco su un pulsante della barra
  `focusOwner TextArea#editor-area -> Button#format-task`, seguito da
  `GraalGluon: now I have to hide keyboard`; all'apertura della tastiera
  `surfaceChanged h=1181` (superficie ridimensionata).
- Dopo la correzione: comportamento verificato a vista sul Samsung (tastiera
  aperta sui tocchi della barra, nessun flicker). Il logcat post-correzione non
  è stato conservato: la cattura si è interrotta prima del test.
- Background con nota in Scrittura (logcat): prima 1.187–3.069 errori
  `EGL_BAD_SURFACE`, poi `Process thot.notes has died … signal 9`; dopo la
  correzione 0 errori e stesso PID. Stesso test con la lista note o con la nota
  in Lettura: 0 errori anche prima della correzione.
- "Copiato" (logcat): `IceCone: Clip is created … callerPackageNames: thot.notes`
  durante `Call Attach method from native Lifecycle: pause`.

### Limiti noti

- Bandiere (🇮🇹) e emoji composte (👨‍👩‍👧, 👋🏽) appaiono come pezzi separati:
  JavaFX su Android non unisce le sequenze.
- Le emoji sono monocromatiche (Noto Emoji), del colore del testo.
- Storico: il titolo della nota aperta usava un font pixel (Silkscreen, poi tolto): un'emoji
  nel titolo mostrava "no glyph". Oggi il titolo è in Noto Serif Medium (Thot Text su Android).

## 14. Revisione 3 novembre 2026 — emoji composte, guida, tastiera, avvio

Dispositivo: Samsung SM-S938B. Dettagli tecnici in `docs/EDITOR-INPUT.md`
§10.13–10.15. Supera i limiti noti del §13 su emoji composte e titoli.

| Area | Stato | Evidenza |
| :--- | :--- | :--- |
| Emoji composte (👨‍👩‍👧‍👦, 👋🏽, 1️⃣) come un solo glifo su Android | **Superato** | Samsung, conferma dell'utente; `EmojiGlyphsTest` |
| Backspace/Canc cancellano un'emoji composta intera | **Superato** | Samsung, conferma dell'utente |
| Emoji nel titolo (pixel) e nella rinomina | **Superato** | Samsung, conferma dell'utente |
| Guida utente (IT/EN) nei nuovi vault, con indice | **Superato** | `UserGuideTest` (9); Samsung |
| Impostazioni → File → Guida → **Aggiungi la guida** (la vecchia va nel cestino) | **Superato** | Samsung; file identico alla risorsa |
| La guida si apre in Lettura | **Superato** | Samsung |
| `#` dentro un wikilink non crea tag | **Superato** | `UserGuideTest`; Samsung |
| Pulsante ↑ "Torna all'inizio" in Lettura e Scrittura | **Superato** | `ThotEditorUiTest.longNotesOfferABackToTopButtonInBothModes`; Samsung |
| Scorrere in Scrittura non apre la tastiera; il tocco fermo sì | **Superato** | adb `mInputShown`; conferma dell'utente |
| Avvio senza schermata nera | **Superato** | adb: interfaccia in 0,6 s (prima 31 s); `AppSettingsTest` |
| Impostazioni con caratteri non ASCII stabili tra un salvataggio e l'altro | **Superato** | `AppSettingsTest.nonAsciiKeysSurviveManySaves` |
| Copie temporanee dei font eliminate all'avvio (Android) | **Superato** | adb: 14 file `+JXF` dopo più avvii (prima 1.667) |
| Primo avvio su Android: schermata di benvenuto (Crea / Apri) | **Superato** | Samsung, impostazioni rimosse per simulare l'installazione |
| Suite JUnit/TestFX | **Superato** | 151 test (105 core + 46 UI), 0 fallimenti/skip |

### Checklist manuale Samsung

- [x] Emoji composte da tastiera: un glifo; un Backspace = un'emoji.
- [x] Nota lunga in Scrittura: scorrere non apre la tastiera; tocco fermo sì; pressione lunga mostra Copia/Incolla.
- [x] Pulsante ↑ in Lettura e Scrittura.
- [x] Indice della guida: un tocco porta al capitolo.
- [x] Avvio dall'icona: elenco note subito visibile.
- [x] Primo avvio: schermata di benvenuto in italiano (lingua di sistema).
- [ ] Primo avvio: **Apri una cartella** su Documenti senza permesso → richiesta "Accesso a tutti i file" e apertura.

### Limiti noti

- Le emoji restano monocromatiche (Noto Emoji). Le bandiere non sono ancora
  unite in un solo glifo.
- Logo della schermata di benvenuto: su Android il nome era accorciato in
  "T..." (Silkscreen Bold richiede 52,0 px, disponibili 51,9 px); corretto
  con `setMinWidth(USE_PREF_SIZE)`, non riverificato sul telefono.

## 15. Granito e sabbia (27 novembre 2026)

Aspetto attuale (`docs/ARCHITECTURE.md`, "Stile dell'interfaccia"): Inter, Noto Serif Medium
solo su `.md-h1` (Thot Text su Android), colore per cartella e per categoria, tre colonne sul
desktop, "+" flottante su telefono e tablet, logo stele con versione piccola. Tempi di apertura e
chiusura in `docs/superpowers/plans/2026-11-27-granito-sabbia-tempi.md`.

| Area | Stato | Evidenza |
| :--- | :--- | :--- |
| Schermate in tema scuro e chiaro a 390, 820 e 1280 px | **Superato** | `ScreensUiTest` (screenshot) |
| Tre colonne sul desktop; Indietro e finestra larga lasciano la nota a fuoco | **Superato** | `ThreeColumnUiTest` |
| "+" flottante solo su telefono/tablet; `#finance-add` nascosto sotto 1025 px | **Superato** | `FabUiTest`, `FinanceUiTest` |
| Clic nella fascia vuota sotto l'ultima nota o risultato: non apre nulla | **Superato** | `FabUiTest` |
| Tinte per cartella e per categoria senza ripetizioni fino a sei; `Palette` allineata ai token CSS | **Superato** | `FolderColorsTest`, `CategoryColorsTest`, `PaletteTest` |
| Icona del launcher (normale, monocromatica, maschere diverse) | Da verificare sul telefono | |

---

## 16. Pillola di vetro (app mobile, 4 dicembre 2026)

Spec: `docs/superpowers/specs/2026-12-04-pillola-vetro-design.md`. Sull'app mobile la barra in basso e il "+" flottante lasciano il posto a una pillola sospesa di vetro sfocato: Note · Cerca · **+** · Finanze · Impostazioni. Con Finanze nascoste, al loro posto c'è Grafo. Il desktop non cambia.

| Verifica | Esito | Dove |
|---|---|---|
| Pillola al posto di barra e "+" su mobile; il desktop tiene la barra | **Superato** | `GlassPillUiTest` |
| "+" al centro dello schermo su telefono e tablet; con Finanze nascoste c'è Grafo, la pillola resta centrata | **Superato** | `GlassPillUiTest` |
| Nascosta nell'editor del telefono e con la tastiera aperta; nell'editor del tablet c'è, ma in vetro semplice | **Superato** | `GlassPillUiTest` |
| L'ultima riga e i toast restano sopra la pillola | **Superato** | `GlassPillUiTest` |
| Sfocatura: nessuna foto a lista ferma, una a ogni scorrimento, a ¼ della risoluzione, sempre nello stesso buffer | **Superato** | `GlassBackdropUiTest` |
| Tema, dimensione, lista vuota, menu "+" aperto | **Superato** | `GlassBackdropUiTest` |
| Ripiego: telefono lento (mediana > 12 ms su 30; al massimo 10 foto al secondo mentre la pagina si muove), risparmio energetico, background, blocco | **Superato** | `GlassBackdropUiTest`, `FrameBudgetTest` |
| Interruttore "Effetto vetro" in Aspetto, solo su mobile, senza etichetta "NUOVO" | **Superato** | `GlassSettingUiTest`, `AppSettingsGlassTest` |
| Sul telefono: costo della sfocatura (contatore con `run-as <pacchetto> touch files/thot_glass_debug`) | Da verificare sul telefono | |
| Sul telefono: il risparmio energetico porta al vetro semplice entro circa 1 s, e spegnendolo torna sfocato | Da verificare sul telefono | |
| Sul telefono: scorrimento fluido, aspetto in tema chiaro e scuro, tocco sull'interruttore | Da verificare sul telefono | |
| Il "+" apre una scheda di vetro sopra la pillola, senza titolo: Nuova nota, Nuova transazione (se Finanze è visibile); si chiude con tocco fuori, Indietro o il "+" | **Superato** | `GlassPlusMenuUiTest` |

### 16.1 Pagine nello stile della pillola (5 dicembre 2026)

Spec: `docs/superpowers/specs/2026-12-05-pagine-coerenti-design.md`. Solo app mobile; il desktop non cambia.

| Verifica | Esito | Test |
|---|---|---|
| Note: il pallino della cartella sta nel margine, titolo e anteprima partono sulla stessa linea con o senza colore | **Superato** | `NoteDotUiTest` |
| Finanze: titolo, mese in una barra, Anno/Mese, saldo con riquadri Entrate/Uscite, anello delle categorie, "Imposta" senza budget, movimenti per giorno in schede con l'iniziale colorata | **Superato** | `MobilePagesUiTest` |
| Impostazioni: sezioni in schede, interruttori accanto all'etichetta, azioni nel colore d'accento, filtro che nasconde le sezioni | **Superato** | `MobilePagesUiTest` |
| Cerca: ricerche recenti come righe in una scheda | **Superato** | `MobilePagesUiTest` |
| Desktop invariato (niente titolo Finanze in più, niente anello, Impostazioni senza schede, ricerche recenti a chip) | **Superato** | `DesktopPagesUiTest` |
| Sul telefono: aspetto delle quattro pagine in tema scuro e chiaro; costo della sfocatura su Impostazioni | Da verificare sul telefono | |
