# Style profiles — `style-profiles.md`

Purpose: pin the built-in style profiles Omnisonic ships (delivery form, identity, naming, validation) and the pure profile→token resolution, plus, in later sections, the colour source and dark mode. This revision covers the Phase 9 TODO 4a built-ins, the TODO 4b resolver, the TODO 4c profile-backed source with its Hilt wiring, the TODO 4d live repaint, and the TODO 4R1 production baseline + now-playing fidelity correction (D-105), the TODO 6a colour source and the TODO 6b dark-mode resolution.

How derived: own design for Phase 9 TODO 4a/4b (`.agents/plans/phase-9-tasks.md` TODO 4a/4b), constrained by the delivery-form decision D-77 (raw asset JSON), the schema v1 contract in `style-schema.md` (§1 Model, §4 Decoding, §6 Normalized form), the loader's asset seam in `style-loader.md` (`StyleAssetSource`: built-ins are matched by document id, and the asset file name equals `<id>.json`) and the existing Phase 5 token surface in `style/src/main/java/app/omnisonic/style/StyleTokens.kt`. The six documents were authored as typed `StyleDocument`s and emitted through `StyleWriter`, so each asset is already in the canonical normalized form. The resolver is a total `when`-driven mapping over the typed document, because a validated document must always yield tokens.

