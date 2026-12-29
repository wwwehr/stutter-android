package org.tomasino.stutter

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import org.tomasino.stutter.reader.ReaderView
import org.tomasino.stutter.settings.AppearanceOptions
import org.tomasino.stutter.settings.PlaybackOptions
import org.tomasino.stutter.settings.ReadingMode
import org.tomasino.stutter.tokenizer.Token
import org.tomasino.stutter.tokenizer.paragraphAt
import org.tomasino.stutter.ui.theme.StutterAndroidTheme
import kotlin.math.roundToInt
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import org.tomasino.stutter.perf.PlaybackTrace
import org.tomasino.stutter.reader.OpenRequest
import org.tomasino.stutter.reader.ReaderViewModel
import org.tomasino.stutter.reader.ReadingSession
import org.tomasino.stutter.reader.SessionState
import org.tomasino.stutter.reader.laterChaptersMs
import org.tomasino.stutter.reader.remainingTimesMs
import org.tomasino.stutter.reader.snippet
import org.tomasino.stutter.ui.ContentsSheet
import org.tomasino.stutter.ui.ContentsTab
import org.tomasino.stutter.ui.DocumentCover
import org.tomasino.stutter.ui.DocumentHeading
import org.tomasino.stutter.ui.DocumentProgressBar
import org.tomasino.stutter.library.Grouping
import org.tomasino.stutter.library.ItemFilter
import org.tomasino.stutter.library.LibraryItem
import org.tomasino.stutter.library.LibraryQuery
import org.tomasino.stutter.library.countByFilter
import org.tomasino.stutter.library.organize
import org.tomasino.stutter.samples.ArticleSource
import org.tomasino.stutter.ui.AddFeedDialog
import org.tomasino.stutter.ui.AppButton
import org.tomasino.stutter.ui.AppIconButton
import org.tomasino.stutter.ui.BookStill
import org.tomasino.stutter.ui.LargeStill
import org.tomasino.stutter.ui.PausedParagraph
import org.tomasino.stutter.ui.ReadingModeSwitch
import org.tomasino.stutter.ui.readingGestures
import org.tomasino.stutter.ui.StyledPage
import org.tomasino.stutter.ui.face
import org.tomasino.stutter.ui.theme.ButtonRole
import org.tomasino.stutter.ui.theme.LocalAppStyle
import org.tomasino.stutter.ui.theme.appStyle
import org.tomasino.stutter.ui.theme.readingTextColor
import org.tomasino.stutter.ui.theme.withStyle
import org.tomasino.stutter.ui.ArticleSaving
import org.tomasino.stutter.ui.BrowseScreen
import org.tomasino.stutter.ui.BrowseTab
import org.tomasino.stutter.ui.RemoveFeedDialog
import org.tomasino.stutter.ui.RemoveItemDialog
import org.tomasino.stutter.ui.articlesTab
import org.tomasino.stutter.ui.freeBooksTab
import org.tomasino.stutter.ui.savedTab
import org.tomasino.stutter.ui.ChapterRow
import org.tomasino.stutter.ui.KeepRow
import org.tomasino.stutter.ui.KeepDialog
import org.tomasino.stutter.ui.ModeRow
import org.tomasino.stutter.ui.TimeLeftRow
import org.tomasino.stutter.samples.gutenbergBooksFor
import androidx.compose.ui.platform.LocalConfiguration
import org.tomasino.stutter.ui.MessageDialog
import org.tomasino.stutter.ui.OpeningBookDialog

class ReaderActivity : ComponentActivity() {
    private val viewModel: ReaderViewModel by viewModels()
    private val screenshotThemeOverrideState = mutableStateOf<Boolean?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Otherwise the page would move down below the camera when the status bar hides.
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        screenshotThemeOverrideState.value = extractScreenshotThemeOverride(intent)
        // A recreated activity gets its old intent again, but the view model already handled it.
        if (savedInstanceState == null) openFromIntent(intent)
        setContent {
            val screenshotThemeOverride = screenshotThemeOverrideState.value
            // Nothing is shown until the style is known, or the default one would flash first.
            val stored by viewModel.settings.storedOptions.collectAsState(initial = null)
            val options = stored ?: return@setContent
            StutterAndroidTheme(
                style = appStyle(options.appearance.styleId),
                darkTheme = screenshotThemeOverride ?: isSystemInDarkTheme(),
                dynamicColor = screenshotThemeOverride == null,
            ) {
                ReaderScreen(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        screenshotThemeOverrideState.value = extractScreenshotThemeOverride(intent)
        openFromIntent(intent)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) viewModel.controller.onBackground()
    }

    companion object {
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_SCREENSHOT_DARK_THEME = "extra_screenshot_dark_theme"
        /** Must match the intent filters in the manifest. */
        internal val FILE_TYPES = arrayOf("application/epub+zip", "text/plain", "text/markdown", "text/x-markdown")
    }

    private fun openFromIntent(intent: Intent?) {
        val text = extractText(intent)
        val file = extractFile(intent)
        when {
            !text.isNullOrBlank() -> viewModel.open(OpenRequest.Text(text))
            file != null -> viewModel.openFile(file, intent?.type)
        }
    }

    private fun extractFile(intent: Intent?): Uri? {
        if (intent == null || intent.type !in FILE_TYPES) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            else -> null
        }
    }

