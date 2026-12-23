import type { IncomingMessage, ServerResponse } from "node:http";
import type { z } from "zod";
import type {
  BtwRequestSchema,
  ClaimResetSchema,
  CreateConversationSchema,
  ForkFollowupSchema,
  GitActionSchema,
  HandoffSchema,
  PatchConversationSchema,
  QueueEnqueueSchema,
  QueueItemPatchSchema,
  QueuePauseSchema,
  ResolvePermissionSchema,
  RunCommandSchema,
  SendMessageSchema,
  TerminalRunSchema,
  UpsertMacroSchema,
} from "./schemas.js";

export type CreateConversationInput = z.infer<typeof CreateConversationSchema>;
export type SendMessageInput = z.infer<typeof SendMessageSchema>;
export type PatchConversationInput = z.infer<typeof PatchConversationSchema>;
export type ResolvePermissionInput = z.infer<typeof ResolvePermissionSchema>;
export type RunCommandInput = z.infer<typeof RunCommandSchema>;
export type ForkFollowupInput = z.infer<typeof ForkFollowupSchema>;
export type HandoffInput = z.infer<typeof HandoffSchema>;
export type QueueEnqueueInput = z.infer<typeof QueueEnqueueSchema>;
export type QueueItemPatchInput = z.infer<typeof QueueItemPatchSchema>;
export type QueuePauseInput = z.infer<typeof QueuePauseSchema>;
export type GitActionInput = z.infer<typeof GitActionSchema>;
export type TerminalRunInput = z.infer<typeof TerminalRunSchema>;
export type UpsertMacroInput = z.infer<typeof UpsertMacroSchema>;
export type BtwRequestInput = z.infer<typeof BtwRequestSchema>;
export type ClaimResetInput = z.infer<typeof ClaimResetSchema>;

export interface BridgeConfig {
  token: string;
  port: number;
  lanHost?: string;
  tailscaleHost?: string;
  tailscaleUrl?: string;
  providerHistory?: Record<string, unknown>;
}

export interface LsEnvSnapshot {
  lsAddress: string;
  csrfToken: string;
  mtimeMs: number;
  daemonMtimeMs: number;
  pid: number;
  reachable?: boolean;
}

export interface EncodedJsonEntry {
  rawBuf: Buffer;
  gzBuf: Buffer | null;
}

export interface SseHubContract {
  addClient(req: IncomingMessage, res: ServerResponse, convId: string): void;
  emit(type: string, payload?: Record<string, unknown>): void;
  getClientCount(): number;
  close(): void;
}

/** Uniform contract implemented by each provider adapter in ProviderRegistry. */
export interface ProviderAdapterContract {
  readonly kind: string;
  readonly label: string;
  sendTranscript(
    req: IncomingMessage,
    res: ServerResponse,
    id: string,
    opts: { afterStep: number; cursor: string; limit?: number; compact: boolean },
  ): Promise<unknown>;
  getFullStepDetail(id: string, stepId: string): Promise<Record<string, unknown> | null>;
  getCommands(id: string, opts: { includeRevertPoints: boolean }): Promise<Record<string, unknown>>;
  getSubagentTranscript(id: string, subId: string): Promise<Record<string, unknown>>;
  getSubagents(id: string): Promise<unknown[]>;
  resolvePermission(id: string, body: Record<string, unknown>): Promise<Record<string, unknown>>;
  buildBtwContext(id: string): Promise<{ contextSummary: string; cwd: string }>;
  runCommand(id: string, cmd: string, body: Record<string, unknown>): Promise<Record<string, unknown>>;
  sendMessage(id: string, body: SendMessageInput): Promise<Record<string, unknown>>;
  stopTurn(id: string): Promise<Record<string, unknown>>;
  forkFollowup(id: string, body: Record<string, unknown>): Promise<Record<string, unknown>>;
  updateAnnotations(
    id: string,
    annotations: Record<string, unknown>,
    rawBody: Record<string, unknown>,
  ): Promise<Record<string, unknown>>;
  deleteConversation(id: string): Promise<Record<string, unknown>>;
}

