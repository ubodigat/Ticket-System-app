package com.ubodigat.ticketsystem.core.branding

import org.junit.Assert.assertEquals
import org.junit.Test

class CompanyLogoTest {
    @Test
    fun smallLogoIsNotDownsampled() {
        assertEquals(1, CompanyLogoRepository.sampleSize(800, 300))
        assertEquals(1, CompanyLogoRepository.sampleSize(1024, 1024))
    }

    @Test
    fun largeLogoIsDownsampledBelowLimit() {
        assertEquals(2, CompanyLogoRepository.sampleSize(2000, 500))
        assertEquals(8, CompanyLogoRepository.sampleSize(500, 8000))
        val huge = CompanyLogoRepository.sampleSize(30000, 20000)
        assert(30000 / huge <= CompanyLogoRepository.MAX_DIMENSION)
    }
}
