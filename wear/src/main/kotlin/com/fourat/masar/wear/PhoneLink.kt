package com.fourat.masar.wear

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import com.fourat.masar.core.model.HeartRateBatch
import com.fourat.masar.core.model.LiveSession
import com.fourat.masar.core.model.WearCommand
import com.fourat.masar.core.model.WearProtocol
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json

enum class PhoneState { CHECKING, CONNECTED, MISSING }

/**
 * The watch side of the Data Layer. The phone owns the recording; the watch mirrors the live
 * DataItem, sends commands, and streams heart rate measured on the wrist.
 */
class PhoneLink(context: Context) {
    private val app = context.applicationContext
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val _live = MutableStateFlow(LiveSession())
    val live: StateFlow<LiveSession> = _live.asStateFlow()
    private val _imperial = MutableStateFlow(false)
    val imperial: StateFlow<Boolean> = _imperial.asStateFlow()
    private val _phone = MutableStateFlow(PhoneState.CHECKING)
    val phone: StateFlow<PhoneState> = _phone.asStateFlow()

    private val liveUri: Uri = Uri.Builder().scheme("wear").path(WearProtocol.PATH_LIVE).build()

    private val listener = DataClient.OnDataChangedListener { events ->
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WearProtocol.PATH_LIVE }
            .forEach { read(DataMapItem.fromDataItem(it.dataItem).dataMap) }
    }

    @Volatile private var heardAt = SystemClock.elapsedRealtime()

    /** How long ago the phone last said anything about its session. */
    fun silentForMs(): Long = SystemClock.elapsedRealtime() - heardAt

    /** Applies a live DataItem (from the listener, a refresh, or [WatchListenerService]). */
    fun update(map: DataMap) = read(map)

    private fun read(map: DataMap) {
        heardAt = SystemClock.elapsedRealtime()
        map.getString(WearProtocol.KEY_PAYLOAD)?.let { p -> runCatching { json.decodeFromString(LiveSession.serializer(), p) }.onSuccess { _live.value = it } }
        _imperial.value = map.getString("units") == "IMPERIAL"
    }

    private var attached = 0

    /** Reference-counted: the screen and the heart-rate service each attach while they run. */
    fun attach() = synchronized(this) {
        if (attached++ == 0) Wearable.getDataClient(app).addListener(listener, liveUri, DataClient.FILTER_LITERAL)
    }

    fun detach() = synchronized(this) {
        if (attached > 0 && --attached == 0) Wearable.getDataClient(app).removeListener(listener)
    }

    /** Loads the last published state (the listener only sees changes) and checks for the phone. */
    suspend fun refresh() {
        runCatching {
            val buffer = Wearable.getDataClient(app).getDataItems(liveUri).await()
            try { buffer.forEach { read(DataMapItem.fromDataItem(it).dataMap) } } finally { buffer.release() }
        }
        _phone.value = if (phoneNode() != null) PhoneState.CONNECTED else PhoneState.MISSING
    }

    private suspend fun phoneNode(): String? = runCatching {
        Wearable.getCapabilityClient(app).getCapability(WearProtocol.CAPABILITY_PHONE, CapabilityClient.FILTER_REACHABLE).await()
            .nodes.let { nodes -> (nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull())?.id }
    }.getOrNull()

    suspend fun send(command: WearCommand): Boolean = sendBytes(WearProtocol.PATH_COMMAND, json.encodeToString(WearCommand.serializer(), command).encodeToByteArray())

    suspend fun sendHeartRate(batch: HeartRateBatch): Boolean = sendBytes(WearProtocol.PATH_HEART_RATE, json.encodeToString(HeartRateBatch.serializer(), batch).encodeToByteArray())

    private suspend fun sendBytes(path: String, bytes: ByteArray): Boolean {
        val node = phoneNode() ?: run { _phone.value = PhoneState.MISSING; return false }
        _phone.value = PhoneState.CONNECTED
        return runCatching { Wearable.getMessageClient(app).sendMessage(node, path, bytes).await(); true }.getOrDefault(false)
    }

    companion object {
        @Volatile private var instance: PhoneLink? = null
        fun get(context: Context): PhoneLink = instance ?: synchronized(this) { instance ?: PhoneLink(context).also { instance = it } }
    }
}
