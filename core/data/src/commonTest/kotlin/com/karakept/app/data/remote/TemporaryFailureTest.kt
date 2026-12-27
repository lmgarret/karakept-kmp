package com.karakept.app.data.remote

import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TemporaryFailureTest {
    @Test
    fun anUnreachableServerOrOfflineMode_isTemporary() {
        assertTrue(ApiException("wrapped", IOException("refused")).isTemporaryFailure())
        assertTrue(ApiException("wrapped", OfflineModeException()).isTemporaryFailure())
    }

    @Test
    fun aBusyOrBrokenServer_isTemporary() {
        listOf(408, 429, 500, 503).forEach { assertTrue(ApiException("x", statusCode = it).isTemporaryFailure(), "$it") }
    }

    @Test
    fun aRefusal_isNot() {
        listOf(400, 401, 404, 422).forEach { assertFalse(ApiException("x", statusCode = it).isTemporaryFailure(), "$it") }
        assertFalse(Exception("No server configured").isTemporaryFailure())
    }
}
