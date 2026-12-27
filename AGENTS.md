# Karakept KMP — AI Agent Guidelines

## Project Overview

Karakept is a Kotlin Multiplatform (KMP) bookmark manager app built with Compose Multiplatform,
targeting Android and JVM Desktop (Linux, macOS, Windows).
The UI follows **Material Design 3 (MD3)** guidelines throughout.

Key technologies (versions in `gradle/libs.versions.toml`; what each is for in `docs/codebase/STACK.md`):
- Kotlin Multiplatform / Compose Multiplatform
- Material3 (`androidx.compose.material3`)
- Compose Navigation 3 (`androidx.navigation3` / `org.jetbrains.androidx.navigation3`) for navigation
- `androidx.lifecycle` `ViewModel` (multiplatform) for per-screen state (MVVM)
- Koin for dependency injection (incl. `koin-compose-viewmodel`, `koin-compose-navigation3`)
- Room 3 (`androidx.room3`) for local SQLite storage
- Ktor for HTTP/API communication
- kotlinx-serialization, kotlinx-coroutines, kotlinx-datetime

---

## Architecture

The app follows **Clean Architecture** with three clear layers:

```
UI Layer (Compose screens + ScreenModels)
    ↓
Domain Layer (business logic, filters, action events)
    ↓
Data Layer (repositories → local Room DB + remote Ktor API)
```

**Key patterns:**
- **ScreenModel** = an `androidx.lifecycle.ViewModel` subclass (named `*ScreenModel` by convention), scoped per Nav3 back-stack entry via `rememberViewModelStoreNavEntryDecorator`, injected with `koinViewModel`.
- **Navigation 3**: the back stack is a developer-owned `NavBackStack` of `@Serializable` `NavKey`s, rendered by `NavDisplay`. Each screen *is* a `NavKey` with a `Content()` composable; routing goes through `AppNavigator`/`LocalNavigator` (`ui/navigation/`). Predictive back (Android 14+) is wired via `NavDisplay`'s `predictivePopTransitionSpec`. A `NavKey` that is ever moved to another package keeps its old serial name with `@SerialName("<old fq name>")` (`NavKeySerialNamesTest` pins the ones that moved), since the name is what a saved back stack is restored by.
- **Repository pattern**: each domain concept (`BookmarkRepository`, `ListRepository`, etc.) is the single source of truth.
- **Domain `Bookmark`, not `BookmarkEntity`, above the data layer.** `BookmarkRepository` maps Room rows to `data/model/Bookmark.kt` (`BookmarkMapper.kt`); offline-cache and sync bookkeeping stays on the entity — except `hasContent`, exposed as `Bookmark.hasOfflineCopy` because a list row (which never carries `content`) must say whether a copy exists; never infer that from `readingTimeMinutes`, which eviction leaves in place. A decision that needs those fields belongs in the repository (see `shouldPersistFetchedContent`). Assets go the same way: `AssetRepository` hands out `BookmarkAsset` (`data/model/`), mapped losslessly from `AssetEntity` (`AssetMapper.kt`).
- **Offline-first**: mutations are queued in `PendingActionDao` and synced on reconnect.
- **Layer rules** are enforced by `LayerRulesTest` (`composeApp/src/desktopTest/.../architecture/`); pre-existing offenders are listed in its `KNOWN_VIOLATIONS`, which only shrinks.
- **BookmarkActionController**: centralizes all bookmark mutations with 5-second undo support.
- **StateFlow / SharedFlow**: ScreenModels expose `StateFlow` for UI state and `SharedFlow` for one-shot events.

### Layer Locations

| Layer | Path |
|---|---|
| UI screens & ScreenModels | `composeApp/src/commonMain/kotlin/com/karakept/app/ui/screens/<feature>/` (`main`, `onboarding`, `settings`, `highlights`, `share`); the viewer in `feature/reader/src/commonMain/kotlin/com/karakept/app/ui/screens/viewer/` |
| Reader (HTML renderer, highlights in text, gallery, page snapping) | `feature/reader/src/commonMain/kotlin/com/karakept/app/ui/components/reader/` (module `:feature:reader`) |
| Reusable UI components | `core/ui/src/commonMain/kotlin/com/karakept/app/ui/components/` (module `:core:ui`; `FilePicker` stays in `composeApp`) |
| Theme (MD3 colors, typography), icons, `ui/utils`, `ui/input` | `core/ui/src/commonMain/kotlin/com/karakept/app/ui/` |
| Domain logic | `core/data/src/commonMain/kotlin/com/karakept/app/domain/` |
| Repositories | `core/data/src/commonMain/kotlin/com/karakept/app/data/repository/` |
| Local DB (Room entities, DAOs, migrations) | `core/data/src/commonMain/kotlin/com/karakept/app/data/local/` |
| Remote API (Ktor, RemoteDataSource) | `core/data/src/commonMain/kotlin/com/karakept/app/data/remote/` |
| Domain data models | `core/model/src/commonMain/kotlin/com/karakept/app/data/model/` (module `:core:model`) |
| DI modules | `composeApp/src/commonMain/kotlin/com/karakept/app/di/AppModule.kt` (ScreenModels, app services); `core/data/src/commonMain/kotlin/com/karakept/app/di/DataModule.kt` (repositories, DAOs, domain) |
| Shared utilities | `composeApp/src/commonMain/kotlin/com/karakept/app/utils/`; the ones the data layer needs (`AppDispatchers`, `AppLogger`, `FileUtils`, …) in `core/data/src/commonMain/kotlin/com/karakept/app/utils/` |
| Android-specific code | `composeApp/src/androidMain/` |
| Android application shell | `androidApp/` (build types, signing, applicationId — no Kotlin) |
| Generated API client | `api-client/` (OpenAPI-generated, committed) |

### Entry Points

- **`App.kt`**: root composable, initializes Koin, routes to initial screen based on app state.
- **`MainActivity.kt`** (Android): sets up the Compose activity.
- **`AppModule.kt`**: the app's Koin bindings — ScreenModels as `viewModel()`, app services as `single()` — and `includes(dataModule)`.
- **`DataModule.kt`** (`:core:data`): every data and domain binding, repositories as `single()`. It lives there because the DAOs and `RemoteDataSource` it builds from are `internal` to `:core:data`.
- **`ui/navigation/`**: `AppNavigator`/`LocalNavigator` (back-stack wrapper + CompositionLocal), `appEntryProvider()` + `navKeySerializersModule` (NavKey↔content map and polymorphic registry), and the Shared Axis Z `NavDisplay` transition specs.

### Gradle Modules

| Module | Plugin | Holds |
|---|---|---|
| `:composeApp` | `com.android.kotlin.multiplatform.library` + `jvm("desktop")` | The app shell: navigation, every screen but the viewer, Koin's `appModule`, services — **and all of the app's androidMain** (MainActivity, the workers, the manifest, `res/`) |
| `:androidApp` | `com.android.application` | Nothing but build config: `applicationId`, build types, signing, versioning. **No Kotlin sources.** |
| `:api-client` | `com.android.kotlin.multiplatform.library` + `jvm("desktop")` | The OpenAPI-generated client |
| `:core:model` | `com.android.kotlin.multiplatform.library` + `jvm("desktop")` | `data/model`, `OfflineRetention`, `PlatformKeyCodes` — no dependency on any other app code |
| `:core:data` | `com.android.kotlin.multiplatform.library` + `jvm("desktop")` | Room (+ KSP, `schemas/`), Ktor, repositories, `data/cache`, `data/secure`, `domain/`, and the utils those need |
| `:core:ui` | `com.android.kotlin.multiplatform.library` + `jvm("desktop")` | Theme, `AppIcons`, `EinkAware` and every reusable component (bookmark, tags, highlight), `ui/utils`, `ui/input`, `AppNavigator`, the reader fonts (its own Compose resources), `getPlatform()` |
| `:feature:reader` | `com.android.kotlin.multiplatform.library` + `jvm("desktop")` | `ui/components/reader` and `ui/screens/viewer` (the bookmark viewer, its ScreenModel and `NavKey`) |
| `:core:testing` | `com.android.kotlin.multiplatform.library` + `jvm("desktop")` | Test fixtures shared by several suites (`BaseRepositoryTest`, `TestAppDispatchers`, `FakeDataStore`, `testBookmark`) — test dependencies only |

AGP 9 refuses to apply `com.android.application` alongside the Kotlin Multiplatform plugin, and
its replacement (`com.android.kotlin.multiplatform.library`) is library-only. So the KMP module
stays a library and `:androidApp` supplies the parts a library cannot have. Consequences worth
knowing before touching any of it:

- **Android code belongs in `composeApp/src/androidMain`, not `:androidApp`.** `:androidApp`
  having no sources is what keeps the `internal` declarations in `:composeApp`'s `commonMain`
  reachable from `MainActivity` and friends, and what keeps `AppIconManager`'s `ALIAS_PACKAGE` (derived
  from `MainActivity::class.java.name`) pointing at `com.karakept.app`.
