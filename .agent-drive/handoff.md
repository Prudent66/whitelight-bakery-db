# Whitelight Bakery — lamp UI experiment handoff (pass 5)

## Pass 5 changes (latest) — walkthrough UX fixes

Applied on top of pass 4 (commit `bb603b1`, CI run `50934928289` green):

1. **Login restored to the lamp experience** — `SignInScreen` is back to the
   pull-cord dark-room lamp with starfield blackout and eased 1000ms reveal
   (the old white/blue card login was removed). In blackout all non-lamp chrome
   is hidden; only stars, dim brass emblem, lamp + hint remain. The
   `WHITE LIGHT BAKERY` emblem is enlarged (wide up to 292dp, compact up to
   160dp) on Android and desktop, and the chosen lamp shade is synced to the
   in-app shell via `onLampStageChanged`.
2. **Stronger lamp-tinted theme** — `Theme.kt` / `DesktopTheme.kt` now use
   `lampWash` strengths instead of pale alpha washes: containers 42%/62%,
   surfaceVariant 20%, crisp full-opacity accent outlines, vivid accents and
   `highContrastContent` (WCAG contrast choice of dark/light ink). Status pills
   get stronger tinted containers, light shadow and a crisp accent border.
3. **Lamp-reactive navigation** — Android replaces the dropdown with a
   `ModalNavigationDrawer` (`LampNavigationDrawer.kt`) whose background,
   border, headers, rows and sign-out action follow the lamp shade with
   animated fills/scales and high-contrast text; the top bar and bottom bar are
   lamp-tinted with adaptive ink. The desktop `DesktopSidebar` and top bar use
   `desktopLampAccentSurface` + `desktopHighContrastContent` with a tinted
   trim, animated selected rows and adaptive text. Role/module visibility is
   unchanged (Production Supervisors still hide Stock/Ledger/Transfers).
4. **Shared neumorphic animated buttons** — new `BakeryButton.kt` (Android) and
   `DesktopBakeryButton.kt` (desktop) keep the Material 3 `Button` parameter
   vocabulary and add dual soft light/dark shadows, a spring press scale with
   shadow sink, a crisp 2dp focus ring and a flat disabled state. Applied to
   the lamp login primary button and all in-app `Button(` action call sites on
   both platforms.

Pass 4 visual & UX fixes build on the pass 3 lamp UI experiment, bringing:

**Starfield & Login Blackout State:**
- Replace circular dot-only stars with actual multi-point star shapes (4/5-point stars with soft glow halos) in the background, fading out smoothly as the lamp lights up and returning in blackout.
- In the login **off (blackout)** state, hide the login card, title/subtitles, tag, and non-lamp chrome so only the lamp (and its pull cord/hint) remains visible until pulled.

**In-App Logo, Title & Lamp:**
- Replace the old circular blue logo in the top header and across dashboards/drawers with the animated `WHITE LIGHT BAKERY` emblem, scaled up so the emblem and its text stay legible.
- Rename the header title from `Whitelight Bakery` to `White Light Bakery`.
- Increase the in-app lamp size, orient/turn it left, and boost lamp color saturation/intensity so it matches the login dashboard rather than looking faded.

**Navigation Drawer Reactivity & Motion:**
- Make the sidebar/navigation drawer strongly reactive to the active lamp color (richer tinted container/border/active highlight and high-intensity accents).
- Add subtle floating motion on drawer labels plus animated, lamp-reactive destination buttons/rows (preserving all role/module visibility rules, including Production Supervisor hiding Stock, Ledger, and Transfers).


Branch: `ux/lamp-theme-experiment` (work started from `fba2be7` and was synced
with current `main` at `f8b23a6`; never pushed to `main`).

Pass 3 builds on the pass 1 dark-room lamp login, the pass 1.1 launch crash fix
and pass 2's floating/header/theme work. It keeps the same auth wiring,
role/module visibility, and shared/database boundaries. Across pass 2 + pass 3
the branch adds:

