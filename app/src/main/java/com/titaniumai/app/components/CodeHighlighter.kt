package com.titaniumai.app.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight

object CodeHighlighter {

    private data class SyntaxColors(
        val keyword: Color,
        val string: Color,
        val comment: Color,
        val number: Color,
        val property: Color,
        val annotation: Color
    )

    private val DarkSyntax = SyntaxColors(
        keyword = Color(0xFFD99B78),
        string = Color(0xFFA8C98F),
        comment = Color(0xFF7D7B73),
        number = Color(0xFFD4B57E),
        property = Color(0xFF8AB4D8),
        annotation = Color(0xFFC8A5D8)
    )

    private val LightSyntax = SyntaxColors(
        keyword = Color(0xFF9E4220),
        string = Color(0xFF2D6A36),
        comment = Color(0xFF8A857C),
        number = Color(0xFF8C5B12),
        property = Color(0xFF1E578A),
        annotation = Color(0xFF6B3D8A)
    )

    private val KOTLIN_JAVA_KEYWORDS = setOf(
        "package", "import", "class", "interface", "object", "fun", "val", "var", "if", "else",
        "when", "for", "while", "do", "return", "break", "continue", "try", "catch", "finally",
        "throw", "private", "public", "protected", "internal", "override", "open", "abstract",
        "sealed", "data", "enum", "companion", "suspend", "inline", "lateinit", "by", "in", "is",
        "as", "null", "true", "false", "this", "super", "new", "void", "static", "final", "extends",
        "implements", "throws", "boolean", "int", "long", "float", "double", "char", "byte", "switch", "case"
    )

    private val JS_TS_KEYWORDS = setOf(
        "const", "let", "var", "function", "return", "if", "else", "for", "while", "do", "switch",
        "case", "break", "continue", "try", "catch", "finally", "throw", "new", "class", "extends",
        "import", "export", "from", "default", "async", "await", "interface", "type", "enum",
        "implements", "private", "public", "protected", "readonly", "null", "undefined", "true", "false", "this"
    )

    private val PYTHON_KEYWORDS = setOf(
        "def", "class", "import", "from", "as", "if", "elif", "else", "for", "while", "break",
        "continue", "return", "yield", "try", "except", "finally", "raise", "with", "lambda",
        "pass", "in", "is", "not", "and", "or", "None", "True", "False", "async", "await", "self"
    )

    private val BASH_KEYWORDS = setOf(
        "if", "then", "else", "elif", "fi", "for", "in", "do", "done", "while", "case", "esac",
        "function", "export", "local", "return", "echo", "exit", "set", "cd", "curl", "grep",
        "awk", "sed", "cat", "rm", "mkdir", "cp", "mv", "git", "gradle", "sudo"
    )

    private val SQL_KEYWORDS = setOf(
        "select", "from", "where", "insert", "into", "values", "update", "set", "delete", "create",
        "table", "index", "virtual", "using", "alter", "add", "column", "drop", "join", "left",
        "inner", "on", "group", "order", "by", "asc", "desc", "limit", "distinct", "and", "or", "not", "null", "as"
    )

    private val JSON_TOKEN_REGEX = Regex(
        """("(?:\\.|[^"\\])*")\s*:|("(?:\\.|[^"\\])*")|\b(true|false|null)\b|(-?\d+(?:\.\d+)?)"""
    )

    private val GENERAL_TOKEN_REGEX = Regex(
        """(//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`)|(@[A-Za-z_][A-Za-z0-9_]*)|\b(\d+(?:[._]\d+)*)\b|\b([A-Za-z_][A-Za-z0-9_]*)\b"""
    )

    fun highlight(code: String, language: String, isDark: Boolean): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        val colors = if (isDark) DarkSyntax else LightSyntax
        val lang = language.trim().lowercase()

        if (lang == "json" || lang == "jsonc") {
            return highlightJson(code, colors)
        }

        val keywords = when (lang) {
            "kt", "kotlin", "java" -> KOTLIN_JAVA_KEYWORDS
            "js", "javascript", "ts", "typescript", "jsx", "tsx" -> JS_TS_KEYWORDS
            "py", "python" -> PYTHON_KEYWORDS
            "sh", "bash", "zsh", "shell" -> BASH_KEYWORDS
            "sql", "sqlite" -> SQL_KEYWORDS
            else -> KOTLIN_JAVA_KEYWORDS + JS_TS_KEYWORDS + PYTHON_KEYWORDS
        }
        val hashComments = lang in setOf("py", "python", "sh", "bash", "zsh", "shell", "yaml", "yml", "")
        val slashComments = lang !in setOf("py", "python", "sh", "bash", "zsh", "shell", "yaml", "yml")
        val caseInsensitive = lang in setOf("sql", "sqlite")

        return buildAnnotatedString {
            append(code)
            GENERAL_TOKEN_REGEX.findAll(code).forEach { match ->
                val start = match.range.first
                val end = match.range.last + 1
                val comment = match.groups[1]?.value
                val strLit = match.groups[2]?.value
                val annotation = match.groups[3]?.value
                val number = match.groups[4]?.value
                val ident = match.groups[5]?.value

                when {
                    comment != null -> {
                        val validComment = (comment.startsWith("#") && hashComments) ||
                            ((comment.startsWith("//") || comment.startsWith("/*")) && slashComments)
                        if (validComment) {
                            addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), start, end)
                        }
                    }
                    strLit != null -> {
                        addStyle(SpanStyle(color = colors.string), start, end)
                    }
                    annotation != null -> {
                        addStyle(SpanStyle(color = colors.annotation), start, end)
                    }
                    number != null -> {
                        addStyle(SpanStyle(color = colors.number), start, end)
                    }
                    ident != null -> {
                        val lookup = if (caseInsensitive) ident.lowercase() else ident
                        if (lookup in keywords) {
                            addStyle(SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium), start, end)
                        }
                    }
                }
            }
        }
    }

    private fun highlightJson(code: String, colors: SyntaxColors): AnnotatedString = buildAnnotatedString {
        append(code)
        JSON_TOKEN_REGEX.findAll(code).forEach { match ->
            match.groups[1]?.let { keyGroup ->
                addStyle(SpanStyle(color = colors.property), keyGroup.range.first, keyGroup.range.last + 1)
            }
            match.groups[2]?.let { strGroup ->
                addStyle(SpanStyle(color = colors.string), strGroup.range.first, strGroup.range.last + 1)
            }
            match.groups[3]?.let { boolGroup ->
                addStyle(SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium), boolGroup.range.first, boolGroup.range.last + 1)
            }
            match.groups[4]?.let { numGroup ->
                addStyle(SpanStyle(color = colors.number), numGroup.range.first, numGroup.range.last + 1)
            }
        }
    }
}
