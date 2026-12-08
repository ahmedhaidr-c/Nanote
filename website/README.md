# Nanote Website

The official website for **[Nanote](https://github.com/ahmedhaidr-c/Nanote)** — a
free, open-source Android app for handwritten notes and PDF annotation, with an
on-device translation engine, an offline MCQ/flashcard learning engine and a
universal stylus system.

**Live sections**

- **Hero** — brand intro with trust chips
- **Live Demo** — a working browser demo of the ink engine (pen, highlighter,
  eraser, pressure-sensitive strokes, multi-touch-safe, undo, PNG export)
- **Features** — the nine headline capabilities
- **Tech** — the battle-tested engines the app is built on
- **Download** — the current signed APK plus a link to the GitHub releases

## Tech stack

- [Next.js](https://nextjs.org) (App Router) + TypeScript
- Tailwind CSS 4 + [shadcn/ui](https://ui.shadcn.com) components
- Framer Motion for scroll reveals and micro-interactions
- **Zero binary assets** — the app icon is the authentic vector artwork
  converted from the Android app's launcher drawables (`NanoteMark`), and the
  hero backdrop is layered CSS gradients. Every asset the site needs ships in
  the repo as plain text, so a fresh clone builds as-is.

## Getting started

```bash
bun install   # or npm install
bun run dev   # http://localhost:3000
```

`bun run lint` runs ESLint.

## Serving the APK

The download button serves the APK from `public/downloads/` whenever that file
exists — and transparently falls back to the identical APK on the
[GitHub Releases](https://github.com/ahmedhaidr-c/Nanote/releases) page when it
does not (a HEAD request decides at runtime). Either way, the button never
dead-ends.

The 54 MB binary is not part of the GitHub-hosted copy of this website, so a
fresh clone serves the release asset via the automatic fallback. To serve the
APK directly from your own deployment, fetch it once from Releases:

```bash
curl -L -o public/downloads/Nanote-v2.2.1.apk \
  https://github.com/ahmedhaidr-c/Nanote/releases/latest/download/Nanote-v2.2.1.apk
```

The version shown on the page is referenced from a single place:

```ts
// src/components/nanote/download.tsx
const LOCAL_APK_URL = "/downloads/Nanote-vX.Y.Z.apk";
const LOCAL_APK_VERSION = "X.Y.Z";
const LOCAL_APK_SIZE_MB = "…";
```

## License

The website is part of the Nanote project (MIT License). It lives in the
[`website/`](https://github.com/ahmedhaidr-c/Nanote/tree/main/website) folder of
the repository; the Android app source lives at the repository root.