- **A KMP library has no build types and no `BuildConfig`.** `isDevBuild` reads the
  `karakept_is_dev` bool resource, declared `false` in `composeApp/src/androidMain/res` and
  overridden `true` in `androidApp/src/devRelease/res` — app resources win over library
  resources of the same name. Anything else that used to be a `buildConfigField` goes the
  same way.
- **A KMP library has no `manifestPlaceholders` either**, and the Robolectric host-test manifest
  merge is a real merge that fails on an unresolved one. The app label is
  `@string/karakept_app_name`, overridden in `androidApp/src/devRelease/res`, for the same
  reason. `${applicationId}` still works — AGP substitutes that one itself.
- **Namespaces differ from the applicationId.** `:composeApp` is `com.karakept.app` (two modules
  cannot share a namespace, and this is the one components resolve against); `:androidApp` is
  `com.karakept.app.android`; `applicationId` stays `com.karakept.app`.
- **The Android suite runs once**, as `:composeApp:testAndroidHostTest` — a KMP library has a
  single variant, so the `androidComponents { beforeVariants … }` block that used to switch off
  the release/devRelease copies is gone with the build types.
- **Split modules keep their packages.** `:core:model` (#440) still declares
  `com.karakept.app.data.model`, so moving code between modules changes no import and no
  `NavKey` serial name. Its Android namespace is `com.karakept.core.model` — namespaces must be
  unique, packages need not be. It applies the Compose compiler plugin with no composables in
  it, so its data classes keep their inferred stability; a module without the plugin exports
  every class as unstable, and composables taking one stop skipping. Code in a split module is
  reached across a module boundary, so `internal` no longer reaches it and the compiler stops
  smart-casting its `val`s — bind to a local first.
- **DAOs, entities, migrations, `AppDatabase` and `RemoteDataSource` are `internal` to
  `:core:data`.** Repositories are its API: a public repository taking a DAO has an `internal
  constructor`, and is built only by `dataModule`. A test outside `:core:data` mocks the
  repository rather than building one over DAO mocks; for a real graph it loads
  `inMemoryDatabaseModule()` (JVM only) after `appModule`. What stays public in `data.remote`
  is the error contract — `ApiException`, `OfflineModeException`,
  `UnsupportedServerActionException`, `hasHttpStatus` — and in `data.local` the query
  projections repositories return and the Android init hooks (`AndroidContext`,
  `initializeDataStore`).
- **`domain/` lives in `:core:data` for now**: `BookmarkActionController` reads DAOs directly,
  so a `:core:domain` above the data layer could not reach them once they are `internal`.
- **`:core:ui` owns the reader fonts as Compose resources** (`Res` in
  `com.karakept.core.ui.resources`), so it enables `androidResources` like `:composeApp`. The
  app icon and preview drawables stay in `:composeApp`, whose `Res` is a different class.
- **`getPlatform()` lives in `:core:ui` as `PlatformInfo.kt`**; `isDevBuild` and the image-loader
  hooks stay in the app's `Platform.kt`. A file split across modules within one package needs a
  new name: two `PlatformKt` facades in the same package would collide on the classpath.
- **Code the data layer calls has to sit in or below `:core:data`.** `CoilThumbnailCache` stays in
  `:composeApp` (same package, `data/cache`) because it needs the image loader the app sets up;
  `:core:data` holds only the `ThumbnailCache` interface.

---

## Code Conventions

### Naming

| Concept | Pattern | Example |
|---|---|---|
| Screen composable | `*Screen.kt` | `MainScreen.kt` |
| ScreenModel | `*ScreenModel.kt` | `MainScreenModel.kt` |
| Repository | `*Repository.kt` | `BookmarkRepository.kt` |
| DAO | `*Dao.kt` | `BookmarkDao.kt` |
| Room entity | `*Entity.kt` | `BookmarkEntity.kt` |
| DB migration | `Migration*To*.kt` | `Migration7To8.kt` |
| Utility | `*Utils.kt` | `ListHierarchyUtils.kt` |
| Unit test | `*UnitTest.kt` or `*Test.kt` | `BookmarkRepositoryUnitTest.kt` |
| Integration test | `*IntegrationTest.kt` | `BookmarkSyncIntegrationTest.kt` |

- Composable functions: **PascalCase** (`TagChip`, `FilterBottomPanel`)
- All other functions: **camelCase** (`syncBookmarks`, `buildListHierarchy`)
- Boolean fields: descriptive (`isArchived`, `isSyncing`, `shouldFetchLists`)
- Private mutable StateFlow: `_name` (backing field), exposed as `name: StateFlow<T>`

### Code Style

- Kotlin official code style (`kotlin.code.style=official` in `gradle.properties`).
- 4-space indentation.
- No hardcoded colors, text styles, or sizes — always use `MaterialTheme.*`.
- Use `HorizontalDivider` (not the deprecated `Divider`).
- Prefer `expect`/`actual` for platform-specific behavior over `if (platform == Android)` checks.
- `Result<T>` for operations that can fail; `suspend` functions may throw and callers catch.
- No custom exception types — use `Exception` with descriptive messages.
- Default comments to none. Only add a comment when the **why** is non-obvious. No multi-line docblocks unless documenting a public API.

### Coroutines

- `viewModelScope` in ScreenModels for lifecycle-aware launching.
- `SharingStarted.WhileSubscribed(5000)` when converting `Flow` to `StateFlow`.
- `runTest(testDispatcher)` in unit tests; base class `BaseRepositoryTest` provides the dispatcher
  and a matching `testAppDispatchers`.
- **Never reference `Dispatchers.IO` / `Dispatchers.Default` directly** outside platform entry
  points. Inject `AppDispatchers` (`utils/AppDispatchers.kt`) and use `appDispatchers.io` /
  `appDispatchers.default`. A hardcoded dispatcher is invisible to `advanceUntilIdle()`, so any
  test driving that code samples state the production code has not reached yet.
- **Dispatchers belong to the data layer, not to ScreenModels.** A repository makes itself
  main-safe; callers never wrap a repository call in `withContext`.
- **Never use `GlobalScope`.** Work that must outlive a screen belongs on the scope of the
  Koin `single` that owns it (see `BookmarkActionsRepository.persistFinalReadingProgress`).

### Where to Add New Code

| New thing | Where |
|---|---|
| New screen | `ui/screens/[feature]/[Feature]Screen.kt` (a `@Serializable` `NavKey` with `Content()`) + `[Feature]ScreenModel.kt`; register `viewModel { }` in `AppModule.kt`, add an `entry<…>` in `appEntryProvider()` and a `subclass(…)` in `navKeySerializersModule` |
| New reusable component | `ui/components/[feature]/[Component].kt` for bookmark/tags/highlight/reader components, `ui/components/[Component].kt` for generic ones |
| New repository | `data/repository/[Domain]Repository.kt` in `:core:data` with an `internal constructor` if it takes a DAO, add `single()` to `DataModule.kt` |
| New DB entity | `data/local/entity/`, new DAO, update `AppDatabase.kt`, add migration, register in builders |
| New domain logic | `domain/[Logic]Utils.kt` or extend `BookmarkActionEvent` + `BookmarkActionController` |
| New shared utility | `utils/[Util]Utils.kt` (commonMain) or `utils/[Util].android.kt` (androidMain) |

---

## Modularization & Code Health

- **Keep code modular and reusable.** Prefer extracting shared logic to utilities or components rather than duplicating.
- **When you identify a refactoring opportunity** that would improve health (reduce duplication, clarify boundaries, improve testability), **mention it explicitly** as a suggestion in your response — but do not implement it unless asked.
- **Composables should be small and focused.** Extract helper composables liberally; pull state up to the ScreenModel.
- **Repository classes are the only public API of the data layer.** DAOs and remote sources are internal.

---

## Reusable UI Components — ALWAYS use these

### Icons

**`AppIcons`** (`ui/icons/AppIcons.kt`) — the app's only source of Material icons.
`Icons.Default.X` becomes `AppIcons.Default.X`, `Icons.AutoMirrored.Filled.X` becomes
`AppIcons.AutoMirrored.Filled.X`, and so on: the shape mirrors upstream, so a call site reads
the same.

`material-icons-extended` is frozen at 1.7.3 and no longer maintained, so the icons the app
draws are vendored instead: `tools/material-icons.txt` lists them, and
`tools/generate_material_icons.py` regenerates `AppIcons.kt` from the 24dp SVGs in
google/material-design-icons — the same artwork the Compose artifact was generated from.
The generator needs network access and is run by hand, never from the build.

> **Rule:** never import `androidx.compose.material.icons.*`. To use an icon the app does not
> draw yet, add its name to `tools/material-icons.txt` and re-run the generator —
> `AppIconsManifestTest` fails on a manifest and a generated file that disagree.

### Tag display

**`TagChip`** (`ui/components/tags/TagChip.kt`)
- Single tag chip: `secondaryContainer` surface, `shapes.small`, 2dp elevation.
- Supports optional `onRemove` (shows ✕ button) and `onClick`.
- **Use everywhere a single tag chip is displayed.**

**`BookmarkTagsDisplay`** (`ui/components/tags/BookmarkTagsDisplay.kt`)
- Renders a comma-separated tag string as a `FlowRow` of `TagChip` chips.
- Accepts `style` (`COMPACT` / `READER`), optional `onTagClick`, `scrollable`, and `modifier`.
- `maxLines` caps how many rows of chips the flow may wrap onto. A caller holding its row to a
  fixed height has to pass it: a second row of chips is the one part of a bookmark row whose height
  the layout settings do not bound.
- **Use whenever a bookmark's full tag list needs to be rendered.**

> **Rule:** Tags must look the same everywhere. Never use `AssistChip`, `FilterChip`, plain `Text`, or custom surfaces for displaying tags. `BookmarkTagsDisplay` delegates to `TagChip` — keep it that way, or e-ink and theming fixes land in one place and not the other.

### List hierarchy

All hierarchy helpers live in the single `ListHierarchyUtils` object
(`domain/ListHierarchyUtils.kt`) and are called as `ListHierarchyUtils.<fn>(…)`.

**`ListHierarchyUtils.buildListHierarchy(lists)`**
- Converts a flat `List<KarakeepList>` into `List<Pair<KarakeepList, Int>>` sorted parents-before-children, alphabetically at each level.
- **Use everywhere lists are displayed** (pickers, filter panels, sync settings, navigation drawer).

**`ListHierarchyUtils.filterExpandedHierarchy(hierarchy, expandedIds)`**
- Filters hierarchy to branches whose ancestors are all expanded. Use with `buildListHierarchy` for collapsible trees.

**`ListHierarchyUtils.listHasChildren(listId, allLists)`**
- Checks if a list has direct children.

**`ListHierarchyUtils.getAllDescendantIds(parentId, allLists)`** / **`ListHierarchyUtils.getAncestorIds(listId, allLists)`**
- Depth-first descendant / ancestor traversal (cycle-safe). Used for counting nested bookmarks and auto-expanding parent nodes.

> **Rule:** Never sort lists manually or display them in a flat unordered layout.

### Bookmark row styles

`BookmarkLayout` (`data/model/BookmarkLayout.kt`) drives how a bookmark row renders. Three fields
control its container rather than its content:

| Field | Effect |
|---|---|
| `itemContainerStyle` | `CARD` (Material default) or `FLAT` (no container, `HorizontalDivider` between rows) |
| `showThumbnail` | `false` omits the thumbnail box entirely — `thumbnailSize` has no "off" value |
| `readIndicatorStyle` | `DIM` (50% alpha) or `MARKER` (bullet + weight, full contrast throughout) |
| `showRowDivider` | Flat rows only — a card already separates itself |
| `titlePosition` | `BESIDE_THUMBNAIL` or `ABOVE_THUMBNAIL` (title spans the row, image below). No effect without a thumbnail |

| `descriptionMaxLines` | Line cap, or `DESCRIPTION_LINES_AUTO` to fill the space the thumbnail leaves over. A cap either way: a row held to a tile renders fewer lines when that is what fits (see "Hardware page-turn buttons") |

Built-ins run densest to richest — **Compact, Rows, Cards, Digest, Magazine** — and that is the
order the picker shows. `Rows` (flat + divider) is the one to reach for on e-ink; turn its
thumbnail off and it collapses to plain text rows. Enabling E-ink mode never changes the active
layout.

The automatic description count measures the title with a `TextMeasurer` and needs the row's
width, which `BookmarkListContent` measures **once for the whole list** — a row cannot ask for its
own width without a subcomposition, and doing that per row in a `LazyColumn` is what this avoids.

A row wrapper (`SwipeableBookmarkItem`, `QuickActionBookmarkItem`) takes `flat` so the row goes
full-bleed and its divider reaches both edges.

**`BookmarkStateMarkers`** (`ui/components/bookmark/BookmarkStateMarkers.kt`) puts small archived
and favorite icons in a row's metadata band, only under `LocalShowBookmarkStateMarkers` — which
search results provide, because they mix every view (see `docs/search.md`). Off everywhere else:
inside a view, the view already says it.

### List membership

**`ListMembershipDialog`** (`ui/components/ListMembershipDialog.kt`)
- A checkbox per manual list, applied together on "Done" as a `ListMembershipChange` (lists to add
  to, lists to remove from). Takes the list ids of every bookmark being edited, so the same sheet
  serves one bookmark and a batch selection — a list only some of the selection is in shows as
  indeterminate and is left alone unless tapped.
- Pass `isLoading` while the lists or the memberships are still on their way: the sheet shows a
  `BusyIndicator` and disables "Done", so "loading" never reads as "no lists". A batch caller
  reads the memberships of the whole selection (`selectedBookmarksListIds`), not the rows on
  screen — a list shown as holding all of a partly loaded selection could never be added to the
  rest.
- Smart lists are listed too, read-only: checked when the bookmark is in one (ALL/SOME/NONE for a
  selection, like any other row), disabled, labelled "Smart list", and never part of the emitted
  change. Under `highContrast` the disabled box keeps full contrast, since its tick is the state.
- Rows are in the navigation drawer's order — `ListHierarchyUtils.buildListHierarchy` over every
  list, smart and manual together, so a manual list nested under a smart one stays under it.
  Filtering out smart lists *before* building the hierarchy is what used to orphan such a child
  to the top level.
- A nested row is indented inside a `ListItem` whose container is transparent, so the indent is
  the sheet's colour and part of the tap target. A `ListItem` keeps its own `surface` container
  otherwise, which differs from a sheet's or a dialog's and shows up as a band in the indent.
- The state logic is `ListMembershipUtils` (`domain/ListMembershipUtils.kt`), which also breaks a
  change into per-list operations that undo by inverting.

> **Rule:** a bookmark can be in any number of lists. Adding it to one never removes it from
> another, locally or on screen — there is no "move".

> **Rule:** smart-list membership has exactly two writers: a sync of that smart list
> (`GET /lists/{id}/bookmarks`, reconciled in `BookmarkSyncPipeline.reconcileListMembership`), and
> the membership probe a list edit runs (`SmartListMembershipProbe`, through
> `BookmarkActionsRepository.reconcileSmartListsAfterEdit`). Karakeep evaluates a smart list as a
> query and stores no membership for it, so `GET /bookmarks/{id}/lists` (`List.forBookmark`, read
> from `bookmarksInLists`) reports manual lists only — never read its answer as a bookmark's smart
> lists, and never drop one because it is missing there.

> **Rule:** the probe writes one smart-list id of one bookmark, and only from a page it can read.
> It runs after a list edit, once `processPendingActions` has pushed the edit (a bookmark whose
> list actions are still queued afterwards is not probed), and only against smart lists whose
> `query` mentions `list:` or `inlist` (`SmartListProbeUtils.canDependOnListMembership` —
> conservative: a false positive costs one request, a false negative leaves a list wrong). It asks
> `GET /lists/{smartId}/bookmarks?limit=1&cursor={bookmarkId}_{createdAt}`: the route pages
> newest first and applies the cursor inclusively, so the first row is the bookmark exactly when
> the list holds it. Anything it cannot answer — offline, an unpushed edit, a failed request, a
> first row that sorts before the bookmark, a `createdAt` with a millisecond part (the server
> stores whole seconds, so it is a local fallback), a batch over `MAX_PROBE_REQUESTS` — is flagged
> in `smartListsNeedingRefresh` and synced when that list is next opened (`refreshStaleSmartList`);
> until then the bookmark stays where it was. A result whose bookmark has been edited again since
> the probe started is dropped (that edit probes for itself), and the write is a compare-and-set
> (`BookmarkDao.updateListIdsIfUnchanged`). Every list-edit path — sheet, swipe, their undos, batch
> selection and the reader — goes through it.

### Tag editing and filtering

**`TagEditorDialog`** (`ui/components/tags/TagEditorDialog.kt`)
- `canCreateNew = true` (default): bookmark tag editing — allows free-text tags.
- `canCreateNew = false`: filter-by-tag mode — only existing tags selectable.
- Always pass `availableTags` from the screen's state for suggestions.

> **Rule:** Never implement custom tag-selection dialogs or text fields.

### Site icons

**`SiteIcon`** (`ui/components/SiteIcon.kt`) — the icon of the site a URL is on, or a globe.
Icons come from DuckDuckGo, which learns every domain it is asked about, so they are opt-in
(`SettingsRepository.siteIconsEnabled`, provided as `LocalSiteIconsEnabled`).

> **Rule:** never load `FaviconUtils.getFaviconUrl` directly. The store listing names every host the
> app contacts; a new third-party host is opt-in and gets added there.

> **Rule:** the API key goes only where `assetAuthorization` (`data/remote/AssetAuthorization.kt`)
> says. An article chooses its own image URLs, so a path is never proof that a URL is the server's.

### Loading indicators

**`LoadingDotsIndicator`** (`ui/components/EinkAware.kt`)
- Three dots that fill in sequence — off e-ink a smooth continuous wave, on e-ink a plain
  `delay`-driven step from one dot to the next (one discrete repaint at a time, no interpolation
  to ghost). Takes an optional `label` (shown as `Text` below the dots) and `dotSize`.
- **E-ink-only replacement for skeletons**, not a redesign of the non-e-ink loading state. Every
  skeleton in the app (`BookmarkContentLoader`, `SkeletonLoader`, `ImageLoadingSkeleton`,
  `BookmarkPlaceholderItem`) keeps its original shimmer for normal displays — that visual is
  unchanged — and branches to `LoadingDotsIndicator` only when `LocalEinkMode.current.animationsDisabled`
  is true. A shimmer is a continuous animation, which on e-ink means either permanent ghosting or
  nothing visible at all (its tonal fill collapses into the page color under high contrast); dots
  fixes that without touching how loading looks anywhere else.

**`InlineLoadingDots`** (`ui/components/EinkAware.kt`)
- The same dots on one line, label beside them instead of below. For slots too short for the
  stacked form: a drawer row's trailing status, an asset download with no `Content-Length`.
- Both used to hold an **indeterminate** `LinearProgressIndicator` or `CircularProgressIndicator`
  — a bar that sweeps forever, which on e-ink shows as a smear or, on panels that throttle
  refreshes, as nothing at all. Determinate bars are fine there and stay as they are: they only
  repaint when progress moves.

**`FloatingBusyCard`** (`ui/components/EinkAware.kt`)
- A centred card holding a **screen-level** busy state on e-ink — the bookmark list's sync, the
  reader's refresh. Bordered under `highContrast` (elevation separates nothing when every
  surface role is the page colour) and takes no pointer input, so the content underneath stays
  scrollable while it is up.
