package com.movpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movpn.app.core.CountryHelper
import com.movpn.app.core.SubscriptionSource
import com.movpn.app.core.VpnProfile
import com.movpn.app.ui.theme.AppBg
import com.movpn.app.ui.theme.AppBorder
import com.movpn.app.ui.theme.AppDanger
import com.movpn.app.ui.theme.AppPrimary
import com.movpn.app.ui.theme.AppSecondary
import com.movpn.app.ui.theme.AppSurface
import com.movpn.app.ui.theme.AppSurfaceElevated
import com.movpn.app.ui.theme.AppTextPrimary
import com.movpn.app.ui.theme.AppTextSecondary
import com.movpn.app.ui.theme.AppWarning

@Composable
fun SingBoxScreen(
    isArabic: Boolean,
    profiles: List<VpnProfile>,
    subscriptions: List<SubscriptionSource>,
    selectedProfileId: String?,
    activeProfileId: String?,
    isTestingPings: Boolean,
    isSyncingSub: Boolean,
    onSelectAndConnect: (VpnProfile) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onTestAllPings: () -> Unit,
    onConnectFastest: (String?) -> Unit,
    onImportRawText: (String, String) -> Unit,
    onImportFile: () -> Unit,
    onScanQrCamera: () -> Unit,
    onScanQrGallery: () -> Unit,
    onAddSubscription: (name: String, url: String) -> Unit,
    onRefreshSubscriptions: () -> Unit,
    onDeleteSubscription: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var selectedCountry by remember { mutableStateOf<String?>(null) } // null = All
    var showAddDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var pasteInput by remember { mutableStateOf("") }
    var subName by remember { mutableStateOf("") }
    var subUrl by remember { mutableStateOf("") }

    val countryCodes = remember(profiles) {
        CountryHelper.sortCountriesKuwaitFirst(profiles.map { it.countryCode })
    }
    val visibleProfiles = remember(profiles, selectedCountry) {
        if (selectedCountry == null) profiles
        else profiles.filter { it.countryCode.equals(selectedCountry, ignoreCase = true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Action Bar
            Surface(color = AppSurface, border = BorderStroke(1.dp, AppBorder)) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            Text(
                                text = if (isArabic) "سيرفرات Sing-box" else "Sing-box Servers",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "VLESS Reality • WS+TLS • WireGuard • Trojan • Hy2",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppSecondary
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(onClick = onTestAllPings, enabled = !isTestingPings) {
                                if (isTestingPings) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AppPrimary)
                                } else {
                                    Icon(Icons.Rounded.Speed, contentDescription = "Ping", tint = AppPrimary)
                                }
                            }
                            IconButton(onClick = onRefreshSubscriptions, enabled = !isSyncingSub) {
                                if (isSyncingSub) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = AppSecondary)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Sync Subs", tint = AppSecondary)
                                }
                            }
                        }
                    }

                    // Country Filter Chips (Kuwait 🇰🇼 always pinned first)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        FilterChip(
                            selected = selectedCountry == null,
                            onClick = { selectedCountry = null },
                            label = { Text(if (isArabic) "الكل (${profiles.size})" else "All (${profiles.size})", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppPrimary.copy(alpha = 0.22f), selectedLabelColor = AppPrimary)
                        )
                        countryCodes.forEach { cc ->
                            val info = CountryHelper.byCode(cc)
                            val count = profiles.count { it.countryCode == cc }
                            FilterChip(
                                selected = selectedCountry == cc,
                                onClick = { selectedCountry = cc },
                                label = { Text("${info.flag} ${if (isArabic) info.nameAr else info.nameEn} ($count)", fontSize = 12.sp) },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = AppPrimary.copy(alpha = 0.22f), selectedLabelColor = AppPrimary)
                            )
                        }
                    }

                    // Fast Import Strip
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onScanQrCamera,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AppPrimary.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.QrCodeScanner, null, tint = AppPrimary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isArabic) "مسح QR" else "Scan QR", fontSize = 11.sp, color = AppPrimary)
                        }
                        OutlinedButton(
                            onClick = onScanQrGallery,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AppBorder),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Image, null, tint = AppSecondary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isArabic) "QR صورة" else "Gallery", fontSize = 11.sp, color = AppSecondary)
                        }
                        OutlinedButton(
                            onClick = { onConnectFastest(selectedCountry) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, AppWarning.copy(alpha = 0.6f)),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Bolt, null, tint = AppWarning, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isArabic) "الأسرع" else "Fastest", fontSize = 11.sp, color = AppWarning)
                        }
                    }
                }
            }

            LazyColumn(
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (subscriptions.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = AppSurfaceElevated,
                            border = BorderStroke(1.dp, AppBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = if (isArabic) "الاشتراكات المحفوظة (${subscriptions.size})" else "Saved Subscriptions (${subscriptions.size})",
                                    color = AppSecondary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                                subscriptions.forEach { sub ->
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sub.name, color = AppTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text("${sub.profileCount} servers • ${sub.url}", color = AppTextSecondary, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        IconButton(onClick = { onDeleteSubscription(sub.id) }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.Delete, null, tint = AppDanger, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (visibleProfiles.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = AppSurface,
                            border = BorderStroke(1.dp, AppBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(24.dp)
                            ) {
                                Text("🇰🇼", fontSize = 42.sp)
                                Text(
                                    text = if (isArabic) "لا توجد سيرفرات Sing-box بعد" else "No Sing-box Servers Yet",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (isArabic) {
                                        "اضغط (+) للصق رابط عقدة الكويت (vless://) أو استيراد ملف (.conf / .json) أو مسح كود QR أو إضافة اشتراك."
                                    } else {
                                        "Tap (+) to paste your Kuwait Home Node link (vless://), import (.conf / .json), scan QR, or add a Subscription URL."
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Button(
                                    onClick = { showAddDialog = true },
                                    colors = ButtonDefaults.buttonColors(containerColor = AppPrimary),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(if (isArabic) "إضافة سيرفر الآن" else "Add Server Now", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                } else {
                    items(visibleProfiles, key = { it.id }) { profile ->
                        val isSelected = profile.id == selectedProfileId
                        val isActive = profile.id == activeProfileId
                        val pingColor = when {
                            profile.pingMs == null -> AppTextSecondary
                            profile.pingMs < 150 -> AppPrimary
                            profile.pingMs < 350 -> AppWarning
                            else -> AppDanger
                        }
                        Surface(
                            onClick = { onSelectAndConnect(profile) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isActive) AppPrimary.copy(alpha = 0.14f) else AppSurface,
                            border = BorderStroke(
                                1.5.dp,
                                when {
                                    isActive -> AppPrimary
                                    isSelected -> AppSecondary
                                    else -> AppBorder
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(profile.countryFlag, fontSize = 26.sp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = profile.name,
                                        color = AppTextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = AppSecondary.copy(alpha = 0.18f)
                                        ) {
                                            Text(
                                                text = profile.protocol.badge,
                                                color = AppSecondary,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = "${profile.serverHost}:${profile.serverPort}",
                                            color = AppTextSecondary,
                                            fontSize = 11.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = profile.pingMs?.let { "${it}ms" } ?: "—",
                                        color = pingColor,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp
                                    )
                                    Row {
                                        IconButton(onClick = { onSelectAndConnect(profile) }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Rounded.PlayArrow, null, tint = AppPrimary, modifier = Modifier.size(20.dp))
                                        }
                                        IconButton(onClick = { onDeleteProfile(profile.id) }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Rounded.Delete, null, tint = AppTextSecondary, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = AppPrimary,
            contentColor = Color(0xFF042F1E),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add Server")
        }
    }

    // Add Server Modal
    if (showAddDialog) {
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = AppSurface,
            title = { Text(if (isArabic) "إضافة سيرفر Sing-box" else "Add Sing-box Server", color = AppTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pasteInput,
                        onValueChange = { pasteInput = it },
                        placeholder = { Text("vless:// | trojan:// | hy2:// | wg:// | https://sub...", fontSize = 11.sp) },
                        maxLines = 4,
                        shape = RoundedCornerShape(10.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = AppPrimary, unfocusedBorderColor = AppBorder),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val clip = clipboard.getText()?.text.orEmpty()
                                if (clip.isNotBlank()) pasteInput = clip
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isArabic) "لصق من الحافظة" else "Paste Clipboard", fontSize = 11.sp)
                        }
                        Button(
                            onClick = {
                                if (pasteInput.isNotBlank()) {
                                    onImportRawText(pasteInput, "Manual")
                                    pasteInput = ""
                                    showAddDialog = false
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = AppPrimary),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (isArabic) "استيراد" else "Import", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                showAddDialog = false
                                onImportFile()
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(".conf / .json", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                showAddDialog = false
                                showSubDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Link, null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isArabic) "رابط اشتراك" else "Sub URL", fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text(if (isArabic) "إغلاق" else "Close", color = AppTextSecondary)
                }
            }
        )
    }

    // Add Subscription Dialog
    if (showSubDialog) {
        AlertDialog(
            onDismissRequest = { showSubDialog = false },
            containerColor = AppSurface,
            title = { Text(if (isArabic) "إضافة رابط اشتراك" else "Add Subscription URL", color = AppTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = subName,
                        onValueChange = { subName = it },
                        label = { Text(if (isArabic) "اسم الاشتراك" else "Subscription Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = subUrl,
                        onValueChange = { subUrl = it },
                        label = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddSubscription(subName, subUrl)
                        subName = ""
                        subUrl = ""
                        showSubDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppPrimary)
                ) {
                    Text(if (isArabic) "جلب وحفظ" else "Fetch & Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubDialog = false }) {
                    Text(if (isArabic) "إلغاء" else "Cancel", color = AppTextSecondary)
                }
            }
        )
    }
}
