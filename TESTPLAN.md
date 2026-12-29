# TESTPLAN.md
## Stutter, Native Reader App, Test and Verification Plan v1

This document defines the tests and checks required to verify correctness.
Any behavior not covered here is allowed to change.
Any behavior covered here must not regress.

Tests are divided into unit tests (JVM), integration tests, and manual verification.

---

## 1. Core principles

- Core logic must be testable without Android UI.
- Timing correctness is more important than visual polish.
- Tests should prefer deterministic clocks and fixtures.
- Fail fast on violations of SPEC.md non negotiables.

---

## 2. Unit tests, required

### 2.1 PlaybackOptions and clamps
Tests:
- Default values exactly match SPEC.md.
- Values below minimum clamp to minimum.
- Values above maximum clamp to maximum.
- Integer coercions behave correctly (`maxWordLength`, `skipCount`).

Acceptance:
- No setter allows an out of range value to persist.
- All defaults are correct on first launch.

---

### 2.2 Language resolution
Tests:
- HTML language tag present overrides user default.
- User default overrides device locale when HTML tag missing.
- Device locale used when both HTML and user default missing.
- Invalid or empty language tags fall back safely.

Acceptance:
- Resolved language tag is deterministic and documented.

---

### 2.3 Tokenization (ICU)
Tests:
- English sentence tokenization produces expected word boundaries.
- German compound words are treated as single tokens before hyphenation.
- French punctuation handling does not merge words incorrectly.
- Japanese or non Latin script tokenization produces non empty tokens.

Tests must verify:
- Sentence ending detection.
- Other punctuation detection.
- Numeric token detection.
- Short vs long word classification.

Acceptance:
- Tokenization output is stable across runs.
- No empty tokens are produced.

---

### 2.4 Hyphenation fallback
Tests:
- Words longer than `maxWordLength` are split.
- No segment exceeds `maxWordLength`.
- No segment is empty.
- Punctuation adjacent to long words does not break splitting.

Acceptance:
- App never crashes or overflows due to long tokens.

---

### 2.5 Hyphenation with patterns
Tests (per supported language):
- Known words split at plausible hyphenation points.
- Chosen split respects `maxWordLength`.
- Multiple split points choose the best fit, not the first blindly.

Fallback tests:
- Unknown language uses fallback splitter.

Acceptance:
- Pattern based hyphenation improves splits without breaking fallback safety.

---

### 2.6 Scheduler timing
Tests use a fake or injected monotonic clock.

Tests:
- Given a fixed token list and options, scheduler emits tokens in order.
- Pause freezes token index and time.
- Resume continues from the same token.
- Restart resets to token zero.
- Skip forward and backward move by `skipCount`.
- Paragraph boundaries apply `paragraphDelay` on top of other timing multipliers.

Drift tests:
- Over a simulated long run (for example 2 minutes), cumulative drift stays within defined tolerance (example 100 ms).

Acceptance:
- Scheduler behavior is deterministic under test, with a fake frame clock and a fake screen.
- Deadlines do not depend on the refresh rate.

Frame and stall tests, at 60 and 90 Hz:
- Every word is drawn, in order, also after stalls of 150, 250, and 500 ms.
- The word after a stall stays for its time, less one refresh period at most.
- Pace stays within 1% of the target at 450, 500, 600, and 625 WPM.
- A chapter finishes only after its last word was drawn.

---

## 3. Integration tests

### 3.1 Text to playback pipeline
Tests:
- Plain text input flows through tokenizer, scheduler, and emits events.
- Long words are split and scheduled correctly.
- Appearance changes do not affect scheduler timing.

Acceptance:
- End to end playback works without network.

---

### 3.2 Fetcher
Tests:
- Redirects stop after configured cap.
- Responses exceeding size cap are rejected.
- Timeouts trigger failure.
- No cookies are sent or stored.

Acceptance:
- Fetcher respects all constraints from SPEC.md.

---

### 3.3 Extractor
Tests using local HTML fixtures:
- Extracts main content text from a typical article.
- Extracts language tag when present.
- Falls back to heuristic extraction when main extractor fails.
- Returns error when content is effectively empty.

Acceptance:
- Extracted text is non empty for known good fixtures.
- Language tag behavior matches language resolution tests.

---

### 3.4 Login and paywall detection
Tests:
- HTML fixture representing a login page is detected.
- App surfaces the correct user facing error message.

Acceptance:
- Logged in pages do not silently fail or display junk.

---

## 4. UI and rendering tests

### 4.1 ReaderView logic
Unit tests or lightweight instrumentation tests:
- Word parts (left, center, remainder, flanker) are computed correctly.
- Text measurement cache is reused across frames.
- No crashes on rapid word updates.

Acceptance:
- Rendering logic is stable under stress.

---

### 4.2 Settings propagation
Tests:
- Changing playback settings updates scheduler behavior.
- Changing appearance settings updates rendering only.
- Changing text handling options affects token preparation.
- Paragraph boundaries are indicated on the playback progress line.

Acceptance:
- No settings change requires app restart.
- No setting affects unintended subsystems.

---

