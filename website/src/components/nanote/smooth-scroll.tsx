"use client";

import { useEffect } from "react";

export function SmoothScroll() {
  useEffect(() => {
    const root = document.documentElement;
    root.style.scrollBehavior = "smooth";
    // Note: sections already carry `scroll-mt-20` (80px) so the sticky
    // 64px navbar never covers their headings — no extra scroll padding
    // needed here (adding both would double the offset to 160px).
    return () => {
      root.style.scrollBehavior = "";
    };
  }, []);

  return null;
}
