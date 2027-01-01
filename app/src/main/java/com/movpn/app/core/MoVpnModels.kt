package com.movpn.app.core

import kotlinx.serialization.Serializable

@Serializable
enum class AppLanguage { AR, EN }

@Serializable
enum class EngineType { SING_BOX, OPENVPN }

@Serializable
enum class VpnProtocol(val badge: String) {
    VLESS("VLESS"),
    WIREGUARD("WireGuard"),
    TROJAN("Trojan"),
    HYSTERIA2("Hysteria2"),
    SHADOWSOCKS("SS"),
    RAW_JSON("Sing-box"),
    OPENVPN("OpenVPN")
}

enum class VpnConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DISCONNECTING,
    ERROR
}

@Serializable
enum class DnsPreset(val labelEn: String, val labelAr: String, val ip: String, val doh: String) {
    CLOUDFLARE("Cloudflare (1.1.1.1)", "Cloudflare (1.1.1.1)", "1.1.1.1", "https://1.1.1.1/dns-query"),
    GOOGLE("Google (8.8.8.8)", "Google (8.8.8.8)", "8.8.8.8", "https://dns.google/dns-query"),
    ADGUARD("AdGuard (AdBlock)", "AdGuard (مانع إعلانات)", "94.140.14.14", "https://dns.adguard-dns.com/dns-query"),
    NEXTDNS("NextDNS", "NextDNS", "45.90.28.0", "https://dns.nextdns.io"),
    CUSTOM("Custom DNS", "DNS يدوي مخصص", "1.1.1.1", "")
}

@Serializable
enum class SplitTunnelMode {
    DISABLED,
    EXCLUDE_SELECTED,
    INCLUDE_ONLY_SELECTED
}

@Serializable
data class VpnProfile(
    val id: String,
    val name: String,
    val countryCode: String = "KW",
    val countryFlag: String = "🇰🇼",
    val countryNameAr: String = "الكويت",
    val countryNameEn: String = "Kuwait",
    val engineType: EngineType = EngineType.SING_BOX,
    val protocol: VpnProtocol = VpnProtocol.VLESS,
    val rawUriOrConfig: String,
    val serverHost: String = "",
    val serverPort: Int = 443,
    val subscriptionId: String? = null,
    val pingMs: Int? = null,
    val ovpnUsername: String = "",
    val ovpnPassword: String = "",
    val ovpnCipher: String = "",
    val ovpnProto: String = "UDP",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Serializable
data class SubscriptionSource(
    val id: String,
    val name: String,
    val url: String,
    val lastUpdatedMillis: Long = 0L,
    val profileCount: Int = 0
)

@Serializable
data class IpCheckResult(
    val ip: String = "",
    val country: String = "",
    val countryCode: String = "",
    val city: String = "",
    val isp: String = "",
    val latencyMs: Long = 0L,
    val viaTunnel: Boolean = false,
    val checkedAtMillis: Long = System.currentTimeMillis()
)

data class TrafficStats(
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val connectedSinceMillis: Long = 0L
)

data class HostNodeState(
    val isRunning: Boolean = false,
    val isStarting: Boolean = false,
    val statusText: String = "",
    val tunnelHost: String = "",
    val shareUri: String = "",
    val uuid: String = "",
    val rxBytes: Long = 0L,
    val txBytes: Long = 0L,
    val errorMessage: String? = null
)

@Serializable
data class MoVpnSettings(
    val language: AppLanguage = AppLanguage.AR,
    val dnsPreset: DnsPreset = DnsPreset.CLOUDFLARE,
    val customDnsIp: String = "1.1.1.1",
    val nextDnsId: String = "",
    val splitTunnelMode: SplitTunnelMode = SplitTunnelMode.DISABLED,
    val selectedAppPackages: List<String> = emptyList(),
    val bypassLan: Boolean = true,
    val autoCheckIpOnConnect: Boolean = true,
    val autoSelectFastestInCountry: Boolean = false,
    val selectedProfileId: String? = null,
    val hostSavedUuid: String = ""
) {
    fun effectiveDnsIp(): String = when (dnsPreset) {
        DnsPreset.CUSTOM -> customDnsIp.trim().ifBlank { "1.1.1.1" }
        else -> dnsPreset.ip
    }

    fun effectiveDohUrl(): String = when (dnsPreset) {
        DnsPreset.NEXTDNS -> {
            val clean = nextDnsId.trim()
            if (clean.isNotBlank()) "https://dns.nextdns.io/$clean" else DnsPreset.CLOUDFLARE.doh
        }
        DnsPreset.CUSTOM -> ""
        else -> dnsPreset.doh
    }
}

@Serializable
data class MoVpnPersistedState(
    val version: Int = 1,
    val settings: MoVpnSettings = MoVpnSettings(),
    val singBoxProfiles: List<VpnProfile> = emptyList(),
    val openVpnProfiles: List<VpnProfile> = emptyList(),
    val subscriptions: List<SubscriptionSource> = emptyList()
)

@Serializable
data class MoVpnBackupBundle(
    val app: String = "MoVpn",
    val version: Int = 1,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val settings: MoVpnSettings = MoVpnSettings(),
    val singBoxProfiles: List<VpnProfile> = emptyList(),
    val openVpnProfiles: List<VpnProfile> = emptyList(),
    val subscriptions: List<SubscriptionSource> = emptyList()
)