## 5. Manual verification checklist

Must be verified manually before release:

- Paste text and read works, from the box at the top of Library and of Articles. The paste button is disabled when the clipboard is empty.
- Share text into app works.
- Share public article URL works.
- Share authenticated article URL fails gracefully with message.
- Pause, resume, skip, restart work reliably.
- The reader has no text input, while playing or paused.
- While playing, the cover, titles, buttons, sliders, and progress line fade, and the text stays bright. They come back on pause. With the setting off, nothing fades.
- In each of the six styles, open the reader, Open screen, chapter list, a dialog, and Settings. Text and buttons are easy to read, and the clock and battery are visible with the phone in light and in dark mode.
- In Ember, in a dark room: nothing white or blue appears on any screen, covers and pictures are dim and warm, and the red center letter stands out from the amber.
- Color settings show only in Classic, and are the same after switching to another style and back.
- Screen stays on during playback.
- While playing with dimming on, the clock and battery are hidden and the word does not move. They come back on pause, and for a moment when swiping from the top. Check a phone with a camera cutout, upright and sideways.
- Pasted text and articles are gone after a restart unless saved to the library.
- Open an EPUB from the app, a file manager, and the share sheet.
- Open a `.txt` and a `.md` file from the app, a file manager, and the share sheet. No Markdown symbols are shown, and headings are listed as chapters.
- Sharing selected text and a URL still opens the text and the page.
- Two books keep separate positions. After a force stop the last book opens paused at the right word.
- Add, open, and remove a bookmark, in a book and in a saved article. Jump between chapters.
- Changing max word length keeps the position in a book.
- Auto-continue chapters works when on, and waits at the next chapter when off.
- The progress bar toggle does not move the reading line.
- With a cover, the word is in the middle of the space between the cover and the progress line. Without one, it is in the middle of the space above the progress line. Check landscape and large text, where the cover is left out when there is no room.
- Switching mode keeps the browse screen open. Only the Saved tab, the save buttons, and the added feeds come and go.
- Incognito: open an EPUB, a text file, pasted text, a URL, an article, and a free book. Restart and confirm nothing was kept. Switch to Library and confirm it is intact.
- Incognito: read halfway and switch to Library. Keep adds it at the same word, Discard brings back the last book, and tapping outside the question stays in incognito.
- Incognito: Lobsters, Hacker News, and New York Post lists load only after a tap, and fail gracefully offline. No save buttons and no added feeds are shown.
- Library: save an article from each list, and use Save all on one list. Turn on airplane mode and read them from the library.
- Library: the filter and grouping are the same after a restart; the search is empty.
- Library: add a feed by its address and by a website that links to it. An address without a feed shows a message in the dialog. Removing a feed keeps its saved articles.
- Library: search, filter, and each grouping show the expected headings, which stay at the top while scrolling.
- Previous and next chapter work while paused and while playing, and are disabled at the ends.
- Time left in chapter and book shows in an EPUB, and one time in an article. Both change when the speed changes, and the line fits on a narrow phone in German and in Arabic. The setting hides it.
- Sample books follow the system language. Check German, and a language without a list.
- The mode switch and the button labels in the reader fit on a narrow phone in German and Russian.
- Library: a sample book downloads, and a cancelled download leaves nothing behind.
- No overlay permissions requested.
- No analytics or tracking libraries present.

---

## 6. Regression policy

- Any failing test blocks progress to the next milestone.
- New features require new tests.
- Timing or tokenization regressions are release blockers.

---

## 7. Definition of test completeness

This test plan is complete when:
- All required unit tests exist and pass.
- Integration tests cover fetch, extract, tokenize, schedule.
- Manual checklist passes on at least one physical device and one emulator.

---

## Blaze mode, pictures, and gestures (device)

* Switch between Classic and Blaze on the reader and in settings. Each keeps its own speed.
* In Blaze, quoted speech has a slight tint in every style, light and dark.
* Open an illustrated EPUB. Playback stops at each picture, a tap continues, and the first word after it is not missed. Rotate the device while a picture is shown. The controls never flash bright around a picture. Back shrinks it, and dragging the position slider past pictures is not interrupted.
* Pinch a large picture, move it with one finger, and pinch back. Lifting the fingers never continues playback, a tap does. Back undoes the zoom first.
* Open the file of a book saved by an older version again. Its pictures appear, and position and bookmarks are unchanged.

## Learning mode, code, and tables (device)

* Pause in the middle of a paragraph. The paragraph appears with the current word marked and in view, also when it is longer than the area. A tap continues with that word.
* The eye finds the word at once: a frame closes in on it and it pulses twice before the rest brightens. Check the first and last line of a long paragraph, light and dark, and with animations turned off in Android.
* Swipe between sentences while paused. The mark follows, with the same movement.
* Open a Markdown file with code and a table. Playback stops at each, wide ones scroll sideways, and a tap continues.
* Playback stops at the end of a chapter even with "Auto-continue chapters" on.
* In the reading area: tap, swipe left and right, swipe up and down. The system back gesture still works at the edges.
* With TalkBack, the reading area offers play or pause and both sentence actions.
