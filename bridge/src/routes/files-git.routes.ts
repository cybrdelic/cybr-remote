import fs from "node:fs";
import path from "node:path";
import type { HttpRouter } from "../http/router.js";
import { parseJsonBody, sendJson } from "../http/codec.js";
import { BadRequestError, MethodNotAllowedError, NotFoundError } from "../protocol/errors.js";
import { GitActionSchema } from "../protocol/schemas.js";
import type { BridgeRouteDeps } from "../protocol/types.js";

const IMAGE_EXTS = new Set([".png", ".jpg", ".jpeg", ".webp", ".gif", ".bmp", ".svg"]);
const VIDEO_EXTS = new Set([".mp4", ".webm", ".mov", ".m4v", ".mkv", ".avi", ".3gp"]);
const AUDIO_EXTS = new Set([".mp3", ".wav", ".m4a", ".ogg", ".oga", ".aac", ".flac", ".opus"]);

export function registerFilesAndGitRoutes(router: HttpRouter, deps: BridgeRouteDeps): void {
  router.get("/api/workspaces", async ({ res }) => {
    await Promise.allSettled([
      deps.codexManager["isConfigured"]() && deps.codexManager["metaByRawId"].size === 0
        ? deps.codexManager["listThreads"]({ limit: 35, archived: false })
        : Promise.resolve(),
      deps.claudeManager["isConfigured"]() && deps.claudeManager["metaByRawId"].size === 0
        ? deps.claudeManager["listSessions"]({ limit: 45, archived: false })
        : Promise.resolve(),
    ]);
    sendJson(res, 200, deps.workspaceTools["buildWorkspacesDirectory"]());
  });

  const handleGlobalUpload = async ({ req, res, url }: { req: any; res: any; url: URL }) => {
    sendJson(res, 200, await deps.workspaceTools["processUploadHttp"](req, url, ""));
  };
  router.post("/api/uploads", handleGlobalUpload);
  router.post("/api/files/upload", handleGlobalUpload);

  router.get("/api/files", async ({ res, url }) => {
    sendJson(res, 200, await deps.workspaceTools["listWorkspaceFiles"]("_workspace", url.searchParams.get("q") || "", {
      cwd: url.searchParams.get("cwd") || "",
      dir: url.searchParams.get("dir") || "",
      scope: url.searchParams.get("scope") || "all",
    }));
  });

  router.post("/api/conversations/:id/upload", async ({ req, res, url, params }) => {
    sendJson(res, 200, await deps.workspaceTools["processUploadHttp"](req, url, params["id"]!));
  });

  router.on(["GET", "HEAD", "DELETE", "PUT"], "/api/conversations/:id/file", async ({ req, res, url, params }) => {
    const id = params["id"]!;
    await deps.workspaceTools["serveConversationFile"](req, res, url, id);
    if (req.method === "PUT" && res.statusCode === 200) {
      deps.sseHub.emit("transcript_dirty", { convId: id });
    }
  });

  router.get("/api/conversations/:id/files", async ({ res, url, params }) => {
    sendJson(res, 200, await deps.workspaceTools["listWorkspaceFiles"](params["id"]!, url.searchParams.get("q") || "", {
      cwd: url.searchParams.get("cwd") || "",
      dir: url.searchParams.get("dir") || "",
      scope: url.searchParams.get("scope") || "all",
    }));
  });

  router.get("/api/conversations/:id/git", async ({ res, params }) => {
    sendJson(res, 200, { repos: await deps.workspaceTools["inspectGitWorkspace"](params["id"]!) });
  });

  router.post("/api/conversations/:id/git/action", async ({ req, res, params }) => {
    const id = params["id"]!;
    const body = await parseJsonBody(req, GitActionSchema);
    const { roots } = (await deps.workspaceTools["getConvWorkspaceInfo"](id)) as { roots: string[] };
    const result = await deps.executeGitAction({
      roots,
      workspace: body.workspace,
      action: body.action,
      filePath: body.filePath,
      message: body.message,
      stageAll: body.stageAll,
      branch: body.branch,
      hunkIndex: body.hunkIndex !== undefined && Number.isInteger(Number(body.hunkIndex)) ? Number(body.hunkIndex) : -1,
      confirm: body.confirm === true,
    });
    const repos = await deps.inspectGitRepos(roots);
    deps.sseHub.emit("transcript_dirty", { convId: id });
    sendJson(res, 200, { ...result, repos });
  });

  router.get("/api/conversations/:id/tasks/:taskId/log", async ({ res, url, params }) => {
    const id = params["id"]!;
    const taskId = params["taskId"]!;
    const offsetParam = url.searchParams.get("offset");
    const offset = offsetParam !== null ? Number(offsetParam) : -1;
    if (deps.providerRegistry.forConversation(id).kind === "claude" && deps.claudeManager["isConfigured"]()) {
      sendJson(res, 200, await deps.claudeManager["getTaskLog"](id, taskId, { offset, maxBytes: 65536 }));
      return;
    }
    sendJson(res, 200, deps.parseTaskLogTail(path.join(deps.brainRoot, deps.safeConvDirName(id)), taskId, {
      offset,
      maxBytes: 65536,
    }));
  });

  router.get("/api/conversations/:id/artifacts/:name", ({ res, params }) => {
    const id = params["id"]!;
    const safeId = deps.safeConvDirName(id);
    const rawRel = (params["name"] || "").replace(/\\/g, "/");
    if (!safeId || !rawRel || rawRel.includes("..")) {
      throw new BadRequestError("Invalid artifact filename");
    }
    const brainBase = path.resolve(deps.brainRoot);
    const convRoot = path.resolve(path.join(brainBase, safeId));
    if (!convRoot.startsWith(brainBase + path.sep)) {
      throw new BadRequestError("Invalid conversation id");
    }
    const fullPath = path.resolve(path.join(convRoot, rawRel));
    if (!fullPath.startsWith(convRoot + path.sep) || !fs.existsSync(fullPath)) {
      throw new NotFoundError("Artifact not found");
    }
    const st = fs.statSync(fullPath);
    const ext = path.extname(fullPath).toLowerCase();
    const isImage = IMAGE_EXTS.has(ext);
    const isVideo = VIDEO_EXTS.has(ext);
    const isPdf = ext === ".pdf";
    const isAudio = AUDIO_EXTS.has(ext);
    if (isImage || isVideo || isPdf || isAudio) {
      const urlPath = `/api/conversations/${encodeURIComponent(id)}/file?path=${encodeURIComponent(fullPath)}&raw=1`;
      const thumbUrlPath = isVideo
        ? `/api/conversations/${encodeURIComponent(id)}/file?path=${encodeURIComponent(fullPath)}&thumb=1`
        : (isImage ? urlPath : "");
      sendJson(res, 200, {
        name: path.basename(fullPath),
        path: fullPath,
        sizeBytes: st.size,
        isImage,
        isPdf,
        isVideo,
        isAudio,
        urlPath,
        thumbUrlPath,
        content: "",
      });
    } else {
      sendJson(res, 200, { name: rawRel, path: fullPath, content: fs.readFileSync(fullPath, "utf8") });
    }
  });

  // Native Claude inline image attachment binary download
  router.on("*", /^\/api\/conversations\/([^/]+)\/attachments\/([A-Za-z0-9_-]{24})$/, ({ req, res, match }) => {
    const id = decodeURIComponent(match?.[1] || "");
    const attId = match?.[2] || "";
    if (!deps.isNativeClaudeId(id)) {
      throw new NotFoundError("Not found");
    }
    if (req.method !== "GET") {
      throw new MethodNotAllowedError("Provider attachments are read-only.");
    }
    const image = deps.claudeManager["readAttachment"](id, attId)
      || deps.nativeProviderHistory["readClaudeAttachment"](id, attId);
    if (!image) {
      throw new NotFoundError("Provider attachment unavailable.");
    }
    res.writeHead(200, {
      "Content-Type": image.mime,
      "Content-Length": image.bytes.length,
      "Cache-Control": "private, no-store",
      "X-Content-Type-Options": "nosniff",
      "Content-Disposition": "inline",
    });
    res.end(image.bytes);
  });
}
