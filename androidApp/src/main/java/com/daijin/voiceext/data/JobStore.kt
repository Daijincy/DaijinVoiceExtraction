package com.daijin.voiceext.data

import android.content.Context
import android.net.Uri
import com.daijin.voiceext.core.model.AudioSource
import com.daijin.voiceext.core.model.JobStatus
import com.daijin.voiceext.core.model.SeparationJob
import com.daijin.voiceext.core.model.StemResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 任务的磁盘档案：退出应用后历史仍在。
 * 只存必要字段，PCM 与音频本体不入档（音频靠持久化 uri 句柄回读）。
 */
class JobStore(context: Context) {

    private val file = File(context.filesDir, "jobs.json")

    fun load(): List<SeparationJob> = runCatching {
        if (!file.exists()) return emptyList()
        val array = JSONArray(file.readText())
        (0 until array.length()).map { i -> array.getJSONObject(i).toJob() }
    }.getOrDefault(emptyList())

    fun save(jobs: List<SeparationJob>) {
        runCatching {
            val array = JSONArray()
            jobs.forEach { array.put(it.toJson()) }
            val tmp = File(file.parentFile, "jobs.json.tmp")
            tmp.writeText(array.toString())
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }

    private fun SeparationJob.toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("modelId", modelId)
        put("status", status.name)
        put("progress", progress.toDouble())
        put("stage", stage)
        put("createdAt", createdAt)
        error?.let { put("error", it) }
        put(
            "audio",
            JSONObject().apply {
                put("uri", audio.uri.toString())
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
            JSONArray().apply {
                stems.forEach { s ->
                    put(JSONObject().apply {
                        put("key", s.key)
                        put("label", s.label)
                        put("path", s.filePath)
                    })
                }
            },
        )
    }

    private fun JSONObject.toJob(): SeparationJob {
        val a = getJSONObject("audio")
        val source = AudioSource(
            uri = Uri.parse(a.getString("uri")),
            displayName = a.getString("name"),
            sizeBytes = a.optLong("size"),
            durationSec = a.optDouble("duration", 0.0).toFloat(),
            sampleRate = a.optInt("sr"),
            channels = a.optInt("ch"),
            trimStartSec = a.optDouble("trimStart", 0.0).toFloat(),
            trimEndSec = a.optDouble("trimEnd", 0.0).toFloat(),
        )
        val stems = mutableListOf<StemResult>()
        optJSONArray("stems")?.let { arr ->
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                stems += StemResult(
                    key = s.getString("key"),
                    label = s.getString("label"),
                    filePath = s.getString("path"),
                )
            }
        }
        // 上次被杀在推理中途的任务不算完成，进历史时标为中断，避免"卡在进行中"
        val raw = optString("status", JobStatus.DONE.name)
        val status = runCatching { JobStatus.valueOf(raw) }.getOrDefault(JobStatus.DONE)
            .let { if (it == JobStatus.PROCESSING || it == JobStatus.QUEUED) JobStatus.FAILED else it }
        return SeparationJob(
            id = getString("id"),
            audio = source,
            modelId = getString("modelId"),
            status = status,
            progress = optDouble("progress", 1.0).toFloat(),
            stage = optString("stage"),
            stems = stems,
            createdAt = optLong("createdAt"),
            error = optString("error").takeIf { it.isNotBlank() },
        )
    }
}
