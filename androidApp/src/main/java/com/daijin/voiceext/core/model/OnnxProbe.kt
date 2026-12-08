package com.daijin.voiceext.core.model

import java.io.File

/**
 * 权重文件快速验真（不建 session，先挡明显坏文件）：
 *  - 体积过小 -> 不完整
 *  - 首部是 HTML -> 代理返回了网页错误页（本地常见：gh proxy 出错时回 200 的 HTML）
 *  - 首字节不是 0x08 -> 不是 ONNX ModelProto（ONNX 首字段固定 ir_version=1，varint 编码 0x08）
 * 返回 null 表示通过，否则返回可展示原因。
 */
fun probeOnnxFile(file: File, minBytes: Long = 1_000_000L): String? {
    if (!file.exists()) return "文件不存在"
    if (file.length() < minBytes) return "只有 ${file.length() / 1024} KB，明显不完整"
    val head = ByteArray(256)
    val n = runCatching { file.inputStream().use { it.read(head) } }.getOrElse { return "无法读取文件" }
    if (n < 16) return "无法读取文件头"
    val text = String(head, 0, n, Charsets.ISO_8859_1).trim().lowercase()
    if (text.startsWith("<") || text.contains("<!doctype") || text.contains("<html")) {
        return "内容是网页（代理返回了 HTML 错误页），不是模型"
    }
    if (head[0] != 0x08.toByte()) {
        return "不是 ONNX 格式（文件头 0x%02X）".format(head[0].toInt() and 0xFF)
    }
    return null
}
