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
        "right", "outer", "inner", "on", "group", "order", "by", "asc", "desc", "limit", "offset",
        "distinct", "having", "union", "all", "and", "or", "not", "null", "is", "in", "like", "as",
        "primary", "key", "foreign", "references", "default", "begin", "commit", "rollback", "transaction"
    )

    private val JSON_REGEX = Regex(
        """("(?:\\.|[^"\\])*")\s*:|("(?:\\.|[^"\\])*")|\b(true|false|null)\b|(-?\d+(?:\.\d+)?)"""
    )

    private val YAML_REGEX = Regex(
        """(#[^\n]*)|^(\s*[\w.-]+)\s*:|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|\b(true|false|null|yes|no)\b|\b(-?\d+(?:\.\d+)?)\b""",
        setOf(RegexOption.MULTILINE)
    )

    private val MARKUP_REGEX = Regex(
        """(<!--[\s\S]*?-->)|(</?[A-Za-z][A-Za-z0-9:_-]*)|(\s[A-Za-z_:][A-Za-z0-9:._-]*)(?==)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')"""
    )

    private val GENERAL_REGEX = Regex(
        """(--[^\n]*|//[^\n]*|/\*[\s\S]*?\*/|#[^\n]*)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|`(?:\\.|[^`\\])*`)|(@[A-Za-z_][A-Za-z0-9_]*)|\b(\d+(?:[._]\d+)*)\b|\b([A-Za-z_][A-Za-z0-9_]*)\b"""
    )

    fun highlight(code: String, language: String, isDark: Boolean): AnnotatedString {
        if (code.isEmpty()) return AnnotatedString("")
        val colors = if (isDark) DarkSyntax else LightSyntax
        val lang = language.trim().lowercase()

        return when (lang) {
            "json", "jsonc" -> highlightJson(code, colors)
            "yaml", "yml" -> highlightYaml(code, colors)
            "html", "htm", "xml", "svg" -> highlightMarkup(code, colors)
            else -> highlightGeneral(code, lang, colors)
        }
    }

    private fun highlightGeneral(code: String, lang: String, colors: SyntaxColors): AnnotatedString {
        val keywords = when (lang) {
            "kt", "kotlin", "java" -> KOTLIN_JAVA_KEYWORDS
            "js", "javascript", "ts", "typescript", "jsx", "tsx" -> JS_TS_KEYWORDS
            "py", "python" -> PYTHON_KEYWORDS
            "sh", "bash", "zsh", "shell" -> BASH_KEYWORDS
            "sql", "sqlite", "postgres", "mysql" -> SQL_KEYWORDS
            else -> KOTLIN_JAVA_KEYWORDS + JS_TS_KEYWORDS + PYTHON_KEYWORDS
        }
        val hashComments = lang in setOf("py", "python", "sh", "bash", "zsh", "shell", "")
        val dashComments = lang in setOf("sql", "sqlite", "postgres", "mysql")
        val slashComments = lang !in setOf("py", "python", "sh", "bash", "zsh", "shell")
        val caseInsensitive = dashComments

        return buildAnnotatedString {
            append(code)
            GENERAL_REGEX.findAll(code).forEach { match ->
                val start = match.range.first
                val end = match.range.last + 1
                val comment = match.groups[1]?.value
                val strLit = match.groups[2]?.value
                val annotation = match.groups[3]?.value
                val number = match.groups[4]?.value
                val ident = match.groups[5]?.value

                when {
                    comment != null -> {
                        val valid = (comment.startsWith("#") && hashComments) ||
                            (comment.startsWith("--") && dashComments) ||
                            ((comment.startsWith("//") || comment.startsWith("/*")) && slashComments)
                        if (valid) addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), start, end)
                    }
                    strLit != null -> addStyle(SpanStyle(color = colors.string), start, end)
                    annotation != null -> addStyle(SpanStyle(color = colors.annotation), start, end)
                    number != null -> addStyle(SpanStyle(color = colors.number), start, end)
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
        JSON_REGEX.findAll(code).forEach { m ->
            m.groups[1]?.let { addStyle(SpanStyle(color = colors.property), it.range.first, it.range.last + 1) }
            m.groups[2]?.let { addStyle(SpanStyle(color = colors.string), it.range.first, it.range.last + 1) }
            m.groups[3]?.let { addStyle(SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1) }
            m.groups[4]?.let { addStyle(SpanStyle(color = colors.number), it.range.first, it.range.last + 1) }
        }
    }

    private fun highlightYaml(code: String, colors: SyntaxColors): AnnotatedString = buildAnnotatedString {
        append(code)
        YAML_REGEX.findAll(code).forEach { m ->
            m.groups[1]?.let { addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), it.range.first, it.range.last + 1) }
            m.groups[2]?.let { addStyle(SpanStyle(color = colors.property), it.range.first, it.range.last + 1) }
            m.groups[3]?.let { addStyle(SpanStyle(color = colors.string), it.range.first, it.range.last + 1) }
            m.groups[4]?.let { addStyle(SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1) }
            m.groups[5]?.let { addStyle(SpanStyle(color = colors.number), it.range.first, it.range.last + 1) }
        }
    }

    private fun highlightMarkup(code: String, colors: SyntaxColors): AnnotatedString = buildAnnotatedString {
        append(code)
        MARKUP_REGEX.findAll(code).forEach { m ->
            m.groups[1]?.let { addStyle(SpanStyle(color = colors.comment, fontStyle = FontStyle.Italic), it.range.first, it.range.last + 1) }
            m.groups[2]?.let { addStyle(SpanStyle(color = colors.keyword, fontWeight = FontWeight.Medium), it.range.first, it.range.last + 1) }
            m.groups[3]?.let { addStyle(SpanStyle(color = colors.property), it.range.first, it.range.last + 1) }
            m.groups[4]?.let { addStyle(SpanStyle(color = colors.string), it.range.first, it.range.last + 1) }
        }
    }
}
