# Style editor — `style-editor.md`

Purpose: pin the editor's session contract — which commands a session issues, how it tracks the document it is editing, what it does when the target moved, and how import/restore differ — as established by the shared mutation boundary. Sections 3–4 record the TODO 5a hub and navigation; later children (5b/5c/5d/5e/5f) add their sections here, they do not replace the contract below.

How derived: own design for Phase 9 TODO 5a0 (`.agents/plans/phase-9-tasks.md` TODO 5a0), constrained by D-82 (derivation metadata), D-83 (identity collision), D-85/D-86 (restore validation and activation), D-103 (reset levels), the review findings F-07/F-26 and the already-implemented loader contracts D-71/D-72/D-73. It introduces no second validator, decoder or persistence store: every command runs through `StyleMutationCoordinator` over `StyleRepository`, `StyleProfileStore`, `StyleMerger` and `StyleDerivationStore`.

Confidence: `[VERIFIED]` against the coordinator source and `StyleMutationCoordinatorTest` (23 cases, both `:core-data` variants) for revision checks, serialization, derivation metadata, collision handling, typed failures and restarts. `[VERIFIED]` for the §3/§4 hub and navigation against `StyleEditorRouteTest` (12 compose-graph cases, debug) and `StyleEditorViewModelTest` (3 cases, both `:feature-settings` variants), serial gate `/tmp/opencode/phase-9-task-5a-gate.log`. `[VERIFIED]` for the §1.5 built-in auto-copy against `StyleEditorCommandsTest` (9 cases, both `:feature-settings` variants), serial gate `/tmp/opencode/phase-9-task-5b-wp01-gate.log` (2026-11-24). `[VERIFIED]` for the §6 Styles list/pick/preview against `StyleEditorStylesViewModelTest` (6 cases, both `:feature-settings` variants) and three `:app` route cases, serial gate `/tmp/opencode/phase-9-task-5b-wp02-gate.log` (2026-11-24). `[VERIFIED]` for the §7 duplicate/rename contract against `StyleEditorCommandsTest` (15 cases at WP03), `StyleEditorStylesViewModelTest` (11 cases) and four `:app` route cases, serial gate `/tmp/opencode/phase-9-task-5b-wp03-gate.log` (2026-11-24). `[VERIFIED]` for the whole §1.5–§8 lifecycle contract against the TODO 5b aggregate acceptance (WP05): `StyleEditorCommandsTest` 16 and `StyleEditorStylesViewModelTest` 17 cases in both `:feature-settings` variants, `StyleMutationCoordinatorTest` 31 and `StyleRepositoryTest` 26 in both `:core-data` variants, `StyleEditorRouteTest` 19 and `StyleRepaintTest` 7 in `:app` debug, serial gate `/tmp/opencode/phase-9-task-5b-wp05-gate.log` (2026-11-24). `[VERIFIED]` for §9 Appearance against `StyleFontCatalogTest` (4) and `StyleEditorAppearanceViewModelTest` (7) in both variants plus two `:app` route cases, serial gate `/tmp/opencode/phase-9-task-5c-gate.log` (exit 0; `:style` 86, `:feature-settings` 119, `:app` 203 debug / 45 release, all 0/0/0; banned-name scan exit 0, D-76 allowlist byte-unchanged, 2026-11-24). `[UNKNOWN]` for every on-device behavior and for the editor's feel.

Date: 2026-11-24

Links: `style-loader.md` (§1 Storage, §2 Merge, §4 Active profile, §6 Mutation and ordering), `style-schema.md` (§6 Normalized form), `style-profiles.md` (§tokens), `decisions.md` D-65/D-81/D-87/D-88/D-100/D-103/D-105/D-108/D-109/D-114/D-117; `.agents/plans/phase-9-tasks.md` TODO 5a0/TODO 5a/TODO 5c.

---

## 1. Session core

[VERIFIED — source] An editing session holds the style id it opened and the `StyleRevision` of the document it last observed. Every write it issues carries that revision. There is no editor-owned file I/O, no second copy of the document on disk and no editor-side merge: a field edit is a `transform` and the coordinator applies it to the document it reads inside its lock.

| Session action | Command | Notes |
|---|---|---|
| Open an existing user style | `update(id, revision, transform)` per committed change | the transform receives the latest committed document, not a snapshot |
| Start editing a built-in | auto-copy, then `update` the copy (§1.5) | persists and activates a pristine fresh-id copy whose D-82 base is the built-in, clears session history, then applies one `update`; the asset is never rewritten or silently shadowed |
| Save a new style | `create(document, baseId)` | refuses an occupied id; the derivation entry is recorded with the write |
| Rename | `rename(id, revision, name)` | name only; identity is the id |
| Reset | `reset(id, revision, scope)` | field, section or all from the derived base; an unknown path is refused |
| Delete | `delete(id)` | the store clears the active pointer when the deleted style was active |
| Apply live | `switch(id)` | the store validates the candidate before writing the pointer; a pointer failure is `Failed` |
| Import | `importWrite(document, baseId)` | collision policy below; never activates |
| Restore | `restoreWrite(document, baseId, activate)` | called after the caller's data restore; activation failure is reported as saved inactive |

### 1.1 The target moved

[VERIFIED — source/test] The editor's revision is the only authority on what it is editing. An external write, delete or restore changes the committed revision; the next command returns `StyleMutationResult.StaleStyle` and leaves the file untouched. The session must then reload the document (or keep editing a detached copy and say so) — it must never retry the same transform against the newer document as if nothing happened, because that is how a queued edit lands on a restore the user did not intend to overwrite. A `NotFound` after a delete ends the session for that id.

### 1.2 Applied, undoable, failed

[VERIFIED — source] Only `Saved`, `Deleted` and `Switched` mean the change landed. `Partial` means the style file was committed but a companion step was not: the session shows the real state (for example "saved, not activated") and may treat the document write as applied, never as fully undone. `Failed`, `Rejected`, `StaleStyle` and `NotFound` change nothing and must not advance any Undo stack. Undo remains session-only (TODO 5d); it is not persistence and does not survive process death. [VERIFIED — source/test, D-113] `Failed` also covers the delete-time pointer **read** failure: the coordinator snapshots the active id before deleting and, when the pointer cannot be read, aborts before any file or derivation deletion — no `Deleted`, no Undo entry, no temp file. A pointer **write** failure after the file is gone stays `Partial` (D-108); ordinary observation of the pointer keeps its default fallback.

### 1.3 Derivation and reset base

[VERIFIED — source] A copied or imported style records the built-in it derives from in `StyleDerivationStore` (D-82). `reset` and a later `duplicate` read that entry; a missing entry logs one warning and uses the default built-in explicitly. This is what keeps reset-all honest after a restart instead of silently restoring the wrong built-in.

### 1.4 Import and restore identity

[VERIFIED — source/test] Both commands run through the same lock and the same D-83 policy: a free id is preserved (so export → import → export stays byte-equal), an identical normalized document is a no-op, a different document on an occupied id — including a built-in id — is saved under a fresh id with a derivation entry. Neither command activates by itself; restore activates only when asked, after the caller's data restore has succeeded, and reports a pointer failure truthfully. [VERIFIED — source/test, D-37] The conversion report and the SAF import/export/share flow shipped with TODO 5e. The production Backup/Restore picker and preview/mode UI remain deferred by D-37 (`decisions.md`); the core-data backup/restore engine is implemented and covered by its own tests, but it has no production caller yet.

### 1.5 First edit of a built-in: auto-copy (TODO 5b WP01, D-116 Q6)

[VERIFIED — source/test] A built-in id is refused by every mutating command, so the editor does not ask the user to duplicate first. The first committed edit of a built-in goes through `StyleEditorCommands.commitEdit` (`:feature-settings`): it checks the target revision against the built-in document, generates a unique app-side name (`StyleCopyNaming`, Q8), persists and activates a pristine fresh-id copy whose D-82 derivation base is that built-in through one `create(..., activate = true)`, then clears the route session's Undo history and applies the mutation as one `update` on the copy. The first edit is therefore the first undoable command and Undo never crosses the switch; the built-in asset is never written and no `<built-in id>.json` shadow appears. A duplicate name is resolved app-side (base name plus ` copy`, then ` copy 2`, ` copy 3`, compared case-insensitively), never by asking the user. Concurrent first edits of the same built-in are serialized by a `copyMutex` in `StyleEditorCommands`: the first edit creates and activates the copy and records it in the session, the second retargets to that session-owned copy at its fresh stored revision and applies its own field, so exactly one copy exists holding both fields and two Undo entries are recorded; racing app-side copy-name collisions retry with a bounded attempt count. [VERIFIED — source/test, 2026-11-27] That mutex covers the **whole** handoff, not just the copy creation: an edit that arrives after the session mapping is recorded but while the copy is still pristine waits on the same gate, then resolves the copy's committed revision through the session before its own `update`. It therefore cannot carry the pristine revision into the coordinator and refuse itself as `StaleStyle`; the one copy holds both fields and two Undo entries are recorded. There is no blanket stale retry — a revision an external write moved is still `StaleStyle` — and the built-in asset stays byte-unchanged.

[VERIFIED — test] Failures keep the coordinator's typed meaning. A copy write failure is `Failed` with nothing written, no pointer change, no derivation entry and no Undo entry. A switch failure is `Partial` (saved inactive, carrying the committed copy and its revision); the mutation is not applied and not retried, and the pointer write is attempted once. An `update` failure after a successful switch leaves the active pristine copy and records no Undo entry. For an already-custom target the seam issues exactly one `update` and no copy. The session keeps only a count (`record()`/`clear()`); no persistent Undo and no new Undo UI are added here.

## 2. Boundaries

- [VERIFIED] TODO 5a0 adds no Compose, route, string or navigation change; no import/backup UI; no undo-stack UI; no schema or `schemaVersion` change; no Room, asset or DataStore recreation (the existing store instance is injected); no failure of a built-in asset ever rewritten.
- [VERIFIED — source] The coordinator reuses the existing validation, decode, merge and store contracts. It adds one public seam per operation and one metadata file outside `styles/`; it does not add a second parser, a second active pointer or a second fallback rule.
- [VERIFIED — source/test] TODO 5b WP01 adds the committed-edit seam (`StyleEditorCommands`), the count-only session history hooks and the public `styleRevisionOf` helper in `:core-data`; it adds no Styles screen (WP02), no duplicate/rename/delete command (WP03/WP04), no damaged-style model, no import and no coordinator contract or mutex change.
- [VERIFIED — source/test] TODO 5b WP03 adds the duplicate and rename commands on that seam plus their Styles affordances, and one read-only `derivationBaseFor(id)` accessor in `:core-data` so the copy's D-82 base is not restated; it adds no delete, confirm or delete-active fallback, no damaged-entry model, no raw export or recovery command (WP04), no import and no mutex, result, revision or active-pointer change.
- [UNKNOWN] Editor feel, stale-target UX copy and rotation/process-death behavior are TODO 5d's and are JVM-only here.

## 3. Hub (TODO 5a, D-65/D-114)

[VERIFIED — source/test] The editor opens from the Settings "Style editor" row (the 4R1 F-05 repair, D-105, retained) to the `styleEditor` route. The hub shows the active style — its name from `StyleProfileStore.activeProfile` and a small preview swatch whose shape/colour come from the live `ObservableStyleTokenSource.tokenFlow`, so the preview repaints with the store exactly like the app theme — followed by one row per area in the stable order **Styles, Appearance, Home, Library, Navigation, Now playing, Import/export, Advanced** (`StyleEditorArea`). Navigation is the schema-v3 navigation hub area (D-125). Each row is a `Role.Button` with an "Open <area>" content description.

