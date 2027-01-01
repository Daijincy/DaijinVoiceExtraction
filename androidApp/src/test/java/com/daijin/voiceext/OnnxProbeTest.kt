package com.daijin.voiceext

import com.daijin.voiceext.core.model.probeOnnxFile
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 坏文件必须在建 session 前就被拦住（真机 ORT_INVALID_PROTOBUF 的根因）。 */
class OnnxProbeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun file(name: String, bytes: ByteArray): File =
        tmp.newFile(name).also { it.writeBytes(bytes) }

    @Test
    fun htmlErrorPageRejected() {
        val html = "<!DOCTYPE html><html><body>404</body></html>".toByteArray()
        val padded = html + ByteArray(2_000_000)
        val f = file("bad.onnx", padded)
        val reason = probeOnnxFile(f.absolutePath)
        assertNotNull(reason)
        assertTrue(reason!!.contains("网页"))
    }

    @Test
    fun wrongMagicRejected() {
        val f = file("wrong.onnx", ByteArray(2_000_000) { 0x50 })
        val reason = probeOnnxFile(f.absolutePath)
        assertNotNull(reason)
        assertTrue(reason!!.contains("不是 ONNX"))
    }

    @Test
    fun truncatedFileRejected() {
        val f = file("tiny.onnx", ByteArray(1024))
        val reason = probeOnnxFile(f.absolutePath)
        assertNotNull(reason)
        assertTrue(reason!!.contains("不完整"))
    }

    @Test
    fun validHeaderPasses() {
        val bytes = ByteArray(2_000_000)
        bytes[0] = 0x08
        val f = file("good.onnx", bytes)
        assertNull(probeOnnxFile(f.absolutePath))
    }

    @Test
    fun missingFileRejected() {
        assertEquals("文件不存在", probeOnnxFile(File(tmp.root, "nope.onnx").absolutePath))
    }
}
