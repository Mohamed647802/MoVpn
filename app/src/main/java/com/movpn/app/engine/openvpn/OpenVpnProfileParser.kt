package com.movpn.app.engine.openvpn

import com.movpn.app.core.CountryHelper
import com.movpn.app.core.EngineType
import com.movpn.app.core.VpnProfile
import com.movpn.app.core.VpnProtocol
import java.util.UUID

object OpenVpnProfileParser {

    fun parseOvpn(rawText: String, fileName: String): VpnProfile? {
        val text = rawText.trim()
        if (text.isBlank()) return null

        var host = ""
        var port = 1194
        var proto = "UDP"
        var cipher = "AES-256-GCM"

        text.lines().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isBlank() || line.startsWith("#") || line.startsWith(";")) return@forEach
            val parts = line.split(Regex("\\s+"))
            when (parts.firstOrNull()?.lowercase()) {
                "remote" -> {
                    if (host.isBlank() && parts.size >= 2) {
                        host = parts[1]
                        if (parts.size >= 3) port = parts[2].toIntOrNull() ?: 1194
                    }
                }
                "proto" -> {
                    if (parts.size >= 2) proto = parts[1].uppercase()
                }
                "cipher", "data-ciphers" -> {
                    if (parts.size >= 2) cipher = parts[1]
                }
            }
        }

        if (host.isBlank()) return null
        val cleanName = fileName.substringBeforeLast(".").ifBlank { "OpenVPN $host" }
        val country = CountryHelper.detect("$cleanName $host", defaultKuwait = false)

        return VpnProfile(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            countryCode = country.code,
            countryFlag = country.flag,
            countryNameAr = country.nameAr,
            countryNameEn = country.nameEn,
            engineType = EngineType.OPENVPN,
            protocol = VpnProtocol.OPENVPN,
            rawUriOrConfig = text,
            serverHost = host,
            serverPort = port,
            ovpnCipher = cipher,
            ovpnProto = proto
        )
    }

    fun requiresCredentials(rawOvpn: String): Boolean {
        return rawOvpn.lines().any { it.trim().startsWith("auth-user-pass", ignoreCase = true) }
    }
}
