package app.rinmado.palette

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.app.Application
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.*
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import kotlinx.coroutines.*


internal fun Context.allowed(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

internal fun sceneChip(scene: Habits.Scene, reason: String, order: String): String {
    val basic = "${scene.name()}・$order"
    if (reason == "接続未確認") return "${scene.name()}・接続未確認・$order"
    if (scene.id() == "default" || order != "よく開く順") return basic
    fun hour(minute: Int) = if (minute % 60 == 0) (minute / 60).toString()
        else "${minute / 60}時${minute % 60}分"
    val condition = when (reason) {
        "Bluetooth", "Wi-Fi" -> "${reason}接続中"
        "時間帯" -> {
            val start = hour(scene.start()) + if (scene.start() % 60 == 0 && scene.end() % 60 != 0) "時" else ""
            val end = hour(scene.end()) + if (scene.end() % 60 == 0) "時" else ""
            val next = if (scene.start() > scene.end()) "翌" else ""
            "$start〜$next$end"
        }
        else -> return basic
    }
    return "${scene.name()}・${condition}に$order"
}

/** A missing name and a confirmed empty result have different meanings. */
internal data class ConnectedNames(val names: Set<String> = emptySet(), val complete: Boolean = false) {
    fun match(name: String?): ConnectionMatch = when {
        name.isNullOrEmpty() -> ConnectionMatch.No
        name in names -> ConnectionMatch.Yes
        complete -> ConnectionMatch.No
        else -> ConnectionMatch.Unknown
    }

    companion object {
        val Disconnected = ConnectedNames(complete = true)
    }
}

internal enum class ConnectionMatch { Yes, No, Unknown }

internal data class ConnectionSnapshot(
    val bluetooth: ConnectedNames = ConnectedNames(),
    val wifi: ConnectedNames = ConnectedNames(),
) {
    companion object {
        val Unknown = ConnectionSnapshot()
    }
}

private data class ConnectionNeeds(val bluetooth: Boolean, val wifi: Boolean) {
    val any get() = bluetooth || wifi
}

/** One foreground monitor per process. Connection names are held only in memory. */
@SuppressLint("MissingPermission")
internal object SceneConnections {
    @Volatile private var foreground = ConnectionSnapshot.Unknown
    private var monitor: Monitor? = null
    private val profileKinds = listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET, BluetoothProfile.LE_AUDIO)
    // A delayed platform callback has no cancellation handle. Avoid duplicate
    // requests until that callback arrives and the proxy can be closed.
    private val pendingProfiles = mutableMapOf<Int, Any>()

    private fun needs(c: Context, prefs: SharedPreferences, habits: Personalization): ConnectionNeeds {
        if (prefs.getString("activeScene", "auto") != "auto") return ConnectionNeeds(false, false)
        val scenes = habits.scenes()
        return ConnectionNeeds(
            c.allowed(BLUETOOTH_CONNECT) && scenes.any { !prefs.getString("scene.bt:${it.id()}", "").isNullOrEmpty() },
            c.allowed(ACCESS_FINE_LOCATION) && scenes.any { !prefs.getString("scene.wifi:${it.id()}", "").isNullOrEmpty() },
        )
    }

    // Permissions can be revoked between a read and the next ranking or launch.
    private fun permitted(c: Context, value: ConnectionSnapshot) = ConnectionSnapshot(
        bluetooth = if (value.bluetooth == ConnectedNames() || c.allowed(BLUETOOTH_CONNECT)) value.bluetooth else ConnectedNames(),
        wifi = if (value.wifi == ConnectedNames() || c.allowed(ACCESS_FINE_LOCATION)) value.wifi else ConnectedNames(),
    )

    @JvmStatic fun current(c: Context): ConnectionSnapshot = permitted(c, foreground)

    @Suppress("DEPRECATION")
    private fun readWifi(c: Context): ConnectedNames {
        if (!c.allowed(ACCESS_FINE_LOCATION)) return ConnectedNames()
        return runCatching {
            val manager = c.getSystemService(WifiManager::class.java) ?: return ConnectedNames()
            if (manager.wifiState == WifiManager.WIFI_STATE_DISABLED) return ConnectedNames.Disconnected
            val info = manager.connectionInfo ?: return ConnectedNames()
            when (info.supplicantState) {
                android.net.wifi.SupplicantState.DISCONNECTED, android.net.wifi.SupplicantState.INACTIVE ->
                    ConnectedNames.Disconnected
                android.net.wifi.SupplicantState.COMPLETED -> {
                    val ssid = info.ssid?.removeSurrounding("\"")?.takeUnless { it == WifiManager.UNKNOWN_SSID }
                    if (ssid.isNullOrEmpty()) ConnectedNames() else ConnectedNames(setOf(ssid), true)
                }
                else -> ConnectedNames()
            }
        }.getOrDefault(ConnectedNames())
    }

    fun currentWifi(c: Context): String? = readWifi(c.applicationContext).names.firstOrNull()

    fun paired(c: Context): List<String> = runCatching {
        if (!c.allowed(BLUETOOTH_CONNECT)) return emptyList()
        c.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            .mapNotNull { it.name }.distinct().sorted()
    }.getOrDefault(emptyList())

    private fun readNames(devices: List<android.bluetooth.BluetoothDevice>): ConnectedNames {
        val names = devices.map { runCatching { it.name }.getOrNull()?.takeIf(String::isNotBlank) }
        return ConnectedNames(names.filterNotNull().toSet(), names.none { it == null })
    }

    /** The callback is on Main. Even a proxy delivered after timeout/cancellation is closed. */
    private suspend fun readProfile(c: Context, adapter: android.bluetooth.BluetoothAdapter, kind: Int): ConnectedNames {
        // The profile-state API can return DISCONNECTED on a binder failure.
        // Only an explicitly unsupported LE Audio profile can be skipped.
        if (kind == BluetoothProfile.LE_AUDIO && withContext(Dispatchers.IO) {
            runCatching { adapter.isLeAudioSupported }.getOrNull()
        } == android.bluetooth.BluetoothStatusCodes.FEATURE_NOT_SUPPORTED) return ConnectedNames.Disconnected

        return withContext(Dispatchers.Main.immediate) {
            if (pendingProfiles.containsKey(kind)) return@withContext ConnectedNames()
            val token = Any()
            pendingProfiles[kind] = token
            fun releaseRequest() {
                if (pendingProfiles[kind] === token) pendingProfiles.remove(kind)
            }
            var requested = false
            val connected = CompletableDeferred<BluetoothProfile?>()
            var closed = false
            var disconnected = false
            var owned: BluetoothProfile? = null
            fun close(profile: BluetoothProfile) {
                runCatching { adapter.closeProfileProxy(kind, profile) }
            }
            val listener = object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                    if (closed) {
                        close(proxy)
                        releaseRequest()
                    } else if (connected.isCompleted) {
                        close(proxy)
                        if (owned == null) releaseRequest()
                    }
                    else {
                        owned = proxy
                        connected.complete(proxy)
                    }
                }
                override fun onServiceDisconnected(profile: Int) {
                    if (!closed) {
                        disconnected = true
                        connected.complete(null)
                    }
                }
            }
            try {
                requested = runCatching { adapter.getProfileProxy(c, listener, kind) }.getOrDefault(false)
                if (!requested) return@withContext ConnectedNames()
                val proxy = withTimeoutOrNull(600) { connected.await() } ?: return@withContext ConnectedNames()
                val result = withContext(Dispatchers.IO) {
                    runCatching { readNames(proxy.connectedDevices) }.getOrDefault(ConnectedNames())
                }
                if (disconnected) ConnectedNames() else result
            } finally {
                closed = true
                owned?.let(::close)
                if (!requested || owned != null) releaseRequest()
            }
        }
    }

    private suspend fun readBluetooth(c: Context): ConnectedNames = coroutineScope {
        val manager = c.getSystemService(BluetoothManager::class.java)
            ?: return@coroutineScope ConnectedNames()
        val adapter = manager.adapter ?: return@coroutineScope ConnectedNames()
        val state = withContext(Dispatchers.IO) { runCatching { adapter.state }.getOrNull() }
        if (state == android.bluetooth.BluetoothAdapter.STATE_OFF) {
            withContext(Dispatchers.Main.immediate) { pendingProfiles.clear() }
            return@coroutineScope ConnectedNames.Disconnected
        }
        if (state != android.bluetooth.BluetoothAdapter.STATE_ON) return@coroutineScope ConnectedNames()
        val gatt = async(Dispatchers.IO) {
            runCatching { readNames(manager.getConnectedDevices(BluetoothProfile.GATT)) }.getOrDefault(ConnectedNames())
        }
        val profiles = profileKinds.map { kind -> async { readProfile(c, adapter, kind) } }
        val parts = profiles.awaitAll() + gatt.await()
        ConnectedNames(parts.flatMap { it.names }.toSet(), parts.all { it.complete })
    }

    private suspend fun sample(c: Context, needs: ConnectionNeeds): ConnectionSnapshot = coroutineScope {
        val bt = async { if (needs.bluetooth) readBluetooth(c) else ConnectedNames() }
        val wifi = async(Dispatchers.IO) { if (needs.wifi) readWifi(c) else ConnectedNames() }
        permitted(c, ConnectionSnapshot(bt.await(), wifi.await()))
    }

    /** Widget worker requests a one-shot sample with a callback deadline. Binder calls can still take longer. */
    @JvmStatic fun forWidget(c: Context, prefs: SharedPreferences): ConnectionSnapshot {
        check(android.os.Looper.myLooper() != android.os.Looper.getMainLooper())
        return runBlocking {
            val app = c.applicationContext
            try {
                withTimeoutOrNull(1_000) { sample(app, needs(app, prefs, Personalization(app, prefs))) } ?: ConnectionSnapshot.Unknown
            } catch (_: RuntimeException) {
                ConnectionSnapshot.Unknown
            }
        }
    }

    // All monitor registration and cancellation happens on Main, like Activity lifecycle callbacks.
    fun observe(app: Application, changed: () -> Unit): () -> Unit {
        val shared = monitor ?: Monitor(app).also { monitor = it }
        val token = Any()
        shared.clients[token] = changed
        if (shared.clients.size == 1) shared.start() else shared.refresh(false)
        return {
            shared.clients.remove(token)
            if (shared.clients.isEmpty() && monitor === shared) {
                shared.stop()
                monitor = null
                foreground = ConnectionSnapshot.Unknown
            }
        }
    }

    private class Monitor(private val app: Application) {
        val clients = linkedMapOf<Any, () -> Unit>()
        private val prefs = app.getSharedPreferences("rinmado", Context.MODE_PRIVATE)
        private val habits = Personalization(app, prefs)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var job: Job? = null
        private var registered: ConnectionNeeds? = null
        private val preference = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "scenes" || key == "activeScene" || key?.startsWith("scene.") == true) refresh(true)
        }
        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // Never trust connection names or states in broadcast payloads.
                refresh(intent.action != Intent.ACTION_TIME_TICK)
            }
        }

        fun start() {
            prefs.registerOnSharedPreferenceChangeListener(preference)
            refresh(true)
        }

        private fun publish(value: ConnectionSnapshot) {
            if (foreground == value) return
            foreground = value
            clients.values.toList().forEach { it() }
        }

        fun refresh(invalidate: Boolean) {
            if (!scope.isActive) return
            val need = needs(app, prefs, habits)
            val nextRegistration = need.takeIf { it.any }
            if (nextRegistration != registered) {
                if (registered != null) app.unregisterReceiver(receiver)
                registered = null
                if (need.any) {
                    val filter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
                        if (need.wifi) addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
                        if (need.bluetooth) {
                            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
                            addAction(android.bluetooth.BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
                            addAction(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                            addAction(android.bluetooth.BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
                            addAction(android.bluetooth.BluetoothLeAudio.ACTION_LE_AUDIO_CONNECTION_STATE_CHANGED)
                        }
                    }
                    // These protected system broadcasts can originate from the Bluetooth process.
                    app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                    registered = need
                }
            }
            job?.cancel()
            if (invalidate || !need.any) publish(ConnectionSnapshot.Unknown)
            if (need.any) job = scope.launch {
                if (invalidate) delay(100) // collapse bursts while the radio changes state
                val result = try {
                    withTimeoutOrNull(1_000) { sample(app, need) } ?: ConnectionSnapshot.Unknown
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: RuntimeException) {
                    ConnectionSnapshot.Unknown
                }
                publish(result)
            }
        }

        fun stop() {
            scope.cancel()
            prefs.unregisterOnSharedPreferenceChangeListener(preference)
            if (registered != null) app.unregisterReceiver(receiver)
            registered = null
        }
    }
}
