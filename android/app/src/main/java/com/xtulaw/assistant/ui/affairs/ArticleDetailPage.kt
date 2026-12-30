package com.xtulaw.assistant.ui.affairs

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.xtulaw.assistant.data.local.DocumentAttachment
import com.xtulaw.assistant.data.local.NoticeWithState
import com.xtulaw.assistant.data.local.RuleWithState
import com.xtulaw.assistant.ui.common.GlassCard
import com.xtulaw.assistant.ui.common.GlassCircleIconButton
import com.xtulaw.assistant.ui.common.LiquidGlassSurface
import com.xtulaw.assistant.ui.common.LocalIsTabletSheet
import com.xtulaw.assistant.ui.common.SoftPillBadge
import com.xtulaw.assistant.ui.common.SystemIntents
import com.xtulaw.assistant.ui.common.adaptiveNavigationBarsPadding
import com.xtulaw.assistant.ui.common.adaptiveStatusBarsPadding
import com.xtulaw.assistant.ui.common.bounceClickable
import com.xtulaw.assistant.ui.theme.MintGreen
import com.xtulaw.assistant.ui.theme.SoftAmber
import com.xtulaw.assistant.ui.theme.SoftCoral
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

data class ArticleDetailModel(
    val id: String,
    val isRule: Boolean,
    val title: String,
    val publishDate: String,
    val isPinned: Boolean,
    val tags: List<String>,
    val summary: String,
    val contentHtml: String,
    val attachments: List<DocumentAttachment>,
    val sourceUrl: String,
    val isExternal: Boolean,
    val isBookmarked: Boolean,
    val isUserPinned: Boolean
) {
    companion object {
        fun fromNotice(item: NoticeWithState) = ArticleDetailModel(
            id = item.notice.id,
            isRule = false,
            title = item.notice.title,
            publishDate = item.notice.publishDate,
            isPinned = item.notice.isPinned,
            tags = item.notice.tagList,
            summary = item.notice.summary,
            contentHtml = item.notice.contentHtml,
            attachments = item.notice.attachmentList,
            sourceUrl = item.notice.sourceUrl,
            isExternal = item.notice.isExternal,
            isBookmarked = item.isBookmarked,
            isUserPinned = item.isUserPinned
        )

        fun fromRule(item: RuleWithState) = ArticleDetailModel(
            id = item.rule.id,
            isRule = true,
            title = item.rule.title,
            publishDate = item.rule.publishDate,
            isPinned = item.rule.isPinned,
            tags = item.rule.tagList,
            summary = item.rule.summary,
            contentHtml = item.rule.contentHtml,
            attachments = item.rule.attachmentList,
            sourceUrl = item.rule.sourceUrl,
            isExternal = item.rule.isExternal,
            isBookmarked = item.isBookmarked,
            isUserPinned = item.isUserPinned
        )
    }
}

private sealed interface ArticleContentBlock {
    data class Heading(val text: String) : ArticleContentBlock
    data class Paragraph(val text: String) : ArticleContentBlock
    data class ImageUrl(val url: String) : ArticleContentBlock
    data class TableRow(val cells: List<String>) : ArticleContentBlock
}

