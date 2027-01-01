package com.movpn.app.engine

import android.content.Context
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.cert.X509Certificate

object AndroidCertHelper {
    /**
     * Exports Android's system CA trust store into a single PEM bundle for static Go binaries
     * (libsingbox.so / libcloudflared.so), guaranteeing TLS verification on Android 8 through 16+.
     */
    fun ensureCaBundleFile(context: Context): File? {
        val outFile = File(context.filesDir, "movpn_cacerts.pem")
        if (outFile.exists() && outFile.length() > 16_000L) {
            return outFile
        }
        return runCatching {
            val ks = KeyStore.getInstance("AndroidCAStore")
            ks.load(null, null)
            val sb = StringBuilder(200_000)
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                val cert = ks.getCertificate(alias) as? X509Certificate ?: continue
                val b64 = Base64.encodeToString(cert.encoded, Base64.NO_WRAP)
                sb.append("-----BEGIN CERTIFICATE-----\n")
                var i = 0
                while (i < b64.length) {
                    val end = (i + 64).coerceAtMost(b64.length)
                    sb.append(b64, i, end).append('\n')
                    i = end
                }
                sb.append("-----END CERTIFICATE-----\n")
            }
            if (sb.isNotEmpty()) {
                outFile.writeText(sb.toString(), Charsets.UTF_8)
                outFile
            } else null
        }.getOrNull()
    }

    fun applyTlsEnv(context: Context, env: MutableMap<String, String>) {
        ensureCaBundleFile(context)?.let { pem ->
            env["SSL_CERT_FILE"] = pem.absolutePath
        }
        val dirs = listOf("/apex/com.android.conscrypt/cacerts", "/system/etc/security/cacerts")
            .filter { File(it).isDirectory }
            .joinToString(":")
        if (dirs.isNotBlank()) {
            env["SSL_CERT_DIR"] = dirs
        }
    }
}