- Screen-level progress used to live in a thin strip pinned to the top edge of the content. That
  is easy to overlook on a monochrome panel: no colour to catch the eye, no motion the display
  renders smoothly. One deliberate block in the middle of the page is the placement that reads.
- On e-ink the **determinate** sync bar moves into the card too. Not because a determinate bar
  is a problem — it isn't — but so sync state lives in one place rather than jumping between the
  card and the top strip as `SyncProgress` resolves.

> **Rule:** a screen-level busy state on e-ink goes in a `FloatingBusyCard`; a row- or
> control-level one stays inline with `InlineLoadingDots`. Off e-ink both keep the strip or
> spinner they already had.

**`BusyIndicator`** (`ui/components/EinkAware.kt`)
- A "working on it" signal: `CircularProgressIndicator` normally, `LoadingDotsIndicator` on e-ink.
  Use it for bottom-of-list "loading more" footers and centred busy states.

> **Rule:** A new skeleton must branch the same way — keep its shimmer for normal displays, swap to
> `LoadingDotsIndicator` under `LocalEinkMode.current.animationsDisabled`. Never let e-ink adjustments
> change what non-e-ink users see. The same goes for an indeterminate bar or spinner: keep it off
> e-ink, swap to `InlineLoadingDots` on it.

**`BookmarkRowSkeleton`** (`ui/components/bookmark/BookmarkRowSkeleton.kt`) — the one placeholder that is
*per row* rather than per screen, and the one that draws **nothing at all** on e-ink.

