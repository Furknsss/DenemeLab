package com.denemelab.preview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

/** Normalized user-selected crop in the upright source image. */
data class ReportCrop(val left: Float=0f,val top: Float=0f,val right: Float=1f,val bottom: Float=1f):java.io.Serializable {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f)
        require(right-left >= .19f && bottom-top >= .19f)
    }
    fun pixelRect(width:Int,height:Int):android.graphics.Rect {
        require(width>0 && height>0)
        val x=(left*width).toInt().coerceIn(0,width-1)
        val y=(top*height).toInt().coerceIn(0,height-1)
        return android.graphics.Rect(x,y,(right*width).roundToInt().coerceIn(x+1,width),(bottom*height).roundToInt().coerceIn(y+1,height))
    }
}
/** Advisory image checks; never reject an otherwise readable exam based on heuristics. */
object ReportPhotoPreparation {
    data class Point(val x: Float, val y: Float)
    data class Paper(val corners: List<Point>)
    data class Quality(val warnings: List<String>, val paper: Paper?)

    internal fun luminance(color: Int): Int =
        (77 * Color.red(color) + 150 * Color.green(color) + 29 * Color.blue(color)) shr 8

    fun inspect(bitmap: Bitmap): Quality {
        val scale = minOf(1f, 320f / maxOf(bitmap.width, bitmap.height))
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val sample = Bitmap.createScaledBitmap(bitmap, w, h, true)
        try {
            val pixels = IntArray(w * h)
            sample.getPixels(pixels, 0, w, 0, 0, w, h)
            return inspectLuma(IntArray(pixels.size) { luminance(pixels[it]) }, w, h, bitmap.width, bitmap.height)
        } finally { if (sample !== bitmap) sample.recycle() }
    }

    internal fun inspectLuma(values: IntArray, w: Int, h: Int, sourceWidth: Int, sourceHeight: Int): Quality {
        require(w > 0 && h > 0 && values.size.toLong() == w.toLong() * h)
        val hist = IntArray(256)
        values.forEach { hist[it.coerceIn(0, 255)]++ }
        fun percentile(p: Double): Int {
            var count = 0
            val target = (values.size * p).toInt().coerceAtLeast(1)
            for (i in hist.indices) { count += hist[i]; if (count >= target) return i }
            return 255
        }
        var edgeSum = 0L
        var edgeCount = 0
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            edgeSum += abs(4 * values[i] - values[i-1] - values[i+1] - values[i-w] - values[i+w])
            edgeCount++
        }
        val contrast = percentile(.95) - percentile(.05)
        val warnings = buildList {
            if (minOf(sourceWidth, sourceHeight) < 650) add("Fotoğrafın çözünürlüğü düşük; küçük konu satırları okunamayabilir.")
            if (percentile(.50) < 95) add("Belge karanlık görünüyor; daha dengeli ışık kullanabilirsin.")
            if (contrast < 35) add("Belge düşük kontrastlı; rakamları kontrol et.")
            if (edgeCount > 0 && edgeSum.toDouble() / edgeCount < 2.5) add("Belge bulanık veya çok az yazı içeriyor olabilir.")
            if (percentile(.25) >= 250) add("Geniş açık renkli alan var; parlama varsa belgeyi başka açıdan çek.")
        }
        return Quality(warnings, detectPaper(values, w, h))
    }

    /** Conservative bright-paper-on-dark-background proposal, not a general document detector. */
    private fun detectPaper(values: IntArray, w: Int, h: Int): Paper? {
        if (w < 32 || h < 32) return null
        val border = mutableListOf<Int>()
        for (x in 0 until w) { border.add(values[x]); border.add(values[(h-1)*w+x]) }
        for (y in 1 until h-1) { border.add(values[y*w]); border.add(values[y*w+w-1]) }
        val dark = border.sorted()[border.size/2]
        if (dark > 155) return null
        val threshold = (dark + 55).coerceAtLeast(150)
        val bright = ArrayList<Point>()
        for (y in 1 until h-1) for (x in 1 until w-1) {
            if (values[y*w+x] >= threshold) bright.add(Point(x.toFloat(), y.toFloat()))
        }
        val ratio = bright.size.toDouble() / values.size
        if (ratio !in .25.. .88) return null
        val tl = bright.minByOrNull { it.x + it.y } ?: return null
        val tr = bright.maxByOrNull { it.x - it.y } ?: return null
        val br = bright.maxByOrNull { it.x + it.y } ?: return null
        val bl = bright.minByOrNull { it.x - it.y } ?: return null
        val pts = listOf(tl,tr,br,bl)
        if (pts.distinct().size != 4 || pts.any { it.x < 2 || it.x > w-3 || it.y < 2 || it.y > h-3 }) return null
        fun distance(a: Point,b: Point) = hypot((a.x-b.x).toDouble(),(a.y-b.y).toDouble())
        if (minOf(distance(tl,tr), distance(bl,br)) < w*.35 || minOf(distance(tl,bl),distance(tr,br)) < h*.35) return null
        var area = 0.0
        for (i in pts.indices) {
            val a=pts[i]; val b=pts[(i+1)%4]; area += a.x.toDouble()*b.y-b.x.toDouble()*a.y
        }
        area = abs(area)/2
        if (area < w*h*.30 || bright.size / area !in .70..1.15) return null
        // Only propose a convex quadrilateral.
        for (i in pts.indices) {
            val a=pts[i]; val b=pts[(i+1)%4]; val d=pts[(i+2)%4]
            if ((b.x-a.x)*(d.y-b.y)-(b.y-a.y)*(d.x-b.x) <= 0f) return null
        }
        return Paper(pts.map { Point(it.x/(w-1), it.y/(h-1)) })
    }

    fun rectify(bitmap: Bitmap, paper: Paper): Bitmap? {
        val pts = paper.corners
        if (pts.size != 4) return null
        val src = pts.flatMap { listOf(it.x * (bitmap.width-1), it.y*(bitmap.height-1)) }.toFloatArray()
        fun dist(a:Int,b:Int) = hypot((src[a*2]-src[b*2]).toDouble(),(src[a*2+1]-src[b*2+1]).toDouble())
        val rawW = maxOf(dist(0,1),dist(2,3))
        val rawH = maxOf(dist(1,2),dist(3,0))
        if (rawW < 64 || rawH < 64) return null
        val scale = minOf(1.0,4096.0/maxOf(rawW,rawH),kotlin.math.sqrt(6_000_000.0/(rawW*rawH)))
        val w=(rawW*scale).roundToInt().coerceAtLeast(1)
        val h=(rawH*scale).roundToInt().coerceAtLeast(1)
        val dst=floatArrayOf(0f,0f,w.toFloat(),0f,w.toFloat(),h.toFloat(),0f,h.toFloat())
        val matrix=Matrix()
        if (!matrix.setPolyToPoly(src,0,dst,0,4)) return null
        return Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also {
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(bitmap,matrix,Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)) }
        }
    }
}
