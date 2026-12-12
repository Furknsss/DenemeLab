package com.denemelab.preview
import org.junit.Assert.*
import org.junit.Test

class ReportColumnSafetyTest {
    @Test fun blankColumnBeforeCorrectIsHandled() {
        val r=ReportTableParser.parse("TYT Deneme\nDers Soru Boş Doğru Yanlış Net\nTürkçe 40 5 30 5 28,75")
        assertEquals(30 to 5,r.counts["tyt_turkce"])
    }
    @Test fun explicitBlankMismatchRejected() {
        val r=ReportTableParser.parse("TYT Deneme\nDers Soru D Y B Net\nTürkçe 40 30 5 6 28,75")
        assertFalse("tyt_turkce" in r.counts)
    }
    @Test fun negativeCountNotConvertedToPositive() {
        val r=ReportTableParser.parse("TYT Deneme\nTürkçe 40 -2 5")
        assertFalse("tyt_turkce" in r.counts)
    }
    @Test fun decimalCountNotConvertedToInteger() {
        val r=ReportTableParser.parse("TYT Deneme\nTürkçe 40 2,5 5")
        assertFalse("tyt_turkce" in r.counts)
    }
    @Test fun explicitDyBlankWithoutTotalDerivesExactCount() {
        val r=ReportTableParser.parse("TYT Deneme\nDers D Y B\nTürkçe 30 5 5")
        assertEquals(30 to 5,r.counts["tyt_turkce"])
    }
    @Test fun aNegativeNetDoesNotInvalidateCounts() {
        val r=ReportTableParser.parse("TYT Deneme\nDers Soru Doğru Yanlış Net\nTürkçe 40 0 5 -1,25")
        assertEquals(0 to 5,r.counts["tyt_turkce"])
    }
}
