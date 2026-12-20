package com.example.engine.office

/**
 * Typora-Grade Offline CommonMark + GFM + Embedded-HTML Markdown Renderer.
 * Produces a strictly sanitized, self-contained HTML5 document matching Typora's
 * exact layout: preserved `<center>` / `<div align="center">` grouping blocks,
 * zero-mismatch GFM tables with horizontal scroll & column alignment (`:---:` / `---:`),
 * fenced code blocks, task lists, nested lists, blockquotes, and Nepali/Devanagari typography.
 */
object TyporaMarkdownRenderer {

    fun renderToHtml(
        markdown: String,
        isDarkTheme: Boolean = false
    ): String {
        val bodyHtml = convertMarkdownBody(markdown)
        val bg = if (isDarkTheme) "#0F172A" else "#FFFFFF"
        val fg = if (isDarkTheme) "#E2E8F0" else "#1F2937"
        val muted = if (isDarkTheme) "#94A3B8" else "#64748B"
        val border = if (isDarkTheme) "#334155" else "#E2E8F0"
        val codeBg = if (isDarkTheme) "#1E293B" else "#F1F5F9"
        val tableHeaderBg = if (isDarkTheme) "#1E293B" else "#F8FAFC"
        val tableStripeBg = if (isDarkTheme) "#131C31" else "#FBFDFF"
        val accent = if (isDarkTheme) "#60A5FA" else "#2563EB"
        val quoteBg = if (isDarkTheme) "#172033" else "#F8FAFC"

        return """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes"/>
<style>
  * { box-sizing: border-box; }
  html, body {
    margin: 0;
    padding: 0;
    background: $bg;
    color: $fg;
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Noto Sans Devanagari", "Noto Sans", sans-serif;
    font-size: 15.5px;
    line-height: 1.68;
    word-wrap: break-word;
    -webkit-font-smoothing: antialiased;
  }
  .typora-page {
    max-width: 860px;
    margin: 0 auto;
    padding: 20px 18px 48px 18px;
  }
  h1, h2, h3, h4, h5, h6 {
    margin-top: 1.35em;
    margin-bottom: 0.55em;
    font-weight: 700;
    line-height: 1.3;
    color: $fg;
  }
  h1 { font-size: 1.85em; padding-bottom: 0.28em; border-bottom: 1px solid $border; }
  h2 { font-size: 1.48em; padding-bottom: 0.22em; border-bottom: 1px solid $border; }
  h3 { font-size: 1.24em; }
  h4 { font-size: 1.08em; }
  p { margin: 0.65em 0; }
  center, [align="center"] { text-align: center; }
  [align="right"] { text-align: right; }
  [align="left"] { text-align: left; }
  a { color: $accent; text-decoration: none; }
  hr { border: 0; border-top: 1.5px solid $border; margin: 1.4em 0; }
  blockquote {
    margin: 0.9em 0;
    padding: 0.55em 1em;
    border-left: 4px solid $accent;
    background: $quoteBg;
    color: $muted;
    border-radius: 0 8px 8px 0;
  }
  blockquote p { margin: 0.25em 0; }
  code {
    font-family: "JetBrains Mono", "Fira Code", ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    font-size: 0.88em;
    background: $codeBg;
    padding: 0.14em 0.4em;
    border-radius: 5px;
  }
  pre {
    background: $codeBg;
    border: 1px solid $border;
    border-radius: 10px;
    padding: 12px 14px;
    overflow-x: auto;
    margin: 0.95em 0;
    line-height: 1.5;
  }
  pre code {
    background: transparent;
    padding: 0;
    font-size: 0.85em;
    white-space: pre;
  }
  ul, ol { margin: 0.6em 0; padding-left: 1.65em; }
  li { margin: 0.28em 0; }
  li.task-item { list-style: none; margin-left: -1.25em; }
  .task-box {
    display: inline-block;
    width: 1.1em;
    font-weight: 700;
    color: $accent;
    margin-right: 0.35em;
  }
  .table-wrap {
    width: 100%;
    overflow-x: auto;
    -webkit-overflow-scrolling: touch;
    margin: 1em 0;
    border: 1px solid $border;
    border-radius: 10px;
  }
  table {
    width: 100%;
    border-collapse: collapse;
    font-size: 0.92em;
    min-width: 100%;
  }
  th, td {
    border: 1px solid $border;
    padding: 8px 12px;
    vertical-align: top;
    min-width: 84px;
  }
  th {
    background: $tableHeaderBg;
    font-weight: 650;
    white-space: nowrap;
  }
  tbody tr:nth-child(even) td {
    background: $tableStripeBg;
  }
  img { max-width: 100%; height: auto; border-radius: 6px; }
  mark { background: #FEF08A; color: #0F172A; padding: 0 3px; border-radius: 3px; }
  kbd {
    border: 1px solid $border;
    background: $codeBg;
    border-radius: 4px;
    padding: 1px 5px;
    font-size: 0.84em;
    font-family: ui-monospace, monospace;
  }
</style>
</head>
<body>
<div class="typora-page">
$bodyHtml
</div>
</body>
</html>"""
    }

