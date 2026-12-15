package bd.rdb.scanner;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * RDB Scanner — free document scanner by RDB.BD.
 * Scan with camera or import photos, enhance, arrange pages, save/share PDF.
 * Everything stays on the device. No ads, no account, no tracking.
 *
 * v1.1: photo orientation fixed automatically, language choice remembered,
 * page reordering, auto crop of white margins, filter for all pages,
 * document search, share pages as images.
 */
public class MainActivity extends Activity {
    static final int REQ_CAMERA = 1, REQ_GALLERY = 2;
    static final int GREEN = 0xFF0B5D3B, PAPER = 0xFFFAF8F3, INK = 0xFF141613, MUTED = 0xFF6B6F66, GOLD = 0xFFA9822F;
    static final int MAX_IMAGE_DIM = 3000;

    boolean bn = false;               // English default, Bangla selectable (remembered)
    File docsDir;
    File currentDoc;                  // open document folder, or null = home
    int currentPage = 0;
    File pendingCapture;
    LinearLayout root;

    String t(String en, String bnText) { return bn ? bnText : en; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        bn = getSharedPreferences("settings", MODE_PRIVATE).getBoolean("bn", false);
        docsDir = new File(getFilesDir(), "docs");
        if (!docsDir.exists()) docsDir.mkdirs();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(PAPER);
        setContentView(root);
        showHome();
    }

    // ---------- UI helpers ----------
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    TextView text(String s, int sp, int color, boolean bold) {
        TextView v = new TextView(this);
        v.setText(s); v.setTextSize(sp); v.setTextColor(color);
        if (bold) v.setTypeface(null, android.graphics.Typeface.BOLD);
        return v;
    }

