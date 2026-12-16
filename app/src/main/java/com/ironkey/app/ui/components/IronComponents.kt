package com.ironkey.app.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironkey.app.ui.theme.IronColors

@Composable
fun IronBrandBadge(size: Int = 64, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .size(size.dp)
            .shadow(elevation = 10.dp, shape = shape, ambientColor = IronColors.BevelShadow, spotColor = IronColors.BevelShadow)
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        IronColors.Slate,
                        IronColors.Carbon
                    )
                )
            )
            .border(
                width = 1.5.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(IronColors.BevelHighlight, IronColors.CyanAccent)
                ),
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Shield,
            contentDescription = "IronKey",
            tint = IronColors.CyanAccent,
            modifier = Modifier.size((size * 0.52f).dp)
        )
    }
}

/**
 * 3D Tactile Elevated Card with top specular highlight, soft vertical gradient, and realistic drop shadow.
 */
@Composable
fun IronCard(
    modifier: Modifier = Modifier,
    borderColor: Color = IronColors.TitaniumBorder,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(18.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val elevation by animateDpAsState(
        targetValue = if (onClick != null && isPressed) 2.dp else 7.dp,
        label = "card3dElevation"
    )
    val clickMod = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = IronColors.BevelShadow,
                spotColor = IronColors.BevelShadow
            )
            .clip(shape)
            .background(IronColors.BevelShadow)
            .padding(bottom = if (onClick != null && isPressed) 1.dp else 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            IronColors.Slate,
                            IronColors.Carbon
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            IronColors.BevelHighlight.copy(alpha = 0.7f),
                            borderColor
                        )
                    ),
                    shape = shape
                )
                .then(clickMod),
            content = content
        )
    }
}

/**
 * 3D Tactile Button with bottom bevel lip that depresses physically when tapped.
 */
@Composable
fun Iron3DButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    isPrimary: Boolean = true,
    accentColor: Color = IronColors.CyanAccent
) {
    val shape = RoundedCornerShape(14.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val lipHeight by animateDpAsState(targetValue = if (isPressed) 1.dp else 4.dp, label = "btn3dLip")

    val topBg = if (isPrimary) {
        Brush.verticalGradient(listOf(accentColor, accentColor.copy(alpha = 0.86f)))
    } else {
        Brush.verticalGradient(listOf(IronColors.Slate, IronColors.Carbon))
    }
    val lipColor = if (isPrimary) IronColors.Cyan3DShadow else IronColors.BevelShadow
    val textColor = if (isPrimary) Color.White else IronColors.Ivory
    val borderBrush = if (isPrimary) {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.45f), accentColor))
    } else {
        Brush.verticalGradient(listOf(IronColors.BevelHighlight, IronColors.TitaniumBorder))
    }

    Box(
        modifier = modifier
            .shadow(if (isPressed) 2.dp else 6.dp, shape)
            .clip(shape)
            .background(lipColor)
            .padding(bottom = lipHeight)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(topBg)
                .border(1.dp, borderBrush, shape)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isPrimary) textColor else accentColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = textColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun IronStatPill(
    label: String,
    value: String,
    accent: Color = IronColors.CyanAccent,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .shadow(4.dp, shape)
            .clip(shape)
            .background(IronColors.BevelShadow)
            .padding(bottom = 2.5.dp)
    ) {
        Row(
            modifier = Modifier
                .clip(shape)
                .background(
                    brush = Brush.verticalGradient(
                        listOf(IronColors.Slate, IronColors.Carbon)
                    )
                )
                .border(BorderStroke(1.dp, accent.copy(alpha = 0.45f)), shape)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Column {
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                    fontWeight = FontWeight.Bold,
                    color = IronColors.Ivory
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = IronColors.Steel
                )
            }
        }
    }
}
