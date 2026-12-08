"use client";

import { useEffect, useState } from "react";
import {
  CircleCheck,
  Download,
  FileDown,
  Github,
  ShieldAlert,
  Smartphone,
} from "lucide-react";
import { Reveal } from "./reveal";
import { NanoteMark } from "./icon";
import { GITHUB_LATEST_RELEASE_API, GITHUB_RELEASES_URL } from "./constants";

/** APK served directly from this site (the default, always fastest). Single
 *  source of truth — the heading, the file name and the button all use these
 *  constants, so they can never disagree with what the user downloads.
 *  If the file is ever absent from a deployment, the button transparently
 *  falls back to the identical APK on GitHub Releases. */
const LOCAL_APK_URL = "/downloads/Nanote-v2.2.1.apk";
const LOCAL_APK_VERSION = "2.2.1";
const LOCAL_APK_SIZE_MB = "51.7";
const LOCAL_APK_FILE = `Nanote-v${LOCAL_APK_VERSION}.apk`;

interface ReleaseInfo {
  tag: string;
  apkUrl: string;
}

type FetchState = "loading" | "ready" | "fallback";

interface ReleaseAsset {
  name?: string;
  browser_download_url?: string;
}

const INSTALL_STEPS = [
  {
    icon: FileDown,
    title: "Download the APK",
    description:
      `Tap the download button and save ${LOCAL_APK_FILE} (about ${LOCAL_APK_SIZE_MB} MB — includes the offline translation + learning engines and the universal stylus system).`,
  },
  {
    icon: ShieldAlert,
    title: "Installs over v1.2.0 / v1.3.0",
    description:
      "Same signing key — install right on top and keep your notes. Only v1.1.0 (different key) must be removed first.",
  },
  {
    icon: CircleCheck,
    title: "Install & start writing",
    description:
      "Allow unknown sources if asked, open the file, tap Install and launch Nanote.",
  },
] as const;

/** Soft gradient glows that replace the old hero-photo texture inside the
 *  download card — zero asset bytes, same depth. */
const CARD_GLOW_STYLE = {
  backgroundImage: [
    "radial-gradient(38rem 22rem at 85% 10%, rgba(125, 211, 252, 0.18), transparent 60%)",
    "radial-gradient(34rem 24rem at 8% 95%, rgba(30, 99, 224, 0.28), transparent 64%)",
  ].join(", "),
} as const;

const DOWNLOAD_BUTTON_CLASSES =
  "inline-flex items-center justify-center gap-2.5 rounded-full bg-gradient-to-r from-sky-400 via-blue-500 to-blue-600 px-8 py-3.5 text-base font-bold text-white shadow-xl shadow-sky-500/30 transition-all hover:scale-[1.03] hover:shadow-2xl hover:shadow-sky-400/40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white focus-visible:ring-offset-2 focus-visible:ring-offset-blue-950 active:scale-[0.99]";

const SECONDARY_LINK_CLASSES =
  "inline-flex items-center justify-center gap-2 rounded-full bg-white/10 px-5 py-2.5 text-sm font-semibold text-blue-50 ring-1 ring-white/25 transition-all hover:bg-white/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white";

