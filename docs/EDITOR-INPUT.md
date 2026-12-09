# Editor: input, IME, caret e barra di selezione

Stato: **aggiornato il 31 ottobre 2026** dopo i test sul Samsung SM-S938B.
Le sezioni 2–9 sono l'analisi e il progetto iniziali (30 ottobre). Una parte del
progetto non è stata adottata su Android: la sezione **10** descrive
l'implementazione effettiva, le cause provate con logcat e i punti aperti, e
prevale sulle sezioni precedenti dove le contraddice.

## 1. Obiettivo

L'editor deve comportarsi come un editor di testo nativo su Android e come un
editor di sorgente Markdown su desktop, senza perdere nessuna funzione esistente:

- dettatura, tastiera predittiva, composizione IME e sostituzione di una parola
  devono produrre **una sola modifica** nel documento;
- Invio deve chiudere prima la composizione, inserire il newline in modo atomico
  e mantenere la continuazione di liste, task e citazioni;
- il caret deve restare visibile circa a un terzo dall'alto quando compare la
  tastiera, con contenuto ridotto dell'altezza esatta della tastiera (barra di
  formattazione compresa);
- Backspace/Delete, frecce e selezione devono lavorare su **grapheme cluster**
  (emoji comprese), non su unità UTF-16;
- il menu contestuale nativo duplicato va sostituito da una barra Thot compatta
  ancorata alla selezione.

## 2. Implementazione attuale

### 2.1 Editor mobile

File: `thot-ui/src/main/java/app/thot/ui/editor/MobileMarkdownEditor.java`.

Su mobile `EditorScreen` costruisce un `MobileMarkdownEditor`, cioè un
`javafx.scene.control.TextArea` dentro uno `StackPane`. Non usa RichTextFX.
Le ragioni storiche sono due: il `TextArea` fa comparire la tastiera Android,
mentre RichTextFX no; e il `TextArea` è sufficiente per un editor di solo testo.

Il comportamento attuale è questo:

1. un `TextFormatter` intercetta ogni modifica e, se il testo inserito contiene
   `\n`, lo rimuove immediatamente:
   `change.setText(change.getText().replace("\n", ""))`;
2. nello stesso punto programma `Platform.runLater(...)`, che chiama
   `ListContinuation.onEnter(...)` e poi `area.setText(result.text())`;
3. ogni modifica del `TextArea` chiama `session.updateFromEditor(newText, caret)`;
4. ogni modifica esterna della sessione chiama `area.setText(newText)`, che
   riporta il caret in fondo e azzera la cronologia undo del controllo.

Non esiste alcuna gestione di:

- regione di composizione IME;
- sottolineatura della composizione;
- sostituzione di una parola in una sola operazione;
- batch edit;
- grapheme cluster;
- visibilità del caret quando cambia l'altezza della scena;
- barra di selezione Thot;
- allegati (`attachment()` è vuoto).

### 2.2 Ponte Android

Il ponte non è nel repository Java: viene iniettato in
`scripts/package-android.sh` nel `MainActivity` generato da GluonFX. Il file
generato è in `thot-mobile/target/.../MainActivity.java` ed è solo un artefatto.

Il `SurfaceView` restituisce un `BaseInputConnection` costruito **sul proprio
`Editable` Android**:

```java
return thotInputConnection = new BaseInputConnection(this, true) {
    public boolean setComposingText(CharSequence text, int newCursorPosition) {
        replaceText();                       // backspace sintetici
        boolean result = super.setComposingText(text, newCursorPosition);
        processText(text.toString());        // key event sintetico
        return result;
    }
    public boolean commitText(CharSequence text, int newCursorPosition) {
        replaceText();
        boolean result = super.commitText(text, newCursorPosition);
        processText(text.toString());
        return result;
    }
    public boolean deleteSurroundingText(int beforeLength, int afterLength) {
        boolean result = super.deleteSurroundingText(beforeLength, afterLength);
        resetText(beforeLength - afterLength);
        return result;
    }
};
```

`processText` manda un `KeyEvent` sintetico a JavaFX; Invio diventa una coppia
`KEYCODE_ENTER` down/up. `replaceText()` legge la composing span o la selezione
**dell'Editable Android** e cancella il testo con N backspace sintetici.
`deleteSurroundingText` usa `beforeLength - afterLength` come numero di
backspace, che è sbagliato quando si cancella sia prima sia dopo il caret.

Le query del `InputConnection` (`getTextBeforeCursor`, `getTextAfterCursor`,
`getSelectedText`, `getCursorCapsMode`, `getExtractedText`) non sono
override: leggono l'`Editable` Android, non il documento JavaFX.

### 2.3 Finestra, IME e caret

- `AndroidManifest.xml` non dichiara `windowSoftInputMode`.
- `MainActivity.onCreate` imposta
  `SOFT_INPUT_STATE_UNSPECIFIED | SOFT_INPUT_ADJUST_NOTHING`.
