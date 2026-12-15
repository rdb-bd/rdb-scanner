package bd.rdb.scanner;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.ExifInterface;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** Image operations: orientation fix, auto crop, filters. */
class ImageOps {
    // Fix camera/gallery photo direction (EXIF) and cap size so pages
    // never appear sideways and editing never runs out of memory.
    static void normalizeCaptured(File f) {
        try {
            int orientation = new ExifInterface(f.getAbsolutePath())
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Bitmap bmp = decodeScaled(f, MainActivity.MAX_IMAGE_DIM);
            if (bmp == null) return;
            saveBitmap(applyOrientation(bmp, orientation), f);
        } catch (Exception ignored) { }
    }

    static void copyImage(android.app.Activity act, Uri u, File dest) {
        try {
            int orientation = ExifInterface.ORIENTATION_NORMAL;
            try (InputStream in = act.getContentResolver().openInputStream(u)) {
                if (in != null) orientation = new ExifInterface(in)
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            } catch (Exception ignored) { }
            Bitmap bmp;
            try (InputStream in = act.getContentResolver().openInputStream(u)) {
                bmp = BitmapFactory.decodeStream(in);
            }
            if (bmp == null) return;
            bmp = capSize(bmp, MainActivity.MAX_IMAGE_DIM);
            bmp = applyOrientation(bmp, orientation);
            saveBitmap(bmp, dest);
        } catch (Exception ignored) { }
    }