Confidence: `[VERIFIED]` against `BuiltinStyleAssetsTest` (9 cases), `StyleTokenResolverTest` (13 cases), `ProfileStyleTokenSourceTest` (5 cases) and `StyleWiringTest` (4 cases) run over the actual shipped files in both test variants, plus `StyleRepaintTest` (7 cases, debug variant) and the production-source Roborazzi goldens, and against the naming diff of every asset string/id/name and every new identifier against all 241 strings of the reference key index plus the THEMING §4 kept names. `[INFERRED]` for the choice of the seven distinguishing documents (they encode the plan's default / compact-list / large-cover / tablet / three now-playing concepts against v1 defaults; no studied preset was copied) and for the v1 single-grid-spacing representative (portrait). `[UNKNOWN]` for every on-device result (asset loading through `AssetManager`, APK packaging, token rendering) — no device was attached.

Evidence status (audit F-10, 2026-12-06): the `/tmp/opencode/phase-9-task-6a/6b/6c-*` gate, XML and
golden logs cited below are no longer present; those gate claims are tagged `[VERIFIED — records]`
and rest on the implementation records, with the recorded counts, times and golden hashes kept as
historical values that do not describe the current working tree.

Date: 2026-11-23

Links: `style-schema.md` (§1, §4, §6), `style-format.md` (§3), `style-loader.md` (§Storage), `style-converter.md` (import path shares the validator); `decisions.md` D-64/D-71/D-77/D-78/D-79/D-80/D-105; `.agents/plans/phase-9-tasks.md` TODO 4a–4d, 4R1.

---

## 1. Built-ins

### 1.1 Delivery form

- [VERIFIED — D-77] Each built-in ships as one **raw JSON asset** at `style/src/main/assets/styles/<id>.json`; `:app` packages the `:style` module's assets unchanged, so the shipped bytes are the validated bytes. File name = document `id` + `.json`, so repository identity (file name) and document identity agree by construction (`style-loader.md` §Storage).
- [VERIFIED — source] The asset text is the canonical normalized form of its document (`style-schema.md` §6): fixed key order, two-space indent, one trailing newline, shortest round-trip floats. `StyleNormalizer.normalize(assetText)` returns the asset text byte-identically, and export→import→export is byte-equal.

### 1.2 The seven built-ins

| Asset file | `id` | `name` | Distinguishing values |
|---|---|---|---|
| `builtin-default.json` | `builtin-default` | Default Style | the production baseline: every field holds the v1 default, so its resolved `StyleTokens` equal `DefaultStyleTokens` (3/5 columns, 8 dp, base palette/effects) |
| `builtin-compact-list.json` | `builtin-compact-list` | Compact List | dense library grids: albums/artists/genres/songs columns 4 portrait / 6 landscape, playlists 3/5, spacing 4/6 dp |
| `builtin-large-cover.json` | `builtin-large-cover` | Large Cover | big tiles: albums columns 2/3 spacing 12/16 dp, artists/genres 3/4, playlists 2/3, songs default-ish 3/5 at 8 dp |
| `builtin-tablet-wide.json` | `builtin-tablet-wide` | Tablet Wide | wide grids: columns 5/8 (playlists 4/6), spacing 12 dp, `app.cornerScale` `LARGE` |
| `builtin-player-artwork.json` | `builtin-player-artwork` | Artwork Player | now-playing: `%artist% · %album%` landscape subtitle, full-screen backdrop stack album-art 1.2 → blur 48 dp @0.6 → top-and-bottom scrim gradient |
| `builtin-player-minimal.json` | `builtin-player-minimal` | Minimal Player | compact blocks reduced to artwork/title/controls with a single play/pause; expanded drops queue/lyrics/progress-block and uses a 2 dp hairline |
| `builtin-player-queue.json` | `builtin-player-queue` | Queue Player | expanded queue block moved to index 3, `OPEN_QUEUE` button appended, subtitle `%artist% · %album%` |

- [VERIFIED — test] All seven decode through `StyleDecoder.decode` as `Decoded` with **zero warnings** and `schemaVersion` 1; ids are distinct, match `[A-Za-z0-9][A-Za-z0-9._-]{0,127}` and equal their file names; the seven documents are pairwise distinct.
- [VERIFIED — test, TODO 4R1/D-105] `BuiltinStyleAssetsTest.theDefaultBuiltinResolvesExactlyToTheBaseStyleTokens` pins the baseline asset's resolution to `DefaultStyleTokens`; `everyBuiltinNowPlayingDefaultsMatchTheShippedScreens` pins every asset's compact play/pause style/size and each expanded orientation's title/subtitle alignment and max lines plus the remaining-time flag.
- [VERIFIED — test] A deliberately broken fixture (`style/src/test/resources/style-samples/broken-builtin.json`, `pages.albums.columns.portrait` 0) is `Rejected` by the same decoder with `firstMessage` `pages.albums.columns.portrait: value 0 is out of range 1..12`, and `StyleNormalizer.normalize` returns `Failed` with the same message — proving the loading test can fail.

### 1.3 Naming

- [VERIFIED — scan 2026-11-23] Every string, key, id and display name in the seven assets and the test diffs clean (exact and case-insensitive) against all 241 strings of the reference key index and the THEMING §4 kept model names; no dotted-lowercase (studied key shape) string appears in any asset. The display names are Omnisonic coinages; the studied counterparts (built-in asset file names and human names) are recorded only in the reference mapping table (GESTURES §5.1).
- [VERIFIED — scan 2026-11-23] The banned-name scan over every touched file, including the six assets and the broken fixture, exits 0 (name class plus the D-76 key class).

### 1.4 Boundaries

- [VERIFIED] TODO 4a adds no UI, no editor, no token resolution (TODO 4b), no wiring (TODO 4c/6), no loader/resolver/store/converter contract change (D-71…D-76), no schema v1 widening, no Room change, no import/export flow (TODO 5e). The only production artifacts are the six asset files; the only code artifact is the validation test.
- [UNKNOWN] On-device asset loading through `AssetManager` and APK packaging — JVM tests read the asset directory directly; no device was attached.

[VERIFIED — test] Evidence: `BuiltinStyleAssetsTest` 9/9 in both debug and release (2026-11-23 gate: `/tmp/opencode/phase-9-task-4a-gate.log`, XML `/tmp/opencode/phase-9-task-4a-xml-totals.txt`; `:style` 62/0/0/0 both variants, `:app:assembleDebug` green).

### 1.5 The production baseline and now-playing fidelity (TODO 4R1, D-105)

- [VERIFIED — source] `builtin-default` (display name **Default Style**) is the seventh canonical built-in and `StyleWiringModule.DEFAULT_STYLE_ID`. A null active id (fresh install, cleared pointer) and every invalid-profile fallback resolve it through the same repository/resolver path as any other built-in; there is no id-keyed special case anywhere in `:style` or `:core-data`.
- [VERIFIED — test] Because the asset is the canonical form of a minimal v1 document, `StyleTokenResolver.resolve` yields exactly `DefaultStyleTokens` (3/5 columns, 8 dp, base effects/fonts/colours). A fresh production graph therefore resolves the no-source tokens from shipped bytes; the no-source path stays only for `DefaultStyleTokenSource`/`OmnisonicTheme { }` readers.
- [VERIFIED — test] `StyleNowPlaying` constructor defaults now describe the shipped screens (F-02): the compact play/pause is `DEFAULT`/`MEDIUM` (plain `IconButton`s in `MiniPlayerBar`), each expanded orientation centres a two-line `%title%` and a one-line `%artist%` (`NowPlayingScreen`), and expanded progress shows remaining time while the compact hairline does not. The expanded play/pause stays `FILLED`/`LARGE` (the shipped `FilledIconButton` is larger than the default). Every built-in asset carries the same corrected values; deliberate per-style values (subtitle templates, blocks, backdrops, grids) are unchanged.
- [VERIFIED JVM] `StyleWiringTest.aFreshInstallResolvesTheApprovedBaselineTokens` proves the production Hilt graph: `activeId` is null, `activeProfile` resolves `builtin-default`, and the source emits `DefaultStyleTokens`. `:core-model` 112/0/0/0 and `:style` 82/0/0/0 in both variants; `:app` 182/0/0/0 debug / 45/0/0/0 release.
- [UNKNOWN device] Cold-start frame ordering/flicker is a device question (F-01): the first frame still seeds `source.tokens()` before the flow emits, but the fallback and the resolved baseline are now token-identical, so no value changes between them. Whether any visible artifact remains is `[UNKNOWN device]`.
- [VERIFIED — test] The five Roborazzi goldens now render `OmnisonicTheme(source = <production source>)` (Hilt, fresh install) instead of the no-source theme; all five are byte-identical to their previous hashes, so no golden was re-recorded (R-25).

## 2. Resolution

[VERIFIED — source] `StyleTokenResolver.resolve(document: StyleDocument, environment: ColorEnvironment = DefaultColorEnvironment): StyleTokens` (`style/src/main/java/app/omnisonic/style/StyleTokenResolver.kt`) is a pure, total function: the same document and environment always yield structurally equal tokens. Its inputs are a document the loader already merged over its built-in default (D-72) and the decoder already validated (D-68), plus the host-supplied colour environment as a value (§5), so the resolver has no `Context`, no suspension, no I/O and no fallback branch of its own. Out-of-schema input cannot reach it: `StyleDecodeResult.Rejected` carries no document, so only a `Decoded` document exists at this seam.

| Token group | Source in the v1 document |
|---|---|
| `colors` | derived (§5/§6) — `app.colorSource` `system` resolves the host dynamic role set from API 31 and the mode-aware token/default scheme below it; `seed` derives from `app.seedColor` through `app.colorPalette` and `app.colorContrast`; `app.darkMode` selects light/dark/AMOLED independently of the system theme |
| `typography` | base sizes, line heights, weights and letter spacing; the `fonts` role split below is applied to these slots by `TypographyTokens.withFamilies` before the theme consumes them (D-87) |
| `spacing` | base (no v1 field yet) |
| `shapes` | `app.cornerScale` → `CornerScale` (name-for-name); `cover`/`pill` keep the base values |
| `layout` | `pages` → `tokens.library` per list (`ResolvedLibraryLayout`: albums/artists/genres/playlists portrait/landscape columns + spacing, clamped to 1..12 / 0..64 dp; no global grid token, D-121); `nowPlaying.compact.progress.heightDp` → `miniPlayerProgressHeight`; every other layout value stays base |
| `imagery` | base (no v1 field yet) |
| `surfaces` | base (no v1 field yet) |
| `effects` | `app.effects.quality`/`progressiveBlur`/`overlayAlpha`/`legibilityShield`/`artColorFollowing`/`audioReactive`/`tiltParallax`/`tiltParallaxMaxOffsetDp`; `nowPlaying.background` → `BackdropStack` (a `null` background keeps `DefaultBackdropStacks.SUBTLE`) |
| `motion` | base (no v1 field yet) |
| `fonts` | `app.fontFamilies` per role (`null` = platform default); `customFontUris` stays empty (v1 has no custom faces); title/body/nav map to the D-87 platform catalogue and reach text through `TypographyTokens.withFamilies`, unknown refs falling back to the platform default |

[VERIFIED — source/test] Every mapped v1 enum is covered by an exhaustive `when`, so a new enum constant cannot compile without a token decision: `CornerRoundness` → `CornerScale`, `QualityTier` → `EffectsQuality`, `ProgressiveBlur` → `ProgressiveBlurMode`, `BackdropExtent` → `BackdropScope`, `BackdropBlendMode` → `BackdropBlend`, `BackdropColor` → `BackdropColorRole`, `BackdropAnchor` → `BackdropGradientAnchor`, `BackdropBlurExtent` → `BackdropBlurScope`, and every `BackdropLayerKind` payload type → its `BackdropLayerType` (layer params carry through: art scale, blur radius/scope, gradient anchor/colours/art tint, grain density, vignette strength, mesh intensity, plus alpha and blend on every layer).

[INFERRED] `LayoutTokens` carries one grid spacing for both orientations, so `pages.albums.spacingDp.portrait` is the v1 representative value; per-orientation spacing and the per-list pairs (`artists`, `genres`, `songs`, `playlists`) need token fields that arrive with TODO 7b. `app.darkMode` is resolved by §6 since TODO 6b, so every colour field now reaches the palette.

[VERIFIED — test] `StyleTokenResolverTest` (13 cases, both variants) pins: the default profile and every `system` colour-enum combination without a host environment resolving exactly to `DefaultStyleTokens`, while a `seed` document does not; each built-in's expected tokens (Compact List 4/6 columns at 4 dp; Large Cover 2/3 at 12 dp; Tablet Wide 5/8 at 12 dp with `LARGE` corners and the 42 dp extra-large radius; Artwork Player's full-screen album-art → blur (48 dp, full-screen, 0.6) → gradient (`TOP_AND_BOTTOM`, scrim→background) stack); Minimal/Queue keeping base tokens while Artwork differs; determinism across repeated calls and fresh decodes; every corner roundness, quality tier, progressive blur, backdrop colour/blend/anchor/blur-extent/layer-kind and backdrop extent; the albums/compact-progress layout effects with the other lists untokenised; font families and effect flags field by field; and the broken built-in fixture rejected before any document exists. Colour derivation itself is pinned by `ColorSchemeDerivationTest` (§5).

