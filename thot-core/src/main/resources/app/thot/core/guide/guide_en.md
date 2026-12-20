# Thot guide

Welcome! This note explains Thot step by step, from the very beginning. You don't need any technical knowledge: follow the steps in order and try things as you read.

Two symbols appear throughout the guide:

- **📱 Phone**: what to tap in the Android app.
- **🖥️ Computer**: what to click or press in the desktop app.

When there is no symbol, the step is the same on both.

> [!tip] Tip
> This guide is a note like any other. You can edit it, use it for practice or delete it. If you delete it and want it back, go to **Settings → Advanced → Guide → Add the guide**.

## Contents

Tap a chapter to jump to it. To come back here, use the **↑** button that appears at the bottom right when you scroll a long note.

- [[#1. What Thot is and where your files are|1. What Thot is and where your files are]]
- [[#2. Getting around|2. Getting around]]
- [[#3. Notes: create, open, organize|3. Notes: create, open, organize]]
- [[#4. Writing|4. Writing]]
- [[#5. Markdown in practice|5. Markdown in practice]]
- [[#6. Linking notes|6. Linking notes]]
- [[#7. Images and attachments|7. Images and attachments]]
- [[#8. Searching|8. Searching]]
- [[#9. Versions: going back|9. Versions: going back]]
- [[#10. Exporting|10. Exporting]]
- [[#11. Finance|11. Finance]]
- [[#12. PIN protection|12. PIN protection]]
- [[#13. Settings|13. Settings]]
- [[#14. Syncing between your devices|14. Syncing between your devices]]
- [[#15. Computer only: shortcuts and extras|15. Computer only: shortcuts and extras]]
- [[#16. Using Thot with an AI|16. Using Thot with an AI]]
- [[#17. Common problems|17. Common problems]]

## 1. What Thot is and where your files are

### Words to know

- **Note**: a page you write on. Every note is a text file ending in `.md`.
- **Vault**: the folder that holds all your notes. Thot always works inside a vault.
- **Markdown**: a simple way to format text with a few symbols, for example `**bold**`. It's optional: plain text works too.

### Your files stay yours

- Notes are ordinary files in the vault folder. Any text editor can open them, even without Thot.
- Thot sends nothing over the internet and has no cloud.
- Saving is automatic: after every change, **Saved** appears at the top, under the title.

### Where the vault is

- **📱 Phone**: on first launch Thot shows the welcome screen. Tap **Create a vault** to make a new one, or **Open a folder** to use one you already have. If you keep the suggested location, the vault lives in the app's private storage and other apps (a sync app, for example) can't see it. If you want a visible folder, read chapter 13.
- **🖥️ Computer**: the vault is the folder you chose when you created or opened it.

To see the path: **Settings → Vault**.

## 2. Getting around

### 📱 Phone

At the bottom there is a bar with five buttons:

1. **Notes**: the list of your notes.
2. **Search**: search the whole vault.
3. **New**: create a new note (or a new transaction, if you use Finance).
4. **Finance**: income and expenses.
5. **Settings**: language, theme, vault and the rest.

The **Graph** opens from the icon at the top of the notes list.

To see the vault as a **tree** of folders, notes and other files, swipe from left to right on the **Notes** screen, or tap the **panel** icon next to **All**. Start a little inside the screen: from the very edge, Android takes it as the Back gesture. Tap a folder to open or close it, a note or a file to open it. To close the tree, swipe left, tap the panel icon again or press Back.

When you open a note the bar disappears to make room for the text. To go back, tap the **← arrow** at the top left.

### 🖥️ Computer

On the left there is a column with the same items: **Notes**, **Search**, **New**, **Finance**, and at the bottom **Graph** and **Settings**. You can also use the keyboard (chapter 15).

The **Tree** item opens, beside the notes list, the vault as a tree of folders, notes and other files.

## 3. Notes: create, open, organize

### Create a note

1. Tap **New** (📱 in the bottom bar, 🖥️ in the left column) or the **+** at the top of the notes list.
2. 📱 If a menu appears, choose **New note**.
3. A note called **Untitled note** opens. Start writing: the text saves by itself.

The first line starting with `# ` is the visible title. To change the file name use **Rename** (see below).

### Open a note

On the **Notes** screen, tap (or click) the note. The most recent notes are at the top.

### Organize with the tree

In the tree (see chapter 2) every row has the three dots **···**:

- **Folder**: **New subfolder**, **Colour**, **Rename**, **Delete**. For a folder in the root of the vault, tap the icon at the top right of the tree. If the folder holds notes, Thot asks twice.
- **Note**: **Rename**, **Move**, **Colour**, **Delete**, as in the notes list.
- **Other file** (image, PDF...): **Rename**, **Move**, **Delete**. When you rename or move it, links in the notes update by themselves. Before deleting, Thot warns you if a note uses that file.

What you delete goes to the vault's trash, the hidden folder `.thot/trash`. Files in the **Finance** folder have no dots: the Finance section manages them. An empty folder does not reach the other device when syncing, until you put a file in it.

### Find a note in the list

- Type in the **Search the vault** box at the top: the list filters as you type (title, folder, tags and text).
- Below it are the **All** and **Bookmarks** filters, and buttons for your most used tags (for example `#work`).

### A note's ··· menu

Every note has a **···** button. 🖥️ You can also right-click the note. It contains:

| Item | What it does |
| --- | --- |
| **Open** | Opens the note. |
| **Rename** | Changes the name. Thot updates the links that point to the note. |
| **Move** | Puts it in another folder. You can also create a **New folder**. |
| **Duplicate** | Makes a copy. |
| **Add to bookmarks** | Adds it to **Bookmarks** so you can find it quickly. |
| **Colour** | Chooses the colour of the note's dot (see below). |
| **Share** | 📱 Sends it to another app, as text or as PDF. |
| **Export** | Saves it as Markdown, HTML or PDF (chapter 10). |
| **Versions** | Shows earlier versions (chapter 9). |
| **Delete** | Moves it to the vault trash. |

The same menu is also inside an open note, under the **···** at the top right.

### Giving notes and folders a colour

Every note has a coloured dot in the list, and it usually takes the colour of its folder. To choose it yourself, open **···** and tap **Colour** (also on a folder's menu in the tree): pick from **Blue**, **Terracotta**, **Ochre**, **Mauve**, **Green** and **Sand**, or **No colour**. If a note or folder has a colour you picked, **Automatic** also appears, which makes it follow its folder again. Colours are saved in the `.thot-colors.yml` file in the vault and reach your other devices with sync.

> [!note] Folders
> Folders can only be created from **Move → New folder**. The list always shows all notes together, most recent first.

> [!warning] Moving does not update links
> **Rename** updates the links to the note, **Move** does not. After moving a note, check the links that pointed to it.

### 📱 Share with other apps

**From Thot to another app.** Open **··· → Share** and choose:

- **As text**: the note arrives clean, without the Markdown symbols, ready to read in a chat or an email. Tasks stay as boxes, ticked or not.
- **As PDF**: the formatted note, with its images.

Then choose the app: WhatsApp, Telegram, email, Quick Share... Finance summaries (chapter 11) are always left out.

**From another app to Thot.** In any app, share a text, a link, a photo or a PDF and choose **Thot**. In the **Add to…** box:

- **New note**: creates a note with what you shared.
- **Existing note**: choose the note and the content is added at the end.

Links become clickable and photos go to the attachments folder, already placed in the note. It works even when Thot is closed; if you have a PIN, Thot asks for it first.

### The trash

**Delete** doesn't really erase the note: it moves it to the hidden `.thot/trash` folder inside the vault, in a subfolder named with the date and time. Thot has no restore button (yet): to get a note back, move the file back into the vault folder with a file manager.

## 4. Writing

### Reading and writing in the same note

There are no modes to switch: the note is always laid out, with headings, tables, images and checkboxes, and you write straight into it. Tap a link, a tag, a checkbox or an image and Thot does what you expect; tap the text and write.

In long notes, when you scroll down a **↑** button appears at the bottom right: tap it to jump straight back to the top.

### Writing without seeing the symbols

The note already looks finished while you write, on phone and computer: you never see symbols like `**`, `#` or `|`, not even where the cursor is. Just write, and the text is formatted as you type:

- Press **Bold** (or type `**word**`) and what you write next comes out bold. For headings and lists you can also type `# `, `- ` or `1. ` followed by a space at the start of a line.
- The cursor moves one letter at a time: hidden symbols never stop it and can't be deleted by mistake. **Backspace** at the start of a heading, a list item or a quote removes the sign first and keeps the text.
- Some parts are edited right inside their box (callouts and code). Others you tap and a panel or box opens: tables, images, formulas, footnotes and horizontal lines (chapter 5).
- A sign you haven't closed yet (for example `**hello` without the closing `**`) stays visible as plain text until you close it.

### Write the whole note as text

If you'd rather see the whole note with its Markdown symbols, open **··· → Edit as text**. It's handy for reworking a table or the properties in one go. To go back to the formatted note: **··· → Show the formatted note**.

### Undo and redo

**Undo** and **Redo** (in the bar; 🖥️ also Ctrl+Z and Ctrl+Shift+Z) go back or forward one action at a time: a word typed, a table confirmed, a block removed. If you remove a table or an image by mistake, **Undo** brings it back.

### Find a word in the note

Open **··· → Find in note** and type the word. You see how many times it appears (for example **2 of 5**); the **Previous** and **Next** arrows take you from one to the next.

### Saving and counting

- Saving is automatic, half a second after you stop typing.
- Under the title you see **Saving…**, then **Saved**. If an error appears, tap **Retry**.
- At the bottom you see the number of **words** and **characters**.

### The formatting bar

In Write mode, the icon bar has these buttons, from the left:

1. **Undo** and **Redo**
2. **Bold**, **Italic**, **Heading**
3. **Task** (checkbox), **List**, **Quote**, **Code**, **Link**, **Wikilink**
4. **Table**, **Formula**, **Callout**, **Attachment**, **Emoji** (🖥️ computer only)

The style buttons (**Bold**, **Italic**, **Heading**, **Task**, **List**, **Quote**, **Code**, **Callout**...) light up when the spot you are at is already in that style, and you turn them off by tapping again: like a switch. Typical use: select a word, then tap **Bold**; to remove it, tap again. With nothing selected, inside a word the style applies to that word; otherwise it switches on and applies to what you write next.

**Table**, **Formula** and **Attachment** insert their block on lines of its own.

Differences:

- **📱 Phone**: for emoji use the phone keyboard. **Wikilink** inserts `[[]]`: as you type the name, Thot suggests notes to link.
- **🖥️ Computer**: **Emoji** opens a window with categories and search. **Wikilink** shows the list of notes to choose from.

Typing `[[` by hand also makes Thot suggest notes to link, on phone and computer.

### Automatic lists

If you press **Enter** at the end of a list item, Thot continues the list for you (numbered lists and checkboxes too). Press **Enter** on an empty item to leave the list. 🖥️ **Tab** and **Shift+Tab** increase or decrease the indent. The same goes for quotes and callouts: **Enter** on an empty line leaves them.

### Copy and paste

- **📱 Phone**: press and hold on a word. The phone's menu appears with **Cut**, **Copy**, **Paste** and **Select all**. Drag the handles to widen the selection.
- **🖥️ Computer**: Ctrl+C, Ctrl+X, Ctrl+V, or right-click.

When you copy, the hidden symbols come along with the text: pasting into another note (or another Markdown program) keeps the formatting.

### Computer only

- Type `/` at the start of a line: a menu appears to insert headings, tables, callouts and more.
- Type `:smile:` and press Space: it becomes 😀 (turn it on in **Settings → Editor → Emoji shortcodes**).
- You can paste an image with Ctrl+V or drag a file into the note.

## 5. Markdown in practice

Here is what you can write in a note and how it looks. In the note you only see the result; under each item is the text Thot writes in the file, useful if you ever open the note with another program. If you want to try it by hand, copy the examples into a note with **··· → Edit as text**, then go back to the formatted note.

> [!note] The file stays Markdown
> Even though you don't see the symbols, the note is always a plain Markdown file (`.md`): no special formats, and you can open it with any text program.

### Text

With **Bold**, **Italic** and **Heading** in the bar, or by typing the signs yourself, which hide as soon as you close them. In the file:

```markdown
# Big heading
## Medium heading
### Small heading

**bold**
*italic*
~~strikethrough~~
`code`
```

### Lists and tasks

From the bar (**List**, **Task**) or by typing `- `, `1. ` or `- [ ] ` at the start of the line. In the file:

```markdown
- one item
- another item
  - an indented item

1. first
2. second

- [ ] something to do
- [x] something done
```

You tick the boxes with a tap: the note saves by itself.

### Dates and reminders

A task can have a **due date** and a **reminder**. Put the cursor on the task's line and tap **Date** in the formatting bar (the calendar icon: it shows only on lines with a box). **Date and reminder** opens:

1. Under **Due**, pick **Today**, **Tomorrow**, **In a week** or a day on the calendar.
2. To be reminded, turn on **Reminder** and pick the day and the time (**9:00**, **18:00** or a time you type).
3. Tap **Done**. **Remove** clears the due date and the reminder.

In the note the date becomes a chip, for example **Dec 20 · 9:00**, with a bell when there is a reminder; it turns red when the due date has passed and the task is not done. Tap the chip to change it. **Done** stays off while the reminder's time has already passed.

In the file the date is written like this, as other Markdown apps do:

```markdown
- [ ] Pay the rent 📅 2026-12-20 ⏰ 2026-12-20 09:00
```

📱 On the phone the reminder arrives as a notification, even with Thot closed, give or take a few minutes. The first time, Android asks for permission: if you refuse, you turn notifications back on in Android's settings. Tap the notification to open the note. A reminder due while the phone is off does not arrive later.

🖥️ On the computer there are no notifications: the dates show in the note and on the Tasks page.

### The Tasks page

At the top of the **Notes** list there is the **Tasks** row, with how many tasks are overdue and how many are due today. Tap it to see the open tasks of every note, grouped as **Overdue**, **Today**, **Upcoming** and **No date**. Tap the box to tick it (it saves in the note), tap the text to open the note at that line. **Show done** also shows the ones already done.

At the top of the page there is the **week**: under each day, a dot for each task (red when overdue) and a ring when there is a daily note. Swipe the week sideways to move to the others. Tap a day to see only **Overdue** and that day, with its **Daily note** at the top (if there is none yet, **Create the daily note** makes it). **Today**, or another tap on the same day, brings back the full list. Tap the month's name to see the whole month and pick a day from there.

### Tables

A table already looks laid out and never shows the `|` symbols. To edit it:

1. Tap (🖥️ click) the table. For a new one, use **Table** in the bar: it starts empty, with 2 columns and 2 rows.
2. The **Table** panel opens (📱 full screen, 🖥️ in a window): write in each cell, in bold, italic, code or with a link if you like. The first row is the header.
3. With the buttons you add or delete rows and columns (**Add row**, **Add column**, **Delete row**, **Delete column**), move them (**Move up**, **Move down**) and choose the alignment (**Align column**).
4. **Done** writes the table into the note; **Cancel** leaves the note as it was. **Delete table** removes it from the note, after a confirmation. 📱 **Back** also confirms, like **Done**.

If you change nothing, the note is not touched. In the file:

```markdown
| Name | Quantity |
| --- | ---: |
| Apples | 3 |
| Pears | 5 |
```

### Links and quotes

A link shows only its text.

- 📱 Tap it: a menu appears with **Open link**, **Edit link** and **Remove link**.
- 🖥️ **Ctrl+click** opens the link; **right-click** shows the same menu.

Quotes are made with **Quote** or by typing `> ` at the start of the line. In the file:

```markdown
[Example site](https://example.com)

> A quote.
```

### Callouts (colored boxes)

A callout is a colored box with an icon and a title. You insert it with **Callout** and write inside it like anywhere else. Tap (🖥️ click) the icon or the title to change its type or to **Remove callout** (the text stays). In the file:

```markdown
> [!tip] A tip
> The text of the box.
```

Instead of `tip` you can use: `note`, `info`, `warning`, `danger`, `success`, `question`, `quote`, `example`, `bug`.

### Formulas

A formula already looks typeset. Tap (🖥️ click) it: a **Formula** box opens with its text. If you empty it and confirm, the formula is removed. In the file:

```markdown
In the text: $E = mc^2$

$$ \int_0^1 x^2 \, dx = \frac{1}{3} $$
```

Write a `$$ … $$` formula on a single line.

### Code

A code block is a box you write in directly, in a fixed-width font. At its top right is the label with the language (**Language**): tap (🖥️ click) it to change it. To leave the block, use the down arrow or tap below the block. In the file:

````markdown
```python
print("hello")
```
````

The code block has a **Copy code** button.

### Footnotes

Tap (🖥️ click) the footnote: a **Footnote** box opens with its text. If you empty it and confirm, the footnote is removed. In the file:

```markdown
A sentence with a footnote.[^1]

[^1]: The footnote text.
```

### Horizontal lines

A horizontal line separates two parts of the note. To remove it:

- **📱 Phone**: tap the line. The **Horizontal line** sheet appears with **Remove the line**.
- **🖥️ Computer**: click the line to select it, then press **Delete** or **Backspace**.

In the file it is a line with `---`.

## 6. Linking notes

This is the most useful part of Thot: linked notes become a network.

### Create a link

Write the name of another note between double square brackets:

```markdown
[[Shopping list]]
[[Shopping list|my list]]
[[Shopping list#Fruit]]
```

The second line shows different text ("my list"), the third opens the "Fruit" section directly.

Tap the link and choose **Open link** to open the note. If the note doesn't exist, Thot asks whether to create it: tap **Create note** and the note is created right away.

### Tags

Write `#` followed by a word, for example `#work` or `#home/bills` (a tag inside another tag). Tap a tag to see every note that uses it.

### The Information panel

- **📱 Phone**: inside a note, **··· → Information panel**.
- **🖥️ Computer**: the **(i)** button at the top, or **Ctrl+Shift+I**.

It contains:

- **Outline**: the note's headings. Tap one to jump to it.
- **Backlinks**: the notes that link here. **Unlinked mention** marks notes that mention the title without linking it.
- **Out**: the notes this one links to.
- **Fields**: the note's properties (for example `status: draft`). Tap **Add property**, type the **Key**, then the **Value**. The properties are not shown in the note: at the top there is a thin row, **Properties · 2** (the number changes), which opens this tab when tapped.
- **Tags**: the note's tags.

### The graph

The **Graph** draws notes as dots and links as lines.

1. Open the graph: 📱 the graph icon at the top of the notes list; 🖥️ **Graph** in the left column.
2. **Global** shows the whole vault, **Local** only the notes near the one you were reading.
3. Pinch to zoom (🖥️ mouse wheel) and drag to move around. **Fit** brings everything back into view.
4. Tap a dot to open the note.

## 7. Images and attachments

### Add an attachment

1. Open the note in **Write** mode and put the cursor where you want the attachment. The image goes on a line of its own.
2. Tap **Attachment** in the bar.
3. **📱 Phone**: choose **Image** or **Document**, then the file. **Attachment added** appears.
   **🖥️ Computer**: choose the file in the window. You can also drag it into the note or paste an image with Ctrl+V.

Thot copies the file into the vault's attachments folder (**Allegati** by default) and writes the link in the note, for example `![[Allegati/photo.jpg]]`.

> [!tip] Photos too large?
> 📱 **Settings → Editor → Keep original photos**: when it's off, Thot saves photos in a lighter version.

### Viewing images

- Tap (🖥️ click) an image to see it full screen, with **Zoom in**, **Zoom out** and **Fit to window**.
- To take it out of the note, choose **Remove from note** in the viewer and confirm. The file stays in the vault; **Undo** puts it back in the note.
- Press and hold (🖥️ right-click) an image to change its size: **Small**, **Medium**, **Large**, **Full width**.
- Documents (a PDF, for example) appear as a box: tap it to open them in another app.

## 8. Searching

1. Open **Search** (📱 bottom bar; 🖥️ left column or **Ctrl+F**).
2. Type one or more words: Thot finds the notes that contain all of them. Results appear as you type.
3. Tap a result to open it.

Advanced searches:

| Type | Finds |
| --- | --- |
| `tag:work` | notes with the `#work` tag (and tags inside it, like `#work/clients`) |
| `path:projects` | notes in the "projects" folder |
| `file:shopping` | notes with "shopping" in the title or file name |
| `"exact phrase"` | that exact phrase (use straight quotes `"`) |
| `-draft` | leaves out notes with the word "draft" |

You can combine them: `tag:work "meeting" -old`.

Search also finds **Finance** transactions, listed after the notes: by description, notes, category, account, tag, date (`26/10/2026`, or `2026-10` for a month) and amount. `12.50` finds that exact amount, `12` any amount of 12 and some cents. Tap a transaction to open it in Finance. The advanced searches above only apply to notes.

## 9. Versions: going back

Thot automatically keeps earlier versions of every note while you edit it, and always before renaming or deleting it.

To recover a version:

1. Open the note's **···** menu and choose **Versions**.
2. Tap the version you want (they are sorted by date).
3. Confirm with **Restore**. The current version is kept in the history anyway.

You can choose how many versions to keep in **Settings → Advanced → Automatic snapshots** (then tap **Save**).

## 10. Exporting

1. Open the note's **···** menu and choose **Export**.
2. Choose the format: **Markdown file**, **HTML page** or **PDF document**.

Where the file goes:

- **📱 Phone**: into the phone's **Documents/Thot/Esportazioni** folder. A PDF opens right away in another app, from which you can share it. For Markdown and HTML the text is also copied to the clipboard.
- **🖥️ Computer**: Thot asks where to save the file.

## 11. Finance

Finance is for recording income and expenses and seeing where the money goes. The data stays in the vault, in the **Finanze** folder.

### Open Finance

📱 **Finance** in the bottom bar; 🖥️ **Finance** in the left column. If you don't see it, turn it on in **Settings → Privacy and security → Finance → Show the section**.

### Add an expense or income

1. Tap **+** at the top (📱 or **New → New transaction**).
2. Choose **Expense** or **Income**.
3. Enter the **Amount**. 📱 A keypad appears: use the comma key **,** for cents and tap **Done**.
4. Choose the **Category** and the **Account** (at first there is **Cash**).
5. Optionally, write a **Description** (for example "Market shopping").
6. Tap **Save**.

> [!note] The date
> There is no date field. A new transaction gets today's date. To record one in another month, first go to that month with the ← → arrows: the transaction gets the same day in that month.

To edit, duplicate or delete a transaction, tap it in the list.

### Reading the numbers

- The **←** and **→** arrows change the month. **Year** shows the yearly summary.
- At the top: **Income**, **Expenses** and **Month balance**.
- Below: the **Savings rate**, the comparison with last month and last year, and the **Daily expenses** and **Expenses by category** charts.

### The Manage menu (···)

| Item | What it does |
| --- | --- |
| **Accounts** | Add, rename or archive accounts (cash, bank, card…). |
| **Categories** | Add, rename or archive categories. |
| **Set budget** | A spending limit for the month, in total or per category. It shows as a progress bar. |
| **Recurrences** | Expenses that repeat by themselves (rent, subscriptions): choose frequency, amount, description and category. |
| **Import CSV/TSV** | Import your bank's transactions (see below). |
| **Export** | Saves the month or the year as CSV. 🖥️ Also as PDF. |
| **Categorization rules** | "If the description contains *Tesco*, use the category *Groceries*". Applies to imports. |
| **Backups** | **Create backup** of your Finance data and, if needed, **Restore**. |

### Import your bank's transactions

1. Download the list of transactions from your bank as a CSV file.
2. In Finance open **··· → Import CSV/TSV**.
   📱 Paste the file's content into the box and tap **Import**.
   🖥️ Choose the file.
3. Pick which column holds the **date**, the **amount** and the **description**.
4. Choose the **Destination account** and the **Default category**.
5. Check the **Preview**: Thot flags transactions that are already there and doesn't import them twice.
6. Tap **Import**.

Negative amounts become expenses.

### Link an expense to a note

1. Tap the transaction and choose **Link note**.
2. Thot creates a note with the summary (type, amount, date and category) and opens it. There you can add details, a photo of the receipt, and so on.
3. The note shows a box with **Open in Finance** to go back to the transaction.

### Summaries inside a note

You can show Finance inside any note. Write:

````markdown
```thot-finance
month: 2026-10
view: riepilogo
```
````

The `view` values are written in Italian: `riepilogo` (summary), `categorie` (by category), `transazioni` (transactions), `budget`, `anno` (year). The box appears in the note in place of the text.

## 12. PIN protection

You can stop other people from opening Thot on your device.

1. Go to **Settings → Privacy and security → PIN lock**.
2. Tap **Set PIN** and choose a PIN of 4–12 digits.
3. In **Auto-lock**, choose after how many minutes of inactivity Thot locks.
4. 📱 If your phone supports it, turn on **Use biometrics to unlock** (fingerprint or face).

To lock right away: **Lock now** (🖥️ or **Ctrl+L**).

> [!warning] Important
> - The PIN **cannot be recovered**. If you forget it, you will have to remove it from Thot's settings file.
> - The PIN protects the app, but it **does not encrypt** the vault files: anyone with access to the folder can read them.

## 13. Settings

📱 **Settings** in the bottom bar. 🖥️ **Settings** in the column, or **Ctrl+,**. At the top there is a **Search settings** box.

### Vault

- **Folder**: the vault's path and the buttons to open or create another one.
- **Name**: the vault's name. After a change, tap **Save** next to the field.

### Appearance

- **Theme**: **System** (follows the device), **Dark** or **Light**.
- **Language**: **Italiano** or **English**. Close and reopen Thot to apply it.
- **Reduce motion**: fewer animations.

### Editor

- **Typeface**: **Sans**, **Serif** or **Mono**.
- **Text size**: move the slider.

### Advanced

- **Guide**: **Add the guide** writes this guide again in the current language. If one is already there, the old one goes to the vault trash.
- **Attachments folder**, **Daily notes folder**, **Templates folder**: the names of the folders Thot uses. After a change, tap **Save**.
- **Automatic snapshots**: the versions (chapter 9).
- **Search index**: if search doesn't find notes you just added from outside Thot, tap **Rebuild index**.

### About

Thot's version and the links to **Terms**, **License** and **Privacy**, which open on Thot's website.

### Use a visible or synced folder

Thot can sync by itself (see [[#14. Syncing between your devices|Syncing]]). The vault is still an ordinary folder, though: if you prefer you can keep it in a synced folder (Syncthing, Google Drive, iCloud Drive…) and open it on several devices.

- **🖥️ Computer**: create the vault inside the synced folder, or open it with **Open existing vault**.
- **📱 Phone**:
  1. **Settings → Vault → New vault** (or **Open existing vault**), and choose a folder in the phone's storage, for example **Documents**.
  2. If Thot asks, tap **Open settings** and turn on **All files access** for Thot, then go back to the app.

If a file changes outside Thot while you are editing it, the warning **The file was changed outside Thot.** appears. Choose **Keep my changes** or **Reload from file**.

## 14. Syncing between your devices

Thot can keep a vault the same on a phone and a computer. There is no cloud and no account: files travel encrypted, only between your devices.

> [!warning] The first time needs the same Wi-Fi
> Linking with the code and the first sync only work with both devices on the same Wi-Fi (the phone's hotspot is fine too). After that, for a phone and a Linux computer, being nearby is enough.

### Link two devices

You do this once, with Thot open on both.

1. On the first device open **Settings → Sync → Link a device → Show a code**.
2. On the second open **Settings → Sync → Link a device → Enter a code**, type the code and tap **Link**.

The code lasts 5 minutes.

### The first sync

On the same Wi-Fi, tap **Sync** next to the linked device. If the two vaults already have different content, Thot asks first whether to merge them. From then on that vault is the same on both devices.

### After that: by itself

With **Automatic sync** on, changes travel by themselves while the devices see each other, usually in under a minute. If the same note changes on both, Thot loses no version: it keeps a copy with **conflict** in its name. A deleted note goes to the trash on the other device too.

Thot only syncs the open vault, and only if it has already been synced with that device: another vault stays untouched.

### Without a common Wi-Fi

This works between an Android phone and a Linux computer, after the first sync. With **Also without a common Wi-Fi** on, on the computer:

- The computer asks the phone over Bluetooth whether there is something to exchange.
- If there is, it joins a temporary network the phone creates, syncs, and returns to its own network by itself.
- The computer has no internet for those seconds. With nothing to exchange, it doesn't move.

Bluetooth must be on on both. On Windows and Mac the same Wi-Fi is needed for now.

### 📱 With Thot closed on the phone

Normally Thot only syncs while open. If you turn on **Settings → Sync → Also with Thot closed**, the phone keeps doing it while closed and after a restart.

- Thot must stay open on the other device.
- Android shows a permanent notification, and the battery runs down faster.
- A force stop from Android's settings stops everything until you open Thot again.

## 15. Computer only: shortcuts and extras

### Keyboard shortcuts

On a Mac use **Cmd** instead of **Ctrl**.

| Keys | Action |
| --- | --- |
| Ctrl+N | New note |
| Ctrl+S | Save now |
| Ctrl+B / Ctrl+I | Bold / Italic |
| Ctrl+K | Insert a link |
| Ctrl+Z / Ctrl+Shift+Z | Undo / Redo |
| Ctrl+F | Search |
| Ctrl+O | Quick switcher: open or create a note by typing its name |
| Ctrl+P | Command palette |
| Ctrl+Shift+I | Information panel |
| Ctrl+, | Settings |
| Ctrl+L | Lock (if you have a PIN) |
| Ctrl+1 / 2 / 3 | Notes / Search / Graph |
| Esc | Closes the open window |

### Command palette and today's note

Press **Ctrl+P** and type a command, for example **Today's note**: Thot opens (or creates) the note for today in the daily notes folder (**Note giornaliere** by default).

### Templates

If you create a note called **Note** in the templates folder (**Modelli** by default), every new note starts from that text. A note called **Giornaliera** does the same for today's note. In templates you can write `{{title}}` (the title) and `{{date}}` (today's date).

## 16. Using Thot with an AI

Thot notes are plain Markdown text, so an AI assistant such as Claude, ChatGPT or DeepSeek understands them as they are. Thot has no AI inside and sends nothing on its own: you choose which note to share and with whom.

### Send a note to the AI

- **📱 Phone**: open the note's **···** menu, tap **Share → As text** and choose the AI's app.
- **🖥️ Computer**: in **Write** select all the text (**Ctrl+A**), copy it and paste it into the AI's chat.

### What to ask

Write your request below the pasted note. A few examples to copy:

```text
Tidy up this note: clearer headings, lists and paragraphs, without changing its meaning. Reply with the note in Markdown only.

I also have these notes: Shopping list, Recipes, Trip to Rome. Where it makes sense, add links written as [[Note name]]. Don't invent notes that don't exist.

Suggest 3 to 5 tags for this note, written with a hash sign in front.

Summarize this note in five points.

Find the things to do in this note and write them as tasks: - [ ] thing to do
```

For links, give the AI the titles of the notes you already have: you find them in the note list or in the Information panel (chapter 6). Always ask for the answer in Markdown, so it stays formatted in Thot.

### Bring the answer back into Thot

- **📱 Phone**: in the AI's app share the answer and choose **Thot**. In the **Add to…** box tap **New note**, or **Existing note** to add it at the end of a note.
- **🖥️ Computer**: copy the answer and paste it into the note.

If you replace a note's text and then change your mind, get the earlier version back from **··· → Versions** (see [[#9. Versions: going back|Versions]]).

### 🖥️ Let the AI work directly on the vault

Some computer apps (for example Claude Desktop, Claude Code or Cursor) can open a folder and edit its files. The vault is an ordinary folder, so you can let them work directly on your notes. First, though:

1. Make a copy of the vault folder.
2. Remember that a name changed outside Thot does **not** update links: ask the AI to also fix the `[[ ]]` that point to the note.
3. If the AI edits a note you have open, the warning **The file was changed outside Thot.** appears: choose **Reload from file** to see its changes.

> [!warning] Privacy
> What you share is sent to the AI's service. Don't share your finances or the notes you protect with the PIN.

## 17. Common problems

**I can't see the keyboard on my phone.**
Tap the spot in the text where you want to write.

**I can't find a note.**
Use **Search** with a word it contains. If you deleted it, it's in the vault's `.thot/trash` folder (chapter 3).

**I messed up a note.**
Open **··· → Versions** and restore an earlier version (chapter 9).

**A link doesn't work anymore.**
The note may have been moved: **Move** doesn't update links. Fix the name between `[[ ]]`.

**The app is in Italian.**
**Impostazioni → Aspetto → Lingua → English**, then close and reopen Thot.

**I forgot my PIN.**
The PIN can't be recovered: it has to be removed from Thot's settings file (chapter 12).

**A table or block won't let me edit it as I want.**
If **The table changed meanwhile: changes not saved** (or **The block changed meanwhile**) appears, the note changed while the panel was open, for example after a sync: reopen the block and make the change again. To rework everything by hand, open **··· → Edit as text**.

**Where are my files, physically?**
**Settings → Vault** shows the path. 📱 **Open folder** shows the list of files.

Happy writing!
