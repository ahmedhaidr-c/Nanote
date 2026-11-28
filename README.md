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
