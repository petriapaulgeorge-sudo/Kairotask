package com.kairotask.app.feature.map

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kairotask.app.core.model.*
import com.kairotask.app.core.ui.theme.KairotaskColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun MapPlacesScreen(
    onOpenProPaywall: () -> Unit,
    openWalkToCarTrigger: Boolean = false,
    onWalkToCarHandled: () -> Unit = {},
    viewModel: MapPlacesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var editingPlace by remember { mutableStateOf<SmartPlace?>(null) }
    var showAddCarDialog by remember { mutableStateOf(false) }
    var showAddNfcDialog by remember { mutableStateOf(false) }
    var showWalkToCarCompass by remember { mutableStateOf(false) }

    LaunchedEffect(openWalkToCarTrigger, state.activeParkingPin) {
        if (openWalkToCarTrigger && state.activeParkingPin != null) {
            showWalkToCarCompass = true
            onWalkToCarHandled()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val m = state.statusMessage
        if (m != null) {
            snackbarHostState.showSnackbar(m)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header + Offline Cache Pill
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Map & Smart Places", style = MaterialTheme.typography.headlineMedium)
                        Text(
                            state.offlineCacheStatus.lastUpdatedLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(onClick = viewModel::cacheCurrentOfflineRegion) {
                        Icon(Icons.Rounded.OfflinePin, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cache Map")
                    }
                }
            }

            // Interactive Offline Tactical Map Canvas (renders geofence rings, +50m hysteresis, badges & Parking Pin)
            item {
                OfflineGeofenceMapCanvas(
                    places = state.places,
                    taskCounts = state.taskCountsByPlaceId,
                    parkingPin = state.activeParkingPin,
                    selectedPlaceId = state.selectedPlaceId,
                    onSelectPlace = viewModel::selectPlace,
                    onDropNewPin = { lat, lon ->
                        if (viewModel.canAddSmartPlace()) {
                            editingPlace = SmartPlace(
                                name = "New Place",
                                category = PlaceCategory.CUSTOM,
                                latitude = lat,
                                longitude = lon,
                                entryRadiusMeters = 100f
                            )
                        } else {
                            onOpenProPaywall()
                        }
                    }
                )
            }

            // Live Auto-Parking Pin Card
            state.activeParkingPin?.let { pin ->
                item {
                    AutoParkingPinCard(
                        pin = pin,
                        onUpdateNote = viewModel::updateParkingNote,
                        onSetMeter = viewModel::setParkingMeterMinutes,
                        onWalkToCar = { showWalkToCarCompass = true },
                        onNavigateExternal = {
                            val uri = Uri.parse("google.navigation:q=${pin.latitude},${pin.longitude}&mode=w")
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                        },
                        onClear = viewModel::clearParkingPin
                    )
                }
            }

            // Smart Places Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Smart Places (${state.places.size})", style = MaterialTheme.typography.titleLarge)
                    FilledTonalButton(
                        onClick = {
                            if (viewModel.canAddSmartPlace()) {
                                editingPlace = SmartPlace(
                                    name = "",
                                    category = PlaceCategory.CUSTOM,
                                    latitude = 37.7749,
                                    longitude = -122.4194,
                                    entryRadiusMeters = 100f
                                )
                            } else {
                                onOpenProPaywall()
                            }
                        }
                    ) {
                        Icon(Icons.Rounded.AddLocationAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Place")
                    }
                }
            }

            items(state.places, key = { it.id }) { place ->
                val count = state.taskCountsByPlaceId[place.id] ?: 0
                SmartPlaceCard(
                    place = place,
                    activeTaskCount = count,
                    onEdit = { editingPlace = place },
                    onToggleSimulateHere = { viewModel.toggleSimulatedPresence(place) }
                )
            }

            // Car Bluetooth Profiles Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Car Bluetooth Anchors", style = MaterialTheme.typography.titleMedium)
                        if (!state.billingState.isProUnlocked) {
                            Badge(containerColor = KairotaskColors.KairosAmber) {
                                Text("PRO", color = KairotaskColors.VaultObsidian)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            if (state.billingState.isProUnlocked) showAddCarDialog = true else onOpenProPaywall()
                        }
                    ) { Text("+ Add Car") }
                }
            }

            items(state.carProfiles, key = { it.id }) { car ->
                ElevatedCard(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.DirectionsCar, contentDescription = null, tint = KairotaskColors.ElectricIndigo)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(car.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "MAC ${car.macAddress} • Exit delay ${car.exitDelaySeconds}s • Head-Unit: ${if (car.isHeadUnit) "Yes" else "Audio"}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                val ref = state.places.firstOrNull()
                                viewModel.dropAutoParkingPinForCar(
                                    car,
                                    (ref?.latitude ?: 37.7749) + 0.0012,
                                    (ref?.longitude ?: -122.4194) + 0.0009
                                )
                            }
                        ) { Text("Pin Car") }
                    }
                }
            }

            // NFC Tag Anchors Section
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("NFC Tag Anchors", style = MaterialTheme.typography.titleMedium)
                        if (!state.billingState.isProUnlocked) {
                            Badge(containerColor = KairotaskColors.KairosAmber) {
                                Text("PRO", color = KairotaskColors.VaultObsidian)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            if (state.billingState.isProUnlocked) showAddNfcDialog = true else onOpenProPaywall()
                        }
                    ) { Text("+ Pair NFC") }
                }
            }

            items(state.nfcTags, key = { it.id }) { tag ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Nfc, contentDescription = null, tint = KairotaskColors.KairosAmber)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tag.label, style = MaterialTheme.typography.labelLarge)
                            Text(
                                "UID ${tag.tagUid} • ${tag.actionType.displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // Place Editor Dialog
    editingPlace?.let { place ->
        PlaceEditorDialog(
            initial = place,
            isProUnlocked = state.billingState.isProUnlocked,
            onOpenProPaywall = onOpenProPaywall,
            onSave = {
                viewModel.savePlace(it)
                editingPlace = null
            },
            onDelete = {
                viewModel.deletePlace(it.id)
                editingPlace = null
            },
            onDismiss = { editingPlace = null }
        )
    }

    // Add Car BT Dialog
    if (showAddCarDialog) {
        var name by remember { mutableStateOf("") }
        var mac by remember { mutableStateOf("00:1A:7D:DA:71:22") }
        var delaySec by remember { mutableIntStateOf(45) }
        AlertDialog(
            onDismissRequest = { showAddCarDialog = false },
            title = { Text("Pair Car Bluetooth Head-Unit") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Vehicle Name") })
                    OutlinedTextField(value = mac, onValueChange = { mac = it }, label = { Text("Bluetooth MAC Address") })
                    Text("Post-disconnect exit delay: ${delaySec}s", style = MaterialTheme.typography.bodySmall)
                    Slider(value = delaySec.toFloat(), onValueChange = { delaySec = it.toInt() }, valueRange = 0f..120f)
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.saveCarProfile(
                            CarBluetoothProfile(
                                name = name.trim(),
                                macAddress = mac.trim(),
                                isHeadUnit = true,
                                exitDelaySeconds = delaySec,
                                autoParkingPinEnabled = true
                            )
                        )
                        showAddCarDialog = false
                    }
                ) { Text("Save Car") }
            },
            dismissButton = { TextButton(onClick = { showAddCarDialog = false }) { Text("Cancel") } }
        )
    }

    // Add NFC Dialog
    if (showAddNfcDialog) {
        var label by remember { mutableStateOf("Washing Machine Tag") }
        var uid by remember { mutableStateOf("04:E5:91:AA:33:12:09") }
        var action by remember { mutableStateOf(NfcActionType.TRIGGER_TASKS) }
        AlertDialog(
            onDismissRequest = { showAddNfcDialog = false },
            title = { Text("Register NDEF NFC Anchor") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Sticker Label") })
                    OutlinedTextField(value = uid, onValueChange = { uid = it }, label = { Text("Tag UID (or tap phone to sticker)") })
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NfcActionType.entries.forEach { a ->
                            FilterChip(selected = action == a, onClick = { action = a }, label = { Text(a.displayName) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = label.isNotBlank() && uid.isNotBlank(),
                    onClick = {
                        viewModel.saveNfcTag(NfcTagAnchor(tagUid = uid.trim(), label = label.trim(), actionType = action))
                        showAddNfcDialog = false
                    }
                ) { Text("Pair Tag") }
            },
            dismissButton = { TextButton(onClick = { showAddNfcDialog = false }) { Text("Cancel") } }
        )
    }

    // 1-Tap Walk-to-Car Compass Modal
    if (showWalkToCarCompass && state.activeParkingPin != null) {
        val pin = state.activeParkingPin!!
        val userRef = state.places.firstOrNull { it.isCurrentlyInside } ?: state.places.firstOrNull()
        val uLat = userRef?.latitude ?: 37.7749
        val uLon = userRef?.longitude ?: -122.4194
        val distMeters = GeoMath.distanceMeters(uLat, uLon, pin.latitude, pin.longitude).roundToInt()
        val bearing = GeoMath.bearingDegrees(uLat, uLon, pin.latitude, pin.longitude).roundToInt()

        AlertDialog(
            onDismissRequest = { showWalkToCarCompass = false },
            title = { Text("Walk to Car • ${pin.carName}") },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .clip(CircleShape)
                            .background(KairotaskColors.DeepSapphire.copy(alpha = 0.2f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Rounded.Explore, contentDescription = null, tint = KairotaskColors.KairosAmber, modifier = Modifier.size(36.dp))
                            Text("${bearing}°", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                    Text("${distMeters}m away • ${pin.floorOrZoneNote.ifBlank { "No floor note" }}", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Offline GPS & compass bearing works inside garages without mobile data.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showWalkToCarCompass = false }) { Text("Done") }
            }
        )
    }
}

@Composable
private fun OfflineGeofenceMapCanvas(
    places: List<SmartPlace>,
    taskCounts: Map<String, Int>,
    parkingPin: ParkingPin?,
    selectedPlaceId: String?,
    onSelectPlace: (String?) -> Unit,
    onDropNewPin: (Double, Double) -> Unit
) {
    ElevatedCard(
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(KairotaskColors.VaultObsidian)
        ) {
            val lats = places.map { it.latitude } + listOfNotNull(parkingPin?.latitude)
            val lons = places.map { it.longitude } + listOfNotNull(parkingPin?.longitude)
            val minLat = (lats.minOrNull() ?: 37.75) - 0.008
            val maxLat = (lats.maxOrNull() ?: 37.79) + 0.008
            val minLon = (lons.minOrNull() ?: -122.45) - 0.008
            val maxLon = (lons.maxOrNull() ?: -122.40) + 0.008

            Canvas(modifier = Modifier.fillMaxSize()) {
                val gridColor = Color(0xFF1E293B)
                val stepX = size.width / 8f
                val stepY = size.height / 6f
                for (i in 1..7) {
                    drawLine(gridColor, Offset(i * stepX, 0f), Offset(i * stepX, size.height), strokeWidth = 1f)
                }
                for (j in 1..5) {
                    drawLine(gridColor, Offset(0f, j * stepY), Offset(size.width, j * stepY), strokeWidth = 1f)
                }

                fun project(lat: Double, lon: Double): Offset {
                    val nx = ((lon - minLon) / (maxLon - minLon).coerceAtLeast(0.001)).toFloat()
                    val ny = (1.0 - (lat - minLat) / (maxLat - minLat).coerceAtLeast(0.001)).toFloat()
                    return Offset(
                        x = (nx * (size.width - 72f)) + 36f,
                        y = (ny * (size.height - 72f)) + 36f
                    )
                }

                // Geofence circles + dashed +50m hysteresis buffers
                places.forEach { place ->
                    val center = project(place.latitude, place.longitude)
                    val baseR = (place.clampedEntryRadiusMeters / 5f).coerceIn(18f, 54f)
                    val hystR = baseR + 10f
                    val color = Color(place.colorHex)

                    drawCircle(
                        color = color.copy(alpha = 0.22f),
                        radius = baseR,
                        center = center
                    )
                    drawCircle(
                        color = color,
                        radius = baseR,
                        center = center,
                        style = Stroke(width = if (place.id == selectedPlaceId) 3.5f else 2f)
                    )
                    drawCircle(
                        color = color.copy(alpha = 0.55f),
                        radius = hystR,
                        center = center,
                        style = Stroke(
                            width = 1.5f,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    )
                    drawCircle(
                        color = if (place.isCurrentlyInside) KairotaskColors.EmeraldMint else Color.White,
                        radius = 6f,
                        center = center
                    )
                }

                // Live Auto-Parking Pin marker
                parkingPin?.let { pin ->
                    val p = project(pin.latitude, pin.longitude)
                    drawCircle(KairotaskColors.KairosAmber.copy(alpha = 0.28f), radius = 20f, center = p)
                    drawCircle(KairotaskColors.KairosAmber, radius = 8f, center = p)
                }
            }

            // Legend & Offline MapLibre badge
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = KairotaskColors.ObsidianSurface.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Map, contentDescription = null, tint = KairotaskColors.EmeraldMint, modifier = Modifier.size(14.dp))
                    Text("MapLibre Offline • Solid=Entry • Dashed=+50m Hysteresis", style = MaterialTheme.typography.labelSmall, color = Color.White)
                }
            }

            // Quick place pills overlay at bottom
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                places.forEach { p ->
                    val cnt = taskCounts[p.id] ?: 0
                    Surface(
                        onClick = { onSelectPlace(p.id) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (p.isCurrentlyInside) KairotaskColors.EmeraldMint else KairotaskColors.ObsidianElevated
                    ) {
                        Text(
                            text = if (cnt > 0) "${p.name} ($cnt)" else p.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (p.isCurrentlyInside) KairotaskColors.VaultObsidian else Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
                Surface(
                    onClick = { onDropNewPin(37.7720, -122.4210) },
                    shape = RoundedCornerShape(999.dp),
                    color = KairotaskColors.ElectricIndigo
                ) {
                    Text(
                        text = "+ Drop Pin",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoParkingPinCard(
    pin: ParkingPin,
    onUpdateNote: (String) -> Unit,
    onSetMeter: (Int) -> Unit,
    onWalkToCar: () -> Unit,
    onNavigateExternal: () -> Unit,
    onClear: () -> Unit
) {
    var noteText by remember(pin.id, pin.floorOrZoneNote) { mutableStateOf(pin.floorOrZoneNote) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(pin.meterExpiresAtEpochMs) {
        while (pin.meterExpiresAtEpochMs != null && System.currentTimeMillis() < pin.meterExpiresAtEpochMs!!) {
            nowMs = System.currentTimeMillis()
            delay(15_000L)
        }
        nowMs = System.currentTimeMillis()
    }

    val remainingMin = pin.meterExpiresAtEpochMs?.let { ((it - nowMs) / 60_000L).coerceAtLeast(0L) }

    com.kairotask.app.core.ui.components.BentoCard(
        containerColor = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.tintedContainer(KairotaskColors.KairosAmber),
        borderColor = KairotaskColors.KairosAmber.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.LocalParking, contentDescription = null, tint = KairotaskColors.KairosAmber)
                    Column {
                        Text("Auto-Parking Pin Active", style = MaterialTheme.typography.titleMedium)
                        Text(pin.carName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onClear) {
                    Icon(Icons.Rounded.Close, contentDescription = "Clear Pin")
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = {
                    noteText = it
                    onUpdateNote(it)
                },
                label = { Text("Floor / Garage Zone Note") },
                shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (remainingMin != null) "Meter: ${remainingMin}m left" else "Meter: Off",
                    style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                    color = if (remainingMin != null && remainingMin <= 10L) KairotaskColors.DangerRed else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                AssistChip(onClick = { onSetMeter(30) }, label = { Text("30m", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")) })
                AssistChip(onClick = { onSetMeter(60) }, label = { Text("1h", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")) })
                AssistChip(onClick = { onSetMeter(120) }, label = { Text("2h", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")) })
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onWalkToCar,
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Walk to Car")
                }
                OutlinedButton(
                    onClick = onNavigateExternal,
                    shape = com.kairotask.app.core.ui.theme.KairotaskDesignTokens.TaskRowShape,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.DirectionsWalk, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open Maps")
                }
            }
        }
    }
}

@Composable
private fun SmartPlaceCard(
    place: SmartPlace,
    activeTaskCount: Int,
    onEdit: () -> Unit,
    onToggleSimulateHere: () -> Unit
) {
    ElevatedCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color(place.colorHex).copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (place.isCurrentlyInside) Icons.Rounded.MyLocation else Icons.Rounded.Place,
                    contentDescription = null,
                    tint = Color(place.colorHex)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(place.name, style = MaterialTheme.typography.titleSmall)
                    if (activeTaskCount > 0) {
                        Badge(containerColor = KairotaskColors.ElectricIndigo) {
                            Text("$activeTaskCount", color = Color.White)
                        }
                    }
                }
                Text(
                    text = "Entry ${place.clampedEntryRadiusMeters.toInt()}m • Exit ${place.exitRadiusMeters.toInt()}m • Visits: ${place.visitCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!place.wifiSsid.isNullOrBlank() || !place.wifiBssid.isNullOrBlank()) {
                    Text(
                        text = "Wi-Fi Anchor: ${place.wifiSsid ?: "Pinned"} (${place.wifiBssid ?: "SSID"})",
                        style = MaterialTheme.typography.labelSmall,
                        color = KairotaskColors.EmeraldMint
                    )
                }
            }
            FilledTonalButton(onClick = onToggleSimulateHere) {
                Text(if (place.isCurrentlyInside) "Leave" else "Arrive")
            }
        }
    }
}

@Composable
private fun PlaceEditorDialog(
    initial: SmartPlace,
    isProUnlocked: Boolean,
    onOpenProPaywall: () -> Unit,
    onSave: (SmartPlace) -> Unit,
    onDelete: (SmartPlace) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var category by remember { mutableStateOf(initial.category) }
    var radius by remember { mutableFloatStateOf(initial.clampedEntryRadiusMeters) }
    var wifiSsid by remember { mutableStateOf(initial.wifiSsid ?: "") }
    var wifiBssid by remember { mutableStateOf(initial.wifiBssid ?: "") }
    var latText by remember { mutableStateOf(initial.latitude.toString()) }
    var lonText by remember { mutableStateOf(initial.longitude.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.name.isBlank()) "Add Smart Place" else "Edit ${initial.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Place Name") }, singleLine = true)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlaceCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = {
                                category = cat
                                if (name.isBlank()) name = cat.displayName
                            },
                            label = { Text(cat.displayName) }
                        )
                    }
                }
                Text("Geofence Radius: ${radius.toInt()}m (Exit Hysteresis: ${(radius + 50f).toInt()}m)", style = MaterialTheme.typography.bodySmall)
                Slider(value = radius, onValueChange = { radius = it }, valueRange = 30f..2000f)

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = latText, onValueChange = { latText = it }, label = { Text("Lat") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = lonText, onValueChange = { lonText = it }, label = { Text("Lon") }, modifier = Modifier.weight(1f), singleLine = true)
                }

                if (isProUnlocked) {
                    OutlinedTextField(value = wifiSsid, onValueChange = { wifiSsid = it }, label = { Text("Wi-Fi SSID Anchor") }, singleLine = true)
                    OutlinedTextField(value = wifiBssid, onValueChange = { wifiBssid = it }, label = { Text("Wi-Fi BSSID (e.g. AA:BB:CC:11:22:33)") }, singleLine = true)
                } else {
                    TextButton(onClick = onOpenProPaywall) {
                        Text("Unlock Pro for Wi-Fi BSSID Indoor Anti-Drift Anchoring")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim(),
                            category = category,
                            entryRadiusMeters = radius.coerceIn(30f, 2000f),
                            latitude = latText.toDoubleOrNull() ?: initial.latitude,
                            longitude = lonText.toDoubleOrNull() ?: initial.longitude,
                            wifiSsid = wifiSsid.ifBlank { null },
                            wifiBssid = wifiBssid.ifBlank { null },
                            colorHex = category.defaultColorHex,
                            iconKey = category.defaultIconKey
                        )
                    )
                }
            ) { Text("Save Place") }
        },
        dismissButton = {
            Row {
                if (initial.name.isNotBlank()) {
                    TextButton(onClick = { onDelete(initial) }) { Text("Delete", color = KairotaskColors.DangerRed) }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )
}
