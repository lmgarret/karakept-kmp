import com.karakept.app.R
import com.karakept.app.data.local.AndroidContext

import okio.Path.Companion.toPath

actual fun getCacheDir(context: coil3.PlatformContext): okio.Path? {
    return context.cacheDir.resolve("image_cache").absolutePath.toPath()
}

actual fun imageLoaderContext(): coil3.PlatformContext = AndroidContext.context

// Read once, off a resource rather than a BuildConfig field: this module is a KMP library
// now, so it has no build types to generate one from. :androidApp's devRelease source set
// overrides the value.
private val devBuild: Boolean by lazy {
    AndroidContext.context.resources.getBoolean(R.bool.karakept_is_dev)
}

actual val isDevBuild: Boolean get() = devBuild

// Empty in a release: only :androidApp's devRelease variant sets them.
actual val devBuildCommit: String? by lazy {
    AndroidContext.context.resources.getString(R.string.karakept_git_commit).takeIf { it.isNotBlank() }
}

actual val devBuildDirty: Boolean by lazy {
    AndroidContext.context.resources.getBoolean(R.bool.karakept_git_dirty)
}
