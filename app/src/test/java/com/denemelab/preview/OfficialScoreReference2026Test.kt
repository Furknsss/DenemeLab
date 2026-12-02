package com.denemelab.preview

import org.junit.Assert.*
import org.junit.Test

class OfficialScoreReference2026Test {
    @Test fun correctPublishedThresholdsAndNoInterpolation() {
        val exact = OfficialScoreReference2026.band("SAY", 530.0)!!
        assertEquals(530, exact.lowerScore)
        assertEquals(3500, exact.candidatesAtLeastLower)
        assertEquals(154, exact.candidatesAtLeastUpper)
        assertEquals(exact, OfficialScoreReference2026.band("SAY", 545.0))
        val bottom = OfficialScoreReference2026.band("EA", 115.0)!!
        assertEquals(1421290, bottom.candidatesAtLeastLower)
        assertNull(OfficialScoreReference2026.band("SAY", 114.0))
        assertNull(OfficialScoreReference2026.band("SAY", Double.NaN))
        assertNull(OfficialScoreReference2026.band("UNKNOWN", 400.0))
    }

    @Test fun allFiveDistributionsAreMonotonic() {
        for (type in listOf("TYT", "SAY", "SÖZ", "EA", "DİL")) {
            val series = (115..560).map { OfficialScoreReference2026.band(type, it.toDouble())!! }
            assertTrue(series.zipWithNext().all { (a,b) -> a.candidatesAtLeastLower >= b.candidatesAtLeastLower })
        }
    }
}