- il listener delle inset applica solo `WindowInsets.Type.systemBars()`;
  non legge `WindowInsets.Type.ime()`.
- non c'è nessun codice che scorra l'editor per tenere il caret visibile
  quando la tastiera si apre, ruota lo schermo o cambia l'altezza della
  finestra.
- la barra di formattazione è nel `bottom` del `BorderPane` di `EditorScreen`;
  con `ADJUST_NOTHING` la tastiera la copre invece di ridurre il contenuto.

### 2.4 Editor desktop

File: `thot-ui/src/main/java/app/thot/ui/editor/MarkdownEditor.java`.

Su desktop l'editor è un `StyleClassedTextArea` RichTextFX dentro un
`VirtualizedScrollPane`. Il testo è la fonte di verità, ma:

- Invio è gestito in `KEY_PRESSED` con `ListContinuation.onEnter(...)` e poi
  `area.replaceText(edit.text())`: viene sostituito **tutto il documento**;
- la sincronizzazione esterna (`applyExternal`) usa `area.replaceText(newText)`
  e poi ripristina caret e scroll, ma la modifica resta una sostituzione
  globale;
- `applyStyles()` ricalcola l'intero documento dopo un debounce di 80 ms e
  applica `setStyleSpans(0, spans)` su tutta la lunghezza;
- il menu contestuale è un `ContextMenu` JavaFX con undo/redo, cut/copy/paste,
  allegato e ridimensiona immagine;
- il task overlay ricalcola tutti i task del documento a ogni scroll/layout.

### 2.5 Sessione e conteggi

File: `thot-ui/src/main/java/app/thot/ui/editor/NoteSession.java`.

`updateFromEditor` aggiorna il testo, chiama `updateCounts(newText)` e avvia il
debounce di salvataggio (450 ms). `updateCounts` esegue `NoteScanner.countWords`
sull'intero documento a ogni battuta. Il salvataggio è già su un executor IO e
ha una generazione per invalidare scritture vecchie: questa parte va mantenuta.

## 3. Cause radice

### R1 — Due buffer indipendenti

L'`Editable` Android e il documento JavaFX non sono lo stesso documento. Il
ponte spinge testo in una direzione con key event sintetici e non riporta mai
a JavaFX caret, selezione, composing span o testo corrente. Appena l'IME usa
la tastiera predittiva, la composizione parte da coordinate che JavaFX non
conosce.

### R2 — Backspace sintetici al posto di una sostituzione

`replaceText()` cancella la vecchia composizione con N `KEYCODE_DEL`. Non è
una singola operazione: sono N eventi asincroni, ognuno con la propria undo
action, e se il documento JavaFX nel frattempo è cambiato (continuazione lista,
auto-pairing, caret spostato) cancellano i caratteri sbagliati.

### R3 — Invio rimandato e documento sostituito

Il `TextFormatter` toglie `\n`, poi `runLater` ricostruisce tutto il testo con
`setText`. Tra il key event e il `runLater` l'IME può aver già iniziato la
parola successiva. Il `setText` sposta il caret in fondo, azzera l'undo e
sovrascrive la composizione: è la combinazione che produce la lettera
"avanzata" o il testo duplicato.

### R4 — Query IME sulla buffer sbagliata

`getTextBeforeCursor`, `getTextAfterCursor`, `getSelectedText` e
`getCursorCapsMode` leggono l'`Editable` Android. La tastiera predittiva decide
quale parola sostituire in base a quello stato, non al documento JavaFX.

### R5 — `deleteSurroundingText` con conteggio errato

`resetText(beforeLength - afterLength)` manda un numero di backspace pari alla
differenza. Se l'IME cancella 2 caratteri prima e 1 dopo, il ponte ne cancella
solo 1: il testo resta sporco.

### R6 — Nessuna inset IME

`ADJUST_NOTHING` e il listener limitato alle system bar significano che la
tastiera copre la parte bassa della scena, barra di formattazione compresa.
Non c'è scroll del caret.

### R7 — Lavoro O(documento) a ogni battuta

Conteggi, highlighting e task overlay ricalcolano tutto il documento. Su note
lunghe il costo cresce con la lunghezza, non con la modifica.

### R8 — Menu contestuale duplicato

`area.setContextMenu(buildContextMenu())` installa il menu JavaFX; il
`SurfaceView` Android notifica comunque il long-press con `nativeNotifyMenu`.
Il risultato è il menu nativo (o quello JavaFX) sopra la selezione, senza una
barra Thot coerente.

### R9 — Nessuna nozione di grapheme cluster

Caret, selezione, Backspace/Delete e frecce usano indici UTF-16. Un'emoji
composta (surrogati, ZWJ, skin tone, bandiera, VS16, keycap) viene spezzata.
Questo difetto è già presente nell'editor attuale e va risolto nello stesso
strato di editing, non solo nel picker.

