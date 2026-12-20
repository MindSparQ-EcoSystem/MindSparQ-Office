package com.example.engine.office

import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream

enum class SlideTextAlign { LEFT, CENTER, RIGHT, JUSTIFY }

data class SlideTextParagraph(
    val text: String,
    val align: SlideTextAlign = SlideTextAlign.LEFT,
    val fontSizePt: Float = 18f,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val colorHex: String? = null,
    val isBullet: Boolean = false
)

sealed interface SlideVisualElement {
    val leftFrac: Float
    val topFrac: Float
    val widthFrac: Float
    val heightFrac: Float

    data class TextShape(
        override val leftFrac: Float,
        override val topFrac: Float,
        override val widthFrac: Float,
        override val heightFrac: Float,
        val fillColorHex: String? = null,
        val borderColorHex: String? = null,
        val isRounded: Boolean = false,
        val paragraphs: List<SlideTextParagraph> = emptyList()
    ) : SlideVisualElement

    data class ImageBox(
        override val leftFrac: Float,
        override val topFrac: Float,
        override val widthFrac: Float,
        override val heightFrac: Float,
        val imageBytes: ByteArray
    ) : SlideVisualElement {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is ImageBox) return false
            return leftFrac == other.leftFrac && topFrac == other.topFrac &&
                widthFrac == other.widthFrac && heightFrac == other.heightFrac &&
                imageBytes.contentEquals(other.imageBytes)
        }
        override fun hashCode(): Int =
            listOf(leftFrac, topFrac, widthFrac, heightFrac).hashCode() * 31 + imageBytes.contentHashCode()
    }

    data class TableBox(
        override val leftFrac: Float,
        override val topFrac: Float,
        override val widthFrac: Float,
        override val heightFrac: Float,
        val rows: List<List<String>>,
        val headerBgHex: String? = null
    ) : SlideVisualElement
}

/**
 * True WYSIWYG OOXML PowerPoint (`.pptx`) Visual Slide Layout Parser.
 * Reads slide dimensions (`<p:sldSz>`), theme color scheme (`ppt/theme/theme1.xml`),
 * slide/layout/master backgrounds, placeholder geometry inheritance (`slideLayout*.xml`),
 * positioned shapes (`<p:sp>`), positioned images (`<p:pic>`), and tables (`<a:tbl>`).
 */
object PptxVisualSlideParser {

    private const val DEFAULT_SLIDE_W_EMU = 12_192_000L // 16:9 widescreen (13.333 in)
    private const val DEFAULT_SLIDE_H_EMU = 6_858_000L  // 7.5 in

    private data class RectFrac(val l: Float, val t: Float, val w: Float, val h: Float)

    data class ParsedVisualSlide(
        val aspectRatio: Float,
        val backgroundColorHex: String,
        val backgroundImageBytes: ByteArray?,
        val elements: List<SlideVisualElement>,
        val extractedTitle: String,
        val extractedBody: String
    )

