package bd.rdb.scanner;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Extract Text (OCR) with copy, share text, and Word export. */
class Ocr {
    // ---------- Extract Text (OCR) ----------
    static void extractText(MainActivity a, File doc) {
        List<File> pgs = a.pages(doc);
        if (pgs.isEmpty()) return;
        a.toast(a.t("Reading text...", "লেখা পড়া হচ্ছে..."));
        com.google.mlkit.vision.text.TextRecognizer recognizer =
                com.google.mlkit.vision.text.TextRecognition.getClient(
                        com.google.mlkit.vision.text.latin.TextRecognizerOptions.DEFAULT_OPTIONS);
        StringBuilder all = new StringBuilder();
        final int[] remaining = {pgs.size()};
        for (int i = 0; i < pgs.size(); i++) {
            Bitmap bmp = ImageOps.decodeScaled(pgs.get(i), 2000);
            final int pageNo = i + 1;
            if (bmp == null) { remaining[0]--; continue; }
            com.google.mlkit.vision.common.InputImage image =
                    com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0);
            recognizer.process(image)
                    .addOnSuccessListener(result -> {
                        synchronized (all) {
                            if (pgs.size() > 1) all.append("--- Page ").append(pageNo).append(" ---\n");
                            all.append(result.getText()).append("\n\n");
                        }
                        if (--remaining[0] == 0) showOcrResult(a, doc, all.toString().trim());
                    })
                    .addOnFailureListener(e -> {
                        if (--remaining[0] == 0) showOcrResult(a, doc, all.toString().trim());
                    });
        }
    }

    static void showOcrResult(MainActivity a, File doc, String text) {
        if (text.isEmpty()) {
            a.toast(a.t("No text found. Try a clearer photo.", "লেখা পাওয়া যায়নি। পরিষ্কার ছবি দিয়ে চেষ্টা করুন।"));
            return;
        }
        // Save beside the document so search can find it later.
        try (OutputStream out = new FileOutputStream(new File(doc, "ocr.txt"))) {
            out.write(text.getBytes("UTF-8"));
        } catch (Exception ignored) { }
        ScrollView scroll = new ScrollView(a);
        TextView tv = a.text(text, 16, MainActivity.INK, false);
        tv.setPadding(a.dp(20), a.dp(16), a.dp(20), a.dp(16));
        tv.setTextIsSelectable(true);
        scroll.addView(tv);
        new AlertDialog.Builder(a).setTitle(a.t("Extracted Text", "বের করা লেখা")).setView(scroll)
                .setPositiveButton(a.t("Copy", "কপি করুন"), (d, i) -> {
                    ClipboardManager cm = (ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("RDB Scanner", text));
                    a.toast(a.t("Copied", "কপি হয়েছে"));
                })
                .setNeutralButton(a.t("Share Word", "Word শেয়ার"), (d, i) -> shareWord(a, doc, text))
                .setNegativeButton(a.t("Share Text", "লেখা শেয়ার"), (d, i) -> {
                    Intent intent = new Intent(Intent.ACTION_SEND);
                    intent.setType("text/plain");
                    intent.putExtra(Intent.EXTRA_TEXT, text);
                    a.startActivity(Intent.createChooser(intent, a.t("Share Text", "লেখা শেয়ার")));
                }).show();
    }

    static void shareWord(MainActivity a, File doc, String text) {
        try {
            File out = new File(a.getCacheDir(), doc.getName() + ".docx");
            try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(out))) {
                zipEntry(zip, "[Content_Types].xml",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                        + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                        + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                        + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                        + "</Types>");
                zipEntry(zip, "_rels/.rels",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                        + "</Relationships>");
                StringBuilder xml = new StringBuilder(
                        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                        + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
                for (String line : text.split("\n")) {
                    xml.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                       .append(escapeXml(line)).append("</w:t></w:r></w:p>");
                }
                xml.append("</w:body></w:document>");
                zipEntry(zip, "word/document.xml", xml.toString());
            }
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("application/vnd.openxmlformats-officedocument.wordprocessingml.document");
            intent.putExtra(Intent.EXTRA_STREAM, FileProvider.uriFor(out));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            a.startActivity(Intent.createChooser(intent, a.t("Share Word", "Word শেয়ার")));
        } catch (Exception e) {
            a.toast(a.t("Could not create Word file", "Word ফাইল তৈরি করা যায়নি"));
        }
    }

    static void zipEntry(ZipOutputStream zip, String name, String content) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(content.getBytes("UTF-8"));
        zip.closeEntry();
    }

    static String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

}