[UNKNOWN] On-device rendering of the resolved tokens — the resolver is JVM-verified only; live repaint belongs to TODO 4d.

[VERIFIED — gate 2026-11-23] `StyleTokenResolverTest` 12/12 in both debug and release; `:style` 74/0/0/0 in both variants; serial `:style:compileDebugKotlin :style:compileReleaseKotlin :style:testDebugUnitTest :style:testReleaseUnitTest :app:assembleDebug` exit 0 (`/tmp/opencode/phase-9-task-4b-gate.log`; XML `/tmp/opencode/phase-9-task-4b-xml-totals.txt`).

### 2.1 Boundaries

- [VERIFIED] TODO 4b adds no UI, no Hilt/DI seam change (TODO 4c), no repaint test (TODO 4d), no loader/resolver/store/converter contract change, no schema v1 widening, no asset change and no Room change. The only production artifact is `StyleTokenResolver.kt`; the only test artifact is `StyleTokenResolverTest.kt`.

## 3. Wiring

[VERIFIED — source] `:style` adds `ObservableStyleTokenSource` — an **additive** `StyleTokenSource` with `val tokenFlow: Flow<StyleTokens>` — and its profile-backed implementation `ProfileStyleTokenSource(activeDocument: Flow<StyleDocument?>, fallback: StyleTokens = DefaultStyleTokens)` (`style/src/main/java/app/omnisonic/style/ProfileStyleTokenSource.kt`, D-79). `tokenFlow` maps each usable document through `StyleTokenResolver.resolve` (D-78), drops `null`, and applies `distinctUntilChanged`: a switch to a different profile emits exactly once, an equal re-resolution emits nothing, and a `null` (a profile the loader could not turn into a document) is skipped so the **last good tokens stay** — the source defines no second fallback rule. The synchronous `tokens()` returns `fallback` for existing readers and for the window before the first emission; `StyleTokenSource` and `OmnisonicTheme`'s default are unchanged, and the flow is consumed by the root theme only (§4).

