package app.mcreatormobile.workspace.codegen.ftl

class YamlException(message: String) : Exception(message)

/**
 * Small YAML reader for the subset the MCreator generator files use: block mappings, block lists
 * (scalars and mappings), flow lists/maps on one line, quoted/plain scalars, comments, `key: |`/`>` blocks.
 * Scalars stay strings except flow lists/maps of scalars. Anything it does not understand throws.
 */
object Yaml {
    private class Line(val indent: Int, val text: String, val no: Int)

    fun parse(text: String): Any? {
        val lines = ArrayList<Line>()
        val raw = text.removePrefix("﻿").lines()
        var i = 0
        while (i < raw.size) {
            val r = raw[i]
            val stripped = stripComment(r)
            if (stripped.isBlank()) { i++; continue }
            val indent = stripped.indexOfFirst { it != ' ' }
            if (stripped.trim() == "---") { i++; continue }
            val t = stripped.trim()
            // block scalar: key: | or key: >
            if (Regex(".*:\\s*[|>][+-]?$").matches(t) || t == "|" || t == ">") {
                val sb = StringBuilder()
                var j = i + 1
                val base = raw.drop(j).firstOrNull { it.isNotBlank() }?.indexOfFirst { it != ' ' } ?: 0
                while (j < raw.size && (raw[j].isBlank() || raw[j].indexOfFirst { it != ' ' } >= maxOf(base, indent + 1))) {
                    sb.append(raw[j].drop(minOf(base, raw[j].length))).append('\n'); j++
                }
                val head = t.substringBeforeLast(':', "")
                val folded = t.endsWith(">") || t.endsWith(">-") || t.endsWith(">+")
                var body = sb.toString().trimEnd('\n')
                if (folded) body = body.lines().joinToString(" ") { it.trim() }.trim()
                lines += Line(indent, (if (head.isEmpty()) "" else "$head: ") + quoteBlock(body), i + 1)
                i = j; continue
            }
            // multi-line flow list/map: join until brackets balance
            var joined = t
            var j = i + 1
            val valuePart = if (t.startsWith("- ")) t.removePrefix("- ") else t.substringAfter(": ", "")
            if (valuePart.startsWith("[") || valuePart.startsWith("{")) {
                while (!balanced(joined) && j < raw.size) { joined += " " + stripComment(raw[j]).trim(); j++ }
            }
            lines += Line(indent, joined, i + 1)
            i = j
        }
        if (lines.isEmpty()) return null
        val pos = intArrayOf(0)
        val v = block(lines, pos, lines[0].indent)
        if (pos[0] != lines.size) throw YamlException("Unexpected content at line ${lines[pos[0]].no}")
        return v
    }

    private fun balanced(s: String): Boolean {
        var depth = 0; var q = 0.toChar()
        for ((k, c) in s.withIndex()) {
            if (q != 0.toChar()) { if (c == q && (q == '\'' || s[k - 1] != '\\')) q = 0.toChar(); continue }
            when (c) { '"', '\'' -> q = c; '[', '{' -> depth++; ']', '}' -> depth-- }
        }
        return depth <= 0
    }

    private fun quoteBlock(s: String) = "\u0000" + s

    private fun stripComment(line: String): String {
        var q = 0.toChar()
        for (k in line.indices) {
            val c = line[k]
            if (q != 0.toChar()) { if (c == q && (q == '\'' || line[k - 1] != '\\')) q = 0.toChar() }
            else if (c == '"' || c == '\'') { if (k == 0 || line[k - 1] == ' ' || line[k - 1] == '[' || line[k - 1] == '{' || line[k - 1] == ':' || line[k - 1] == ',' || line[k - 1] == '-') q = c }
            else if (c == '#' && (k == 0 || line[k - 1] == ' ' || line[k - 1] == '\t')) return line.substring(0, k).trimEnd()
        }
        return line.trimEnd()
    }

    private fun block(lines: List<Line>, pos: IntArray, indent: Int): Any? {
        val first = lines[pos[0]]
        return if (first.text.startsWith("- ") || first.text == "-") list(lines, pos, indent) else map(lines, pos, indent)
    }

    private fun list(lines: List<Line>, pos: IntArray, indent: Int): List<Any?> {
        val out = ArrayList<Any?>()
        while (pos[0] < lines.size && lines[pos[0]].indent == indent && (lines[pos[0]].text.startsWith("- ") || lines[pos[0]].text == "-")) {
            val l = lines[pos[0]]
            val rest = l.text.removePrefix("-").trim()
            pos[0]++
            when {
                rest.isEmpty() -> out += if (pos[0] < lines.size && lines[pos[0]].indent > indent) block(lines, pos, lines[pos[0]].indent) else null
                looksLikeKey(rest) -> {
                    // "- key: value" starts a mapping whose further keys are indented by (indent + 2)
                    val childIndent = indent + (l.text.length - l.text.removePrefix("-").trimStart().length)
                    val sub = ArrayList<Line>()
                    sub += Line(childIndent, rest, l.no)
                    while (pos[0] < lines.size && lines[pos[0]].indent > indent) { sub += lines[pos[0]]; pos[0]++ }
                    val p = intArrayOf(0)
                    out += map(sub, p, childIndent)
                    if (p[0] != sub.size) throw YamlException("Bad list item near line ${l.no}")
                }
                else -> out += scalar(rest, l.no)
            }
        }
        return out
    }

