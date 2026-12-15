package bd.rdb.scanner;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** Preview-after-capture and document-view screens (CamScanner-style flow). */
final class Screens {
    private Screens() { }

    // ---------- Preview after capture (CamScanner-style) ----------

    static void showPreview(MainActivity a) {
        a.screenState = "preview";
        List<File> pgs = a.pages(a.currentDoc);
        if (pgs.isEmpty()) { a.showTab(MainActivity.TAB_HOME); return; }
        a.currentPage = Math.max(0, Math.min(a.currentPage, pgs.size() - 1));
        a.bottomNav.setVisibility(View.GONE);
        a.fab.setVisibility(View.GONE);
        a.selectionBar.setVisibility(View.GONE);
        a.content.removeAllViews();

        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(0xFF141414);
        page.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(a.dp(10), a.dp(12), a.dp(14), a.dp(8));
        TextView backBtn = a.text("←", 28, Color.WHITE, false);
        backBtn.setPadding(a.dp(8), 0, a.dp(12), 0);
        backBtn.setOnClickListener(v -> showDoc(a));
        head.addView(backBtn);
        TextView title = a.text(a.currentDoc.getName(), 18, Color.WHITE, false);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(title);
        File orig = new File(a.currentDoc, "orig-" + pgs.get(a.currentPage).getName());
        if (orig.exists()) {
            Button compare = a.button(a.compareOriginal ? a.t("Result", "ফলাফল") : a.t("Compare", "তুলনা"),
                    0xFF333333, Color.WHITE);
            compare.setOnClickListener(v -> { a.compareOriginal = !a.compareOriginal; showPreview(a); });
            head.addView(compare);
        }
        page.addView(head);

        FrameLayout frame = new FrameLayout(a);
        frame.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        ImageView preview = new ImageView(a);
        File shown = (a.compareOriginal && orig.exists()) ? orig : pgs.get(a.currentPage);
        preview.setImageBitmap(ImageOps.decodeScaled(shown, 1600));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        frame.addView(preview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        TextView delBtn = a.text("✕", 18, Color.WHITE, true);
        delBtn.setBackground(a.rounded(0xAA555555, 16));
        delBtn.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4));
        FrameLayout.LayoutParams delLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        delLp.gravity = Gravity.TOP | Gravity.START;
        delLp.setMargins(a.dp(14), a.dp(10), 0, 0);
        delBtn.setLayoutParams(delLp);
        delBtn.setOnClickListener(v -> {
            pgs.get(a.currentPage).delete();
            orig.delete();
            a.renumber();
            if (a.pages(a.currentDoc).isEmpty()) { a.currentDoc.delete(); a.showTab(MainActivity.TAB_HOME); }
            else showPreview(a);
        });
        frame.addView(delBtn);
        page.addView(frame);