## 4. Architettura target

### 4.1 Un solo editor, un solo documento

Il percorso predefinito su mobile diventa lo stesso `MarkdownEditor` RichTextFX
del desktop. RichTextFX offre:

- documento modificabile con style span (necessari per la sottolineatura della
  composizione e per l'highlighting Markdown);
- `BreakIterator` per navigazione e selezione per grapheme cluster;
- `createMultiChange()` per applicare più operazioni come un'unica modifica
  undo;
- `getCharacterBoundsOnScreen`, `getCaretBoundsOnScreen` e
  `requestFollowCaret` per la barra di selezione e per il caret.

La tastiera Android viene mostrata esplicitamente quando l'area RichTextFX
ottiene il focus (`InputMethodManager.showSoftInput`). Il vecchio
`MobileMarkdownEditor` con `TextArea` resta solo come fallback di compatibilità
(`editor.input.legacy=true`), non come percorso predefinito.

### 4.2 `ThotInputBridge`

Nuova classe `app.thot.ui.platform.ThotInputBridge`, richiamabile dal lato
Android via JNI. Non possiede testo: è un adattatore sincrono sul documento
JavaFX.

Interfaccia concettuale:

```java
interface Host {
    String text();
    int selectionStart();
    int selectionEnd();
    int composingStart();
    int composingEnd();

    void setComposingText(String text, int newCursorPosition);
    void commitText(String text, int newCursorPosition);
    void finishComposing();
    void deleteSurroundingText(int before, int after, boolean codePoints);
    void setSelection(int start, int end);
    void replaceText(int start, int end, String text);
    void beginBatchEdit();
    void endBatchEdit();
    void onFocusChanged(boolean focused);
    void restartInput();
}
```

Regole:

- ogni scrittura passa dal thread JavaFX; le chiamate dal thread Android
  vengono accodate e attese con un timeout breve, così la query successiva vede
  lo stato aggiornato;
- le letture restituiscono lo stato JavaFX, non una copia Android;
- le stringhe viaggiano in UTF-16 tra Dalvik e GraalVM, non in modified UTF-8,
  per non perdere le emoji;
- la regione di composizione è in coordinate del documento JavaFX e viene
  evidenziata con la classe CSS `md-composing`;
- `setComposingText` sostituisce **l'intera** regione di composizione in una
  sola `replaceText`, non con backspace;
- `commitText` sostituisce la regione di composizione o la selezione in una
  sola operazione e chiude la composizione;
- `finishComposing` toglie solo lo stile, senza modificare il testo;
- `deleteSurroundingText` cancella grapheme cluster interi, prima e dopo il
  caret, in una sola operazione;
- `setSelection` aggiorna la selezione JavaFX;
- `beginBatchEdit`/`endBatchEdit` delimitano un gruppo di modifiche che deve
  contare come una sola voce di undo.

### 4.3 Protocollo `InputConnection`

Il `MainActivity` patchato da `scripts/package-android.sh` smette di restituire
un `BaseInputConnection` con `Editable` proprio. Restituisce una connessione
sottile:

```java
final class ThotEditorInputConnection extends BaseInputConnection {
    // niente Editable: ogni metodo delega a nativeThot...
    @Override public CharSequence getTextBeforeCursor(int n, int flags) { ... }
    @Override public CharSequence getTextAfterCursor(int n, int flags) { ... }
    @Override public CharSequence getSelectedText(int flags) { ... }
    @Override public boolean setComposingText(CharSequence text, int pos) { ... }
    @Override public boolean commitText(CharSequence text, int pos) { ... }
    @Override public boolean deleteSurroundingText(int before, int after) { ... }
    @Override public boolean deleteSurroundingTextInCodePoints(int before, int after) { ... }
    @Override public boolean setSelection(int start, int end) { ... }
    @Override public boolean finishComposingText() { ... }
    @Override public boolean beginBatchEdit() { ... }
    @Override public boolean endBatchEdit() { ... }
}
```

La connessione viene usata solo quando `thotEditorInputActive` è true, cioè
quando il focus è nell'editor. Per i campi di testo del chrome (ricerca, titolo,
importi) resta il percorso legacy a key event, che non viene toccato in questo
blocco.

Il codice nativo in `thot-mobile/src/android/jni/folder-picker.c` (o un nuovo
`thot-input.c` compilato nella stessa `libthotpicker.so`) fa da tramite:

1. riceve la chiamata dal `MainActivity` con `JNIEnv` Dalvik;
2. si attacca alla GraalVM con `getGraalVM()` / `AttachCurrentThreadAsDaemon`;
3. chiama il metodo statico di `ThotInputBridge`;
4. ricopia il risultato nel heap Dalvik con `NewString` UTF-16;
5. si distacca.

Nessun `jstring` attraversa i due heap.

