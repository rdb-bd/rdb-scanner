package bd.rdb.scanner;

import android.app.AlertDialog;
import android.provider.MediaStore;
import android.os.Environment;
import android.os.Build;
import android.content.ContentValues;
import android.net.Uri;
import android.content.SharedPreferences;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.RectF;
import android.graphics.Paint;
import android.graphics.Canvas;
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
import java.util.ArrayList;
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
        page.setBackgroundColor(Color.WHITE);
        page.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(a.dp(10), a.dp(12), a.dp(14), a.dp(8));
        TextView backBtn = a.text("←", 28, MainActivity.INK, false);
        backBtn.setPadding(a.dp(8), 0, a.dp(12), 0);
        backBtn.setOnClickListener(v -> showDoc(a));
        head.addView(backBtn);
        TextView title = a.text(a.currentDoc.getName(), 18, MainActivity.INK, false);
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
        TextView prev = a.text("‹", 30, MainActivity.INK, false);
        prev.setPadding(a.dp(20), 0, a.dp(20), 0);
        prev.setOnClickListener(v -> {
            if (a.currentPage > 0) { a.currentPage--; a.compareOriginal = false; showPreview(a); }
        });
        pager.addView(prev);
        pager.addView(a.text((a.currentPage + 1) + "/" + pgs.size(), 16, MainActivity.INK, false));
        TextView next = a.text("›", 30, MainActivity.INK, false);
        next.setPadding(a.dp(20), 0, a.dp(20), 0);
        next.setOnClickListener(v -> {
            if (a.currentPage < pgs.size() - 1) { a.currentPage++; a.compareOriginal = false; showPreview(a); }
        });
        pager.addView(next);
        page.addView(pager);

        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFFF6F6F4);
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

    static LinearLayout previewAction(MainActivity a, int icon, String label, View.OnClickListener listener) {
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

    static LinearLayout docAction(MainActivity a, int icon, String label, View.OnClickListener listener) {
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


    // ---------- Filter screen with thumbnail strip (CamScanner-style) ----------
    static void showFilters(MainActivity a, File page, boolean applyAllDefault) {
        a.screenState = "filter";
        a.bottomNav.setVisibility(View.GONE);
        a.fab.setVisibility(View.GONE);
        a.selectionBar.setVisibility(View.GONE);
        a.content.removeAllViews();

        String[] names = {a.t("Original", "আসল"), a.t("Lighten", "হালকা"),
                a.t("Magic Color", "Magic Color"), a.t("Magic Pro", "Magic Pro"),
                a.t("No Shadow", "ছায়া ছাড়া"), a.t("Enhance", "উজ্জ্বল"),
                a.t("Grayscale", "ধূসর"), a.t("B&W", "সাদা-কালো"),
                a.t("Sharpen", "স্পষ্ট")};
        int[] modes = {-1, 3, 4, 7, 5, 0, 1, 2, 6};
        int[] selectedMode = {4};
        boolean[] applyAll = {applyAllDefault};

        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);
        root.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(a.dp(10), a.dp(12), a.dp(14), a.dp(8));
        TextView backBtn = a.text("←", 28, MainActivity.INK, false);
        backBtn.setPadding(a.dp(8), 0, a.dp(12), 0);
        backBtn.setOnClickListener(v -> a.returnFromEditPublic());
        head.addView(backBtn);
        TextView title = a.text(a.currentDoc.getName(), 18, MainActivity.INK, false);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(title);
        root.addView(head);

        ImageView preview = new ImageView(a);
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(preview);

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(a);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(a.dp(10), a.dp(10), a.dp(10), a.dp(6));
        hs.addView(strip);
        root.addView(hs);

        List<FrameLayout> thumbFrames = new java.util.ArrayList<>();
        for (int i = 0; i < names.length; i++) {
            FrameLayout fr = new FrameLayout(a);
            LinearLayout.LayoutParams frLp = new LinearLayout.LayoutParams(a.dp(104), a.dp(104));
            frLp.setMargins(a.dp(5), 0, a.dp(5), 0);
            fr.setLayoutParams(frLp);
            ImageView th = new ImageView(a);
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.setImageBitmap(filteredThumb(a, page, modes[i]));
            fr.addView(th, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            TextView label = a.text(names[i], 14, Color.WHITE, true);
            label.setGravity(Gravity.CENTER);
            label.setBackgroundColor(0x66000000);
            label.setPadding(0, a.dp(5), 0, a.dp(5));
            FrameLayout.LayoutParams labLp = new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            labLp.gravity = Gravity.BOTTOM;
            label.setLayoutParams(labLp);
            fr.addView(label);
            if (modes[i] == 7) {
                TextView star = a.text("★", 16, 0xFFFFC107, true);
                FrameLayout.LayoutParams starLp = new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
                starLp.gravity = Gravity.TOP | Gravity.END;
                starLp.setMargins(0, a.dp(4), a.dp(6), 0);
                star.setLayoutParams(starLp);
                fr.addView(star);
            }
            final int idx = i;
            fr.setOnClickListener(v -> {
                selectedMode[0] = modes[idx];
                preview.setImageBitmap(filteredPreview(a, page, modes[idx]));
                for (int j = 0; j < thumbFrames.size(); j++) {
                    thumbFrames.get(j).setBackground(j == idx
                            ? borderBg(MainActivity.TEAL) : borderBg(0xFFDDDDDD));
                    thumbFrames.get(j).setPadding(a.dp(3), a.dp(3), a.dp(3), a.dp(3));
                }
            });
            fr.setBackground(borderBg(modes[i] == selectedMode[0]
                    ? MainActivity.TEAL : 0xFF444444));
            fr.setPadding(a.dp(3), a.dp(3), a.dp(3), a.dp(3));
            thumbFrames.add(fr);
            strip.addView(fr);
        }
        preview.setImageBitmap(filteredPreview(a, page, selectedMode[0]));

        LinearLayout bottom = new LinearLayout(a);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(18));
        android.widget.CheckBox allCheck = new android.widget.CheckBox(a);
        allCheck.setText(a.t("Apply to all pages", "সব পৃষ্ঠায় লাগান"));
        allCheck.setTextColor(MainActivity.INK);
        allCheck.setTextSize(17);
        allCheck.setChecked(applyAll[0]);
        allCheck.setOnCheckedChangeListener((b, checked) -> applyAll[0] = checked);
        allCheck.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        bottom.addView(allCheck);
        Button done = a.button("✓", MainActivity.TEAL, Color.WHITE);
        done.setTextSize(24);
        done.setPadding(a.dp(34), a.dp(8), a.dp(34), a.dp(8));
        done.setOnClickListener(v -> {
            int mode = selectedMode[0];
            if (mode >= 0) {
                if (applyAll[0]) {
                    for (File p : a.pages(a.currentDoc)) ImageOps.applyFilter(p, mode);
                } else {
                    ImageOps.applyFilter(page, mode);
                }
            } else {
                File orig = new File(a.currentDoc, "orig-" + page.getName());
                if (orig.exists()) a.copyFile(orig, page);
            }
            a.returnFromEditPublic();
        });
        bottom.addView(done);
        root.addView(bottom);
        a.content.addView(root);
    }

    static GradientDrawable borderBg(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(Color.WHITE);
        d.setCornerRadius(12);
        d.setStroke(4, color);
        return d;
    }

    static Bitmap filteredThumb(MainActivity a, File page, int mode) {
        File tmp = new File(a.getCacheDir(), "filter-thumb.jpg");
        a.copyFile(page, tmp);
        if (mode >= 0) ImageOps.applyFilter(tmp, mode);
        return ImageOps.decodeScaled(tmp, 300);
    }

    static Bitmap filteredPreview(MainActivity a, File page, int mode) {
        File tmp = new File(a.getCacheDir(), "filter-preview.jpg");
        a.copyFile(page, tmp);
        if (mode >= 0) ImageOps.applyFilter(tmp, mode);
        return ImageOps.decodeScaled(tmp, 1400);
    }

    static void pdfSettingsDialog(MainActivity a) {
        SharedPreferences prefs = a.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(20), a.dp(10), a.dp(20), a.dp(10));
        String[] sizeNames = {"A4", "Letter", "Legal"};
        String[] qualityNames = {a.t("High", "উচ্চ"), a.t("Medium", "মাঝারি"), a.t("Small file", "ছোট ফাইল")};
        final int[] sizeSel = {prefs.getInt("pdf_size", 0)};
        final int[] qualitySel = {prefs.getInt("pdf_quality", 0)};
        final boolean[] pageNum = {prefs.getBoolean("pdf_pagenum", false)};
        Button sizeBtn = a.button(a.t("Page size: ", "পৃষ্ঠার মাপ: ") + sizeNames[sizeSel[0]], 0xFFFFFFFF, MainActivity.INK);
        sizeBtn.setOnClickListener(v -> {
            sizeSel[0] = (sizeSel[0] + 1) % 3;
            sizeBtn.setText(a.t("Page size: ", "পৃষ্ঠার মাপ: ") + sizeNames[sizeSel[0]]);
        });
        Button qualityBtn = a.button(a.t("Quality: ", "মান: ") + qualityNames[qualitySel[0]], 0xFFFFFFFF, MainActivity.INK);
        qualityBtn.setOnClickListener(v -> {
            qualitySel[0] = (qualitySel[0] + 1) % 3;
            qualityBtn.setText(a.t("Quality: ", "মান: ") + qualityNames[qualitySel[0]]);
        });
        Button pageNumBtn = a.button(a.t("Page numbers: ", "পৃষ্ঠা নম্বর: ") + (pageNum[0] ? a.t("On", "চালু") : a.t("Off", "বন্ধ")), 0xFFFFFFFF, MainActivity.INK);
        pageNumBtn.setOnClickListener(v -> {
            pageNum[0] = !pageNum[0];
            pageNumBtn.setText(a.t("Page numbers: ", "পৃষ্ঠা নম্বর: ") + (pageNum[0] ? a.t("On", "চালু") : a.t("Off", "বন্ধ")));
        });
        EditText wm = new EditText(a);
        wm.setHint(a.t("Watermark a.text (optional)", "ওয়াটারমার্ক লেখা (ঐচ্ছিক)"));
        wm.setText(prefs.getString("pdf_watermark", ""));
        box.addView(sizeBtn);
        box.addView(qualityBtn);
        box.addView(pageNumBtn);
        box.addView(wm);
        new AlertDialog.Builder(a).setTitle(a.t("PDF Settings", "PDF সেটিংস")).setView(box)
                .setPositiveButton(a.t("Save", "রাখুন"), (d, i) -> prefs.edit()
                        .putInt("pdf_size", sizeSel[0])
                        .putInt("pdf_quality", qualitySel[0])
                        .putBoolean("pdf_pagenum", pageNum[0])
                        .putString("pdf_watermark", wm.getText().toString())
                        .apply())
                .setNegativeButton(a.t("Cancel", "বাতিল"), null).show();
    }

    static void savePdfToDownloads(MainActivity a, File doc) {
        File pdf = a.buildPdf(doc);
        if (pdf == null) { a.toast(a.t("Could not create PDF", "PDF তৈরি করা যায়নি")); return; }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, doc.getName() + ".pdf");
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                Uri uri = a.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                try (InputStream in = new FileInputStream(pdf);
                     OutputStream out = a.getContentResolver().openOutputStream(uri)) {
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            } else {
                File dest = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS), doc.getName() + ".pdf");
                try (InputStream in = new FileInputStream(pdf);
                     OutputStream out = new FileOutputStream(dest)) {
                    byte[] buf = new byte[8192]; int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            }
            a.toast(a.t("PDF saved to Downloads", "PDF Downloads-এ রাখা হয়েছে"));
        } catch (Exception e) {
            a.toast(a.t("Save failed: ", "রাখা যায়নি: ") + e.getMessage());
        }
    }

    static void sharePdf(MainActivity a, File doc) {
        File pdf = a.buildPdf(doc);
        if (pdf == null) { a.toast(a.t("Could not create PDF", "PDF তৈরি করা যায়নি")); return; }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("application/pdf");
        i.putExtra(Intent.EXTRA_STREAM, FileProvider.uriFor(pdf));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(i, a.t("Share PDF", "PDF শেয়ার করুন")));
    }

    static void shareImages(MainActivity a, File doc) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : a.pages(doc)) uris.add(FileProvider.uriFor(f));
        if (uris.isEmpty()) return;
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType("image/jpeg");
        i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        a.startActivity(Intent.createChooser(i, a.t("Share images", "ছবি শেয়ার করুন")));
    }

    // ---------- Signature ----------
    static void signatureDialog(MainActivity a, File page) {
        String[] items = {a.t("Draw new signature", "নতুন স্বাক্ষর আঁকুন"),
                a.t("Stamp saved signature", "রাখা স্বাক্ষর বসান")};
        new AlertDialog.Builder(a).setTitle(a.t("Signature", "স্বাক্ষর")).setItems(items, (d, i) -> {
            if (i == 0) drawSignature(a, page);
            else stampSignature(a, page);
        }).show();
    }

    static void drawSignature(MainActivity a, File page) {
        DrawView draw = new DrawView(a, null);
        draw.setBackgroundColor(Color.WHITE);
        draw.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, a.dp(260)));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(draw);
        Button clear = a.button(a.t("Clear", "মুছুন"), 0xFFFFFFFF, MainActivity.INK);
        clear.setOnClickListener(v -> draw.clear());
        box.addView(clear);
        new AlertDialog.Builder(a).setTitle(a.t("Draw your signature", "আপনার স্বাক্ষর আঁকুন"))
                .setView(box)
                .setPositiveButton(a.t("Save and stamp", "রেখে বসান"), (d, i) -> {
                    Bitmap sig = draw.renderTransparent();
                    try (OutputStream out = new FileOutputStream(a.signatureFile())) {
                        sig.compress(Bitmap.CompressFormat.PNG, 100, out);
                    } catch (Exception ignored) { }
                    stampSignature(a, page);
                })
                .setNegativeButton(a.t("Cancel", "বাতিল"), null).show();
    }

    static void stampSignature(MainActivity a, File page) {
        File sigFile = a.signatureFile();
        if (!sigFile.exists()) {
            a.toast(a.t("No saved signature yet", "এখনো কোনো স্বাক্ষর রাখা নেই"));
            drawSignature(a, page);
            return;
        }
        Bitmap bmp = ImageOps.decodeScaled(page, MainActivity.MAX_IMAGE_DIM);
        Bitmap sig = BitmapFactory.decodeFile(sigFile.getAbsolutePath());
        if (bmp == null || sig == null) return;
        Bitmap out = bmp.copy(Bitmap.Config.ARGB_8888, true);
        Canvas c = new Canvas(out);
        int sigW = out.getWidth() * 2 / 5;
        int sigH = sig.getHeight() * sigW / Math.max(1, sig.getWidth());
        RectF dest = new RectF(out.getWidth() - sigW - a.dp(30), out.getHeight() - sigH - a.dp(30),
                out.getWidth() - a.dp(30), out.getHeight() - a.dp(30));
        c.drawBitmap(sig, null, dest, new Paint(Paint.FILTER_BITMAP_FLAG));
        ImageOps.saveBitmap(out, page);
        a.toast(a.t("Signature stamped", "স্বাক্ষর বসানো হয়েছে"));
        a.showEditor();
    }

    // ---------- Annotate ----------
    static void annotatePage(MainActivity a, File page) {
        Bitmap bmp = ImageOps.decodeScaled(page, MainActivity.MAX_IMAGE_DIM);
        if (bmp == null) return;
        a.bottomNav.setVisibility(View.GONE);
        a.fab.setVisibility(View.GONE);
        a.selectionBar.setVisibility(View.GONE);
        a.content.removeAllViews();
        LinearLayout layout = new LinearLayout(a);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        DrawView draw = new DrawView(a, bmp);
        draw.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        layout.addView(draw);
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(16));
        int[] colors = {0xFFB02028, 0xFF1D4ED8, 0xFF141613, 0xFF0B5D3B};
        String[] names = {a.t("Red", "লাল"), a.t("Blue", "নীল"), a.t("Black", "কালো"), a.t("Green", "সবুজ")};
        for (int i = 0; i < colors.length; i++) {
            Button b = a.toolButton(names[i], colors[i]);
            final int color = colors[i];
            b.setOnClickListener(v -> draw.setColor(color));
            bar.addView(b);
        }
        Button undo = a.toolButton(a.t("Undo", "ফেরত"), MainActivity.INK);
        undo.setOnClickListener(v -> draw.undo());
        bar.addView(undo);
        layout.addView(bar);
        LinearLayout bar2 = new LinearLayout(a);
        bar2.setOrientation(LinearLayout.HORIZONTAL);
        bar2.setGravity(Gravity.CENTER);
        bar2.setPadding(a.dp(8), 0, a.dp(8), a.dp(16));
        Button cancel = a.button(a.t("Cancel", "বাতিল"), 0xFFFFFFFF, MainActivity.INK);
        cancel.setOnClickListener(v -> showDoc(a));
        Button save = a.button(a.t("Save", "রাখুন"), MainActivity.GREEN, Color.WHITE);
        save.setOnClickListener(v -> {
            ImageOps.saveBitmap(draw.renderFlattened(), page);
            a.toast(a.t("Saved", "রাখা হয়েছে"));
            a.showEditor();
        });
        bar2.addView(cancel);
        bar2.addView(save);
        layout.addView(bar2);
        a.content.addView(layout);
    }

    // ---------- Manual 4-corner crop ----------
    static void manualCrop(MainActivity a, File page) {
        Bitmap bmp = ImageOps.decodeScaled(page, MainActivity.MAX_IMAGE_DIM);
        if (bmp == null) return;
        a.bottomNav.setVisibility(View.GONE);
        a.fab.setVisibility(View.GONE);
        a.selectionBar.setVisibility(View.GONE);
        a.content.removeAllViews();
        LinearLayout layout = new LinearLayout(a);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setBackgroundColor(0xFF1A1A1A);
        layout.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        TextView hint = a.text(a.t("Drag the corners to the document edges",
                "কোনাগুলো টেনে ডকুমেন্টের কিনারায় বসান"), 15, Color.WHITE, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(a.dp(12), a.dp(14), a.dp(12), a.dp(8));
        layout.addView(hint);
        CropView crop = new CropView(a, bmp);
        crop.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        layout.addView(crop);
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(a.dp(8), a.dp(10), a.dp(8), a.dp(18));
        Button cancel = a.button(a.t("Cancel", "বাতিল"), 0xFF333333, Color.WHITE);
        cancel.setOnClickListener(v -> showDoc(a));
        Button auto = a.button(a.t("Auto", "অটো"), 0xFF333333, Color.WHITE);
        auto.setOnClickListener(v -> { ImageOps.autoTrim(a, page); returnFromEdit(a); });
        Button apply = a.button(a.t("Apply Crop", "ক্রপ করুন"), MainActivity.TEAL, Color.WHITE);
        apply.setOnClickListener(v -> {
            Bitmap out = crop.renderCropped();
            if (out != null) ImageOps.saveBitmap(out, page);
            returnFromEdit(a);
        });
        bar.addView(cancel);
        bar.addView(auto);
        bar.addView(apply);
        layout.addView(bar);
        a.content.addView(layout);
    }

}
