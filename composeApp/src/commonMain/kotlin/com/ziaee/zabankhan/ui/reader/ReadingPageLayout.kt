package com.ziaee.zabankhan.ui.reader

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ziaee.zabankhan.ui.theme.EditorialScript
import com.ziaee.zabankhan.ui.theme.editorialScript
import com.ziaee.zabankhan.ui.theme.readerHeadlineFamily
import com.ziaee.zabankhan.ui.theme.readerPlatformFontFamily
import com.ziaee.zabankhan.lang.isRtlText
import com.ziaee.zabankhan.ui.theme.ZabankhanDesign
import kotlinx.coroutines.yield
import kotlin.math.ceil

internal val lessonIconSize = 32.dp
internal val lessonHeadingGap = 12.dp
internal val lessonHeadingTop = 16.dp
internal val lessonHeadingDividerGap = 8.dp
internal val lessonCalloutPadding = 12.dp
internal val lessonSpeakerPadding = 10.dp
internal val lessonSpeakerVerticalPadding = 3.dp
internal val lessonSpeakerGap = 4.dp
internal val lessonVocabularyMeaningGap = 3.dp

internal val ChunkState.lessonSpacingAfter
    get() = when {
        block.lessonHeading != null || lessonObjective -> 12.dp
        lessonVocabulary -> 14.dp
        speakerIndex != null -> 16.dp
        else -> null
    }

@Composable
internal fun lessonHeadingStyle(scale: Float): TextStyle = MaterialTheme.typography.titleLarge.let {
    it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale)
}

@Composable
internal fun lessonSpeakerStyle(scale: Float): TextStyle = MaterialTheme.typography.labelMedium.let {
    it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale)
}

