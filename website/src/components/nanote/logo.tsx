import { NanoteMark } from "./icon";

interface LogoProps {
  size?: number;
  className?: string;
}

export function Logo({ size = 36, className }: LogoProps) {
  return (
    <span className={`flex items-center gap-2.5 ${className ?? ""}`}>
      <NanoteMark
        size={size}
        className="rounded-[0.6rem] shadow-md shadow-blue-950/25 ring-1 ring-white/40"
      />
      <span className="text-lg font-bold tracking-tight text-slate-900">
        Nanote
      </span>
    </span>
  );
}
