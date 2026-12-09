# Rapporto Android — S25 Ultra

Data: 28 ottobre 2026
Dispositivo: **Samsung SM-S938B (S25 Ultra)**, seriale `R5CY91ZQJLW`,
Android **17 / SDK 37**, schermo 1080×2340 a 450 dpi.
Build installata: `dist/Thot-2.0.0-release.apk`, package `thot.notes`,
`arm64-v8a`, `versionCode 2`, `versionName 2.0.0`, `minSdk 24`,
`targetSdk 36`, senza permesso INTERNET.

## Esito

La release 2.0.0 è pronta:

- l'app si avvia sul dispositivo, apre il vault, usa ricerca e finanze in
  memoria e non produce errori nativi SQLite all'avvio;
- l'icona adattiva Android usa il logo Thot ridimensionato all'**82%** e
  centrato; l'icona legacy e le icone desktop mantengono il logo intero;
- lo sblocco biometrico è disponibile in **Impostazioni → Privacy e
  sicurezza** su Android 9+ (API 28+), con il PIN sempre disponibile come
  fallback;
- la riga **Dati → “Apri cartella dati”** è stata rimossa dalle Impostazioni;
- le barre di sistema restano nere e il contenuto è edge-to-edge;
- i test automatici sono **104**, tutti verdi;
- APK release, AAB release, APK debug, AppImage e Flatpak sono stati
  ricostruiti e verificati.

