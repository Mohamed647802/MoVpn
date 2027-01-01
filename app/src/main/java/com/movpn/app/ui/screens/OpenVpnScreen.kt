package com.movpn.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.movpn.app.core.VpnProfile
import com.movpn.app.ui.theme.AppBg
import com.movpn.app.ui.theme.AppBorder
import com.movpn.app.ui.theme.AppPrimary
import com.movpn.app.ui.theme.AppSecondary
import com.movpn.app.ui.theme.AppSurface
import com.movpn.app.ui.theme.AppSurfaceElevated
import com.movpn.app.ui.theme.AppTextPrimary
import com.movpn.app.ui.theme.AppTextSecondary
import com.movpn.app.ui.theme.AppWarning

@Composable
fun OpenVpnScreen(
    isArabic: Boolean,
    profiles: List<VpnProfile>,
    activeProfileId: String?,
    onImportOvpnFile: () -> Unit,
    onConnectProfile: (VpnProfile) -> Unit,
    onUpdateCredentials: (VpnProfile, String, String) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onTestPings: () -> Unit
) {
    var editingCredsProfile by remember { mutableStateOf<VpnProfile?>(null) }
    var userDraft by remember { mutableStateOf("") }
    var passDraft by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
    ) {
        Surface(color = AppSurface, border = BorderStroke(1.dp, AppBorder)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isArabic) "قسم OpenVPN المنفصل" else "OpenVPN (Isolated Module)",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (isArabic) "ملفات .ovpn مستقلة تماماً عن محرك Sing-box" else "Standalone .ovpn profiles decoupled from Sing-box",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppWarning
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onTestPings) {
                        Icon(Icons.Rounded.Speed, contentDescription = "Ping", tint = AppWarning)
                    }
                    Button(
                        onClick = onImportOvpnFile,
                        colors = ButtonDefaults.buttonColors(containerColor = AppWarning),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(".ovpn", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (profiles.isEmpty()) {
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
                            Icon(Icons.Rounded.VpnKey, null, tint = AppWarning, modifier = Modifier.size(44.dp))
                            Text(
                                text = if (isArabic) "لا توجد ملفات OpenVPN (.ovpn)" else "No OpenVPN (.ovpn) Profiles",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = if (isArabic) {
                                    "هذا القسم معزول تماماً لملفات .ovpn الخاصة بك (مثل Proton VPN أو سيرفرك الخاص) مع حفظ اسم المستخدم وكلمة المرور."
                                } else {
                                    "Dedicated isolated section for your .ovpn files with optional username/password credentials."
                                },
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = onImportOvpnFile,
                                colors = ButtonDefaults.buttonColors(containerColor = AppWarning),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (isArabic) "استيراد ملف .ovpn" else "Import .ovpn File", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                items(profiles, key = { it.id }) { profile ->
                    val isActive = profile.id == activeProfileId
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isActive) AppWarning.copy(alpha = 0.14f) else AppSurface,
                        border = BorderStroke(1.dp, if (isActive) AppWarning else AppBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(12.dp)
                        ) {
                            Text(profile.countryFlag, fontSize = 26.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(profile.name, color = AppTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = "${profile.serverHost}:${profile.serverPort} • ${profile.ovpnProto} • ${profile.ovpnCipher}",
                                    color = AppTextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (profile.ovpnUsername.isNotBlank()) {
                                    Text("User: ${profile.ovpnUsername}", color = AppSecondary, fontSize = 10.sp)
                                }
                            }
                            Row {
                                IconButton(
                                    onClick = {
                                        editingCredsProfile = profile
                                        userDraft = profile.ovpnUsername
                                        passDraft = profile.ovpnPassword
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, null, tint = AppSecondary, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onConnectProfile(profile) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.PlayArrow, null, tint = AppPrimary, modifier = Modifier.size(22.dp))
                                }
                                IconButton(onClick = { onDeleteProfile(profile.id) }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Rounded.Delete, null, tint = AppTextSecondary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editingCredsProfile?.let { prof ->
        AlertDialog(
            onDismissRequest = { editingCredsProfile = null },
            containerColor = AppSurface,
            title = { Text(if (isArabic) "بيانات دخول OpenVPN" else "OpenVPN Credentials", color = AppTextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = userDraft,
                        onValueChange = { userDraft = it },
                        label = { Text(if (isArabic) "اسم المستخدم" else "Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passDraft,
                        onValueChange = { passDraft = it },
                        label = { Text(if (isArabic) "كلمة المرور" else "Password") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateCredentials(prof, userDraft, passDraft)
                        editingCredsProfile = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AppPrimary)
                ) {
                    Text(if (isArabic) "حفظ" else "Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingCredsProfile = null }) {
                    Text(if (isArabic) "إلغاء" else "Cancel", color = AppTextSecondary)
                }
            }
        )
    }
}
