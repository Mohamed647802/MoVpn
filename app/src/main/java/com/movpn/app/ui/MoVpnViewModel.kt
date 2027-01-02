package com.movpn.app.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.net.VpnService
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.movpn.app.core.AppLanguage
import com.movpn.app.core.DnsPreset
import com.movpn.app.core.EngineType
import com.movpn.app.core.MoVpnPersistedState
import com.movpn.app.core.SplitTunnelMode
import com.movpn.app.core.SubscriptionSource
import com.movpn.app.core.VpnConnectionState
import com.movpn.app.core.VpnProfile
import com.movpn.app.data.MoVpnStore
import com.movpn.app.engine.NetworkTools
import com.movpn.app.engine.VpnRuntimeBus
import com.movpn.app.engine.host.KuwaitHostService
import com.movpn.app.engine.openvpn.OpenVpnProfileParser
import com.movpn.app.engine.openvpn.OpenVpnService
import com.movpn.app.engine.singbox.SingBoxParser
import com.movpn.app.engine.singbox.SingBoxVpnService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class InstalledAppItem(
    val packageName: String,
    val label: String,
    val isSystem: Boolean
)

class MoVpnViewModel(app: Application) : AndroidViewModel(app) {

    val store = MoVpnStore(app.applicationContext)
    val persistedState: StateFlow<MoVpnPersistedState> = store.state

    val connectionState = VpnRuntimeBus.connectionState
    val activeProfile = VpnRuntimeBus.activeProfile
    val activeEngine = VpnRuntimeBus.activeEngine
    val trafficStats = VpnRuntimeBus.trafficStats
    val ipCheck = VpnRuntimeBus.ipCheck
    val errorMessage = VpnRuntimeBus.errorMessage
    val logs = VpnRuntimeBus.logs
    val hostState = VpnRuntimeBus.hostState

    private val _isCheckingIp = MutableStateFlow(false)
    val isCheckingIp: StateFlow<Boolean> = _isCheckingIp.asStateFlow()

    private val _isTestingPings = MutableStateFlow(false)
    val isTestingPings: StateFlow<Boolean> = _isTestingPings.asStateFlow()

    private val _isSyncingSub = MutableStateFlow(false)
    val isSyncingSub: StateFlow<Boolean> = _isSyncingSub.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppItem>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppItem>> = _installedApps.asStateFlow()

    private val _toastFlow = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastFlow: SharedFlow<String> = _toastFlow.asSharedFlow()

    private var pendingProfileToConnect: VpnProfile? = null

    private fun isAr(): Boolean = persistedState.value.settings.language == AppLanguage.AR

    fun emitToast(msg: String) {
        _toastFlow.tryEmit(msg)
    }

    fun getSelectedProfile(): VpnProfile? {
        val st = persistedState.value
        return store.findProfileById(st.settings.selectedProfileId)
            ?: st.singBoxProfiles.firstOrNull()
            ?: st.openVpnProfiles.firstOrNull()
    }

    fun selectProfile(profile: VpnProfile) {
        store.updateSettings { it.copy(selectedProfileId = profile.id) }
    }

    fun requestConnect(profile: VpnProfile? = getSelectedProfile(), onNeedVpnPermission: (Intent) -> Unit) {
        if (profile == null) {
            emitToast(if (isAr()) "أضف سيرفر أولاً من تبويب Sing-box أو OpenVPN" else "Add a server first from Sing-box or OpenVPN tab")
            return
        }
        store.updateSettings { it.copy(selectedProfileId = profile.id) }
        val prep = VpnService.prepare(getApplication())
        if (prep != null) {
            pendingProfileToConnect = profile
            onNeedVpnPermission(prep)
        } else {
            startEngineForProfile(profile)
        }
    }

    fun onVpnPermissionResult(granted: Boolean) {
        val target = pendingProfileToConnect
        pendingProfileToConnect = null
        if (granted && target != null) {
            startEngineForProfile(target)
        } else if (!granted) {
            emitToast(if (isAr()) "يجب الموافقة على إذن VPN للاتصال" else "VPN permission is required to connect")
        }
    }

