import type { Metadata } from "next";
import { Geist, Geist_Mono } from "next/font/google";
import "./globals.css";

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export const metadata: Metadata = {
  title: "Nanote — Handwritten Notes & PDF Annotation for Android",
  description:
    "Nanote brings pressure-sensitive handwriting, PDF annotation and instant export to every Android device — beautifully fast, fully offline.",
  keywords: [
    "Nanote",
    "handwriting",
    "handwritten notes",
    "PDF annotation",
    "Android",
    "stylus",
    "Kotlin",
    "Jetpack Compose",
    "offline notes",
  ],
  authors: [{ name: "Nanote" }],
  openGraph: {
    title: "Nanote — Your ideas, written naturally.",
    description:
      "Pressure-sensitive handwriting, PDF annotation and instant export for every Android device — beautifully fast, fully offline.",
    siteName: "Nanote",
    type: "website",
  },
  twitter: {
    card: "summary",
    title: "Nanote — Your ideas, written naturally.",
    description:
      "Pressure-sensitive handwriting, PDF annotation and instant export for every Android device — beautifully fast, fully offline.",
  },
};

export default function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  return (
    <html lang="en" suppressHydrationWarning>
      <body
        className={`${geistSans.variable} ${geistMono.variable} antialiased bg-background text-foreground`}
      >
        {children}
      </body>
    </html>
  );
}
