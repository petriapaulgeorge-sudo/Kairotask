package com.kairotask.app.wear

import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import com.kairotask.app.core.model.WearSyncPaths

/**
 * Watch-side Bluetooth WearableListenerService ingesting privacy-sanitized "Here & Now"
 * snapshots published by the paired phone over Wearable Data Layer (`DataClient`).
 */
class WearSyncListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        super.onDataChanged(dataEvents)
        for (event in dataEvents) {
            if (event.type == DataEvent.TYPE_CHANGED &&
                event.dataItem.uri.path == WearSyncPaths.DATA_HERE_NOW
            ) {
                val dataMap = DataMapItem.fromDataItem(event.dataItem).dataMap
                val payloadJson = dataMap.getString(WearSyncPaths.KEY_PAYLOAD_JSON)
                if (!payloadJson.isNullOrBlank()) {
                    WearSyncRepository.saveSnapshotJson(applicationContext, payloadJson)
                }
            }
        }
    }
}