### 4.4 Composizione e sottolineatura

`MarkdownEditor` espone al bridge:

- `setComposingRange(int start, int end)`;
- `clearComposingRange()`;
- `isComposing()`.

`applyStyles()` applica gli span Markdown e poi sovrappone `md-composing` alla
regione di composizione. Il CSS usa una sottolineatura discreta e il colore del
testo, senza cambiare l'altezza di riga:

```css
.md-composing {
    -fx-underline: true;
}
```

La composizione non viene mai inserita due volte: il testo composto è già nel
documento, la regione viene solo sostituita alla successiva `setComposingText`.

### 4.5 Invio atomico

Nuova helper pura in `thot-core`:

```java
ListContinuation.Edit enterEdit(String text, int selectionStart, int selectionEnd);
```

Restituisce la modifica minima (intervallo + replacement + caret), non l'intero
documento. `ListContinuation.onEnter` resta come wrapper per compatibilità e
per i test esistenti.

Sequenza Invio:

1. se c'è una composizione attiva, `commitText` della composizione corrente;
2. calcolo di `enterEdit` sul testo aggiornato;
3. una sola `replaceText(changeStart, changeEnd, replacement)` o un solo
   `createMultiChange()`;
4. un solo `moveTo(caret)`;
5. nessun `setText`, nessun `runLater` che ricostruisce il documento.

La continuazione di liste/task/citazioni resta quella di `ListContinuation`,
ma viene applicata nella stessa transazione. La selezione viene gestita come
oggi: se c'è una selezione, viene sostituita dal newline e dalla continuazione.

### 4.6 Batch edit e undo

- `setComposingText` e `commitText` sono già una singola `replaceText`, quindi
  una sola voce di undo per parola.
- `beginBatchEdit`/`endBatchEdit` delimitano il gruppo; le modifiche intermedie
  della composizione vengono mostrate subito, ma l'undo manager viene fatto
  convergere su un'unica voce (multi-change) alla fine del batch.
- `restartInput` non deve lasciare una composizione pendente: prima si chiama
  `finishComposingText`, poi si resetta l'IME.

### 4.7 Focus e `restartInput`

- al focus dell'editor: `ThotInputBridge.install(host)`,
  `thotEditorInputActive=true`, `imm.restartInput(mView)`,
  `imm.showSoftInput(mView, SHOW_IMPLICIT)`;
- alla perdita del focus: `finishComposingText`, `clearComposingRange`,
  `thotEditorInputActive=false`, `imm.restartInput(mView)`;
- il vecchio `ThotTextField` continua a fare il reset tra campi del chrome, ma
  non deve più essere l'unico meccanismo di pulizia.

### 4.8 Fallback di compatibilità

Impostazione nascosta in `Impostazioni → Editor → Avanzate`:

- `editor.input.legacy` (default `false`);
- etichetta: "Compatibilità tastiera (usa l'editor di testo semplice)";
- avvertenza: "Da usare solo se la tastiera del dispositivo non funziona con
  l'editor avanzato. Disattiva la sottolineatura della composizione e alcune
  funzioni di formattazione.";
- il fallback è il vecchio `MobileMarkdownEditor` con `TextArea`.

Non viene usato per nascondere il bug: il percorso predefinito è il bridge.

## 5. Performance

### 5.1 Highlighting incrementale

`MarkdownHighlighter.compute` resta la funzione pura di riferimento, ma
l'editor non la esegue più su tutto il documento a ogni pausa:

- il calcolo avviene fuori dal thread FX, su una copia immutabile del testo;
- si calcolano solo i paragrafi cambiati (più il contesto necessario per i
  fence di codice, che possono attraversare più righe);
- si confrontano i nuovi span con i vecchi e si applicano solo i paragrafi
  diversi;
- una nuova modifica invalida il calcolo in corso (revisione del testo).

### 5.2 Conteggi

- `charCount` diventa O(1) sul numero di code point/grapheme;
- `wordCount` viene calcolato in background con debounce e coalescing, non a
  ogni battuta;
- i valori pubblicati sulla sessione restano aggiornati sul thread FX.

### 5.3 Task overlay

- si creano e posizionano solo i checkbox dei paragrafi visibili;
- la scansione dei task è incrementale per riga e viene invalidata solo dalle
  righe modificate;
- scroll e layout non ricalcolano tutti i task del documento.

### 5.4 Sincronizzazione esterna

`applyExternal` continua a essere una sostituzione globale solo per i casi
eccezionali (conflitto, reload, snapshot). Per le modifiche normali il documento
non viene mai ricostruito. Caret, selezione e scroll vengono ripristinati e
l'undo esterno non inquina la cronologia utente.

## 6. Caret e tastiera

### 6.1 Finestra

