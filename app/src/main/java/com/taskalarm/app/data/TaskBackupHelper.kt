package com.taskalarm.app.data

import org.json.JSONArray
import org.json.JSONObject

object TaskBackupHelper {

    fun exportToJson(tasks: List<Task>): String {
        val array = JSONArray()
        for (t in tasks) {
            val obj = JSONObject().apply {
                put("title", t.title)
                put("description", t.description)
                put("triggerTimeMillis", t.triggerTimeMillis)
                put("repeatMode", t.repeatMode.name)
                put("customDays", t.customDays)
                put("isVibrationEnabled", t.isVibrationEnabled)
                put("ringtoneUri", t.ringtoneUri)
                put("isEnabled", t.isEnabled)
                put("isCompleted", t.isCompleted)
                put("createdAt", t.createdAt)
            }
            array.put(obj)
        }
        return JSONObject().apply {
            put("app", "TaskAlarm")
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
            put("tasks", array)
        }.toString(2)
    }

    fun importFromJson(jsonStr: String): List<Task> {
        val trimmed = jsonStr.trim()
        val array = if (trimmed.startsWith("[")) {
            JSONArray(trimmed)
        } else {
            JSONObject(trimmed).getJSONArray("tasks")
        }

        val result = mutableListOf<Task>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val repeatName = obj.optString("repeatMode", RepeatMode.ONCE.name)
            val repeatMode = try {
                RepeatMode.valueOf(repeatName)
            } catch (_: Exception) {
                RepeatMode.ONCE
            }

            result.add(
                Task(
                    id = 0,
                    title = obj.optString("title", "Vazifa"),
                    description = obj.optString("description", ""),
                    triggerTimeMillis = obj.optLong("triggerTimeMillis", System.currentTimeMillis()),
                    repeatMode = repeatMode,
                    customDays = obj.optString("customDays", ""),
                    isVibrationEnabled = obj.optBoolean("isVibrationEnabled", true),
                    ringtoneUri = obj.optString("ringtoneUri", ""),
                    isEnabled = obj.optBoolean("isEnabled", true),
                    isCompleted = obj.optBoolean("isCompleted", false),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                )
            )
        }
        return result
    }
}
