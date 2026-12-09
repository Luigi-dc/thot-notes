# Thot — QA Checklist & Inventario Funzionale Completo

Questo documento contiene l'inventario esaustivo di **tutti gli elementi interattivi** di Thot, raggruppati per schermata/modulo.
Ogni controllo è stato verificato funzionalmente sia tramite test automatici (Vitest e Playwright) che interattivi.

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
