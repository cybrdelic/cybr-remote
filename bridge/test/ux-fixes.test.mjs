import test from "node:test";
import assert from "node:assert/strict";
import fs from "node:fs";
import fsp from "node:fs/promises";
import os from "node:os";
import path from "node:path";
import { createChatFeedCache } from "../chat-feed-cache.mjs";
import { createDesktopTranscriptTools } from "../desktop-transcript.mjs";
import { claudeRichItems, detectClaudeExternalActivity } from "../claude-rich-history.mjs";
import { MessageQueueManager } from "../message-queue.mjs";
import { detectCliAgentDelegation, extractExitCode, extractLastMeaningfulLine } from "../agent-command-classify.mjs";
import { AcpManager } from "../acp-manager.mjs";
import { ProviderAnnotations } from "../provider-annotations.mjs";
import { linkOrchestratedConversations } from "../feed-progress.mjs";

test("chat-feed-cache: concurrent invalidation during in-flight refresh keeps slot dirty", async () => {
  const cache = createChatFeedCache({ freshMs: 60_000 });
  let releaseFirst;
  let calls = 0;

  const firstPromise = cache("desktop:active", () => new Promise((resolve) => {
    calls += 1;
    releaseFirst = () => resolve({ version: calls });
  }));

  await Promise.resolve();
  // Invalidate while first load is still in flight
  cache.invalidate("desktop:");
  releaseFirst();
  const firstRes = await firstPromise;
  assert.equal(firstRes.data.version, 1);

  // Next read MUST reload because slot was invalidated while first load was in flight
  const secondRes = await cache("desktop:active", async () => {
    calls += 1;
    return { version: calls };
  });
  assert.equal(secondRes.data.version, 2);
  assert.equal(calls, 2);
});

