# Third-party style converter — `style-converter.md`

Purpose: pin the one-way, import-time conversion of a confirmed third-party style export into an Omnisonic `schemaVersion 4` document — what input it accepts, what it rejects, how every value that cannot be carried over is reported, and why a successful conversion is always a valid v4 document.

How derived: own design for Phase 9 TODO 3 (`.agents/plans/phase-9-tasks.md`), built from the three confirmed user samples and their container/value inventory in `style-format.md` §2, the v1 document contract in `style-schema.md`, and the evidenced value decodes recorded in the reference mapping table (`reference/docs/GESTURES.md` §5.1). The converter introduces no new schema field and no second parser. Recognizing the source format necessarily embeds studied input-format key and token spellings in the converter and its fixtures; that conflict is resolved by the narrowly scoped, scanner-enforced import-boundary exception recorded in §1.1 (D-76), and this file is clean-room compliant under the amended rule.

Confidence: `[VERIFIED]` against `StyleConverter` source and `StyleConverterTest` for the accept/reject matrix, the evidenced mappings, the supported placeholder vocabulary, the home-row absent/empty/dedupe semantics, the portable font-family rule, numeric button-slot ordering, the warning contract, the dropped image/paths, determinism and the normalization round-trip. `[INFERRED]` for the future import UI wiring (TODO 5/7c) and for exporter variants not present in the confirmed samples. `[UNKNOWN]` for any ordinal or enum value the reference decode does not evidence, for on-device results, and for the clean-room policy resolution.

Date: 2026-11-23

Links: `style-format.md` (§1 scope, §2 samples, §4 boundaries), `style-schema.md` (§1 Model, §2 Defaults, §6 Normalized form), `style-loader.md` (where a converted document is stored), `decisions.md` D-63/D-64/D-75; `.agents/plans/phase-9-tasks.md` TODO 3.

---

## 1. Boundary

- [VERIFIED — D-63] Third-party files are **converter input only**. `StyleConverter.convert` reads one export container, produces a v1 `StyleDocument`, and returns it. Nothing downstream reads a third-party format, and no third-party key, container field, token spelling or enum ordinal is written into the document.
- [VERIFIED — source] The converter lives in `:core-data` (`app.omnisonic.core.data.style.StyleConverter`). It has no Android dependency, no store, no logger and no UI; the caller owns persistence and presentation.
- [VERIFIED — source] The output is produced by the canonical `StyleWriter` and then decoded again by `StyleDecoder` before it is returned. A document the writer cannot represent, or the decoder would reject, is returned as a rejection, never as a partial conversion.
- [INFERRED] Because the converter is pure, the future import flow can run it off the main thread, show the warning list as an import summary, and hand a `Converted.document` to `StyleRepository.write` unchanged. That wiring is TODO 5/7c, not this task.

### 1.1 Clean-room status — resolved by D-76 (user decision 2026-11-23)

[RESOLVED — D-76] `.agents/rules/project-rules.md` rule 1 forbids studied "string keys in Omnisonic code, comments, strings, assets, tests, or docs"; recognizing the studied input format necessarily embeds those literals in `StyleConverter`, its test and its three fixtures. The user approved a narrowly scoped, scanner-enforced import-boundary exception (D-76): exactly those five paths may carry the studied input-format keys, and `scripts/check-banned-names.sh` now rejects them in every other file (key-class scan with an exact allowlist; tokens from `OMNISONIC_BANNED_KEY_PATTERNS` / `omnisonic.bannedKeyPatterns` / the reference key index; CI sets the secret). [VERIFIED 2026-11-23] scanner self-test 35/35, full tracked-repo scan exit 0, a file containing a studied key outside the allowlist exits 1. TODO 3 is clean-room compliant under the amended rule; the behavior contract below was verified independently of the policy question.

## 2. API

```kotlin
sealed interface StyleConversionResult {
    data class Converted(val document: StyleDocument, val warnings: List<StyleIssue>) : StyleConversionResult
    data class Rejected(val errors: List<StyleIssue>) : StyleConversionResult {
        val firstMessage: String
    }
}

object StyleConverter {
    fun convert(text: String): StyleConversionResult
}
```

