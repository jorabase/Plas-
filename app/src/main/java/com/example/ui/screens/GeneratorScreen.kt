package com.example.ui.screens

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.MailOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.AliasStyle
import com.example.ui.AliasWithCount
import com.example.ui.AppIcons
import com.example.ui.GeneratorUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun GeneratorScreen(
    state: GeneratorUiState,
    onBaseEmailChanged: (String) -> Unit,
    onStyleSelected: (AliasStyle) -> Unit,
    onCustomTagChanged: (String) -> Unit,
    onNoteChanged: (String) -> Unit,
    onSearchChanged: (String) -> Unit,
    onGenerateClick: () -> Unit,
    onBatchGenerateClick: (Int) -> Unit,
    onCopyEmail: (String) -> Unit,
    onCopyOtp: (String) -> Unit,
    onOpenAliasInbox: (String) -> Unit,
    onTogglePin: (Long, Boolean) -> Unit,
    onEditAliasNote: (Long, String) -> Unit,
    onDeleteAlias: (Long) -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    var editingAlias by remember { mutableStateOf<AliasWithCount?>(null) }
    var editingNoteDraft by remember { mutableStateOf("") }

    editingAlias?.let { target ->
        AlertDialog(
            onDismissRequest = { editingAlias = null },
            title = { Text("Edit Alias Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = target.alias.emailAddress,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    OutlinedTextField(
                        value = editingNoteDraft,
                        onValueChange = { editingNoteDraft = it },
                        label = { Text("Site or label") },
                        placeholder = { Text("e.g. Facebook, Daraz, ChatGPT") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditAliasNote(target.alias.id, editingNoteDraft)
                        editingAlias = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingAlias = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                StatsTelemetryRow(
                    totalAliases = state.totalAliasCount,
                    totalPlusEmails = state.totalPlusEmails,
                    totalOtps = state.totalOtpsDetected
                )
            }

            if (!state.isAccountConfigured) {
                item {
                    SetupBannerCard(onOpenSetup = onOpenSetup)
                }
            }

            item {
                GeneratorStudioCard(
                    state = state,
                    onBaseEmailChanged = onBaseEmailChanged,
                    onStyleSelected = onStyleSelected,
                    onCustomTagChanged = onCustomTagChanged,
                    onNoteChanged = onNoteChanged,
                    onGenerateClick = onGenerateClick,
                    onBatchGenerateClick = onBatchGenerateClick,
                    onCopyEmail = onCopyEmail,
                    onWatchInbox = { email -> onOpenAliasInbox(email) }
                )
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Your Aliases (${state.aliases.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            item {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("alias_search_input"),
                    placeholder = { Text(stringResource(R.string.hint_search_aliases)) },
                    leadingIcon = {
                        Icon(Icons.Default.Search, contentDescription = null)
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            }

            if (state.aliases.isEmpty()) {
                item {
                    EmptyAliasesCard()
                }
            } else {
                items(state.aliases, key = { it.alias.id }) { item ->
                    AliasItemCard(
                        item = item,
                        onCopy = { onCopyEmail(item.alias.emailAddress) },
                        onCopyOtp = onCopyOtp,
                        onOpenInbox = { onOpenAliasInbox(item.alias.emailAddress) },
                        onTogglePin = { onTogglePin(item.alias.id, item.alias.isPinned) },
                        onEditNote = {
                            editingAlias = item
                            editingNoteDraft = item.alias.note
                        },
                        onDelete = { onDeleteAlias(item.alias.id) }
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun StatsTelemetryRow(
    totalAliases: Int,
    totalPlusEmails: Int,
    totalOtps: Int
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatPillCard(
            value = totalAliases.toString(),
            label = "Aliases",
            containerColor = MaterialTheme.colorScheme.surface,
            accentColor = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f)
        )
        StatPillCard(
            value = totalPlusEmails.toString(),
            label = "Plus Mails",
            containerColor = MaterialTheme.colorScheme.surface,
            accentColor = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.weight(1f)
        )
        StatPillCard(
            value = totalOtps.toString(),
            label = "OTPs Found",
            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
            accentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun StatPillCard(
    value: String,
    label: String,
    containerColor: androidx.compose.ui.graphics.Color,
    accentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        tonalElevation = 1.dp,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = accentColor,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SetupBannerCard(onOpenSetup: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Connect Gmail IMAP for Live OTPs",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Add your Gmail + 16-char App Password in Setup to sync live verification mails.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            FilledTonalButton(
                onClick = onOpenSetup,
                modifier = Modifier.testTag("banner_open_setup_button")
            ) {
                Text("Setup")
            }
        }
    }
}

@Composable
private fun GeneratorStudioCard(
    state: GeneratorUiState,
    onBaseEmailChanged: (String) -> Unit,
    onStyleSelected: (AliasStyle) -> Unit,
    onCustomTagChanged: (String) -> Unit,
    onNoteChanged: (String) -> Unit,
    onGenerateClick: () -> Unit,
    onBatchGenerateClick: (Int) -> Unit,
    onCopyEmail: (String) -> Unit,
    onWatchInbox: (String) -> Unit
) {
    val context = LocalContext.current
    var batchMenuExpanded by remember { mutableStateOf(false) }

    val gradient = Brush.linearGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
            MaterialTheme.colorScheme.surface
        )
    )

    val previewAddress = remember(state.baseEmailInput, state.selectedStyle, state.customTagInput) {
        buildPreviewEmail(state.baseEmailInput, state.selectedStyle, state.customTagInput)
    }

    ElevatedCard(
        shape = RoundedCornerShape(24.dp),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = 1.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                shape = RoundedCornerShape(24.dp)
            )
    ) {
        Column(
            modifier = Modifier
                .background(gradient)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "PlusMail Studio",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Billions of aliases • One private inbox",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (state.isAccountConfigured) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(
                                    if (state.isAccountConfigured) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.tertiary
                                    }
                                )
                        )
                        Text(
                            text = if (state.isAccountConfigured) "IMAP Live" else "Offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.isAccountConfigured) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
            }

            OutlinedTextField(
                value = state.baseEmailInput,
                onValueChange = onBaseEmailChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("base_email_input"),
                label = { Text("Base Gmail Address") },
                placeholder = { Text(stringResource(R.string.hint_gmail_address)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(AliasStyle.entries) { style ->
                    FilterChip(
                        selected = state.selectedStyle == style,
                        onClick = { onStyleSelected(style) },
                        label = { Text(style.label) },
                        modifier = Modifier.testTag("style_chip_${style.name.lowercase()}")
                    )
                }
            }

            if (previewAddress != null) {
                Text(
                    text = "Format preview: $previewAddress",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            AnimatedVisibility(visible = state.selectedStyle == AliasStyle.CUSTOM) {
                OutlinedTextField(
                    value = state.customTagInput,
                    onValueChange = onCustomTagChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_tag_input"),
                    label = { Text("Custom +tag") },
                    placeholder = { Text("e.g. daraz, netflix, otp01") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp)
                )
            }

            OutlinedTextField(
                value = state.noteInput,
                onValueChange = onNoteChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("alias_note_input"),
                label = { Text("Optional site / note") },
                placeholder = { Text(stringResource(R.string.hint_custom_tag)) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onGenerateClick,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 50.dp)
                        .testTag("generate_alias_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Generate & Copy",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box {
                    FilledTonalButton(
                        onClick = { batchMenuExpanded = true },
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        modifier = Modifier
                            .defaultMinSize(minHeight = 50.dp)
                            .testTag("batch_generate_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.filledTonalButtonColors()
                    ) {
                        Text("Batch")
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            AppIcons.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = batchMenuExpanded,
                        onDismissRequest = { batchMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Generate 5 Aliases") },
                            onClick = {
                                batchMenuExpanded = false
                                onBatchGenerateClick(5)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Generate 10 Aliases") },
                            onClick = {
                                batchMenuExpanded = false
                                onBatchGenerateClick(10)
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(visible = state.latestGeneratedEmail != null) {
                state.latestGeneratedEmail?.let { generated ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 3.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onCopyEmail(generated) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Copied & ready to paste",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = generated,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row {
                                    IconButton(
                                        onClick = { onCopyEmail(generated) },
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("copy_latest_button")
                                    ) {
                                        Icon(
                                            AppIcons.ContentCopy,
                                            contentDescription = stringResource(R.string.cd_copy_email),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, generated)
                                            }
                                            context.startActivity(
                                                Intent.createChooser(shareIntent, "Share Plus Mail")
                                            )
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            AppIcons.Share,
                                            contentDescription = "Share email",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            FilledTonalButton(
                                onClick = { onWatchInbox(generated) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 42.dp),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(
                                    AppIcons.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Open & Watch Inbox for This Alias")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AliasItemCard(
    item: AliasWithCount,
    onCopy: () -> Unit,
    onCopyOtp: (String) -> Unit,
    onOpenInbox: () -> Unit,
    onTogglePin: () -> Unit,
    onEditNote: () -> Unit,
    onDelete: () -> Unit
) {
    val dateLabel = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        .format(Date(item.alias.createdAt))

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (item.alias.isPinned) 2.dp else 0.5.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenInbox)
            .testTag("alias_card_${item.alias.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.alias.emailAddress,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (item.alias.note.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = item.alias.note,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (item.messageCount > 0) {
                    Badge(
                        containerColor = if (item.unreadCount > 0) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        contentColor = if (item.unreadCount > 0) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ) {
                        Text("${item.messageCount} mail")
                    }
                }
            }

            item.latestOtp?.let { otp ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.clickable { onCopyOtp(otp) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            AppIcons.Key,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Latest OTP: $otp",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Icon(
                            AppIcons.ContentCopy,
                            contentDescription = stringResource(R.string.cd_copy_otp),
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    TextButton(
                        onClick = onCopy,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            AppIcons.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(stringResource(R.string.action_copy))
                    }

                    TextButton(
                        onClick = onOpenInbox,
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            AppIcons.OpenInNew,
                            contentDescription = stringResource(R.string.cd_open_alias_inbox),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Inbox")
                    }
                }

                Row {
                    IconButton(
                        onClick = onEditNote,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = AppIcons.Edit,
                            contentDescription = "Edit alias note",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onTogglePin,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = if (item.alias.isPinned) {
                                AppIcons.PushPinFilled
                            } else {
                                AppIcons.PushPinOutlined
                            },
                            contentDescription = "Pin alias",
                            tint = if (item.alias.isPinned) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = AppIcons.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_alias),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyAliasesCard() {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.MailOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = stringResource(R.string.empty_aliases_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.empty_aliases_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun buildPreviewEmail(
    baseEmail: String,
    style: AliasStyle,
    customTag: String
): String? {
    val clean = baseEmail.trim().lowercase(Locale.ROOT)
    if (!clean.contains("@")) return null
    val local = clean.substringBefore("@").substringBefore("+")
    val domain = clean.substringAfter("@")
    if (local.isBlank() || domain.isBlank()) return null

    val previewLocal = if (style == AliasStyle.DOT_PLUS && local.length > 2) {
        val stripped = local.replace(".", "")
        if (stripped.length > 2) "${stripped.substring(0, 2)}.${stripped.substring(2)}" else stripped
    } else {
        local
    }
    val previewTag = when (style) {
        AliasStyle.RANDOM -> "k7m4x9"
        AliasStyle.READABLE -> "mint42"
        AliasStyle.DOT_PLUS -> "spark9a"
        AliasStyle.TIMESTAMP -> "1204_2240"
        AliasStyle.CUSTOM -> customTag.trim().ifBlank { "custom" }
    }
    return "$previewLocal+$previewTag@$domain"
}