test("desktop-transcript: truncated ask_question -> waiting_input, ERROR_MESSAGE -> error step, Turn 2+ reset, multi-agent & CLI delegation", async () => {
  const brainRoot = await fsp.mkdtemp(path.join(os.tmpdir(), "cybr-ux-desk-"));
  try {
    const tools = createDesktopTranscriptTools({ brainRoot });

    // Case 1: be107d5f-like truncated ask_question (no questions array in compact line, status=WAITING or ask_question)
    const convWait = "conv-wait-trunc";
    const logDir1 = path.join(brainRoot, convWait, ".system_generated", "logs");
    await fsp.mkdir(logDir1, { recursive: true });
    const lines1 = [
      JSON.stringify({ step_index: 0, type: "USER_INPUT", created_at: "2026-12-21T10:00:00Z", content: "Help me pick a DB" }),
      JSON.stringify({
        step_index: 1,
        type: "PLANNER_RESPONSE",
        created_at: "2026-12-21T10:00:02Z",
        tool_calls: [{ id: "tc-1", name: "ask_question", args: { questions: [] }, truncated_fields: ["args"] }],
      }),
    ];
    await fsp.writeFile(path.join(logDir1, "transcript.jsonl"), lines1.join("\n") + "\n", "utf8");
    const parsedWait = tools.parseTranscriptFull(convWait, -1, "RUN_STATE_RUNNING");
    assert.equal(parsedWait.derivedState, "waiting_input");
    assert.equal(parsedWait.isWorking, false);

    // Case 2: c6e03b90-like ERROR_MESSAGE (HTTP 429) surfaces inline kind="error" step
    const convErr = "conv-err-429";
    const logDir2 = path.join(brainRoot, convErr, ".system_generated", "logs");
    await fsp.mkdir(logDir2, { recursive: true });
    const lines2 = [
      JSON.stringify({ step_index: 0, type: "USER_INPUT", created_at: "2026-12-21T10:00:00Z", content: "Build feature" }),
      JSON.stringify({
        step_index: 1,
        type: "ERROR_MESSAGE",
        created_at: "2026-12-21T10:00:05Z",
        error: "HTTP 429 Resource Exhausted: quota exceeded, retrying in 30s",
      }),
    ];
    await fsp.writeFile(path.join(logDir2, "transcript.jsonl"), lines2.join("\n") + "\n", "utf8");
    const parsedErr = tools.parseTranscriptFull(convErr, -1, "RUN_STATE_RUNNING");
    const errTurn = parsedErr.items.find((it) => it.kind === "assistant");
    assert.ok(errTurn, "should produce assistant turn containing inline error step");
    const errStep = errTurn.activity?.steps?.find((s) => s.kind === "error");
    assert.ok(errStep, "should emit kind='error' step for ERROR_MESSAGE");
    assert.match(errStep.summary + " " + errStep.output, /429|Resource Exhausted/i);

    // Case 3: research invoke_subagent + CLI agent run_command classification + Turn 2+ running state
    const convAgents = "conv-multi-agent";
    const logDir3 = path.join(brainRoot, convAgents, ".system_generated", "logs");
    await fsp.mkdir(logDir3, { recursive: true });
    const lines3 = [
      JSON.stringify({ step_index: 0, type: "USER_INPUT", created_at: "2026-12-21T10:00:00Z", content: "Turn 1" }),
      JSON.stringify({ step_index: 1, type: "PLANNER_RESPONSE", created_at: "2026-12-21T10:00:04Z", content: "Turn 1 done." }),
      JSON.stringify({ step_index: 2, type: "USER_INPUT", created_at: "2026-12-21T10:01:00Z", content: "Turn 2 audit" }),
      JSON.stringify({
        step_index: 3,
        type: "PLANNER_RESPONSE",
        created_at: "2026-12-21T10:01:02Z",
        tool_calls: [
          {
            id: "sub-1",
            name: "invoke_subagent",
            args: { TypeName: "research", Role: "Backend Auditor", Model: "flash", Prompt: "Audit bridge cache" },
          },
          {
            id: "cmd-1",
            name: "run_command",
            args: { CommandLine: "codex exec --model gpt-5.4 \"Audit all routes\"", WaitMsBeforeAsync: 5000 },
          },
        ],
      }),
      JSON.stringify({
        step_index: 4,
        type: "GENERIC",
        created_at: "2026-12-21T10:01:03Z",
        status: "RUNNING",
        content: "Subagent launched (conversationId: sub-conv-abc)",
      }),
      JSON.stringify({
        step_index: 5,
        type: "GENERIC",
        created_at: "2026-12-21T10:01:05Z",
        status: "DONE",
        content: "Audit complete\nCommand exited with code 0",
      }),
    ];
    await fsp.writeFile(path.join(logDir3, "transcript.jsonl"), lines3.join("\n") + "\n", "utf8");
    const parsedAgents = tools.parseTranscriptFull(convAgents, -1, "RUN_STATE_RUNNING");
    assert.equal(parsedAgents.derivedState, "running", "Turn 2+ should remain running after Turn 1 completed");
    const turn2 = parsedAgents.items[parsedAgents.items.length - 1];
    const subStep = turn2.activity?.steps?.find((s) => s.agentRole === "Backend Auditor");
    assert.ok(subStep, "invoke_subagent with TypeName=research should populate agentRole");
    assert.equal(subStep.kind, "subagent");
    assert.equal(subStep.agentAction, "spawn");
    assert.equal(subStep.agentType, "research");

    const cliStep = turn2.activity?.steps?.find((s) => s.agentAction === "delegate_cli");
    assert.ok(cliStep, "codex exec run_command should be classified as CLI agent delegation");
    assert.equal(cliStep.kind, "subagent");
    assert.equal(cliStep.exitCode, 0);
  } finally {
    await fsp.rm(brainRoot, { recursive: true, force: true });
  }
});

