package org.tomasino.stutter.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.tomasino.stutter.R
import org.tomasino.stutter.reader.OpenDocument
import org.tomasino.stutter.settings.ReadingMode
import org.tomasino.stutter.settings.label
import org.tomasino.stutter.tokenizer.ParagraphText
import org.tomasino.stutter.tokenizer.Still
import org.tomasino.stutter.ui.theme.LocalAppStyle

/**
 * Tap to play or pause, swipe along the text for another sentence, swipe up or down for the speed.
 *
 * @param onSpeedSteps gets the steps since the swipe began, together with false, and at its start 0
 * together with true.
 */
@Composable
fun Modifier.readingGestures(
    onTap: () -> Unit,
    onPreviousSentence: () -> Unit,
    onNextSentence: () -> Unit,
    onSpeedSteps: (steps: Int, isStart: Boolean) -> Unit,
): Modifier {
    val tap by rememberUpdatedState(onTap)
    val previous by rememberUpdatedState(onPreviousSentence)
    val next by rememberUpdatedState(onNextSentence)
    val speed by rememberUpdatedState(onSpeedSteps)
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val previousLabel = stringResource(R.string.action_previous_sentence)
    val nextLabel = stringResource(R.string.action_next_sentence)
    return this
        .semantics {
            onClick { tap(); true }
            customActions = listOf(
                CustomAccessibilityAction(previousLabel) { previous(); true },
                CustomAccessibilityAction(nextLabel) { next(); true },
            )
        }
        .pointerInput(Unit) { detectTapGestures { tap() } }
        .pointerInput(isRtl) {
            var total = Offset.Zero
            var isVertical: Boolean? = null
            var steps = 0
            detectDragGestures(
                onDragStart = {
                    total = Offset.Zero
                    isVertical = null
                    steps = 0
                },
                onDragEnd = {
                    if (isVertical == false && abs(total.x) >= SENTENCE_SWIPE.toPx()) {
                        if ((total.x > 0) != isRtl) previous() else next()
                    }
                },
            ) { change, amount ->
                change.consume()
                total += amount
                // The first direction counts for the whole swipe.
                val vertical = isVertical ?: (abs(total.y) > abs(total.x)).also {
                    isVertical = it
                    if (it) speed(0, true)
                }
                val newSteps = (-total.y / SPEED_STEP.toPx()).toInt()
                if (vertical && newSteps != steps) {
                    steps = newSteps
                    speed(steps, false)
                }
            }
        }
}

private val SENTENCE_SWIPE = 48.dp
private val SPEED_STEP = 24.dp

private sealed interface Picture {
    data object Loading : Picture
    data object Failed : Picture
    class Loaded(val bitmap: ImageBitmap) : Picture
}

/**
 * A picture, code or a table over the whole, darkened page. It grows from the middle, where the eyes
 * already are, and shrinks away when [still] becomes null, before the next word appears.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalAnimationApi::class)
@Composable
fun LargeStill(
    document: OpenDocument,
    still: Still?,
    isDark: Boolean,
    onShrink: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Still needed while it disappears.
    var latest by remember(document) { mutableStateOf(still) }
    if (still != null) latest = still
    // The page is dark here in every style.
    val textColor = LocalAppStyle.current?.takeIf { it.isDark }?.readingArea?.content ?: Color.White
    BackHandler(enabled = still != null, onBack = onShrink)
    AnimatedVisibility(visible = still != null, enter = fadeIn(tween(FADE_IN_MS)), exit = fadeOut(tween(FADE_OUT_MS))) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = PAGE_DARKNESS)).then(modifier)) {
            latest?.let {
                // Each one starts unscrolled.
                key(it) {
                    BookStill(
                        document = document,
                        still = it,
                        isDark = isDark,
                        color = textColor.copy(alpha = if (it is Still.Picture) 0.6f else 0.85f),
                        grows = true,
                        modifier = Modifier
                            .animateEnterExit(
                                // A picture starts to grow by itself, as soon as it is loaded.
                                enter = if (it is Still.Picture) EnterTransition.None else scaleIn(GROWTH, SMALL_SCALE),
                                exit = scaleOut(tween(FADE_OUT_MS), targetScale = SMALL_SCALE),
                            )
                            .fillMaxSize()
                            .windowInsetsPadding(WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout)),
                    )
                }
            }
        }
    }
}

/** It stays until the reader taps, which is up to the caller. */
@Composable
fun BookStill(
    document: OpenDocument,
    still: Still,
    isDark: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    grows: Boolean = false,
) = when (still) {
    is Still.Picture -> BookPicture(document, still.index, isDark, color, modifier, grows)
    is Still.Code -> TextStill(color, modifier) {
        Text(still.text, color = color, fontFamily = FontFamily.Monospace, softWrap = false)
    }
    is Still.Table -> TextStill(color, modifier) { TableRows(still.rows, color) }
}

