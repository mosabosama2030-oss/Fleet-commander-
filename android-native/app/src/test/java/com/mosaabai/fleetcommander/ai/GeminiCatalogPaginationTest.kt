package com.mosaabai.fleetcommander.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiCatalogPaginationTest {
    @Test
    fun noContinuationTokenMeansCatalogIsComplete() {
        assertFalse(geminiCatalogHasUnfetchedPages(null, loadedPages = 10, maxPages = 10))
        assertFalse(geminiCatalogHasUnfetchedPages("", loadedPages = 10, maxPages = 10))
    }

    @Test
    fun continuationTokenBeforeLimitDoesNotMeanTruncatedYet() {
        assertFalse(geminiCatalogHasUnfetchedPages("next", loadedPages = 9, maxPages = 10))
    }

    @Test
    fun continuationTokenAtLimitMeansCatalogMustFailClosed() {
        assertTrue(geminiCatalogHasUnfetchedPages("next", loadedPages = 10, maxPages = 10))
    }
}
