package com.movpn.app

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.movpn.app.core.AppLanguage
import com.movpn.app.core.EngineType
import com.movpn.app.core.VpnConnectionState
import com.movpn.app.engine.VpnRuntimeBus
import com.movpn.app.ui.MoVpnViewModel
import com.movpn.app.ui.screens.HomeDashboardScreen
import com.movpn.app.ui.screens.HostModeScreen
import com.movpn.app.ui.screens.OpenVpnScreen
import com.movpn.app.ui.screens.SettingsScreen
import com.movpn.app.ui.screens.SingBoxScreen
import com.movpn.app.ui.screens.SplitTunnelScreen
import com.movpn.app.ui.theme.AppBg
import com.movpn.app.ui.theme.AppPrimary
import com.movpn.app.ui.theme.AppSurface
import com.movpn.app.ui.theme.AppTextSecondary
import com.movpn.app.ui.theme.AppWarning
import com.movpn.app.ui.theme.MoVpnTheme

private enum class MainTab { HOME, SINGBOX, OPENVPN, SETTINGS }
private enum class SubRoute { HOST_MODE, SPLIT_TUNNEL }

class MainActivity : ComponentActivity() {

    private val viewModel: MoVpnViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()

        setContent {
            MoVpnTheme {
                MoVpnAppRoot(viewModel = viewModel)
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
            }
        }
    }
}