- Off e-ink it is a shimmering sketch of the row: blocks taken from `BookmarkRowMetrics`, so it is
  the size of the list item it stands in for. It applies `bookmarkRowMargin` itself, because it is
  rendered straight into the list item with none of the wrappers a real row goes through.
- On e-ink (gated on `LocalEinkMode.current.enabled`, not `animationsDisabled` — what makes it
  wrong there is the ink, not the motion) it keeps the row's space and draws nothing in it. Neither
  of the usual answers works when there is one placeholder per unloaded row: a screenful of dots is
  a screenful of animations, and a screenful of bars is a screenful of ink laid down only to be
  erased when the rows land, which is what ghosts.

> **Rule:** the space is not optional. A placeholder of a different height moves every row below it
> the moment the real one lands, and a paged screen only tiles exactly while every row is the same
> height — `BookmarkRowTilingTest` pins the blank placeholder against the drawn one for that reason.

> **Rule:** a screenful of placeholders is not a substitute for a busy state on e-ink, because
> there a screenful of them is a blank page — indistinguishable from an empty list, which is the
> one thing an uncounted view must not look like. Where the list renders placeholders for a view it
> has not counted yet, e-ink gets a single `BusyIndicator` instead.

### Pull to refresh

**`RefreshableBox`** (`ui/components/EinkAware.kt`) — use instead of `PullToRefreshBox` anywhere a
screen offers refresh.

- Wraps content in `PullToRefreshBox`, or in a plain `Box` when e-ink mode is on or the caller
  passes `enabled = false` (desktop, where there is no finger to pull with).
- The gesture tracks a finger across many frames and drives a spinner that animates until the
  refresh returns — both smear on e-ink — and overscroll is foreign to a reader's page-turn-first
  interaction model.

> **Rule:** refresh must never become unreachable. A screen that drops the gesture has to put a
> `Refresh` `IconButton` in its top bar, gated on `shouldShowRefreshButton(isDesktop, einkMode)`
> — the exact inverse of the `shouldUsePullToRefresh` check `RefreshableBox` makes, so exactly one
> of the two is live at any time.

### Elements that float above the page

FABs, the "N new bookmarks" pill, snackbars and `FloatingBusyCard` all sit above the content, and
Material gives every one of them the same edge: a drop shadow. Under `highContrast` that edge
disappears twice over — the shadow is a grey gradient the panel cannot render, and the container
colour has already collapsed to the page colour — so a FAB becomes an icon with no button around
it. `floatingSurfaceStyle(elevation)` (`ui/components/EinkAware.kt`) resolves the pair for the
current display: the shadow off e-ink, a 1dp `outline` border on it, never both and never neither.
Feed it into a `Surface` as `shadowElevation = style.shadowElevation` and
`border = style.borderStroke()`.

**`EinkAwareFab`** / **`EinkAwareSmallFab`** (`ui/components/EinkAware.kt`)
- The same treatment already wired into a FAB, plus zeroed pressed/hovered elevation.
- **Use instead of `FloatingActionButton` / `SmallFloatingActionButton` everywhere.**

**`EinkAwareSnackbarHost`** (`ui/components/EinkAware.kt`)
- **Use instead of `SnackbarHost` everywhere.** Material's host fades *and* scales its snackbar in
  and out with a spec it does not expose, so under `animationsDisabled` the whole host is replaced
  — which is why `snackbarDurationMillis` exists: dismissing a snackbar once its duration is up is
  the one job that host was still doing.
- Under `highContrast` the visual is replaced too. `Snackbar` hardcodes a 6dp shadow, and its
  `inverseSurface` container is a solid block of ink on the e-ink scheme — a lot of ink to lay
  down, and then ghost, for a message that leaves after four seconds.

> **Rule:** state is carried by the icon and the label, not by the container colour.
> `primaryContainer`, `tertiaryContainer` and `surfaceContainerHigh` are all the page colour under
> `highContrast`, so a FAB menu item that shows "on" by swapping its container shows nothing —
> swap the icon (`Star`/`StarBorder`) and the label ("Favorite"/"Unfavorite") as
> `BookmarkFabMenu` does.

### AI actions

`AiAction` (`domain/action/AiAction.kt`) covers the two server-side AI jobs — generate a summary,
re-run AI tagging. Like `ServerCrawlAction`, and unlike `BookmarkActionEvent`, these deliberately
**bypass `BookmarkActionController` and the pending-action queue**: there is nothing to undo and
no local optimistic result to show while offline.

Each is hidden unless the server has said it will run it, via
`BookmarkActionsRepository.aiCapabilities` — summarizing needs an inference client configured,
re-running AI tagging needs an admin key (Karakeep exposes no user-level re-tag route). A new
surface offering an AI action must gate on the same flags.

The generated text is `BookmarkEntity.summary`, **not** `description`: the crawler reads
`description` from the page's meta tags and Karakeep's inference worker never touches it. Both can
be present, and the reader shows both. See `docs/ai-actions.md`.

### Highlight offsets

A highlight is a character range, and a range means nothing without the stream it counts in. That
stream is **`ReaderTextOffsets`** (`ui/components/reader/ReaderTextOffsets.kt`): the document's
text nodes concatenated in document order and nothing else — the same count karakeep's web app
makes with a `TreeWalker` (`BookmarkHtmlHighlighter.getTextNodeOffset`) and the same one the
WebView viewer's JS makes, so a highlight means the same thing in both viewers and on the server.

`buildReaderTextOffsets(body)` walks it once per document, inside `prepareReaderDocument`
(`PreparedReaderDocument.kt`); every renderer reads its offsets rather than counting along as it draws. That counting is what
drifted: creation resolved a selection through one walk and drawing accumulated another, and
wherever the second forgot something — a container walked with `children()` instead of
`childNodes()`, a `<br>`, the whitespace between two `<li>`s — every later highlight moved a
character or two. Readability wraps an article in a single `<div>`, so nothing ever reset the
drift and it grew down the page.

