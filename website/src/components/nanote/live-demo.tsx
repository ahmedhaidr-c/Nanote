"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import {
  Download,
  Eraser,
  Hand,
  Highlighter,
  PenTool,
  Trash2,
  Undo2,
} from "lucide-react";
import { Separator } from "@/components/ui/separator";
import { Slider } from "@/components/ui/slider";
import { cn } from "@/lib/utils";
import { Reveal } from "./reveal";

type ToolId = "pen" | "highlighter" | "eraser";
type InkTool = Exclude<ToolId, "eraser">;

interface Point {
  x: number;
  y: number;
  p: number;
}

interface Stroke {
  tool: InkTool;
  color: string;
  size: number;
  points: Point[];
}

const INK_COLORS = [
  "#0B1220",
  "#1E63E0",
  "#0EA5E9",
  "#16A34A",
  "#F59E0B",
  "#DC2626",
  "#DB2777",
  "#7C3AED",
] as const;

const PAPER_LINE_SPACING = 40;
const PAPER_MARGIN_X = 64;
const ERASER_RADIUS = 8;

const PAPER_BACKGROUND = {
  backgroundColor: "#ffffff",
  backgroundImage:
    "repeating-linear-gradient(to bottom, transparent, transparent 39px, #DBEAFE 39px, #DBEAFE 40px), linear-gradient(to right, transparent, transparent 63px, #FECACA 63px, #FECACA 64px, transparent 64px)",
};

function drawStroke(ctx: CanvasRenderingContext2D, stroke: Stroke) {
  const { points, tool, color, size } = stroke;
  if (points.length === 0) return;

  ctx.lineJoin = "round";
  ctx.lineCap = "round";
  ctx.strokeStyle = color;

  if (tool === "highlighter") {
    ctx.save();
    ctx.globalAlpha = 0.35;
    ctx.lineWidth = Math.max(10, size * 4);
    ctx.beginPath();
    ctx.moveTo(points[0].x, points[0].y);
    let prev = points[0];
    for (let i = 1; i < points.length; i++) {
      const curr = points[i];
      const midX = (prev.x + curr.x) / 2;
      const midY = (prev.y + curr.y) / 2;
      ctx.quadraticCurveTo(prev.x, prev.y, midX, midY);
      prev = curr;
    }
    ctx.lineTo(prev.x, prev.y);
    ctx.stroke();
    ctx.restore();
    return;
  }

  if (points.length === 1) {
    const pt = points[0];
    ctx.beginPath();
    ctx.fillStyle = color;
    ctx.arc(
      pt.x,
      pt.y,
      Math.max(0.5, (size * (0.45 + 0.8 * pt.p)) / 2),
      0,
      Math.PI * 2
    );
    ctx.fill();
    return;
  }

  // Pen: midpoint quadratic smoothing with pressure-based width
  let prevMid = points[0];
  for (let i = 1; i < points.length; i++) {
    const prev = points[i - 1];
    const curr = points[i];
    const midX = (prev.x + curr.x) / 2;
    const midY = (prev.y + curr.y) / 2;
    ctx.beginPath();
    ctx.lineWidth = Math.max(0.7, size * (0.45 + 0.8 * prev.p));
    ctx.moveTo(prevMid.x, prevMid.y);
    ctx.quadraticCurveTo(prev.x, prev.y, midX, midY);
    ctx.stroke();
    prevMid = { x: midX, y: midY, p: 0 };
  }
}

function distToSegment(p: Point, a: Point, b: Point): number {
  const dx = b.x - a.x;
  const dy = b.y - a.y;
  const lenSq = dx * dx + dy * dy;
  if (lenSq === 0) return Math.hypot(p.x - a.x, p.y - a.y);
  let t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq;
  t = Math.max(0, Math.min(1, t));
  return Math.hypot(p.x - (a.x + t * dx), p.y - (a.y + t * dy));
}

function strokeHit(stroke: Stroke, target: Point, radius: number): boolean {
  const halfWidth =
    stroke.tool === "highlighter"
      ? Math.max(10, stroke.size * 4) / 2
      : stroke.size / 2;
  const pts = stroke.points;
  if (pts.length === 1) {
    return distToSegment(target, pts[0], pts[0]) <= radius + halfWidth;
  }
  for (let i = 1; i < pts.length; i++) {
    if (distToSegment(target, pts[i - 1], pts[i]) <= radius + halfWidth) {
      return true;
    }
  }
  return false;
}

