package bd.rdb.scanner.next

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Document edge detection, perspective straighten, filters and PDF export. */
object ScanEngine {

    fun autoCrop(src: Bitmap): Bitmap {
        val small = scaleTo(src, 600)
        val w = small.width
        val h = small.height
        val gray = IntArray(w * h)
        val px = IntArray(w * h)
        small.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            gray[i] = (((c shr 16) and 0xFF) * 30 + ((c shr 8) and 0xFF) * 59 +
                (c and 0xFF) * 11) / 100
        }
        val blurred = boxBlur(boxBlur(gray, w, h), w, h)
        val edge = BooleanArray(w * h)
        var edgeCount = 0
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val gx = -blurred[(y - 1) * w + x - 1] - 2 * blurred[y * w + x - 1] -
                    blurred[(y + 1) * w + x - 1] + blurred[(y - 1) * w + x + 1] +
                    2 * blurred[y * w + x + 1] + blurred[(y + 1) * w + x + 1]
                val gy = -blurred[(y - 1) * w + x - 1] - 2 * blurred[(y - 1) * w + x] -
                    blurred[(y - 1) * w + x + 1] + blurred[(y + 1) * w + x - 1] +
                    2 * blurred[(y + 1) * w + x] + blurred[(y + 1) * w + x + 1]
                if (abs(gx) + abs(gy) > 140) {
                    edge[y * w + x] = true
                    edgeCount++
                }
            }
        }
        if (edgeCount < 200) return src
        val points = ArrayList<FloatArray>()
        for (y in 0 until h step 2) {
            for (x in 0 until w step 2) {
                if (edge[y * w + x]) points.add(floatArrayOf(x.toFloat(), y.toFloat()))
            }
        }
        val hull = convexHull(points)
        if (hull.size < 4) return src
        val quad = simplifyToQuad(hull) ?: return src
        val corners = orderCorners(quad)
        val area = polygonArea(corners)
        val ratio = area / (w * h).toDouble()
        if (ratio < 0.22 || ratio > 0.985) return src
        val sx = src.width.toFloat() / w
        val sy = src.height.toFloat() / h
        val srcPts = FloatArray(8)
        for (i in 0 until 4) {
            srcPts[i * 2] = corners[i][0] * sx
            srcPts[i * 2 + 1] = corners[i][1] * sy
        }
        val outW = max(
            dist(corners[0], corners[1]), dist(corners[3], corners[2])
        ).toInt().coerceAtLeast(50)
        val outH = max(
            dist(corners[0], corners[3]), dist(corners[1], corners[2])
        ).toInt().coerceAtLeast(50)
        val scaleW = (outW * sx).toInt().coerceAtLeast(50)
        val scaleH = (outH * sy).toInt().coerceAtLeast(50)
        val dstPts = floatArrayOf(
            0f, 0f, scaleW.toFloat(), 0f,
            scaleW.toFloat(), scaleH.toFloat(), 0f, scaleH.toFloat()
        )
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)) return src
        var out = Bitmap.createBitmap(scaleW, scaleH, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        if (out.width > out.height * 1.15f) {
            val rot = Matrix()
            rot.postRotate(90f)
            out = Bitmap.createBitmap(out, 0, 0, out.width, out.height, rot, true)
        }
        return out
    }

    private fun scaleTo(src: Bitmap, maxDim: Int): Bitmap {
        val m = max(src.width, src.height)
        if (m <= maxDim) return src
        val s = maxDim.toFloat() / m
        return Bitmap.createScaledBitmap(
            src, (src.width * s).toInt(), (src.height * s).toInt(), true
        )
    }

    private fun boxBlur(gray: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(gray.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                var sum = 0
                var count = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val xx = x + dx
                        val yy = y + dy
                        if (xx in 0 until w && yy in 0 until h) {
                            sum += gray[yy * w + xx]
                            count++
                        }
                    }
                }
                out[y * w + x] = sum / count
            }
        }
        return out
    }

    private fun convexHull(points: List<FloatArray>): List<FloatArray> {
        val pts = points.sortedWith(compareBy({ it[0] }, { it[1] }))
        if (pts.size < 4) return pts
        fun cross(o: FloatArray, a: FloatArray, b: FloatArray): Float =
            (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])
        val lower = ArrayList<FloatArray>()
        for (p in pts) {
            while (lower.size >= 2 &&
                cross(lower[lower.size - 2], lower[lower.size - 1], p) <= 0
            ) lower.removeAt(lower.size - 1)
            lower.add(p)
        }
        val upper = ArrayList<FloatArray>()
        for (p in pts.asReversed()) {
            while (upper.size >= 2 &&
                cross(upper[upper.size - 2], upper[upper.size - 1], p) <= 0
            ) upper.removeAt(upper.size - 1)
            upper.add(p)
        }
        lower.removeAt(lower.size - 1)
        upper.removeAt(upper.size - 1)
        return lower + upper
    }

    private fun simplifyToQuad(hull: List<FloatArray>): List<FloatArray>? {
        var pts = hull
        var epsilon = 2.0
        while (pts.size > 4 && epsilon < 200) {
            val simplified = douglasPeucker(pts + pts.first(), epsilon)
            if (simplified.size <= 5) {
                pts = simplified.dropLast(1)
                break
            }
            epsilon *= 1.4
        }
        if (pts.size != 4) {
            // Fall back to the four extreme corners of the hull.
            val tl = hull.minByOrNull { it[0] + it[1] } ?: return null
            val br = hull.maxByOrNull { it[0] + it[1] } ?: return null
            val tr = hull.maxByOrNull { it[0] - it[1] } ?: return null
            val bl = hull.minByOrNull { it[0] - it[1] } ?: return null
            return listOf(tl, tr, br, bl)
        }
        return pts
    }

    private fun douglasPeucker(pts: List<FloatArray>, epsilon: Double): List<FloatArray> {
        if (pts.size < 3) return pts
        val first = pts.first()
        val last = pts.last()
        var maxDist = 0.0
        var index = 0
        for (i in 1 until pts.size - 1) {
            val d = perpendicularDistance(pts[i], first, last)
            if (d > maxDist) {
                maxDist = d
                index = i
            }
        }
        if (maxDist <= epsilon) return listOf(first, last)
        val left = douglasPeucker(pts.subList(0, index + 1), epsilon)
        val right = douglasPeucker(pts.subList(index, pts.size), epsilon)
        return left.dropLast(1) + right
    }

    private fun perpendicularDistance(
        p: FloatArray, a: FloatArray, b: FloatArray
    ): Double {
        val dx = (b[0] - a[0]).toDouble()
        val dy = (b[1] - a[1]).toDouble()
        val len = sqrt(dx * dx + dy * dy)
        if (len == 0.0) return 0.0
        return abs(dy * p[0] - dx * p[1] + b[0] * a[1] - b[1] * a[0]) / len
    }

    private fun orderCorners(quad: List<FloatArray>): List<FloatArray> {
        val tl = quad.minByOrNull { it[0] + it[1] }!!
        val br = quad.maxByOrNull { it[0] + it[1] }!!
        val tr = quad.maxByOrNull { it[0] - it[1] }!!
        val bl = quad.minByOrNull { it[0] - it[1] }!!
        return listOf(tl, tr, br, bl)
    }

    private fun polygonArea(pts: List<FloatArray>): Double {
        var area = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            area += pts[i][0] * pts[j][1] - pts[j][0] * pts[i][1]
        }
        return abs(area) / 2.0
    }

    private fun dist(a: FloatArray, b: FloatArray): Double {
        val dx = (a[0] - b[0]).toDouble()
        val dy = (a[1] - b[1]).toDouble()
        return sqrt(dx * dx + dy * dy)
    }

    val filterNames = listOf(
        "Original", "Lighten", "Magic Color", "Magic Pro", "No Shadow",
        "Enhance", "Grayscale", "B&W", "Sharpen"
    )

    fun applyFilter(src: Bitmap, name: String): Bitmap = when (name) {
        "Original" -> src
        "Lighten" -> matrixFilter(src, brightnessMatrix(1.15f, 18f))
        "Enhance" -> matrixFilter(src, contrastMatrix(1.25f, -18f))
        "Grayscale" -> matrixFilter(src, grayMatrix())
        "B&W" -> threshold(src, 150)
        "Magic Color" -> magicColor(src)
        "No Shadow" -> noShadow(src)
        "Magic Pro" -> sharpen(magicColor(noShadow(src)))
        "Sharpen" -> sharpen(src)
        else -> src
    }

    private fun matrixFilter(src: Bitmap, matrix: ColorMatrix): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint()
        paint.colorFilter = ColorMatrixColorFilter(matrix)
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun brightnessMatrix(scale: Float, offset: Float): ColorMatrix {
        val m = ColorMatrix()
        m.set(
            floatArrayOf(
                scale, 0f, 0f, 0f, offset,
                0f, scale, 0f, 0f, offset,
                0f, 0f, scale, 0f, offset,
                0f, 0f, 0f, 1f, 0f
            )
        )
        return m
    }

    private fun contrastMatrix(scale: Float, offset: Float): ColorMatrix =
        brightnessMatrix(scale, offset)

    private fun grayMatrix(): ColorMatrix {
        val m = ColorMatrix()
        m.setSaturation(0f)
        return m
    }

    private fun threshold(src: Bitmap, level: Int): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height
        val px = IntArray(w * h)
        out.getPixels(px, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            val c = px[i]
            val g = (((c shr 16) and 0xFF) * 30 + ((c shr 8) and 0xFF) * 59 +
                (c and 0xFF) * 11) / 100
            px[i] = if (g > level) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
        }
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun magicColor(src: Bitmap): Bitmap {
        val sat = ColorMatrix()
        sat.setSaturation(1.35f)
        val con = brightnessMatrix(1.22f, -14f)
        con.postConcat(sat)
        return matrixFilter(src, con)
    }

    private fun noShadow(src: Bitmap): Bitmap {
        // Divide by a heavily blurred background estimate to lift shadows.
        val small = Bitmap.createScaledBitmap(
            src, max(1, src.width / 16), max(1, src.height / 16), true
        )
        val bg = Bitmap.createScaledBitmap(small, src.width, src.height, true)
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height
        val px = IntArray(w * h)
        val bp = IntArray(w * h)
        out.getPixels(px, 0, w, 0, 0, w, h)
        bg.getPixels(bp, 0, w, 0, 0, w, h)
        for (i in px.indices) {
            var r = (px[i] shr 16) and 0xFF
            var g = (px[i] shr 8) and 0xFF
            var b = px[i] and 0xFF
            val br = max(1, (bp[i] shr 16) and 0xFF)
            val bgc = max(1, (bp[i] shr 8) and 0xFF)
            val bb = max(1, bp[i] and 0xFF)
            r = min(255, r * 235 / br)
            g = min(255, g * 235 / bgc)
            b = min(255, b * 235 / bb)
            px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        out.setPixels(px, 0, w, 0, 0, w, h)
        return out
    }

    private fun sharpen(src: Bitmap): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width
        val h = out.height
        if (w < 3 || h < 3) return out
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val result = px.copyOf()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * w + x
                var r = 0
                var g = 0
                var b = 0
                val kernel = intArrayOf(0, -1, 0, -1, 5, -1, 0, -1, 0)
                var k = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val c = px[(y + dy) * w + x + dx]
                        r += ((c shr 16) and 0xFF) * kernel[k]
                        g += ((c shr 8) and 0xFF) * kernel[k]
                        b += (c and 0xFF) * kernel[k]
                        k++
                    }
                }
                result[i] = (0xFF shl 24) or
                    (r.coerceIn(0, 255) shl 16) or
                    (g.coerceIn(0, 255) shl 8) or
                    b.coerceIn(0, 255)
            }
        }
        out.setPixels(result, 0, w, 0, 0, w, h)
        return out
    }

    fun rotate(src: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix()
        matrix.postRotate(degrees)
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, matrix, true)
    }

    fun savePdf(pages: List<Bitmap>, outFile: File): Boolean {
        if (pages.isEmpty()) return false
        val doc = PdfDocument()
        val pageW = 595
        val pageH = 842
        pages.forEachIndexed { index, bmp ->
            val info = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
            val page = doc.startPage(info)
            val scale = min(pageW.toFloat() / bmp.width, pageH.toFloat() / bmp.height)
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val matrix = Matrix()
            matrix.postScale(scale, scale)
            matrix.postTranslate((pageW - dw) / 2f, (pageH - dh) / 2f)
            page.canvas.drawBitmap(bmp, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
            doc.finishPage(page)
        }
        return try {
            FileOutputStream(outFile).use { doc.writeTo(it) }
            true
        } catch (e: Exception) {
            false
        } finally {
            doc.close()
        }
    }
}
