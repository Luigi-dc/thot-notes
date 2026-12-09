# Aspetto "granito e sabbia" — design

Data: 2026-11-27 · Branch di partenza: `editor-unico`

## Intento

Thot ha un nuovo logo: la stele di Thot incisa su granito rosso, con il busto color sabbia
(`assets/thot-logo.svg`). L'interfaccia di oggi è nero puro, con il font pixel Silkscreen nei
titoli e bordi squadrati, e non ha più niente in comune con il logo. L'utente vuole che l'app
abbia **esattamente l'aspetto dei mockup approvati**, in un tema scuro "granito" e in un tema
chiaro gemello "sabbia". Il cambiamento riguarda **solo l'aspetto**: nessuna funzione viene
aggiunta, tolta o cambiata.

Mockup di riferimento (approvati dall'utente, fuori dal repository):

- `~/Immagini/thot-mockup/1-telefono.png`: Note, Editor, Finanze, Blocco (scuro)
- `~/Immagini/thot-mockup/2-desktop-tablet.png`: layout largo a tre colonne (scuro)
- `~/Immagini/thot-mockup/3-tema-chiaro.png`: Note scuro accanto a Note, Editor e Finanze chiari

## Obiettivi

- Palette, tipografia, superfici e icone come nei mockup, in entrambi i temi, su telefono,
  tablet e desktop.
- Le note dell'elenco si distinguono **per cartella** con un colore; le transazioni e le
  categorie delle finanze si distinguono **per categoria** con un colore.
- Interfaccia calma: un solo colore pieno per l'azione principale, nessuna texture, nessun
  gradiente decorativo, nessuna scheda per riga.

## Non obiettivi

- Nessuna funzione nuova (il desktop a tre colonne e il pulsante fluttuante cambiano solo dove stanno le cose, non cosa fanno). In particolare non vanno aggiunte le cose che nei mockup appaiono
  ma l'app non ha: note fissate con puntina, scheda "Recenti", selettore Scrittura/Lettura
  (l'editor ha una sola modalità, `EditorScreen` 42-45), filtri per cartella.
- Nessuna impostazione nuova (niente scelta del colore delle cartelle, niente "stile vecchio").
- Nessun cambio al modello dati: `Category` non riceve un campo colore.
- Non unificare `thot-theme.css` e `thot-style.css` (è l'approccio B, scartato per ora).

## Anti-obiettivi (sarebbe un fallimento anche se "funziona")

- Un test esistente cambia o viene disattivato per far passare il restyle.
- Un'azione dell'app smette di essere raggiungibile o cambia posto in modo che non si trovi.
- Testo sotto il contrasto AA (4,5:1 per il testo normale, 3:1 per il testo grande e i segni
  grafici come i puntini).
- Il colore diventa decorazione: deve voler dire solo "cartella" (note) o "categoria" (finanze),
  oltre al pulsante principale.

## Vincoli

- I test UI cercano nodi per classe CSS (`.icon-button`, `.lock-screen`, `.finance-row`,
  `.bottom-nav`, `.nav-finance`, `.notes-list .note-cell-wrapper`, `.page-title`, `.sync-code`,
  `finance-widget-protected`): queste classi restano. Si possono **aggiungere** classi, non togliere.
- `FieldTextColorUiTest` (testo luminoso nel tema scuro), `NotesLayoutUiTest` (pulsante "..." ≥ 44 px,
  riga entro la larghezza, niente scroll orizzontale) e `ThotBrandingTest` devono restare verdi.
- `FinanceChart` disegna su Canvas e non legge il CSS: i suoi colori stanno nel codice
  (`CATEGORY_DARK`/`CATEGORY_LIGHT`) e vanno tenuti allineati ai token `-fx-cat-N`.
- Su Android i font arrivano da varianti con emoji incorporate (`thot-core/.../core/fonts/`,
  `thot-mobile.css`): un font nuovo deve funzionare anche lì.
- Licenze: solo font con licenza libera (Inter e Noto Serif sono SIL OFL).

## Approcci considerati

- **A. Rifare lo strato di stile (scelto dall'utente).** Riscrivere `thot-style.css`, che già
  oggi ridefinisce tutti i token e i componenti, lasciando `thot-theme.css` come base; toccare
  nel Java solo ciò che serve all'aspetto. Una schermata alla volta, verificata con gli
  screenshot dei test. Rischio basso; il doppione dei token resta.
- **B. Un unico foglio nuovo.** Unire i due CSS (~2.900 righe) in uno riscritto da zero. Più
  pulito, ma in blocco e con il rischio di lasciare senza stile componenti poco visibili
  (menu, dialoghi, importazione finanze) che i test non coprono. Rimandato.
- **Scartato: aspetto vecchio come opzione.** Sarebbe un'impostazione nuova, cioè una funzione.

## Decisioni

### Palette (token)

Scuro, granito:

| Token | Valore | Uso |
|---|---|---|
| `-fx-bg-app` | `#15110F` | sfondo |
| `-fx-bg-surface` | `#1C1715` | barra laterale, campi, tastierino formattazione |
| `-fx-bg-elevated` / active | `#241E1B` | selezione, voce di navigazione attiva |
| `-fx-bg-hover` | `#2C2522` | hover / premuto |
| bordi | sabbia al 7% / 12% (`rgba(236,227,211,.07/.12)`) | linee tra righe e sezioni |
| `-fx-text-primary` | `#ECE3D3` | testo (14,7:1) |
| `-fx-text-secondary` | `#B3A794` | anteprime, icone (7,9:1) |
| `-fx-text-muted` | `#968A79` | date, meta (≥ 4,86:1 su tutte le superfici) |
| `-fx-accent` (pieno) | `#E3CFA6` con testo `#1A1411` | solo azione principale (11,9:1) |

Chiaro, sabbia:

| Token | Valore |
|---|---|
| `-fx-bg-app` | `#F5EFE4` |
| `-fx-bg-surface` | `#ECE4D6` |
| `-fx-bg-elevated` | `#E3D8C6` |
| `-fx-bg-hover` | `#D9CCB6` |
| bordi | granito all'8% / 14% (`rgba(42,29,23,.08/.14)`) |
| `-fx-text-primary` | `#2A1D17` (14,3:1) |
| `-fx-text-secondary` | `#5C4A3E` (≥ 5,95:1) |
| `-fx-text-muted` | `#6E5A4A` (≥ 4,62:1) |
| `-fx-accent` (pieno) | `#2A1D17` con testo `#F5EFE4` (il pulsante si inverte) |

Colori di cartella e categoria (stessa famiglia, uno per indice 0..5):

| Indice | Nome | Scuro | Chiaro |
|---|---|---|---|
| 0 | lapislazzuli | `#86A2CF` | `#4F6FA3` |
| 1 | terracotta | `#CF8A6C` | `#B0603F` |
| 2 | ocra | `#D4B46E` | `#A8842F` |
| 3 | rosa antico | `#BD94B4` | `#94668B` |
| 4 | verde Nilo | `#93B48D` | `#5F8A58` |
| 5 | sabbia ombra | `#B3A794` | `#7A6656` |

Questi diventano i token `-fx-cat-0..5` (già esistenti) e gli array di `FinanceChart`.
`-fx-money-in` / `-fx-money-out` restano neutri (testo primario/secondario): il colore dice la
categoria, non entrata/uscita. `-fx-danger` resta per gli errori, tarato sulla palette
(terracotta scura `#C98468` scuro / `#93402A` chiaro, alzato per il contrasto AA sul fondo elevato).

### Tipografia

- **Inter** per tutta l'interfaccia, in quattro pesi già caricati. I titoli di pagina
  (`.page-title`, `.display-title`) diventano Inter 600, 24 px, letter-spacing leggermente negativo.
- **Silkscreen esce dall'interfaccia**: gli 8 punti che lo usano (titoli di pagina, filtri note,
  `.sync-code`, splash, welcome, `.lock-badge`, `.lock-title`) passano a Inter. `.sync-code`
  può usare JetBrains Mono, se è un codice da leggere carattere per carattere.
- **Noto Serif** (nuovo, SIL OFL, Regular + Medium) **solo** per il titolo del documento
  nell'editor (`.md-h1`, 30 px phone / 38 px desktop). Va caricato da `ThemeManager.loadFonts()`.
  Su Android, se il titolo contiene emoji, il serif non le ha: va bene che l'emoji cada sul
  fallback del sistema (vedi "Lasciato al builder").
- Importi: restano in **Thot Figures** (cifre tabulari), peso 600 per il saldo.

### Colore per cartella (note)

- Il colore appartiene alla **cartella di primo livello** (il primo segmento di
  `NoteMeta.folderKey()`, es. `viaggi/egitto` → `viaggi`), quindi le sottocartelle hanno il colore
  della madre. I colori si assegnano sull'insieme delle cartelle di primo livello di tutte le note
  del vault (non della vista filtrata): i nomi, in ordine alfabetico senza distinguere maiuscole,
  prendono ciascuno lo slot di `floorMod(nome.toLowerCase().hashCode(), 6)` se libero, altrimenti
  il successivo libero; così fino a sei cartelle non condividono mai un colore (oltre sei si
  ripetono). Compromesso: aggiungere una cartella può spostare il colore di un'altra.
  Le note alla radice del vault non hanno colore (puntino e velo neutri). *(Scelta del designer.)*
- La riga riceve la classe `folder-N` (in più a quelle attuali). Lo stile: un puntino di 8 px
  prima del titolo e un velo del colore al 7% (scuro) / 9% (chiaro) sullo sfondo della riga.
- Lo stesso colore compare accanto al nome della cartella nella meta della riga e nella barra
  laterale desktop, se elenca le cartelle. Nell'editor **non** si aggiunge una riga di meta sotto
  il titolo: sarebbe interfaccia nuova dentro l'editor RichTextFX. *(Scelta del designer.)*
- I filtri restano quelli di oggi (Tutte, Segnalibri, chip dei tag), ridisegnati come pillole
  sottili; la pillola attiva ha il fondo elevato, non un colore.

### Colore per categoria (finanze)

- Oggi il colore dipende dal **rango** per importo (`"category-" + index % 6`,
  `FinanceScreen.java:521`): cambia se cambia l'ordine. Diventa una scelta **per vista**: a ogni
  aggiornamento del mese, le categorie che hanno spese in quel mese si ordinano per `Category`
  (`order`, poi nome senza distinguere maiuscole), poi quelle senza record per nome, e "senza
  categoria" per ultima; prendono i colori 0, 1, 2… (mod 6). La stessa funzione serve striscia,
  barre e righe, quindi concordano sempre, e dentro un mese sono tutte diverse fino a sei.
  Compromesso: una categoria può cambiare colore da un mese all'altro. I dati non cambiano.
- Il javadoc di `Category` ("never by bright colour") va aggiornato per descrivere la nuova regola.
- Dove compare:
  - **striscia del mese**: la modalità "blocchi di categoria" di `FinanceChart` già esistente,
    resa come una barra unica alta 10 px, divisa nelle quote, con 3 px tra i segmenti;
  - **barre giornaliere impilate per categoria**: oggi `setDailyBars(List<Long>)` riceve un solo
    valore per giorno. Serve un'aggregazione in più (per giorno e per categoria) calcolata in
    `FinanceScreen` dalle stesse transazioni già caricate, e un `setDailyStacks(...)` in
    `FinanceChart`. Nessun cambio al modello. Il giorno corrente si marca con un contorno
    sottile, non con un colore;
  - **righe categoria**: puntino, velo al 7%/9%, percentuale in `-fx-text-muted`, importo a destra.
- Saldo, entrate e uscite restano neutri.

### Componenti, schermata per schermata

- **Elenco note** (`NotesScreen.NoteCell`): niente scheda per riga; righe a tutta larghezza
  separate da una linea di 1 px del colore di fondo, padding 15/24 px. Prima riga: puntino,
  titolo Inter 500 16 px e **tempo relativo a destra** in muted. Seconda riga: anteprima su una
  riga in testo secondario. **Terza riga mantenuta** (oggi "cartella · tempo · #tag"), ma senza
  il tempo, già in alto: "cartella · #tag" in 12 px muted, con il nome della cartella nel suo
  colore; si omette se la nota non ha né cartella né tag. Nessuna informazione sparisce
  dall'elenco. *(Scelta del designer.)* L'icona-tile a sinistra
  sparisce, sostituita dal puntino di cartella; la nota collegata a una transazione mantiene un
  segno distinguibile (la "€" piccola in muted accanto alla data). Il pulsante "..." resta, ≥ 44 px.
- **Ricerca**: campo pieno `-fx-bg-surface`, raggio 12, senza bordo.
- **Navigazione telefono e tablet** (`bottom-nav`, breakpoint < 1025): **4 voci** (Note, Cerca,
  Finanze, Impostazioni), icone `LineIcon` 20 px ed etichette 11 px; la voce attiva ha una pillola
  `-fx-bg-elevated` dietro l'icona. "Nuova" esce dalla barra e diventa un **pulsante fluttuante**
  (decisione dell'utente): quadrato arrotondato 56×56, raggio 18, pieno `-fx-accent`, ombra
  morbida, in basso a destra a 20 px dal bordo e 20 px sopra la barra. Fa esattamente quello che
  fa oggi `Route.NEW`: apre `showCreateSheet()` (nuova nota / nuova transazione). Compare sulle
  schermate principali (Note, Cerca, Finanze); non su editor, impostazioni, blocco, welcome.
  Vive in un livello sovrapposto di `AppShell` sopra `screenHost`; gli elenchi ricevono un
  padding inferiore di 96 px perché l'ultima riga e il suo "..." restino raggiungibili sopra il
  pulsante. Il pulsante mantiene la classe `nav-item-primary` (in più a `fab`) e il nodo nella
  barra viene tolto; i test che lo cercano vanno verificati, non indeboliti.

### Desktop a tre colonne (decisione dell'utente)

Solo per il breakpoint DESKTOP (≥ 1025 px). Oggi `AppShell.activate()` mostra una schermata alla
volta in `screenHost` e `openNote()` sostituisce l'elenco con l'editor: questo cambia.

- **Colonna 1, barra laterale** (232 px, `-fx-bg-surface`, sostituisce il `nav-rail` stretto):
  in testa logo piccolo (PNG `thot-64`, 30 px) + nome del vault e numero di note; pulsante pieno
  "Nuova" (stesso `showCreateSheet()`); poi le voci di oggi come righe icona + testo: Note,
  Cerca (con la scorciatoia `Ctrl K` a destra), Finanze, Albero, Grafo; Impostazioni in fondo.
  Nessuna sezione "Cartelle" con filtri: sarebbe una funzione nuova. *(Scelta del designer.)*
- **Note attiva** → colonna 2 elenco note (340 px, la stessa `NotesScreen` con ricerca e filtri)
  + colonna 3 editor (il resto, foglio centrato a max ~640 px). Aprire una nota dall'elenco la
  carica nella colonna 3 **senza** togliere l'elenco; la riga aperta è evidenziata con il velo
  del suo colore più intenso (16%) e un bordo sottile dello stesso colore.
- **Nessuna nota aperta** (avvio, nota chiusa o cancellata): colonna 3 mostra uno stato vuoto
  sobrio (logo in muted e "Seleziona o crea una nota"). *(Scelta del designer.)*
- **Cerca, Albero, Grafo**: occupano la colonna 2 al posto dell'elenco; aprire una nota da lì la
  apre nella colonna 3, come dall'elenco. **Finanze, Impostazioni**: occupano colonne 2 e 3 insieme.
- **Indietro** (tasto, `Esc`, freccia dell'editor): su desktop l'editor non ha più la freccia
  indietro, perché l'elenco resta visibile; `Esc` nell'editor riporta il focus all'elenco. Le
  scorciatoie esistenti restano valide e fanno la stessa cosa.
- **Ciclo di vita dell'editor**: cambiare nota salva la precedente esattamente come oggi fa
  l'uscita dall'editor (stesso codice di salvataggio, nessuna logica nuova); un solo editor vivo
  alla volta.
- **Telefono e tablet** restano a una schermata alla volta, come oggi.
- Questa è l'unica parte che tocca la struttura di `AppShell`; va coperta da test di navigazione
  nuovi (aprire nota, cambiare nota con modifiche non salvate, cancellare la nota aperta,
  passare a Finanze e tornare, ridimensionare la finestra attraverso i 1025 px con una nota aperta).
- **Editor**: nessun bordo intorno all'area di testo. La barra in alto **tiene quello che ha
  oggi** (indietro, titolo `session.title()` con lo stato di salvataggio sotto, info, menu),
  restilizzata: titolo Inter 500 14 px, stato "Salvato" come puntino + testo muted. Così una
  nota senza H1 mostra comunque il suo nome. *(Scelta del designer: il mockup toglieva il
  titolo dalla barra.)* Il titolo del documento (`.md-h1`) è in serif; barra di formattazione
  (`FormatBar`) piatta su `-fx-bg-surface`, icone `LineIcon` 18-20 px in testo secondario,
  separatori di 1 px. Checklist: casella 20 px raggio 6, fatta = piena in muted con spunta.
- **Finanze**: intestazione mese con frecce; saldo Inter 600 40 px; entrate/uscite in una riga;
  striscia del mese; barre giornaliere; "Per categoria" come righe. Budget e il resto della
  schermata seguono lo stesso linguaggio a righe (niente card annidate).
- **Blocco** (`LockScreen`): logo (PNG `thot-128`/`thot-256`) 96 px al centro, titolo Inter 600
  20 px, puntini del PIN, tastierino a cifre senza tasti disegnati (solo l'area di tocco,
  hover/premuto = cerchio `-fx-bg-hover`), biometria come pulsante testuale con icona.
- **Splash**: il logo al posto della parola in Silkscreen; i blocchi animati vengono tolti o
  sostituiti da una dissolvenza breve; "riduci movimento" mostra subito il logo.
- **Impostazioni, dialoghi, menu, importazione finanze**: stessi token, raggi 12-14, nessuna
  ombra luminosa; un solo pulsante pieno per dialogo (l'azione principale).
- Ombre: solo per il pulsante principale e i menu/dialoghi sospesi, morbide e con offset
  verticale; nessun alone colorato.
- Icone: sempre `LineIcon` (Feather), tratto uniforme; nessun glifo unicode al posto di icone.

### Logo nell'interfaccia

Compare solo in tre punti: blocco, splash, testa della barra laterale desktop. Usa i PNG già
generati da `scripts/build-logo.py`.

Il logo è anche **l'icona delle app** desktop (finestra, AppImage, Flatpak, Windows, macOS) e
Android (launcher adattivo, legacy, icona a tema monocromatica, Play Store), già renderizzato da
`scripts/build-logo.py` e `scripts/render-android-icons.py`. Per le icone fino a 48 px serve una
versione semplificata (`assets/thot-logo-small.svg`: solo il busto, sabbia piena su granito
piatto, senza grana né incisioni), perché a quelle misure la stele intera non si legge.

## Velocità di apertura e chiusura

L'utente vuole l'app veloce ad aprirsi e a chiudersi su desktop e Android.

- **Prima si misura, poi si ottimizza.** Prima di toccare lo stile si misurano, con lo stesso
  metodo ripetibile (5 prove, mediana): tempo dall'avvio al primo frame utile (elenco note
  visibile) e dalla chiusura all'uscita del processo, su desktop (JVM) e su Android (APK
  GluonFX, `adb shell am start -W` e log). Le cifre di partenza vanno nel piano.
- **Il restyle non deve peggiorarle**: niente font in più del necessario (Noto Serif solo
  Regular + Medium; Silkscreen non più caricato se nessuna regola lo usa), niente effetti CSS
  costosi (ombre solo dove indicato, nessuna `dropshadow` su righe ripetute), nessuna immagine
  grande caricata all'avvio (lo splash usa il PNG piccolo).
- **Ottimizzazioni**: dopo la misura, si interviene solo sui colpevoli trovati (per esempio
  lavoro sincrono all'avvio, caricamento font, costruzione di schermate non ancora visibili,
  chiusura che aspetta thread). Ogni ottimizzazione è un cambio a parte, misurato prima e dopo,
  senza cambiare il comportamento.

## Strumenti per il lavoro

Da usare durante il piano e l'implementazione: le skill `impeccable` (polish e audit del
risultato visivo), `ponytail` e `ponytail-review` (cambio minimo, revisione di ogni passo),
`superpowers:test-driven-development` per i test di navigazione e colore,
`superpowers:verification-before-completion` e `code-review` prima di ogni consegna,
`android-permissions-security`, `android-intent-security` e `play-policy-insights` per la
verifica dell'APK, `run` per avviare e guardare l'app vera.

## Verifica

- Tutta la suite dei test UI e core verde, invariata (comando in `README.md`).
- Screenshot di `ScreensUiTest` (`-Dthot.screens=<dir>`) in tema scuro e chiaro, telefono e
  desktop, messi accanto ai mockup schermata per schermata.
- Controllo del contrasto dei token con lo script dei valori sopra (stessa formula WCAG).
- Una prova su telefono reale (Android) dell'elenco note, dell'editor e del blocco, perché
  font e rendering lì passano da varianti diverse.

## Documentazione da aggiornare

- `docs/ARCHITECTURE.md` "Stile dell'interfaccia" e `README.md` (righe sullo stile): niente più
  Silkscreen, serif solo per il titolo del documento, colori per cartella e categoria.
- `docs/screenshots/README.md`: segnalare che gli screenshot sono del vecchio aspetto finché
  non vengono rifatti.

## Lasciato al builder

- La scomposizione esatta delle regole CSS e il nome delle classi nuove (oltre a `folder-N`).
- Se le varianti Android con emoji incorporate vanno estese a Noto Serif o se basta il fallback.
- Come rendere le barre impilate in `FinanceChart` (stessa logica di disegno, segmenti per
  categoria) e se aggiornare gli array a mano o generarli dai token.
- Animazioni: solo transizioni di stato brevi (150-250 ms), nessuna coreografia.
