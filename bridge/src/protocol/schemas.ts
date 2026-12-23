import { z } from "zod";

/**
 * Canonical wire schemas shared across all CybrRemote bridge routes.
 * Unknown extra properties are preserved with `.passthrough()` where legacy clients
 * send provider-specific fields so backward compatibility with v5.0 stays 100% intact.
 */

export const AttachmentInputSchema = z.union([
  z.string(),
  z.object({
    path: z.string().optional(),
    name: z.string().optional(),
    mimeType: z.string().optional(),
    mediaKind: z.string().optional(),
    sizeBytes: z.number().optional(),
    urlPath: z.string().optional(),
  }).passthrough(),
]);

export const CreateConversationSchema = z.object({
  prompt: z.string().optional().default(""),
  attachments: z.array(AttachmentInputSchema).optional().default([]),
  provider: z.string().optional().default(""),
  mode: z.string().optional().default(""),
  model: z.string().optional().default(""),
  effort: z.string().optional().default(""),
  reasoningEffort: z.string().optional().default(""),
  approvalMode: z.string().optional().default(""),
  title: z.string().optional(),
  projectId: z.string().optional(),
  cwd: z.string().optional(),
  tags: z.array(z.string()).optional(),
  parentConversationId: z.string().optional().default(""),
  spawnedBy: z.string().optional().default(""),
}).passthrough();

export const SendMessageSchema = z.object({
  prompt: z.string().optional().default(""),
  attachments: z.array(AttachmentInputSchema).optional().default([]),
  model: z.string().optional().default(""),
  effort: z.string().optional().default(""),
  reasoningEffort: z.string().optional().default(""),
  approvalMode: z.string().optional().default(""),
  mode: z.string().optional().default("send"),
}).passthrough();

export const PatchConversationSchema = z.object({
  title: z.string().optional(),
  model: z.string().optional(),
  effort: z.string().optional(),
  approvalMode: z.string().optional(),
  pinned: z.boolean().optional(),
  starred: z.boolean().optional(),
  archived: z.boolean().optional(),
  tags: z.array(z.string()).optional(),
}).passthrough();

export const ResolvePermissionSchema = z.object({
  requestId: z.string().optional().default(""),
  optionId: z.string().optional(),
  decision: z.string().optional(),
  cancelled: z.boolean().optional().default(false),
  answers: z.record(z.string(), z.unknown()).nullable().optional(),
}).passthrough();

export const RunCommandSchema = z.object({
  command: z.string().trim().min(1, "command is required"),
  args: z.string().optional(),
  scope: z.string().optional(),
  target: z.string().optional(),
  turnId: z.string().optional(),
}).passthrough();

export const ForkFollowupSchema = z.object({
  prompt: z.string().optional().default(""),
  title: z.string().optional(),
  model: z.string().optional(),
  effort: z.string().optional(),
  approvalMode: z.string().optional(),
}).passthrough();

export const HandoffSchema = z.object({
  targetProvider: z.string().trim().min(1, "targetProvider is required"),
  targetModel: z.string().optional().default(""),
  targetEngine: z.string().optional().default("desktop"),
  prompt: z.string().optional().default(""),
  cwd: z.string().optional(),
  effort: z.string().optional(),
  approvalMode: z.string().optional(),
}).passthrough();

export const QueueEnqueueSchema = z.object({
  prompt: z.string().optional(),
  text: z.string().optional(),
  attachments: z.array(AttachmentInputSchema).optional().default([]),
  mode: z.string().optional().default("send"),
  model: z.string().optional().default(""),
  effort: z.string().optional().default(""),
  reasoningEffort: z.string().optional().default(""),
  approvalMode: z.string().optional().default(""),
  pauseQueue: z.boolean().optional().default(false),
}).passthrough();

export const QueueItemPatchSchema = z.object({
  action: z.enum(["send_now", "steer"]).optional(),
  text: z.string().optional(),
  prompt: z.string().optional(),
  direction: z.enum(["up", "down"]).optional(),
  index: z.number().int().min(0).optional(),
  mode: z.string().optional(),
}).passthrough();

export const QueuePauseSchema = z.object({
  paused: z.boolean(),
}).passthrough();

export const GitActionSchema = z.object({
  workspace: z.string().optional().default(""),
  action: z.string().trim().min(1, "action is required"),
  filePath: z.string().optional().default(""),
  message: z.string().optional().default(""),
  stageAll: z.boolean().optional().default(false),
  branch: z.string().optional().default(""),
  hunkIndex: z.union([z.number(), z.string()]).optional(),
  confirm: z.boolean().optional().default(false),
}).passthrough();

export const TerminalRunSchema = z.object({
  command: z.string().trim().min(1, "command is required"),
  cwd: z.string().optional().default(""),
  timeoutMs: z.number().int().positive().max(600_000).optional(),
}).passthrough();

export const UpsertMacroSchema = z.object({
  id: z.string().optional().default(""),
  trigger: z.string().trim().min(1, "trigger is required"),
  title: z.string().optional().default(""),
  body: z.string().trim().min(1, "body is required"),
}).passthrough();

export const BtwRequestSchema = z.object({
  question: z.string().optional(),
  prompt: z.string().optional(),
}).passthrough();

export const ClaimResetSchema = z.object({
  resetId: z.string().optional().default(""),
  project: z.string().optional().default(""),
}).passthrough();

export const ProviderSettingsPatchSchema = z.record(z.string(), z.unknown());

/** Response envelope schemas used for contract verification tests. */
export const HealthResponseSchema = z.object({
  ok: z.boolean(),
  bridge: z.string(),
  authenticated: z.boolean(),
  lsConnected: z.boolean(),
  lsReachable: z.boolean(),
  pid: z.number().int(),
  startedAt: z.string(),
  uptimeSec: z.number().int().nonnegative(),
  codexEnabled: z.boolean(),
  claudeEnabled: z.boolean(),
  ts: z.string(),
}).passthrough();

export const SseEventSchema = z.object({
  type: z.string().min(1),
  convId: z.string().optional(),
  scope: z.string().optional(),
}).passthrough();
