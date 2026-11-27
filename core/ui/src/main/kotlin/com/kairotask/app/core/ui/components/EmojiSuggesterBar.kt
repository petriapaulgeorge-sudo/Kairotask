package com.kairotask.app.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kairotask.app.core.model.MultilingualEmojiSuggester
import com.kairotask.app.core.ui.theme.KairotaskColors

/**
 * Live compact horizontal bar showing the task's leading emoji badge, top 5 offline multilingual
 * emoji suggestions, lock/auto toggle, and a `+` button launching the categorized full emoji picker.
 */
@Composable
fun LiveEmojiSuggestionBar(
    selectedEmoji: String,
    isUserLocked: Boolean,
    suggestions: List<String>,
    onSelectAndLockEmoji: (String) -> Unit,
    onUnlockAutoSuggest: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showFullPicker by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Active leading badge showing Auto vs Locked state
        Surface(
            onClick = { if (isUserLocked) onUnlockAutoSuggest() else showFullPicker = true },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
            border = BorderStroke(
                width = 1.dp,
                color = if (isUserLocked) KairotaskColors.KairosAmber else MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(selectedEmoji, fontSize = 18.sp)
                Icon(
                    imageVector = if (isUserLocked) Icons.Rounded.Lock else Icons.Rounded.AutoAwesome,
                    contentDescription = if (isUserLocked) "Emoji locked (tap to auto-suggest)" else "Auto-suggested emoji",
                    tint = if (isUserLocked) KairotaskColors.KairosAmber else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(13.dp)
                )
            }
        }

        // Top 5 ranked offline multilingual candidates
        suggestions.take(5).forEach { emoji ->
            val isSelected = emoji == selectedEmoji
            Surface(
                onClick = { onSelectAndLockEmoji(emoji) },
                shape = RoundedCornerShape(12.dp),
                color = if (isSelected) {
                    KairotaskColors.ElectricIndigo.copy(alpha = 0.2f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                },
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) KairotaskColors.ElectricIndigo else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                )
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(emoji, fontSize = 18.sp)
                }
            }
        }

        // '+' Full Emoji Picker trigger
        Surface(
            onClick = { showFullPicker = true },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = "Open full emoji picker",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (showFullPicker) {
        FullEmojiPickerDialog(
            currentEmoji = selectedEmoji,
            onPickEmoji = { picked ->
                onSelectAndLockEmoji(picked)
                showFullPicker = false
            },
            onDismiss = { showFullPicker = false }
        )
    }
}

@Composable
fun FullEmojiPickerDialog(
    currentEmoji: String,
    onPickEmoji: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Choose Task Emoji") },
        text = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(MultilingualEmojiSuggester.fullPickerCategories) { (category, emojis) ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = category,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        // 5 emojis per row for compact, crisp touch targets
                        emojis.chunked(5).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                row.forEach { emoji ->
                                    val selected = emoji == currentEmoji
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) KairotaskColors.ElectricIndigo.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { onPickEmoji(emoji) }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(emoji, fontSize = 22.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
