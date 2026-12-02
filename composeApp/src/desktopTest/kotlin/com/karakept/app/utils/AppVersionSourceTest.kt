package com.karakept.app.utils

import java.io.File
import java.util.Properties
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The version name comes from version.properties, never from git: F-Droid rebuilds the release
 * APK from the tag and compares it byte for byte, and `git describe` answers differently in CI's
 * shallow, tagless checkout than in F-Droid's full clone. That once shipped a release whose About
 * screen showed a commit hash. Runs without -PversionName, as every test task does.
 */
class AppVersionSourceTest {

    @Test
    fun versionName_isReadFromVersionProperties() {
        val file = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "version.properties") }
            .first { it.isFile }
        val expected = Properties().apply { file.inputStream().use { load(it) } }.getProperty("versionName")

        assertEquals(expected, AppVersion.name)
    }
}