    private fun startEngineForProfile(profile: VpnProfile) {
        val ctx = getApplication<Application>()
        // Ensure the other isolated engine is stopped cleanly first
        if (profile.engineType == EngineType.SING_BOX) {
            ctx.startService(Intent(ctx, OpenVpnService::class.java).apply { action = OpenVpnService.ACTION_STOP })
            val i = Intent(ctx, SingBoxVpnService::class.java).apply {
                action = SingBoxVpnService.ACTION_START
                putExtra(SingBoxVpnService.EXTRA_PROFILE_ID, profile.id)
            }
            ctx.startForegroundService(i)
        } else {
            ctx.startService(Intent(ctx, SingBoxVpnService::class.java).apply { action = SingBoxVpnService.ACTION_STOP })
            val i = Intent(ctx, OpenVpnService::class.java).apply {
                action = OpenVpnService.ACTION_START
                putExtra(OpenVpnService.EXTRA_PROFILE_ID, profile.id)
            }
            ctx.startForegroundService(i)
        }
    }

    fun disconnect() {
        val ctx = getApplication<Application>()
        ctx.startService(Intent(ctx, SingBoxVpnService::class.java).apply { action = SingBoxVpnService.ACTION_STOP })
        ctx.startService(Intent(ctx, OpenVpnService::class.java).apply { action = OpenVpnService.ACTION_STOP })
        VpnRuntimeBus.setState(VpnConnectionState.DISCONNECTED)
    }

    fun checkRealIpNow() {
        if (_isCheckingIp.value) return
        viewModelScope.launch {
            _isCheckingIp.value = true
            val viaSingBox = connectionState.value == VpnConnectionState.CONNECTED && activeEngine.value == EngineType.SING_BOX
            val res = NetworkTools.checkRealIp(useLocalSingBoxProxy = viaSingBox)
            if (res != null) {
                VpnRuntimeBus.updateIpCheck(res)
                emitToast("${res.ip} • ${res.country}")
            } else {
                emitToast(if (isAr()) "تعذر فحص الـ IP حالياً" else "Could not verify IP right now")
            }
            _isCheckingIp.value = false
        }
    }

    fun testAllPings(engineFilter: EngineType? = null) {
        if (_isTestingPings.value) return
        viewModelScope.launch {
            _isTestingPings.value = true
            val st = persistedState.value
            val targets = when (engineFilter) {
                EngineType.SING_BOX -> st.singBoxProfiles
                EngineType.OPENVPN -> st.openVpnProfiles
                null -> st.singBoxProfiles + st.openVpnProfiles
            }
            val map = mutableMapOf<String, Int?>()
            coroutineScope {
                targets.map { p ->
                    async(Dispatchers.IO) {
                        val ms = NetworkTools.tcpPing(p.serverHost, p.serverPort)
                        p.id to ms
                    }
                }.awaitAll().forEach { (id, ms) -> map[id] = ms }
            }
            store.updatePings(map)
            emitToast(if (isAr()) "تم فحص البينج لـ ${targets.size} سيرفر ✅" else "Tested Ping for ${targets.size} servers ✅")
            _isTestingPings.value = false
        }
    }

    fun connectFastest(countryCode: String? = null, onNeedVpnPermission: (Intent) -> Unit) {
        viewModelScope.launch {
            val pool = persistedState.value.singBoxProfiles.filter {
                countryCode == null || it.countryCode.equals(countryCode, ignoreCase = true)
            }
            if (pool.isEmpty()) {
                emitToast(if (isAr()) "لا توجد سيرفرات متاحة لهذه الدولة" else "No servers found for this country")
                return@launch
            }
            _isTestingPings.value = true
            val results = coroutineScope {
                pool.map { p ->
                    async(Dispatchers.IO) { p to NetworkTools.tcpPing(p.serverHost, p.serverPort) }
                }.awaitAll()
            }
            store.updatePings(results.associate { it.first.id to it.second })
            _isTestingPings.value = false

            val fastest = results.filter { it.second != null }.minByOrNull { it.second!! }?.first ?: pool.first()
            emitToast(if (isAr()) "أسرع سيرفر: ${fastest.name}" else "Fastest: ${fastest.name}")
            requestConnect(fastest, onNeedVpnPermission)
        }
    }