The editor ViewModel is scoped to the outer `styleEditor` back stack entry (`defaultStyleEditorViewModel` resolves `getBackStackEntry(ShellRoutes.STYLE_EDITOR)`), so the hub and every nested area sub-screen share one session; a direct deep link to an area route falls back to its own entry. Styles opens the real list and pick screen since TODO 5b WP02 (§6). Areas whose owning child is later (Appearance 5c, Import/export 5e, Advanced 5f, and the Home/Library/Now-playing controls of 7c/8f2) show a labelled "Not included in this build yet." placeholder — never a control claimed as complete. The "Applied · Undo" affordance renders only while the route-scoped `StyleEditorSession` holds an undo entry; nothing in 5a pushes entries, so it stays hidden — the editor never offers an undo it cannot perform (the stack itself is TODO 5d).

## 4. Navigation (TODO 5a, D-114 back chain, D-100/D-109 preview)

[VERIFIED — source/test] The back chain is the D-114 Q1 nested editor stack: **Settings → hub → area sub-screen**, routes `settings` → `styleEditor` → `styleEditor/{area}`. Back pops one level at a time; backing out keeps applied changes (Q4), and leaving the outer `styleEditor` route is what drops the session Undo (TODO 5d). Sub-screens save each committed change immediately through the 5a0 coordinator — no Done/Cancel pair, and no "unsaved"/"Previewing"/"saves as you change" copy anywhere (Q5, Q4).

The RQ-20 preview action exists only where a real screen exists, and never uses normal tab selection (a `popUpTo(startDestination)` tab tap would pop the editor off the stack):

- **Home / Library** — `styleEditorPreview/{area}`, a dedicated non-destructive route hosting the real Home/Library content on top of the editor; the `styleEditor` route and the route-scoped session stay in the back stack, and Back returns to the same area sub-screen (D-109).
- **Now playing** — `PlayerSheetState.openNowPlaying()` over the underlying editor route: the hosted sheet opens above `styleEditor/{area}`, the sheet owns Back, and Back closes the sheet to the same editor position with playback and Undo state unchanged (D-100/D-109).

## 5. Boundaries of TODO 5a

