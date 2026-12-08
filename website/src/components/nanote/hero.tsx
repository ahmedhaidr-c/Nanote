import { Braces, Download, Github, PenLine, Sparkles, WifiOff } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { PhoneMockup } from "./phone-mockup";
import { Reveal } from "./reveal";
import { GITHUB_URL } from "./constants";

/** Layered gradient backdrop that replaces the old 760 KB hero photo.
 *  Under the 80–95 % dark overlay below it is visually indistinguishable
 *  from the original abstract wave artwork — but costs zero bytes of
 *  assets and paints instantly. */
const HERO_BACKDROP_STYLE = {
  backgroundImage: [
    "radial-gradient(52rem 30rem at 12% 6%, rgba(125, 211, 252, 0.30), transparent 62%)",
    "radial-gradient(46rem 32rem at 88% 26%, rgba(30, 99, 224, 0.45), transparent 64%)",
    "radial-gradient(60rem 42rem at 55% 110%, rgba(14, 165, 233, 0.32), transparent 66%)",
    "radial-gradient(38rem 26rem at 80% 86%, rgba(59, 130, 246, 0.26), transparent 60%)",
    "linear-gradient(165deg, #10418F 0%, #0B3A8F 40%, #071C46 100%)",
  ].join(", "),
} as const;

const TRUST_CHIPS = [
  { icon: WifiOff, label: "Offline-first" },
  { icon: Braces, label: "Free & open source" },
  { icon: PenLine, label: "Made for stylus + touch" },
] as const;

export function Hero() {
  return (
    <section
      aria-labelledby="hero-heading"
      className="relative overflow-hidden bg-[#081C3F]"
    >
      {/* Gradient backdrop + overlays */}
      <div
        aria-hidden="true"
        className="absolute inset-0"
        style={HERO_BACKDROP_STYLE}
      />
      <div
        aria-hidden="true"
        className="absolute inset-0 bg-gradient-to-b from-[#071C46]/85 via-[#0B3A8F]/80 to-[#07214F]/95"
      />
      <div
        aria-hidden="true"
        className="absolute -top-40 left-1/2 h-[26rem] w-[46rem] -translate-x-1/2 rounded-full bg-blue-500/25 blur-3xl"
      />

      <div className="relative mx-auto grid w-full max-w-6xl items-center gap-16 px-4 pb-20 pt-16 sm:px-6 lg:grid-cols-[1.05fr_0.95fr] lg:gap-10 lg:pb-28 lg:pt-24">
        {/* Copy */}
        <Reveal className="flex flex-col items-start">
          <Badge
            variant="outline"
            className="rounded-full border-white/20 bg-white/10 px-3.5 py-1 text-xs font-medium text-blue-100 backdrop-blur-sm"
          >
            <Sparkles className="text-sky-300" aria-hidden="true" />
            Kotlin + Jetpack Compose
          </Badge>

          <h1
            id="hero-heading"
            className="mt-6 text-4xl font-bold leading-[1.06] tracking-tight text-white sm:text-5xl lg:text-6xl"
          >
            Your ideas,{" "}
            <span className="bg-gradient-to-r from-sky-300 via-blue-300 to-sky-200 bg-clip-text text-transparent">
              written naturally.
            </span>
          </h1>

          <p
            dir="rtl"
            lang="ar"
            className="mt-5 text-lg font-medium leading-relaxed text-blue-100/95"
          >
            {/* Non-breaking space keeps "PDF" attached to the Arabic word
                before it, so it never wraps alone onto its own line. */}
            دفترك الرقمية للكتابة اليدوية وتحرير ملفات{"\u00A0"}PDF
          </p>

          <p className="mt-3 max-w-xl text-base leading-relaxed text-blue-100/75 sm:text-lg">
            Nanote brings pressure-sensitive handwriting, PDF annotation and
            instant export to every Android device — beautifully fast, fully
            offline.
          </p>

          <div className="mt-8 flex flex-wrap items-center gap-3">
            <a
              href="#download"
              className="inline-flex items-center gap-2.5 rounded-full bg-gradient-to-r from-sky-500 to-blue-700 px-7 py-3.5 text-base font-semibold text-white shadow-xl shadow-blue-950/40 transition-all hover:scale-[1.02] hover:shadow-2xl hover:shadow-sky-500/30 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white focus-visible:ring-offset-2 focus-visible:ring-offset-blue-950 active:scale-[0.98]"
            >
              <Download className="size-5" aria-hidden="true" />
              Download APK
            </a>
            <Button
              asChild
              variant="outline"
              className="h-12 rounded-full border-white/25 bg-white/5 px-7 text-base font-medium text-white hover:bg-white/15 hover:text-white active:scale-[0.98]"
            >
              <a
                href={GITHUB_URL}
                target="_blank"
                rel="noreferrer"
                className="focus-visible:outline-none"
              >
                <Github className="size-5" aria-hidden="true" />
                View on GitHub
              </a>
            </Button>
          </div>

          <ul className="mt-8 flex flex-wrap gap-2">
            {TRUST_CHIPS.map((chip) => (
              <li
                key={chip.label}
                className="inline-flex items-center gap-1.5 rounded-full border border-white/15 bg-white/10 px-3 py-1 text-xs font-medium text-blue-50 backdrop-blur-sm"
              >
                <chip.icon className="size-3.5 text-sky-300" aria-hidden="true" />
                {chip.label}
              </li>
            ))}
          </ul>
        </Reveal>

        {/* Device preview */}
        <Reveal delay={0.15} y={36} className="relative">
          <div
            aria-hidden="true"
            className="absolute left-1/2 top-1/2 h-80 w-80 -translate-x-1/2 -translate-y-1/2 rounded-full bg-blue-400/25 blur-3xl"
          />

          <div className="relative mx-auto w-fit">
            <PhoneMockup />

            {/* Floating cards */}
            <div className="absolute -right-7 top-20 z-10 hidden items-center gap-2.5 rounded-2xl border border-blue-100 bg-white/95 px-3.5 py-2.5 shadow-xl shadow-blue-950/20 backdrop-blur sm:flex lg:-right-10">
              <span className="flex size-9 items-center justify-center rounded-lg bg-blue-50 text-blue-600">
                <Braces className="size-4" aria-hidden="true" />
              </span>
              <span>
                <span className="block text-xs font-semibold text-slate-900">
                  Handwriting engine
                </span>
                <span className="block text-[10px] text-slate-500">
                  Pressure-aware, 120 fps
                </span>
              </span>
            </div>

            <div className="absolute -left-7 bottom-28 z-10 hidden items-center gap-2.5 rounded-2xl border border-blue-100 bg-white/95 px-3.5 py-2.5 shadow-xl shadow-blue-950/20 backdrop-blur sm:flex lg:-left-10">
              <span className="flex size-9 items-center justify-center rounded-lg bg-blue-50 text-blue-600">
                <PenLine className="size-4" aria-hidden="true" />
              </span>
              <span>
                <span className="block text-xs font-semibold text-slate-900">
                  Annotate any PDF
                </span>
                <span className="block text-[10px] text-slate-500">
                  Ink, highlight, export
                </span>
              </span>
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  );
}
