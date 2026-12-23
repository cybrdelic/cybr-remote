# CybrRemote

Native Kotlin + Jetpack Compose Android remote companion (`com.cybrdelic.antigravity`) and strict TypeScript/Zod Node.js host bridge for monitoring, reviewing, and steering **Google Antigravity (Gemini)**, **OpenAI Codex**, and **Anthropic Claude Code** sessions from your phone over LAN or Tailscale.

<p align="center">
  <a href="docs/media/CybrRemote-R2-Command.mp4">
    <img src="docs/media/CybrRemote-R2-Command_preview.gif" alt="CybrRemote — Command Product Film" width="100%" />
  </a>
  <br />
  <sub>
    <b>CybrRemote &mdash; Command</b> &middot; 1080p 24fps with audio &mdash;
    <a href="docs/media/CybrRemote-R2-Command.mp4">▶ Watch Full 1080p Video (MP4)</a>
  </sub>
</p>

## Architecture (`v6.0`)

CybrRemote is structured as a strict, multi-module platform codebase:

- **Android Client (`android/` — Gradle 8.11 · Kotlin 2.1 · Jetpack Compose · Coroutines/Flow)**
  - `:core:model` — Pure JVM `@Serializable` wire DTOs, immutable domain models, and formatting/quota utilities.
  - `:core:network` — OkHttp 4 + SSE cold `Flow<BridgeEvent>`, dual-route LAN ↔ Tailscale failover policy, ETag `304` conditional polling, and streaming binary uploads.
  - `:core:data` — Repositories, two-tier RAM + atomic disk transcript cache, DataStore preferences, and Android Keystore AES-256-GCM `TokenVault` (with automatic one-time migration from `v5.0` preferences).
  - `:core:design` — Restrained Liquid Glass design grammar (21 themes, 11 accents, strict 4-tier radii `99 / 24 / 14 / 6dp`, neutral AGSL `RuntimeShader` optical sheen without chromatic rainbow artifacts, pure Kotlin Markdown AST parser + renderer).
  - `:feature:home` — Unidirectional MVI `HomeReducer` + `HomeViewModel` + virtualized `LazyColumn` feed with borderless nested subagent accordions, instant search/filter, and multi-select batch actions.
  - `:feature:chat` — Unidirectional MVI `ChatReducer` + `ChatViewModel` + virtualized `LazyColumn` transcript (optimistic sends, live SSE delta streaming, collapsible activity disclosures, inline permissions/questions, subagent/live-log drawers, `/btw`, handoff, queue steering).
  - `:feature:files` — Workspace/uploads file browser, inline Markdown/code editor with optimistic-concurrency `mtime` conflict checks, and Agent Edits / Git Uncommitted hunk-level diff review.
  - `:feature:terminal` — Live SSE streaming PC terminal, localhost dev-server port discovery + authenticated WebView proxy, and prompt macros (`{{workspace}}` / `{{clipboard}}`).
  - `:feature:settings` — Unboxed Settings, Theme & Colors Studio, Per-Provider Defaults, and Usage/Quotas/Credits dashboard with banked reset claims.
  - `:feature:media` — Frameless dark-theater lightbox with pinch/pan/double-tap zoom, split-screen before/after image comparison, native `PdfRenderer`, and `Media3 ExoPlayer` streaming video/audio playback.
  - `:app` — Thin `MainActivity` (~200 LOC), explicit compile-time `AppContainer` DI graph, `BridgeMonitorService`, and `CybrWidgetProvider`.

- **Host Bridge (`bridge/` — TypeScript 7 · Zod v4 · Node.js 22)**
  - `bridge/src/protocol/` — Single-source Zod v4 request/response/SSE schemas, typed `HttpError` hierarchy, and `ProviderAdapterContract`.
  - `bridge/src/http/` — Timing-safe Bearer + preview cookie auth, ETag/gzip JSON codec, and declarative `HttpRouter` with guard middleware.
  - `bridge/src/routes/` — 6 modular route tables (`health-search`, `providers`, `files-git`, `queue`, `terminal-preview`, `conversations`).
  - `bridge/src/runtime/app.ts` — Testable composition factory wired into `bridge/server.mjs` and provider runtimes (`desktop-ls`, `acp-manager`, `codex-manager`, `claude-manager`).