test("claude-rich-history: inspectClaudeTailState clears openTools after interrupt and new human turn", () => {
  const now = Date.now();
  const recentIso = new Date(now - 5000).toISOString();

  // Orphan tool_use followed by user interrupt -> NOT working
  const interruptedEntries = [
    {
      type: "assistant",
      timestamp: recentIso,
      message: {
        role: "assistant",
        stop_reason: "tool_use",
        content: [{ type: "tool_use", id: "toolu_1", name: "Bash", input: { command: "sleep 60" } }],
      },
    },
    {
      type: "user",
      timestamp: recentIso,
      message: { role: "user", content: "[Request interrupted by user]" },
    },
  ];
  const extInt = detectClaudeExternalActivity(interruptedEntries, now - 4000, now);
  assert.equal(extInt.working, false);
  assert.equal(extInt.openToolCount, 0);

  // Orphan tool_use followed by a brand-new human turn + completed assistant turn -> NOT working
  const recoveredEntries = [
    {
      type: "assistant",
      timestamp: recentIso,
      message: {
        role: "assistant",
        stop_reason: "tool_use",
        content: [{ type: "tool_use", id: "toolu_old", name: "Bash", input: { command: "npm test" } }],
      },
    },
    {
      type: "user",
      timestamp: recentIso,
      message: { role: "user", content: "Nevermind, just summarize README" },
    },
    {
      type: "assistant",
      timestamp: recentIso,
      message: {
        role: "assistant",
        stop_reason: "end_turn",
        content: [{ type: "text", text: "Here is the summary." }],
      },
    },
  ];
  const extRec = detectClaudeExternalActivity(recoveredEntries, now - 3000, now);
  assert.equal(extRec.working, false);
  assert.equal(extRec.openToolCount, 0);

  // Rich classification of Claude Bash running `codex exec`
  const rich = claudeRichItems([
    {
      type: "assistant",
      timestamp: recentIso,
      message: {
        role: "assistant",
        model: "claude-opus-4-6",
        content: [{ type: "tool_use", id: "toolu_cli", name: "Bash", input: { command: "codex exec -m gpt-5.4 'fix bug'" } }],
      },
    },
    {
      type: "user",
      timestamp: recentIso,
      message: {
        role: "user",
        content: [{ type: "tool_result", tool_use_id: "toolu_cli", content: "Done fixing bug\nExit code: 0" }],
      },
    },
  ], "provider:native:claude:test-1", null);
  const step = rich.items[0]?.activity?.steps?.[0];
  assert.equal(step?.kind, "subagent");
  assert.ok(step?.agentAction === "delegate_cli" || step?.agentAction === "cli_exec");
  assert.equal(step?.exitCode, 0);
});

test("message-queue: resuming paused queue or editing item resets retry backoff state", async () => {
  const dir = await fsp.mkdtemp(path.join(os.tmpdir(), "cybr-ux-queue-"));
  try {
    const qFile = path.join(dir, "queues.json");
    const qm = new MessageQueueManager(qFile);
    const convId = "conv-q-1";
    const enq = qm.enqueue(convId, { text: "Run tests" });
    const item = qm.popItem(convId);
    assert.equal(item.id, enq.item.id);

    qm.recordRetryOrPause(convId, item, { error: "Temporary failure", baseDelayMs: 60_000 });
    let q = qm.getQueue(convId);
    assert.equal(q.items[0].attempts, 1);
    assert.ok(q.items[0].nextRetryAt > Date.now());

    // Pause then resume -> attempts & nextRetryAt reset
    qm.setPaused(convId, true);
    qm.setPaused(convId, false);
    q = qm.getQueue(convId);
    assert.equal(q.paused, false);
    assert.equal(q.items[0].attempts, 0);
    assert.equal(q.items[0].nextRetryAt, 0);
    assert.equal(q.items[0].lastError, "");

    // Fail again, then edit text -> retry state resets
    const item2 = qm.popItem(convId);
    qm.recordRetryOrPause(convId, item2, { error: "Another failure", baseDelayMs: 60_000 });
    qm.updateItem(convId, item2.id, { text: "Run unit tests only" });
    q = qm.getQueue(convId);
    assert.equal(q.items[0].text, "Run unit tests only");
    assert.equal(q.items[0].attempts, 0);
    assert.equal(q.items[0].nextRetryAt, 0);
  } finally {
    await fsp.rm(dir, { recursive: true, force: true });
  }
});