[VERIFIED — source] `:app` `StyleWiringModule` (SingletonComponent) binds the production chain:

| Seam | Binding |
|---|---|
| `StyleAssetSource` | `AssetManager` over `styles/` — the six raw built-in assets shipped by `:style` (D-77) |
| `StyleRepository` | `File(context.filesDir, StyleRepository.STYLES_DIRECTORY)` + assets + logger (D-71) |
| `StyleProfileResolver` | repository + `DEFAULT_STYLE_ID = "builtin-default"` + logger (D-72/D-105) |
| `StyleProfileStore` | `StyleProfileStore.create(context, …)` over `omnisonic_style` (D-73) |
| `ProfileStyleTokenSource` | `store.activeProfile` mapped: `Resolved` → its document, `Unavailable` → `null` |
| `StyleTokenSource` | the same singleton `ProfileStyleTokenSource` |

- [VERIFIED — source] The `StyleProfileState` → document adapter lives in `:app` because that type belongs to `:core-data`; `:style` therefore keeps its one-way dependency on `:core-model` (plus `kotlinx-coroutines-core` for `Flow`) and gains no persistence or Android-context access.
- [VERIFIED — test] `ProfileStyleTokenSourceTest` (5 cases, both variants) pins: the synchronous fallback leaves `DefaultStyleTokens` for a no-store context; `tokenFlow` emits exactly `StyleTokenResolver.resolve(compact)` for the compact active document; a switch compact → large-cover adds exactly one emission; compact → `null` → compact keeps a single emission and then large-cover adds the second; a `null` start stays silent until the first usable document.
- [VERIFIED — test] `StyleWiringTest` (3 cases, both variants, Robolectric + Hilt) pins the production graph: `StyleTokenSource` resolves to the same singleton `ProfileStyleTokenSource`; a real `switch("builtin-tablet-wide")` makes the flow emit 5/8 columns and `LARGE` corners from the shipped asset; and compact → large-cover yields exactly one new emission with no extra buffered value after a settle window.
- [VERIFIED — D-105] `builtin-default` is the first-run/default profile id (TODO 4R1). It remains a wiring policy value, not schema data; it changes only the starting profile a fresh install resolves, never a document or a token mapping.
- [UNKNOWN] On-device asset loading and APK packaging through `AssetManager` are not exercised here (JVM only); live repaint evidence is in §4.

### 3.1 Boundaries

- [VERIFIED] TODO 4c changes no resolver, loader, store, converter, schema v1, asset or Room contract, and adds no UI. The seam is additive: `DefaultStyleTokenSource` remains for default/no-store readers and no screen was rewritten.
- [VERIFIED — gate 2026-11-23] `ProfileStyleTokenSourceTest` 5/5 and `StyleWiringTest` 3/3 in both variants; `:style` 79/0/0/0, `:app` 174/0/0/0 debug and 44/0/0/0 release; serial gate exit 0 (`/tmp/opencode/phase-9-task-4c-gate.log`; XML `/tmp/opencode/phase-9-task-4c-xml-totals.txt`).

## 4. Repaint

### 4.1 The observing theme

[VERIFIED — source] `:style` gains an additive observing overload `OmnisonicTheme(source: ObservableStyleTokenSource, content)` (`style/src/main/java/app/omnisonic/style/OmnisonicTheme.kt`, D-80). It collects `source.tokenFlow` with `collectAsState(initial = source.tokens())` and then delegates to the existing `OmnisonicTheme(tokens = …)`, so `LocalStyleTokens`, the Material colour-scheme/typography/shapes derivation and every screen read are unchanged. Seeding with the synchronous `tokens()` keeps exactly one fallback rule (D-79) and gives a defined first frame: a start with no usable profile renders `DefaultStyleTokens` until the first document arrives.

