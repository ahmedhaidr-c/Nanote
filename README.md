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
- **Bilingual** — English and Arabic interface.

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
