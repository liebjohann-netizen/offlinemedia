package app.offlinemedia

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Calm, low-stimulation monochrome dark palette.
 * Deliberately avoids saturated neon accents and emojis.
 */
object MinimalColors {
    val Bg = Color(0xFF0A0A0C)
    val Surface = Color(0xFF131316)
    val SurfaceElevated = Color(0xFF1B1B20)
    val Bar = Color(0xFF101013)
    val Hairline = Color(0xFF26262C)
    val TextPrimary = Color(0xFFF2F2F4)
    val TextSecondary = Color(0xFF8A8A93)
    val TextMuted = Color(0xFF63636B)
    val PillActiveBg = Color(0xFFF2F2F4)
    val PillActiveFg = Color(0xFF0A0A0C)
    val SubtleHighlight = Color(0x24FFFFFF)
    val SubtleBorder = Color(0x33FFFFFF)
    val SoftWhite = Color(0xE6FFFFFF)
    // Restrained red exclusively for watched/playback progress bars so they stay clearly legible on dark thumbnails
    val ProgressRed = Color(0xFFE53935)
}

fun ratingIcon(rating: VideoRating, filled: Boolean): ImageVector = when (rating) {
    VideoRating.DISLIKE -> if (filled) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown
    VideoRating.LIKE -> if (filled) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp
    VideoRating.NEUTRAL, VideoRating.NONE -> Icons.Default.HorizontalRule
}

/**
 * Ultra-clean monochrome 3-stage segmented rating control: Dislike | Neutral | Like.
 * Uses pure vector icons with zero emojis and hairline dividers.
 */
@Composable
fun CompactRatingSegmentedControl(
    selectedRating: VideoRating,
    onSelect: (VideoRating) -> Unit,
    modifier: Modifier = Modifier,
    transparentBackdrop: Boolean = false,
) {
    val bg = if (transparentBackdrop) Color(0x55000000) else MinimalColors.SurfaceElevated
    val border = if (transparentBackdrop) Color(0x28FFFFFF) else MinimalColors.Hairline

    Row(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(0.75.dp, border, RoundedCornerShape(8.dp)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val options = listOf(VideoRating.DISLIKE, VideoRating.NEUTRAL, VideoRating.LIKE)
        options.forEachIndexed { index, option ->
            val isSelected = selectedRating == option
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(34.dp)
                    .background(if (isSelected) Color(0x28FFFFFF) else Color.Transparent)
                    .clickable {
                        // Tapping the active option again clears back to NONE unless user wants neutral
                        onSelect(option)
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = ratingIcon(option, filled = isSelected),
                    contentDescription = option.label,
                    tint = if (isSelected) MinimalColors.TextPrimary else MinimalColors.TextMuted,
                    modifier = Modifier.size(15.dp)
                )
            }
            if (index < options.lastIndex) {
                Box(
                    modifier = Modifier
                        .width(0.75.dp)
                        .height(14.dp)
                        .background(border)
                )
            }
        }
    }
}

/**
 * Expanded clean segmented rating control for Endscreen and Dialogs.
 */
@Composable
fun ExpandedRatingSegmentedControl(
    selectedRating: VideoRating,
    onSelect: (VideoRating) -> Unit,
    modifier: Modifier = Modifier,
    allowUnselected: Boolean = false,
) {
    val effective = if (selectedRating == VideoRating.NONE && !allowUnselected) VideoRating.NEUTRAL else selectedRating
    val options = listOf(VideoRating.DISLIKE, VideoRating.NEUTRAL, VideoRating.LIKE)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MinimalColors.Surface)
            .border(0.75.dp, MinimalColors.Hairline, RoundedCornerShape(10.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = effective == option
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) MinimalColors.PillActiveBg else Color.Transparent)
                    .clickable { onSelect(option) }
                    .padding(vertical = 10.dp, horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = ratingIcon(option, filled = isSelected),
                    contentDescription = option.label,
                    tint = if (isSelected) MinimalColors.PillActiveFg else MinimalColors.TextSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = option.label,
                    color = if (isSelected) MinimalColors.PillActiveFg else MinimalColors.TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                )
            }
        }
    }
}
