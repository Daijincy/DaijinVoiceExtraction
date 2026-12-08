package com.daijin.voiceext

import com.daijin.voiceext.core.model.CatalogModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 内置模型清单：三个模型齐备、每个都有完整 SHA256 与可下载地址。 */
class ModelSpecTest {

    @Test
    fun hasThreeModels() {
        assertEquals(3, CatalogModels.all.size)
        assertEquals(
            setOf("mdx_inst_hq3", "mini_bs_roformer_4s", "htdemucs_6s"),
            CatalogModels.all.map { it.id }.toSet(),
        )
    }

    @Test
    fun everyModelHasSha256() {
        CatalogModels.all.forEach { spec ->
            val sha = spec.sha256
            assertNotNull("${spec.id} 缺少 SHA256", sha)
            assertEquals("${spec.id} SHA256 长度错误", 64, sha!!.length)
            assertTrue("${spec.id} SHA256 含非十六进制字符", sha.all { it.isDigit() || it in 'a'..'f' })
        }
    }

    @Test
    fun everyModelHasMirrorUrlUnderOurRepo() {
        CatalogModels.all.forEach { spec ->
            val url = spec.mirrorUrl
            assertNotNull("${spec.id} 缺少镜像地址", url)
            assertTrue(
                "${spec.id} 未指向自有仓库：$url",
                url!!.startsWith("https://github.com/Daijincy/DaijinVoiceExtraction/releases/download/models-v1/"),
            )
        }
    }

    @Test
    fun sizesAndMemoryPlausible() {
        CatalogModels.all.forEach { spec ->
            assertTrue("${spec.id} 体积应为正", spec.downloadSizeMb > 0)
            assertTrue("${spec.id} 内存估算应为正", spec.peakMemoryMb > 0)
        }
    }

    @Test
    fun lookupByIdWorks() {
        CatalogModels.all.forEach { assertEquals(it, CatalogModels.byId(it.id)) }
        assertEquals(null, CatalogModels.byId("not-a-model"))
    }
}