    fun importSingBoxText(raw: String, sourceLabel: String = "") {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return
        // Check if user pasted an http(s) subscription URL
        if ((trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) && !trimmed.contains("\n")) {
            addAndRefreshSubscription(name = sourceLabel.ifBlank { "Subscription" }, url = trimmed)
            return
        }
        val parsed = SingBoxParser.parseSubscriptionOrText(trimmed)
        if (parsed.isEmpty()) {
            emitToast(if (isAr()) "الرابط أو الملف غير مدعوم في Sing-box" else "Unsupported Sing-box link or config")
            return
        }
        val added = store.addOrUpdateSingBoxProfiles(parsed)
        emitToast(if (isAr()) "تمت إضافة $added سيرفر Sing-box بنجاح ✅" else "Imported $added Sing-box server(s) ✅")
    }

    fun importOpenVpnFile(rawText: String, fileName: String) {
        val parsed = OpenVpnProfileParser.parseOvpn(rawText, fileName)
        if (parsed == null) {
            emitToast(if (isAr()) "ملف .ovpn غير صالح (لم يتم العثور على remote)" else "Invalid .ovpn file (missing remote)")
            return
        }
        val added = store.addOrUpdateOpenVpnProfiles(listOf(parsed))
        emitToast(
            if (added > 0) {
                if (isAr()) "تم استيراد ملف OpenVPN: ${parsed.name} ✅" else "Imported OpenVPN: ${parsed.name} ✅"
            } else {
                if (isAr()) "ملف OpenVPN موجود بالفعل" else "OpenVPN profile already exists"
            }
        )
    }

    fun updateOpenVpnCredentials(profile: VpnProfile, username: String, password: String) {
        store.updateProfile(profile.copy(ovpnUsername = username.trim(), ovpnPassword = password))
        emitToast(if (isAr()) "تم حفظ بيانات الدخول لـ OpenVPN ✅" else "Saved OpenVPN credentials ✅")
    }

