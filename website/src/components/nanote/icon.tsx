/**
 * NanoteMark — the official app icon, converted 1:1 from the Android app's
 * vector drawable (ic_launcher_foreground + ic_launcher_background).
 *
 * Using the authentic vector artwork keeps the website and the app perfectly
 * in sync, weighs ~1 KB instead of a 430 KB PNG and stays razor-sharp at any
 * size.
 */
interface NanoteMarkProps {
  size?: number;
  className?: string;
}

export function NanoteMark({ size = 36, className }: NanoteMarkProps) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 108 108"
      role="img"
      aria-label="Nanote app icon"
      className={className}
    >
      <defs>
        <linearGradient
          id="nanote-mark-bg"
          x1="0"
          y1="0"
          x2="108"
          y2="108"
          gradientUnits="userSpaceOnUse"
        >
          <stop offset="0" stopColor="#3B82F6" />
          <stop offset="0.55" stopColor="#1560E8" />
          <stop offset="1" stopColor="#0B3A8F" />
        </linearGradient>
      </defs>
      <rect width="108" height="108" rx="26" fill="url(#nanote-mark-bg)" />
      {/* Flowing handwriting stroke */}
      <path
        d="M36 68 C46 40 54 74 66 50 C70 43 72 40 74 38"
        fill="none"
        stroke="#FFFFFF"
        strokeWidth="7"
        strokeLinecap="round"
      />
      {/* Ink dots */}
      <circle cx="44" cy="80" r="2.6" fill="#FFFFFF" />
      <circle cx="54" cy="80" r="2.6" fill="#FFFFFF" fillOpacity="0.7" />
      <circle cx="64" cy="80" r="2.6" fill="#FFFFFF" fillOpacity="0.4" />
    </svg>
  );
}
