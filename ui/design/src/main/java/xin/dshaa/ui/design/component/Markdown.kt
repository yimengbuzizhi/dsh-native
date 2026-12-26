package xin.dshaa.ui.design.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import xin.dshaa.ui.design.glass.Candy
import xin.dshaa.ui.design.glass.Capsule
import xin.dshaa.ui.design.glass.Feel
import xin.dshaa.ui.design.glass.RoundedRectangle
import xin.dshaa.ui.design.glass.clear
import xin.dshaa.ui.design.glass.flatWash
import xin.dshaa.ui.design.glass.pressable
import xin.dshaa.ui.design.theme.DshTheme2

/**
 * 优化版轻量 Markdown 渲染器：
 * - 代码块（带语言徽章 + 一键复制 + 横向滚动）
 * - 标题（克制字号阶梯 + 自然段前留白）
 * - 引用块（全高自适应色条 + 柔底卡片，修复固定 46dp 截断问题）
 * - 有序 / 无序列表、水平分隔线（--- / *** / ___）
 * - 表格（表头柔底 + 隔行微着色 + 宽表横向滚动）
 * - 行内：**粗体**、`代码`、*斜体*、~~删除线~~、[链接](url)
 * - 流式渲染：已稳定段落走缓存解析，尾部未闭合段 O(1) 纯文本更新。
 */
private sealed interface MdBlock {
    data class Paragraph(val text: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class Bullets(val items: List<String>, val ordered: Boolean) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock
    data object Divider : MdBlock
}

private val HEADING_REGEX = Regex("^(#{1,6})\\s+(.*)$")
private val TABLE_SEP_REGEX = Regex("^\\s*\\|?[\\s:|-]+\\|\\s*$")
private val BULLET_REGEX = Regex("^\\s*([-*+]|\\d+[.)])\\s+(.*)$")
private val DIVIDER_REGEX = Regex("^\\s*(?:[-*_]\\s*){3,}$")
private val LINK_REGEX = Regex("\\[([^\\]]+)]\\(([^)\\s]+)\\)")

private fun parseMarkdown(src: String): List<MdBlock> {
    val lines = src.replace("\r\n", "\n").split('\n')
    val out = ArrayList<MdBlock>()
    var i = 0
    val para = StringBuilder()

    fun flushPara() {
        if (para.isNotBlank()) {
            out += MdBlock.Paragraph(para.toString().trim())
            para.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmedStart = line.trimStart()
        if (trimmedStart.startsWith("```")) {
            flushPara()
            val lang = trimmedStart.removePrefix("```").trim()
            val code = StringBuilder()
            i++
            while (i < lines.size && !lines[i].trimStart().startsWith("```")) {
                code.append(lines[i]).append('\n')
                i++
            }
            if (i < lines.size) i++
            out += MdBlock.Code(lang, code.toString().trimEnd('\n'))
            continue
        }
        val heading = HEADING_REGEX.find(line)
        if (heading != null) {
            flushPara()
            out += MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2].trim())
            i++
            continue
        }
        if (DIVIDER_REGEX.matches(line)) {
            flushPara()
            out += MdBlock.Divider
            i++
            continue
        }
        // 表格：| a | b |  +  |---| 分隔行 + 数据行
        if (trimmedStart.startsWith("|")) {
            val raw = ArrayList<String>()
            var j = i
            while (j < lines.size && lines[j].trimStart().startsWith("|")) {
                raw += lines[j]
                j++
            }
            if (raw.size >= 2 && TABLE_SEP_REGEX.matches(raw[1])) {
                flushPara()
                val header = splitTableRow(raw[0])
                val rows = raw.drop(2).map { splitTableRow(it) }
                out += MdBlock.Table(header, rows)
                i = j
                continue
            }
        }
        if (trimmedStart.startsWith(">")) {
            flushPara()
            val q = StringBuilder()
            while (i < lines.size && lines[i].trimStart().startsWith(">")) {
                val stripped = lines[i].trimStart().removePrefix(">").removePrefix(" ")
                q.append(stripped).append('\n')
                i++
            }
            out += MdBlock.Quote(q.toString().trimEnd())
            continue
        }
        val bullet = BULLET_REGEX.find(line)
        if (bullet != null) {
            flushPara()
            val ordered = bullet.groupValues[1].first().isDigit()
            val items = ArrayList<String>()
            while (i < lines.size) {
                val m = BULLET_REGEX.find(lines[i]) ?: break
                val itemOrdered = m.groupValues[1].first().isDigit()
                if (itemOrdered != ordered) break
                items += m.groupValues[2]
                i++
            }
            out += MdBlock.Bullets(items, ordered)
            continue
        }
        if (line.isBlank()) {
            flushPara()
        } else {
            if (para.isNotEmpty()) para.append('\n')
            para.append(line)
        }
        i++
    }
    flushPara()
    return out
}

