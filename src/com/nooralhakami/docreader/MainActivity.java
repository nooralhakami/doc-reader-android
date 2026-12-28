package com.nooralhakami.docreader;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.webkit.WebView;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;

public class MainActivity extends Activity {
    static final int REQ_OPEN = 42;
    static final long MAX_BYTES = 96L * 1024 * 1024;

    SharedPreferences prefs;
    boolean night;
    float fontSp = 17f;
    LinearLayout root;
    TextView titleView;
    String currentText = "";
    TextView bodyView;
    ScrollView scrollView;
    // PDF state
    PdfRenderer pdf; ParcelFileDescriptor pdfFd; int pdfPage = 0; float pdfZoom = 1f;
    ImageView pdfView; TextView pageLabel;
    // Image state
    ImageView imgView; float imgScale = 1f;

    int bg() { return night ? 0xFF121212 : 0xFFFFFBF2; }
    int fg() { return night ? 0xFFE8E3D8 : 0xFF1C1B17; }
    int accent() { return night ? 0xFF8FCB9B : 0xFF1B6B3A; }
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        prefs = getSharedPreferences("docreader", MODE_PRIVATE);
        night = prefs.getBoolean("night", false);
        fontSp = prefs.getFloat("font", 17f);
        showHome();
        Intent in = getIntent();
        if (in != null) handleIntent(in);
    }

    @Override protected void onNewIntent(Intent in) {
        super.onNewIntent(in);
        setIntent(in);
        handleIntent(in);
    }

    void handleIntent(Intent in) {
        Uri uri = null;
        if (Intent.ACTION_VIEW.equals(in.getAction())) uri = in.getData();
        else if (Intent.ACTION_SEND.equals(in.getAction()))
            uri = in.getParcelableExtra(Intent.EXTRA_STREAM);
        if (uri != null) openUri(uri);
    }

    // ---------- UI scaffolding ----------
    LinearLayout scaffold(String title, boolean back) {
        closePdf();
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(bg());
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(8), dp(10), dp(8), dp(6));
        if (back) bar.addView(btn("رجوع", v -> showHome()));
        titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(fg());
        titleView.setTextSize(18);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        bar.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(btn(night ? "نهاري" : "ليلي", v -> {
            night = !night;
            prefs.edit().putBoolean("night", night).apply();
            recreateKeep();
        }));
        root.addView(bar);
        setContentView(root);
        return root;
    }
    Uri lastUri; String lastName;
    void recreateKeep() {
        if (lastUri != null) openUri(lastUri); else showHome();
    }

    Button btn(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label);
        b.setTextColor(accent());
        b.setBackgroundColor(night ? 0xFF1E1E1E : 0xFFE7F0E4);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(44));
        lp.setMargins(dp(3), dp(2), dp(3), dp(2));
        b.setLayoutParams(lp);
        return b;
    }

    void showHome() {
        lastUri = null;
        LinearLayout r = scaffold("قارئ الوثائق", false);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(8), dp(18), dp(24));
        TextView sub = tv("يفتح ملفاتك من واتساب ومدير الملفات، دون إنترنت أو إعلانات أو حسابات.", 15);
        col.addView(sub);
        Button open = btn("فتح ملف", v -> pickFile());
        open.setTextSize(19);
        open.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(58)));
        col.addView(open);
        col.addView(tv("\nالأنواع المدعومة:", 16));
        col.addView(tv("PDF · Word ‏(DOCX/DOC) · Excel ‏(XLSX/XLS) · PowerPoint ‏(PPTX/PPT)\n"
            + "EPUB · ODT/ODS/ODP · HTML · RTF · Markdown · TXT/LOG\n"
            + "CSV/TSV · JSON · XML · صور JPG/PNG/WEBP/GIF/BMP", 15));
        String recents = prefs.getString("recents", "");
        if (!recents.isEmpty()) {
            col.addView(tv("\nالأخيرة:", 16));
            for (String line : recents.split("\n")) {
                String[] parts = line.split("\t", 2);
                if (parts.length < 2) continue;
                Button b = btn(parts[1], v -> openUri(Uri.parse(parts[0])));
                b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                b.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(48)));
                col.addView(b);
            }
        }
        col.addView(tv("\nالإصدار 2.0.0", 13));
        sv.addView(col);
        r.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    TextView tv(String t, float size) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(fg());
        v.setTextSize(size);
        v.setLineSpacing(0, 1.35f);
        return v;
    }

    void pickFile() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
            "application/pdf","text/*","application/json","application/rtf","application/epub+zip",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/msword","application/vnd.ms-excel","application/vnd.ms-powerpoint",
            "application/vnd.oasis.opendocument.text","application/vnd.oasis.opendocument.spreadsheet",
            "application/vnd.oasis.opendocument.presentation","image/*","application/octet-stream"});
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_OPEN);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_OPEN && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {}
            openUri(uri);
        }
    }

    String displayName(Uri uri) {
        String name = null;
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) name = c.getString(i);
            }
        } catch (Exception ignored) {}
        if (name == null) name = uri.getLastPathSegment();
        return name == null ? "ملف" : name;
    }

    void remember(Uri uri, String name) {
        String rec = prefs.getString("recents", "");
        List<String> lines = new ArrayList<>();
        lines.add(uri.toString() + "\t" + name);
        for (String l : rec.split("\n"))
            if (!l.isEmpty() && !l.startsWith(uri.toString() + "\t") && lines.size() < 12) lines.add(l);
        prefs.edit().putString("recents", TextUtils.join("\n", lines)).apply();
    }

    byte[] readAll(Uri uri) throws IOException {
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("تعذر فتح الملف");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[65536]; int r; long total = 0;
            while ((r = in.read(buf)) > 0) {
                total += r;
                if (total > MAX_BYTES) throw new IOException("الملف كبير جدًا (أكثر من 96MB)");
                bos.write(buf, 0, r);
            }
            return bos.toByteArray();
        }
    }

    void openUri(Uri uri) {
        lastUri = uri;
        String name = displayName(uri);
        lastName = name;
        LinearLayout r = scaffold(name, true);
        TextView loading = tv("جارٍ الفتح…", 16);
        loading.setPadding(dp(18), dp(18), dp(18), dp(18));
        r.addView(loading);
        new Thread(() -> {
            try {
                String ext = Parsers.extOf(name);
                String mime = getContentResolver().getType(uri);
                if (ext.equals("pdf") || "application/pdf".equals(mime)) {
                    runOnUiThread(() -> showPdf(uri, name));
                    return;
                }
                byte[] data = readAll(uri);
                remember(uri, name);
                if (Parsers.isPdf(data)) { runOnUiThread(() -> showPdf(uri, name)); return; }
                if (Parsers.isImage(data) || ext.matches("jpg|jpeg|png|webp|gif|bmp")) {
                    runOnUiThread(() -> showImage(data, name));
                    return;
                }
                String text; boolean mono = false; boolean markdown = false; String note = null;
                switch (ext) {
                    case "docx": text = Parsers.parseDocx(data); break;
                    case "xlsx": text = Parsers.parseXlsx(data); mono = true; break;
                    case "pptx": text = Parsers.parsePptx(data); break;
                    case "odt": case "ods": case "odp": text = Parsers.parseOdf(data); break;
                    case "epub": text = Parsers.parseEpub(data); break;
                    case "rtf": text = Parsers.parseRtf(Parsers.decodeText(data)); break;
                    case "csv": text = Parsers.formatTable(Parsers.parseCsv(Parsers.decodeText(data), ',')); mono = true; break;
                    case "tsv": text = Parsers.formatTable(Parsers.parseCsv(Parsers.decodeText(data), '\t')); mono = true; break;
                    case "json": text = Parsers.prettyJson(Parsers.decodeText(data)); mono = true; break;
                    case "xml": text = Parsers.prettyXml(Parsers.decodeText(data)); mono = true; break;
                    case "html": case "htm": case "xhtml": {
                        String html = Parsers.decodeText(data);
                        runOnUiThread(() -> showHtml(html, name));
                        return;
                    }
                    case "md": case "markdown":
                        text = Parsers.decodeText(data); markdown = true; break;
                    case "doc": case "xls": case "ppt":
                        text = Parsers.extractLegacyText(data);
                        note = "صيغة قديمة: هذا استخراج نص تقريبي، التنسيق والجداول والصور غير محفوظة.";
                        if (text.isEmpty()) text = "تعذر استخراج نص مقروء من هذا الملف القديم.";
                        break;
                    default:
                        if (Parsers.isZip(data)) {
                            // Unknown zip-based: try office/odf/epub in turn
                            text = tryZipFormats(data);
                            if (text == null) text = "هذا الملف المضغوط بصيغة غير مدعومة للعرض.";
                        } else {
                            text = Parsers.decodeText(data);
                            if (mime != null && mime.contains("html")) {
                                String html = text;
                                runOnUiThread(() -> showHtml(html, name));
                                return;
                            }
                        }
                }
                final String ft = text, fn = note; final boolean fm = mono, fmd = markdown;
                runOnUiThread(() -> showText(ft, name, fm, fmd, fn));
            } catch (Exception e) {
                runOnUiThread(() -> showError(name, e.getMessage()));
            }
        }).start();
    }

    String tryZipFormats(byte[] data) {
        try { return Parsers.parseDocx(data); } catch (Exception ignored) {}
        try { return Parsers.parseXlsx(data); } catch (Exception ignored) {}
        try { return Parsers.parsePptx(data); } catch (Exception ignored) {}
        try { return Parsers.parseOdf(data); } catch (Exception ignored) {}
        try { return Parsers.parseEpub(data); } catch (Exception ignored) {}
        return null;
    }

    void showError(String name, String msg) {
        LinearLayout r = scaffold(name, true);
        TextView t = tv("تعذر فتح الملف.\n" + (msg == null ? "" : msg), 16);
        t.setPadding(dp(18), dp(18), dp(18), dp(18));
        r.addView(t);
    }

    // ---------- Text viewer ----------
    void showText(String text, String name, boolean mono, boolean markdown, String note) {
        currentText = text;
        LinearLayout r = scaffold(name, true);
        // Toolbar: search + font
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setGravity(Gravity.CENTER_VERTICAL);
        tools.setPadding(dp(8), 0, dp(8), dp(4));
        EditText search = new EditText(this);
        search.setHint("بحث داخل المستند");
        search.setTextColor(fg());
        search.setHintTextColor(night ? 0xFF888888 : 0xFF999999);
        search.setSingleLine(true);
        tools.addView(search, new LinearLayout.LayoutParams(0, dp(46), 1f));
        final int[] pos = {-1};
        tools.addView(btn("بحث", v -> {
            String q = search.getText().toString().trim();
            if (q.isEmpty() || bodyView == null) return;
            String hay = bodyView.getText().toString();
            int idx = hay.indexOf(q, pos[0] + 1);
            if (idx < 0) idx = hay.indexOf(q);
            if (idx < 0) { Toast.makeText(this, "غير موجود", Toast.LENGTH_SHORT).show(); return; }
            pos[0] = idx;
            bodyView.requestFocus();
            if (bodyView instanceof EditText) ((EditText) bodyView).setSelection(idx, idx + q.length());
            Layout layout = bodyView.getLayout();
            if (layout != null && scrollView != null) {
                int line = layout.getLineForOffset(idx);
                scrollView.smoothScrollTo(0, Math.max(0, layout.getLineTop(line) - dp(60)));
            }
        }));
        tools.addView(btn("أ+", v -> setFont(fontSp + 1.5f)));
        tools.addView(btn("أ−", v -> setFont(fontSp - 1.5f)));
        r.addView(tools);
        if (note != null) {
            TextView n = tv(note, 13);
            n.setTextColor(accent());
            n.setPadding(dp(16), dp(2), dp(16), dp(2));
            r.addView(n);
        }
        scrollView = new ScrollView(this);
        EditText body = new EditText(this);
        bodyView = body;
        body.setBackgroundColor(bg());
        body.setTextColor(fg());
        body.setTextSize(fontSp);
        body.setLineSpacing(0, 1.4f);
        body.setPadding(dp(16), dp(10), dp(16), dp(40));
        body.setKeyListener(null);
        body.setTextIsSelectable(true);
        body.setGravity(Gravity.TOP | Gravity.START);
        if (mono) body.setTypeface(Typeface.MONOSPACE);
        body.setText(markdown ? renderMarkdown(text) : text);
        if (text.trim().isEmpty()) body.setText("(ملف فارغ)");
        scrollView.addView(body);
        r.addView(scrollView, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    void setFont(float sp) {
        fontSp = Math.max(12f, Math.min(30f, sp));
        prefs.edit().putFloat("font", fontSp).apply();
        if (bodyView != null) bodyView.setTextSize(fontSp);
    }

    /** Light Markdown rendering: headings, bold, italic, code, quotes, lists, tables kept mono. */
    CharSequence renderMarkdown(String md) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        boolean inCode = false;
        for (String line : md.split("\n", -1)) {
            String l = line;
            if (l.trim().startsWith("```")) { inCode = !inCode; continue; }
            int start = out.length();
            if (inCode) {
                out.append(l).append("\n");
                out.setSpan(new TypefaceSpan("monospace"), start, out.length(), 0);
                continue;
            }
            Matcher h = Pattern.compile("^(#{1,6})\\s+(.*)$").matcher(l);
            if (h.matches()) {
                out.append(stripInline(h.group(2))).append("\n");
                float scale = 1.7f - 0.12f * h.group(1).length();
                out.setSpan(new RelativeSizeSpan(scale), start, out.length(), 0);
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), 0);
                out.setSpan(new ForegroundColorSpan(accent()), start, out.length(), 0);
                continue;
            }
            if (l.trim().matches("(-{3,}|\\*{3,}|_{3,})")) { out.append("────────\n"); continue; }
            if (l.trim().startsWith("|")) {
                out.append(l.trim()).append("\n");
                out.setSpan(new TypefaceSpan("monospace"), start, out.length(), 0);
                continue;
            }
            String t = l.replaceFirst("^\\s*>\\s?", "❝ ")
                        .replaceFirst("^(\\s*)[-*+]\\s+\\[x\\]\\s+", "$1☑ ")
                        .replaceFirst("^(\\s*)[-*+]\\s+\\[ \\]\\s+", "$1☐ ")
                        .replaceFirst("^(\\s*)[-*+]\\s+", "$1• ");
            appendInline(out, t);
            out.append("\n");
        }
        return out;
    }
    String stripInline(String s) {
        return s.replaceAll("\\*\\*(.+?)\\*\\*", "$1").replaceAll("`([^`]+)`", "$1")
                .replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1");
    }
    void appendInline(SpannableStringBuilder out, String s) {
        Matcher m = Pattern.compile("(\\*\\*.+?\\*\\*|`[^`]+`|\\[[^\\]]+\\]\\([^)]+\\))").matcher(s);
        int last = 0;
        while (m.find()) {
            out.append(s.substring(last, m.start()));
            String tok = m.group(1);
            int st = out.length();
            if (tok.startsWith("**")) {
                out.append(tok.substring(2, tok.length() - 2));
                out.setSpan(new StyleSpan(Typeface.BOLD), st, out.length(), 0);
            } else if (tok.startsWith("`")) {
                out.append(tok.substring(1, tok.length() - 1));
                out.setSpan(new TypefaceSpan("monospace"), st, out.length(), 0);
            } else {
                Matcher lm = Pattern.compile("\\[([^\\]]+)\\]\\(([^)]+)\\)").matcher(tok);
                if (lm.matches()) {
                    out.append(lm.group(1));
                    out.setSpan(new UnderlineSpan(), st, out.length(), 0);
                    out.setSpan(new ForegroundColorSpan(accent()), st, out.length(), 0);
                } else out.append(tok);
            }
            last = m.end();
        }
        out.append(s.substring(last));
    }

    // ---------- HTML ----------
    void showHtml(String html, String name) {
        LinearLayout r = scaffold(name, true);
        WebView w = new WebView(this);
        w.getSettings().setJavaScriptEnabled(false);
        w.getSettings().setAllowFileAccess(false);
        w.getSettings().setAllowContentAccess(false);
        w.getSettings().setBuiltInZoomControls(true);
        w.getSettings().setDisplayZoomControls(false);
        String styled = "<html><head><meta charset='utf-8'>"
            + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
            + "<style>body{font-family:sans-serif;line-height:1.7;padding:16px;"
            + (night ? "background:#121212;color:#e8e3d8}" : "background:#fffbf2;color:#1c1b17}")
            + "img{max-width:100%}table{border-collapse:collapse}td,th{border:1px solid #999;padding:6px}"
            + "pre{overflow-x:auto}</style></head><body>"
            + stripScripts(html) + "</body></html>";
        w.loadDataWithBaseURL(null, styled, "text/html", "utf-8", null);
        r.addView(w, new LinearLayout.LayoutParams(-1, 0, 1f));
    }
    String stripScripts(String html) {
        String body = html;
        Matcher m = Pattern.compile("(?is)<body[^>]*>(.*)</body>").matcher(html);
        if (m.find()) body = m.group(1);
        return body.replaceAll("(?is)<script.*?</script>", "")
                   .replaceAll("(?is)<iframe.*?</iframe>", "");
    }

    // ---------- Image ----------
    void showImage(byte[] data, String name) {
        LinearLayout r = scaffold(name, true);
        imgView = new ImageView(this);
        imgView.setBackgroundColor(night ? 0xFF000000 : 0xFF222222);
        boolean animated = false;
        if (Build.VERSION.SDK_INT >= 28) {
            try {
                android.graphics.drawable.Drawable d = ImageDecoder.decodeDrawable(
                    ImageDecoder.createSource(java.nio.ByteBuffer.wrap(data)));
                imgView.setImageDrawable(d);
                if (d instanceof android.graphics.drawable.Animatable) {
                    ((android.graphics.drawable.Animatable) d).start();
                    animated = true;
                }
            } catch (Exception ignored) {}
        }
        if (imgView.getDrawable() == null) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            int sample = 1;
            while (o.outWidth / sample > 4096 || o.outHeight / sample > 4096) sample *= 2;
            o.inJustDecodeBounds = false; o.inSampleSize = sample;
            Bitmap bmp = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (bmp == null) { showError(name, "تعذر فك ترميز الصورة"); return; }
            imgView.setImageBitmap(bmp);
        }
        imgScale = 1f;
        imgView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ScaleGestureDetector sgd = new ScaleGestureDetector(this,
            new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(ScaleGestureDetector d) {
                    imgScale = Math.max(0.5f, Math.min(8f, imgScale * d.getScaleFactor()));
                    imgView.setScaleX(imgScale); imgView.setScaleY(imgScale);
                    return true;
                }
            });
        imgView.setOnTouchListener((v, e) -> { sgd.onTouchEvent(e); return true; });
        r.addView(imgView, new LinearLayout.LayoutParams(-1, 0, 1f));
        TextView hint = tv("قرّب بإصبعين للتكبير", 13);
        hint.setGravity(Gravity.CENTER);
        r.addView(hint);
    }

    // ---------- PDF ----------
    void closePdf() {
        try { if (pdf != null) pdf.close(); } catch (Exception ignored) {}
        try { if (pdfFd != null) pdfFd.close(); } catch (Exception ignored) {}
        pdf = null; pdfFd = null;
    }
    void showPdf(Uri uri, String name) {
        remember(uri, name);
        LinearLayout r = scaffold(name, true);
        try {
            pdfFd = getContentResolver().openFileDescriptor(uri, "r");
            if (pdfFd == null) throw new IOException("تعذر فتح الملف");
            pdf = new PdfRenderer(pdfFd);
        } catch (Exception e) {
            showError(name, "تعذر فتح PDF: " + e.getMessage());
            return;
        }
        pdfPage = prefs.getInt("pdfpage:" + uri, 0);
        if (pdfPage >= pdf.getPageCount()) pdfPage = 0;
        pdfZoom = 1f;
        ScrollView sv = new ScrollView(this);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        pdfView = new ImageView(this);
        pdfView.setAdjustViewBounds(true);
        hsv.addView(pdfView);
        sv.addView(hsv);
        r.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.addView(btn("السابق", v -> gotoPage(pdfPage - 1)));
        pageLabel = tv("", 15);
        pageLabel.setPadding(dp(10), 0, dp(10), 0);
        nav.addView(pageLabel);
        nav.addView(btn("التالي", v -> gotoPage(pdfPage + 1)));
        nav.addView(btn("+", v -> { pdfZoom = Math.min(4f, pdfZoom * 1.4f); renderPdf(); }));
        nav.addView(btn("−", v -> { pdfZoom = Math.max(0.5f, pdfZoom / 1.4f); renderPdf(); }));
        r.addView(nav);
        renderPdf();
    }
    void gotoPage(int p) {
        if (pdf == null) return;
        pdfPage = Math.max(0, Math.min(pdf.getPageCount() - 1, p));
        if (lastUri != null) prefs.edit().putInt("pdfpage:" + lastUri, pdfPage).apply();
        renderPdf();
    }
    void renderPdf() {
        if (pdf == null || pdfView == null) return;
        PdfRenderer.Page page = pdf.openPage(pdfPage);
        int screenW = getResources().getDisplayMetrics().widthPixels;
        float scale = (float) screenW / page.getWidth() * pdfZoom;
        int w = Math.max(1, (int) (page.getWidth() * scale));
        int h = Math.max(1, (int) (page.getHeight() * scale));
        if ((long) w * h > 24_000_000L) { float f = (float) Math.sqrt(24_000_000.0 / ((long) w * h)); w = (int)(w*f); h = (int)(h*f); }
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.eraseColor(Color.WHITE);
        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        page.close();
        pdfView.setImageBitmap(bmp);
        if (night) {
            ColorMatrix inv = new ColorMatrix(new float[]{
                -1,0,0,0,255, 0,-1,0,0,255, 0,0,-1,0,255, 0,0,0,1,0});
            pdfView.setColorFilter(new ColorMatrixColorFilter(inv));
        } else pdfView.clearColorFilter();
        pageLabel.setText((pdfPage + 1) + " / " + pdf.getPageCount());
    }

    @Override protected void onDestroy() {
        closePdf();
        super.onDestroy();
    }
}