/**
 * 统一文章详情页（同时服务「通知公告」与「规章制度」）：
 * - 清洗博达/Word 富文本内联 RGB 脏样式，深浅色模式皆清晰悦目，支持长按选中复制条款；
 * - 底部固定展示可点击的附件卡片列表（调用系统浏览器下载或系统文档应用打开）；
 * - 右上角支持星标收藏与一键跳转官网原文。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArticleDetailPage(
    article: ArticleDetailModel,
    onBack: () -> Unit,
    onMarkRead: () -> Unit,
    onToggleBookmark: () -> Unit,
    onTogglePin: () -> Unit,
    onToast: (String) -> Unit
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val inTabletSheet = LocalIsTabletSheet.current

    LaunchedEffect(article.id) {
        onMarkRead()
    }

    val blocks = remember(article.id, article.contentHtml, article.title, article.sourceUrl) {
        parseCleanArticleBlocks(article.contentHtml, article.title, article.sourceUrl)
    }

    var attachmentsExpanded by remember(article.id) { mutableStateOf(article.attachments.size <= 2) }
    val starScale by animateFloatAsState(
        targetValue = if (article.isBookmarked) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "detailStarScale"
    )
    val pinScale by animateFloatAsState(
        targetValue = if (article.isUserPinned) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "detailPinScale"
    )

    // 底部附件托盘高度留白，避免遮挡文章末尾条款
    val bottomScrollPadding = when {
        article.attachments.isEmpty() -> 40.dp
        attachmentsExpanded -> (108 + article.attachments.size.coerceAtMost(3) * 60).dp
        else -> 132.dp
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .adaptiveStatusBarsPadding(sheetTopPadding = 8.dp)
        ) {
            // 顶部导航栏：返回 + 栏目名 + 右上角星标收藏与跳转官网原文
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                GlassCircleIconButton(
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "返回",
                    onClick = onBack,
                    size = 40.dp
                )
                Text(
                    text = if (article.isRule) "规章制度" else "通知公告",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                GlassCircleIconButton(
                    icon = if (article.isUserPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (article.isUserPinned) "取消置顶" else "置顶内容",
                    tint = if (article.isUserPinned) SoftCoral else MaterialTheme.colorScheme.onSurface,
                    onClick = onTogglePin,
                    size = 40.dp,
                    modifier = Modifier.graphicsLayer(
                        scaleX = pinScale,
                        scaleY = pinScale,
                        rotationZ = if (article.isUserPinned) 0f else 28f
                    )
                )
                GlassCircleIconButton(
                    icon = if (article.isBookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    contentDescription = if (article.isBookmarked) "取消星标" else "星标收藏",
                    tint = if (article.isBookmarked) SoftAmber else MaterialTheme.colorScheme.onSurface,
                    onClick = onToggleBookmark,
                    size = 40.dp,
                    modifier = Modifier.graphicsLayer(scaleX = starScale, scaleY = starScale)
                )
                GlassCircleIconButton(
                    icon = Icons.Default.OpenInBrowser,
                    contentDescription = "查看官网原文",
                    onClick = {
                        if (!SystemIntents.openAttachment(context, article.sourceUrl)) {
                            onToast("未能打开原文链接")
                        }
                    },
                    size = 40.dp
                )
            }

            // 正文滚动阅读区
            val contentHorizPad = if (inTabletSheet) 24.dp else 18.dp
            SelectionContainer {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = contentHorizPad, end = contentHorizPad, top = 6.dp, bottom = bottomScrollPadding)
                ) {
                    // 标题与元数据卡片
                    GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(18.dp)
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (article.isUserPinned) {
                                    SoftPillBadge(
                                        text = "已置顶",
                                        containerColor = SoftCoral.copy(alpha = 0.16f),
                                        contentColor = SoftCoral
                                    )
                                }
                                article.tags.forEach { tag ->
                                    SoftPillBadge(
                                        text = tag,
                                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                                if (article.isExternal) {
                                    SoftPillBadge(
                                        text = "微信公众号",
                                        containerColor = MintGreen.copy(alpha = 0.16f),
                                        contentColor = MintGreen
                                    )
                                }
                            }

                            Text(
                                text = article.title,
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            Text(
                                text = "发布于 ${article.publishDate} · ${if (article.isExternal) "湘大法学微信公众号" else "湘潭大学法学学部官网"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 正文主体卡片
                    GlassCard(cornerRadius = 22.dp, modifier = Modifier.fillMaxWidth()) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(18.dp)
                        ) {
                            if (blocks.isEmpty()) {
                                Text(
                                    text = article.summary.ifBlank { "该文章正文暂未离线缓存，请点击下方按钮前往原文查看。" },
                                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Button(
                                    onClick = {
                                        if (!SystemIntents.openAttachment(context, article.sourceUrl)) {
                                            onToast("未能打开原文链接")
                                        }
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp)
                                ) {
                                    Icon(Icons.Default.OpenInBrowser, null, Modifier.size(17.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text("前往原文查看完整内容", style = MaterialTheme.typography.labelLarge)
                                }
                            } else {
                                blocks.forEach { block ->
                                    when (block) {
                                        is ArticleContentBlock.Heading -> {
                                            Text(
                                                text = block.text,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(top = 4.dp)
                                            )
                                        }

                                        is ArticleContentBlock.Paragraph -> {
                                            Text(
                                                text = block.text,
                                                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        is ArticleContentBlock.TableRow -> {
                                            val isDark = isSystemInDarkTheme()
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(
                                                        if (isDark) Color.White.copy(alpha = 0.05f)
                                                        else Color(0xFFF3F6FB)
                                                    )
                                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                            ) {
                                                block.cells.forEach { cell ->
                                                    Text(
                                                        text = cell,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                        }

                                        is ArticleContentBlock.ImageUrl -> {
                                            AsyncImage(
                                                model = block.url,
                                                contentDescription = null,
                                                contentScale = ContentScale.FillWidth,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (blocks.isNotEmpty() && article.sourceUrl.isNotBlank()) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f))
                                    .bounceClickable(pressedScale = 0.94f, haptic = true) {
                                        if (!SystemIntents.openAttachment(context, article.sourceUrl)) {
                                            onToast("未能打开原文链接")
                                        }
                                    }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    Icons.Default.OpenInBrowser,
                                    null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "在浏览器中查看官网原文",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 底部固定附件卡片列表（有附件时常驻底部，一键调用系统浏览器下载或系统文档应用打开）
        if (article.attachments.isNotEmpty()) {
            LiquidGlassSurface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                shadowElevation = 18.dp,
                darkAlpha = 0.94f,
                lightAlpha = 0.97f,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .adaptiveNavigationBarsPadding(sheetBottomPadding = 4.dp)
                        .padding(horizontal = if (inTabletSheet) 22.dp else 16.dp, vertical = 12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Default.AttachFile,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "附件材料（${article.attachments.size}）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (article.attachments.size > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .bounceClickable(pressedScale = 0.92f) {
                                        attachmentsExpanded = !attachmentsExpanded
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = if (attachmentsExpanded) "收起" else "展开全部",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = if (attachmentsExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandLess,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    val displayed = if (attachmentsExpanded) article.attachments else article.attachments.take(1)
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 210.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        displayed.forEach { att ->
                            AttachmentActionCard(
                                attachment = att,
                                onClick = {
                                    val ok = SystemIntents.openAttachment(context, att.url)
                                    if (ok) {
                                        onToast("正在调用系统浏览器打开 / 下载附件")
                                    } else {
                                        onToast("未能打开附件链接，请尝试右上角跳转原文")
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentActionCard(
    attachment: DocumentAttachment,
    onClick: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val extUpper = attachment.ext.uppercase().ifBlank { "FILE" }
    val (chipBg, chipFg) = when (attachment.ext.lowercase()) {
        "pdf" -> SoftCoral.copy(alpha = 0.16f) to SoftCoral
        "doc", "docx" -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) to MaterialTheme.colorScheme.primary
        "xls", "xlsx" -> MintGreen.copy(alpha = 0.16f) to MintGreen
        "zip", "rar" -> SoftAmber.copy(alpha = 0.18f) to SoftAmber
        else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val shape = RoundedCornerShape(14.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (isDark) Color(0xFF1A1E2A) else Color.White)
            .border(
                width = 0.75.dp,
                color = if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.06f),
                shape = shape
            )
            .bounceClickable(pressedScale = 0.97f, haptic = true, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(chipBg)
                .padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
            Text(
                text = extUpper,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = chipFg
            )
        }

        Text(
            text = attachment.name,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f))
        ) {
            Icon(
                imageVector = Icons.Default.Download,
                contentDescription = "下载附件",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private val BLOCK_TAG_NAMES = setOf(
    "div", "section", "article", "main", "p", "h1", "h2", "h3", "h4",
    "ul", "ol", "li", "table", "blockquote", "header", "footer"
)

/**
 * 将博达站群/Word/微信公众号富文本 HTML 清洗为适配深浅色原生阅读排版的结构化段落、表格与配图。
 */
