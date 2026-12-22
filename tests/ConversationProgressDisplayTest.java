package com.cybrdelic.antigravity;

import java.util.Map;
import java.util.Objects;
import org.json.JSONObject;

final class ConversationProgressDisplayTest {
    private static int count = 0;

    private static void eq(Object expected, Object actual) {
        count++;
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("Expected <" + expected + "> but got <" + actual + ">");
        }
    }

    public static void main(String[] args) throws Exception {
        JSONObject liveJson = new JSONObject()
            .put("id", "provider:native:codex:123")
            .put("provider", "codex")
            .put("state", new JSONObject().put("runState", "RUN_STATE_RUNNING").put("summary", "Fix login bug"))
            .put("telemetry", new JSONObject()
                .put("derivedState", "running")
                .put("isWorking", true)
                .put("stepCount", 4)
                .put("currentFocus", "Editing ApiClient.java")
                .put("statusLabel", "Working")
                .put("statusDetail", "Active turn"));
        Models.ConversationItem live = Models.parseConversation(liveJson);
        eq(true, live.isRunning());
        eq(4, live.stepCount);
        eq("Step 4 \u00b7 Editing ApiClient.java", live.displayPreview());

        live.currentFocus = "";
        live.statusDetail = "";
        eq("Step 4 in progress", live.displayPreview());

        live.stepCount = 0;
        live.statusDetail = "Working in Claude\u2026";
        eq("Working in Claude\u2026", live.displayPreview());

        JSONObject qJson = new JSONObject()
            .put("id", "conv-gemini-q")
            .put("provider", "gemini")
            .put("state", new JSONObject().put("runState", "RUN_STATE_IDLE").put("summary", "Deploy app"))
            .put("telemetry", new JSONObject()
                .put("derivedState", "waiting_question")
                .put("isWorking", false)
                .put("stepCount", 6)
                .put("statusLabel", "Input requested")
                .put("statusDetail", "Confirm prod target?"));
        Models.ConversationItem q = Models.parseConversation(qJson);
        eq(false, q.isRunning());
        eq(true, q.isWaiting());
        eq("Confirm prod target?", q.displayPreview());

        // Regression: waiting_input / waiting_question / waiting_permission MUST NOT count as running even if runState=RUN_STATE_RUNNING
        for (String waitState : new String[]{"waiting_input", "waiting_question", "waiting_permission", "stopping", "stopped"}) {
            JSONObject wJson = new JSONObject()
                .put("id", "conv-wait-" + waitState)
                .put("provider", "gemini")
                .put("state", new JSONObject().put("runState", "RUN_STATE_RUNNING").put("summary", "Wait test"))
                .put("telemetry", new JSONObject()
                    .put("derivedState", waitState)
                    .put("isWorking", true));
            Models.ConversationItem wi = Models.parseConversation(wJson);
            eq(false, wi.isRunning());
            eq(false, wi.isWorking);
        }

        // Regression: rich multi-agent & process command fields parse cleanly on transcript
        JSONObject richTrJson = new JSONObject()
            .put("derivedState", "running")
            .put("isWorking", true)
            .put("activeSinceMs", 1700000000000L)
            .put("conversation", new JSONObject().put("id", "conv-rich").put("provider", "gemini").put("state", new JSONObject().put("runState", "RUN_STATE_RUNNING")))
            .put("items", new org.json.JSONArray().put(new JSONObject()
                .put("kind", "assistant")
                .put("stepIndex", 1)
                .put("isLive", true)
                .put("activity", new JSONObject()
                    .put("steps", new org.json.JSONArray()
                        .put(new JSONObject()
                            .put("stepId", "s1")
                            .put("kind", "subagent")
                            .put("label", "Spawned agent")
                            .put("summary", "Backend Auditor")
                            .put("status", "RUNNING")
                            .put("agentAction", "spawn")
                            .put("agentRole", "Backend Auditor")
                            .put("agentType", "research")
                            .put("agentModel", "flash")
                            .put("agentPrompt", "Audit cache")
                            .put("subagentConvId", "sub-123"))
                        .put(new JSONObject()
                            .put("stepId", "s2")
                            .put("kind", "command")
                            .put("label", "Ran command")
                            .put("summary", "npm test")
                            .put("status", "DONE")
                            .put("commandLine", "npm test -- --watch=false")
                            .put("exitCode", 0)
                            .put("taskId", "t-99")
                            .put("lastOutputLine", "92 passed"))))));
        Models.TranscriptPayload richTr = Models.parseTranscript(richTrJson);
        eq(2, richTr.items.get(0).activity.steps.size());
        Models.ToolCallItem subStep = richTr.items.get(0).activity.steps.get(0);
        eq("spawn", subStep.agentAction);
        eq("Backend Auditor", subStep.agentRole);
        eq("research", subStep.agentType);
        eq("flash", subStep.agentModel);
        Models.ToolCallItem cmdStep = richTr.items.get(0).activity.steps.get(1);
        eq("npm test -- --watch=false", cmdStep.commandLine);
        eq(Integer.valueOf(0), cmdStep.exitCode);
        eq("t-99", cmdStep.taskId);
        eq("92 passed", cmdStep.lastOutputLine);

        JSONObject trJson = new JSONObject()
            .put("derivedState", "running")
            .put("isWorking", true)
            .put("latestFocus", "Running Gradle build")
            .put("statusLabel", "Working")
            .put("statusDetail", "Executing task")
            .put("conversation", new JSONObject()
                .put("id", "conv-gem-1")
                .put("provider", "gemini")
                .put("state", new JSONObject().put("runState", "RUN_STATE_RUNNING")));
        Models.TranscriptPayload tr = Models.parseTranscript(trJson);
        eq("Running Gradle build", tr.conversation.currentFocus);
        eq(true, tr.conversation.isRunning());

        JSONObject multiPermJson = new JSONObject("{\"derivedState\":\"waiting_permission\",\"pendingPermissions\":[{\"requestId\":\"r1\",\"kind\":\"approval\",\"title\":\"Run cargo test\",\"options\":[{\"optionId\":\"allow\",\"name\":\"Allow\",\"kind\":\"allow_once\"}]},{\"requestId\":\"r2\",\"kind\":\"question\",\"title\":\"Target\",\"questions\":[{\"id\":\"t\",\"question\":\"Which?\",\"options\":[{\"label\":\"Release\",\"description\":\"Optimized\"}]}]}]}");
        Models.TranscriptPayload multi = Models.parseTranscript(multiPermJson);
        eq(2, multi.pendingPermissions.size());
        eq(2, multi.pendingPermissions.get(0).pendingTotal);
        eq(2, multi.pendingPermissions.get(1).pendingTotal);
        eq("Optimized", multi.pendingPermissions.get(1).questions.get(0).optionDescriptions.get(0));

        long todayStart = Models.startOfLocalDayMs(System.currentTimeMillis());
        Models.ConversationItem cToday = new Models.ConversationItem();
        cToday.updateTime = java.time.Instant.now().toString();
        Models.ConversationItem cOld = new Models.ConversationItem();
        cOld.updateTime = "2020-01-01T12:00:00Z";
        eq(true, Models.isConversationToday(cToday, todayStart));
        eq(false, Models.isConversationToday(cOld, todayStart));

        eq("yolo", Models.normalizeApprovalMode("bypassPermissions"));
        eq("yolo", Models.normalizeApprovalMode("danger-full-access"));
        eq("auto", Models.normalizeApprovalMode("acceptEdits"));
        eq("plan", Models.normalizeApprovalMode("read-only"));
        eq("ask", Models.normalizeApprovalMode("unknown"));
        eq("YOLO", Models.approvalModeShortLabel("yolo"));
        eq("Plan / Read-Only", Models.approvalModeHumanLabel("plan"));

        JSONObject settingsJson = new JSONObject()
            .put("providers", new JSONObject()
                .put("gemini", new JSONObject().put("engine", "acp").put("effort", "xhigh").put("approvalMode", "yolo").put("yoloEnabled", true))
                .put("codex", new JSONObject().put("model", "gpt-5.4").put("approvalMode", "plan").put("sandbox", "read-only"))
                .put("claude", new JSONObject().put("model", "claude-opus-4-6").put("approvalMode", "auto").put("permissionMode", "acceptEdits")));
        Map<String, Models.ProviderSetting> parsedSettings = Models.parseProviderSettingsResponse(settingsJson);
        eq(3, parsedSettings.size());
        eq("acp", parsedSettings.get("gemini").engine);
        eq("yolo", parsedSettings.get("gemini").approvalMode);
        eq(true, parsedSettings.get("gemini").yoloEnabled);
        eq("plan", parsedSettings.get("codex").approvalMode);
        eq("read-only", parsedSettings.get("codex").sandbox);
        eq("auto", parsedSettings.get("claude").approvalMode);

        eq("Opus 5.6", Models.formatModelHuman("opus"));
        eq("Opus 5.6", Models.formatModelHuman("claude-opus-5-6"));
        eq("Opus 5.6 (1M)", Models.formatModelHuman("claude-opus-5-6[1m]"));
        eq("Claude Opus 5.6 (High)", Models.formatModelHuman("claude-opus-5-6-high"));
        eq("Opus 5.5", Models.formatModelHuman("claude-opus-5-5"));
        eq("Claude Opus 5.5 (High)", Models.formatModelHuman("claude-opus-5-5-high"));
        eq("Sonnet 5.6", Models.formatModelHuman("sonnet"));
        eq("Sonnet 5.6", Models.formatModelHuman("claude-sonnet-5-6"));
        eq("Haiku 4.5", Models.formatModelHuman("claude-haiku-4-5-20251001"));

        // Orchestrator parent-child linkage + nested subagents telemetry on ConversationItem
        JSONObject orchJson = new JSONObject()
            .put("id", "acp:child-session-1")
            .put("source", "acp")
            .put("provider", "gemini")
            .put("metadata", new JSONObject()
                .put("parentConversationId", "parent-desktop-conv-1")
                .put("spawnedBy", "handoff")
                .put("projectId", "CybrRemote"))
            .put("annotations", new JSONObject().put("title", "CybrRemote Audit \u00b7 ACP"))
            .put("state", new JSONObject().put("runState", "RUN_STATE_IDLE").put("summary", "Continuing work handed off"))
            .put("telemetry", new JSONObject()
                .put("derivedState", "idle")
                .put("subagentCount", 2)
                .put("liveSubagentCount", 1)
                .put("subagents", new org.json.JSONArray()
                    .put(new JSONObject()
                        .put("id", "sub-uuid-1")
                        .put("role", "UI Auditor")
                        .put("typeName", "research")
                        .put("model", "flash")
                        .put("derivedState", "running")
                        .put("status", "Working"))
                    .put(new JSONObject()
                        .put("id", "sub-uuid-2")
                        .put("role", "Bridge Auditor")
                        .put("typeName", "research")
                        .put("derivedState", "idle")
                        .put("status", "Completed"))));
        Models.ConversationItem orch = Models.parseConversation(orchJson);
        eq(true, orch.isAcp());
        eq("parent-desktop-conv-1", orch.parentConversationId);
        eq("handoff", orch.spawnedBy);
        eq(2, orch.subagentCount);
        eq(1, orch.liveSubagentCount);
        eq(2, orch.subagents.size());
        eq("UI Auditor", orch.subagents.get(0).role);
        eq("running", orch.subagents.get(0).derivedState);
        Models.ConversationItem orchCopy = orch.copy();
        eq("parent-desktop-conv-1", orchCopy.parentConversationId);
        eq("handoff", orchCopy.spawnedBy);
        eq(2, orchCopy.subagents.size());

        // Sorting & ISO timestamp parsing checks (Most Recent must strictly sort by latest activity,
        // ignoring pinned/running/waiting boost, and roll up newer accordion children + createTime fallback).
        eq(true, Models.parseIsoMs("2026-12-22T15:26:57.628Z") > Models.parseIsoMs("2026-12-22T07:14:15.824075500Z"));
        eq(true, Models.parseIsoMs("2026-12-22T07:19:36.466Z") > Models.parseIsoMs("2026-12-22T07:13:37Z"));

        Models.ConversationItem oldPinned = new Models.ConversationItem();
        oldPinned.id = "old-pinned";
        oldPinned.pinned = true;
        oldPinned.derivedState = "waiting_input";
        oldPinned.updateTime = "2026-12-09T16:05:13.000Z";

        Models.ConversationItem midRunning = new Models.ConversationItem();
        midRunning.id = "mid-running";
        midRunning.derivedState = "running";
        midRunning.isWorking = true;
        midRunning.updateTime = "2026-12-22T10:00:00.000Z";

        Models.ConversationItem newestCompleted = new Models.ConversationItem();
        newestCompleted.id = "newest-done";
        newestCompleted.derivedState = "completed";
        newestCompleted.updateTime = "2026-12-22T15:26:16.353Z";

        Models.ConversationItem createOnly = new Models.ConversationItem();
        createOnly.id = "create-only";
        createOnly.updateTime = "";
        createOnly.createTime = "2026-12-22T12:00:00.000000100Z";

        java.util.List<Models.ConversationItem> listRecent = new java.util.ArrayList<>(
            java.util.Arrays.asList(oldPinned, midRunning, createOnly, newestCompleted));
        Models.sortConversationsList(listRecent, true);
        eq("newest-done", listRecent.get(0).id);
        eq("create-only", listRecent.get(1).id);
        eq("mid-running", listRecent.get(2).id);
        eq("old-pinned", listRecent.get(3).id);

        java.util.List<Models.ConversationItem> listPinnedActive = new java.util.ArrayList<>(
            java.util.Arrays.asList(newestCompleted, createOnly, midRunning, oldPinned));
        Models.sortConversationsList(listPinnedActive, false);
        eq("old-pinned", listPinnedActive.get(0).id);
        eq("mid-running", listPinnedActive.get(1).id);
        eq("newest-done", listPinnedActive.get(2).id);
        eq("create-only", listPinnedActive.get(3).id);

        long treeTs = Models.effectiveTreeActivityMs(oldPinned, java.util.Collections.singletonList(newestCompleted));
        eq(Models.parseIsoMs("2026-12-22T15:26:16.353Z"), treeTs);

        // Time section buckets for Home Mission Control chronological feed
        long sectionMidnight = 1_766_361_600_000L; // synthetic local midnight
        eq("Today", Models.timeSectionLabel(sectionMidnight + 3_600_000L, sectionMidnight));
        eq("Today", Models.timeSectionLabel(sectionMidnight, sectionMidnight));
        eq("Yesterday", Models.timeSectionLabel(sectionMidnight - 1_000L, sectionMidnight));
        eq("Yesterday", Models.timeSectionLabel(sectionMidnight - 86_400_000L, sectionMidnight));
        eq("This Week", Models.timeSectionLabel(sectionMidnight - 86_400_001L, sectionMidnight));
        eq("This Week", Models.timeSectionLabel(sectionMidnight - 6L * 86_400_000L, sectionMidnight));
        eq("Earlier", Models.timeSectionLabel(sectionMidnight - 6L * 86_400_000L - 1L, sectionMidnight));
        eq("Earlier", Models.timeSectionLabel(0L, sectionMidnight));

        // Platform upgrade model parsers & unified diff hunk header extraction
        java.util.List<String> hunks = Models.parseUnifiedDiffHunkHeaders(
            "diff --git a/app.js b/app.js\n--- a/app.js\n+++ b/app.js\n@@ -1,3 +1,4 @@\n line1\n+line2\n@@ -10,2 +11,2 @@ function run()\n-old\n+new\n");
        eq(2, hunks.size());
        eq("@@ -1,3 +1,4 @@", hunks.get(0));
        eq("@@ -10,2 +11,2 @@ function run()", hunks.get(1));
        eq(0, Models.parseUnifiedDiffHunkHeaders("").size());

        Models.TerminalSessionItem tsItem = Models.TerminalSessionItem.fromJson(new JSONObject()
            .put("id", "term_1")
            .put("command", "git status -sb")
            .put("cwd", "C:/repo")
            .put("running", false)
            .put("exitCode", 0)
            .put("output", "## main\n"));
        eq("term_1", tsItem.id);
        eq("git status -sb", tsItem.command);
        eq(false, tsItem.running);
        eq(Integer.valueOf(0), tsItem.exitCode);
        eq("## main\n", tsItem.output);

        Models.PreviewPortItem portItem = Models.PreviewPortItem.fromJson(new JSONObject()
            .put("port", 5173)
            .put("label", "Vite (5173)")
            .put("localUrl", "http://127.0.0.1:5173/")
            .put("proxyPath", "/api/preview/proxy/5173/")
            .put("common", true));
        eq(5173, portItem.port);
        eq("Vite (5173)", portItem.label);
        eq(true, portItem.common);

        Models.PromptMacroItem macroItem = Models.PromptMacroItem.fromJson(new JSONObject()
            .put("id", "review-diff")
            .put("trigger", "review-diff")
            .put("title", "Review uncommitted diff")
            .put("body", "Review {{workspace}} carefully."));
        eq("review-diff", macroItem.trigger);
        eq("Review uncommitted diff", macroItem.title);
        eq("Review {{workspace}} carefully.", macroItem.body);

        // v4.2 inline absolute filesystem path shortening (preserves URLs and short strings)
        eq("File src/App.tsx", Models.shortenInlinePaths("File /C:/Users/dev/projects/demo-app/apps/web/src/App.tsx"));
        eq("Editing antigravity/MainActivity.java", Models.shortenInlinePaths("Editing C:\\Users\\dev\\workspace\\CybrRemote\\src\\com\\cybrdelic\\antigravity\\MainActivity.java"));
        eq("Opened b/c.js.", Models.shortenInlinePaths("Opened file:///C:/Users/dev/a/b/c.js."));
        eq("src/main.rs", Models.shortenInlinePaths("/Users/dev/work/demo/src/main.rs"));
        eq("See https://github.com/Users/foo/bar.md", Models.shortenInlinePaths("See https://github.com/Users/foo/bar.md"));
        eq("Step 4 \u00b7 Editing ApiClient.java", Models.shortenInlinePaths("Step 4 \u00b7 Editing ApiClient.java"));

        System.out.println(count + " conversation progress display checks passed");
    }
}