private fun splitTableRow(line: String): List<String> =
    line.trim().trimEnd('|').removePrefix("|").split('|').map { it.trim() }

/**
 * 流式切分：找出位于未闭合围栏代码块之外的最后一个 `\n\n` 边界。
 * 返回 `(已稳定前缀, 正在吐字的尾部)`，让流式期间只按 O(1) 渲染尾部，避免每 token O(n²) 重跑全文正则。
 */
private fun splitStreamingMarkdown(text: String): Pair<String, String> {
    if (text.length < 160) return "" to text
    var inFence = false
    var lastSafeSplit = -1
    var pos = 0
    val len = text.length
    while (pos < len) {
        val nl = text.indexOf('\n', pos)
        val lineEnd = if (nl == -1) len else nl
        val line = text.substring(pos, lineEnd)
        if (line.trimStart().startsWith("```")) {
            inFence = !inFence
        } else if (!inFence && line.isBlank() && pos > 0) {
            lastSafeSplit = if (nl == -1) len else nl + 1
        }
        if (nl == -1) break
        pos = nl + 1
    }
    if (lastSafeSplit <= 0 || lastSafeSplit >= len) return "" to text
    return text.substring(0, lastSafeSplit).trimEnd() to text.substring(lastSafeSplit)
}

@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = DshTheme2.colors.text,
    streaming: Boolean = false,
) {
    val split = if (streaming) splitStreamingMarkdown(text) else (text to "")
    val stableText = split.first
    val tailText = split.second
    val blocks = remember(stableText) { if (stableText.isEmpty()) emptyList() else parseMarkdown(stableText) }
    val c = DshTheme2.colors
    val bodyStyle = remember(style) {
        style.copy(
            fontSize = 15.5.sp,
            lineHeight = 24.5.sp,
            letterSpacing = 0.1.sp,
        )
    }
    // H6（docs/182）：选区容器上提到整条消息的整列，同一消息内可连续跨段选区。
    SelectionContainer {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            blocks.forEachIndexed { idx, block ->
                when (block) {
                    is MdBlock.Paragraph -> InlineText(block.text, bodyStyle, color)
                    is MdBlock.Heading -> {
                        val (size, weight) = when (block.level) {
                            1 -> 20.sp to FontWeight.Bold
                            2 -> 18.sp to FontWeight.Bold
                            3 -> 16.5.sp to FontWeight.SemiBold
                            else -> 15.5.sp to FontWeight.SemiBold
                        }
                        val topPad = if (idx == 0) 0.dp else if (block.level <= 2) 8.dp else 4.dp
                        InlineText(
                            block.text,
                            bodyStyle.copy(
                                fontSize = size,
                                fontWeight = weight,
                                lineHeight = (size.value * 1.4f).sp,
                            ),
                            color,
                            modifier = Modifier.padding(top = topPad),
                        )
                    }
                    is MdBlock.Code -> CodeBlock(block.lang, block.code)
                    is MdBlock.Bullets -> Column(
                        modifier = Modifier.padding(vertical = 1.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        block.items.forEachIndexed { index, item ->
                            Row(Modifier.fillMaxWidth()) {
                                if (block.ordered) {
                                    Text(
                                        "${index + 1}.",
                                        style = bodyStyle.copy(fontWeight = FontWeight.Medium),
                                        color = c.brand.copy(alpha = 0.85f),
                                        modifier = Modifier.width(26.dp),
                                    )
                                } else {
                                    Box(
                                        Modifier.width(18.dp).padding(top = 10.dp),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        Box(
                                            Modifier
                                                .size(5.dp)
                                                .clip(RoundedCornerShape(50))
                                                .background(c.brand.copy(alpha = 0.65f)),
                                        )
                                    }
                                }
                                InlineText(item, bodyStyle, color, Modifier.weight(1f))
                            }
                        }
                    }
                    is MdBlock.Quote -> {
                        val g = clear
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .flatWash(RoundedRectangle(14.dp), tint = g.glass)
                                .height(IntrinsicSize.Min),
                        ) {
                            Box(
                                Modifier
                                    .width(3.5.dp)
                                    .fillMaxHeight()
                                    .background(c.brand.copy(alpha = 0.82f)),
                            )
                            Box(Modifier.weight(1f).padding(horizontal = 12.dp, vertical = 10.dp)) {
                                InlineText(
                                    block.text,
                                    bodyStyle.copy(fontSize = 14.5.sp, lineHeight = 22.5.sp),
                                    c.sub,
                                )
                            }
                        }
                    }
                    is MdBlock.Table -> TableBlock(block.header, block.rows, c)
                    MdBlock.Divider -> Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(1.dp)
                            .background(c.line2),
                    )
                }
            }
            if (tailText.isNotEmpty()) {
                Text(text = tailText, style = bodyStyle, color = color)
            }
        }
    }
}

