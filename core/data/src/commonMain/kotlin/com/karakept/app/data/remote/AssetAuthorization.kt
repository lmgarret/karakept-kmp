package com.karakept.app.data.remote

import com.karakept.app.data.model.Server
import io.ktor.http.Url

/**
 * The `Authorization` value for an image request to [url]: the key of the one of [servers] whose
 * asset route it addresses, or null for everything else.
 *
 * An article picks its own image URLs, so the path alone proves nothing: scheme, host and port
 * must all be the server's, or any page could collect the key with `/api/v1/assets/` in a URL.
 */
fun assetAuthorization(url: String, servers: List<Server>): String? {
    val target = parseUrl(url) ?: return null
    val server = servers.firstOrNull { server ->
        val base = parseUrl(server.url.trimEnd('/').removeSuffix("/api/v1")) ?: return@firstOrNull false
        target.protocol == base.protocol &&
            target.host.equals(base.host, ignoreCase = true) &&
            target.port == base.port &&
            target.encodedPath.startsWith("${base.encodedPath.trimEnd('/')}/api/v1/assets/")
    } ?: return null
    return "Bearer ${server.apiKey}"
}

private fun parseUrl(url: String): Url? = runCatching { Url(url) }.getOrNull()