- [VERIFIED — source] `convert` is deterministic and stateless: the same text yields the same document and the same warning list on every call.
- [VERIFIED — source] `StyleIssue.path` is a dotted path rooted at the container (`type`, `id`, `style.a.…`, `style.d.…`, `style.i.…`, `style.ci`, including `[n]` for array entries); `message` is `"<path>: <detail>"`, the same shape the decoder uses.
- [VERIFIED — source] `Rejected.firstMessage` is the first path-qualified error, suitable for a one-line import error. A rejection always carries at least one error.

## 3. Accept / reject matrix

| Input | Result | Evidence |
|---|---|---|
| JSON object with `type` = `application` or `nowplaying`, usable `id`, non-blank `name`, `style` JSON string, and at least one of `i` / `a` / `d` as an object | converted; unsupported values become warnings | [VERIFIED — source, test] |
| Malformed container JSON | rejected: `$: malformed JSON: …` | [VERIFIED — test] |
| Container without `type`, `id`, `name` or `style`; or with a non-string / blank value | rejected: required field is missing or has the wrong type | [VERIFIED — test] |
| `type` other than `application` / `nowplaying` | rejected: `type: unsupported style type '…'` | [VERIFIED — test] |
| `id` that cannot be a file-name segment | rejected: `id: not a usable style id` | [VERIFIED — source] |
| `style` not a JSON object, or with no `i` / `a` / `d` section | rejected: `style: no style sections found …` | [VERIFIED — test] |
| A present section whose value is not an object | rejected: `style.<section>: expected object, got …` | [VERIFIED — source] |
| A malformed or non-object nested page configuration | converted; one warning at that path; the section keeps its default | [VERIFIED — test] |
| Any key or value with no evidenced v1 meaning | converted; one warning at that path; the value is dropped | [VERIFIED — source, test] |

- [VERIFIED — source, D-125/D-126] The converter emits a current-schema document (schema v4) whose `navigation` section and new `pages` presentation fields are the shipped defaults; it does not invent navigation or Library-presentation values from unsupported source configuration, and all existing conversion warnings and rejections are unchanged.
- [VERIFIED — source] Rejection is all-or-nothing: the first structural failure stops conversion and no document is returned.
- [VERIFIED — source] Unknown **container** keys (`imported`, `version`, extra metadata) are ignored without a warning because they are export metadata, not style content. Unknown **style sections** (anything other than `i`, `a`, `d`, `ci`) warn and are dropped.

## 4. What is carried over

The complete studied-name → Omnisonic-name mapping is the reference mapping table (`reference/docs/GESTURES.md` §5.1); it is intentionally not duplicated here. In behavior terms the converter carries five groups:

| Group | Source section | v1 destination | Notes |
|---|---|---|---|
| App appearance | `a` | `app` | colour source, seed, dark mode, palette, contrast, corner scale, one portable font family for all four roles | [VERIFIED — test] |
| Home composition | `i` | `home.sections` | four evidenced query-row families in first-seen order, hidden rows as `visible = false`, explicit-empty preserved, per-token dedupe warnings | [VERIFIED — test] |
| Library presentation | `d` | `pages` | per-list portrait/landscape column and spacing pairs for albums, artists, genres, songs, playlists only; the v4 detail surfaces and presentation objects stay at defaults (see §4.2) | [VERIFIED — test] |
| Compact player | `i` | `nowPlaying.compact` | title/subtitle template with `maxLines`, only when every placeholder is in the supported vocabulary; otherwise the fallback template; evidenced geometry, thumbnail, colour and seek values (see §4.0) | [VERIFIED — test] |
| Expanded player | `i` | `nowPlaying.expanded` | the evidenced control-button action ordinals in numeric slot order, per orientation | [VERIFIED — test] |