    private fun looksLikeKey(s: String): Boolean {
        if (s.startsWith("\"") || s.startsWith("'") || s.startsWith("[") || s.startsWith("{")) {
            val q = s[0]
            if (q == '"' || q == '\'') { val end = s.indexOf(q, 1); return end > 0 && s.substring(end + 1).startsWith(":") }
            return false
        }
        return Regex("^[^\\s:][^:]*:(\\s|$)").containsMatchIn(s)
    }

    private fun map(lines: List<Line>, pos: IntArray, indent: Int): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        while (pos[0] < lines.size && lines[pos[0]].indent == indent && !lines[pos[0]].text.startsWith("- ")) {
            val l = lines[pos[0]]
            val (key, valueText) = splitKey(l)
            pos[0]++
            out[key] = when {
                valueText.isNotEmpty() -> scalar(valueText, l.no)
                pos[0] < lines.size && lines[pos[0]].indent > indent && !lines[pos[0]].text.startsWith("- ") &&
                    !looksLikeKey(lines[pos[0]].text) -> {
                    val parts = ArrayList<String>()
                    while (pos[0] < lines.size && lines[pos[0]].indent > indent && !lines[pos[0]].text.startsWith("- ")) parts += lines[pos[0]++].text
                    scalar(parts.joinToString(" "), l.no)
                }
                pos[0] < lines.size && (lines[pos[0]].indent > indent ||
                    (lines[pos[0]].indent == indent && lines[pos[0]].text.startsWith("- "))) ->
                    if (lines[pos[0]].indent == indent) list(lines, pos, indent) else block(lines, pos, lines[pos[0]].indent)
                else -> null
            }
        }
        return out
    }

    private fun splitKey(l: Line): Pair<String, String> {
        val t = l.text
        if (t.startsWith("\"") || t.startsWith("'")) {
            val q = t[0]; var k = 1
            while (k < t.length && !(t[k] == q && (q == '\'' || t[k - 1] != '\\'))) k++
            if (k >= t.length) throw YamlException("Unterminated key at line ${l.no}")
            val rest = t.substring(k + 1).trimStart()
            if (!rest.startsWith(":")) throw YamlException("Expected ':' at line ${l.no}")
            return t.substring(1, k) to rest.substring(1).trim()
        }
        val m = Regex("^([^:]+?)\\s*:(?:\\s+(.*))?$", RegexOption.DOT_MATCHES_ALL).find(t) ?: throw YamlException("Cannot read line ${l.no}: $t")
        return m.groupValues[1].trim() to m.groupValues[2].trim()
    }

    private fun scalar(s: String, line: Int): Any? {
        if (s.startsWith("\u0000")) return s.substring(1)
        if (s == "null" || s == "~") return null
        if (s.startsWith("[")) return flowList(s, line)
        if (s.startsWith("{")) return flowMap(s, line)
        return unquote(s)
    }

    private fun unquote(s: String): String {
        if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            val b = StringBuilder(); var k = 1
            while (k < s.length - 1) {
                val c = s[k]
                if (c == '\\' && k + 1 < s.length - 1) {
                    k++
                    b.append(when (val e = s[k]) { 'n' -> '\n'; 't' -> '\t'; '"' -> '"'; '\\' -> '\\'; '/' -> '/'; else -> { b.append('\\'); e } })
                } else b.append(c)
                k++
            }
            return b.toString()
        }
        if (s.length >= 2 && s.startsWith("'") && s.endsWith("'")) return s.substring(1, s.length - 1).replace("''", "'")
        return s
    }

    private fun splitTop(s: String): List<String> {
        val parts = ArrayList<String>(); var depth = 0; var q = 0.toChar(); val cur = StringBuilder()
        for ((k, c) in s.withIndex()) {
            if (q != 0.toChar()) { cur.append(c); if (c == q && (q == '\'' || s[k - 1] != '\\')) q = 0.toChar(); continue }
            when (c) {
                '"', '\'' -> { q = c; cur.append(c) }
                '[', '{' -> { depth++; cur.append(c) }
                ']', '}' -> { depth--; cur.append(c) }
                ',' -> if (depth == 0) { parts += cur.toString().trim(); cur.setLength(0) } else cur.append(c)
                else -> cur.append(c)
            }
        }
        if (cur.isNotBlank()) parts += cur.toString().trim()
        return parts
    }

    private fun flowList(s: String, line: Int): List<Any?> {
        if (!s.endsWith("]")) throw YamlException("Unterminated list at line $line")
        return splitTop(s.substring(1, s.length - 1)).map { scalar(it, line) }
    }

    private fun flowMap(s: String, line: Int): Map<String, Any?> {
        if (!s.endsWith("}")) throw YamlException("Unterminated map at line $line")
        val out = LinkedHashMap<String, Any?>()
        for (p in splitTop(s.substring(1, s.length - 1))) {
            val (k, v) = splitKey(Line(0, p, line)); out[k] = scalar(v, line)
        }
        return out
    }
}