[VERIFIED — source] `DefaultStyleTokenSource` now implements `ObservableStyleTokenSource` with `tokenFlow = flowOf(DefaultStyleTokens)`; `StyleTokenSource`, the `OmnisonicTheme { }` default and the `DefaultStyleTokens` value are untouched, so no-store contexts and every existing test stay on the default style. `:app` closes the chain: `StyleWiringModule.observableStyleTokenSource` exposes the same singleton `ProfileStyleTokenSource` as `ObservableStyleTokenSource`, `MainActivity` injects it, and `OmnisonicApp(tokenSource = …)` renders the observing theme.

[VERIFIED — source] A profile switch therefore republishes tokens through D-79's flow and recomposes the existing tree: no `recreate()`, no process restart, no screen reinterprets a style value, and a `null`/rejected profile emits nothing so the last good tokens stay visible.

### 4.2 Repaint evidence

[VERIFIED — test] `StyleRepaintTest` (7 cases, debug variant — compose-rule tests live in `app.omnisonic.shell`, which the release variant excludes) composes the observing theme over a real `ProfileStyleTokenSource` whose documents are decoded from the shipped assets and asserts a visible token-driven value (`Text` carrying the resolved `library.albums` portrait/landscape columns):

| Case | Behaviour pinned |
|---|---|
| `aProfileSwitchRepaintsTheTokenDrivenValue` | compact 4/6 → large-cover 2/3 without touching the composition root |
| `aProfileSwitchRepaintsWithoutRecreatingTheComposition` | the host `Activity` instance and a `remember`ed marker are unchanged across the switch (both collected during composition) |
| `aRejectedProfileLeavesTheVisibleValueUnchanged` | `null` after compact keeps 4/6 |
| `anUnavailableStartShowsTheSourceFallbackUntilTheFirstDocument` | a `null` start shows `DefaultStyleTokens` (3/5), then tablet-wide repaints to 5/8 |
| `switchingBackRepaintsTheEarlierValueAgain` | compact → large → compact repaints 4/6 → 2/3 → 4/6 |
| `everyBuiltInProfileResolvesToItsOwnRepaint` | compact → tablet → large repaints 4/6 → 5/8 → 2/3 |
| `theDefaultThemeStillServesTheDefaultStyle` | the no-source `OmnisonicTheme { }` overload still reads `DefaultStyleTokens` |

[VERIFIED — gate 2026-11-23] `:app:verifyRoborazziDebug --rerun-tasks` exit 0. All five goldens are byte-identical before and after the change — `shell_home_portrait.png` (`806cfaf1…65e6`), `mini_player_bar_visible.png` (`c3d413e2…c786`), `mini_player_bar_hidden.png` (`022fd525…f2da`), `now_playing_portrait.png` (`81f5bc79…6676`), `queue_portrait.png` (`8e7809b9…d2c`); the before/after sha256 lists are `/tmp/opencode/phase-9-task-4d-goldens-before.txt` and `-after.txt`. **Correction (TODO 4R1): this was a no-source claim only.** Every one of those goldens rendered `OmnisonicTheme { }`/`DefaultStyleTokens`, which at the time was *not* the production default (F-01), so the evidence proved the no-source path rather than what a fresh install resolves. TODO 4R1 changes the claim, not the images: the same five tests now render `OmnisonicTheme(source = …)` with the Hilt-resolved production source, and the hashes are still byte-identical (`/tmp/opencode/phase-9-task-4r1-goldens-{before,after}.txt`).

[UNKNOWN] On-device repaint feel, transition smoothness and cold-start ordering of the first emission — JVM compose recomposition is not a device result.

### 4.3 Boundaries

- [VERIFIED] TODO 4d adds no UI, no editor, no dynamic colour or dark-mode derivation (TODO 6), no gesture work (TODO 9), and changes no resolver, loader, store, converter, schema v1, asset or Room contract. The theme is the only consumer seam: `OmnisonicApp` observes the source, screens are untouched, and no screen reinterprets a style value.
- [VERIFIED — gate 2026-11-23] `StyleRepaintTest` 7/7 (debug); `:style` 79/0/0/0 in both variants; `:app` 181/0/0/0 debug and 44/0/0/0 release; serial gate including `:app:verifyRoborazziDebug --rerun-tasks` and `:app:assembleDebug` exit 0 (`/tmp/opencode/phase-9-task-4d-gate.log`; XML `/tmp/opencode/phase-9-task-4d-xml-totals.txt`).

## 5. Colour source (TODO 6a, D-88/D-119)

[VERIFIED — decision] The colour enums were already in schema v1 (D-67): `app.colorSource` (`SYSTEM` default), `app.seedColor` (`#7CC4FF` default), `app.darkMode`, `app.colorPalette` (`TONAL_SPOT` default) and `app.colorContrast` (`STANDARD` default). TODO 6a makes `colorSource`, `seedColor`, `colorPalette` and `colorContrast` real; TODO 6b adds `darkMode` (§6). Nothing about the schema, decoder, writer or built-in assets changed.

