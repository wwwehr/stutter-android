# Stutter, Native Reader App

## Specification, v1

This document is the single source of truth for architecture, constraints, and behavior.
All implementation must conform to this spec. When in doubt, this document wins.

---

## 1. Non negotiables

* 100% native Android, Kotlin only.
* No JavaScript, no WebView, no embedded browser.
* Dedicated reader app, not an overlay.
* Plain HTTP client, no cookies, no shared browser state.
* ICU based word segmentation.
* International hyphenation is required for long words.
* Timing accuracy is a primary feature.
* Coroutines based scheduling using a monotonic clock.
* Settings stored with Jetpack DataStore.
* Content is persisted only when the user adds it to the library. Nothing is persisted in incognito mode.
* The library never leaves the device and is excluded from cloud backup.
* No network request without a user action that asks for it.
* Code under /reference must never be imported, compiled, or depended on.

Explicitly forbidden:

* WebView
* CookieManager
* Browser cookie sharing
* Background services unrelated to reading
* Storing pasted text or fetched articles without an explicit user action
* Deriving word deadlines from UI frame callbacks. Deadlines come from the monotonic clock; a frame only decides when a word that is due is shown.

---

## 2. User flows

### 2.1 Paste text

* User pastes plain text, or the address of a page, into the box at the top of the browse screen (Library or Articles) and taps Read.
* The reader opens with the text, paused at the first word.
* The reader itself has no text input: it is for reading only.

### 2.2 Share text

* App receives `ACTION_SEND` with `text/plain`.
* If content is not a URL, treat as plain text.
* If there is no text but a file is attached, open the file (2.5).

### 2.3 Share URL

* App receives URL via share.
* App fetches HTML with a plain HTTP client.
* App extracts readable content using a Readability style extractor.
* App reads extracted text.

### 2.4 Authenticated pages

* URLs requiring login will usually fail.
* App must detect likely login or paywall pages and show a clear message:

  * Suggest pasting text instead.
  * Optionally suggest sharing a PDF if supported later.

This limitation is intentional.

### 2.5 Open a file

* App receives an EPUB, plain text, or Markdown file from the file picker, `ACTION_VIEW`, or `ACTION_SEND`.
* All EPUB 2 and EPUB 3 versions are read. Features are detected, not inferred from the version.
* DRM protected, invalid, oversized, and text-free files show a clear message.
* The file name decides the format, then the declared type. Anything that is not text is read as an EPUB.
* Text files may be up to 5 MB, in UTF-8, UTF-16 with a byte order mark, or Windows-1252.
* Markdown is read without its symbols. The highest heading level used more than once starts the chapters. The title is the front matter title, the only top heading, or the file name.
* In library mode the file is added to the library. Adding it again keeps its position and bookmarks, and brings pictures, code and tables that an older version left out or flattened.
* Pictures inside an EPUB are kept, except the cover, those smaller than 120 pixels, and those used more than twice, which are ornaments. Broken pictures never fail the import.

### 2.6 Library mode and incognito mode

* Library mode is the default. Launch opens the last item, paused at its position.
* Pasted text and articles are temporary until the user chooses "Save to library".
* Both modes open the same content: EPUBs, text files, pasted text, URLs, articles, and free books. They differ only in what is kept.
* Incognito mode writes nothing about what is read. The library is hidden, not deleted.
* The mode is chosen on the browse screen, and only there. The reader shows which mode is on.
* A file opened in incognito mode may exist as a temporary cache file only while it is being parsed.
* Resetting settings does not change incognito mode.
* Switching mode leaves the browse screen open. Switching to incognito mode stores the position of the open item and closes it; unsaved text stays open.
* Switching to library mode with unsaved content open asks whether to keep it. Keep adds it at the current position, Discard closes it and the last item returns, and dismissing the question stays in incognito mode. Nothing is stored without that answer.

### 2.7 Sample content and feeds

* Both modes offer article lists from Lobsters, Hacker News, and the New York Post feed. Each list is fetched only when the user asks.
* In library mode the user can add RSS 2.0, RSS 1.0, or Atom feeds, by the feed's address or by a web page that links to one. Feeds are stored with the library and hidden in incognito mode.
* In library mode each article can be saved for offline reading without opening it. A feed item that holds the whole article (150 words or more) is read from the feed; otherwise the web page is fetched and extracted.
* An article that was saved opens from the library, with no network request.
* Both modes offer bundled lists of popular Project Gutenberg books. Only the chosen book is downloaded. In incognito mode it is not kept.
* Books follow the system language, topped up with English ones when there are fewer than ten.

### 2.8 Consistent screens