/** Scrolls in both directions when there is more than fits. */
@Composable
private fun TextStill(color: Color, modifier: Modifier, content: @Composable () -> Unit) {
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    Column(
        modifier = modifier.padding(PICTURE_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                // Swipes keep their other meanings while there is nothing to scroll.
                modifier = Modifier
                    .verticalScroll(vertical, enabled = vertical.maxValue > 0)
                    .horizontalScroll(horizontal, enabled = horizontal.maxValue > 0),
            ) {
                ProvideTextStyle(MaterialTheme.typography.bodyMedium) { content() }
            }
        }
        Text(stringResource(R.string.picture_continue), color = color.copy(alpha = 0.6f))
    }
}

@Composable
private fun TableRows(rows: List<List<String>>, color: Color) {
    val letterWidth = with(LocalDensity.current) { LETTER_WIDTH.toDp() }
    val widths = remember(rows, letterWidth) {
        List(rows.maxOf { it.size }) { column ->
            letterWidth * rows.maxOf { it.getOrNull(column).orEmpty().length }.coerceIn(3, MAX_COLUMN_LETTERS) + 16.dp
        }
    }
    Column {
        rows.forEachIndexed { index, row ->
            Row(modifier = Modifier.padding(vertical = 6.dp)) {
                row.forEachIndexed { column, cell ->
                    Text(
                        text = cell,
                        color = color,
                        fontWeight = if (index == 0) FontWeight.Bold else null,
                        modifier = Modifier.width(widths[column]).padding(end = 16.dp),
                    )
                }
            }
            val lineWidth = widths.fold(0.dp) { sum, width -> sum + width }
            Box(modifier = Modifier.width(lineWidth).height(1.dp).background(color.copy(alpha = 0.2f)))
        }
    }
}

/** A generous guess for one letter of the table text. */
private val LETTER_WIDTH = 9.sp
private const val MAX_COLUMN_LETTERS = 28

/**
 * The paragraph being read, which leads the eyes to the current word. Its line is placed where the
 * word was shown, as far as the area allows. A frame closes in from there on the word, the word
 * pulses twice, and only then the text around it becomes bright.
 *
 * @param focusY where the eyes are, as a distance from the top.
 */
@Composable
fun PausedParagraph(
    paragraph: ParagraphText,
    color: Color,
    markColor: Color,
    textSize: TextUnit,
    focusY: Float,
    modifier: Modifier,
) {
    val scroll = rememberScrollState()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var area by remember { mutableStateOf(IntSize.Zero) }
    var offsetY by remember { mutableIntStateOf(0) }
    // Not drawn before it is in its place, or it would jump there.
    var placedText by remember { mutableStateOf<String?>(null) }
    val arrival = remember(paragraph) { Animatable(0f) }
    val pulse = remember(paragraph) { Animatable(0f) }
    val surroundings = remember(paragraph) { Animatable(DIM_TEXT) }
    val shown = layout?.takeIf { it.layoutInput.text.text == paragraph.text }
    val wordShape = remember(shown, paragraph) { shown?.getPathForRange(paragraph.wordStart, paragraph.wordEnd) }

    LaunchedEffect(paragraph, shown, area, focusY) {
        if (shown == null || area.height == 0) return@LaunchedEffect
        val line = shown.getLineForOffset(paragraph.wordStart)
        val middle = (shown.getLineTop(line) + shown.getLineBottom(line)) / 2
        val top = paragraphTop(shown.size.height, area.height, middle, focusY)
        offsetY = top.coerceAtLeast(0)
        scroll.scrollTo(-top.coerceAtMost(0))
        placedText = paragraph.text
    }
    // Apart from the placing, so that a changed area does not start it again.
    LaunchedEffect(paragraph, placedText == paragraph.text) {
        if (placedText != paragraph.text) return@LaunchedEffect
        arrival.animateTo(1f, tween(ARRIVAL_MS))
        repeat(PULSES) {
            pulse.animateTo(1f, tween(PULSE_MS / 2))
            pulse.animateTo(0f, tween(PULSE_MS / 2))
        }
        surroundings.animateTo(1f, tween(FADE_IN_MS))
    }

    Box(
        modifier = modifier
            .onSizeChanged { area = it }
            .drawWithContent {
                drawContent()
                if (wordShape == null || placedText != paragraph.text) return@drawWithContent
                val margin = 4.dp.toPx()
                val word = wordShape.getBounds()
                    .translate(0f, (offsetY - scroll.value).toFloat())
                    .inflate(margin)
                // Scrolled out of view by hand.
                if (word.bottom < 0f || word.top > size.height) return@drawWithContent
                val start = Rect(Offset(size.width / 2, focusY), size.width * 0.45f)
                    .let { Rect(it.left, focusY - word.height * 1.5f, it.right, focusY + word.height * 1.5f) }
                val frame = lerp(start, word, arrival.value)
                    .inflate(margin * 2 * pulse.value)
                drawRoundRect(
                    color = markColor,
                    topLeft = frame.topLeft,
                    size = frame.size,
                    cornerRadius = CornerRadius(margin * 1.5f),
                    style = Stroke(2.dp.toPx()),
                )
            },
    ) {
        Text(
            text = paragraph.text,
            color = color,
            fontSize = textSize,
            lineHeight = textSize * 1.5f,
            onTextLayout = { layout = it },
            modifier = Modifier
                .offset { IntOffset(0, offsetY) }
                .verticalScroll(scroll, enabled = scroll.maxValue > 0)
                .fillMaxWidth()
                .drawWithContent {
                    if (shown == null || wordShape == null || placedText != paragraph.text) return@drawWithContent
                    drawText(shown, color.copy(alpha = color.alpha * surroundings.value))
                    drawPath(wordShape, markColor, alpha = MARK_ALPHA + (PULSE_ALPHA - MARK_ALPHA) * pulse.value)
                    clipPath(wordShape) { drawText(shown, color.copy(alpha = 1f)) }
                },
        )
    }
}

