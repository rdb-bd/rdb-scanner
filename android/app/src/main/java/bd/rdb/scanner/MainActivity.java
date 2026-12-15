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
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.pdf.PdfDocument;
import android.graphics.pdf.PdfRenderer;
import android.media.ExifInterface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * RDB Scanner — free document scanner by RDB.BD.
 * Scan with camera or import photos/PDFs, enhance, arrange pages, save/share PDF.
 * Everything stays on the device. No ads, no account, no tracking.
 *
 * v1.1: CamScanner-style home (tool grid, recents, bottom navigation, scan
 * button), photo orientation fixed automatically, language choice remembered,
 * page reordering, auto crop of white margins, filter for all pages,
 * document search, share pages as images, ID card mode, PDF import, merge.
 */
public class MainActivity extends Activity {
    static final int REQ_CAMERA = 1, REQ_GALLERY = 2, REQ_FILE = 3;
    static final int GREEN = 0xFF0B5D3B, TEAL = 0xFF0E9F8A, PAPER = 0xFFFAF8F3,
            INK = 0xFF141613, MUTED = 0xFF6B6F66, GOLD = 0xFFA9822F, LINE = 0xFFE6E2D8;
    static final int MAX_IMAGE_DIM = 3000;
    static final int TAB_HOME = 0, TAB_FILES = 1, TAB_TOOLS = 2, TAB_ME = 3;

    boolean bn = false;               // English default, Bangla selectable (remembered)
    File docsDir;
    File currentDoc;                  // open document folder, or null = not in editor
    int currentPage = 0;
    int currentTab = TAB_HOME;
    File pendingCapture;
    boolean idCardMode = false;
    File idCardFront;
    Set<String> selected = new HashSet<>();

    LinearLayout content;             // screen area above bottom navigation
    LinearLayout bottomNav;
    LinearLayout selectionBar;
    ImageButton fab;

