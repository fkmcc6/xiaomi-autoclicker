package com.mi.autoclicker.data

import com.mi.autoclicker.model.ActionStep
import com.mi.autoclicker.model.ClickScript
import com.mi.autoclicker.model.EngineRunState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object ClickerStateBus {
    private val _isServiceConnected = MutableStateFlow(false)
    val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

    private val _isOverlayVisible = MutableStateFlow(false)
    val isOverlayVisible: StateFlow<Boolean> = _isOverlayVisible.asStateFlow()

    private val _runState = MutableStateFlow(EngineRunState.IDLE)
    val runState: StateFlow<EngineRunState> = _runState.asStateFlow()

    private val _activeRecordedScript = MutableStateFlow<ClickScript?>(null)
    val activeRecordedScript: StateFlow<ClickScript?> = _activeRecordedScript.asStateFlow()

    private val _liveTargets = MutableStateFlow<List<ActionStep>>(emptyList())
    val liveTargets: StateFlow<List<ActionStep>> = _liveTargets.asStateFlow()

    private val _executedCycles = MutableStateFlow(0)
    val executedCycles: StateFlow<Int> = _executedCycles.asStateFlow()

    private val _executedActions = MutableStateFlow(0L)
    val executedActions: StateFlow<Long> = _executedActions.asStateFlow()

    private val _statusBanner = MutableStateFlow("待命中")
    val statusBanner: StateFlow<String> = _statusBanner.asStateFlow()

    fun setServiceConnected(connected: Boolean) {
        _isServiceConnected.value = connected
    }

    fun setOverlayVisible(visible: Boolean) {
        _isOverlayVisible.value = visible
    }

    fun setRunState(state: EngineRunState, banner: String? = null) {
        _runState.value = state
        if (banner != null) {
            _statusBanner.value = banner
        }
    }

    fun setActiveRecordedScript(script: ClickScript?) {
        _activeRecordedScript.value = script
    }

    fun updateLiveTargets(targets: List<ActionStep>) {
        _liveTargets.value = targets
    }

    fun resetCounters() {
        _executedCycles.value = 0
        _executedActions.value = 0L
    }

    fun incrementAction() {
        _executedActions.value = _executedActions.value + 1L
    }

    fun incrementCycle() {
        _executedCycles.value = _executedCycles.value + 1
    }

    fun setStatusBanner(text: String) {
        _statusBanner.value = text
    }
}
