package app.rinmado.palette

import android.Manifest.permission.*
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.*
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.*


internal fun Context.allowed(permission: String) =
    checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

internal fun sceneChip(scene: Habits.Scene, reason: String, order: String): String {
    val basic = "${scene.name()}・$order"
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

/** Names stay in memory while the screen is active. No timestamps, addresses or connection log. */
@SuppressLint("MissingPermission")
internal object SceneConnections {
    @Volatile private var profiles: Map<Int, Set<String>> = emptyMap()
    @Volatile private var wifi: String? = null

    @JvmStatic
    fun matches(c: Context, p: SharedPreferences, id: String): Boolean {
        val bt = p.getString("scene.bt:$id", null)
        val ssid = p.getString("scene.wifi:$id", null)
        return (!bt.isNullOrEmpty() && c.allowed(BLUETOOTH_CONNECT) && profiles.values.any { bt in it }) ||
            (!ssid.isNullOrEmpty() && c.allowed(ACCESS_FINE_LOCATION) && ssid == wifi)
    }

    fun reason(c: Context, p: SharedPreferences, id: String): String {
        if (p.getString("activeScene", "auto") != "auto") return "手動"
        if (id == "default") return "通常"
        val bt = p.getString("scene.bt:$id", null)
        if (bt != null && c.allowed(BLUETOOTH_CONNECT) && profiles.values.any { bt in it }) return "Bluetooth"
        return if (matches(c, p, id)) "Wi-Fi" else "時間帯"
    }

    @Suppress("DEPRECATION")
    fun currentWifi(c: Context): String? = runCatching {
        if (!c.allowed(ACCESS_FINE_LOCATION)) return null
        c.applicationContext.getSystemService(WifiManager::class.java)?.connectionInfo?.ssid
            ?.takeUnless { it == "<unknown ssid>" }?.removeSurrounding("\"")
    }.getOrNull()

    fun paired(c: Context): List<String> = runCatching {
        if (!c.allowed(BLUETOOTH_CONNECT)) return emptyList()
        c.getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices.orEmpty()
            .mapNotNull { it.name }.distinct().sorted()
    }.getOrDefault(emptyList())

    fun listen(a: PaletteActivity, update: () -> Unit): () -> Unit {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val prefs = a.prefs
        val scenes = a.model.habits.scenes()
        val useWifi = scenes.any { prefs.contains("scene.wifi:${it.id()}") } && a.allowed(ACCESS_FINE_LOCATION)
        val useBt = scenes.any { prefs.contains("scene.bt:${it.id()}") } && a.allowed(BLUETOOTH_CONNECT)
        val manager = if (useBt) a.getSystemService(BluetoothManager::class.java) else null
        val adapter = manager?.adapter
        val proxies = mutableMapOf<Int, BluetoothProfile>()
        var refreshJob: Job? = null
        fun refresh() {
            refreshJob?.cancel()
            refreshJob = scope.launch {
                val bound = proxies.toMap()
                val (names, network) = withContext(Dispatchers.IO) {
                    val names = if (useBt && a.allowed(BLUETOOTH_CONNECT)) {
                        (bound.mapValues { runCatching { it.value.connectedDevices }.getOrDefault(emptyList()) } +
                            (BluetoothProfile.GATT to runCatching {
                                manager?.getConnectedDevices(BluetoothProfile.GATT).orEmpty()
                            }.getOrDefault(emptyList()))).mapValues { (_, devices) ->
                            devices.mapNotNull { runCatching { it.name }.getOrNull() }.toSet()
                        }
                    } else emptyMap()
                    names to if (useWifi) currentWifi(a) else null
                }
                if (profiles != names || network != wifi) {
                    profiles = names
                    wifi = network
                    update()
                }
            }
        }
        val listener = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (!scope.isActive) {
                    runCatching { adapter?.closeProfileProxy(profile, proxy) }
                    return
                }
                proxies[profile] = proxy
                refresh()
            }
            override fun onServiceDisconnected(profile: Int) {
                if (scope.isActive) {
                    proxies.remove(profile)
                    refresh()
                }
            }
        }
        if (adapter != null) {
            listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET, BluetoothProfile.LE_AUDIO).forEach {
                runCatching { adapter.getProfileProxy(a.applicationContext, listener, it) }
            }
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                refresh()
            }
        }
        val filter = IntentFilter(Intent.ACTION_TIME_TICK).apply {
            if (useWifi) addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            if (useBt) {
                addAction(android.bluetooth.BluetoothAdapter.ACTION_CONNECTION_STATE_CHANGED)
                addAction(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
                addAction(android.bluetooth.BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            }
        }
        // Ignore all broadcast payloads and ask the system for the actual current state.
        a.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        refresh()
        return {
            scope.cancel()
            a.unregisterReceiver(receiver)
            proxies.forEach { (type, proxy) -> runCatching { adapter?.closeProfileProxy(type, proxy) } }
            profiles = emptyMap()
            wifi = null
        }
    }
}

@Composable
internal fun SceneMonitor(a: PaletteActivity, changed: () -> Unit) {
    val latest by rememberUpdatedState(changed)
    DisposableEffect(a) {
        var close: (() -> Unit)? = null
        fun restart() {
            close?.invoke()
            close = if (a.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                a.model.habits.scenes().any { a.prefs.contains("scene.bt:${it.id()}") ||
                    a.prefs.contains("scene.wifi:${it.id()}") } && a.prefs.getString("activeScene", "auto") == "auto"
            ) SceneConnections.listen(a) { latest() } else null
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_STOP) restart()
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "scenes" || key == "activeScene" || key?.startsWith("scene.") == true) restart()
        }
        a.lifecycle.addObserver(observer)
        a.prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose {
            a.prefs.unregisterOnSharedPreferenceChangeListener(listener)
            a.lifecycle.removeObserver(observer)
            close?.invoke()
        }
    }
}
