# Style layout — Home and Library data contract

Purpose: pin down what the style document's layout sections mean on screen: the data each Home
section renders, how `home` is composed, ordered, hidden and persisted, and how `pages` resolves into
the Library column groups and UI spec 03's Library presentation options. This file owns the Home row
semantics, the Home composition and the Library semantics (`pages`).

How derived: TODO 7a0 implemented the Home data adapter to the approved decisions D-99 (RQ-19 =
read-only Home data adapter) and D-111 (RQ-28 = Home content semantics), over the existing local
catalog only. TODO 7a implemented the composition over that read model and applied the recorded
F-19 strict-rejection rule to Home sections. No new content kind, Room schema
key/version/migration, provider endpoint, personalised ranking or storage key was added.

Confidence: the four section queries, their entity types, ordering, deduplication, cap, provider
scope and adapter/read-model states are `[VERIFIED]` by `HomeSectionsQueryTest`,
`HomeReadAdapterTest`, `RepositoryHomeRowsSourceTest`, `HomeViewModelTest` and
`HomeReadModelSourceGuardTest`; the `playCount > 0` gate on Most played is `[CONFIRMED 2026-12-02]`
by the user as D-111's "most played" meaning (see below). The composition, its decode rejection,
resolved layout and live application are `[VERIFIED]` by `StyleHomeCompositionTest`,
`StyleHomeLayoutTest` and `HomeCompositionTest`; Home persistence is `[VERIFIED]` by the 7c command
tests (`StyleEditorHomeLibraryViewModelTest`, `StyleEditorRouteTest`) through `commitEdit`, which is
the only write path — the 7a `HomeCompositionWriter` was production-dead and was deleted (audit
F-08, 2026-12-06). The per-orientation Library columns and the hub's use of the resolved
Albums group (7b) are `[VERIFIED]` by `LibraryLayoutTest`, `LibraryColumnsTest` and
`LibraryColumnsSourceGuardTest`. UI spec 03's additional surfaces and presentation options are
`[VERIFIED]` by `LibraryLayoutTest`, `RowInfoFormatTest`, `HeaderThumbnailTest`,
`DetailScreenRenderTest` and `StyleEditorRouteTest`. Rendered appearance stays `[UNKNOWN device]`.

Date: 2026-12-25

Links: `../decisions.md` (D-99, D-111), `ui/library-browse.md` (the `ProfileScope` read convention
these queries follow), `style-schema.md` (`home` document shape), `style-nowplaying.md` (the sibling
layout area).

---

## Home data (`:core-data`, `:feature-library`) — TODO 7a0

Home renders four fixed section kinds from data the app already stores. Every read is local Room SQL
under the current provider scope, so a Home refresh works offline and never issues a provider
request.

| Section kind | Entity | Order | Tie-break | Cap |
|---|---|---|---|---|
| Recently played | songs | latest play per song (`play_events.playedAtMs`) descending | event id descending | 10 |
| Recently added | albums | local `albums.id` descending | none (ids are unique) | 10 |
| Most played | albums | `playCount` descending | `lastPlayed` descending (nulls last), then `id` descending | 10 |
| Favorites | songs | `favoriteAt` descending, nulls last | `id` descending | 10 |

### Semantics that must not drift