> **Rule:** never derive an offset by counting text as you render — ask `offsets.startOf(node)` /
> `endOf(node)`. To map a stream range onto a string you built, record a `TextRuns` entry per text
> node and translate through `runs.localRange(start, end)`. The rendered string is not the stream
> (a `<br>` is a character in one and not the other); what was recorded is the only thing relating
> them.

Two things follow from the stream carrying no separators of its own:

- A selection spanning two blocks comes back from Compose joined with a newline, and the stream
  has no character there. Those positions are recorded as **boundaries** instead: they match as
  whitespace and occupy no offset, so the selection resolves and the offsets stay karakeep's.
- Reader search runs on the same offsets (`findSearchMatches`), since the same renderers draw a
  search match and a highlight. It used to keep a walk of its own, written to mirror the renderer
  rather than the resolver, which left search and highlights on two conventions.

Offsets outlive the document they were taken in — another client, an older build, a re-crawl — so
`resolveHighlights` checks each highlight against the text it was created from before drawing it,
and re-resolves the ones that disagree onto the nearest occurrence of that text.

### Highlight colours

Karakeep gives a highlight one of four colours — `yellow`, `blue`, `green`, `red` — stored as a
plain string. **`HighlightPalette`** (`ui/theme/HighlightPalette.kt`) is the only place that turns
that string into anything visible: `HighlightPalette.styleFor(name)` returns a `HighlightStyle`
with the Compose `color`, a display `label`, the `cssHex` the WebView stylesheet is generated
from, and a `HighlightPattern`. Unknown and null names fall back to yellow, matching both the API
default and `HighlightRepository`'s own.

> **Rule:** never write a `when (color) { "yellow" -> … }` again. There were four such tables and
> they had already drifted — two `<mark>` renderers disagreed on opacity, and the WebView's hex
> literals were maintained by hand.

On a monochrome panel the four fills all land within a couple of greys of each other, so under
`highContrast` the fill stops carrying the colour and the **pattern** does:
solid (yellow) / double (blue) / dashed (green) / dotted (red).

- **`drawHighlightRule(...)`** (`ui/components/highlight/HighlightPatterns.kt`) — a `DrawScope` extension
  drawing the pattern as a horizontal rule, growing *upward* from a `bottom` edge so it stays
  inside the band whatever the line height. `AnnotatedClickableText` calls it once per line box of
  every highlighted run, via `drawWithContent` **after** `drawContent()` — a highlight's fill is a
  `SpanStyle.background` painted by the text itself, so a rule put behind the text is covered up.
- **`HighlightPatternBar`** (same file) — the colour accent on a highlight row: a plain fill
  normally, the pattern on e-ink. **Use instead of `Box().background(highlightColor)`.**
- `ReaderThemeData.monochromeHighlight` is non-null only on e-ink and holds the one fill every
  highlight shares. `addHighlightSpan` / `sourceMarkSpanStyle` (`HtmlInlineRenderer.kt`) read it —
  both reader paths (`buildInlineAnnotatedString` and `RenderInlineGroup`) go through them.
- A pattern is only learnable if it is named, so `HighlightCard` and the colour picker spell the
  colour out (`TagChip`, and a label under each swatch) under `highContrast`.

### Preparing an article

Parsing an article and every walk over the whole of it — `buildReaderTextOffsets`,
`computeReaderTextSpans`, `collectGalleryImages` — happen once, in `prepareReaderDocument`
(`ui/components/reader/PreparedReaderDocument.kt`), which `HtmlContent` runs on
`AppDispatchers.default` right after sanitising. `NativeHtmlRenderer` takes the finished
`PreparedReaderDocument` and the loader stays up until it exists. On a long article those walks
are most of a second; done in composition they froze the UI on open.

> **Rule:** a new full-document walk goes into `prepareReaderDocument`, not into a `remember` in
> the renderer. `BookmarkViewerScreenModel` caches prepared documents per bookmark, checked
> against the HTML they were prepared from.

Preparing also unwraps containers (`unwrapPlainContainers`): Readability puts a whole article in
one `<div>`, which would otherwise be a single top-level block, composed and measured in one frame.
A container holding blocks is replaced by the units `groupRenderChildren` gives it — the same
function `RenderChildren` draws from, so a run of inline content becomes one paragraph either way. `NativeHtmlRenderer` then builds the article a frame's budget at a time
(`nextRevealBatchSize`, 8 ms per frame) behind the invisible body.

Drawing is the other half of the cost. The article has its own `graphicsLayer`, so a redraw anywhere
else in its list item reuses its recording rather than re-recording 300k px of text; and inside that
layer `drawnOnlyWhen` draws nothing until the build is complete — Android re-records a changed layer
whether or not its parent draws it, so hiding it from outside the layer saves nothing.

Once shown, only the top-level blocks near the viewport draw (`ReaderDrawCuller`,
`ReaderDrawCulling.kt`): each block sits in a layer of its own and records nothing while it is off
screen, so showing an article records about a screenful of text rather than all of it, and a scroll
re-records only the block that comes into view. Composition and layout stay eager — page snapping,
scroll restoration, the end-of-article marker and the table of contents all read laid-out blocks.
The window is pushed from one `onGloballyPositioned` on the article; blocks are found in it by
binary search over their coordinates, never by a per-block callback. `ReaderDrawCullingTest` pins it.

> **Rule:** `onLoaded` fires only once every block is composed. Scroll restoration, the progress
> fallback, `blankBelowContent`, page snapping and progress saving (gated on `contentRendered`)
> all read the article's height, and must never see a partial one. `ReaderRevealTest` pins this.

### Reader link hover

A pointer resting on a link in the reader gets a hand cursor and, after a second, a plain tooltip
naming the URL — the affordances a browser gives. Both live in
`ReaderLinkHover.kt` (`ui/components/reader/`) and are wired into `AnnotatedClickableText`, which
every reader text renderer already goes through.

A text block is one composable, so neither can come from a modifier on the link itself: the
character under the pointer is resolved against the block's own `TextLayoutResult` on every move
(`characterAt`, which confirms the candidate against its bounding box so the hand stays off the
margin), and the hand is applied with `overrideDescendants = true` to win over the I-beam the
selectable text asks for.

Hover is mouse-only by construction — events from any other `PointerType` are ignored — so nothing
here fires from touch, and the tooltip is placed clear of the pointer hotspot
(`tooltipPosition`), which would otherwise take the hover from the text and flicker.

### Reader scroll cursor

**`ReaderScrollCursor`** (`ui/components/reader/ReaderScrollCursor.kt`) — the reader's fast-scroll
thumb, and its table-of-contents preview. Grabbing the thumb lays every heading out along the track
as a small muted pill at the place that names it, the current one in the accent colour, and the
thumb carries the bookmark list cursor's speech bubble with that section's title. The thumb maps
linearly onto the article, as the list's does. Gated on the "Scroll cursor" reader setting
(`SettingsRepository.readerScrollCursor`) and on Reader mode — the table of contents comes from the
native renderer's own parse, so Web mode has none.

The table of contents comes from both ends of the reader at once, because neither end has both:

- **`extractReaderToc(body, offsets)`** (`ui/components/reader/ReaderToc.kt`) reads the headings off
  the parsed document — title, level, and an id, which is where the heading's text starts in
  `ReaderTextOffsets`' stream. One more full-document walk, so it belongs to
  `prepareReaderDocument` with the rest of them, and arrives as `PreparedReaderDocument.toc`.
- **Where each section sits** cannot be read from anywhere above the article: the whole of it is a
  *single* lazy item, so `LazyListState.layoutInfo` knows only "the body". `RenderHeading`
  registers its own coordinates under the same id.

**`ReaderTocState`** (provided through `LocalReaderToc`) holds the two halves — `entries` published
by the renderer the way the page's gallery reaches `GalleryViewerState`, positions registered by
the headings. Null switches the registration off in every heading, so the mechanism costs nothing
when the cursor is off.

> **Rule:** positions are **coordinates read on demand**, never a position pushed from
> `onGloballyPositioned`, and never snapshot state — the same rule, for the same two reasons, as
> `ReaderSnapRegistry`: nothing observes them reactively, and a push would cost one callback per
> heading per scroll frame. `ReaderTocRegistrationTest` pins it alongside `ReaderScrollCostTest`.

> **Rule:** a heading rendered by something other than `RenderHeading` silently drops out of the
> preview — it has an entry with no position, and `projectToc` drops those rather than guessing.

Everything the cursor computes is pixels, not item indices: the bookmark list's cursor can say
"60% down the list" because every row is an item (`ScrollCursorUtils`), and the reader's cannot.
`ui/utils/ReaderScrollCursorUtils.kt` reconstructs the absolute scroll position from the heights of
the items seen so far — the same trick `rememberReadingProgress` uses — and resolves a fraction
back to a `scrollToItem` pair.

