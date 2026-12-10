# Search

## Why

Search used to be a local title/URL/description match inside the current view. A bookmark you
half-remember — by words from the article, or by what it was about — could not be found unless you
also remembered whether it was archived, favorited or in some list, and its article text was only
searchable if an offline copy happened to exist.

## Goals

- Find a bookmark by words from its article, its tags or its AI summary, across every view.
- Keep searching one view possible, and always show what is being searched.

Non-goals: semantic ("meaning") search; full offline parity.

Anti-goal: results that silently depend on the current view — the confusion this replaces.

## Approaches considered

1. **Server search online, local title/URL fallback offline** — chosen. Karakeep's
   `GET /bookmarks/search` already indexes content, tags and summaries; offline search is rare.
2. Server search plus local search over offline copies — partial offline coverage, but results
   that change with connectivity.
3. Local index of every article — offline everywhere, at the cost of downloading every article,
   against offline retention.

Scope UX, also chosen among three: always global with narrowing chips (loses quick in-list search);
current view with a "Search everywhere" button (keeps the confusion as the default); **global with
the current view as a removable chip** — chosen.

## Behaviour

- Opening search from a view pre-applies its filter as the search's scope, one removable chip per
  part (`📚 Reading list ✕`, `Unread ✕`, `#rust ✕`). The "All" view has no chip. Removing every
  chip searches everything.
- The filter button stays in the top bar while searching and opens the same filter panel, editing
  the search's scope rather than the view's filter; tapping a chip opens it too. Closing search
  leaves the view's filter as it was.
- **Online:** `GET /bookmarks/search?q=…&sortOrder=relevance&limit=100&includeContent=false`,
  the scope translated to Karakeep qualifiers (`list:"…"`, `is:archived`, `-is:archived`, `is:fav`,
  `#"…"`) mirroring the view predicate, by
  `SearchQueryUtils.buildServerQuery`. One page of the 100 most relevant hits — ranked results
  rarely reward a second page, and it keeps the e-ink case to a single repaint.
- **The table decides what is shown.** The server only ranks: its hits are read back from Room
  through the scope's own view predicate (`BookmarkViewQueries.readSearchHits`), in the server's
  order. Read state and offline copies, which the query language cannot express, still apply, and
  a qualifier that cannot be written (a name holding `"`) is simply left out.
- Hits the table does not hold yet are stored first (`BookmarkSyncRunner.upsertFetched`, which
  commits them as one page of a sync would), so tap, swipe and undo work on every result. Each is
  stored with its manual lists (`GET /bookmarks/{id}/lists`), or a list-scoped search would drop
  it again. A bookmark with a queued local action is neither updated nor inserted — a queued
  delete must not come back.
- The server gets 8 s (`SERVER_SEARCH_TIMEOUT_MS`), retries included; past that, or on any
  failure storing the hits, the local search answers.
- The server is asked once per query and scope. A write to the table re-reads the hits locally,
  so a result archived from the list updates — or leaves the results — without a new request.
- **Offline:** the existing local match (`BookmarkViewQueries.buildSearchQuery`) within the chip's
  scope, with a one-line hint: "Offline: searching titles and links only".
- Results render as ordinary bookmark rows; archived and favorited state is visible on each.

## Details

- One chip per thing narrowing the scope, in the panel's order: status (Favorites / Archived /
  Offline), reading state, content state, each list, each tag. Each leads with the icon the drawer
  or the panel gives the same thing — a list's own emoji, else the list icon; a tag icon — so it
  reads as what it narrows to.
- A search never hides archived bookmarks unless asked to: a view's "not archived" (status ALL) is
  widened on opening search, and the panel's "All" means everything while it edits the scope.
- The server query carries status, lists and tags. Reading and content state are applied on the
  device to the server's hits, so with a narrow one a search can find fewer than exist beyond the
  100-hit page.
- Picking a view (a drawer item, a tag tapped on a row) closes search, text and chips with it.
- A list's scroll action does not fire on search results: it is for reading through that list, and
  results span every view.
- A search fires 400 ms after typing stops; a newer query cancels an older one in flight.
- While the server is asked: a progress strip under the chips, or on e-ink a `FloatingBusyCard`.
- Result rows show small archived and favorite icons (`BookmarkStateMarkers`), since results mix
  every view.
- No server version bump: search and its qualifiers shipped in Karakeep v0.21.0, older than
  `MIN_RECOMMENDED_VERSION`.
