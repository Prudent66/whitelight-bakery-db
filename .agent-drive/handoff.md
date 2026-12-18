# Whitelight Bakery — lamp UI experiment handoff (pass 2)

Branch: `ux/lamp-theme-experiment` (work started from `fba2be7` and was synced
with current `main` at `f8b23a6`; never pushed to `main`).

Pass 2 builds on the pass 1 dark-room lamp login and the pass 1.1 launch crash
fix. It keeps the same auth wiring, role/module visibility, and shared/database
boundaries, and adds:

- Blackout-first login start, floating motion with reduced-motion support,
  responsive in-app top-header lamp + `WHITE LIGHT BAKERY` emblem, and
  lamp-reactive accents throughout both apps.
- No changes to `supabase/migrations/`, RLS, RPCs, auth logic, role permissions,
  or stock / payment / financial calculations.

## Pass 2 changes

### Lamp state, pull cycle, and blackout start

Both platforms (`app/.../ui/lamp/LampPalette.kt` and
`desktopApp/.../desktop/lamp/LampPalette.kt`):

- `LAMP_OFF_STAGE = -1`, `LAMP_DEFAULT_STAGE = 0` (blue, in-app fallback when
  no local preference exists), and `LAMP_START_STAGE = LAMP_OFF_STAGE`.
- `nextLampStage` implements the full cycle:
  `off -> blue -> white -> amber -> cyan -> pink -> green -> off`.
- `lampIsLit` / `lampAccent` centralize lit-state checks and stage → colour.

Login screens (`SignInScreen.kt`, `DesktopSignInScreen.kt`) now start in the
blackout stage:

- The light cone, bulb, floor glow and room accent wash are off.
- The emblem is dimmed in muted brass/off-gold (`alpha = 0.55f` with dark ink).
- The login card is hidden/collapsed and does not intercept taps while off.
- The pull hint (`"Pull the cord to light up"`) stays visible until the cord is
  pulled; the first pull lights blue and reveals the card.

Pass 1 pull-cord feel and login controls are preserved:

- Quick tug + spring return cord animation.
- `Login` / `Sign Up` tabs are strictly single-line (`maxLines = 1`,
  `softWrap = false`).
- `Welcome` / `Sign Up` use the serif heading; the card top-edge accent line
  and primary-button top highlight remain.
- `Remember me` still stores only the email locally (existing
  `RememberedSignIn`); password visibility toggle and `Forgot?` notice remain.
- Auth calls and validation are unchanged:
  `state.signIn(email, password)` and
  `state.registerStaff(name, email, password)`.

### Emblem proportions / spacing

`WhitelightLampEmblem.kt` on both platforms now sizes text with density-correct
`toSp()` values and adjusted geometry so the curved `WHITE LIGHT`, shopfront and
laurels, `BAKERY` banner, and `EST. 2019` plate no longer overlap or clip. The
same emblem is reused at compact size in the in-app header.

### Floating motion

New `LampMotion.kt` on both platforms (mirrored package layout):

- Drifting background dust motes and a breathing radial glow in
  `LampRoomBackdrop`.
- Staggered vertical float on login card content via `Modifier.lampFloat`.
- Form items settle to zero on field focus / typing, button press, and during
  the error shake; the button gets a `keyframes` horizontal shake on submit
  error.
- Reduced motion is honored:
  - Android reads `Settings.Global.ANIMATOR_DURATION_SCALE` /
    `TRANSITION_ANIMATION_SCALE`.
  - Desktop checks the `whitelight.reduceMotion` system property or
    `REDUCE_MOTION` environment variable, then falls back to the AWT desktop
    animation property.
  - When reduced motion is set, all floats stay at rest and the retired loop
    does not animate.

### In-app top header + reactive accent theme

- New `LampHeader.kt` (`LampHeaderControl`) combines the emblem and a compact
  clickable pull-cord lamp. The current stage is shown via the lamp glow, emblem
  tint and an accent line.
- Android: `BakeryApp.kt` reads/persists the lamp stage, passes the accent into
  `WhitelightTheme`, and adds the header control to the top bar of the signed-in
  shell for all role dashboards/screens.
- Desktop: `Main.kt` reads/persists the stage and passes the accent into
  `WhitelightDesktopTheme`; `DesktopOwnerScreen.kt` adds the control to the
  owner top bar/sidebar shell and responds to narrow windows (compact and
  very-compact layouts).
- Local UI preference storage (UI only, never auth/session state):
  - Android SharedPreferences file `whitelight.lamp.ui`, key `stage`.
  - Desktop `java.util.prefs.Preferences` node `com/whitelight/bakery/lamp`,
    key `lamp_stage`.
- `Theme.kt` / `DesktopTheme.kt` now build dynamic Material 3 schemes from the
  active lamp accent (`accent` parameter, default brand accent). Bright shades
  are tone-mapped for readable interactive contrast; the white shade mixes in a
  little ink for containers/borders so controls stay visible on light surfaces.
- Common UI and screen/date-picker accents were converted from hard-coded blues
  to live `MaterialTheme.colorScheme` values: primary buttons, tabs, section
  dots, badges/status pills, borders, selected/today date states, attendance
  pills, empty-state illustration, owner shell accent lines and subtle glows.
- Role/module visibility is untouched, including Production Supervisor still
  hiding `Stock`, `Ledger`, and `Transfers`; module lists and permission gates
  were not edited.

### Pass 1.1 launch crash fix retained

