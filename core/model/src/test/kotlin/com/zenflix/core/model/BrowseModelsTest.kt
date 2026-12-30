package com.zenflix.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun browseResponseDecodesNumericAndBooleanMoreFlags() {
        val numericTrue = json.decodeFromString<BrowseResponse>("""{"total":19,"more":1,"items":[]}""")
        assertEquals(19, numericTrue.total)
        assertTrue(numericTrue.hasMore)

        val numericFalse = json.decodeFromString<BrowseResponse>("""{"total":4,"more":0,"items":[]}""")
        assertFalse(numericFalse.hasMore)

        val boolTrue = json.decodeFromString<BrowseResponse>("""{"total":50,"more":true,"items":[]}""")
        assertTrue(boolTrue.hasMore)

        val omitted = json.decodeFromString<BrowseResponse>("""{"total":2,"items":[]}""")
        assertFalse(omitted.hasMore)
    }
}
