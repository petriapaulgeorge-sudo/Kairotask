package com.kairotask.app.receiver

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.kairotask.app.engine.ContextRuntimeCoordinator
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Monitors Car Bluetooth Head-Unit ACL_CONNECTED / ACL_DISCONNECTED events.
 * Triggers Enter Car / Exit Car rules and drops Auto-Parking Pin on disconnect.
 * Degrades gracefully if BLUETOOTH_CONNECT permission is not granted.
 */
@AndroidEntryPoint
class BluetoothVehicleReceiver : BroadcastReceiver() {

    @Inject lateinit var runtimeCoordinator: ContextRuntimeCoordinator

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != BluetoothDevice.ACTION_ACL_CONNECTED &&
            action != BluetoothDevice.ACTION_ACL_DISCONNECTED
        ) return

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
        val mac = runCatching { device?.address }.getOrNull() ?: return
        val connected = action == BluetoothDevice.ACTION_ACL_CONNECTED

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                runtimeCoordinator.onCarBluetoothConnectionChanged(macAddress = mac, connected = connected)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