export interface ProviderRegistryContract {
  forConversation(id: string): ProviderAdapterContract;
}

/** Explicit dependency injection container passed to every route module. */
export interface BridgeRouteDeps {
  config: BridgeConfig;
  brainRoot: string;
  scratchRoot: string;
  bridgeStartedAt: string;
  hostBootTime: string;
  bridgeSessionMode: string;
  getLiveLsEnv: (force?: boolean) => LsEnvSnapshot;
  isLsReachable: () => boolean;
  rediscoverLiveLsEnv: (opts?: { reason?: string; force?: boolean }) => Promise<LsEnvSnapshot>;
  sseHub: SseHubContract;
  providerRegistry: ProviderRegistryContract;
  // Managers & services (typed cleanly at boundary so legacy .mjs implementations plug in)
  codexManager: Record<string, any>;
  claudeManager: Record<string, any>;
  acpManager: Record<string, any>;
  providerHistory: Record<string, any>;
  nativeProviderHistory: Record<string, any>;
  providerSettings: Record<string, any>;
  providerModels: ((() => Promise<unknown>) & { invalidate?: () => void });
  messageQueue: Record<string, any>;
  workspaceTools: Record<string, any>;
  terminalRunner: Record<string, any>;
  promptMacros: Record<string, any>;
  feedCoordinator: Record<string, any>;
  quickCache: Map<string, unknown>;
  // Shared coordinators & helpers
  getUsageMemo: () => { ts: number; encoded: EncodedJsonEntry | null; dirty: boolean };
  markUsageDirty: () => void;
  refreshUsageMemoAsync: () => Promise<unknown>;
  scheduleUsageRefresh: () => void;
  buildEnrichedProviderUsage: (opts?: { force?: boolean }) => Promise<Record<string, unknown>>;
  claimAntigravityBankedReset: (opts: Record<string, unknown>) => Promise<unknown>;
  isLsConnectionError: (err: unknown) => boolean;
  executeGitAction: (opts: Record<string, unknown>) => Promise<Record<string, unknown>>;
  inspectGitRepos: (roots: string[]) => Promise<unknown[]>;
  parseTaskLogTail: (convDir: string, taskId: string, opts: { offset: number; maxBytes: number }) => unknown;
  safeConvDirName: (id: string) => string;
  isNativeClaudeId: (id: string) => boolean;
  isStaticSnapshotProviderId: (id: string) => boolean;
  detectListeningDevPorts: (opts: { excludePorts: number[] }) => Promise<Array<Record<string, unknown>>>;
  extractPortsFromText: (text: string, exclude: Set<number>) => number[];
  parseValidDevPort: (raw: string, exclude: Set<number>) => number | null;
  proxyLocalDevRequest: (
    req: IncomingMessage,
    res: ServerResponse,
    targetPort: number,
    subPath: string,
    opts: { proxyPrefix: string },
  ) => void;
  callConversationService: (method: string, body: Record<string, unknown>) => Promise<Record<string, unknown>>;
  searchConversationsFullText: (conversations: unknown[], query: string) => Array<Record<string, unknown>>;
  dispatchMessageToConversation: (id: string, body: SendMessageInput) => Promise<Record<string, unknown>>;
  scheduleQueueDrain: (id: string, delayMs?: number) => void;
  invalidateIdleGemCache: (id?: string) => void;
  handleListConversations: (req: IncomingMessage, res: ServerResponse, url: URL) => Promise<unknown>;
  handleCreateConversation: (req: IncomingMessage, res: ServerResponse, parsedBody: CreateConversationInput) => Promise<unknown>;
  handleForkFollowup: (req: IncomingMessage, res: ServerResponse, id: string, parsedBody: ForkFollowupInput) => Promise<unknown>;
  handleHandoff: (req: IncomingMessage, res: ServerResponse, id: string, parsedBody: HandoffInput) => Promise<unknown>;
  warnOnError: (tag: string, err: unknown) => void;
}
