package com.castrolabs.kbrl.io

import com.castrolabs.kbrl.strategies.LibraryCategory
import com.castrolabs.kbrl.strategies.StrategyLibrary
import com.castrolabs.kbrl.strategies.Verification
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class StrategyCodecTest {
    @Test
    fun everyLibraryEntryRoundTripsExactly() {
        for (s in StrategyLibrary.ALL) {
            val back = StrategyCodec.decode(StrategyCodec.encode(s), trusted = true)
            assertEquals(s, back, s.id)
        }
        val all = StrategyCodec.decodeAll(StrategyCodec.encodeAll(StrategyLibrary.ALL))
        assertEquals(50, all.size)
    }

    @Test
    fun untrustedImportIsMarkedAsUserCreated() {
        val s = StrategyLibrary.byId("p09-labouchere")!!
        val back = StrategyCodec.decode(StrategyCodec.encode(s))
        assertEquals(LibraryCategory.USER_CREATED, back.category)
        assertEquals(Verification.USER, back.verification)
        assertEquals(s.progression, back.progression)
        assertEquals(s.session, back.session)
    }

    @Test
    fun rejectsMalformedOrInvalidFiles() {
        val good = StrategyCodec.encode(StrategyLibrary.byId("p02-martingala")!!)
        val bad = listOf(
            "", "{", "[]", "{\"format\":\"otro\"}",
            good.replace("\"version\": 1", "\"version\": 2"),
            good.replace("RED:RED", "RED:BLACK"),
            good.replace("\"factor\": \"2\"", "\"factor\": \"-2\""),
            good.replace("\"multiplyUnits\"", "\"runCode\""),
            good.replace("\"baseUnit\": \"1\"", "\"baseUnit\": \"0.7\""),
            good.replace("\"units\": 1", "\"units\": 0"),
            good + "x",
            good.replaceFirst("\"id\"", "\"id\": \"a\", \"id\""),
            "[".repeat(100) + "]".repeat(100),
        )
        for (b in bad) assertFailsWith<StrategyFormatException>(b.take(60)) { StrategyCodec.decode(b) }
    }

    @Test
    fun jsonParserHandlesEscapesAndNumbers() {
        val v = Json.parse("{\"a\": \"x\\n\\u00e9\\\"\", \"b\": [-1.5e3, 0, true, null]}") as JsonValue.Obj
        assertEquals(JsonValue.Str("x\né\""), v.fields["a"])
        assertEquals(JsonValue.Arr(listOf(JsonValue.Num("-1.5e3"), JsonValue.Num("0"), JsonValue.Bool(true), JsonValue.Null)), v.fields["b"])
        assertTrue(Json.parse(Json.write(v)) == v)
        for (b in listOf("01", "1.", "-", "\"\\x\"", "{\"a\" 1}", "[1,]", "tru")) assertFailsWith<JsonException>(b) { Json.parse(b) }
    }
}
