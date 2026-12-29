package com.zenflix.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimeProviderCatalogTest {

    @Test
    fun catalogContainsAll43ExpectedProviders() {
        val all = AnimeProviderCatalog.all
        assertEquals(43, all.size)
        assertEquals(43, all.map { it.id }.distinct().size)

        val byBackend = all.groupingBy { it.backend }.eachCount()
        assertEquals(14, byBackend[AnimeProviderBackend.MIRURO])
        assertEquals(28, byBackend[AnimeProviderBackend.ANIVEXA])
        assertEquals(1, byBackend[AnimeProviderBackend.TITLE_BOUND])
    }

    @Test
    fun adultProvidersExcludedUnlessExplicitlyAllowed() {
        val nonAdult = AnimeProviderCatalog.selectableProviders(includeAdult = false)
        assertEquals(40, nonAdult.size)
        assertFalse(nonAdult.any { it.adultOnly })

        val withAdult = AnimeProviderCatalog.selectableProviders(includeAdult = true)
        assertEquals(43, withAdult.size)
        assertEquals(
            setOf("hanime", "hentaihaven", "hstream"),
            withAdult.filter { it.adultOnly }.map { it.id }.toSet()
        )
    }

    @Test
    fun eligibleGeneralProvidersRespectCountryDisabledAndTitleBoundFilters() {
        val jpFiltered = AnimeProviderCatalog.eligibleGeneralProviders(
            disabledIds = setOf("bee", "ANICHAN"),
            allowAdult = false,
            countryOfOrigin = "JP"
        )
        val jpIds = jpFiltered.map { it.id }.toSet()
        assertFalse("onepace" in jpIds)
        assertFalse("bee" in jpIds)
        assertFalse("anichan" in jpIds)
        assertFalse("hanime" in jpIds)
        assertFalse("animekhor" in jpIds)
        assertTrue("sun" in jpIds)

        val cnFiltered = AnimeProviderCatalog.eligibleGeneralProviders(
            disabledIds = emptySet(),
            allowAdult = true,
            countryOfOrigin = "CN"
        )
        val cnIds = cnFiltered.map { it.id }.toSet()
        assertTrue("animekhor" in cnIds)
        assertTrue("hanime" in cnIds)
    }
}