- [VERIFIED — source] A source section that is absent leaves its destination at the v1 defaults; the converter does not invent values to fill a section.
- [VERIFIED — source] Column counts outside `1..12` and spacing outside `0..64` warn and keep the v1 default rather than writing a document the decoder would reject.
- [VERIFIED — source] A font family applies to `title`, `body`, `lyrics` and `nav` together because the confirmed input carries one family name; no per-role family is invented. A blank value, a POSIX absolute path, a Windows absolute path, a UNC path or a `scheme://` URI warns and keeps all four roles null (portable identifiers only).
- [VERIFIED — source/test] Compact text templates carry only the evidenced placeholders `%title%`, `%artist%` and `%album%`. A template with any other placeholder, an unterminated `%`, or conditional/escape syntax warns at its own path and keeps the contextual fallback template (`%title%` or `%artist%`); TODO 8b owns the general template grammar and validator. A supported template is copied verbatim.
- [VERIFIED — source/test] Home rows distinguish three states: both lists absent keeps the four-section v1 default; a present list is processed even when empty, so an explicitly empty visible list yields an empty composition; a hidden-only input yields only the hidden sections. Tokens that collapse to the same native family are added once and warn once per dropped token (position-qualified), so nothing is silently lost or invented.
- [VERIFIED — source/test] Expanded control-button slots are recognized as `controlButton1..7` and sorted by slot number before the native ordered list is built; source object order cannot reorder the controls.
- [VERIFIED — source/test — D-107] A home row maps only when its name after `q:` is one of the 18 names the confirmed samples evidence, and each name belongs to exactly one native family: `favoriteplaylists`/`favoriteartists`/`favoriteradios`/`favoritealbums`/`favoritesongs` → favorites; `lastplayedalbums`/`lastplayedsongs`/`lastplayedartists`/`lastplayedalbumartists` → recently played; `recentalbums`/`recentartists`/`recentsongs`/`recentreleasealbum`/`recentalbumsartists` → recently added; `mostplayedalbumartists`/`mostplayedsongs`/`mostplayedartists`/`mostplayedalbums` → most played.
- [VERIFIED — source/test] Any other `q:` name — a bare family, a longer or shortened name, a near-prefix lookalike, a different case or an embedded separator — warns once (position-qualified) at the visible home-row list path and is dropped; a family prefix is never enough on its own. Query rows, shortcut slots and per-row configuration outside the table are deliberately dropped instead of being approximated.

### 4.0 Compact chrome mappings and deferred families (schema v2, UI spec 06)

[VERIFIED — source/test] `convertCompact` maps evidenced compact values into the v2 fields:

| Input form | Destination | Rule |
|---|---|---|
| margins object (horizontal plus top and bottom numbers) | `nowPlaying.compact.geometry.margins` (`start = end = horizontal`) | each numeric in 0..64; out-of-range/wrong type warns and keeps its default; other margin keys warn and drop |
| corner radius number | `nowPlaying.compact.geometry.cornerRadiusDp` | 0..48; out of range warns and keeps 0 |
| left-handed boolean | `nowPlaying.compact.geometry.leftHanded` | boolean only; wrong type warns and keeps false |
| thumbnail corner percentage | `nowPlaying.compact.thumbnail.cornerPercent` | 0..50; out of range warns and keeps `null` |
| thumbnail click/pause booleans | `nowPlaying.compact.thumbnail.clickTogglesPlayPause`, `.showPauseButton` | boolean only; wrong type warns and keeps false |
| progress invert boolean | `nowPlaying.compact.progress.invertColors` | boolean only |
| button colour / progress colour | `nowPlaying.compact.buttonColor`, `nowPlaying.compact.progress.color` | portable `#RRGGBB`/`#AARRGGBB` string only → `StyleColorChoice(CUSTOM, hex)`; indexed/theme tokens warn and drop |
| seek amounts (whole seconds) | `nowPlaying.compact.seek.backSeconds`, `.forwardSeconds` | 5..60; out of range warns and keeps 10 |

[VERIFIED — source] Ordinals/names without evidenced meaning (compact size, thumbnail shape/style, rotation/cover-art rotation, progress style, button size/style) still warn and drop; the converter never maps by ordinal or name similarity. Deferred Tier B families — the three floating controls, the animated-artwork preference, the adaptive-colour preference, swipe-to-skip and the progress-buffer toggle — have no v2 field and warn with their specific reason. Output is always the current schema (v4 in this build; the writer owns version and keys, and each sample decodes with zero decoder warnings after conversion). Warning order remains deterministic.

