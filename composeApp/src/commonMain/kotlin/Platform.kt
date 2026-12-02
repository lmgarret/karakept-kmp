// Platform and getPlatform() live in :core:ui (PlatformInfo.kt); these stay with the app, which
// owns the image loader and the dev-build resource.
expect fun getCacheDir(context: coil3.PlatformContext): okio.Path?

/** The context the singleton image loader is built for, reachable outside composition. */
expect fun imageLoaderContext(): coil3.PlatformContext

expect val isDevBuild: Boolean

/**
 * The commit a dev build was made from, or null when it is not a dev build or git could not say.
 * Never compiled into a release, which must not depend on the checkout it was built from.
 */
expect val devBuildCommit: String?

/** Whether that checkout had uncommitted changes. Always false outside a dev build. */
expect val devBuildDirty: Boolean
