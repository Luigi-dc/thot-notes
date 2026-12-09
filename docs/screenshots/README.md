# Screenshot Thot 2.0.0

Build: `Thot-2.0.0-release.apk` (package `thot.notes`, `versionCode 2`,
`targetSdk 36`), installata su Samsung SM-S938B (S25 Ultra), Android 17.

Tutte le schermate della tabella mostrano l'aspetto precedente (prima del
restyling granito e sabbia) finché non saranno riprese di nuovo.

## Smartphone (1080×2340, 450 dpi — 384×832 dp)

| File | Schermata |
| :--- | :--- |
| `phone-01-note-list.png` | Elenco note con ricerca, filtri Tutte/Segnalibri e barra inferiore |
| `phone-02-search.png` | Ricerca nel vault con risultati |
| `phone-03-editor.png` | Editor Markdown con barra formattazione e stato Salvataggio |
| `phone-04-finance.png` | Finanze: riepilogo mensile, uscite giornaliere, categorie, budget |
| `phone-05-transaction.png` | Nuova transazione: entrata/uscita, categoria, conto, descrizione |
| `phone-06-transaction-keypad.png` | Tastierino importo con valore `12,50` |
| `phone-07-settings.png` | Impostazioni: tema, lingua, movimento, editor |
| `phone-08-vault-file-access.png` | Vault e file: percorso, Apri cartella, Nuovo vault, Accesso ai file |
| `phone-09-new-vault.png` | Creazione guidata di un nuovo vault |
| `phone-10-export-file-access.png` | Accesso ai file del vault: copia ed esportazione di `Nuova nota.md` |
| `phone-11-app-info-logo.png` | Informazioni applicazione con il logo adattivo Thot all'82% |
| `phone-12-settings-version.png` | Sezione Informazioni con `Versione 2.0.0` |
| `phone-13-biometric-settings.png` | Privacy e sicurezza: PIN impostato e sblocco biometrico attivo |
| `phone-14-lock-biometric.png` | Lock screen con `Sblocca con biometria` e fallback PIN |

## Tablet (1600×2560, 320 dpi — 800×1280 dp)

Le schermate tablet sono state riprese sullo stesso S25 Ultra impostando
temporaneamente `wm size 1600x2560` e `wm density 320` (800×1280 dp), poi
ripristinando la configurazione fisica. Non era disponibile un tablet fisico.

| File | Schermata |
| :--- | :--- |
| `tablet-01-notes.png` | Elenco note in layout largo |
| `tablet-02-finance.png` | Finanze in layout largo |
| `tablet-03-editor.png` | Editor Markdown in layout largo, con toolbar completa |

## Note di verifica

- L'area dietro la status bar e la gesture bar è nera in tutte le schermate,
  in tema chiaro e scuro; il contenuto resta sotto la status bar e sopra la
  navigazione di sistema.
- Il logo nelle informazioni applicazione è quello nuovo
  (`assets/thot-logo.png`); il foreground adattivo Android è centrato
  all'82%, mentre le icone legacy e desktop usano il logo intero.
- Le schermate biometriche mostrano il toggle attivo e la lock screen. Il
  prompt di sistema non è catturabile in screenshot perché usa
  `FLAG_SECURE`; testo e focus sono stati verificati con `uiautomator` e
  `dumpsys window`.
- `phone-13-biometric-settings.png` e `phone-14-lock-biometric.png` sono state
  acquisite durante il collaudo con un PIN temporaneo. Al termine il PIN di
  test è stato rimosso e la biometria è stata disattivata: l'app non conserva
  PIN né credenziali biometriche configurate (l'impronta resta iscritta a
  livello di sistema Android).
- Le schermate sono state acquisite con `adb exec-out screencap -p`, senza
  modificare i dati del vault oltre alla nota di prova `Nuova nota`.
- Totale: **17 screenshot** (14 smartphone + 3 tablet).
