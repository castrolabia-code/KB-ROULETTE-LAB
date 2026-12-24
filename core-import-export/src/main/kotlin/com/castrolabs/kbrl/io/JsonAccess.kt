package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.io.JsonValue.Arr
import com.castrolabs.kbrl.io.JsonValue.Bool
import com.castrolabs.kbrl.io.JsonValue.Num
import com.castrolabs.kbrl.io.JsonValue.Obj
import com.castrolabs.kbrl.io.JsonValue.Str

/** Error de formato en un archivo de experimento, copia de seguridad o tiradas. El mensaje indica la ruta del campo. */
public class KbrlFormatException(message: String) : Exception(message)

/** Acceso validado a JSON para los formatos de la Fase 7 (mismo estilo estricto que kbrl-strategy). */
internal object J {
    fun s(v: String): JsonValue = Str(v)
    fun n(v: Long): JsonValue = Num(v.toString())
    fun d(v: Double): JsonValue = if (v.isFinite()) Num(v.toBigDecimal().stripTrailingZeros().toPlainString()) else JsonValue.Null
    fun b(v: Boolean): JsonValue = Bool(v)
    fun arr(items: List<JsonValue>): JsonValue = Arr(items)
    fun obj(vararg p: Pair<String, JsonValue?>): JsonValue = Obj(p.filter { it.second != null }.associate { it.first to it.second!! })

    fun fail(m: String): Nothing = throw KbrlFormatException(m)
    fun Obj.at(key: String, path: String): JsonValue = fields[key]?.takeIf { it != JsonValue.Null } ?: fail("$path.$key: falta el campo")
    fun Obj.opt(key: String): JsonValue? = fields[key]?.takeIf { it != JsonValue.Null }
    fun JsonValue.obj(path: String): Obj = this as? Obj ?: fail("$path: se esperaba un objeto")
    fun JsonValue.arr(path: String, max: Int = Int.MAX_VALUE): List<JsonValue> =
        (this as? Arr ?: fail("$path: se esperaba una lista")).items.also { if (it.size > max) fail("$path: demasiados elementos (máximo $max)") }
    fun JsonValue.str(path: String, max: Int = 100_000): String =
        (this as? Str ?: fail("$path: se esperaba texto")).value.also { if (it.length > max) fail("$path: texto demasiado largo") }
    fun JsonValue.bool(path: String): Boolean = (this as? Bool ?: fail("$path: se esperaba verdadero/falso")).value
    fun JsonValue.long(path: String): Long {
        val t = (this as? Num ?: fail("$path: se esperaba un número")).text
        return t.toLongOrNull() ?: fail("$path: se esperaba un entero")
    }
    fun JsonValue.double(path: String): Double = ((this as? Num ?: fail("$path: se esperaba un número")).text.toDoubleOrNull() ?: fail("$path: número inválido"))
    inline fun <reified E : Enum<E>> JsonValue.enum(path: String): E {
        val t = str(path)
        return enumValues<E>().firstOrNull { it.name == t } ?: fail("$path: valor desconocido \"$t\"")
    }
}
