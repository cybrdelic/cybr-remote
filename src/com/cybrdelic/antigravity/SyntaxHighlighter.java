package com.cybrdelic.antigravity;

import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Fast, zero-dependency, single-pass syntax highlighter for code blocks, file previews,
 * and unified diffs. Uses a restrained, WCAG-AA readable editorial palette for dark and light themes.
 */
final class SyntaxHighlighter {
    private static final int MAX_HIGHLIGHT_CHARS = 36_000;
    private static final int MAX_HIGHLIGHT_LINES = 520;
    private static final int MAX_LINE_CHARS = 480;

    static final int TOK_KEYWORD = 1;
    static final int TOK_STRING = 2;
    static final int TOK_COMMENT = 3;
    static final int TOK_NUMBER = 4;
    static final int TOK_TYPE = 5;
    static final int TOK_ANNOTATION = 6;
    static final int TOK_KEY = 7;

    private static final Set<String> KEYWORDS_COMMON = new HashSet<>(Arrays.asList(
        "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue",
        "return", "try", "catch", "finally", "throw", "throws", "new", "class", "interface",
        "enum", "extends", "implements", "import", "export", "from", "package", "public",
        "private", "protected", "static", "final", "abstract", "void", "boolean", "byte",
        "short", "int", "long", "float", "double", "char", "const", "let", "var", "function",
        "async", "await", "yield", "typeof", "instanceof", "in", "of", "as", "is", "this",
        "super", "self", "null", "nil", "none", "None", "true", "false", "True", "False",
        "undefined", "def", "lambda", "with", "pass", "raise", "assert", "del", "global",
        "nonlocal", "and", "or", "not", "elif", "fn", "pub", "mod", "use", "struct", "trait",
        "impl", "match", "mut", "ref", "move", "loop", "where", "type", "func", "go", "defer",
        "chan", "select", "range", "map", "val", "fun", "object", "companion", "override",
        "synchronized", "volatile", "transient", "native", "sealed", "record", "readonly",
        "namespace", "using", "virtual", "constexpr", "auto", "template", "typename", "sizeof",
        "typedef", "extern", "inline", "operator", "echo", "then", "fi", "esac", "done",
        "local", "export", "source", "param", "foreach", "SELECT", "FROM", "WHERE", "INSERT",
        "INTO", "UPDATE", "DELETE", "CREATE", "ALTER", "DROP", "TABLE", "INDEX", "JOIN",
        "LEFT", "RIGHT", "INNER", "OUTER", "GROUP", "ORDER", "BY", "HAVING", "LIMIT",
        "OFFSET", "VALUES", "SET", "AND", "OR", "NOT", "NULL", "AS", "ON", "DISTINCT"
    ));

    private SyntaxHighlighter() {}

    static final class Palette {
        final int keyword;
        final int string;
        final int comment;
        final int number;
        final int type;
        final int annotation;
        final int key;

        Palette(Theme th) {
            if (th != null && th.lightMode) {
                keyword    = 0xFF6B3FA0;
                string     = 0xFF1F6E43;
                comment    = th.FAINT;
                number     = 0xFF9A4E16;
                type       = 0xFF1C5F8A;
                annotation = 0xFF8A5300;
                key        = th.BLUE_TEXT;
            } else {
                keyword    = 0xFFC4A7E7;
                string     = 0xFF8BD5A3;
                comment    = th != null ? th.FAINT : 0xFF838B99;
                number     = 0xFFE6B473;
                type       = 0xFF7DC4E4;
                annotation = 0xFFD9B26F;
                key        = th != null ? th.BLUE_TEXT : 0xFF60A5FA;
            }
        }

        int colorFor(int tokType) {
            switch (tokType) {
                case TOK_KEYWORD: return keyword;
                case TOK_STRING: return string;
                case TOK_COMMENT: return comment;
                case TOK_NUMBER: return number;
                case TOK_TYPE: return type;
                case TOK_ANNOTATION: return annotation;
                case TOK_KEY: return key;
                default: return comment;
            }
        }
    }

