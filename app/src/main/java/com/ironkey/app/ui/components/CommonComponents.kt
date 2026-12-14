package com.ironkey.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ironkey.app.data.EntryType
import com.ironkey.app.security.PasswordGenerator
import com.ironkey.app.ui.theme.IronColors

@Composable
fun IronCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    borderColor: Color = IronColors.TitaniumBorder,
    containerColor: Color = IronColors.Carbon,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(content = content)
        }
    } else {
        Surface(
            modifier = modifier,
            shape = shape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Column(content = content)
        }
    }
}

@Composable
fun IronBrandBadge(size: Int = 56) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(IronColors.Carbon)
            .padding(1.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(16.dp),
            color = IronColors.CyanDim,
            border = BorderStroke(1.5.dp, IronColors.CyanAccent)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = "IronKey",
                    tint = IronColors.CyanAccent,
                    modifier = Modifier.size((size * 0.56f).dp)
                )
            }
        }
    }
}

@Composable
fun StrengthMeter(password: String, modifier: Modifier = Modifier) {
    val strength = PasswordGenerator.evaluateStrength(password)
    val bits = PasswordGenerator.estimateEntropyBits(password).toInt()
    val color = when (strength) {
        PasswordGenerator.Strength.WEAK -> IronColors.Crimson
        PasswordGenerator.Strength.FAIR -> IronColors.Amber
        PasswordGenerator.Strength.STRONG -> IronColors.CyanAccent
        PasswordGenerator.Strength.EXCELLENT -> IronColors.Emerald
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (password.isEmpty()) "Inserisci password" else strength.label.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = if (password.isEmpty()) IronColors.Steel else color
            )
            Text(
                text = "$bits bit",
                style = MaterialTheme.typography.labelMedium,
                color = IronColors.Steel
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (password.isEmpty()) 0f else strength.score },
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape),
            color = color,
            trackColor = IronColors.Slate
        )
    }
}

fun entryTypeIcon(type: EntryType): ImageVector = when (type) {
    EntryType.LOGIN -> Icons.Rounded.Key
    EntryType.CARD -> Icons.Rounded.CreditCard
    EntryType.NOTE -> Icons.Rounded.Description
    EntryType.IDENTITY -> Icons.Rounded.Badge
}

@Composable
fun TotpCountdownRing(remainingSeconds: Int, periodSeconds: Int = 30) {
    val progress = (remainingSeconds.toFloat() / periodSeconds.toFloat()).coerceIn(0f, 1f)
    val ringColor = if (remainingSeconds <= 5) IronColors.Crimson else IronColors.CyanAccent
    Box(
        modifier = Modifier.size(38.dp),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxSize(),
            color = ringColor,
            trackColor = IronColors.Slate,
            strokeWidth = 3.dp
        )
        Text(
            text = remainingSeconds.toString(),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = ringColor
        )
    }
}
