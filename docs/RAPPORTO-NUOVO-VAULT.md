# Rapporto — Creazione guidata del vault

Data: 23 ottobre 2026
Stato: **completato e verificato su Linux desktop/TestFX e su S25 Ultra**;
Android avviato e collaudato su hardware fisico.

## Obiettivo

“Crea un vault” non deve più aprire direttamente il selettore di cartelle.
Deve aprire una pagina di configurazione con:

- nome del vault;
- posizione della cartella;
- anteprima del percorso finale;
- creazione della cartella, con il vault pronto all'uso.

## Scelte

- **Pagina dedicata**, non un dialogo: `NewVaultScreen` sulla route
  `NEW_VAULT`. Su telefono il form, la tastiera e l'anteprima restano in un
  unico scroll verticale.
- **Posizione = cartella contenitrice** e nome = nome del vault. La cartella
  finale è `posizione/nome` (nome normalizzato da `VaultService.safeName`).
  L'anteprima mostra sempre il percorso esatto, quindi non ci sono ambiguità.
- **Creazione reale della cartella** con `VaultService.create()`: crea la
  cartella, `.thot/config.yml`, `.thot/snapshots` e `.thot/trash`, poi apre il
  vault con `AppContext.openVault()`.
- **Nessuna sovrascrittura**: una cartella non vuota o un vault esistente
  bloccano il pulsante “Crea vault”; i file presenti non vengono toccati. Una
  cartella vuota esistente può essere adottata.
- **Navigazione nascosta**: la pagina usa `Screen.showNavigation() = false`;
  `AppShell.applyChrome()` ora rispetta davvero questo contratto (prima era
  usato solo un caso speciale per la welcome).

## Implementazione

- `NewVaultScreen`: campi nome e posizione, pulsante “Sfoglia…”, anteprima,
  stato della cartella, messaggi di errore, “Annulla”, “Crea vault”, Escape.
- `AppShell`: route `NEW_VAULT`, metodi `showNewVault()`/`cancelNewVault()`,
  chrome gestita da `Screen.showNavigation()`.
- `WelcomeScreen`: “Crea un vault” chiama `shell.showNewVault()`.
- `SettingsScreen`: azione “Nuovo vault” per aprire la pagina anche con un
  vault già attivo; su mobile “Cambia vault” (file chooser desktop) è nascosto.
  Annullando si torna alla schermata di provenienza senza chiudere il vault.
- i18n IT/EN e CSS della pagina, responsive a 420 px.
- `NewVaultUiTest`: creazione reale della cartella, rifiuto di una cartella
  non vuota con ritorno alla welcome e apertura da Impostazioni con vault
  corrente preservato dall'annullamento.

## Verifica

```bash
DISPLAY=:0 mvn test
```

Risultato: **104 test, 0 failure, 0 error, 0 skipped** (66 core + 38 TestFX).

| Suite | Test | Copertura |
| :--- | ---: | :--- |
| `NewVaultUiTest` | 4 | creazione cartella+vault, blocco cartella non vuota, apertura da Impostazioni, pulsanti vault a capo su telefono |
| Altre suite | 80 | regressioni core, editor, finanze, branding e blocco 8 |

La pagina è stata controllata anche con snapshot della scena a
**1180×820** (desktop) e **420×820** (telefono), tema scuro e italiano: form,
anteprima e pulsanti restano nel viewport, senza overflow. `NewVaultUiTest`
gira a 1000 px, quindi copre anche il breakpoint tablet, inclusa la creazione
reale della cartella.

## Collaudo Android su hardware

Sull'S25 Ultra (Android 17, 1080×2340, 450 dpi) l'APK debug è stato installato
e avviato con successo. In portrait (384 dp) il form, l'anteprima e i pulsanti
restano nel viewport; la tastiera si apre sul campo nome, il testo digitato
aggiorna l'anteprima in tempo reale. La creazione di `VaultQA` ha prodotto
`.thot/config.yml`, `.thot/snapshots`, `.thot/trash` e `Finanze/.config.json`,
con `lastVault` aggiornato. La stessa cartella, riproposta come destinazione,
ha mostrato “La cartella esiste già e contiene file…” con “Crea vault”
disabilitato; “Annulla” ha lasciato aperto il vault corrente. In landscape
(832 dp) il layout tablet resta dentro la safe area del notch. Dettagli e
screenshot: [`RAPPORTO-ANDROID.md`](RAPPORTO-ANDROID.md).

