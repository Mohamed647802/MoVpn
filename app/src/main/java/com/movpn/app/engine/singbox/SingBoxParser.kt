package com.movpn.app.engine.singbox

import android.util.Base64
import com.movpn.app.core.CountryHelper
import com.movpn.app.core.EngineType
import com.movpn.app.core.MoVpnSettings
import com.movpn.app.core.VpnProfile
import com.movpn.app.core.VpnProtocol
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.net.URI
import java.net.URLDecoder
import java.util.UUID

object SingBoxParser {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; isLenient = true }

    fun parseSubscriptionOrText(rawInput: String, subscriptionId: String? = null): List<VpnProfile> {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return emptyList()

        // Direct JSON sing-box config?
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            val single = parseRawJsonConfig(trimmed, subscriptionId)
            return if (single != null) listOf(single) else emptyList()
        }

        // WireGuard .conf file?
        if (trimmed.contains("[Interface]", ignoreCase = true) && trimmed.contains("[Peer]", ignoreCase = true)) {
            val wg = parseWireGuardConf(trimmed, "WireGuard Config", subscriptionId)
            return if (wg != null) listOf(wg) else emptyList()
        }

        // Check if Base64-encoded subscription list
        val decodedText = if (!trimmed.contains("://") && trimmed.length > 16) {
            runCatching {
                val clean = trimmed.replace("\\s+".toRegex(), "")
                val pad = when (clean.length % 4) {
                    2 -> clean + "=="
                    3 -> clean + "="
                    else -> clean
                }
                String(Base64.decode(pad, Base64.DEFAULT), Charsets.UTF_8)
            }.getOrDefault(trimmed)
        } else trimmed

        val out = mutableListOf<VpnProfile>()
        decodedText.lines().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
            parseSingleUri(line, subscriptionId)?.let { out += it }
        }
        return out
    }

    fun parseSingleUri(raw: String, subscriptionId: String? = null): VpnProfile? {
        val line = raw.trim()
        val lower = line.lowercase()
        return when {
            lower.startsWith("vless://") -> parseVless(line, subscriptionId)
            lower.startsWith("trojan://") -> parseTrojan(line, subscriptionId)
            lower.startsWith("hy2://") || lower.startsWith("hysteria2://") -> parseHysteria2(line, subscriptionId)
            lower.startsWith("ss://") -> parseShadowsocks(line, subscriptionId)
            lower.startsWith("wg://") || lower.startsWith("wireguard://") -> parseWireGuardUri(line, subscriptionId)
            else -> null
        }
    }

    fun parseWireGuardConf(confText: String, fallbackName: String, subscriptionId: String? = null): VpnProfile? {
        val lines = confText.lines().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }
        var endpoint = ""
        for (l in lines) {
            if (l.startsWith("Endpoint", ignoreCase = true) && l.contains("=")) {
                endpoint = l.substringAfter("=").trim()
                break
            }
        }
        if (endpoint.isBlank()) return null
        val host = endpoint.substringBeforeLast(":").trim('[', ']')
        val port = endpoint.substringAfterLast(":", "51820").toIntOrNull() ?: 51820
        val country = CountryHelper.detect("$fallbackName $host", defaultKuwait = false)
        return VpnProfile(
            id = UUID.randomUUID().toString(),
            name = fallbackName.ifBlank { "WireGuard ($host)" },
            countryCode = country.code,
            countryFlag = country.flag,
            countryNameAr = country.nameAr,
            countryNameEn = country.nameEn,
            engineType = EngineType.SING_BOX,
            protocol = VpnProtocol.WIREGUARD,
            rawUriOrConfig = confText.trim(),
            serverHost = host,
            serverPort = port,
            subscriptionId = subscriptionId
        )
    }

    private fun parseRawJsonConfig(jsonText: String, subscriptionId: String?): VpnProfile? {
        return runCatching {
            val obj = json.parseToJsonElement(jsonText).jsonObject
            val tag = "Sing-box JSON"
            val country = CountryHelper.detect(jsonText, defaultKuwait = false)
            VpnProfile(
                id = UUID.randomUUID().toString(),
                name = tag,
                countryCode = country.code,
                countryFlag = country.flag,
                countryNameAr = country.nameAr,
                countryNameEn = country.nameEn,
                engineType = EngineType.SING_BOX,
                protocol = VpnProtocol.RAW_JSON,
                rawUriOrConfig = obj.toString(),
                serverHost = "custom-json",
                serverPort = 443,
                subscriptionId = subscriptionId
            )
        }.getOrNull()
    }

    private fun parseVless(uriStr: String, subscriptionId: String?): VpnProfile? = runCatching {
        val uri = URI(uriStr)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val label = decodeFragment(uri.rawFragment).ifBlank { "VLESS $host" }
        val country = CountryHelper.detect("$label $host", defaultKuwait = label.contains("Kuwait", true))
        VpnProfile(
            id = UUID.randomUUID().toString(),
            name = label,
            countryCode = country.code,
            countryFlag = country.flag,
            countryNameAr = country.nameAr,
            countryNameEn = country.nameEn,
            engineType = EngineType.SING_BOX,
            protocol = VpnProtocol.VLESS,
            rawUriOrConfig = uriStr,
            serverHost = host,
            serverPort = port,
            subscriptionId = subscriptionId
        )
    }.getOrNull()

    private fun parseTrojan(uriStr: String, subscriptionId: String?): VpnProfile? = runCatching {
        val uri = URI(uriStr)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val label = decodeFragment(uri.rawFragment).ifBlank { "Trojan $host" }
        val country = CountryHelper.detect("$label $host")
        VpnProfile(
            id = UUID.randomUUID().toString(),
            name = label,
            countryCode = country.code,
            countryFlag = country.flag,
            countryNameAr = country.nameAr,
            countryNameEn = country.nameEn,
            engineType = EngineType.SING_BOX,
            protocol = VpnProtocol.TROJAN,
            rawUriOrConfig = uriStr,
            serverHost = host,
            serverPort = port,
            subscriptionId = subscriptionId
        )
    }.getOrNull()

    private fun parseHysteria2(uriStr: String, subscriptionId: String?): VpnProfile? = runCatching {
        val normalized = uriStr.replaceFirst("hy2://", "hysteria2://", ignoreCase = true)
        val uri = URI(normalized)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val label = decodeFragment(uri.rawFragment).ifBlank { "Hysteria2 $host" }
        val country = CountryHelper.detect("$label $host")
        VpnProfile(
            id = UUID.randomUUID().toString(),
            name = label,
            countryCode = country.code,
            countryFlag = country.flag,
            countryNameAr = country.nameAr,
            countryNameEn = country.nameEn,
            engineType = EngineType.SING_BOX,
            protocol = VpnProtocol.HYSTERIA2,
            rawUriOrConfig = uriStr,
            serverHost = host,
            serverPort = port,
            subscriptionId = subscriptionId
        )
    }.getOrNull()

    private fun parseShadowsocks(uriStr: String, subscriptionId: String?): VpnProfile? = runCatching {
        val frag = uriStr.substringAfter("#", "")
        val label = decodeFragment(frag).ifBlank { "Shadowsocks" }
        val body = uriStr.removePrefix("ss://").substringBefore("#")
        var host = ""
        var port = 8388
        if (body.contains("@")) {
            val hostPort = body.substringAfter("@").substringBefore("?")
            host = hostPort.substringBeforeLast(":").trim('[', ']')
            port = hostPort.substringAfterLast(":", "8388").toIntOrNull() ?: 8388
        } else {
            val decoded = decodeBase64Flexible(body)
            val hostPort = decoded.substringAfter("@")
            host = hostPort.substringBeforeLast(":").trim('[', ']')
            port = hostPort.substringAfterLast(":", "8388").toIntOrNull() ?: 8388
        }
        if (host.isBlank()) return null
        val country = CountryHelper.detect("$label $host")
        VpnProfile(
            id = UUID.randomUUID().toString(),
            name = if (label == "Shadowsocks") "SS $host" else label,
            countryCode = country.code,
            countryFlag = country.flag,
            countryNameAr = country.nameAr,
            countryNameEn = country.nameEn,
            engineType = EngineType.SING_BOX,
            protocol = VpnProtocol.SHADOWSOCKS,
            rawUriOrConfig = uriStr,
            serverHost = host,
            serverPort = port,
            subscriptionId = subscriptionId
        )
    }.getOrNull()

    private fun parseWireGuardUri(uriStr: String, subscriptionId: String?): VpnProfile? = runCatching {
        val uri = URI(uriStr)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 51820
        val label = decodeFragment(uri.rawFragment).ifBlank { "WireGuard $host" }
        val country = CountryHelper.detect("$label $host")
        VpnProfile(
            id = UUID.randomUUID().toString(),
            name = label,
            countryCode = country.code,
            countryFlag = country.flag,
            countryNameAr = country.nameAr,
            countryNameEn = country.nameEn,
            engineType = EngineType.SING_BOX,
            protocol = VpnProtocol.WIREGUARD,
            rawUriOrConfig = uriStr,
            serverHost = host,
            serverPort = port,
            subscriptionId = subscriptionId
        )
    }.getOrNull()

    /** Builds a full sing-box client JSON configuration with local mixed SOCKS5/HTTP inbound on 127.0.0.1:10808 */
    fun buildClientConfig(profile: VpnProfile, settings: MoVpnSettings, localPort: Int = 10808): String {
        if (profile.protocol == VpnProtocol.RAW_JSON) {
            return profile.rawUriOrConfig
        }
        val proxyOutbound = buildOutboundJson(profile)
        val dnsAddress = settings.effectiveDohUrl().ifBlank { settings.effectiveDnsIp() }

        val root = buildJsonObject {
            put("log", buildJsonObject {
                put("level", "info")
                put("timestamp", true)
            })
            put("dns", buildJsonObject {
                put("servers", buildJsonArray {
                    add(buildJsonObject {
                        put("tag", "proxy-dns")
                        put("address", dnsAddress)
                        put("detour", "proxy")
                    })
                    add(buildJsonObject {
                        put("tag", "direct-dns")
                        put("address", "1.1.1.1")
                        put("detour", "direct")
                    })
                })
                put("rules", buildJsonArray {
                    add(buildJsonObject {
                        put("outbound", "any")
                        put("server", "direct-dns")
                    })
                })
                put("final", "proxy-dns")
            })
            put("inbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "mixed")
                    put("tag", "mixed-in")
                    put("listen", "127.0.0.1")
                    put("listen_port", localPort)
                    put("sniff", true)
                })
            })
            put("outbounds", buildJsonArray {
                add(proxyOutbound)
                add(buildJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                })
                add(buildJsonObject {
                    put("type", "block")
                    put("tag", "block")
                })
                add(buildJsonObject {
                    put("type", "dns")
                    put("tag", "dns-out")
                })
            })
            put("route", buildJsonObject {
                put("rules", buildJsonArray {
                    add(buildJsonObject {
                        put("protocol", "dns")
                        put("outbound", "dns-out")
                    })
                    if (settings.bypassLan) {
                        add(buildJsonObject {
                            put("ip_is_private", true)
                            put("outbound", "direct")
                        })
                    }
                })
                put("final", "proxy")
                put("auto_detect_interface", true)
            })
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    /** Builds a No-Logs, LAN-Isolated Kuwait Home Node server config for Android Host Mode */
    fun buildKuwaitHostServerConfig(uuid: String, listenPort: Int = 18443): String {
        val root = buildJsonObject {
            put("log", buildJsonObject {
                put("disabled", true)
                put("level", "error")
            })
            put("inbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "vless")
                    put("tag", "movpn-host-in")
                    put("listen", "127.0.0.1")
                    put("listen_port", listenPort)
                    put("users", buildJsonArray {
                        add(buildJsonObject {
                            put("uuid", uuid)
                        })
                    })
                    put("transport", buildJsonObject {
                        put("type", "ws")
                        put("path", "/movpn")
                    })
                })
            })
            put("outbounds", buildJsonArray {
                add(buildJsonObject {
                    put("type", "direct")
                    put("tag", "direct")
                })
                add(buildJsonObject {
                    put("type", "block")
                    put("tag", "block")
                })
            })
            put("route", buildJsonObject {
                put("rules", buildJsonArray {
                    // Strict LAN isolation: client cannot reach host's private home network
                    add(buildJsonObject {
                        put("ip_is_private", true)
                        put("outbound", "block")
                    })
                })
                put("final", "direct")
            })
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    private fun buildOutboundJson(profile: VpnProfile): JsonObject {
        return when (profile.protocol) {
            VpnProtocol.VLESS -> buildVlessOutbound(profile.rawUriOrConfig)
            VpnProtocol.TROJAN -> buildTrojanOutbound(profile.rawUriOrConfig)
            VpnProtocol.HYSTERIA2 -> buildHysteria2Outbound(profile.rawUriOrConfig)
            VpnProtocol.SHADOWSOCKS -> buildShadowsocksOutbound(profile.rawUriOrConfig)
            VpnProtocol.WIREGUARD -> buildWireGuardOutbound(profile.rawUriOrConfig)
            else -> buildJsonObject { put("type", "direct"); put("tag", "proxy") }
        }
    }

    private fun buildVlessOutbound(uriStr: String): JsonObject {
        val uri = URI(uriStr)
        val params = parseQueryParams(uri.rawQuery)
        val uuid = uri.userInfo.orEmpty()
        val host = uri.host.orEmpty()
        val port = if (uri.port > 0) uri.port else 443
        val security = params["security"]?.lowercase().orEmpty()
        val netType = params["type"]?.lowercase().orEmpty()
        val sni = params["sni"]?.ifBlank { null } ?: params["host"]?.ifBlank { null } ?: host
        val flow = params["flow"].orEmpty()
        val fp = params["fp"]?.ifBlank { null } ?: "chrome"

        return buildJsonObject {
            put("type", "vless")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("uuid", uuid)
            if (flow.isNotBlank()) put("flow", flow)

            if (security == "tls" || security == "reality") {
                put("tls", buildJsonObject {
                    put("enabled", true)
                    put("server_name", sni)
                    if (params["allowInsecure"] == "1" || params["insecure"] == "1") {
                        put("insecure", true)
                    }
                    val alpnList = params["alpn"]
                        ?.split(",")
                        ?.map { it.trim() }
                        ?.filter { it.isNotBlank() }
                        ?.takeIf { it.isNotEmpty() }
                        ?: if (netType == "ws") listOf("http/1.1") else emptyList()
                    if (alpnList.isNotEmpty()) {
                        put("alpn", JsonArray(alpnList.map { JsonPrimitive(it) }))
                    }
                    if (security == "reality" || netType != "ws") {
                        put("utls", buildJsonObject {
                            put("enabled", true)
                            put("fingerprint", fp)
                        })
                    }
                    if (security == "reality") {
                        put("reality", buildJsonObject {
                            put("enabled", true)
                            put("public_key", params["pbk"].orEmpty())
                            put("short_id", params["sid"].orEmpty())
                        })
                    }
                })
            }

            when (netType) {
                "ws" -> {
                    val wsPath = params["path"]?.ifBlank { null } ?: "/"
                    val wsHost = params["host"]?.ifBlank { null } ?: sni
                    put("transport", buildJsonObject {
                        put("type", "ws")
                        put("path", wsPath)
                        put("headers", buildJsonObject {
                            put("Host", wsHost)
                        })
                    })
                }
                "grpc" -> {
                    put("transport", buildJsonObject {
                        put("type", "grpc")
                        put("service_name", params["serviceName"].orEmpty())
                    })
                }
            }
        }
    }

    private fun buildTrojanOutbound(uriStr: String): JsonObject {
        val uri = URI(uriStr)
        val params = parseQueryParams(uri.rawQuery)
        val host = uri.host.orEmpty()
        val port = if (uri.port > 0) uri.port else 443
        val sni = params["sni"]?.ifBlank { null } ?: host
        return buildJsonObject {
            put("type", "trojan")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("password", uri.userInfo.orEmpty())
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", sni)
                if (params["allowInsecure"] == "1") put("insecure", true)
            })
            if (params["type"]?.equals("ws", true) == true) {
                put("transport", buildJsonObject {
                    put("type", "ws")
                    put("path", params["path"]?.ifBlank { null } ?: "/")
                })
            }
        }
    }

    private fun buildHysteria2Outbound(uriStr: String): JsonObject {
        val normalized = uriStr.replaceFirst("hy2://", "hysteria2://", ignoreCase = true)
        val uri = URI(normalized)
        val params = parseQueryParams(uri.rawQuery)
        val host = uri.host.orEmpty()
        val port = if (uri.port > 0) uri.port else 443
        return buildJsonObject {
            put("type", "hysteria2")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("password", uri.userInfo.orEmpty())
            put("tls", buildJsonObject {
                put("enabled", true)
                put("server_name", params["sni"]?.ifBlank { null } ?: host)
                if (params["insecure"] == "1") put("insecure", true)
            })
        }
    }

    private fun buildShadowsocksOutbound(uriStr: String): JsonObject {
        val body = uriStr.removePrefix("ss://").substringBefore("#").substringBefore("?")
        var method = "aes-256-gcm"
        var password = ""
        var host = ""
        var port = 8388
        if (body.contains("@")) {
            val userInfo = decodeBase64Flexible(body.substringBefore("@"))
            method = userInfo.substringBefore(":")
            password = userInfo.substringAfter(":")
            val hp = body.substringAfter("@")
            host = hp.substringBeforeLast(":").trim('[', ']')
            port = hp.substringAfterLast(":").toIntOrNull() ?: 8388
        } else {
            val decoded = decodeBase64Flexible(body)
            val userInfo = decoded.substringBefore("@")
            method = userInfo.substringBefore(":")
            password = userInfo.substringAfter(":")
            val hp = decoded.substringAfter("@")
            host = hp.substringBeforeLast(":").trim('[', ']')
            port = hp.substringAfterLast(":").toIntOrNull() ?: 8388
        }
        return buildJsonObject {
            put("type", "shadowsocks")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("method", method)
            put("password", password)
        }
    }

    private fun buildWireGuardOutbound(raw: String): JsonObject {
        if (raw.contains("[Interface]", ignoreCase = true)) {
            val kv = mutableMapOf<String, String>()
            raw.lines().forEach { line ->
                val clean = line.trim()
                if (clean.contains("=") && !clean.startsWith("#")) {
                    val k = clean.substringBefore("=").trim().lowercase()
                    val v = clean.substringAfter("=").trim()
                    kv[k] = v
                }
            }
            val endpoint = kv["endpoint"].orEmpty()
            val host = endpoint.substringBeforeLast(":").trim('[', ']')
            val port = endpoint.substringAfterLast(":", "51820").toIntOrNull() ?: 51820
            val addresses = kv["address"].orEmpty().split(",").map { it.trim() }.filter { it.isNotBlank() }
                .ifEmpty { listOf("10.0.0.2/32") }
            val mtu = kv["mtu"]?.toIntOrNull() ?: 1280
            return buildJsonObject {
                put("type", "wireguard")
                put("tag", "proxy")
                put("server", host)
                put("server_port", port)
                put("local_address", JsonArray(addresses.map { JsonPrimitive(it) }))
                put("private_key", kv["privatekey"].orEmpty())
                put("peer_public_key", kv["publickey"].orEmpty())
                kv["presharedkey"]?.takeIf { it.isNotBlank() }?.let { put("pre_shared_key", it) }
                put("mtu", mtu)
            }
        }
        // WireGuard URI form
        val uri = URI(raw)
        val params = parseQueryParams(uri.rawQuery)
        val host = uri.host.orEmpty()
        val port = if (uri.port > 0) uri.port else 51820
        val addrs = params["address"]?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
            ?: listOf("10.0.0.2/32")
        return buildJsonObject {
            put("type", "wireguard")
            put("tag", "proxy")
            put("server", host)
            put("server_port", port)
            put("local_address", JsonArray(addrs.map { JsonPrimitive(it) }))
            put("private_key", uri.userInfo.orEmpty())
            put("peer_public_key", params["publickey"] ?: params["pbk"].orEmpty())
            put("mtu", params["mtu"]?.toIntOrNull() ?: 1280)
        }
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        rawQuery.split("&").forEach { pair ->
            if (pair.contains("=")) {
                val k = pair.substringBefore("=")
                val v = runCatching { URLDecoder.decode(pair.substringAfter("="), "UTF-8") }.getOrDefault(pair.substringAfter("="))
                map[k] = v
            }
        }
        return map
    }

    private fun decodeFragment(frag: String?): String {
        if (frag.isNullOrBlank()) return ""
        return runCatching { URLDecoder.decode(frag, "UTF-8") }.getOrDefault(frag).trim()
    }

    private fun decodeBase64Flexible(raw: String): String {
        return runCatching {
            val clean = raw.replace('-', '+').replace('_', '/')
            val pad = when (clean.length % 4) {
                2 -> clean + "=="
                3 -> clean + "="
                else -> clean
            }
            String(Base64.decode(pad, Base64.DEFAULT), Charsets.UTF_8)
        }.getOrDefault(raw)
    }
}
