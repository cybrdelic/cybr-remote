import crypto from "node:crypto";
import type { IncomingMessage } from "node:http";

/** Constant-time bearer token comparison preventing timing side-channels. */
export function tokenMatches(candidate: string, expectedToken: string): boolean {
  const raw = String(candidate || "").trim();
  if (!raw || !expectedToken) return false;
  const a = Buffer.from(raw, "utf8");
  const b = Buffer.from(expectedToken, "utf8");
  return a.length === b.length && crypto.timingSafeEqual(a, b);
}

export function isAuthorized(req: IncomingMessage, expectedToken: string): boolean {
  const auth = req.headers["authorization"] || "";
  if (typeof auth !== "string" || !auth.startsWith("Bearer ")) return false;
  return tokenMatches(auth.slice(7), expectedToken);
}

export function getPreviewCookieToken(req: IncomingMessage): string {
  const rawCookie = String(req.headers["cookie"] || "");
  for (const part of rawCookie.split(";")) {
    const idx = part.indexOf("=");
    if (idx <= 0) continue;
    if (part.slice(0, idx).trim() === "cybr_preview_token") {
      const value = part.slice(idx + 1).trim();
      try {
        return decodeURIComponent(value);
      } catch {
        return value;
      }
    }
  }
  return "";
}

export interface PreviewAuthResult {
  ok: boolean;
  fromQuery: boolean;
}

/**
 * Preview proxy accepts Bearer header, one-time `?token=` bootstrap (sets HttpOnly cookie),
 * or existing `cybr_preview_token` cookie so embedded WebView sub-resources authenticate seamlessly.
 */
export function isPreviewRequestAuthorized(
  req: IncomingMessage,
  url: URL,
  expectedToken: string,
): PreviewAuthResult {
  if (isAuthorized(req, expectedToken)) return { ok: true, fromQuery: false };
  const qTok = url.searchParams.get("token") || "";
  if (qTok && tokenMatches(qTok, expectedToken)) return { ok: true, fromQuery: true };
  const cTok = getPreviewCookieToken(req);
  if (cTok && tokenMatches(cTok, expectedToken)) return { ok: true, fromQuery: false };
  return { ok: false, fromQuery: false };
}
