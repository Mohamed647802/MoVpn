package com.movpn.app.engine.singbox

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.LocalSocket
import android.net.LocalSocketAddress
import android.net.TrafficStats as AndroidTrafficStats
import android.net.VpnService
import android.net.wifi.WifiManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

class SingBoxVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.movpn.app.SINGBOX_START"
        const val ACTION_STOP = "com.movpn.app.SINGBOX_STOP"
        const val EXTRA_PROFILE_ID = "profile_id"
        private const val CHANNEL_ID = "movpn_singbox_channel"
        private const val NOTIF_ID = 1001
        private const val LOCAL_MIXED_PORT = 10808
        private const val TUN_MTU = 1280
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var singBoxProcess: java.lang.Process? = null
    private var tun2SocksProcess: java.lang.Process? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var statsJob: Job? = null
    private var logJob: Job? = null
    private var t2sLogJob: Job? = null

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

    private fun acquirePowerLocks() {
        runCatching {
            if (wakeLock == null) {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MoVpn:VpnTunnelWakeLock").apply {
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
                wifiLock = wm.createWifiLock(mode, "MoVpn:VpnWifiLock").apply {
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
        VpnRuntimeBus.appendLog("Sing-box", "Starting ${profile.countryFlag} ${profile.name} (${profile.protocol.badge}) | MTU=$TUN_MTU | DNS=${settings.effectiveDnsIp()}")

        scope.launch {
            runCatching {
                stopInternalResources()
                acquirePowerLocks()

                val configJson = SingBoxParser.buildClientConfig(profile, settings, LOCAL_MIXED_PORT)
                val cfgFile = File(filesDir, "singbox_client.json")
                cfgFile.writeText(configJson, Charsets.UTF_8)

                val coreBin = File(applicationInfo.nativeLibraryDir, "libsingbox.so")
                val t2sBin = File(applicationInfo.nativeLibraryDir, "libtun2socks.so")
                if (!coreBin.exists()) throw IllegalStateException("libsingbox.so missing in APK")
                if (!t2sBin.exists()) throw IllegalStateException("libtun2socks.so missing in APK")

                // 1) Start Sing-box Core (Local SOCKS5/HTTP Mixed Proxy + DNS Hijack on 127.0.0.1:10808)
                val pb = ProcessBuilder(coreBin.absolutePath, "run", "-c", cfgFile.absolutePath)
                    .directory(filesDir)
                    .redirectErrorStream(true)
                pb.environment()["HOME"] = filesDir.absolutePath
                pb.environment()["TMPDIR"] = cacheDir.absolutePath
                pb.environment()["MOVPN_ANDROID_NO_NETLINK"] = "1"
                AndroidCertHelper.applyTlsEnv(applicationContext, pb.environment())
                val proc = pb.start()
                singBoxProcess = proc

                val lastCoreLine = AtomicReference("")
                logJob = scope.launch {
                    runCatching {
                        proc.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { ln ->
                                val clean = ln.trim()
                                if (clean.isNotBlank()) {
                                    val shortLine = clean.take(200)
                                    lastCoreLine.set(shortLine)
                                    VpnRuntimeBus.appendLog("Core", shortLine)
                                }
                            }
                        }
                    }
                }

                // Wait for 127.0.0.1:10808 to accept TCP connections (up to 6s)
                var portReady = false
                for (i in 0 until 30) {
                    if (!proc.isAlive) break
                    val ok = runCatching {
                        Socket().use { s -> s.connect(InetSocketAddress("127.0.0.1", LOCAL_MIXED_PORT), 200) }
                        true
                    }.getOrDefault(false)
                    if (ok) {
                        portReady = true
                        break
                    }
                    delay(200L)
                }
                if (!proc.isAlive) {
                    val code = runCatching { proc.exitValue() }.getOrDefault(-1)
                    throw IllegalStateException(
                        "Sing-box exited (code=$code): ${lastCoreLine.get().ifBlank { "Check server config" }}"
                    )
                }
                if (!portReady) {
                    throw IllegalStateException("Sing-box proxy port $LOCAL_MIXED_PORT not listening: ${lastCoreLine.get()}")
                }

                // 2) Establish Android TUN Interface (IPv4 + IPv6 trap, safe mobile MTU 1280, Dual DNS hijacked to DoH)
                val primaryDns = settings.effectiveDnsIp().ifBlank { "1.1.1.1" }
                val fallbackDns = if (primaryDns == "1.1.1.1") "8.8.8.8" else "1.1.1.1"

                val builder = Builder()
                    .setSession("MoVpn • ${profile.name}")
                    .setMtu(TUN_MTU)
                    .addAddress("10.10.0.2", 30)
                    .addRoute("0.0.0.0", 0)
                    .addAddress("fdfe:dcba:9876::1", 126)
                    .addRoute("::", 0)
                    .addDnsServer(primaryDns)
                    .addDnsServer(fallbackDns)

                applySplitTunneling(builder, settings)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                val tunPfd = builder.establish()
                    ?: throw IllegalStateException("VPN permission not granted or revoked by Android")
                vpnInterface = tunPfd

                // 3) Launch pure-Go tun2socks & pass TUN FD via Unix LocalSocket (SCM_RIGHTS)
                val sockFile = File(filesDir, "tun_fd.sock")
                if (sockFile.exists()) sockFile.delete()

                val t2sPb = ProcessBuilder(
                    t2sBin.absolutePath,
                    "-sock", sockFile.absolutePath,
                    "-proxy", "socks5://127.0.0.1:$LOCAL_MIXED_PORT",
                    "-mtu", TUN_MTU.toString()
                ).directory(filesDir).redirectErrorStream(true)
                t2sPb.environment()["HOME"] = filesDir.absolutePath
                t2sPb.environment()["TMPDIR"] = cacheDir.absolutePath
                val t2sProc = t2sPb.start()
                tun2SocksProcess = t2sProc

                val t2sWaitFd = AtomicBoolean(false)
                val t2sRunning = AtomicBoolean(false)
                val lastT2sLine = AtomicReference("")

                t2sLogJob = scope.launch {
                    runCatching {
                        t2sProc.inputStream.bufferedReader().useLines { lines ->
                            lines.forEach { ln ->
                                val clean = ln.trim()
                                if (clean.isNotBlank()) {
                                    val shortLine = clean.take(200)
                                    lastT2sLine.set(shortLine)
                                    VpnRuntimeBus.appendLog("TUN", shortLine)
                                    if (clean.contains("TUN2SOCKS_WAIT_FD")) t2sWaitFd.set(true)
                                    if (clean.contains("TUN2SOCKS_RUNNING")) t2sRunning.set(true)
                                }
                            }
                        }
                    }
                }

                var w = 0
                while (!t2sWaitFd.get() && t2sProc.isAlive && w < 30) {
                    delay(150L)
                    w++
                }
                if (!t2sProc.isAlive || !t2sWaitFd.get()) {
                    val code = if (!t2sProc.isAlive) runCatching { t2sProc.exitValue() }.getOrDefault(-1) else -1
                    throw IllegalStateException("TUN engine failed (code=$code): ${lastT2sLine.get()}")
                }

                // Hand over TUN FileDescriptor via SCM_RIGHTS
                sendTunFdOverLocalSocket(sockFile, tunPfd)

                w = 0
                while (!t2sRunning.get() && t2sProc.isAlive && w < 30) {
                    delay(150L)
                    w++
                }
                if (!t2sProc.isAlive || !t2sRunning.get()) {
                    val code = if (!t2sProc.isAlive) runCatching { t2sProc.exitValue() }.getOrDefault(-1) else -1
                    throw IllegalStateException("TUN engine did not start (code=$code): ${lastT2sLine.get()}")
                }

                val connectedAt = System.currentTimeMillis()
                VpnRuntimeBus.setState(VpnConnectionState.CONNECTED, profile, EngineType.SING_BOX)
                VpnRuntimeBus.appendLog("Sing-box", "Full TUN + Sing-box tunnel ACTIVE! (DNS Hijack + QUIC Block + ALPN http/1.1)")

                startTrafficMonitor(profile, connectedAt)

                if (settings.autoCheckIpOnConnect) {
                    scope.launch {
                        delay(1200L)
                        val ipInfo = NetworkTools.checkRealIp(useLocalSingBoxProxy = true)
                        if (ipInfo != null) {
                            VpnRuntimeBus.updateIpCheck(ipInfo)
                            VpnRuntimeBus.appendLog("IP-Check", "Verified Tunnel IP: ${ipInfo.ip} (${ipInfo.country} / ${ipInfo.isp}) in ${ipInfo.latencyMs}ms")
                        } else {
                            VpnRuntimeBus.appendLog("IP-Check", "Warning: Tunnel IP check timed out (check server reachability / Core logs)")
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

    private fun sendTunFdOverLocalSocket(sockFile: File, tunPfd: ParcelFileDescriptor) {
        val sock = LocalSocket()
        try {
            sock.connect(LocalSocketAddress(sockFile.absolutePath, LocalSocketAddress.Namespace.FILESYSTEM))
            sock.setFileDescriptorsForSend(arrayOf(tunPfd.fileDescriptor))
            sock.outputStream.write(1)
            sock.outputStream.flush()
            sock.soTimeout = 3000
            sock.inputStream.read()
        } finally {
            runCatching { sock.close() }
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

            while (isActive && singBoxProcess?.isAlive == true && tun2SocksProcess?.isAlive == true) {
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
        t2sLogJob?.cancel()
        t2sLogJob = null
        runCatching { tun2SocksProcess?.destroyForcibly() }
        tun2SocksProcess = null
        runCatching { singBoxProcess?.destroyForcibly() }
        singBoxProcess = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        runCatching { File(filesDir, "tun_fd.sock").delete() }
        releasePowerLocks()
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