- Blackout-first login start, floating motion with reduced-motion support,
  responsive in-app top-header lamp + `WHITE LIGHT BAKERY` emblem, and
  lamp-reactive accents throughout both apps.
- Pass 3's larger serif brand heading, full-width tabs, enlarged animated
  emblem replacement, eased 1000ms pull-cord reveal, twinkling blackout stars,
  richer accent glow/tints, and stronger pausing float/breathing motion.
- No changes to `supabase/migrations/`, RLS, RPCs, auth logic, role permissions,
  or stock / payment / financial calculations.

## Pass 3 changes (latest)

### Login heading, layout, and tabs

- `SignInScreen.kt` / `DesktopSignInScreen.kt`: the login heading is now
  `"WHITE LIGHT BAKERY"` in crisp serif semibold `headlineSmall` styling
  (`fontFamily = FontFamily.Serif`, `fontWeight = SemiBold`, `letterSpacing =
  0.2.sp`). Register mode keeps the `"Sign Up"` heading.
- `"STAFF ACCESS"` and its glowing accent dot now sit directly below
  `"WHITE LIGHT BAKERY"`; the subtitle follows.
- Login emblem enlarged to `240dp` wide / `128dp` compact cap on Android and
  `250dp` wide / `132dp` compact cap on Desktop.
- `"BAKERY MANAGEMENT"` increased to `titleSmall` semibold with `3.2.sp`
  letter-spacing and given noticeable `lampFloat` (`5.2f` phase, `4.5dp`) plus
  `lampBreathe` (up to ~4% breathing scale/opacity) on both wide and compact
  layouts. It eases back to rest on busy/error and reduced motion.
- Increased login float amplitudes on the brand heading, staff row, subtitle,
  tabs, config notice, field labels, fields, remember row, submit button and
  footer. All still settle to zero on focus, typing, press or error.
- `LampTabs` / `LampTab` in `LampLoginControls.kt` (both platforms) now use a
  full-width row with `Modifier.weight(1f)` on each tab, centered single-line
  text and full-width underlines. `IntrinsicSize.Min` was removed, fixing the
  `"Login"` / `"Sign Up"` tab clipping.

### Animated emblem replacement and headers

- `ui/WhitelightLogo.kt` and `DesktopWhitelightLogo.kt` now render
  `WhitelightLampEmblem` with the active raw lamp accent from `LocalLampAccent`
  (`lit = true`) instead of the old blue PNG. Header, desktop sidebar and owner
  dashboard now use the same animated emblem; the old `whitelight_emblem`
  resource is no longer referenced (left in place).
- Increased in-app animated emblem sizes for legibility:
  - Android top bar: `46dp` emblem with `titleMedium` brand text.
  - Desktop top bar: responsive `44dp` / `56dp` / `72dp` emblem.
  - Desktop sidebar: `48dp` collapsed / `54dp` expanded.
  - Desktop `OwnerDashboardScreen`: `44dp`.
- `LampHeaderControl` gained `showEmblem: Boolean = true`; header call sites in
  `BakeryApp.kt` and `DesktopOwnerScreen.kt` pass `showEmblem = false`, so only
  the new emblem on the left + lamp remain in the header (no duplicate emblem).

### Pull-cord reveal and blackout stars

- Both login screens add a shared `reveal` `Animatable` (`0f -> 1f` when lit,
  `1f -> 0f` on blackout) using `tween(1000, easing = FastOutSlowInEasing)`;
  reduced motion snaps to the target.
- `LampRoomBackdrop.kt` on both platforms now draws 58 fixed-seed stars with
  larger radii (`1.2dp–3.6dp`), layered soft halos and gentle drift/twinkle.
  `starVisibility = 1 - reveal * 0.94` fades them smoothly as the lamp light
  rises and brings them smoothly back on blackout. Lit radial wash and dust
  motes also scale with `reveal`.
