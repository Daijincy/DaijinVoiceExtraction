package com.daijin.voiceext.core.model

import com.daijin.voiceext.platform.PlatformFs

/**
 * 权重文件快速验真（不建 session，先挡明显坏文件）：
 *  - 体积过小 -> 不完整
 *  - 首部是 HTML -> 代理返回了网页错误页（本地常见：gh proxy 出错时回 200 的 HTML）
 *  - 首字节不是 0x08 -> 不是 ONNX ModelProto（ONNX 首字段固定 ir_version=1，varint 编码 0x08）
 * 返回 null 表示通过，否则返回可展示原因。
 */
fun probeOnnxFile(path: String, minBytes: Long = 1_000_000L): String? {
    if (!PlatformFs.exists(path)) return "文件不存在"
    val len = PlatformFs.size(path)
    if (len < minBytes) return "只有 ${len / 1024} KB，明显不完整"
    val head = PlatformFs.readHead(path, 256)
    val trimmedHead = if (head.size > 16) head.copyOf(16) else head
    if (trimmedHead.size < 16) return "无法读取文件头"
    val text = trimmedHead.decodeToString(0, trimmedHead.size, throwOnInvalidSequence = false)
        .trim { it <= ' ' || it == '\u0000' }.lowercase()
    if (text.startsWith("<") || text.contains("<!doctype") || text.contains("<html")) {
        return "内容是网页（代理返回了 HTML 错误页），不是模型"
    }
    if (head[0] != 0x08.toByte()) {
        return "不是 ONNX 格式（文件头 0x" + hex2(head[0]) + "）"
    }
    return null
}

private fun hex2(b: Byte): String {
    val v = b.toInt() and 0xFF
    val digits = "0123456789ABCDEF"
    return "${digits[v shr 4]}${digits[v and 0x0F]}"
}
