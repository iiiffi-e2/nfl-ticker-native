# NFL Ticker: native RemoteViews + ViewFlipper proof of concept

A home screen widget whose tape of NFL scores moves by itself, with no widget updates driving the motion.

**Status:** built by GitHub Actions (`.github/workflows/build.yml`), which posts the APK as the release `latest`. Each build is first run on a device by whoever installs it.

## How it works

| Requirement | Where |
| --- | --- |
| `ViewFlipper` with `android:autoStart="true"` | `res/layout/widget_ticker.xml` |
| Translate animations as XML resources | `res/anim/ticker_in.xml`, `res/anim/ticker_out.xml` |
| `LinearInterpolator` | `android:interpolator="@android:anim/linear_interpolator"` in both |
| In `100%p → 0%p`, out `0%p → -100%p` | both files; `%p` is the flipper's own width |
| Duration and flip interval | flip every 8000 ms; the incoming slide lasts 8000 ms, so the tape never rests. The outgoing slide runs at the same speed but ends at 7936 ms (99.2% of the way), so it has always ended before the next flip. With both exactly equal, segments piled up: the flipper restarts its one shared animation while the old segment still holds it |
| Equal-width segments of several games | the tape is one drawing, 9 widget widths long, cut into 9 opaque pictures (`TickerRenderer.build`); a game can run across a cut |
| Loops through all games | games are laid around the list until the 9 widths are full, and the spare room goes evenly into the gaps, so the end meets the start |
| Scores refresh apart from the animation | `ScoreWorker` (WorkManager) calls `partiallyUpdateAppWidget()` with new pictures only; the flipper is not re-inflated |
| No frequent updates to fake motion | `updatePeriodMillis="0"`; a full `updateAppWidget()` goes out only when the widget is added, resized or restored |
| Look | a stadium LED ribbon board: a thin black strip (24 dp), unlit lamps as a dot grid, scores drawn by the app in the Doto dot-matrix font (SIL OFL, see FONT-LICENSE-OFL.txt): amber lamps, a red lamp and green clock for games in play. A font set in the layout XML did not show on Pixel Launcher, hence the pictures |
| Taps | left sixth: one segment back; right sixth: one on (`RemoteViews.showPrevious/showNext`); the tape runs on from there. Middle: a list of the games (in play, up next, final), each opening its own ESPN page. A tap cannot open the game under the finger, and a drag is not offered: the picture moves but tap areas do not, the app is never told the tape's position, and the launcher keeps sideways swipes |

The motion runs inside the launcher's process. The app's process can be dead and the tape still moves.

Scores: ESPN's public scoreboard feed, every 10 minutes while a game is live or about to start, otherwise hourly.
Android can delay background work (Doze, Battery Saver), so 10 minutes is a floor, not a promise.

## Build and install

1. Open the folder in Android Studio (Koala or newer). Let it sync; if it asks to create the Gradle wrapper, accept.
2. Run the `app` configuration on a Pixel or a Pixel emulator image (API 31 or later is best; minimum is API 26).
3. Touch and hold the home screen → Widgets → "NFL Ticker PoC" → drag "NFL Ticker" out. It defaults to 4 × 1.

To change the speed, edit `ticker_flip_interval` in `res/values/values.xml`.

## Test protocol (Pixel Launcher)

Record the screen for each step, so that a hitch can be checked frame by frame.

1. **Steady state.** Watch three full loops (9 segments × 8 s = 72 s each). Pass: constant speed, no pause, no gap between segments.
2. **The seam.** Step through a recording at a flip. Pass: the outgoing and incoming segments touch, and the game spacing across the seam equals the spacing inside a segment.
3. **Score refresh.** With the tape moving, force a refresh (`adb shell cmd jobscheduler run -f com.example.nflticker <job-id>`, or wait 10 minutes during a live game). Pass: texts change, the tape does not jump back to its first segment.
4. **Lock and unlock.** Lock for 30 s, unlock. Note what the tape does in the first interval.
5. **Leave and return.** Open an app, go home; open the app drawer, close it; swipe to another home page and back.
6. **Rotate / resize / restart launcher.** Each of these re-inflates the widget; the tape restarts at its first segment.
7. **Battery.** Leave the home screen on for 10 minutes and compare launcher CPU in `adb shell top` with the widget removed.

## What to expect, from reading AOSP's ViewFlipper and ViewAnimator (to be confirmed by the test)

These are predictions from the platform source, not observations.

- **Steady state should pass.** Both animations are linear, the same length as the interval, and one parent-width long, so segment N+1's left edge rides on segment N's right edge.
- **A hitch of about one frame at each flip is possible.** The next flip is posted `flipInterval` after the last flip, while an animation starts on the next drawn frame, so the flip can land a frame before the previous animation ends. At 8 s per width that is under a pixel or two.
- **After unlock:** `ViewFlipper` stops on screen-off and starts again on `USER_PRESENT`. On start it animates the current segment in again from the right, with nothing going out beside it. Expect one interval where the tape enters over a blank ground, then normal motion.
- **After returning to the home screen:** on a window-visibility change it shows the current segment without animating and waits one interval before the next flip. Expect the tape to stand still for up to 8 s, then move.
- **After a full update** (resize, rotation, launcher restart) it starts at the first segment, and shows the scores of the last full update until the next refresh.

If steps 4 and 5 behave as predicted, the honest summary is: continuous while the home screen stays visible, with a one-interval restart artifact each time the home screen comes back. `RemoteViews` offers no hook to remove that, since app code cannot run inside the launcher.

## Not in this proof of concept

- Responsive segment sizes (more games per segment on a wide widget): needs `RemoteViews(Map<SizeF, RemoteViews>)` on API 31+.
- Team names or logos, tapping a single game, a manual refresh control.
- Jetpack Glance: Glance has no flipper; a Glance widget would embed this layout with `AndroidRemoteViews`.