> **Rule:** a section is named once its heading has come `sectionLookaheadPx` — a quarter of the
> readable height — **below the top bar**. Below the bar, because the bar is painted over the list
> rather than reserved by the Scaffold (`rememberViewerChromeInsets().topPx`); projected from the
> viewport top, a section went current only once its heading had scrolled a bar's height out of
> sight. A lookahead, because the map is linear and a long article moves tens of pixels per pixel of
> thumb: named only when its heading reached the very top, a section's first frame had the heading
> behind the bar already, the crossing frame having been skipped. `projectToc` applies both, and its
> result is a position in the article, projected once per layout change rather than per frame.
> `ReaderScrollCursorDragTest` drags a real rendered article and checks each frame against the
> headings' own laid-out positions — that the named heading is on screen, that the bubble rides the
> thumb, and that the article follows the thumb at one speed.

The finger holds the thumb by its middle: mapping it over the whole track, as the bookmark list's
cursor does, drifts half a thumb from the marks towards each end.

Two things the cursor goes through rather than around:

- **`ScrollRestorationState.safeScrollToItem`, never `LazyListState.scrollToItem`.** The reader runs
  a scroll guard that snaps back movement it did not sanction, and a drag is a long run of it.
- **Under E-ink mode the article moves once, on release.** A drag is a finger tracked across many
  frames, and following it live is a full-panel refresh per frame; the table of contents is what
  says where the release will land in the meantime.

### Empty states

- A list with nothing in it needs an **explicit empty state**, never a blank area — the two
  are indistinguishable to the user.
- Gate it on `MainScreenModel.isLoadingInitialPage`, which is false only once the first page
  has actually resolved. Rendering the empty state unconditionally flashes "nothing here" on
  every cold start before the list arrives.

### Full-screen image viewer

**`ImageGalleryDialog`** (`ui/components/reader/ImageGalleryDialog.kt`)
- Full-screen `Dialog` on a black scrim wrapping a `HorizontalPager`: swipe left/right between
  every image on the page. Each page (`ZoomableImagePage`) owns its own independent pinch-to-zoom,
  double-tap zoom, mouse scroll-wheel zoom (desktop), and drag-to-pan once zoomed in. Tapping an
  image at 1x dismisses the whole dialog; swiping up does too.
- The pager's own swipe-to-change-image gesture is disabled while the active page is zoomed in
  above 1x, so panning a zoomed image never gets mistaken for a page flip.
- The page-wide image list comes from `LocalGalleryImages` (`ReaderGalleryState.kt`), pre-scanned
  once per document by `prepareReaderDocument` via `collectGalleryImages`.
- Wired into `RenderResolvedImage` (`HtmlImageRenderer.kt`) — every `<img>`/`<picture>`
  rendered in Reader mode is tappable to open the gallery positioned on that exact image.
- The reader's hero banner is page 0 of that list, whichever image was tapped. It is not part of
  the article's HTML, so `heroGalleryImage(...)` builds its entry (with a null `element` and,
  for a synced offline copy, a `localPath` the viewer tries before any URL) and
  `BookmarkViewerContent` publishes it as `GalleryViewerState.heroImage` — at screen level, not
  from the hero item, which `LazyColumn` disposes as soon as it scrolls away. `NativeHtmlRenderer`
  prepends it and publishes the combined list back as `GalleryViewerState.images`, which is what
  the banner's own tap (`openHero()`) opens.
- **Use whenever an image needs a tap-to-enlarge, swipe-between-siblings full-screen view.**

### E-ink mode

The app runs on electronic-paper readers, where every animated frame is a full-panel refresh
that ghosts, and MD3's tonal surface steps collapse into indistinguishable greys.
`LocalEinkMode` (`ui/theme/EinkMode.kt`) carries two flags — `animationsDisabled` and
`highContrast` — both already folded together with the master "E-ink mode" setting.

**New UI must respect it:**
- No animation gated only on itself. Use `AnimatedVisibilityOrPlain`
  (`ui/components/EinkAware.kt`) instead of `AnimatedVisibility`, and
  `LazyListState.scrollToTop(instant)` instead of `animateScrollToItem(0, 0)`.
- Never rely on a tonal fill or `shadowElevation` alone to separate an element from the page —
  under `highContrast` every surface role is the same colour. Add
  `border(1.dp, colorScheme.outline)` in that case, as `TagChip`, `BookmarkCardLayout`/`BookmarkListLayout`
  and `BaseBottomPanel` do — or, for anything floating above the content, take the border and the
  elevation together from `floatingSurfaceStyle()` (see "Elements that float above the page").
- No shimmer or indeterminate spinner as the only "busy" signal; fall back to the stepped dots
  (`BusyIndicator` / `InlineLoadingDots` in `ui/components/EinkAware.kt` do this).
- `secondaryContainer` is the scheme's one deliberate grey, for small repeated elements like tag
  chips. Every other surface role is the page colour — do not reintroduce tonal steps.
- Gestures that track a finger across many frames (swipe-to-act) smear on e-ink. `RowActionMode`
  lets the bookmark list swap them for the always-visible button cluster desktop uses, and
  `RefreshableBox` swaps pull-to-refresh for a top-bar button.

### Monochrome launcher icon

`AppIconManager` (`utils/AppIconManager.kt`, `expect`/`actual`) swaps the launcher icon and splash
for a black-on-white pair. Check `isSupported` before offering it — desktop shells read the icon
before the JVM starts and it is a no-op there.

Android cannot re-point an icon at runtime, so the manifest carries two `activity-alias` launcher
entries (`.LauncherDefault`, `.LauncherMonochrome`) and the manager enables one before disabling
the other. Consequences worth knowing before touching any of it:

- `MainActivity` must stay enabled and keep no launcher `intent-filter` of its own — notification
  intents resolve against it directly.
- Alias `android:name`s expand against the *namespace*, which `applicationIdSuffix` does not
  touch, so a component name built from `packageName` misses on the dev build type.
- `einkMonochromeIcon` is the one e-ink setting **not** ANDed with the master switch: the icon
  outlives the mode on the home screen.
- The splash follows via `MainActivity.applySplashScreenTheme()`, from SharedPreferences rather
  than DataStore — it runs before a suspending read has anywhere to go — and takes effect only
  on the next cold start from API 31, where the system paints the splash before the process
  exists.

### Hardware page-turn buttons

`PageTurnDispatcher` (`ui/input/PageTurnDispatcher.kt`, a Koin `single`) maps device key codes to
page turns. Key codes are *learned from the device* in the E-ink settings screen, not hardcoded —
except the volume rocker, which nearly every e-ink reader wires its facade buttons to and which
`PageTurnKeyBindings.useVolumeKeys` offers as a one-switch preset (`invertVolumeKeys` swaps the
two for the other grip). The codes come from `expect object PlatformKeyCodes` (`utils/PlatformKeyCodes.kt`, so the data layer can read it), since Android and
desktop number keys differently.

A scrollable screen opts in with `PageTurnScrollEffect(listState)`; pass `enabled = false` when
another pane owns the buttons. Android intercepts in `MainActivity.dispatchKeyEvent` so a bound
volume key never reaches the system volume overlay.

A page is the *visible* band, not the viewport. `viewportEndOffset - viewportStartOffset` reports
the list's full height, so a screen that paints its bars **over** the list — as the reader does,
with no Scaffold `topBar` and content running edge to edge under the system bars — must pass
`obscuredTopPx`/`obscuredBottomPx` (`rememberViewerChromeInsets`) or every turn hides a line or two
behind the bar. A screen that consumes its Scaffold padding, like the bookmark list, passes
nothing.

In the **reader**, a page also **ends on a content boundary**, not on an arbitrary pixel —
`snapToContent` (default on) walks the turn back onto the top of the line of text that would
otherwise be sliced by the edge. Snapping supplies its own overlap, so `effectiveOverlapPercent`
returns 0 while it is on and the "Page overlap" slider is disabled; the two would stack otherwise.
A backward turn snaps the other way — *down* to the bottom of the cut line
(`computeTurnSnapAdjustment`) — so it is the exact inverse of a forward turn and paging back shows
the same pages, ending on the same last line, as paging forward did.
The walk back is capped (`READER_MAX_SNAP_FRACTION` in `ui/utils/PageSnapUtils.kt`) so a fold
landing inside an image or a table is left alone rather than rewinding most of the turn.

The whole article is a *single* lazy item, so `layoutInfo` knows nothing about lines and
`PageTurnScrollEffect`'s `predictiveSnap` answers from a registry instead.
`ReaderSnapRegistry` (`ui/components/reader/ReaderSnapPoints.kt`, provided through
`LocalReaderSnapRegistry`) collects every line top and bottom, fed from `AnnotatedClickableText`'s
`onPlaced` and `onTextLayout` callbacks. A block registers its live `LayoutCoordinates`, not a
position: the registry resolves it to root coordinates only when a turn queries it, so scrolling
costs nothing per block. Since every
block is eagerly composed — above and below the viewport alike — the landing line is known *before*
the turn and folds into a single `scrollBy`, so no intermediate position is ever observable to the
reader's scroll guard.

