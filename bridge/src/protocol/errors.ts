import { ZodError } from "zod";

/** Typed HTTP error hierarchy mapped uniformly by the bridge router. */
export class HttpError extends Error {
  readonly statusCode: number;
  readonly code: string;
  readonly details?: unknown;

  constructor(statusCode: number, message: string, code = "HTTP_ERROR", details?: unknown) {
    super(message);
    this.name = new.target.name;
    this.statusCode = statusCode;
    this.code = code;
    this.details = details;
  }
}

export class BadRequestError extends HttpError {
  constructor(message = "Bad request", details?: unknown) {
    super(400, message, "BAD_REQUEST", details);
  }
}

export class UnauthorizedError extends HttpError {
  constructor(message = "Unauthorized") {
    super(401, message, "UNAUTHORIZED");
  }
}

export class ForbiddenError extends HttpError {
  constructor(message = "Forbidden") {
    super(403, message, "FORBIDDEN");
  }
}

export class NotFoundError extends HttpError {
  constructor(message = "Not found") {
    super(404, message, "NOT_FOUND");
  }
}

export class MethodNotAllowedError extends HttpError {
  constructor(message = "Method not allowed") {
    super(405, message, "METHOD_NOT_ALLOWED");
  }
}

export class ConflictError extends HttpError {
  constructor(message = "Conflict") {
    super(409, message, "CONFLICT");
  }
}

export class PayloadTooLargeError extends HttpError {
  constructor(message = "Request body too large") {
    super(413, message, "PAYLOAD_TOO_LARGE");
  }
}

export class ServiceUnavailableError extends HttpError {
  constructor(message = "Service unavailable") {
    super(503, message, "SERVICE_UNAVAILABLE");
  }
}

export interface NormalizedHttpError {
  statusCode: number;
  message: string;
  details?: unknown;
}

export function normalizeHttpError(err: unknown): NormalizedHttpError {
  if (err instanceof HttpError) {
    return { statusCode: err.statusCode, message: err.message, details: err.details };
  }
  if (err instanceof ZodError) {
    const issues = err.issues.map((i) => ({
      path: i.path.join("."),
      message: i.message,
    }));
    const first = issues[0];
    const summary = first
      ? (first.path ? `${first.path}: ${first.message}` : first.message)
      : "Invalid request payload";
    return { statusCode: 400, message: summary, details: issues };
  }
  if (err && typeof err === "object") {
    const rec = err as Record<string, unknown>;
    const rawCode = typeof rec["statusCode"] === "number"
      ? rec["statusCode"]
      : (typeof rec["status"] === "number" ? rec["status"] : 500);
    const statusCode = rawCode >= 400 && rawCode <= 599 ? rawCode : 500;
    const message = typeof rec["message"] === "string" && rec["message"]
      ? rec["message"]
      : String(err);
    return { statusCode, message };
  }
  return { statusCode: 500, message: String(err) };
}
