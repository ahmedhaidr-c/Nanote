import { Reveal } from "./reveal";

const ENGINES = [
  "Android PdfRenderer",
  "PdfDocument",
  "PDFBox",
  "Jetpack Compose",
  "Room",
  "Kotlin 2.0",
] as const;

export function TechStrip() {
  return (
    <section
      aria-labelledby="engines-heading"
      className="border-y border-slate-100 bg-white py-12 sm:py-14"
    >
      <div className="mx-auto w-full max-w-6xl px-4 text-center sm:px-6">
        <h2 id="engines-heading" className="sr-only">
          Engineered for stability
        </h2>
        <Reveal>
          <p className="mx-auto max-w-2xl text-sm font-medium leading-relaxed text-slate-500">
            No experimental PDF hacks — under the hood, Nanote is engineered on
            top of proven, battle-tested engines, so your notes and documents
            just work.
          </p>
          <ul className="mt-6 flex flex-wrap items-center justify-center gap-2.5">
            {ENGINES.map((engine) => (
              <li
                key={engine}
                className="rounded-full border border-slate-200 bg-slate-50 px-4 py-1.5 text-sm font-medium text-slate-700 transition-colors hover:border-blue-300 hover:bg-blue-50 hover:text-blue-700"
              >
                {engine}
              </li>
            ))}
          </ul>
        </Reveal>
      </div>
    </section>
  );
}