* The reader is home. Every other screen opens from it and returns to it.
* The first button, Open, opens the browse screen. It has the same name in both modes.
* The browse screen has the same parts in both modes: Back, title, and Open file; the mode switch with one line about the selected mode; the paste box; the tabs.
* The tabs are Saved, Free books, and Articles. Incognito mode hides Saved, the save buttons, the marks on saved content, and the user's own feeds.
* Saved items can be searched, filtered by kind, and grouped by recent, title, author, source, progress, or language. The filter and grouping are kept across restarts; the search is not. Every removal asks for confirmation.
* Each article list has Save all, which saves the unsaved articles one after another.
* In the reading area, a tap plays or pauses, a swipe along the text goes one sentence back or forward, and a swipe up or down changes the speed.
* A picture is shown where the text has it. It grows from the middle over the whole, darkened page, and playback waits there for a tap. Back shrinks it into the reading area. Two fingers zoom up to six times, one finger moves a zoomed picture, and then Back first undoes the zoom.
* Code and tables are shown the same way, in every mode. They scroll when they do not fit, and do not zoom.
* In Learning, pausing shows the paragraph with the current word marked instead of the word alone. Its line appears where the word was, a frame closes in on the word, the word pulses twice, and then the dimmed text around it brightens. Playback also stops at the end of every chapter whatever the setting says.
* The reader has no text input. Text and web addresses are pasted on the browse screen.
* While reading, everything except the text fades: cover, titles, buttons, sliders, and the progress line. It comes back on pause. A setting turns this off.
* A style covers every screen: page, title bar, buttons, reading area, lists, and dialogs. Styles contain no logos, characters, or artwork from any console or game.
* Ember is for reading at night: a black page, dim amber text, a red center letter, and almost no blue. Covers and pictures are dimmed and warm too. It is a choice for comfort and makes no claim about sleep.
* While reading, the page behind the reading area also darkens, and the reading area stays bright.
* Opening anything returns to the reader, paused at the first word or the saved position.
* Chapter controls appear only for documents with more than one chapter. Skipping chapters keeps the play state.
* The reader shows the hours and minutes left in the chapter and in the book, at the current speed and including pauses. Documents with one chapter show one time. A setting turns this off.

---

## 3. Architecture overview

The system is a pipeline of isolated modules.
Each module is testable in isolation.

```
Input
  -> Fetcher (optional)
  -> Extractor
  -> Language Resolver
  -> Tokenizer (ICU)
  -> Hyphenator
  -> Scheduler
  -> ReaderView
```

---

## 4. Core modules and contracts

### 4.1 Fetcher

Responsibility:

* Fetch HTML from a URL.

Requirements:

* Plain HTTP client.
* No cookies.
* Redirects capped.
* Response size capped.
* Timeouts enforced.

Output:

* Raw HTML string or error.

---

### 4.2 Extractor

Responsibility:

* Convert HTML into readable text.

Requirements:

* Readability style algorithm.
* No JavaScript execution.
* Extract:

  * Main text
  * Optional title
  * Optional language tag from HTML

Output:

```kotlin
data class ExtractedContent(
  val text: String,
  val title: String?,
  val languageTag: String?
)
```

Fallback behavior:

* If extraction fails, attempt heuristic text stripping.
* If still empty, return error.

---

### 4.3 Language resolution

Language selection order:

1. Language declared in extracted HTML.
2. User configured default language.
3. Device locale.

Language tag format:

* BCP 47 (for example `en`, `en-US`, `de`, `fr`).

---

### 4.4 Tokenizer

Responsibility:

* Split text into word tokens.

Requirements:

* Use ICU `BreakIterator`.
* Language aware.
* Preserve punctuation information needed for timing logic.

Output tokens must include:

* Original text
* Flags for sentence ending, punctuation, numeric, short word, long word
* Cues for Blaze timing: the rest after the word, quoted speech, a change of speaker, a new name

Pictures are tokens without text. They share the word index of the word after them.
Code of more than one line and tables with data are also single tokens without text, but their words still count, so that stored positions stay valid. Tables that only arrange a page (one column, long cells, nested tables, `role="presentation"`) are read as text.

---

### 4.5 Hyphenator

Responsibility:

* Split long words exceeding `maxWordLength`.

Requirements:

* International ready.
* TeX hyphenation patterns preferred.
* Language aware.
* Fallback to safe hard split if patterns unavailable.

Contract:

```kotlin
interface Hyphenator {
    fun split(word: String, languageTag: String?, maxLength: Int): List<String>
}
```

---

### 4.6 Scheduler

Responsibility:

* Emit words at precise times.

Requirements:

* Coroutine based.
* Uses a monotonic clock.
* Precomputes target timestamps.
* Corrects for drift.
* Supports pause, resume, skip, restart.
* Shows a due word on the frame nearest its deadline, and at most one word per frame.
* Pauses at every picture, block of code and table until resumed.
* In Learning, a word that was paused gets its whole time again.
* Never shows a word before the previous one was reported as drawn, so that no word is lost.
* After a stall, moves the later deadlines back. The word that appears late keeps its time, give or
  take one frame. Words are never skipped or shortened to catch up.
* A word drawn less than two refresh periods late is not a stall and moves nothing.
* While words are shown, the app asks for the highest refresh rate of the current resolution. Android
  and the user's settings have the last word, and playback is correct at any rate.

Scheduler must be UI agnostic. It knows frames and draw reports only through interfaces without
Android types.

---

### 4.7 ReaderView

Responsibility:

* Render the current word.

Requirements:

* Pure custom view.
* No TextView composition.
* Draw:

  * Left part
  * Center part
  * Remainder
  * Optional flanker
* Cache text measurements.
* Report each word once it is drawn. Never control timing otherwise.

---

### 4.8 Reading session

Responsibility:

* Drive the scheduler through the chapters of a document.

Requirements:

* Tokenize one chapter at a time, off the main thread.
* Positions are a chapter index and a word index counted before hyphenation, so that they survive
  changes to `maxWordLength`.
* The last word of a chapter stays visible for one second after it is drawn, before the next chapter starts.
* Playback pauses when the app goes to the background.
* Time left uses the same word delays as the scheduler. Words are counted in the background after a
  document is opened, and the counts are kept only in memory. A change of speed does not recount.

---

## 5. Settings model

Settings and the library are the only persisted state.
Settings are stored via DataStore, the library as files in app-private storage.

### 5.1 PlaybackOptions

Defaults and clamps are mandatory.

* `mode`: `Classic`, `Blaze` or `Learning`, default `Classic`
* `wpm`: Int, default 400, clamp 100..1200. Each mode stores its own.
* `slowStartCount`: Int, default 5, clamp 1..10
* `paragraphDelay`: Float, default 1.8, clamp 1..10
* `sentenceDelay`: Float, default 2.5, clamp 1..10
* `otherPuncDelay`: Float, default 1.5, clamp 1..10
* `shortWordDelay`: Float, default 1.3, clamp 1..10
* `longWordDelay`: Float, default 1.4, clamp 1..10
* `numericDelay`: Float, default 1.8, clamp 1..10
* `skipCount`: Int, default 10, clamp 0..100. Counts from the word on screen, playing or paused.

The delays and the slow start apply to Classic. Blaze and Learning have fixed timing: reasons to stay longer are
added up instead of multiplied, in units of the word time, and short words get nothing extra. Their
`wpm` is the speed at which a typical novel (Blaze) or non-fiction book (Learning) is read, pauses included.

### 5.2 TextHandlingOptions

* `maxWordLength`: Int, default 13, clamp 5..50
* `showFlankers`: Boolean, default false

### 5.3 LanguageOptions

* `autoDetectFromHtml`: Boolean, default true
* `defaultLanguageTag`: String?, optional

### 5.4 AppearanceOptions

Purely visual, no effect on timing.

* Base text size
* Center emphasis scale
* Font family
* Colors for background, left, center, remainder, flanker
* Letter spacing
* Padding
* Optional bold center letter
* Style of the whole app: Touch Grid (default), Touch Grid Night, Ember, Wave, Toy Box, or Classic. The colors above apply only to Classic; the other styles bring their own.

### 5.5 ReadingOptions

* `incognito`: Boolean, default false
* `autoContinueChapters`: Boolean, default true
* `showProgressBar`: Boolean, default false
* `showCover`: Boolean, default true
* `showTimeLeft`: Boolean, default true

---

## 6. Timing accuracy requirements

* Scheduler timing must be based on a monotonic clock.
* Drift over long sessions must be corrected.
* Pause and resume must not change word order or timing multipliers.
* In Classic timing, paragraph delay is multiplicative and stacks with sentence/punctuation/word timing multipliers.
* UI rendering must not influence word deadlines, except that a stall moves them back (4.6).
* The base for word times, playback, and time left is one calculation, without rounding each word to
  milliseconds or frames.

---

## 7. Definition of done

A build is considered correct only if:

* All non negotiables are satisfied.
* Core logic has unit tests:

  * Scheduler timing
  * Tokenization
  * Hyphenation
  * Language resolution
* App can:

  * Read pasted text
  * Read shared text
  * Fetch, extract, and read a URL
  * Open an EPUB and resume it after a restart
* No WebView or JavaScript exists anywhere in the codebase.
* Nothing is persisted without the user adding it to the library, and nothing at all in incognito mode.

---

## 8. Guiding principle

This app is a timing instrument, not a browser.
Correctness, predictability, and clarity beat cleverness.