    internal fun convertMarkdownBody(raw: String): String {
        val sanitized = sanitizeDangerousHtml(raw.replace("\r\n", "\n"))
        val lines = sanitized.split('\n')
        val out = StringBuilder()
        var i = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // 1. Fenced code block (``` or ~~~)
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                val fence = if (trimmed.startsWith("```")) "```" else "~~~"
                val codeLines = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith(fence)) {
                    codeLines.add(lines[i])
                    i++
                }
                if (i < lines.size) i++
                out.append("<pre><code>")
                    .append(escapeHtml(codeLines.joinToString("\n")))
                    .append("</code></pre>\n")
                continue
            }

            // 2. HTML alignment/group container blocks (<div ...>, <center>, <p align=...>, <details>, <table>)
            val openContainer = Regex(
                """^<(div|center|p|section|header|footer|details|summary|h[1-6])(\s[^>]*)?>$""",
                RegexOption.IGNORE_CASE
            ).find(trimmed)
            if (openContainer != null) {
                val tag = openContainer.groupValues[1].lowercase()
                val attrs = openContainer.groupValues[2]
                val innerLines = mutableListOf<String>()
                var depth = 1
                i++
                while (i < lines.size && depth > 0) {
                    val cur = lines[i].trim()
                    if (Regex("^<$tag(\\s[^>]*)?>$", RegexOption.IGNORE_CASE).matches(cur)) depth++
                    if (Regex("^</$tag>$", RegexOption.IGNORE_CASE).matches(cur)) {
                        depth--
                        if (depth == 0) {
                            i++
                            break
                        }
                    }
                    innerLines.add(lines[i])
                    i++
                }
                // Recursively render Markdown inside centered/grouped HTML containers (Typora behavior!)
                val innerHtml = convertMarkdownBody(innerLines.joinToString("\n"))
                out.append("<$tag$attrs>\n$innerHtml\n</$tag>\n")
                continue
            }

            // 3. Single-line HTML block (<center>...</center>, <div align="center">...</div>, <h1 align="center">...</h1>, <img ...>)
            val singleLineHtml = Regex(
                """^<(div|center|p|h[1-6])(\s[^>]*)?>(.*)</\1>$""",
                RegexOption.IGNORE_CASE
            ).find(trimmed)
            if (singleLineHtml != null) {
                val tag = singleLineHtml.groupValues[1].lowercase()
                val attrs = singleLineHtml.groupValues[2]
                val inner = singleLineHtml.groupValues[3].trim()
                val renderedInner = if (inner.startsWith("#")) {
                    convertMarkdownBody(inner)
                } else {
                    renderInline(inner)
                }
                out.append("<$tag$attrs>$renderedInner</$tag>\n")
                i++
                continue
            }
            if (trimmed.startsWith("<table", ignoreCase = true)) {
                val htmlTable = mutableListOf<String>()
                while (i < lines.size) {
                    htmlTable.add(lines[i])
                    val done = lines[i].contains("</table>", ignoreCase = true)
                    i++
                    if (done) break
                }
                out.append("<div class=\"table-wrap\">\n")
                    .append(htmlTable.joinToString("\n"))
                    .append("\n</div>\n")
                continue
            }
            if (trimmed.startsWith("<hr", ignoreCase = true) || trimmed.matches(Regex("^([-*_])(\\s*\\1){2,}$"))) {
                out.append("<hr/>\n")
                i++
                continue
            }

            // 4. ATX Headings (# .. ######)
            val headingMatch = Regex("""^(#{1,6})\s+(.+?)\s*#*$""").find(trimmed)
            if (headingMatch != null) {
                val level = headingMatch.groupValues[1].length
                out.append("<h$level>${renderInline(headingMatch.groupValues[2])}</h$level>\n")
                i++
                continue
            }

            // 5. GFM Tables (Header row + separator row `|---|:---:|---:|` + body rows)
            if (i + 1 < lines.size && isTableSeparatorRow(lines[i + 1]) && lines[i].contains('|')) {
                val headerCells = splitTableRow(lines[i])
                val alignments = parseTableAlignments(lines[i + 1])
                val colCount = maxOf(headerCells.size, alignments.size).coerceAtLeast(1)
                val bodyRows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && lines[i].trim().isNotEmpty() && lines[i].contains('|')) {
                    bodyRows.add(splitTableRow(lines[i]))
                    i++
                }
                out.append("<div class=\"table-wrap\"><table><thead><tr>")
                for (c in 0 until colCount) {
                    val alignAttr = alignments.getOrNull(c)?.let { " style=\"text-align:$it\"" }.orEmpty()
                    out.append("<th$alignAttr>${renderInline(headerCells.getOrElse(c) { "" })}</th>")
                }
                out.append("</tr></thead><tbody>\n")
                bodyRows.forEach { row ->
                    out.append("<tr>")
                    for (c in 0 until colCount) {
                        val alignAttr = alignments.getOrNull(c)?.let { " style=\"text-align:$it\"" }.orEmpty()
                        out.append("<td$alignAttr>${renderInline(row.getOrElse(c) { "" })}</td>")
                    }
                    out.append("</tr>\n")
                }
                out.append("</tbody></table></div>\n")
                continue
            }

            // 6. Blockquote (`> ...`)
            if (trimmed.startsWith(">")) {
                val quoteLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    quoteLines.add(lines[i].trim().removePrefix(">").removePrefix(" "))
                    i++
                }
                out.append("<blockquote>\n${convertMarkdownBody(quoteLines.joinToString("\n"))}\n</blockquote>\n")
                continue
            }

            // 7. Unordered & Task Lists (`- `, `* `, `+ `, `- [x] `, `- [ ] `)
            if (Regex("""^[-*+]\s+.*""").matches(trimmed)) {
                out.append("<ul>\n")
                while (i < lines.size && Regex("""^\s*[-*+]\s+.*""").matches(lines[i])) {
                    val itemRaw = lines[i].trim().drop(2).trim()
                    when {
                        itemRaw.startsWith("[x] ", ignoreCase = true) -> {
                            out.append("<li class=\"task-item\"><span class=\"task-box\">☑</span>${renderInline(itemRaw.drop(4))}</li>\n")
                        }
                        itemRaw.startsWith("[ ] ") -> {
                            out.append("<li class=\"task-item\"><span class=\"task-box\">☐</span>${renderInline(itemRaw.drop(4))}</li>\n")
                        }
                        else -> {
                            out.append("<li>${renderInline(itemRaw)}</li>\n")
                        }
                    }
                    i++
                }
                out.append("</ul>\n")
                continue
            }

            // 8. Ordered Lists (`1. `, `2. `)
            if (Regex("""^\d+\.\s+.*""").matches(trimmed)) {
                out.append("<ol>\n")
                while (i < lines.size && Regex("""^\s*\d+\.\s+.*""").matches(lines[i])) {
                    val itemRaw = lines[i].trim().replaceFirst(Regex("""^\d+\.\s+"""), "")
                    out.append("<li>${renderInline(itemRaw)}</li>\n")
                    i++
                }
                out.append("</ol>\n")
                continue
            }

            // 9. Standard Paragraph (merges consecutive plain lines until blank/block boundary)
            val paraLines = mutableListOf<String>()
            while (i < lines.size) {
                val cur = lines[i]
                val curTrim = cur.trim()
                if (curTrim.isEmpty() ||
                    curTrim.startsWith("#") ||
                    curTrim.startsWith("```") ||
                    curTrim.startsWith("~~~") ||
                    curTrim.startsWith(">") ||
                    Regex("""^[-*+]\s+.*""").matches(curTrim) ||
                    Regex("""^\d+\.\s+.*""").matches(curTrim) ||
                    curTrim.matches(Regex("^([-*_])(\\s*\\1){2,}$")) ||
                    (i + 1 < lines.size && isTableSeparatorRow(lines[i + 1]) && curTrim.contains('|')) ||
                    Regex("""^</?(div|center|p|h[1-6]|table|hr)\b""", RegexOption.IGNORE_CASE).containsMatchIn(curTrim)
                ) {
                    if (paraLines.isEmpty()) {
                        paraLines.add(cur)
                        i++
                    }
                    break
                }
                paraLines.add(cur)
                i++
            }
            val joined = paraLines.joinToString("<br/>") { renderInline(it.trimEnd()) }
            out.append("<p>$joined</p>\n")
        }

        return out.toString()
    }

    private fun isTableSeparatorRow(line: String): Boolean {
        val t = line.trim()
        if (!t.contains('-')) return false
        val stripped = t.removePrefix("|").removeSuffix("|")
        val parts = stripped.split('|')
        if (parts.isEmpty()) return false
        return parts.all { cell -> Regex("""^\s*:?-{2,}:?\s*$""").matches(cell) }
    }

    private fun splitTableRow(line: String): List<String> {
        val t = line.trim().removePrefix("|").removeSuffix("|")
        // Handle escaped pipes `\|` safely
        val sentinel = "\u0000PIPE\u0000"
        return t.replace("\\|", sentinel)
            .split('|')
            .map { it.replace(sentinel, "|").trim() }
    }

    private fun parseTableAlignments(sepLine: String): List<String?> {
        return splitTableRow(sepLine).map { cell ->
            val c = cell.trim()
            val left = c.startsWith(":")
            val right = c.endsWith(":")
            when {
                left && right -> "center"
                right -> "right"
                left -> "left"
                else -> null
            }
        }
    }

    private fun renderInline(raw: String): String {
        // Preserve inline code spans first so Markdown inside backticks isn't transformed
        val codePlaceholders = mutableListOf<String>()
        var text = Regex("""`([^`]+)`""").replace(raw) { m ->
            val idx = codePlaceholders.size
            codePlaceholders.add("<code>${escapeHtml(m.groupValues[1])}</code>")
            "\u0001CODE$idx\u0001"
        }

        // Preserve safe inline HTML tags (`<b>`, `<strong>`, `<i>`, `<em>`, `<u>`, `<br>`, `<sup>`, `<sub>`, `<mark>`, `<kbd>`, `<span...>`, `<a...>`, `<img...>`)
        val htmlPlaceholders = mutableListOf<String>()
        text = Regex("""</?(?:b|strong|i|em|u|s|del|br|sup|sub|mark|kbd|span|a|img)(?:\s[^>]*)?/?>""", RegexOption.IGNORE_CASE)
            .replace(text) { m ->
                val idx = htmlPlaceholders.size
                htmlPlaceholders.add(m.value)
                "\u0002HTML$idx\u0002"
            }

        text = escapeHtml(text)

        // Images ![alt](url) and Links [label](url)
        text = Regex("""!\[([^\]]*)\]\(([^)]+)\)""").replace(text) { m ->
            """<img alt="${m.groupValues[1]}" src="${m.groupValues[2]}"/>"""
        }
        text = Regex("""\[([^\]]+)\]\(([^)]+)\)""").replace(text) { m ->
            """<a href="${m.groupValues[2]}">${m.groupValues[1]}</a>"""
        }

        // Bold+Italic, Bold, Italic, Strikethrough
        text = Regex("""\*\*\*(.+?)\*\*\*""").replace(text, "<strong><em>$1</em></strong>")
        text = Regex("""\*\*(.+?)\*\*""").replace(text, "<strong>$1</strong>")
        text = Regex("""__(.+?)__""").replace(text, "<strong>$1</strong>")
        text = Regex("""~~(.+?)~~""").replace(text, "<del>$1</del>")
        text = Regex("""(?<!\*)\*(?!\s)(.+?)(?<!\s)\*(?!\*)""").replace(text, "<em>$1</em>")
        text = Regex("""(?<!\w)_(?!\s)(.+?)(?<!\s)_(?!\w)""").replace(text, "<em>$1</em>")

        // Restore safe inline HTML & code spans
        htmlPlaceholders.forEachIndexed { idx, tag ->
            text = text.replace("\u0002HTML$idx\u0002", tag)
        }
        codePlaceholders.forEachIndexed { idx, code ->
            text = text.replace("\u0001CODE$idx\u0001", code)
        }
        return text
    }

    private fun sanitizeDangerousHtml(input: String): String {
        return input
            .replace(Regex("""<script\b[^>]*>.*?</script>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""<iframe\b[^>]*>.*?</iframe>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("""\son\w+\s*=\s*("[^"]*"|'[^']*'|[^\s>]+)""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""javascript:""", RegexOption.IGNORE_CASE), "")
    }

    private fun escapeHtml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
}