- `LampRoomBackdrop`, `PullCordLamp` and `WhitelightLampEmblem` accept a
  `reveal: Float = 1f` parameter. The light cone, floor pool, bulb and rim fade
  in with reveal; emblem tint, rays, steam, windows and a breathing radial
  glow/scale illuminate with reveal; the login card fades, rises `28dp` and
  scales `0.97 -> 1.0` over the same eased transition.

### Vivid in-app lamp accents with preserved contrast

- `Theme.kt` / `DesktopTheme.kt` now distinguish:
  - `vividAccent`: richer saturated colour for filled buttons, borders, dots,
    selected/today states and progress. Bright amber/green/cyan/blue stay vivid
    with dark ink `onPrimary`; pink keeps white; the white shade uses a cool
    slate-tinted vivid tone.
  - `readableAccent`: deeper hue assigned to `secondary` for accent-coloured
    text/icons on white. Screen amounts, eyebrow labels, outlined buttons,
    date-picker outlined content and attendance chip text now use `secondary`.
  - Stronger tint alphas: `primaryContainer 0.24`, `secondaryContainer 0.34`,
    `surfaceVariant 0.12`, `outline 0.58`, `outlineVariant 0.34`; the white
    shade mixes a cool slate tone into its tint so borders/containers remain
    visible.
- Added `LocalLampAccent` composition local (provided by `WhitelightTheme` /
  `WhitelightDesktopTheme`) exposing the raw active accent for the in-app
  emblem.
- Header surfaces use `primaryContainer` with `4dp` elevation/shadow and a
  `2dp` full-alpha accent line; Desktop's top bar switched from `surfaceVariant`
  to `primaryContainer`. Android header spacing was tightened to fit the larger
  emblem and text alongside the lamp.
- Role/module visibility was not touched; Production Supervisor still hides
  `Stock`, `Ledger`, and `Transfers`.

## Pass 2 changes (retained)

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
  and primary-button top highlight remain. (Pass 3 supersedes the login
  `"Welcome"` heading with `"WHITE LIGHT BAKERY"` while keeping `"Sign Up"`
  for registration mode.)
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
  `ui/WhitelightLogo.kt`, and the module screens whose button/badge/border
  accents now use the theme
- `theme/Theme.kt`

Desktop (`desktopApp/src/main/kotlin/com/whitelight/bakery/desktop/`):

- Mirror of the lamp files in `lamp/`, including `LampScrollBar.kt`
- `DesktopSignInScreen.kt`, `DesktopWhitelightLogo.kt`, `Main.kt`,
  `DesktopOwnerScreen.kt`, `OwnerDashboardScreen.kt`, `DesktopThemeKit.kt`,
  `DesktopDatePicker.kt`, `DesktopAttendanceScreen.kt`,
  `DesktopOwnerControlsScreen.kt`, and module screens using theme accents
- `DesktopTheme.kt`

Shared/database directories were not modified.

## Rollback

The experiment is isolated to `ux/lamp-theme-experiment`. `main` remains
untouched at `f8b23a6`; the branch includes that commit via merge `7dcff71`, so
its diff against `main` is the lamp UI changes plus this handoff. The pass 3
code commit is `cb5cadd` (on top of the pass 2 post-merge state `08254f2`).

1. Abandon the experiment entirely:

   ```sh
   git checkout main
   git branch -D ux/lamp-theme-experiment
   git push origin --delete ux/lamp-theme-experiment
   ```

