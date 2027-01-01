package com.movpn.app.engine

import com.movpn.app.core.EngineType
import com.movpn.app.core.HostNodeState
import com.movpn.app.core.IpCheckResult
import com.movpn.app.core.TrafficStats
import com.movpn.app.core.VpnConnectionState
import com.movpn.app.core.VpnProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object VpnRuntimeBus {
    private val _connectionState = MutableStateFlow(VpnConnectionState.DISCONNECTED)
    val connectionState: StateFlow<VpnConnectionState> = _connectionState.asStateFlow()

    private val _activeProfile = MutableStateFlow<VpnProfile?>(null)
    val activeProfile: StateFlow<VpnProfile?> = _activeProfile.asStateFlow()

    private val _activeEngine = MutableStateFlow<EngineType?>(null)
    val activeEngine: StateFlow<EngineType?> = _activeEngine.asStateFlow()

    private val _trafficStats = MutableStateFlow(TrafficStats())
    val trafficStats: StateFlow<TrafficStats> = _trafficStats.asStateFlow()

    private val _ipCheck = MutableStateFlow<IpCheckResult?>(null)
    val ipCheck: StateFlow<IpCheckResult?> = _ipCheck.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _hostState = MutableStateFlow(HostNodeState())
    val hostState: StateFlow<HostNodeState> = _hostState.asStateFlow()

    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun setState(state: VpnConnectionState, profile: VpnProfile? = _activeProfile.value, engine: EngineType? = _activeEngine.value, error: String? = null) {
        _connectionState.value = state
        if (state == VpnConnectionState.DISCONNECTED) {
            _activeProfile.value = null
            _activeEngine.value = null
            _trafficStats.value = TrafficStats()
        } else {
            _activeProfile.value = profile
            _activeEngine.value = engine
        }
        _errorMessage.value = error
    }

    fun updateTraffic(stats: TrafficStats) {
        _trafficStats.value = stats
    }

    fun updateIpCheck(res: IpCheckResult?) {
        _ipCheck.value = res
    }

    fun updateHostState(transform: (HostNodeState) -> HostNodeState) {
        _hostState.value = transform(_hostState.value)
    }

    fun appendLog(tag: String, msg: String) {
        val ts = timeFmt.format(Date())
        val line = "[$ts] [$tag] $msg"
        val cur = _logs.value
        _logs.value = (cur + line).takeLast(200)
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