## Interface Preview

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/feed.jpg" alt="Multi-Provider Command Feed" width="100%" /><br />
      <b>Multi-Provider Command Feed</b><br />
      <sub>Unified All / Running / Attention / Pinned / Today views with nested subagent accordions</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/progress.jpg" alt="Parallel Agent and Tool Progress" width="100%" /><br />
      <b>Live Agent &amp; Tool Telemetry</b><br />
      <sub>Streaming command execution, subagent drawers, and live task log tailing</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/diff.jpg" alt="Review Changes Diff Sheet" width="100%" /><br />
      <b>Review Changes &amp; Git Diffs</b><br />
      <sub>Agent Edits and Git Uncommitted tabs with tap-line-to-comment and hunk staging</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/plan.jpg" alt="Interactive Plan Approval" width="100%" /><br />
      <b>Interactive Plans &amp; Approvals</b><br />
      <sub>Approve tools, answer structured agent questions, and track progress in real time</sub>
    </td>
  </tr>
</table>

## Quick Start

### 1. Build, Configure & Start the Bridge

Prerequisites: Node.js 20+.

```powershell
cd bridge
npm install
npm run build
Copy-Item bridge-config.example.json bridge-config.json
# Set your LAN IP, optional Tailscale Serve HTTPS URL, and a random bearer token
.\start-bridge.ps1
```

Useful commands:
- `.\start-bridge.ps1 -Once` — Run once without the crash-recovery watchdog
- `.\start-bridge.ps1 -Status` — Print bridge health and active provider status
- `.\start-bridge.ps1 -Stop` — Stop the running bridge
- `.\start-bridge.ps1 -InstallStartup` — Register a per-user Windows logon task

### 2. Build & Install the Android APK

Prerequisites: Android SDK (`platforms/android-35`, `build-tools/35.0.0`, `platform-tools`) and JDK 17. Set `ANDROID_HOME` and `JAVA_HOME`, or place both under `ANDROID_BUILD_ROOT`.

```powershell
.\build.ps1           # Builds build\android\antigravity-remote.apk via Gradle
.\build.ps1 -Install  # Builds and installs cleanly via adb install -r
```

`build.ps1` reads your local gitignored `bridge\bridge-config.json` into build-time `BuildConfig` fields via `CYBR_CONFIG_DIR` (never writing secrets to tracked files). You can also edit endpoints and Keystore-encrypted tokens at runtime under **Settings → Bridge Connection**.

### 3. Run All Tests

```powershell
# Unified suite: Bridge TypeScript typecheck + build + 115+ Node tests + all Android Gradle JVM unit tests
.\tests\run-all-tests.ps1
```

## Security, Privacy & Terms Compliance

This is an independent open-source personal companion project by Cybrdelic and is not affiliated with, sponsored by, or endorsed by Google LLC, OpenAI, or Anthropic. Google and Antigravity are trademarks of Google LLC; CybrRemote uses original Cybrdelic app icons and branding.

- Connects strictly to your own unmodified local installations via sanctioned local interfaces (`agy acp --stdio`, local Antigravity Language Server / `agentapi`, Codex app-server stdio, Claude Code SDK, and local session files).
- Encrypts the stored bridge bearer token on Android with hardware-backed **Android Keystore AES-256-GCM**.
- Contains **zero OAuth token shims or credential extraction**, **zero model/inference proxying**, **zero runtime binary patching**, and **zero multi-user account pooling**.
- Keeps live host configs, bearer tokens, LS credentials, logs, and local build defaults out of version control via [.gitignore](.gitignore).