export function DownloadSection() {
  const [state, setState] = useState<FetchState>("loading");
  const [info, setInfo] = useState<ReleaseInfo | null>(null);
  // The APK link: the locally served file by default, switched to the GitHub
  // Releases asset only when the local file is missing from this deployment.
  const [apkUrl, setApkUrl] = useState<string>(LOCAL_APK_URL);

  useEffect(() => {
    let cancelled = false;

    const checkDownload = async () => {
      // 1) Ask GitHub for the latest release (also powers the tag display).
      let releaseApkUrl: string | null = null;
      try {
        const res = await fetch(GITHUB_LATEST_RELEASE_API, {
          headers: { Accept: "application/vnd.github+json" },
        });
        if (!res.ok) {
          throw new Error(`GitHub responded with status ${res.status}`);
        }
        const data = (await res.json()) as {
          tag_name?: string;
          assets?: ReleaseAsset[];
        };
        const apk = (data.assets ?? []).find(
          (asset) =>
            typeof asset.name === "string" &&
            asset.name.toLowerCase().endsWith(".apk")
        );
        if (!apk?.browser_download_url) {
          throw new Error("Latest release has no APK asset yet");
        }
        releaseApkUrl = apk.browser_download_url;
        if (cancelled) return;
        setInfo({ tag: data.tag_name ?? "latest", apkUrl: releaseApkUrl });
        setState("ready");
      } catch {
        if (!cancelled) {
          setState("fallback");
        }
      }

      // 2) Verify the locally served APK actually exists. If it does not
      //    (e.g. a deployment built from the repo without the APK), fall
      //    back to the identical file on GitHub Releases so the button
      //    never dead-ends.
      if (releaseApkUrl) {
        try {
          const res = await fetch(LOCAL_APK_URL, { method: "HEAD" });
          if (!res.ok && !cancelled) {
            setApkUrl(releaseApkUrl);
          }
        } catch {
          // Local HEAD failed entirely — keep the GitHub asset.
          if (!cancelled) {
            setApkUrl(releaseApkUrl);
          }
        }
      }
    };

    checkDownload();
    return () => {
      cancelled = true;
    };
  }, []);

  const version = LOCAL_APK_VERSION;

  return (
    <section
      id="download"
      aria-labelledby="download-heading"
      className="scroll-mt-20 bg-white py-20 sm:py-24"
    >
      <div className="mx-auto w-full max-w-6xl px-4 sm:px-6">
        <Reveal className="mx-auto max-w-2xl text-center">
          <p className="text-xs font-semibold uppercase tracking-[0.2em] text-blue-600">
            Download
          </p>
          <h2
            id="download-heading"
            className="mt-3 text-3xl font-bold tracking-tight text-slate-900 sm:text-4xl"
          >
            Get Nanote on Android
          </h2>
          <p className="mt-4 text-base leading-relaxed text-slate-600 sm:text-lg">
            Free, open source and always will be. One APK — no app store
            required.
          </p>
        </Reveal>

        <Reveal delay={0.1} className="mt-12">
          <div className="relative mx-auto max-w-4xl overflow-hidden rounded-3xl bg-gradient-to-br from-[#0B3A8F] via-[#123E9C] to-[#1E63E0] p-8 shadow-2xl shadow-blue-900/30 sm:p-12">
            <div
              aria-hidden="true"
              className="absolute inset-0"
              style={CARD_GLOW_STYLE}
            />
            <div
              aria-hidden="true"
              className="absolute inset-0 bg-gradient-to-br from-[#0B3A8F]/70 via-[#0B3A8F]/30 to-transparent"
            />

            <div className="relative">
              <div className="flex flex-col items-center gap-8 text-center sm:flex-row sm:gap-10 sm:text-left">
                <NanoteMark
                  size={104}
                  className="shrink-0 rounded-[1.6rem] shadow-2xl shadow-blue-950/60 ring-1 ring-white/25"
                />
                <div className="flex-1">
                  <h3 className="text-2xl font-bold tracking-tight text-white sm:text-3xl">
                    Nanote {version} for Android
                  </h3>
                  <p className="mt-2 flex flex-wrap items-center justify-center gap-x-2 gap-y-1 text-sm text-blue-100/85 sm:justify-start">
                    <Smartphone className="size-4" aria-hidden="true" />
                    Requires Android 8.0+ · Free &amp; open source
                  </p>

                  <div className="mt-6">
                    <p className="text-sm font-medium text-blue-100/90">
                      Latest release · v{LOCAL_APK_VERSION} ·{" "}
                      {LOCAL_APK_SIZE_MB} MB APK
                    </p>
                    <div className="mt-3 flex flex-col items-center gap-3 sm:items-start sm:gap-4">
                      <a
                        href={apkUrl}
                        download={LOCAL_APK_FILE}
                        target="_blank"
                        rel="noreferrer"
                        className={DOWNLOAD_BUTTON_CLASSES}
                      >
                        <Download className="size-5" aria-hidden="true" />
                        Download APK
                      </a>
                      <a
                        href={GITHUB_RELEASES_URL}
                        target="_blank"
                        rel="noreferrer"
                        className={SECONDARY_LINK_CLASSES}
                      >
                        <Github className="size-4" aria-hidden="true" />
                        GitHub releases
                        {/* Only surface the GitHub tag when it matches the
                            version this site serves, so the two never appear
                            to disagree (e.g. "v2.2.1" here vs "v2.2.0"
                            there). */}
                        {state === "ready" && info?.tag === `v${LOCAL_APK_VERSION}`
                          ? ` · ${info.tag}`
                          : ""}
                      </a>
                    </div>
                  </div>
                </div>
              </div>

              <ol className="mt-10 grid gap-6 border-t border-white/15 pt-8 sm:grid-cols-3">
                {INSTALL_STEPS.map((step, index) => (
                  <li key={step.title} className="flex items-start gap-3.5">
                    <span className="flex size-8 shrink-0 items-center justify-center rounded-full bg-white/10 text-xs font-bold text-white ring-1 ring-white/25">
                      {index + 1}
                    </span>
                    <div>
                      <p className="flex items-center gap-1.5 text-sm font-semibold text-white">
                        <step.icon className="size-4 text-sky-300" aria-hidden="true" />
                        {step.title}
                      </p>
                      <p className="mt-1 text-sm leading-relaxed text-blue-100/75">
                        {step.description}
                      </p>
                    </div>
                  </li>
                ))}
              </ol>
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  );
}
