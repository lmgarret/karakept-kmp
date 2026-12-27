package com.karakept.app.utils

import io.ktor.http.Url

object FaviconUtils {
    /**
     * Generates a favicon URL using DuckDuckGo's service, which thereby learns the domain. Draw it
     * through `SiteIcon`, which only asks for it when the user turned site icons on.
     *
     * @param url The URL of the website to get the favicon for.
     * @return The URL of the favicon.
     */
    fun getFaviconUrl(url: String): String {
        return try {
            val domain = Url(url).host
            "https://icons.duckduckgo.com/ip3/$domain.ico"
        } catch (e: Exception) {
            ""
        }
    }
}
