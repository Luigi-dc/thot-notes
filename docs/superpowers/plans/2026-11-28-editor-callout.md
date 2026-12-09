# Editor senza simboli, tappa 2: i callout (piano)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** In the editor a callout (`> [!tipo] Titolo` + righe `> `) si scrive direttamente dentro il suo riquadro colorato, senza mai mostrare `> [!tipo]` né `> `; il tipo si cambia toccando l'icona; il pulsante Callout della barra si accende dentro un callout e, premuto, lo toglie.

**Architecture:** Nell'editor un callout semplice non è più un'isola: è testo Markdown con stili di paragrafo (sfondo e barra del colore del tipo), prefisso della prima riga nascosto come ogni altro prefisso, e un'icona del tipo come graphic della prima riga. Una classe pura `Callouts` (core) trova i callout a partire dal parse CommonMark già fatto per le isole. I callout con dentro tabelle, codice, immagini sole, formule o altri callout restano isole disegnate come oggi.

**Tech Stack:** Java 21, JavaFX 21, RichTextFX 0.11.4, commonmark (già in `MarkdownBlocks`), JUnit 5, TestFX.

**Spec:** `docs/superpowers/specs/2026-11-28-editor-senza-simboli-design.md` (sezione 2). Tappa 1 già sul ramo `granito-sabbia`: `InlineMarks`, `EditRules`, `MarkdownTextArea`, stati accesi della barra (`activeStyles()`).

## Global Constraints