    Button button(String s, int bg, int fg) {
        Button b = new Button(this);
        b.setText(s); b.setTextColor(fg); b.setBackgroundColor(bg);
        b.setAllCaps(false); b.setTextSize(15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        return b;
    }

    LinearLayout header() {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(dp(16), dp(14), dp(16), dp(10));
        TextView mark = text("RDB Scanner", 22, INK, true);
        mark.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        h.addView(mark);
        Button lang = button(bn ? "English" : "বাংলা", 0xFFFFFFFF, INK);
        lang.setOnClickListener(v -> {
            bn = !bn;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("bn", bn).apply();
            if (currentDoc == null) showHome(); else showDoc();
        });
        h.addView(lang);
        Button donate = button("Donation", GREEN, Color.WHITE);
        donate.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://rdb-bd.github.io/donate/"))));
        h.addView(donate);
        return h;
    }

    // ---------- Home: document list ----------
    List<File> documents() {
        File[] f = docsDir.listFiles(File::isDirectory);
        List<File> list = new ArrayList<>();
        if (f != null) list.addAll(Arrays.asList(f));
        list.sort(Comparator.comparingLong(File::lastModified).reversed());
        return list;
    }

    List<File> pages(File doc) {
        File[] f = doc.listFiles((d, n) -> n.endsWith(".jpg"));
        List<File> list = new ArrayList<>();
        if (f != null) list.addAll(Arrays.asList(f));
        list.sort(Comparator.comparing(File::getName));
        return list;
    }

    void showHome() {
        currentDoc = null;
        root.removeAllViews();
        root.addView(header());
        TextView sub = text(t("Scan documents to PDF — free, private, no ads.",
                "ডকুমেন্ট স্ক্যান করে PDF বানান — ফ্রি, প্রাইভেট, বিজ্ঞাপন ছাড়া।"), 14, MUTED, false);
        sub.setPadding(dp(16), 0, dp(16), dp(8));
        root.addView(sub);

        EditText search = new EditText(this);
        search.setHint(t("Search documents", "ডকুমেন্ট খুঁজুন"));
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setBackgroundColor(Color.WHITE);
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.setMargins(dp(12), 0, dp(12), dp(6));
        search.setLayoutParams(sp);
        root.addView(search);

        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(4), dp(12), dp(12));
        fillDocList(list, "");
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                fillDocList(list, s.toString());
            }
            public void afterTextChanged(Editable s) { }
        });
        scroll.addView(list);
        root.addView(scroll);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(8), dp(8), dp(8), dp(16));
        Button scan = button(t("Scan", "স্ক্যান করুন"), GREEN, Color.WHITE);
        scan.setTextSize(18);
        scan.setOnClickListener(v -> newDocumentThen(this::capture));
        Button imp = button(t("Import photos", "ছবি আনুন"), 0xFFFFFFFF, INK);
        imp.setOnClickListener(v -> newDocumentThen(this::pickGallery));
        bar.addView(scan); bar.addView(imp);
        root.addView(bar);
    }

    void fillDocList(LinearLayout list, String query) {
        list.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ENGLISH);
        List<File> docs = documents();
        int shown = 0;
        for (File doc : docs) {
            if (!q.isEmpty() && !doc.getName().toLowerCase(Locale.ENGLISH).contains(q)) continue;
            shown++;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackgroundColor(Color.WHITE);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rp.setMargins(0, dp(4), 0, dp(4));
            row.setLayoutParams(rp);
            List<File> pgs = pages(doc);
            if (!pgs.isEmpty()) {
                ImageView thumb = new ImageView(this);
                thumb.setImageBitmap(decodeScaled(pgs.get(0), 160));
                thumb.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(68)));
                thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                row.addView(thumb);
            }
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            info.setPadding(dp(14), 0, 0, 0);
            info.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            info.addView(text(doc.getName(), 17, INK, true));
            String date = new SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH)
                    .format(new Date(doc.lastModified()));
            info.addView(text(pgs.size() + t(" page(s)  ·  ", " পৃষ্ঠা  ·  ") + date, 13, MUTED, false));
            row.addView(info);
            row.setOnClickListener(v -> { currentDoc = doc; currentPage = 0; showDoc(); });
            row.setOnLongClickListener(v -> { docOptions(doc); return true; });
            list.addView(row);
        }
        if (shown == 0) {
            TextView empty = text(docs.isEmpty()
                    ? t("No documents yet. Tap Scan to create your first one.",
                        "এখনো কোনো ডকুমেন্ট নেই। স্ক্যান বাটনে চাপ দিয়ে প্রথমটি বানান।")
                    : t("No document matches your search.", "খোঁজার সাথে মিলে এমন ডকুমেন্ট নেই।"),
                    16, MUTED, false);
            empty.setPadding(dp(8), dp(30), dp(8), dp(8));
            list.addView(empty);
        }
    }

    void docOptions(File doc) {
        String[] items = {t("Rename", "নাম বদলান"), t("Share PDF", "PDF শেয়ার করুন"),
                t("Share images", "ছবি শেয়ার করুন"),
                t("Save PDF to Downloads", "Downloads-এ PDF রাখুন"), t("Delete", "মুছে ফেলুন")};
        new AlertDialog.Builder(this).setTitle(doc.getName()).setItems(items, (d, i) -> {
            if (i == 0) renameDoc(doc);
            else if (i == 1) sharePdf(doc);
            else if (i == 2) shareImages(doc);
            else if (i == 3) savePdfToDownloads(doc);
            else confirmDelete(doc);
        }).show();
    }

    void renameDoc(File doc) {
        EditText input = new EditText(this);
        input.setText(doc.getName());
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this).setTitle(t("Rename", "নাম বদলান")).setView(input)
                .setPositiveButton("OK", (d, i) -> {
                    String name = input.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", "");
                    if (!name.isEmpty()) {
                        File dest = new File(docsDir, name);
                        if (doc.renameTo(dest)) { if (doc.equals(currentDoc)) currentDoc = dest; }
                    }
                    if (currentDoc == null) showHome(); else showDoc();
                }).setNegativeButton(t("Cancel", "বাতিল"), null).show();
    }

    void confirmDelete(File doc) {
        new AlertDialog.Builder(this)
                .setMessage(t("Delete this document?", "এই ডকুমেন্টটি মুছে ফেলবেন?"))
                .setPositiveButton(t("Delete", "মুছে ফেলুন"), (d, i) -> {
                    for (File f : pages(doc)) f.delete();
                    doc.delete();
                    showHome();
                }).setNegativeButton(t("Cancel", "বাতিল"), null).show();
    }

    // ---------- Create / capture ----------
    interface Action { void run(); }

    void newDocumentThen(Action a) {
        String name = "Scan " + new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ENGLISH).format(new Date());
        File doc = new File(docsDir, name);
        int n = 1;
        while (doc.exists()) doc = new File(docsDir, name + " (" + (++n) + ")");
        doc.mkdirs();
        currentDoc = doc;
        currentPage = 0;
        a.run();
    }

    void capture() {
        pendingCapture = new File(currentDoc, pageName());
        Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
        i.putExtra(MediaStore.EXTRA_OUTPUT, FileProvider.uriFor(pendingCapture));
        i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivityForResult(i, REQ_CAMERA); }
        catch (Exception e) { toast(t("No camera app found", "ক্যামেরা অ্যাপ পাওয়া যায়নি")); }
    }

    void pickGallery() {
        Intent i = new Intent(Intent.ACTION_GET_CONTENT);
        i.setType("image/*");
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(Intent.createChooser(i, t("Choose photos", "ছবি বেছে নিন")), REQ_GALLERY);
    }

    String pageName() {
        return String.format(Locale.ENGLISH, "page-%03d.jpg", pages(currentDoc).size() + 1);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) {
            if (currentDoc != null && pages(currentDoc).isEmpty()) { currentDoc.delete(); showHome(); }
            else if (currentDoc != null) showDoc();
            return;
        }
        if (req == REQ_CAMERA && pendingCapture != null && pendingCapture.exists()) {
            normalizeCaptured(pendingCapture);
            currentPage = pages(currentDoc).size() - 1;
            showDoc();
        } else if (req == REQ_GALLERY && data != null) {
            List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++)
                    uris.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) uris.add(data.getData());
            for (Uri u : uris) copyImage(u, new File(currentDoc, pageName()));
            currentPage = Math.max(0, pages(currentDoc).size() - 1);
            showDoc();
        }
    }

    // Fix camera/gallery photo direction (EXIF) and cap size so pages
    // never appear sideways and editing never runs out of memory.
    void normalizeCaptured(File f) {
        try {
            int orientation = new ExifInterface(f.getAbsolutePath())
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            Bitmap bmp = decodeScaled(f, MAX_IMAGE_DIM);
            if (bmp == null) return;
            saveBitmap(applyOrientation(bmp, orientation), f);
        } catch (Exception ignored) { }
    }

    void copyImage(Uri u, File dest) {
        try {
            int orientation = ExifInterface.ORIENTATION_NORMAL;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                if (in != null) orientation = new ExifInterface(in)
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            } catch (Exception ignored) { }
            Bitmap bmp;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                bmp = BitmapFactory.decodeStream(in);
            }
            if (bmp == null) return;
            bmp = capSize(bmp, MAX_IMAGE_DIM);
            bmp = applyOrientation(bmp, orientation);
            saveBitmap(bmp, dest);
        } catch (Exception ignored) { }
    }

    Bitmap capSize(Bitmap bmp, int maxDim) {
        int w = bmp.getWidth(), h = bmp.getHeight();
        int m = Math.max(w, h);
        if (m <= maxDim) return bmp;
        float s = (float) maxDim / m;
        return Bitmap.createScaledBitmap(bmp, Math.round(w * s), Math.round(h * s), true);
    }

    Bitmap applyOrientation(Bitmap bmp, int orientation) {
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

    // ---------- Document view / editor ----------
    void showDoc() {
        List<File> pgs = pages(currentDoc);
        if (pgs.isEmpty()) { showHome(); return; }
        currentPage = Math.max(0, Math.min(currentPage, pgs.size() - 1));
        root.removeAllViews();
        root.addView(header());

        TextView title = text(currentDoc.getName() + "  ·  " + (currentPage + 1) + "/" + pgs.size(), 16, INK, true);
        title.setPadding(dp(16), 0, dp(16), dp(6));
        root.addView(title);

        ImageView preview = new ImageView(this);
        preview.setImageBitmap(decodeScaled(pgs.get(currentPage), 1400));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackgroundColor(0xFFE9E4D8);
        preview.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        root.addView(preview);

        // page thumbnails
        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout thumbs = new LinearLayout(this);
        thumbs.setOrientation(LinearLayout.HORIZONTAL);
        thumbs.setPadding(dp(8), dp(6), dp(8), dp(6));
        for (int i = 0; i < pgs.size(); i++) {
            ImageView th = new ImageView(this);
            th.setImageBitmap(decodeScaled(pgs.get(i), 160));
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(54), dp(70));
            lp.setMargins(dp(3), 0, dp(3), 0);
            th.setLayoutParams(lp);
            th.setBackgroundColor(i == currentPage ? GREEN : Color.WHITE);
            th.setPadding(dp(2), dp(2), dp(2), dp(2));
            final int idx = i;
            th.setOnClickListener(v -> { currentPage = idx; showDoc(); });
            thumbs.addView(th);
        }
        hs.addView(thumbs);
        root.addView(hs);

        // edit tools, row 1
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER);
        Button filter = button(t("Filter", "ফিল্টার"), 0xFFFFFFFF, INK);
        filter.setOnClickListener(v -> filterDialog(pgs.get(currentPage), false));
        Button autoCrop = button(t("Auto crop", "অটো ক্রপ"), 0xFFFFFFFF, INK);
        autoCrop.setOnClickListener(v -> { autoTrim(pgs.get(currentPage)); showDoc(); });
        Button crop = button(t("Crop", "ক্রপ"), 0xFFFFFFFF, INK);
        crop.setOnClickListener(v -> cropDialog(pgs.get(currentPage)));
        Button rotate = button(t("Rotate", "ঘোরান"), 0xFFFFFFFF, INK);
        rotate.setOnClickListener(v -> { rotatePage(pgs.get(currentPage)); showDoc(); });
        tools.addView(filter); tools.addView(autoCrop); tools.addView(crop); tools.addView(rotate);
        root.addView(tools);

        // edit tools, row 2
        LinearLayout tools2 = new LinearLayout(this);
        tools2.setOrientation(LinearLayout.HORIZONTAL);
        tools2.setGravity(Gravity.CENTER);
        Button moveLeft = button(t("Move left", "বামে সরান"), 0xFFFFFFFF, INK);
        moveLeft.setOnClickListener(v -> movePage(-1));
        Button moveRight = button(t("Move right", "ডানে সরান"), 0xFFFFFFFF, INK);
        moveRight.setOnClickListener(v -> movePage(1));
        Button filterAll = button(t("Filter all", "সব পৃষ্ঠায় ফিল্টার"), 0xFFFFFFFF, INK);
        filterAll.setOnClickListener(v -> filterDialog(pgs.get(currentPage), true));
        Button del = button(t("Delete page", "পৃষ্ঠা মুছুন"), 0xFFFFFFFF, 0xFFB02028);
        del.setOnClickListener(v -> { pgs.get(currentPage).delete(); renumber(); showDoc(); });
        tools2.addView(moveLeft); tools2.addView(moveRight); tools2.addView(filterAll); tools2.addView(del);
        root.addView(tools2);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(8), dp(4), dp(8), dp(16));
        Button back = button(t("Documents", "ডকুমেন্ট"), 0xFFFFFFFF, INK);
        back.setOnClickListener(v -> showHome());
        Button add = button(t("Add page", "পৃষ্ঠা যোগ"), 0xFFFFFFFF, INK);
        add.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setItems(new String[]{t("Camera", "ক্যামেরা"), t("Gallery", "গ্যালারি")},
                        (d, i) -> { if (i == 0) capture(); else pickGallery(); }).show());
        Button pdf = button(t("Save PDF", "PDF রাখুন"), GREEN, Color.WHITE);
        pdf.setOnClickListener(v -> savePdfToDownloads(currentDoc));
        Button share = button(t("Share", "শেয়ার"), GOLD, Color.WHITE);
        share.setOnClickListener(v -> sharePdf(currentDoc));
        bar.addView(back); bar.addView(add); bar.addView(pdf); bar.addView(share);
        root.addView(bar);
    }

    void movePage(int dir) {
        List<File> pgs = pages(currentDoc);
        int target = currentPage + dir;
        if (target < 0 || target >= pgs.size()) return;
        File a = pgs.get(currentPage), b = pgs.get(target);
        File tmp = new File(currentDoc, "tmp-move.jpg");
        if (a.renameTo(tmp) && b.renameTo(a) && tmp.renameTo(b)) currentPage = target;
        showDoc();
    }

    void renumber() {
        List<File> pgs = pages(currentDoc);
        for (int i = 0; i < pgs.size(); i++) {
            File dest = new File(currentDoc, String.format(Locale.ENGLISH, "tmp-%03d.jpg", i + 1));
            pgs.get(i).renameTo(dest);
        }
        List<File> tmp = pages(currentDoc);
        for (int i = 0; i < tmp.size(); i++)
            tmp.get(i).renameTo(new File(currentDoc, String.format(Locale.ENGLISH, "page-%03d.jpg", i + 1)));
        currentPage = Math.max(0, currentPage - 1);
    }

    Bitmap decodeScaled(File f, int maxDim) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getAbsolutePath(), o);
        int scale = 1;
        while (Math.max(o.outWidth, o.outHeight) / scale > maxDim) scale *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = scale;
        return BitmapFactory.decodeFile(f.getAbsolutePath(), o2);
    }

    void saveBitmap(Bitmap bmp, File f) {
        try (OutputStream out = new FileOutputStream(f)) {
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out);
        } catch (Exception ignored) { }
    }

    void rotatePage(File f) {
        Bitmap bmp = decodeScaled(f, MAX_IMAGE_DIM);
        if (bmp == null) return;
        Matrix m = new Matrix(); m.postRotate(90);
        Bitmap out = Bitmap.createBitmap(bmp, 0, 0, bmp.getWidth(), bmp.getHeight(), m, true);
        saveBitmap(out, f);
    }

    // Trim empty white margins around the document automatically.
    void autoTrim(File f) {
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
        if (right < 0) { toast(t("Nothing to crop", "ক্রপ করার কিছু নেই")); return; }
        int padX = Math.max(2, w / 100), padY = Math.max(2, h / 100);
        left = Math.max(0, left - padX); top = Math.max(0, top - padY);
        right = Math.min(w - 1, right + padX); bottom = Math.min(h - 1, bottom + padY);
        if (left == 0 && top == 0 && right == w - 1 && bottom == h - 1) {
            toast(t("No margins found", "মার্জিন পাওয়া যায়নি"));
            return;
        }
        Bitmap full = decodeScaled(f, MAX_IMAGE_DIM);
        if (full == null) return;
        float sx = (float) full.getWidth() / w, sy = (float) full.getHeight() / h;
        int fx = (int) (left * sx), fy = (int) (top * sy);
        int fw = Math.min(full.getWidth() - fx, (int) ((right - left + 1) * sx));
        int fh = Math.min(full.getHeight() - fy, (int) ((bottom - top + 1) * sy));
        if (fw <= 0 || fh <= 0) return;
        saveBitmap(Bitmap.createBitmap(full, fx, fy, fw, fh), f);
        toast(t("Margins cropped", "মার্জিন কাটা হয়েছে"));
    }

    void filterDialog(File f, boolean allPages) {
        String[] items = {t("Enhance (document)", "এনহ্যান্স (ডকুমেন্ট)"),
                t("Grayscale", "সাদা-কালো ধূসর"), t("Black & white", "সাদা-কালো"),
                t("Brighten", "উজ্জ্বল করুন")};
        String title = allPages ? t("Filter all pages", "সব পৃষ্ঠায় ফিল্টার") : t("Filter", "ফিল্টার");
        new AlertDialog.Builder(this).setTitle(title).setItems(items, (d, i) -> {
            if (allPages) {
                for (File page : pages(currentDoc)) applyFilter(page, i);
                toast(t("Filter applied to all pages", "সব পৃষ্ঠায় ফিল্টার দেওয়া হয়েছে"));
            } else {
                applyFilter(f, i);
            }
            showDoc();
        }).show();
    }

    void applyFilter(File f, int mode) {
        Bitmap src = decodeScaled(f, MAX_IMAGE_DIM);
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
        } else {                  // brighten
            cm.set(new float[]{1.15f, 0, 0, 0, 25, 0, 1.15f, 0, 0, 25, 0, 0, 1.15f, 0, 25, 0, 0, 0, 1, 0});
        }
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        c.drawBitmap(src, 0, 0, p);
        saveBitmap(out, f);
    }

    void cropDialog(File f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(10));
        TextView label = text(t("Crop margins: 0%", "ক্রপ মার্জিন: ০%"), 15, INK, false);
        SeekBar seek = new SeekBar(this);
        seek.setMax(40);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) {
                label.setText(t("Crop margins: ", "ক্রপ মার্জিন: ") + p + "%");
            }
            public void onStartTrackingTouch(SeekBar s) { }
            public void onStopTrackingTouch(SeekBar s) { }
        });
        box.addView(label); box.addView(seek);
        new AlertDialog.Builder(this).setTitle(t("Crop", "ক্রপ")).setView(box)
                .setPositiveButton("OK", (d, i) -> {
                    int pct = seek.getProgress();
                    if (pct > 0) {
                        Bitmap src = decodeScaled(f, MAX_IMAGE_DIM);
                        if (src != null) {
                            int mx = src.getWidth() * pct / 100, my = src.getHeight() * pct / 100;
                            Bitmap out = Bitmap.createBitmap(src, mx, my,
                                    src.getWidth() - 2 * mx, src.getHeight() - 2 * my);
                            saveBitmap(out, f);
                        }
                    }
                    showDoc();
                }).setNegativeButton(t("Cancel", "বাতিল"), null).show();
    }

    // ---------- PDF ----------
    File buildPdf(File doc) {
        List<File> pgs = pages(doc);
        PdfDocument pdf = new PdfDocument();
        for (File f : pgs) {
            Bitmap bmp = decodeScaled(f, 2000);
            if (bmp == null) continue;
            int w = 595, h = 842; // A4 points
            PdfDocument.PageInfo info = new PdfDocument.PageInfo.Builder(w, h, pdf.getPages().size() + 1).create();
            PdfDocument.Page page = pdf.startPage(info);
            Canvas c = page.getCanvas();
            c.drawColor(Color.WHITE);
            float scale = Math.min((float) w / bmp.getWidth(), (float) h / bmp.getHeight());
            float dw = bmp.getWidth() * scale, dh = bmp.getHeight() * scale;
            c.drawBitmap(bmp, null, new android.graphics.RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), null);
            pdf.finishPage(page);
        }
        File out = new File(getCacheDir(), doc.getName() + ".pdf");
        try (OutputStream os = new FileOutputStream(out)) { pdf.writeTo(os); }
        catch (Exception e) { return null; }
        pdf.close();
        return out;
    }

    void savePdfToDownloads(File doc) {
        File pdf = buildPdf(doc);
        if (pdf == null) { toast(t("Could not create PDF", "PDF তৈরি করা যায়নি")); return; }
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, doc.getName() + ".pdf");
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                Uri uri = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                try (InputStream in = new FileInputStream(pdf);
                     OutputStream out = getContentResolver().openOutputStream(uri)) {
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
            toast(t("PDF saved to Downloads", "PDF Downloads-এ রাখা হয়েছে"));
        } catch (Exception e) {
            toast(t("Save failed: ", "রাখা যায়নি: ") + e.getMessage());
        }
    }

    void sharePdf(File doc) {
        File pdf = buildPdf(doc);
        if (pdf == null) { toast(t("Could not create PDF", "PDF তৈরি করা যায়নি")); return; }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("application/pdf");
        i.putExtra(Intent.EXTRA_STREAM, FileProvider.uriFor(pdf));
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, t("Share PDF", "PDF শেয়ার করুন")));
    }

    void shareImages(File doc) {
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : pages(doc)) uris.add(FileProvider.uriFor(f));
        if (uris.isEmpty()) return;
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType("image/jpeg");
        i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, t("Share images", "ছবি শেয়ার করুন")));
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    @Override public void onBackPressed() {
        if (currentDoc != null) showHome();
        else super.onBackPressed();
    }
}
