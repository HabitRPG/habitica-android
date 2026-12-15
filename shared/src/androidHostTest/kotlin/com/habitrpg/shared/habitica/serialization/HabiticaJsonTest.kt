package com.habitrpg.shared.habitica.serialization

import kotlinx.serialization.json.JsonPrimitive
import java.util.Date
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HabiticaJsonTest {
    private enum class Direction { UP }

    // 2024-03-05T00:00:00Z
    private val midnight = 1_709_596_800_000L

    @Test
    fun parsesEveryDateFormatOfTheApi() {
        mapOf(
            "2024-03-05T10:20:30.456Z" to midnight + 37_230_456,
            "2024-03-05T10:20:30Z" to midnight + 37_230_000,
            "Tue Mar 05 2024 10:20:30 GMT+02:00" to midnight + 30_030_000,
            "2024-03-05T10:20+01:00" to midnight + 33_600_000,
            "2024-03-05" to midnight,
            "1709596800000" to midnight,
        ).forEach { (text, expected) -> assertEquals(expected, DateSerializer.parse(text)?.time, text) }
    }

    @Test
    fun readsUnreadableDatesAsNull() {
        listOf(null, "", "soon").forEach { assertNull(DateSerializer.parse(it)) }
    }

    @Test
    fun readsDatesWrappedInAList() {
        assertEquals(Date(midnight), habiticaJson.decodeFromString(DateSerializer, """["2024-03-05"]"""))
    }

    @Test
    fun writesDatesInUtc() {
        assertEquals("\"2024-03-05T00:00:00.000Z\"", habiticaJson.encodeToString(DateSerializer, Date(midnight)))
    }

    @Test
    fun readsUntypedValues() {
        val json = """{"text":"a","number":1,"flag":true,"nothing":null,"list":["1",2.5],"map":{"key":false}}"""
        assertEquals(
            mapOf(
                "text" to "a",
                "number" to 1.0,
                "flag" to true,
                "nothing" to null,
                "list" to listOf("1", 2.5),
                "map" to mapOf("key" to false),
            ),
            habiticaJson.decodeFromString(AnySerializer, json),
        )
    }

    @Test
    fun writesUntypedValues() {
        val value =
            mapOf(
                "text" to "a",
                "number" to 1,
                "flag" to true,
                "nothing" to null,
                "enum" to Direction.UP,
                "date" to Date(midnight),
                "list" to listOf(1, "b"),
                "array" to arrayOf(2),
                "element" to JsonPrimitive("raw"),
                "object" to JsonTestValue("x"),
            )
        assertEquals(
            """{"text":"a","number":1,"flag":true,"nothing":null,"enum":"UP","date":"2024-03-05T00:00:00.000Z",""" +
                """"list":[1,"b"],"array":[2],"element":"raw","object":{"name":"x"}}""",
            habiticaJson.encodeToString(AnySerializer, value),
        )
    }

    @Test
    fun ignoresTheContentOfVoidResponses() {
        assertNull(habiticaJson.decodeFromString(VoidSerializer, """{"anything":[1,2]}"""))
        assertEquals("null", habiticaJson.encodeToString(VoidSerializer, "anything"))
    }
}

@kotlinx.serialization.Serializable
private class JsonTestValue(
    val name: String,
)
