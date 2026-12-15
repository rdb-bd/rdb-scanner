package bd.rdb.scanner;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** Drawing surface (signature/annotation) and 4-corner crop editor. */
    // Drawing surface for signature and annotation.
    class DrawView extends View {
        int dpPx(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
        final Bitmap base;
        final List<Path> paths = new ArrayList<>();
        final List<Integer> pathColors = new ArrayList<>();
        Path current;
        int color = 0xFF141613;
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        DrawView(android.content.Context ctx, Bitmap base) {
            super(ctx);
            this.base = base;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setColor(int c) { color = c; }
        void clear() { paths.clear(); pathColors.clear(); invalidate(); }
        void undo() {
            if (!paths.isEmpty()) {
                paths.remove(paths.size() - 1);
                pathColors.remove(pathColors.size() - 1);
                invalidate();
            }
        }

        float scaleX() { return base == null ? 1f : (float) getWidth() / base.getWidth(); }
        float scaleY() { return base == null ? 1f : (float) getHeight() / base.getHeight(); }
        float drawScale() { return Math.min(scaleX(), scaleY()); }
        float offsetX() { return base == null ? 0 : (getWidth() - base.getWidth() * drawScale()) / 2f; }
        float offsetY() { return base == null ? 0 : (getHeight() - base.getHeight() * drawScale()) / 2f; }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (base != null) {
                canvas.save();
                canvas.translate(offsetX(), offsetY());
                canvas.scale(drawScale(), drawScale());
                canvas.drawBitmap(base, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
                canvas.restore();
            }
            paint.setStrokeWidth(dpPx(3));
            for (int i = 0; i < paths.size(); i++) {
                paint.setColor(pathColors.get(i));
                canvas.drawPath(paths.get(i), paint);
            }
            if (current != null) {
                paint.setColor(color);
                canvas.drawPath(current, paint);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    current = new Path();
                    current.moveTo(x, y);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (current != null) current.lineTo(x, y);
                    break;
                case MotionEvent.ACTION_UP:
                    if (current != null) {
                        paths.add(current);
                        pathColors.add(color);
                        current = null;
                    }
                    break;
            }
            invalidate();
            return true;
        }

        Bitmap renderTransparent() {
            Bitmap out = Bitmap.createBitmap(Math.max(1, getWidth()), Math.max(1, getHeight()),
                    Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            paint.setStrokeWidth(dpPx(3));
            for (int i = 0; i < paths.size(); i++) {
                paint.setColor(pathColors.get(i));
                canvas.drawPath(paths.get(i), paint);
            }
            return trimTransparent(out);
        }

        Bitmap trimTransparent(Bitmap bmp) {
            int w = bmp.getWidth(), h = bmp.getHeight();
            int left = w, right = -1, top = h, bottom = -1;
            int[] px = new int[w * h];
            bmp.getPixels(px, 0, w, 0, 0, w, h);
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    if (Color.alpha(px[y * w + x]) > 10) {
                        if (x < left) left = x;
                        if (x > right) right = x;
                        if (y < top) top = y;
                        if (y > bottom) bottom = y;
                    }
            if (right < 0) return bmp;
            int pad = dpPx(8);
            left = Math.max(0, left - pad); top = Math.max(0, top - pad);
            right = Math.min(w - 1, right + pad); bottom = Math.min(h - 1, bottom + pad);
            return Bitmap.createBitmap(bmp, left, top, right - left + 1, bottom - top + 1);
        }

        Bitmap renderFlattened() {
            Bitmap out = base.copy(Bitmap.Config.ARGB_8888, true);
            Canvas canvas = new Canvas(out);
            float s = drawScale();
            paint.setStrokeWidth(dpPx(3) / Math.max(0.01f, s));
            for (int i = 0; i < paths.size(); i++) {
                paint.setColor(pathColors.get(i));
                Path scaled = new Path(paths.get(i));
                Matrix m = new Matrix();
                m.postTranslate(-offsetX(), -offsetY());
                m.postScale(1f / s, 1f / s);
                scaled.transform(m);
                canvas.drawPath(scaled, paint);
            }
            return out;
        }
    }

    // Four draggable corners for perspective crop.
    class CropView extends View {
        int dpPx(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
        final Bitmap bmp;
        final float[][] corners = new float[4][2]; // TL TR BR BL in bitmap coords
        int dragging = -1;

        CropView(android.content.Context ctx, Bitmap bmp) {
            super(ctx);
            this.bmp = bmp;
            float mx = bmp.getWidth() * 0.08f, my = bmp.getHeight() * 0.08f;
            corners[0] = new float[]{mx, my};
            corners[1] = new float[]{bmp.getWidth() - mx, my};
            corners[2] = new float[]{bmp.getWidth() - mx, bmp.getHeight() - my};
            corners[3] = new float[]{mx, bmp.getHeight() - my};
        }

        float scale() {
            return Math.min((float) getWidth() / bmp.getWidth(),
                    (float) getHeight() / bmp.getHeight());
        }
        float offsetX() { return (getWidth() - bmp.getWidth() * scale()) / 2f; }
        float offsetY() { return (getHeight() - bmp.getHeight() * scale()) / 2f; }
        float viewX(float bx) { return offsetX() + bx * scale(); }
        float viewY(float by) { return offsetY() + by * scale(); }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.translate(offsetX(), offsetY());
            canvas.scale(scale(), scale());
            canvas.drawBitmap(bmp, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
            canvas.restore();
            Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
            line.setColor(MainActivity.TEAL);
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(dpPx(2));
            Path quad = new Path();
            quad.moveTo(viewX(corners[0][0]), viewY(corners[0][1]));
            for (int i = 1; i < 4; i++) quad.lineTo(viewX(corners[i][0]), viewY(corners[i][1]));
            quad.close();
            canvas.drawPath(quad, line);
            Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
            dot.setColor(MainActivity.TEAL);
            Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
            ring.setColor(Color.WHITE);
            for (float[] c : corners) {
                canvas.drawCircle(viewX(c[0]), viewY(c[1]), dpPx(16), ring);
                canvas.drawCircle(viewX(c[0]), viewY(c[1]), dpPx(11), dot);
            }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    dragging = -1;
                    double best = dpPx(48);
                    for (int i = 0; i < 4; i++) {
                        double d = Math.hypot(x - viewX(corners[i][0]), y - viewY(corners[i][1]));
                        if (d < best) { best = d; dragging = i; }
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (dragging >= 0) {
                        corners[dragging][0] = Math.max(0, Math.min(bmp.getWidth(),
                                (x - offsetX()) / scale()));
                        corners[dragging][1] = Math.max(0, Math.min(bmp.getHeight(),
                                (y - offsetY()) / scale()));
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    dragging = -1;
                    break;
            }
            return true;
        }

        Bitmap renderCropped() {
            double top = ImageOps.dist(corners[0], corners[1]);
            double bottom = ImageOps.dist(corners[3], corners[2]);
            double left = ImageOps.dist(corners[0], corners[3]);
            double right = ImageOps.dist(corners[1], corners[2]);
            int outW = (int) Math.min(MainActivity.MAX_IMAGE_DIM, (top + bottom) / 2);
            int outH = (int) Math.min(MainActivity.MAX_IMAGE_DIM, (left + right) / 2);
            if (outW < 100 || outH < 100) return null;
            float[] src = {corners[0][0], corners[0][1], corners[1][0], corners[1][1],
                    corners[2][0], corners[2][1], corners[3][0], corners[3][1]};
            float[] dst = {0, 0, outW, 0, outW, outH, 0, outH};
            Matrix m = new Matrix();
            if (!m.setPolyToPoly(src, 0, dst, 0, 4)) return null;
            Bitmap out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(out);
            canvas.drawColor(Color.WHITE);
            canvas.drawBitmap(bmp, m, new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
            return out;
        }
    }

/** Drawn icons, no image files needed. */
final class Views {
    private Views() { }

    static Bitmap iconBitmap(int type, int color, int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.07f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float s = size;
        switch (type) {
            case MainActivity.ICON_SCAN: {
                float m = s * 0.18f, l = s * 0.24f;
                c.drawLine(m, m + l, m, m, p); c.drawLine(m, m, m + l, m, p);
                c.drawLine(s - m - l, m, s - m, m, p); c.drawLine(s - m, m, s - m, m + l, p);
                c.drawLine(s - m, s - m - l, s - m, s - m, p); c.drawLine(s - m, s - m, s - m - l, s - m, p);
                c.drawLine(m + l, s - m, m, s - m, p); c.drawLine(m, s - m, m, s - m - l, p);
                c.drawLine(s * 0.3f, s * 0.5f, s * 0.7f, s * 0.5f, p);
                break;
            }
            case MainActivity.ICON_PDF: case MainActivity.ICON_FILES: {
                RectF r = new RectF(s * 0.26f, s * 0.14f, s * 0.74f, s * 0.86f);
                c.drawRoundRect(r, s * 0.06f, s * 0.06f, p);
                if (type == MainActivity.ICON_PDF) {
                    p.setStyle(Paint.Style.FILL);
                    p.setTextSize(s * 0.24f);
                    p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                    p.setTextAlign(Paint.Align.CENTER);
                    c.drawText("PDF", s * 0.5f, s * 0.6f, p);
                } else {
                    c.drawLine(s * 0.38f, s * 0.38f, s * 0.62f, s * 0.38f, p);
                    c.drawLine(s * 0.38f, s * 0.52f, s * 0.62f, s * 0.52f, p);
                    c.drawLine(s * 0.38f, s * 0.66f, s * 0.54f, s * 0.66f, p);
                }
                break;
            }
            case MainActivity.ICON_IMAGE: {
                RectF r = new RectF(s * 0.14f, s * 0.2f, s * 0.86f, s * 0.8f);
                c.drawRoundRect(r, s * 0.06f, s * 0.06f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(s * 0.34f, s * 0.38f, s * 0.07f, p);
                Path path = new Path();
                path.moveTo(s * 0.18f, s * 0.76f);
                path.lineTo(s * 0.44f, s * 0.48f);
                path.lineTo(s * 0.6f, s * 0.64f);
                path.lineTo(s * 0.7f, s * 0.54f);
                path.lineTo(s * 0.82f, s * 0.76f);
                path.close();
                c.drawPath(path, p);
                break;
            }
            case MainActivity.ICON_FOLDER: {
                Path path = new Path();
                path.moveTo(s * 0.14f, s * 0.3f);
                path.lineTo(s * 0.42f, s * 0.3f);
                path.lineTo(s * 0.52f, s * 0.42f);
                path.lineTo(s * 0.86f, s * 0.42f);
                path.lineTo(s * 0.86f, s * 0.76f);
                path.lineTo(s * 0.14f, s * 0.76f);
                path.close();
                c.drawPath(path, p);
                break;
            }
            case MainActivity.ICON_ID: {
                RectF r = new RectF(s * 0.12f, s * 0.24f, s * 0.88f, s * 0.76f);
                c.drawRoundRect(r, s * 0.06f, s * 0.06f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(s * 0.32f, s * 0.44f, s * 0.09f, p);
                c.drawRoundRect(new RectF(s * 0.2f, s * 0.58f, s * 0.44f, s * 0.68f), s * 0.04f, s * 0.04f, p);
                p.setStyle(Paint.Style.STROKE);
                c.drawLine(s * 0.54f, s * 0.4f, s * 0.78f, s * 0.4f, p);
                c.drawLine(s * 0.54f, s * 0.54f, s * 0.78f, s * 0.54f, p);
                break;
            }
            case MainActivity.ICON_TEXT: {
                p.setStyle(Paint.Style.FILL);
                p.setTextSize(s * 0.72f);
                p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText("T", s * 0.5f, s * 0.76f, p);
                break;
            }
            case MainActivity.ICON_HEART: {
                p.setStyle(Paint.Style.FILL);
                Path path = new Path();
                path.moveTo(s * 0.5f, s * 0.84f);
                path.cubicTo(s * 0.1f, s * 0.56f, s * 0.16f, s * 0.16f, s * 0.38f, s * 0.16f);
                path.cubicTo(s * 0.46f, s * 0.16f, s * 0.5f, s * 0.24f, s * 0.5f, s * 0.3f);
                path.cubicTo(s * 0.5f, s * 0.24f, s * 0.54f, s * 0.16f, s * 0.62f, s * 0.16f);
                path.cubicTo(s * 0.84f, s * 0.16f, s * 0.9f, s * 0.56f, s * 0.5f, s * 0.84f);
                c.drawPath(path, p);
                break;
            }
            case MainActivity.ICON_GRID: {
                p.setStyle(Paint.Style.FILL);
                float m = s * 0.18f, g = s * 0.08f, w = (s - 2 * m - g) / 2;
                c.drawRoundRect(new RectF(m, m, m + w, m + w), s * 0.05f, s * 0.05f, p);
                c.drawRoundRect(new RectF(m + w + g, m, s - m, m + w), s * 0.05f, s * 0.05f, p);
                c.drawRoundRect(new RectF(m, m + w + g, m + w, s - m), s * 0.05f, s * 0.05f, p);
                c.drawRoundRect(new RectF(m + w + g, m + w + g, s - m, s - m), s * 0.05f, s * 0.05f, p);
                break;
            }
            case MainActivity.ICON_CAMERA: {
                RectF r = new RectF(s * 0.1f, s * 0.3f, s * 0.9f, s * 0.78f);
                c.drawRoundRect(r, s * 0.08f, s * 0.08f, p);
                c.drawLine(s * 0.36f, s * 0.3f, s * 0.44f, s * 0.18f, p);
                c.drawLine(s * 0.44f, s * 0.18f, s * 0.6f, s * 0.18f, p);
                c.drawLine(s * 0.6f, s * 0.18f, s * 0.68f, s * 0.3f, p);
                c.drawCircle(s * 0.5f, s * 0.54f, s * 0.15f, p);
                break;
            }
            case MainActivity.ICON_HOME: {
                Path path = new Path();
                path.moveTo(s * 0.16f, s * 0.48f);
                path.lineTo(s * 0.5f, s * 0.16f);
                path.lineTo(s * 0.84f, s * 0.48f);
                c.drawPath(path, p);
                c.drawLine(s * 0.26f, s * 0.42f, s * 0.26f, s * 0.84f, p);
                c.drawLine(s * 0.26f, s * 0.84f, s * 0.74f, s * 0.84f, p);
                c.drawLine(s * 0.74f, s * 0.84f, s * 0.74f, s * 0.42f, p);
                break;
            }
            case MainActivity.ICON_ME: {
                c.drawCircle(s * 0.5f, s * 0.34f, s * 0.17f, p);
                Path path = new Path();
                path.moveTo(s * 0.18f, s * 0.86f);
                path.cubicTo(s * 0.22f, s * 0.62f, s * 0.78f, s * 0.62f, s * 0.82f, s * 0.86f);
                c.drawPath(path, p);
                break;
            }
        }
        return bmp;
    }

}