        LinearLayout pager = new LinearLayout(a);
        pager.setOrientation(LinearLayout.HORIZONTAL);
        pager.setGravity(Gravity.CENTER);
        pager.setPadding(0, a.dp(8), 0, a.dp(4));
        TextView prev = a.text("‹", 30, Color.WHITE, false);
        prev.setPadding(a.dp(20), 0, a.dp(20), 0);
        prev.setOnClickListener(v -> {
            if (a.currentPage > 0) { a.currentPage--; a.compareOriginal = false; showPreview(a); }
        });
        pager.addView(prev);
        pager.addView(a.text((a.currentPage + 1) + "/" + pgs.size(), 16, Color.WHITE, false));
        TextView next = a.text("›", 30, Color.WHITE, false);
        next.setPadding(a.dp(20), 0, a.dp(20), 0);
        next.setOnClickListener(v -> {
            if (a.currentPage < pgs.size() - 1) { a.currentPage++; a.compareOriginal = false; showPreview(a); }
        });
        pager.addView(next);
        page.addView(pager);

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF1F1F1F);
        bar.setPadding(a.dp(6), a.dp(8), a.dp(6), a.dp(14));
        bar.addView(previewAction(a, MainActivity.ICON_CAMERA, a.t("Retake", "আবার তুলুন"), v -> {
            pgs.get(a.currentPage).delete();
            orig.delete();
            a.renumber();
            a.openCamera(MainActivity.MODE_BATCH);
        }));
        bar.addView(previewAction(a, MainActivity.ICON_SCAN, a.t("Left", "বামে"), v -> {
            rotatePageLeft(a, pgs.get(a.currentPage));
            showPreview(a);
        }));
        bar.addView(previewAction(a, MainActivity.ICON_GRID, a.t("Filter", "ফিল্টার"), v -> {
            a.afterEditAction = () -> showPreview(a);
            a.filterDialog(pgs.get(a.currentPage), false);
        }));
        bar.addView(previewAction(a, MainActivity.ICON_ID, a.t("Crop", "ক্রপ"), v -> {
            a.afterEditAction = () -> showPreview(a);
            a.manualCrop(pgs.get(a.currentPage));
        }));
        Button done = a.button("✓", MainActivity.TEAL, Color.WHITE);
        done.setTextSize(22);
        done.setPadding(a.dp(26), a.dp(8), a.dp(26), a.dp(8));
        done.setOnClickListener(v -> { a.compareOriginal = false; showDoc(a); });
        bar.addView(done);
        page.addView(bar);
        a.content.addView(page);
    }

    static LinearLayout previewAction(a, MainActivity a, int icon, String label, View.OnClickListener listener) {
        LinearLayout item = new LinearLayout(a);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        ImageView iv = new ImageView(a);
        iv.setImageBitmap(a.iconBitmap(icon, Color.WHITE, 120));
        iv.setLayoutParams(new LinearLayout.LayoutParams(a.dp(28), a.dp(28)));
        item.addView(iv);
        TextView tv = a.text(label, 13, Color.WHITE, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, a.dp(4), 0, 0);
        item.addView(tv);
        item.setOnClickListener(listener);
        return item;
    }

    static void returnFromEdit(MainActivity a) {
        if (a.afterEditAction != null) { Runnable r = a.afterEditAction; a.afterEditAction = null; r.run(); }
        else a.showEditor();
    }

    static void rotatePageLeft(MainActivity a, File f) {
        Bitmap bmp = ImageOps.decodeScaled(f, MainActivity.MAX_IMAGE_DIM);
        if (bmp == null) return;
        Matrix m = new Matrix();
        m.postRotate(-90);
        Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        ImageOps.saveBitmap(out, f);
    }

    // ---------- Document view (CamScanner-style) ----------
    static void showDoc(MainActivity a) {
        a.screenState = "doc";
        List<File> pgs = a.pages(a.currentDoc);
        if (pgs.isEmpty()) { a.showTab(MainActivity.TAB_HOME); return; }
        a.currentPage = Math.max(0, Math.min(a.currentPage, pgs.size() - 1));
        a.bottomNav.setVisibility(View.GONE);
        a.fab.setVisibility(View.GONE);
        a.selectionBar.setVisibility(View.GONE);
        a.content.removeAllViews();

        LinearLayout page = new LinearLayout(a);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(Color.WHITE);
        page.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(a.dp(10), a.dp(12), a.dp(12), a.dp(8));
        TextView backBtn = a.text("←", 28, MainActivity.INK, false);
        backBtn.setPadding(a.dp(8), 0, a.dp(10), 0);
        backBtn.setOnClickListener(v -> a.showTab(MainActivity.TAB_HOME));
        head.addView(backBtn);
        TextView title = a.text(a.currentDoc.getName(), 19, MainActivity.INK, false);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        title.setOnClickListener(v -> a.renameDoc(a.currentDoc));
        head.addView(title);
        Button tags = a.button(a.t("Tags +", "ট্যাগ +"), 0xFFFFFFFF, MainActivity.MUTED);
        tags.setOnClickListener(v -> tagsDialog(a));
        head.addView(tags);
        TextView menu = a.text("⋮", 26, MainActivity.INK, true);
        menu.setPadding(a.dp(12), 0, a.dp(4), 0);
        menu.setOnClickListener(v -> a.docOptions(a.currentDoc));
        head.addView(menu);
        page.addView(head);

        String tagText = readTags(a);
        if (!tagText.isEmpty()) {
            TextView tagView = a.text(tagText, 14, MainActivity.TEAL, false);
            tagView.setPadding(a.dp(20), 0, a.dp(20), a.dp(6));
            page.addView(tagView);
        }

        ScrollView scroll = new ScrollView(a);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(14));
        FrameLayout frame = new FrameLayout(a);
        ImageView preview = new ImageView(a);
        preview.setImageBitmap(ImageOps.decodeScaled(pgs.get(a.currentPage), 1600));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setAdjustViewBounds(true);
        preview.setOnClickListener(v -> showPreview(a));
        frame.addView(preview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        TextView badge = a.text((a.currentPage + 1) + "/" + pgs.size(), 14, Color.WHITE, true);
        badge.setBackground(a.rounded(0xAA333333, 6));
        badge.setPadding(a.dp(8), a.dp(3), a.dp(8), a.dp(3));
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        badgeLp.gravity = Gravity.TOP | Gravity.START;
        badgeLp.setMargins(a.dp(8), a.dp(8), 0, 0);
        badge.setLayoutParams(badgeLp);
        frame.addView(badge);
        body.addView(frame);

        if (pgs.size() > 1) {
            HorizontalScrollView hs = new HorizontalScrollView(a);
            LinearLayout thumbs = new LinearLayout(a);
            thumbs.setOrientation(LinearLayout.HORIZONTAL);
            thumbs.setPadding(a.dp(4), a.dp(10), a.dp(4), a.dp(4));
            for (int i = 0; i < pgs.size(); i++) {
                ImageView th = new ImageView(a);
                th.setImageBitmap(ImageOps.decodeScaled(pgs.get(i), 160));
                th.setScaleType(ImageView.ScaleType.CENTER_CROP);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(54), a.dp(70));
                lp.setMargins(a.dp(3), 0, a.dp(3), 0);
                th.setLayoutParams(lp);
                th.setBackgroundColor(i == a.currentPage ? MainActivity.TEAL : MainActivity.LINE);
                th.setPadding(a.dp(2), a.dp(2), a.dp(2), a.dp(2));
                final int idx = i;
                th.setOnClickListener(v -> { a.currentPage = idx; showDoc(a); });
                thumbs.addView(th);
            }
            hs.addView(thumbs);
            body.addView(hs);
        }

        TextView addBox = a.text("+  " + a.t("Add", "যোগ করুন"), 17, MainActivity.MUTED, false);
        addBox.setGravity(Gravity.CENTER);
        GradientDrawable dash = new GradientDrawable();
        dash.setColor(Color.WHITE);
        dash.setStroke(2, MainActivity.LINE, a.dp(6), a.dp(6));
        dash.setCornerRadius(a.dp(10));
        addBox.setBackground(dash);
        addBox.setPadding(0, a.dp(22), 0, a.dp(22));
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        addLp.setMargins(0, a.dp(14), 0, 0);
        addBox.setLayoutParams(addLp);
        addBox.setOnClickListener(v -> addPageOptions(a));
        body.addView(addBox);
        scroll.addView(body);
        page.addView(scroll);

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(a.dp(6), a.dp(8), a.dp(6), a.dp(14));
        bar.addView(docAction(a, MainActivity.ICON_CAMERA, a.t("Add", "যোগ"), v -> addPageOptions(a)));
        bar.addView(docAction(a, MainActivity.ICON_TEXT, a.t("Edit", "এডিট"), v -> a.showEditor()));
        bar.addView(docAction(a, MainActivity.ICON_FOLDER, a.t("Share", "শেয়ার"), v -> shareOptions(a)));
        bar.addView(docAction(a, MainActivity.ICON_PDF, a.t("To Word", "Word"), v -> Ocr.extractText(a, a.currentDoc)));
        bar.addView(docAction(a, MainActivity.ICON_HEART, a.t("Sign", "স্বাক্ষর"), v -> a.signatureDialog(pgs.get(a.currentPage))));
        page.addView(bar);
        a.content.addView(page);
    }

    static LinearLayout docAction(a, MainActivity a, int icon, String label, View.OnClickListener listener) {
        LinearLayout item = new LinearLayout(a);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        ImageView iv = new ImageView(a);
        iv.setImageBitmap(a.iconBitmap(icon, MainActivity.INK, 120));
        iv.setLayoutParams(new LinearLayout.LayoutParams(a.dp(28), a.dp(28)));
        item.addView(iv);
        TextView tv = a.text(label, 13, MainActivity.INK, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, a.dp(4), 0, 0);
        item.addView(tv);
        item.setOnClickListener(listener);
        return item;
    }

    static void addPageOptions(MainActivity a) {
        new AlertDialog.Builder(a)
                .setItems(new String[]{a.t("Camera", "ক্যামেরা"), a.t("Gallery", "গ্যালারি"),
                        a.t("Import Files", "ফাইল আনুন")},
                        (d, i) -> {
                            if (i == 0) a.openCamera(MainActivity.MODE_BATCH);
                            else if (i == 1) a.pickGallery();
                            else a.pickFiles();
                        }).show();
    }

    static void shareOptions(MainActivity a) {
        String[] items = {a.t("Share PDF", "PDF শেয়ার করুন"), a.t("Share images", "ছবি শেয়ার করুন"),
                a.t("Save PDF to Downloads", "Downloads-এ PDF রাখুন")};
        new AlertDialog.Builder(a).setTitle(a.t("Share", "শেয়ার")).setItems(items, (d, i) -> {
            if (i == 0) a.sharePdf(a.currentDoc);
            else if (i == 1) a.shareImages(a.currentDoc);
            else a.savePdfToDownloads(a.currentDoc);
        }).show();
    }

    static String readTags(MainActivity a) {
        File f = new File(a.currentDoc, "tags.txt");
        if (!f.exists()) return "";
        try {
            byte[] buf = new byte[(int) Math.min(f.length(), 4096)];
            try (InputStream in = new FileInputStream(f)) {
                int n = in.read(buf);
                return n > 0 ? new String(buf, 0, n, "UTF-8").trim() : "";
            }
        } catch (Exception e) {
            return "";
        }
    }

    static void tagsDialog(MainActivity a) {
        EditText input = new EditText(a);
        input.setHint(a.t("Tags, separated by comma", "ট্যাগ, কমা দিয়ে আলাদা করুন"));
        input.setText(readTags(a));
        new AlertDialog.Builder(a).setTitle(a.t("Tags", "ট্যাগ")).setView(input)
                .setPositiveButton(a.t("Save", "রাখুন"), (d, i) -> {
                    try (OutputStream out = new FileOutputStream(new File(a.currentDoc, "tags.txt"))) {
                        out.write(input.getText().toString().trim().getBytes("UTF-8"));
                    } catch (Exception ignored) { }
                    showDoc(a);
                })
                .setNegativeButton(a.t("Cancel", "বাতিল"), null).show();
    }

}
