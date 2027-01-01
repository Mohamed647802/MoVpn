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
import com.movpn.app.engine.singbox.SingBoxParser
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

class KuwaitHostService : Service() {

    companion object {
        const val ACTION_START = "com.movpn.app.HOST_START"
        const val ACTION_STOP = "com.movpn.app.HOST_STOP"
        private const val CHANNEL_ID = "movpn_host_channel"
        private const val NOTIF_ID = 1003
        private const val HOST_PORT = 18443
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sbProcess: java.lang.Process? = null
    private var cfProcess: java.lang.Process? = null
    private var statsJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopHostNode()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                startHostNode()
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun acquireLocks() {
        releaseLocks()
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MoVpn::KuwaitHostWakeLock").apply {
                setReferenceCounted(false)
                acquire(12 * 60 * 60 * 1000L) // up to 12h safe guard
            }
        }
        runCatching {
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                @Suppress("DEPRECATION")
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            wifiLock = wm.createWifiLock(mode, "MoVpn::KuwaitHostWifiLock").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseLocks() {
        runCatching { if (wakeLock?.isHeld == true) wakeLock?.release() }
        wakeLock = null
        runCatching { if (wifiLock?.isHeld == true) wifiLock?.release() }
        wifiLock = null
    }

    private fun startHostNode() {
        val store = MoVpnStore(applicationContext)
        val uuid = store.state.value.settings.hostSavedUuid.ifBlank {
            UUID.randomUUID().toString().also { generated ->
                store.updateSettings { it.copy(hostSavedUuid = generated) }
            }
        }

        createChannel()
        startForegroundSafe(buildNotification("Starting Kuwait Home Node..."))
        acquireLocks()
        VpnRuntimeBus.updateHostState {
            HostNodeState(isRunning = false, isStarting = true, statusText = "Starting Sing-box + Tunnel...", uuid = uuid)
        }
        VpnRuntimeBus.appendLog("HostMode", "Initializing Kuwait Home Node (LAN Isolated | No-Logs | Keep-Alive)...")

        scope.launch {
            runCatching {
                stopProcesses()

                val sbBin = File(applicationInfo.nativeLibraryDir, "libsingbox.so")
                val cfBin = File(applicationInfo.nativeLibraryDir, "libcloudflared.so")
                if (!sbBin.exists()) throw IllegalStateException("libsingbox.so missing")
                if (!cfBin.exists()) throw IllegalStateException("libcloudflared.so missing")

                val hostCfgFile = File(filesDir, "host_server.json")
                hostCfgFile.writeText(SingBoxParser.buildKuwaitHostServerConfig(uuid, HOST_PORT), Charsets.UTF_8)

                // 1) Start local Sing-box VLESS+WS Server (No-Logs, LAN Isolated)
                val sbPb = ProcessBuilder(sbBin.absolutePath, "run", "-c", hostCfgFile.absolutePath)
                    .directory(filesDir)
                    .redirectErrorStream(true)
                sbPb.environment()["HOME"] = filesDir.absolutePath
                sbPb.environment()["TMPDIR"] = cacheDir.absolutePath
                AndroidCertHelper.applyTlsEnv(applicationContext, sbPb.environment())
                val sbp = sbPb.start()
                sbProcess = sbp

                scope.launch {
                    runCatching {
                        sbp.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { ln ->
                                if (ln.isNotBlank()) VpnRuntimeBus.appendLog("HostSB", ln.take(180))
                            }
                        }
                    }
                }

                delay(550L)
                if (!sbp.isAlive) {
                    throw IllegalStateException("Local Sing-box server failed to start (exit ${sbp.exitValue()})")
                }

                // 2) Start Cloudflared Quick Tunnel (bypasses Kuwait 5G/Router CGNAT automatically)
                val cfPb = ProcessBuilder(
                    cfBin.absolutePath,
                    "tunnel",
                    "--no-autoupdate",
                    "--url", "http://127.0.0.1:$HOST_PORT",
                    "--protocol", "http2"
                ).directory(filesDir).redirectErrorStream(true)
                cfPb.environment()["HOME"] = filesDir.absolutePath
                cfPb.environment()["TMPDIR"] = cacheDir.absolutePath
                AndroidCertHelper.applyTlsEnv(applicationContext, cfPb.environment())
                val cfp = cfPb.start()
                cfProcess = cfp

                val urlRegex = Regex("https://([a-zA-Z0-9-]+\\.trycloudflare\\.com)")
                var tunnelHost: String? = null
                var lastCfLine = ""

                scope.launch {
                    runCatching {
                        cfp.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { line ->
                                if (line.isNotBlank()) {
                                    lastCfLine = line.take(160)
                                    VpnRuntimeBus.appendLog("HostCF", lastCfLine)
                                }
                                if (tunnelHost == null) {
                                    val m = urlRegex.find(line)
                                    if (m != null) {
                                        tunnelHost = m.groupValues[1]
                                        val shareUri = "vless://$uuid@$tunnelHost:443?encryption=none&security=tls&sni=$tunnelHost&alpn=http%2F1.1&type=ws&path=%2Fmovpn#Kuwait-Home-Node-%F0%9F%87%B0%F0%9F%87%BC"
                                        VpnRuntimeBus.updateHostState {
                                            it.copy(
                                                isRunning = true,
                                                isStarting = false,
                                                statusText = "LIVE • Kuwait Home Node",
                                                tunnelHost = tunnelHost!!,
                                                shareUri = shareUri,
                                                errorMessage = null
                                            )
                                        }
                                        VpnRuntimeBus.appendLog("HostMode", "LIVE! Tunnel ready: $tunnelHost")
                                        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                                        nm.notify(NOTIF_ID, buildNotification("LIVE • $tunnelHost"))
                                    }
                                }
                            }
                        }
                    }
                }

                // Wait up to 35 seconds for tunnel hostname
                var waited = 0
                while (tunnelHost == null && waited < 35 && cfp.isAlive) {
                    delay(1000L)
                    waited++
                }
                if (tunnelHost == null) {
                    throw IllegalStateException("Could not acquire tunnel URL. Last log: ${lastCfLine.ifBlank { "Check internet connection" }}")
                }

                // Track data usage on host
                val uid = Process.myUid()
                val baseRx = AndroidTrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
                val baseTx = AndroidTrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                statsJob = scope.launch {
                    while (isActive && sbProcess?.isAlive == true && cfProcess?.isAlive == true) {
                        delay(1500L)
                        val rx = (AndroidTrafficStats.getUidRxBytes(uid) - baseRx).coerceAtLeast(0L)
                        val tx = (AndroidTrafficStats.getUidTxBytes(uid) - baseTx).coerceAtLeast(0L)
                        VpnRuntimeBus.updateHostState { it.copy(rxBytes = rx, txBytes = tx) }
                    }
                }
            }.onFailure { err ->
                VpnRuntimeBus.appendLog("HostMode", "ERROR: ${err.message}")
                stopProcesses()
                releaseLocks()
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
        runCatching { sbProcess?.destroyForcibly() }
        sbProcess = null
    }

    private fun stopHostNode() {
        stopProcesses()
        releaseLocks()
        VpnRuntimeBus.updateHostState { it.copy(isRunning = false, isStarting = false, statusText = "Stopped", shareUri = "", tunnelHost = "") }
        VpnRuntimeBus.appendLog("HostMode", "Kuwait Home Node stopped.")
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        stopProcesses()
        releaseLocks()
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