    static String detectLangFromFilename(String nameOrPath) {
        if (nameOrPath == null || nameOrPath.isEmpty()) return "";
        String low = nameOrPath.toLowerCase(Locale.US);
        int dot = low.lastIndexOf('.');
        if (dot < 0 || dot + 1 >= low.length()) return "";
        String ext = low.substring(dot + 1);
        switch (ext) {
            case "java": case "kt": case "kts": return "java";
            case "js": case "mjs": case "cjs": case "jsx": return "js";
            case "ts": case "tsx": return "ts";
            case "py": case "pyi": return "py";
            case "sh": case "bash": case "zsh": case "ps1": case "psm1": return "sh";
            case "json": case "jsonc": return "json";
            case "yaml": case "yml": case "toml": return "yaml";
            case "xml": case "html": case "htm": case "svg": return "xml";
            case "css": case "scss": case "less": return "css";
            case "sql": return "sql";
            case "c": case "h": case "cpp": case "hpp": case "cc": case "rs": case "go": case "swift": case "cs":
                return "clike";
            case "diff": case "patch": return "diff";
            default: return "";
        }
    }

    private static String normalizeLang(String lang) {
        if (lang == null) return "";
        String l = lang.trim().toLowerCase(Locale.US);
        if (l.isEmpty() || "text".equals(l) || "txt".equals(l) || "plain".equals(l) || "log".equals(l)) return "";
        if (l.contains(".")) {
            String fromExt = detectLangFromFilename(l);
            if (!fromExt.isEmpty()) return fromExt;
        }
        switch (l) {
            case "javascript": case "js": case "jsx": case "mjs": case "cjs": return "js";
            case "typescript": case "ts": case "tsx": return "ts";
            case "java": case "kotlin": case "kt": return "java";
            case "python": case "py": return "py";
            case "bash": case "sh": case "shell": case "zsh": case "powershell": case "pwsh": case "ps1": return "sh";
            case "json": case "jsonc": return "json";
            case "yaml": case "yml": case "toml": return "yaml";
            case "xml": case "html": case "htm": case "svg": return "xml";
            case "css": case "scss": return "css";
            case "sql": return "sql";
            case "c": case "cpp": case "c++": case "csharp": case "cs": case "go": case "rust": case "rs": case "swift":
                return "clike";
            case "diff": case "patch": case "udiff": return "diff";
            default: return l;
        }
    }

    private static boolean usesHashComments(String lang) {
        return "py".equals(lang) || "sh".equals(lang) || "yaml".equals(lang);
    }

    private static boolean usesSlashComments(String lang) {
        return !("py".equals(lang) || "sh".equals(lang) || "yaml".equals(lang) || "xml".equals(lang) || "sql".equals(lang));
    }

    private static boolean isSql(String lang) {
        return "sql".equals(lang);
    }

    private static boolean isXml(String lang) {
        return "xml".equals(lang);
    }

    private static boolean isJsonOrYaml(String lang) {
        return "json".equals(lang) || "yaml".equals(lang);
    }

    static CharSequence highlightCode(String code, String langHint, Theme theme) {
        if (code == null || code.isEmpty()) return "";
        String normLang = normalizeLang(langHint);
        if (code.length() > MAX_HIGHLIGHT_CHARS) return code;
        String clean = code.replace("\r\n", "\n");
        String[] lines = clean.split("\n", -1);
        SpannableStringBuilder ssb = new SpannableStringBuilder(clean);
        Palette pal = new Palette(theme);
        boolean[] inBlock = {false};
        int offset = 0;
        int limit = Math.min(lines.length, MAX_HIGHLIGHT_LINES);
        for (int i = 0; i < limit; i++) {
            String ln = lines[i];
            if (ln.length() <= MAX_LINE_CHARS) {
                highlightLineInto(ssb, offset, ln, normLang, pal, inBlock);
            }
            offset += ln.length() + 1;
        }
        return ssb;
    }

