package com.mi.autoclicker.data

import android.content.Context
import com.mi.autoclicker.model.ClickScript
import com.mi.autoclicker.model.GlobalSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

object ScriptRepository {
    private const val PREFS_NAME = "mi_autoclicker_prefs"
    private const val KEY_SCRIPTS = "saved_scripts_json"
    private const val KEY_DEFAULT_INTERVAL = "default_click_interval_ms"
    private const val KEY_DEFAULT_DURATION = "default_press_duration_ms"
    private const val KEY_DEFAULT_SWIPE_DURATION = "default_swipe_duration_ms"
    private const val KEY_RANDOM_OFFSET = "random_offset_px"
    private const val KEY_RANDOM_JITTER = "random_jitter_ms"
    private const val KEY_VOLUME_STOP = "volume_down_stop"
    private const val KEY_RECORD_PASSTHROUGH = "record_passthrough"

    private var initialized = false
    private lateinit var appContext: Context

    private val _scripts = MutableStateFlow<List<ClickScript>>(emptyList())
    val scripts: StateFlow<List<ClickScript>> = _scripts.asStateFlow()

    private val _settings = MutableStateFlow(GlobalSettings())
    val settings: StateFlow<GlobalSettings> = _settings.asStateFlow()

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        appContext = context.applicationContext
        loadSettings()
        loadScripts()
        initialized = true
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun loadSettings() {
        val p = prefs()
        _settings.value = GlobalSettings(
            defaultClickIntervalMs = p.getLong(KEY_DEFAULT_INTERVAL, 100L),
            defaultPressDurationMs = p.getLong(KEY_DEFAULT_DURATION, 45L),
            defaultSwipeDurationMs = p.getLong(KEY_DEFAULT_SWIPE_DURATION, 320L),
            randomOffsetPx = p.getInt(KEY_RANDOM_OFFSET, 4),
            randomJitterMs = p.getLong(KEY_RANDOM_JITTER, 20L),
            volumeDownEmergencyStop = p.getBoolean(KEY_VOLUME_STOP, true),
            autoPassThroughOnRecord = p.getBoolean(KEY_RECORD_PASSTHROUGH, true)
        )
    }

    fun updateSettings(newSettings: GlobalSettings) {
        _settings.value = newSettings
        prefs().edit()
            .putLong(KEY_DEFAULT_INTERVAL, newSettings.defaultClickIntervalMs.coerceIn(15L, 60_000L))
            .putLong(KEY_DEFAULT_DURATION, newSettings.defaultPressDurationMs.coerceIn(10L, 10_000L))
            .putLong(KEY_DEFAULT_SWIPE_DURATION, newSettings.defaultSwipeDurationMs.coerceIn(50L, 10_000L))
            .putInt(KEY_RANDOM_OFFSET, newSettings.randomOffsetPx.coerceIn(0, 50))
            .putLong(KEY_RANDOM_JITTER, newSettings.randomJitterMs.coerceIn(0L, 1000L))
            .putBoolean(KEY_VOLUME_STOP, newSettings.volumeDownEmergencyStop)
            .putBoolean(KEY_RECORD_PASSTHROUGH, newSettings.autoPassThroughOnRecord)
            .apply()
    }

    private fun loadScripts() {
        val raw = prefs().getString(KEY_SCRIPTS, null)
        if (raw.isNullOrBlank()) {
            _scripts.value = emptyList()
            return
        }
        val list = mutableListOf<ClickScript>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                list.add(ClickScript.fromJson(item))
            }
        }
        _scripts.value = list.sortedByDescending { it.createdAt }
    }

    private fun persistScripts(list: List<ClickScript>) {
        val arr = JSONArray()
        list.forEach { arr.put(it.toJson()) }
        prefs().edit().putString(KEY_SCRIPTS, arr.toString()).apply()
        _scripts.value = list.sortedByDescending { it.createdAt }
    }

    fun saveScript(script: ClickScript) {
        val current = _scripts.value.toMutableList()
        val idx = current.indexOfFirst { it.id == script.id }
        if (idx >= 0) {
            current[idx] = script
        } else {
            current.add(0, script)
        }
        persistScripts(current)
    }

    fun deleteScript(scriptId: String) {
        val updated = _scripts.value.filterNot { it.id == scriptId }
        persistScripts(updated)
    }

    fun exportScriptJson(script: ClickScript): String = script.toJson().toString(2)

    fun importScriptJson(jsonText: String): Result<ClickScript> = runCatching {
        val obj = JSONObject(jsonText.trim())
        val imported = ClickScript.fromJson(obj).copy(
            id = java.util.UUID.randomUUID().toString(),
            createdAt = System.currentTimeMillis()
        )
        require(imported.steps.isNotEmpty()) { "导入的脚本中不包含任何动作步骤" }
        saveScript(imported)
        imported
    }
}