@Composable
private fun MoVpnAppRoot(viewModel: MoVpnViewModel) {
    val context = LocalContext.current
    val persisted by viewModel.persistedState.collectAsState()
    val connState by viewModel.connectionState.collectAsState()
    val activeProfile by viewModel.activeProfile.collectAsState()
    val trafficStats by viewModel.trafficStats.collectAsState()
    val ipCheck by viewModel.ipCheck.collectAsState()
    val errorMsg by viewModel.errorMessage.collectAsState()
    val logs by viewModel.logs.collectAsState()
    val hostState by viewModel.hostState.collectAsState()
    val isCheckingIp by viewModel.isCheckingIp.collectAsState()
    val isTestingPings by viewModel.isTestingPings.collectAsState()
    val isSyncingSub by viewModel.isSyncingSub.collectAsState()
    val installedApps by viewModel.installedApps.collectAsState()

    val isArabic = persisted.settings.language == AppLanguage.AR

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    val subStack = remember { mutableStateListOf<SubRoute>() }

    // Hierarchical step-by-step Back Navigation
    BackHandler(enabled = subStack.isNotEmpty() || currentTab != MainTab.HOME) {
        if (subStack.isNotEmpty()) {
            subStack.removeAt(subStack.lastIndex)
        } else if (currentTab != MainTab.HOME) {
            currentTab = MainTab.HOME
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastFlow.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    // Launchers
    val vpnPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        viewModel.onVpnPermissionResult(res.resultCode == Activity.RESULT_OK)
    }

    val singBoxFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                viewModel.importSingBoxText(text, "File Import")
            }.onFailure {
                viewModel.emitToast(if (isArabic) "تعذر قراءة الملف" else "Failed to read file")
            }
        }
    }

    val ovpnFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                var fileName = "profile.ovpn"
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && c.moveToFirst()) fileName = c.getString(idx) ?: fileName
                }
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                viewModel.importOpenVpnFile(text, fileName)
            }.onFailure {
                viewModel.emitToast(if (isArabic) "تعذر قراءة ملف .ovpn" else "Failed to read .ovpn file")
            }
        }
    }

    val qrCameraLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val content = result.contents
        if (!content.isNullOrBlank()) {
            viewModel.importSingBoxText(content, "QR Camera")
        }
    }

    val qrGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.decodeQrFromGallery(uri)
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.store.exportBackupJson().toByteArray(Charsets.UTF_8))
                }
                viewModel.emitToast(if (isArabic) "تم تصدير النسخة الاحتياطية بنجاح ✅" else "Backup exported ✅")
            }.onFailure {
                viewModel.emitToast(if (isArabic) "تعذر حفظ النسخة الاحتياطية" else "Failed to save backup")
            }
        }
    }

    val exportLogsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            runCatching {
                val content = VpnRuntimeBus.logs.value.joinToString("\n").ifBlank { "No logs yet." }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
                viewModel.emitToast(if (isArabic) "تم حفظ ملف السجل بنجاح ✅" else "Logs saved to file ✅")
            }.onFailure {
                viewModel.emitToast(if (isArabic) "تعذر حفظ ملف السجل" else "Failed to save logs")
            }
        }
    }

    // Multi-File Restore & Merge Launcher
    val importMultiBackupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            runCatching {
                val contents = uris.mapNotNull { u ->
                    context.contentResolver.openInputStream(u)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                }
                viewModel.mergeBackupFiles(contents)
            }.onFailure {
                viewModel.emitToast(if (isArabic) "تعذر استيراد ملفات النسخ الاحتياطي" else "Failed to import backup files")
            }
        }
    }

    val layoutDir = if (isArabic) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
        val topSub = subStack.lastOrNull()
        if (topSub != null) {
            when (topSub) {
                SubRoute.HOST_MODE -> HostModeScreen(
                    isArabic = isArabic,
                    hostState = hostState,
                    savedUuid = persisted.settings.hostSavedUuid,
                    onBack = { subStack.removeAt(subStack.lastIndex) },
                    onStartHost = viewModel::startKuwaitHostNode,
                    onStopHost = viewModel::stopKuwaitHostNode,
                    onRegenerateUuid = viewModel::regenerateHostUuid,
                    onExportLogs = { exportLogsLauncher.launch("MoVpn_Logs_v1.0.8.txt") },
                    onToast = viewModel::emitToast
                )
                SubRoute.SPLIT_TUNNEL -> SplitTunnelScreen(
                    isArabic = isArabic,
                    mode = persisted.settings.splitTunnelMode,
                    selectedPackages = persisted.settings.selectedAppPackages,
                    apps = installedApps,
                    onLoadApps = viewModel::loadInstalledApps,
                    onSetMode = viewModel::setSplitTunnelMode,
                    onToggleApp = viewModel::toggleSplitApp,
                    onBack = { subStack.removeAt(subStack.lastIndex) }
                )
            }
        } else {
            Scaffold(
                containerColor = AppBg,
                bottomBar = {
                    NavigationBar(containerColor = AppSurface) {
                        NavigationBarItem(
                            selected = currentTab == MainTab.HOME,
                            onClick = { currentTab = MainTab.HOME },
                            icon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
                            label = { Text(if (isArabic) "الرئيسية" else "Home", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = AppPrimary, selectedTextColor = AppPrimary, unselectedIconColor = AppTextSecondary, unselectedTextColor = AppTextSecondary)
                        )
                        NavigationBarItem(
                            selected = currentTab == MainTab.SINGBOX,
                            onClick = { currentTab = MainTab.SINGBOX },
                            icon = { Icon(Icons.Rounded.Public, contentDescription = null) },
                            label = { Text("Sing-box", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = AppPrimary, selectedTextColor = AppPrimary, unselectedIconColor = AppTextSecondary, unselectedTextColor = AppTextSecondary)
                        )
                        NavigationBarItem(
                            selected = currentTab == MainTab.OPENVPN,
                            onClick = { currentTab = MainTab.OPENVPN },
                            icon = { Icon(Icons.Rounded.VpnKey, contentDescription = null) },
                            label = { Text("OpenVPN", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = AppWarning, selectedTextColor = AppWarning, unselectedIconColor = AppTextSecondary, unselectedTextColor = AppTextSecondary)
                        )
                        NavigationBarItem(
                            selected = currentTab == MainTab.SETTINGS,
                            onClick = { currentTab = MainTab.SETTINGS },
                            icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                            label = { Text(if (isArabic) "الإعدادات" else "Settings", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = AppPrimary, selectedTextColor = AppPrimary, unselectedIconColor = AppTextSecondary, unselectedTextColor = AppTextSecondary)
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (currentTab) {
                        MainTab.HOME -> HomeDashboardScreen(
                            isArabic = isArabic,
                            connectionState = connState,
                            selectedProfile = viewModel.getSelectedProfile(),
                            activeProfile = activeProfile,
                            trafficStats = trafficStats,
                            ipCheck = ipCheck,
                            isCheckingIp = isCheckingIp,
                            errorMessage = errorMsg,
                            onToggleConnect = {
                                if (connState == VpnConnectionState.CONNECTED || connState == VpnConnectionState.CONNECTING) {
                                    viewModel.disconnect()
                                } else {
                                    viewModel.requestConnect { prep -> vpnPermLauncher.launch(prep) }
                                }
                            },
                            onCheckIp = viewModel::checkRealIpNow,
                            onConnectFastestKuwait = {
                                viewModel.connectFastest("KW") { prep -> vpnPermLauncher.launch(prep) }
                            },
                            onOpenHostMode = { subStack.add(SubRoute.HOST_MODE) },
                            onOpenKillSwitch = viewModel::openAndroidKillSwitchSettings,
                            onOpenServers = { currentTab = MainTab.SINGBOX }
                        )

                        MainTab.SINGBOX -> SingBoxScreen(
                            isArabic = isArabic,
                            profiles = persisted.singBoxProfiles,
                            subscriptions = persisted.subscriptions,
                            selectedProfileId = persisted.settings.selectedProfileId,
                            activeProfileId = activeProfile?.id,
                            isTestingPings = isTestingPings,
                            isSyncingSub = isSyncingSub,
                            onSelectAndConnect = { prof ->
                                viewModel.requestConnect(prof) { prep -> vpnPermLauncher.launch(prep) }
                                currentTab = MainTab.HOME
                            },
                            onDeleteProfile = { viewModel.store.deleteProfile(it) },
                            onTestAllPings = { viewModel.testAllPings(EngineType.SING_BOX) },
                            onConnectFastest = { cc ->
                                viewModel.connectFastest(cc) { prep -> vpnPermLauncher.launch(prep) }
                            },
                            onImportRawText = viewModel::importSingBoxText,
                            onImportFile = { singBoxFileLauncher.launch(arrayOf("*/*")) },
                            onScanQrCamera = {
                                val opts = ScanOptions().apply {
                                    setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                    setPrompt(if (isArabic) "امسح كود QR الخاص بـ MoVpn" else "Scan MoVpn QR Code")
                                    setBeepEnabled(false)
                                    setOrientationLocked(false)
                                }
                                qrCameraLauncher.launch(opts)
                            },
                            onScanQrGallery = { qrGalleryLauncher.launch("image/*") },
                            onAddSubscription = viewModel::addAndRefreshSubscription,
                            onRefreshSubscriptions = viewModel::refreshAllSubscriptions,
                            onDeleteSubscription = { viewModel.store.deleteSubscription(it) }
                        )

                        MainTab.OPENVPN -> OpenVpnScreen(
                            isArabic = isArabic,
                            profiles = persisted.openVpnProfiles,
                            activeProfileId = activeProfile?.id,
                            onImportOvpnFile = { ovpnFileLauncher.launch(arrayOf("*/*")) },
                            onConnectProfile = { prof ->
                                viewModel.requestConnect(prof) { prep -> vpnPermLauncher.launch(prep) }
                                currentTab = MainTab.HOME
                            },
                            onUpdateCredentials = viewModel::updateOpenVpnCredentials,
                            onDeleteProfile = { viewModel.store.deleteProfile(it) },
                            onTestPings = { viewModel.testAllPings(EngineType.OPENVPN) }
                        )

                        MainTab.SETTINGS -> SettingsScreen(
                            settings = persisted.settings,
                            logs = logs,
                            onSetLanguage = viewModel::setLanguage,
                            onSetDnsPreset = viewModel::setDnsPreset,
                            onSetCustomDnsIp = viewModel::setCustomDnsIp,
                            onSetNextDnsId = viewModel::setNextDnsId,
                            onSetBypassLan = viewModel::setBypassLan,
                            onSetAutoCheckIp = viewModel::setAutoCheckIp,
                            onOpenHostMode = { subStack.add(SubRoute.HOST_MODE) },
                            onOpenSplitTunneling = { subStack.add(SubRoute.SPLIT_TUNNEL) },
                            onOpenKillSwitch = viewModel::openAndroidKillSwitchSettings,
                            onExportBackup = { exportBackupLauncher.launch("MoVpn_Backup_v1.0.8.json") },
                            onImportMultiFileBackup = { importMultiBackupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                            onClearLogs = { VpnRuntimeBus.clearLogs() },
                            onExportLogs = { exportLogsLauncher.launch("MoVpn_Logs_v1.0.8.txt") }
                        )
                    }
                }
            }
        }
    }
}
