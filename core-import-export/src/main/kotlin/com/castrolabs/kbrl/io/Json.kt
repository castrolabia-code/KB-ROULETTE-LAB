package com.castrolabs.kbrl.io

/**
 * JSON mínimo y estricto (RFC 8259) sin dependencias externas. Solo datos: nunca evalúa código.
 * Límites de tamaño y profundidad para rechazar archivos maliciosos o corruptos.
 */
public sealed interface JsonValue {
    public data class Obj(val fields: Map<String, JsonValue>) : JsonValue
    public data class Arr(val items: List<JsonValue>) : JsonValue
    public data class Str(val value: String) : JsonValue
    /** Número conservado como texto para no perder precisión. */
    public data class Num(val text: String) : JsonValue
    public data class Bool(val value: Boolean) : JsonValue
    public data object Null : JsonValue
}

public class JsonException(message: String, public val offset: Int) : Exception("$message (posición $offset)")

public object Json {
    public const val MAX_LENGTH: Int = 2_000_000
    public const val MAX_DEPTH: Int = 32

    public fun parse(text: String): JsonValue = parse(text, MAX_LENGTH)

    /** Igual que [parse] con un límite de tamaño propio (copias de seguridad y experimentos). */
    public fun parse(text: String, maxLength: Int): JsonValue {
        if (text.length > maxLength) throw JsonException("Archivo demasiado grande", 0)
        val p = Parser(text)
        p.ws()
        val v = p.value(0)
        p.ws()
        if (p.i != text.length) throw JsonException("Contenido sobrante", p.i)
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun ws() { while (i < s.length && s[i] in " \t\r\n") i++ }
        fun fail(m: String): Nothing = throw JsonException(m, i)

        fun value(depth: Int): JsonValue {
            if (depth > MAX_DEPTH) fail("Anidamiento excesivo")
            if (i >= s.length) fail("Fin inesperado")
            return when (val c = s[i]) {
                '{' -> obj(depth)
                '[' -> arr(depth)
                '"' -> JsonValue.Str(str())
                't' -> lit("true", JsonValue.Bool(true))
                'f' -> lit("false", JsonValue.Bool(false))
                'n' -> lit("null", JsonValue.Null)
                else -> if (c == '-' || c in '0'..'9') num() else fail("Carácter inesperado '$c'")
            }
        }

        fun lit(word: String, v: JsonValue): JsonValue {
            if (!s.startsWith(word, i)) fail("Literal inválido")
            i += word.length
            return v
        }

        fun obj(depth: Int): JsonValue {
            i++
            val m = LinkedHashMap<String, JsonValue>()
            ws()
            if (i < s.length && s[i] == '}') { i++; return JsonValue.Obj(m) }
            while (true) {
                ws()
                if (i >= s.length || s[i] != '"') fail("Se esperaba una clave")
                val k = str()
                if (k in m) fail("Clave repetida \"$k\"")
                ws()
                if (i >= s.length || s[i] != ':') fail("Se esperaba ':'")
                i++
                ws()
                m[k] = value(depth + 1)
                ws()
                if (i >= s.length) fail("Fin inesperado")
                when (s[i]) { ',' -> i++; '}' -> { i++; return JsonValue.Obj(m) }; else -> fail("Se esperaba ',' o '}'") }
            }
        }

        fun arr(depth: Int): JsonValue {
            i++
            val l = ArrayList<JsonValue>()
            ws()
            if (i < s.length && s[i] == ']') { i++; return JsonValue.Arr(l) }
            while (true) {
                ws()
                l += value(depth + 1)
                ws()
                if (i >= s.length) fail("Fin inesperado")
                when (s[i]) { ',' -> i++; ']' -> { i++; return JsonValue.Arr(l) }; else -> fail("Se esperaba ',' o ']'") }
            }
        }

        fun str(): String {
            i++
            val b = StringBuilder()
            while (true) {
                if (i >= s.length) fail("Texto sin cerrar")
                val c = s[i++]
                when {
                    c == '"' -> return b.toString()
                    c == '\\' -> {
                        if (i >= s.length) fail("Escape incompleto")
                        when (val e = s[i++]) {
                            '"' -> b.append('"'); '\\' -> b.append('\\'); '/' -> b.append('/')
                            'b' -> b.append('\b'); 'f' -> b.append('\u000C'); 'n' -> b.append('\n')
                            'r' -> b.append('\r'); 't' -> b.append('\t')
                            'u' -> {
                                if (i + 4 > s.length) fail("Escape \\u incompleto")
                                b.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("Escape \\u inválido"))
                                i += 4
                            }
                            else -> fail("Escape inválido '\\$e'")
                        }
                    }
                    c < ' ' -> fail("Carácter de control en texto")
                    else -> b.append(c)
                }
            }
        }

        fun num(): JsonValue {
            val start = i
            if (s[i] == '-') i++
            if (i >= s.length) fail("Número incompleto")
            if (s[i] == '0') i++ else if (s[i] in '1'..'9') while (i < s.length && s[i].isDigit()) i++ else fail("Número inválido")
            if (i < s.length && s[i] == '.') { i++; val d = i; while (i < s.length && s[i].isDigit()) i++; if (d == i) fail("Número inválido") }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                i++
                if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                val d = i
                while (i < s.length && s[i].isDigit()) i++
                if (d == i) fail("Exponente inválido")
            }
            return JsonValue.Num(s.substring(start, i))
        }
    }

    public fun write(v: JsonValue, indent: String = "  "): String = StringBuilder().also { write(v, it, indent, 0) }.toString()

    private fun write(v: JsonValue, b: StringBuilder, indent: String, level: Int) {
        fun nl(l: Int) { if (indent.isNotEmpty()) { b.append('\n'); repeat(l) { b.append(indent) } } }
        when (v) {
            is JsonValue.Obj -> {
                if (v.fields.isEmpty()) { b.append("{}"); return }
                b.append('{')
                v.fields.entries.forEachIndexed { k, (key, value) ->
                    if (k > 0) b.append(',')
                    nl(level + 1); quote(key, b); b.append(if (indent.isEmpty()) ":" else ": "); write(value, b, indent, level + 1)
                }
                nl(level); b.append('}')
            }
            is JsonValue.Arr -> {
                if (v.items.isEmpty()) { b.append("[]"); return }
                val simple = v.items.all { it is JsonValue.Num || it is JsonValue.Bool }
                b.append('[')
                v.items.forEachIndexed { k, item ->
                    if (k > 0) b.append(if (simple) ", " else ",")
                    if (!simple) nl(level + 1)
                    write(item, b, indent, level + 1)
                }
                if (!simple) nl(level)
                b.append(']')
            }
            is JsonValue.Str -> quote(v.value, b)
            is JsonValue.Num -> b.append(v.text)
            is JsonValue.Bool -> b.append(v.value)
            JsonValue.Null -> b.append("null")
        }
    }

    private fun quote(s: String, b: StringBuilder) {
        b.append('"')
        for (c in s) when {
            c == '"' -> b.append("\\\"")
            c == '\\' -> b.append("\\\\")
            c == '\n' -> b.append("\\n")
            c == '\r' -> b.append("\\r")
            c == '\t' -> b.append("\\t")
            c < ' ' -> b.append("\\u%04x".format(c.code))
            else -> b.append(c)
        }
        b.append('"')
    }
}