- `AndroidManifest.xml`: `android:windowSoftInputMode="adjustResize"`;
- `MainActivity`: rimuovere `SOFT_INPUT_ADJUST_NOTHING`;
- gestire `WindowInsets.Type.ime()` oltre a `systemBars()`;
- il padding inferiore del `mViewGroup` deve essere
  `max(systemBars.bottom, ime.bottom)`, così la scena JavaFX si riduce
  esattamente dell'altezza della tastiera e la barra di formattazione resta
  sopra la tastiera;
- su Android 15+ edge-to-edge usare le inset, non presumere che
  `adjustResize` ridimensioni da solo la window.

### 6.2 Scroll del caret

- su ogni cambio di caret, selezione, layout, focus o altezza della scena,
  calcolare il bounds del caret in coordinate editor;
- la posizione desiderata è circa `editorHeight / 3` dall'alto;
- se il caret è fuori dalla finestra visibile, animare `estimatedScrollY` con
  una breve transizione (circa 120 ms) invece di un salto;
- aggiungere un margine inferiore dinamico (almeno il 35–45% dell'altezza
  visibile) per poter portare anche l'ultima riga a un terzo dall'alto;
- non usare `requestFollowCaret` da solo: segue il caret al bordo, non a un
  terzo.

### 6.3 Casi da verificare

- rotazione portrait/landscape;
- split-screen e finestre ridimensionabili;
- tastiera che cambia altezza (emoji, suggerimenti, dettatura);
- testo al 200%;
- tema chiaro e scuro;
- barra di formattazione visibile e non coperta;
- caret non coperto dalla barra di selezione.

## 7. Barra di selezione Thot (3a)

Sostituisce `area.setContextMenu(buildContextMenu())` e il menu nativo.

