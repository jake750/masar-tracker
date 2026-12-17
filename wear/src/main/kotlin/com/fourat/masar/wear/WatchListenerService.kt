package com.fourat.masar.wear

import com.fourat.masar.core.model.WearProtocol
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/**
 * Wakes the watch app when the phone's live session changes, even with the watch screen off or
 * the app closed: heart rate starts measuring when the phone starts recording and stops when it
 * finishes, without anyone opening the watch app.
 */
class WatchListenerService : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        val link = PhoneLink.get(this)
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WearProtocol.PATH_LIVE }
            .forEach { link.update(DataMapItem.fromDataItem(it.dataItem).dataMap) }
        if (link.live.value.isActive) HeartRateService.start(this) else HeartRateService.stop(this)
    }
}