[VERIFIED — source] **The environment is an input, never a platform read.** `:style` adds `ColorEnvironment(apiLevel, systemDark, dynamicSchemes)` and `SystemDynamicSchemes(light, dark)` — plain immutable values. `:app` `SystemColorEnvironment` is the only Android reader: `Build.VERSION.SDK_INT`, the `uiMode` night flag, and `Material3.dynamicLightColorScheme`/`dynamicDarkColorScheme` from API 31 (a platform that cannot supply a scheme yields an empty set, not an error), re-read on `ComponentCallbacks2.onConfigurationChanged` and exposed as a distinct `Flow<ColorEnvironment>`. No file under `:style` references `Build`, `Context`, `Configuration` or a dynamic-scheme API; a source-guard test pins that.

[VERIFIED — source] **One resolution, one flow.** `ColorSchemeDerivation.resolve(app, environment)` is pure and total: `system` returns the supplied light/dark dynamic role set from API 31 and `DefaultStyleTokens.colors` below that floor (or when none was supplied) — the deterministic Q11 fallback; `seed` parses `app.seedColor` with `ColorSeed` and derives `SchemeTonalSpot`/`SchemeNeutral`/`SchemeVibrant`/`SchemeExpressive`/`SchemeRainbow`/`SchemeFruitSalad`/`SchemeMonochrome`/`SchemeFidelity`/`SchemeContent` for `app.colorPalette`, with `app.colorContrast` → contrast level `0.0`/`0.5`/`1.0` and the requested mode (§6) selecting the light or dark role set. The derived scheme maps every Material role onto `ColorTokens`; the five app-only roles are derived from one role each (`coverPlaceholder` ← `surfaceContainerHigh`, `onCoverPlaceholder` ← `onSurfaceVariant`, `progressTrack` ← `surfaceContainerHighest`, `progressActive` ← `primary`, `nowPlayingBackground` ← `surfaceContainerLow`, `selectedIndicator` ← `primary`, `accentOverrides` empty), so a resolved palette is never partly scheme and partly base. The same `ColorTokens` feeds `LocalStyleTokens` and `MaterialTheme.colorScheme`, so direct `tokens.colors` readers and Material components see one scheme.

[VERIFIED — source] `ProfileStyleTokenSource(activeDocument, environment, fallback)` combines both inputs **before** resolution and keeps the single `distinctUntilChanged`, so an environment-only change that resolves equal tokens emits nothing, while a real light/dark or seed change repaints live exactly once. `:app` `StyleWiringModule` binds the environment flow into the one production source; `OmnisonicApp` and every screen are unchanged.

[VERIFIED — source] **The Colour card** (`docs/omnisonic/style/style-editor.md` §9) writes only the four document fields through the 5a0 `commitEdit` seam. The seed picker is the Q12 answer: a fixed swatch row plus a hex field that accepts exactly the decoder's `#RRGGBB`/`#AARRGGBB` grammar through the same `ColorSeed` parser. An invalid value is refused path-qualified at `app.seedColor` as a typed `REJECTED` failure with no write and no Undo entry; the field is the only free-entry path and the screen holds no colour override. There is deliberately no `artColorFollowing` control (D-88/D-101/F-11).

[VERIFIED — decision/golden] Following the phone by default is a visible change: 4 of the 5 production-source goldens now differ in colour only (layout, text, sizes and icons identical) because Robolectric's system mode is light while the old static palette was dark. Explicit user approval was obtained (R-25), the goldens were re-recorded, and `:app:verifyRoborazziDebug` is green with the new hashes (`shell_home=ee32ba73…`, `now_playing=c347d8a9…`, `queue=b1f80116…`, `mini_player_visible=45e39e4d…`; `mini_player_hidden` unchanged at `022fd525…`). §4's earlier byte-identical claim describes the pre-6a baseline and is superseded for colour, not for geometry.

[VERIFIED — test] `ColorSchemeDerivationTest` (10 cases, both variants) pins: every palette × contrast in light and dark against the pinned library scheme and the app-only role derivations; determinism; tonal-spot parity with the library; the API-31 light/dark dynamic choice; the below-API-31 and no-scheme deterministic fallbacks; the seed grammar; that a seed never resolves to the untouched base palette; direct-token vs Material role parity; and the no-Android-in-`:style` source guard. `ProfileStyleTokenSourceTest` adds an environment-only change emitting exactly once per effective change and a live seed repaint. `StyleWiringTest` pins the fresh install as every non-colour group unchanged plus the environment-resolved role set.

[VERIFIED — records] **Gate.** The TODO 6a serial command ran exit 0 in 3m26s (`/tmp/opencode/phase-9-task-6a-gate.log`; XML `/tmp/opencode/phase-9-task-6a-xml-totals.txt`): `:style` 132/0/0/0 both (was 120), `:feature-settings` 172/0/0/0 both (was 168), `:app` 220/0/0/0 debug (count unchanged; two tests updated) / 45/0/0/0 release, `:app:assembleDebug` green. 16 new tests (target ≥ 8), none skipped or weakened. Banned-name scan exit 0 over 99 paths; the D-76 five-path `key_allowlist` stayed byte-unchanged. Device colour rendering, wallpaper schemes and light/dark transitions remain `[UNKNOWN device]`.

## 6. Dark mode (TODO 6b, D-13/D-67)