### 4.1 Exact home-row recognition (D-107)

- [VERIFIED — source] The converter holds an exact name→section table (`EVIDENCED_HOME_ROWS`) instead of family prefix matching, so a family name with an extra suffix, a singular lookalike of a plural family, or a truncated family name cannot be carried into a supported section.
- [VERIFIED — test] Every one of the 18 evidenced names maps to its expected section in isolation with no warning; a near-prefix case for each family drops with exactly one position-qualified warning, and a malformed form (empty name, missing or wrong separator, wrong case, embedded space or NUL) does the same while the rest of the conversion still succeeds.
- [VERIFIED — test] A per-sample ordered snapshot pins the complete warning path list of all three confirmed samples, so a warning-order change or a newly dropped/mapped value fails loudly.
- [UNKNOWN] How the exporter's remaining row kinds behave; only these 18 names are evidenced, and the rule deliberately does not extend a grammar to unobserved tokens.

### 4.2 Library presentation additions (schema v4, UI spec 03, D-126)

[VERIFIED — source] No converter mapping was added for UI spec 03. The five new detail surface
layouts (`albumTracks`, `artistAlbums`, `artistSongs`, `genreSongs`, `playlistTracks`) and the four
presentation objects (`headerThumbnails`, `collapsed`, `chrome`, `metadata`) always keep their model
defaults in converted output. Any studied source key for display modes, header thumbnails, collapsed
sections, item-count chrome or row metadata remains unsupported and warns/drops exactly as before;
warnings and dropped fields are unchanged. The writer emits schema v4 with these defaults.

## 5. Warning contract

- [VERIFIED — source] Every key, token or value that is not carried over produces one warning at its own path; identical path+detail pairs are deduplicated, so the list is stable across runs.
- [VERIFIED — source] Warning order is deterministic, not source-object order across sections: fixed conversion stages emit first — interface (`i`, including the deferred home-row warnings), then app (`a`), then display (`d`) — and finally warnings for other style sections. Within one stage, keys follow the source object's order, and repeated home tokens carry their position in the detail so each dropped value gets a distinct warning.
- [VERIFIED — source] An ordinal or enum token is **never guessed**. Values whose meaning the reference decode does not evidence (display modes, navigation types, button sizes and styles beyond the default, action ids outside the decoded set, unknown palette/contrast/source/dark-mode strings) warn and are dropped; the destination keeps its default.
- [VERIFIED — test] The warning list is non-empty for each confirmed sample, and every warning path is rooted at `style.` (or at a container field for a rejection).
- [VERIFIED — source] Warnings do not affect the conversion result: a warning-only input still returns a `Converted` document that passes the v1 decoder.
- [INFERRED] The warning detail strings are user-facing import-summary copy, so they are written fresh and state the consequence ("not carried over", "kept the default") instead of echoing third-party key names as instructions.

## 6. Output guarantee

- [VERIFIED — test] Every confirmed sample converts to a document with `schemaVersion = 4` (`CURRENT_SCHEMA_VERSION`), a non-empty `id` and `name`, and the written text decodes as a valid v4 document.
- [VERIFIED — test] Writing the converted document and normalizing the result are idempotent: the normalized text equals the writer output byte for byte, and a second normalization changes nothing.
- [VERIFIED — test] Converting the same input twice yields an equal document and an equal warning list.
- [VERIFIED — source] The writer owns key order, number formatting, indentation and the trailing newline; the converter never emits JSON itself.

## 7. Privacy and portability

- [VERIFIED — test] The embedded raster image (`style.ci`) is dropped with one warning. It is never decoded, copied or written to the document.
- [VERIFIED — test] Absolute device paths (the custom home icon in the confirmed samples) are dropped with a warning that names the reason (`absolute path is not portable`). No path string from the input reaches the document.
- [VERIFIED — source] Nothing from the input is passed through as free-form content except the container `name` and `id`, which the schema already requires; all other strings are either evidenced enum tokens, validated portable font-family names, templates made only of the supported placeholders, or dropped.
- [INFERRED] Dropping the image and the icon keeps an imported style portable across devices and keeps the v1 document small; a future asset-import feature would need its own explicit design.

