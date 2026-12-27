package com.karakept.app.data.remote

import com.karakept.app.data.model.Server
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AssetAuthorizationTest {
    private val home = Server("1", "https://keep.example.com", "home-key", "Home")
    private val work = Server("2", "http://10.0.0.5:3000/karakeep/api/v1/", "work-key", "Work")
    private val servers = listOf(home, work)

    private fun auth(url: String) = assetAuthorization(url, servers)

    @Test
    fun assetsOfAConfiguredServer_getThatServersKey() {
        assertEquals("Bearer home-key", auth("https://keep.example.com/api/v1/assets/abc"))
        assertEquals("Bearer home-key", auth("https://KEEP.example.com:443/api/v1/assets/abc"))
        assertEquals("Bearer work-key", auth("http://10.0.0.5:3000/karakeep/api/v1/assets/abc"))
    }

    // An article's images are chosen by whoever wrote the page.
    @Test
    fun assetPathOnAnotherHost_getsNoKey() {
        assertNull(auth("https://evil.example/api/v1/assets/x.png"))
        assertNull(auth("https://evil.example/?u=https://keep.example.com/api/v1/assets/x"))
        assertNull(auth("https://keep.example.com.evil.example/api/v1/assets/x"))
        assertNull(auth("https://keep.example.com@evil.example/api/v1/assets/x"))
    }

    @Test
    fun sameHostWithAnotherSchemeOrPort_getsNoKey() {
        assertNull(auth("http://keep.example.com/api/v1/assets/x"))
        assertNull(auth("https://keep.example.com:8443/api/v1/assets/x"))
    }

    @Test
    fun otherPathsOfTheServer_getNoKey() {
        assertNull(auth("https://keep.example.com/logo.png"))
        assertNull(auth("https://keep.example.com/?next=/api/v1/assets/x"))
        assertNull(auth("http://10.0.0.5:3000/api/v1/assets/abc"))
    }

    @Test
    fun unparsableUrlsAndNoServers_getNoKey() {
        assertNull(auth("::not a url::"))
        assertNull(assetAuthorization("https://keep.example.com/api/v1/assets/abc", emptyList()))
    }
}
