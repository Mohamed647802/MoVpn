package com.movpn.app.engine.openvpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.movpn.app.MainActivity
import com.movpn.app.R
import com.movpn.app.core.EngineType
import com.movpn.app.core.SplitTunnelMode
import com.movpn.app.core.TrafficStats
import com.movpn.app.core.VpnConnectionState
import com.movpn.app.core.VpnProfile
import com.movpn.app.data.MoVpnStore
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

/**
 * Isolated OpenVPN Engine Service — completely decoupled from SingBoxVpnService.
 */
class OpenVpnService : VpnService() {

    companion object {
        const val ACTION_START = "com.movpn.app.OPENVPN_START"
        const val ACTION_STOP = "com.movpn.app.OPENVPN_STOP"
        const val EXTRA_PROFILE_ID = "profile_id"
        private const val CHANNEL_ID = "movpn_openvpn_channel"
        private const val NOTIF_ID = 1002
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var vpnInterface: ParcelFileDescriptor? = null
    private var openVpnProcess: java.lang.Process? = null
    private var monitorJob: Job? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopOpenVpn()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val id = intent.getStringExtra(EXTRA_PROFILE_ID)
                startOpenVpn(id)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun startOpenVpn(profileId: String?) {
        val store = MoVpnStore(applicationContext)
        val state = store.state.value
        val profile = store.findProfileById(profileId) ?: state.openVpnProfiles.firstOrNull()
        if (profile == null) {
            VpnRuntimeBus.setState(VpnConnectionState.ERROR, error = "No OpenVPN (.ovpn) profile selected")
            stopSelf()
            return
        }
        val settings = state.settings

        createChannel()
        startForegroundSafe(buildNotification(profile, "Connecting OpenVPN..."))
        VpnRuntimeBus.setState(VpnConnectionState.CONNECTING, profile, EngineType.OPENVPN)
        VpnRuntimeBus.appendLog("OpenVPN", "Preparing profile: ${profile.name} (${profile.serverHost}:${profile.serverPort}/${profile.ovpnProto})")

        scope.launch {
            runCatching {
                stopResources()

                // Write profile and optional auth file inside private app storage
                val ovpnDir = File(filesDir, "openvpn").apply { mkdirs() }
                val authFile = File(ovpnDir, "auth.txt")
                var finalConfig = profile.rawUriOrConfig
                if (profile.ovpnUsername.isNotBlank()) {
                    authFile.writeText("${profile.ovpnUsername}\n${profile.ovpnPassword}\n", Charsets.UTF_8)
                    finalConfig = finalConfig.replace(Regex("(?m)^auth-user-pass.*$"), "auth-user-pass ${authFile.absolutePath}")
                }
                val cfgFile = File(ovpnDir, "active.ovpn")
                cfgFile.writeText(finalConfig, Charsets.UTF_8)

                // Check server reachability first
                val latency = NetworkTools.tcpPing(profile.serverHost, profile.serverPort, 3000)
                VpnRuntimeBus.appendLog("OpenVPN", "Endpoint check ${profile.serverHost}:${profile.serverPort} -> ${latency?.let { "${it}ms" } ?: "UDP/No TCP reply"}")

                val ovpnBin = File(applicationInfo.nativeLibraryDir, "libopenvpn.so")
                if (ovpnBin.exists()) {
                    val builder = Builder()
                        .setSession("MoVpn OpenVPN • ${profile.name}")
                        .setMtu(1400)
                        .addAddress("10.8.0.2", 24)
                        .addRoute("0.0.0.0", 0)
                        .addDnsServer(settings.effectiveDnsIp())
                    when (settings.splitTunnelMode) {
                        SplitTunnelMode.DISABLED -> runCatching { builder.addDisallowedApplication(packageName) }
                        SplitTunnelMode.EXCLUDE_SELECTED -> {
                            runCatching { builder.addDisallowedApplication(packageName) }
                            settings.selectedAppPackages.forEach { runCatching { builder.addDisallowedApplication(it) } }
                        }
                        SplitTunnelMode.INCLUDE_ONLY_SELECTED -> {
                            val allowed = settings.selectedAppPackages.filter { it != packageName }
                            if (allowed.isEmpty()) runCatching { builder.addDisallowedApplication(packageName) }
                            else allowed.forEach { runCatching { builder.addAllowedApplication(it) } }
                        }
                    }
                    vpnInterface = builder.establish() ?: throw IllegalStateException("VPN permission denied")

                    val pb = ProcessBuilder(ovpnBin.absolutePath, "--config", cfgFile.absolutePath)
                        .directory(ovpnDir)
                        .redirectErrorStream(true)
                    val proc = pb.start()
                    openVpnProcess = proc
                    val connectedAt = System.currentTimeMillis()
                    VpnRuntimeBus.setState(VpnConnectionState.CONNECTED, profile, EngineType.OPENVPN)
                    monitorJob = scope.launch {
                        while (isActive && proc.isAlive) {
                            delay(1000L)
                            VpnRuntimeBus.updateTraffic(TrafficStats(connectedSinceMillis = connectedAt))
                        }
                    }
                } else {
                    // Clean, transparent explanation if native C++ libopenvpn.so is not yet compiled into v1.0.0
                    throw IllegalStateException(
                        "OpenVPN profile parsed & validated (${profile.serverHost}:${profile.serverPort}). " +
                        "Native OpenVPN binary (libopenvpn.so) is scheduled for v1.0.1; use Sing-box (VLESS/WireGuard) for immediate connection."
                    )
                }
            }.onFailure { err ->
                VpnRuntimeBus.appendLog("OpenVPN", err.message ?: "OpenVPN failed")
                stopResources()
                VpnRuntimeBus.setState(VpnConnectionState.ERROR, profile, EngineType.OPENVPN, error = err.message)
                stopSelf()
            }
        }
    }

    private fun stopResources() {
        monitorJob?.cancel()
        monitorJob = null
        runCatching { openVpnProcess?.destroyForcibly() }
        openVpnProcess = null
        runCatching { vpnInterface?.close() }
        vpnInterface = null
    }

    private fun stopOpenVpn() {
        VpnRuntimeBus.appendLog("OpenVPN", "Disconnected.")
        stopResources()
        VpnRuntimeBus.setState(VpnConnectionState.DISCONNECTED)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onRevoke() {
        stopOpenVpn()
        stopSelf()
        super.onRevoke()
    }

    override fun onDestroy() {
        stopResources()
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
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "MoVpn OpenVPN", NotificationManager.IMPORTANCE_LOW))
    }

    private fun buildNotification(profile: VpnProfile, status: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this, 2, Intent(this, OpenVpnService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_qs_vpn)
            .setContentTitle("MoVpn OpenVPN • ${profile.countryFlag} ${profile.name}")
            .setContentText(status)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Disconnect", stopIntent)
            .build()
    }
}