/** Incrementally measures real Compose line breaks, publishing usable pages as it progresses. */
@Composable
internal fun rememberReadingPages(
    chunks: List<ChunkState>,
    widthPx: Int,
    pageHeightPx: Int,
    fontScale: Float,
    showTranslations: Boolean,
    density: Density,
    geometryThemeKey: Any?,
    lessonLayout: Boolean = false,
): State<List<ReadingPage>> {
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)
    val mediumSpacing = ZabankhanDesign.spacing.medium
    val largeSpacing = ZabankhanDesign.spacing.large
    val headingFontFamily = readerHeadlineFamily("")
    val inheritedFontFamily = LocalTextStyle.current.fontFamily
    val persianFontFamily = readerPlatformFontFamily(com.ziaee.zabankhan.lang.Languages.PERSIAN.code, serif = false)
    val lessonTitleStyle = lessonHeadingStyle(fontScale)
    val speakerStyle = lessonSpeakerStyle(fontScale)
    val snapshot = chunks.toList()
    val measurementKey = snapshot.map {
        listOf(it.readingDisplayText(), it.translation, it.translationStatus, it.block.type, it.block.headerLevel,
            it.block.lessonHeading, it.lessonVocabulary, it.lessonObjective, it.turnBodyStart)
    }
    return produceState(
        initialValue = emptyList(),
        measurementKey,
        widthPx,
        pageHeightPx,
        fontScale,
        showTranslations,
        density.density,
        density.fontScale,
        geometryThemeKey,
        lessonLayout,
        mediumSpacing,
        largeSpacing,
        headingFontFamily,
        persianFontFamily,
        inheritedFontFamily,
        lessonTitleStyle,
        speakerStyle,
    ) {
        if (widthPx <= 0 || pageHeightPx <= 0) {
            value = emptyList()
            return@produceState
        }
        val measured = ArrayList<MeasuredReadingChunk>(snapshot.size)
        val horizontalInset = with(density) { mediumSpacing.roundToPx() * 2 }
        val contentWidth = (widthPx - horizontalInset).coerceAtLeast(1)
        val bodyLinePx = with(density) { (31f * fontScale).sp.roundToPx() }

        snapshot.forEachIndexed { index, chunk ->
            val block = chunk.block
            if (block.type == BlockType.IMAGE || block.type == BlockType.TABLE) {
                measured += MeasuredReadingChunk.atomic(index, chunk.text.length, pageHeightPx)
            } else {
                val listInset = with(density) {
                    when {
                        block.lessonHeading != null -> (lessonIconSize + lessonHeadingGap).roundToPx()
                        chunk.lessonObjective -> (lessonCalloutPadding * 2).roundToPx()
                        chunk.lessonVocabulary -> 0
                        block.type == BlockType.LIST_ITEM -> 30.dp.roundToPx()
                        else -> 0
                    }
                }
                val maxWidth = (contentWidth - listInset).coerceAtLeast(1)
                val fontSize = when (block.type) {
                    BlockType.HEADER -> headerFontSizeForPage(block.headerLevel, fontScale)
                    else -> (19f * fontScale).sp
                }
                val lineHeight = when (block.type) {
                    BlockType.HEADER -> headerLineHeightForPage(block.headerLevel, fontScale)
                    BlockType.LIST_ITEM -> ((if (chunk.lessonVocabulary) 26f else 29f) * fontScale).sp
                    else -> (31f * fontScale).sp
                }
                val displayText = chunk.readingDisplayText()
                val bodyStyle = when {
                    block.lessonHeading != null -> lessonTitleStyle
                    else -> TextStyle(
                        fontSize = fontSize,
                        lineHeight = lineHeight,
                        letterSpacing = 0.1.sp,
                        fontWeight = when {
                            chunk.lessonVocabulary -> FontWeight.Bold
                            block.type == BlockType.HEADER -> FontWeight.SemiBold
                            else -> null
                        },
                        fontFamily = if (block.type == BlockType.HEADER) {
                            headingFontFamily
                        } else null,
                        textAlign = if (block.type == BlockType.PARAGRAPH && !chunk.lessonObjective && !chunk.lessonNote && chunk.speakerIndex == null)
                            TextAlign.Justify else TextAlign.Start
                    )
                }
                val topExtra = with(density) {
                    when {
                        block.lessonHeading != null -> lessonHeadingTop.roundToPx()
                        chunk.lessonObjective -> lessonCalloutPadding.roundToPx()
                        block.type != BlockType.HEADER -> 0
                        block.headerLevel == 1 -> 12.dp.roundToPx()
                        else -> 4.dp.roundToPx()
                    }
                }
                fun measureLines(text: String, start: Int, style: TextStyle, width: Int): List<MeasuredReadingLine> {
                    val layout = textMeasurer.measure(
                        text = text,
                        style = style.copy(
                            fontFamily = if (hasPersian(displayText)) persianFontFamily else style.fontFamily,
                            hyphens = Hyphens.None,
                            textDirection = if (!chunk.lessonNote) TextDirection.Content
                                else if (com.ziaee.zabankhan.grammar.grammarIsRtlText(text)) TextDirection.Rtl else TextDirection.Ltr,
                        ),
                        constraints = Constraints(maxWidth = width.coerceAtLeast(1)),
                        layoutDirection = if (isRtlText(text)) LayoutDirection.Rtl else LayoutDirection.Ltr
                    )
                    return List(layout.lineCount) { line ->
                        MeasuredReadingLine(
                            startOffset = start + layout.getLineStart(line),
                            endOffset = start + layout.getLineEnd(line, visibleEnd = false),
                            heightPx = ceil(layout.getLineBottom(line) - layout.getLineTop(line)).toInt()
                        )
                    }
                }
                val turnStart = chunk.turnBodyStart
                val lines = if (turnStart != null) {
                    val (labelInset, labelPadding, labelGap) = with(density) {
                        Triple(lessonSpeakerPadding.roundToPx() * 2, lessonSpeakerVerticalPadding.roundToPx(),
                            lessonSpeakerGap.roundToPx())
                    }
                    val speaker = measureLines(displayText.substring(0, turnStart - LESSON_TURN_SEPARATOR.length),
                        0, speakerStyle, maxWidth - labelInset)
                    speaker.mapIndexed { line, measurement ->
                        val last = line == speaker.lastIndex
                        measurement.copy(
                            endOffset = if (last) turnStart else measurement.endOffset,
                            heightPx = measurement.heightPx + (if (line == 0) labelPadding else 0) +
                                (if (last) labelPadding + labelGap else 0)
                        )
                    } + measureLines(displayText.substring(turnStart), turnStart, bodyStyle, maxWidth)
                } else {
                    measureLines(displayText, 0, bodyStyle, maxWidth).mapIndexed { line, measurement ->
                        if (line != 0) measurement else {
                            val minHeight = if (block.lessonHeading != null) with(density) { lessonIconSize.roundToPx() } else 0
                            measurement.copy(heightPx = maxOf(minHeight, measurement.heightPx) + topExtra)
                        }
                    }
                }
                val showTranslation = (showTranslations || chunk.lessonVocabulary) && (!lessonLayout || chunk.translation != null)
                val translationGap = if (chunk.lessonVocabulary) lessonVocabularyMeaningGap else 6.dp
                val translationHeight = if (showTranslation) {
                    val translated = when (chunk.translationStatus) {
                        ChunkStatus.READY -> chunk.translation
                        ChunkStatus.LOADING, ChunkStatus.ERROR -> "…"
                        ChunkStatus.PENDING -> null
                    }
                    translated?.let {
                        val translatedLayout = textMeasurer.measure(
                            text = it,
                            style = TextStyle(
                                fontSize = (14f * fontScale).sp,
                                lineHeight = (21f * fontScale).sp,
                                fontStyle = translationFontStyle(chunk),
                                fontFamily = if (hasPersian(it)) persianFontFamily else inheritedFontFamily,
                                textDirection = TextDirection.Content,
                            ),
                            constraints = Constraints(maxWidth = contentWidth),
                            layoutDirection = if (isRtlText(it)) LayoutDirection.Rtl else LayoutDirection.Ltr
                        )
                        translatedLayout.size.height + with(density) { translationGap.roundToPx() }
                    } ?: with(density) { translationGap.roundToPx() }
                } else 0
                val spacing = with(density) {
                    (chunk.lessonSpacingAfter ?: when {
                        block.type == BlockType.LIST_ITEM && snapshot.getOrNull(index + 1)?.block?.type == BlockType.LIST_ITEM -> 6.dp
                        block.type == BlockType.HEADER -> largeSpacing
                        else -> mediumSpacing
                    }).roundToPx()
                }
                val decorationHeight = with(density) {
                    var total = 0
                    if (block.type == BlockType.HEADER && block.headerLevel == 1) total += 14.dp.roundToPx()
                    if (block.lessonHeading != null) total += lessonHeadingDividerGap.roundToPx() + 1.dp.roundToPx()
                    if (chunk.lessonObjective) total += lessonCalloutPadding.roundToPx()
                    if (chunk.status == ChunkStatus.LOADING || chunk.status == ChunkStatus.ERROR) {
                        total += 22.dp.roundToPx()
                    }
                    total
                }
                measured += MeasuredReadingChunk(
                    chunkIndex = index,
                    textLength = chunk.readingDisplayText().length,
                    lines = lines,
                    spacingAfterPx = spacing,
                    trailingHeightPx = translationHeight + decorationHeight,
                    showTranslation = showTranslation,
                    keepWithNextPx = if (block.type == BlockType.HEADER) bodyLinePx else 0
                )
            }
            if (index % 12 == 11) {
                value = paginateMeasuredChunks(measured, pageHeightPx)
                yield()
            }
        }
        value = paginateMeasuredChunks(measured, pageHeightPx)
    }
}

private fun hasPersian(text: String) = editorialScript(text) == EditorialScript.ARABIC

/** Persian has no italic; slanting it by machine distorts the letters. */
internal fun translationFontStyle(chunk: ChunkState): FontStyle =
    if (chunk.lessonVocabulary || hasPersian(chunk.translation.orEmpty())) FontStyle.Normal else FontStyle.Italic

private fun headerFontSizeForPage(level: Int, scale: Float) = (when (level) {
    1 -> 30f
    2 -> 25f
    3 -> 22f
    else -> 20f
} * scale).sp

private fun headerLineHeightForPage(level: Int, scale: Float) = (when (level) {
    1 -> 38f
    2 -> 33f
    3 -> 30f
    else -> 28f
} * scale).sp
