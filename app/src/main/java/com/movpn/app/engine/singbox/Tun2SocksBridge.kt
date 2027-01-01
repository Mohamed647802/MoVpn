package com.movpn.app.engine.singbox

import com.movpn.app.engine.VpnRuntimeBus

object Tun2SocksBridge {
    val isLoaded: Boolean = runCatching {
        System.loadLibrary("tun2socks")
        true
    }.onFailure { err ->
        VpnRuntimeBus.appendLog("Tun2Socks", "Native library load failed: ${err.message}")
    }.getOrDefault(false)

    @JvmStatic
    external fun nativeStart(tunFd: Int, mtu: Int, proxyUrl: String): Int

    @JvmStatic
    external fun nativeStop()
}
