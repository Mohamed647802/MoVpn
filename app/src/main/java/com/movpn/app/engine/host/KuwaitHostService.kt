package com.movpn.app.engine.host

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.TrafficStats as AndroidTrafficStats
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import androidx.core.app.NotificationCompat
import com.movpn.app.MainActivity
import com.movpn.app.R
import com.movpn.app.core.HostNodeState
import com.movpn.app.data.MoVpnStore
import com.movpn.app.engine.AndroidCertHelper
import com.movpn.app.engine.VpnRuntimeBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class KuwaitHostService : Service() {

    companion object {
        const val ACTION_START = "com.movpn.app.HOST_START"
        const val ACTION_STOP = "com.movpn.app.HOST_STOP"
        const val EXTRA_UUID = "host_uuid"
        private const val CHANNEL_ID = "movpn_host_channel"
        private const val NOTIF_ID = 1003
        private const val HOST_PORT = 18443
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var hostProcess: java.lang.Process? = null
    private var cfProcess: java.lang.Process? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var statsJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopHostNode()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val explicitUuid = intent.getStringExtra(EXTRA_UUID)?.takeIf { it.isNotBlank() }
                startHostNode(explicitUuid)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun acquirePowerLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MoVpn:KuwaitHostWakeLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wakeLock?.isHeld != true) wakeLock?.acquire()
        }
        runCatching {
            if (wifiLock == null) {
                val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
                val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                } else {
                    @Suppress("DEPRECATION")
                    WifiManager.WIFI_MODE_FULL_HIGH_PERF
                }
                wifiLock = wm.createWifiLock(mode, "MoVpn:KuwaitHostWifiLock").apply {
                    setReferenceCounted(false)
                }
            }
            if (wifiLock?.isHeld != true) wifiLock?.acquire()
        }
    }

    private fun releasePowerLocks() {
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
    }

    private fun startHostNode(explicitUuid: String?) {
        val store = MoVpnStore(applicationContext)
        val uuid = explicitUuid ?: store.state.value.settings.hostSavedUuid.ifBlank {
            UUID.randomUUID().toString().also { generated ->
                store.updateSettings { it.copy(hostSavedUuid = generated) }
            }
        }

        createChannel()
        startForegroundSafe(buildNotification("Starting Kuwait Home Node..."))
        VpnRuntimeBus.updateHostState {
            HostNodeState(
                isRunning = false,
                isStarting = true,
                statusText = "Starting Private VLESS Server + Tunnel...",
                uuid = uuid,
                errorMessage = null
            )
        }
        VpnRuntimeBus.appendLog("HostMode", "Initializing Kuwait Home Node (High-Speed Pure-Go VLESS+WS | WakeLock | LAN Isolated | No-Logs)...")

        scope.launch {
            runCatching {
                stopProcesses()
                acquirePowerLocks()

                val hostBin = File(applicationInfo.nativeLibraryDir, "libmovpnhost.so")
                val cfBin = File(applicationInfo.nativeLibraryDir, "libcloudflared.so")
                if (!hostBin.exists()) throw IllegalStateException("libmovpnhost.so missing in APK")
                if (!cfBin.exists()) throw IllegalStateException("libcloudflared.so missing in APK")

                val hostPb = ProcessBuilder(
                    hostBin.absolutePath,
                    "-listen", "127.0.0.1:$HOST_PORT",
                    "-uuid", uuid,
                    "-path", "/movpn"
                ).directory(filesDir).redirectErrorStream(true)
                hostPb.environment()["HOME"] = filesDir.absolutePath
                hostPb.environment()["TMPDIR"] = cacheDir.absolutePath
                AndroidCertHelper.applyTlsEnv(applicationContext, hostPb.environment())
                val hp = hostPb.start()
                hostProcess = hp

                val hostReady = AtomicBoolean(false)
                val lastHostLine = AtomicReference("")

                scope.launch {
                    runCatching {
                        hp.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { ln ->
                                val clean = ln.trim()
                                if (clean.isNotBlank()) {
                                    val shortLine = clean.take(200)
                                    lastHostLine.set(shortLine)
                                    VpnRuntimeBus.appendLog("HostCore", shortLine)
                                    if (clean.contains("MOVPN_HOST_READY")) {
                                        hostReady.set(true)
                                    }
                                }
                            }
                        }
                    }
                }

                var waitHost = 0
                while (!hostReady.get() && hp.isAlive && waitHost < 30) {
                    delay(200L)
                    waitHost++
                }
                if (!hp.isAlive) {
                    val code = runCatching { hp.exitValue() }.getOrDefault(-1)
                    throw IllegalStateException(
                        "Host server exited (code=$code): ${lastHostLine.get().ifBlank { "no output" }}"
                    )
                }
                if (!hostReady.get()) {
                    throw IllegalStateException("Host server did not report ready: ${lastHostLine.get()}")
                }

                VpnRuntimeBus.updateHostState {
                    it.copy(statusText = "Opening Cloudflare Quick Tunnel...")
                }

                val cfPb = ProcessBuilder(
                    cfBin.absolutePath,
                    "tunnel",
                    "--no-autoupdate",
                    "--url", "http://127.0.0.1:$HOST_PORT",
                    "--protocol", "http2",
                    "--edge-ip-version", "4",
                    "--metrics", "127.0.0.1:0"
                ).directory(filesDir).redirectErrorStream(true)
                cfPb.environment()["HOME"] = filesDir.absolutePath
                cfPb.environment()["TMPDIR"] = cacheDir.absolutePath
                AndroidCertHelper.applyTlsEnv(applicationContext, cfPb.environment())
                val cfp = cfPb.start()
                cfProcess = cfp

                val urlRegex = Regex("https://([a-zA-Z0-9-]+\\.trycloudflare\\.com)")
                val tunnelHost = AtomicReference<String?>(null)
                val lastCfLine = AtomicReference("")
                val lastCfErrLine = AtomicReference("")

                scope.launch {
                    runCatching {
                        cfp.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                val clean = line.trim()
                                if (clean.isNotBlank()) {
                                    val shortLine = clean.take(200)
                                    lastCfLine.set(shortLine)
                                    if (clean.contains("ERR", ignoreCase = false) ||
                                        clean.contains("Couldn't", ignoreCase = true) ||
                                        clean.contains("error", ignoreCase = true) ||
                                        clean.contains("failed", ignoreCase = true)
                                    ) {
                                        lastCfErrLine.set(shortLine)
                                    }
                                    VpnRuntimeBus.appendLog("HostCF", shortLine)
                                }
                                if (tunnelHost.get() == null) {
                                    val m = urlRegex.find(clean)
                                    if (m != null) {
                                        val foundHost = m.groupValues[1]
                                        if (tunnelHost.compareAndSet(null, foundHost)) {
                                            val shareUri = "vless://$uuid@$foundHost:443?encryption=none&security=tls&sni=$foundHost&host=$foundHost&type=ws&path=%2Fmovpn&alpn=http%2F1.1&fp=chrome#Kuwait-Home-Node-%F0%9F%87%B0%F0%9F%87%BC"
                                            VpnRuntimeBus.updateHostState {
                                                it.copy(
                                                    isRunning = true,
                                                    isStarting = false,
                                                    statusText = "LIVE • Kuwait Home Node",
                                                    tunnelHost = foundHost,
                                                    shareUri = shareUri,
                                                    errorMessage = null
                                                )
                                            }
                                            VpnRuntimeBus.appendLog("HostMode", "LIVE! Tunnel ready: $foundHost")
                                            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                            nm.notify(NOTIF_ID, buildNotification("LIVE • $foundHost"))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                var waited = 0
                while (tunnelHost.get() == null && waited < 40 && cfp.isAlive && hp.isAlive) {
                    delay(1000L)
                    waited++
                }
                if (tunnelHost.get() == null) {
                    delay(300L)
                    val cfCode = if (!cfp.isAlive) " (exit=${runCatching { cfp.exitValue() }.getOrDefault(-1)})" else ""
                    val detail = lastCfErrLine.get().ifBlank { lastCfLine.get() }.ifBlank { "Check internet connection & retry" }
                    throw IllegalStateException("Tunnel failed$cfCode: $detail")
                }

                val uid = Process.myUid()
                val baseRx = AndroidTrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
                val baseTx = AndroidTrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                statsJob = scope.launch {
                    while (isActive && hostProcess?.isAlive == true && cfProcess?.isAlive == true) {
                        delay(1500L)
                        val rx = (AndroidTrafficStats.getUidRxBytes(uid) - baseRx).coerceAtLeast(0L)
                        val tx = (AndroidTrafficStats.getUidTxBytes(uid) - baseTx).coerceAtLeast(0L)
                        VpnRuntimeBus.updateHostState { it.copy(rxBytes = rx, txBytes = tx) }
                    }
                    if (VpnRuntimeBus.hostState.value.isRunning) {
                        delay(400L)
                        val cfDead = cfProcess?.isAlive != true
                        val hpDead = hostProcess?.isAlive != true
                        val reason = when {
                            cfDead -> {
                                val code = runCatching { cfProcess?.exitValue() }.getOrNull()
                                val detail = lastCfErrLine.get().ifBlank { lastCfLine.get() }
                                "Cloudflared stopped (exit=$code): ${detail.ifBlank { "check logs" }}"
                            }
                            hpDead -> {
                                val code = runCatching { hostProcess?.exitValue() }.getOrNull()
                                "HostCore stopped (exit=$code): ${lastHostLine.get().ifBlank { "check logs" }}"
                            }
                            else -> "Host process stopped unexpectedly."
                        }
                        VpnRuntimeBus.appendLog("HostMode", "UNEXPECTED STOP: $reason")
                        stopHostNode(errorReason = reason)
                        stopSelf()
                    }
                }
            }.onFailure { err ->
                VpnRuntimeBus.appendLog("HostMode", "ERROR: ${err.message}")
                stopProcesses()
                VpnRuntimeBus.updateHostState {
                    HostNodeState(
                        isRunning = false,
                        isStarting = false,
                        statusText = "Stopped",
                        uuid = uuid,
                        errorMessage = err.message
                    )
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun stopProcesses() {
        statsJob?.cancel()
        statsJob = null
        runCatching { cfProcess?.destroyForcibly() }
        cfProcess = null
        runCatching { hostProcess?.destroyForcibly() }
        hostProcess = null
        releasePowerLocks()
    }

    private fun stopHostNode(errorReason: String? = null) {
        stopProcesses()
        VpnRuntimeBus.updateHostState {
            it.copy(
                isRunning = false,
                isStarting = false,
                statusText = "Stopped",
                shareUri = "",
                tunnelHost = "",
                errorMessage = errorReason
            )
        }
        VpnRuntimeBus.appendLog("HostMode", "Kuwait Home Node stopped.")
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopProcesses()
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun createChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "MoVpn Kuwait Host Node", NotificationManager.IMPORTANCE_LOW))
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 3, Intent(this, KuwaitHostService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_vpn)
            .setContentTitle("MoVpn Host Mode (Kuwait 🇰🇼)")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Stop Hosting", stopIntent)
            .build()
    }
}