The **bookmark list** reaches the same place from the other end. A viewport can only be tiled
exactly by rows of *uniform* height, so under E-ink mode with snapping on every row is held to one
(`ui/utils/RowTilingUtils.kt`, resolved for the active layout by `rememberTiledRows`). A page is
then a whole number of rows, `tiledTurnAdjustment` lands a turn on a row top by arithmetic rather
than by searching a registry, and the list takes the same `trailingPagePaddingFor` so its last turn
lands on a handover.

- The row's natural height is **declared, not measured**: `BookmarkRowMetrics` adds up the
  thumbnail, the title at its two-line cap, the description at its own, the metadata band and the
  paddings. A live measurement cannot work — applying a tile makes every row report the tile back,
  so the quantiser would be reading its own output — and reading the layout instead does not depend
  on whether the list happens to open on two short bookmarks. `BookmarkRowTilingTest` renders the
  real row for every built-in layout and checks the declaration still matches it.
- The count of rows is the *nearest* one, not the one that fits, and the row gives the difference
  back: a description line first (a fixed `descriptionMaxLines` is a cap, not a promise, once a
  tile is imposed), then a few percent off the thumbnail. `BookmarkRowMetrics.minHeightPx` is where
  that stops; below it a tile would crop the metadata row rather than trim the description, so one
  row fewer is taken instead. Tags are capped to a single line under a tile — a second row of chips
  is the one part of a row whose height the layout settings do not bound.
- `Magazine` (`LayoutType.CARD`) is left ragged on purpose: its hero image is sized by its own
  aspect ratio, so no single height is close to two rows and a tile would crop the image.

> **Rule:** a tile is only ever as short as the row can shrink to. Clipping a row to fit does not
> trim a line of prose off the bottom — the bottom of a row is its date and reading time — which is
> why `resolveRowTiling` takes a minimum and steps down rather than squeezing past it.

> **Rule:** a new reader text renderer that does not go through `AnnotatedClickableText` silently
> loses line snapping. Register it with `LocalReaderSnapRegistry` or route it through
> `AnnotatedClickableText`. Register coordinates once, from `onPlaced`, and let the registry read
> the position lazily — never push a position from `onGloballyPositioned`, which runs for every block
> on every scroll frame, and never write snapshot state from either, which recomposes the whole
> article on every frame (`ReaderScrollCostTest` pins this). Non-text blocks (images, tables, rules) register nothing on purpose: they have no line to
> keep whole, and the snap cap then leaves those folds alone.

Snapping aligns the *top* of a page. Both edges cannot sit on a boundary at once — they are one
page apart and the content decides where the boundaries fall — so whole pages need leftover space,
and that is what `ui/utils/PagedRendering.kt` adds **under E-ink mode** (the snap itself stays
ungated):

- `Modifier.pagedBottomEdge` paints over whatever the bottom edge cuts. Its height is
  `bottomMaskHeight`, defined as the mirror of `computeSnapAdjustment` rather than recomputed, so
  the band covers *exactly* what the next turn brings back — band more and that content is never
  seen, band less and a sliver of a line still shows. An element too tall to snap is therefore not
  banded either, and stays sliced across both pages on purpose.
- The band is drawn only while the list sits exactly where a turn left it (`PagedPositionState`).
  Mid-drag it would read as content ending early and rows popping in at the edge; comparing
  positions catches every other way the list can move — fling, wheel, scroll restoration — without
  enumerating them.
- `computeTrailingPagePadding` adds blank space after the content so the final turn lands on the
  previous page's handover instead of clamping and re-showing a screenful. It is deliberately
  generous, which is safe only because two things bound it: a clamped turn may still snap
  (`hasTrailingPadding` lifts the `turnReachedFullPage` guard), and `tailFullyVisible` makes a
  forward turn a no-op once the end of the content is on screen — without that the padding buys an
  extra page whose every line the previous one already showed.

> **Rule:** that padding is room for a *turn* to land on a handover, never somewhere to come to
> rest. Anything that positions the list itself must pull back out of it with `blankBelowContent`,
> as `ViewerScrollRestoration` does — a finished bookmark restores to `contentHeight × 1.0`, which
> clamps into the blank space and reopens the article on a page holding a single line.

> **Rule:** a lazy item is not the same shape as the content inside it. The reader's article box runs ~52dp past its final line — the last block's
> padding, the renderer's `Spacer` and its `Column` padding — so `tailFullyVisible` alone keeps
> saying "more below" after the last word is read, and the next turn lands on blank space. The
> reader therefore also passes `moreContentBelow`, answered by `pageWorthTurning` from two registry
> queries: `hasLineBelow` (an edge inside the final line still has to turn) and the gap to
> `contentEndInRoot`, reported by one zero-height marker `NativeHtmlRenderer` places above its
> bottom margin (a closing image registers no lines, and only its extent keeps it reachable).

> **Rule:** anything that changes how a page is bounded has to keep *contiguity* — the visible
> content of one page ends exactly where the next begins. A gap means a line was skipped, an
> overlap means one was shown twice. `PageTurnSnapSimulationTest` models the reader's scrolling end
> to end and asserts it; that is where the spurious final page was caught.

> **Rule:** never put key capture inside a Compose `Dialog`/`AlertDialog`/`ModalBottomSheet`. Those
> are separate platform windows on Android, and while one holds focus key events go to *its*
> `Window.Callback` instead of `MainActivity.dispatchKeyEvent` — the only thing that feeds the
> dispatcher. A prompt in a dialog can never see the keys it is asking for. Capture inline, as
> `KeyBindingCard` does.

Page turns read `PageTurnKeyBindings.instantPageTurn`, not `LocalEinkMode.instantScroll`: the
latter ANDs in the master e-ink switch, and hardware buttons are deliberately usable without it.
Anything that moves the reader instantly must also call
`ScrollRestorationState.approveCurrentPosition()` — the reader's scroll guard snaps back movement
it did not sanction, and an instant scroll is indistinguishable from an unintended jump because it
finishes inside one `scroll {}` block.

### Menus and bottom sheets

- **`ModalBottomSheet`** + `DropdownMenuItem` → contextual bookmark action menus (see `bookmark/BookmarkActionsMenu.kt`).
- **`ModalBottomSheet`** + MD3 `ListItem` → list pickers (see `ListMembershipDialog.kt`).
- **`AlertDialog`** → confirmation and simple edit dialogs.
- **`DropdownMenu`** anchored to `IconButton` → overflow menus on list items.
- **`BaseBottomPanel`** (`ui/components/BaseBottomPanel.kt`) → custom overlay bottom panels (matches `ModalBottomSheet` background and animation style).

---

## MD3 Design Guidelines

- Prefer MD3 components: `ListItem`, `NavigationDrawerItem`, `FilterChip`, `OutlinedTextField`, etc.
- Use `MaterialTheme.colorScheme.*`, `MaterialTheme.typography.*`, `MaterialTheme.shapes.*` — never hardcode.
- Destructive actions: `MaterialTheme.colorScheme.error` for text/icon tint + `MenuDefaults.itemColors(textColor = ...)`.
- FAB menus: `SmallFloatingActionButton` + text labels (not `ExtendedFloatingActionButton`).

---

## Mobile-First, Large Screen Aware

- **Design mobile-first.** The primary target is Android phones; interactions, tap targets, and layouts should work well at compact window widths.
- **Consider larger screens.** When adding new screens or significant UI changes, think about how the layout adapts to tablet/desktop window sizes. Use `WindowSizeClass` or adaptive layouts where appropriate; avoid layouts that look broken or waste space on large screens.
- The desktop (JVM) target is a first-class citizen — do not assume touch-only interaction. Hover states, right-click menus, keyboard navigation, and pointer precision matter on desktop.

---

## Testing Requirements

Every new feature or bug fix **must** include new or updated tests. Tests that become stale due to a change must be updated alongside the code change.

### Test Locations

| Type | Location |
|---|---|
| Common unit tests | `<module>/src/commonTest/kotlin/com/karakept/app/` — data and domain tests in `core/data`, model tests in `core/model`, the rest in `composeApp` |
| Desktop integration tests | `core/data/src/desktopTest/kotlin/com/karakept/app/data/integration/` |
| Android unit tests | `composeApp/src/androidHostTest/kotlin/com/karakept/app/` — every module's: only `:composeApp` has the Robolectric setup, so what they reach in another module has to be public |

### Running the Desktop App

```bash
./gradlew :composeApp:run                    # Run desktop app
./gradlew :composeApp:run -Pdev=true         # Run in dev mode (shows "(DEV)" in title)
./gradlew :composeApp:hotRunDesktop          # Run with Compose Hot Reload (CMP 1.11+, requires JBR 21)
./gradlew :composeApp:hotRunDesktop -Pdev=true  # Hot Reload + dev mode
```