- [VERIFIED — source/test] 5a adds no rendering logic, no second preview surface, no lifecycle commands (5b), no reset/undo engine (5d), no import (5e) and no full copy pass (5f); no `:core-data` change (5a0's coordinator/store are injected as-is); no schema, Room, asset or DataStore change; no golden was re-recorded and none is claimed (the 5a gate does not run `verifyRoborazziDebug`).
- [VERIFIED] Clean-room holds: banned-name and D-76 key-class scan over every touched file is clean, the naming diff against the reference key index shows no new public name/string/JSON key, and the five-path allowlist is byte-unchanged.
- [UNKNOWN device] Editor layout, TalkBack order and repaint feel on a real device were not run; JVM Robolectric compose tests are not feel evidence.

## 6. Styles (TODO 5b WP02, D-116 Q9)

[VERIFIED — source] The Styles area (`styleEditor/styles`) is the real list instead of the 5a placeholder. Its state is read-only: entries come from `StyleRepository.list()` in repository order (built-ins first in asset-name order, then user files in file-name order), each with its id and name; the applied style is the resolved active profile's document id and name; and the state carries exactly one preview token set from the live `ObservableStyleTokenSource.tokenFlow` — never one per row. `repository.changes` re-lists after a write or delete (for example the §1.5 auto-copy), so the list needs no manual refresh. The screen writes nothing directly; the only mutation is a pick, which calls `StyleMutationCoordinator.switch(id)`.

[VERIFIED — test] Every valid entry renders once as a labelled `Role.Button` row — "Apply <name>" or, for the applied style, "Apply <name>, currently active" — and the active row is the only one marked: a visible "Active" label, a check icon and the `selected` semantics. Exactly one preview card names the active style and reads the single preview token set. A successful pick repaints the card and the app theme through the existing profile flow with no restart and no manual refresh. A refused candidate (`Rejected`) or a pointer write failure (`Failed`) is kept as a typed `StyleEditorSwitchFailure`; the screen shows "Could not apply <name>." with the coordinator's own detail and "The active style did not change.", and the marker and preview stay on the style the store still applies. A pick in flight is guarded, so a row cannot queue a second switch.

[VERIFIED — source/test] Duplicate is offered on every row, rename and delete only on user-style rows (§7, §8); a damaged user file renders as its own "Needs attention" row with only the safe recovery actions (§8); import is absent (5e). The route keeps the D-114 back chain (Settings → hub → Styles) and the route-scoped session; the shared `StyleEditorViewModel` also injects the repository and the 5a0 coordinator. Damaged files stay out of this list because `StyleRepository.list()` already surfaces only decodable styles; the sealed valid/damaged entry model and the recovery commands are WP04.

## 7. Lifecycle commands (TODO 5b WP03, D-116 Q7/Q8)

[VERIFIED — source] Duplicate and rename are commands on the committed seam (`StyleEditorCommands`, `:feature-settings`), issued by `StyleEditorViewModel` and rendered by the Styles screen. The screen performs no repository write; every mutation still runs through the one 5a0 coordinator, the one mutex and the one set of typed results, and the list re-lists through `repository.changes`.

**Duplicate (Q7).** [VERIFIED — source/test] `StyleEditorCommands.duplicate(id)` reads the source whether it is a built-in or a user style, asks the coordinator for the source's D-82 derivation base through the read-only `derivationBaseFor(id)` (a built-in is its own base, a user style uses its recorded entry, an absent entry falls back to the default built-in with one warning — one rule, shared with `duplicate`), merges the source's migrated text over that base with `StyleMerger.merge` (D-72) so the copy is the full resolved document, names it with `StyleCopyNaming.nameFor(sourceName, repository.list() names)` (Q8), allocates a fresh id and issues exactly one `create(..., derivationBaseId = base, activate = false)`. It does not switch: the active style, the single active marker and the one preview card stay where they were, and no modified time is added to `StyleSummary`. The coordinator's result is returned unchanged, so `Saved` carries the fresh id, revision and base, and `Failed`/`Rejected`/`Partial`/`StaleStyle` keep their meaning. A duplicate write failure adds no style and no derivation entry.

**Rename (Q8).** [VERIFIED — source/test] Only user rows offer the affordance; a built-in row has none, and the command layer still proves the refusal because the coordinator's existing built-in rule rejects any rename of a built-in id (the command does not pre-empt it with a second rule). For a user style the command trims the draft, refuses a blank name and a name that equals another style's name case-insensitively (`repository.list()` excluding the style itself) with a typed `Rejected` carrying a `name` issue and never silently disambiguates; otherwise it issues exactly one `coordinator.rename(id, revision observed when the dialog is confirmed, name)`. Identity is the id, the derivation entry is untouched, no modified time is added and `StyleSummary` keeps its fields. The dialog is seeded with the current name, stays open on a refusal with the coordinator's detail and "The name did not change.", and closes only when the rename committed. Name uniqueness itself is enforced at the coordinator boundary (`style-loader.md` §6.5, D-116 Q8), not by the dialog. The active marker and preview follow the renamed style because they read the resolved profile, not a row copy.

[VERIFIED — test] The screen keeps the WP02 contract: one active marker (`selected` plus the visible "Active" label), one preview card, pick is still the only switch, and every new action is a labelled `Role.Button` with a content description ("Duplicate <name>", "Rename <name>"). A failed duplicate shows "Could not duplicate <name>." with the coordinator's detail and states that no style was added and the active style did not change; a **partial** duplicate (the copy file committed but the derivation metadata did not) says so truthfully — "A copy was saved but is not active. The active style did not change." — never "no style was added".

## 8. Delete, damaged files and recovery (TODO 5b WP04, D-97/F-41)

[VERIFIED — source] **Delete.** A user style gets a Delete affordance on its row; a built-in row never does, and both the ViewModel (`beginDelete`) and the coordinator refuse a built-in id. Delete is confirm-and-permanent: the dialog names the style, says "This permanently deletes the style file. It cannot be recovered from the app.", offers "Delete style"/"Keep style", and only the confirm issues exactly one `StyleMutationCoordinator.delete(id)`. There is no trash store, no second write path and no Undo entry (Undo is 5d, and `StyleEditorCommandsTest` proves the session count does not change across a delete); the coordinator's typed result is returned unchanged, so a `Failed`/`Partial`/`Rejected` keeps the dialog open with its own detail and never looks applied. Deleting the active style clears the pointer, the existing resolver falls back to the resolved default, and the single preview card names that default with "The deleted style was the active one, so the default style is now in use." — the fallback never looks like an ordinary editable selection. Ownership for that notice is carried by the deletion itself, not by a separate pointer read: the coordinator snapshots the active id **inside its mutex** and reports it as `Deleted.wasActive` / `Partial.wasActive`, and the ViewModel derives the deleted-selection notice only from that flag. A pointer read taken before or after the command can disagree with the mutation when the pointer moves in between, so neither is used. The flag also covers a damaged active style and a user style that shadows a built-in id (the user file is what "active" refers to, the built-in asset is not involved). If the file is deleted but the pointer write fails, the result is a truthful `Partial`: the typed failure stays visible ("the style file was deleted but the active style did not change"), `Partial.fileRemoved` is true (decided inside the coordinator by `StyleRepository.userFileExists(id)` — a user-file-only existence check, so the built-in under the same id can never make a deleted file look present), the deleted-selection notice still shows when the style was active, and the session's Undo stack is cleared — never a silent success. [VERIFIED — source/test, 2026-11-27] The same deletion truth survives a file that was already gone: when the repository reports `NotFound` but the deletion-time snapshot named the style, the pointer clear and derivation clear this command performed complete the deletion and it reports `Deleted(wasActive = true)`. So the deleted-selection notice, the session/Undo clear, the pointer fallback to the default and the closure of the confirmation are identical to a file the command removed — no stale `NotFound` failure is left in the dialog. An **inactive** missing style still returns ordinary `NotFound` (no notice, no session reset, the other active style untouched), and a derivation-cleanup failure keeps truthful `Partial(fileRemoved = true, wasActive = …)` with the companion failure visible instead of `Deleted`.

[VERIFIED — source/test] **Damaged entries.** `StyleRepository.listing()` is the additive read surface next to the unchanged `list()`/`read()`: it returns a sealed `StyleListEntry` where a user file that cannot be read, cannot be decoded or declares another id is a `Damaged(id, path, detail, modifiedAt)` row instead of being skipped. It runs the same text → migrator → decoder path as `list()` — no second decoder or validator — keeps `list()`'s order and rules (first duplicate id wins, a user file shadows the built-in of the same id, a damaged built-in asset stays the D-106 skip with one warning), and carries the file's last modified time (`null` when the file system reports none, and always `null` for a built-in). `detail` is path-qualified: the absolute file path plus the failing JSON path and message. A damaged row is never pickable — the ViewModel refuses the pick before the coordinator — and shows "Needs attention", the detail and only three actions: export raw file, reset to default, delete.

[VERIFIED — source/test] **Recovery commands.** All three live on the same coordinator, under the same one mutex and with the same typed results, and `delete` now shares one private `removeStyleFile` with the recovery delete (pointer snapshot → store delete with the D-113 pre-deletion snapshot → derivation clear), so there is no second pointer, fallback or write path:

- `exportRaw(id)` returns `StyleRawResult` with the exact stored bytes via `StyleRepository.readRaw(id)` — `File.readBytes()`, no migration, decoding or normalization, and the file is untouched. `readText()` is deliberately not this path because it migrates and can reject. A missing file is `NotFound`; a built-in has no stored file. The screen shows the file name and byte count and hands the bytes to the caller; it writes nothing.
- `deleteDamaged(id)` removes a damaged file through the shared removal path with the same confirm dialog and permanent-deletion copy.
- `resetDamagedToDefault(id)` writes the resolved default built-in's content under the damaged style's own id (`copy(id = id)`) and records that default as the D-82 derivation base, in one committed write; a refusal from the writer or a failed derivation record keeps its ordinary typed shape (`Rejected`/`Failed`/`Partial`).

`deleteDamaged` and `resetDamagedToDefault` refuse a valid style (`Rejected`: "use the ordinary command") and an unknown/invalid id keeps its `NotFound`/`Rejected`, so the recovery path can never stand in for the ordinary validated commands, whose own behavior is unchanged.

[VERIFIED — test] A damaged file is not in `list()`, `read()` still reports its typed rejection, and `listing()` surfaces it with its path. Exporting returns byte-identical content and leaves the file as it was; resetting writes once and makes the id readable again under the default's content; deleting a damaged active id clears the pointer and the default applies with "The selected style needs attention, so the default style is in use for now." until the user picks another style. Every affordance is a labelled `Role.Button` with a content description ("Delete <name>", "Export the raw file for <name>", "Reset <name> to the default style"); the D-114 back chain and the route-scoped session are unchanged.

## 9. Appearance (TODO 5c/6a/6b, D-117/D-119)

[VERIFIED — decision/test] The Appearance sub-screen has the four cards recorded across D-117 and TODO 6a, in this order: **Colour**, **Shape**, **Text**, **Effects**. Colour moved in with D-88/D-119 (6a); backdrop layers/presets are 8e2, art-colour and legibility wait for their renderer (8e1/6c), and lyrics styling stays deferred (D-15), so none of those appears here. Every control on the screen has a production consumer: `app.colorSource`/`seedColor`/`colorPalette`/`colorContrast` drive `ColorSchemeDerivation` → `StyleTokens.colors` (and therefore `LocalStyleTokens` and `MaterialTheme.colorScheme`), `app.cornerScale` drives `ShapeTokens.cornerScale` (and every `RoundedCornerShape` built from it), the role families drive `MaterialTheme.typography`, and `app.effects.quality` drives `EffectsQuality`/`effectiveLayers` degradation (F-11).

[VERIFIED — decision/source] **Colour (TODO 6a, D-119).** Colour source is two closed values — System and Seed — writing only `app.colorSource`. The seed picker is the Q12 answer: a fixed swatch row (`#7CC4FF`, `#F2B8C6`, `#FFD8A8`, `#A7E8BD`, `#B7B5F5`, `#F6F1E7`) plus one hex field that accepts exactly the document grammar (`#RRGGBB` / `#AARRGGBB`, the decoder's pattern through the shared `ColorSeed` parser). The field is the only free-entry path; an invalid value is refused path-qualified at `app.seedColor` as a typed `REJECTED` failure with **no write and no Undo entry**, and every valid value is one `commitEdit` of `app.seedColor`. Palette is the nine model values — Tonal spot, Neutral, Vibrant, Expressive, Rainbow, Fruit salad, Monochrome, Fidelity, Content — writing only `app.colorPalette`; Contrast is Standard, Medium, High, writing only `app.colorContrast`. There is no `artColorFollowing` control (D-88/D-101/F-11) and no screen-local colour override: the resolver derives every rendered role. `app.darkMode` is resolved by the theme (TODO 6b, `style-profiles.md` §6), but the Colour card deliberately exposes no mode control: 6b is model/derivation only, so no screen reads a mode enum.

[VERIFIED — source] **Shape.** Four closed values — Default, Medium, Large, Extra large — write only `app.cornerScale`. **Text.** Three role groups share one catalogue: Title → `app.fontFamilies.title`, Body → `app.fontFamilies.body`, Navigation → `app.fontFamilies.nav`. The catalogue is the D-87 fixed platform list, in the recorded order: System default (`null`), Sans serif (`sans-serif`), Serif (`serif`), Monospace (`monospace`). There is no custom face, download or font file, and `customFontUris` stays empty; the unexposed `lyrics` role is preserved untouched by every transform. **Effects.** Three closed values — Automatic, Low, High — write only `app.effects.quality`.

| Card | Control | Document field | Production consumer |
|---|---|---|---|
| Colour | Colour source (System/Seed) | `app.colorSource` | `ColorSchemeDerivation` → `ColorTokens` → Material scheme |
| Colour | Seed swatches + hex field | `app.seedColor` | `ColorSchemeDerivation` seed schemes per palette/contrast |
| Colour | Palette (nine values) | `app.colorPalette` | pinned `Scheme*` family for the derived role set |
| Colour | Contrast (Standard/Medium/High) | `app.colorContrast` | scheme contrast level 0.0/0.5/1.0 |
| Shape | Corner scale (Default/Medium/Large/Extra large) | `app.cornerScale` | `ShapeTokens.cornerScale` → every shape radius built from tokens |
| Text | Title font (System default/Sans serif/Serif/Monospace) | `app.fontFamilies.title` | `TypographyTokens.withFamilies` → `display*`, `headline*`, `title*` |
| Text | Body font (same catalogue) | `app.fontFamilies.body` | `TypographyTokens.withFamilies` → `body*`, `caption` |
| Text | Navigation font (same catalogue) | `app.fontFamilies.nav` | `TypographyTokens.withFamilies` → `label*` |
| Effects | Effects quality (Automatic/Low/High) | `app.effects.quality` | `EffectsQuality` → `effectiveLayers` degradation (F-11) |

**Absent, and why.** `app.darkMode` → resolved by the theme (6b) but not exposed here (model/derivation only); backdrop layers/presets → 8e2; art-colour and legibility → 8e1/6c; lyrics → D-15. Art-colour following has no app-wide scheme consumer (the 8e1 backdrop handoff is not one), so exposing it would ship a dead control (F-11).

[VERIFIED — source/test] **Role mapping.** `StyleFontFamily` (`:style`) is the total, deterministic string → `FontFamily` table: the three generic refs map to `FontFamily.SansSerif`/`Serif`/`Monospace`, `null` is the platform default, and every other ref — an imported family with no platform implementation — resolves to the platform default rather than throwing or inventing a face. `TypographyTokens.withFamilies(fonts)` owns the partition: Title → `display*`, `headline*`, `title*`; Body → `body*` and `caption`; Navigation → `label*`. No other size, line height, weight or letter spacing moves, and `caption` (read directly by several screens through `tokens.typography.caption`) follows the Body family. `OmnisonicTheme` passes `tokens.fonts` into `toTypography(fonts)`, so the resolved document, not a second typography path, paints text. Because the mapping is total, a document whose family has no platform face is displayed as the effective value — System default — which is what the user actually sees; a warning for an unresolvable imported family belongs to import/recovery (5e/5f), not to this screen.

[VERIFIED — source] **Writes and reset.** Every committed selection is exactly one `StyleEditorCommands.commitEdit(StyleEditTarget(id, observedRevision), transform)`: `update` for a user style, and for a built-in the D-116 Q6 auto-copy (pristine fresh-id copy, recorded D-82 base, activate once) followed by the one `update` on the copy — the built-in asset is never written and no second copy path exists. The screen performs no repository write, re-selecting the current value performs no write, and the coordinator's typed result is surfaced unchanged (`Rejected`, `StaleStyle`, `NotFound`, `Failed`, `Partial`), so a failed write never looks applied. Per-field reset issues exactly one `coordinator.reset(id, revision, StyleResetScope.Field(path))` with `app.colorSource`, `app.seedColor`, `app.colorPalette`, `app.colorContrast`, `app.cornerScale`, `app.fontFamilies.title|body|nav` or `app.effects.quality`, and is offered only when the current value differs from the merged derivation base (D-103). A built-in is its own base, so it offers no reset and cannot create a copy or an empty write; section/screen/all reset and Undo are §10/§11 (TODO 5d).

[VERIFIED — source/test] **Reachability.** Each option is a merged semantics node with `Role.RadioButton`, its selected state and a content description naming group and value ("Title font: Serif"), wrapped in a `FlowRow` so every value is reachable without a gesture; each reset is a labelled `Role.Button` ("Reset Title font"). The state follows the same `activeProfile` / token flow / `repository.changes` sources as the Styles screen, so an external switch repaints all three cards and the preview, and a write repaints both. The editor surfaces are drawn on an explicit `Surface(background, onBackground)`, so default-contrast text is readable inside the shell's route background rather than inheriting Material's black `LocalContentColor`.

[VERIFIED — test] `StyleFontCatalogTest` pins the catalogue order, the title/body/nav partition, the `caption` exception, the platform-default result for an unknown ref with every other token unchanged, and the resolver carrying document families into its typography. `StyleEditorAppearanceViewModelTest` covers one-field writes, the built-in auto-copy (built-in unchanged, one copy, one update), the no-write unchanged selection, a per-field reset restoring only its field, a typed failed write, and an external switch repainting the cards. `StyleEditorAppearanceViewModelTest` additionally covers the Colour card (invalid seed refused with no write, valid seed auto-copy writing only that field, source/palette/contrast writing only their field, a colour field reset restoring only that field). `StyleEditorRouteTest` proves the four cards exist in order (Colour first), that the Colour controls are present, that only the scoped controls appear (no Backdrop/Lyrics/Undo/art colour), that one role edit lands live with exactly that field's reset offered, and that the back chain is unchanged. Device behaviour remains [UNKNOWN device].

[VERIFIED — JVM] **Gate.** The §6 serial command ran exit 0 in 2m03s (`/tmp/opencode/phase-9-task-5c-gate.log`): `:style` 86, `:feature-settings` 119 and `:app` 203 debug / 45 release, all 0 failures / 0 errors / 0 skipped; `:app:assembleDebug` green; no `:core-data` task was added because no `:core-data` file changed. `scripts/check-banned-names.sh` exited 0 over the 17 touched paths and the D-76 five-path `key_allowlist` stayed byte-unchanged (sha256 `6c763c57…`). No golden was re-recorded and no `verifyRoborazziDebug` result is claimed.

## 10. Reset (TODO 5d, D-103/D-110/D-118 Q15/Q16)

[VERIFIED — decision/source/test] Four reset levels, each one `StyleMutationCoordinator.reset(id, observedRevision, scope)` command through the 5a0 mutex, offered only when the level can actually change something (no silent no-op; a built-in is its own base and is refused by the coordinator):

| Level | Scope | Offered when |
|---|---|---|
| Field | `StyleResetScope.Field(path)` — 5c's per-Appearance-row reset (`app.cornerScale`, `app.fontFamilies.title|body|nav`, `app.effects.quality`) | the value differs from the merged derivation base |
| Section | `StyleResetScope.Section(...)` — restores the whole section's base content | the section differs from base |
| Screen | equals section where they coincide in v1 (D-103): the Appearance screen's "Reset screen" is `Section(APP)` and the Now playing screen's "Reset screen" is `Section(NOW_PLAYING)` | the `app` / `nowPlaying` section differs from base |
| All | `StyleResetScope.All` — hub "Reset all", confirm dialog first | the active style is a user style whose content differs from its resolved base |

[VERIFIED — source/test] **D-110 selected-entry reset** restores one whole now-playing entry, never a whole list: one block by its unique `NowPlayingBlockKind`, or one button by its validated positional index, both inside a single pre-validated `commitEdit` transform (`update` on a user style; the D-116 Q6 two-stage auto-copy for a built-in). An entry that is absent, not unique in the style, or out of range in either the style or the base is refused with a typed `Rejected` before any write — including before any auto-copy — so it can never silently no-op or reset siblings. No generic array-indexed JSON path grammar exists; the index only validates and addresses the one selected entry. Sibling blocks/buttons keep the user's edits.

[VERIFIED — source/test] **Reset all and the missing-base choice (D-118 Q16).** The hub dialog names the recorded derived built-in ("Reset all appearance and layout settings to [base style]? This applies immediately; you can undo it during this editing session.") and applies only after confirmation. The base comes from the read-only seams `coordinator.recordedDerivationBaseFor(id)` (raw entry, no fallback, no log) and `coordinator.defaultBaseId()`; when the entry is missing the dialog stops and lists the shipped built-ins as an explicit base choice with the application default (Default Style, D-105) first, applying only the chosen one through the coordinator's explicit-base overload `reset(id, revision, scope, baseId)` — which never logs and never falls back (the 3-arg overload's log-and-default behavior is unchanged for 5c's per-field path). A reset restores content only; it does not rewrite the recorded D-82 derivation base. An unavailable chosen base returns `Failed` and writes nothing.

[VERIFIED — source/test] **Reset all ownership is enforced by the coordinator, not the dialog.** `resetAll` issues `coordinator.reset(id, revision, scope, baseId, requireActive = true)`, which snapshots the active id in the same critical section as the write and returns `Failed` ("style '<id>' is no longer the active style; nothing was reset") without writing, clearing derivations or recording anything when the pointer has moved or cannot be read. An open dialog, or a `target` captured earlier, is therefore never evidence of ownership: a confirmed Reset all that arrives after an external switch is refused instead of resetting a style the user is no longer editing.

## 11. Undo and session semantics (TODO 5d, D-114/D-116/D-118 Q17)

[VERIFIED — source/test] `StyleEditorSession` is the route-scoped session's in-memory Undo stack: one `UndoEntry(styleId, previousDocument, committedRevision)` per committed write, holding the document exactly as it was before that write plus the revision the write committed. It lives in the ViewModel scoped to the outer `styleEditor` back stack entry, so **rotation and movement among the editor's sub-screens keep it; leaving that route drops it (the ViewModel is cleared) and process death drops it (a fresh session is empty)**. Nothing is persisted. [VERIFIED — JVM, Robolectric] Recreation is now exercised: a debug-only host activity (`StyleEditorHostActivity`, debug manifest entry) owns its Compose content and `ActivityScenario.recreate()` keeps the same Undo entry (same style, document and committed revision) and the "Applied · Undo" affordance, while a freshly created ViewModel/session starts empty. [UNKNOWN device] Process-death behaviour is still not a device result: the suite has no process-kill test, so on-device process death is unverified.

[VERIFIED — source/test] **Push/pop rules.** `StyleEditorCommands` records one entry only after a `Saved` result — user `update`, the two-stage auto-copy's first `update` on the copy (the auto-copy itself clears the prior stack first), rename, every reset level and the selected-entry reset. A failed, stale, refused or partial write pushes nothing. `undo()` pops the newest entry and restores its previous document through the same coordinator `update` carrying the currently committed revision — never a direct repository write, never into a style the session no longer owns; only a `Saved` pops, so a failed or stale undo leaves the stack untouched and retryable, and a deleted style returns `NotFound`.

[VERIFIED — source/test, 2026-11-27] **Undo ownership is part of the entry, checked at the write.** An `UndoEntry` recorded by an active-style write (`commitEdit`, `reset`, `resetAll`, including the auto-copy's first update and the selected-entry/template/block operations that go through `commitEdit`) carries `requiresOwnership = true`; a list-level `rename` entry does not, so renaming an inactive style stays undoable. For an ownership entry `undo()` issues the coordinator's ownership-checked `update`: inside the same `operationMutex` as the write it resolves the target and its revision **first** (a genuine external conflict keeps `StaleStyle`'s meaning), then snapshots the active id through `snapshotActiveId()`. A `Known` id naming a different style, or `Unreadable`, returns a typed `Failed` ("… is no longer the active style; nothing was restored" / "the active style pointer could not be read …") and writes nothing; a `Known(null)` pointer does not refuse. The entry is left in place, so switching back and pressing Undo again is a legitimate retry. This is deliberately not a watcher check: the watcher emission is asynchronous, so an Undo already past revision validation could otherwise write and pop after the switch. The hub shows the ownership sentence for that `Failed`, distinct from the stale copy; the `Failed`/stale copies for their existing cases are unchanged.

[VERIFIED — source/test] **Clear rules.** A pick, a delete of the active style and an externally observed active change (an `activeId` watcher comparing against the actual previous id, covering changes from anywhere else) clear the stack, so Undo never crosses a switch or a delete. The session's own D-116 Q6 auto-copy switch is the one exception: a one-shot owned-switch marker lets it through without clearing, so the Undo entry the auto-copy records immediately after survives. A transition to a null pointer (the delete-active clear) does not retire the deleted-selection notice.

[VERIFIED — source/test] **Copy (review §10).** The hub shows the session note "Changes save automatically. Undo is available until you close Style editor or restart Omnisonic." and the truthful "Applied · Undo" affordance while the stack is non-empty; a stale undo shows "This style changed while you were editing. Reload it, or copy your current edit into a new style." and a failed one "Couldn't save this change. The previous style is still applied. Retry."

[VERIFIED — JVM] **Gate.** The §7 serial command ran exit 0 in 2m47s (`/tmp/opencode/phase-9-task-5d-gate.log`, XML `/tmp/opencode/phase-9-task-5d-xml-totals.txt`): `:core-data` 1001, `:style` 86, `:feature-settings` 141, `:app` 204 debug / 45 release — all 0 failures / 0 errors / 0 skipped; `:app:assembleDebug` green; banned-name scan exit 0 over all touched paths, D-76 five-path `key_allowlist` byte-unchanged (sha256 `6c763c57…`). 27 new test cases: `:core-data` +4, `:feature-settings` +22, `:app` +1. No golden was re-recorded and no `verifyRoborazziDebug` result is claimed; device behaviour remains [UNKNOWN device].

## 12. Now-playing controls — layout editor and background (TODO 8e2/8f2)

[VERIFIED — decision/test] The Now playing area now hosts the background preset/layer-choice card. It is the only background editor in the app: no preview subsystem, no second renderer, and no layer control outside 8e1's paint surface. It writes only `nowPlaying.background`, plus the one legibility field whose production consumer exists (`app.effects.legibilityShield` → `BackdropSurface`'s art-only scrim). Effects quality is not duplicated here — it already has its Appearance control (D-117) and this card reads it to explain degradation.

| Control | Document field | Production consumer |
|---|---|---|
| Backdrop preset (Subtle (default)/Solid/Gradient/Album art, blurred/Card/Full-screen bar) | `nowPlaying.background` (`null` for Subtle) | `StyleTokenResolver` → `EffectTokens.backdropStack` → 8e1 `BackdropSurface`/`renderPlan` |
| Legibility shield | `app.effects.legibilityShield` | 8e1 `BackdropSurface` passes it as `autoShieldEnabled` to the art-only scrim |

[VERIFIED — source] **Presets are the renderer's stacks, not copies.** `StyleEditorBackgroundPreset` names exactly `DefaultBackdropStacks.SUBTLE/SOLID/GRADIENT/ART_BLURRED/CARD/FULL_BAR`; the stored document is derived from that stack through one `BackdropStack → StyleBackdrop` mapping. `SUBTLE` is stored as `null`, so the resolver's default stack remains the single source for the shipped look (`style-schema.md` §1.5) and an absent background keeps it. There are no grain/vignette/mesh presets, because the card exposes only complete stacks whose every layer 8e1 can paint; the mapping cannot invent a layer kind.

[VERIFIED — source/test, T8E2-001] **Honest degradation for every active background, not only presets.** Each preset option is checked against `BackdropStack.renderPlan(quality, apiLevel)` for the live effects quality and `Build.VERSION.SDK_INT`; a preset whose kept stack drops layers (blur below API 31, AGSL layers below API 33, LOW tier) is labelled "Limited" and the note says those layers are skipped. Independently of preset equality, the card now reports the *active* background: `StyleEditorBackgroundState.isCustomBackground` is true when the stored stack is non-empty and not one of the six presets, and `activeDegradedTypes(apiLevel)` runs the plan on the stored/resolved stack. So Artwork Player and an imported custom stack show the custom label and their dropped layers (Artwork Player's 48 dp blur at API 29/30) even though no preset radio is selected. No option is hidden, and no preset is undrawable: the test asserts every preset's plan at API 29/LOW still paints, every drop is explained by the API floor, and at API 34/HIGH every preset paints every layer in order.

[VERIFIED — source/test, T8E2-002] **Reset restores the recorded derivation base or asks.** Every committed selection is exactly one `StyleEditorCommands.commitEdit` — one `update`, or the D-116 Q6 auto-copy then one `update` for a built-in; re-selecting the current preset and toggling the shield to its current value write nothing. Reset uses `coordinator.recordedDerivationBaseFor(id)` (raw metadata, no default fallback) and is offered only when the stored background differs from that base. A built-in is its own base. A user style with no recorded entry has no base, so the card sets `baseChoiceRequired` and offers an explicit base choice (`resetBackgroundTo(baseId)`) instead of silently writing the application default; the same flow restores a recorded Artwork Player base's full-screen art/blur/gradient document in one reset. Typed results are surfaced unchanged (`Rejected`/`StaleStyle`/`NotFound`/`Failed`/`Partial`). Preset rows are merged `Role.RadioButton` semantics with "Background: <preset>"; the shield is a `Role.Switch`; reset and each base choice are labelled `Role.Button`s; all are reachable without a gesture. The card follows `activeProfile`, the token flow and `repository.changes`, so an external switch repaints it.

[VERIFIED — source/test, T8E2-003] **Editor I/O never blocks Main.** `StyleEditorViewModel` takes an injected `@StyleEditorIo` dispatcher; `backgroundState` derives its document/base snapshots under `flowOn(ioDispatcher)` and the background commit/reset commands run inside `withContext(ioDispatcher)`, so `File.readText`, JSON decode, write, `flush` and `fd.sync()` stay off the UI thread. State and typed failures publish back on the ViewModel's main scope, so pending-field and failure behaviour is unchanged.

[VERIFIED — JVM] **Gate.** `StyleEditorBackgroundViewModelTest` (19 cases, both variants) pins: absent background = `DefaultBackdropStacks.SUBTLE`; every preset writes only the background field; each round-trips through the writer to the exact resolved stack; an unchanged preset writes nothing; reset restores the default; degradation is marked not hidden; the shield writes only its field; the built-in auto-copy (built-in untouched, one copy, one update); the typed failed write; a missing derivation base requiring an explicit choice with no write; an explicit base restoring that base's background; recorded art-base metadata restoring the art background in one reset; and commits/reads running off the calling thread. `StyleEditorBackgroundCardTest` (9 cases) proves the Artwork Player custom label and dropped-blur note at API 29, its absence at API 34 while the custom label stays, no custom label for a preset, the base choice instead of a reset button when metadata is missing, the recorded-but-unreadable explanation with choices and no reset, and imported `NAV_BAR`/non-`NORMAL`/over-bound/leading-blur reporting. `StyleEditorRouteTest` (debug, 30) proves the card and its controls render in the Now playing area with no reset offer for the default. Device visual behaviour remains [UNKNOWN device].

### 12.2 Re-audit remediation (2026-11-29)

The 8e2 originals were re-verified in source first. T8R-E5/E6 are red-first corrections; the reporting and journey additions are labelled for what they prove.

[VERIFIED — source/JVM, T8R-E5] **An explicit base that matches the stored background writes nothing.** `resetBackgroundTo` still checks the id is one of `resetBaseChoices`, but `restoreBackgroundFrom` now reads the document the command is about to transform (inside the existing `withContext(ioDispatcher)`) and compares its `nowPlaying.background` with the base's. Equal means no `commitEdit`, no document rewrite and no session Undo entry — the same contract as `setBackgroundPreset`'s unchanged path. The comparison happens before `backgroundPending` is raised (a private in-flight flag covers the read window), so the no-op never publishes a pending reset. Red `/tmp/opencode/phase-9-8e2-red-e5e6.log`: the pre-fix tree produced `expected: 1 / but was: 2` repository replacements for the equal-base call; post-fix the count and the session Undo count are unchanged and the stored bytes are identical. A genuinely different base still writes exactly once and records one Undo entry; re-selecting the now-current base is a no-op. Rejected alternative: a "document unchanged" short-circuit inside `commitEdit`, because that seam is shared with the Appearance and Now-playing cards and would change their write contract.

[VERIFIED — source/JVM, T8R-E6] **A recorded but unreadable base is its own state.** `StyleEditorBackgroundState.recordedBaseUnreadable` is true when `recordedDerivationBaseFor` returns an id whose `repository.read` is not `Loaded` — a deleted built-in (`NotFound`), a path that is not a regular file (`Unreadable`), text that fails decode (`Rejected`), or a read that throws (`Unreadable`). All four map to the one visible recovery path rather than inventing a default: `canResetBackground` stays false, the recorded id is neither cleared nor rewritten, `resetBaseChoices` is populated from the same `builtInBaseChoices()` listing used for missing metadata, and the card shows "The style this background resets to could not be read, so there is no reset target. Choose which style to restore the background from." above those choices. Choosing one restores content in one write and does not repair the metadata (mirroring T8E2-002's "restore content, never invent metadata"). Red `/tmp/opencode/phase-9-8e2-red-e5e6.log`: the four unreadable-base cases failed `expected to be true` on the state signal, the pre-fix metadata-less case timed out because no choice was offered, and `resetBackground` wrote nothing on every dead end. `baseChoiceRequired` is unchanged and still means *no metadata*.

[VERIFIED — source/test, T8E2-001] **Reporting wording decided (generic, corrected for custom stacks).** The note now reads "Some effects in this background are not available on this device or at this effects quality, so those layers are skipped." — "in this preset" was wrong for the Artwork Player and imported stacks, which is exactly the case `activeDegradedTypes` serves. Naming individual dropped layers/reasons was rejected: `BackdropRenderPlan.unsupported` carries the layer, not a typed reason (API floor vs quality tier vs scope vs blend vs retained-blur bound), so naming would require a second classification of 8e1's plan inside the editor card and new pluralised strings for every combination, for no additional user action. The per-preset "Limited" marker plus this note remain the whole reporting contract; five card cases assert the exact string for Artwork Player at API 29, an imported `NAV_BAR` blur, a non-`NORMAL` blend, an over-bound fifth blur and a leading blur.

[VERIFIED — source/JVM, T8E2-C01] **One editor→player journey over the real graph.** `StyleEditorBackgroundJourneyTest` (debug, 4 cases) builds `StyleRepository` + `FileStyleDerivationStore` + `StyleProfileStore` + `ProfileStyleTokenSource` + `StyleMutationCoordinator` + `StyleEditorViewModel`, composes the real `StyleEditorBackgroundCard` and a real `BackdropSurface` fed by that token flow, and clicks each preset's labelled `Role.RadioButton`. Per preset it asserts the persisted document, `StyleTokenResolver.resolve(stored).effects.backdropStack == preset.stack()`, exactly one committed write and one Undo entry for a changed selection; it captures centre pixels for `SUBTLE`/`SOLID`/`GRADIENT`/`CARD`/`FULL_BAR` (Solid and Gradient differ from Subtle, Gradient top is lighter than bottom), then resolves the same store through a **second** `ProfileStyleTokenSource` and re-checks the stack and pixels. Two reset cases run through the same card: the recorded Artwork Player base (restores that document's full-screen art/blur/gradient background and its stack, a second reset writes nothing) and the missing base (choice offered, content restored, `baseChoiceRequired` still true). The shield case feeds a controlled white cover through the real `rememberBackdropArt` producer into the surface and toggles the card's `Role.Switch`: the unshielded pixel is measurably lighter than the shielded one. Robolectric applies no `RenderEffect` and radial brushes are no-ops, so blur/vignette/mesh appearance, the card's real visuals and TalkBack stay `[UNKNOWN device]`.

[VERIFIED — JVM] **Re-audit gate.** `StyleEditorBackgroundViewModelTest` 19 (13 inherited + 6), `StyleEditorBackgroundCardTest` 9 (7 inherited + 2), `StyleEditorBackgroundJourneyTest` 4, `StyleEditorRouteTest` 30 — all green. Results: `.agents/tmp/phase-9-TODO-8e2-remediation-results.md`.

### 12.1 Layout editor and live reorder (TODO 8f2)

[VERIFIED — decision/test] The Now playing area also hosts the layout editor. It edits the stored document of one composition at a time — `COMPACT`, `EXPANDED_PORTRAIT` or `EXPANDED_LANDSCAPE` through `StyleEditorPlayerSurface` — and performs no repository write itself: every operation is one `StyleEditorViewModel` → `StyleEditorCommands` committed edit carrying the observed revision (one `update`, or the D-116 Q6 auto-copy then one `update` for a built-in), recorded as one session Undo entry. The renderer is untouched and keeps reading resolved data only (§8f1 contract); the editor is the only writer.

| Operation | Command | Guard before any write |
|---|---|---|
| Move a block one step | `moveBlock(target, surface, kind, ±1)` | the kind must be present; the destination must be inside the stored order |
| Hide / show a block | `setBlockVisible(target, surface, kind, visible)` | hiding `CONTROLS` is `Rejected` (D-90); Hide is offered only when the prospective document still validates (T8R-F6); the kind must be present; showing is always allowed |
| Insert a block | `insertBlock(target, surface, kind)` | the kind must be absent (F-19 duplicate-kind rejection) |
| Reset one block | `resetSelectedEntry(..., Block(kind))` (D-110) | offered only when the base differs **and** the prospective document validates (T8R-F6); siblings untouched |
| Reset one button | `resetSelectedEntry(..., Button(index))` (D-110) | offered only when the base slot differs **and** the prospective button list validates (T8R-F1, D-90); siblings untouched |
| Insert a placeholder | `insertTemplatePlaceholderAtCaret(...)` (8b) | the stored result re-decodes |

[VERIFIED — source/test] **Stable keys, ordered buttons, no gesture-only affordance.** Blocks are addressed by their unique `NowPlayingBlockKind` (never a positional path), and buttons by their validated positional index (D-110). Move up/down, hide/show, add, reset block, reset button and insert placeholder are each a labelled `Role.Button` with a content description ("Move Title up", "Hide Artwork", "Show Lyrics", "Add Queue", "Reset Controls", "Reset Play/pause", "Insert %title% into Title"); no drag affordance is offered, claimed or tested, so every operation is reachable without a gesture. The hidden section lists every stored block whose `visible` is false, so hiding is reversible and the stored entry is never discarded.

[VERIFIED — source/test] **Invariant safety.** Every offer is checked against the prospective whole player before it is rendered: Hide and selected block/button Reset build the document the operation would produce and run the shared decode/validation rules through `StyleDocument.nowPlayingSemanticIssues()` (the same D-23/D-90 rules `StyleWriter`/the decoder run). So the editor does not offer hiding `CONTROLS`, a duplicate action, removing the only `PLAY_PAUSE`, or hiding a host while an `OPEN_LYRICS` slot still needs it; the command layer still refuses the same cases with a typed `Rejected` as the final defence, and the coordinator re-decodes every write. A reorder changes order only and a hide flips one `visible` flag, so `PLAY_PAUSE` and the visible `CONTROLS` block survive every composition; the stored document still decodes after each refusal.

[VERIFIED — source/test] **Tests and preview.** `StyleEditorNowPlayingViewModelTest` (11 cases, both variants) pins reorder persistence, boundary refusal with no write, allowed insert and duplicate refusal, reversible hiding with the hidden section, CONTROLS refusal with the invariant intact, per-block reset restoring only the selected block while a sibling stays hidden, per-button reset restoring only the selected slot while a sibling edit stays, the built-in auto-copy (asset untouched, one copy, one update), the template-slot insert, and the typed failed write. `StyleEditorRouteTest` (2 new debug cases) proves each block row appears once, every operation is a labelled button with no `Hide Controls`, and that a real reorder inside the route-scoped session survives the D-100/D-109 hosted-sheet preview with playback and Undo unchanged. Device layout and TalkBack order remain [UNKNOWN device].

[VERIFIED — JVM] **Gate.** The serial gate ran exit 0 in 2m05s (`/tmp/opencode/phase-9-task-8f2-gate.log`, XML `/tmp/opencode/phase-9-task-8f2-xml-totals.txt`): `:style` 120, `:feature-settings` 168 and `:feature-library` 173 in both variants, `:app` 220 debug / 45 release, all 0 failures / 0 errors / 0 skipped; `:app:verifyRoborazziDebug` green with no re-record (R-25) and `:app:assembleDebug` green. Banned-name scan exit 0 over every touched path, D-76 five-path `key_allowlist` byte-unchanged (sha256 `6c763c57…`).

### 12.1a Audit remediation: caret, compact offers (2026-11-26)

[VERIFIED — source/test, T8B-01] Each template row is a read-only, caret-bearing `BasicTextField` (`TextFieldValue` with a selection), not a plain `Text`. Insert passes the selection end (a non-empty selection collapses to its end and the selected text is kept — the command inserts at a caret), and after a committed write the caret is restored to `insertAt + token.length`. A rejected write restores the previous caret and leaves the text unchanged; the text itself only ever changes through the committed command, so Undo is untouched. Caret state is keyed by `StyleEditorPlayerSurface`, so switching surfaces never carries one slot's caret into another. Pinned by `StyleEditorTemplateCaretTest` (insert at offset 5 in `Hello world` → `Hello%artist% world`, caret `5 + "%artist%".length`, second insert at the restored caret; surface switch; rejected insert). IME on-device caret behaviour remains `[UNKNOWN device]`.

[VERIFIED — source/test, T8A-02/T8A-03] The compact composition offers only `TEXT_TITLE`/`TEXT_SUBTITLE` template slots and no `Add Queue`/`Add Lyrics`; the expanded compositions keep all four slots. This mirrors the decode rules: compact top bars and compact `QUEUE`/`LYRICS` blocks reject before any write (`StyleEditorNowPlayingViewModelTest`, `StyleEditorRouteTest`).

### 12.1b Re-audit remediation: observed revision, one gate, prospective offers (2026-11-30)

[VERIFIED — source/test, T8R-F1…F6] The 2026-11-27 re-audit's six editor findings are closed in source, except the deliberately device-only items below.

- **One observed `(id, revision)` snapshot (T8R-F2).** `nowPlayingState` publishes the id and the stored revision captured by the projection (`nowPlayingProjection`), and every layout/template/screen-reset command targets that snapshot. There is no click-time `observedRevision()`/`appearanceState` read. An external style-file write between observation and click is therefore typed `StaleStyle` with the external bytes untouched, no Undo entry and an unchanged displayed layout; it is never transformed. The committed-edit seam and the coordinator's revision check are unchanged.
- **One Now-playing operation gate (T8R-F3).** Block move/hide/insert, block/button reset, screen reset and template insertion share `nowPlayingPending`; a second activation while one is in flight is ignored (the documented smallest choice) and never enters a command path. The background and appearance gates remain separate.
- **Prospective offers (T8R-F1/F6).** Button Reset, block Reset and Hide are offered only when the prospective document passes the shared semantic validation. Valid misaligned non-`PLAY_PAUSE` resets and Lyrics-free configurations keep their actions. `show` is rendered only in the hidden section; a visible `CONTROLS` block has neither Hide nor Show (T8R-F5).
- **Projection and writes off Main (T8R-F4).** The projection (`profile`/`changes` → documents, base, revision) runs on the injected `@StyleEditorIo` dispatcher; pending/failure inputs are combined *after* that projection, so a toggle does not repeat a base read. All three mutation entry points call the command inside `withContext(ioDispatcher)`. The coordinator's lock and the repository's temp-file/sync/rename semantics are unchanged. Device StrictMode/jank remains `[UNKNOWN device]`.
- **Coverage (T8F2-C01/C02).** The reorder route test now passes `tokenSource = editor.tokenSource`, reads the stored document and asserts the compact bar's painted geometry after the hosted sheet closes. Real Compose buttons now cover Hide → hidden section → Show, Add, per-button Reset availability, the four expanded template slots, disabled move boundaries, a real typed failure and the pending-disabled state. `StyleEditorNowPlayingRemediationTest` pins F1/F2/F3/F4/F6 over the real graph (real executor for the gate/threading cases).
- **Evidence.** Reds: `/tmp/opencode/8f2-red/viewmodel-red.log`, `/tmp/opencode/8f2-red/viewmodel-red.xml`, `/tmp/opencode/8f2-red/route-red.log`, `/tmp/opencode/8f2-red/route-red.xml`. Green gate: `/tmp/opencode/phase-9-8f2-remediation-gate.log` exit 0, XML `/tmp/opencode/phase-9-8f2-remediation-xml-totals.txt` — `:core-model` 141, `:core-data` 1026, `:style` 177, `:feature-library` 187, `:feature-settings` 223, `:app` 370 debug / 45 release, all 0 failures/errors/skips; `:app:verifyRoborazziDebug` green with the five baseline files byte-identical (`3965d170…`, `7fa461e2…`, `07243281…`, `62b56d57…`, `09c8c0f5…`); `:app:assembleDebug` green. Full ledger: `.agents/tmp/phase-9-TODO-8f2-remediation-results.md`.
- **L01 not reproduced.** At 320 dp / font scale 2.0 every block row's Move/Hide action stays inside the viewport and clickable in `StyleEditorNowPlayingNarrowTest`; the finding stays guard-only, not a claimed defect. Rotation with the hosted player, TalkBack hidden-host/state configurations, process death and StrictMode/frame impact remain `[UNKNOWN device]`.

## 13. Deep-audit remediation (2026-11-26)

[VERIFIED — JVM] The Phase 9 deep audit's 12 TODO 5 defects were fixed and re-verified (full ledger in `.agents/tmp/phase-9-completed-work-audit.md`). Beyond the per-section notes above: the now-playing **screen reset** exists (`resetNowPlayingScreen`, `Section(NOW_PLAYING)`, offered only while `nowPlaying` differs from the base, one Undo entry, `app` section untouched); the appearance slider's four stops map one-to-one onto `DEFAULT/MEDIUM/LARGE/EXTRA_LARGE` and commit through `onValueChangeFinished` only.

[VERIFIED — JVM] **Final gate** `/tmp/opencode/phase9-todo5-remediation-gate.log` exit 0 (serial, `--no-parallel --no-daemon --max-workers=1`), direct XML: `:core-model` 139, `:core-data` 1013, `:style` 146, `:feature-settings` 183, `:feature-library` 174, `:app` 225 debug / 45 release — all 0 failures / 0 errors / 0 skipped in both variants; `:app:assembleDebug` green. `:app:verifyRoborazziDebug --rerun-tasks` green (`/tmp/opencode/phase9-todo5-goldens.log`) with **no golden re-recorded**. Banned-name scan exit 0 over all 110 touched paths; D-76 five-path allowlist unchanged.

### TODO 5 re-remediation (2026-11-26)

[VERIFIED — JVM] A second audit of the same four areas found and fixed four production defects and closed four verification gaps (ledger and red/green evidence in `.agents/tmp/phase-9-TODO-5-remediation-results.md`):

1. **Reset-all ownership** — `reset(..., requireActive = true)` snapshots the pointer inside the coordinator mutex and refuses (`Failed`) when it moved; the ViewModel no longer decides ownership by timing.
2. **Built-in-shadow deletion** — the pointer-failure path asks `StyleRepository.userFileExists(id)` instead of `repository.read(id)`, so deleting a user style that shadows a built-in is not misclassified as "file not removed".
3. **Active-deletion ownership** — `Deleted`/`Partial` now carry `wasActive`, and `Partial` carries `fileRemoved`; `confirm()` derives the notice from those flags instead of a pre-command `activeId` read that could disagree with the mutation.
4. **Import/restore names** — `importWrite`/`restoreWrite` run the D-116 name check (`excludeId` = the target id) inside the lock before writing, so an imported or restored name cannot duplicate another style's name.

[VERIFIED — JVM] New coverage: the active watcher (external change while the newest entry belongs to the new style), the partial-duplicate "copy was saved but is not active" copy, the Now playing screen reset affordance, and Undo across Activity recreation (§11). Regression tests were shown red against the original behavior and green after the fix.

[UNKNOWN device] Process death, TalkBack order and on-device appearance/feel remain unexercised by device tests. JVM/Robolectric evidence is not a device claim.

## 14. Home and Library rows (TODO 7c)

[VERIFIED — source/test] The hub's Home and Library areas now edit what the screens render. Both
areas read the stored document through the same profile/`repository.changes` projection as the other
cards, so a committed write repaints the editor and the live screen together, and an external switch
never leaves a stale order or column count on screen.

### Home rows

| Control | ViewModel → command | Effect |
| --- | --- | --- |
| Move up / Move down | `moveHomeSection` → `commands.moveHomeSection` | one stored position in `home.sections` (`withSectionMoved`, ±1), refused at the ends |
| Hide | `setHomeSectionVisible(section, false)` | `visible = false` in place (`withSectionVisibility`); the row moves to **Hidden rows** |
| Show | `setHomeSectionVisible(section, true)` | restores the row at its stored position — hiding is reversible without a reset |

- Rows are the stored order: hidden entries keep their position (`style-layout.md` §Home composition,
  `style-schema.md` §1.3), and a move is always one stored position — the same rule the now-playing
  block rows use (TODO 8f2), so no second ordering model exists.
- Every row appears once: visible rows in **Rows, in order**, hidden rows only in **Hidden rows**.
  Move buttons are offered only inside the stored range; Show exists only in the hidden section.
- A reorder changes order only; hiding changes one flag. Both are pure list edits, so no editor action
  can produce a document the decoder rejects.
- **Write path.** The editor calls the 5a0 `commitEdit` seam with 7a's own `:style` transforms
  (`withSectionMoved`, `withSectionVisibility`), and that seam is the only Home composition write
  path: a built-in takes the D-116 Q6 auto-copy, every write carries the observed revision (D-108)
  and each committed edit is one session Undo entry (D-118 Q17). 7a's separate
  `HomeCompositionWriter` had no production caller and was deleted (audit F-08), so no second
  ordering rule, writer or fallback exists. `:feature-settings` does not depend on
  `:feature-library`; the auto-copy/Undo semantics live on the 5a0 seam.

### Library columns and presentation (UI spec 03, schema v4, D-126)

| Control | ViewModel → command | Effect |
| --- | --- | --- |
| Fewer / More (per list, per orientation) | `stepLibraryColumns` → `commands.stepLibraryColumns` | one column step in `pages.<list>.columns.portrait` or `.landscape` (`withColumnStep`), clamped to `RENDERABLE_COLUMNS` |

UI spec 03 expands this area into four cards — **Library lists**, **List chrome**, **Row info** and **Collapsed defaults** — with spacing steppers for the nine row surfaces, header thumbnail selectors, item-count and collapse switches, two song-info pickers, per-field resets and **Reset Library**; the complete control contract is in §19.

- One row per rendered list — Albums, Artists, Genres, Playlists — with portrait and landscape steppers
  side by side, because the document stores the pair independently (`style-schema.md` §1.4).
- **No Songs row** (D-102/F-20): the Songs screen is a `LazyColumn` and ignores column count, so a
  stepper there would write a value nothing renders.
- A step touches only its own list and orientation; the spacing pair and every other list are
  unchanged (D-110). At a bound the button is disabled instead of silently clamping, and the command
  repeats the check before any write, so a no-op is never committed or recorded as Undo.
- The Albums step also changes the Library hub, because the hub follows the resolved Albums group
  (D-121) — a deliberate coupling, stated here and in `style-layout.md` §Library.
- The write goes through 5a0 `commitEdit` exactly like the Home rows (auto-copy for a built-in, one
  Undo entry per committed step), so the Library screens, their loading placeholders and the hub
  repaint live through `tokens.library`.

### Reachability and honesty

Every control in both areas is a labelled button — no drag, slider or gesture is offered or claimed —
so reorder, hide/show and both steppers are reachable without a gesture, with `Role.Button` and a
content description naming the row, list and orientation. A failed or stale write is rendered as the
typed failure text; a disabled button means the operation would write nothing.

## 15. Import, export, share and backup (TODO 5e, D-83/D-84/D-85/D-86/D-122)

[VERIFIED — source/test] The Import/export area replaces the 5a placeholder with one card. Import
reads one user-picked document through `StyleImportService` (`:core-data`); Export offers the two
recorded targets — a SAF `CreateDocument` the user names and an `ACTION_SEND` share sheet — and the
active style is the only export subject. Every affordance is a labelled button; the screen writes
nothing until the user picks a file or a share target.

### 15.1 The import pipeline

[VERIFIED — source/test] One service, no second parser, validator or writer:

1. **Bounded read, off Main.** The source is read at most 2 MiB (`MAX_IMPORT_BYTES`) in 8 KiB chunks
   inside `withContext(ioDispatcher)`; a larger file is rejected before decoding. The bounded read
   runs on the injected document-I/O dispatcher — `StyleEditorViewModel` passes the same
   `@StyleEditorIo` dispatcher it uses for every document read.
2. **Strict UTF-8.** `Charsets.UTF_8.newDecoder().onMalformedInput(REPORT)`; a malformed byte
   sequence is a rejection, never the platform reader's U+FFFD replacement. `readText` is not used
   for import for exactly this reason.
3. **Reader chosen after parsing.** The text is parsed once with the shared Moshi tree. A root object
   carrying `schemaVersion` is a native document; anything else is offered to `StyleConverter`. MIME
   type and file extension are never consulted, so a mislabelled or renamed file cannot pick the
   wrong path, and a future version's own version error is the one reported.
4. **Native:** `StyleMigrator.migrate` → `StyleDecoder.decode` (its unknown-key warnings are kept)
   → `StyleWriter.write`. **Converted:** `StyleConverter.convert`, whose output already round-trips
   through the writer and decoder. `StyleNormalizer` is deliberately not used: it skips the migrator
   and drops warnings (F-17).
5. **One write.** The normalized document goes to `StyleMutationCoordinator.importWrite`, which
   applies D-83 inside the one mutation lock: a free id is preserved, an identical normalized
   document is a no-op (`unchanged`), a different document on an occupied id — including a built-in
   id — is saved under a fresh id (`savedAsCopy`), so a built-in is never shadowed and no existing
   style is overwritten.

### 15.2 Never activating (Q18)

[VERIFIED — source/test] An import lands inactive. The coordinator write is the import's only write;
no pointer change and no derivation-base change happen. The result row names the saved style
("Saved “X”. It is not active." / "Saved as “X”, so no existing style was replaced. It is not active." /
"“X” is already saved and unchanged.") and offers an explicit **Use** action. Use calls the ordinary
`pick` path (`StyleMutationCoordinator.switch`) with the same session/Undo handling as a Styles row;
it closes the report only when the switch succeeded, and a refused or failed switch stays visible
("Could not use the style. …"). D-86's automatic activation remains restore-only.

### 15.3 The transient report and the failure shape (D-84/Q19/Q21)

[VERIFIED — source/test] The report exists for the editor session only; nothing about a conversion
is persisted with the style, and the screen states that the chosen file was not changed or kept.
A converted document shows **"N conversion warnings"** — never "N settings not carried over" —
because the converter deduplicates warnings and warns once per subtree (F-16). A native document's
decoder warnings are shown as **"N unrecognized keys dropped"**, which is exactly what the decoder
reports; neither line claims a settings count.

Both the report and a failed import share one detail surface: **Show details** reveals the
path-qualified messages, **Copy details** copies the same list, and **Hide details** collapses it. A
failure is one plain line naming it ("Could not import this file. `<summary>`") plus that list; a
rejection wrote nothing. An import that commits but whose derivation entry did not is reported as
saved with "the base its resets use could not be recorded", never as a clean success.

### 15.4 Export and share (Q20)

[VERIFIED — source/test] `StyleMutationCoordinator.exportNormalized(id)` returns the canonical
`StyleWriter` text of a usable style, read under the same lock as every write. **Save a copy…** opens
a SAF `CreateDocument("application/json")` and writes those bytes only after the user chose the
file; the editor's SAF sink truncates only at that point. **Share…** builds `ACTION_SEND` with
`application/json` and an `EXTRA_STREAM` `content://` URI plus the read grant, wrapped in a chooser.

The shared bytes are served from `StyleExportProvider`, an app-private in-memory provider
(`<applicationId>.styleexport`) that pipes the text to the receiving app and persists nothing — so a
share writes no file anywhere, satisfying Q20's "no file is written except through the user's own
picker action" literally. An export of a damaged file is refused here; its exact stored bytes remain
the Styles area's raw support export.

### 15.5 Backup and restore style handling (D-85/D-86, P-09)

[VERIFIED — source/test] `BackupWriter` takes a typed `BackupStylePayload(document, baseId)`. It
normalizes the document through `StyleWriter` (never arbitrary text) and validates `baseId` as a
shipped built-in (`readBuiltIn`) **before the container is opened**; a refused style throws
`BackupStyleException` and never truncates the user's chosen file. The manifest carries the new
optional `styleBaseId`, so a backup records the D-82 base it cannot otherwise recover.

[VERIFIED — source/test] `BackupRestorer.readBackup` now validates the style entry with the same
migrator → decoder → writer pipeline while it parses the ZIP — before any Room, settings, file or
pointer write — and rejects an invalid style or a `styleBaseId` that is not a shipped built-in with
`MalformedEntry`, rejecting the whole restore (F-09). `StyleBackupRestore.plan` is the read-only
style preflight: a recorded built-in base yields `Ready`; a backup written before `styleBaseId`
yields `BaseChoiceRequired` with the shipped built-ins, application default first, so an older backup
requires an explicit base choice instead of silently assigning one. `apply` runs the style through
`restoreWrite` **after** the caller's data restore (D-86) and reports `RestoredActive`,
`SavedInactive` (including a pointer failure, with the coordinator's own reason) or `Rejected` —
never a success it cannot prove.

[VERIFIED — decision] There is **no cross-store atomicity claim** (P-09): Room, settings, the style
file and the active pointer cannot share one transaction. The ordering is validate-first, restore
data, then restore the style; a style or pointer failure after the data restore is reported as the
partial outcome it is.

### 15.6 Evidence

[VERIFIED JVM] `:core-data` `StyleImportServiceTest` 12 (native warnings + inactive, converted
fixture, malformed, future version, wrong type, size bound, malformed UTF-8, built-in never
shadowed, identical no-op, active-id copy, export→import→export byte equality, off-thread read),
`StyleBackupRestoreTest` 5 (base choice, invalid base, active restore, saved-inactive pointer
failure, chosen base), `BackupWriterTest`/`BackupRestorerTest` (typed entry + base round-trip, base
refused before the sink opens, invalid style/base rejected before writes, no base assigned).
`:feature-settings` `StyleEditorImportExportViewModelTest` 5 (reported and inactive, plain line +
path messages, Use through pick, share text, save through the sink). `:app` `StyleExportShareTest` 2
(chooser/MIME/`EXTRA_STREAM`/read grant, provider bytes). Serial gate exit 0 in 5m59s:
`:core-model` 146, `:core-data` 1064, `:feature-settings` 237, `:app` 379 debug / 47 release — all
0 failures / 0 errors / 0 skipped; `:app:assembleDebug` green; log
`/tmp/opencode/phase-9-task-5e-gate.log`, XML `/tmp/opencode/phase-9-task-5e-xml-totals.txt`.
[UNKNOWN device] SAF picker/share-sheet feel, TalkBack order and real-device file handling were not
run.

## 16. Copy, accessibility, Advanced and the one-time offer (TODO 5f, D-65/D-104/D-123)

[VERIFIED — source/test] The editor's user-visible copy is Omnisonic's own: every string TODO 5f
added or touched says "style", "styles" or "style profile", never "theme". The hub, Styles,
Appearance, Advanced and Import/export screens keep the 5d/5e recovery and report shapes instead of
inventing a second error surface: a damaged file stops for an explicit base choice, a missing base
warns instead of silently using the default, and a failed write is never called saved. The raw
support export is labelled as the style's stored JSON and stays the Styles area's existing export.

### 16.1 Labels and reading order

[VERIFIED — source/test] Hub, Styles, Appearance and Advanced titles carry `heading()` semantics, so
the reading order starts at the screen title and the area rows follow its declared order. Every
control is a labelled button with a content description (back, each editor area, each row action,
Copy JSON, the offer's Open and Not now); no control relies on its glyph alone. The Advanced
document is `SelectionContainer` text, selectable but not editable: it is never announced as a text
field, and its `stateDescription` is the read-only string. The one-time offer carries a heading, a
body, and labelled Open/Not now buttons with the Not now state described as a one-time offer.

### 16.2 Contrast

[VERIFIED — test] The editor paints its title/body/hint/error text on the recorded token surfaces;
`StyleCopyTest.editorTextMeetsTheContrastContract` checks those pairs against the same 4.5:1
`LegibilityShield.MIN_CONTRAST_RATIO` the 6c regressions use (title/background, body/background,
hint/background, hint/card, hint/chip and error/background). It reads the production token set, not a
hand-copied palette.

### 16.3 Advanced

[VERIFIED — source/test] `StyleEditorAdvancedScreen` shows the effective resolved canonical JSON,
read-only, with the style id, `CURRENT_SCHEMA_VERSION` and the last import/error details. The bytes
are exactly `StyleMutationCoordinator.exportNormalized`'s bytes: `StyleEditorViewModel` derives
`advancedRead` from the resolved active profile, exports off Main on the injected document-I/O
dispatcher under the one mutation lock, and filters the document to the active id. There is no second
serializer, no pretty re-format and no reconstruction from tokens; **Copy JSON** copies the shown
string verbatim. The read only runs while `advancedState` is observed, so opening another editor area
does no export work. A read failure is a typed line, never an empty editable field.

### 16.4 The one-time post-onboarding offer (D-123 Q23)

[VERIFIED — source/test] `ShellViewModel.styleOfferVisible` is `onboardingComplete &&
!styleOfferSeen`; the flag lives in the existing shell DataStore as the single additive key
`shell.style_offer_seen`. `ShellPreferencesStore` defaults it to false, so a fixed shell state and the
captured goldens never show the offer. When it is visible, `StyleOfferCard` renders as a non-blocking
bottom overlay; the shell marks it seen when first presented but latches it locally until the user
chooses **Open Style editor** (navigates `ShellRoutes.STYLE_EDITOR`, back returns `home`) or **Not
now** (dismisses without blocking navigation). It is not an onboarding step: `OnboardingSteps`,
`onboardingSteps`, `onboardingComplete`, `OnboardingGate` and the onboarding graph are unchanged, no
route string was added, and no onboarding screen carries editor copy. An install whose onboarding
completed before the key existed sees the offer once; no seeding or migration was added.

### 16.5 Evidence and the twin audit

[VERIFIED JVM] 17 new tests (target ≥ 7): `:feature-settings` 6
(`StyleEditorAdvancedViewModelTest` 5: exact normalized bytes, refresh after a committed write,
saving writes the shown bytes, last-import lifecycle, typed read failure; `ShellPreferencesStoreTest`
+1: unseen default and marked-once) and `:app` 11 (`StyleEditorRouteTest` +7: exact read-only
Advanced bytes, Copy JSON, stable headings/labels, no "theme" in rendered copy, offer opens hub and
returns home, offer dismisses without blocking, offer absent when hidden; `StyleCopyTest` 3: all
strings free of "theme", offer copy names the editor, editor contrast; `ShellViewModelTest` +1:
visible only after onboarding, once and never again). Serial gate exit 0 in 2m35s: `:core-model` 146,
`:core-data` 1064, `:feature-settings` 243 both variants, `:app` 389 debug / 47 release, and
`:app:assembleDebug` green; the final contrast case reran `:app:testDebugUnitTest` exit 0 (390
debug). Focused `:app:verifyRoborazziDebug` exit 0: the five working-tree goldens kept their 5e
sha256 values (`3965d170…`, `7fa461e2…`, `07243281…`, `62b56d57…`, `09c8c0f5…`) and no golden was
re-recorded. Banned-name scan exit 0 over 231 touched paths; the D-76 five-path `key_allowlist` stays
byte-unchanged at sha256 `6c763c574722abe50ff3756cb0ead6a65e9071927a6d07b91374566182c6d891`.

Twin audit [VERIFIED — source/test]: no new gesture-only affordance exists. Hub/Styles/Appearance rows
and their actions are buttons, the offer is two buttons, Advanced is text selection plus a button, and
the existing drag/swipe surfaces are untouched. Pass — there is no new twin to add.
[UNKNOWN device] TalkBack announcement order, actual contrast in every style, and the offer's real-device
overlay feel were not run on a device.

## 17. Compact player card (UI spec 06, schema v2)

[VERIFIED — source/test] The Now playing area hosts a **Compact player** card (`StyleEditorCompactCard`, state in `StyleEditorCompact.kt`, screen in `StyleEditorCompactScreen.kt`), visible only when `nowPlayingState.surface == StyleEditorPlayerSurface.COMPACT`. It edits the compact chrome through the existing projection (`activeStyleProjection`), derivation base (`baseDocument.nowPlaying.compact`), `StyleEditorCommands.commitEdit` / `StyleEditorCommands.reset(..., StyleResetScope.Field(path))` and one `StyleEditorCompactState` flow. Its sections are **Geometry**, **Floating mode**, **Thumbnail**, **Colours and effects** and **Gestures and seeking**. Every write is one committed edit (built-in auto-copy is inherited, one copy + one update); every control is labelled with a content description and no gesture-only affordance. A per-field Reset is offered only while that field differs from the derivation base. Pending writes disable the controls; failures are typed `StyleEditorCompactFailure` (`REJECTED`/`STALE`/`NOT_FOUND`/`FAILED`/`PARTIAL`) and never claim success. The card refreshes on every committed write and external style switch.

The card reads a `CompactPlayerCapabilities` result from `:style`. Supported controls write the document; unsupported controls are visibly disabled with an explanation and have no document path, so they cannot persist a value. The default renderer reports floating, animated artwork, adaptive primary colour, swipe-to-skip and progress buffer as unsupported; thumbnail rotation is supported and writes `nowPlaying.compact.thumbnail.rotation`. If a renderer reports rotation unsupported, the rotation choices are disabled with the same explanation. The three floating switches stay disabled regardless of capability in this build because schema v2 has no floating fields.

| Control | Document path(s) | Default | Notes |
|---|---|---|---|
| Size (Small / Default / Large) | `nowPlaying.compact.geometry.size` | `DEFAULT` | radio semantics `Compact player size: <option>` |
| Top / Start / End / Bottom margin | `nowPlaying.compact.geometry.margins.{top,start,end,bottom}` | `0` | steppers, step 4 dp, range 0..64, per-margin reset |
| Corner radius | `nowPlaying.compact.geometry.cornerRadiusDp` | `0` | stepper, step 4 dp, range 0..48 |
| Left-handed layout | `nowPlaying.compact.geometry.leftHanded` | `false` | switch; copy states it mirrors rendered slot order and does not reorder stored buttons |
| Thumbnail shape (Square / Rounded / Circle) | `nowPlaying.compact.thumbnail.shape` | `ROUNDED` | radio semantics |
| Thumbnail corner | `nowPlaying.compact.thumbnail.cornerPercent` | `null` | stepper 0..50 step 5; `null` shows `Default`, stepping sets an explicit percent, reset restores `null` |
| Tap thumbnail to toggle play/pause | `nowPlaying.compact.thumbnail.clickTogglesPlayPause` | `false` | switch |
| Show pause button on thumbnail | `nowPlaying.compact.thumbnail.showPauseButton` | `false` | switch |
| Thumbnail rotation (Off / Slow / Fast) | `nowPlaying.compact.thumbnail.rotation` | `NONE` | radio semantics |
| Control button colour | `nowPlaying.compact.buttonColor.role` / `.customHex`; reset `nowPlaying.compact.buttonColor` | `null` (no override) | roles `ON_SURFACE`, `ON_SURFACE_VARIANT`, `PRIMARY`, `SECONDARY`, `TERTIARY`, `ERROR`, `CUSTOM` plus a hex field; invalid/incomplete custom hex is refused with a typed failure and no write; choosing `CUSTOM` before a valid hex is refused the same way; reset returns to `null` |
| Compact progress colour | `nowPlaying.compact.progress.color.role` / `.customHex`; reset `nowPlaying.compact.progress.color` | `null` (no override) | same role/custom/no-override shape |
| Invert progress colours | `nowPlaying.compact.progress.invertColors` | `false` | switch |
| Back seek amount | `nowPlaying.compact.seek.backSeconds` | `10` | stepper 5..60 s step 5 |
| Forward seek amount | `nowPlaying.compact.seek.forwardSeconds` | `10` | stepper 5..60 s step 5 |

[VERIFIED — source/test] Stepping at a bound is disabled in the UI and guarded in the ViewModel (no write on a no-op). The Now playing **Reset screen** action (`resetNowPlayingScreen`, `Section(NOW_PLAYING)`) covers the whole `nowPlaying` section including the compact chrome. The action labels for the compact seek buttons read the configured seconds from the edited document (`Back 15 seconds`/`Forward 30 seconds`; default 10 keeps the existing copy).

[VERIFIED — source/test] Unsupported Tier B controls are shown disabled, never stubbed: the floating switches (floating, protection, shadow) explain that no floating surface exists; "Prefer animated artwork" explains that animated artwork is unavailable; "Adaptive primary colour" explains that artwork colour extraction is unavailable; "Show progress buffer" explains that buffered progress is unavailable; and "Swipe to skip" explains that it needs the mini-player swipe gesture (TODO 9d). None of these has a document path or a reset action. Tests: `StyleEditorCompactViewModelTest` (field writes, boundary no-ops, per-field resets, colour/hex failures, stale revision, built-in auto-copy, surface visibility), `CompactPlayerCapabilityUiTest` (unsupported controls disabled with explanations; rotation enabled when supported and disabled with explanation when not), and `StyleEditorRouteTest` (card labels/content descriptions and disabled explanations on the compact surface; hidden on Portrait). Device visual/TalkBack review remains [UNKNOWN device].

## 18. Navigation area (UI spec 07, schema v3, D-125)

[VERIFIED — source/test] The Navigation hub area (`StyleEditorArea.NAVIGATION`) sits after Library and uses `StyleEditorNavigationState` (`StyleEditorNavigation.kt`) plus `StyleEditorNavigationScreen.kt`. All writes go through `StyleEditorCommands.commitEdit` on the stored document; resets use the derivation base. The hub area contains the **Tabs** card (Home-mirroring rows: Move up, Move down, Hide/Show; no drag; hidden rows stay in stored position; moves cannot cross a hidden neighbour) with **Reset tabs**, the **Bar and rail** card (portrait/landscape Bottom bar/Navigation rail; landscape Navigation rail only; portrait Rail disabled with `Rail is only available in landscape`; **Inversion**; **Transparency** slider 0..1), the **Floating bar** card (Enable, Full width, horizontal padding slider 0..32 dp), the **System bar protection** card (separate status-bar and navigation-bar Enable switches and 0..1 transparency sliders), and **Reset navigation**. Every control offers a per-field reset only when it differs from the derivation base, and the screen reset restores the whole `navigation` section.

[VERIFIED — source/test] The Home and Library area cards each carry a **Settings gear shortcut** switch (`settingsShortcut.home` / `settingsShortcut.library`). Hiding the Settings tab is blocked when no enabled shortcut exists on a visible Home or Library screen: no write or warning-dialog change becomes a style change. The block opens a token-styled modal dialog with **Do not show again**, **Open Home**, **Open Library** and **Cancel**, dismissible outside/back; checking Do not show again persists only the boolean preference `styleEditor.navigation.hideSettingsWarningSuppressed`. Once suppressed, the same attempted hide shows an inline warning and still blocks. The shared semantic pre-check refuses portrait Rail, hides that remove both HOME and LIBRARY, and disabling the last Settings shortcut; the core-model detail text is surfaced in the typed failure (`StyleEditorCommandKind.EDIT_NAVIGATION`/`RESET_NAVIGATION`).

[VERIFIED — source/test] Shell rendering reads only resolved navigation tokens: tab list/order; hidden current-tab fallback to the first visible tab; hidden Settings gear pushes the existing `settings` route and shows `ShellSettingsScreen` with Back; visible Settings selects the tab; the gear appears top-end below the status bar, inside page padding, above scrolling content and only when enabled (Home/Library and their preview routes); inverted bottom bar draws at the top edge and inverted rail at the right edge; floating chrome applies to the bottom bar only and the rail stays docked; `surfaces.navBar.alpha = 1 - transparency`. The `SystemBarProtectionOverlay` sits at the shell root above content and player, has no input handling, uses the style background colour with independent status/navigation alpha and real inset heights, leaves existing padding untouched, logs one warning when enabled with zero inset height, and does not change the system-bar icon rule. Tests: `StyleEditorNavigationViewModelTest`, `NavigationModelTest`, `NavigationTokenResolutionTest`, `OnboardingGateTest`, `StyleEditorRouteTest`, and `ShellViewModelTest`.

## 19. Library lists, chrome and metadata (UI spec 03, schema v4, D-126)

[VERIFIED — source/test] The Library area renders four cards, all reading `StyleEditorLibraryState` from the same profile/`repository.changes` projection as the other editor cards so a committed write repaints the editor and live screens together:

- **Library lists** (`StyleEditorLibraryCard`): column steppers for the four grid lists (Albums, Artists, Genres, Playlists; **not** Songs — D-102); spacing steppers for all **nine** row surfaces (Albums, Artists, Genres, Playlists, Album tracks, Artist albums, Artist songs, Genre songs, Playlist tracks; not Songs), each with portrait and landscape steppers and value text `8 dp` or `8.5 dp`; and four header thumbnail selectors (Album/Artist/Genre/Playlist header) with Square, Rounded, Circle and Hidden choices.
- **List chrome** (`StyleEditorLibraryChromeCard`): the **Show item count** switch (`pages.chrome.showItemCount`).
- **Row info** (`StyleEditorLibraryRowInfoCard`): **First field** and **Second field** single-choice pickers with a **None** choice and the eight `RowInfoField` values. Selecting a field writes at most two unique fields in order; `None` removes that slot and compacts the remaining field. Duplicate or over-limit choices are refused before writing.
- **Collapsed defaults** (`StyleEditorLibraryCollapsedCard`): **Collapse artist albums** and **Collapse artist top tracks** switches (`pages.collapsed.artistAlbums` / `.artistSongs`).

| Control | Document path / command | Notes |
|---|---|---|
| Column steppers | `pages.<list>.columns.<orientation>` via `stepLibraryColumns` / `setLibraryColumns` | only Albums, Artists, Genres, Playlists |
| Spacing steppers | `pages.<surface>.spacingDp.<orientation>` via `stepLibrarySpacing` | step 1 dp, range `0..64`; disabled at bounds; a no-op writes nothing |
| Header thumbnail choices | `pages.headerThumbnails.<album\|artist\|genre\|playlist>` via `setHeaderThumbnail` | `SQUARE`, `ROUNDED`, `CIRCLE`, `HIDDEN` |
| Show item count | `pages.chrome.showItemCount` via `setLibraryShowItemCount` | switch |
| Song info fields | `pages.metadata.songInfo` via `setLibrarySongInfo` | 0–2 unique `RowInfoField` values; no `NONE` in the document |
| Collapsed defaults | `pages.collapsed.artistAlbums` / `.artistSongs` via `setLibraryCollapsed` | switches |

- Every write goes through 5a0 `commitEdit` with the observed revision (D-108), built-in auto-copy (D-116 Q6) and one session Undo entry per committed edit (D-118 Q17); a stale document is refused with the typed failure text, never retried against a revision the caller did not see.
- **Resets:** a per-control Reset is offered only while that field differs from the derivation base. Resets use `resetLibraryField` → `StyleEditorCommands.reset(..., Field(<dotted path>))` for columns, spacing, header thumbnails, item count, song info and collapsed flags (dotted paths: `pages.<list>.columns.<orientation>`, `pages.<surface>.spacingDp.<orientation>`, `pages.headerThumbnails.<header>`, `pages.chrome.showItemCount`, `pages.metadata.songInfo`, `pages.collapsed.<flag>`). **Reset Library** (`resetLibraryScreen`) resets the whole `pages` section (`StyleResetScope.Section(PAGES)`). Built-in styles offer no per-field reset because their base equals their own values; a copied style gets the built-in base through the ordinary reset path.
- **Now playing remaining time:** the Now playing card adds a **Show remaining time** switch only for the selected **expanded** surface (portrait or landscape). It writes `nowPlaying.expanded.<orientation>.progress.showRemainingTime` via `setShowRemainingTime(surface, enabled)` (expanded only; compact is refused and hidden) and resets that dotted path via `resetShowRemainingTime(surface)`, with a per-surface reset shown only when the value differs from base. Compact keeps no control and remains `showRemainingTime = false` (semantic validation unchanged).
- **Accessibility:** every stepper is a labelled button with a content description naming surface, orientation and action (`Fewer columns for …`, `More spacing for …`); spacing value text carries a state description (`<surface>, <orientation> spacing: 8 dp`); header and song-info choices are radio rows labelled `<group>: <option>`; switches are labelled `<label>` with a content description; resets and **Reset Library** have distinct content descriptions. No drag, slider or gesture-only affordance is offered; a disabled control means its operation would write nothing.

[VERIFIED — JVM] Focused tests: `:style` `LibraryLayoutTest` (presentation defaults/resolution); `:feature-library` `RowInfoFormatTest` and `HeaderThumbnailTest`; `:feature-settings` `StyleEditorHomeLibraryViewModelTest` (spacing/header/chrome/collapsed/song-info writes, per-field and section resets, invalid/no-op/stale/built-in auto-copy, remaining-time tests in `StyleEditorNowPlayingViewModelTest`); `:app` `DetailScreenRenderTest` (metadata line, collapsed defaults/toggle, item-count show/hide) and `StyleEditorRouteTest` (Library cards, controls, resets, compact-hidden remaining-time switch). Device appearance and TalkBack order remain `[UNKNOWN device]`.
