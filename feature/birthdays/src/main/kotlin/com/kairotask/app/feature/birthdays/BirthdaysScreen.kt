package com.kairotask.app.feature.birthdays

import android.Manifest
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.engine.UpcomingBirthdayInfo
import com.kairotask.app.core.model.Birthday
import com.kairotask.app.core.model.BirthdayTriggerContext
import com.kairotask.app.core.ui.theme.KairotaskColors
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BirthdaysScreen(
    onBack: () -> Unit,
    viewModel: BirthdaysViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var editingBirthday by remember { mutableStateOf<Birthday?>(null) }

    val contactsPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermission()
        if (granted) viewModel.importFromLocalContacts()
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("🎂", fontSize = 20.sp)
                        Text("Smart Birthdays")
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    FilledTonalButton(
                        onClick = {
                            if (state.hasContactsPermission) {
                                viewModel.importFromLocalContacts()
                            } else {
                                contactsPermLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                        },
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Icon(Icons.Rounded.Contacts, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingBirthday = Birthday(
                        personName = "",
                        birthMonth = 1,
                        birthDay = 1
                    )
                },
                containerColor = KairotaskColors.ElectricIndigo
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Birthday")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.DirectionsCar, contentDescription = null, tint = KairotaskColors.KairosAmber)
                        Text(
                            text = "Context-Aware Delivery: Birthday reminders can fire when entering your Car for hands-free calling, arriving Home, or in the morning — 100% locally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (state.upcoming.isEmpty()) {
                item {
                    ElevatedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("🎂", fontSize = 36.sp)
                            Text("No Birthdays Added Yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Tap 'Import' to read local Android Contacts birthdays on-device, or tap + to add one manually.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            items(state.upcoming, key = { it.birthday.id }) { info ->
                BirthdayCard(
                    info = info,
                    onEdit = { editingBirthday = info.birthday },
                    onCall = { phone ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(phone)}")))
                        }
                    },
                    onWhatsApp = { phone ->
                        val digits = phone.filter { it.isDigit() }
                        val uri = Uri.parse("https://wa.me/$digits?text=${Uri.encode("Happy Birthday ${info.birthday.personName}! 🎉🎂")}")
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                    },
                    onMarkWished = { viewModel.markWished(info.birthday) },
                    onCreateGiftTask = { viewModel.generateGiftTaskNow(info.birthday) }
                )
            }
        }
    }

    editingBirthday?.let { bday ->
        BirthdayEditorDialog(
            initial = bday,
            onSave = {
                viewModel.saveBirthday(it)
                editingBirthday = null
            },
            onDelete = {
                viewModel.deleteBirthday(it.id)
                editingBirthday = null
            },
            onDismiss = { editingBirthday = null }
        )
    }
}

@Composable
private fun BirthdayCard(
    info: UpcomingBirthdayInfo,
    onEdit: () -> Unit,
    onCall: (String) -> Unit,
    onWhatsApp: (String) -> Unit,
    onMarkWished: () -> Unit,
    onCreateGiftTask: () -> Unit
) {
    val b = info.birthday
    val dateLabel = remember(info.nextOccurrenceDate) {
        info.nextOccurrenceDate.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US))
    }
    val countdownLabel = when {
        info.isToday -> "TODAY! 🎉"
        info.daysUntil == 1 -> "Tomorrow"
        else -> "In ${info.daysUntil} days"
    }

    ElevatedCard(
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(b.personName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        info.turningAge?.let { age ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = KairotaskColors.EmeraldMint.copy(alpha = 0.18f)
                            ) {
                                Text(
                                    text = "Turning $age",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KairotaskColors.EmeraldMint,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = "$dateLabel • ${b.triggerContextEnum.displayName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (info.isToday) KairotaskColors.KairosAmber else MaterialTheme.colorScheme.primaryContainer,
                    border = if (info.isToday) BorderStroke(1.dp, KairotaskColors.KairosAmber) else null
                ) {
                    Text(
                        text = if (info.isWishedThisYear) "Wished ✓" else countdownLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (info.isToday) KairotaskColors.VaultObsidian else MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            if (b.notes.isNotBlank()) {
                Text("Gift ideas: ${b.notes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!b.phoneNumber.isNullOrBlank()) {
                    FilledTonalButton(onClick = { onCall(b.phoneNumber!!) }) {
                        Text("📞 Call")
                    }
                    OutlinedButton(onClick = { onWhatsApp(b.phoneNumber!!) }) {
                        Text("💬 WhatsApp")
                    }
                }
                if (!info.isWishedThisYear) {
                    OutlinedButton(onClick = onMarkWished) {
                        Text("✓ Mark Wished")
                    }
                }
                OutlinedButton(onClick = onCreateGiftTask) {
                    Text("🎁 Gift Task")
                }
            }
        }
    }
}

@Composable
private fun BirthdayEditorDialog(
    initial: Birthday,
    onSave: (Birthday) -> Unit,
    onDelete: (Birthday) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.personName) }
    var phone by remember { mutableStateOf(initial.phoneNumber ?: "") }
    var monthText by remember { mutableStateOf(initial.birthMonth.toString()) }
    var dayText by remember { mutableStateOf(initial.birthDay.toString()) }
    var yearText by remember { mutableStateOf(initial.birthYear?.toString() ?: "") }
    var giftDays by remember { mutableIntStateOf(initial.giftReminderDaysBefore) }
    var triggerCtx by remember { mutableStateOf(initial.triggerContextEnum) }
    var notes by remember { mutableStateOf(initial.notes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.personName.isBlank()) "Add Birthday" else "Edit Birthday") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Person Name") }, singleLine = true)
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Phone (for 1-tap Call / WhatsApp)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = monthText,
                        onValueChange = { monthText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Month") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = dayText,
                        onValueChange = { dayText = it.filter(Char::isDigit).take(2) },
                        label = { Text("Day") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = yearText,
                        onValueChange = { yearText = it.filter(Char::isDigit).take(4) },
                        label = { Text("Year (opt)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1.2f),
                        singleLine = true
                    )
                }

                Text("Delivery Context", style = MaterialTheme.typography.labelLarge)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BirthdayTriggerContext.entries.forEach { ctx ->
                        FilterChip(
                            selected = triggerCtx == ctx,
                            onClick = { triggerCtx = ctx },
                            label = { Text(ctx.displayName) }
                        )
                    }
                }

                Text("Pre-Birthday Gift Reminder: $giftDays day(s) before", style = MaterialTheme.typography.bodySmall)
                Slider(value = giftDays.toFloat(), onValueChange = { giftDays = it.toInt() }, valueRange = 0f..14f)

                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Gift ideas & preferences") }, minLines = 2)
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && (monthText.toIntOrNull() in 1..12) && (dayText.toIntOrNull() in 1..31),
                onClick = {
                    onSave(
                        initial.copy(
                            personName = name.trim(),
                            phoneNumber = phone.trim().ifBlank { null },
                            birthMonth = (monthText.toIntOrNull() ?: 1).coerceIn(1, 12),
                            birthDay = (dayText.toIntOrNull() ?: 1).coerceIn(1, 31),
                            birthYear = yearText.toIntOrNull()?.takeIf { it in 1900..2100 },
                            giftReminderDaysBefore = giftDays,
                            preferredTriggerContext = triggerCtx.key,
                            notes = notes.trim()
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (initial.personName.isNotBlank()) {
                    TextButton(onClick = { onDelete(initial) }) { Text("Delete", color = KairotaskColors.DangerRed) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