@Composable
private fun TableBlock(header: List<String>, rows: List<List<String>>, c: xin.dshaa.ui.design.theme.DshColors) {
    val g = clear
    val columns = maxOf(header.size, rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
    val wide = columns > 3
    val headerBg = if (c.isDark) Color.White.copy(alpha = 0.08f) else c.brand.copy(alpha = 0.08f)
    val zebraBg = if (c.isDark) Color.White.copy(alpha = 0.03f) else Color.Black.copy(alpha = 0.025f)
    Box(
        Modifier
            .fillMaxWidth()
            .flatWash(RoundedRectangle(16.dp), tint = g.glass)
            .then(if (wide) Modifier.horizontalScroll(rememberScrollState()) else Modifier),
    ) {
        Column(if (wide) Modifier else Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .then(if (wide) Modifier else Modifier.fillMaxWidth())
                    .background(headerBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                for (col in 0 until columns) {
                    Text(
                        header.getOrElse(col) { "" },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = c.text,
                        modifier = if (wide) {
                            Modifier.widthIn(min = 96.dp, max = 180.dp).padding(end = 10.dp)
                        } else {
                            Modifier.weight(1f).padding(end = 6.dp)
                        },
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line2))
            rows.forEachIndexed { rowIdx, row ->
                Row(
                    Modifier
                        .then(if (wide) Modifier else Modifier.fillMaxWidth())
                        .background(if (rowIdx % 2 == 1) zebraBg else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                ) {
                    for (col in 0 until columns) {
                        Text(
                            row.getOrElse(col) { "" },
                            style = MaterialTheme.typography.bodySmall,
                            color = c.sub,
                            modifier = if (wide) {
                                Modifier.widthIn(min = 96.dp, max = 180.dp).padding(end = 10.dp)
                            } else {
                                Modifier.weight(1f).padding(end = 6.dp)
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlock(lang: String, code: String) {
    val c = DshTheme2.colors
    val clipboard = LocalClipboardManager.current
    var copied by remember(code) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1_800)
            copied = false
        }
    }
    val containerBg = if (c.isDark) Color(0xFF0A101C).copy(alpha = 0.88f) else Color(0xFF181E29).copy(alpha = 0.94f)
    val headerBg = if (c.isDark) Color.White.copy(alpha = 0.06f) else Color.White.copy(alpha = 0.07f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedRectangle(16.dp))
            .background(containerBg)
            .border(1.dp, Color.White.copy(alpha = if (c.isDark) 0.12f else 0.10f), RoundedRectangle(16.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(headerBg)
                .padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                lang.ifBlank { "code" },
                style = MaterialTheme.typography.labelSmall,
                fontFamily = FontFamily.Monospace,
                color = Color(0xFF9AB0CE),
                modifier = Modifier.weight(1f),
            )
            Row(
                Modifier
                    .clip(Capsule)
                    .background(if (copied) Candy.Mint.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.08f))
                    .pressable(
                        onClick = {
                            clipboard.setText(AnnotatedString(code))
                            copied = true
                        },
                        pressedScale = 0.92f,
                        feel = Feel.Tap,
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                    contentDescription = if (copied) "已复制" else "复制代码",
                    tint = if (copied) Candy.Mint else Color(0xFFB8C7DC),
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    if (copied) "已复制" else "复制",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (copied) Candy.Mint else Color(0xFFD0DCF0),
                )
            }
        }
        Text(
            code,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 20.sp,
            ),
            color = Color(0xFFDCE6F7),
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 11.dp),
        )
    }
}

/** 行内：**粗体**、`代码`、*斜体*、~~删除线~~、[链接](url)。 */
@Composable
private fun InlineText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val c = DshTheme2.colors
    val parsed = remember(text, color, c.isDark, c.brandBright) {
        annotated(text, color, c)
    }
    Text(
        parsed,
        style = style,
        color = color,
        modifier = modifier,
    )
}

private fun annotated(text: String, color: Color, c: xin.dshaa.ui.design.theme.DshColors): AnnotatedString =
    buildAnnotatedString {
        var i = 0
        val hasBracket = text.indexOf('[') >= 0
        var nextLink: MatchResult? = if (hasBracket) LINK_REGEX.find(text, 0) else null
        while (i < text.length) {
            if (nextLink != null && nextLink.range.first < i) {
                nextLink = LINK_REGEX.find(text, i)
            }
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end < 0) {
                        append(text.substring(i)); i = text.length
                    } else {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    }
                }
                text.startsWith("~~", i) -> {
                    val end = text.indexOf("~~", i + 2)
                    if (end < 0) {
                        append(text.substring(i)); i = text.length
                    } else {
                        withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough, color = c.sub)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    }
                }
                nextLink != null && nextLink.range.first == i -> {
                    val url = nextLink.groupValues[2]
                    withLink(
                        androidx.compose.ui.text.LinkAnnotation.Url(
                            url = url,
                            styles = androidx.compose.ui.text.TextLinkStyles(
                                style = SpanStyle(
                                    color = c.brandBright,
                                    fontWeight = FontWeight.Medium,
                                    textDecoration = TextDecoration.Underline,
                                ),
                            ),
                        ),
                    ) { append(nextLink.groupValues[1]) }
                    i = nextLink.range.last + 1
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end < 0) {
                        append(text.substring(i)); i = text.length
                    } else {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.5.sp,
                                background = if (c.isDark) Color(0xFF1D2940) else Color(0xFFEAF0F8),
                                color = if (c.isDark) Color(0xFFBFD7FF) else Color(0xFF1E3A5F),
                            ),
                        ) {
                            append("\u2009" + text.substring(i + 1, end) + "\u2009")
                        }
                        i = end + 1
                    }
                }
                text[i] == '*' && !text.startsWith("**", i) && i + 1 < text.length && text[i + 1] != ' ' -> {
                    val end = text.indexOf('*', i + 1)
                    if (end <= i + 1 || text[end - 1] == ' ') {
                        append('*'); i += 1
                    } else {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    }
                }
                else -> {
                    val boldIdx = text.indexOf("**", i + 1)
                    val strikeIdx = text.indexOf("~~", i + 1)
                    val codeIdx = text.indexOf('`', i + 1)
                    val italicIdx = text.indexOf('*', i + 1)
                    val linkIdx = if (nextLink != null && nextLink.range.first > i) nextLink.range.first else -1
                    var next = text.length
                    if (boldIdx > i && boldIdx < next) next = boldIdx
                    if (strikeIdx > i && strikeIdx < next) next = strikeIdx
                    if (codeIdx > i && codeIdx < next) next = codeIdx
                    if (italicIdx > i && italicIdx < next) next = italicIdx
                    if (linkIdx > i && linkIdx < next) next = linkIdx
                    append(text.substring(i, next))
                    i = next
                }
            }
        }
    }
