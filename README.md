# CybrRemote

Native Android remote companion (`com.cybrdelic.antigravity`) and local Node.js host bridge for monitoring, reviewing, and steering **Google Antigravity (Gemini)**, **OpenAI Codex**, and **Anthropic Claude Code** sessions from your phone over LAN or Tailscale.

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

## Interface Preview

<table>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/feed.jpg" alt="Multi-Provider Command Feed" width="100%" /><br />
      <b>Multi-Provider Command Feed</b><br />
      <sub>Unified All / Today / Attention / Gemini / Codex / Claude views with live status badges</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/progress.jpg" alt="Parallel Agent and Tool Progress" width="100%" /><br />
      <b>Live Agent &amp; Tool Telemetry</b><br />
      <sub>Streaming command execution, subagent status cards, and inline file read/edit logs</sub>
    </td>
  </tr>
  <tr>
    <td align="center" width="50%">
      <img src="docs/screenshots/diff.jpg" alt="Review Changes Diff Sheet" width="100%" /><br />
      <b>Review Changes &amp; Git Diffs</b><br />
      <sub>Agent Edits and Git Uncommitted tabs with syntax-highlighted hunks and git actions</sub>
    </td>
    <td align="center" width="50%">
      <img src="docs/screenshots/plan.jpg" alt="Interactive Plan Approval" width="100%" /><br />
      <b>Interactive Plans &amp; Approvals</b><br />
      <sub>Approve or request changes, answer agent questions, and track task checklists in real time</sub>
    </td>
  </tr>
</table>

## Features

- **Unified Multi-Provider Control**
  - Monitor and interact with **Antigravity (Gemini)** (Desktop Language Server + `agy` ACP), **Codex**, and **Claude Code** from one feed.
  - Per-provider model, reasoning effort, and approval mode controls, cross-provider handoff, background task log streaming, live usage/quota meters, and token-by-token delta SSE streaming.
- **Remote Developer Workflow Tools**
  - **Direct PC Terminal** (`/terminal`): workspace-scoped zero-token shell runner with live SSE output streaming, history, and kill controls.
  - **PC `localhost` Preview Proxy** (`/preview`): auto-detects local dev-server ports and proxies loopback HTTP traffic into an embedded authenticated WebView.
  - **Inline File Editor & Hunk-Level Git Staging**: edit workspace files directly with mtime conflict checks, and stage, unstage, or discard individual unified-diff hunks.
  - **Prompt Macros & Hands-Free Voice** (`/macros`): persistent `/` prompt templates with `{{workspace}}` and `{{clipboard}}` expansion, spoken punctuation cleanup, and long-press Mic auto-send.
- **Pure Android SDK Java Client**
  - Zero Gradle or third-party Android UI dependencies — built directly with `aapt2`, `javac -source 17`, `d8`, `zipalign`, and `apksigner` (`minSdk 29`, `targetSdk 35`).
  - Architectural AGSL frosted glass & volumetric backdrop lighting (API 33+, Canvas fallback on API 29–32), damped spring & FLIP layout animations, swipe navigation, 21 themes, Android `ACTION_SEND` share target, and a native Home Screen Widget.
  - Rich chat stream with Markdown, syntax-highlighted code blocks, collapsible thought/tool disclosures, inline image/video/PDF viewer, file browser, and streaming binary uploads.
- **Resilient Local Bridge & Failover**
  - Automatic **LAN → HTTPS Tailscale Serve** route failover with backoff, network-change detection, and safe non-replaying writes.
  - Automatic Antigravity Language Server daemon discovery, port rollover hot-reload, Server-Sent Events (SSE) push updates, and a supervised PowerShell watchdog (`start-bridge.ps1`).

## Repository Layout

