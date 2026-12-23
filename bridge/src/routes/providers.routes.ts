import type { HttpRouter } from "../http/router.js";
import { parseJsonBody, sendEncodedJson, sendJson } from "../http/codec.js";
import { MethodNotAllowedError } from "../protocol/errors.js";
import { ClaimResetSchema, ProviderSettingsPatchSchema } from "../protocol/schemas.js";
import type { BridgeRouteDeps } from "../protocol/types.js";

export function registerProviderRoutes(router: HttpRouter, deps: BridgeRouteDeps): void {
  router.on("*", "/api/settings/providers", async ({ req, res }) => {
    res.setHeader("Cache-Control", "no-store");
    const curLs = deps.getLiveLsEnv();
    const runtimeInfo = {
      gemini: {
        configured: Boolean(curLs.lsAddress || deps.acpManager["isInstalled"]()),
        acpInstalled: Boolean(deps.acpManager["isInstalled"]()),
        lsConnected: Boolean(curLs.lsAddress && curLs.csrfToken),
      },
      codex: { configured: Boolean(deps.codexManager["isConfigured"]()) },
      claude: {
        configured: Boolean(deps.claudeManager["isConfigured"]()),
        authMode: (process.env["ANTHROPIC_API_KEY"] && String(process.env["ANTHROPIC_API_KEY"]).trim())
          ? "api_key"
          : "cli_session",
      },
    };
    if (req.method === "GET") {
      sendJson(res, 200, deps.providerSettings["getSnapshot"](runtimeInfo));
      return;
    }
    if (req.method === "PATCH" || req.method === "PUT" || req.method === "POST") {
      const body = await parseJsonBody(req, ProviderSettingsPatchSchema);
      deps.providerSettings["update"](body);
      await Promise.allSettled([
        deps.claudeManager["syncProviderDefaults"]?.(),
        deps.codexManager["syncProviderDefaults"]?.(),
      ]);
      const snap = deps.providerSettings["getSnapshot"](runtimeInfo);
      deps.sseHub.emit("settings_dirty", snap);
      sendJson(res, 200, { ok: true, ...snap });
      return;
    }
    throw new MethodNotAllowedError("Unsupported method for /api/settings/providers");
  });

  router.on("*", "/api/models/providers", async ({ req, res, url }) => {
    res.setHeader("Cache-Control", "no-store");
    if (req.method !== "GET") {
      throw new MethodNotAllowedError("Model catalogue is read-only.");
    }
    if (url.searchParams.get("refresh") === "1") {
      deps.acpManager["modelsFetchedAt"] = 0;
      deps.providerModels.invalidate?.();
    }
    sendJson(res, 200, await deps.providerModels());
  });

  router.get("/api/usage/providers", async ({ res }) => {
    res.setHeader("Cache-Control", "no-store");
    sendJson(res, 200, await deps.buildEnrichedProviderUsage());
  });

  router.post("/api/usage/providers/probe", async ({ res }) => {
    res.setHeader("Cache-Control", "no-store");
    if (deps.claudeManager["isConfigured"]()) {
      await deps.claudeManager["probeRateLimits"]({ force: true })
        .catch((e: unknown) => deps.warnOnError("claude:probeRateLimits", e));
    }
    deps.providerModels.invalidate?.();
    const enriched = await deps.buildEnrichedProviderUsage({ force: true });
    deps.markUsageDirty();
    await deps.refreshUsageMemoAsync().catch(() => null);
    sendJson(res, 200, enriched);
  });

  router.post("/api/usage/antigravity/claim-reset", async ({ req, res }) => {
    const body = await parseJsonBody(req, ClaimResetSchema);
    let claim: unknown;
    try {
      claim = await deps.claimAntigravityBankedReset({
        resolveEnv: () => deps.getLiveLsEnv(),
        resetId: body.resetId,
        project: body.project,
      });
    } catch (err: any) {
      if (deps.isLsConnectionError(err) || err?.statusCode === 503) {
        const rediscovered = await deps.rediscoverLiveLsEnv({ reason: "claim_reset_retry", force: true });
        if (rediscovered?.reachable && rediscovered.lsAddress && rediscovered.csrfToken) {
          claim = await deps.claimAntigravityBankedReset({
            lsAddress: rediscovered.lsAddress,
            csrfToken: rediscovered.csrfToken,
            resetId: body.resetId,
            project: body.project,
          });
        } else {
          throw err;
        }
      } else {
        throw err;
      }
    }
    sendJson(res, 200, { ok: true, claim, ...(await deps.buildEnrichedProviderUsage()) });
  });

  router.get("/api/usage", async ({ req, res }) => {
    let memo = deps.getUsageMemo();
    if (memo.encoded && !memo.dirty && Date.now() - memo.ts < 30_000) {
      sendEncodedJson(res, 200, memo.encoded, req);
      return;
    }
    if (memo.encoded && !memo.dirty) {
      deps.scheduleUsageRefresh();
      sendEncodedJson(res, 200, memo.encoded, req);
      return;
    }
    await deps.refreshUsageMemoAsync();
    memo = deps.getUsageMemo();
    if (memo.dirty) {
      await deps.refreshUsageMemoAsync();
      memo = deps.getUsageMemo();
    }
    if (memo.encoded) {
      sendEncodedJson(res, 200, memo.encoded, req);
    } else {
      sendJson(res, 200, {});
    }
  });
}