2. Drop the whole experiment while keeping current `main`: reset the branch to
   `f8b23a6` (or delete/recreate it from `main`).

   - To return to the green post-merge pass 2 state (dropping only pass 3 and
     this handoff), reset to `7dcff71` or revert `cb5cadd` and the subsequent
     handoff-only commit.
   - To keep pass 2 while dropping pass 3: `git revert --no-edit cb5cadd`.
   - To keep pass 1 (lamp login + crash fix) while dropping pass 2 + pass 3
     with `main`'s phase 26 changes retained, revert the pass 3 and pass 2 code
     commits on a branch containing current `main` and resolve handoff
     conflicts:

     ```sh
     git checkout ux/lamp-theme-experiment
     git revert --no-edit cb5cadd 94ece34 d36e4a1
     ```

   Do not revert `7dcff71`; it is the sync merge bringing `main`'s phase 26
   role/module changes into the branch. Pass 1 commits are `04fc816`
   (`feat(login)`), `65db5a0` (crash fix), `dff85ff` / `30034f1` (pass 1
   handoff). Pass 2 commits are `94ece34` and `d36e4a1`, followed by handoff
   commits `020cecb` / `08254f2`.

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
| [50373697846](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50373697846) | `cb5cadd` (pass 3) | ✅ success (`Android debug APK`, 4m 26s) | ✅ success (`Windows desktop EXE`, 3m 44s) |
| [50929128095](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50929128095) | `9a19875` (pass 4 fix) | ✅ success | ✅ success |
| [50934928289](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50934928289) | `bb603b1` (pass 5 UX fixes) | ✅ success | ✅ success |

`d36e4a1` fixes the failed `94ece34` compile errors by adding explicit
`ColorScheme` return types to the dynamic theme builders and importing
`androidx.compose.animation.core.animateFloat` in both `LampMotion.kt` files.
Run `50349180165` was green for the pre-sync branch. The branch was then merged
with `main` (`f8b23a6`) so role/module visibility fixes (including Production
Supervisor hiding Stock, Ledger and Transfers) are present. Run `50350765300`
was the green post-merge pass 2 build at `7dcff71`.

Run `50373697846` is the final green pass 3 build at `cb5cadd`; both the Android
debug APK and Windows desktop EXE jobs succeeded. Any subsequent handoff-only
commit does not change compiled sources. Re-run the workflow after any further
code change and add a new row.

Verified on 2026-12-22 for `ux/lamp-theme-experiment`. Run [50934928289](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50934928289) is green on both `Android debug APK` and `Windows desktop EXE` at commit `bb603b1`; earlier run `50929128095` was green at `9a19875`. `main` remains untouched at `f8b23a6`.

Local `./gradlew` builds were intentionally not run, per instruction to use

## Pass 4 verification

- Branch: `ux/lamp-theme-experiment`
- Trigger: GitHub Actions workflow_dispatch on `ux/lamp-theme-experiment`
- Jobs: `Android debug APK` and `Windows desktop EXE` must both pass
- Rollback: `git checkout main` to abandon; branch is isolated, `main` untouched
- Visual review items: blackout stars fade-in/out, `WHITE LIGHT BAKERY` emblem in header, larger serif brand heading, tab layout adjustments, vivid accent contrast, pausing float/breathing motion, reduced motion behavior
- CI run: Run `gh workflow run build-artifacts.yml --ref ux/lamp-theme-experiment` to trigger; monitor `gh run list --branch ux/lamp-theme-experiment -L 3` until both Android debug APK and Windows desktop EXE jobs are green.

Once green, update `.agent-drive/handoff.md` with the new commit hash and verified CI run ID so both Android debug APK
and Windows desktop EXE pass.

GitHub Actions only. CI proves both modules compile and package; on-device /
on-desktop visual review of blackout stars, the 1000ms reveal, larger serif
brand heading, tab layout, enlarged animated emblem in the header, vivid accent
contrast, pausing float/breathing motion and reduced motion still needs a manual
run of the produced APK/EXE.


GitHub Actions only. CI proves both modules compile and package; on-device /
on-desktop visual review of blackout stars, the 1000ms reveal, larger serif
brand heading, tab layout, enlarged animated emblem in the header, vivid accent
contrast, pausing float/breathing motion and reduced motion still needs a manual
run of the produced APK/EXE.
