package com.movpn.app.service

import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.movpn.app.MainActivity
import com.movpn.app.core.EngineType
import com.movpn.app.core.VpnConnectionState
import com.movpn.app.data.MoVpnStore
import com.movpn.app.engine.VpnRuntimeBus
import com.movpn.app.engine.openvpn.OpenVpnService
import com.movpn.app.engine.singbox.SingBoxVpnService

class MoVpnTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val conn = VpnRuntimeBus.connectionState.value
        if (conn == VpnConnectionState.CONNECTED || conn == VpnConnectionState.CONNECTING) {
            when (VpnRuntimeBus.activeEngine.value) {
                EngineType.OPENVPN -> startService(Intent(this, OpenVpnService::class.java).apply { action = OpenVpnService.ACTION_STOP })
                else -> startService(Intent(this, SingBoxVpnService::class.java).apply { action = SingBoxVpnService.ACTION_STOP })
            }
            refreshTile()
            return
        }

        val prepareIntent = VpnService.prepare(this)
        val store = MoVpnStore(applicationContext)
        val selId = store.state.value.settings.selectedProfileId
        val profile = store.findProfileById(selId) ?: store.state.value.singBoxProfiles.firstOrNull()

        if (prepareIntent != null || profile == null) {
            val openApp = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(this, 10, openApp, PendingIntent.FLAG_IMMUTABLE)
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(openApp)
            }
            return
        }

        val svcIntent = if (profile.engineType == EngineType.OPENVPN) {
            Intent(this, OpenVpnService::class.java).apply {
                action = OpenVpnService.ACTION_START
                putExtra(OpenVpnService.EXTRA_PROFILE_ID, profile.id)
            }
        } else {
            Intent(this, SingBoxVpnService::class.java).apply {
                action = SingBoxVpnService.ACTION_START
                putExtra(SingBoxVpnService.EXTRA_PROFILE_ID, profile.id)
            }
        }
        startForegroundService(svcIntent)
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val conn = VpnRuntimeBus.connectionState.value
        val active = VpnRuntimeBus.activeProfile.value
        tile.state = when (conn) {
            VpnConnectionState.CONNECTED, VpnConnectionState.CONNECTING -> Tile.STATE_ACTIVE
            else -> Tile.STATE_INACTIVE
        }
        tile.label = if (active != null && conn == VpnConnectionState.CONNECTED) {
            "${active.countryFlag} MoVpn"
        } else {
            "MoVpn"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = when (conn) {
                VpnConnectionState.CONNECTED -> active?.name ?: "Connected"
                VpnConnectionState.CONNECTING -> "Connecting..."
                else -> "Disconnected"
            }
        }
        tile.updateTile()
    }
}
