package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.model.AgentRole
import com.example.domain.model.DiffLine
import com.example.domain.model.DiffType
import com.example.ui.theme.AgentBlue
import com.example.ui.theme.AgentGreen
import com.example.ui.theme.AgentOrange
import com.example.ui.theme.AgentPurple
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalSemanticColors

fun AgentRole.drawableRes(): Int = when (this) {
    AgentRole.REPAIR -> R.drawable.bot_repair_purple_1798029834325
    AgentRole.CODER -> R.drawable.bot_coder_orange_1798029834783
    AgentRole.ANALYZER -> R.drawable.bot_analyzer_blue_1798029835219
    AgentRole.COORDINATOR -> R.drawable.bot_coordinator_green_1798029835318
}

fun AgentRole.accentColor(): Color = when (this) {
    AgentRole.REPAIR -> AgentPurple
    AgentRole.CODER -> AgentOrange
    AgentRole.ANALYZER -> AgentBlue
    AgentRole.COORDINATOR -> AgentGreen
}

@Composable
fun AgentRole.displayName(isArabic: Boolean): String = when (this) {
    AgentRole.REPAIR -> if (isArabic) "وكيل الإصلاح والبناء" else "Repair & Rebuild Agent"
    AgentRole.CODER -> if (isArabic) "وكيل تعديل الكود" else "Code Modification Agent"
    AgentRole.ANALYZER -> if (isArabic) "وكيل تحليل APK" else "APK Analysis Agent"
    AgentRole.COORDINATOR -> if (isArabic) "المنسّق الرئيسي" else "Main AI Coordinator"
}

@Composable
fun AgentRole.shortName(isArabic: Boolean): String = when (this) {
    AgentRole.REPAIR -> if (isArabic) "الإصلاح" else "Repair"
    AgentRole.CODER -> if (isArabic) "الكود" else "Coder"
    AgentRole.ANALYZER -> if (isArabic) "التحليل" else "Analyzer"
    AgentRole.COORDINATOR -> if (isArabic) "المنسّق" else "Coordinator"
}

@Composable
fun AgentAvatar(
    role: AgentRole,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = role.drawableRes()),
        contentDescription = role.name,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape((size.value * 0.34f).dp))
    )
}

@Composable
fun SubScreenHeader(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Back",
                tint = MaterialTheme.colorScheme.onBackground
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        )
        if (action != null) {
            action()
        }
    }
}

@Composable
fun PillBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun WarmCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = modifier
        ) {
            content()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(cornerRadius),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = modifier
        ) {
            content()
        }
    }
}

@Composable
fun DiffViewerBlock(
    diff: List<DiffLine>,
    modifier: Modifier = Modifier,
    maxVisible: Int = 40
) {
    val semantic = LocalSemanticColors.current
    val visible = diff.take(maxVisible)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            visible.forEach { line ->
                val bg = when (line.type) {
                    DiffType.ADDED -> semantic.diffAddedBg
                    DiffType.REMOVED -> semantic.diffRemovedBg
                    DiffType.UNCHANGED -> Color.Transparent
                }
                val fg = when (line.type) {
                    DiffType.ADDED -> semantic.diffAddedText
                    DiffType.REMOVED -> semantic.diffRemovedText
                    DiffType.UNCHANGED -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                val prefix = when (line.type) {
                    DiffType.ADDED -> "+"
                    DiffType.REMOVED -> "-"
                    DiffType.UNCHANGED -> " "
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bg)
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = (line.oldLineNumber?.toString() ?: line.newLineNumber?.toString() ?: "").padStart(3),
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        modifier = Modifier.width(26.dp)
                    )
                    Text(
                        text = "$prefix ${line.content}",
                        fontFamily = JetBrainsMonoFamily,
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = fg,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (diff.size > maxVisible) {
                Text(
                    text = "... +${diff.size - maxVisible} more lines",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
fun highlightSyntax(code: String, fileExtension: String): AnnotatedString {
    val isDark = LocalSemanticColors.current.isDark
    val kwColor = if (isDark) Color(0xFF9F84FF) else Color(0xFF6B3AC7)
    val strColor = if (isDark) Color(0xFF66D9A3) else Color(0xFF0E7C61)
    val tagColor = if (isDark) Color(0xFF6EB0FF) else Color(0xFF1F63C4)
    val commentColor = if (isDark) Color(0xFF8C867B) else Color(0xFF857F74)

    val keywords = when (fileExtension.lowercase()) {
        "smali" -> listOf(".class", ".super", ".method", ".end", ".registers", "invoke-super", "invoke-virtual", "const-string", "return-void", "public")
        "kt", "kts", "java" -> listOf("package", "import", "class", "fun", "val", "var", "public", "private", "override", "return", "plugins", "android")
        else -> emptyList()
    }

    return buildAnnotatedString {
        append(code)
        // Strings
        Regex("\"[^\"]*\"").findAll(code).forEach { m ->
            addStyle(SpanStyle(color = strColor), m.range.first, m.range.last + 1)
        }
        // XML tags
        if (fileExtension.equals("xml", true)) {
            Regex("</?[a-zA-Z0-9:._-]+").findAll(code).forEach { m ->
                addStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
            }
        }
        // JSON keys
        if (fileExtension.equals("json", true)) {
            Regex("\"[^\"]+\"\\s*:").findAll(code).forEach { m ->
                addStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold), m.range.first, m.range.last + 1)
            }
        }
        // Keywords
        keywords.forEach { kw ->
            Regex("(^|[\\s(])${Regex.escape(kw)}(?=[\\s(,;]|$)").findAll(code).forEach { m ->
                val start = code.indexOf(kw, m.range.first)
                if (start >= 0) addStyle(SpanStyle(color = kwColor, fontWeight = FontWeight.SemiBold), start, start + kw.length)
            }
        }
        // Comments
        Regex("(//.*|<!--.*?-->|#.*)", RegexOption.DOT_MATCHES_ALL).findAll(code).forEach { m ->
            if (fileExtension.lowercase() !in listOf("xml") || m.value.startsWith("<!--")) {
                addStyle(SpanStyle(color = commentColor), m.range.first, m.range.last + 1)
            }
        }
    }
}

@Composable
fun EmptyStatePanel(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    action: @Composable (() -> Unit)? = null
) {
    WarmCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (action != null) {
                Spacer(modifier = Modifier.height(6.dp))
                action()
            }
        }
    }
}
