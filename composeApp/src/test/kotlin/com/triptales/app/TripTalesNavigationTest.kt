package com.triptales.app

import com.triptales.shared.navigation.AppRoute
import com.triptales.shared.navigation.DeepLinkParser
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TripTalesNavigationTest {
    @Test
    fun parsesSupportedDeepLinks() {
        assertEquals(AppRoute.Home, DeepLinkParser.parse("triptales://app/home"))
        assertEquals(AppRoute.Explore, DeepLinkParser.parse("triptales://app/explore"))
        assertEquals(AppRoute.Bookmarks, DeepLinkParser.parse("triptales://app/bookmarks"))
        assertEquals(AppRoute.PostDetails("post-4"), DeepLinkParser.parse("triptales://app/posts/post-4"))
        assertNull(DeepLinkParser.parse("https://example.com/unknown"))
    }
}
