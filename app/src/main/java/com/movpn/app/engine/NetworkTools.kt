package com.movpn.app.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.movpn.app.core.IpCheckResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit

object NetworkTools {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val directClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    private val tunnelProxyClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 10808)))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }

    suspend fun tcpPing(host: String, port: Int, timeoutMs: Int = 2500): Int? = withContext(Dispatchers.IO) {
        if (host.isBlank() || port <= 0) return@withContext null
        runCatching {
            val start = System.currentTimeMillis()
            Socket().use { socket ->
                socket.connect(InetSocketAddress(host, port), timeoutMs)
            }
            (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
        }.getOrNull()
    }

    suspend fun checkRealIp(useLocalSingBoxProxy: Boolean): IpCheckResult? = withContext(Dispatchers.IO) {
        val client = if (useLocalSingBoxProxy) tunnelProxyClient else directClient
        val start = System.currentTimeMillis()
        // Primary: ipwho.is
        val primary = runCatching {
            val req = Request.Builder()
                .url("https://ipwho.is/")
                .header("User-Agent", "MoVpn/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                val ip = obj["ip"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                val country = obj["country"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val cc = obj["country_code"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val city = obj["city"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val isp = obj["connection"]?.jsonObject?.get("isp")?.jsonPrimitive?.contentOrNull
                    ?: obj["connection"]?.jsonObject?.get("org")?.jsonPrimitive?.contentOrNull
                    ?: ""
                IpCheckResult(
                    ip = ip,
                    country = country,
                    countryCode = cc,
                    city = city,
                    isp = isp,
                    latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                    viaTunnel = useLocalSingBoxProxy
                )
            }
        }.getOrNull()
        if (primary != null) return@withContext primary

        // Fallback 1: api.ip.sb/geoip
        val secondary = runCatching {
            val req = Request.Builder()
                .url("https://api.ip.sb/geoip")
                .header("User-Agent", "MoVpn/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                val ip = obj["ip"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                IpCheckResult(
                    ip = ip,
                    country = obj["country"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    countryCode = obj["country_code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    city = obj["city"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    isp = obj["isp"]?.jsonPrimitive?.contentOrNull
                        ?: obj["organization"]?.jsonPrimitive?.contentOrNull
                        ?: "",
                    latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                    viaTunnel = useLocalSingBoxProxy
                )
            }
        }.getOrNull()
        if (secondary != null) return@withContext secondary

        // Fallback 2: ipapi.co
        runCatching {
            val req = Request.Builder()
                .url("https://ipapi.co/json/")
                .header("User-Agent", "MoVpn/1.0")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string().orEmpty()
                val obj = json.parseToJsonElement(body).jsonObject
                val ip = obj["ip"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null
                IpCheckResult(
                    ip = ip,
                    country = obj["country_name"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    countryCode = obj["country_code"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    city = obj["city"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    isp = obj["org"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                    viaTunnel = useLocalSingBoxProxy
                )
            }
        }.getOrNull()
    }

    suspend fun fetchUrlText(url: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url(url.trim())
                .header("User-Agent", "MoVpn/1.0.0 (Sing-box)")
                .build()
            directClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                resp.body?.string() ?: throw IllegalStateException("Empty body")
            }
        }
    }

    fun generateQrBitmap(content: String, sizePx: Int = 512): Bitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
            val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.RGB_565)
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    bmp.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
            bmp
        }.getOrNull()
    }

    suspend fun decodeQrFromGalleryUri(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val bmp = context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            } ?: return@runCatching null
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            val result = MultiFormatReader().decode(binaryBitmap)
            bmp.recycle()
            result.text
        }.getOrNull()
    }
}