    fun addAndRefreshSubscription(name: String, url: String) {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
            emitToast(if (isAr()) "أدخل رابط اشتراك يبدأ بـ https://" else "Enter a valid https:// subscription URL")
            return
        }
        viewModelScope.launch {
            _isSyncingSub.value = true
            val res = NetworkTools.fetchUrlText(cleanUrl)
            res.onSuccess { body ->
                val existing = persistedState.value.subscriptions.firstOrNull { it.url == cleanUrl }
                val subId = existing?.id ?: UUID.randomUUID().toString()
                val profiles = SingBoxParser.parseSubscriptionOrText(body, subscriptionId = subId)
                if (profiles.isEmpty()) {
                    emitToast(if (isAr()) "الاشتراك لا يحتوي على سيرفرات صالحة" else "No valid servers in subscription")
                } else {
                    store.addOrUpdateSingBoxProfiles(profiles, replaceSubId = subId)
                    store.saveSubscription(
                        SubscriptionSource(
                            id = subId,
                            name = name.ifBlank { existing?.name ?: "Subscription" },
                            url = cleanUrl,
                            lastUpdatedMillis = System.currentTimeMillis(),
                            profileCount = profiles.size
                        )
                    )
                    emitToast(if (isAr()) "تم تحديث الاشتراك (${profiles.size} سيرفر) ✅" else "Subscription synced (${profiles.size} servers) ✅")
                }
            }.onFailure { err ->
                emitToast(if (isAr()) "فشل جلب الاشتراك: ${err.message}" else "Subscription failed: ${err.message}")
            }
            _isSyncingSub.value = false
        }
    }

    fun refreshAllSubscriptions() {
        val subs = persistedState.value.subscriptions
        if (subs.isEmpty()) {
            emitToast(if (isAr()) "لا توجد روابط اشتراك محفوظة" else "No saved subscriptions")
            return
        }
        viewModelScope.launch {
            subs.forEach { s -> addAndRefreshSubscription(s.name, s.url) }
        }
    }

    fun decodeQrFromGallery(uri: Uri) {
        viewModelScope.launch {
            val decoded = NetworkTools.decodeQrFromGalleryUri(getApplication(), uri)
            if (decoded.isNullOrBlank()) {
                emitToast(if (isAr()) "لم يتم العثور على كود QR واضح في الصورة" else "No readable QR code found in image")
            } else {
                importSingBoxText(decoded, "QR Import")
            }
        }
    }

    // Kuwait Home Node (Android Host Mode) Controls
    fun startKuwaitHostNode() {
        val ctx = getApplication<Application>()
        val activeUuid = store.state.value.settings.hostSavedUuid
        val i = Intent(ctx, KuwaitHostService::class.java).apply {
            action = KuwaitHostService.ACTION_START
            putExtra(KuwaitHostService.EXTRA_UUID, activeUuid)
        }
        ctx.startForegroundService(i)
    }

    fun stopKuwaitHostNode() {
        val ctx = getApplication<Application>()
        ctx.startService(Intent(ctx, KuwaitHostService::class.java).apply { action = KuwaitHostService.ACTION_STOP })
    }

    fun regenerateHostUuid() {
        val newUuid = UUID.randomUUID().toString()
        store.updateSettings { it.copy(hostSavedUuid = newUuid) }
        emitToast(if (isAr()) "تم توليد مفتاح UUID جديد (أعد تشغيل الاستضافة لتطبيقه)" else "New UUID generated (restart Host Mode to apply)")
    }

    // Settings Controls
    fun setLanguage(lang: AppLanguage) = store.updateSettings { it.copy(language = lang) }
    fun setDnsPreset(preset: DnsPreset) = store.updateSettings { it.copy(dnsPreset = preset) }
    fun setCustomDnsIp(ip: String) = store.updateSettings { it.copy(customDnsIp = ip.trim()) }
    fun setNextDnsId(id: String) = store.updateSettings { it.copy(nextDnsId = id.trim()) }
    fun setBypassLan(enabled: Boolean) = store.updateSettings { it.copy(bypassLan = enabled) }
    fun setAutoCheckIp(enabled: Boolean) = store.updateSettings { it.copy(autoCheckIpOnConnect = enabled) }
    fun setSplitTunnelMode(mode: SplitTunnelMode) = store.updateSettings { it.copy(splitTunnelMode = mode) }

    fun toggleSplitApp(pkg: String) {
        store.updateSettings { cur ->
            val exists = cur.selectedAppPackages.contains(pkg)
            val next = if (exists) cur.selectedAppPackages - pkg else cur.selectedAppPackages + pkg
            cur.copy(selectedAppPackages = next)
        }
    }

    fun loadInstalledApps() {
        if (_installedApps.value.isNotEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val pm = getApplication<Application>().packageManager
            val myPkg = getApplication<Application>().packageName
            val list = runCatching {
                pm.getInstalledApplications(0)
                    .filter { it.packageName != myPkg }
                    .map { info ->
                        val isSys = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
                        InstalledAppItem(
                            packageName = info.packageName,
                            label = pm.getApplicationLabel(info).toString(),
                            isSystem = isSys
                        )
                    }
                    .sortedWith(compareBy<InstalledAppItem> { it.isSystem }.thenBy { it.label.lowercase() })
            }.getOrDefault(emptyList())
            withContext(Dispatchers.Main) {
                _installedApps.value = list
            }
        }
    }

    fun openAndroidKillSwitchSettings() {
        val ctx = getApplication<Application>()
        runCatching {
            val intent = Intent(Settings.ACTION_VPN_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        }.onFailure {
            emitToast(if (isAr()) "افتح الإعدادات > الشبكة > VPN لتفعيل Kill Switch" else "Open Settings > Network > VPN for Kill Switch")
        }
    }

    fun mergeBackupFiles(rawFiles: List<String>) {
        val (sb, ov, subs) = store.mergeBackupBundles(rawFiles)
        emitToast(
            if (isAr()) "تم الدمج: +$sb Sing-box • +$ov OpenVPN • +$subs اشتراك ✅"
            else "Merged: +$sb Sing-box • +$ov OpenVPN • +$subs Subs ✅"
        )
    }
}
