# Whitelight Bakery — pass 1 handoff (lamp login experiment)

Branch: `ux/lamp-theme-experiment` (created from `main`, never pushed to `main`).
Scope of pass 1: **login / sign-in views only** — Android staff app and Windows
owner desktop app. No dashboards were touched, and no top-bar lamp was added
anywhere yet.

## What changed

### New lamp theme layer (mirrored per module, following the existing
per-platform theme convention)
Android — `app/src/main/java/com/whitelight/bakery/ui/lamp/`

- `LampPalette.kt` — the six-shade cycle (blue → white → amber → cyan → pink →
  green) plus the brass "off" colour, `nextLampStage()` and the dark-room palette.
- `WhitelightLampEmblem.kt` — the `WHITE LIGHT BAKERY` emblem redrawn from the
  prototype SVG on a Canvas (disc, rings, curved lettering, laurel wreaths,
  shopfront, rays/steam, roller + whisk, `BAKERY` ribbon, `EST. 2019` plate).
  Everything is recoloured by the current lamp shade.
- `PullCordLamp.kt` — desk lamp with a clickable pull cord, knob, pulse ring,
  bulb, cone of light and floor pool; the cord follows the spring animation.
- `LampRoomBackdrop.kt` — near-black room, accent wash on the left, dust motes.
- `LampLoginControls.kt` — glass card, Login / Sign Up tabs, dark text fields,
  password visibility toggle, Remember me checkbox, primary button, notices.
- `LampLoginDemo.kt` — the scripted cursor / auto-typing demo, gated off.
- `RememberedSignIn.kt` — local "last email" memory for Remember me.

Desktop — the same six files under
`desktopApp/src/main/kotlin/com/whitelight/bakery/desktop/lamp/`, plus
`LampScrollBar.kt` (Compose Desktop has no built-in scrollbar) and a
`RememberedSignIn.kt` backed by `java.util.prefs` instead of SharedPreferences.

### Rewritten screens
- `app/src/main/java/com/whitelight/bakery/ui/SignInScreen.kt`
- `desktopApp/src/main/kotlin/com/whitelight/bakery/desktop/DesktopSignInScreen.kt`

Both keep the previous behaviour and wiring:

- Pull-cord spring (quick tug via `tween(110)`, then `spring(dampingRatio = 0.28)`
  return). Each pull advances the shade; one pull past green switches the lamp
  off and the next pull returns to blue.
- The current shade drives the lamp bulb/glow, the cone, the card accent, the
  tabs, the field focus ring and the primary button.
- Login / Sign Up tabs, the "Forgot?" notice ("Ask the owner to reset your
  password."), the password visibility toggle and Remember me are all present.
- Auth calls are **unchanged**: `state.signIn(email, password)` and
  `state.registerStaff(name, email, password)` with the same validation,
  pending-approval notice and error surfaces. Nothing in `shared/`,
  `supabase/migrations/`, RLS, RPCs, roles or stock/payment maths was modified.

### Deliberate deviations from the HTML prototype
- The screen starts **lit on blue** instead of dark, and the "off" state keeps
  the card readable at reduced accent, so a user can always sign in without
  discovering the cord first.
- The scripted cursor / auto-typing demo is **disabled by default**:
  `LampLoginDemo.ENABLED_BY_DEFAULT = false` and each screen ANDs that with
  `BuildConfig.DEBUG` (Android) or a `whitelight.lampDemo` system property
  (desktop). Release and CI builds never run it.
- "Remember me" persists **only the email address** locally; sessions were and
  remain in-memory (`Session` is never persisted), so no auth logic changed.

## Android launch crash fix (pass 1.1)

Reported: the debug APK built from `04fc816` installed cleanly but crashed
immediately on launch on a Tecno Pova Android device.

Root cause: the compact lamp sign-in layout nested the card's
`Column(...verticalScroll(scrollState))` inside an outer page
`Column(...verticalScroll(...))`. The outer scroll measures its children with
unbounded maximum height, so the inner `verticalScroll` received an infinite
height constraint and Compose threw on first measure:

`IllegalStateException: Vertically scrollable component was measured with an infinity maximum height constraints...`

Android phones always use the compact layout; desktop hits the same path when
the window is narrower than 780dp.

Fix (`65db5a0`):

- Bound the compact glass card with `.heightIn(max = maxContentHeight)` on both
  Android and Desktop, matching the wide layout. The inner card scroll always has
  a finite viewport while the outer page still scrolls the lamp/emblem and card.
- Added explicit zero-size guards before `LampRoomBackdrop` Canvas gradients and
  dust on both platforms. `PullCordLamp` and `WhitelightLampEmblem` already
  guarded zero-scale / zero-unit draws.
- Audited `RememberedSignIn` (`applicationContext` SharedPreferences),
  `BuildConfig.DEBUG`-gated demo, and the spring/tween specs; no changes needed.
  Lamp appearance and auth wiring were left unchanged.

## Rollback

Nothing outside the login views is touched, so rollback is a branch reset:

```sh
git checkout main          # leave the experiment entirely
```

Delete the branch locally and (if pushed) on the remote:

```sh
git branch -D ux/lamp-theme-experiment
git push origin --delete ux/lamp-theme-experiment
```

If the branch was already merged/reviewed and only the screens should revert:

```sh
git checkout main
git revert --no-commit <merge-or-range>
```

## CI verification

Workflow: `.github/workflows/build-artifacts.yml`
(`Android debug APK` + `Windows desktop EXE`). It triggers on pushes to `main`
and on `workflow_dispatch`, so branch builds are started explicitly:

```sh
gh workflow run build-artifacts.yml --ref ux/lamp-theme-experiment
gh run list --workflow=build-artifacts.yml --limit 5
```

Results are recorded below (update on every re-run).

| Run | Commit | Android debug APK | Windows desktop EXE |
| --- | --- | --- | --- |
| [50322677117](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50322677117) | `04fc816` | ✅ success (`BUILD SUCCESSFUL`, `:androidApp:assembleDebug`, 3m 57s) | ✅ success (`BUILD SUCCESSFUL`, `:desktopApp:packageExe`, 3m 43s) |
| [50330104006](https://github.com/Prudent66/whitelight-bakery-db/actions/runs/50330104006) | `65db5a0` | ✅ success (`Android debug APK`, 2m 51s) | ✅ success (`Windows desktop EXE`, 3m 52s) |

The `65db5a0` run includes the compact scroll-viewport crash fix and the
zero-size backdrop guards on both platforms.

Verified on 2026-12-18 for `ux/lamp-theme-experiment`. Later commits on this
branch that only touch this handoff do not change the compiled sources; re-run
the command above after any further code change and add a new row.

Local `./gradlew` builds were intentionally not run for this pass, per the
instruction to rely on GitHub Actions CI. What CI proves: both modules compile
and package (Android debug APK, Windows EXE installer). What it does **not**
prove: on-device / on-desktop visual appearance and the cord animation feel —
that still needs a manual run of the installed APK and EXE.

## Not done in pass 1 (explicitly out of scope)

- No lamp in any dashboard top bar or app shell — only the login screens.
- No change to `supabase/migrations/`, RLS, RPCs, auth logic, role permissions,
  or any stock / payment / financial calculation.