## 8. Test coverage

[VERIFIED — `StyleConverterTest`, 75 executions / 0 failures / 0 skipped, debug and release variants, 2026-11-24 TODO 3R1 gate]

| Case | Asserts |
|---|---|
| All three samples convert | valid v1 document, non-empty identity, writer → decoder round-trip |
| All three samples warn | non-empty, `style.`-rooted warning paths |
| Application sample values | seed, source, dark mode, palette, contrast, corner scale, four font roles |
| Per-list pairs | albums/artists/genres/songs/playlists columns and spacing, both orientations |
| Home order | four families in first-seen order |
| Hidden rows | hidden-only family becomes `visible = false`; hidden-only input converts without a visible list |
| Explicit empty home | a present empty visible list yields an empty composition, not the default |
| Home dedupe | repeated native family kept once, one position-qualified warning per dropped token |
| Exact home rows | all 18 evidenced names map one at a time to their exact section with no warning |
| Near-prefix home rows | a bare, extended, shortened, singular/plural or case-shifted lookalike for every family drops with one position-qualified warning |
| Malformed home rows | an empty name, missing/wrong separator, wrong case, embedded space or NUL drops with one position-qualified warning |
| Warning snapshots | each sample's complete warning path list is pinned in order |
| Compact player | title/subtitle templates, `favorite` + `play` buttons |
| Compact chrome mappings | in-range margins/radius/booleans/hex colours/seek map with no warnings; out-of-range and wrong types warn and keep defaults; ordinals and Tier B keys warn and drop |
| Unsupported template | `%artist% (%player.remaining%)` keeps `%artist%` and warns at the exact subtitle path |
| Supported template | `%album% - %artist%` is copied verbatim with no template warning |
| Portable font family | an ordinary family name maps to every role; POSIX/Windows/UNC/URI values warn and keep null roles |
| Expanded player | `PREVIOUS`, `PLAY_PAUSE`, `NEXT` from the observed ordinals, sorted by slot number despite reversed object order |
| Unknown ordinals | display mode, navigation type and progress style warn; columns keep the mapped values |
| Unknown enum tokens | palette/contrast/dark mode/source/corner scale warn and keep defaults |
| Non-integral seed | warned, default seed kept |
| Unknown action ordinal | warned, dropped, surrounding buttons kept |
| All-empty button family | empty buttons for that orientation, defaults for an absent orientation, still valid v1 |
| Image and paths | the embedded-image key and the home custom-icon key warn at their paths; the written text contains neither (spellings live only in the reference notes) |
| Malformed container | readable `$: malformed JSON` rejection |
| Foreign JSON | `type: required field is missing` rejection |
| No sections | rejection naming the expected sections |
| Unsupported type | rejection naming the value |
| Malformed nested config | warning, section defaults, no rejection |
| Determinism | two runs equal in document and warnings |
| Normalization | byte-equal after one and two normalizations |

## 9. Limits

- [UNKNOWN] The exporter's full value set. Only two container `type` values, one palette, one contrast value, one dark-mode value and a subset of action ordinals appear in the confirmed samples; everything else is treated as un-evidenced and dropped.
- [VERIFIED — D-107] The home-row surface is exactly the 18 evidenced names; the converter has no broader query grammar, so an unseen row kind is warned and dropped rather than inferred.
- [UNKNOWN] The meaning of the list display-mode ordinals and the navigation-type ordinal set; they are warned, never mapped.
- [VERIFIED — D-63] There is no third-party writer. Export always emits the normalized current-schema document.
- [INFERRED] The converter is not the import UI. File picking, duplicate-name handling, the warning summary and profile storage are TODO 5/7c; this task ends at a `StyleConversionResult`.
- [RESOLVED — D-76, user-approved 2026-11-23] Clean-room compliance is settled by the exact, scanner-enforced import-boundary exception in §1.1: `StyleConverter.kt`, its test and the three sample fixtures may carry the studied input-format keys, and `scripts/check-banned-names.sh` rejects them in every other file. TODO 3 is clean-room compliant under the amended rule (self-test 35/35, full-repo scan exit 0, negative control exit 1).
