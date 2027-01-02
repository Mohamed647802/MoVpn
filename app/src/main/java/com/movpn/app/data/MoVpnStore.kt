package com.movpn.app.data

import android.content.Context
import com.movpn.app.core.MoVpnBackupBundle
import com.movpn.app.core.MoVpnPersistedState
import com.movpn.app.core.MoVpnSettings
import com.movpn.app.core.SubscriptionSource
import com.movpn.app.core.VpnProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

class MoVpnStore(context: Context) {
    private val file = File(context.filesDir, "movpn_state_v1.json")
    private val lock = Any()

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
        isLenient = true
    }

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<MoVpnPersistedState> = _state.asStateFlow()

    private fun loadInitial(): MoVpnPersistedState {
        var needsSave = false
        val loaded = runCatching {
            if (file.exists()) {
                val parsed = json.decodeFromString<MoVpnPersistedState>(file.readText(Charsets.UTF_8))
                if (parsed.settings.hostSavedUuid.isBlank()) {
                    needsSave = true
                    parsed.copy(settings = parsed.settings.copy(hostSavedUuid = UUID.randomUUID().toString()))
                } else parsed
            } else {
                needsSave = true
                MoVpnPersistedState(
                    settings = MoVpnSettings(hostSavedUuid = UUID.randomUUID().toString())
                )
            }
        }.getOrElse {
            needsSave = true
            MoVpnPersistedState(
                settings = MoVpnSettings(hostSavedUuid = UUID.randomUUID().toString())
            )
        }
        if (needsSave) {
            runCatching {
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(json.encodeToString(loaded), Charsets.UTF_8)
                tmp.renameTo(file)
            }
        }
        return loaded
    }

    private fun persist(next: MoVpnPersistedState) {
        synchronized(lock) {
            _state.value = next
            runCatching {
                val tmp = File(file.parentFile, "${file.name}.tmp")
                tmp.writeText(json.encodeToString(next), Charsets.UTF_8)
                tmp.renameTo(file)
            }
        }
    }

    fun updateSettings(transform: (MoVpnSettings) -> MoVpnSettings) {
        val cur = _state.value
        persist(cur.copy(settings = transform(cur.settings)))
    }

    fun addOrUpdateSingBoxProfiles(newProfiles: List<VpnProfile>, replaceSubId: String? = null): Int {
        val cur = _state.value
        val base = if (replaceSubId != null) {
            cur.singBoxProfiles.filterNot { it.subscriptionId == replaceSubId }
        } else {
            cur.singBoxProfiles
        }
        val existingKeys = base.map { it.rawUriOrConfig.trim() }.toMutableSet()
        val added = mutableListOf<VpnProfile>()
        for (p in newProfiles) {
            val key = p.rawUriOrConfig.trim()
            if (key.isNotBlank() && existingKeys.add(key)) {
                added += p
            }
        }
        val combined = sortProfilesKuwaitFirst(added + base)
        val selId = cur.settings.selectedProfileId ?: combined.firstOrNull()?.id
        persist(
            cur.copy(
                singBoxProfiles = combined,
                settings = cur.settings.copy(selectedProfileId = selId)
            )
        )
        return added.size
    }

    fun addOrUpdateOpenVpnProfiles(newProfiles: List<VpnProfile>): Int {
        val cur = _state.value
        val existingKeys = cur.openVpnProfiles.map { it.rawUriOrConfig.trim() }.toMutableSet()
        val added = mutableListOf<VpnProfile>()
        for (p in newProfiles) {
            val key = p.rawUriOrConfig.trim()
            if (key.isNotBlank() && existingKeys.add(key)) {
                added += p
            }
        }
        val combined = sortProfilesKuwaitFirst(added + cur.openVpnProfiles)
        val selId = cur.settings.selectedProfileId ?: combined.firstOrNull()?.id
        persist(
            cur.copy(
                openVpnProfiles = combined,
                settings = cur.settings.copy(selectedProfileId = selId)
            )
        )
        return added.size
    }

    fun updateProfile(updated: VpnProfile) {
        val cur = _state.value
        persist(
            cur.copy(
                singBoxProfiles = cur.singBoxProfiles.map { if (it.id == updated.id) updated else it },
                openVpnProfiles = cur.openVpnProfiles.map { if (it.id == updated.id) updated else it }
            )
        )
    }

    fun updatePings(pingMap: Map<String, Int?>) {
        val cur = _state.value
        persist(
            cur.copy(
                singBoxProfiles = cur.singBoxProfiles.map { p ->
                    if (pingMap.containsKey(p.id)) p.copy(pingMs = pingMap[p.id]) else p
                },
                openVpnProfiles = cur.openVpnProfiles.map { p ->
                    if (pingMap.containsKey(p.id)) p.copy(pingMs = pingMap[p.id]) else p
                }
            )
        )
    }

    fun deleteProfile(id: String) {
        val cur = _state.value
        val sb = cur.singBoxProfiles.filterNot { it.id == id }
        val ov = cur.openVpnProfiles.filterNot { it.id == id }
        val nextSel = if (cur.settings.selectedProfileId == id) {
            sb.firstOrNull()?.id ?: ov.firstOrNull()?.id
        } else cur.settings.selectedProfileId
        persist(
            cur.copy(
                singBoxProfiles = sb,
                openVpnProfiles = ov,
                settings = cur.settings.copy(selectedProfileId = nextSel)
            )
        )
    }

    fun saveSubscription(sub: SubscriptionSource) {
        val cur = _state.value
        val next = cur.subscriptions.filterNot { it.id == sub.id || it.url == sub.url } + sub
        persist(cur.copy(subscriptions = next))
    }

    fun deleteSubscription(subId: String) {
        val cur = _state.value
        persist(
            cur.copy(
                subscriptions = cur.subscriptions.filterNot { it.id == subId },
                singBoxProfiles = cur.singBoxProfiles.filterNot { it.subscriptionId == subId }
            )
        )
    }

    fun findProfileById(id: String?): VpnProfile? {
        if (id == null) return null
        val cur = _state.value
        return cur.singBoxProfiles.firstOrNull { it.id == id }
            ?: cur.openVpnProfiles.firstOrNull { it.id == id }
    }

    fun exportBackupJson(): String {
        val cur = _state.value
        val bundle = MoVpnBackupBundle(
            settings = cur.settings,
            singBoxProfiles = cur.singBoxProfiles,
            openVpnProfiles = cur.openVpnProfiles,
            subscriptions = cur.subscriptions
        )
        return json.encodeToString(bundle)
    }

    /** Multi-file backup merge without duplicates */
    fun mergeBackupBundles(rawJsonFiles: List<String>): Triple<Int, Int, Int> {
        var addedSb = 0
        var addedOv = 0
        var addedSubs = 0
        val cur = _state.value
        val sbList = cur.singBoxProfiles.toMutableList()
        val ovList = cur.openVpnProfiles.toMutableList()
        val subList = cur.subscriptions.toMutableList()
        val sbKeys = sbList.map { it.rawUriOrConfig.trim() }.toMutableSet()
        val ovKeys = ovList.map { it.rawUriOrConfig.trim() }.toMutableSet()
        val subUrls = subList.map { it.url.trim() }.toMutableSet()
        var mergedSettings = cur.settings

        for (raw in rawJsonFiles) {
            val bundle = runCatching { json.decodeFromString<MoVpnBackupBundle>(raw) }.getOrNull() ?: continue
            mergedSettings = bundle.settings.copy(
                hostSavedUuid = cur.settings.hostSavedUuid.ifBlank { bundle.settings.hostSavedUuid }
            )
            for (p in bundle.singBoxProfiles) {
                if (sbKeys.add(p.rawUriOrConfig.trim())) {
                    sbList += p
                    addedSb++
                }
            }
            for (p in bundle.openVpnProfiles) {
                if (ovKeys.add(p.rawUriOrConfig.trim())) {
                    ovList += p
                    addedOv++
                }
            }
            for (s in bundle.subscriptions) {
                if (subUrls.add(s.url.trim())) {
                    subList += s
                    addedSubs++
                }
            }
        }

        val sortedSb = sortProfilesKuwaitFirst(sbList)
        val sortedOv = sortProfilesKuwaitFirst(ovList)
        persist(
            cur.copy(
                settings = mergedSettings.copy(
                    selectedProfileId = cur.settings.selectedProfileId
                        ?: sortedSb.firstOrNull()?.id
                        ?: sortedOv.firstOrNull()?.id
                ),
                singBoxProfiles = sortedSb,
                openVpnProfiles = sortedOv,
                subscriptions = subList
            )
        )
        return Triple(addedSb, addedOv, addedSubs)
    }

    private fun sortProfilesKuwaitFirst(list: List<VpnProfile>): List<VpnProfile> {
        return list.sortedWith(
            compareBy<VpnProfile> { if (it.countryCode.equals("KW", ignoreCase = true)) 0 else 1 }
                .thenByDescending { it.createdAtMillis }
        )
    }
}
