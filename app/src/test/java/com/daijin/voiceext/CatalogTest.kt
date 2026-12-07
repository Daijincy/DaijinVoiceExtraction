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
    fun hq3IsFrequencyDomainWithOfficialDownload() {
        val hq3 = CatalogModels.byId("mdx_inst_hq3")!!
        assertEquals(ModelDomain.FREQUENCY_DOMAIN, hq3.domain)
        assertTrue(hq3.downloadUrl!!.endsWith("UVR-MDX-NET-Inst_HQ_3.onnx"))
        assertEquals(2, hq3.stems.size)
    }

    @Test
    fun waveformModelsRequireImport() {
        assertNull(CatalogModels.byId("mini_bs_roformer_4s")!!.downloadUrl)
        assertNull(CatalogModels.byId("htdemucs_6s")!!.downloadUrl)
    }
}