- contenuto: Taglia, Copia, Incolla, Seleziona tutto, Altro;
- altezza 40–44 px, pulsanti con target di 44 px;
- ancorata alla selezione (sopra se c'è spazio, sotto altrimenti);
- clamp ai bordi della scena e alle safe area;
- se la tastiera è aperta, resta sopra la tastiera;
- si nasconde su scroll, cambio focus, cambio modalità, selezione vuota;
- "Altro" apre il foglio azioni esistente (undo/redo, allegato, ridimensiona
  immagine, ecc.);
- due maniglie di selezione con area di presa 44 px, disegnate sopra il testo;
- `ContextMenuEvent.CONTEXT_MENU_REQUESTED` viene consumato: nessun menu
  duplicato.

Su desktop il tasto destro mostra la stessa barra; su tablet può avere le
etichette, su telefono solo icone con `accessibleText`.

## 8. Verifica

### 8.1 Test JVM/TestFX

- `GraphemeEditingTest`: surrogate pair, ZWJ, skin tone, bandiera, VS16,
  keycap; Backspace/Delete e frecce non spezzano il cluster.
- `ListContinuationEnterTest`: newline atomico, caret una volta, liste, task,
  citazioni, selezione.
- `ThotInputBridgeTest`: host finto; composing, commit, delete before/after,
  selezione, batch, UTF-16 con emoji.
- `MarkdownEditorEnterTest`: nessun `setText` globale, una sola modifica undo.
- `EditorPerformanceTest`: nota lunga, highlighting incrementale, conteggi
  debounced.
- `SelectionBarLayoutTest`: 320/1200 px, bordo destro, tastiera simulata,
  target 44 px.
- `NotesLayoutUiTest`: già presente, 320 px, titolo lungo, pulsante Altro.

### 8.2 Emulatore

Quando disponibile:

- API 35 Google APIs x86_64, Gboard con suggerimenti attivi;
- API 35 con suggerimenti disattivati;
- rotazione, split-screen, 200% text;
- `adb logcat` per `thotInput*`, `onCreateInputConnection`, `restartInput`;
- screenshot prima/dopo della tastiera e del caret.

### 8.3 Checklist manuale Samsung

1. Aprire una nota lunga in Scrittura.
2. Attivare la tastiera Samsung con testo predittivo e suggerimenti.
3. Digitare una parola, lasciare la composizione attiva e premere Invio:
   la parola deve essere committata una volta, il newline deve comparire una
   volta e la lista deve continuare.
4. Cancellare una parola con Backspace: una pressione deve cancellare l'intera
   parola composta, non una lettera alla volta.
5. Selezionare una parola con long-press: deve comparire solo la barra Thot,
   non il menu nativo duplicato.
6. Taglia/Copia/Incolla/Seleziona tutto dalla barra.
7. Portare il caret in fondo alla nota: deve restare visibile a circa un terzo
   dall'alto, con la barra di formattazione sopra la tastiera.
8. Ruotare il telefono e ripetere.
9. Aprire l'emoji picker dalla barra sopra la tastiera e inserire un'emoji
   composta; Backspace deve cancellarla interamente.
10. Ripetere con Gboard e con i suggerimenti disattivati.

## 9. Rischi e questioni aperte

- RichTextFX su Android non è mai stato usato in produzione da Thot: la
  tastiera va mostrata esplicitamente e il bridge deve essere verificato su
  dispositivo reale. Il fallback `editor.input.legacy` copre l'emergenza.
- Il ponte JNI tra Dalvik e GraalVM va collaudato con stringhe UTF-16 e con
  chiamate concorrenti; un timeout troppo aggressivo può perdere una modifica.
- Il raggruppamento undo del batch IME dipende dall'API di RichTextFX; se non
  basta, si applica la modifica netta con `createMultiChange()` alla fine del
  batch.
- Le maniglie di selezione sono un controllo JavaFX aggiuntivo: vanno testate
  con touch, scroll e tastiera aperta.
- La misura dell'altezza della tastiera su Android 15 edge-to-edge va verificata
  su più dispositivi; il padding del `mViewGroup` è la fonte unica.

## 10. Implementazione effettiva e cause verificate (31 ottobre 2026)

### 10.1 Editor mobile

L'editor RichTextFX su Android (§4.1) è stato provato e scartato: con il bridge
attuale la tastiera non compariva in modo affidabile e non si riusciva a
scrivere. Su telefono resta `MobileMarkdownEditor` (`TextArea` JavaFX), senza
opzione di compatibilità nelle Impostazioni. `ThotInputBridge` e le funzioni
host in `MarkdownEditor` restano nel codice ma su Android non sono attivi.

La tastiera su Android è gestita da Gluon (`TextAreaSkinAndroid`), con due sole
regole: la **chiude** quando il `TextArea` perde il focus e la **apre** a un
click se il `TextArea` ha il focus. Ogni difetto di tastiera visto finora
dipendeva da una di queste due regole.

### 10.2 Invio che spezzava la parola un carattere dopo il caret

- Sintomo: "PER", caret prima della P, Invio → "P" / "ER".
- Causa: un `TextFormatter` toglieva il `\n` e rimandava la continuazione con
  `Platform.runLater`; quando girava, il caret era già avanzato di uno.
- Correzione: filtro `KEY_PRESSED` su `ENTER` che legge la selezione reale e
  applica `ListContinuation.onEnter` come una sola `replaceText`.
- Verificato sul Samsung.

### 10.3 Barra formato che chiudeva la tastiera

- Prova (logcat con stack trace): al tocco
  `focusOwner TextArea#editor-area -> Button#format-task`, chiamato da
  `ButtonBehavior.mousePressed → requestFocus()`, seguito subito da
  `GraalGluon: now I have to hide keyboard`.
- Causa: `thot-theme.css` aveva `.button { -fx-focus-traversable: true; }`. In
  JavaFX un valore del foglio di stile prevale su `setFocusTraversable(false)`,
  quindi ogni pulsante della barra prendeva il focus. Lo stesso valore
  annullava `setFocusTraversable(false)` anche in `EmojiPicker`, `OverlayHost`,
  `MarkdownEditor` e `FinanceScreen`.
- Correzione: rimossa la regola (i pulsanti JavaFX sono già focusabili per
  default). Inoltre `FormatBar` ignora `requestFocus()` (lo `ScrollPane` lo
  chiama a ogni pressione), su telefono non ha scrollbar né tooltip (un
  tooltip è una finestra popup) e consuma scroll/touch/drag perché non arrivino
  alla nota.
- Test: `ThotEditorUiTest.formatBarButtonsNeverTakeFocusFromTheEditor` fallisce
  con il vecchio CSS e passa con la correzione.

### 10.4 Flicker all'apertura della tastiera

- Prova (logcat): all'apertura `surfaceChanged h=1181` (da 2202), poi il
  ridisegno di Gluon arriva circa 100 ms dopo (`surfaceredraw needed (and
  wait)`).
- Causa: il listener degli inset di `MainActivity` metteva l'altezza IME nel
  padding del `mViewGroup`, quindi Android riallocava la `SurfaceView` a ogni
  apertura e chiusura della tastiera.
- Correzione: il padding usa solo le barre di sistema. `MainActivity` scrive
  l'altezza della tastiera in unità JavaFX in `files/thot_ime_inset.txt` e
  `AndroidImeInsets` la applica come padding inferiore della radice
  (`AppShell`): basta un relayout, la superficie non cambia.

### 10.5 Menu copia/incolla

- Il menu JavaFX predefinito del `TextArea` (sette righe verticali) è
  disattivato su telefono: `CONTEXT_MENU_REQUESTED` viene consumato.
- `ThotSelectionMenu` (Android) mostra la barra flottante di sistema
  (`ActionMode.TYPE_FLOATING`) con le etichette del telefono e usa il clipboard
  di sistema. Il protocollo è a file, come per la biometria:
  `thot_selection_menu_request` (generazione, rettangolo in coordinate di
  scena, testo selezionato), `thot_selection_menu_cancel`,
  `thot_selection_menu_result.txt` (generazione, azione, testo da incollare).
  Lato Android un `FileObserver` reagisce subito; lato JavaFX
  `AndroidSelectionMenu` legge il risultato ogni 60 ms solo mentre il menu è
  aperto.
- Long-press senza selezione: prima si seleziona la parola sotto il dito, poi
  compare il menu (altrimenti mancavano Taglia e Copia).

### 10.6 Testo nero in Lettura

Ricostruendo il lettore mentre la tastiera si chiude, il CSS a volte non veniva
applicato ai nuovi `Text`, che restavano col nero predefinito.
`MarkdownReader.ensureTextFill` forza un passaggio CSS e, per i soli `Text`
ancora neri, imposta il colore primario del tema; il foglio di stile continua a
prevalere quando viene applicato.

### 10.7 Emoji ("no glyph")

- Causa: JavaFX su Android non ha fallback dei font (`FallbackResource`
  aggiunge font collegati solo su Linux desktop, Mac e Windows). Un carattere
  assente da Inter o JetBrains Mono viene disegnato come "no glyph", anche con
  Noto Emoji caricato.
- Correzione: `scripts/build-emoji-fonts.py` crea Thot Text (Inter Regular e
  Bold + Noto Emoji) e Thot Mono (JetBrains Mono + Noto Emoji). Dalla fonte
  emoji si prendono solo i codepoint assenti dal font base, quindi lettere,
  cifre e altezza di riga sono quelle originali. Le emoji sono monocromatiche.
- Uso: l'editor mobile imposta la famiglia in `MobileMarkdownEditor.applyFont`;
  Lettura, lista note e ricerca la ricevono da `thot-mobile.css`, caricato da
  `ThemeManager` solo su Android. Medium e SemiBold non servono:
  `PrismFontLoader` distingue solo grassetto (700+) e normale.
- Limiti: bandiere e sequenze ZWJ appaiono come pezzi separati; il titolo della
  nota aperta usa il font pixel e non ha emoji.

### 10.8 Cursore con la barra spaziatrice Samsung

- Prova (logcat): trascinando sulla barra spaziatrice, 150 `KEYCODE_DPAD_LEFT`
  e nessun `KEYCODE_DPAD_RIGHT`.
- Causa: l'`Editable` di `BaseInputConnection` contiene solo il testo digitato
  dall'apertura della tastiera, con il caret sempre in fondo. La tastiera non
  vede testo dopo il cursore e non manda frecce a destra.
- Correzione: quando l'`Editable` non ha nulla dopo il caret,
  `getTextAfterCursor` e `getSurroundingText` riportano spazi. Il testo della
  nota non cambia; le frecce arrivano al `TextArea`.

### 10.9 Tema Sistema e cambio giorno/notte

- Chiusura dell'app: `configChanges` non includeva `uiMode`; Android ricreava
  l'activity e `MainActivity.onDestroy` uccide il processo. Aggiunto `uiMode`.
- Tema sempre scuro: `ThemeManager.systemIsDark` interrogava `gsettings`,
  `defaults` o `reg`, assenti su Android. `MainActivity` scrive `light`/`dark`
  in `files/thot_night_mode.txt` all'avvio, alla ripresa e in
  `onConfigurationChanged`; su Android `ThemeManager` legge quel file ogni
  secondo.

### 10.10 Schermata nera all'apertura

- Prova (logcat): dopo un avvio via `adb shell am start -n` e un'apertura
  dall'icona, una seconda `onCreate` nello stesso processo, un secondo
  `Start GraalApp`, ANR (`Input dispatching timed out`) e un SIGSEGV nel thread
  `ThotFolderPicker` della prima istanza.
- Causa: l'intent del launcher non coincide con quello che ha creato il task,
  quindi Android crea un'altra istanza di `MainActivity`; Gluon riavvia
  JavaFX nello stesso processo e si blocca.
- Correzione: `android:launchMode="singleTask"` nel manifest. Stesso test dopo
  la correzione: una sola `onCreate`, un solo avvio JavaFX, stesso processo.

### 10.11 Lag alla riapertura dal task manager

- Prova (logcat): con una nota in Scrittura in background, migliaia di
  `EGL_BAD_SURFACE`, uno snapshot GPU Adreno e `Process thot.notes has died …
  signal 9` dopo circa 3 s. La riapertura era quindi un avvio da zero. Con la
  lista note o con la nota in Lettura: 0 errori.
- Causa: il caret lampeggiante del `TextArea` chiede ridisegni anche quando la
  `SurfaceView` è distrutta.
- Correzione: `MainActivity` scrive `hidden`/`visible` in
  `files/thot_app_visible.txt` in `onPause`/`onResume`; `AndroidVisibility`
  toglie il focus al controllo di testo mentre l'app è nascosta e lo
  restituisce al ritorno, senza riaprire la tastiera.

### 10.12 "Copiato" uscendo dall'app

- Prova (logcat): `Copy toast is shown by 10647` durante
  `Call Attach method from native Lifecycle: pause`.
- Causa: `com.gluonhq.helloandroid.Util` (Gluon Attach `util`) copia gli
  appunti JavaFX negli appunti Android a ogni `pause` e li rilegge a ogni
  `resume`.
- Correzione: `MainActivity` mette a `null` il campo `Util.clipboard` durante
  la pausa (Gluon salta la copia) e lo ripristina prima di `resume` (la lettura
  dagli altri programmi resta). Le azioni di copia di Thot chiamano
  `AndroidClipboard.copy`, gestita da `ThotSelectionMenu`.

### 10.13 Emoji composte (3 novembre 2026)

- Causa: JavaFX su Android non ha uno shaper (`HBGlyphLayout` è vuoto). Una
  sequenza con ZWJ non viene disegnata affatto e un tono della pelle appare
  come glifo separato.
- Correzione, solo nella visualizzazione: `scripts/build-emoji-fonts.py`
  aggiunge ai font Thot un glifo per ogni sequenza Noto, in un codepoint
  Private Use (tabella `emoji-sequences.txt`); i font restano senza GSUB.
  `EmojiGlyphs.encode` sostituisce la sequenza con quel codepoint seguito da
  U+FE0F di larghezza zero, quindi la lunghezza in UTF-16 non cambia e caret,
  selezione e tocchi restano allineati al testo vero, che non viene mai
  modificato. ZWJ/ZWNJ isolati sono disegnati come U+FE0F.
- `EmojiDisplay` applica la sostituzione ai nodi `Text` (editor, Lettura) e a
  etichette e pulsanti (testo sostituito, testo vero come testo accessibile).
  `ThotTextField` ricollega il nodo di testo della skin Android, così la
  rinomina di una nota mostra le emoji.
- Backspace e Canc nel `TextArea` mobile cancellano un grapheme cluster
  intero (`Grapheme`); un tocco tra le parti di una sequenza sposta il caret
  al confine. Verificato sul Samsung.

### 10.14 Tastiera che si apriva scorrendo la nota

- Causa: `TextAreaSkinAndroid` apre la tastiera a ogni `MOUSE_CLICKED`, e lo
  scorrimento con il dito termina anch'esso con un click.
- Correzione: `MobileMarkdownEditor.installScrollWithoutKeyboard` consuma il
  click se il dito si è spostato più di 12 px o se l'area è scorsa dalla
  pressione. Il tocco fermo apre la tastiera, la pressione lunga mostra
  ancora il menu. Verificato sul Samsung (adb: `mInputShown=false` dopo lo
  scorrimento, `true` dopo un tocco fermo) e dall'utente.

### 10.15 Schermata nera di 30 secondi all'avvio

- Prova (tempi nel logcat): 13 s dentro `new AppSettings(...)` e 17 s
  nell'apertura del vault, con il thread JavaFX al 100%. `settings.properties`
  pesava 1,3 GB; nella cartella dell'app c'erano anche 1.667 file
  `+JXF*.tmp` (circa 0,9 GB).
- Causa 1: `AppSettings` scriveva il file in UTF-8 (`store(Writer)`) e lo
  rileggeva come ISO-8859-1 (`load(InputStream)`). Ogni salvataggio
  raddoppiava i byte di ogni carattere non ASCII: la voce `editor.mode.` di
  una nota con un'emoji nel titolo era cresciuta fino a 1,3 GB.
- Causa 2: JavaFX copia ogni font caricato in un file temporaneo e lo cancella
  all'uscita della JVM; Android uccide il processo, quindi le copie restano.
- Correzione: lettura in UTF-8; al caricamento si scartano le righe oltre 64 KB,
  si ripara il testo storpiato e si cancellano le copie `.tmp.` lasciate a metà.
  Su mobile `ThemeManager` cancella le copie dei font degli avvii precedenti
  prima di caricare i propri. Dopo la correzione: interfaccia visibile in circa
  0,6 s, cartella dell'app da 2,1 GB a 7,9 MB, impostazioni dell'utente intatte.

### 10.16 Punti aperti

- Gboard, suggerimenti disattivati, rotazione, split-screen, testo al 200%:
  non verificati su dispositivo. `configChanges` non include `screenSize`:
  una rotazione potrebbe ricreare l'activity.
- Il picker emoji e le abbreviazioni sono attivi solo nell'editor desktop.
- La comunicazione per file con `MainActivity` aggiunge qualche decina di
  millisecondi di latenza. Si è scelta perché le chiamate JNI di
  `AndroidKeyboard` (`thotShowIME`, `thotHideIME`) non compaiono mai nel
  logcat, mentre il protocollo a file era già collaudato dalla biometria.