private fun parseCleanArticleBlocks(
    rawHtml: String,
    title: String,
    baseUrl: String = ""
): List<ArticleContentBlock> {
    if (rawHtml.isBlank()) return emptyList()
    return runCatching {
        val doc = Jsoup.parseBodyFragment(rawHtml, baseUrl)
        doc.select("script, style, iframe, form, nav").remove()
        val blocks = mutableListOf<ArticleContentBlock>()
        val normTitle = title.replace(Regex("\\s+"), "")
        val seenImgUrls = mutableSetOf<String>()
        val fileIconRe = Regex("fileTypeImages|icon_|/tpl/|spacer\\.gif", RegexOption.IGNORE_CASE)

        fun resolveImgUrl(img: Element): String {
            val rawSrc = img.attr("src").trim()
            val chosen = if (rawSrc.isBlank() || rawSrc.startsWith("data:", ignoreCase = true)) {
                img.attr("data-src").trim().ifBlank { img.attr("orisrc").trim() }
            } else {
                rawSrc
            }
            if (chosen.isBlank() || chosen.startsWith("data:", ignoreCase = true)) return ""
            if (chosen.startsWith("http", ignoreCase = true)) return chosen
            val abs = img.absUrl("src").ifBlank { img.absUrl("data-src") }.trim()
            return if (abs.startsWith("http", ignoreCase = true)) abs else ""
        }

        fun collectImages(el: Element) {
            for (img in el.select("img")) {
                val src = resolveImgUrl(img)
                if (src.startsWith("http", true) && !fileIconRe.containsMatchIn(src) && seenImgUrls.add(src)) {
                    blocks.add(ArticleContentBlock.ImageUrl(src))
                }
            }
        }

        fun appendParagraphLines(el: Element, prefix: String = "") {
            collectImages(el)
            // 把 <br> 转成分段换行，避免长条款粘成一整块
            val clone = el.clone()
            clone.select("br").after("\n")
            val rawLines = clone.wholeText().split('\n')
            for (line in rawLines) {
                val txt = cleanLineText(line)
                if (txt.isEmpty()) continue
                val compact = txt.replace(Regex("\\s+"), "")
                if (blocks.isEmpty() && compact == normTitle) continue
                blocks.add(ArticleContentBlock.Paragraph(prefix + txt))
            }
        }

        fun collectFromElement(el: Element) {
            val tag = el.tagName().lowercase()
            when (tag) {
                "h1", "h2", "h3", "h4" -> {
                    val txt = cleanLineText(el.text())
                    if (txt.isNotEmpty() && txt.replace(Regex("\\s+"), "") != normTitle) {
                        blocks.add(ArticleContentBlock.Heading(txt))
                    }
                }

                "table" -> {
                    for (tr in el.select("tr")) {
                        val cells = tr.select("> th, > td").map { cleanLineText(it.text()) }.filter { it.isNotEmpty() }
                        if (cells.isNotEmpty()) {
                            blocks.add(ArticleContentBlock.TableRow(cells.take(6)))
                        }
                    }
                }

                "p", "li", "blockquote" -> {
                    val hasNestedBlock = el.children().any { it.tagName().lowercase() in BLOCK_TAG_NAMES }
                    if (hasNestedBlock) {
                        for (child in el.children()) collectFromElement(child)
                    } else {
                        appendParagraphLines(el, prefix = if (tag == "li") "• " else "")
                    }
                }

                "img" -> {
                    val src = resolveImgUrl(el)
                    if (src.startsWith("http", true) && !fileIconRe.containsMatchIn(src) && seenImgUrls.add(src)) {
                        blocks.add(ArticleContentBlock.ImageUrl(src))
                    }
                }

                else -> {
                    val hasBlockChild = el.children().any { it.tagName().lowercase() in BLOCK_TAG_NAMES }
                    if (!hasBlockChild) {
                        // 仅含行内 <span>/<a>/<strong> 子元素时作为一整段输出，防止微信富文本逐词断行
                        appendParagraphLines(el)
                    } else {
                        for (child in el.children()) {
                            collectFromElement(child)
                        }
                    }
                }
            }
        }

        val root = doc.body()
        val rootHasBlockChild = root.children().any { it.tagName().lowercase() in BLOCK_TAG_NAMES }
        if (!rootHasBlockChild) {
            appendParagraphLines(root)
        } else {
            for (child in root.children()) {
                collectFromElement(child)
            }
        }
        blocks
    }.getOrDefault(emptyList())
}

private fun cleanLineText(raw: String): String = raw
    .replace("\u00a0", " ")
    .replace("\u200b", "")
    .replace(Regex("[ \\t\\r\\n]+"), " ")
    .trim()
