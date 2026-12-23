package com.cybrdelic.antigravity.core.design

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import java.util.Locale

/**
 * Fast, zero-dependency, single-pass Compose syntax & diff highlighter using
 * CybrRemote's restrained editorial palette for both dark and light themes.
 */
object SyntaxHighlighter {
    private const val MAX_CHARS = 32_000
    private val KEYWORDS = setOf(
        "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue",
        "return", "try", "catch", "finally", "throw", "throws", "new", "class", "interface",
        "enum", "extends", "implements", "import", "export", "from", "package", "public",
        "private", "protected", "static", "final", "abstract", "void", "boolean", "int",
        "long", "float", "double", "const", "let", "var", "function", "async", "await",
        "yield", "typeof", "instanceof", "in", "of", "as", "is", "this", "super", "self",
        "null", "nil", "none", "None", "true", "false", "True", "False", "undefined",
        "def", "lambda", "with", "pass", "raise", "assert", "and", "or", "not", "elif",
        "fn", "pub", "mod", "use", "struct", "trait", "impl", "match", "mut", "loop",
        "type", "func", "go", "defer", "val", "fun", "object", "companion", "override",
        "sealed", "data", "suspend", "inline", "when", "readonly", "namespace", "using",
        "SELECT", "FROM", "WHERE", "INSERT", "INTO", "UPDATE", "DELETE", "CREATE", "JOIN",
    )

    fun highlight(code: String, language: String, palette: CybrPalette): AnnotatedString {
        if (code.isEmpty() || code.length > MAX_CHARS) return AnnotatedString(code)
        val normLang = language.trim().lowercase(Locale.US)
        if (normLang == "diff" || normLang == "patch") {
            return highlightDiff(code, palette)
        }

        val cKeyword = if (palette.lightMode) Color(0xFF6B3FA0) else Color(0xFFC4A7E7)
        val cString = if (palette.lightMode) Color(0xFF1F6E43) else Color(0xFF8BD5A3)
        val cComment = palette.faint
        val cNumber = if (palette.lightMode) Color(0xFF9A4E16) else Color(0xFFE6B473)
        val cType = if (palette.lightMode) Color(0xFF1C5F8A) else Color(0xFF7DC4E4)
        val cAnnot = if (palette.lightMode) Color(0xFF8A5300) else Color(0xFFD9B26F)
        val cKey = palette.accentText
        val hashComment = normLang in setOf("py", "python", "sh", "bash", "zsh", "yaml", "yml", "toml", "ps1", "powershell", "rb")

        return buildAnnotatedString {
            append(code)
            val n = code.length
            var i = 0
            while (i < n) {
                val ch = code[i]

                // Line comment // or #
                if ((ch == '/' && i + 1 < n && code[i + 1] == '/') || (hashComment && ch == '#')) {
                    val start = i
                    while (i < n && code[i] != '\n') i++
                    addStyle(SpanStyle(color = cComment, fontStyle = FontStyle.Italic), start, i)
                    continue
                }

                // Block comment /* ... */
                if (ch == '/' && i + 1 < n && code[i + 1] == '*') {
                    val start = i
                    i += 2
                    while (i + 1 < n && !(code[i] == '*' && code[i + 1] == '/')) i++
                    i = (i + 2).coerceAtMost(n)
                    addStyle(SpanStyle(color = cComment, fontStyle = FontStyle.Italic), start, i)
                    continue
                }

                // String literal "...", '...', `...`
                if (ch == '"' || ch == '\'' || ch == '`') {
                    val quote = ch
                    val start = i++
                    while (i < n) {
                        val c = code[i]
                        if (c == '\\' && i + 1 < n) {
                            i += 2
                            continue
                        }
                        if (c == quote) {
                            i++
                            break
                        }
                        if (c == '\n' && quote != '`') break
                        i++
                    }
                    // JSON key check
                    var look = i
                    while (look < n && (code[look] == ' ' || code[look] == '\t')) look++
                    val isJsonKey = (normLang == "json" || normLang == "jsonc") && quote == '"' && look < n && code[look] == ':'
                    addStyle(SpanStyle(color = if (isJsonKey) cKey else cString), start, i)
                    continue
                }

                // Annotation @Foo
                if (ch == '@' && i + 1 < n && (code[i + 1].isLetter() || code[i + 1] == '_')) {
                    val start = i++
                    while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                    addStyle(SpanStyle(color = cAnnot), start, i)
                    continue
                }

                // Number literal
                if (ch.isDigit() && (i == 0 || !code[i - 1].isLetterOrDigit())) {
                    val start = i++
                    while (i < n && (code[i].isLetterOrDigit() || code[i] == '.' || code[i] == '_')) i++
                    addStyle(SpanStyle(color = cNumber), start, i)
                    continue
                }

                // Identifier / Keyword / PascalCase Type
                if (ch.isLetter() || ch == '_') {
                    val start = i++
                    while (i < n && (code[i].isLetterOrDigit() || code[i] == '_')) i++
                    val word = code.substring(start, i)
                    when {
                        word in KEYWORDS -> addStyle(SpanStyle(color = cKeyword, fontWeight = FontWeight.Medium), start, i)
                        word.length >= 2 && word[0].isUpperCase() && word.any { it.isLowerCase() } ->
                            addStyle(SpanStyle(color = cType), start, i)
                    }
                    continue
                }

                i++
            }
        }
    }

    fun highlightDiff(diff: String, palette: CybrPalette): AnnotatedString = buildAnnotatedString {
        append(diff)
        var pos = 0
        for (line in diff.split('\n')) {
            val end = (pos + line.length).coerceAtMost(diff.length)
            when {
                line.startsWith("+") && !line.startsWith("+++") ->
                    addStyle(SpanStyle(color = palette.green, background = palette.greenBg), pos, end)
                line.startsWith("-") && !line.startsWith("---") ->
                    addStyle(SpanStyle(color = palette.red, background = palette.redBg), pos, end)
                line.startsWith("@@") ->
                    addStyle(SpanStyle(color = palette.accentText, fontWeight = FontWeight.Medium), pos, end)
                line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff ") ->
                    addStyle(SpanStyle(color = palette.faint), pos, end)
            }
            pos = end + 1
        }
    }
}
