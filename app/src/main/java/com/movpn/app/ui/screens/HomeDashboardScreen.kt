package com.movpn.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movpn.app.core.CountryHelper
import com.movpn.app.core.EngineType
import com.movpn.app.core.IpCheckResult
import com.movpn.app.core.TrafficStats
import com.movpn.app.core.VpnConnectionState
import com.movpn.app.core.VpnProfile
import com.movpn.app.ui.formatBytes
import com.movpn.app.ui.formatDuration
import com.movpn.app.ui.formatSpeed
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
import com.movpn.app.ui.theme.AppWarning
import kotlinx.coroutines.delay

@Composable
fun HomeDashboardScreen(
    isArabic: Boolean,
    connectionState: VpnConnectionState,
    selectedProfile: VpnProfile?,
    activeProfile: VpnProfile?,
    trafficStats: TrafficStats,
    ipCheck: IpCheckResult?,
    isCheckingIp: Boolean,
    errorMessage: String?,
    onToggleConnect: () -> Unit,
    onCheckIp: () -> Unit,
    onConnectFastestKuwait: () -> Unit,
    onOpenHostMode: () -> Unit,
    onOpenKillSwitch: () -> Unit,
    onOpenServers: () -> Unit
) {
    val displayProfile = activeProfile ?: selectedProfile
    val isConnected = connectionState == VpnConnectionState.CONNECTED
    val isConnecting = connectionState == VpnConnectionState.CONNECTING

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isConnected, trafficStats.connectedSinceMillis) {
        while (isConnected && trafficStats.connectedSinceMillis > 0L) {
            nowMillis = System.currentTimeMillis()
            delay(1000L)
        }
    }

    val ringColor by animateColorAsState(
        targetValue = when (connectionState) {
            VpnConnectionState.CONNECTED -> AppPrimary
            VpnConnectionState.CONNECTING -> AppWarning
            VpnConnectionState.ERROR -> AppDanger
            else -> AppSecondary
        },
        label = "ringColor"
    )

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
    ) {
        // Header Row
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = AppPrimary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, AppPrimary.copy(alpha = 0.5f)),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = AppPrimary, modifier = Modifier.size(22.dp))
                        }
                    }
                    Column {
                        Text("MoVpn", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = if (isArabic) "نفق خاص مشفّر • الكويت 🇰🇼" else "Private Encrypted Tunnel • Kuwait 🇰🇼",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppSecondary
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = ringColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, ringColor.copy(alpha = 0.6f))
                ) {
                    Text(
                        text = when (connectionState) {
                            VpnConnectionState.CONNECTED -> if (isArabic) "متصل وآمن" else "Protected"
                            VpnConnectionState.CONNECTING -> if (isArabic) "جاري الاتصال..." else "Connecting..."
                            VpnConnectionState.ERROR -> if (isArabic) "خطأ اتصال" else "Error"
                            else -> if (isArabic) "غير متصل" else "Disconnected"
                        },
                        color = ringColor,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Giant Circular Connect Power Button
        item {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(196.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(ringColor.copy(alpha = 0.28f), AppBg)
                            )
                        )
                ) {
                    Surface(
                        onClick = onToggleConnect,
                        shape = CircleShape,
                        color = AppSurface,
                        border = BorderStroke(3.dp, ringColor),
                        modifier = Modifier.size(152.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (isConnecting) {
                                CircularProgressIndicator(color = AppWarning, modifier = Modifier.size(44.dp), strokeWidth = 4.dp)
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PowerSettingsNew,
                                    contentDescription = "Connect",
                                    tint = ringColor,
                                    modifier = Modifier.size(54.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = when {
                                    isConnected -> if (isArabic) "إيقاف" else "DISCONNECT"
                                    isConnecting -> if (isArabic) "اتصال..." else "CONNECTING"
                                    else -> if (isArabic) "اتصال" else "CONNECT"
                                },
                                color = ringColor,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp
                            )
                            if (isConnected && trafficStats.connectedSinceMillis > 0L) {
                                Text(
                                    text = formatDuration(nowMillis - trafficStats.connectedSinceMillis),
                                    color = AppTextSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Error Banner (if any)
        if (!errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    color = AppDanger.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, AppDanger.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFFCA5A5),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // Active / Selected Country & Server Card (Defaults visually to Kuwait 🇰🇼 focus)
        item {
            Surface(
                onClick = onOpenServers,
                shape = RoundedCornerShape(16.dp),
                color = AppSurface,
                border = BorderStroke(1.dp, if (isConnected) AppPrimary.copy(alpha = 0.6f) else AppBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Text(
                        text = displayProfile?.countryFlag ?: "🇰🇼",
                        fontSize = 34.sp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = displayProfile?.name ?: if (isArabic) "الكويت — أضف سيرفرك الخاص" else "Kuwait — Add Your Private Server",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val sub = if (displayProfile != null) {
                            val eng = if (displayProfile.engineType == EngineType.OPENVPN) "OpenVPN" else "Sing-box"
                            val pingPart = displayProfile.pingMs?.let { " • ${it}ms" } ?: ""
                            "${displayProfile.protocol.badge} ($eng)$pingPart"
                        } else {
                            if (isArabic) "اضغط لإضافة رابط أو مسح QR عقدة الكويت" else "Tap to paste link or scan Kuwait Node QR"
                        }
                        Text(text = sub, style = MaterialTheme.typography.bodySmall, color = AppSecondary)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = AppSurfaceElevated
                    ) {
                        Text(
                            text = if (isArabic) "تغيير" else "Switch",
                            color = AppTextPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Live Speed & Data Counter Row
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                SpeedStatCard(
                    title = if (isArabic) "التحميل (Download)" else "Download",
                    speed = formatSpeed(trafficStats.rxSpeedBps),
                    total = formatBytes(trafficStats.rxBytes),
                    icon = Icons.Rounded.Download,
                    accent = AppPrimary,
                    modifier = Modifier.weight(1f)
                )
                SpeedStatCard(
                    title = if (isArabic) "الرفع (Upload)" else "Upload",
                    speed = formatSpeed(trafficStats.txSpeedBps),
                    total = formatBytes(trafficStats.txBytes),
                    icon = Icons.Rounded.Upload,
                    accent = AppSecondary,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Real IP & Country Verification Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AppSurface,
                border = BorderStroke(1.dp, AppBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(Icons.Rounded.Public, contentDescription = null, tint = AppSecondary, modifier = Modifier.size(26.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) "فحص الـ IP والدولة الحقيقي" else "Real IP & Country Check",
                            style = MaterialTheme.typography.titleMedium,
                            fontSize = 13.sp
                        )
                        if (ipCheck != null) {
                            val flag = CountryHelper.flagForCode(ipCheck.countryCode)
                            Text(
                                text = "$flag ${ipCheck.ip} • ${ipCheck.country} ${if (ipCheck.city.isNotBlank()) "(${ipCheck.city})" else ""}",
                                color = if (ipCheck.countryCode.equals("KW", true)) AppPrimary else AppTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            if (ipCheck.isp.isNotBlank()) {
                                Text(
                                    text = "${ipCheck.isp} • ${ipCheck.latencyMs}ms",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            Text(
                                text = if (isArabic) "اضغط للتأكد من IP اتصالك الحالي بدون تسريب" else "Tap refresh to verify your live IP & country",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    IconButton(onClick = onCheckIp, enabled = !isCheckingIp) {
                        if (isCheckingIp) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AppPrimary)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Check IP", tint = AppPrimary)
                        }
                    }
                }
            }
        }

        // Quick Actions Grid (Fastest Kuwait / Host Mode / Kill Switch)
        item {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                QuickActionTile(
                    title = if (isArabic) "أسرع الكويت 🇰🇼" else "Fastest 🇰🇼",
                    icon = Icons.Rounded.Bolt,
                    accent = AppPrimary,
                    onClick = onConnectFastestKuwait,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    title = if (isArabic) "وضع الاستضافة" else "Host Mode",
                    icon = Icons.Rounded.Router,
                    accent = AppPurple,
                    onClick = onOpenHostMode,
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    title = "Kill Switch",
                    icon = Icons.Rounded.Lock,
                    accent = AppWarning,
                    onClick = onOpenKillSwitch,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun SpeedStatCard(
    title: String,
    speed: String,
    total: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = AppSurface,
        border = BorderStroke(1.dp, AppBorder),
        modifier = modifier
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(title, style = MaterialTheme.typography.bodySmall, fontSize = 11.sp)
            }
            Text(speed, color = AppTextPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
            Text(total, color = accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun QuickActionTile(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = AppSurfaceElevated,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            Text(title, color = AppTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
