package org.tomasino.stutter.reader

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.View
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import org.tomasino.stutter.R
import org.tomasino.stutter.perf.PlaybackTrace
import org.tomasino.stutter.reader.WidthCache.Role
import org.tomasino.stutter.settings.AppearanceOptions
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

class ReaderView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {
    private val leftPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flankerPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val widthCache = WidthCache()
    private val layoutCalculator = WordLayoutCalculator()

    private var appearance = AppearanceOptions.DEFAULT
    private var density = 0
    private var fontScale = 0f
    private var currentText: String = ""
    private var parts = WordParts("", "", "")
    private var tokenIndex = 0
    private var nextText: String? = null
    private var showFlankers: Boolean = false
    private var isSpeech: Boolean = false
    private var isRtl: Boolean = false
    private var isLanguageSet = false
    private var languageTag: String? = null

    /** For tests. */
    internal var appearanceChanges = 0
        private set
    internal val widthCacheClears: Int get() = widthCache.clears
    internal val widthCacheSize: Int get() = widthCache.size

    init {
        // For devices where every view votes for the refresh rate. Counts only when it is drawn.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            requestedFrameRate = REQUESTED_FRAME_RATE_CATEGORY_HIGH
        }
        applyAppearance(appearance)
    }

    fun setAppearance(options: AppearanceOptions) {
        if (options == appearance) return
        appearance = options
        refreshAppearance()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        val current = resources.configuration
        if (current.densityDpi != density || current.fontScale != fontScale) refreshAppearance()
    }

    private fun refreshAppearance() {
        applyAppearance(appearance)
        widthCache.clear()
        PlaybackTrace.count(PlaybackTrace.Counter.WidthClear)
        invalidate()
    }

    /**
     * Where the middle of the word goes, in pixels from the top of this view. Null centres it in the
     * view. Lets the reading line stay at the middle of the screen while the controls around it change.
     */
    fun setCenterY(centerY: Float?) {
        if (centerY == this.centerY) return
        this.centerY = centerY
        invalidate()
    }

    private var centerY: Float? = null

    /** An invisible word still counts as drawn, so that playback can go on from it. */
    var isWordVisible = true
        set(value) {
            if (value == field) return
            field = value
            invalidate()
        }

    fun setShowFlankers(show: Boolean) {
        if (show == showFlankers) return
        showFlankers = show
        invalidate()
    }

    /**
     * Called once for every presentation, after the frame that drew it, with the time of drawing.
     * Never called while drawing, so that it may do more work.
     */
    var onWordDrawn: ((presentation: Long, timeNanos: Long) -> Unit)? = null

    private var presentation = 0L
    private var drawnPresentation = 0L
    private var drawnAt = 0L
    private val reportDrawn = Runnable { onWordDrawn?.invoke(drawnPresentation, drawnAt) }

    /**
     * A new [presentation] is drawn and reported even when the text stays the same. [tokenIndex] is
     * the position of the word in its chapter. [isSpeech] tints the word.
     */
    fun setWord(current: String, next: String?, tokenIndex: Int = 0, presentation: Long = 0, isSpeech: Boolean = false) {
        val isSameText = current == currentText
        val isSamePresentation = presentation == this.presentation && tokenIndex == this.tokenIndex
        if (isSameText && next == nextText && isSamePresentation && isSpeech == this.isSpeech) return
        this.presentation = presentation
        this.tokenIndex = tokenIndex
        this.isSpeech = isSpeech
        if (!isSameText) {
            currentText = current
            parts = layoutCalculator.split(current)
        }
        nextText = next
        invalidate()
        reportIfWithoutArea()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        reportIfWithoutArea()
    }

    /** A view without room is never drawn, and playback would wait for it forever. */
    private fun reportIfWithoutArea() {
        if (isLaidOut && (width == 0 || height == 0)) postOnAnimation { markDrawn() }
    }

    private fun markDrawn() {
        if (presentation == drawnPresentation) return
        drawnPresentation = presentation
        drawnAt = System.nanoTime()
        post(reportDrawn)
    }

    fun setLanguageTag(languageTag: String?) {
        if (isLanguageSet && languageTag == this.languageTag) return
        isLanguageSet = true
        this.languageTag = languageTag
        isRtl = resolveIsRtl(languageTag)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (currentText.isEmpty()) return
        if (PlaybackTrace.ENABLED) PlaybackTrace.refreshRate(display?.refreshRate ?: 0f)
        PlaybackTrace.beginDraw(tokenIndex)
        if (isWordVisible) drawWord(canvas)
        PlaybackTrace.endDraw()
        markDrawn()
    }

    private fun drawWord(canvas: Canvas) {
        val leftText = if (isRtl) parts.right else parts.left
        val rightText = if (isRtl) parts.left else parts.right
        val leftPaintUsed = if (isRtl) rightPaint else leftPaint
        val rightPaintUsed = if (isRtl) leftPaint else rightPaint
        val contentLeft = paddingLeft.toFloat()
        val contentRight = (width - paddingRight).toFloat()
        val contentWidth = max(0f, contentRight - contentLeft)
        val anchorRatio = if (isRtl) 2f / 3f else 1f / 3f
        val centerX = contentLeft + contentWidth * anchorRatio
        val middle = centerY ?: (paddingTop + (height - paddingTop - paddingBottom) / 2f)
        val baselineCenter = middle - (centerPaint.ascent() + centerPaint.descent()) / 2f
        val baselineLeft = baselineCenter + baselineDelta(centerPaint, leftPaintUsed)
        val baselineRight = baselineCenter + baselineDelta(centerPaint, rightPaintUsed)
        val baselineFlanker = baselineCenter + baselineDelta(centerPaint, flankerPaint)

        val leftWidth = measureText(Role.Side, leftPaintUsed, leftText)
        val centerWidth = measureText(Role.Center, centerPaint, parts.center)
        val rightWidth = measureText(Role.Side, rightPaintUsed, rightText)

        leftPaint.color = if (isSpeech) speechColor(appearance.leftColor) else appearance.leftColor
        rightPaint.color = if (isSpeech) speechColor(appearance.remainderColor) else appearance.remainderColor

        val leftStart = centerX - leftWidth - centerWidth / 2f
        canvas.drawText(leftText, leftStart, baselineLeft, leftPaintUsed)
        canvas.drawText(parts.center, leftStart + leftWidth, baselineCenter, centerPaint)
        canvas.drawText(rightText, leftStart + leftWidth + centerWidth, baselineRight, rightPaintUsed)

        if (showFlankers && !nextText.isNullOrEmpty()) {
            val flankerText = nextText ?: ""
            val flankerWidth = measureText(Role.Side, flankerPaint, flankerText)
            val gapPx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                12f,
                resources.displayMetrics,
            )
            val remainderStart = if (isRtl) leftStart else leftStart + leftWidth + centerWidth
            val remainderWidth = if (isRtl) leftWidth else rightWidth
            val remainderEnd = remainderStart + remainderWidth
            val flankerStart = if (isRtl) {
                remainderStart - gapPx - flankerWidth
            } else {
                remainderEnd + gapPx
            }
            canvas.drawText(flankerText, flankerStart, baselineFlanker, flankerPaint)
        }
    }

    /** Between the color of the text and that of the focus letter, so that it fits every style. */
    private fun speechColor(color: Int) = ColorUtils.blendARGB(color, appearance.centerColor, SPEECH_TINT)

    private fun applyAppearance(options: AppearanceOptions) {
        PlaybackTrace.count(PlaybackTrace.Counter.AppearanceApplied)
        appearanceChanges++
        density = resources.configuration.densityDpi
        fontScale = resources.configuration.fontScale
        val baseSizePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            options.baseTextSizeSp,
            resources.displayMetrics,
        )
        leftPaint.textSize = baseSizePx
        centerPaint.textSize = baseSizePx * options.centerScale
        rightPaint.textSize = baseSizePx
        flankerPaint.textSize = baseSizePx

        centerPaint.color = options.centerColor
        flankerPaint.color = options.flankerColor

        val typeface = resolveTypeface(options.fontFamilyName)
        leftPaint.typeface = typeface
        rightPaint.typeface = typeface
        flankerPaint.typeface = typeface
        centerPaint.typeface = if (options.boldCenter) {
            Typeface.create(typeface, Typeface.BOLD)
        } else {
            typeface
        }

        leftPaint.letterSpacing = options.letterSpacingEm
        centerPaint.letterSpacing = options.letterSpacingEm
        rightPaint.letterSpacing = options.letterSpacingEm
        flankerPaint.letterSpacing = options.letterSpacingEm

        val paddingPx = (options.paddingDp * resources.displayMetrics.density).toInt()
        setPadding(paddingPx, paddingPx, paddingPx, paddingPx)
        setBackgroundColor(options.backgroundColor)
    }

    private fun measureText(role: Role, paint: Paint, text: String): Float {
        if (text.isEmpty()) return 0f
        widthCache[role, text]?.let {
            PlaybackTrace.count(PlaybackTrace.Counter.WidthHit)
            return it
        }
        PlaybackTrace.count(PlaybackTrace.Counter.WidthMiss)
        return paint.measureText(text).also { widthCache[role, text] = it }
    }

    private fun resolveTypeface(name: String?): Typeface? {
        val normalized = name?.trim()?.lowercase(Locale.ROOT)
        return when (normalized) {
            null, "" -> null
            "atkinson-hyperlegible", "atkinson hyperlegible" ->
                loadFont(
                    primary = R.font.atkinson_hyperlegible,
                    fallback = R.font.atkinson_hyperlegible_regular,
                )
            "ibm-plex-sans", "ibm plex sans" ->
                loadFont(
                    primary = R.font.ibm_plex_sans_regular,
                    fallback = R.font.ibm_plex_sans_regular,
                )
            "source-sans-3", "source sans 3" ->
                loadFont(
                    primary = R.font.source_sans_3_regular,
                    fallback = R.font.source_sans_3_regular,
                )
            "source-serif-4", "source serif 4" ->
                loadFont(
                    primary = R.font.source_serif_4_regular,
                    fallback = R.font.source_serif_4_regular,
                )
            "noto-sans", "noto sans" ->
                loadFont(
                    primary = R.font.noto_sans_regular,
                    fallback = R.font.noto_sans_regular,
                )
            "noto-serif", "noto serif" ->
                loadFont(
                    primary = R.font.noto_serif_regular,
                    fallback = R.font.noto_serif_regular,
                )
            "literata" ->
                loadFont(
                    primary = R.font.literata_regular,
                    fallback = R.font.literata_regular,
                )
            "merriweather-sans", "merriweather sans" ->
                loadFont(
                    primary = R.font.merriweather_sans_regular,
                    fallback = R.font.merriweather_sans_regular,
                )
            "fira-sans", "fira sans" ->
                loadFont(
                    primary = R.font.fira_sans_regular,
                    fallback = R.font.fira_sans_regular,
                )
            "iosevka" ->
                loadFont(
                    primary = R.font.iosevka_regular,
                    fallback = R.font.iosevka_regular,
                )
            "lexend" ->
                loadFont(
                    primary = R.font.lexend_regular,
                    fallback = R.font.lexend_regular,
                )
            "opendyslexic" ->
                loadFont(
                    primary = R.font.opendyslexic,
                    fallback = R.font.opendyslexic_regular,
                )
            else -> Typeface.create(name, Typeface.NORMAL)
        }
    }

    private fun loadFont(primary: Int, fallback: Int): Typeface? {
        return runCatching { ResourcesCompat.getFont(context, primary) }.getOrNull()
            ?: runCatching { ResourcesCompat.getFont(context, fallback) }.getOrNull()
    }

    private fun baselineDelta(reference: Paint, target: Paint): Float {
        val referenceCenter = (reference.ascent() + reference.descent()) / 2f
        val targetCenter = (target.ascent() + target.descent()) / 2f
        return referenceCenter - targetCenter
    }

    private fun resolveIsRtl(languageTag: String?): Boolean {
        val locale = languageTag
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { Locale.forLanguageTag(it) }
            ?: Locale.getDefault()
        return TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL
    }

    private companion object {
        const val SPEECH_TINT = 0.3f
    }
}