[VERIFIED — decision] `app.darkMode` was already in schema v1 (D-67) with four values and default `SYSTEM` (`style-schema.md` §1.2). TODO 6b makes it real without changing the schema, decoder, writer or any built-in asset — all seven ship `"darkMode": "SYSTEM"`. The Colour card still exposes no mode control (`style-editor.md` §9): 6b is model/derivation only and no screen reads a mode enum.

[VERIFIED — source] **Resolution.** `ColorSchemeDerivation.resolve(app, environment)` resolves the requested light/dark first, independently of `app.colorSource`, then derives the palette in that mode:

| `app.darkMode` | Requested scheme | Consults the host? |
|---|---|---|
| `SYSTEM` | `environment.systemDark` | yes — the only value that does |
| `LIGHT` | light | no |
| `DARK` | dark | no |
| `BLACK` | dark, then the AMOLED surface set | no |

- `seed` derives the requested light/dark role set from `app.seedColor` × `app.colorPalette` × `app.colorContrast` exactly as §5.
- `system` from API 31 uses the supplied `SystemDynamicSchemes` light or dark set for the requested mode.
- `system` below API 31 (or with no supplied set) is deterministic and mode-aware: `DefaultStyleTokens.colors` for dark, and the pinned library's default-seed `TONAL_SPOT`/`STANDARD` light scheme for light. Any supplied dynamic set is ignored below the floor. This is the API-floor behaviour the task owns; it supersedes 6a's mode-blind `DefaultStyleTokens.colors` fallback.

[VERIFIED — source] **The AMOLED surface set (`BLACK`).** `black` is the dark scheme with the base surfaces flattened to `#000000`: `background`, `surface`, `surfaceDim`, `surfaceContainerLowest`, `surfaceContainerLow`, `nowPlayingBackground`. Everything else keeps the dark scheme — `surfaceContainer`/`High`/`Highest`, `surfaceVariant`, `surfaceBright`, every `on*` role, `coverPlaceholder`/`onCoverPlaceholder`, `progressTrack`, the inverse roles and `scrim`. The six flattened roles are the only difference from `DARK`, so elevation still reads, the cover placeholder and progress track remain visible, the legibility shield still has a surface, and the style's own seed/palette/contrast still paint. There is no second AMOLED palette and no second scheme path.

[VERIFIED — source/test] **Scheme metadata and the real light path.** `ColorTokens.isDark` (default `true`) is the resolved metadata. `DynamicScheme.toColorTokens()` carries the pinned library's `isDark`; `ColorScheme.toColorTokens(dark)` takes the caller's mode because a Material `ColorScheme` has no light/dark marker. `OmnisonicTheme.toColorScheme()` chooses `lightColorScheme()` or `darkColorScheme()` from `isDark` and then copies every role, so a light role set is never fed through `darkColorScheme`. Direct `tokens.colors` readers and Material components still see one scheme.

[VERIFIED — source/test] **Live repaint.** `ProfileStyleTokenSource` already combines the active document and the environment before resolution and keeps the single `distinctUntilChanged`; a `darkMode` switch or an environment-only system change therefore repaints exactly once per effective change. An explicit mode ignores system changes that resolve the same tokens, and re-selecting the same mode emits nothing.

[VERIFIED — test] `ColorSchemeDerivationTest` (17 cases, both variants) adds: each mode's role set and `isDark` metadata; a real light scheme (light background/surface, dark on-colours) plus a source pin that the theme selects the builder from `isDark`; the six-role AMOLED set with the elevated/text roles unchanged; explicit modes independent of the system theme; the API 29/30/31 matrix for the `system` source; supplied-`ColorScheme` metadata; and a guard that no `:feature-settings`, `:feature-library` or `:app` source file reads a mode enum. `ProfileStyleTokenSourceTest` (9 cases) adds a live dark-mode switch and SYSTEM-follows-environment/explicit-ignores-it. `StyleTokenResolverTest` (14 cases) adds that the mode reaches `colors` only.

[VERIFIED — records] **Gate.** The TODO 6b serial command exited 0 in 2m13s (`/tmp/opencode/phase-9-task-6b-gate.log`; XML `/tmp/opencode/phase-9-task-6b-xml-totals.txt`): `:style` 142/0/0/0 both (was 132), `:feature-settings` 172/0/0/0 both (unchanged), `:app` 220/0/0/0 debug plus a separate `:app:testReleaseUnitTest` 45/0/0/0 release (counts unchanged), `:app:assembleDebug` green. 10 new tests (target ≥ 7), none skipped or weakened. `:app:verifyRoborazziDebug --rerun-tasks` exit 0 with all five goldens unchanged and no re-record (R-25). Banned-name scan exit 0; the D-76 five-path `key_allowlist` stayed byte-unchanged. AMOLED rendering, wallpaper schemes and light/dark transition feel remain `[UNKNOWN device]`.

## 7. Contrast (TODO 6c, D-13/D-101)

[VERIFIED — decision] D-13 already fixed the policy: the auto legibility shield raises the scrim until
rendered text passes its contrast floor, and effects are never load-bearing for legibility (a degraded or
absent effect leaves the base surfaces plus the manual scrim and the shield in place). TODO 6c adds no new
policy, no second shield and no second scheme path; it is a regression child that proves the existing
policy across every colour-source/dark-mode combination and through the shield's real consumer.

