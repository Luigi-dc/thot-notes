# Editor senza simboli, tappa 4: le tabelle (piano)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Una tabella resta disegnata nella nota e non torna mai grezza; toccandola si apre il **pannello Tabella** (schermo intero sul telefono, dialogo sul PC) con una griglia di celle che si scrivono formattate come la nota, i comandi per righe/colonne/allineamento, e "Fatto" la riscrive come Markdown pulito in un solo passo di annulla (o non tocca nulla se nulla è cambiato).

**Architecture:** Un modello puro `TableMarkdown` (core) legge e scrive una tabella GFM (celle come Markdown di riga, allineamenti, escape `\|`). Un finder per righe `Tables` (core) trova le tabelle nella stessa scansione di `InlineMarks.read`, così l'editor nasconde le righe della tabella, tiene il cursore fuori e protegge il blocco da modifiche parziali come per i recinti di codice. Il pannello `TablePanel` usa per ogni cella un `CellEditor`, un piccolo editor di una riga con le regole della tappa 1.

**Tech Stack:** Java 21, JavaFX 21, RichTextFX 0.11.4, commonmark 0.24 con estensione GFM tables, JUnit 5, TestFX.

**Spec:** `docs/superpowers/specs/2026-11-28-editor-senza-simboli-design.md` (sezione 4). Tappe 1-3 già sul ramo `granito-sabbia`: `InlineMarks`, `EditRules` (con `refuses`/`reaching`/`confirmed` per i recinti), `MarkdownTextArea` (`reading(text)`, `codeBlocks(text)`), stati della barra (`activeStyles()`), tocco del telefono via `TouchTextEditing`.

## Global Constraints

