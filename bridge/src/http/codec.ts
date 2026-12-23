import zlib from "node:zlib";
import type { IncomingMessage, ServerResponse } from "node:http";
import type { ZodType } from "zod";
import { BadRequestError, PayloadTooLargeError } from "../protocol/errors.js";
import type { EncodedJsonEntry } from "../protocol/types.js";

export const DEFAULT_MAX_JSON_BYTES = 16 * 1024 * 1024;

export class BoundedEtagCache {
  private readonly map = new Map<string, EncodedJsonEntry>();
  private readonly maxSize: number;

  constructor(maxSize = 48) {
    this.maxSize = maxSize;
  }

  get(etag: string): EncodedJsonEntry | undefined {
    return this.map.get(etag);
  }

  has(etag: string): boolean {
    return this.map.has(etag);
  }

  set(etag: string, entry: EncodedJsonEntry): void {
    if (this.map.has(etag)) this.map.delete(etag);
    this.map.set(etag, entry);
    while (this.map.size > this.maxSize) {
      const oldest = this.map.keys().next().value;
      if (oldest === undefined) break;
      this.map.delete(oldest);
    }
  }

  clear(): void {
    this.map.clear();
  }
}

export function sendEncodedJson(
  res: ServerResponse,
  status: number,
  entry: EncodedJsonEntry,
  req: IncomingMessage | null = null,
  extraHeaders: Record<string, string> = {},
): void {
  const acceptEnc = String(req?.headers?.["accept-encoding"] || "").toLowerCase();
  const headers: Record<string, string | number> = {
    "Content-Type": "application/json; charset=utf-8",
    "Cache-Control": "no-store",
    "Vary": "Accept-Encoding",
    ...extraHeaders,
  };
  if (entry.rawBuf.length >= 1024 && acceptEnc.includes("gzip")) {
    if (!entry.gzBuf) entry.gzBuf = zlib.gzipSync(entry.rawBuf, { level: 1 });
    headers["Content-Encoding"] = "gzip";
    headers["Content-Length"] = entry.gzBuf.length;
    res.writeHead(status, headers);
    res.end(entry.gzBuf);
    return;
  }
  headers["Content-Length"] = entry.rawBuf.length;
  res.writeHead(status, headers);
  res.end(entry.rawBuf);
}

export function sendJson(
  res: ServerResponse,
  status: number,
  data: unknown,
  req: IncomingMessage | null = null,
  extraHeaders: Record<string, string> = {},
  etagCache?: BoundedEtagCache,
): void {
  const etag = extraHeaders["ETag"];
  if (etag && etagCache) {
    let cached = etagCache.get(etag);
    if (!cached) {
      cached = { rawBuf: Buffer.from(JSON.stringify(data), "utf8"), gzBuf: null };
      etagCache.set(etag, cached);
    }
    sendEncodedJson(res, status, cached, req, extraHeaders);
    return;
  }
  sendEncodedJson(
    res,
    status,
    { rawBuf: Buffer.from(JSON.stringify(data), "utf8"), gzBuf: null },
    req,
    extraHeaders,
  );
}

export function sendNotModified(res: ServerResponse, etag: string): void {
  res.writeHead(304, { ETag: etag, "Cache-Control": "no-store" });
  res.end();
}

export function readJsonBody(
  req: IncomingMessage,
  maxBytes = DEFAULT_MAX_JSON_BYTES,
): Promise<Record<string, unknown>> {
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let size = 0;
    req.on("data", (chunk: Buffer) => {
      size += chunk.length;
      if (size > maxBytes) {
        reject(new PayloadTooLargeError("Request body too large"));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on("end", () => {
      const text = Buffer.concat(chunks).toString("utf8").trim();
      if (!text) {
        resolve({});
        return;
      }
      try {
        const parsed: unknown = JSON.parse(text);
        if (parsed === null || typeof parsed !== "object" || Array.isArray(parsed)) {
          reject(new BadRequestError("JSON body must be an object"));
          return;
        }
        resolve(parsed as Record<string, unknown>);
      } catch {
        reject(new BadRequestError("Invalid JSON body"));
      }
    });
    req.on("error", reject);
  });
}

export async function parseJsonBody<T>(
  req: IncomingMessage,
  schema: ZodType<T>,
  maxBytes = DEFAULT_MAX_JSON_BYTES,
): Promise<T> {
  const raw = await readJsonBody(req, maxBytes);
  return schema.parse(raw);
}
