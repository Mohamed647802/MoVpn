package com.movpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movpn.app.core.AppLanguage
import com.movpn.app.core.DnsPreset
import com.movpn.app.core.MoVpnSettings
import com.movpn.app.core.SplitTunnelMode
import com.movpn.app.ui.theme.AppBg
import com.movpn.app.ui.theme.AppBorder
import com.movpn.app.ui.theme.AppPrimary
import com.movpn.app.ui.theme.AppPurple
import com.movpn.app.ui.theme.AppSecondary
import com.movpn.app.ui.theme.AppSurface
import com.movpn.app.ui.theme.AppSurfaceElevated
import com.movpn.app.ui.theme.AppTextPrimary
import com.movpn.app.ui.theme.AppTextSecondary
import com.movpn.app.ui.theme.AppWarning

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: MoVpnSettings,
    logs: List<String>,
    onSetLanguage: (AppLanguage) -> Unit,
    onSetDnsPreset: (DnsPreset) -> Unit,
    onSetCustomDnsIp: (String) -> Unit,
    onSetNextDnsId: (String) -> Unit,
    onSetBypassLan: (Boolean) -> Unit,
    onSetAutoCheckIp: (Boolean) -> Unit,
    onOpenHostMode: () -> Unit,
    onOpenSplitTunneling: () -> Unit,
    onOpenKillSwitch: () -> Unit,
    onExportBackup: () -> Unit,
    onImportMultiFileBackup: () -> Unit,
    onExportLogs: () -> Unit,
    onClearLogs: () -> Unit
) {
    val ar = settings.language == AppLanguage.AR
    var customDnsDraft by remember(settings.customDnsIp) { mutableStateOf(settings.customDnsIp) }
    var nextDnsDraft by remember(settings.nextDnsId) { mutableStateOf(settings.nextDnsId) }
    var showLogsDialog by remember { mutableStateOf(false) }

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
    ) {
        item {
            Text(
                text = if (ar) "الإعدادات والأمان" else "Settings & Security",
                style = MaterialTheme.typography.headlineSmall
            )
        }

        // 1. Kuwait Home Node (Host Mode)
        item {
            Surface(
                onClick = onOpenHostMode,
                shape = RoundedCornerShape(16.dp),
                color = AppSurface,
                border = BorderStroke(1.dp, AppPurple.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(Icons.Rounded.Router, null, tint = AppPurple, modifier = Modifier.size(28.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (ar) "وضع الاستضافة (جهاز الكويت 🇰🇼)" else "Host Mode (Kuwait Home Node 🇰🇼)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (ar) "حوّل أي موبايل أندرويد في الكويت إلى نفق خاص مشفّر بضغطة زر" else "Turn a trusted Kuwait Android phone into a private encrypted node",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, null, tint = AppTextSecondary)
                }
            }
        }

        // 2. Smart Security: Split Tunneling + Kill Switch + Routing
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AppSurface,
                border = BorderStroke(1.dp, AppBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    Text(if (ar) "الأمان وتوجيه التطبيقات" else "Security & Smart Routing", color = AppPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)

                    Surface(
                        onClick = onOpenSplitTunneling,
                        shape = RoundedCornerShape(12.dp),
                        color = AppSurfaceElevated,
                        border = BorderStroke(1.dp, AppBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(12.dp)) {
                            Icon(Icons.Rounded.Apps, null, tint = AppSecondary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (ar) "تقسيم النفق للتطبيقات (Split Tunneling)" else "Split Tunneling (Per-App)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                val modeText = when (settings.splitTunnelMode) {
                                    SplitTunnelMode.DISABLED -> if (ar) "كل التطبيقات" else "All Apps"
                                    SplitTunnelMode.INCLUDE_ONLY_SELECTED -> if (ar) "المحدد فقط (${settings.selectedAppPackages.size})" else "Only Selected (${settings.selectedAppPackages.size})"
                                    SplitTunnelMode.EXCLUDE_SELECTED -> if (ar) "استثناء (${settings.selectedAppPackages.size})" else "Bypassed (${settings.selectedAppPackages.size})"
                                }
                                Text(modeText, style = MaterialTheme.typography.bodySmall, color = AppPrimary)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = AppTextSecondary)
                        }
                    }

                    Surface(
                        onClick = onOpenKillSwitch,
                        shape = RoundedCornerShape(12.dp),
                        color = AppSurfaceElevated,
                        border = BorderStroke(1.dp, AppWarning.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(12.dp)) {
                            Icon(Icons.Rounded.Lock, null, tint = AppWarning)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(if (ar) "تفعيل Kill Switch (حظر النت لو فصل الـ VPN)" else "Kill Switch (Always-On VPN)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                Text(if (ar) "يفتح إعدادات VPN بالنظام لتفعيل Always-On و Block without VPN" else "Opens Android VPN Settings for native Always-On & Block", style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.Rounded.ChevronRight, null, tint = AppTextSecondary)
                        }
                    }

                    ToggleRow(
                        title = if (ar) "استثناء الشبكة المحلية (Bypass LAN)" else "Bypass Local Network (LAN)",
                        checked = settings.bypassLan,
                        onCheckedChange = onSetBypassLan
                    )
                    ToggleRow(
                        title = if (ar) "فحص الـ IP الحقيقي تلقائياً بعد الاتصال" else "Auto-Verify Real IP on Connect",
                        checked = settings.autoCheckIpOnConnect,
                        onCheckedChange = onSetAutoCheckIp
                    )
                }
            }
        }

        // 3. Custom DNS Configuration
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AppSurface,
                border = BorderStroke(1.dp, AppBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Dns, null, tint = AppSecondary)
                        Text(if (ar) "إعدادات الـ DNS المخصص" else "Custom DNS Settings", color = AppSecondary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DnsPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.dnsPreset == preset,
                                onClick = { onSetDnsPreset(preset) },
                                label = { Text(if (ar) preset.labelAr else preset.labelEn, fontSize = 11.sp) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppPrimary.copy(alpha = 0.22f), selectedLabelColor = AppPrimary)
                            )
                        }
                    }
                    if (settings.dnsPreset == DnsPreset.NEXTDNS) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = nextDnsDraft,
                                onValueChange = { nextDnsDraft = it },
                                label = { Text("NextDNS Profile ID (e.g. a1b2c3)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { onSetNextDnsId(nextDnsDraft) }, colors = ButtonDefaults.buttonColors(containerColor = AppPrimary)) {
                                Text(if (ar) "حفظ" else "Save", fontSize = 12.sp)
                            }
                        }
                    }
                    if (settings.dnsPreset == DnsPreset.CUSTOM) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = customDnsDraft,
                                onValueChange = { customDnsDraft = it },
                                label = { Text("DNS IP (e.g. 9.9.9.9)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = { onSetCustomDnsIp(customDnsDraft) }, colors = ButtonDefaults.buttonColors(containerColor = AppPrimary)) {
                                Text(if (ar) "حفظ" else "Save", fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        // 4. Multi-File Backup & Restore
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AppSurface,
                border = BorderStroke(1.dp, AppBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    Text(if (ar) "النسخ الاحتياطي ودمج الملفات المتعددة" else "Multi-File Backup & Restore", color = AppPrimary, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    Text(
                        text = if (ar) "يمكنك تحديد أكثر من ملف نسخ احتياطي معاً ودمج كل سيرفرات Sing-box وOpenVPN بدون تكرار." else "Select multiple backup JSON files to merge all Sing-box & OpenVPN profiles without duplicates.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = onExportBackup,
                            colors = ButtonDefaults.buttonColors(containerColor = AppPrimary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Backup, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (ar) "تصدير JSON" else "Export JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onImportMultiFileBackup,
                            border = BorderStroke(1.dp, AppSecondary),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Restore, null, tint = AppSecondary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (ar) "دمج ملفات" else "Merge Files", color = AppSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // 5. Language, Logs & About
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = AppSurface,
                border = BorderStroke(1.dp, AppBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(14.dp)) {
                    Text(if (ar) "لغة الواجهة والسجلات" else "Language & Diagnostics", color = AppTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.language == AppLanguage.AR,
                            onClick = { onSetLanguage(AppLanguage.AR) },
                            label = { Text("العربية", fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppPrimary.copy(alpha = 0.22f), selectedLabelColor = AppPrimary)
                        )
                        FilterChip(
                            selected = settings.language == AppLanguage.EN,
                            onClick = { onSetLanguage(AppLanguage.EN) },
                            label = { Text("English", fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppPrimary.copy(alpha = 0.22f), selectedLabelColor = AppPrimary)
                        )
                    }
                    HorizontalDivider(color = AppBorder)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("MoVpn v1.0.6 • Private Edition", style = MaterialTheme.typography.bodySmall, color = AppSecondary)
                        TextButton(onClick = { showLogsDialog = true }) {
                            Icon(Icons.Rounded.Terminal, null, tint = AppSecondary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (ar) "سجل الاتصال (${logs.size})" else "Logs (${logs.size})", color = AppSecondary, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }

    if (showLogsDialog) {
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            containerColor = AppSurface,
            title = { Text(if (ar) "سجل التشخيص المحلي" else "Local Connection Logs", color = AppTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (logs.isEmpty()) {
                        item { Text(if (ar) "لا توجد سجلات بعد" else "No logs yet", color = AppTextSecondary, fontSize = 12.sp) }
                    } else {
                        items(logs.size) { idx ->
                            Text(logs[logs.lastIndex - idx], color = AppTextSecondary, fontSize = 10.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = onExportLogs, enabled = logs.isNotEmpty()) {
                        Text(if (ar) "تصدير ملف (.txt)" else "Export .txt", color = AppSecondary, fontWeight = FontWeight.Bold)
                    }
                    TextButton(onClick = { showLogsDialog = false }) {
                        Text(if (ar) "إغلاق" else "Close", color = AppPrimary)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onClearLogs) { Text(if (ar) "مسح" else "Clear", color = AppWarning) }
            }
        )
    }
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = AppPrimary, checkedTrackColor = AppPrimary.copy(alpha = 0.35f))
        )
    }
}
