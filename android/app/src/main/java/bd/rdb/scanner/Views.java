package bd.rdb.scanner;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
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