- Il file resta Markdown puro (tabelle GFM a pipe). Aprire una nota, scorrerla o sincronizzarla non ne cambia i byte.
- La lettura (`MarkdownReader.renderTable`), l'esportazione e Thot web non cambiano: la tabella nell'editor si disegna con lo stesso codice di oggi (isola).
- Restano come oggi (nessun pannello): tabelle dentro callout, citazioni o liste (non sono blocchi di primo livello), e tutto con "Modifica come testo" (marks visibili).
- "Fatto" con nessuna cella, allineamento, numero di righe o colonne cambiato non modifica il testo (byte per byte). Altrimenti riscrive la tabella intera in un solo `rawReplace` (un passo di annulla), con colonne allineate (larghezza = la cella più larga della colonna, misurata in caratteri), una spazio dentro ogni bordo, delimitatore `---`/`:--`/`:-:`/`--:` lungo quanto la colonna (minimo 3), `|` dentro una cella scritto `\|` (salvo dentro gli spazi di codice ` `...` `, dove resta `\|` anche lì perché GFM lo richiede), nessun a capo nelle celle (un a capo incollato diventa spazio).
- Prima di scrivere, la tabella si ritrova nel testo ATTUALE all'offset di partenza con la stessa sorgente letta all'apertura del pannello; se è cambiata (per esempio una sincronizzazione mentre il pannello era aperto), non si scrive e compare il toast `table.changed` ("La tabella è cambiata nel frattempo: modifiche non salvate" / "The table changed meanwhile: changes not saved").
- Una tabella nuova dalla barra: pannello vuoto 2 colonne × 2 righe (intestazione + 1 riga) con le intestazioni "Colonna"/"Column"; alla conferma si inserisce alla posizione del cursore, con una riga vuota prima e dopo se le righe vicine non sono vuote, mai prima o dentro il front matter (`insertionPoint()`), mai dentro un blocco di codice (regola inerte della tappa 3). Annulla non scrive nulla.
- Celle: si scrivono come la nota, con le regole della tappa 1 (simboli nascosti, salto del cursore, Backspace, grassetto in attesa). Pulsanti nel pannello: Grassetto, Corsivo, Barrato, Codice (` `` `), Link; agiscono sulla cella che ha il fuoco.
- Comandi del pannello: Aggiungi riga (sotto quella col fuoco), Aggiungi colonna (a destra), Elimina riga, Elimina colonna (mai sotto 1 colonna o 1 riga di intestazione: il pulsante si disattiva), Sposta riga su/giù (l'intestazione non si sposta), Allineamento colonna (ciclo: nessuno → sinistra → centro → destra), Elimina tabella (con conferma), Annulla, Fatto.
- Tasti nelle celle: Invio va alla cella sotto (nella stessa colonna; dall'ultima riga ne aggiunge una), Tab alla cella successiva (da fine riga alla prima della riga dopo; dall'ultima cella aggiunge una riga), Maiusc+Tab alla precedente. Nessun a capo nelle celle.
- Il tocco sulla tabella nell'editor apre il pannello; i pezzi interattivi del disegno (link, caselle, pulsanti) continuano a rispondere loro. Il tocco passa da `TouchTextEditing` (telefono) e dal clic (PC), con la riga ritrovata dalla posizione a schermo, mai scorrendo i paragrafi.
- Nessun lavoro O(n) in più per tasto o movimento del cursore nell'editor: le tabelle si trovano nella stessa scansione di `InlineMarks.read`, in cache per testo. Nel pannello, il lavoro per tasto riguarda solo la cella.
- Nessuna riflessione nel codice di prodotto (build nativa GluonFX).
- I test UI si lanciano con `DISPLAY=:0`, un solo processo JavaFX alla volta. Falliscono già per ragioni di schermo: ThreeColumnUiTest, ShareUiTest, 3 in FabUiTest; `LiveIndexScrollUiTest.eachWheelTurnOverATableScrollsThePage` è instabile.
- APK: `GRAALVM_HOME=$HOME/graalvm-svm-java17-linux-gluon-22.1.0.1-Final ANDROID_HOME=$HOME/android-sdk ANDROID_SDK=$HOME/android-sdk ANDROID_NDK=$HOME/android-sdk/ndk/25.2.9519653 MVN=$HOME/.sdkman/candidates/maven/3.8.8/bin/mvn ./scripts/package-android.sh`, poi `~/android-sdk/platform-tools/adb install -r dist/Thot-2.1.0-debug.apk`.

## Review Focus

1. **Celle con contenuto difficile**: `|` scritto, `\|` già presente, codice inline con `|`, link con `|` nel testo, emoji, celle vuote, righe con meno o più celle dell'intestazione (GFM taglia o completa). Andata e ritorno senza perdere testo (Task 1).
2. **Sincronizzazione mentre il pannello è aperto**, o la nota chiusa/cambiata: "Fatto" non deve scrivere sopra il testo nuovo (Task 4).
3. **Cursore e modifiche nell'editor attorno a una tabella**: frecce, Backspace sulla riga dopo, Canc sulla riga prima, selezioni che tagliano la tabella, incolla, tastiera del telefono: mai una modifica parziale della tabella, mai il cursore dentro il testo nascosto (Task 2).
4. **Tabelle grandi sul telefono** (10 colonne, 50 righe): il pannello scorre in orizzontale e in verticale, le celle restano larghe abbastanza per un dito (Task 3).
5. **Tabelle non nostre** (in callout, in liste, con "Modifica come testo"): restano come oggi e non aprono il pannello (Task 2, 4).

---

## File

- Create `thot-core/src/main/java/app/thot/core/markdown/TableMarkdown.java` (modello, lettura, scrittura) e test `TableMarkdownTest.java`.
- Create `thot-core/src/main/java/app/thot/core/markdown/Tables.java` (finder per righe) e test `TablesTest.java` (con confronto con commonmark).
- Modify `thot-ui/.../editor/InlineMarks.java` (prefisso `TABLE`, `Reading.tables()`), `MarkdownHighlighter.java`, `EditRules.java` (protezione), `MarkdownTextArea.java` (`tables(text)`), `MarkdownEditor.java` (isole mai rivelate per le tabelle, tocco, barra).
- Create `thot-ui/src/main/java/app/thot/ui/editor/CellEditor.java` e `thot-ui/src/main/java/app/thot/ui/editor/TablePanel.java`.
- CSS in `thot-theme.css` (e `thot-mobile.css` se serve); i18n `messages_it/en.properties`.
- Test: `EditRulesTest`, `InlineMarksTest`, `LiveEditorUiTest`, nuovo `TablePanelUiTest`.

---

### Task 1: TableMarkdown, leggere e scrivere una tabella

**Files:** Create `TableMarkdown.java`, `TableMarkdownTest.java`.

**Interfaces:**
- Produces (core, puro):
  - `enum Align { NONE, LEFT, CENTER, RIGHT }`.
  - `record Table(List<String> header, List<Align> aligns, List<List<String>> rows)`: le celle sono il Markdown di riga della cella senza gli spazi ai bordi, con `\|` già tornato `|`; tutte le righe hanno tante celle quante l'intestazione (lettura come GFM: le celle in più si scartano, le mancanti sono vuote). `Table empty(int columns, int rows, String headerLabel)`. Metodi di modifica puri che restituiscono una nuova `Table`: `withCell(int row, int col, String text)` (riga -1 = intestazione), `addRow(int after)`, `addColumn(int after)`, `removeRow(int row)`, `removeColumn(int col)`, `moveRow(int row, int delta)`, `cycleAlign(int col)`.
  - `static Table parse(String source)`: `source` è il testo esatto della tabella (dalla riga d'intestazione all'ultima riga, senza newline finale). Rispetta `\|` (non separa), i `|` dentro gli spazi di codice ` `...` ` (GFM: non separano solo se scritti `\|`; seguire GFM, verificarlo contro commonmark nei test), bordi con o senza `|` iniziale/finale.
  - `static String format(Table table)`: Markdown pulito come nei Global Constraints.
  - `static boolean sameContent(Table a, Table b)`: uguali cella per cella, allineamenti e dimensioni.
- [ ] **Step 1: Test che falliscono** (`TableMarkdownTest`):
  - `parse("| a | b |\n| --- | :-: |\n| 1 | 2 |")`: intestazione `[a,b]`, allineamenti `[NONE, CENTER]`, righe `[[1,2]]`.
  - Senza bordi: `a | b\n--|--\n1 | 2` → come sopra con allineamenti NONE.
  - `\|`: `| a \| b | c |` → celle `a | b` e `c`; `format` riscrive `a \| b`.
  - Codice: `` | `x \| y` | z | `` → cella `` `x | y` `` (GFM: lo `\|` dentro il codice separa? verificare con commonmark-java 0.24 + gfm-tables e scrivere il test secondo il suo comportamento), e `format` riproduce una forma che commonmark legge identica.
  - Righe sfasate: una riga con 1 cella → completata con una vuota; con 3 → la terza scartata.
  - `format(parse(s))` per una tabella già pulita restituisce `s` identica (idempotenza); `format` allinea le colonne con spazi e mette `---` di lunghezza giusta (minimo 3), con `:` per gli allineamenti.
  - Andata e ritorno contro commonmark: per ogni campione, il testo di `format(parse(s))` analizzato da commonmark (con l'estensione tables) dà le stesse celle (testo semplice) e gli stessi allineamenti di `s`.
  - Modifiche: `addRow`, `addColumn`, `removeRow`, `removeColumn` (mai sotto 1 colonna; l'intestazione non si toglie), `moveRow` (l'intestazione non si muove; ai bordi non fa nulla), `cycleAlign` (NONE→LEFT→CENTER→RIGHT→NONE), `withCell` con un a capo → spazio.
  - `sameContent` vero tra `parse(s)` e `parse(format(parse(s)))`; falso dopo ogni modifica.
- [ ] **Step 2:** `mvn -q -pl thot-core test -Dtest=TableMarkdownTest -Dsurefire.failIfNoSpecifiedTests=false`. Atteso: FAIL.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** Stesso comando. Atteso: PASS.
- [ ] **Step 5:** Commit `A pure model that reads and writes a table`.

### Task 2: Le tabelle nell'editor: mai grezze, cursore fuori, protette

**Files:** Create `Tables.java`, `TablesTest.java` (core); modify `InlineMarks.java`, `MarkdownHighlighter.java`, `EditRules.java`, `MarkdownTextArea.java`, `MarkdownEditor.java` (`findIslands`), test `InlineMarksTest`, `EditRulesTest`, `LiveEditorUiTest`.

**Interfaces:**
- Produces in core `Tables`: `record Span(int firstLine, int lastLine, int start, int end)` (`start`..`end` = testo della tabella, newline finale escluso); `static List<Span> find(String text)` per righe, salta front matter e recinti di codice (stessa regola di `CodeFences`), solo righe che non cominciano con `>` e con rientro ≤ 3; una tabella comincia dove una riga con `|` è seguita da una riga delimitatore valida con lo stesso numero di celle, e continua finché la riga non è vuota e contiene `|` (verificare la regola esatta di continuazione di commonmark-java 0.24 tables e copiarla); `static Span at(List<Span> spans, int line)`.
- `TablesTest` confronta `Tables.find` con le `TableBlock` di primo livello di commonmark (stessi `start`/`end` di riga) su un insieme di campioni: tabella sola, con testo prima e dopo, senza bordi, con riga sfasata, dopo il front matter, dentro un recinto (nessuna), dentro una citazione (nessuna), una riga con `|` senza delimitatore (nessuna), due tabelle separate da una riga vuota. Dove commonmark dice "dentro una lista" e il finder per righe non può saperlo, il test documenta il caso e la regola resta la seguente: l'editor tratta come tabella solo ciò che è ANCHE un'isola di primo livello per `Islands` (vedi sotto).
- In `InlineMarks`: `PrefixKind.TABLE`; per ogni riga di una tabella trovata un `LinePrefix(lineStart, lineStart, lineEnd, TABLE)` su tutta la riga; `Reading.tables()` dalla stessa scansione. Nel highlighter lo stesso intervallo è MARKER (nascosto). Il test di coerenza fissato cresce con campioni di tabelle.
- In `MarkdownTextArea`: `tables(String text)` in cache per testo, accanto a `codeBlocks(text)`.
- In `MarkdownEditor.findIslands`: un'isola `TableBlock` non si rivela mai quando il cursore è dentro (le altre isole come oggi); con "Modifica come testo" invece la tabella si mostra grezza come oggi. Se un'isola tabella di commonmark non ha un `Span` corrispondente (caso lista), resta come oggi (rivelabile), e non è protetta.
- In `EditRules`: la protezione dei recinti si estende alle tabelle: un intervallo che tocca una tabella senza coprirla intera è rifiutato; inserimenti dentro rifiutati; la giunzione tra la tabella e una riga vicina non vuota non si cancella (Backspace all'inizio della riga dopo e Canc alla fine della riga prima spostano solo il cursore); con la riga vicina vuota la giunzione si può togliere (come per i recinti, M1 della tappa 3). Il cursore non riposa mai in una riga di tabella (`outOfFences` generalizzato alle righe interamente nascoste di tipo TABLE, sempre con controllo locale sulla riga, nessuna scansione).
- [ ] **Step 1: Test che falliscono.** `TablesTest` come sopra. `InlineMarksTest`: prefissi `TABLE` su tutte le righe di `"a\n\n| x | y |\n| - | - |\n| 1 | 2 |\n\nb"`, nessuno per una tabella in un recinto. Coerenza highlighter. `EditRulesTest`: le giunzioni (riga dopo, riga prima, riga vuota vicina), selezione parziale rifiutata, selezione intera permessa, il cursore salta la tabella con frecce su/giù. `LiveEditorUiTest`: `aTableNeverShowsItsMarkdownEvenWithTheCaretOnIt` (frecce su/giù attraverso la tabella: il caret salta, la tabella resta isola disegnata, il testo della sessione invariato), `aTableShowsItsMarkdownWhenEditingAsText`, `backspaceAfterATableDoesNotJoinIt`.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** `mvn -q -pl thot-core test -Dtest='TablesTest,TableMarkdownTest,CodeFencesTest,IslandsTest' -Dsurefire.failIfNoSpecifiedTests=false` e `DISPLAY=:0 mvn -pl thot-ui test -Dtest='EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest,CodeBlockUiTest'`. Atteso: PASS (perf compresi).
- [ ] **Step 5:** Commit `A table is never shown raw, the caret steps over it and edits never cut it`.

### Task 3: CellEditor e TablePanel

**Files:** Create `CellEditor.java`, `TablePanel.java`; CSS; i18n; test `TablePanelUiTest`.

**Interfaces:**
- `CellEditor extends StackPane` (o `Region`): contiene una `MarkdownTextArea` di una sola riga stilata con `MarkdownHighlighter` (marks nascosti) e le regole della tappa 1 (`snap`, `adjust`, `backspaceRange`, stile in attesa, `toggleStyle`), riusando il codice dell'editor senza copiarlo (estrarre in un aiutante condiviso ciò che serve, se è dentro `MarkdownEditor`). API: `String markdown()`, `void setMarkdown(String)`, `void bold()`, `italic()`, `strike()`, `code()`, `link()` (lo stesso prompt dell'editor), `BooleanProperty focusedProperty()`, gestori `onEnter`, `onTab`, `onShiftTab` (callback impostati dal pannello). Un a capo incollato o scritto non entra (diventa spazio). Altezza: una riga che va a capo nella cella se il testo è lungo (`wrapText` vero), larghezza minima 120 dp.
- `TablePanel extends BorderPane`: costruito da una `TableMarkdown.Table` e da due callback (`Consumer<Table> onDone`, `Runnable onCancel`) più `Runnable onDelete` (null per una tabella nuova). In alto una barra con: Annulla, titolo `table.title` ("Tabella"/"Table"), Fatto. Sotto, una barra di comandi (icone con etichetta accessibile): aggiungi riga, aggiungi colonna, elimina riga, elimina colonna, sposta su, sposta giù, allineamento, e i cinque pulsanti di stile della cella col fuoco; in fondo "Elimina tabella" (pericolo, con conferma `showDialog`). Al centro uno `ScrollPane` (orizzontale e verticale) con una `GridPane` di `CellEditor`; la riga d'intestazione in grassetto e con sfondo diverso; le colonne allineate secondo `Align` (il testo nella cella). `Table currentTable()` legge lo stato dalle celle.
- Sul telefono il pannello si mostra con `shell.overlays().showFullscreen(panel)`; sul PC in un dialogo largo (`present` come `showSheet` ma centrato, larghezza max 900): aggiungere a `OverlayHost` un `showPanel(Node, String title)` se non c'è un modo esistente; Escape = Annulla.
- i18n (it/en): `table.title`, `table.addRow`, `table.addColumn`, `table.deleteRow`, `table.deleteColumn`, `table.moveUp`, `table.moveDown`, `table.align`, `table.delete`, `table.deleteConfirm` ("Eliminare la tabella dalla nota?"), `table.changed` (vedi Global Constraints), `table.column` ("Colonna"/"Column").
- [ ] **Step 1: Test che falliscono** (`TablePanelUiTest`, senza l'editor): costruire il pannello da una tabella 2×2; scrivere in una cella con la tastiera (simboli nascosti: `**b**` scritto diventa grassetto e `markdown()` restituisce `**b**`); i comandi cambiano `currentTable()` come le funzioni pure del Task 1; Invio/Tab/Maiusc+Tab spostano il fuoco come nei Global Constraints e aggiungono righe in fondo; Annulla chiama `onCancel` e non `onDone`; Fatto chiama `onDone` con la tabella attuale; un incolla con un a capo dà uno spazio; i pulsanti elimina riga/colonna si disattivano al minimo.
- [ ] Prese di immagini (test usa-e-getta non committato, 390×800 e 1280×800, scuro e chiaro, una tabella 3×4 con grassetto, codice e un link, e una 10×20): guardarle e correggere finché la griglia è leggibile, le celle larghe almeno 120 dp, i comandi raggiungibili con un dito, nulla tagliato.
- [ ] **Step 2:** Eseguire `DISPLAY=:0 mvn -pl thot-ui test -Dtest=TablePanelUiTest`. Atteso: FAIL.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** Eseguire `TablePanelUiTest`, poi `EditRulesTest,LiveEditorUiTest,ThotEditorUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `A table panel whose cells are written like the note`.

### Task 4: Il pannello si apre dalla nota e dalla barra, e scrive

**Files:** Modify `MarkdownEditor.java` (tocco sull'isola tabella, `table()`), `TouchTextEditing` solo se serve, test `LiveEditorUiTest`/`TablePanelUiTest`.

**Interfaces:**
- `openTablePanel(Tables.Span span)`: legge la sorgente attuale dello span (`text.substring(start, end)`), `TableMarkdown.parse`, mostra il pannello. `onDone(table)`: se `TableMarkdown.sameContent(original, table)` non scrive; altrimenti ritrova la tabella nel testo attuale (stesso `start` e stessa sorgente letta all'apertura; altrimenti toast `table.changed` e nulla) e fa un `rawReplace(start, end, TableMarkdown.format(table))`. `onDelete`: stessa verifica, poi toglie la tabella e una riga vuota adiacente (prima quella dopo, se c'è), un passo di annulla.
- Tocco/clic: sul PC il clic primario sul disegno della tabella (oggi `islandStartAt` sposta il caret e rivela) apre il pannello; sul telefono il tocco passa da `TouchTextEditing` (oggi il ramo `drawnBlock` sposta il caret): per un'isola tabella con `Span` nostro apre il pannello invece. Gli elementi interattivi del disegno (link, caselle, pulsanti, marcati con `TouchTextEditing.TAP` o gestiti da `activeAt`) restano prioritari. Clic destro sulla tabella: apre il pannello (non la barra di selezione).
- `table()` (barra) con i marchi nascosti: apre il pannello con `Table.empty(2, 1, i18n.t("table.column"))`; alla conferma inserisce `format(table)` a `insertionPoint()` con una riga vuota prima e dopo quando le righe vicine non sono vuote; caret dopo la tabella. Annulla non scrive. Dentro un blocco di codice: niente (regola inerte). Con "Modifica come testo": come oggi.
- Un gancio di test `tablePanelsOpened()`.
- [ ] **Step 1: Test che falliscono.** `aTapOnATableOpensThePanelAndDoneWithNoChangeWritesNothing` (testo identico byte per byte); `doneAfterEditingACellRewritesTheTableInOneUndoStep` (testo atteso dalla `format`, un `undo` riporta l'originale); `aSyncWhileThePanelIsOpenIsNotOverwritten` (`session.replaceContent` con la tabella cambiata, poi Fatto: testo della sincronizzazione intatto, toast); `deletingATableTakesOneBlankLine`; `theTableButtonInsertsANewTableWithBlankLinesAround` (riga prima e dopo non vuote); `theTableButtonNeverWritesInThePropertiesOrInCode`; `cancelWritesNothing`; `aLinkInATableStillOpensTheLinkNotThePanel` (o il link sotto il dito risponde per primo); `aTableInACalloutDoesNotOpenThePanel`; tocco simulato del telefono (come `CalloutTapUiTest`) sulla tabella apre il pannello senza spostare il caret.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest,CodeBlockUiTest,TablePanelUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `A tap on a table opens its panel, and Done writes it back in one step`.

### Task 5: Prova sul telefono

- [ ] **Step 1:** Suite `thot-core` e `thot-ui` con `DISPLAY=:0`, un solo processo, solo se l'utente ha detto che lo schermo del PC è libero. Atteso: solo i fallimenti noti di schermo.
- [ ] **Step 2:** APK e `adb install -r`. Atteso: `Success`.
- [ ] **Step 3: Sul telefono**, in una nota di prova nuova (mai le note dell'utente): pulsante Tabella su una riga vuota → pannello, scrivere nelle celle con la tastiera (anche grassetto con il pulsante), Invio e Tab tra le celle, aggiungi/elimina righe e colonne, allineamento, Fatto → la tabella nella nota; toccarla → pannello con i valori; Fatto senza modifiche; Annulla; Elimina tabella; frecce/Backspace attorno alla tabella nella nota. Screenshot con `adb exec-out screencap -p`.
- [ ] **Step 4:** Consegnare all'utente con l'elenco di cosa provare.

---

## Tappe successive

Restano la tappa 5 (immagini, formule, note a piè, proprietà), il pulsante Finanze e il rebuild di tutti i pacchetti.
