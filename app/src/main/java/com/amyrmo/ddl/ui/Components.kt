package com.amyrmo.ddl.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.amyrmo.ddl.ui.theme.DdlColors

// Shared building blocks so every screen keeps the D_DL shape lock:
// cards 24dp, fields 16dp, buttons 16dp, chips are pills; Damavand Red is
// the only accent.

/** Flat matte card surface (the glass treatment is reserved for the main card). */
fun Modifier.ddlCard(radius: Int = 24): Modifier = this
    .clip(RoundedCornerShape(radius.dp))
    .background(DdlColors.Surface)
    .border(1.dp, DdlColors.Outline, RoundedCornerShape(radius.dp))

@Composable
fun ddlFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = DdlColors.SurfaceInset,
    unfocusedContainerColor = DdlColors.SurfaceInset,
    disabledContainerColor = DdlColors.SurfaceInset,
    focusedBorderColor = DdlColors.OutlineStrong,
    unfocusedBorderColor = DdlColors.Outline,
    disabledBorderColor = DdlColors.Outline,
    focusedTextColor = DdlColors.TextPrimary,
    unfocusedTextColor = DdlColors.TextPrimary,
    disabledTextColor = DdlColors.TextPrimary,
    cursorColor = DdlColors.AccentRed
)

@Composable
fun ddlSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = DdlColors.OnAccent,
    checkedTrackColor = DdlColors.AccentRed,
    uncheckedThumbColor = DdlColors.TextSecondary,
    uncheckedTrackColor = DdlColors.SurfaceRaised,
    uncheckedBorderColor = DdlColors.Outline
)

@Composable
fun ddlPrimaryButtonColors() = ButtonDefaults.buttonColors(
    containerColor = DdlColors.AccentRed,
    contentColor = DdlColors.OnAccent,
    disabledContainerColor = DdlColors.SurfaceRaised.copy(alpha = 0.5f),
    disabledContentColor = DdlColors.TextDisabled
)

@Composable
fun ddlSecondaryButtonColors() = ButtonDefaults.buttonColors(
    containerColor = DdlColors.SurfaceRaised,
    contentColor = DdlColors.TextPrimary,
    disabledContainerColor = DdlColors.SurfaceRaised.copy(alpha = 0.5f),
    disabledContentColor = DdlColors.TextDisabled
)

@Composable
fun DdlChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = DdlColors.AccentRed,
            selectedLabelColor = DdlColors.OnAccent,
            containerColor = DdlColors.SurfaceRaised,
            labelColor = DdlColors.TextSecondary
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = DdlColors.Outline,
            selectedBorderColor = Color.Transparent
        )
    )
}

@Composable
fun SectionHeader(
    title: String,
    badge: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = DdlColors.TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(DdlColors.AccentRed, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(text = badge, style = MaterialTheme.typography.labelSmall, color = DdlColors.OnAccent)
            }
        }
        if (secondaryLabel != null && onSecondary != null) {
            TextButton(onClick = onSecondary) {
                Text(text = secondaryLabel, color = DdlColors.TextSecondary)
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(text = actionLabel, color = DdlColors.TextSecondary)
            }
        }
    }
}

/** Thumbnail with an optional duration badge; neutral placeholder icon when there is none. */
@Composable
fun Thumb(
    url: String?,
    modifier: Modifier,
    placeholder: ImageVector,
    badge: String? = null,
    radius: Int = 12
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(radius.dp))
            .background(DdlColors.SurfaceRaised),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = placeholder, contentDescription = null, tint = DdlColors.TextDisabled)
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (!badge.isNullOrBlank()) {
            Text(
                text = badge,
                color = Color.White,
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color(0xB3000000), RoundedCornerShape(6.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, hint: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ddlCard()
            .padding(vertical = 32.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(DdlColors.SurfaceRaised, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = DdlColors.TextDisabled, modifier = Modifier.size(28.dp))
        }
        Text(text = title, style = MaterialTheme.typography.titleSmall, color = DdlColors.TextPrimary, textAlign = TextAlign.Center)
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            color = DdlColors.TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Screen title row used by every tab. */
@Composable
fun ScreenTitle(title: String, subtitle: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.headlineMedium, color = DdlColors.TextPrimary)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = DdlColors.TextSecondary)
            }
        }
        trailing()
    }
}
