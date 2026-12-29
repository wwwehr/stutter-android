# Stutter Android playback performance specification

Implement on [wwwehr/stutter-android, epub-library](https://github.com/wwwehr/stutter-android/tree/epub-library). Read AGENTS.md, DEVELOPMENT.md and TESTPLAN.md first. Record the starting SHA and verify the code paths below against that revision. Keep Kotlin, Compose and the native ReaderView. No framework migration or new runtime dependencies are planned.

## Objective

Make successive words appear cleanly and predictably during long fiction sessions on a Pixel 7. The reader is comfortable at 500 WPM and finds 625 fast. Preserve 25 WPM controls, current defaults, adaptive timing, typography, language handling, progress, navigation and chapter behavior. Never sacrifice a word to catch up with the clock.

The findings below come from static review. No device baseline exists yet. Measure timing and perceived clarity separately. A regular cadence alone cannot establish that the text looks sharper.

## 1. Establish the baseline

Use a release-like, profileable build. Start with 100 known tokens at 500 WPM. Confirm that the trace connects a token to its draw before scaling up. Use the same synthetic fixture, device settings, font, brightness and build configuration before and after each change.

- Give each playback run a generation ID. Record generation, chapter and token indices, target deadline, dispatch time, frame timestamp and draw time in a bounded debug buffer. Use one monotonic time base or explicitly convert clock domains. Exclude book text, titles and identifiers from logs. Disable instrumentation by default.
- Correlate draw markers with Perfetto FrameTimeline and actual presentation timestamps where available. A callback, emission or onDraw alone cannot prove a word reached the panel. Report unavailable measurements explicitly.
- Record refresh mode during playback. Test 60 Hz and 90 Hz where available. Smooth Display alone does not establish 90 Hz. Separate segments if the mode changes.
- Collect p50/p95/p99 absolute onset error in milliseconds and refresh intervals, missing token indices, duplicate advances, effective WPM, allocations, GC pauses and chapter transition latency. Count repeated frames of one word as one onset. Separate deliberate delays, user pauses and injected stalls.

Checkpoint after each stage. Retain a before/after trace and run the relevant regression tests before proceeding.

## 2. Remove repeated work from word changes — P0

Paths below are relative to app/src/main/java/org/tomasino/stutter.

**ReaderActivity.kt, ReaderScreen and AndroidView.update near lines 361–374** call appearance, flanker and language setters as the word changes. **reader/ReaderView.kt, setAppearance near lines 41–46** reapplies paint settings and clears widthCache unconditionally.

1. Add an equality guard to setAppearance. The initializer already applies the default. Ensure density, font scale and font changes still invalidate dependent metrics. Avoid repeated font resolution and logging. Guard unchanged flanker, language and word inputs. Preserve setCenterY behavior.
2. Bound the now persistent width cache. Start with 512 entries per view and measure the hit rate. Key by paint role and text, clearing on metric changes. Avoid constructing formatted paint-property strings per lookup. Compare against direct measurement if the hit rate is poor.
3. Narrow high-frequency state reads to the word display and controls that consume progress. Keep the session authoritative. Verify with recomposition counts that word changes do not repeatedly rebuild unrelated settings, covers or library UI. Keep seeking and accessibility feedback accurate.
4. Keep the existing Canvas renderer. Verify the recognition character stays anchored when alternating narrow and wide glyphs, accented text and RTL words. Preserve intentional baseline and scale differences.

**Pass** — After warm-up, 1,000 advances with unchanged settings cause zero appearance reapplications and zero width-cache clears. A real font change updates the next draw. Cache size stays bounded across chapters. Test repeated identical words as distinct token positions even when no pixels change.

## 3. Prevent missed words and timing drift — P0

**scheduler/SchedulerImpl.kt, startJob near lines 174–196** uses absolute deadlines. When multiple deadlines have passed, it can emit several tokens before another draw. **reader/ReadingSession.kt** consumes the events into state. Intermediate indices can disappear before rendering.

- Preserve cumulative deadlines and the existing wordDelayMs rules. Avoid rounding each word to a whole number of frames. For uniform pacing, retain fractional time across words. Use one timing calculation for playback and remaining-time estimates.
- Introduce an injectable frame clock with a Choreographer-backed Android implementation and a deterministic test implementation. Wake near the next deadline and align presentation with a frame. Avoid polling continuously while idle. Ensure only one component advances playback.
- Advance at most one token per frame. Require a draw acknowledgement for the pending token before advancing again, or demonstrate an equivalent guarantee. Handle identical consecutive words, detached views and canceled generations. Never block the UI thread waiting for a draw.
- For ordinary sub-frame lateness keep the original timeline. For a substantial stall, rebase future deadlines so the newly visible word gets its intended dwell. Proposed rule for intended duration D and refresh period F, schedule the next onset no earlier than actual draw time plus max(F, D − F). Preserve longer punctuation delays. Do not drain overdue tokens in a loop.
- Cancel stale callbacks on pause, seek, speed change, chapter replacement, backgrounding and destruction. Re-anchor on resume or refresh change without skipping or replaying a token unexpectedly. Keep the current word visible while paused. Preserve the existing final-word hold and auto-continue semantics. Start the hold only once the last token has drawn.

**Deterministic test** — At 500 WPM with uniform timing, draw A at 0 ms. Block the UI from 100 to 350 ms. B must draw first after recovery. C must wait at least 120 ms minus one refresh interval after B. Assert the complete index sequence, including the final word. Repeat with 150 and 500 ms stalls, punctuation, repeated words and a seek during the stall.

## 4. Reduce EPUB background contention — P1

- In reader/ReadingSession.kt, prefetch and updateWordCounts can independently tokenize the same chapter when time-left estimates are enabled. Share in-flight work by document generation, chapter and tokenization settings. Derive ChapterTiming from available tokens. Retain compact timing summaries and only a bounded working set of full chapters.
- Prioritize the requested chapter, then the next chapter, then background counting. Prevent canceled work from publishing stale results. Verify that disabling time-left stops speculative counting without disabling ordinary prefetch.
- In SchedulerImpl.computeOffsets, replace boxed delays and offsets with a single-pass LongArray if profiling confirms material allocation cost. Keep the first offset at zero. Compare every offset and the remaining-time calculation against existing fixtures. Measure long-chapter loads and speed changes separately.

**Pass** — One shared tokenization for concurrent prefetch and counting of the same key. Switching books or language mid-count never publishes old results. Verify progress restoration, chapter navigation, final-word hold and both auto-continue modes.

## 5. Evaluate perceived crispness — optional experiment

Run only after the default playback path passes. Keep experiments behind a debug flag and default them off. No automatic blanking, forced refresh mode or changes to the WPM step.

Compare the same passage at 500 WPM with zero versus one refresh interval of blank text. Keep the background, anchor, controls and layout fixed. Subtract blank time from the word interval so total playback speed stays constant. Omit blanking if the visible dwell would be too short or the frame deadline has already passed. Never leave a blank screen on pause, seek or completion. Stop if flicker is uncomfortable.

Use 600 WPM as a uniform control. At 90 Hz compare nine visible frames with eight visible plus one blank. At 60 Hz compare six visible with five visible plus one blank. Separately compare fractional and pixel-snapped anchor coordinates. Change one variable at a time. Record perceived separation, flicker and reading comfort. Keep the existing default unless the reader chooses an alternative.

## Verification and handoff

Uniform timing fixture, with adaptive delays disabled only for this test:

| WPM | Nominal ms per word | Frames at 60 Hz | Frames at 90 Hz |
|---:|---:|---:|---:|
| 450 | 133.33 | 8 | 12 |
| 500 | 120 | 7.2 | 10.8 |
| 600 | 100 | 6 | 9 |
| 625 | 96 | 5.76 | 8.64 |

Fractional values are averages. At 500 WPM and 90 Hz, ten and eleven frames per word are expected. Do not force every word to eleven frames.

1. Run existing repository tests and add fake-clock tests for both refresh rates, mode changes, cancellation, stall recovery and final-word behavior. Verify cache invalidation and chapter work sharing.
2. Run three 1,000-token trials per speed and available refresh mode. Proposed steady-state gates after warm-up are zero lost or reordered tokens, effective WPM within 1% of target and p95 absolute onset error within one refresh period. Measure against the intended timeline anchored at first presentation. Report all rebases and stalls separately, including naturally occurring stalls. Do not discard slow trials.
3. Run a 20-minute fiction EPUB session at 500 WPM with normal adaptive timing, time-left enabled and multiple chapter changes. Verify memory remains bounded, the anchor stays stable and save/resume restores the correct position. Compare actual timing against the adaptive schedule, not the base WPM.
4. Return the patch, tests, exact commands, device/build details, before/after metrics and unresolved failures. Distinguish measured results from proposed targets. Mark device checks pending if hardware or presentation data is unavailable. Do not claim a perceptual improvement from a benchmark alone.
