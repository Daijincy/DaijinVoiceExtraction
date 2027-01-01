package com.daijin.voiceext.data

import com.daijin.voiceext.core.model.AudioSource
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemResult
import com.daijin.voiceext.platform.PlatformFs
import com.daijin.voiceext.platform.PlatformPaths
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * 任务的磁盘档案：退出应用后历史仍在。
 * 只存必要字段，PCM 与音频本体不入档（音频靠沙盒路径 / 旧版持久化 uri 回读）。
 * 跨平台实现：kotlinx.serialization JSON，字段与旧版（org.json）完全兼容。
 */
class JobStore(private val filePath: String = defaultFile()) {

    fun load(): List<SeparationJob> = runCatching {
        val text = PlatformFs.readText(filePath) ?: return emptyList()
        val array = Json.parseToJsonElement(text).jsonArray
        array.mapNotNull { runCatching { it.jsonObject.toJob() }.getOrNull() }
    }.getOrDefault(emptyList())

    fun save(jobs: List<SeparationJob>) {
        runCatching {
            val array = buildJsonArray { jobs.forEach { add(it.toJson()) } }
            val tmp = "$filePath.tmp"
            PlatformFs.mkdirs(filePath.substringBeforeLast('/', "."))
            if (PlatformFs.writeText(tmp, Json.encodeToString(JsonArray.serializer(), array))) {
                PlatformFs.delete(filePath)
                PlatformFs.rename(tmp, filePath)
            }
        }
    }

    private fun SeparationJob.toJson(): JsonObject = buildJsonObject {
        put("id", id)
        put("modelId", modelId)
        put("status", status.name)
        put("progress", progress.toDouble())
        put("stage", stage)
        put("createdAt", createdAt)
        error?.let { put("error", it) }
        put(
            "audio",
            buildJsonObject {
                put("path", audio.path)
                put("name", audio.displayName)
                put("size", audio.sizeBytes)
                put("duration", audio.durationSec.toDouble())
                put("sr", audio.sampleRate)
                put("ch", audio.channels)
                put("trimStart", audio.trimStartSec.toDouble())
                put("trimEnd", audio.trimEndSec.toDouble())
            },
        )
        put(
            "stems",
            buildJsonArray {
                stems.forEach { s ->
                    add(
                        buildJsonObject {
                            put("key", s.key)
                            put("label", s.label)
                            put("path", s.filePath)
                        },
                    )
                }
            },
        )
    }

    private fun JsonObject.toJob(): SeparationJob {
        val a = getValue("audio").jsonObject
        val source = AudioSource(
            // 新版本写 "path"；旧版本 Android 写的是 "uri"（content://…），仍可读
            path = a["path"]?.jsonPrimitive?.contentOrNull
                ?: a["uri"]?.jsonPrimitive?.contentOrNull.orEmpty(),
            displayName = a["name"]?.jsonPrimitive?.contentOrNull ?: "未命名音频",
            sizeBytes = a["size"]?.jsonPrimitive?.longOrNull ?: 0L,
            durationSec = (a["duration"]?.jsonPrimitive?.doubleOrNull ?: 0.0).toFloat(),
            sampleRate = a["sr"]?.jsonPrimitive?.intOrNull ?: 0,
            channels = a["ch"]?.jsonPrimitive?.intOrNull ?: 0,
            trimStartSec = (a["trimStart"]?.jsonPrimitive?.doubleOrNull ?: 0.0).toFloat(),
            trimEndSec = (a["trimEnd"]?.jsonPrimitive?.doubleOrNull ?: 0.0).toFloat(),
        )
        val stems = mutableListOf<StemResult>()
        (this["stems"] as? JsonArray)?.forEach { el ->
            runCatching {
                val s = el.jsonObject
                stems += StemResult(
                    key = s.getValue("key").jsonPrimitive.content,
                    label = s.getValue("label").jsonPrimitive.content,
                    filePath = s.getValue("path").jsonPrimitive.content,
                )
            }
        }
        // 上次被杀在推理中途的任务不算完成，进历史时标为中断，避免"卡在进行中"
        val raw = (this["status"] as? JsonPrimitive)?.contentOrNull ?: JobStatus.DONE.name
        val parsed = runCatching { JobStatus.valueOf(raw) }.getOrDefault(JobStatus.DONE)
        val status = if (parsed == JobStatus.PROCESSING || parsed == JobStatus.QUEUED) JobStatus.FAILED else parsed
        return SeparationJob(
            id = getValue("id").jsonPrimitive.content,
            audio = source,
            modelId = (this["modelId"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            status = status,
            progress = ((this["progress"] as? JsonPrimitive)?.doubleOrNull ?: 1.0).toFloat(),
            stage = (this["stage"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
            stems = stems,
            createdAt = (this["createdAt"] as? JsonPrimitive)?.longOrNull ?: 0L,
            error = (this["error"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() },
        )
    }

    companion object {
        private fun defaultFile(): String = PlatformPaths.filesDir() + "/jobs.json"
    }
}
