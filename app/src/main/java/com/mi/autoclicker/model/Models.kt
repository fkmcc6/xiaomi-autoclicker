package com.mi.autoclicker.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class ScriptMode {
    TARGET_POINTS,
    RECORDED_MACRO
}

enum class ActionType {
    CLICK,
    SWIPE,
    RECORDED_PATH
}

enum class EngineRunState {
    IDLE,
    RECORDING,
    RUNNING
}

data class PathPoint(
    val x: Float,
    val y: Float
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("x", x.toDouble())
        put("y", y.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): PathPoint = PathPoint(
            x = obj.optDouble("x", 500.0).toFloat(),
            y = obj.optDouble("y", 500.0).toFloat()
        )
    }
}

data class ActionStep(
    val id: String = UUID.randomUUID().toString(),
    val type: ActionType = ActionType.CLICK,
    val x: Float = 540f,
    val y: Float = 960f,
    val endX: Float = 540f,
    val endY: Float = 560f,
    val points: List<PathPoint> = emptyList(),
    val delayBeforeMs: Long = 0L,
    val durationMs: Long = 45L,
    val delayAfterMs: Long = 100L
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("type", type.name)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("endX", endX.toDouble())
        put("endY", endY.toDouble())
        put("delayBeforeMs", delayBeforeMs)
        put("durationMs", durationMs)
        put("delayAfterMs", delayAfterMs)
        val ptsArr = JSONArray()
        points.forEach { ptsArr.put(it.toJson()) }
        put("points", ptsArr)
    }

    companion object {
        fun fromJson(obj: JSONObject): ActionStep {
            val ptsArr = obj.optJSONArray("points")
            val pts = mutableListOf<PathPoint>()
            if (ptsArr != null) {
                for (i in 0 until ptsArr.length()) {
                    val item = ptsArr.optJSONObject(i) ?: continue
                    pts.add(PathPoint.fromJson(item))
                }
            }
            val typeStr = obj.optString("type", ActionType.CLICK.name)
            val parsedType = runCatching { ActionType.valueOf(typeStr) }.getOrDefault(ActionType.CLICK)
            return ActionStep(
                id = obj.optString("id", UUID.randomUUID().toString()),
                type = parsedType,
                x = obj.optDouble("x", 540.0).toFloat(),
                y = obj.optDouble("y", 960.0).toFloat(),
                endX = obj.optDouble("endX", 540.0).toFloat(),
                endY = obj.optDouble("endY", 560.0).toFloat(),
                points = pts,
                delayBeforeMs = obj.optLong("delayBeforeMs", 0L),
                durationMs = obj.optLong("durationMs", 45L).coerceIn(10L, 60_000L),
                delayAfterMs = obj.optLong("delayAfterMs", 100L).coerceIn(10L, 3_600_000L)
            )
        }
    }
}

data class ClickScript(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val mode: ScriptMode,
    val steps: List<ActionStep>,
    val loopCount: Int = 0, // 0 表示无限循环
    val loopIntervalMs: Long = 200L,
    val playbackSpeed: Float = 1.0f,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("mode", mode.name)
        put("loopCount", loopCount)
        put("loopIntervalMs", loopIntervalMs)
        put("playbackSpeed", playbackSpeed.toDouble())
        put("createdAt", createdAt)
        val arr = JSONArray()
        steps.forEach { arr.put(it.toJson()) }
        put("steps", arr)
    }

    companion object {
        fun fromJson(obj: JSONObject): ClickScript {
            val stepsArr = obj.optJSONArray("steps")
            val parsedSteps = mutableListOf<ActionStep>()
            if (stepsArr != null) {
                for (i in 0 until stepsArr.length()) {
                    val s = stepsArr.optJSONObject(i) ?: continue
                    parsedSteps.add(ActionStep.fromJson(s))
                }
            }
            val modeStr = obj.optString("mode", ScriptMode.TARGET_POINTS.name)
            val parsedMode = runCatching { ScriptMode.valueOf(modeStr) }.getOrDefault(ScriptMode.TARGET_POINTS)
            return ClickScript(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "未命名脚本"),
                mode = parsedMode,
                steps = parsedSteps,
                loopCount = obj.optInt("loopCount", 0).coerceAtLeast(0),
                loopIntervalMs = obj.optLong("loopIntervalMs", 200L).coerceAtLeast(0L),
                playbackSpeed = obj.optDouble("playbackSpeed", 1.0).toFloat().coerceIn(0.25f, 5.0f),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
            )
        }
    }
}

data class GlobalSettings(
    val defaultClickIntervalMs: Long = 100L,
    val defaultPressDurationMs: Long = 45L,
    val defaultSwipeDurationMs: Long = 320L,
    val randomOffsetPx: Int = 4,
    val randomJitterMs: Long = 20L,
    val volumeDownEmergencyStop: Boolean = true,
    val autoPassThroughOnRecord: Boolean = true
)
