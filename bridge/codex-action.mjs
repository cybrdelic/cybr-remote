// Display-only parsing. Never execute or echo a wrapper script, environment or raw result.
function safe(value) {
  const s = String(value || "").replace(/\s+/g, " ").trim();
  if (/authorization|bearer\s|token\b|password|secret|api[_-]?key|credentials?|\.env\b|sk-[\w-]{10}|https?:\/\/\S+@|eyJ[A-Za-z0-9_-]{20,}|(?:^|[\s=:'"])[A-Za-z0-9+/_-]{56,}(?:={1,2})?(?:$|[\s'"])/i.test(s)) {
    // Avoid false positives on normal long filesystem paths containing / or \
    const hasExplicitSecret = /authorization|bearer\s|token\b|password|secret|api[_-]?key|credentials?|\.env\b|sk-[\w-]{10}|https?:\/\/\S+@|eyJ[A-Za-z0-9_-]{20,}/i.test(s);
    if (hasExplicitSecret) return "[sensitive arguments hidden]";
    const tokens = s.split(/[\s=:'"]+/).filter((tok) => /^[A-Za-z0-9+_-]{56,}={0,2}$/.test(tok) && !/^[a-f0-9]{40,64}$/i.test(tok));
    if (tokens.length) return "[sensitive arguments hidden]";
  }
  return s.slice(0, 600);
}

export function describeAction(call, jobs = new Map()) {
  const name = String(call.tool || call.name || call.type || "tool");
  const source = call.arguments ?? call.input ?? "";
  let args = source;
  if (typeof source === "string") {
    try { args = JSON.parse(source); } catch { args = {}; }
  }
  let raw = "";
  if (typeof source === "string") {
    raw = source;
  } else {
    try { raw = JSON.stringify(source); } catch { raw = String(source || ""); }
  }
  const code = String(args?.input ?? args?.code ?? (typeof args === "string" ? args : raw));
  const files = (name === "apply_patch" || code.startsWith("*** Begin Patch") || /tools\.apply_patch\(/.test(code))
    ? [...code.matchAll(/^\*{3} (?:Update|Add|Delete) File: (.+)$/gm)].map(m=>m[1].trim()) : [];
  if (call.type === "fileChange") files.push(...(call.changes || []).map(c=>c.path).filter(Boolean));
  let action, detail;
  if (files.length) {
    action = "Editing " + files.map(f=>f.split(/[\\/]/).pop()).join(", ");
    detail = files.join("\n");
  } else if (name === "wait" || name === "write_stdin" || /tools\.write_stdin\(/.test(code)) {
    const session = args?.session_id ?? code.match(/\bsession_id\s*:\s*(\d+)/)?.[1];
    const key = String(args?.cell_id || session || "");
    const job = jobs.get(key);
    action = job ? "Waiting · " + job.summary.replace(/^Running /, "") :
      "Waiting for " + (session ? "session " : "tool ") + (key || "output");
    return {summary:safe(action),detail:job?.detail || safe(action)};
  } else if (name === "view_image" || /tools\.view_image\(/.test(code)) {
    action = "Inspecting " + (args?.path || code.match(/[\w.-]+\.(?:png|jpe?g|webp)\b/i)?.[0] || "image");
  } else {
    const cmd = call.command || args?.cmd || args?.command ||
      code.match(/eval\(load\([^)]+\)\)\(\s*(["'\x60])((?:\\.|(?!\1)[^\\]){1,8192})\1/)?.[2] ||
      code.match(/tools\.exec_command\(\s*\{\s*cmd\s*:\s*(["'\x60])((?:\\.|(?!\1)[^\\]){1,4096})\1/)?.[2];
    if (cmd) {
      detail = (Array.isArray(cmd) ? cmd.join(" ") : String(cmd)).replace(/\\n/g," ");
      const simple = detail.replace(/^(?:["']?[^;\n]*?(?:powershell|pwsh)(?:\.exe)?["']?)\s+-(?:Command|c)\s+['"]?/i,"").replace(/^Set-Location [^;]+;\s*/i,"");
      const read = simple.match(/^(?:\$\w+\s*=\s*)?(?:Get-Content|cat)\s+(?:-LiteralPath\s+)?([^;|\n]+)/i);
      const write = simple.match(/(?:Set-Content|Add-Content|Out-File)\s+(?:-LiteralPath\s+)?([^;|\n]+)/i);
      if (/^@['"]/.test(simple)) {
        action = write ? "Writing " + write[1] : "Running a script";
        detail = action;
      } else action = read ? "Reading " + read[1] : "Running " + simple;
    } else if (name === "exec") {
      const tools = [...new Set([...code.matchAll(/(?<![.\w])tools\.([\w]+)\(/g)].map(m=>m[1].replace(/^mcp__/, "").replaceAll("__"," · ")))];
      const paths = [...new Set(code.match(/[\w.-]+\.(?:mjs|tsx?|jsx?|py|java|ps1|json|md|png|jpg|cpp|html|css)\b/gi) || [])];
      const saved = code.match(/\)\(load\(["']([\w -]{2,60})["']\)/)?.[1];
      action = tools.length ? "Calling " + tools.join(", ") : saved ? "Running saved command · " + saved : "Processing tool results";
      if (paths.length) action += " · " + paths.slice(0,5).join(", ");
    } else {
      const target = args?.path || args?.file_path || args?.query || args?.pattern || args?.title;
      action = "Running " + name + (target ? " · " + target : "…");
    }
  }
  const summary = safe(action);
  return {summary:summary.slice(0,150), detail:safe(detail || action)};
}

export function resultLabel(output) {
  const text = typeof output === "string" ? output : "";
  const exit = text.match(/(?:exit(?:ed with)?[ _]code|Process exited with code)["']?\s*[:=]?\s*(-?\d+)/i);
  if (exit) return {status: Number(exit[1]) ? "ERROR" : "DONE", output:"Exit code " + exit[1]};
  if (/^Script running with cell ID|^Process running with session ID/i.test(text)) return {status:"DONE",output:"Started in background"};
  return {status:"DONE",output:"Tool returned"};
}

export function rememberJob(jobs, entry, output) {
  if (typeof output !== "string") return;
  const id = output.match(/^(?:Script running with cell ID|Process running with session ID) ([\w:-]+)/i)?.[1];
  if (id) jobs.set(id, entry);
  // Some wrappers print only the process ID on the final output line.
  const session = output.match(/^(?:Script completed|Script running)[\s\S]*\n(\d{3,10})\s*$/)?.[1];
  if (session) jobs.set(session, entry);
}