## Correzione del launcher Android

La prima installazione della release sull'S25 Ultra si chiudeva subito con
`ClassNotFoundException: app.thot.notes.MainActivity`. Il manifest dichiarava
activity nel package dell'app, ma il launcher nativo GluonFX cerca
`com/gluonhq/helloandroid/MainActivity` e nell'APK esistevano solo le classi
`com.gluonhq.helloandroid.*`. Il difetto era preesistente, non introdotto dalla
pagina nuovo vault.

Correzione: `thot-mobile/src/android/AndroidManifest.xml` dichiara ora
`com.gluonhq.helloandroid.MainActivity` e
`com.gluonhq.helloandroid.PermissionRequestActivity`, lasciando invariati
package `app.thot.notes`, label, permessi e intent filtro LAUNCHER. Il manifest
dell'APK e i dex sono stati ispezionati: entrambe le classi sono presenti in
`classes5.dex`, il manifest risolve l'activity corretta, `apksigner verify`
termina con exit 0 e `zipalign -c 4` è OK.

## Pacchetti ricostruiti

| Artefatto | Dimensione | SHA-256 | Avvio |
| :--- | ---: | :--- | :--- |
| `Thot-1.0.0-x86_64.AppImage` | 75.889.144 B | `edd94895cd28796e80db5ef9d219a27cf81a7821a5abca8b8e07064cf6343703` | timeout 12 s, stdout 0 B, **stderr 0 B** |
| `Thot-1.0.0.flatpak` | 72.524.544 B | `412c8cf7c34f9b8a525cddcb8d9ac8768029b42ed61b307e62a269dfcbe83c73` | installato e avviato; stderr 142 B (due avvisi canberra del runtime GNOME) |
| `Thot-1.0.0-debug.apk` | 51.984.894 B | `9f21c91ae0fe21cab49cba4f51532cebe056fa212d35f6a985e77c0ccca7dc85` | installato e verificato su S25 Ultra |
| `Thot-1.0.0-release.apk` | 51.980.155 B | `5b4901137e0137aee4ee81e15e9a5a8a30e1203d7109d0d107f9ece9f4b2fcef` | compilato, firma debug, non avviato |
| `LEGGIMI-ESEGUIBILI.txt` | 13.638 B | `567c64177b98bb295f5de17559fab4d44b052bf707217d5da12d921f3f63f837` | — |

APK: `app.thot.notes`, minSdk 21, targetSdk 33, `arm64-v8a`, permessi
`READ_EXTERNAL_STORAGE` e `WRITE_EXTERNAL_STORAGE`, nessun permesso INTERNET.
Entrambe le varianti sono firmate con la chiave debug
`CN=Android Debug` (SHA-256
`64d44a0283c4f6f0225326eb53110f401352c0995b51051f199334dc22a24b1e`).
`apksigner verify` termina con exit 0; `zipalign -c 4` è OK.

`dist/SHA256SUMS.txt` copre i cinque file ed è stato verificato con
`sha256sum -c`.

## Limiti

1. **Android fisico**: verificato sull'S25 Ultra (SM-S938B, Android 17) in
   portrait 384 dp e landscape 832 dp: avvio, tastiera, touch, notch,
   creazione/rifiuto del vault, Finance e vista annuale. Dettagli in
   [`RAPPORTO-ANDROID.md`](RAPPORTO-ANDROID.md).
2. **Firma release**: manca un keystore di produzione; la release usa la firma
   debug e non è pubblicabile.
3. **Selettore cartelle su Android**: “Sfoglia…” usa il selettore di Android
   (`NativeFolderPicker`); il percorso resta modificabile a mano. Dal 3 novembre
   2026 Android non crea più un vault automatico al primo avvio: mostra la
   schermata di benvenuto.
4. **Nessun repository Git**: le modifiche restano file del working tree.