    String t(String en, String bnText) { return bn ? bnText : en; }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        bn = getSharedPreferences("settings", MODE_PRIVATE).getBoolean("bn", false);
        getWindow().setStatusBarColor(Color.WHITE);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        docsDir = new File(getFilesDir(), "docs");
        if (!docsDir.exists()) docsDir.mkdirs();

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.WHITE);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        selectionBar = new LinearLayout(this);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionBar.setBackgroundColor(0xFFF1EFE7);
        selectionBar.setPadding(dp(12), dp(6), dp(12), dp(6));
        selectionBar.setVisibility(View.GONE);
        bottomNav = new LinearLayout(this);
        bottomNav.setOrientation(LinearLayout.HORIZONTAL);
        bottomNav.setBackgroundColor(Color.WHITE);
        column.addView(content);
        column.addView(selectionBar);
        column.addView(bottomNav);
        frame.addView(column);

        fab = new ImageButton(this);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(TEAL);
        fab.setBackground(circle);
        fab.setImageBitmap(iconBitmap(ICON_CAMERA, Color.WHITE, 120));
        fab.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        fab.setPadding(dp(16), dp(16), dp(16), dp(16));
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(dp(72), dp(72));
        flp.gravity = Gravity.BOTTOM | Gravity.END;
        flp.setMargins(0, 0, dp(20), dp(86));
        fab.setLayoutParams(flp);
        fab.setOnClickListener(v -> newDocumentThen(() -> openCamera(MODE_SINGLE)));
        frame.addView(fab);

        setContentView(frame);
        showTab(TAB_HOME);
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
        b.setText(s); b.setTextColor(fg);
        GradientDrawable bgd = new GradientDrawable();
        bgd.setColor(bg);
        bgd.setCornerRadius(dp(24));
        if (bg == 0xFFFFFFFF) bgd.setStroke(1, LINE);
        b.setBackground(bgd);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setAllCaps(false); b.setTextSize(15);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        b.setPadding(dp(18), dp(10), dp(18), dp(10));
        return b;
    }

    Button toolButton(String s, int fg) {
        Button b = button(s, 0xFFFFFFFF, fg);
        b.setSingleLine(true);
        b.setTextSize(14);
        b.setPadding(dp(4), dp(10), dp(4), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(dp(3), dp(4), dp(3), dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    // ---------- Icons (drawn, no image files needed) ----------
    static final int ICON_SCAN = 0, ICON_PDF = 1, ICON_IMAGE = 2, ICON_FOLDER = 3,
            ICON_ID = 4, ICON_TEXT = 5, ICON_HEART = 6, ICON_GRID = 7, ICON_CAMERA = 8,
            ICON_HOME = 9, ICON_FILES = 10, ICON_ME = 11;

    Bitmap iconBitmap(int type, int color, int size) {
        Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(size * 0.07f);
        p.setStrokeCap(Paint.Cap.ROUND);
        float s = size;
        switch (type) {
            case ICON_SCAN: {
                float m = s * 0.18f, l = s * 0.24f;
                c.drawLine(m, m + l, m, m, p); c.drawLine(m, m, m + l, m, p);
                c.drawLine(s - m - l, m, s - m, m, p); c.drawLine(s - m, m, s - m, m + l, p);
                c.drawLine(s - m, s - m - l, s - m, s - m, p); c.drawLine(s - m, s - m, s - m - l, s - m, p);
                c.drawLine(m + l, s - m, m, s - m, p); c.drawLine(m, s - m, m, s - m - l, p);
                c.drawLine(s * 0.3f, s * 0.5f, s * 0.7f, s * 0.5f, p);
                break;
            }
            case ICON_PDF: case ICON_FILES: {
                RectF r = new RectF(s * 0.26f, s * 0.14f, s * 0.74f, s * 0.86f);
                c.drawRoundRect(r, s * 0.06f, s * 0.06f, p);
                if (type == ICON_PDF) {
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
            case ICON_IMAGE: {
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
            case ICON_FOLDER: {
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
            case ICON_ID: {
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
            case ICON_TEXT: {
                p.setStyle(Paint.Style.FILL);
                p.setTextSize(s * 0.72f);
                p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                p.setTextAlign(Paint.Align.CENTER);
                c.drawText("T", s * 0.5f, s * 0.76f, p);
                break;
            }
            case ICON_HEART: {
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
            case ICON_GRID: {
                p.setStyle(Paint.Style.FILL);
                float m = s * 0.18f, g = s * 0.08f, w = (s - 2 * m - g) / 2;
                c.drawRoundRect(new RectF(m, m, m + w, m + w), s * 0.05f, s * 0.05f, p);
                c.drawRoundRect(new RectF(m + w + g, m, s - m, m + w), s * 0.05f, s * 0.05f, p);
                c.drawRoundRect(new RectF(m, m + w + g, m + w, s - m), s * 0.05f, s * 0.05f, p);
                c.drawRoundRect(new RectF(m + w + g, m + w + g, s - m, s - m), s * 0.05f, s * 0.05f, p);
                break;
            }
            case ICON_CAMERA: {
                RectF r = new RectF(s * 0.1f, s * 0.3f, s * 0.9f, s * 0.78f);
                c.drawRoundRect(r, s * 0.08f, s * 0.08f, p);
                c.drawLine(s * 0.36f, s * 0.3f, s * 0.44f, s * 0.18f, p);
                c.drawLine(s * 0.44f, s * 0.18f, s * 0.6f, s * 0.18f, p);
                c.drawLine(s * 0.6f, s * 0.18f, s * 0.68f, s * 0.3f, p);
                c.drawCircle(s * 0.5f, s * 0.54f, s * 0.15f, p);
                break;
            }
            case ICON_HOME: {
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
            case ICON_ME: {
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

    // ---------- Navigation ----------
    void showTab(int tab) {
        currentTab = tab;
        currentDoc = null;
        bottomNav.setVisibility(View.VISIBLE);
        fab.setVisibility(View.VISIBLE);
        buildBottomNav();
        updateSelectionBar();
        if (tab == TAB_HOME) showHome();
        else if (tab == TAB_FILES) showFiles();
        else if (tab == TAB_TOOLS) showTools();
        else showMe();
    }

    void buildBottomNav() {
        bottomNav.removeAllViews();
        View divider = new View(this);
        divider.setBackgroundColor(LINE);
        divider.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        // divider is added as first child of a wrapper effect via padding trick:
        String[] labels = {t("Home", "হোম"), t("Files", "ফাইল"), t("Tools", "টুলস")};
        int[] icons = {ICON_HOME, ICON_FILES, ICON_GRID};
        for (int i = 0; i < 3; i++) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setPadding(0, dp(8), 0, dp(8));
            item.setLayoutParams(new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            int color = (i == currentTab) ? TEAL : MUTED;
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(iconBitmap(icons[i], color, 96));
            iv.setLayoutParams(new LinearLayout.LayoutParams(dp(26), dp(26)));
            item.addView(iv);
            TextView navLabel = text(labels[i], 13, color, i == currentTab);
            navLabel.setGravity(Gravity.CENTER);
            navLabel.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            item.addView(navLabel);
            final int tab = i;
            item.setOnClickListener(v -> showTab(tab));
            bottomNav.addView(item);
        }
    }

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

    // ---------- Home (CamScanner-style) ----------
    void showHome() {
        content.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(14), dp(16), dp(90));

        // search row + language + donation
        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText search = new EditText(this);
        search.setHint(t("Search", "খুঁজুন"));
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setBackground(rounded(0xFFF3F2EE, 10));
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        search.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        topRow.addView(search);
        Button lang = button(bn ? "EN" : "বাংলা", 0xFFFFFFFF, INK);
        lang.setOnClickListener(v -> {
            bn = !bn;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("bn", bn).apply();
            showTab(currentTab);
        });
        topRow.addView(lang);
        ImageView heart = new ImageView(this);
        heart.setImageBitmap(iconBitmap(ICON_HEART, GOLD, 120));
        heart.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(34)));
        heart.setOnClickListener(v -> openDonation());
        topRow.addView(heart);
        page.addView(topRow);

        page.addView(toolGrid());

        // recents header
        LinearLayout recHead = new LinearLayout(this);
        recHead.setOrientation(LinearLayout.HORIZONTAL);
        recHead.setGravity(Gravity.CENTER_VERTICAL);
        recHead.setPadding(0, dp(18), 0, dp(6));
        TextView recTitle = text(t("Recents", "সাম্প্রতিক"), 24, INK, true);
        recTitle.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        recHead.addView(recTitle);
        TextView viewAll = text(t("View All  ›", "সব দেখুন  ›"), 15, MUTED, false);
        viewAll.setOnClickListener(v -> showTab(TAB_FILES));
        recHead.addView(viewAll);
        page.addView(recHead);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        fillDocList(list, "", 10);
        page.addView(list);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                fillDocList(list, s.toString(), 50);
            }
            public void afterTextChanged(Editable s) { }
        });

        scroll.addView(page);
        content.addView(scroll);
    }

    LinearLayout toolGrid() {
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(0, dp(16), 0, 0);
        Object[][] tiles = {
                {ICON_SCAN, t("Smart Scan", "স্মার্ট স্ক্যান"), TEAL},
                {ICON_PDF, t("PDF Tools", "PDF টুলস"), 0xFFD9534F},
                {ICON_IMAGE, t("Import Images", "ছবি আনুন"), 0xFF3E7CB1},
                {ICON_FOLDER, t("Import Files", "ফাইল আনুন"), 0xFF3E7CB1},
                {ICON_ID, t("ID Cards", "আইডি কার্ড"), TEAL},
                {ICON_TEXT, t("Extract Text", "লেখা বের করুন"), TEAL},
                {ICON_HEART, t("Donation", "অনুদান"), GOLD},
                {ICON_GRID, t("All", "সব"), TEAL},
        };
        for (int row = 0; row < 2; row++) {
            LinearLayout r = new LinearLayout(this);
            r.setOrientation(LinearLayout.HORIZONTAL);
            for (int col = 0; col < 4; col++) {
                int idx = row * 4 + col;
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER_HORIZONTAL);
                tile.setPadding(dp(2), dp(8), dp(2), dp(8));
                tile.setLayoutParams(new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1));
                ImageView iv = new ImageView(this);
                GradientDrawable bg = new GradientDrawable();
                bg.setShape(GradientDrawable.OVAL);
                bg.setColor(Color.WHITE);
                bg.setStroke(1, LINE);
                iv.setBackground(bg);
                iv.setImageBitmap(iconBitmap((Integer) tiles[idx][0], (Integer) tiles[idx][2], 128));
                iv.setPadding(dp(14), dp(14), dp(14), dp(14));
                iv.setLayoutParams(new LinearLayout.LayoutParams(dp(64), dp(64)));
                tile.addView(iv);
                TextView label = text((String) tiles[idx][1], 14, INK, false);
                label.setGravity(Gravity.CENTER);
                label.setPadding(0, dp(6), 0, 0);
                tile.addView(label);
                final int action = idx;
                tile.setOnClickListener(v -> toolAction(action));
                r.addView(tile);
            }
            grid.addView(r);
        }
        return grid;
    }

    void toolAction(int idx) {
        switch (idx) {
            case 0: newDocumentThen(() -> openCamera(MODE_SINGLE)); break;
            case 1: pdfToolsDialog(); break;
            case 2: newDocumentThen(this::pickGallery); break;
            case 3: newDocumentThen(this::pickFiles); break;
            case 4: startIdCard(); break;
            case 5: toast(t("Extract Text is coming soon. It needs an extra OCR library.",
                    "লেখা বের করার ফিচার শীঘ্রই আসছে। এর জন্য আলাদা OCR লাইব্রেরি লাগবে।")); break;
            case 6: openDonation(); break;
            case 7: showTab(TAB_TOOLS); break;
        }
    }

    void openDonation() {
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://rdb-bd.github.io/donate/")));
    }

    void fillDocList(LinearLayout list, String query, int limit) {
        list.removeAllViews();
        String q = query.trim().toLowerCase(Locale.ENGLISH);
        List<File> docs = documents();
        int shown = 0;
        for (File doc : docs) {
            if (shown >= limit) break;
            if (!q.isEmpty() && !doc.getName().toLowerCase(Locale.ENGLISH).contains(q)) continue;
            shown++;
            list.addView(docRow(doc));
            View line = new View(this);
            line.setBackgroundColor(LINE);
            line.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1));
            list.addView(line);
        }
        if (shown == 0) {
            TextView empty = text(docs.isEmpty()
                    ? t("No documents yet. Tap the camera button to scan your first one.",
                        "এখনো কোনো ডকুমেন্ট নেই। ক্যামেরা বাটনে চাপ দিয়ে প্রথমটি স্ক্যান করুন।")
                    : t("No document matches your search.", "খোঁজার সাথে মিলে এমন ডকুমেন্ট নেই।"),
                    16, MUTED, false);
            empty.setPadding(dp(4), dp(24), dp(4), dp(8));
            list.addView(empty);
        }
    }

    LinearLayout docRow(File doc) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(2), dp(12), dp(2), dp(12));
        List<File> pgs = pages(doc);
        ImageView thumb = new ImageView(this);
        if (!pgs.isEmpty()) thumb.setImageBitmap(decodeScaled(pgs.get(0), 160));
        thumb.setBackground(rounded(0xFFF3F2EE, 6));
        thumb.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(72)));
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        row.addView(thumb);
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(14), 0, dp(8), 0);
        info.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        TextView name = text(doc.getName(), 17, INK, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);
        String date = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ENGLISH)
                .format(new Date(doc.lastModified()));
        info.addView(text(date + "  |  " + pgs.size() + t(" page(s)", " পৃষ্ঠা"), 14, MUTED, false));
        row.addView(info);
        CheckBox check = new CheckBox(this);
        check.setChecked(selected.contains(doc.getAbsolutePath()));
        check.setOnCheckedChangeListener((b, isChecked) -> {
            if (isChecked) selected.add(doc.getAbsolutePath());
            else selected.remove(doc.getAbsolutePath());
            updateSelectionBar();
        });
        row.addView(check);
        row.setOnClickListener(v -> { currentDoc = doc; currentPage = 0; showDoc(); });
        row.setOnLongClickListener(v -> { docOptions(doc); return true; });
        return row;
    }

    void updateSelectionBar() {
        if (selected.isEmpty() || currentDoc != null) {
            selectionBar.setVisibility(View.GONE);
            return;
        }
        selectionBar.setVisibility(View.VISIBLE);
        selectionBar.removeAllViews();
        TextView count = text(selected.size() + t(" selected", "টি বেছে নেওয়া"), 15, INK, true);
        count.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        selectionBar.addView(count);
        Button merge = button(t("Merge", "একত্র করুন"), GREEN, Color.WHITE);
        merge.setOnClickListener(v -> mergeSelected());
        Button share = button(t("Share", "শেয়ার"), 0xFFFFFFFF, INK);
        share.setOnClickListener(v -> shareSelected());
        Button del = button(t("Delete", "মুছুন"), 0xFFFFFFFF, 0xFFB02028);
        del.setOnClickListener(v -> deleteSelected());
        selectionBar.addView(merge);
        selectionBar.addView(share);
        selectionBar.addView(del);
    }

    List<File> selectedDocs() {
        List<File> out = new ArrayList<>();
        for (File doc : documents())
            if (selected.contains(doc.getAbsolutePath())) out.add(doc);
        return out;
    }

    void mergeSelected() {
        List<File> docs = selectedDocs();
        if (docs.size() < 2) {
            toast(t("Select at least 2 documents to merge", "একত্র করতে কমপক্ষে ২টি ডকুমেন্ট বেছে নিন"));
            return;
        }
        File merged = new File(docsDir, "Merged " + new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ENGLISH).format(new Date()));
        merged.mkdirs();
        int n = 0;
        for (File doc : docs) {
            for (File page : pages(doc)) {
                n++;
                copyFile(page, new File(merged, String.format(Locale.ENGLISH, "page-%03d.jpg", n)));
            }
        }
        selected.clear();
        currentDoc = merged;
        currentPage = 0;
        toast(t("Merged into one document", "একটি ডকুমেন্টে একত্র করা হয়েছে"));
        showDoc();
    }

    void shareSelected() {
        List<File> docs = selectedDocs();
        if (docs.size() == 1) { sharePdf(docs.get(0)); return; }
        ArrayList<Uri> uris = new ArrayList<>();
        for (File doc : docs) {
            File pdf = buildPdf(doc);
            if (pdf != null) uris.add(FileProvider.uriFor(pdf));
        }
        if (uris.isEmpty()) return;
        Intent i = new Intent(Intent.ACTION_SEND_MULTIPLE);
        i.setType("application/pdf");
        i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, t("Share PDFs", "PDF শেয়ার করুন")));
    }

    void deleteSelected() {
        new AlertDialog.Builder(this)
                .setMessage(t("Delete selected documents?", "বেছে নেওয়া ডকুমেন্টগুলো মুছে ফেলবেন?"))
                .setPositiveButton(t("Delete", "মুছে ফেলুন"), (d, i) -> {
                    for (File doc : selectedDocs()) {
                        for (File f : pages(doc)) f.delete();
                        doc.delete();
                    }
                    selected.clear();
                    showTab(currentTab);
                }).setNegativeButton(t("Cancel", "বাতিল"), null).show();
    }

    void copyFile(File src, File dest) {
        try (InputStream in = new FileInputStream(src);
             OutputStream out = new FileOutputStream(dest)) {
            byte[] buf = new byte[8192]; int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Exception ignored) { }
    }

    // ---------- Files / Tools / Me tabs ----------
    void showFiles() {
        content.removeAllViews();
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(14), dp(16), 0);
        page.addView(text(t("Files", "ফাইল"), 24, INK, true));
        EditText search = new EditText(this);
        search.setHint(t("Search documents", "ডকুমেন্ট খুঁজুন"));
        search.setSingleLine(true);
        search.setTextSize(16);
        search.setBackground(rounded(0xFFF3F2EE, 10));
        search.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        sp.setMargins(0, dp(12), 0, dp(8));
        search.setLayoutParams(sp);
        page.addView(search);
        ScrollView scroll = new ScrollView(this);
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, 0, 0, dp(90));
        fillDocList(list, "", 500);
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                fillDocList(list, s.toString(), 500);
            }
            public void afterTextChanged(Editable s) { }
        });
        scroll.addView(list);
        page.addView(scroll);
        content.addView(page);
    }

    void showTools() {
        content.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(14), dp(16), dp(90));
        page.addView(text(t("Tools", "টুলস"), 24, INK, true));
        page.addView(toolGrid());
        String[][] rows = {
                {t("Smart Scan", "স্মার্ট স্ক্যান"), t("Scan a document with the camera", "ক্যামেরা দিয়ে ডকুমেন্ট স্ক্যান করুন")},
                {t("Batch Scan", "ব্যাচ স্ক্যান"), t("Scan many pages one after another", "একটার পর একটা অনেক পৃষ্ঠা স্ক্যান করুন")},
                {t("ID Cards", "আইডি কার্ড"), t("Front and back of an ID card on one page", "আইডি কার্ডের সামনে-পেছনে এক পৃষ্ঠায়")},
                {t("Import Images", "ছবি আনুন"), t("Make a document from gallery photos", "গ্যালারির ছবি দিয়ে ডকুমেন্ট বানান")},
                {t("Import Files", "ফাইল আনুন"), t("Import a PDF or image file", "PDF বা ছবির ফাইল আনুন")},
                {t("PDF Tools", "PDF টুলস"), t("Merge documents into one PDF", "ডকুমেন্ট একত্র করে একটি PDF বানান")},
                {t("Extract Text", "লেখা বের করুন"), t("Coming soon", "শীঘ্রই আসছে")},
        };
        for (int i = 0; i < rows.length; i++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(4), dp(14), dp(4), dp(14));
            row.addView(text(rows[i][0], 17, INK, true));
            row.addView(text(rows[i][1], 14, MUTED, false));
            final int idx = i;
            row.setOnClickListener(v -> {
                if (idx == 0) newDocumentThen(() -> openCamera(MODE_SINGLE));
                else if (idx == 1) newDocumentThen(() -> openCamera(MODE_BATCH));
                else if (idx == 2) startIdCard();
                else if (idx == 3) newDocumentThen(this::pickGallery);
                else if (idx == 4) newDocumentThen(this::pickFiles);
                else if (idx == 5) pdfToolsDialog();
                else toolAction(5);
            });
            page.addView(row);
            View line = new View(this);
            line.setBackgroundColor(LINE);
            line.setLayoutParams(new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1));
            page.addView(line);
        }
        scroll.addView(page);
        content.addView(scroll);
    }

    void showMe() {
        content.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(16), dp(14), dp(16), dp(90));
        page.addView(text("RDB Scanner", 26, INK, true));
        page.addView(text(t("Version 1.2 — free forever, no ads, no watermark.",
                "ভার্সন 1.2 — চিরদিন ফ্রি, বিজ্ঞাপন ছাড়া, ওয়াটারমার্ক ছাড়া।"), 15, MUTED, false));
        TextView about = text(t("Built by RDB.BD, a non-political, non-profit humanitarian platform in Bangladesh. Everything you scan stays on your phone.",
                "বাংলাদেশের অরাজনৈতিক, অলাভজনক মানবিক প্ল্যাটফর্ম RDB.BD-এর তৈরি। আপনার স্ক্যান করা সবকিছু আপনার ফোনেই থাকে।"), 15, INK, false);
        about.setPadding(0, dp(16), 0, dp(16));
        page.addView(about);
        Button donate = button("Donation", GREEN, Color.WHITE);
        donate.setOnClickListener(v -> openDonation());
        page.addView(donate);
        Button site = button("rdb.bd", 0xFFFFFFFF, INK);
        site.setOnClickListener(v -> startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.rdb.bd"))));
        page.addView(site);
        Button lang = button(bn ? "Switch to English" : "বাংলায় বদলান", 0xFFFFFFFF, INK);
        lang.setOnClickListener(v -> {
            bn = !bn;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("bn", bn).apply();
            showTab(TAB_ME);
        });
        page.addView(lang);
        scroll.addView(page);
        content.addView(scroll);
    }

    void pdfToolsDialog() {
        String[] items = {t("Merge selected documents", "বেছে নেওয়া ডকুমেন্ট একত্র করুন"),
                t("How to merge", "কীভাবে একত্র করবেন")};
        new AlertDialog.Builder(this).setTitle(t("PDF Tools", "PDF টুলস")).setItems(items, (d, i) -> {
            if (i == 0) mergeSelected();
            else toast(t("Tick the boxes beside documents, then tap Merge.",
                    "ডকুমেন্টের পাশের বাক্সে টিক দিন, তারপর একত্র করুন বাটনে চাপ দিন।"));
        }).show();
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
                        if (doc.renameTo(dest) && doc.equals(currentDoc)) currentDoc = dest;
                    }
                    if (currentDoc == null) showTab(currentTab); else showDoc();
                }).setNegativeButton(t("Cancel", "বাতিল"), null).show();
    }

    void confirmDelete(File doc) {
        new AlertDialog.Builder(this)
                .setMessage(t("Delete this document?", "এই ডকুমেন্টটি মুছে ফেলবেন?"))
                .setPositiveButton(t("Delete", "মুছে ফেলুন"), (d, i) -> {
                    for (File f : pages(doc)) f.delete();
                    doc.delete();
                    selected.remove(doc.getAbsolutePath());
                    showTab(TAB_HOME);
                }).setNegativeButton(t("Cancel", "বাতিল"), null).show();
    }

    // ---------- Create / capture / import ----------
    interface Action { void run(); }

    void newDocumentThen(Action a) { newDocumentNamed("Scan", a); }

    void newDocumentNamed(String prefix, Action a) {
        String name = prefix + " " + new SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.ENGLISH).format(new Date());
        File doc = new File(docsDir, name);
        int n = 1;
        while (doc.exists()) doc = new File(docsDir, name + " (" + (++n) + ")");
        doc.mkdirs();
        currentDoc = doc;
        currentPage = 0;
        a.run();
    }

    void startIdCard() {
        idCardFront = null;
        newDocumentNamed("ID Card", () -> openCamera(MODE_ID));
    }

    // External camera app, used only if in-app camera permission is refused.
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

    void pickFiles() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/pdf", "image/*"});
        i.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(i, REQ_FILE);
    }

    String pageName() {
        return String.format(Locale.ENGLISH, "page-%03d.jpg", pages(currentDoc).size() + 1);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (res != RESULT_OK) {
            if (currentDoc != null && pages(currentDoc).isEmpty()) { currentDoc.delete(); showTab(TAB_HOME); }
            else if (currentDoc != null) showDoc();
            return;
        }
        if (req == REQ_CAMERA && pendingCapture != null && pendingCapture.exists()) {
            normalizeCaptured(pendingCapture);
            currentPage = pages(currentDoc).size() - 1;
            showDoc();
        } else if ((req == REQ_GALLERY || req == REQ_FILE) && data != null) {
            List<Uri> uris = new ArrayList<>();
            if (data.getClipData() != null) {
                for (int i = 0; i < data.getClipData().getItemCount(); i++)
                    uris.add(data.getClipData().getItemAt(i).getUri());
            } else if (data.getData() != null) uris.add(data.getData());
            for (Uri u : uris) {
                String mime = getContentResolver().getType(u);
                if ("application/pdf".equals(mime)) renderPdf(u);
                else {
                    File dest = new File(currentDoc, pageName());
                    copyImage(u, dest);
                    if (dest.exists()) { autoTrim(dest); applyFilter(dest, 0); }
                }
            }
            if (pages(currentDoc).isEmpty()) { currentDoc.delete(); showTab(TAB_HOME); return; }
            currentPage = Math.max(0, pages(currentDoc).size() - 1);
            showDoc();
        }
    }

    void renderPdf(Uri uri) {
        try {
            ParcelFileDescriptor fd = getContentResolver().openFileDescriptor(uri, "r");
            if (fd == null) return;
            PdfRenderer renderer = new PdfRenderer(fd);
            for (int i = 0; i < renderer.getPageCount(); i++) {
                PdfRenderer.Page page = renderer.openPage(i);
                int w = 1240;
                int h = Math.max(1, page.getHeight() * w / Math.max(1, page.getWidth()));
                Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                bmp.eraseColor(Color.WHITE);
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                page.close();
                saveBitmap(bmp, new File(currentDoc, pageName()));
            }
            renderer.close();
            fd.close();
        } catch (Exception e) {
            toast(t("Could not import PDF", "PDF আনা যায়নি"));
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

    // ---------- In-app camera (CamScanner-style) ----------
    static final int MODE_WORD = 0, MODE_SIGN = 1, MODE_SINGLE = 2,
            MODE_BATCH = 3, MODE_ERASE = 4, MODE_ID = 5;
    static final int REQ_PERM = 10;

    int cameraMode = MODE_SINGLE;
    int pendingMode = MODE_SINGLE;
    boolean flashOn = false;
    boolean cameraScreenVisible = false;
    boolean capturing = false;
    android.view.TextureView textureView;
    android.hardware.camera2.CameraDevice cameraDevice;
    android.hardware.camera2.CameraCaptureSession captureSession;
    android.media.ImageReader imageReader;
    android.os.HandlerThread camThread;
    android.os.Handler camHandler;
    android.util.Size previewSize;
    int sensorOrientation = 90;
    LinearLayout modeStrip;
    TextView batchLabel;
    ImageView batchThumb;
    Button batchDone;
    TextView flashLabel;

    void openCamera(int mode) {
        pendingMode = mode;
        if (checkSelfPermission(android.Manifest.permission.CAMERA)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.CAMERA}, REQ_PERM);
            return;
        }
        showCameraScreen(mode);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] results) {
        super.onRequestPermissionsResult(req, perms, results);
        if (req == REQ_PERM) {
            if (results.length > 0 && results[0] == android.content.pm.PackageManager.PERMISSION_GRANTED)
                showCameraScreen(pendingMode);
            else {
                new AlertDialog.Builder(this)
                        .setTitle(t("Camera permission needed", "ক্যামেরার অনুমতি লাগবে"))
                        .setMessage(t("Allow camera permission in Settings to scan documents.",
                                "ডকুমেন্ট স্ক্যান করতে সেটিংস থেকে ক্যামেরার অনুমতি দিন।"))
                        .setPositiveButton(t("Open Settings", "সেটিংস খুলুন"), (d, i) -> {
                            Intent intent = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:" + getPackageName()));
                            startActivity(intent);
                        })
                        .setNegativeButton(t("Cancel", "বাতিল"), (d, i) -> {
                            if (currentDoc != null && pages(currentDoc).isEmpty()) currentDoc.delete();
                            showTab(TAB_HOME);
                        }).show();
            }
        }
    }

    void showCameraScreen(int mode) {
        cameraMode = mode;
        cameraScreenVisible = true;
        bottomNav.setVisibility(View.GONE);
        fab.setVisibility(View.GONE);
        selectionBar.setVisibility(View.GONE);
        content.removeAllViews();

        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.BLACK);
        frame.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        textureView = new android.view.TextureView(this);
        frame.addView(textureView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        textureView.setSurfaceTextureListener(new android.view.TextureView.SurfaceTextureListener() {
            public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture st, int w, int h) {
                startCamera(w, h);
            }
            public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture st, int w, int h) {
                configureTransform(w, h);
            }
            public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture st) {
                closeCamera();
                return true;
            }
            public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture st) { }
        });

        // top bar: close, flash, HD, menu
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(18), dp(14), dp(18), dp(10));
        TextView close = text("✕", 26, Color.WHITE, false);
        close.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        close.setOnClickListener(v -> exitCamera());
        top.addView(close);
        flashLabel = text(flashOn ? t("Flash On", "ফ্ল্যাশ চালু") : t("Flash Off", "ফ্ল্যাশ বন্ধ"), 15, Color.WHITE, false);
        flashLabel.setPadding(dp(10), 0, dp(10), 0);
        flashLabel.setOnClickListener(v -> {
            flashOn = !flashOn;
            flashLabel.setText(flashOn ? t("Flash On", "ফ্ল্যাশ চালু") : t("Flash Off", "ফ্ল্যাশ বন্ধ"));
            startPreview();
        });
        top.addView(flashLabel);
        TextView hd = text("HD", 14, Color.BLACK, true);
        hd.setBackground(rounded(Color.WHITE, 4));
        hd.setPadding(dp(6), dp(2), dp(6), dp(2));
        top.addView(hd);
        TextView menu = text("⋮", 26, Color.WHITE, true);
        menu.setPadding(dp(16), 0, 0, 0);
        menu.setOnClickListener(v -> cameraMenu());
        top.addView(menu);
        FrameLayout.LayoutParams topLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        topLp.gravity = Gravity.TOP;
        frame.addView(top, topLp);

        // bottom controls: modes, batch info, shutter row
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(0xCC000000);
        bottom.setPadding(0, dp(6), 0, dp(18));

        HorizontalScrollView modeScroll = new HorizontalScrollView(this);
        modeScroll.setHorizontalScrollBarEnabled(false);
        modeStrip = new LinearLayout(this);
        modeStrip.setOrientation(LinearLayout.HORIZONTAL);
        modeStrip.setGravity(Gravity.CENTER);
        modeScroll.addView(modeStrip);
        bottom.addView(modeScroll);
        buildModeStrip();

        LinearLayout batchRow = new LinearLayout(this);
        batchRow.setOrientation(LinearLayout.HORIZONTAL);
        batchRow.setGravity(Gravity.CENTER_VERTICAL);
        batchRow.setPadding(dp(18), dp(4), dp(18), 0);
        batchThumb = new ImageView(this);
        batchThumb.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(52)));
        batchThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        batchThumb.setBackground(rounded(0xFF222222, 4));
        batchRow.addView(batchThumb);
        batchLabel = text("", 15, Color.WHITE, false);
        batchLabel.setPadding(dp(10), 0, 0, 0);
        batchLabel.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        batchRow.addView(batchLabel);
        batchDone = button(t("Done", "শেষ"), TEAL, Color.WHITE);
        batchDone.setVisibility(View.GONE);
        batchDone.setOnClickListener(v -> {
            closeCameraScreen();
            currentPage = Math.max(0, pages(currentDoc).size() - 1);
            showDoc();
        });
        batchRow.addView(batchDone);
        bottom.addView(batchRow);
        updateBatchInfo();

        LinearLayout shutterRow = new LinearLayout(this);
        shutterRow.setOrientation(LinearLayout.HORIZONTAL);
        shutterRow.setGravity(Gravity.CENTER_VERTICAL);
        shutterRow.setPadding(dp(10), dp(10), dp(10), 0);
        shutterRow.addView(cameraSideButton(ICON_GRID, t("All Features", "সব ফিচার"), v -> {
            closeCameraScreen();
            if (currentDoc != null && pages(currentDoc).isEmpty()) currentDoc.delete();
            showTab(TAB_TOOLS);
        }));
        // shutter
        FrameLayout shutterWrap = new FrameLayout(this);
        shutterWrap.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        View ring = new View(this);
        GradientDrawable ringBg = new GradientDrawable();
        ringBg.setShape(GradientDrawable.OVAL);
        ringBg.setColor(Color.TRANSPARENT);
        ringBg.setStroke(dp(5), TEAL);
        ring.setBackground(ringBg);
        FrameLayout.LayoutParams ringLp = new FrameLayout.LayoutParams(dp(84), dp(84));
        ringLp.gravity = Gravity.CENTER;
        shutterWrap.addView(ring, ringLp);
        View shutter = new View(this);
        GradientDrawable shutterBg = new GradientDrawable();
        shutterBg.setShape(GradientDrawable.OVAL);
        shutterBg.setColor(Color.WHITE);
        shutter.setBackground(shutterBg);
        FrameLayout.LayoutParams shLp = new FrameLayout.LayoutParams(dp(68), dp(68));
        shLp.gravity = Gravity.CENTER;
        shutterWrap.addView(shutter, shLp);
        shutterWrap.setOnClickListener(v -> takePhoto());
        shutterRow.addView(shutterWrap);
        shutterRow.addView(cameraSideButton(ICON_IMAGE, t("Import Images", "ছবি আনুন"), v -> {
            closeCameraScreen();
            pickGallery();
        }));
        shutterRow.addView(cameraSideButton(ICON_FOLDER, t("Import Files", "ফাইল আনুন"), v -> {
            closeCameraScreen();
            pickFiles();
        }));
        bottom.addView(shutterRow);

        FrameLayout.LayoutParams bottomLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        bottomLp.gravity = Gravity.BOTTOM;
        frame.addView(bottom, bottomLp);

        content.addView(frame);
        if (textureView.isAvailable()) startCamera(textureView.getWidth(), textureView.getHeight());
    }

    LinearLayout cameraSideButton(int icon, String label, View.OnClickListener listener) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER_HORIZONTAL);
        item.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(iconBitmap(icon, Color.WHITE, 120));
        iv.setLayoutParams(new LinearLayout.LayoutParams(dp(32), dp(32)));
        item.addView(iv);
        TextView tv = text(label, 13, Color.WHITE, false);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(4), 0, 0);
        item.addView(tv);
        item.setOnClickListener(listener);
        return item;
    }

    void buildModeStrip() {
        modeStrip.removeAllViews();
        String[] labels = {t("Word", "ওয়ার্ড"), t("Sign", "সাইন"), t("Single", "সিঙ্গল"),
                t("Batch", "ব্যাচ"), t("Smart Erase", "স্মার্ট ইরেজ"), t("ID Card", "আইডি কার্ড")};
        for (int i = 0; i < labels.length; i++) {
            LinearLayout item = new LinearLayout(this);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER_HORIZONTAL);
            item.setPadding(dp(16), dp(8), dp(16), dp(4));
            boolean active = (i == cameraMode);
            item.addView(text(labels[i], 16, active ? TEAL : Color.WHITE, active));
            View underline = new View(this);
            underline.setBackgroundColor(active ? TEAL : Color.TRANSPARENT);
            LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(dp(36), dp(3));
            ulp.setMargins(0, dp(5), 0, 0);
            underline.setLayoutParams(ulp);
            item.addView(underline);
            final int mode = i;
            item.setOnClickListener(v -> {
                cameraMode = mode;
                if (mode != MODE_ID) idCardFront = null;
                buildModeStrip();
                updateBatchInfo();
            });
            modeStrip.addView(item);
        }
    }

    void updateBatchInfo() {
        if (batchLabel == null) return;
        int count = currentDoc == null ? 0 : pages(currentDoc).size();
        if (cameraMode == MODE_BATCH) {
            batchLabel.setText(count + t(" page(s) scanned", " পৃষ্ঠা স্ক্যান হয়েছে"));
            batchDone.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
            if (count > 0) batchThumb.setImageBitmap(decodeScaled(pages(currentDoc).get(count - 1), 120));
        } else if (cameraMode == MODE_ID) {
            batchLabel.setText(idCardFront == null
                    ? t("Scan the front side of the ID card", "আইডি কার্ডের সামনের দিক স্ক্যান করুন")
                    : t("Now scan the back side", "এবার পেছনের দিক স্ক্যান করুন"));
            batchDone.setVisibility(View.GONE);
        } else {
            batchLabel.setText("");
            batchDone.setVisibility(View.GONE);
        }
    }

    void cameraMenu() {
        String[] items = {t("Import Images", "ছবি আনুন"), t("Import Files", "ফাইল আনুন"),
                t("All Features", "সব ফিচার")};
        new AlertDialog.Builder(this).setItems(items, (d, i) -> {
            closeCameraScreen();
            if (i == 0) pickGallery();
            else if (i == 1) pickFiles();
            else {
                if (currentDoc != null && pages(currentDoc).isEmpty()) currentDoc.delete();
                showTab(TAB_TOOLS);
            }
        }).show();
    }

    void exitCamera() {
        closeCameraScreen();
        if (currentDoc != null && pages(currentDoc).isEmpty()) {
            currentDoc.delete();
            showTab(TAB_HOME);
        } else if (currentDoc != null) {
            currentPage = pages(currentDoc).size() - 1;
            showDoc();
        } else showTab(TAB_HOME);
    }

    void closeCameraScreen() {
        cameraScreenVisible = false;
        closeCamera();
    }

    void startCamera(int viewWidth, int viewHeight) {
        camThread = new android.os.HandlerThread("camera");
        camThread.start();
        camHandler = new android.os.Handler(camThread.getLooper());
        try {
            android.hardware.camera2.CameraManager manager =
                    (android.hardware.camera2.CameraManager) getSystemService(CAMERA_SERVICE);
            String cameraId = null;
            android.hardware.camera2.CameraCharacteristics chars = null;
            for (String id : manager.getCameraIdList()) {
                android.hardware.camera2.CameraCharacteristics c = manager.getCameraCharacteristics(id);
                Integer facing = c.get(android.hardware.camera2.CameraCharacteristics.LENS_FACING);
                if (facing != null && facing == android.hardware.camera2.CameraCharacteristics.LENS_FACING_BACK) {
                    cameraId = id;
                    chars = c;
                    break;
                }
            }
            if (cameraId == null) { toast(t("No camera found", "ক্যামেরা পাওয়া যায়নি")); return; }
            Integer so = chars.get(android.hardware.camera2.CameraCharacteristics.SENSOR_ORIENTATION);
            sensorOrientation = so == null ? 90 : so;
            android.hardware.camera2.params.StreamConfigurationMap map =
                    chars.get(android.hardware.camera2.CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            android.util.Size[] jpegSizes = map.getOutputSizes(android.graphics.ImageFormat.JPEG);
            android.util.Size jpeg = jpegSizes[0];
            for (android.util.Size s : jpegSizes)
                if (s.getWidth() <= 4200 && (long) s.getWidth() * s.getHeight() > (long) jpeg.getWidth() * jpeg.getHeight())
                    jpeg = s;
            imageReader = android.media.ImageReader.newInstance(
                    jpeg.getWidth(), jpeg.getHeight(), android.graphics.ImageFormat.JPEG, 2);
            imageReader.setOnImageAvailableListener(reader -> {
                android.media.Image image = reader.acquireLatestImage();
                if (image == null) return;
                try {
                    java.nio.ByteBuffer buffer = image.getPlanes()[0].getBuffer();
                    byte[] bytes = new byte[buffer.remaining()];
                    buffer.get(bytes);
                    try (OutputStream out = new FileOutputStream(pendingCapture)) {
                        out.write(bytes);
                    }
                } catch (Exception ignored) { }
                image.close();
                runOnUiThread(this::handleCaptured);
            }, camHandler);
            android.util.Size[] previewSizes = map.getOutputSizes(android.graphics.SurfaceTexture.class);
            previewSize = previewSizes[0];
            for (android.util.Size s : previewSizes) {
                if (s.getWidth() <= 1920 && s.getHeight() <= 1080
                        && (long) s.getWidth() * s.getHeight() > (long) previewSize.getWidth() * previewSize.getHeight())
                    previewSize = s;
            }
            android.graphics.SurfaceTexture st = textureView.getSurfaceTexture();
            st.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            configureTransform(viewWidth, viewHeight);
            manager.openCamera(cameraId, new android.hardware.camera2.CameraDevice.StateCallback() {
                public void onOpened(android.hardware.camera2.CameraDevice camera) {
                    cameraDevice = camera;
                    createSession();
                }
                public void onDisconnected(android.hardware.camera2.CameraDevice camera) {
                    camera.close();
                    cameraDevice = null;
                }
                public void onError(android.hardware.camera2.CameraDevice camera, int error) {
                    camera.close();
                    cameraDevice = null;
                    runOnUiThread(() -> toast(t("Camera error", "ক্যামেরায় সমস্যা হয়েছে")));
                }
            }, camHandler);
        } catch (Exception e) {
            toast(t("Could not open camera", "ক্যামেরা খোলা যায়নি"));
        }
    }

    void createSession() {
        try {
            android.view.Surface previewSurface = new android.view.Surface(textureView.getSurfaceTexture());
            List<android.view.Surface> surfaces = Arrays.asList(previewSurface, imageReader.getSurface());
            cameraDevice.createCaptureSession(surfaces,
                    new android.hardware.camera2.CameraCaptureSession.StateCallback() {
                        public void onConfigured(android.hardware.camera2.CameraCaptureSession session) {
                            captureSession = session;
                            startPreview();
                        }
                        public void onConfigureFailed(android.hardware.camera2.CameraCaptureSession session) {
                            runOnUiThread(() -> toast(t("Camera error", "ক্যামেরায় সমস্যা হয়েছে")));
                        }
                    }, camHandler);
        } catch (Exception ignored) { }
    }

    void startPreview() {
        if (cameraDevice == null || captureSession == null) return;
        try {
            android.hardware.camera2.CaptureRequest.Builder builder =
                    cameraDevice.createCaptureRequest(android.hardware.camera2.CameraDevice.TEMPLATE_PREVIEW);
            builder.addTarget(new android.view.Surface(textureView.getSurfaceTexture()));
            builder.set(android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE,
                    android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            builder.set(android.hardware.camera2.CaptureRequest.CONTROL_AE_MODE,
                    flashOn ? android.hardware.camera2.CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH
                            : android.hardware.camera2.CaptureRequest.CONTROL_AE_MODE_ON);
            captureSession.setRepeatingRequest(builder.build(), null, camHandler);
        } catch (Exception ignored) { }
    }

    void takePhoto() {
        if (cameraDevice == null || captureSession == null || capturing) return;
        capturing = true;
        pendingCapture = new File(currentDoc, pageName());
        try {
            android.hardware.camera2.CaptureRequest.Builder builder =
                    cameraDevice.createCaptureRequest(android.hardware.camera2.CameraDevice.TEMPLATE_STILL_CAPTURE);
            builder.addTarget(imageReader.getSurface());
            builder.set(android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE,
                    android.hardware.camera2.CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
            builder.set(android.hardware.camera2.CaptureRequest.FLASH_MODE,
                    flashOn ? android.hardware.camera2.CaptureRequest.FLASH_MODE_SINGLE
                            : android.hardware.camera2.CaptureRequest.FLASH_MODE_OFF);
            int rotation = getWindowManager().getDefaultDisplay().getRotation();
            int degrees = rotation == android.view.Surface.ROTATION_90 ? 90
                    : rotation == android.view.Surface.ROTATION_180 ? 180
                    : rotation == android.view.Surface.ROTATION_270 ? 270 : 0;
            builder.set(android.hardware.camera2.CaptureRequest.JPEG_ORIENTATION,
                    (sensorOrientation - degrees + 360) % 360);
            captureSession.capture(builder.build(),
                    new android.hardware.camera2.CameraCaptureSession.CaptureCallback() {
                        public void onCaptureCompleted(android.hardware.camera2.CameraCaptureSession s,
                                                       android.hardware.camera2.CaptureRequest r,
                                                       android.hardware.camera2.TotalCaptureResult result) {
                            capturing = false;
                        }
                        public void onCaptureFailed(android.hardware.camera2.CameraCaptureSession s,
                                                    android.hardware.camera2.CaptureRequest r,
                                                    android.hardware.camera2.CaptureFailure failure) {
                            capturing = false;
                        }
                    }, camHandler);
        } catch (Exception e) {
            capturing = false;
        }
    }

    void handleCaptured() {
        if (pendingCapture == null || !pendingCapture.exists()) return;
        normalizeCaptured(pendingCapture);
        autoTrim(pendingCapture);
        switch (cameraMode) {
            case MODE_BATCH:
                applyFilter(pendingCapture, 0);
                updateBatchInfo();
                break;
            case MODE_ID:
                if (idCardFront == null) {
                    File front = new File(currentDoc, "id-front.jpg");
                    pendingCapture.renameTo(front);
                    idCardFront = front;
                    updateBatchInfo();
                    toast(t("Front done. Now scan the back side.", "সামনের দিক হয়েছে। এবার পেছনের দিক স্ক্যান করুন।"));
                } else {
                    composeIdCard(idCardFront, pendingCapture);
                    idCardFront = null;
                    closeCameraScreen();
                    currentPage = 0;
                    showDoc();
                }
                break;
            case MODE_SIGN:
                applyFilter(pendingCapture, 2);
                closeCameraScreen();
                currentPage = pages(currentDoc).size() - 1;
                showDoc();
                toast(t("Signature cleaned to black and white", "স্বাক্ষর সাদা-কালো করে পরিষ্কার করা হয়েছে"));
                break;
            case MODE_ERASE:
                applyFilter(pendingCapture, 0);
                applyFilter(pendingCapture, 3);
                closeCameraScreen();
                currentPage = pages(currentDoc).size() - 1;
                showDoc();
                toast(t("Background cleaned", "পেছনের অংশ পরিষ্কার করা হয়েছে"));
                break;
            case MODE_WORD:
                applyFilter(pendingCapture, 0);
                closeCameraScreen();
                currentPage = pages(currentDoc).size() - 1;
                showDoc();
                toast(t("Extract Text is coming soon. Page saved as scan.",
                        "লেখা বের করার ফিচার শীঘ্রই আসছে। পৃষ্ঠা স্ক্যান হিসেবে রাখা হয়েছে।"));
                break;
            default: // MODE_SINGLE
                applyFilter(pendingCapture, 0);
                closeCameraScreen();
                currentPage = pages(currentDoc).size() - 1;
                showDoc();
        }
    }

    void composeIdCard(File front, File back) {
        Bitmap a = decodeScaled(front, 1600);
        Bitmap b = decodeScaled(back, 1600);
        if (a == null || b == null) return;
        int w = Math.max(a.getWidth(), b.getWidth());
        int gap = dp(24);
        Bitmap out = Bitmap.createBitmap(w, a.getHeight() + b.getHeight() + gap, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(Color.WHITE);
        c.drawBitmap(a, (w - a.getWidth()) / 2f, 0, null);
        c.drawBitmap(b, (w - b.getWidth()) / 2f, a.getHeight() + gap, null);
        saveBitmap(out, new File(currentDoc, "page-001.jpg"));
        front.delete();
        back.delete();
    }

    void configureTransform(int viewWidth, int viewHeight) {
        if (textureView == null || previewSize == null || viewWidth == 0 || viewHeight == 0) return;
        int rotation = getWindowManager().getDefaultDisplay().getRotation();
        Matrix matrix = new Matrix();
        RectF viewRect = new RectF(0, 0, viewWidth, viewHeight);
        float cx = viewRect.centerX(), cy = viewRect.centerY();
        if (rotation == android.view.Surface.ROTATION_90 || rotation == android.view.Surface.ROTATION_270) {
            RectF bufferRect = new RectF(0, 0, previewSize.getHeight(), previewSize.getWidth());
            bufferRect.offset(cx - bufferRect.centerX(), cy - bufferRect.centerY());
            matrix.setRectToRect(viewRect, bufferRect, Matrix.ScaleToFit.FILL);
            float scale = Math.max((float) viewHeight / previewSize.getHeight(),
                    (float) viewWidth / previewSize.getWidth());
            matrix.postScale(scale, scale, cx, cy);
            matrix.postRotate(90 * (rotation - 2), cx, cy);
        } else {
            // Portrait: preview buffer is landscape, scale to fill and center-crop.
            float previewAspect = (float) previewSize.getHeight() / previewSize.getWidth();
            float viewAspect = (float) viewWidth / viewHeight;
            float scaleX = 1f, scaleY = 1f;
            if (viewAspect > previewAspect) scaleY = viewAspect / previewAspect;
            else scaleX = previewAspect / viewAspect;
            matrix.setScale(scaleX, scaleY, cx, cy);
            if (rotation == android.view.Surface.ROTATION_180) matrix.postRotate(180, cx, cy);
        }
        textureView.setTransform(matrix);
    }

    void closeCamera() {
        try {
            if (captureSession != null) { captureSession.close(); captureSession = null; }
            if (cameraDevice != null) { cameraDevice.close(); cameraDevice = null; }
            if (imageReader != null) { imageReader.close(); imageReader = null; }
            if (camThread != null) { camThread.quitSafely(); camThread = null; }
        } catch (Exception ignored) { }
    }

    @Override protected void onPause() {
        super.onPause();
        if (cameraScreenVisible) closeCamera();
    }

    @Override protected void onResume() {
        super.onResume();
        if (cameraScreenVisible && textureView != null && textureView.isAvailable()
                && cameraDevice == null) {
            startCamera(textureView.getWidth(), textureView.getHeight());
        }
    }

    // ---------- Document view / editor ----------
    void showDoc() {
        List<File> pgs = pages(currentDoc);
        if (pgs.isEmpty()) { showTab(TAB_HOME); return; }
        currentPage = Math.max(0, Math.min(currentPage, pgs.size() - 1));
        bottomNav.setVisibility(View.GONE);
        fab.setVisibility(View.GONE);
        selectionBar.setVisibility(View.GONE);
        content.removeAllViews();

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(10), dp(10), dp(10), dp(4));
        TextView backBtn = text("‹", 34, INK, true);
        backBtn.setPadding(dp(8), 0, dp(8), 0);
        backBtn.setOnClickListener(v -> showTab(TAB_HOME));
        head.addView(backBtn);
        TextView title = text(currentDoc.getName() + "  ·  " + (currentPage + 1) + "/" + pgs.size(), 16, INK, true);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(title);
        Button lang = button(bn ? "EN" : "বাংলা", 0xFFFFFFFF, INK);
        lang.setOnClickListener(v -> {
            bn = !bn;
            getSharedPreferences("settings", MODE_PRIVATE).edit().putBoolean("bn", bn).apply();
            showDoc();
        });
        head.addView(lang);
        page.addView(head);

        ImageView preview = new ImageView(this);
        preview.setImageBitmap(decodeScaled(pgs.get(currentPage), 1400));
        preview.setScaleType(ImageView.ScaleType.FIT_CENTER);
        preview.setBackgroundColor(0xFFE9E4D8);
        preview.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));
        page.addView(preview);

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
            th.setBackgroundColor(i == currentPage ? TEAL : Color.WHITE);
            th.setPadding(dp(2), dp(2), dp(2), dp(2));
            final int idx = i;
            th.setOnClickListener(v -> { currentPage = idx; showDoc(); });
            thumbs.addView(th);
        }
        hs.addView(thumbs);
        page.addView(hs);

        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER);
        tools.setPadding(dp(6), 0, dp(6), 0);
        Button filter = toolButton(t("Filter", "ফিল্টার"), INK);
        filter.setOnClickListener(v -> filterDialog(pgs.get(currentPage), false));
        Button autoCrop = toolButton(t("Auto crop", "অটো ক্রপ"), INK);
        autoCrop.setOnClickListener(v -> { autoTrim(pgs.get(currentPage)); showDoc(); });
        Button crop = toolButton(t("Crop", "ক্রপ"), INK);
        crop.setOnClickListener(v -> cropDialog(pgs.get(currentPage)));
        Button rotate = toolButton(t("Rotate", "ঘোরান"), INK);
        rotate.setOnClickListener(v -> { rotatePage(pgs.get(currentPage)); showDoc(); });
        tools.addView(filter); tools.addView(autoCrop); tools.addView(crop); tools.addView(rotate);
        page.addView(tools);

        LinearLayout tools2 = new LinearLayout(this);
        tools2.setOrientation(LinearLayout.HORIZONTAL);
        tools2.setGravity(Gravity.CENTER);
        tools2.setPadding(dp(6), 0, dp(6), 0);
        Button moveLeft = toolButton(t("Move left", "বামে সরান"), INK);
        moveLeft.setOnClickListener(v -> movePage(-1));
        Button moveRight = toolButton(t("Move right", "ডানে সরান"), INK);
        moveRight.setOnClickListener(v -> movePage(1));
        Button filterAll = toolButton(t("Filter all", "সব ফিল্টার"), INK);
        filterAll.setOnClickListener(v -> filterDialog(pgs.get(currentPage), true));
        Button del = toolButton(t("Delete", "মুছুন"), 0xFFB02028);
        del.setOnClickListener(v -> { pgs.get(currentPage).delete(); renumber(); showDoc(); });
        tools2.addView(moveLeft); tools2.addView(moveRight); tools2.addView(filterAll); tools2.addView(del);
        page.addView(tools2);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER);
        bar.setPadding(dp(8), dp(4), dp(8), dp(16));
        Button add = button(t("Add page", "পৃষ্ঠা যোগ"), 0xFFFFFFFF, INK);
        add.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setItems(new String[]{t("Camera", "ক্যামেরা"), t("Gallery", "গ্যালারি")},
                        (d, i) -> { if (i == 0) openCamera(MODE_BATCH); else pickGallery(); }).show());
        Button pdf = button(t("Save PDF", "PDF রাখুন"), GREEN, Color.WHITE);
        pdf.setOnClickListener(v -> savePdfToDownloads(currentDoc));
        Button share = button(t("Share", "শেয়ার"), GOLD, Color.WHITE);
        share.setOnClickListener(v -> sharePdf(currentDoc));
        bar.addView(add); bar.addView(pdf); bar.addView(share);
        page.addView(bar);

        content.addView(page);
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

    // Auto crop: detect the document edges and straighten it, like a scanner.
    // Falls back to trimming white margins when no document is found.
    void autoTrim(File f) {
        if (!autoCropDocument(f)) trimMargins(f);
    }

    boolean autoCropDocument(File f) {
        Bitmap small = decodeScaled(f, 600);
        if (small == null) return false;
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
        Bitmap full = decodeScaled(f, MAX_IMAGE_DIM);
        if (full == null) return false;
        float sx = (float) full.getWidth() / w, sy = (float) full.getHeight() / h;
        float[] src = {
                tl[0] * sx, tl[1] * sy, tr[0] * sx, tr[1] * sy,
                br[0] * sx, br[1] * sy, bl[0] * sx, bl[1] * sy};
        int outW = (int) Math.min(MAX_IMAGE_DIM, (topEdge + bottomEdge) / 2 * sx);
        int outH = (int) Math.min(MAX_IMAGE_DIM, (leftEdge + rightEdge) / 2 * sy);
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

    double dist(float[] a, float[] b) {
        double dx = a[0] - b[0], dy = a[1] - b[1];
        return Math.sqrt(dx * dx + dy * dy);
    }

    // Trim empty white margins around the document.
    void trimMargins(File f) {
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
            c.drawBitmap(bmp, null, new RectF((w - dw) / 2, (h - dh) / 2, (w + dw) / 2, (h + dh) / 2), null);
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
        if (cameraScreenVisible) exitCamera();
        else if (currentDoc != null) showTab(TAB_HOME);
        else if (currentTab != TAB_HOME) showTab(TAB_HOME);
        else super.onBackPressed();
    }
}