```text
.
├── src/com/cybrdelic/antigravity/  # Native Java Android client (UI, AGSL shaders, API client, media viewer)
├── res/                            # Android resources & vector icons (bridge_defaults.xml is gitignored)
├── assets/                         # Material Icons font
├── bridge/                         # Node.js HTTP/SSE bridge (Antigravity, Codex, Claude Code)
│   ├── server.mjs                  # Main HTTP/SSE API server & provider router
│   ├── start-bridge.ps1            # Crash-recovery watchdog & Windows logon task helper
│   ├── bridge-config.example.json  # Template config (copy to gitignored bridge-config.json)
│   └── test/                       # Node unit & integration test suite
├── tests/                          # Pure-JVM Android transport/model tests & unified test runner
├── docs/                           # Product film (docs/media/) and interface stills (docs/screenshots/)
├── AndroidManifest.xml             # App manifest
└── build.ps1                       # Command-line Android APK build & signing script
```

## Quick Start

### 1. Configure & Start the Bridge

Prerequisites: Node.js 20+. (Optional: `npm install` inside `bridge/` for the Claude Agent SDK.)

```powershell
cd bridge
Copy-Item bridge-config.example.json bridge-config.json
# Set your LAN IP, optional Tailscale Serve HTTPS URL, and a random bearer token
.\start-bridge.ps1
```

Useful commands:
- `.\start-bridge.ps1 -Once` — Run once without the crash-recovery watchdog
- `.\start-bridge.ps1 -Status` — Print bridge health and active provider status
- `.\start-bridge.ps1 -Stop` — Stop the running bridge
- `.\start-bridge.ps1 -InstallStartup` — Register a per-user Windows logon task

Optional environment variables:
- `ANTIGRAVITY_BRAIN_ROOT` — Defaults to `~/.gemini/antigravity/brain`
- `ANTIGRAVITY_DAEMON_DIR` — Defaults to `~/.gemini/antigravity/daemon`
- `ANTIGRAVITY_SCRATCH_ROOT` — Defaults to `~/.gemini/antigravity/scratch`
- `ANTIGRAVITY_AGENTAPI_BAT` — Defaults to `~/.gemini/antigravity/bin/agentapi.bat`
- `ANTIGRAVITY_LS_ADDRESS` & `ANTIGRAVITY_CSRF_TOKEN` — Optional manual override (auto-discovered from the live daemon by default)
- `CYBR_CODEX_EXE` / `AGY_BIN` — Optional CLI binary path overrides

For off-WiFi access, expose the local bridge port via [Tailscale Serve](https://tailscale.com/kb/1312/serve) (`tailscale serve --bg 4420`) and set `"tailscaleUrl": "https://<your-host>.<tailnet>.ts.net"` in `bridge/bridge-config.json`.

### 2. Build & Install the Android APK

Prerequisites: Android SDK (`platforms/android-35`, `build-tools/35.0.0`, `platform-tools`) and JDK 17+. Set `ANDROID_SDK_ROOT` (or `ANDROID_HOME`) and `JAVA_HOME`, or place both under `ANDROID_BUILD_ROOT`.

```powershell
.\build.ps1          # Compiles and signs build\android\antigravity-remote.apk
.\build.ps1 -Install # Builds, installs via adb, and launches the app
```

`build.ps1` injects your local gitignored `bridge\bridge-config.json` into gitignored `res\values\bridge_defaults.xml`. You can also edit bridge endpoints and bearer token at runtime under **Settings → Bridge Connection**.

### 3. Run Tests

```powershell
# Node bridge test suite
cd bridge && npm test

# Full suite (Node bridge tests + pure-JVM Android unit tests)
.\tests\run-all-tests.ps1
```

## Security, Privacy & Terms Compliance

This is an independent open-source personal companion project by Cybrdelic and is not affiliated with, sponsored by, or endorsed by Google LLC, OpenAI, or Anthropic. Google and Antigravity are trademarks of Google LLC; CybrRemote uses original Cybrdelic app icons and branding.

- Connects strictly to your own unmodified local installations via sanctioned local interfaces (`agy acp --stdio`, local Antigravity Language Server / `agentapi`, Codex app-server stdio, Claude Code SDK, and local session files).
- Contains **zero OAuth token shims or credential extraction**, **zero model/inference proxying**, **zero runtime binary patching**, and **zero multi-user account pooling**.
- Keeps live host configs, bearer tokens, LS credentials, logs, and local build defaults out of version control via [.gitignore](.gitignore).
