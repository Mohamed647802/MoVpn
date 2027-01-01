package com.movpn.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movpn.app.core.HostNodeState
import com.movpn.app.engine.NetworkTools
import com.movpn.app.ui.formatBytes
import com.movpn.app.ui.theme.AppBg
import com.movpn.app.ui.theme.AppBorder
import com.movpn.app.ui.theme.AppDanger
import com.movpn.app.ui.theme.AppPrimary
import com.movpn.app.ui.theme.AppPurple
import com.movpn.app.ui.theme.AppSecondary
import com.movpn.app.ui.theme.AppSurface
import com.movpn.app.ui.theme.AppSurfaceElevated
import com.movpn.app.ui.theme.AppTextPrimary
import com.movpn.app.ui.theme.AppTextSecondary

@Composable
fun HostModeScreen(
    isArabic: Boolean,
    hostState: HostNodeState,
    savedUuid: String,
    onBack: () -> Unit,
    onStartHost: () -> Unit,
    onStopHost: () -> Unit,
    onRegenerateUuid: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val qrBitmap = remember(hostState.shareUri) {
        if (hostState.shareUri.isNotBlank()) NetworkTools.generateQrBitmap(hostState.shareUri, 520) else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Surface(color = AppSurface, border = BorderStroke(1.dp, AppBorder)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = AppTextPrimary)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "وضع الاستضافة (عقدة الكويت 🇰🇼)" else "Host Mode (Kuwait Home Node 🇰🇼)",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = if (isArabic) "يعمل بدون تعديل الراوتر • عزل LAN • بدون سجلات" else "Zero Router Setup • LAN Isolated • No-Logs",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppPurple
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = AppSurface,
                    border = BorderStroke(1.dp, if (hostState.isRunning) AppPrimary else AppPurple.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.Router, null, tint = if (hostState.isRunning) AppPrimary else AppPurple, modifier = Modifier.size(28.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (hostState.isRunning) {
                                        if (isArabic) "الاستضافة تعمل الآن ✅" else "Host Node is LIVE ✅"
                                    } else if (hostState.isStarting) {
                                        if (isArabic) "جاري فتح النفق المشفّر..." else "Starting Encrypted Tunnel..."
                                    } else {
                                        if (isArabic) "الاستضافة متوقفة" else "Host Node Stopped"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (hostState.isRunning) AppPrimary else AppTextPrimary
                                )
                                Text(
                                    text = if (isArabic) {
                                        "شغّل هذا الوضع على موبايلك في الكويت، ثم أرسل الرابط أو كود QR إلى تطبيق MoVpn في مصر."
                                    } else {
                                        "Run this on the trusted Android phone in Kuwait, then share the link or QR to MoVpn in Egypt."
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        // Security Guarantee Pills
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SecurityPill(if (isArabic) "عزل الشبكة المحلية" else "LAN Isolated", AppPrimary)
                            SecurityPill("No-Logs", AppSecondary)
                            SecurityPill("VLESS+TLS", AppPurple)
                        }

                        if (!hostState.errorMessage.isNullOrBlank()) {
                            Text(hostState.errorMessage, color = AppDanger, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        if (hostState.isRunning) {
                            Text(
                                text = "${if (isArabic) "البيانات المستهلكة" else "Data Relayed"}: ↓ ${formatBytes(hostState.rxBytes)} • ↑ ${formatBytes(hostState.txBytes)}",
                                color = AppSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Button(
                                onClick = onStopHost,
                                colors = ButtonDefaults.buttonColors(containerColor = AppDanger),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Rounded.Stop, null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isArabic) "إيقاف الاستضافة فوراً" else "Stop Hosting Immediately", fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Button(
                                onClick = onStartHost,
                                enabled = !hostState.isStarting,
                                colors = ButtonDefaults.buttonColors(containerColor = AppPrimary),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (hostState.isStarting) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color(0xFF042F1E))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isArabic) "جاري تجهيز الرابط..." else "Opening Tunnel...", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Rounded.PlayArrow, null)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isArabic) "تشغيل استضافة الكويت 🇰🇼" else "Start Kuwait Host Node 🇰🇼", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Live QR Code & Share Card
            if (hostState.isRunning && hostState.shareUri.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = AppSurface,
                        border = BorderStroke(1.dp, AppPrimary.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = if (isArabic) "امسح الكود بـ MoVpn أو أرسل الرابط" else "Scan with MoVpn or Share Link",
                                style = MaterialTheme.typography.titleMedium
                            )
                            qrBitmap?.let { bmp ->
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.size(220.dp)
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Kuwait Node QR",
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(10.dp)
                                    )
                                }
                            }
                            Surface(
                                color = AppSurfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = hostState.shareUri,
                                    color = AppSecondary,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(hostState.shareUri))
                                        onToast(if (isArabic) "تم نسخ الرابط ✅" else "Link copied ✅")
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = AppPrimary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isArabic) "نسخ الرابط" else "Copy Link", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val share = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, hostState.shareUri)
                                        }
                                        context.startActivity(Intent.createChooser(share, "Share MoVpn Kuwait Link"))
                                    },
                                    border = BorderStroke(1.dp, AppSecondary),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Rounded.Share, null, tint = AppSecondary, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isArabic) "إرسال واتساب" else "Share", color = AppSecondary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Host UUID Security Control
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = AppSurface,
                    border = BorderStroke(1.dp, AppBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Shield, null, tint = AppSecondary, modifier = Modifier.size(18.dp))
                            Text(if (isArabic) "مفتاح التشفير الخاص (UUID)" else "Private Node UUID", style = MaterialTheme.typography.titleMedium, fontSize = 13.sp)
                        }
                        Text(savedUuid, color = AppTextSecondary, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = onRegenerateUuid, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isArabic) "توليد UUID جديد" else "New UUID", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        val i = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                            data = Uri.parse("package:${context.packageName}")
                                        }
                                        context.startActivity(i)
                                    }.onFailure {
                                        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, AppPrimary.copy(alpha = 0.6f)),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isArabic) "منع إغلاق الخلفية" else "Keep Alive", color = AppPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecurityPill(text: String, accent: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
