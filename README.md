# Nanote

**Modern handwritten notes & PDF annotation for Android.**

Nanote is a fast, offline-first note-taking app with a natural-pressure ink
engine, PDF import and annotation, and one-tap export — inspired by the best
writing apps like Notewise.

![Platform](https://img.shields.io/badge/platform-Android-3DDC84)
![Language](https://img.shields.io/badge/language-Kotlin-7F52FF)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4)
![License](https://img.shields.io/badge/license-MIT-blue)

## Features

- **Natural handwriting** — pressure-sensitive ink with Catmull-Rom smoothing,
  palm rejection and a dedicated stylus mode.
- **Pens & highlighters** — color palettes, live size control, translucent
  marker strokes.
- **Shapes** — line, rectangle, circle and arrow tools with live preview.
- **Text & images** — insert typed text boxes and photos anywhere on the page.
- **Lasso select** — freehand selection, move and delete of any content.
- **PDF import & annotation** — open any PDF, write on it with ink, keep the
  original vector quality on export.
- **Page templates** — blank, lined, grid and dotted papers.
- **Organize** — notebooks, folders, favorites, full-text title search, sorting.
- **Export** — share as flattened PDF (vector for notes, overlay-stamped for
  imported PDFs), export pages as PNG, or save to any location.
- **Autosave** — every stroke is persisted automatically.
- **Dark mode + Material You** — full dynamic color support on Android 12+.
- **Bilingual** — English and Arabic interface with an in-app language switcher.
- **Translation engine** — select any text (typed, PDF, OCR or recognized
  handwriting) and translate it in a floating window: fully on-device via
  ML Kit (offline language packs) or via MyMemory / LibreTranslate / DeepL /
  Microsoft Translator. Medical terminology mode, personal dictionary and an
  optional local history included.

## PDF engine strategy (why it is stable)

Nanote deliberately builds on the most battle-tested engines available:

| Task | Engine | Why |
|------|--------|-----|
| Rendering PDFs | `android.graphics.pdf.PdfRenderer` (platform) | Maintained by Google inside the OS; zero native dependencies. |
| Exporting notes | `android.graphics.pdf.PdfDocument` (platform) | Produces true vector PDFs via Skia. |
| Annotating PDFs | [PDFBox-Android](https://github.com/TomRoush/PdfBox-Android) 2.0.27 | Apache-2.0 port of Apache PDFBox; stamps ink overlays without touching the original page content. |

## Tech stack

- **Kotlin 2.0** + **Jetpack Compose** (BOM 2024.12) + Material 3
- **Hilt** dependency injection
- **Room** database (notebooks / folders / pages metadata)
- **DataStore** preferences
- **kotlinx.serialization** for the stroke file format
- Clean MVVM: `domain` / `data` / `ui` layers

## Building

Requirements:

- JDK 17+
- Android SDK with `platforms;android-35` and `build-tools;35.0.0`

```bash
./gradlew assembleDebug
# APK at app/build/outputs/apk/debug/app-debug.apk
```

Release build (signs with `keystore.properties` when present, otherwise falls
back to debug signing so the artifact remains installable):

```bash
./gradlew assembleRelease
```

## Project structure

```
app/src/main/java/com/nanote/app/
├── domain/        # models: strokes, texts, images, tools
├── data/          # Room, NoteStore (JSON files), DataStore, repository
├── ink/           # ink geometry + page painter (Picture cache)
├── pdf/           # PdfRenderManager + PdfOps (import/export)
├── ui/
│   ├── library/   # notebook grid, folders, dialogs
│   ├── editor/    # canvas, gestures, tools, undo/redo
│   ├── settings/  # theme, writing preferences
│   ├── theme/     # Nanote blue Material 3 scheme
│   └── nav/       # navigation host
└── util/          # share helpers, palettes
```

## Roadmap

See [docs/ROADMAP.md](docs/ROADMAP.md) for the engineering roadmap and lessons
learned during development.

## License

MIT

---

## v1.1.0 — Blue Edition

### Fixed
- **Ink coordinate fix**: strokes now land exactly under the pen tip on every page.
  Previously ink was shifted down by the page offset and became invisible on later
  PDF pages (clipped outside the page picture).

### Editor
- New **floating toolbar** (Notewise-style) with navigation, writing, selection,
  insert and "more tools" groups.
- **4 pen engines**: Ballpoint, Fountain, Pencil, Brush — each with its own
  pressure response and rendering.
- Floating settings panels with live stroke preview: pen type, colors, custom
  color picker, favorite colors, width presets, pen presets (persisted).
- Highlighter opacity control; **stroke eraser** and **precise eraser** (cuts
  only the touched segment, fully undoable).
- Toolbar customization: long-press drag reorder, add/remove tools, reset — saved
  across sessions.
- Hand (pan) tool, zoom in/out, fit width.

### Home
- Complete redesign with the new blue identity, bottom navigation
  (navigation rail on tablets), welcome section, create menu.
- **Real first-page thumbnails** on note cards.
- Grid/List views, folders with file counts, live search with clear button.
- Long-press context menu: open / rename / duplicate / move to folder /
  favorite / share as PDF / delete.
- Redesigned empty states with call-to-action buttons.

---

## v2.1.0 — NaNote Learning Engine

**Offline MCQ & flashcard generation** from lectures, PDFs, DOCX/PPTX/TXT files, NaNote notebooks (text boxes + handwriting OCR) and selected text — a purely rule-based local engine (no AI service, no internet, no account).

- **Sources**: PDF (real text layer, per-page; on-device OCR for scanned files), DOCX & PPTX (zip+XML extraction, no dependencies), TXT, NaNote notebooks, pasted/selected text.
- **Information extraction** (EN + AR patterns): definitions, causes, risk factors, symptoms, signs, complications, diagnosis, investigations, treatment, mechanisms, classifications, types, comparisons, characteristics, numeric values, stages, steps, exceptions, contraindications.
- **Question kinds**: MCQ (definition/cause/features/complications/investigation/treatment/classification/comparison/numeric/mechanism), EXCEPT, True/False (with provably-wrong variants), Fill-in-the-blank, Short answer (self-graded), Matching (classification members ↔ definitions) and source-grounded clinical scenarios.
- **Distractor generator**: same-category dictionary terms and same-type facts from other concepts, banned when co-mentioned with the concept; numeric questions use format-preserving perturbations. No question is created without 3 trustworthy distractors.
- **Flashcards**: 13 type-aware bilingual templates, one card per atomic fact.
- **Quality engine**: 0–100 score per item (auto-accept ≥ 60, "needs review" flag below), duplicate prevention (fact-hash + Jaccard/trigram/Levenshtein similarity), difficulty classification by mental operations (easy/medium/hard).
- **Source traceability**: every question/card keeps file name, page number and the original sentence.
- **Spaced repetition**: SM-2 scheduler (Again/Hard/Good/Easy) with interval previews, mastery/due/difficult stats.
- **Practice mode**: instant-feedback or exam mode, optional timer, per-question explanation + source, score summary, wrong-answer review, retake.
- **In-app self-test** (Study → ⚡): 68 checks over the bundled EN/AR/table/messy/duplicate/incomplete corpus — currently **7/7 cases, 68/68 checks passing** in ~2.7 s / 16 MB.
- Embedded medical dictionary (~380 terms, 9 domains, Arabic aliases), TF-IDF concept ranking, fully RTL/LTR aware. Room migration 5→6 (new `study_decks` / `study_cards` / `study_attempts` tables).

## v2.0.1 — Quality Audit Release

### Fixed
- **Edited originals are now translated**: corrections typed into the popup's
  original field (e.g. OCR fixes) were ignored by re-translate/swap; every
  path now uses the edited text.
- **Privacy gate without holes**: changing the language or swapping directions
  could send text to an online provider without the configured confirmation;
  every translation path now goes through the gate.
- **The personal dictionary actually works**: terms are protected with
  placeholders *before* translation and restored to the user's preferred
  form afterwards (the previous post-hoc replacement usually failed because
  the provider had already translated the term).
- **"Show original terms" implemented** (medical mode): a real glossary of the
  matched dictionary terms is appended ("Hypertension — ارتفاع ضغط الدم").
- **Long text with MyMemory**: automatic chunking on sentence/word boundaries
  (~4 500 chars per request) instead of an error at 500.
- **RTL text direction**: Arabic/Persian/Urdu results are right-aligned even
  when the UI is English; icons mirror with the layout direction.
- **Readable provider names** everywhere (popup footer, history) instead of
  raw enum ids; language pickers only offer languages the selected provider
  actually supports (capability-honest in both popup and settings).
- **Insert-into-note scrolls to the inserted text box** via the animated page
  jump, so it is immediately visible.
- **Locale reset**: switching back to "System" language no longer leaves a
  forced Arabic default in libraries reading `Locale.getDefault()`.
- **DeepL request** no longer carries a stray empty `auth_key` parameter.
- **ML Kit capability probe** closes its throw-away translator (native
  resource leak) and history export shares the whole log as text.

### Changed
- **APK 41% smaller** (54 MB vs 91 MB): x86 / x86_64 emulator-only ABIs
  removed — all physical Android devices (arm64 + armeabi-v7a) remain covered.

---

## v2.0.0 — Translation Engine, Arabic Language, Library Cleanup

### NaNote Translation Engine (new)
- **Multi-provider engine** behind one unified provider contract: fully
  **on-device ML Kit** translation (offline language packs, text never leaves
  the device), **MyMemory** (free keyless quota via the official API),
  **LibreTranslate** (any instance URL + optional key), **DeepL** and
  **Microsoft Translator** (user API keys stored encrypted on the device —
  never in the app code or repository).
- **Select & Translate**: the Translate action in every selection context bar
  (text boxes, PDF text selection, lasso selections) now opens the in-app
  floating window instead of an external app.
- **Floating translation window** above the document: original + translation,
  source/target language pickers with swap, copy, re-translate, listen
  (device TTS when available), share, and **insert into the note as an
  editable text box**. Draggable everywhere, resizable on tablets.
- **Handwriting translation**: lasso handwriting is first recognized by the
  on-device OCR engine, the recognized text appears editable in the window,
  then translates.
- **Auto language detection** (on-device identification with a script-ratio
  fallback) across 15 languages: Arabic, English, French, German, Spanish,
  Italian, Portuguese, Turkish, Persian, Russian, Chinese, Japanese, Korean,
  Hindi, Urdu. Languages are only offered for providers that actually support
  them (e.g. DeepL never offers Turkish/Persian/Hindi/Urdu).
- **Medical & scientific mode**: drug names, doses, units and ~35 common
  medical abbreviations (mg, BP, MI, CHF…) are protected from being mangled,
  and personal-dictionary terms are forced to the user's preferred
  translations. Clearly disclaimed as not clinically validated.
- **Personal dictionary** with add/edit/delete, import (`term = translation |
  note`) and export.
- **Translation history** (optional, privacy-respecting): search, copy,
  favourites, delete single/clear all.
- **Offline packs manager**: download/delete on-device language packs
  (~30 MB each) with status per language; works fully offline afterwards.
- **Privacy gate**: text is never sent to an online provider without an
  explicit confirmation; on-device translation is clearly labelled.

### Arabic language
- **In-app language switcher** (System / English / العربية) in Settings —
  applies instantly and correctly to every screen, including RTL layout
  mirroring; the choice also registers with Android 13+ per-app language
  settings (`localeConfig`).
- Full Arabic translation audit: 440+ strings reviewed, stylus profile names
  localized, no hardcoded UI text left.

### Changed
- **Quick page bar is now off by default** (opt-in from Navigation settings);
  upgrading users get it turned off once so the choice is deliberate.
- **Folders and PDF documents tabs removed** from the library navigation bar
  and rail — folders are still fully usable from the Home shelf and
  breadcrumbs, and PDFs keep appearing everywhere with their badge (nothing
  was deleted; only the tab entries are gone).
- The editor "Translate" action no longer leaves the app.

### Fixed
- Library never restores into a removed tab after process death.

---

## v1.9.1 — Navigation & Stylus Polish (Bug-Fix Release)

### Fixed
- **Page transitions actually animate now**: the Slide and Flip styles had a
  race that made every jump snap instantly after the duration elapsed; the pan
  is now applied from inside the animation itself (the same proven pattern the
  inertia fling uses) at display refresh rate.
- **Quick-bar / keyboard / stylus page turns now scroll the canvas**: the
  prev/next buttons, hardware keys and mapped barrel-button actions changed
  only the page indicator without moving the view; they now go through the
  configured animated transition (and rapid turns cancel the running one).
- **Horizontal (paged) layout navigation**: animated jumps used the vertical
  page positions, landing in the middle of nowhere in page-by-page mode; the
  screen now computes the layout the same way the canvas does.
- **Paged-mode overlays**: the inline text editor, the selection context bar,
  the text-tool tap, lasso taps and long-press text selection all account for
  the page's horizontal offset (text no longer lands on the wrong spot).
- **Finger mode works**: selecting "finger: draw" had no effect while palm
  rejection was active; palm rejection now gates finger drawing cleanly
  (Strict = pen only, Balanced = blocked only while the pen is actually in
  use, Off = always) instead of hard-disabling finger drawing.
- **Double-press no longer double-fires**: a quick double press of the barrel
  button used to trigger the single-press action first; the single press is
  now delayed by the 350 ms classification window.
- **"Previous tool" action** now tracks every real tool switch (UI included),
  not only switches that happened during stylus actions.
- **Fade transition scrim** can never get stuck: it is reset even when the
  transition is cancelled mid-way (new touch or a newer jump); a new touch
  also stops a running page transition instead of fighting the finger.
- The quick-bar scrub slider follows the current page while panning/flinging.
- Hover / tilt / eraser readouts in the stylus test pad update live (polled
  only while the pad is visible); hover events are never consumed by the app.

### Changed
- Switching the page layout re-anchors the view on the current page.
- Manual edits to the stylus settings mark the profile as "Custom" (with a
  chip) so the profile row keeps reflecting reality.
- The finger-mode toolbar item shows a distinct icon per mode and the settings
  explain how palm rejection interacts with finger drawing.

---

## v1.9.0 — Navigation & Page Transitions, Stylus System, Intro Fix

### Fixed
- **Brand intro glitch**: the word "Note" briefly appeared misplaced during the
  NA → NaNote animation (the clipping box re-wrapped the text at width 0); it is
  now laid out at full width and cropped instead.

### Navigation & page transitions
- **Page layouts**: vertical continuous (classic) or **horizontal page-by-page**
  (pages side by side — panning and flinging horizontally flips through them).
- **Programmatic transitions** with four styles (Instant / Slide / Fade / Flip)
  and a configurable duration (90–800 ms), applied to every jump: quick bar,
  page indicator, sidebar, thumbnails, search hits.
- **Quick navigation bar**: first / previous / "x of y" (tap to type a page
  number) / next / last plus a scrub slider with a live thumbnail of the target
  page.
- **Inertia scrolling** can be switched off; hardware keyboards flip pages with
  PgUp / PgDn / arrows / Home / End.

### Stylus & input system
- **Barrel buttons** are read from the raw Android events (dispatched through
  the activity, never consumed): single press, double press (350 ms window) and
  the secondary button, each mapped to a configurable action (toggle eraser,
  pen, previous tool, laser, lasso, undo, redo, next / previous page, none).
- **Pressure system**: curve (soft / balanced / firm / linear) and strength
  multiplier applied to every ink point, with a live pressure test pad in the
  settings; hover / tilt / eraser state are shown in the diagnostics.
- **Finger behaviour**: draw / scroll / ignore — plus a quick "finger mode"
  item in the toolbar menu; palm rejection modes (off / balanced / strict).
- Built-in stylus **profiles**: Writing, Drawing, Study, Presentation.

---

## v1.8.1 — Stability Fixes

- **Crash on fast page swipe**: the inertia scrolling used a frame clock that is
  not available outside Compose's composition; the fling now applies the
  per-frame deltas from inside the decay animation itself.
- **Brand intro flashed on every launch**: the first-launch decision waited for
  the stored settings instead of a placeholder value.
- Multi-selection PDF export no longer re-shares files from a previous export;
  a second finger during a text-box drag clears the live rectangle; the inline
  editor no longer builds an empty paragraph range for empty text.

---

## v1.8.0 — Advanced Text Tool, Fling Scrolling, Stylus Laser & Motion Design

### Text tool (inline editor)
- Tap or drag with the text tool to create a text element and edit it **in
  place** (the editor sits on the page, scaled with the canvas). Tapping an
  existing text opens it for editing; locked texts are selected instead.
- Formatting bar: bold, italic, underline, strikethrough, superscript /
  subscript, font family (Sans / Serif / Monospace), sizes 8–48 pt, colour,
  per-selection highlight (with remove), alignment, text direction
  (auto / LTR / RTL), line spacing, bulleted / numbered lists and ready-made
  styles (Title, Subtitle, Heading 1/2, Body, Caption, Quote, Small note).
- Arabic, English and mixed text are laid out by the platform bidi engine
  (correct shaping, punctuation and numbers); the formatting is stored as
  real text + ranges — never flattened into an image — and exports to PDF.
- Corner handles scale the font with the box, edge handles only change the
  width (text re-wraps, letters are never distorted). Lock / unlock, group,
  copy / cut / paste, z-order and undo/redo work through the lasso as for any
  other object (one undo step per editing session). Ctrl+B / I / U work with
  hardware keyboards.

### Canvas
- **Stylus laser**: the laser pointer now follows the stylus (or mouse) only —
  a finger keeps panning the pages even when the laser tool is active.
- **Fling scrolling** (Notewise-style): a fast swipe keeps the pages moving
  with inertia, so the harder and longer the swipe, the more pages it flips.

### Motion design
- **NA → NaNote brand intro** on first launch (native animations: NA fades in,
  "Note" grows out of the mark, retracts, then the tagline and "Made by Ahmed
  Haidr" appear, ~3 s). Later launches show a short NA splash. Settings →
  "Replay brand intro".
- Central motion tokens (`Motion`: Instant / Fast / Normal / Emphasized with
  shared easings), press feedback on cards, favourite-star pop, animated grid
  placement, toolbar selection bump, animated pages sidebar — all disabled by
  the new **Reduce motion** setting and by the system "Remove animations".

---

## v1.7.0 — Canvas Gesture Fix & Professional File Gallery

### Fixed
- **Canvas frozen after the last update** (no finger pan / zoom, no pen input):
  the laser pointer was drawn on a full-screen layer above the canvas that
  carried a pointer-input handler; that layer swallowed every gesture before
  it reached the page. The laser is now drawn *inside* the page canvas — there
  is no overlay above the canvas any more, so pen and finger gestures always
  reach the document.

### File gallery (library)
- **Adaptive grid**: the number of columns is computed from the available width
  and the density (min 170 dp, preferred 170 / 210 / 250 dp, max ~260 dp per
  card, gaps 12–20 dp, 20 dp side padding): 2 columns on phones, 3–4 on
  tablets in portrait, 4–6 in landscape. List view renders 84 dp rows in the
  same lazy grid.
- **Cards**: real 3:4 preview, title (2 lines), type badge (PDF badge with the
  page count), last modified, favourite indicator, more-options menu.
  Folder cards: colour, icon, name, file count, context menu (open, rename,
  change colour, delete).
- **Density** (Compact / Comfortable / Spacious), **view mode**, **sort**
  (recently modified, recently opened, created, title, type, favourites first)
  with **ascending / descending** — all persisted and applied instantly.
- **Multi-select**: long-press → Select (or tap cards in selection mode); the
  action bar moves the selection to a folder, favourites it, exports the
  selected notes as PDFs (shared together) or moves them to the bin.
- "Recent" now orders by the last time a note was **opened** or modified
  (`openedAt` column, safe migration), and thumbnails are rendered at 480 px
  for sharper previews on large cards (LRU cache, generated lazily).

---

## v1.6.0 — Notewise-inspired Library Redesign & Smoother Ink/Laser

### Writing & laser performance
- The live stroke, laser trail, placement rectangle and snap guides are now
  collected **inside the canvas / laser layer** instead of the editor screen, so
  a moving pen or laser no longer recomposes the whole editor (toolbar, panels,
  dialogs). This restores the light, low-latency pen feel and makes the laser
  pointer respond instantly.
- The laser's stylus-hover tracker only runs while the laser tool is selected.

### Library (tablet-first redesign)
- Clean header with the app mark, section title, search, a **quick light/dark
  toggle** and settings; no heavy gradients.
- Sections on the tablet rail: **All notes · Recent · Favourites · Folders ·
  PDF documents · Bin** (phones: Home · Folders · Recent · Favourites · Bin).
  Folders shows every folder (nested ones with their parent), PDFs lists the
  imported documents.
- **Grid / list toggle** in every notes section, kind filter chips
  (All / Notes / PDFs) and **recent searches**.
- Folder context menu: open, rename, **change colour**, delete.
- **Create note sheet**: name, live template gallery, paper colour, paper size
  (A4 / A5 / B5 / Letter), orientation and target folder.
- Settings: **accent colour** (blue / teal / violet), **default paper** for new
  notes and **storage used**.

### Editor
- On tablets the pages button opens a **dockable pages sidebar** next to the
  canvas (jump, reorder, duplicate, delete, add) instead of the pop-up.

---

## v1.5.0 — Nested Folders, Image Editor & Laser Pointer Pro

### Library
- **Nested folders**: creating a folder while browsing a folder now creates it
  *inside* that folder (Room migration adds `folders.parentId`). The Home tab
  shows top-level folders, a folder shows its sub-folders and its notes, and
  deleting a folder moves its sub-folders up one level (nothing is lost).
- **Breadcrumb path** at the top of a folder (Home › Folder › Sub-folder) — tap
  any crumb to jump back.
- Notewise-like **portrait covers** for notes and PDFs (narrower cards, 3 per
  row on phones).

### Image tool
- Insert from **gallery (multi-select), camera or clipboard**; picked images
  are queued and placed with a **tap** (default size) or a **drag** (fit into
  the dragged area, aspect ratio preserved). Several images can be placed one
  after the other.
- Selection-box editing from the lasso (move, resize, rotate, snap, copy, cut,
  duplicate, delete, group) plus image actions in the context bar: **Crop**,
  **Appearance**, **Replace**, **Lock / Unlock**.
- **Non-destructive crop** — rectangular, oval or freeform — with a live
  preview; the original file is untouched and the crop can be reset.
- **Appearance**: opacity (live), rounded corners, border width / colour /
  solid or dashed.
- Locked images are skipped by the lasso so they cannot be moved by accident;
  a tap on a locked image selects it to unlock.
- Large photos are downsampled for display (original file kept) and the crop
  editor works on a bounded copy, keeping memory under control.

### Laser pointer
- Three styles: **Dot** (glowing dot, no trail), **Line** (comet tail with a
  configurable length that fades towards its end) and **Delay** (full trail
  that stays for a configurable time, then fades with a configurable fade
  duration). Colour, dot size, trail length, linger time and fade are all
  adjustable with a live animated preview.
- The laser is drawn on its own layer above the pages (moving it never redraws
  the document), supports stylus **hover** preview, and is never saved or
  exported.

---

## v1.4.0 — Professional Lasso Editing, Templates & Recent Tab

### Lasso selection & editing (Notewise-style)
- **Selection box with handles**: a blue frame around the selection with eight
  resize handles (corners keep the aspect ratio, edges stretch one axis), a
  rotation handle with live angle display and 15° snapping, and a centre pivot.
- **Floating context bar** above the selection with type-aware actions:
  duplicate, copy, cut, paste, delete, recolour, group / ungroup, bring to
  front / send to back, copy text / translate / ask AI / share for text, and
  **convert handwriting to text** (on-device recogniser; the recognised text is
  editable and the original strokes are kept until you confirm).
- **Lasso settings panel** (double-tap the lasso tool): partial vs. full-only
  selection, freeform vs. rectangle lasso, replace / add / remove selection
  modes, selectable object kinds (handwriting, highlighter, shapes, text,
  images), snap-to-align with guide lines, and **circle-to-lasso** (draw a
  closed loop with the pen and hold to select it).
- **Groups** keep the elements editable (never flattened): moving, resizing and
  rotating a group transforms every member; ungroup restores independence.
- Every operation is one undo step: move, resize, rotate, delete, cut, paste,
  duplicate, group, ungroup and reordering. The clipboard works across pages
  and notebooks.

### Highlighter
- **Straight line**: enable it in the highlighter settings, highlight and hold
  the pen still for a moment — the stroke snaps to a straight line.

### Templates
- New paper templates: **Cornell notes, checklist, weekly planner, music staff,
  hexagonal grid** (plus blank / lined / grid / dots). The template is chosen
  when creating a note from a gallery of real previews and can be changed later
  from the page settings without losing any element.

### Library
- Compact three-column note grid with smaller covers.
- **Recent** is now its own tab (between Favourites and Bin) with notes grouped
  by Today / Yesterday / This week / This month / Older; the Home tab shows the
  folders shelf and all notes.

---

## v1.3.2 — Laser Pointer & Highlighter Rendering Fix

### Fixed
- **Highlighter no longer turns the page black.** The marker tint is now produced
  by clipping the page to the merged marker region and re-drawing the page base
  through a `MULTIPLY` colour filter. Colour filters only touch the source
  pixels, so this works identically on GPU, software and recorded-picture
  canvases — the previous destination-reading blend mode rendered the whole
  page black on several devices. Overlaps still never stack and printed text
  stays dark.
- **PDF thumbnails** on the home screen: the PDF renderer is now bound to the
  requested file before rendering (thumbnails previously fell back to the
  placeholder icon unless the same PDF was already open in the editor). The
  first page is rendered as a real preview with the annotations on top, the
  placeholder is a compact document badge instead of a huge icon, and the
  thumbnail cache is keyed by update time so edited notebooks refresh.
- **Page order** after adding / deleting / undoing pages now matches the
  database exactly (the editor list is renumbered after every structural
  change; previously an added page could appear one slot too late and undoing
  a multi-page delete restored the wrong order until the notebook was reopened).

### Added
- **Laser pointer** tool in the floating toolbar (Notewise-style): a glowing
  trail that follows the stylus or finger, stays visible for a configurable
  number of seconds after you stop (1–15 s, default 3 s) and then fades out.
  Colour and thickness are adjustable in the tool's settings panel (double-tap
  or long-press the tool). The laser is never saved into the note.
- **Floating page counter**: a small semi-transparent chip at the far right of
  the workspace shows the current page and the total number of pages while you
  flip through the document, then fades away.

---

## v1.3.1 — Stability & RTL Release

A full engineering audit of v1.3.0 found and fixed a set of real interaction
bugs (found by code review + static analysis — no feature changes):

- **Critical**: live ink stopped updating while drawing (the O(1) stroke
  optimisation broke `StateFlow` change detection — mutable shared lists are
  structurally equal to themselves). Reverted to immutable per-point copies.
- **Critical**: lifting the finger right after a long-press text selection
  instantly dismissed the very selection it had just created. Quick taps
  dismiss, long-press releases keep the selection.
- Dragging text-selection handles no longer pans the canvas at the same time
  (gesture-consumption conflict).
- Long-press text selection now reacts to **fingers only** — a stylus held
  still keeps drawing its dot (Notewise behaviour).
- Favourites list mode used full-width grid cards — now real list rows.
- Arabic/RTL PDF word boxes are normalised (x0 ≤ x1) so selection bands and
  hit-testing work on right-to-left text.
- Cylinder fill silhouette follows a true elliptical cap (no chord cuts).
- Book icons auto-mirror in RTL locales.
- Compose `Modifier`/`produceState` lint findings reviewed (false positives,
  documented); no functional changes.

---

## v1.3.0 — Shapes, Bin & Crisp PDF

### Toolbar (Notewise-style)
- **Highlighter fixed for good**: highlighting the same spot again and again
  keeps a single, constant density and never hides the text underneath. All
  highlighter strokes of the same color/opacity are flattened into one layer
  composited with `MULTIPLY` blending — exactly like a real marker.
- **Double-tap any tool** (or long-press it) to open its settings; the
  highlighter panel has a full **opacity slider**.
- **18 geometric shapes**: line, arrow, rectangle, rounded rectangle, ellipse,
  triangle, right triangle, diamond, pentagon, hexagon, star, parallelogram,
  trapezoid, heart, callout, cylinder, cube.
- **Shape settings**: outline colour, outline width, fill on/off — when filled
  the outline stays fully opaque while the interior opacity is adjustable —
  plus **saved shape presets**. Shapes are atomic objects for lasso, move,
  recolour and the eraser.

### Editor
- Edge-to-edge **46 dp top bar** for the largest reading area.
- **Pages pop-up** (no side panel anymore): live thumbnails with real page
  content, tap to jump, **multi-select** to delete or duplicate a group of
  pages, add page, drag & drop reorder.
- **Text selection with a finger long-press** while the pen / highlighter /
  text tools are active — no need to switch to the text-select tool.
- Selection bounds now use the embedded font's real ascent/descent, so the
  highlight hugs the glyphs.
- **Zoom-adaptive PDF rendering**: visible pages are re-rendered at a
  resolution that matches the current zoom tier, so PDF text stays sharp
  when zooming in.

### Library
- Tabs reduced to **Home · Favourites · Bin · Settings**.
- One **add button** at the bottom-right with a drop-down menu: new note,
  import PDF, new folder — also available inside a folder to create a
  sub-folder or anything else in it.
- **Bin**: deleting a note moves it to the bin (restore / delete forever /
  empty bin) — safe Room migration.
- Gradient header, colourful folder cards, sections for folders and recent
  notes; everything stays lazy for smooth scrolling with hundreds of notes.

### Performance
- Live strokes append in O(1) per pointer event (no list copies on long strokes).
- PDF bitmaps are kept in a bounded LRU and rendered in quantised tiers.

---

## v1.2.0 — Text Selection & New Editor

### Real text selection (Notewise-grade)
- Tap or long-press any word to select it — words come from the **real PDF text
  layer** (PDFBox `PDFTextStripper` with glyph positions), not from the image.
- Draggable selection handles, multi-line selections, select-all.
- Floating action menu near the selection: **Copy, Select All, Translate,
  Ask AI, Share, Web search, Highlight** (stamps translucent highlighter bands
  over the selected lines — fully undoable).
- Selectable editable text elements (word boxes measured from the real layout).
- **Optional OCR** for scanned PDFs: when a page has no text layer, a prompt
  offers on-device ML Kit text recognition (model downloaded on demand via
  Google Play services).
- Zero gesture conflicts: selection runs through a dedicated tool + tap layer;
  finger drags still pan, pinch still zooms, stylus writing is untouched.

### New editor workspace
- Professional floating **top bar**: back, tap-to-rename title, autosave
  indicator, undo/redo, in-document search, thumbnails toggle, overflow menu.
- **Document search** across the real text of all PDF pages + text elements,
  with snippets and jump-to-match (auto-selects the hit word).
- **Page thumbnails sidebar**: live page previews, jump to page, add /
  duplicate / delete pages and drag & drop reordering.
- Toolbar can now be moved to the **top or bottom** of the screen and
  **collapsed to a mini dock**; it stays fully customizable.
- Page templates gained **paper sizes** (A4/A5/B5/Letter/Legal) and
  **paper background colors** (safe Room migration — no data loss).
- Richer lasso-selection actions: duplicate, recolor, delete, and for text
  elements copy / translate / ask AI / share.
- **Ask AI**: pick your assistant (ChatGPT, Gemini, Copilot, Perplexity,
  Claude, DeepSeek) in Settings; selected text is sent to it via deep link.
