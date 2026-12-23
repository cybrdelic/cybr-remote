import type { HttpRouter } from "../http/router.js";
import { parseJsonBody, sendJson } from "../http/codec.js";
import { ConflictError, NotFoundError } from "../protocol/errors.js";
import { QueueEnqueueSchema, QueueItemPatchSchema, QueuePauseSchema } from "../protocol/schemas.js";
import type { BridgeRouteDeps } from "../protocol/types.js";

export function registerQueueRoutes(router: HttpRouter, deps: BridgeRouteDeps): void {
  router.patch("/api/conversations/:id/queue/:qid", async ({ req, res, params }) => {
    const id = params["id"]!;
    const qid = params["qid"]!;
    const body = await parseJsonBody(req, QueueItemPatchSchema);

    if (body.action === "send_now" || body.action === "steer") {
      if (deps.messageQueue["isDispatching"](id)) {
        throw new ConflictError("Already sending a queued message for this chat");
      }
      deps.messageQueue["markDispatching"](id, true);
      try {
        const removed = deps.messageQueue["removeItem"](id, qid);
        if (!removed.removed) {
          throw new NotFoundError("Queued message not found");
        }
        const item = removed.removed;
        const textToSend = typeof body.text === "string" && body.text.trim() ? body.text : item.text;
        try {
          const dispatched = await deps.dispatchMessageToConversation(id, {
            prompt: textToSend,
            attachments: item.attachments,
            model: item.model,
            effort: item.effort,
            reasoningEffort: "",
            approvalMode: item.approvalMode,
            mode: body.action === "steer" ? "steer" : (item.mode || "send"),
          });
          deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
          sendJson(res, 200, { ok: true, dispatched, queue: removed.queue });
        } catch (err: any) {
          if (err?.noAutomaticRetry) {
            deps.messageQueue["recordRetryOrPause"](id, item, { error: err.message, pauseImmediately: true });
          } else {
            deps.messageQueue["requeueFront"](id, item);
          }
          sendJson(res, err?.statusCode || 500, {
            error: err?.message || "Dispatch failed",
            queue: deps.messageQueue["getQueue"](id),
          });
        }
      } finally {
        deps.messageQueue["markDispatching"](id, false);
      }
      return;
    }

    const result = deps.messageQueue["updateItem"](id, qid, {
      ...(typeof body.text === "string" || typeof body.prompt === "string" ? { text: body.text ?? body.prompt } : {}),
      ...(body.direction ? { direction: body.direction } : {}),
      ...(typeof body.index === "number" ? { index: body.index } : {}),
      ...(typeof body.mode === "string" ? { mode: body.mode } : {}),
    });
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, { ok: true, ...result });
  });

  router.delete("/api/conversations/:id/queue/:qid", ({ res, params }) => {
    const id = params["id"]!;
    const qid = params["qid"]!;
    const result = deps.messageQueue["removeItem"](id, qid);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, { ok: true, ...result });
  });

  router.get("/api/conversations/:id/queue", ({ res, params }) => {
    const id = params["id"]!;
    sendJson(res, 200, { convId: id, ...deps.messageQueue["getQueue"](id) });
  });

  router.post("/api/conversations/:id/queue", async ({ req, res, params }) => {
    const id = params["id"]!;
    const body = await parseJsonBody(req, QueueEnqueueSchema);
    if (body.pauseQueue) deps.messageQueue["setPaused"](id, true);
    const result = deps.messageQueue["enqueue"](id, {
      text: body.prompt ?? body.text ?? "",
      attachments: body.attachments,
      mode: body.mode,
      model: body.model,
      effort: body.effort || body.reasoningEffort,
      approvalMode: body.approvalMode,
    });
    if (!result.queue.paused) deps.scheduleQueueDrain(id, 120);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, { ok: true, ...result });
  });

  router.patch("/api/conversations/:id/queue", async ({ req, res, params }) => {
    const id = params["id"]!;
    const body = await parseJsonBody(req, QueuePauseSchema);
    const queue = deps.messageQueue["setPaused"](id, body.paused);
    if (!body.paused) deps.scheduleQueueDrain(id, 100);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, { ok: true, queue });
  });

  router.delete("/api/conversations/:id/queue", ({ res, params }) => {
    const id = params["id"]!;
    const queue = deps.messageQueue["clearQueue"](id);
    deps.feedCoordinator["notifyListChanged"](id, { extraEvents: ["transcript_dirty"] });
    sendJson(res, 200, { ok: true, queue });
  });
}