- **Recently played deduplicates before the cap** (D-111). One song occupies one row at its latest
  play; a second play of the same song updates that row instead of adding another, so one track
  cannot fill the section. Only `played = 1` events are candidates — a skip is not a recent play.
  Song and album joins are LEFT, so an event whose synced song row was pruned still lists, using its
  external id as the title (`RecentPlayRow`'s fallback).
- **Recently added means added to Omnisonic** (D-111), i.e. the local insert identity `albums.id`
  descending. `updatedAt` is a server metadata stamp and appears in neither the ordering nor the
  projection: a metadata sync that rewrites an old album can never relabel it as newly added. No
  server creation/recency field exists, and none is invented.
- **Most played requires a local play** `[CONFIRMED 2026-12-02]`. D-111 fixes the ordering
  (`playCount`, `lastPlayed`, `id` descending); the user confirmed the query's `playCount > 0`
  filter, because a zero-play album is not "most played". Without it, an empty history would
  present the whole library in arbitrary order as popular content; with it, an empty history renders
  a truthful empty section. The gate is a filter on D-111, not a new decision; if a future policy
  wants unplayed albums listed, it changes here and in the query together.
- **Favorites are favorited songs** (D-111) ordered by `favoriteAt` with nulls last, then id
  descending. Android 10's SQLite has no `NULLS LAST`, so the null group is ordered first in a
  leading expression.
- **Provider scope comes from the existing visibility seam.** Home reads take a
  `ProfileScope`; `VisibilityHomeProviderScope` folds the user's hidden-provider preference
  (`ProviderVisibilityStore`, exactly as `SearchRepository` does) into `excludedProviderIds`. Home
  never consults provider availability or network status, so an unavailable server does not empty
  Home. Rows carry `providerId` and the entity's external id, so no consumer mixes providers
  silently.
- **Rows are capped at 10 by the adapter, not by trusting the caller.** `HomeReadAdapter.sanitizeLimit`
  clamps any requested limit into `1..10`.

### Seams

- `core-data/.../db/dao/PlayEventDao.kt` — `homeRecentPlayedSongsRaw` (+ `homeRecentPlayedSongs`
  scope wrapper). The dedupe is a `NOT EXISTS` pair on a newer play by `(playedAtMs, id)`; it runs
  before `ORDER BY … LIMIT`, so the cap applies to deduplicated rows.
- `core-data/.../db/dao/AlbumDao.kt` — `homeRecentlyAddedAlbumsRaw`/`homeMostPlayedAlbumsRaw` and
  their scope wrappers.
- `core-data/.../db/dao/SongDao.kt` — `homeFavoriteSongsRaw`/`homeFavoriteSongs`.
- `core-data/.../db/HomeRows.kt` — `HomeSongRow`, `HomeAlbumRow`.
- `core-data/.../home/HomeReadAdapter.kt` — the read-only adapter interface, `ROW_LIMIT = 10` and
  `RoomHomeReadAdapter` (the only Room consumer).
- `feature-library/.../home/HomeFeed.kt` — `HomeSectionKind`, keyed `HomeItem.Song`/`HomeItem.Album`,
  `HomeSection.Rows`/`HomeSection.Hidden`, `HomeFeedState`.
- `feature-library/.../home/HomeRowsSource.kt` — the rows port; `RepositoryHomeRowsSource` reads only
  the requested kinds under the current scope and cap.
- `feature-library/.../home/VisibilityHomeProviderScope.kt`, `.../home/HomeViewModel.kt`,
  `.../di/HomeModule.kt` — the production scope, the read model and its binding.

### States (what TODO 7a consumes)

`HomeViewModel.state: StateFlow<HomeFeedState>` emits:

- `Loading` before the first read and on every refresh;
- `Content(sections)` with every kind in Home order, each either `Rows(items)` (possibly empty) or
  `Hidden`, when at least one visible section has rows;
- `Empty` when the visible sections all have zero rows — including a fresh install with no provider
  and an empty catalog. TODO 7a combines `Empty` with the shell's existing `hasProvider` to choose
  between the setup call-to-action and "nothing to show yet"; the read model does not duplicate
  provider presence;
- `AllHidden` when the caller asks for no visible section at all — distinct from `Empty` (D-99), and
  distinct from a single empty section;
- `Error` when the read fails; `refresh()` is the retry.

Hidden sections are never read (their section is reported `Hidden`, not empty), and each row's
`key` (`song:<providerId>:<externalId>`, `album:<providerId>:<externalId or row id>`) is stable across
a refresh, so lazy lists and diffing never depend on position.

## Home composition (`:core-model`, `:style`, `:feature-library`) — TODO 7a

`home.sections` is the Home composition: **list order is render order** and `visible = false` hides
a section in place. Both facts are the stored document (`style-schema.md` §1.3), so there is no
second ordering/visibility store, no Home preference key, and TODO 7a's reorder/hide operations are
pure list edits.

### Decode contract (F-19)

A section kind is the stable lazy key of the resolved layout, so an unknown **or duplicate** section
rejects the whole document with a path-qualified message:

- unknown token → `home.sections[1].section` (the closed `HomeSection` vocabulary);
- duplicate kind → `home.sections[1]`, "duplicate home section 'FAVORITES'; each section appears at
  most once (first at [0])" — the same rule the now-playing block list already applies, with no
  warn-and-drop exception. The withdrawal of the older "warn and drop" wording for Home is
  therefore implemented, not merely restated.

Because duplicates cannot survive decoding, composition can never produce two equal section keys.

### Resolved layout (`:style`)

`HomeLayout.kt` owns the typed Home layout. `resolveHomeLayout(StyleHome)` is total (its input is a
decoded, duplicate-free document) and adds no policy of its own:

- `ResolvedHomeLayout.sections` holds every entry in document order, hidden ones included, each as
  `ResolvedHomeSection(section, visible)` with `key = section.name` (stable across reorder);
- `visibleSections` is what the screen renders, in that same order;
- `isEmpty` (no section configured at all) and `allHidden` (sections exist, none visible) are
  distinct facts, never the same screen.

The two persistence edits are pure transforms on the stored value: `withSectionMoved(section, ±1)`
and `withSectionVisibility(section, visible)`. Both return `null` when the list does not carry the
section, and the move also refuses a zero step or an off-the-end move — refusals happen before any
write. Visibility returns the same value when it is already equal, so "nothing changed" is not a
write.

### Composition and live application (`:feature-library`)

`HomeComposition` wraps the resolved layout and maps its kinds into the read model's vocabulary;
`HomeCompositionSource.composition()` is the port. The production `StyleHomeCompositionSource` maps
the active style (`StyleProfileStore.activeProfile`: resolved → that document's `home`, unavailable
→ the document default) and collapses equal emissions, so a stored change repaints without a new
read path.

`HomeViewModel` consumes both ports: section order is document order, hidden entries keep their
position but are never read (7a0's rule), and a changed order or visibility re-reads through the
7a0 read model — a stored reorder or hide therefore applies live. Row keys are
`<section kind>:<item key>`: the kind prefix is required because one song may legitimately appear in
both Recently played and Favorites, and without it the lazy list would see duplicate keys.

### Persistence

The shipped Home composition write path is the 7c editor seam: `StyleEditorViewModel.moveHomeSection`
/ `setHomeSectionVisible` → `StyleEditorCommands.commitEdit`. Each command applies exactly one
change to `home.sections` through the shared `StyleMutationCoordinator.update` boundary (D-108) with the
revision the editor observed, and a stale style is refused, never retried against a revision the
caller did not see. `commitEdit` also owns the built-in D-116 Q6 auto-copy and one session Undo
entry per edit (D-118 Q17), which is why the editor does not use a separate writer.

The 7a `HomeCompositionWriter`/`HomeStyleDocumentPort` pair was production-dead — only its own test
exercised it — and was deleted by the audit F-08 remediation, so there is no second composition
write path and no second ordering rule.

### Screen and states

`HomeRoute`/`HomeScreen` render one composition over one read model:

- `Loading` → progress; `Error` → the shared retry body;
- `Content` → each visible section that has rows renders its header and rows (cover + title +
  secondary line); a visible section with zero rows renders **no** header, because an empty header
  is not content — no placeholder row is ever presented as content;
- `Empty` → "nothing to show yet" (covers both a document with no section and a configured Home
  with no rows); `AllHidden` → "every Home section is hidden for this style";
- the no-provider setup state is **not** one of these: the shell owns `hasProvider` and picks the
  setup call-to-action before Home composes, so the read model never duplicates provider presence.

Home rows are read-only in this step (no destination was in scope); no composable runs a catalog
query — `HomeReadModelSourceGuardTest` fails the build if the Home read model gains a Compose or
Room dependency, or if the adapter reaches a provider or network client.

### Not in this contract

Ordering/hide editor rows (7c) and Home row navigation are not part of TODO 7a; per-orientation
columns are TODO 7b's own contract below. No new content source, ranking, schema
key/version/migration, Room or DataStore change was made.

## Library columns and presentation (`:style`, `:feature-library`) — TODO 7b, UI spec 03

`pages.<list>.columns` and `pages.<list>.spacingDp` are stored per list and per orientation
(`style-schema.md` §1.4). TODO 7b resolves them into typed, per-list geometry values in `:style` and
wires every Library list and its loading placeholder to that one value. UI spec 03 adds the five
detail surfaces and resolves `headerThumbnails`, `collapsed`, `chrome` and `metadata` beside the
geometry.

### Resolved model (`:style`)

`LibraryLayout.kt` owns the resolved Library geometry and presentation, following the `HomeLayout.kt` shape (screens
read typed resolved data, never a `StyleDocument`):

- `LibraryList` — `ALBUMS`, `ARTISTS`, `GENRES`, `PLAYLISTS`, `SONGS`, plus `ALBUM_TRACKS`, `ARTIST_ALBUMS`, `ARTIST_SONGS`, `GENRE_SONGS`, `PLAYLIST_TRACKS`.
- `ResolvedListGeometry(columns: Int, spacing: Dp)` — one orientation's renderable values.
- `ResolvedListLayout(portrait, landscape)` with `geometryFor(isLandscape)` — one list's pair.
- `ResolvedHeaderThumbnails`, `ResolvedCollapsedDefaults`, `ResolvedLibraryChrome`, `ResolvedRowMetadata` — resolved presentation values with today's defaults (`ROUNDED`, expanded, item count shown, no song info).
- `ResolvedLibraryLayout` with `layoutFor(list)`, `geometryFor(list, isLandscape)`, `spacingFor(list, isLandscape)`, `withSpacingStep` and the four presentation fields.
- `resolveLibraryLayout(pages: StylePages)` — total over a decoded document; it adds no policy and
  no fallback.

There is **no global grid token**. The former `LayoutTokens.gridColumnsPortrait`,
`gridColumnsLandscape`, `gridSpacing` and `gridColumnsFor(isLandscape)` were deleted rather than kept
as defaults, because a second, orientation-blind mapping would let a surface read geometry the
per-list groups did not supply (D-121). `StyleTokens.library` is the only public geometry surface.

### Clamp bounds

The renderable bounds are the decoder's own: columns `1..12`, spacing `0..64 dp`
(`ResolvedListGeometry.RENDERABLE_COLUMNS` / `RENDERABLE_SPACING`). The resolver does not narrow them
(P-02): a document value the decoder accepted is renderable, and a narrower renderer policy would
have to be justified by device evidence and would duplicate the decoder range in a second place.

### Screen wiring (`:feature-library`)

`LibraryColumns.kt` maps each screen section to its list group and exposes the resolved geometry:

| Surface | Group | Spacing consumption |
|---|---|---|
| Albums section, Library hub entry grid | `ALBUMS` | grid spacing |
| Artists section | `ARTISTS` | grid spacing |
| Genres section | `GENRES` | grid spacing |
| Playlists section | `PLAYLISTS` | grid spacing |
| Songs section | `SONGS` | none (D-102); forward-compatible only |
| Album detail track list | `ALBUM_TRACKS` | row top/bottom padding; columns ignored |
| Artist detail album strip | `ARTIST_ALBUMS` | strip horizontal gap; columns ignored |
| Artist detail track list | `ARTIST_SONGS` | row top/bottom padding; columns ignored |
| Genre detail track list | `GENRE_SONGS` | row top/bottom padding; columns ignored |
| Playlist detail track list | `PLAYLIST_TRACKS` | row top/bottom padding; columns ignored |

`LibrarySectionScreen` reads one `geometryFor(section, isLandscape)` value per composition and passes
that same value both to the loading placeholder and to the `content` lambda; `CoverGridBody` takes
the geometry as a required parameter, so no composable re-derives a column count or spacing. The hub
reads the resolved Albums group, while the artist album strip reads its own `ARTIST_ALBUMS` group.
`LibrarySection.rendersGrid()` (true for every section except Songs) decides whether a grid
placeholder is shown; there is no separate per-screen flag. Accepted consequence (D-126): an
existing custom Albums spacing no longer moves the artist strip, which now follows
`artistAlbums.spacingDp` (default 8 dp, today's look).

**No screen reads `pages` directly.** No `:feature-library` composable or route reads
`StylePages`/`StyleDocument`; `LibraryColumnsSourceGuardTest` fails the build if a screen regains
`gridColumns*`, `gridSpacing`, `gridColumnsFor` or a `pages` read.

### Songs is forward-compatible only

`pages.songs` resolves like every other list, but the Songs section renders a `LazyColumn` that
ignores column count (F-20), and the library editor surfaces neither a column stepper nor a spacing
stepper for Songs (D-102). The pair exists so a future real song grid can consume the same shape
without a schema bump; no song grid or spacing consumer is added.

### Presentation options (UI spec 03, D-126)

- **Header thumbnails.** Album, artist, genre and playlist detail headers read
  `tokens.library.headerThumbnails`. `ROUNDED` uses `shapes.cover`; `SQUARE` is 0 dp; `CIRCLE` is half
  `imagery.detailArtSize`; `HIDDEN` removes the art area and its spacer (including the genre
  placeholder). `DetailHeader` takes the resolved style; every detail screen passes its own value.
- **Item count.** `LibrarySectionScreen` shows the section header total only when
  `tokens.library.chrome.showItemCount` is true. Default true preserves today's look. Detail meta
  counts are unaffected.
- **Artist collapsed defaults.** `collapsed.artistSongs` and `collapsed.artistAlbums` initialize the
  temporary open/closed state of the artist page's two sections through `remember(header.id)`; the
  state resets to the style value when the screen opens. Default false keeps both expanded. Each
  section header has a labelled Show/Hide button with a matching content description; an open
  section lists its content, a closed one hides the body.
- **Row metadata.** `metadata.songInfo` (0–2 unique fields) formats plain compact values on the
  existing secondary line of `SongEntity`-backed rows (`SongRow`, `TrackRow`): codec uppercase,
  bitrate as `<n> kbps`, sample rate as `44.1 kHz`/`48 kHz`, file format as the uppercase extension
  from `filePath`, year number, genres joined with `, `, play count when greater than zero,
  last-played date via `formatPlayedAt`. Values join the artist line with ` · `; absent, blank or
  zero values never render. Playlist `EntryRow` rows stay unchanged.

### Deliberate hub coupling (D-121)

The Library hub has no independent geometry. Its entry grid renders the resolved Albums group, so a
change to the album columns or spacing also changes the hub. `hubEntryAspectRatio` stays the hub
tile's aspect ratio only and is not a column or spacing value.

### Evidence and scope

`LibraryLayoutTest` pins independent portrait/landscape resolution for every list, the shared
default until one orientation is overridden, spacing following the same pair as columns, the clamp
bounds, presentation resolution/defaults, and the absence of a global grid token.
`LibraryColumnsTest` and `LibraryColumnsSourceGuardTest` pin the section→group mapping, the
placeholder sharing one resolved value with the content, and the no-`pages`/no-global-grid source
rule. `RowInfoFormatTest`, `HeaderThumbnailTest`, `DetailScreenRenderTest` and
`StyleEditorRouteTest` cover metadata formatting/hiding, header geometry, item-count toggle, artist
collapse defaults/toggle and the editor controls. No Room, DataStore, playback or provider change was
made. Rendered appearance stays `[UNKNOWN device]`.
