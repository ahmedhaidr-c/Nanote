import { NextResponse } from "next/server";

export const dynamic = "force-static";

/** Lightweight health endpoint. */
export function GET() {
  return NextResponse.json({ status: "ok", app: "nanote-website" });
}