Al termine del collaudo il PIN temporaneo usato per i test è stato rimosso:
la schermata Privacy e sicurezza mostra `IMPOSTA PIN`, la biometria è
disattivata e l'app non conserva PIN né credenziali biometriche configurate
(l'impronta resta invece iscritta a livello di sistema Android). Per usare lo
sblocco biometrico l'utente deve impostare un proprio PIN e riattivare il
toggle.

## Novità della release 2.0.0

### 1. Logo adattivo all'82%

`scripts/render-android-icons.py` genera il foreground adattivo con il logo
centrato all'82% del canvas. Sul dispositivo il risultato è stato approvato
visivamente: il logo è più grande e centrato rispetto alla versione
precedente, senza tagli nella maschera circolare. Il foreground mdpi
(108×108) ha un bounding box di 89×89 px, cioè circa l'82,4%, con margini
simmetrici. Le icone legacy Android, AppImage e Flatpak usano il logo intero.

### 2. Sblocco biometrico Android

Implementazione senza AndroidX, per non aggiungere dipendenze al progetto
GluonFX:

- `LockScreen` mostra `Sblocca con biometria`, apre automaticamente il
  prompt quando la lock screen compare e resta sempre utilizzabile con PIN;
- `AndroidBiometrics` è il bridge file-based tra JavaFX e Android;
- `ThotBiometrics` usa `android.hardware.biometrics.BiometricPrompt` su
  API 28+ e `FingerprintManager` per il solo controllo di disponibilità su
  API 28; da API 29 usa `BiometricManager` tramite una classe caricata
  reflectivamente;
- il prompt è localizzato (titolo `Thot`, sottotitolo `Sblocca Thot con
  impronta o volto`, pulsante negativo `Usa PIN`);
- la biometria richiede un PIN configurato. Rimuovendo il PIN, l'opzione
  viene disattivata e salvata come `security.biometricUnlock=false`;
- su API < 28, desktop e dispositivi senza hardware/iscrizioni il toggle è
  disabilitato e la UI spiega il motivo.

Verificato sul dispositivo:

- checkbox disabilitata finché non viene impostato un PIN;
- attivazione con toast `Sblocco biometrico attivato.`;
- prompt automatico e prompt dal pulsante `Sblocca con biometria`;
- annullamento con `Usa PIN`;
- fallback PIN con PIN corretto;
- **sblocco riuscito con l'impronta digitale dell'utente**.

Il prompt di sistema usa `FLAG_SECURE`: gli screenshot risultano neri, ma
`uiautomator` e `dumpsys window` confermano testo e focus del prompt.

### 3. Rimozione di “Apri cartella dati”

La card **Avanzate** delle Impostazioni non contiene più la riga Dati e il
pulsante `Apri cartella dati`, che non aveva un comportamento utile su
Android. Restano il CSS personalizzato e le altre impostazioni.

### 4. Icone desktop con bordo rimosso e angoli arrotondati

Le icone di AppImage e Flatpak usano il logo Thot dopo aver rimosso il
bordo nero laterale e con angoli arrotondati (raggio 20% del lato). Le
icone Android restano invariate: foreground adattivo all'82% e icone
legacy a logo intero.

## Correzioni Android già verificate

- barra inferiore a 5 voci senza overflow a 320/384/412 px;
- pulsanti Vault su `FlowPane`, etichette complete;
- intestazione Finanze su due righe e vista annuale scrollabile;
- toast non modale che non blocca i tocchi;
- normalizzazione del config Finanze dopo Gson;
- pagina Finanze unica e scrollabile, con import CSV/TSV da testo;
- editor mobile con `TextArea` IME-aware e toolbar di formattazione;
- primo avvio a dimensione schermo e massimizzato;
- lista note vincolata al viewport;
- backend di ricerca e finanze in memoria su mobile, senza SQLite nativo;
- accesso a tutti i file per vault su storage condiviso;
- barre di sistema nere e edge-to-edge con `targetSdk 36`.

## Verifica su hardware

| Controllo | Esito | Evidenza |
| :--- | :--- | :--- |
| Avvio APK release | **OK**, nessuna eccezione nativa | logcat filtrato |
| Note portrait 384 dp | **OK**, nessun taglio orizzontale | `docs/screenshots/phone-01-note-list.png` |
| Note landscape 832 dp | **OK**, safe area rispettata | verifica su dispositivo |
| Barra inferiore | **OK**, 5 voci visibili, target ≥48 dp | `phone-01-note-list.png` |
| Impostazioni → Vault | **OK**, pulsanti su due righe | `phone-08-vault-file-access.png` |
| Finanze | **OK**, mese e comandi nel viewport | `phone-04-finance.png` |
| Finanze — scorrimento mensile | **OK**, una sola pagina scrollabile | verifica su dispositivo |
| Aggiunta transazione | **OK**, importo, salvataggio e lista aggiornata | `phone-05-transaction.png` |
| Finanze — vista annuale | **OK**, scroll verticale senza cambio mese | verifica su dispositivo |
| Finanze — import/export | **OK**, CSV/TSV e appunti | verifica su dispositivo |
| Nuovo vault | **OK**, form, anteprima e creazione cartella | `phone-09-new-vault.png` |
| Accesso ai file | **OK**, permesso “Accesso a tutti i file” | `phone-08-vault-file-access.png`, `phone-10-export-file-access.png` |
| Icona adattiva 82% | **OK**, centrata e approvata | `phone-11-app-info-logo.png` |
| PIN: imposta/cambia/rimuovi | **OK**, richiede il PIN attuale | verifica su dispositivo |
| Biometria: prompt | **OK**, titolo/sottotitolo/pulsante `Usa PIN` | `uiautomator`, `dumpsys window` |
| Biometria: annulla + PIN | **OK**, `Usa PIN` annulla e il PIN sblocca | verifica su dispositivo |
| Biometria: successo | **OK**, impronta digitale dell'utente | conferma utente |
| Biometria: rimozione PIN | **OK**, PIN rimosso e opzione disattivata | verifica su dispositivo |
| Barre di sistema nere | **OK**, tema chiaro e scuro | screenshot dispositivo |

## Test automatici

```bash
DISPLAY=:0 mvn test
```

Risultato: **104 test, 0 failure, 0 error, 0 skipped** (66 core + 38 UI
TestFX). I test biometrici coprono la persistenza di
`security.biometricUnlock`, il requisito del PIN e la disattivazione quando
il PIN viene rimosso.

## Artefatti finali

| File | Dimensione | SHA-256 |
| :--- | ---: | :--- |
| `dist/Thot-2.0.0-release.aab` | 49.706.878 B | `ba073f55eb0f979a81b03b645717656425c7f73c2b279968b4f6b8cc0fb2eca6` |
| `dist/Thot-2.0.0-release.apk` | 142.166.207 B | `7db1caaa014494ba3e2fa578aa4d0c7a2036e59bc8b732d4fc9725016b899fc9` |
| `dist/Thot-2.0.0-debug.apk` | 142.311.405 B | `ab1b663f55decee4d89d7339f67bf7cec9c7ea6875a97db73275d3a0f521e1ee` |
| `dist/Thot-2.0.0-x86_64.AppImage` | 94.173.688 B | `a51a37d2125d9e770055ed1bbd764f3617b44d930f6ad893ec30a98ef2a67144` |
| `dist/Thot-2.0.0.flatpak` | 86.859.008 B | `6c097a75795d99ef8fab404009e02fe96cac5181ae5cea49dc7f065b5bb59c2c` |
| `dist/LEGGIMI-ESEGUIBILI.txt` | 15.347 B | `0daa25204e4114267297e75a4eb17a4ba46af62f11d8868f09b8ae6bf7d57f5d` |

`dist/SHA256SUMS.txt` copre tutti i file precedenti e viene verificato con
`sha256sum -c`. L'APK installato sul dispositivo è stato estratto con `adb
pull`: il suo SHA-256 coincide con quello di `dist/Thot-2.0.0-release.apk`
(`7db1caaa…b899fc9`). AppImage e Flatpak finali sono stati avviati con
`timeout 12`: l'AppImage ha prodotto 0 byte su stderr; il Flatpak ha prodotto
solo i due avvisi noti `Failed to load module "canberra-gtk-module"` (142 B).

## Firme e verifica pacchetto

- APK release: `apksigner verify` exit 0; certificato
  `CN=Thot, OU=Android, O=Thot, L=Brindisi, ST=Puglia, C=IT`,
  SHA-256 `3A:42:11:FC:11:43:42:59:E9:C0:20:50:85:68:BB:12:9F:F5:9C:DC:3A:93:E7:54:38:B2:4E:C1:42:37:DF:D1`;
- AAB release: `jarsigner -verify` exit 0, stesso certificato; validato con
  `bundletool 1.18.3 validate`;
- AAB manifest: `package=thot.notes`, `versionCode=2`,
  `versionName=2.0.0`, `minSdkVersion=24`, `targetSdkVersion=36`,
  permessi `USE_BIOMETRIC` e `USE_FINGERPRINT` (maxSdk 28);
- APK debug: firmato con `CN=Android Debug`, SHA-256
  `64d44a0283c4f6f0225326eb53110f401352c0995b51051f199334dc22a24b1e`.

## Limiti

- Il PIN è un blocco di accesso, non cifra Markdown, CSV, allegati o backup.
  La UI lo dichiara.
- La biometria è disponibile solo su Android 9+ con hardware e iscrizioni
  configurate; su desktop e API < 28 il toggle è disabilitato.
- Il prompt biometrico di sistema non è catturabile in screenshot per
  `FLAG_SECURE`; la verifica è stata fatta con `uiautomator`/`dumpsys`.
- AppImage e Flatpak sono stati costruiti e verificati su Linux; Windows,
  macOS e iOS restano fuori scope.
- L'AAB è pronto per Play Console ma non è stato caricato in questa sessione.
- La firma usa il keystore locale `thot-mobile/keystore.jks`: va conservato
  per poter pubblicare aggiornamenti con la stessa identità.

## Screenshot

Le schermate sono in `docs/screenshots/` (indice in
`docs/screenshots/README.md`), **17 in totale** (14 smartphone + 3 tablet):

- smartphone 1080×2340 / 450 dpi: elenco note, ricerca, editor, finanze,
  nuova transazione, tastierino importo, impostazioni, vault e accesso ai
  file, nuovo vault, export, informazioni applicazione con l'icona 82%,
  versione 2.0.0, impostazioni biometriche e lock screen biometrica;
- tablet 1600×2560 / 320 dpi (800×1280 dp, ottenuti con override temporaneo
  di `wm size`/`wm density` sullo stesso dispositivo): note, finanze, editor.
