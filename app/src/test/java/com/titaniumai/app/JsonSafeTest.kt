package com.titaniumai.app

import com.titaniumai.app.ai.JsonSafe
import com.titaniumai.app.ai.JsonSafe.arr
import com.titaniumai.app.ai.JsonSafe.asArr
import com.titaniumai.app.ai.JsonSafe.asObj
import com.titaniumai.app.ai.JsonSafe.asPrim
import com.titaniumai.app.ai.JsonSafe.bool
import com.titaniumai.app.ai.JsonSafe.int
import com.titaniumai.app.ai.JsonSafe.obj
import com.titaniumai.app.ai.JsonSafe.str
import kotlinx.serialization.json.JsonNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonSafeTest {

    @Test
    fun parseMalformedJsonReturnsNull() {
        assertNull(JsonSafe.parse("{not-valid-json"))
        assertNull(JsonSafe.parse(""))
    }

    @Test
    fun jsonNullFieldsReturnNullSafely() {
        val root = JsonSafe.parse(
            """{"name": null, "count": null, "flag": null, "nested": null, "items": null}"""
        ).asObj()
        assertNull(root.str("name"))
        assertNull(root.int("count"))
        assertNull(root.bool("flag"))
        assertNull(root.obj("nested"))
        assertNull(root.arr("items"))
        assertNull(JsonNull.asPrim())
    }

    @Test
    fun missingAndMismatchedTypesDoNotThrow() {
        val root = JsonSafe.parse("""{"num": "not-a-number", "obj": [1, 2], "arr": {"a": 1}}""").asObj()
        assertNull(root.str("missing"))
        assertNull(root.int("num"))
        assertNull(root.obj("obj"))
        assertNull(root.arr("arr"))
        assertEquals(2, root?.get("obj").asArr()?.size)
    }

    @Test
    fun nestedObjectsAndPrimitivesExtractCleanly() {
        val root = JsonSafe.parse(
            """{"usage": {"prompt_tokens": 1240, "completion_tokens": 380}, "ok": true, "choices": [{"delta": {"content": "Merhaba"}}]}"""
        ).asObj()
        assertEquals(1240, root.obj("usage").int("prompt_tokens"))
        assertEquals(380, root.obj("usage").int("completion_tokens"))
        assertTrue(root.bool("ok") == true)
        assertEquals("Merhaba", root.arr("choices")?.firstOrNull().asObj().obj("delta").str("content"))
    }
}
