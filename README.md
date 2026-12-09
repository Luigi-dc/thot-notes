<div align="center">

<img src="docs/images/logo.png" alt="Thot logo" width="128" height="128">

# Thot

**Notes and money, yours alone.**

A free, local-first app for Markdown notes and personal finance.<br>
No account. No cloud. Your files stay on your devices.

[![Latest release](https://img.shields.io/github/v/release/Luigi-dc/thot-notes?label=release&color=c8a46e)](https://github.com/Luigi-dc/thot-notes/releases/latest)
[![License: GPL-3.0-or-later](https://img.shields.io/badge/license-GPL--3.0--or--later-c8a46e)](LICENSE)
![Platforms](https://img.shields.io/badge/platforms-Windows%20%7C%20macOS%20%7C%20Linux%20%7C%20Android-6b5a4a)
![No account](https://img.shields.io/badge/account-none-6b5a4a)
![No tracking](https://img.shields.io/badge/tracking-none-6b5a4a)

[![Download for Windows](https://img.shields.io/badge/Download-Windows-2b2523?style=for-the-badge)](https://thot-notes.app/en/download/#p-windows)
[![Download for macOS](https://img.shields.io/badge/Download-macOS-2b2523?style=for-the-badge&logo=apple&logoColor=white)](https://thot-notes.app/en/download/#p-macos)
[![Download for Linux](https://img.shields.io/badge/Download-Linux-2b2523?style=for-the-badge&logo=linux&logoColor=white)](https://thot-notes.app/en/download/#p-linux)
[![Download for Android](https://img.shields.io/badge/Download-Android-2b2523?style=for-the-badge&logo=android&logoColor=white)](https://thot-notes.app/en/download/#p-android)

[![Try it in your browser](https://img.shields.io/badge/Try%20it%20in%20your%20browser-Thot%20web-c8a46e?style=for-the-badge)](https://thot-notes.app/en/app/)

[Website](https://thot-notes.app/en/) · [Features](https://thot-notes.app/en/features/) · [User guide](https://thot-notes.app/en/guide/) · [All releases](https://github.com/Luigi-dc/thot-notes/releases)

<br>

<img src="docs/images/desktop-notes.webp" alt="Thot on the desktop: the note list next to an open note with a checklist and a table" width="100%">

<br><br>

<img src="docs/images/phone-notes.webp" alt="All your notes at a glance" width="23%">&nbsp;
<img src="docs/images/phone-writing.webp" alt="Images, footnotes and properties" width="23%">&nbsp;
<img src="docs/images/phone-finance.webp" alt="Your finances, linked to your notes" width="23%">&nbsp;
<img src="docs/images/phone-graph.webp" alt="A graph that connects all your ideas" width="23%">

</div>

## Why Thot

- **Notes and money in one place.** Write, link your ideas and keep track of your spending in the same app.
- **Your files, not ours.** A vault is an ordinary folder of Markdown files with the attachments next to them. Open it with any editor, back it up however you like, leave whenever you want.
- **Nothing to sign up for.** No account, no server, no telemetry, no ads. The code makes no HTTP requests.
- **Phone and computer in step, without a cloud.** ThotSync pairs your devices once and keeps them in sync over your own network.
- **Free and open.** Free to use, free software under the GPL.

## Features

### Write the way you think

Write and the note is already laid out: you never see symbols like `**` or `#`, not even where the cursor is. Tables, images, formulas and footnotes open in their own panel when you tap them.

- Headings, lists, checkboxes, tables, quotes, callouts, code and formulas
- Photos and attachments inside the note, with captions and a full-screen viewer
- Automatic saving, and undo and redo one action at a time
- Local versions of every note, to go back to an earlier one
- Share a note as text or PDF; on the computer, export it as PDF or as a web page

### Connect your ideas

<img src="docs/images/desktop-graph.webp" alt="The local graph of a note and the notes it links to" width="100%">

- Link notes while you write: Thot suggests the notes to link
- Every note shows which other notes mention it, plus its outline, tags and properties
- A graph of your whole archive that you can move, zoom and explore
- A folder tree that shows notes and attachments as they really are on disk
- One search for words in notes, tags and transactions

<img src="docs/images/desktop-search.webp" alt="Searching the vault, with a note that contains a picture" width="100%">

### Track your money without effort

<img src="docs/images/desktop-finance.webp" alt="The Finance screen: month balance, daily expenses and spending by category" width="100%">

- Accounts, categories, budgets and recurring transactions, with monthly and yearly summaries
- Import your bank statement from a CSV or TSV file, with a preview and no duplicates
- Rules you set once are remembered for the next imports
- Export to CSV (and PDF on the computer), back up and restore whenever you want
- Show a money summary inside a note

Thot does not connect to your bank and does not give financial advice: you enter transactions yourself or import them from a file. The data are CSV files in your vault.

### Your devices, together

- Pair two devices once, with a code that appears on screen
- After that they sync by themselves whenever they meet, with Thot open; files travel encrypted
- Away from home the phone's hotspot is enough, and the computer can find it over Bluetooth
- If the same note changes on two devices, Thot keeps both versions
- On Android it can sync with the app closed, if you turn it on

Sync is not a backup: keep a copy of your folder too.

### Safe from curious eyes

- Hide the whole Finance section with one switch
- An optional PIN, stored only as a PBKDF2 hash, with lock at startup, by hand or after inactivity
- On Android, unlock with fingerprint or face too

The PIN protects the app, not the files: anyone with access to your folder can open them with another program.

### Made your way

Light, dark or automatic theme, folder colours, adjustable text size, English or Italian. Made for a finger on the phone, comfortable with the keyboard and shortcuts on the computer.

## Download

| System | Package |
|---|---|
| Windows | `Setup.exe` installer, or a portable `.zip` |
| macOS | `.zip` for Apple Silicon or for Intel |
| Linux | `.AppImage` or `.flatpak` |
| Android | `.apk` |

Get them from the [latest release](https://github.com/Luigi-dc/thot-notes/releases/latest) or from [thot-notes.app](https://thot-notes.app/en/download/), which also explains how to open each one the first time. Every release lists the SHA-256 of its files in `SHA256SUMS.txt`.

The packages are not signed by a paid certificate, so Windows SmartScreen and macOS Gatekeeper ask for confirmation the first time.

## Build from source

Requirements:

- JDK 17 or later (the project compiles with `--release 17`)
- Maven 3.8.x (3.10 is not supported by the GluonFX plugin)
- For the Android package only: GraalVM for Gluon and the Android SDK/NDK

```bash
mvn -q -DskipTests install
mvn -q -pl thot-desktop javafx:run
```

Run the tests, JavaFX UI tests included, headless:

```bash
mvn test \
  -Dtestfx.headless=true -Dtestfx.robot=glass \
  -Dglass.platform=Monocle -Dmonocle.platform=Headless \
  -Dprism.order=sw -Dprism.text=t2k -Djava.awt.headless=true
```

Monocle may print `Too small int buffer size`: that is a limit of the headless framebuffer, not a failing test.

### Packaging

Each package needs the toolchain of its platform.

```bash
./scripts/package-appimage.sh            # Linux AppImage
./scripts/package-flatpak.sh             # Flatpak (flatpak-builder, org.freedesktop.Sdk//26.08)
./scripts/package-cross.sh               # Windows and macOS, from Linux, with podman
./scripts/package-android.sh --release   # Android
```

A release build is signed with your keystore when `thot-mobile/keystore.properties` exists (see `keystore.properties.example`), otherwise with the debug key.

### Project layout

```text
thot-core/      domain: vault, files, Markdown parser, search, export, snapshots, finance, sync
thot-platform/  platform services (file chooser, capabilities)
thot-ui/        JavaFX: editor, renderer, screens, theme, translations
thot-desktop/   desktop launcher
thot-mobile/    GluonFX launcher and Android configuration
scripts/        fonts, icons and packaging
flatpak/        Flatpak manifest, desktop entry and metainfo
```

The base Java package is `app.thot`; the Android `applicationId` is `thot.notes`. Vault metadata live in `.thot/`, never inside the notes, and the search index is rebuilt from the files on restart.

## License

Thot is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. See [`LICENSE`](LICENSE). Thot comes with no warranty.

Copyright © 2026 the Thot authors.

The license covers the code. The name "Thot" and the logo identify the official app: if you publish a modified version, give it another name.

The libraries, fonts and icons Thot uses, with their licenses and copyright notices, are listed in [`THIRD-PARTY-NOTICES.md`](THIRD-PARTY-NOTICES.md).