    fun parseSlideSize(presentationXml: String?): Pair<Long, Long> {
        if (presentationXml.isNullOrBlank()) return DEFAULT_SLIDE_W_EMU to DEFAULT_SLIDE_H_EMU
        var cx = DEFAULT_SLIDE_W_EMU
        var cy = DEFAULT_SLIDE_H_EMU
        runCatching {
            val parser = newParser(presentationXml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "sldSz") {
                    parser.getAttributeValue(null, "cx")?.toLongOrNull()?.takeIf { it > 0L }?.let { cx = it }
                    parser.getAttributeValue(null, "cy")?.toLongOrNull()?.takeIf { it > 0L }?.let { cy = it }
                    break
                }
                event = parser.next()
            }
        }
        return cx to cy
    }

    fun parseThemeColors(themeXml: String?): Map<String, String> {
        val defaults = mutableMapOf(
            "dk1" to "#0F172A",
            "lt1" to "#FFFFFF",
            "dk2" to "#1E293B",
            "lt2" to "#F1F5F9",
            "tx1" to "#0F172A",
            "tx2" to "#334155",
            "bg1" to "#FFFFFF",
            "bg2" to "#F8FAFC",
            "accent1" to "#2563EB",
            "accent2" to "#DC2626",
            "accent3" to "#16A34A",
            "accent4" to "#7C3AED",
            "accent5" to "#0891B2",
            "accent6" to "#EA580C"
        )
        if (themeXml.isNullOrBlank()) return defaults
        runCatching {
            val parser = newParser(themeXml)
            var currentSchemeSlot: String? = null
            val slots = setOf("dk1", "lt1", "dk2", "lt2", "accent1", "accent2", "accent3", "accent4", "accent5", "accent6")
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (parser.name in slots) {
                            currentSchemeSlot = parser.name
                        } else if (currentSchemeSlot != null && (parser.name == "srgbClr" || parser.name == "sysClr")) {
                            val v = parser.getAttributeValue(null, "lastClr")
                                ?: parser.getAttributeValue(null, "val")
                            if (!v.isNullOrBlank() && v.length == 6 && v.all { it.isHexChar() }) {
                                defaults[currentSchemeSlot!!] = "#${v.uppercase()}"
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == currentSchemeSlot) currentSchemeSlot = null
                    }
                }
                event = parser.next()
            }
            defaults["tx1"] = defaults["dk1"] ?: "#0F172A"
            defaults["tx2"] = defaults["dk2"] ?: "#334155"
            defaults["bg1"] = defaults["lt1"] ?: "#FFFFFF"
            defaults["bg2"] = defaults["lt2"] ?: "#F8FAFC"
        }
        return defaults
    }

    fun parseVisualSlide(
        slideXml: String,
        slideRelsXml: String?,
        slideWidthEmu: Long,
        slideHeightEmu: Long,
        themeColors: Map<String, String>,
        xmlEntriesLower: Map<String, String>,
        relEntriesLower: Map<String, String>,
        mediaByPath: Map<String, ByteArray>,
        slideNumber: Int
    ): ParsedVisualSlide {
        val aspectRatio = (slideWidthEmu.toFloat() / slideHeightEmu.toFloat()).coerceIn(1.1f, 2.4f)
        val relMap = parseRels(slideRelsXml)

        // Resolve linked slideLayout & slideMaster for inherited placeholder geometry and background
        val layoutPath = relMap.values.firstOrNull { it.contains("slidelayout", ignoreCase = true) }
        val layoutXml = layoutPath?.let { xmlEntriesLower[it] }
        val layoutRelsPath = layoutPath?.let { toRelsPath(it) }
        val layoutRels = parseRels(layoutRelsPath?.let { relEntriesLower[it] })
        val masterPath = layoutRels.values.firstOrNull { it.contains("slidemaster", ignoreCase = true) }
        val masterXml = masterPath?.let { xmlEntriesLower[it] }

        val placeholderRects = mutableMapOf<String, RectFrac>()
        if (masterXml != null) placeholderRects.putAll(extractPlaceholderRects(masterXml, slideWidthEmu, slideHeightEmu))
        if (layoutXml != null) placeholderRects.putAll(extractPlaceholderRects(layoutXml, slideWidthEmu, slideHeightEmu))

        // Resolve background color & background image (slide -> layout -> master -> theme bg1)
        val (slideBgHex, slideBgImg) = extractBackground(slideXml, relMap, themeColors, mediaByPath)
        val (layoutBgHex, layoutBgImg) = layoutXml?.let { extractBackground(it, layoutRels, themeColors, mediaByPath) }
            ?: (null to null)
        val (masterBgHex, _) = masterXml?.let { extractBackground(it, emptyMap(), themeColors, mediaByPath) }
            ?: (null to null)

        val resolvedBgHex = slideBgHex ?: layoutBgHex ?: masterBgHex ?: themeColors["bg1"] ?: "#FFFFFF"
        val resolvedBgImg = slideBgImg ?: layoutBgImg
        val isDarkBg = isColorDark(resolvedBgHex)
        val defaultTextColor = if (isDarkBg) "#F8FAFC" else (themeColors["tx1"] ?: "#0F172A")

        val elements = mutableListOf<SlideVisualElement>()
        val allTextLines = mutableListOf<String>()
        var detectedTitle = ""

        runCatching {
            val parser = newParser(slideXml)
            var inSpTree = false
            var inSp = false
            var inPic = false
            var inGraphicFrame = false
            var inSpPr = false
            var inXfrm = false
            var inTxBody = false
            var inParagraph = false
            var inRun = false
            var inRPr = false
            var inText = false
            var inSolidFill = false
            var inLn = false

            // Current shape/pic/table state
            var phType = ""
            var phIdx = ""
            var shapeName = ""
            var offX: Long? = null
            var offY: Long? = null
            var extCx: Long? = null
            var extCy: Long? = null
            var shapeFillHex: String? = null
            var shapeBorderHex: String? = null
            var shapeRounded = false
            var picRelId: String? = null
            val shapeParas = mutableListOf<SlideTextParagraph>()

            // Current paragraph state
            var paraAlign = SlideTextAlign.LEFT
            var paraBullet = false
            val paraText = StringBuilder()
            var paraFontPt: Float? = null
            var paraBold = false
            var paraItalic = false
            var paraColorHex: String? = null

            // Current table state (inside graphicFrame)
            var inTbl = false
            val tblRows = mutableListOf<List<String>>()
            var curTblRow = mutableListOf<String>()
            var inTc = false
            val cellText = StringBuilder()

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name
                        when (tag) {
                            "spTree" -> inSpTree = true
                            "sp" -> if (inSpTree) {
                                inSp = true
                                phType = ""; phIdx = ""; shapeName = ""
                                offX = null; offY = null; extCx = null; extCy = null
                                shapeFillHex = null; shapeBorderHex = null; shapeRounded = false
                                shapeParas.clear()
                            }
                            "pic" -> if (inSpTree) {
                                inPic = true
                                offX = null; offY = null; extCx = null; extCy = null
                                picRelId = null
                            }
                            "graphicFrame" -> if (inSpTree) {
                                inGraphicFrame = true
                                offX = null; offY = null; extCx = null; extCy = null
                                tblRows.clear()
                            }
                            "cNvPr" -> if (inSp) {
                                shapeName = parser.getAttributeValue(null, "name").orEmpty()
                            }
                            "ph" -> if (inSp) {
                                phType = parser.getAttributeValue(null, "type").orEmpty().lowercase()
                                phIdx = parser.getAttributeValue(null, "idx").orEmpty()
                            }
                            "spPr" -> if (inSp || inPic) inSpPr = true
                            "xfrm" -> if (inSpPr || inGraphicFrame) inXfrm = true
                            "off" -> if (inXfrm) {
                                offX = parser.getAttributeValue(null, "x")?.toLongOrNull()
                                offY = parser.getAttributeValue(null, "y")?.toLongOrNull()
                            }
                            "ext" -> if (inXfrm) {
                                extCx = parser.getAttributeValue(null, "cx")?.toLongOrNull()
                                extCy = parser.getAttributeValue(null, "cy")?.toLongOrNull()
                            }
                            "prstGeom" -> if (inSpPr) {
                                val prst = parser.getAttributeValue(null, "prst").orEmpty().lowercase()
                                shapeRounded = prst.contains("round") || prst.contains("ellipse") || prst.contains("oval")
                            }
                            "ln" -> if (inSpPr) inLn = true
                            "solidFill" -> if (inSpPr || inRPr) inSolidFill = true
                            "srgbClr" -> if (inSolidFill) {
                                val hex = parser.getAttributeValue(null, "val")?.takeIf { it.length == 6 && it.all { c -> c.isHexChar() } }
                                    ?.let { "#${it.uppercase()}" }
                                if (hex != null) {
                                    when {
                                        inRPr -> paraColorHex = hex
                                        inLn -> shapeBorderHex = hex
                                        inSpPr -> shapeFillHex = hex
                                    }
                                }
                            }
                            "schemeClr" -> if (inSolidFill) {
                                val slot = parser.getAttributeValue(null, "val").orEmpty().lowercase()
                                val hex = themeColors[slot]
                                if (hex != null) {
                                    when {
                                        inRPr -> paraColorHex = hex
                                        inLn -> shapeBorderHex = hex
                                        inSpPr -> shapeFillHex = hex
                                    }
                                }
                            }
                            "blip" -> if (inPic) {
                                for (a in 0 until parser.attributeCount) {
                                    if (parser.getAttributeName(a) == "embed") {
                                        picRelId = parser.getAttributeValue(a)
                                    }
                                }
                            }
                            "txBody" -> if (inSp) inTxBody = true
                            "tbl" -> if (inGraphicFrame) { inTbl = true; tblRows.clear() }
                            "tr" -> if (inTbl) curTblRow = mutableListOf()
                            "tc" -> if (inTbl) { inTc = true; cellText.clear() }
                            "p" -> if (inTxBody) {
                                inParagraph = true
                                paraText.clear()
                                paraAlign = if (phType == "ctrtitle" || phType == "subtitle") SlideTextAlign.CENTER else SlideTextAlign.LEFT
                                paraBullet = false
                                paraFontPt = null
                                paraBold = false
                                paraItalic = false
                                paraColorHex = null
                            }
                            "pPr" -> if (inParagraph) {
                                when (parser.getAttributeValue(null, "algn").orEmpty().lowercase()) {
                                    "ctr" -> paraAlign = SlideTextAlign.CENTER
                                    "r" -> paraAlign = SlideTextAlign.RIGHT
                                    "just", "dist" -> paraAlign = SlideTextAlign.JUSTIFY
                                    "l" -> paraAlign = SlideTextAlign.LEFT
                                }
                            }
                            "buChar", "buAutoNum" -> if (inParagraph) paraBullet = true
                            "buNone" -> if (inParagraph) paraBullet = false
                            "r" -> if (inParagraph) inRun = true
                            "rPr", "defRPr" -> if (inRun || inParagraph) {
                                inRPr = true
                                parser.getAttributeValue(null, "sz")?.toFloatOrNull()?.let { hundredths ->
                                    if (hundredths > 0f) paraFontPt = (hundredths / 100f).coerceIn(8f, 72f)
                                }
                                if (parser.getAttributeValue(null, "b") == "1") paraBold = true
                                if (parser.getAttributeValue(null, "i") == "1") paraItalic = true
                            }
                            "t" -> if (inParagraph || inTc) inText = true
                            "br" -> if (inParagraph) paraText.append('\n')
                        }
                    }

                    XmlPullParser.TEXT -> if (inText) {
                        if (inTc) cellText.append(parser.text)
                        else if (inParagraph) paraText.append(parser.text)
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name
                        when (tag) {
                            "t" -> inText = false
                            "solidFill" -> inSolidFill = false
                            "ln" -> inLn = false
                            "rPr", "defRPr" -> inRPr = false
                            "r" -> inRun = false
                            "p" -> if (inParagraph) {
                                val txt = paraText.toString().trim()
                                if (txt.isNotEmpty()) {
                                    val isTitlePh = phType == "title" || phType == "ctrtitle" ||
                                        shapeName.contains("title", ignoreCase = true)
                                    val defaultPt = when {
                                        isTitlePh -> 32f
                                        phType == "subtitle" -> 22f
                                        else -> 18f
                                    }
                                    val finalTextColor = paraColorHex ?: if (shapeFillHex != null) {
                                        if (isColorDark(shapeFillHex!!)) "#FFFFFF" else "#0F172A"
                                    } else {
                                        defaultTextColor
                                    }
                                    shapeParas.add(
                                        SlideTextParagraph(
                                            text = txt,
                                            align = paraAlign,
                                            fontSizePt = paraFontPt ?: defaultPt,
                                            isBold = paraBold || isTitlePh,
                                            isItalic = paraItalic,
                                            colorHex = finalTextColor,
                                            isBullet = paraBullet && !isTitlePh
                                        )
                                    )
                                    allTextLines.add(txt)
                                    if (detectedTitle.isBlank() && isTitlePh) detectedTitle = txt
                                }
                                inParagraph = false
                            }
                            "txBody" -> inTxBody = false
                            "xfrm" -> inXfrm = false
                            "spPr" -> inSpPr = false
                            "tc" -> if (inTc) { curTblRow.add(cellText.toString().trim()); inTc = false }
                            "tr" -> if (inTbl && curTblRow.isNotEmpty()) tblRows.add(curTblRow.toList())
                            "tbl" -> inTbl = false
                            "sp" -> if (inSp) {
                                val rect = resolveRect(
                                    offX, offY, extCx, extCy,
                                    slideWidthEmu, slideHeightEmu,
                                    phType, phIdx, placeholderRects,
                                    fallbackIndex = elements.size
                                )
                                if (shapeParas.isNotEmpty() || shapeFillHex != null || shapeBorderHex != null) {
                                    elements.add(
                                        SlideVisualElement.TextShape(
                                            leftFrac = rect.l,
                                            topFrac = rect.t,
                                            widthFrac = rect.w,
                                            heightFrac = rect.h,
                                            fillColorHex = shapeFillHex,
                                            borderColorHex = shapeBorderHex,
                                            isRounded = shapeRounded,
                                            paragraphs = shapeParas.toList()
                                        )
                                    )
                                }
                                inSp = false
                            }
                            "pic" -> if (inPic) {
                                val imgBytes = picRelId?.let { relMap[it] }?.let { mediaByPath[it] }
                                if (imgBytes != null && imgBytes.isNotEmpty()) {
                                    val rect = resolveRect(
                                        offX, offY, extCx, extCy,
                                        slideWidthEmu, slideHeightEmu,
                                        "pic", "", placeholderRects,
                                        fallbackIndex = elements.size
                                    )
                                    elements.add(
                                        SlideVisualElement.ImageBox(
                                            leftFrac = rect.l,
                                            topFrac = rect.t,
                                            widthFrac = rect.w,
                                            heightFrac = rect.h,
                                            imageBytes = imgBytes
                                        )
                                    )
                                }
                                inPic = false
                            }
                            "graphicFrame" -> if (inGraphicFrame) {
                                if (tblRows.isNotEmpty()) {
                                    val cols = tblRows.maxOf { it.size }.coerceAtLeast(1)
                                    val normalized = tblRows.map { r ->
                                        if (r.size < cols) r + List(cols - r.size) { "" } else r
                                    }
                                    val rect = resolveRect(
                                        offX, offY, extCx, extCy,
                                        slideWidthEmu, slideHeightEmu,
                                        "tbl", "", placeholderRects,
                                        fallbackIndex = elements.size
                                    )
                                    elements.add(
                                        SlideVisualElement.TableBox(
                                            leftFrac = rect.l,
                                            topFrac = rect.t,
                                            widthFrac = rect.w,
                                            heightFrac = rect.h,
                                            rows = normalized,
                                            headerBgHex = themeColors["accent1"]
                                        )
                                    )
                                }
                                inGraphicFrame = false
                            }
                            "spTree" -> inSpTree = false
                        }
                    }
                }
                event = parser.next()
            }
        }

        val title = detectedTitle.ifBlank { allTextLines.firstOrNull()?.take(120) ?: "Slide $slideNumber" }
        val body = allTextLines.filterNot { it == title }.joinToString("\n")
        return ParsedVisualSlide(
            aspectRatio = aspectRatio,
            backgroundColorHex = resolvedBgHex,
            backgroundImageBytes = resolvedBgImg,
            elements = elements,
            extractedTitle = title,
            extractedBody = body
        )
    }

    private fun resolveRect(
        offX: Long?,
        offY: Long?,
        extCx: Long?,
        extCy: Long?,
        slideW: Long,
        slideH: Long,
        phType: String,
        phIdx: String,
        placeholderRects: Map<String, RectFrac>,
        fallbackIndex: Int
    ): RectFrac {
        if (offX != null && offY != null && extCx != null && extCy != null && extCx > 0L && extCy > 0L) {
            val l = (offX.toFloat() / slideW.toFloat()).coerceIn(0f, 0.96f)
            val t = (offY.toFloat() / slideH.toFloat()).coerceIn(0f, 0.96f)
            val w = (extCx.toFloat() / slideW.toFloat()).coerceIn(0.04f, 1f - l)
            val h = (extCy.toFloat() / slideH.toFloat()).coerceIn(0.04f, 1f - t)
            return RectFrac(l, t, w, h)
        }
        val byKey = placeholderRects["$phType:$phIdx"]
            ?: placeholderRects[phType]
            ?: if (phIdx.isNotBlank()) placeholderRects["idx:$phIdx"] else null
        if (byKey != null) return byKey

        return when (phType) {
            "ctrtitle" -> RectFrac(0.08f, 0.25f, 0.84f, 0.24f)
            "subtitle" -> RectFrac(0.12f, 0.52f, 0.76f, 0.20f)
            "title" -> RectFrac(0.05f, 0.05f, 0.90f, 0.16f)
            "body" -> RectFrac(0.05f, 0.24f, 0.90f, 0.68f)
            "pic" -> RectFrac(0.10f, 0.20f, 0.80f, 0.65f)
            else -> {
                val top = (0.06f + (fallbackIndex.coerceAtMost(5) * 0.14f)).coerceAtMost(0.75f)
                RectFrac(0.05f, top, 0.90f, 0.22f)
            }
        }
    }

    private fun extractPlaceholderRects(
        layoutXml: String,
        slideW: Long,
        slideH: Long
    ): Map<String, RectFrac> {
        val out = mutableMapOf<String, RectFrac>()
        runCatching {
            val parser = newParser(layoutXml)
            var inSp = false
            var inXfrm = false
            var phType = ""
            var phIdx = ""
            var offX: Long? = null
            var offY: Long? = null
            var extCx: Long? = null
            var extCy: Long? = null
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "sp" -> {
                            inSp = true; phType = ""; phIdx = ""
                            offX = null; offY = null; extCx = null; extCy = null
                        }
                        "ph" -> if (inSp) {
                            phType = parser.getAttributeValue(null, "type").orEmpty().lowercase()
                            phIdx = parser.getAttributeValue(null, "idx").orEmpty()
                        }
                        "xfrm" -> if (inSp) inXfrm = true
                        "off" -> if (inXfrm) {
                            offX = parser.getAttributeValue(null, "x")?.toLongOrNull()
                            offY = parser.getAttributeValue(null, "y")?.toLongOrNull()
                        }
                        "ext" -> if (inXfrm) {
                            extCx = parser.getAttributeValue(null, "cx")?.toLongOrNull()
                            extCy = parser.getAttributeValue(null, "cy")?.toLongOrNull()
                        }
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "xfrm" -> inXfrm = false
                        "sp" -> {
                            if (inSp && offX != null && offY != null && extCx != null && extCy != null && extCx > 0L && extCy > 0L) {
                                val r = RectFrac(
                                    (offX.toFloat() / slideW).coerceIn(0f, 0.96f),
                                    (offY.toFloat() / slideH).coerceIn(0f, 0.96f),
                                    (extCx.toFloat() / slideW).coerceIn(0.05f, 1f),
                                    (extCy.toFloat() / slideH).coerceIn(0.05f, 1f)
                                )
                                if (phType.isNotBlank() && phIdx.isNotBlank()) out["$phType:$phIdx"] = r
                                if (phType.isNotBlank()) out.putIfAbsent(phType, r)
                                if (phIdx.isNotBlank()) out.putIfAbsent("idx:$phIdx", r)
                            }
                            inSp = false
                        }
                    }
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun extractBackground(
        xml: String,
        relMap: Map<String, String>,
        themeColors: Map<String, String>,
        mediaByPath: Map<String, ByteArray>
    ): Pair<String?, ByteArray?> {
        var bgHex: String? = null
        var bgImg: ByteArray? = null
        runCatching {
            val parser = newParser(xml)
            var inBg = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "bg" -> inBg = true
                        "srgbClr" -> if (inBg && bgHex == null) {
                            val v = parser.getAttributeValue(null, "val")
                            if (!v.isNullOrBlank() && v.length == 6 && v.all { it.isHexChar() }) {
                                bgHex = "#${v.uppercase()}"
                            }
                        }
                        "schemeClr" -> if (inBg && bgHex == null) {
                            val slot = parser.getAttributeValue(null, "val").orEmpty().lowercase()
                            bgHex = themeColors[slot]
                        }
                        "blip" -> if (inBg && bgImg == null) {
                            for (a in 0 until parser.attributeCount) {
                                if (parser.getAttributeName(a) == "embed") {
                                    val target = relMap[parser.getAttributeValue(a)]
                                    bgImg = target?.let { mediaByPath[it] }
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "bg") break
                }
                event = parser.next()
            }
        }
        return bgHex to bgImg
    }

    private fun parseRels(relsXml: String?): Map<String, String> {
        if (relsXml.isNullOrBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        runCatching {
            val parser = newParser(relsXml)
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (!id.isNullOrBlank() && !target.isNullOrBlank()) {
                        val normalized = if (target.startsWith("../")) {
                            "ppt/" + target.removePrefix("../").trimStart('/').lowercase()
                        } else if (target.startsWith("/")) {
                            target.trimStart('/').lowercase()
                        } else {
                            "ppt/slides/$target".lowercase()
                        }
                        map[id] = normalized
                    }
                }
                event = parser.next()
            }
        }
        return map
    }

    private fun toRelsPath(xmlPath: String): String {
        val dir = xmlPath.substringBeforeLast('/', "")
        val file = xmlPath.substringAfterLast('/')
        return if (dir.isBlank()) "_rels/$file.rels" else "$dir/_rels/$file.rels"
    }

    private fun isColorDark(hex: String): Boolean {
        val clean = hex.removePrefix("#")
        if (clean.length != 6) return false
        val r = clean.substring(0, 2).toIntOrNull(16) ?: return false
        val g = clean.substring(2, 4).toIntOrNull(16) ?: return false
        val b = clean.substring(4, 6).toIntOrNull(16) ?: return false
        val luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
        return luminance < 0.48
    }

    private fun Char.isHexChar(): Boolean =
        this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    private fun newParser(xml: String): XmlPullParser {
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        parser.setInput(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)), "UTF-8")
        return parser
    }
}
