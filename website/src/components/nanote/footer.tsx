import { Github } from "lucide-react";
import { GITHUB_URL } from "./constants";

export function SiteFooter() {
  return (
    <footer className="mt-auto border-t border-slate-100 bg-white">
      <div className="mx-auto flex w-full max-w-6xl flex-col items-center justify-between gap-4 px-4 py-8 text-center sm:flex-row sm:px-6 sm:text-left">
        <p className="text-sm text-slate-500">
          Nanote — crafted with Kotlin &amp; Jetpack Compose
        </p>
        <div className="flex items-center gap-4">
          <a
            href={GITHUB_URL}
            target="_blank"
            rel="noreferrer"
            className="inline-flex items-center gap-1.5 text-sm font-medium text-slate-600 transition-colors hover:text-blue-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2"
          >
            <Github className="size-4" aria-hidden="true" />
            GitHub
          </a>
          <span aria-hidden="true" className="h-3.5 w-px bg-slate-200" />
          <p className="text-sm text-slate-500">
            © 2026 Nanote. MIT License.
          </p>
        </div>
      </div>
    </footer>
  );
}
