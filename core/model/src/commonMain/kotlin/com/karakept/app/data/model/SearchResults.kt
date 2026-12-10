package com.karakept.app.data.model

/** Where a set of search results came from — the server's full-text index, or the local table. */
enum class SearchSource { SERVER, LOCAL }

/** The server's hits for one search, most relevant first. */
data class ServerSearchHits(val remoteIds: List<String>)
