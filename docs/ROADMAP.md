# Nanote — Roadmap & Engineering Notes

This document captures what the team learned while building v1.0.0 and what
should be improved next. It acts as the project's long-term memory.

## What v1.0.0 ships

- Pressure-sensitive ink engine (Catmull-Rom smoothing, average-pressure width)
- Page rendering through `android.graphics.Picture` caches — vector-crisp at
  every zoom level, single native draw call per page
- Stylus + mouse drawing, touch pan/zoom, palm rejection while the stylus is down
- Pen / highlighter / eraser / text / image / lasso / 4 shape tools
- Undo/redo with a unified operation stack (100 steps)
- PDF import, rendering, annotation and export (vector overlay via PDFBox)
- Note export to vector PDF (platform PdfDocument) and PNG
- Room metadata + JSON page content files + LruCache image cache
- Arabic + English localization

## Lessons learned (from building v1)

1. **Picture caching is the single best perf win** — rendering strokes into a
   Picture once per change keeps 60fps with thousands of strokes.
2. **Serialize PdfRenderer calls behind a mutex** — it allows only one open
   page and is not thread-safe.
3. **PDF page rotation is the #1 edge case** when stamping overlays with
   PDFBox; v1 falls back to raster flatten for rotated pages. A proper
   transform-aware overlay is the next upgrade.
4. **Storing page content as JSON per page** gives instant load + autosave and
   easy per-page dirty tracking. If files grow large, a binary format
   (protobuf) is the next step.
5. **Keep pointer classification (stylus vs touch vs mouse) at gesture start** —
   it makes palm rejection and drawing rules trivial to reason about.

## Next milestones

### v1.1
- Page reorder + drag handle in a page rail with thumbnails
- Shape recognition (rough shape -> perfect shape snapping)
- Custom color picker (HSV wheel) alongside the preset palette
- Infinite scroll page auto-creation

### v1.2
- Audio recording synced to notes (Notewise-style)
- OCR text search inside handwriting (ML Kit on-device)
- Cloud sync layer (pluggable provider interface)

### v1.3
- R8 minification + baseline profiles for smaller APK and faster startup
- Tile-based PDF rendering for very large documents (128px tile cache)
- Multi-window / split-screen support and tablet layouts
- Import from other apps (share-to-Nanote intent filters)

## Performance budget (device matrix to maintain)

- 60fps stroke rendering with 2000+ strokes per page
- First stroke latency < 16ms
- Notebook cold-open < 400ms for 20 pages
- APK size < 12MB after R8
