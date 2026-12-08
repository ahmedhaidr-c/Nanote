import { Navbar } from "@/components/nanote/navbar";
import { Hero } from "@/components/nanote/hero";
import { LiveDemo } from "@/components/nanote/live-demo";
import { Features } from "@/components/nanote/features";
import { TechStrip } from "@/components/nanote/tech-strip";
import { DownloadSection } from "@/components/nanote/download";
import { SiteFooter } from "@/components/nanote/footer";
import { SmoothScroll } from "@/components/nanote/smooth-scroll";

export default function Home() {
  return (
    <div id="top" dir="ltr" className="flex min-h-screen flex-col bg-white">
      <SmoothScroll />
      <Navbar />
      <main className="flex-1">
        <Hero />
        <LiveDemo />
        <Features />
        <TechStrip />
        <DownloadSection />
      </main>
      <SiteFooter />
    </div>
  );
}
