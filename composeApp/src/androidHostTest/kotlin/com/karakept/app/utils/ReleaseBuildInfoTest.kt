package com.karakept.app.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.karakept.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The release APK is rebuilt by F-Droid from the tag and compared byte for byte with the one we
 * publish, so it must not carry anything that depends on the checkout it was built from. The
 * commit and dirty flag are dev-only: :androidApp's devRelease variant overrides these defaults,
 * and a release keeps them empty.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class ReleaseBuildInfoTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun releaseDefaults_carryNoCommit() {
        assertEquals("", context.getString(R.string.karakept_git_commit))
    }

    @Test
    fun releaseDefaults_areNeverDirty() {
        assertFalse(context.resources.getBoolean(R.bool.karakept_git_dirty))
    }
}
