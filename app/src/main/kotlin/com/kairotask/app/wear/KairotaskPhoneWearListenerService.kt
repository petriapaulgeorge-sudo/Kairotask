package com.kairotask.app.wear

import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Phone-side Bluetooth WearableListenerService receiving `/task/complete` and
 * `/task/voice_create` messages from the paired Wear OS companion app.
 */
@AndroidEntryPoint
class KairotaskPhoneWearListenerService : WearableListenerService() {

    @Inject lateinit var wearDataLayerBridge: WearDataLayerBridge

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onMessageReceived(messageEvent: MessageEvent) {
        super.onMessageReceived(messageEvent)
        serviceScope.launch {
            wearDataLayerBridge.handleWatchMessage(
                path = messageEvent.path,
                data = messageEvent.data
            )
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