    static Bitmap capSize(Bitmap bmp, int maxDim) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int m = Math.max(w, h);
        if (m <= maxDim) return bmp;
        float s = (float) maxDim / m;
        return Bitmap.createScaledBitmap(bmp, Math.round(w * s), Math.round(h * s), true);
    }

    static Bitmap applyOrientation(Bitmap bmp, int orientation) {
        Matrix m = new Matrix();
        switch (orientation) {
            case ExifInterface.ORIENTATION_ROTATE_90: m.postRotate(90); break;
            case ExifInterface.ORIENTATION_ROTATE_180: m.postRotate(180); break;
            case ExifInterface.ORIENTATION_ROTATE_270: m.postRotate(270); break;
            case ExifInterface.ORIENTATION_FLIP_HORIZONTAL: m.postScale(-1, 1); break;
            case ExifInterface.ORIENTATION_FLIP_VERTICAL: m.postScale(1, -1); break;
            default: return bmp;
        }
        return Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
    }

    static Bitmap decodeScaled(File f, int maxDim) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int scale = 1;
        while (Math.max(o.outWidth, o.outHeight) / scale > maxDim) scale *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = scale;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
    }

    static void saveBitmap(Bitmap bmp, File f) {
        try (OutputStream out = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out);
        } catch (Exception ignored) { }
    }

    static void rotatePage(File f) {
        Bitmap bmp = decodeScaled(f, MainActivity.MAX_IMAGE_DIM);
        if (bmp == null) return;
        Matrix m = new Matrix(); m.postRotate(90);
        Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        saveBitmap(out, f);
    }

    // Auto crop: detect the document edges and straighten it, like a scanner.
    // Falls back to trimming white margins when no document is found.
    static void autoTrim(android.app.Activity act, File f) {
        if (!autoCropDocument(f)) trimMargins(act, f);
    }

    static boolean autoCropDocument(File f) {
        Bitmap small = decodeScaled(f, 600);
        if (small == null) return false;
        float[][] edgeQuad = detectEdgeQuad(small);
        if (edgeQuad != null && warpQuad(f, edgeQuad, small.getWidth(), small.getHeight()))
            return true;
        int w = small.getWidth(), h = small.getHeight();
        int[] pixels = new int[w * h];
        small.getPixels(pixels, 0, w, 0, 0, w, h);
        int[] lum = new int[w * h];
        int[] hist = new int[256];
        for (int i = 0; i < pixels.length; i++) {
            int px = pixels[i];
            int l = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000;
            lum[i] = l;
            hist[l]++;
        }
        // Otsu threshold: separates bright paper from darker background.
        long total = pixels.length;
        long sum = 0;
        for (int i = 0; i < 256; i++) sum += (long) i * hist[i];
        long sumB = 0, wB = 0;
        double maxVar = -1;
        int threshold = 140;
        for (int i = 0; i < 256; i++) {
            wB += hist[i];
            if (wB == 0) continue;
            long wF = total - wB;
            if (wF == 0) break;
            sumB += (long) i * hist[i];
            double mB = (double) sumB / wB;
            double mF = (double) (sum - sumB) / wF;
            double var = (double) wB * wF * (mB - mF) * (mB - mF);
            if (var > maxVar) { maxVar = var; threshold = i; }
        }
        threshold = Math.max(100, Math.min(200, threshold));
        // Row/column density of bright pixels, to ignore glare and noise.
        int[] rowCount = new int[h];
        int[] colCount = new int[w];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++)
                if (lum[y * w + x] > threshold) { rowCount[y]++; colCount[x]++; }
        // Document corners: extreme bright points.
        float[] tl = null, tr = null, br = null, bl = null;
        double bestTl = 1e18, bestTr = -1e18, bestBr = -1e18, bestBl = 1e18;
        for (int y = 0; y < h; y++) {
            if (rowCount[y] < w * 0.04) continue;
            for (int x = 0; x < w; x++) {
                if (colCount[x] < h * 0.04) continue;
                if (lum[y * w + x] <= threshold) continue;
                double sumXY = x + y, diffXY = x - y;
                if (sumXY < bestTl) { bestTl = sumXY; tl = new float[]{x, y}; }
                if (diffXY > bestTr) { bestTr = diffXY; tr = new float[]{x, y}; }
                if (sumXY > bestBr) { bestBr = sumXY; br = new float[]{x, y}; }
                if (diffXY < bestBl) { bestBl = diffXY; bl = new float[]{x, y}; }
            }
        }
        if (tl == null || tr == null || br == null || bl == null) return false;
        double area = Math.abs(
                tl[0] * tr[1] + tr[0] * br[1] + br[0] * bl[1] + bl[0] * tl[1]
              - tr[0] * tl[1] - br[0] * tr[1] - bl[0] * br[1] - tl[0] * bl[1]) / 2.0;
        double ratio = area / (w * h);
        if (ratio < 0.22 || ratio > 0.985) return false;
        double topEdge = dist(tl, tr), bottomEdge = dist(bl, br);
        double leftEdge = dist(tl, bl), rightEdge = dist(tr, br);
        if (topEdge < w * 0.25 || bottomEdge < w * 0.25
                || leftEdge < h * 0.25 || rightEdge < h * 0.25) return false;
        // Warp the detected quadrilateral to a straight rectangle.
        Bitmap full = decodeScaled(f, MainActivity.MAX_IMAGE_DIM);
        if (full == null) return false;
        float sx = (float) full.getWidth() / w, sy = (float) full.getHeight() / h;
        float[] src = {
                tl[0] * sx, tl[1] * sy, tr[0] * sx, tr[1] * sy,
                br[0] * sx, br[1] * sy, bl[0] * sx, bl[1] * sy};
        int outW = (int) Math.min(MainActivity.MAX_IMAGE_DIM, (topEdge + bottomEdge) / 2 * sx);
        int outH = (int) Math.min(MainActivity.MAX_IMAGE_DIM, (leftEdge + rightEdge) / 2 * sy);
        if (outW < 200 || outH < 200) return false;
        float[] dst = {0, 0, outW, 0, outW, outH, 0, outH};
        Matrix m = new Matrix();
        if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return false;
        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(full, m, paint);
        saveBitmap(out, f);
        return true;
    }


    // ---------- Edge-based document detection (scanner-grade auto crop) ----------
    // Sobel edges -> convex hull -> simplify to 4 corners. Works on coloured
    // headers, shadows and busy backgrounds where brightness threshold fails.
    static float[][] detectEdgeQuad(Bitmap small) {
        int w = small.getWidth(), h = small.getHeight();
        int[] pixels = new int[w * h];
        small.getPixels(pixels, 0, w, 0, 0, w, h);
        int[] lum = new int[w * h];
        for (int i = 0; i < pixels.length; i++) {
            int px = pixels[i];
            lum[i] = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000;
        }
        // Box blur twice to kill text texture, keep page borders.
        for (int pass = 0; pass < 2; pass++) {
            int[] blurred = new int[w * h];
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int sum = 0, count = 0;
                    for (int dy = -2; dy <= 2; dy++) {
                        int yy = y + dy;
                        if (yy < 0 || yy >= h) continue;
                        for (int dx = -2; dx <= 2; dx++) {
                            int xx = x + dx;
                            if (xx < 0 || xx >= w) continue;
                            sum += lum[yy * w + xx];
                            count++;
                        }
                    }
                    blurred[y * w + x] = sum / count;
                }
            }
            lum = blurred;
        }
        // Sobel edge magnitude; collect strong edge points away from frame.
        java.util.List<float[]> points = new java.util.ArrayList<>();
        int margin = Math.max(2, w / 100);
        for (int y = margin; y < h - margin; y++) {
            for (int x = margin; x < w - margin; x++) {
                int gx = -lum[(y - 1) * w + x - 1] - 2 * lum[y * w + x - 1] - lum[(y + 1) * w + x - 1]
                        + lum[(y - 1) * w + x + 1] + 2 * lum[y * w + x + 1] + lum[(y + 1) * w + x + 1];
                int gy = -lum[(y - 1) * w + x - 1] - 2 * lum[(y - 1) * w + x] - lum[(y - 1) * w + x + 1]
                        + lum[(y + 1) * w + x - 1] + 2 * lum[(y + 1) * w + x] + lum[(y + 1) * w + x + 1];
                int mag = Math.abs(gx) + Math.abs(gy);
                if (mag > 220) points.add(new float[]{x, y});
            }
        }
        if (points.size() < 200) return null;
        // Sample down for hull speed.
        java.util.List<float[]> sampled = new java.util.ArrayList<>();
        int step = Math.max(1, points.size() / 4000);
        for (int i = 0; i < points.size(); i += step) sampled.add(points.get(i));
        java.util.List<float[]> hull = convexHull(sampled);
        if (hull.size() < 4) return null;
        java.util.List<float[]> quad = simplifyToQuad(hull);
        if (quad == null || quad.size() != 4) return null;
        return orderCorners(quad);
    }

    static java.util.List<float[]> convexHull(java.util.List<float[]> pts) {
        pts.sort((a, b) -> a[0] != b[0] ? Float.compare(a[0], b[0]) : Float.compare(a[1], b[1]));
        java.util.List<float[]> lower = new java.util.ArrayList<>();
        for (float[] p : pts) {
            while (lower.size() >= 2 && cross(lower.get(lower.size() - 2),
                    lower.get(lower.size() - 1), p) <= 0) lower.remove(lower.size() - 1);
            lower.add(p);
        }
        java.util.List<float[]> upper = new java.util.ArrayList<>();
        for (int i = pts.size() - 1; i >= 0; i--) {
            float[] p = pts.get(i);
            while (upper.size() >= 2 && cross(upper.get(upper.size() - 2),
                    upper.get(upper.size() - 1), p) <= 0) upper.remove(upper.size() - 1);
            upper.add(p);
        }
        lower.remove(lower.size() - 1);
        upper.remove(upper.size() - 1);
        lower.addAll(upper);
        return lower;
    }

    static double cross(float[] o, float[] a, float[] b) {
        return (a[0] - o[0]) * (double) (b[1] - o[1]) - (a[1] - o[1]) * (double) (b[0] - o[0]);
    }

    // Douglas-Peucker on the closed hull with growing epsilon until 4 points.
    static java.util.List<float[]> simplifyToQuad(java.util.List<float[]> hull) {
        double perimeter = 0;
        for (int i = 0; i < hull.size(); i++)
            perimeter += dist(hull.get(i), hull.get((i + 1) % hull.size()));
        for (double eps = perimeter * 0.01; eps < perimeter * 0.25; eps *= 1.25) {
            java.util.List<float[]> approx = douglasPeuckerClosed(hull, eps);
            if (approx.size() == 4) return approx;
            if (approx.size() < 4) return null;
        }
        return null;
    }

    static java.util.List<float[]> douglasPeuckerClosed(java.util.List<float[]> hull, double eps) {
        int n = hull.size();
        boolean[] keep = new boolean[n];
        // Split ring at farthest pair approximation: start at 0 and farthest from it.
        int far = 0;
        double best = -1;
        for (int i = 1; i < n; i++) {
            double d = dist(hull.get(0), hull.get(i));
            if (d > best) { best = d; far = i; }
        }
        keep[0] = true;
        keep[far] = true;
        dpChain(hull, 0, far, eps, keep);
        dpChain(hull, far, n, eps, keep); // wraps through index 0 via modulo in accessor
        java.util.List<float[]> out = new java.util.ArrayList<>();
        for (int i = 0; i < n; i++) if (keep[i]) out.add(hull.get(i));
        return out;
    }

    static void dpChain(java.util.List<float[]> hull, int start, int end, double eps, boolean[] keep) {
        int n = hull.size();
        int length = end - start;
        if (length < 2) return;
        float[] a = hull.get(start % n);
        float[] b = hull.get(end % n);
        double maxDist = -1;
        int maxIdx = -1;
        for (int i = start + 1; i < end; i++) {
            double d = pointLineDist(hull.get(i % n), a, b);
            if (d > maxDist) { maxDist = d; maxIdx = i; }
        }
        if (maxDist > eps && maxIdx > 0) {
            keep[maxIdx % n] = true;
            dpChain(hull, start, maxIdx, eps, keep);
            dpChain(hull, maxIdx, end, eps, keep);
        }
    }

    static double pointLineDist(float[] p, float[] a, float[] b) {
        double dx = b[0] - a[0], dy = b[1] - a[1];
        double len = Math.sqrt(dx * dx + dy * dy);
        if (len == 0) return dist(p, a);
        return Math.abs(dy * p[0] - dx * p[1] + b[0] * a[1] - b[1] * a[0]) / len;
    }

    static float[][] orderCorners(java.util.List<float[]> quad) {
        float[] tl = null, tr = null, br = null, bl = null;
        double bestTl = 1e18, bestTr = -1e18, bestBr = -1e18, bestBl = 1e18;
        for (float[] p : quad) {
            double sum = p[0] + p[1], diff = p[0] - p[1];
            if (sum < bestTl) { bestTl = sum; tl = p; }
            if (diff > bestTr) { bestTr = diff; tr = p; }
            if (sum > bestBr) { bestBr = sum; br = p; }
            if (diff < bestBl) { bestBl = diff; bl = p; }
        }
        if (tl == null || tr == null || br == null || bl == null) return null;
        if (tl == tr || tl == br || tl == bl || tr == br || tr == bl || br == bl) return null;
        return new float[][]{tl, tr, br, bl};
    }

    static boolean warpQuad(File f, float[][] quad, int smallW, int smallH) {
        float[] tl = quad[0], tr = quad[1], br = quad[2], bl = quad[3];
        double area = Math.abs(
                tl[0] * tr[1] + tr[0] * br[1] + br[0] * bl[1] + bl[0] * tl[1]
              - tr[0] * tl[1] - br[0] * tr[1] - bl[0] * br[1] - tl[0] * bl[1]) / 2.0;
        double ratio = area / (smallW * smallH);
        if (ratio < 0.18 || ratio > 0.995) return false;
        double topEdge = dist(tl, tr), bottomEdge = dist(bl, br);
        double leftEdge = dist(tl, bl), rightEdge = dist(tr, br);
        if (topEdge < smallW * 0.2 || bottomEdge < smallW * 0.2
                || leftEdge < smallH * 0.2 || rightEdge < smallH * 0.2) return false;
        Bitmap full = decodeScaled(f, MainActivity.MAX_IMAGE_DIM);
        if (full == null) return false;
        float sx = (float) full.getWidth() / smallW, sy = (float) full.getHeight() / smallH;
        float[] src = {tl[0] * sx, tl[1] * sy, tr[0] * sx, tr[1] * sy,
                br[0] * sx, br[1] * sy, bl[0] * sx, bl[1] * sy};
        int outW = (int) Math.min(MainActivity.MAX_IMAGE_DIM, (topEdge + bottomEdge) / 2 * sx);
        int outH = (int) Math.min(MainActivity.MAX_IMAGE_DIM, (leftEdge + rightEdge) / 2 * sy);
        if (outW < 200 || outH < 200) return false;
        float[] dst = {0, 0, outW, 0, outW, outH, 0, outH};
        Matrix m = new Matrix();
        if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return false;
        Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.WHITE);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        c.drawBitmap(full, m, paint);
        // Page-like: portrait orientation.
        if (outW > outH * 1.15) {
            Matrix rot = new Matrix();
            rot.postRotate(90);
            out = Bitmap.createBitmap(out, 0, 0, outW, outH, rot, true);
        }
        saveBitmap(out, f);
        return true;
    }

    static double dist(float[] a, float[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1];
        return Math.sqrt(dx * dx + dy * dy);
    }

    // Trim empty white margins around the document.
    static void trimMargins(android.app.Activity act, File f) {
        Bitmap small = decodeScaled(f, 800);
        if (small == null) return;
        int w = small.getWidth(), h = small.getHeight();
        int left = w, right = -1, top = h, bottom = -1;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            small.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int p = row[x];
                int lum = (Color.red(p) * 299 + Color.green(p) * 587 + Color.blue(p) * 114) / 1000;
                if (lum < 205) {
                    if (x < left) left = x;
                    if (x > right) right = x;
                    if (y < top) top = y;
                    if (y > bottom) bottom = y;
                }
            }
        }
        if (right < 0) { ((MainActivity) act).toast(((MainActivity) act).t("Nothing to crop", "ক্রপ করার কিছু নেই")); return; }
        int padX = Math.max(2, w / 100), padY = Math.max(2, h / 100);
        left = Math.max(0, left - padX); top = Math.max(0, top - padY);
        right = Math.min(w - 1, right + padX); bottom = Math.min(h - 1, bottom + padY);
        if (left == 0 && top == 0 && right == w - 1 && bottom == h - 1) {
            ((MainActivity) act).toast(((MainActivity) act).t("No margins found", "মার্জিন পাওয়া যায়নি"));
            return;
        }
        Bitmap full = decodeScaled(f, MainActivity.MAX_IMAGE_DIM);
        if (full == null) return;
        float sx = (float) full.getWidth() / w, sy = (float) full.getHeight() / h;
        int fx = (int) (left * sx), fy = (int) (top * sy);
        int fw = Math.min(full.getWidth() - fx, (int) ((right - left + 1) * sx));
        int fh = Math.min(full.getHeight() - fy, (int) ((bottom - top + 1) * sy));
        if (fw <= 0 || fh <= 0) return;
        saveBitmap(Bitmap.createBitmap(full, fx, fy, fw, fh), f);
        ((MainActivity) act).toast(((MainActivity) act).t("Margins cropped", "মার্জিন কাটা হয়েছে"));
    }

    static void applyFilter(File f, int mode) {
        if (mode == 7) {          // Magic Pro: no shadow + magic color + sharpen
            applyFilter(f, 5);
            applyFilter(f, 4);
            applyFilter(f, 6);
            return;
        }
        Bitmap src = decodeScaled(f, MainActivity.MAX_IMAGE_DIM);
        if (src == null) return;
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint();
        ColorMatrix cm = new ColorMatrix();
        if (mode == 0) {          // enhance: contrast + saturation + slight brighten
            cm.setSaturation(1.25f);
            float contrast = 1.35f, bright = 12f;
            ColorMatrix cc = new ColorMatrix(new float[]{
                    contrast, 0, 0, 0, bright - 128 * (contrast - 1),
                    0, contrast, 0, 0, bright - 128 * (contrast - 1),
                    0, 0, contrast, 0, bright - 128 * (contrast - 1),
                    0, 0, 0, 1, 0});
            cm.postConcat(cc);
        } else if (mode == 1) {   // grayscale
            cm.setSaturation(0f);
        } else if (mode == 2) {   // black & white: gray + hard contrast
            cm.setSaturation(0f);
            float contrast = 2.2f;
            ColorMatrix cc = new ColorMatrix(new float[]{
                    contrast, 0, 0, 0, -128 * (contrast - 1) + 30,
                    0, contrast, 0, 0, -128 * (contrast - 1) + 30,
                    0, 0, contrast, 0, -128 * (contrast - 1) + 30,
                    0, 0, 0, 1, 0});
            cm.postConcat(cc);
        } else if (mode == 3) {   // brighten
            cm.set(new float[]{1.15f, 0, 0, 0, 25, 0, 1.15f, 0, 0, 25, 0, 0, 1.15f, 0, 25, 0, 0, 0, 1, 0});
        } else if (mode == 4) {   // magic color: strong contrast + saturation
            cm.setSaturation(1.6f);
            float contrast = 1.55f;
            ColorMatrix cc = new ColorMatrix(new float[]{
                    contrast, 0, 0, 0, 18 - 128 * (contrast - 1),
                    0, contrast, 0, 0, 18 - 128 * (contrast - 1),
                    0, 0, contrast, 0, 18 - 128 * (contrast - 1),
                    0, 0, 0, 1, 0});
            cm.postConcat(cc);
        }
        if (mode == 5) { saveBitmap(removeShadow(src), f); return; }
        if (mode == 6) { saveBitmap(sharpen(src), f); return; }
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        c.drawBitmap(src, 0, 0, p);
        saveBitmap(out, f);
        if (mode == 4) saveBitmap(sharpen(decodeScaled(f, MainActivity.MAX_IMAGE_DIM)), f);
    }

    // Divide by a blurred background estimate to remove shadows and glare.
    static Bitmap removeShadow(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        Bitmap small = Bitmap.createScaledBitmap(src, Math.max(1, w / 24), Math.max(1, h / 24), true);
        Bitmap bg = Bitmap.createScaledBitmap(small, w, h, true);
        int[] px = new int[w * h];
        int[] bgPx = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        bg.getPixels(bgPx, 0, w, 0, 0, w, h);
        for (int i = 0; i < px.length; i++) {
            int r = channel(Color.red(px[i]), Color.red(bgPx[i]));
            int g = channel(Color.green(px[i]), Color.green(bgPx[i]));
            int b = channel(Color.blue(px[i]), Color.blue(bgPx[i]));
            px[i] = Color.rgb(r, g, b);
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return out;
    }

    static int channel(int value, int background) {
        if (background < 40) background = 40;
        return Math.max(0, Math.min(255, value * 245 / background));
    }

    static Bitmap sharpen(Bitmap src) {
        if (src == null) return null;
        int w = src.getWidth(), h = src.getHeight();
        int[] px = new int[w * h];
        int[] out = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) { out[i] = px[i]; continue; }
                int r = 5 * Color.red(px[i]) - Color.red(px[i - 1]) - Color.red(px[i + 1])
                        - Color.red(px[i - w]) - Color.red(px[i + w]);
                int g = 5 * Color.green(px[i]) - Color.green(px[i - 1]) - Color.green(px[i + 1])
                        - Color.green(px[i - w]) - Color.green(px[i + w]);
                int b = 5 * Color.blue(px[i]) - Color.blue(px[i - 1]) - Color.blue(px[i + 1])
                        - Color.blue(px[i - w]) - Color.blue(px[i + w]);
                out[i] = Color.rgb(clamp255(r), clamp255(g), clamp255(b));
            }
        }
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.setPixels(out, 0, w, 0, 0, w, h);
        return bmp;
    }

    static int clamp255(int v) { return Math.max(0, Math.min(255, v)); }

}