test("agent-command-classify: detects CLI agent delegations, exit codes, and meaningful output lines", () => {
  const d1 = detectCliAgentDelegation("codex exec --model gpt-5.4 \"check tests\"");
  assert.ok(d1);
  assert.equal(d1.agentAction, "delegate_cli");
  assert.equal(d1.agentType, "codex");
  assert.equal(d1.agentModel, "gpt-5.4");

  const d2 = detectCliAgentDelegation("claude -p \"review diff\" --model opus");
  assert.ok(d2);
  assert.equal(d2.agentType, "claude");
  assert.equal(d2.agentModel, "opus");

  assert.equal(detectCliAgentDelegation("npm test"), null);
  assert.equal(detectCliAgentDelegation("codex exec --help"), null);
  assert.equal(detectCliAgentDelegation("codex exec resume --help"), null);
  const dHere = detectCliAgentDelegation("@'\nLong prompt\n'@ | codex exec -m gpt-6.3-astra -", "@'\nLong prompt\n'@ | codex exec");
  assert.ok(dHere);
  assert.equal(dHere.agentRole, "Codex (gpt-6.3-astra)");
  assert.equal(extractExitCode("Running...\nExit code: 2\n"), 2);
  assert.equal(extractExitCode("All green\nExited with code 0"), 0);
  assert.equal(extractLastMeaningfulLine("line 1\n  \n---\nPASS 92 tests\n\n"), "PASS 92 tests");
});

test("acp-manager: persisted sessions strip _fullArgs/_fullOutput bloat and ghost empty items", async () => {
  const dir = await fsp.mkdtemp(path.join(os.tmpdir(), "cybr-ux-acp-"));
  try {
    const storeFile = path.join(dir, "acp-sessions.json");
    const seeded = {
      version: 1,
      sessions: [
        {
          id: "acp:test-bloat",
          rawSid: "test-bloat",
          title: "Bloat test",
          cwd: dir,
          items: [
            { kind: "user", stepIndex: 0, text: "Hello" },
            { kind: "assistant", stepIndex: 1, text: "", activity: { thoughts: [], steps: [], events: [] } }, // ghost item
            {
              kind: "assistant",
              stepIndex: 2,
              text: "Done",
              activity: {
                thoughts: [],
                events: [],
                steps: [{
                  stepId: "s1",
                  kind: "command",
                  label: "Ran command",
                  summary: "npm test",
                  status: "DONE",
                  args: "npm test",
                  output: "ok",
                  _fullArgs: "X".repeat(50_000),
                  _fullOutput: "Y".repeat(50_000),
                  _startedMs: 123456,
                }],
              },
            },
          ],
        },
      ],
    };
    await fsp.writeFile(storeFile, JSON.stringify(seeded), "utf8");
    const mgr = new AcpManager({ storePath: storeFile });
    // Trigger persistence via updateAnnotations + saveNow
    await mgr.updateAnnotations("acp:test-bloat", { title: "Bloat test cleaned" });
    await mgr.saveNow();

    const rawSaved = await fsp.readFile(storeFile, "utf8");
    assert.ok(!rawSaved.includes("_fullArgs"), "saved JSON must not contain _fullArgs");
    assert.ok(!rawSaved.includes("_fullOutput"), "saved JSON must not contain _fullOutput");
    assert.ok(rawSaved.length < 4000, `saved JSON should be compact, got ${rawSaved.length} bytes`);

    const savedObj = JSON.parse(rawSaved);
    assert.equal(savedObj.sessions[0].items.length, 2, "empty ghost assistant turn should be dropped");
  } finally {
    await fsp.rm(dir, { recursive: true, force: true });
  }
});