    private fun extractText(intent: Intent?): String? {
        if (intent == null) return null
        val explicit = intent.getStringExtra(EXTRA_TEXT)
        if (!explicit.isNullOrBlank()) return explicit
        if (intent.action == Intent.ACTION_SEND) {
            if (intent.type?.startsWith("text/") == true) {
                return intent.getStringExtra(Intent.EXTRA_TEXT)
            }
        }
        return null
    }

    private fun extractScreenshotThemeOverride(intent: Intent?): Boolean? {
        if (intent == null) return null
        if (!intent.hasExtra(EXTRA_SCREENSHOT_DARK_THEME)) return null
        return intent.getBooleanExtra(EXTRA_SCREENSHOT_DARK_THEME, false)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReaderScreen(viewModel: ReaderViewModel) {
    if (PlaybackTrace.ENABLED) SideEffect { PlaybackTrace.count(PlaybackTrace.Counter.ScreenComposed) }
    val repository = viewModel.settings
    val controller = viewModel.controller
    val session = controller.session
    val style = LocalAppStyle.current
    val storedOptions by repository.options.collectAsState()
    val options = remember(storedOptions, style) {
        storedOptions.copy(appearance = storedOptions.appearance.withStyle(style))
    }
    val isSettingsLoaded by repository.isLoaded.collectAsState()
    val uiState by controller.state.collectAsState()
    // Changes at every word. Only the small composables below may read all of it.
    val reading = session.state.collectAsState()
    val libraryItems by viewModel.library.items.collectAsState()
    val userFeeds by viewModel.feeds.feeds.collectAsState()
    val scope = rememberCoroutineScope()
    val isDarkTheme = isSystemInDarkTheme()
    val context = LocalContext.current


    LaunchedEffect(isSettingsLoaded, isDarkTheme) {
        if (isSettingsLoaded) {
            repository.ensureInitialColorReset(storedOptions.appearance, isDarkTheme)
        }
    }

    val document by reading.select { it.document }
    val tokens by reading.select { it.tokens }
    val chapterIndex by reading.select { it.chapterIndex }
    val isPlaybackActive by reading.select { it.isPlaying }
    // Null again as soon as the reader continues, so that the place of the word is clear in time.
    val stillIndex by reading.select { state ->
        state.tokenIndex.takeIf { !state.isPlaying && state.tokens.getOrNull(it)?.still != null }
    }
    val shownStill = stillIndex?.let { tokens.getOrNull(it)?.still }
    // The back button shrinks a picture into the reading area, which gives access to the controls.
    var isStillShrunk by remember(document, stillIndex) { mutableStateOf(false) }
    // Pictures must not cover the slider while a finger drags it past them.
    var isSeeking by remember { mutableStateOf(false) }
    val isStillLarge = shownStill != null && !isStillShrunk && !isSeeking
    val isLearning = options.playback.mode == ReadingMode.Learning
    val pausedIndex by reading.select { state -> state.tokenIndex.takeIf { !state.isPlaying && !state.isLoading } }
    val pausedParagraph = remember(tokens, pausedIndex, isLearning) {
        pausedIndex?.takeIf { isLearning }?.let { paragraphAt(tokens, it, session.languageTag) }
    }
    var speedNotice by remember { mutableStateOf<Int?>(null) }
    var speedAtSwipeStart by remember { mutableIntStateOf(0) }
    LaunchedEffect(speedNotice) {
        delay(SPEED_NOTICE_MS)
        speedNotice = null
    }
    var openContentsTab by rememberSaveable { mutableStateOf<ContentsTab?>(null) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.openFile(it) }
    }
    val pickFile = {
        // Some file providers do not know the EPUB and Markdown types. The parser rejects anything else.
        filePicker.launch(ReaderActivity.FILE_TYPES + "application/octet-stream")
    }

    val buttonContainerColor = Color(options.appearance.buttonBackgroundColor)
    val buttonContentColor = Color(options.appearance.buttonTextColor)
    val buttonColors = ButtonDefaults.buttonColors(
        containerColor = buttonContainerColor,
        contentColor = buttonContentColor,
        disabledContainerColor = buttonContainerColor.copy(alpha = 0.4f),
        disabledContentColor = buttonContentColor.copy(alpha = 0.4f),
    )

    // Everything but the text fades while reading. Read while drawing, so that the fade itself does
    // not recompose the screen.
    val isDimmed = (isPlaybackActive || isStillLarge) && options.textHandling.dimUiDuringPlayback
    val chromeAlpha = animateFloatAsState(if (isDimmed) DIMMED_ALPHA else 1f, tween(FADE_MS), label = "chrome")
    val coverAlpha = animateFloatAsState(if (isDimmed) DIMMED_COVER_ALPHA else 1f, tween(FADE_MS), label = "cover")
    val chromeFade = Modifier.graphicsLayer { alpha = chromeAlpha.value }
    val coverFade = Modifier.graphicsLayer { alpha = coverAlpha.value }
    val view = LocalView.current

    DisposableEffect(view, isPlaybackActive) {
        val previousKeepScreenOn = view.keepScreenOn
        view.keepScreenOn = previousKeepScreenOn || isPlaybackActive
        onDispose {
            view.keepScreenOn = previousKeepScreenOn
        }
    }

    HideStatusBar(isHidden = isDimmed)
    SteadyRefreshRate(isActive = isPlaybackActive)

    val gestures = Modifier.readingGestures(
        onTap = session::togglePlay,
        onPreviousSentence = session::previousSentence,
        onNextSentence = session::nextSentence,
        onSpeedSteps = { steps, isStart ->
            if (isStart) speedAtSwipeStart = options.playback.wpm
            val wpm = (speedAtSwipeStart + steps * WPM_STEP)
                .coerceIn(PlaybackOptions.MIN_WPM, PlaybackOptions.MAX_WPM)
            speedNotice = wpm
            scope.launch { repository.setPlaybackOptions(options.playback.copy(wpm = wpm)) }
        },
    )

    val pageDimming = animateFloatAsState(if (isDimmed) 1f else 0f, tween(FADE_MS), label = "page")

    StyledPage(classicColor = Color(options.appearance.backgroundColor), dimming = { pageDimming.value }) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // The word must not move when the status bar hides.
                .padding(WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).asPaddingValues())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(chromeFade)
                    .animateContentSize(),
                shape = RoundedCornerShape(16.dp),
                color = if (style == null) MaterialTheme.colorScheme.surface else Color.Transparent,
                contentColor = MaterialTheme.colorScheme.run { if (style == null) onSurface else onBackground },
            ) {
                Column(
                    modifier = Modifier.padding(if (style == null) 12.dp else 0.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ModeRow(
                        incognito = uiState.incognito,
                        enabled = !isPlaybackActive,
                        colors = buttonColors,
                        onBrowse = controller::showBrowse,
                    )
                    document?.title?.let { ReadingHeading(title = it, reading = reading) }
                    KeepRow(
                        colors = buttonColors,
                        canBookmark = document?.itemId != null,
                        canSave = uiState.canSave,
                        onAddBookmark = {
                            if (controller.addBookmark()) {
                                Toast.makeText(context, R.string.status_bookmark_added, Toast.LENGTH_SHORT).show()
                            }
                        },
                        onShowBookmarks = { openContentsTab = ContentsTab.Bookmarks },
                        onSave = controller::saveToLibrary,
                    )
                }
            }
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    // The area stays bright while reading, only its border fades.
                    .then(if (style == null) Modifier else Modifier.face(style.readingArea) { chromeAlpha.value })
                    .then(gestures),
            ) {
                val readingTextColor = readingTextColor(style, options.appearance.backgroundColor)
                val density = LocalDensity.current
                val wordHeight = with(density) {
                    (options.appearance.baseTextSizeSp * options.appearance.centerScale).sp.toPx()
                } * WORD_HEIGHT_RATIO
                val areaHeight = constraints.maxHeight.toFloat()
                val wantsCover = options.reading.showCover && document?.cover != null
                val layout = wordLayout(
                    areaHeight = areaHeight,
                    wordHeight = wordHeight,
                    gap = with(density) { COVER_GAP.toPx() },
                    minCoverHeight = with(density) { MIN_COVER_HEIGHT.toPx() },
                    showCover = wantsCover,
                )
                Word(
                    session = session,
                    appearance = options.appearance,
                    showFlankers = options.textHandling.showFlankers,
                    tintSpeech = options.playback.mode == ReadingMode.Blaze,
                    isVisible = pausedParagraph == null,
                    centerY = layout.wordCenter,
                )
                val coverDocument = document
                if (shownStill != null && coverDocument != null && !isStillLarge) {
                    BookStill(
                        document = coverDocument,
                        still = shownStill,
                        isDark = style?.isDark ?: (readingTextColor == Color.White),
                        color = readingTextColor,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else if (pausedParagraph != null) {
                    PausedParagraph(
                        paragraph = pausedParagraph,
                        color = readingTextColor.copy(alpha = 0.9f),
                        markColor = Color(options.appearance.centerColor),
                        textSize = (options.appearance.baseTextSizeSp * PARAGRAPH_TEXT_SHARE).coerceAtLeast(16f).sp,
                        focusY = layout.wordCenter - with(density) { PARAGRAPH_PADDING.toPx() },
                        modifier = Modifier.fillMaxSize().padding(PARAGRAPH_PADDING),
                    )
                } else if (wantsCover && layout.coverHeight > 0f && coverDocument != null) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = COVER_GAP)
                            .height(with(density) { layout.coverHeight.toDp() })
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        DocumentCover(document = coverDocument, modifier = Modifier.fillMaxHeight().then(coverFade))
                    }
                }
                speedNotice?.let {
                    Text(
                        text = "$it ${stringResource(R.string.label_wpm)}",
                        color = readingTextColor.copy(alpha = 0.7f),
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(chromeFade)
                    .height(20.dp),
            ) {
                PositionSlider(session, reading, options.appearance, onSeeking = { isSeeking = it })
                ParagraphTicks(tokens, Color(options.appearance.remainderColor).copy(alpha = 0.75f))
            }
            if (options.reading.showTimeLeft) {
                TimeLeft(
                    reading = reading,
                    playback = options.playback,
                    color = if (style == null) {
                        Color(contrastTextColor(options.appearance.backgroundColor))
                    } else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    modifier = chromeFade,
                )
            }
            val chapters = document?.chapters.orEmpty()
            if (chapters.size > 1) {
                ChapterRow(
                    chapters = chapters,
                    chapterIndex = chapterIndex,
                    colors = buttonColors,
                    onPrevious = session::previousChapter,
                    onNext = session::nextChapter,
                    onShowContents = { openContentsTab = ContentsTab.Chapters },
                    modifier = chromeFade,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().height(96.dp).then(chromeFade),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppIconButton(
                    role = ButtonRole.Restart,
                    onClick = { session.restartChapter() },
                    modifier = Modifier.size(40.dp),
                    colors = buttonColors,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Replay,
                        contentDescription = stringResource(R.string.action_restart),
                    )
                }
                AppButton(onClick = { session.skipBack() }, role = ButtonRole.Skip, colors = buttonColors) {
                    Icon(
                        imageVector = Icons.Filled.FastRewind,
                        contentDescription = stringResource(R.string.action_skip_back),
                    )
                }
                AppIconButton(
                    modifier = Modifier.size(72.dp),
                    role = ButtonRole.Play,
                    onClick = session::togglePlay,
                    colors = buttonColors,
                    shape = RoundedCornerShape(16.dp),
                ) {
                    if (isPlaybackActive) {
                        Icon(
                            imageVector = Icons.Filled.Pause,
                            contentDescription = stringResource(R.string.action_pause),
                            modifier = Modifier.size(48.dp),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = stringResource(R.string.action_play),
                            modifier = Modifier.size(48.dp),
                        )
                    }
                }
                AppButton(onClick = { session.skipForward() }, role = ButtonRole.Skip, colors = buttonColors) {
                    Icon(
                        imageVector = Icons.Filled.FastForward,
                        contentDescription = stringResource(R.string.action_skip_forward),
                    )
                }
                AppIconButton(
                    role = ButtonRole.Settings,
                    onClick = {
                        context.startActivity(Intent(context, MainActivity::class.java))
                    },
                    colors = buttonColors,
                    modifier = Modifier.size(40.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = stringResource(R.string.action_open_settings),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().then(chromeFade),
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .then(
                            if (style == null) {
                                Modifier.background(buttonContainerColor, RoundedCornerShape(16.dp))
                            } else {
                                Modifier.face(style.readingArea)
                            },
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    ReadingModeSwitch(
                        selected = options.playback.mode,
                        onSelect = { mode -> scope.launch { repository.setReadingMode(mode) } },
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.label_wpm),
                            color = buttonContentColor,
                        )
                        Text(
                            options.playback.wpm.toString(),
                            color = buttonContentColor,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AppIconButton(
                            onClick = {
                                val nextWpm = (options.playback.wpm - WPM_STEP)
                                    .coerceIn(PlaybackOptions.MIN_WPM, PlaybackOptions.MAX_WPM)
                                scope.launch {
                                    repository.setPlaybackOptions(
                                        options.playback.copy(wpm = nextWpm)
                                    )
                                }
                            },
                            enabled = options.playback.wpm > PlaybackOptions.MIN_WPM,
                            colors = buttonColors,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Remove,
                                contentDescription = stringResource(R.string.action_decrease_wpm),
                            )
                        }
                        Slider(
                            value = options.playback.wpm.toFloat(),
                            onValueChange = { newValue ->
                                val snappedWpm = snapWpmToStep(newValue)
                                scope.launch {
                                    repository.setPlaybackOptions(
                                        options.playback.copy(wpm = snappedWpm)
                                    )
                                }
                            },
                            valueRange = PlaybackOptions.MIN_WPM.toFloat()..PlaybackOptions.MAX_WPM.toFloat(),
                            steps = ((PlaybackOptions.MAX_WPM - PlaybackOptions.MIN_WPM) / WPM_STEP) - 1,
                            colors = SliderDefaults.colors(
                                activeTrackColor = buttonContentColor,
                                inactiveTrackColor = buttonContentColor.copy(alpha = 0.35f),
                                thumbColor = buttonContentColor,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        AppIconButton(
                            onClick = {
                                val nextWpm = (options.playback.wpm + WPM_STEP)
                                    .coerceIn(PlaybackOptions.MIN_WPM, PlaybackOptions.MAX_WPM)
                                scope.launch {
                                    repository.setPlaybackOptions(
                                        options.playback.copy(wpm = nextWpm)
                                    )
                                }
                            },
                            enabled = options.playback.wpm < PlaybackOptions.MAX_WPM,
                            colors = buttonColors,
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = stringResource(R.string.action_increase_wpm),
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        if (options.reading.showProgressBar) {
            BookProgressBar(
                reading = reading,
                appearance = options.appearance,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .then(chromeFade),
            )
        }
        document?.let {
            LargeStill(
                document = it,
                still = shownStill.takeIf { isStillLarge },
                isDark = contrastTextColor(options.appearance.backgroundColor) == AndroidColor.WHITE,
                onShrink = { isStillShrunk = true },
                modifier = gestures,
            )
        }
        if (uiState.isBrowseOpen) {
            Browse(
                viewModel = viewModel,
                libraryItems = libraryItems,
                userFeeds = userFeeds,
                onOpenFile = pickFile,
            )
        }
    }

    val contentsTab = openContentsTab
    val openDocument = document
    if (contentsTab != null && openDocument != null) {
        LaunchedEffect(Unit) { session.pause() }
        ContentsSheet(
            chapters = openDocument.chapters,
            currentChapter = chapterIndex,
            initialTab = contentsTab,
            bookmarks = libraryItems.firstOrNull { it.id == openDocument.itemId }?.bookmarks,
            onJump = {
                openContentsTab = null
                session.jumpTo(it)
            },
            onRemoveBookmark = controller::removeBookmark,
            onDismiss = { openContentsTab = null },
        )
    }
    if (uiState.isImporting) OpeningBookDialog()
    uiState.message?.let { MessageDialog(it, onDismiss = controller::dismissMessage) }
}

/** Apps cannot dim the clock and the battery, only hide them. Swiping from the edge shows them for a moment. */
@Composable
private fun HideStatusBar(isHidden: Boolean) {
    val view = LocalView.current
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(window, view, isHidden) {
        val controller = WindowCompat.getInsetsController(window, view)
        if (isHidden) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        }
        onDispose { if (isHidden) controller.show(WindowInsetsCompat.Type.statusBars()) }
    }
}

/**
 * One word at a time changes so little that Android lowers the refresh rate now and then, which makes
 * the rhythm uneven. This asks for the highest rate while words are shown. Android still decides, so
 * the user's own display settings and battery saver come first.
 */
@Composable
private fun SteadyRefreshRate(isActive: Boolean) {
    val view = LocalView.current
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(window, view, isActive) {
        val rate = if (isActive) view.display?.let(::highestRefreshRate) else null
        if (rate != null) window.attributes = window.attributes.apply { preferredRefreshRate = rate }
        onDispose {
            if (rate != null) window.attributes = window.attributes.apply { preferredRefreshRate = 0f }
        }
    }
}

/** Without changing the resolution, which would make the screen flicker. */
private fun highestRefreshRate(display: Display): Float {
    val current = display.mode
    return display.supportedModes
        .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        .maxOfOrNull { it.refreshRate } ?: current.refreshRate
}

/** Reads one part of the state, so that the caller is not composed again when only others change. */
@Composable
private fun <T> State<SessionState>.select(part: (SessionState) -> T): State<T> =
    remember(this) { derivedStateOf { part(value) } }

/**
 * The current word. It goes from the session to the view without composition, so that a word shown
 * in a frame callback is drawn in that same frame.
 */
@Composable
private fun Word(
    session: ReadingSession,
    appearance: AppearanceOptions,
    showFlankers: Boolean,
    tintSpeech: Boolean,
    isVisible: Boolean,
    centerY: Float,
) {
    if (PlaybackTrace.ENABLED) SideEffect { PlaybackTrace.count(PlaybackTrace.Counter.WordComposed) }
    var view by remember { mutableStateOf<ReaderView?>(null) }
    AndroidView(
        // In a layer of its own, because everything in a layer is recorded again when a part changes.
        modifier = Modifier.fillMaxSize().graphicsLayer(),
        factory = { context -> ReaderView(context).also { view = it } },
        update = {
            it.setAppearance(appearance)
            it.setShowFlankers(showFlankers)
            it.setCenterY(centerY)
            it.isWordVisible = isVisible
        },
    )
    val shownView = view ?: return
    LaunchedEffect(session, shownView, tintSpeech) {
        shownView.onWordDrawn = session::onDrawn
        withContext(Dispatchers.Main.immediate) {
            session.state.collect { shownView.show(it, session.languageTag, tintSpeech) }
        }
    }
}

private fun ReaderView.show(reading: SessionState, languageTag: String?, tintSpeech: Boolean) {
    setLanguageTag(languageTag)
    setWord(
        current = reading.tokens.getOrNull(reading.tokenIndex)?.text.orEmpty(),
        next = reading.tokens.getOrNull(reading.tokenIndex + 1)?.text,
        tokenIndex = reading.tokenIndex,
        presentation = reading.presentation,
        isSpeech = tintSpeech && reading.tokens.getOrNull(reading.tokenIndex)?.cues?.isSpeech == true,
    )
}

@Composable
private fun ReadingHeading(title: String, reading: State<SessionState>) =
    DocumentHeading(title = title, progress = reading.value.progress)

@Composable
private fun BookProgressBar(reading: State<SessionState>, appearance: AppearanceOptions, modifier: Modifier) =
    DocumentProgressBar(
        progress = reading.value.progress,
        color = Color(appearance.centerColor),
        trackColor = Color(appearance.remainderColor).copy(alpha = 0.25f),
        modifier = modifier,
    )

@Composable
private fun PositionSlider(
    session: ReadingSession,
    reading: State<SessionState>,
    appearance: AppearanceOptions,
    onSeeking: (Boolean) -> Unit,
) {
    val state = reading.value
    Slider(
        value = tokenIndexToFraction(state.tokenIndex, state.tokens.size),
        onValueChange = { fraction ->
            val current = session.state.value
            if (current.tokens.isEmpty()) return@Slider
            onSeeking(true)
            val targetIndex = fractionToTokenIndex(fraction, current.tokens.size)
            if (targetIndex != current.tokenIndex) session.seekToToken(targetIndex)
        },
        onValueChangeFinished = { onSeeking(false) },
        valueRange = 0f..1f,
        enabled = state.tokens.isNotEmpty(),
        colors = SliderDefaults.colors(
            activeTrackColor = Color(appearance.centerColor),
            inactiveTrackColor = Color(appearance.remainderColor).copy(alpha = 0.25f),
            thumbColor = Color(appearance.buttonTextColor),
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Marks where paragraphs end on the slider. In its own layer, so that a moving slider does not redraw it. */
@Composable
private fun ParagraphTicks(tokens: List<Token>, color: Color) {
    val positions = remember(tokens) {
        tokens.mapIndexedNotNull { index, token ->
            if (token.isParagraphEnd && index < tokens.lastIndex) (index + 1).toFloat() / tokens.size else null
        }
    }
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 10.dp)
            .graphicsLayer()
            .clipToBounds(),
    ) {
        val centerY = size.height / 2f
        val tickHeightPx = 4f
        positions.forEach { fraction ->
            val x = size.width * fraction.coerceIn(0f, 1f)
            drawLine(
                color = color,
                start = Offset(x, centerY - (tickHeightPx / 2f)),
                end = Offset(x, centerY + (tickHeightPx / 2f)),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }
}

@Composable
private fun TimeLeft(reading: State<SessionState>, playback: PlaybackOptions, color: Color, modifier: Modifier) {
    val state = reading.value
    val chapterCount = state.document?.chapters?.size ?: return
    if (state.tokens.isEmpty()) return
    val remaining = remember(state.tokens, playback) { remainingTimesMs(state.tokens, playback) }
    val laterMs = remember(state.chapterTimings, state.chapterIndex, chapterCount, playback) {
        laterChaptersMs(state.chapterTimings, state.chapterIndex, chapterCount, playback)
    }
    val chapterMs = remaining[state.tokenIndex.coerceIn(remaining.indices)]
    TimeLeftRow(
        chapterMs = chapterMs,
        bookMs = laterMs?.let { chapterMs + it },
        hasChapters = chapterCount > 1,
        color = color,
        modifier = modifier,
    )
}

private fun contrastTextColor(backgroundColor: Int): Int {
    val red = AndroidColor.red(backgroundColor) / 255.0
    val green = AndroidColor.green(backgroundColor) / 255.0
    val blue = AndroidColor.blue(backgroundColor) / 255.0
    val linearRed = if (red <= 0.03928) red / 12.92 else Math.pow((red + 0.055) / 1.055, 2.4)
    val linearGreen = if (green <= 0.03928) green / 12.92 else Math.pow((green + 0.055) / 1.055, 2.4)
    val linearBlue = if (blue <= 0.03928) blue / 12.92 else Math.pow((blue + 0.055) / 1.055, 2.4)
    val luminance = 0.2126 * linearRed + 0.7152 * linearGreen + 0.0722 * linearBlue
    return if (luminance > 0.5) AndroidColor.BLACK else AndroidColor.WHITE
}

private fun snapWpmToStep(value: Float): Int {
    val stepOffset = ((value - PlaybackOptions.MIN_WPM) / WPM_STEP.toFloat()).roundToInt()
    val snapped = PlaybackOptions.MIN_WPM + (stepOffset * WPM_STEP)
    return snapped.coerceIn(PlaybackOptions.MIN_WPM, PlaybackOptions.MAX_WPM)
}

private fun tokenIndexToFraction(index: Int, totalTokens: Int): Float {
    if (totalTokens <= 1) return 0f
    val clampedIndex = index.coerceIn(0, totalTokens - 1)
    return clampedIndex.toFloat() / (totalTokens - 1).toFloat()
}

private fun fractionToTokenIndex(fraction: Float, totalTokens: Int): Int {
    if (totalTokens <= 1) return 0
    val clamped = fraction.coerceIn(0f, 1f)
    return (clamped * (totalTokens - 1).toFloat()).roundToInt()
}

private const val WPM_STEP = 25
private const val FADE_MS = 400

/** The size of the paragraph shown on pause, compared to that of a single word. */
private const val PARAGRAPH_TEXT_SHARE = 0.5f
private val PARAGRAPH_PADDING = 16.dp
private const val SPEED_NOTICE_MS = 1_000L
private const val DIMMED_ALPHA = 0.22f
/** Covers are often bright and sit right above the word. */
private const val DIMMED_COVER_ALPHA = 0.12f
private val MIN_COVER_HEIGHT = 72.dp
private val COVER_GAP = 16.dp

/** The height of a word, as a share of its text size, for common fonts (ascent plus descent). */
private const val WORD_HEIGHT_RATIO = 1.2f

/** [coverHeight] is 0 when there is no cover or no room for one. Both are in pixels from the area's top. */
internal data class WordLayout(val coverHeight: Float, val wordCenter: Float)

/**
 * With a cover, it takes the top part of the word area and the word sits in the middle of the
 * space between the cover and the bottom of the area. Without one, the word is in the middle.
 */
internal fun wordLayout(
    areaHeight: Float,
    wordHeight: Float,
    gap: Float,
    minCoverHeight: Float,
    showCover: Boolean,
): WordLayout {
    val centred = WordLayout(coverHeight = 0f, wordCenter = areaHeight / 2)
    if (!showCover) return centred
    // The cover gets what is left after keeping room for the word with a gap above and below it.
    val coverHeight = minOf(areaHeight * COVER_SHARE, areaHeight - gap * 3 - wordHeight * 2)
    if (coverHeight < minCoverHeight) return centred
    val coverBottom = gap + coverHeight
    return WordLayout(coverHeight = coverHeight, wordCenter = coverBottom + (areaHeight - coverBottom) / 2)
}

/** The largest share of the word area the cover may take. */
private const val COVER_SHARE = 0.5f

/** Connects the browse screen to the controller. In incognito mode it offers no way to save. */
@Composable
private fun Browse(
    viewModel: ReaderViewModel,
    libraryItems: List<LibraryItem>,
    userFeeds: List<ArticleSource>,
    onOpenFile: () -> Unit,
) {
    val controller = viewModel.controller
    val uiState by controller.state.collectAsState()
    val incognito = uiState.incognito
    var tab by rememberSaveable { mutableStateOf(BrowseTab.Saved) }
    val options by viewModel.settings.options.collectAsState()
    val scope = rememberCoroutineScope()
    // Filter and grouping last across restarts; the search lasts only while the app is open.
    val filter = ItemFilter.entries.firstOrNull { it.name == options.reading.libraryFilter } ?: ItemFilter.All
    val grouping = Grouping.entries.firstOrNull { it.name == options.reading.libraryGrouping } ?: Grouping.Recent
    var search by rememberSaveable { mutableStateOf("") }
    var itemToRemove by remember { mutableStateOf<LibraryItem?>(null) }
    var feedToRemove by remember { mutableStateOf<ArticleSource?>(null) }

    val query = LibraryQuery(filter, grouping, search)
    val groups = remember(libraryItems, query) { organize(libraryItems, query) }
    // Empty in incognito mode, so that the marks do not reveal what the library holds.
    val savedSourceIds = remember(libraryItems, incognito) {
        if (incognito) emptySet() else libraryItems.mapNotNull { it.sourceId }.toSet()
    }
    val shownTab = if (incognito && tab == BrowseTab.Saved) BrowseTab.Articles else tab
    var isAskingToKeep by rememberSaveable { mutableStateOf(false) }
    val setIncognito = { value: Boolean -> scope.launch { viewModel.settings.setIncognito(value) } }
    val samples = gutenbergBooksFor(LocalConfiguration.current.locales[0].toLanguageTag(), viewModel.gutenbergBooks)

    BrowseScreen(
        incognito = incognito,
        onIncognitoChange = { if (!it && uiState.hasUnsaved) isAskingToKeep = true else setIncognito(it) },
        tabs = if (incognito) BrowseTab.entries - BrowseTab.Saved else BrowseTab.entries,
        selected = shownTab,
        onSelect = { tab = it },
        onOpenFile = onOpenFile,
        onRead = controller::openTextOrUrl,
        onBack = controller::hideBrowse,
    ) {
        when (shownTab) {
            BrowseTab.Saved -> savedTab(
                hasItems = libraryItems.isNotEmpty(),
                groups = groups,
                counts = countByFilter(libraryItems),
                query = query,
                onQueryChange = {
                    search = it.search
                    if (it.filter != filter || it.grouping != grouping) {
                        scope.launch { viewModel.settings.setLibraryView(it.filter.name, it.grouping.name) }
                    }
                },
                onOpen = controller::openItem,
                onRemove = { itemToRemove = it },
            )
            BrowseTab.FreeBooks -> freeBooksTab(
                samples = samples,
                savedSourceIds = savedSourceIds,
                download = uiState.download,
                onOpenSample = controller::openGutenbergBook,
                onCancelDownload = controller::cancelDownload,
            )
            BrowseTab.Articles -> articlesTab(
                sources = ArticleSource.BUILT_IN + if (incognito) emptyList() else userFeeds,
                articles = uiState.articles,
                saving = if (incognito) null else ArticleSaving(savedSourceIds, uiState.savingArticles, controller::saveArticle, controller::saveArticles),
                onLoad = controller::loadArticles,
                onOpen = controller::openArticle,
                onAddFeed = if (incognito) null else controller::showFeedDialog,
                onRemoveFeed = { feedToRemove = it },
            )
        }
    }

    if (isAskingToKeep) {
        val reading by controller.session.state.collectAsState()
        val leave = { keep: Boolean ->
            isAskingToKeep = false
            controller.leaveIncognito(keep)
            setIncognito(false)
        }
        KeepDialog(
            name = reading.document?.title ?: snippet(reading.tokens, 0),
            onKeep = { leave(true) },
            onDiscard = { leave(false) },
            onDismiss = { isAskingToKeep = false },
        )
    }
    itemToRemove?.let { item ->
        RemoveItemDialog(
            item = item,
            onConfirm = {
                itemToRemove = null
                controller.deleteItem(item.id)
            },
            onDismiss = { itemToRemove = null },
        )
    }
    feedToRemove?.let { source ->
        RemoveFeedDialog(
            source = source,
            onConfirm = {
                feedToRemove = null
                controller.removeFeed(source)
            },
            onDismiss = { feedToRemove = null },
        )
    }
    uiState.feedDialog?.let { dialog ->
        AddFeedDialog(dialog, onAdd = controller::addFeed, onDismiss = controller::hideFeedDialog)
    }
}