/**
 * Where a text starts so that [lineMiddle] in it comes as close to [focusY] as possible without
 * leaving a gap. Negative when it has to be scrolled.
 */
internal fun paragraphTop(textHeight: Int, areaHeight: Int, lineMiddle: Float, focusY: Float): Int {
    val room = areaHeight - textHeight
    return (focusY - lineMiddle).roundToInt().coerceIn(minOf(room, 0), maxOf(room, 0))
}

private const val ARRIVAL_MS = 350

/** Two slow pulses of a small area. More than three flashes in a second can be harmful. */
private const val PULSES = 2
private const val PULSE_MS = 400
private const val DIM_TEXT = 0.3f
private const val MARK_ALPHA = 0.35f
private const val PULSE_ALPHA = 0.8f

private const val PAGE_DARKNESS = 0.94f
private const val FADE_IN_MS = 250
private const val FADE_OUT_MS = 200
private const val SMALL_SCALE = 0.3f

/** Bounces slightly at the end. */
private val GROWTH = spring<Float>(dampingRatio = 0.7f, stiffness = 250f)

@Composable
private fun BookPicture(
    document: OpenDocument,
    image: Int,
    isDark: Boolean,
    color: Color,
    modifier: Modifier,
    grows: Boolean,
) {
    val picture by produceState<Picture>(Picture.Loading, document, image) {
        value = Picture.Loading
        val bitmap = document.readImage(image)?.let { withContext(Dispatchers.Default) { decodeImage(it) } }
        value = bitmap?.let(Picture::Loaded) ?: Picture.Failed
    }
    // Starts once there is something to see, with a slight bounce at the end.
    val scale = remember(document, image) { Animatable(if (grows) SMALL_SCALE else 1f) }
    LaunchedEffect(scale, picture) {
        if (picture is Picture.Loaded) scale.animateTo(1f, GROWTH)
    }
    var zoom by remember(document, image) { mutableStateOf(PictureZoom()) }
    var areaSize by remember { mutableStateOf(Size.Zero) }
    val isZoomed by remember(document, image) { derivedStateOf { zoom.isZoomed } }
    val bitmapSize = (picture as? Picture.Loaded)?.bitmap?.let { Size(it.width.toFloat(), it.height.toFloat()) }
    if (grows) BackHandler(enabled = isZoomed) { zoom = PictureZoom() }
    val zoomGestures = if (!grows || bitmapSize == null) {
        Modifier
    } else {
        Modifier.pointerInput(document, image, bitmapSize) {
            detectPictureZoom({ zoom.isZoomed }) { centroid, pan, change ->
                if (areaSize.minDimension <= 0f) return@detectPictureZoom
                val middle = Offset(size.width / 2f, PICTURE_PADDING.toPx() + areaSize.height / 2)
                val fit = minOf(areaSize.width / bitmapSize.width, areaSize.height / bitmapSize.height)
                zoom = zoom.after(centroid - middle, pan, change, bitmapSize * fit, areaSize)
            }
        }
    }
    Column(
        modifier = modifier.then(zoomGestures).padding(PICTURE_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { areaSize = it.toSize() },
            contentAlignment = Alignment.Center,
        ) {
            when (val shown = picture) {
                Picture.Loading -> Unit
                Picture.Failed -> Text(stringResource(R.string.picture_failed), color = color)
                is Picture.Loaded -> Image(
                    bitmap = shown.bitmap,
                    contentDescription = stringResource(R.string.label_picture),
                    contentScale = ContentScale.Fit,
                    colorFilter = pictureFilter(),
                    // White paper is glaring in the dark.
                    modifier = Modifier.matchParentSize().graphicsLayer {
                        alpha = if (isDark) DARK_ALPHA else 1f
                        scaleX = scale.value * zoom.scale
                        scaleY = scale.value * zoom.scale
                        translationX = zoom.offset.x
                        translationY = zoom.offset.y
                    },
                )
            }
        }
        // An enlarged picture covers this place.
        Text(stringResource(R.string.picture_continue), color = if (isZoomed) Color.Transparent else color)
    }
}

private val PICTURE_PADDING = 12.dp
private const val DARK_ALPHA = 0.7f

/** Shows every mode, so that it is clear that there is a choice. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReadingModeSwitch(selected: ReadingMode, onSelect: (ReadingMode) -> Unit) {
    val modes = ReadingMode.entries
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
            ) { Text(stringResource(mode.label)) }
        }
    }
}