- Il file resta Markdown puro: un callout è sempre `> [!tipo][+-]? Titolo` seguito da righe `> `. Il tipo resta quello scritto (minuscolo/maiuscolo come l'utente), mai tradotto (`callout()` lo dice già: "Callout types are part of the Markdown contract").
- La lettura (`MarkdownReader`) e Thot web continuano a disegnare i callout come oggi: la regola `Islands.isIsland(node, source)` a due argomenti non cambia.
- Un callout chiudibile (`[!tip]-`, `[!tip]+`) nell'editor si mostra sempre aperto; il segno `+`/`-` si conserva.
- Callout con dentro una tabella, un blocco di codice, un'immagine sola su riga, un paragrafo con formula o un altro callout: restano isole (come oggi, tappa 5 li tratterà).
- Ogni modifica passa da `MarkdownTextArea.replace` (modifiche dell'utente) o `raw(...)`/`rawReplace` (modifiche del programma). Un passo di annulla per azione.
- Nessuna regressione di prestazioni: `writingALetterLeavesTheDrawingsAsTheyAre`, `aNewLineIsAWholeLineHighAtOnce`, `undoTakesBackWhatWasWrittenNotTheStylesOfTheCaretMoving` restano verdi. La scansione per cambio di caret non deve fare più di un passaggio sul testo (cache per testo, come `MarkdownTextArea.reading`).
- I test UI si lanciano con `DISPLAY=:0`, un solo processo JavaFX alla volta. Falliscono già per ragioni di schermo: ThreeColumnUiTest, ShareUiTest, 3 in FabUiTest; `LiveIndexScrollUiTest.eachWheelTurnOverATableScrollsThePage` è instabile.
- Colori per tipo (slot della palette `-fx-cat-0..5`, `Palette.COUNT`): note/info → 0 (blu); warning/caution/attention → 2 (ocra); danger/error/bug → 1 (terracotta); tip/hint/success/done/check → 4 (verde); question/help/faq → 3 (malva); quote/cite/example → 5 (sabbia); tipo sconosciuto → 0.
- Icone per tipo, le stesse di `MarkdownReader.renderQuote`: warning/caution/attention → ALERT_TRIANGLE; danger/error/bug → ALERT_CIRCLE; tip/hint → ZAP; success/done/check → CHECK_CIRCLE; question/help/faq → HELP_CIRCLE; quote/cite → MESSAGE_SQUARE; example → BOOK_OPEN; altri → INFO.
- Titolo di un callout senza titolo: il nome localizzato (`callout.<tipo>` in `messages_*.properties`; per i tipi sconosciuti il tipo con la prima lettera maiuscola), come grigio segnaposto che sparisce appena si scrive.
- APK: `GRAALVM_HOME=$HOME/graalvm-svm-java17-linux-gluon-22.1.0.1-Final ANDROID_HOME=$HOME/android-sdk ANDROID_SDK=$HOME/android-sdk ANDROID_NDK=$HOME/android-sdk/ndk/25.2.9519653 MVN=$HOME/.sdkman/candidates/maven/3.8.8/bin/mvn ./scripts/package-android.sh`, poi `~/android-sdk/platform-tools/adb install -r dist/Thot-2.1.0-debug.apk`.

## Review Focus

1. **Callout con righe pigre** (riga senza `>` subito dopo): CommonMark la include nel callout, l'editor la vede come testo normale sotto il riquadro. Test: la riga pigra non rompe gli stili né il caret (Task 2/4).
2. **Callout dentro una lista o dentro una citazione più grande** (`- > [!tip]`, `> > [!tip]`): non è un blocco di primo livello, quindi non è callout nell'editor; non deve mostrare simboli a metà né perdere testo (Task 2).
3. **Callout senza corpo** (`> [!note]` e basta) e con titolo vuoto: l'icona e il segnaposto compaiono, il caret è nel titolo, Invio crea la riga `> ` del corpo (Task 4, 6).
4. **Cambio tipo con maiuscole o tipi sconosciuti** (`[!Tip]`, `[!custom]`): il menu mostra il tipo attuale e la sostituzione cambia solo `tipo` dentro `[!…]`, il segno `+`/`-` e il titolo restano (Task 5).
5. **Rimuovere il callout** con corpo lungo e con titolo vuoto: il testo non si perde; la prima riga diventa citazione normale, o viene tolta se il titolo era vuoto, senza lasciare una riga `>` isolata (Task 5, 7).

---

## File

- Modify `thot-core/src/main/java/app/thot/core/markdown/Islands.java`: `isIsland(Node, String, boolean editor)` e `isEditableCallout`.
- Create `thot-core/src/main/java/app/thot/core/markdown/Callouts.java`: modello puro dei callout e `slot`/`icon name`/`displayName`.
- Test `thot-core/src/test/java/app/thot/core/markdown/CalloutsTest.java`.
- Modify `thot-ui/src/main/java/app/thot/ui/editor/InlineMarks.java` (prefisso `CALLOUT`), `MarkdownHighlighter.java` (nasconde il prefisso del callout), `EditRules.java` (regole di callout), `MarkdownEditor.java` (isole, stili di paragrafo, graphic, menu, barra), `MarkdownTextArea.java` (cache dei callout), `FormatBar.java` solo se serve un'icona di stato diversa.
- Modify `thot-ui/src/main/resources/app/thot/ui/theme/thot-theme.css` (e `thot-mobile.css` solo se serve): classi `callout-paragraph`, `callout-first`, `callout-last`, `callout-kind-0..5`.
- Modify `thot-ui/src/main/resources/app/thot/ui/i18n/messages_it.properties` e `messages_en.properties`.
- Test `EditRulesTest`, `InlineMarksTest`, `LiveEditorUiTest`.

---

### Task 1: Islands, la regola dell'editor

**Files:** Modify `Islands.java`. Test: `thot-core/src/test/java/app/thot/core/markdown/IslandsTest.java` (crea se manca).

**Interfaces:**
- Produces:
  - `static boolean isIsland(Node node, String source, boolean editor)`. Con `editor == false` è identica alla regola attuale. Con `editor == true`, un `BlockQuote` con prima riga `> [!tipo]` è isola solo se è un callout complesso, come sotto; tutto il resto come oggi.
  - `static boolean isEditableCallout(Node node, String source)`: `node` è un `BlockQuote` callout senza figli complessi.
  - Un figlio è complesso se è `TableBlock`, `FencedCodeBlock`, `IndentedCodeBlock`, un altro `BlockQuote`, o un `Paragraph` per cui la regola attuale dice isola (immagine sola su riga, formula `$…$`).
- Il riconoscimento della prima riga è quello di `MarkdownReader.CALLOUT`: `^\[!([\p{L}\p{N}_-]+)][+-]?[ \t]*(.*)$` sul testo del primo `Text` del primo paragrafo.

- [ ] **Step 1: Test che falliscono** in `IslandsTest`, parsando con `MarkdownBlocks.parse`:
  - `> [!tip] Titolo\n> corpo` → `isIsland(.., false)` vero, `isIsland(.., true)` falso, `isEditableCallout` vero.
  - `> [!tip]\n> |a|b|\n> |-|-|\n> |1|2|` → editor vero.
  - `> [!tip]\n> ```\n> x\n> ```` → editor vero; `> [!tip]\n> > altro` → vero; `> [!tip]\n> $x$` → vero; `> [!tip]\n> ![[img]]` → vero.
  - `> citazione normale` → né isola né callout in nessuna modalità.
  - `- > [!tip] x` (callout in una lista): `isEditableCallout` falso, e il blocco primo livello (lista) non è isola.
- [ ] **Step 2:** `mvn -q -pl thot-core test -Dtest=IslandsTest`. Atteso: FAIL (metodo mancante).
- [ ] **Step 3:** Implementare `isIsland(Node,String,boolean)` e `isEditableCallout`; l'attuale `isIsland(Node,String)` chiama la nuova con `false`.
- [ ] **Step 4:** Stesso comando. Atteso: PASS.
- [ ] **Step 5:** Commit `Islands knows which callouts the editor can write in`.

### Task 2: Callouts, il modello

**Files:** Create `Callouts.java` e `CalloutsTest.java`.

**Interfaces:**
- Consumes: `MarkdownBlocks.parse(String).blocks()` con `block.node()`, `block.start()`, `block.end()`, `block.source(text)`; `Islands.isEditableCallout`.
- Produces:
  - `record Callout(int start, int end, int firstLine, int lastLine, String type, char fold, int prefixEnd, int titleStart, int titleEnd)`. `start`/`end` sono offset del blocco nel testo; `firstLine`/`lastLine` righe (0-based); `fold` è `'+'`, `'-'` o `0`; `prefixEnd` è l'offset in cui comincia il titolo dopo `> [!tipo]- ` (spazi inclusi); `titleStart == prefixEnd`; `titleEnd` è la fine della riga di intestazione.
  - `static List<Callout> find(String text, MarkdownBlocks.Parse parse)`: solo callout editabili di primo livello, in ordine.
  - `static int slot(String type)`, `static String icon(String type)` (il nome del `Feather` per il tipo, come stringa, es. `"ZAP"`), `static String displayKey(String type)` (`"callout." + type.toLowerCase(Locale.ROOT)`).
  - `static final List<String> TYPES = List.of("note","info","tip","warning","danger","success","question","example","quote")` per il menu.
  - `static Callout at(List<Callout> callouts, int line)`: il callout che contiene la riga, o null.

- [ ] **Step 1: Test che falliscono** (`CalloutsTest`):
  - `"x\n\n> [!tip]- Titolo\n> uno\n> due\n\ny"`: un solo callout, `firstLine==2`, `lastLine==4`, `type=="tip"`, `fold=='-'`, il testo da `titleStart` a `titleEnd` è `Titolo`.
  - `"> [!note]\n"`: titolo vuoto (`titleStart==titleEnd`), `lastLine==firstLine`.
  - Il tipo mantiene le maiuscole: `> [!Tip] a` → `type=="Tip"`, ma `slot("Tip")==4` e `slot("custom")==0`.
  - Un callout complesso (con tabella) non compare; un callout in una lista non compare.
  - Riga pigra: `"> [!tip] a\nlazy"` → `lastLine==1` (il parse CommonMark la include); il test dichiara il comportamento scelto: **il callout include la riga pigra** (l'editor la tratta come corpo; le sue righe senza `>` non hanno prefisso da nascondere).
  - `at(callouts, line)` per righe dentro, fuori, sul bordo.
- [ ] **Step 2:** `mvn -q -pl thot-core test -Dtest=CalloutsTest`. Atteso: FAIL.
- [ ] **Step 3:** Implementare. Il titolo si legge dalla prima riga del blocco con la stessa regex del lettore; `prefixEnd` si trova dall'inizio riga + `> ` + `[!tipo]` + segno + spazi.
- [ ] **Step 4:** Stesso comando. Atteso: PASS.
- [ ] **Step 5:** Commit `A pure model of the callouts the editor writes in`.

### Task 3: Il prefisso del callout è nascosto

**Files:** Modify `InlineMarks.java` (~riga 149), `MarkdownHighlighter.java` (~riga 345), test `InlineMarksTest`, `LiveEditorUiTest`.

**Interfaces:**
- Consumes: `Callouts` (solo il regex della prima riga, esposto come `Callouts.HEADER`).
- Produces: `InlineMarks.PrefixKind.CALLOUT`. Per la prima riga di un callout il prefisso è un solo `LinePrefix(lineStart, start, end, CALLOUT)` da `>` fino all'inizio del titolo, quindi comprende `> [!tipo]- ` e gli spazi. Le altre righe del callout restano `QUOTE` come oggi.
- Una riga è "prima riga di callout" per le regex quando: matcha `^ {0,3}>[ \t]?\[!([\p{L}\p{N}_-]+)][+-]?[ \t]*` e la riga precedente non è una riga di citazione (non inizia con `>`) né dentro un recinto o front matter. Il prefisso non dipende dal fatto che il callout sia complesso (le isole hanno il testo nascosto comunque).

- [ ] **Step 1: Test che falliscono.**
  - `InlineMarksTest`: `prefixes("> [!tip]- Titolo\n> corpo")` → `CALLOUT(0,0,12)` poi `QUOTE(16,16,18)`; `prefixes("> a\n> [!tip] x")` → la seconda riga è `QUOTE` (non è prima riga di blockquote); `prefixes("```\n> [!tip] x\n```")` → nessun prefisso; `hidden(...)` copre tutto il prefisso.
  - Test di coerenza (esiste per I1: `theHighlighterHidesExactlyWhatTheMarksAre`): aggiungere campioni con callout, callout chiudibile, titolo vuoto, tipo maiuscolo. L'evidenziatore deve nascondere esattamente `InlineMarks.hidden`.
  - `LiveEditorUiTest.aCalloutHidesItsMarksEvenWithTheCaretInIt`: nota `> [!tip] Titolo\n> corpo`; il caret nel titolo e nel corpo; né `> [!tip]- ` né `> ` sono visibili (`hidden(offset)` vero).
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare in `InlineMarks` il prefisso CALLOUT; in `MarkdownHighlighter` marcare quell'intervallo `MARKER` (nascosto).
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `A callout's opening is hidden like any other line prefix`.

### Task 4: Il riquadro del callout nell'editor

**Files:** Modify `MarkdownEditor.java` (isole ~riga 650-670, `updateParagraphStyle` ~riga 1572, factory ~riga 159, `graphicAt`), `MarkdownTextArea.java` (`callouts()` in cache), CSS, i18n, test `LiveEditorUiTest`.

**Interfaces:**
- Consumes: `Islands.isIsland(Node,String,true)`, `Callouts.find`, `Callouts.slot/icon/displayKey/at`.
- Produces:
  - `MarkdownEditor` smette di trattare come isola i callout semplici: `isIsland` chiama `Islands.isIsland(node, source, true)`.
  - `MarkdownTextArea.callouts()`: la lista di callout del testo attuale, in cache per testo (usa lo stesso parse di `findIslands`; non parsare due volte).
  - Stili di paragrafo (classi, in `updateParagraphStyle` prima di `quote-paragraph`): per ogni riga di un callout `callout-paragraph` + `callout-kind-<slot>`; la prima riga aggiunge `callout-first`, l'ultima `callout-last` (una riga sola ha entrambe).
  - Un nuovo tipo di graphic per la prima riga: `CalloutHeader(Callout)`, un `Region` con l'icona `Ui.icon(...)` del tipo (16 px, colore del tipo) e, quando il titolo è vuoto, un'etichetta grigia con `i18n.t(Callouts.displayKey(type))` (per tipi sconosciuti il tipo con la prima lettera maiuscola). Riserva a sinistra la larghezza di icona + 8 px. Si rifà quando cambia la vuotezza del titolo o il tipo (usa `graphicKey`/`reconcileGraphics`, come per le voci di elenco).
  - Il tocco sull'icona chiama `calloutMenu(Callout)` (Task 5); il tocco altrove nel riquadro mette il caret.
- CSS (`thot-theme.css`): `.markdown-editor .callout-paragraph` sfondo `-fx-bg-surface`, padding sinistro 14px/destro 12px, barra di 3px a sinistra nel colore del tipo (`-fx-cat-<n>` tramite classi `callout-kind-0..5`, definite per tema chiaro e scuro come gli altri `-fx-cat`); `.callout-first` padding alto 10px e angoli superiori 8px; `.callout-last` padding basso 10px e angoli inferiori 8px; il testo del titolo è in grassetto (`callout-title`, uno stile di testo sulla riga di intestazione, vedi sotto). Le righe consecutive del callout non hanno spazio tra loro.
- Il titolo ha stile di testo `md-callout-title` (grassetto 13px come `.callout-title` del lettore) applicato da `MarkdownHighlighter` all'intervallo `titleStart..titleEnd`.
- i18n: nessuna chiave nuova per i nomi (esistono `callout.*`); aggiungere `callout.type`, "Tipo" / "Type" per il titolo del menu e `callout.remove`, "Rimuovi callout" / "Remove callout".

- [ ] **Step 1: Test che falliscono** (`LiveEditorUiTest`):
  - `aSimpleCalloutIsWrittenInNotDrawn`: `> [!tip] Titolo\n> corpo`; nessuna isola per quelle righe (`area.getParagraphGraphic` non è un `IslandHolder`); le due righe hanno `callout-paragraph` e `callout-kind-4`, la prima ha `callout-first`, la seconda `callout-last`.
  - `aCalloutWithATableStaysDrawn`: callout con tabella → isola come oggi.
  - `anEmptyTitleShowsTheTypesNameAsAPlaceholder`: `> [!warning]\n> x`; il graphic della prima riga contiene l'etichetta "Warning"/"Attenzione" (lingua `en`: "Warning"); dopo aver scritto un carattere nel titolo l'etichetta non c'è più.
  - `aCalloutIsOneStepOfUndoPerLetter`: scrivere dentro il corpo e annullare riporta il testo, senza cambiare gli stili.
  - Prestazioni: i tre test esistenti restano verdi.
- [ ] **Step 2:** Eseguire `LiveEditorUiTest`. Atteso: FAIL.
- [ ] **Step 3:** Implementare i punti dell'interfaccia. Il passo più delicato è `reconcileGraphics`: la chiave del graphic di una riga di intestazione include tipo e vuotezza del titolo, così non si ricrea a ogni lettera.
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `A callout is written in its own box, not drawn over its Markdown`.

### Task 5: Cambiare il tipo, togliere il callout

**Files:** Modify `EditRules.java`, `MarkdownEditor.java`, test `EditRulesTest`, `LiveEditorUiTest`; i18n già dal Task 4.

**Interfaces:**
- Produces in `EditRules`:
  - `static Edit calloutType(String text, Callouts.Callout callout, String newType, int caret)`: sostituisce solo `tipo` dentro `[!…]` sulla prima riga; `fold` e titolo restano; il caret si sposta di `newType.length() - oldLength` se sta dopo il tipo, altrimenti resta.
  - `static Edit calloutOff(String text, Callouts.Callout callout, int caret)`: la prima riga `> [!tipo]- Titolo` diventa `> Titolo` (titolo vuoto: la riga diventa `>` con niente dopo, cioè una citazione vuota; per evitare una riga `>` isolata, se il titolo è vuoto la riga si toglie del tutto); le righe del corpo restano citazione. Caret mappato.
  - In `MarkdownEditor`: `calloutMenu(Callout)` mostra `shell.showActions(anchor, i18n.t("callout.type"), items)` con una voce per ogni tipo di `Callouts.TYPES` (più il tipo attuale se è fuori elenco), con il tipo attuale evidenziato nel dettaglio; ultima voce "Rimuovi callout" (`ActionItem.danger`). Ogni azione è un solo `rawReplace`. Il menu si apre al tocco sull'icona del titolo e (desktop) al clic destro sul riquadro.

- [ ] **Step 1: Test che falliscono.**
  - `EditRulesTest`: `calloutType("> [!tip]- Titolo\n> x", c, "warning", 20)` → `"> [!warning]- Titolo\n> x"` con il caret spostato di 4; `[!Tip]`→`[!note]` mantiene il titolo; tipo sconosciuto `custom` → `tip`. `calloutOff` su titolo pieno → `> Titolo\n> x`; su titolo vuoto → `> x`; un callout alla fine del testo senza corpo e con titolo vuoto → riga rimossa senza lasciare `>`.
  - `LiveEditorUiTest.theTypeMenuChangesOnlyTheType`: chiamare l'azione del menu `warning` su `> [!tip] Titolo\n> corpo` → il testo diventa `> [!warning] Titolo\n> corpo`, una sola annullabile, la classe di colore cambia in `callout-kind-2`.
  - `removingACalloutKeepsItsText`.
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare `calloutType`, `calloutOff` e `calloutMenu` (con un hook di test come `calloutMenusOpened()` sul modello di `linkMenusOpened()`).
- [ ] **Step 4:** Eseguire i test. Atteso: PASS.
- [ ] **Step 5:** Commit `A callout's type is changed from its icon, and a callout can be taken off`.

### Task 6: Invio e Backspace dentro un callout

**Files:** Modify `EditRules.java` (`backspaceAtPrefix`, nuovo caso CALLOUT), `ListContinuation` se serve, `MarkdownEditor.handleKey`, test.

**Interfaces:** Nessuna nuova pubblica oltre a estendere `EditRules.backspaceAtPrefix(String, List<LinePrefix>, int)`:
- Backspace con il caret a `prefix.end()` di un prefisso `CALLOUT` (cioè all'inizio del titolo) → equivale a `calloutOff` (la prima riga diventa citazione; il caret all'inizio del nuovo testo).
- Backspace all'inizio del testo di una riga di corpo (prefisso `QUOTE` dentro un callout): come oggi, toglie il `> ` e la riga esce dal callout.

Invio:
- Invio nel corpo (non vuoto) continua con `> ` (già così via `ListContinuation.onEnter`). Invio su una riga di corpo vuota (`> `) la libera (già così). Nessun cambio salvo conferma dai test.
- Invio nel titolo (intestazione) crea la prima riga di corpo `> `, con il caret dopo (già così: la riga comincia con `> `); verificare che non accada nulla di diverso quando il titolo è vuoto.

- [ ] **Step 1: Test che falliscono.**
  - `EditRulesTest`: `backspaceAtPrefix("> [!tip] Titolo", prefixes, 10)` → `"> Titolo"`, caret 2; con titolo vuoto `"> [!tip]\n> x"` al caret 9 → riga di intestazione rimossa.
  - `LiveEditorUiTest`: `enterInACalloutsTitleStartsItsBody`, `enterOnAnEmptyBodyLineLeavesTheCallout`, `backspaceAtTheStartOfACalloutsTitleTakesTheCalloutOff`, `backspaceAtTheStartOfABodyLineLeavesTheCallout` (testo e annulla).
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL solo dove manca comportamento.
- [ ] **Step 3:** Implementare.
- [ ] **Step 4:** Eseguire `EditRulesTest,LiveEditorUiTest,ThotEditorUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `Enter and Backspace treat a callout's opening as one thing`.

### Task 7: Il pulsante Callout della barra

**Files:** Modify `EditRules.java`, `MarkdownEditor.java` (`callout()`, chiavi accese, `lineButton`/`formats`), `FormatBar.java` (se serve un'icona di stato), test.

**Interfaces:**
- Chiave nuova `"callout"` in `activeStyles()` (stessa regola degli altri tasti di stato): accesa quando il caret, o una riga della selezione, sta in un callout editabile (`Callouts.at(...)`). Con "Modifica come testo" non si accende. Le righe di un callout non accendono `"quote"`.
- `callout()` con `marksHidden()`:
  - acceso → `calloutOff` per il callout del caret (stesso comportamento del Task 5, un solo passo);
  - non acceso, con una selezione o con il caret su una riga di testo non vuota: la riga (o le righe selezionate) diventano il corpo di un nuovo callout: sopra si scrive `> [!note]` e ogni riga prende `> `; il caret resta dove era (in termini di testo visibile);
  - non acceso, caret su una riga vuota: inserisce `> [!note]\n> ` e mette il caret nella riga di corpo (come prima, ma `note` al posto di `tip`);
  - mai prima o dentro il front matter (la regola `insertionPoint()` esiste già).
  - Con "Modifica come testo" resta il comportamento attuale (testo grezzo).
- `EditRules.calloutOn(String text, int from, int to, int caret)` pura: restituisce l'`Edit` per la conversione.

- [ ] **Step 1: Test che falliscono.**
  - `EditRulesTest`: `calloutOn("uno\ndue", 0, 3, 1)` → `"> [!note]\n> uno\ndue"` con caret mappato; su selezione di due righe prefissa tutte; su una riga vuota produce `"> [!note]\n> "`.
  - `LiveEditorUiTest`: `theCalloutButtonIsLitInACalloutAndTurnsItOff`, `theCalloutButtonMakesALineIntoACallout`, `theCalloutButtonOnAnEmptyLineWritesAnEmptyBody`, `aCalloutNeverGoesInTheProperties` (note con front matter e caret a 0).
- [ ] **Step 2:** Eseguire i test. Atteso: FAIL.
- [ ] **Step 3:** Implementare, includendo la chiave `callout` nel refresh degli stati della barra (stesso passaggio unico del Task 10 della tappa 1: non fare un secondo scan).
- [ ] **Step 4:** Eseguire `EditRulesTest,InlineMarksTest,LiveEditorUiTest,ThotEditorUiTest`. Atteso: PASS.
- [ ] **Step 5:** Commit `The bar's Callout button shows a callout and takes it off`.

### Task 8: Prova sul telefono

- [ ] **Step 1:** Suite `thot-core` e `thot-ui` con `DISPLAY=:0`, un solo processo. Atteso: solo i fallimenti noti di schermo.
- [ ] **Step 2:** APK (comando dei Global Constraints), `adb install -r`. Atteso: `Success`.
- [ ] **Step 3: Sul telefono**, in una nota di prova nuova (non toccare le note dell'utente): scrivere un callout dal pulsante; scrivere nel titolo e nel corpo con la tastiera; cambiare tipo dall'icona; Invio e Backspace come nel Task 6; il pulsante acceso dentro il callout, premuto, lo toglie; un callout con tabella resta disegnato. Screenshot con `adb exec-out screencap -p`.
- [ ] **Step 4:** Consegnare all'utente con l'elenco di cosa provare.

---

## Tappe successive

Restano la tappa 3 (blocchi di codice), la 4 (tabelle, pannello con celle formattate), la 5 (immagini, formule, note a piè, proprietà) e il pulsante Finanze.
