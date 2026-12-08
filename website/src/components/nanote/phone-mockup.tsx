import {
  BatteryFull,
  ChevronLeft,
  Ellipsis,
  Eraser,
  FileText,
  Highlighter,
  Lasso,
  PenTool,
  Search,
  Signal,
  Wifi,
} from "lucide-react";

const PAPER_BACKGROUND = {
  backgroundColor: "#ffffff",
  backgroundImage: [
    "repeating-linear-gradient(to bottom, transparent, transparent 27px, #DBEAFE 27px, #DBEAFE 28px)",
    "linear-gradient(to right, transparent, transparent 35px, #FECACA 35px, #FECACA 36px, transparent 36px)",
  ].join(", "),
};

const INACTIVE_TOOL_CLASSES =
  "flex size-10 items-center justify-center rounded-xl text-slate-400 transition-colors";

export function PhoneMockup() {
  return (
    <div
      role="img"
      aria-label="Preview of the Nanote editor: a ruled notebook page with handwritten blue ink strokes, a lasso selection, a highlighted line, a shapes and text box, and a pen, highlighter, eraser and lasso toolbar"
    >
      <div className="relative mx-auto w-[270px] sm:w-[300px]">
        <div className="relative overflow-hidden rounded-[2.6rem] bg-slate-950 p-[10px] shadow-2xl shadow-blue-950/60 ring-1 ring-white/25">
          <div className="relative overflow-hidden rounded-[2.15rem] bg-white">
            {/* Notch */}
            <div
              aria-hidden="true"
              className="absolute left-1/2 top-2 z-20 h-5 w-24 -translate-x-1/2 rounded-full bg-slate-950"
            />

            {/* Status bar */}
            <div className="flex items-center justify-between px-6 pb-1 pt-3">
              <span className="text-[11px] font-semibold tabular-nums text-slate-900">
                9:41
              </span>
              <span className="flex items-center gap-1.5 text-slate-900">
                <Signal className="size-3" strokeWidth={2.5} aria-hidden="true" />
                <Wifi className="size-3" strokeWidth={2.5} aria-hidden="true" />
                <BatteryFull className="size-4" strokeWidth={2} aria-hidden="true" />
              </span>
            </div>

            {/* App bar */}
            <div className="flex items-center justify-between border-b border-slate-100 px-4 py-2.5">
              <div className="flex items-center gap-1">
                <ChevronLeft
                  className="size-4 text-slate-400"
                  strokeWidth={2.5}
                  aria-hidden="true"
                />
                <span className="text-[13px] font-semibold text-slate-900">
                  Lecture — Waves
                </span>
              </div>
              <div className="flex items-center gap-3 text-slate-400">
                <Search className="size-4" strokeWidth={2.2} aria-hidden="true" />
                <Ellipsis className="size-4" strokeWidth={2.2} aria-hidden="true" />
              </div>
            </div>

            {/* Paper */}
            <div
              className="relative h-[424px] sm:h-[474px]"
              style={PAPER_BACKGROUND}
            >
              {/* Handwritten ink */}
              <svg
                className="absolute inset-0 h-full w-full"
                viewBox="0 0 260 474"
                preserveAspectRatio="none"
                aria-hidden="true"
                fill="none"
              >
                {/* Row 1 - a word */}
                <path
                  d="M56 88 C62 58 78 52 82 74 C86 94 76 108 66 116 C60 121 58 125 64 126 C72 127 82 120 90 112"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                <path
                  d="M110 92 C118 62 134 60 136 82 C138 98 128 112 118 118 C128 114 140 106 146 100"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                {/* Ink dots */}
                <circle cx="162" cy="118" r="2.4" fill="#1E63E0" />
                <circle cx="172" cy="118" r="2.4" fill="#1E63E0" />
                <circle cx="182" cy="118" r="2.4" fill="#1E63E0" />

                {/* Lasso selection */}
                <ellipse
                  cx="98"
                  cy="90"
                  rx="70"
                  ry="42"
                  stroke="#1E63E0"
                  strokeWidth="1.6"
                  strokeDasharray="5 5"
                  opacity="0.85"
                />
                <rect
                  x="24"
                  y="44"
                  width="8"
                  height="8"
                  rx="1.5"
                  fill="#ffffff"
                  stroke="#1E63E0"
                  strokeWidth="1.6"
                />
                <rect
                  x="164"
                  y="128"
                  width="8"
                  height="8"
                  rx="1.5"
                  fill="#ffffff"
                  stroke="#1E63E0"
                  strokeWidth="1.6"
                />

                {/* Row 2 - flowing ink */}
                <path
                  d="M56 164 C70 134 90 130 94 154 C98 174 84 190 72 196 C96 190 116 176 132 162 C140 156 146 154 151 158"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                <path
                  d="M172 166 C180 140 196 138 198 158 C200 174 188 186 180 192"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />

                {/* Highlighter swipe */}
                <path
                  d="M58 210 C92 204 128 202 156 204"
                  stroke="#FDE047"
                  strokeWidth="16"
                  strokeLinecap="round"
                  opacity="0.5"
                />

                {/* Row 3 - shape */}
                <circle
                  cx="196"
                  cy="204"
                  r="18"
                  stroke="#0EA5E9"
                  strokeWidth="2.6"
                />
                <path
                  d="M58 230 C66 202 82 198 84 220 C86 236 72 250 64 258"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                <path
                  d="M104 234 C116 208 130 206 130 226 C130 242 118 252 112 256"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />

                {/* Row 4 - text box */}
                <rect
                  x="132"
                  y="286"
                  width="100"
                  height="34"
                  rx="8"
                  fill="#F8FAFC"
                  stroke="#94A3B8"
                  strokeWidth="1.6"
                />
                <path
                  d="M144 300 h48"
                  stroke="#CBD5E1"
                  strokeWidth="2.4"
                  strokeLinecap="round"
                />
                <path
                  d="M144 309 h34"
                  stroke="#CBD5E1"
                  strokeWidth="2.4"
                  strokeLinecap="round"
                />
                <path
                  d="M58 296 C72 270 90 268 92 288 C94 302 80 314 70 320"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                <path
                  d="M228 288 l6 7 l12 -15"
                  stroke="#16A34A"
                  strokeWidth="2.6"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />

                {/* Row 5 - underline */}
                <path
                  d="M58 352 C70 326 88 324 90 344 C92 358 78 370 68 376 C90 370 108 360 122 352"
                  stroke="#1E63E0"
                  strokeWidth="3.4"
                  strokeLinecap="round"
                  strokeLinejoin="round"
                />
                <path
                  d="M56 366 C94 360 134 358 172 362"
                  stroke="#1E63E0"
                  strokeWidth="2.6"
                  strokeLinecap="round"
                  opacity="0.6"
                />
              </svg>

              {/* PDF chip */}
              <div className="absolute bottom-[4.5rem] right-4 z-10 flex items-center gap-1.5 rounded-lg bg-blue-600/95 px-2.5 py-1.5 text-[10px] font-semibold text-white shadow-lg shadow-blue-900/40 ring-1 ring-white/30">
                <FileText className="size-3" strokeWidth={2.5} aria-hidden="true" />
                physics.pdf
              </div>
            </div>

            {/* Toolbar */}
            <div className="absolute inset-x-3 bottom-3 z-10 flex items-center justify-around rounded-2xl border border-slate-200/90 bg-white/95 p-1.5 shadow-xl shadow-slate-900/10 backdrop-blur-sm">
              <span className="flex size-10 items-center justify-center rounded-xl bg-gradient-to-br from-blue-500 to-blue-700 text-white shadow-lg shadow-blue-600/40">
                <PenTool className="size-[18px]" strokeWidth={2.2} aria-hidden="true" />
              </span>
              <span className={INACTIVE_TOOL_CLASSES}>
                <Highlighter className="size-[18px]" strokeWidth={2.2} aria-hidden="true" />
              </span>
              <span className={INACTIVE_TOOL_CLASSES}>
                <Eraser className="size-[18px]" strokeWidth={2.2} aria-hidden="true" />
              </span>
              <span className={INACTIVE_TOOL_CLASSES}>
                <Lasso className="size-[18px]" strokeWidth={2.2} aria-hidden="true" />
              </span>
            </div>
          </div>
        </div>
      </div>
    </div>
  );
}