The compact layout nested a vertical scroll inside another vertical scroll.
The inner card is still bounded with `.heightIn(max = maxContentHeight)` on
Android and Desktop, and `LampRoomBackdrop` still guards zero-size canvases.

## Files added / main touch points

Android (`app/src/main/java/com/whitelight/bakery/`):

- `ui/lamp/LampPalette.kt`, `LampMotion.kt`, `LampUiPreferences.kt`,
  `LampHeader.kt`, `LampRoomBackdrop.kt`, `WhitelightLampEmblem.kt`,
  `PullCordLamp.kt`, `LampLoginControls.kt`, plus pass 1 files
  `LampLoginDemo.kt`, `RememberedSignIn.kt`
- `ui/SignInScreen.kt`, `ui/BakeryApp.kt`, `ui/CommonUi.kt`,
  `ui/BakeryDatePicker.kt`, `ui/AttendanceScreen.kt`, `ui/FactorySwitcher.kt`,
  and the module screens whose button/badge/border accents now use the theme
- `theme/Theme.kt`

Desktop (`desktopApp/src/main/kotlin/com/whitelight/bakery/desktop/`):

- Mirror of the lamp files in `lamp/`, including `LampScrollBar.kt`
- `DesktopSignInScreen.kt`, `Main.kt`, `DesktopOwnerScreen.kt`,
  `DesktopThemeKit.kt`, `DesktopDatePicker.kt`, `DesktopAttendanceScreen.kt`,
  `DesktopOwnerControlsScreen.kt`, and module screens using theme accents
- `DesktopTheme.kt`

Shared/database directories were not modified.

## Rollback

The experiment is isolated to `ux/lamp-theme-experiment`. `main` remains
untouched at `f8b23a6`; the branch now includes that commit via a sync merge,
so its diff against `main` is the lamp UI change plus this handoff.

1. Abandon the experiment entirely:

   ```sh
   git checkout main
   git branch -D ux/lamp-theme-experiment
   git push origin --delete ux/lamp-theme-experiment
   ```

2. Drop the whole experiment while keeping current `main`: reset the branch to
   `f8b23a6` (or delete/recreate it from `main`). To keep pass 1 (lamp login +
   crash fix) while dropping pass 2 with `main`'s phase 26 changes retained,
   revert the pass 2 code commits `94ece34` and `d36e4a1` on a branch containing
   current `main` and resolve any handoff conflicts:

   ```sh
   git checkout ux/lamp-theme-experiment
   git revert --no-edit 94ece34 d36e4a1
   ```

   Pass 1 commits are `04fc816` (`feat(login)`), `65db5a0` (crash fix),
   `dff85ff` / `30034f1` (pass 1 handoff).

3. Optional local preference cleanup after rolling back to `main`/pass 1 (pass 1
   ignores these keys):
   - Android: clear SharedPreferences file `whitelight.lamp.ui`.
   - Desktop: clear Preferences node `com/whitelight/bakery/lamp`.

The lamp experiment adds no Supabase migration, RLS policy, RPC, role change or
stored financial data to roll back. The branch merge of `main` only brings in
the existing `main` commits; it does not change them.

## CI verification

Workflow: `.github/workflows/build-artifacts.yml`
(`Android debug APK` + `Windows desktop EXE`). It runs on pushes to `main` and
on `workflow_dispatch`; branch builds are dispatched explicitly:

```sh
gh workflow run build-artifacts.yml --ref ux/lamp-theme-experiment
gh run list --workflow=build-artifacts.yml --limit 5
```

| Run | Commit | Android debug APK | Windows desktop EXE |
| --- | --- | --- | --- |
| [50322677117](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50322677117) | `04fc816` | ✅ success | ✅ success |
| [50330104006](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50330104006) | `65db5a0` | ✅ success | ✅ success |
| [50347991328](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50347991328) | `94ece34` | ❌ failed — `Theme.kt` color-scheme return type (`Unit` vs `ColorScheme`) and missing `animateFloat` import | ❌ failed — same compile errors in `DesktopTheme.kt` and desktop `LampMotion.kt` |
| [50349180165](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50349180165) | `d36e4a1` | ✅ success (`Android debug APK`, 4m 24s) | ✅ success (`Windows desktop EXE`, 3m 57s) |
| [50350765300](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50350765300) | `7dcff71` (merged with `main` `f8b23a6`) | ✅ success (`Android debug APK`, 3m 25s) | ✅ success (`Windows desktop EXE`, 4m 7s) |

`d36e4a1` fixes the failed `94ece34` compile errors by adding explicit
`ColorScheme` return types to the dynamic theme builders and importing
`androidx.compose.animation.core.animateFloat` in both `LampMotion.kt` files.
Run `50349180165` was green for the pre-sync branch. The branch was then merged
with `main` (`f8b23a6`) so role/module visibility fixes (including Production
Supervisor hiding Stock, Ledger and Transfers) are present. Run `50350765300`
is the final green post-merge build at `7dcff71`; the subsequent handoff-only
commit does not change compiled sources. Re-run the workflow after any further
code change and add a new row.

Verified on 2026-12-18 for `ux/lamp-theme-experiment`. `main` remains untouched
at `f8b23a6`.

Local `./gradlew` builds were intentionally not run, per instruction to use
GitHub Actions only. CI proves both modules compile and package; on-device /
on-desktop visual review of blackout start, emblem spacing, float feel, reduced
motion and header layout still needs a manual run of the produced APK/EXE.