    static SpannableStringBuilder highlightNumberedCode(String code, String fileName, Theme theme, boolean syntaxHighlight) {
        String safeCode = code != null ? code : "";
        String[] lines = safeCode.replace("\r\n", "\n").split("\n", -1);
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        int maxLines = Math.min(lines.length, 1500);
        int lineNumColor = theme.FAINT;
        String normLang = syntaxHighlight ? detectLangFromFilename(fileName) : "";
        if (syntaxHighlight && normLang.isEmpty()) normLang = "clike";
        boolean allowHighlight = syntaxHighlight && safeCode.length() <= 80_000;
        Palette pal = allowHighlight ? new Palette(theme) : null;
        boolean[] inBlock = {false};

        for (int i = 0; i < maxLines; i++) {
            int lnStart = ssb.length();
            String prefix = String.format(Locale.US, "%4d  ", i + 1);
            ssb.append(prefix);
            ssb.setSpan(new ForegroundColorSpan(lineNumColor), lnStart, lnStart + prefix.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

            int codeStart = ssb.length();
            String ln = lines[i];
            ssb.append(ln);
            if (allowHighlight && i < MAX_HIGHLIGHT_LINES && ln.length() <= MAX_LINE_CHARS && ssb.length() <= 80_000) {
                highlightLineInto(ssb, codeStart, ln, normLang, pal, inBlock);
            }
            if (i + 1 < maxLines) ssb.append('\n');
        }
        if (lines.length > maxLines) {
            ssb.append("\n\u2026 (" + (lines.length - maxLines) + " more lines)");
        }
        return ssb;
    }

    static SpannableStringBuilder formatDiff(String code, String fileNameHint, Theme theme) {
        SpannableStringBuilder ssb = new SpannableStringBuilder();
        if (code == null || code.isEmpty()) return ssb;
        String[] lines = code.replace("\r\n", "\n").split("\n", -1);
        String detectedLang = detectLangFromFilename(fileNameHint);
        Palette pal = new Palette(theme);
        final int maxSpannedLines = 420;
        final int maxSpannedChars = 42_000;
        boolean[] inBlock = {false};

        for (int i = 0; i < lines.length; i++) {
            if (i > 0) ssb.append('\n');
            String l = lines[i];
            int start = ssb.length();
            ssb.append(l);
            if (i >= maxSpannedLines || start >= maxSpannedChars) continue;

            if (l.startsWith("+++ ") || l.startsWith("--- ") || l.startsWith("diff --git ")) {
                if (l.startsWith("+++ b/") && detectedLang.isEmpty()) {
                    detectedLang = detectLangFromFilename(l.substring(6).trim());
                }
                ssb.setSpan(new ForegroundColorSpan(theme.MUTED), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new StyleSpan(Typeface.BOLD), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (l.startsWith("@@")) {
                inBlock[0] = false;
                ssb.setSpan(new ForegroundColorSpan(theme.BLUE_TEXT), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new BackgroundColorSpan(theme.BLUE_SUBTLE), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else if (l.startsWith("+") && !l.startsWith("+++")) {
                ssb.setSpan(new BackgroundColorSpan(theme.GREEN_BG), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(theme.GREEN), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (l.length() > 1 && l.length() <= MAX_LINE_CHARS) {
                    boolean[] addBlock = {false};
                    highlightLineInto(ssb, start + 1, l.substring(1), detectedLang.isEmpty() ? "clike" : detectedLang, pal, addBlock);
                }
            } else if (l.startsWith("-") && !l.startsWith("---")) {
                ssb.setSpan(new BackgroundColorSpan(theme.RED_BG), start, ssb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                ssb.setSpan(new ForegroundColorSpan(theme.RED), start, start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                if (l.length() > 1 && l.length() <= MAX_LINE_CHARS) {
                    boolean[] delBlock = {false};
                    highlightLineInto(ssb, start + 1, l.substring(1), detectedLang.isEmpty() ? "clike" : detectedLang, pal, delBlock);
                }
            } else if (l.startsWith(" ") && l.length() > 1 && l.length() <= MAX_LINE_CHARS) {
                highlightLineInto(ssb, start + 1, l.substring(1), detectedLang.isEmpty() ? "clike" : detectedLang, pal, inBlock);
            }
        }
        return ssb;
    }

    /**
     * Resolves the 1-based target line number in a unified diff for a given 0-based line index.
     * Returns -1 if the line is a header or before any hunk.
     */
    static int resolveDiffLineNumber(String diff, int lineIdx) {
        if (diff == null || lineIdx < 0) return -1;
        String[] lines = diff.replace("\r\n", "\n").split("\n", -1);
        if (lineIdx >= lines.length) return -1;
        int curNewLine = -1;
        int curOldLine = -1;
        for (int i = 0; i <= lineIdx; i++) {
            String l = lines[i];
            if (l.startsWith("@@")) {
                int plusIdx = l.indexOf('+');
                if (plusIdx > 0) {
                    curNewLine = parseLeadingInt(l, plusIdx + 1);
                }
                int minusIdx = l.indexOf('-');
                if (minusIdx > 0) {
                    curOldLine = parseLeadingInt(l, minusIdx + 1);
                }
                if (i == lineIdx) return curNewLine > 0 ? curNewLine : curOldLine;
            } else if (l.startsWith("+++") || l.startsWith("---") || l.startsWith("diff --git") || l.startsWith("index ")) {
                if (i == lineIdx) return -1;
            } else if (curNewLine > 0 || curOldLine > 0) {
                if (l.startsWith("+")) {
                    if (i == lineIdx) return curNewLine;
                    curNewLine++;
                } else if (l.startsWith("-")) {
                    if (i == lineIdx) return curOldLine > 0 ? curOldLine : curNewLine;
                    if (curOldLine > 0) curOldLine++;
                } else {
                    if (i == lineIdx) return curNewLine;
                    curNewLine++;
                    if (curOldLine > 0) curOldLine++;
                }
            }
        }
        return -1;
    }

    private static int parseLeadingInt(String s, int from) {
        int val = 0;
        boolean any = false;
        for (int i = from; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                val = val * 10 + (c - '0');
                any = true;
            } else {
                break;
            }
        }
        return any ? val : -1;
    }

    static void highlightLineInto(SpannableStringBuilder ssb, int baseOffset, String line,
                                  String lang, Palette pal, boolean[] inBlockComment) {
        if (line == null || line.isEmpty() || pal == null) return;
        int n = line.length();
        int i = 0;

        if (inBlockComment != null && inBlockComment[0]) {
            int close = line.indexOf("*/");
            if (close < 0) {
                applyTokenSpan(ssb, baseOffset, baseOffset + n, TOK_COMMENT, pal);
                return;
            }
            applyTokenSpan(ssb, baseOffset, baseOffset + close + 2, TOK_COMMENT, pal);
            inBlockComment[0] = false;
            i = close + 2;
        }

        boolean slashCmt = usesSlashComments(lang);
        boolean hashCmt = usesHashComments(lang);
        boolean sqlMode = isSql(lang);
        boolean xmlMode = isXml(lang);
        boolean kvMode = isJsonOrYaml(lang);

        // YAML key: value heuristic at start of line
        if ("yaml".equals(lang) && i == 0) {
            int ws = 0;
            while (ws < n && (line.charAt(ws) == ' ' || line.charAt(ws) == '-')) ws++;
            if (ws < n && line.charAt(ws) != '#') {
                int colon = line.indexOf(':', ws);
                if (colon > ws && (colon + 1 == n || line.charAt(colon + 1) == ' ')) {
                    applyTokenSpan(ssb, baseOffset + ws, baseOffset + colon, TOK_KEY, pal);
                    i = colon + 1;
                }
            }
        }

        while (i < n) {
            char c = line.charAt(i);

            // Comments
            if (slashCmt && c == '/' && i + 1 < n) {
                char next = line.charAt(i + 1);
                if (next == '/') {
                    applyTokenSpan(ssb, baseOffset + i, baseOffset + n, TOK_COMMENT, pal);
                    return;
                }
                if (next == '*') {
                    int close = line.indexOf("*/", i + 2);
                    if (close < 0) {
                        if (inBlockComment != null) inBlockComment[0] = true;
                        applyTokenSpan(ssb, baseOffset + i, baseOffset + n, TOK_COMMENT, pal);
                        return;
                    }
                    applyTokenSpan(ssb, baseOffset + i, baseOffset + close + 2, TOK_COMMENT, pal);
                    i = close + 2;
                    continue;
                }
            }
            if (hashCmt && c == '#') {
                applyTokenSpan(ssb, baseOffset + i, baseOffset + n, TOK_COMMENT, pal);
                return;
            }
            if (sqlMode && c == '-' && i + 1 < n && line.charAt(i + 1) == '-') {
                applyTokenSpan(ssb, baseOffset + i, baseOffset + n, TOK_COMMENT, pal);
                return;
            }
            if (xmlMode && c == '<' && line.startsWith("<!--", i)) {
                int close = line.indexOf("-->", i + 4);
                int end = close >= 0 ? close + 3 : n;
                applyTokenSpan(ssb, baseOffset + i, baseOffset + end, TOK_COMMENT, pal);
                i = end;
                continue;
            }

            // XML/HTML tags
            if (xmlMode && c == '<' && i + 1 < n) {
                int j = i + 1;
                if (line.charAt(j) == '/' || line.charAt(j) == '?') j++;
                int nameStart = j;
                while (j < n && (Character.isLetterOrDigit(line.charAt(j)) || line.charAt(j) == '-' || line.charAt(j) == ':' || line.charAt(j) == '_')) j++;
                if (j > nameStart) {
                    applyTokenSpan(ssb, baseOffset + nameStart, baseOffset + j, TOK_KEY, pal);
                    i = j;
                    continue;
                }
            }

            // Strings ("...", '...', `...`)
            if (c == '"' || c == '\'' || (c == '`' && ("js".equals(lang) || "ts".equals(lang) || "sh".equals(lang) || "clike".equals(lang) || lang.isEmpty()))) {
                int start = i++;
                while (i < n) {
                    char sc = line.charAt(i);
                    if (sc == '\\' && i + 1 < n) {
                        i += 2;
                        continue;
                    }
                    if (sc == c) {
                        i++;
                        break;
                    }
                    i++;
                }
                int tokKind = TOK_STRING;
                if (kvMode && c == '"') {
                    int probe = i;
                    while (probe < n && line.charAt(probe) == ' ') probe++;
                    if (probe < n && line.charAt(probe) == ':') tokKind = TOK_KEY;
                }
                applyTokenSpan(ssb, baseOffset + start, baseOffset + i, tokKind, pal);
                continue;
            }

            // Annotations / Decorators (@Override, @dataclass)
            if (c == '@' && i + 1 < n && Character.isLetter(line.charAt(i + 1))) {
                int start = i++;
                while (i < n && (Character.isLetterOrDigit(line.charAt(i)) || line.charAt(i) == '_')) i++;
                applyTokenSpan(ssb, baseOffset + start, baseOffset + i, TOK_ANNOTATION, pal);
                continue;
            }

            // Numbers (0x..., 123, 3.14f)
            if (c >= '0' && c <= '9' && (i == 0 || !isIdentChar(line.charAt(i - 1)))) {
                int start = i++;
                while (i < n) {
                    char nc = line.charAt(i);
                    if ((nc >= '0' && nc <= '9') || (nc >= 'a' && nc <= 'f') || (nc >= 'A' && nc <= 'F')
                            || nc == 'x' || nc == 'X' || nc == '.' || nc == '_' || nc == 'L' || nc == 'f' || nc == 'd') {
                        i++;
                    } else {
                        break;
                    }
                }
                applyTokenSpan(ssb, baseOffset + start, baseOffset + i, TOK_NUMBER, pal);
                continue;
            }

            // Identifiers, Keywords & Capitalized Type Names
            if (isIdentStart(c)) {
                int start = i++;
                while (i < n && isIdentChar(line.charAt(i))) i++;
                String word = line.substring(start, i);
                if (KEYWORDS_COMMON.contains(word) || (sqlMode && KEYWORDS_COMMON.contains(word.toUpperCase(Locale.US)))) {
                    applyTokenSpan(ssb, baseOffset + start, baseOffset + i, TOK_KEYWORD, pal);
                } else if (word.length() >= 2 && Character.isUpperCase(word.charAt(0)) && hasLowerCase(word)) {
                    applyTokenSpan(ssb, baseOffset + start, baseOffset + i, TOK_TYPE, pal);
                }
                continue;
            }

            i++;
        }
    }

    private static void applyTokenSpan(SpannableStringBuilder ssb, int start, int end, int tokKind, Palette pal) {
        if (start >= end || start < 0 || end > ssb.length()) return;
        ssb.setSpan(new ForegroundColorSpan(pal.colorFor(tokKind)), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (tokKind == TOK_COMMENT) {
            ssb.setSpan(new StyleSpan(Typeface.ITALIC), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }

    private static boolean isIdentStart(char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || c == '$';
    }

    private static boolean isIdentChar(char c) {
        return isIdentStart(c) || (c >= '0' && c <= '9');
    }

    private static boolean hasLowerCase(String s) {
        for (int i = 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'a' && c <= 'z') return true;
        }
        return false;
    }
}