test("orchestrator accordion: parseTranscriptQuick extracts subagents, ACP & annotations persist parent lineage, and legacy handoffs auto-link", async () => {
  const dir = await fsp.mkdtemp(path.join(os.tmpdir(), "cybr-orch-"));
  try {
    // 1) ProviderAnnotations persists parentConversationId & spawnedBy
    const ann = new ProviderAnnotations(path.join(dir, "annotations.json"));
    const saved = ann.update("provider:native:codex:child-1", {
      parentConversationId: "desktop-parent-1",
      spawnedBy: "handoff",
    });
    assert.equal(saved.parentConversationId, "desktop-parent-1");
    assert.equal(saved.spawnedBy, "handoff");

    // 2) AcpManager restores & serializes parentConversationId, spawnedBy, and telemetry.subagents
    const storeFile = path.join(dir, "acp-sessions.json");
    await fsp.writeFile(storeFile, JSON.stringify({
      version: 1,
      sessions: [{
        id: "acp:child-acp-1",
        rawSid: "child-acp-1",
        title: "MuJoCo Simulation · ACP",
        cwd: dir,
        parentConversationId: "desktop-parent-1",
        spawnedBy: "handoff",
        items: [{
          kind: "assistant",
          stepIndex: 0,
          text: "Delegated",
          activity: {
            thoughts: [],
            events: [],
            steps: [{
              stepId: "s0",
              kind: "subagent",
              label: "Delegated agent",
              summary: "Physics Verifier",
              status: "DONE",
              agentAction: "spawn",
              agentRole: "Physics Verifier",
              agentType: "research",
              subagentConvId: "sub-phys-1",
            }],
          },
        }],
      }],
    }), "utf8");
    const mgr = new AcpManager({ storePath: storeFile });
    const acpItems = mgr.listConversationsAsBridgeItems(false);
    assert.equal(acpItems.length, 1);
    assert.equal(acpItems[0].metadata.parentConversationId, "desktop-parent-1");
    assert.equal(acpItems[0].metadata.spawnedBy, "handoff");
    assert.equal(acpItems[0].telemetry.subagentCount, 1);
    assert.equal(acpItems[0].telemetry.subagents[0].role, "Physics Verifier");

    // 3) desktop-transcript parseTranscriptQuick surfaces subagents & agy acp CLI delegations
    const brainRoot = path.join(dir, "brain");
    const parentId = "11111111-1111-1111-1111-111111111111";
    const childUuid = "22222222-2222-2222-2222-222222222222";
    await fsp.mkdir(path.join(brainRoot, parentId, ".system_generated", "logs"), { recursive: true });
    await fsp.mkdir(path.join(brainRoot, childUuid, ".system_generated", "logs"), { recursive: true });
    await fsp.writeFile(path.join(brainRoot, childUuid, ".system_generated", "logs", "transcript.jsonl"), "{}\n", "utf8");
    const quickLines = [
      JSON.stringify({ step_index: 0, type: "USER_INPUT", created_at: "2026-12-21T12:00:00Z", content: "Audit everything" }),
      JSON.stringify({
        step_index: 1,
        type: "PLANNER_RESPONSE",
        created_at: "2026-12-21T12:00:01Z",
        tool_calls: [
          { id: "t1", name: "invoke_subagent", args: { TypeName: "research", Role: "UI Auditor", Model: "flash", Prompt: "Check UI" } },
          { id: "t2", name: "run_command", args: { CommandLine: "agy acp --model gemini-4-neon-high", toolSummary: "Start ACP worker" } },
        ],
      }),
      JSON.stringify({ step_index: 2, type: "GENERIC", status: "DONE", content: `{"conversationId":"${childUuid}"}` }),
      JSON.stringify({ step_index: 3, type: "GENERIC", status: "DONE", content: "Done\nCommand exited with code 0" }),
    ];
    await fsp.writeFile(path.join(brainRoot, parentId, ".system_generated", "logs", "transcript.jsonl"), quickLines.join("\n") + "\n", "utf8");
    const tools = createDesktopTranscriptTools({ brainRoot });
    const q = tools.parseTranscriptQuick(parentId, "RUN_STATE_IDLE");
    assert.equal(q.subagentCount, 2);
    assert.equal(q.subagents[0].id, childUuid);
    assert.equal(q.subagents[0].role, "UI Auditor");
    assert.equal(q.subagents[1].typeName, "acp");
    assert.equal(q.liveSubagentCount, 1, "freshly written child transcript should show as live subagent");

    // 4) linkOrchestratedConversations auto-links legacy handed-off ACP chats, truncated handoffs, cross-provider spawned Codex/Claude chats + breaks cycles
    const codexRawUuid = "01a29b70-8220-7db3-a8b1-eb37ec962510";
    const linked = linkOrchestratedConversations([
      {
        id: "desktop-mujoco",
        source: "desktop",
        metadata: { createTime: "2026-12-20T10:00:00Z" },
        annotations: { title: "MuJoCo Humanoid Parkour Simulation" },
        state: { summary: "Build parkour env" },
      },
      {
        id: "desktop-port",
        source: "desktop",
        metadata: { createTime: "2026-12-22T01:00:00Z" },
        annotations: { title: "Autonomous Port Synthesis And Invention" },
        state: { summary: "Run Astra" },
        telemetry: {
          spawnedSessionIds: [codexRawUuid],
          subagents: [{ id: "cli:1:0", role: "Consult Astra", sessionId: codexRawUuid, derivedState: "idle" }],
          subagentCount: 1,
          liveSubagentCount: 0,
        },
      },
      {
        id: "provider:native:codex:hashed-astra-1",
        rawId: codexRawUuid,
        source: "codex_app_server",
        metadata: { createTime: "2026-12-22T01:15:00Z" },
        annotations: { title: "Astra Architectural Challenge" },
        state: { summary: "Challenge" },
      },
      {
        id: "acp:legacy-handoff",
        source: "acp",
        metadata: { createTime: "2026-12-20T11:00:00Z" },
        annotations: { title: "MuJoCo Humanoid Parkour Simulation · ACP" },
        state: { summary: 'Continuing work handed off from Antigravity Gemini: "MuJoCo Humanoid Parkour Simulation' }, // truncated without closing quote
      },
      {
        id: "provider:native:codex:child-1",
        source: "codex_app_server",
        metadata: {},
        annotations: { title: "Explicit child" },
        state: { summary: "Work" },
      },
      {
        id: "cyc-a",
        source: "desktop",
        metadata: { parentConversationId: "cyc-b" },
        annotations: { title: "A" },
        state: {},
      },
      {
        id: "cyc-b",
        source: "desktop",
        metadata: { parentConversationId: "cyc-a" },
        annotations: { title: "B" },
        state: {},
      },
    ], ann);
    const byId = new Map(linked.map((c) => [c.id, c]));
    assert.equal(byId.get("acp:legacy-handoff").metadata.parentConversationId, "desktop-mujoco");
    assert.equal(byId.get("acp:legacy-handoff").metadata.spawnedBy, "handoff");
    assert.equal(byId.get("provider:native:codex:hashed-astra-1").metadata.parentConversationId, "desktop-port");
    assert.equal(byId.get("provider:native:codex:hashed-astra-1").metadata.spawnedBy, "orchestrator");
    assert.equal(byId.get("desktop-port").telemetry.subagentCount, 0, "promoted cli subagent should be deduplicated");
    assert.equal(byId.get("desktop-port").telemetry.spawnedSessionIds, undefined, "internal spawnedSessionIds should be stripped");
    assert.equal(byId.get("provider:native:codex:child-1").metadata.parentConversationId, "desktop-parent-1");
    assert.equal(byId.get("cyc-a").metadata.parentConversationId, undefined, "cycles should be broken");
  } finally {
    await fsp.rm(dir, { recursive: true, force: true });
  }
});
