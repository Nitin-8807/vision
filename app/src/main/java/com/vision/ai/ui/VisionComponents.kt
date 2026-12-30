package com.vision.ai.ui
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vision.ai.core.HudThemePalette

/** Futuristic Liquid Glass Card with diagonal specular edge glow! */
@Composable
fun GlassCard(
    palette: HudThemePalette,
    modifier: Modifier = Modifier,
    borderColor: Color = palette.primary.copy(alpha = 0.35f),
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.CutCornerShape(14.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.085f),
                        palette.surface.copy(alpha = 0.72f),
                        Color(0xFF030712).copy(alpha = 0.65f)
                    )
                )
            )
            .border(
                width = 1.dp,
                brush = Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = 0.28f),
                        borderColor,
                        palette.secondary.copy(alpha = 0.08f)
                    )
                ),
                shape = androidx.compose.foundation.shape.CutCornerShape(14.dp)
            )
            .padding(14.dp),
        content = content
    )
}

@Composable
fun SectionHeader(title: String, palette: HudThemePalette, subtitle: String? = null) {
    Column(modifier = Modifier.padding(bottom = 8.dp)) {
        Text(
            text = title.uppercase(),
            color = palette.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.9.sp
        )
        if (!subtitle.isNullOrBlank()) {
            Text(text = subtitle, color = palette.textMuted, fontSize = 11.sp)
        }
    }
}

@Composable
fun StatusBadgeRow(
    label: String, ok: Boolean, detail: String, palette: HudThemePalette,
    actionLabel: String? = null, onAction: (() -> Unit)? = null
) {
    val dotColor = if (ok) Color(0xFF00E676) else Color(0xFFFF5252)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(10.dp))
            Column {
                Text(label, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Text(detail, color = if (ok) Color(0xFF86EFAC) else palette.textMuted, fontSize = 11.sp)
            }
        }
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (ok) Color(0x2200E676) else palette.primary.copy(alpha = 0.22f))
                    .border(1.dp, if (ok) dotColor.copy(alpha = 0.45f) else palette.primary, RoundedCornerShape(10.dp))
                    .clickable { onAction() }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(actionLabel, color = if (ok) dotColor else palette.primary, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun CyberChip(
    label: String, palette: HudThemePalette, selected: Boolean = false, onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(
                if (selected) Brush.horizontalGradient(listOf(palette.primary.copy(0.32f), palette.secondary.copy(0.22f)))
                else Brush.horizontalGradient(listOf(Color.White.copy(0.08f), Color.White.copy(0.04f)))
            )
            .border(1.dp, if (selected) palette.primary else Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 7.dp)
    ) {
        Text(text = label, color = if (selected) palette.primary else palette.textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}