[VERIFIED — source] **One consumer wiring.** The shield's inputs were computed inline in the composable
`BackdropSurface`; TODO 6c moves that calculation into one production seam in `:style`:
`BackdropStack.renderPlan(colors, effects, apiLevel, artColor, hasArtBitmap)`. It derives the backdrop
luminance from the extracted art colour (or `surfaceContainer` for the documented placeholder) and the
text luminance from the resolved `onBackground` role, and feeds the style's `app.effects.overlayAlpha` as
the manual floor and `app.effects.legibilityShield` as the master switch, then delegates to the existing
`renderPlan(quality, apiLevel, luminances…)`. `BackdropSurface` is still the only surface and now calls
that overload, so the screen and its regression tests cannot disagree about what the shield sees.
`LegibilityShield.scrimAlpha` remains the one pure helper (pinned by `StyleTokensTest`), and the helper is
never tested in place of the consumer.

[VERIFIED — source] **The recorded floor and its scope.** The minimum is 4.5:1
(`LegibilityShield.MIN_CONTRAST_RATIO`) against the composited backdrop. Only art-bearing stacks get a
scrim: the art-free default `SUBTLE` stack resolves a zero scrim in all four dark modes, which is what
keeps the default look unchanged. A dark text role on a dark backdrop cannot be rescued by darkening and
passes the manual floor through; unreachable targets clamp to a full scrim. The contract has no device
claim — compositing on real hardware, AMOLED panel behaviour and wallpaper-derived schemes stay
`[UNKNOWN device]`.

[VERIFIED — test] **The matrix and its reader paths.** `ContrastRegressionTest` (4 cases, both `:style`
variant) pins:

| Case | Behaviour pinned |
|---|---|
| `textRolesMeetTheContrastFloorInAllFourDarkModes` | 17 text/surface pairs (`onBackground`/`background`, the `onSurface` and `onSurfaceVariant` container pairs, every `on*` container pair, inverse and cover-placeholder) pass 4.5:1 for `SYSTEM`, `LIGHT`, `DARK` and `BLACK` |
| `theProductionConsumerRaisedScrimCompositesToTheMinimumContrast` | the token-fed consumer overload raises the scrim above the manual floor for a low-contrast art colour in `DARK` and `BLACK`, the analytic composite reaches 4.5:1, and disabling the style's shield returns exactly the manual floor |
| `theArtFreeDefaultStackKeepsAZeroScrimInEveryDarkMode` | the default stack keeps a zero scrim and keeps painting in all four modes |
| `everyColourSourceByDarkModeCombinationIsVisitedOnceAndBothReaderPathsPass` | `SYSTEM`/`SEED` × four modes, each combination visited exactly once (8 keys), every pair ≥ 4.5:1 both as a direct `tokens.colors` read and through `tokens.colors.toColorScheme()`, with equal ratios so the two reader paths cannot drift |

`BackdropSurfaceRenderTest` (now 7 cases, both `:feature-library` variants) adds
`theProductionConsumerRaisesTheScrimAndThePaintedPixelMeetsTheTextContrast`: the plan is the consumer
overload, the pixels come from the production base/paint/scrim draw path, the painted pixel is darker than
the manual-floor render, and the painted pixel's contrast against the resolved `onBackground` role meets
4.5:1 in `DARK` and `BLACK`.

[VERIFIED — test] **Live repaint.** `ContrastRepaintTest` (2 cases, `:app` debug only — compose-rule tests
live in `app.omnisonic.shell`, which the release variant excludes) switches the colour source on the real
Colour-card path and the dark mode on the same production document flow (no dark-mode control ships, §6).
Each switch publishes exactly one new token emission, the token-driven probe text changes in place, a
document change that resolves equal tokens publishes nothing, and one host `Activity` plus one remembered
marker survive — no recreation. This complements §6's flow-level exactly-once pin rather than repeating it.

[VERIFIED — records] **Gate.** The exact TODO 6c serial command exited 0 in 1m20s (`/tmp/opencode/phase-9-task-6c-gate.log`; XML `/tmp/opencode/phase-9-task-6c-xml-totals.txt`): `:style` **146/0/0/0** both (was 142, +4), `:app` **222/0/0/0** debug (was 220, +2), `:app:assembleDebug` green. `:feature-library` is not in the task command, so it ran separately: **174/0/0/0** both (was 173, +1) (`/tmp/opencode/phase-9-task-6c-feature-library.log`). 7 new tests (target ≥ 5), none skipped or weakened. Because the consumer refactor must not move pixels, `:app:verifyRoborazziDebug --rerun-tasks` exited 0 and all five golden hashes were byte-identical with no re-record (R-25; `/tmp/opencode/phase-9-task-6c-goldens-{before,after}.txt`). Banned-name scan exit 0 over every touched source/test path; the D-76 five-path `key_allowlist` stayed byte-unchanged (`6c763c57…`). No schema key/version/migration, Room v3, DataStore, playback, asset or editor change; `:feature-settings` untouched; device visual behaviour remains `[UNKNOWN device]`.