**Hot Reload workflow** — two terminals required:
1. Terminal 1: `./gradlew :composeApp:hotRunDesktop` — starts the app with the hot-reload agent
2. Terminal 2: `./gradlew -t :composeApp:reload` — compiles and signals the agent on every save

Save a `.kt` file → Terminal 2 compiles + notifies the agent → UI updates in-place in Terminal 1.

## Toolchain

`mise.toml` pins the JDK, Gradle and Python that CI uses. Run `mise run setup` once after cloning
to install them and the `karakeep-upstream` submodule; `mise tasks` lists the rest. Without it, the
build fails on `:api-client:openApiGenerate` with a missing-spec error.

If a toolchain is missing or the wrong version, fix `mise.toml` rather than installing by hand —
that keeps the version in the repo instead of in someone's memory.

---

### Running Tests

```bash
./gradlew test                  # All tests (alias for allTests)
./gradlew allTests              # Desktop + Android host suites
./gradlew desktopTest           # Desktop (JVM) suite — commonTest + desktopTest
./gradlew :composeApp:testAndroidHostTest   # Android (Robolectric) suite
./gradlew -t test               # Watch mode
./gradlew :core:data:desktopTest --tests BookmarkRepositoryUnitTest
```

### Test Patterns

- Inherit from **`BaseRepositoryTest`** for repository unit tests (provides `testDispatcher`, `testScope`).
- Use **MockK** (`mockk<T>(relaxed = true)`) for dependencies; never mock the system under test.
- Mock `suspend` functions with `coEvery { }`.
- Follow **Arrange / Act / Assert** structure.
- Prefer real data instances for models/entities; mock only external dependencies.
- Build bookmarks with **`testBookmark(...)`** (`:core:testing`) and entities with
  **`testBookmarkEntity(...)`** (`core/data/src/commonTest/.../testing/EntityFixtures.kt` — the
  entity is `internal`, so it cannot live in `:core:testing`). Pass only the fields the test is
  about; never add another private `makeBookmark`.
- A `MainScreenModel` test gets its mocks and `createModel()` from **`MainScreenModelHarness`**,
  and overrides only the stubs it is about.
- A DAO or query test against a real in-memory database extends **`InMemoryDatabaseTest`**
  (`core/data/src/desktopTest/.../data/local/`).
- Integration tests inherit from **`BaseDockerIntegrationTest`** and run against a real Docker backend.

```kotlin
@Test
fun exampleTest() = runTest(testDispatcher) {
    // Arrange
    coEvery { remoteDataSource.fetchBookmarks(any()) } returns listOf(mockDto)

    // Act
    val result = repository.syncBookmarks(testServer)

    // Assert
    assertTrue(result.isSuccess)
}
```

---

## Adding a New Setting

All user-configurable settings must be part of the backup/restore cycle. Touch these three files — `BackupRepository` never needs updating:

| File | What to do |
|---|---|
| `data/model/AppBackup.kt` — `BackupSettings` | Add field with sensible default (backup file format) |
| `data/repository/StoredSettings.kt` — appropriate category class | Add field with same default (DataStore storage format) |
| `data/repository/SettingsRepository.kt` | Add derived `Flow<T>`, setter, and map in `currentSettings()` / `restoreSettings()` |

Settings category classes: `StoredThemeSettings`, `StoredDisplaySettings`, `StoredReaderSettings`, `StoredSwipeSettings`, `StoredSyncSettings`, `StoredAppSettings`.

---

## Adding a New Database Entity

1. Create entity in `data/local/entity/[Name]Entity.kt`.
2. Create DAO in `data/local/dao/[Name]Dao.kt`.
3. Add entity to `AppDatabase.kt` entities list and bump the schema version.
4. Write migration `data/local/migrations/Migration[N]To[N+1].kt`.
5. Add the migration to `ALL_MIGRATIONS` (`data/local/migrations/AppMigrations.kt`). Every builder
   applies it through `withAppSchema()` — both platforms and the tests that open a real file — so
   a migration left out of that one array is a silent destructive wipe.

---

## Adding a New Dependency

Before adding any dependency:

1. **Check the license.** Verify it is compatible with the project (MIT, Apache 2.0, and similar permissive licenses are fine; GPL/LGPL requires careful review).
2. **Add it to the open-source licenses screen.** The in-app open-source credits screen must be updated to include the new library name, version, and license.
3. **Document it.** Add the dependency to the relevant section in `docs/codebase/STACK.md` — what it is for and any decision behind it, not its version.

---

## Documentation

Keep documentation current as the code evolves:

- **New settings** → follow the `CONTRIBUTING.md` checklist (no separate docs needed).
- **New backup-related features** → update `docs/backup-restore.md`.
- **New API integrations or architectural changes** → add/update a file in `docs/`.
- **New reusable components** → document them in this file under "Reusable UI Components".
- **Stack changes** → update `docs/codebase/STACK.md`.
- **Architecture changes** → update `docs/codebase/ARCHITECTURE.md`.
- **A change users would call breaking** → check it against `docs/CONTEXT.md`, which feeds the
  release-notes prompt. It describes what users notice rather than the code.

---

## Commit and PR Conventions

- Use **[Conventional Commits](https://www.conventionalcommits.org/)** for all commits:
  ```
  feat: add swipe-to-archive on bookmark list
  fix: prevent duplicate sync on rapid tab switch
  refactor: extract TagChip from BookmarkTagsDisplay
  test: add unit tests for DefaultFilterResolver
  docs: update backup-restore architecture notes
  chore: bump Ktor to 3.3.2
  ```
- PR titles must also follow the Conventional Commits format.
- **Do not mention AI tools, agents, or sessions** in commit messages, PR titles, or PR bodies.
- Keep commits atomic: one logical change per commit.

---

## CI / CD

CI runs on every PR targeting `main` (`.github/workflows/ci.yml`):
- Runs `./gradlew desktopTest --rerun` — commonTest + desktopTest, the bulk of coverage.
  The Android (Robolectric) suite runs as a release gate instead (`release.yml`).
- PRs must be green before merging.

Releases (`.github/workflows/release.yml`):
- Builds signed Android APK/AAB and desktop packages.
- The version lives in `version.properties` (`versionCode` = major×10000 + minor×100 + patch). A
  dispatched release commits the bump and pushes it **as the `v*` tag only**, because F-Droid builds
  from the tag and reads its version from that file, and main's ruleset refuses the workflow's
  push. So the copy on main is not the current version, and no release tag is an ancestor of main:
  find the previous release with `git tag --sort=-v:refname`, not `git describe`. A pushed `v*` tag
  must already carry the version.
- The same bump commit adds F-Droid's release notes, `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`,
  from the changelog action's `fdroid` audience (plain text, 500 characters at most; skipped if longer).
- Signing via `KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` environment variables.
  Both keys live in the `release` environment. Releases use `RELEASE_KEYSTORE_*`, named only by
  `release.yml`'s `build-android` job: the key F-Droid pins, which can never change. PR builds
  (`pr-build.yml`, the separate `.dev` app) run the PR's own build code, so they name only the `DEV_*`
  secrets (the `karakept-dev` key); a job gets no secret its workflow does not name, so never add
  `RELEASE_*` there. Both jobs fail rather than ship an APK signed with a debug certificate (Gradle's
  silent fallback).
- Changelog generated automatically.

---

## API Client

The `api-client/` module is **generated** from the Karakeep OpenAPI spec at
`karakeep-upstream/packages/open-api/karakeep-openapi-spec.json` using OpenAPI Generator (version in `gradle/libs.versions.toml`).

- The spec lives in the `karakeep-upstream` git submodule. If a build fails with a
  missing-spec error on `:api-client:openApiGenerate`, initialize it first:
  `git submodule update --init`.
- **Do not hand-edit** files under `api-client/src/` — they will be overwritten on regeneration.
- Generated models live at `com.karakept.api.*`.
- `data/remote/` in `:core:data` is the only place that consumes the generated API clients:
  `RemoteDataSource.kt` (the facade repositories call), `RemoteApiContext.kt` (client, offline
  guard, URLs, auth) and the `RemoteDataSource{Bookmarks,Highlights,ReadingProgress,ServerActions}.kt`
  files holding the calls. `RemoteErrors.kt` is the public error contract.

---

## Server Version

`ServerVersionUtils.MIN_RECOMMENDED_VERSION` (`domain/ServerVersionUtils.kt`) is the oldest
Karakeep release every feature of the app works against. The app reads the server's version from
`GET /api/version` and warns — never blocks — when it is older: under the connection test on the
login and onboarding screens, once per launch on the bookmark list, and in Settings → Server
Connection, which also shows both versions. See `docs/server-version.md`.

> **Rule:** a change that starts relying on a server feature (a new route, a new field, a new
> tRPC procedure) bumps `MIN_RECOMMENDED_VERSION` to the first release that ships it, in the same
> change, and adds a line to the list in its KDoc. Bumping the `karakeep-upstream` submodule is
> the usual moment to check.