export function LiveDemo() {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const strokesRef = useRef<Stroke[]>([]);
  // In-progress ink strokes, keyed by pointer id, so two simultaneous
  // pointers (e.g. two fingers on a tablet) can never overwrite each
  // other's stroke — the old single-stroke ref silently dropped the first
  // pointer's ink the moment a second finger landed.
  const activeStrokesRef = useRef<Map<number, Stroke>>(new Map());
  // Every pointer currently held down (pen strokes and eraser drags).
  const activePointersRef = useRef<Set<number>>(new Set());

  const [tool, setTool] = useState<ToolId>("pen");
  const [color, setColor] = useState<string>(INK_COLORS[1]);
  const [size, setSize] = useState(4);
  const [strokeCount, setStrokeCount] = useState(0);
  const [isDrawing, setIsDrawing] = useState(false);

  const renderAll = useCallback(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    if (!ctx) return;
    const dpr = window.devicePixelRatio || 1;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
    ctx.clearRect(0, 0, canvas.width / dpr, canvas.height / dpr);
    for (const stroke of strokesRef.current) {
      drawStroke(ctx, stroke);
    }
    for (const stroke of activeStrokesRef.current.values()) {
      drawStroke(ctx, stroke);
    }
  }, []);

  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const resize = () => {
      const rect = canvas.getBoundingClientRect();
      const dpr = window.devicePixelRatio || 1;
      canvas.width = Math.max(1, Math.round(rect.width * dpr));
      canvas.height = Math.max(1, Math.round(rect.height * dpr));
      renderAll();
    };
    resize();
    const observer = new ResizeObserver(resize);
    observer.observe(canvas);
    return () => observer.disconnect();
  }, [renderAll]);

  const getPoint = (e: React.PointerEvent<HTMLCanvasElement>): Point => {
    const rect = e.currentTarget.getBoundingClientRect();
    return {
      x: e.clientX - rect.left,
      y: e.clientY - rect.top,
      p: e.pressure > 0 ? e.pressure : 0.5,
    };
  };

  const eraseAt = (target: Point) => {
    const strokes = strokesRef.current;
    const remaining = strokes.filter(
      (stroke) => !strokeHit(stroke, target, ERASER_RADIUS)
    );
    if (remaining.length !== strokes.length) {
      strokesRef.current = remaining;
      setStrokeCount(remaining.length);
      renderAll();
    }
  };

  const handlePointerDown = (e: React.PointerEvent<HTMLCanvasElement>) => {
    e.preventDefault();
    e.currentTarget.setPointerCapture(e.pointerId);
    activePointersRef.current.add(e.pointerId);
    setIsDrawing(true);
    const pt = getPoint(e);
    if (tool === "eraser") {
      eraseAt(pt);
      return;
    }
    activeStrokesRef.current.set(e.pointerId, {
      tool,
      color,
      size,
      points: [pt],
    });
    renderAll();
  };

  const handlePointerMove = (e: React.PointerEvent<HTMLCanvasElement>) => {
    if (!activePointersRef.current.has(e.pointerId)) return;
    const current = activeStrokesRef.current.get(e.pointerId);
    if (!current) {
      // This pointer is an eraser drag (or its ink was cleared mid-gesture).
      if (tool === "eraser") {
        e.preventDefault();
        eraseAt(getPoint(e));
      }
      return;
    }
    e.preventDefault();
    const rect = e.currentTarget.getBoundingClientRect();
    const native = e.nativeEvent as PointerEvent & {
      getCoalescedEvents?: () => PointerEvent[];
    };
    const coalesced =
      typeof native.getCoalescedEvents === "function"
        ? native.getCoalescedEvents()
        : [];
    if (coalesced.length > 0) {
      for (const ev of coalesced) {
        current.points.push({
          x: ev.clientX - rect.left,
          y: ev.clientY - rect.top,
          p: ev.pressure > 0 ? ev.pressure : 0.5,
        });
      }
    } else {
      current.points.push(getPoint(e));
    }
    renderAll();
  };

  const finishStroke = (e: React.PointerEvent<HTMLCanvasElement>) => {
    const active = activeStrokesRef.current.get(e.pointerId);
    if (active) {
      activeStrokesRef.current.delete(e.pointerId);
      strokesRef.current.push(active);
      setStrokeCount(strokesRef.current.length);
    }
    activePointersRef.current.delete(e.pointerId);
    if (activePointersRef.current.size === 0) {
      setIsDrawing(false);
    }
    renderAll();
  };

  const handleUndo = () => {
    strokesRef.current.pop();
    setStrokeCount(strokesRef.current.length);
    renderAll();
  };

  const handleClear = () => {
    strokesRef.current = [];
    activeStrokesRef.current.clear();
    activePointersRef.current.clear();
    setStrokeCount(0);
    setIsDrawing(false);
    renderAll();
  };

  const handleDownload = () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const rect = canvas.getBoundingClientRect();
    const scale = canvas.width / Math.max(1, rect.width);
    const out = document.createElement("canvas");
    out.width = canvas.width;
    out.height = canvas.height;
    const ctx = out.getContext("2d");
    if (!ctx) return;
    ctx.fillStyle = "#ffffff";
    ctx.fillRect(0, 0, out.width, out.height);
    ctx.strokeStyle = "#DBEAFE";
    ctx.lineWidth = Math.max(1, scale);
    for (let y = PAPER_LINE_SPACING * scale; y < out.height; y += PAPER_LINE_SPACING * scale) {
      ctx.beginPath();
      ctx.moveTo(0, y);
      ctx.lineTo(out.width, y);
      ctx.stroke();
    }
    ctx.strokeStyle = "#FECACA";
    ctx.beginPath();
    ctx.moveTo(PAPER_MARGIN_X * scale, 0);
    ctx.lineTo(PAPER_MARGIN_X * scale, out.height);
    ctx.stroke();
    ctx.drawImage(canvas, 0, 0);
    const url = out.toDataURL("image/png");
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = "nanote-drawing.png";
    document.body.appendChild(anchor);
    anchor.click();
    anchor.remove();
  };

  const hasInk = strokeCount > 0 || isDrawing;

  const tools: Array<{ id: ToolId; label: string; icon: typeof PenTool }> = [
    { id: "pen", label: "Pen", icon: PenTool },
    { id: "highlighter", label: "Highlighter", icon: Highlighter },
    { id: "eraser", label: "Eraser", icon: Eraser },
  ];

  return (
    <section
      id="demo"
      aria-labelledby="demo-heading"
      className="scroll-mt-20 bg-white py-20 sm:py-24"
    >
      <div className="mx-auto w-full max-w-6xl px-4 sm:px-6">
        <Reveal className="mx-auto max-w-2xl text-center">
          <p className="text-xs font-semibold uppercase tracking-[0.2em] text-blue-600">
            Live demo
          </p>
          <h2
            id="demo-heading"
            className="mt-3 text-3xl font-bold tracking-tight text-slate-900 sm:text-4xl"
          >
            Feel the ink. Right here, right now.
          </h2>
          <p className="mt-4 text-base leading-relaxed text-slate-600 sm:text-lg">
            A taste of the Nanote experience running in your browser — pen,
            highlighter and eraser included.
          </p>
        </Reveal>

        <Reveal delay={0.1} className="mt-10">
          <div className="mx-auto max-w-4xl overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xl shadow-blue-900/10">
            {/* Toolbar */}
            <div className="flex flex-wrap items-center gap-x-3 gap-y-2.5 border-b border-slate-200/80 bg-slate-50/80 px-3 py-2.5 sm:px-4">
              <div
                role="group"
                aria-label="Drawing tools"
                className="flex items-center gap-1 rounded-xl border border-slate-200 bg-white p-1 shadow-sm"
              >
                {tools.map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => setTool(item.id)}
                    aria-label={`${item.label} tool`}
                    aria-pressed={tool === item.id}
                    title={item.label}
                    className={cn(
                      "inline-flex size-9 items-center justify-center rounded-lg transition-all focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500",
                      tool === item.id
                        ? "bg-blue-600 text-white shadow-md shadow-blue-600/30"
                        : "text-slate-500 hover:bg-blue-50 hover:text-blue-700"
                    )}
                  >
                    <item.icon className="size-4" aria-hidden="true" />
                  </button>
                ))}
              </div>

              <Separator orientation="vertical" className="hidden h-8 sm:block" />

              <div
                role="group"
                aria-label="Ink colors"
                className="flex items-center gap-1.5"
              >
                {INK_COLORS.map((c) => (
                  <button
                    key={c}
                    type="button"
                    onClick={() => {
                      setColor(c);
                      if (tool === "eraser") setTool("pen");
                    }}
                    aria-label={`Ink color ${c}`}
                    aria-pressed={color === c}
                    className={cn(
                      "size-6 rounded-full transition-transform hover:scale-110 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2",
                      color === c
                        ? "ring-2 ring-slate-900 ring-offset-2"
                        : "ring-1 ring-slate-300"
                    )}
                    style={{ backgroundColor: c }}
                  />
                ))}
              </div>

              <Separator orientation="vertical" className="hidden h-8 sm:block" />

              <div className="flex items-center gap-2.5">
                <span className="text-xs font-medium text-slate-500">Size</span>
                <Slider
                  value={[size]}
                  onValueChange={(value) => setSize(value[0] ?? size)}
                  min={1}
                  max={16}
                  step={1}
                  className="w-24 sm:w-28"
                  aria-label="Stroke size"
                />
                <span className="w-5 text-right text-xs font-semibold tabular-nums text-slate-700">
                  {size}
                </span>
              </div>

              <div className="ml-auto flex items-center gap-1.5">
                <button
                  type="button"
                  onClick={handleUndo}
                  aria-label="Undo last stroke"
                  title="Undo"
                  disabled={strokeCount === 0}
                  className="inline-flex size-9 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-blue-50 hover:text-blue-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 disabled:opacity-40"
                >
                  <Undo2 className="size-4" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  onClick={handleClear}
                  aria-label="Clear canvas"
                  title="Clear"
                  disabled={strokeCount === 0}
                  className="inline-flex size-9 items-center justify-center rounded-lg text-slate-600 transition-colors hover:bg-blue-50 hover:text-blue-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 disabled:opacity-40"
                >
                  <Trash2 className="size-4" aria-hidden="true" />
                </button>
                <button
                  type="button"
                  onClick={handleDownload}
                  aria-label="Download drawing as PNG"
                  title="Download PNG"
                  className="inline-flex h-9 items-center gap-2 rounded-lg bg-blue-600 px-3 text-sm font-semibold text-white shadow-md shadow-blue-600/25 transition-all hover:bg-blue-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-blue-500 focus-visible:ring-offset-2 active:scale-[0.97]"
                >
                  <Download className="size-4" aria-hidden="true" />
                  <span className="hidden sm:inline">Download PNG</span>
                </button>
              </div>
            </div>

            {/* Paper canvas */}
            <div
              className="relative h-[340px] w-full sm:h-[440px]"
              style={PAPER_BACKGROUND}
            >
              <canvas
                ref={canvasRef}
                className={cn(
                  "absolute inset-0 h-full w-full touch-none",
                  tool === "eraser" ? "cursor-cell" : "cursor-crosshair"
                )}
                aria-label="Drawing canvas — draw with your mouse, finger or stylus"
                onPointerDown={handlePointerDown}
                onPointerMove={handlePointerMove}
                onPointerUp={finishStroke}
                onPointerCancel={finishStroke}
              />
              {!hasInk && (
                <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
                  <p className="rounded-full border border-blue-100 bg-white/90 px-5 py-2 text-sm font-medium text-blue-700 shadow-sm">
                    Pick a tool and start drawing
                  </p>
                </div>
              )}
            </div>

            {/* Hint */}
            <div className="flex items-center justify-center gap-2 border-t border-slate-200/80 bg-slate-50/80 px-4 py-3">
              <Hand className="size-4 text-blue-600" aria-hidden="true" />
              <p className="text-sm text-slate-600">
                Draw with your mouse, finger or stylus — just like in the app
              </p>
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  );
}
