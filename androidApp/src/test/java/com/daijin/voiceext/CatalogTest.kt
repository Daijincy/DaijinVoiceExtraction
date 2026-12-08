package com.daijin.voiceext

import com.daijin.voiceext.core.model.CatalogModels
import com.daijin.voiceext.core.model.ModelDomain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogTest {

    @Test
    fun threeModelsWithStableIds() {
        assertEquals(3, CatalogModels.all.size)
        assertNotNull(CatalogModels.byId("mdx_inst_hq3"))
        assertNotNull(CatalogModels.byId("mini_bs_roformer_4s"))
        assertNotNull(CatalogModels.byId("htdemucs_6s"))
        assertNull(CatalogModels.byId("nope"))
    }

    @Test
    fun hq3IsFrequencyDomainWithMirrorAndSha() {
        val hq3 = CatalogModels.byId("mdx_inst_hq3")!!
        assertEquals(ModelDomain.FREQUENCY_DOMAIN, hq3.domain)
        assertTrue(hq3.downloadable)
        assertTrue(hq3.mirrorUrl!!.contains("Daijincy/DaijinVoiceExtraction"))
        assertTrue(hq3.mirrorUrl!!.endsWith("UVR-MDX-NET-Inst_HQ_3.onnx"))
        assertNotNull(hq3.upstreamUrl)
        assertEquals(64, hq3.sha256!!.length)
        assertEquals(2, hq3.stems.size)
    }

    @Test
    fun allModelsHaveMirrorOrImportPath() {
        CatalogModels.all.forEach { spec ->
            // 要么有镜像可下载，要么描述里说明导入路径
            assertTrue(spec.id, spec.downloadable || spec.description.contains("导入"))
        }
    }

    @Test
    fun weightsRepoPointsToOwnerRepo() {
        assertTrue(CatalogModels.WEIGHTS_REPO.contains("github.com/Daijincy/DaijinVoiceExtraction"))
        assertTrue(CatalogModels.WEIGHTS_RELEASE.startsWith(CatalogModels.WEIGHTS_REPO))
    }
}