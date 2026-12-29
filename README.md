# Stutter for Android

![Stutter: speed reading with RSVP](assets/play-store/feature-graphic-1024x500.png)

**Read a book on your phone, one word at a time.** Race through a thriller, or take your time with
something you want to remember.

Stutter shows each word in the same spot, so your eyes stay still and the text comes to you. This is
called [Rapid Serial Visual Presentation](https://en.wikipedia.org/wiki/Rapid_serial_visual_presentation)
(RSVP). Open a book, tap, and read.

Free and open source. No account, no ads, no tracking.

## Why Stutter
- **Made for whole books.** Open EPUB, text, and Markdown files, or download free books from Project
  Gutenberg inside the app. Every book keeps its place and its bookmarks.
- **A mode for every kind of reading.** Blaze for fun, Learning for study, Classic to tune it all yourself.
- **Honest speed.** In Blaze and Learning, the number you set includes the pauses. In whole books, 400 in
  Blaze came out at 394 to 403 words per minute, and 200 in Learning at 197 to 204.
- **Nothing gets lost.** Pictures, code, and tables fill the screen and wait for you. If your phone
  hiccups, Stutter waits instead of skipping a word.
- **Yours alone.** Your library stays on your phone.

## Pick your mode

| | Blaze | Learning | Classic |
|---|---|---|---|
| **For** | Novels and light reading | Things you want to remember | Your own rhythm |
| **Starts at** | 450 words per minute | 200 words per minute | 400, before pauses |
| **Pauses** | Short ones that keep the flow | About half a second after each sentence | You set every delay |
| **Extra** | Tints dialogue, and pauses before a new speaker | Pausing shows the paragraph and leads your eye to the word | Slow start |
| **End of a chapter** | Reads on, or stops if you prefer | Always stops | Reads on, or stops if you prefer |

Each mode remembers its own speed.

## Reading is all gestures
- **Tap** to play or pause.
- **Swipe right or left** to go one sentence back or forward.
- **Swipe up or down** to go faster or slower.
- **Pinch** a picture to zoom in, and tap to read on.

While you read, everything except the text fades and the status bar hides.

## Six looks, one for the night
**Ember** is a black page with dim amber text and almost no blue, for reading in the dark. Touch Grid,
Touch Grid Night, Wave, and Toy Box are inspired by handheld consoles. Classic is plain, and lets you pick
a color scheme or your own colors.

## Your library
- Read several books at once. The app opens where you left off.
- Jump to any chapter or bookmark, and see the time left in the chapter and in the book.
- Save articles for offline reading, from Lobsters, Hacker News, the New York Post, or any RSS or Atom feed
  you add.
- Search, filter, and group by title, author, source, progress, or language.

## Get it
This version has no ready-made download yet. To build it, you need the Android SDK and a JDK:

```
git clone https://github.com/wwwehr/stutter-android.git
cd stutter-android
make doctor
make build
adb install app/build/outputs/apk/debug/app-debug.apk
```

Stutter needs Android 7.0 or newer. A version you build cannot be installed over one from a store: Android
asks you to remove that one first, which deletes its settings and any library it has.

This is a fork of [Stutter by James Tomasino](https://github.com/jamestomasino/stutter-android), who created
the app. The original is on [Google Play](https://play.google.com/store/apps/details?id=org.tomasino.stutter)
and [F-Droid](https://f-droid.org/packages/org.tomasino.stutter/), without the library, modes, and styles
described here.

## What you can open

### Open an EPUB
Open an EPUB from the app, a file manager, or the share sheet. All EPUB 2 and EPUB 3 versions are supported.
Books with copy protection (DRM) cannot be opened.

### Open a text or Markdown file
Open a plain text (`.txt`) or Markdown (`.md`) file of up to 5 MB the same three ways. Markdown symbols are
removed, and headings become chapters. If a file manager does not offer Stutter for a Markdown file, open it
from the app.

### Paste text
Paste any plain text, or a web address, into the box on the **Open** screen, and tap **Read**.

### Share text
Share selected text from another app to Stutter.

### Share URL
Share a public article URL to Stutter.  
The app will fetch the page and extract the main readable content.

Authenticated or paywalled pages usually cannot be fetched by URL alone.  
In those cases, paste text instead.

## Languages
- The app is available in 18 languages, among them English, Arabic, Hindi, Russian, Thai, and Vietnamese. Many of the
  newer texts still need a check by native speakers. Corrections are welcome.
- Words are separated correctly in languages without spaces, and right-to-left text works.
- Long words are split by the rules of their language.
- The language comes from the text itself, then from your default language, then from your phone.

## Privacy
- No cookies.
- No shared browser state.
- No analytics.
- No tracking.
- Nothing is saved unless you add it to your library.
- Your library stays on your device. It is excluded from Android cloud backups.

Pasted text, shared text, and web articles are gone when you close the app, unless you choose **Save to library**.

### Incognito mode
Tap **Open** and choose **Incognito** to save nothing at all. You can still read books, pasted text, web
pages, and articles, but none of them, nor your place in them, is kept. If something is open when you
switch back to **Library**, the app asks whether to keep it.
Your existing library is hidden, not deleted. A file opened in this mode is copied to a temporary
file while it loads, and that file is deleted as soon as it is open.

### When the app uses the network
The app connects to the internet only when you ask it to:
- Opening a URL contacts that website.
- Loading an article list contacts only that list's site: `lobste.rs` for Lobsters, `hn.algolia.com` for Hacker News, `nypost.com` for the New York Post, or the site of a feed you added.
- Adding a feed contacts the address you typed, and the feed it links to.
- Opening or saving an article from a list contacts the article's website, unless the feed already contained the whole article.
- Downloading a free book contacts `gutenberg.org`.

## What the research says
RSVP apps often promise twice the speed with nothing lost. The studies do not support that, so here is what
they found and what Stutter does about it.

| Finding | What Stutter does |
|---|---|
| Understanding drops as speed goes up. With about 210 students and one long article, it was clearly below page reading at a setting of 400, which was really 305 words per minute with pauses ([Di Nocera et al. 2018](https://iris.uniroma1.it/retrieve/e3835320-f382-15e8-e053-a505fe0a3de9/Di-Nocera_Rapid_2018.pdf)). | Learning starts at 200. Blaze is for books where missing a detail does not matter. |
| The speed on the dial is not the speed you read. In the same study, 350 was really 265. | In Blaze and Learning, the number includes the pauses. |
| Readers liked extra time at punctuation, in a small study. It did not clearly improve understanding ([Castelhano & Muter 2001](https://static1.squarespace.com/static/5b316a4de17ba35691dabf1f/t/5cd46ede24a694d84bee6e2a/1557425890280/CastelhanoMuter2001.pdf)). | Every mode can pause at the end of a sentence, and Learning rests longest. |
| On a page, people often look back at the end of a sentence ([Tiffin-Richards & Schroeder 2018](https://www.psych.uni-goettingen.de/de/education/archive/publikationen/tiffinrichards_schroeder_2018_the_development_of_wrapup_processes_in_text_reading.pdf)). One word at a time takes that away. | A swipe goes back one sentence. In Learning, pausing shows the paragraph. |
| Even at normal speed, readers remembered fewer details than on a page: 60% against 72%. Understanding what the text implied did not differ. They also blinked about half as often ([Benedetto et al. 2015](https://www.tsw.it/wp-content/uploads/Rapid-serial-visual-presentation-in-reading-The-case-of-Spritz-1.pdf)). | For an exam, read the page. If your eyes feel dry, pause and blink. |
| Coloring or aligning one letter made no measurable difference, in a test with 17 people ([Kosch et al. 2020](https://arxiv.org/pdf/2010.07703)). | The colored letter is there because it looks good and marks the spot. |
| Warm colors are not proven to help you sleep. In a week-long trial with 167 students, the iPhone's Night Shift made no difference ([Duraccio et al. 2021](https://gwern.net/doc/zeo/2021-duraccio.pdf)). | Ember is for comfort. Turn the brightness down too. |

Most of these studies are small, and used students who were new to RSVP. None followed experienced readers
through whole books. The exact timing in Blaze and Learning is our own judgment, not something a study proved,
so set the speed that feels right to you.

<details>
<summary>More reading</summary>

- [Optimizing the reading of electronic text using rapid serial visual presentation](https://www.tandfonline.com/doi/abs/10.1080/01449290110069400)
- [Parafoveal perception during sentence reading? An ERP paradigm using rapid serial visual presentation (RSVP) with flankers](https://onlinelibrary.wiley.com/doi/full/10.1111/j.1469-8986.2010.01082.x)
- [Temporary suppression of visual processing in an RSVP task: an attentional blink?](https://pubmed.ncbi.nlm.nih.gov/1500880/)
- [The more your mind wanders, the smaller your attentional blink: An individual differences study](https://journals.sagepub.com/doi/10.1080/17470218.2014.940985)
- [The Relationship between Reading Strategy Use and Reading Comprehension as Mediated by Reading Rate: The Case of Eye Movement Training by Rapid Serial Visual Presentation (RSVP)](https://eric.ed.gov/?id=EJ1283679)
- [Rapid serial visual presentation in reading: The case of Spritz](https://www.sciencedirect.com/science/article/pii/S0747563214007663)
- [Capturing and holding attention: The impact of emotional words in rapid serial visual presentation](https://link.springer.com/article/10.3758/MC.36.1.182)
- [Perceptual and cognitive factors imposing “speed limits” on reading rate: a study with the rapid serial visual presentation](https://journals.plos.org/plosone/article?id=10.1371/journal.pone.0153786)

</details>

## Take part
Fixes, better translations, and ideas are welcome as pull requests.

- `DEVELOPMENT.md`: how to build and test.
- `SPEC.md`: how the app should behave.
- `BLAZE-MODE.md` and `LEARNING-MODE.md`: the ideas behind the modes.
- `RELEASE.md`: how releases are made.

## Privacy Policy

Stutter collects no user data. Nothing about your usage is transferred to any server. Saved books, reading positions, and bookmarks stay on your device, and incognito mode saves none of them. It can be used offline.

## License

[GPL3](LICENSE)
