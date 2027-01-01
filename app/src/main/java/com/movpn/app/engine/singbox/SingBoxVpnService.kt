package com.movpn.app.engine.singbox

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ProxyInfo
import android.net.TrafficStats as AndroidTrafficStats
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import androidx.core.app.NotificationCompat
import com.movpn.app.MainActivity
import com.movpn.app.R
import com.movpn.app.core.EngineType
import com.movpn.app.core.MoVpnSettings
import com.movpn.app.core.SplitTunnelMode
import com.movpn.app.core.TrafficStats
import com.movpn.app.core.VpnConnectionState
import com.movpn.app.core.VpnProfile
import com.movpn.app.data.MoVpnStore
import com.movpn.app.engine.AndroidCertHelper
import com.movpn.app.engine.NetworkTools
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
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale

class SingBoxVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.movpn.app.SINGBOX_START"
        const val ACTION_STOP = "com.movpn.app.SINGBOX_STOP"
        const val EXTRA_PROFILE_ID = "profile_id"
        private const val CHANNEL_ID = "movpn_singbox_channel"
        private const val NOTIF_ID = 1001
        private const val LOCAL_MIXED_PORT = 10808
        private const val TUN_MTU = 1400
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var singBoxProcess: java.lang.Process? = null
    private var tun2SocksActive = false
    private var statsJob: Job? = null
    private var logJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopTunnel()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val profileId = intent.getStringExtra(EXTRA_PROFILE_ID)
                startTunnel(profileId)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startTunnel(profileId: String?) {
        val store = MoVpnStore(applicationContext)
        val state = store.state.value
        val profile = store.findProfileById(profileId)
            ?: state.singBoxProfiles.firstOrNull()
        if (profile == null) {
            VpnRuntimeBus.setState(VpnConnectionState.ERROR, error = "No Sing-box profile selected")
            stopSelf()
            return
        }
        val settings = state.settings

        createNotificationChannel()
        startForegroundSafe(buildNotification(profile, "Connecting...", 0L, 0L))
        VpnRuntimeBus.setState(VpnConnectionState.CONNECTING, profile, EngineType.SING_BOX)
        VpnRuntimeBus.appendLog("Sing-box", "Starting ${profile.countryFlag} ${profile.name} (${profile.protocol.badge})")

        scope.launch {
            runCatching {
                stopInternalResources()

                val configJson = SingBoxParser.buildClientConfig(profile, settings, LOCAL_MIXED_PORT)
                val cfgFile = File(filesDir, "singbox_client.json")
                cfgFile.writeText(configJson, Charsets.UTF_8)

                val coreBin = File(applicationInfo.nativeLibraryDir, "libsingbox.so")
                if (!coreBin.exists()) {
                    throw IllegalStateException("libsingbox.so core not found in APK nativeLibraryDir")
                }

                val pb = ProcessBuilder(coreBin.absolutePath, "run", "-c", cfgFile.absolutePath)
                    .directory(filesDir)
                    .redirectErrorStream(true)
                pb.environment()["HOME"] = filesDir.absolutePath
                pb.environment()["TMPDIR"] = cacheDir.absolutePath
                AndroidCertHelper.applyTlsEnv(applicationContext, pb.environment())
                val proc = pb.start()
                singBoxProcess = proc

                var lastCoreLine = ""
                logJob = scope.launch {
                    runCatching {
                        proc.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { ln ->
                                if (ln.isNotBlank()) {
                                    lastCoreLine = ln.take(180)
                                    VpnRuntimeBus.appendLog("Core", lastCoreLine)
                                }
                            }
                        }
                    }
                }

                // Wait until sing-box is listening on 127.0.0.1:10808 (up to 4 seconds)
                var ready = false
                for (attempt in 0 until 20) {
                    if (!proc.isAlive) {
                        throw IllegalStateException("Sing-box exited early (code ${proc.exitValue()}): $lastCoreLine")
                    }
                    val open = runCatching {
                        Socket().use { s -> s.connect(InetSocketAddress("127.0.0.1", LOCAL_MIXED_PORT), 250) }
                        true
                    }.getOrDefault(false)
                    if (open) {
                        ready = true
                        break
                    }
                    delay(200L)
                }
                if (!ready) {
                    throw IllegalStateException("Sing-box core did not open port $LOCAL_MIXED_PORT. $lastCoreLine")
                }

                // Establish real Android TUN Interface + Split Tunneling
                val builder = Builder()
                    .setSession("MoVpn • ${profile.name}")
                    .setMtu(TUN_MTU)
                    .addAddress("10.10.0.2", 30)
                    .addRoute("0.0.0.0", 0)
                    .addDnsServer(settings.effectiveDnsIp())

                applySplitTunneling(builder, settings)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                val pfd = builder.establish()
                    ?: throw IllegalStateException("VPN permission not granted or revoked by Android")
                vpnInterface = pfd

                // Bridge ALL Android TUN packets (TCP + UDP + DNS) -> socks5://127.0.0.1:10808 via native libtun2socks.so!
                if (Tun2SocksBridge.isLoaded) {
                    val dupFd = ParcelFileDescriptor.dup(pfd.fileDescriptor).detachFd()
                    val rc = Tun2SocksBridge.nativeStart(dupFd, TUN_MTU, "socks5://127.0.0.1:$LOCAL_MIXED_PORT")
                    if (rc != 0) {
                        throw IllegalStateException("Tun2Socks engine start failed (rc=$rc)")
                    }
                    tun2SocksActive = true
                    VpnRuntimeBus.appendLog("Tun2Socks", "Full system TUN bridge LIVE (fd=$dupFd -> socks5://127.0.0.1:$LOCAL_MIXED_PORT)")
                } else {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        VpnRuntimeBus.appendLog("Tun2Socks", "WARNING: libtun2socks.so unavailable; falling back to HTTP proxy only.")
                        builder.setHttpProxy(ProxyInfo.buildDirectProxy("127.0.0.1", LOCAL_MIXED_PORT))
                    } else {
                        throw IllegalStateException("Native libtun2socks.so engine missing in APK")
                    }
                }

                val connectedAt = System.currentTimeMillis()
                VpnRuntimeBus.setState(VpnConnectionState.CONNECTED, profile, EngineType.SING_BOX)
                VpnRuntimeBus.appendLog("Sing-box", "Connected & routing full device traffic via ${profile.countryFlag} ${profile.name}")

                // Live traffic + notification updater
                startTrafficMonitor(profile, connectedAt)

                // Automatic Real IP & Country check through the tunnel
                if (settings.autoCheckIpOnConnect) {
                    scope.launch {
                        delay(900L)
                        val ipInfo = NetworkTools.checkRealIp(useLocalSingBoxProxy = true)
                        if (ipInfo != null) {
                            VpnRuntimeBus.updateIpCheck(ipInfo)
                            VpnRuntimeBus.appendLog("IP-Check", "Verified IP: ${ipInfo.ip} (${ipInfo.country} / ${ipInfo.isp})")
                        }
                    }
                }
            }.onFailure { err ->
                VpnRuntimeBus.appendLog("Sing-box", "ERROR: ${err.message}")
                stopInternalResources()
                VpnRuntimeBus.setState(VpnConnectionState.ERROR, profile, EngineType.SING_BOX, error = err.message)
                stopSelf()
            }
        }
    }

    private fun applySplitTunneling(builder: Builder, settings: MoVpnSettings) {
        when (settings.splitTunnelMode) {
            SplitTunnelMode.DISABLED -> {
                runCatching { builder.addDisallowedApplication(packageName) }
            }
            SplitTunnelMode.EXCLUDE_SELECTED -> {
                runCatching { builder.addDisallowedApplication(packageName) }
                settings.selectedAppPackages.forEach { pkg ->
                    if (pkg != packageName) runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
            SplitTunnelMode.INCLUDE_ONLY_SELECTED -> {
                val allowed = settings.selectedAppPackages.filter { it != packageName }
                if (allowed.isEmpty()) {
                    runCatching { builder.addDisallowedApplication(packageName) }
                } else {
                    allowed.forEach { pkg ->
                        runCatching { builder.addAllowedApplication(pkg) }
                    }
                }
            }
        }
    }

    private fun startTrafficMonitor(profile: VpnProfile, connectedAt: Long) {
        statsJob?.cancel()
        statsJob = scope.launch {
            val uid = Process.myUid()
            val baseRx = AndroidTrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            val baseTx = AndroidTrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var prevRx = baseRx
            var prevTx = baseTx
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            while (isActive && singBoxProcess?.isAlive == true) {
                delay(1000L)
                val curRx = AndroidTrafficStats.getUidRxBytes(uid).coerceAtLeast(baseRx)
                val curTx = AndroidTrafficStats.getUidTxBytes(uid).coerceAtLeast(baseTx)
                val rxSpeed = (curRx - prevRx).coerceAtLeast(0L)
                val txSpeed = (curTx - prevTx).coerceAtLeast(0L)
                prevRx = curRx
                prevTx = curTx

                VpnRuntimeBus.updateTraffic(
                    TrafficStats(
                        rxBytes = curRx - baseRx,
                        txBytes = curTx - baseTx,
                        rxSpeedBps = rxSpeed,
                        txSpeedBps = txSpeed,
                        connectedSinceMillis = connectedAt
                    )
                )
                nm.notify(NOTIF_ID, buildNotification(profile, "Connected • ${profile.countryFlag}", rxSpeed, txSpeed))
            }

            if (VpnRuntimeBus.connectionState.value == VpnConnectionState.CONNECTED) {
                stopTunnel()
                stopSelf()
            }
        }
    }

    private fun stopInternalResources() {
        statsJob?.cancel()
        statsJob = null
        logJob?.cancel()
        logJob = null
        if (tun2SocksActive) {
            runCatching { Tun2SocksBridge.nativeStop() }
            tun2SocksActive = false
        }
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        runCatching { singBoxProcess?.destroy() }
        runCatching { singBoxProcess?.destroyForcibly() }
        singBoxProcess = null
    }

    private fun stopTunnel() {
        VpnRuntimeBus.appendLog("Sing-box", "Disconnected cleanly.")
        stopInternalResources()
        VpnRuntimeBus.setState(VpnConnectionState.DISCONNECTED)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        stopTunnel()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopInternalResources()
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

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = NotificationChannel(CHANNEL_ID, "MoVpn Tunnel", NotificationManager.IMPORTANCE_LOW)
        ch.setShowBadge(false)
        nm.createNotificationChannel(ch)
    }

    private fun buildNotification(profile: VpnProfile, status: String, rxBps: Long, txBps: Long): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 1, Intent(this, SingBoxVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val speedLine = "↓ ${formatRate(rxBps)}  |  ↑ ${formatRate(txBps)}"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_vpn)
            .setContentTitle("MoVpn • ${profile.countryFlag} ${profile.name}")
            .setContentText("$status • $speedLine")
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", stopIntent)
            .build()
    }

    private fun formatRate(bps: Long): String {
        val kb = bps / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB/s", mb)
            else -> String.format(Locale.US, "%.0f KB/s", kb)
        }
    }
}
