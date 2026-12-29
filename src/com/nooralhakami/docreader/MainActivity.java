package com.nooralhakami.docreader;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.graphics.drawable.*;
import android.animation.*;
import android.view.animation.DecelerateInterpolator;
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
import android.app.AlertDialog;
import android.print.*;
import android.webkit.WebViewClient;
import android.provider.DocumentsContract;
import android.content.res.Configuration;
import java.util.concurrent.*;
import io.noties.markwon.*;
import io.noties.markwon.core.*;
import io.noties.markwon.ext.tables.TablePlugin;
import io.noties.markwon.ext.tasklist.TaskListPlugin;
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin;
import io.noties.markwon.image.ImagesPlugin;
import io.noties.markwon.linkify.LinkifyPlugin;

public class MainActivity extends Activity {
    static final int REQ_OPEN = 42, REQ_SAVE_MD = 43, REQ_SAVE_HTML = 44, REQ_FOLDER = 45, REQ_SAVE_FOLDER_MD = 46;
    static final long MAX_BYTES = 96L * 1024 * 1024;

    SharedPreferences prefs;
    Updater updater;
    boolean night; boolean paper; Typeface cairo; String currentKind=""; String originalText=""; boolean editing; String pendingSave=""; Uri folderUri;
    float fontSp = 17f;
    LinearLayout root;
    TextView titleView;
    String currentText = "";
    TextView bodyView;
    ScrollView scrollView;
    // PDF state: continuous vertical scroll, pages rendered lazily at container width.
    PdfRenderer pdf; ParcelFileDescriptor pdfFd; int pdfPage = 0; float pdfZoom = 1f;
    TextView pageLabel;
    ScrollView pdfScroll; LinearLayout pdfColumn;
    final List<ImageView> pdfPageViews = new ArrayList<>();
    int[] pdfPageW, pdfPageH; Bitmap[] pdfBitmaps;
    final Object pdfLock = new Object();
    ExecutorService pdfExec; volatile int pdfGen = 0;
    // Image state
    ImageView imgView; float imgScale = 1f;

    // 2027 palette: deep ink-green, warm ivory, soft gold accent
    int bg() { return night ? 0xFF0B120E : (paper ? 0xFFF4EAD3 : 0xFFF7F5EE); }
    int fg() { return night ? 0xFFF0EBDD : (paper ? 0xFF33291A : 0xFF17211A); }
    int muted() { return night ? 0xFFA8B3A4 : 0xFF6E7768; }
    int accent() { return night ? 0xFF7ED491 : 0xFF14663A; }
    int gold() { return night ? 0xFFE3B95C : 0xFFB8860B; }
    int surface() { return night ? 0xFF16211A : 0xFFFFFFFF; }
    int surface2() { return night ? 0xFF1D2B21 : 0xFFEAF1E6; }
    int stroke() { return night ? 0xFF2C3E31 : 0xFFDCE5D8; }
    GradientDrawable rounded(int fill, float radius, int strokeColor, int strokeW) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill); d.setCornerRadius(dp((int) radius));
        if (strokeW > 0) d.setStroke(dp(strokeW), strokeColor);
        return d;
    }
    GradientDrawable heroBg() {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
            night ? new int[]{0xFF123524, 0xFF0B2016, 0xFF1A2E1A}
                  : new int[]{0xFF175C35, 0xFF0E4026, 0xFF2E6B3E});
        d.setCornerRadius(dp(28)); return d;
    }
    void animateIn(View v) {
        v.setAlpha(0f); v.setTranslationY(dp(14));
        v.animate().alpha(1f).translationY(0).setDuration(420)
            .setInterpolator(new DecelerateInterpolator()).start();
    }
    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(rounded(surface(), 22, stroke(), 1));
        c.setPadding(dp(18), dp(16), dp(18), dp(16));
        c.setElevation(dp(2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(7), 0, dp(7)); c.setLayoutParams(lp);
        return c;
    }
    TextView sectionTitle(String t) {
        TextView v = tv(t, 17); v.setTypeface(cairo, Typeface.BOLD);
        v.setTextColor(fg()); v.setPadding(0, dp(4), 0, dp(6)); return v;
    }
    int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    @Override protected void onCreate(Bundle s) {
        super.onCreate(s);
        prefs = getSharedPreferences("docreader", MODE_PRIVATE);
        night = prefs.getBoolean("night", false);
        paper = prefs.getBoolean("paper", false);
        try { cairo = Typeface.createFromAsset(getAssets(), "fonts/Cairo.ttf"); } catch (Exception e) { cairo = Typeface.DEFAULT; }
        fontSp = prefs.getFloat("font", 17f);
        updater = new Updater(this, prefs);
        showHome();
        updater.autoCheck();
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
        bar.setPadding(dp(14), dp(16), dp(14), dp(10));
        bar.setBackground(rounded(surface(), 0, stroke(), 0));
        try { getWindow().setStatusBarColor(bg()); getWindow().setNavigationBarColor(bg());
            if (!night) getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
            else getWindow().getDecorView().setSystemUiVisibility(0);
        } catch (Exception ignored) {}
        if (back) bar.addView(btn("رجوع", v -> showHome()));
        titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(fg());
        titleView.setTextSize(20); titleView.setLetterSpacing(0.01f);
        titleView.setTypeface(cairo, Typeface.BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        bar.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
        bar.addView(btn(night ? "نهاري" : (paper ? "ليلي" : "ورقي"), v -> {
            if (night) { night = false; paper = false; }
            else if (paper) { paper = false; night = true; }
            else paper = true;
            prefs.edit().putBoolean("night", night).putBoolean("paper", paper).apply();
            recreateKeep();
        }));
        root.addView(bar);
        View divider = new View(this); divider.setBackgroundColor(stroke());
        root.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));
        setContentView(root);
        animateIn(root);
        return root;
    }
    Uri lastUri; String lastName;
    void recreateKeep() {
        if (lastUri != null) openUri(lastUri); else showHome();
    }

    Button btn(String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false);
        if (cairo != null) b.setTypeface(cairo, Typeface.BOLD);
        b.setTextSize(15);
        b.setTextColor(accent());
        b.setBackground(rounded(surface2(), 16, stroke(), 1));
        b.setPadding(dp(16), 0, dp(16), 0);
        b.setStateListAnimator(null); b.setElevation(dp(1));
        b.setOnClickListener(v -> {
            v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(90)
                .withEndAction(() -> v.animate().scaleX(1f).scaleY(1f).setDuration(140).start()).start();
            if (l != null) l.onClick(v);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(48));
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        b.setLayoutParams(lp);
        return b;
    }
    Button primaryBtn(String label, View.OnClickListener l) {
        Button b = btn(label, l);
        b.setTextColor(0xFFFFFFFF);
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            new int[]{0xFF1B7A44, 0xFF0E4D2A});
        d.setCornerRadius(dp(20)); b.setBackground(d); b.setElevation(dp(4));
        return b;
    }

    void showHome() {
        lastUri = null;
        LinearLayout r = scaffold("قارئ الوثائق", false);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(20), dp(16), dp(20), dp(32));

        // Hero 2027
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackground(heroBg());
        hero.setPadding(dp(24), dp(26), dp(24), dp(24));
        hero.setElevation(dp(6));
        TextView badge = new TextView(this);
        badge.setText("إصدار 1.0.0  ·  خفيف  ·  دون إعلانات");
        badge.setTextColor(0xFFE3B95C); badge.setTextSize(13);
        if (cairo != null) badge.setTypeface(cairo, Typeface.BOLD);
        hero.addView(badge);
        TextView h = new TextView(this);
        h.setText("كل وثائقك\nفي مكان واحد");
        h.setTextColor(0xFFFFFFFF); h.setTextSize(32); h.setLineSpacing(0, 1.15f);
        if (cairo != null) h.setTypeface(cairo, Typeface.BOLD);
        h.setPadding(0, dp(10), 0, dp(8));
        hero.addView(h);
        TextView sub = new TextView(this);
        sub.setText("يفتح ملفاتك من واتساب ومدير الملفات، دون حسابات. الإنترنت لبحث التحديثات فقط.");
        sub.setTextColor(0xFFD8E8D5); sub.setTextSize(15); sub.setLineSpacing(0, 1.4f);
        if (cairo != null) sub.setTypeface(cairo);
        hero.addView(sub);
        col.addView(hero, new LinearLayout.LayoutParams(-1, -2));

        Button open = primaryBtn("فتح ملف", v -> pickFile());
        open.setTextSize(19);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(-1, dp(64));
        olp.setMargins(0, dp(18), 0, dp(6)); open.setLayoutParams(olp);
        col.addView(open);
        Button folder = btn("فتح مجلد كامل", v -> pickFolder());
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(-1, dp(56));
        flp.setMargins(0, dp(6), 0, dp(6)); folder.setLayoutParams(flp);
        col.addView(folder);

        LinearLayout types = card();
        types.addView(sectionTitle("الأنواع المدعومة"));
        TextView tt = tv("PDF  ·  Word  ·  Excel  ·  PowerPoint\nEPUB  ·  HTML  ·  Markdown  ·  TXT\nCSV  ·  JSON  ·  XML  ·  كود  ·  صور", 15);
        tt.setTextColor(muted()); tt.setLineSpacing(0, 1.6f);
        types.addView(tt);
        col.addView(types);

        String recents = prefs.getString("recents", "");
        if (!recents.isEmpty()) {
            LinearLayout rc = card();
            rc.addView(sectionTitle("الأخيرة"));
            for (String line : recents.split("\n")) {
                String[] parts = line.split("\t", 2);
                if (parts.length < 2) continue;
                Button b = btn(parts[1], v -> openUri(Uri.parse(parts[0])));
                b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                b.setSingleLine(true); b.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(-1, dp(54));
                blp.setMargins(0, dp(4), 0, dp(4)); b.setLayoutParams(blp);
                rc.addView(b);
            }
            col.addView(rc);
        }

        LinearLayout updCard = card();
        updCard.addView(sectionTitle("التحديثات"));
        Button upd = btn("البحث عن تحديثات", v -> updater.manualCheck());
        upd.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(54)));
        updCard.addView(upd);
        CheckBox auto = new CheckBox(this);
        auto.setText("التحديث التلقائي عند الفتح");
        auto.setTextColor(fg()); auto.setTextSize(15);
        if (cairo != null) auto.setTypeface(cairo);
        auto.setButtonTintList(android.content.res.ColorStateList.valueOf(accent()));
        auto.setChecked(prefs.getBoolean("autoUpdate", true));
        auto.setOnCheckedChangeListener((b, checked) ->
            prefs.edit().putBoolean("autoUpdate", checked).apply());
        auto.setPadding(0, dp(10), 0, 0);
        updCard.addView(auto);
        TextView ver = tv("الإصدار " + updater.currentName(), 13);
        ver.setTextColor(muted()); ver.setPadding(0, dp(6), 0, 0);
        updCard.addView(ver);
        col.addView(updCard);

        TextView libs = tv("Markwon (Apache 2.0)  ·  commonmark (BSD)  ·  خط Cairo (OFL)", 12);
        libs.setTextColor(muted()); libs.setGravity(Gravity.CENTER);
        libs.setPadding(0, dp(14), 0, 0);
        col.addView(libs);
        sv.addView(col);
        r.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        animateIn(col);
    }

    TextView tv(String t, float size) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextColor(fg());
        v.setTextSize(size);
        v.setLineSpacing(0, 1.35f);
        if (cairo != null) v.setTypeface(cairo);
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
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_OPEN);
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_OPEN && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Exception ignored) {}
            openUri(uri);
        } else if ((req == REQ_SAVE_MD || req == REQ_SAVE_HTML || req == REQ_SAVE_FOLDER_MD)
                && res == RESULT_OK && data != null && data.getData() != null) {
            writeUri(data.getData(), pendingSave);
        } else if (req == REQ_FOLDER && res == RESULT_OK && data != null && data.getData() != null) {
            folderUri = data.getData();
            try { getContentResolver().takePersistableUriPermission(folderUri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION); } catch (Exception ignored) {}
            showFolder(folderUri);
        }
    }
    void writeUri(Uri uri, String content) {
        new Thread(() -> {
            try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                out.write(content.getBytes("UTF-8"));
                runOnUiThread(() -> Toast.makeText(this, "تم الحفظ", Toast.LENGTH_SHORT).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this, "تعذر الحفظ: " + e.getMessage(), Toast.LENGTH_LONG).show());
            }
        }).start();
    }
    void pickFolder() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(i, REQ_FOLDER);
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
                    case "csv": case "tsv": {
                        String raw = Parsers.decodeText(data);
                        List<List<String>> rows = Parsers.parseCsv(raw, ext.equals("tsv") ? '\t' : ',');
                        runOnUiThread(() -> showTable(rows, raw, name));
                        return;
                    }
                    case "json": text = Parsers.jsonTree(Parsers.decodeText(data)); mono = true; break;
                    case "yaml": case "yml": text = Parsers.decodeText(data); mono = true; break;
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
                        } else if (Parsers.isCodeExt(ext)) {
                            text = Parsers.decodeText(data); mono = true;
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
        currentText = text; originalText = text; editing = false;
        currentKind = markdown ? "md" : Parsers.extOf(name);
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
        if (cairo != null) search.setTypeface(cairo);
        search.setBackground(rounded(surface(), 16, stroke(), 1));
        search.setPadding(dp(16), 0, dp(16), 0);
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
        LinearLayout tools2 = new LinearLayout(this);
        tools2.setOrientation(LinearLayout.HORIZONTAL);
        tools2.setPadding(dp(8), 0, dp(8), dp(4));
        if (markdown) tools2.addView(btn("فهرس", v -> showToc(text)));
        tools2.addView(btn("تحرير", v -> toggleEdit(name, markdown)));
        tools2.addView(btn("استبدال", v -> replaceDialog()));
        tools2.addView(btn("إلى Markdown", v -> saveAs(REQ_SAVE_MD,
            baseName(name) + ".md", "text/markdown", toMarkdown(name, currentText))));
        if (markdown) {
            tools2.addView(btn("إلى HTML", v -> saveAs(REQ_SAVE_HTML,
                baseName(name) + ".html", "text/html", Parsers.markdownToHtml(name, currentText))));
            tools2.addView(btn("طباعة PDF", v -> printMarkdown(name, currentText)));
        }
        r.addView(tools2);
        if (note != null) {
            TextView n = tv(note, 13);
            n.setTextColor(accent());
            n.setPadding(dp(16), dp(2), dp(16), dp(2));
            r.addView(n);
        }
        scrollView = new ScrollView(this);
        EditText body = new EditText(this);
        bodyView = body;
        body.setBackground(rounded(surface(), 20, stroke(), 1));
        body.setTextColor(fg());
        body.setTextSize(fontSp);
        body.setLineSpacing(0, 1.4f);
        body.setPadding(dp(20), dp(18), dp(20), dp(48));
        body.setKeyListener(null);
        body.setTextIsSelectable(true);
        body.setGravity(Gravity.TOP | Gravity.START);
        if (mono) body.setTypeface(Typeface.MONOSPACE);
        else if (cairo != null) body.setTypeface(cairo);
        body.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
        if (markdown) markwon().setMarkdown(body, text);
        else if (Parsers.isCodeExt(currentKind)) body.setText(highlightCode(text));
        else body.setText(text);
        body.setMovementMethod(android.text.method.LinkMovementMethod.getInstance());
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
    // Continuous vertical touch scrolling through all pages; nav buttons only
    // jump. Pages always render in their original colors (night mode never
    // inverts/tints PDF pages, so embedded images keep their colors), and
    // page width is recomputed from the actual container on rotation.
    void closePdf() {
        pdfGen++;
        if (pdfExec != null) { pdfExec.shutdownNow(); pdfExec = null; }
        synchronized (pdfLock) {
            try { if (pdf != null) pdf.close(); } catch (Exception ignored) {}
            try { if (pdfFd != null) pdfFd.close(); } catch (Exception ignored) {}
            pdf = null; pdfFd = null;
        }
        pdfScroll = null; pdfColumn = null;
        pdfPageViews.clear(); pdfPageW = null; pdfPageH = null;
        if (pdfBitmaps != null) {
            for (Bitmap b : pdfBitmaps) if (b != null && !b.isRecycled()) b.recycle();
            pdfBitmaps = null;
        }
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
        int count = pdf.getPageCount();
        pdfPageW = new int[count]; pdfPageH = new int[count]; pdfBitmaps = new Bitmap[count];
        synchronized (pdfLock) {
            for (int i = 0; i < count; i++) {
                PdfRenderer.Page p = pdf.openPage(i);
                pdfPageW[i] = Math.max(1, p.getWidth());
                pdfPageH[i] = Math.max(1, p.getHeight());
                p.close();
            }
        }
        pdfPage = prefs.getInt("pdfpage:" + uri, 0);
        if (pdfPage < 0 || pdfPage >= count) pdfPage = 0;
        pdfZoom = 1f;
        pdfExec = Executors.newSingleThreadExecutor();

        pdfScroll = new ScrollView(this);
        pdfScroll.setFillViewport(false);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setFillViewport(true);
        pdfColumn = new LinearLayout(this);
        pdfColumn.setOrientation(LinearLayout.VERTICAL);
        pdfColumn.setGravity(Gravity.CENTER_HORIZONTAL);
        pdfColumn.setPadding(0, dp(6), 0, dp(6));
        for (int i = 0; i < count; i++) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setBackgroundColor(Color.WHITE);
            iv.clearColorFilter(); // original colors, even in night mode
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(0, 0, 0, dp(10));
            iv.setLayoutParams(lp);
            pdfPageViews.add(iv);
            pdfColumn.addView(iv);
        }
        hsv.addView(pdfColumn, new FrameLayout.LayoutParams(-2, -2));
        pdfScroll.addView(hsv, new FrameLayout.LayoutParams(-1, -2));
        r.addView(pdfScroll, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.addView(btn("السابق", v -> gotoPage(currentPdfPage() - 1)));
        pageLabel = tv("", 15);
        pageLabel.setPadding(dp(10), 0, dp(10), 0);
        nav.addView(pageLabel);
        nav.addView(btn("التالي", v -> gotoPage(currentPdfPage() + 1)));
        nav.addView(btn("+", v -> { pdfZoom = Math.min(4f, pdfZoom * 1.4f); relayoutPdf(true); }));
        nav.addView(btn("−", v -> { pdfZoom = Math.max(0.5f, pdfZoom / 1.4f); relayoutPdf(true); }));
        r.addView(nav);

        pdfScroll.setOnScrollChangeListener((v, x, y, ox, oy) -> onPdfScrolled());
        // Rotation changes container width without recreating the activity:
        // re-fit pages to the full new width whenever it changes.
        pdfScroll.addOnLayoutChangeListener((v, left, top, right, bottom, oLeft, oTop, oRight, oBottom) -> {
            if ((right - left) != (oRight - oLeft) && (oRight - oLeft) > 0 && pdf != null)
                v.post(() -> relayoutPdf(true));
        });
        // Width is only final after layout (and differs in landscape), so
        // size pages then jump to the remembered page.
        pdfScroll.post(() -> {
            relayoutPdf(false);
            pdfScroll.scrollTo(0, pdfPageTop(pdfPage));
            onPdfScrolled();
        });
        updatePageLabel();
    }
    int pdfContainerWidth() {
        if (pdfScroll != null && pdfScroll.getWidth() > 0) return pdfScroll.getWidth();
        return getResources().getDisplayMetrics().widthPixels;
    }
    int pdfTargetWidth() { return Math.max(1, Math.round(pdfContainerWidth() * pdfZoom)); }
    int pdfPageHeightPx(int i, int targetW) {
        return Math.max(1, Math.round((float) targetW * pdfPageH[i] / pdfPageW[i]));
    }
    int pdfPageTop(int page) {
        if (pdfPageW == null) return 0;
        int targetW = pdfTargetWidth(), top = dp(6);
        for (int i = 0; i < page && i < pdfPageW.length; i++)
            top += pdfPageHeightPx(i, targetW) + dp(10);
        return top;
    }
    int currentPdfPage() {
        if (pdfScroll == null || pdfPageW == null || pdfPageW.length == 0) return pdfPage;
        int targetW = pdfTargetWidth(), top = dp(6), y = pdfScroll.getScrollY() + dp(40);
        for (int i = 0; i < pdfPageW.length; i++) {
            int h = pdfPageHeightPx(i, targetW) + dp(10);
            if (y < top + h) return i;
            top += h;
        }
        return pdfPageW.length - 1;
    }
    void updatePageLabel() {
        if (pageLabel != null && pdf != null)
            pageLabel.setText((currentPdfPage() + 1) + " / " + pdf.getPageCount());
    }
    void onPdfScrolled() {
        if (pdf == null) return;
        pdfPage = currentPdfPage();
        updatePageLabel();
        if (lastUri != null) prefs.edit().putInt("pdfpage:" + lastUri, pdfPage).apply();
        renderVisiblePdfPages();
    }
    void gotoPage(int p) {
        if (pdf == null || pdfScroll == null) return;
        int target = Math.max(0, Math.min(pdf.getPageCount() - 1, p));
        pdfScroll.smoothScrollTo(0, pdfPageTop(target));
    }
    /** Re-size every page to the current container width (rotation/zoom),
     *  keeping the reader on the same page and offset within it. */
    void relayoutPdf(boolean preservePosition) {
        if (pdf == null || pdfColumn == null) return;
        int page = currentPdfPage();
        float fraction = 0f;
        if (preservePosition && pdfScroll != null && pdfPageW != null && pdfPageW.length > 0) {
            int h = pdfPageHeightPx(page, pdfTargetWidth());
            if (h > 0) fraction = Math.max(0f, Math.min(1f,
                (float) (pdfScroll.getScrollY() - pdfPageTop(page)) / h));
        }
        pdfGen++; // in-flight renders are for the old width
        int targetW = pdfTargetWidth();
        for (int i = 0; i < pdfPageViews.size(); i++) {
            ImageView iv = pdfPageViews.get(i);
            iv.setTag(null);
            iv.setImageBitmap(null);
            if (pdfBitmaps[i] != null && !pdfBitmaps[i].isRecycled()) pdfBitmaps[i].recycle();
            pdfBitmaps[i] = null;
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) iv.getLayoutParams();
            lp.width = targetW;
            lp.height = pdfPageHeightPx(i, targetW);
            iv.setLayoutParams(lp);
        }
        pdfColumn.requestLayout();
        final int keepPage = page; final float keepFraction = fraction;
        if (pdfScroll != null) pdfScroll.post(() -> {
            if (preservePosition)
                pdfScroll.scrollTo(0, pdfPageTop(keepPage)
                    + Math.round(keepFraction * pdfPageHeightPx(keepPage, pdfTargetWidth())));
            renderVisiblePdfPages();
        });
    }
    void renderVisiblePdfPages() {
        if (pdf == null || pdfScroll == null || pdfExec == null) return;
        int first = currentPdfPage();
        int targetW = pdfTargetWidth();
        // Render the visible page and its neighbours; free far pages.
        for (int i = 0; i < pdfPageViews.size(); i++) {
            if (Math.abs(i - first) > 2) {
                if (pdfBitmaps[i] != null) {
                    pdfPageViews.get(i).setImageBitmap(null);
                    pdfPageViews.get(i).setTag(null);
                    if (!pdfBitmaps[i].isRecycled()) pdfBitmaps[i].recycle();
                    pdfBitmaps[i] = null;
                }
            } else {
                renderPdfPage(i, targetW);
            }
        }
    }
    void renderPdfPage(final int index, final int targetW) {
        final ImageView iv = pdfPageViews.get(index);
        String want = "w" + targetW;
        if (want.equals(iv.getTag())) return;
        iv.setTag(want);
        final int gen = pdfGen;
        // Cap bitmap pixels for memory; the view still fills the full width.
        final int bmpW = Math.min(targetW, 1800);
        final int bmpH = Math.max(1, Math.round((float) bmpW * pdfPageH[index] / pdfPageW[index]));
        pdfExec.execute(() -> {
            Bitmap bmp = null;
            synchronized (pdfLock) {
                if (gen != pdfGen || pdf == null) return;
                try {
                    PdfRenderer.Page page = pdf.openPage(index);
                    bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888);
                    bmp.eraseColor(Color.WHITE);
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    page.close();
                } catch (Exception e) {
                    if (bmp != null) { bmp.recycle(); bmp = null; }
                }
            }
            if (bmp == null) return;
            final Bitmap done = bmp;
            runOnUiThread(() -> {
                if (gen != pdfGen || index >= pdfPageViews.size()
                        || !want.equals(pdfPageViews.get(index).getTag())) {
                    done.recycle();
                    return;
                }
                Bitmap old = pdfBitmaps[index];
                pdfBitmaps[index] = done;
                ImageView view = pdfPageViews.get(index);
                view.clearColorFilter(); // never tint/invert: original colors
                view.setImageBitmap(done);
                if (old != null && old != done && !old.isRecycled()) old.recycle();
            });
        });
    }
    @Override public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Activity is not recreated on rotation (configChanges in manifest),
        // so re-fit PDF pages to the new (landscape/portrait) width ourselves.
        if (pdf != null && pdfScroll != null)
            pdfScroll.post(() -> relayoutPdf(true));
    }

    @Override protected void onDestroy() {
        closePdf();
        super.onDestroy();
    }

    // ---------- v2.1: Markwon, edit, convert, table, folder ----------
    Markwon markwon() {
        return Markwon.builder(this)
            .usePlugin(TablePlugin.create(this))
            .usePlugin(TaskListPlugin.create(this))
            .usePlugin(StrikethroughPlugin.create())
            .usePlugin(ImagesPlugin.create())
            .usePlugin(LinkifyPlugin.create())
            .usePlugin(new AbstractMarkwonPlugin() {
                @Override public void configureTheme(MarkwonTheme.Builder b) {
                    b.linkColor(accent()).isLinkUnderlined(true)
                     .headingTypeface(Typeface.create(cairo, Typeface.BOLD))
                     .codeTypeface(Typeface.MONOSPACE)
                     .codeBlockTypeface(Typeface.MONOSPACE)
                     .codeBackgroundColor(night ? 0xFF2A2A2A : 0xFFF0E6D2)
                     .codeBlockBackgroundColor(night ? 0xFF1E1E1E : 0xFFF7EEDD)
                     .blockQuoteColor(accent()).listItemColor(accent());
                }
            })
            .build();
    }
    String baseName(String name) { return name.replaceAll("\\.[^.]+$", ""); }
    String toMarkdown(String name, String text) {
        String e = Parsers.extOf(name);
        if (e.equals("md") || e.equals("markdown")) return text;
        if (e.equals("csv")) return Parsers.tableToMarkdown(Parsers.parseCsv(text, ','));
        if (e.equals("tsv")) return Parsers.tableToMarkdown(Parsers.parseCsv(text, '\t'));
        if (e.equals("html") || e.equals("htm")) return Parsers.htmlToMarkdown(text);
        if (Parsers.isCodeExt(e)) return "# " + baseName(name) + "\n\n```" + e + "\n" + text + "\n```\n";
        return Parsers.textToMarkdown(name, text);
    }
    void saveAs(int req, String fileName, String mime, String content) {
        pendingSave = content;
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType(mime);
        i.putExtra(Intent.EXTRA_TITLE, fileName);
        startActivityForResult(i, req);
    }
    void printMarkdown(String name, String md) {
        WebView w = new WebView(this);
        w.getSettings().setJavaScriptEnabled(false);
        w.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                PrintManager pm = (PrintManager) getSystemService(PRINT_SERVICE);
                pm.print(baseName(name), view.createPrintDocumentAdapter(baseName(name)),
                    new PrintAttributes.Builder().build());
            }
        });
        w.loadDataWithBaseURL(null, Parsers.markdownToHtml(name, md), "text/html", "utf-8", null);
    }
    void showToc(String md) {
        List<String[]> heads = Parsers.markdownHeadings(md);
        if (heads.isEmpty()) { Toast.makeText(this, "لا عناوين", Toast.LENGTH_SHORT).show(); return; }
        String[] items = new String[heads.size()];
        for (int i = 0; i < heads.size(); i++) {
            int lvl = Integer.parseInt(heads.get(i)[0]);
            StringBuilder ind = new StringBuilder();
            for (int k = 1; k < lvl; k++) ind.append("    ");
            items[i] = ind + heads.get(i)[1];
        }
        new AlertDialog.Builder(this).setTitle("فهرس العناوين")
            .setItems(items, (d, which) -> {
                if (bodyView == null) return;
                String hay = bodyView.getText().toString();
                int idx = hay.indexOf(heads.get(which)[1]);
                if (idx < 0) return;
                Layout layout = bodyView.getLayout();
                if (layout != null && scrollView != null) {
                    int line = layout.getLineForOffset(idx);
                    scrollView.smoothScrollTo(0, Math.max(0, layout.getLineTop(line) - dp(60)));
                }
            }).show();
    }
    void toggleEdit(String name, boolean markdown) {
        if (!(bodyView instanceof EditText)) return;
        EditText body = (EditText) bodyView;
        if (!editing) {
            editing = true;
            body.setKeyListener(android.text.method.TextKeyListener.getInstance());
            body.setText(currentText);
            body.setTypeface(Typeface.MONOSPACE);
            Toast.makeText(this, "وضع التحرير: المصدر. اضغط تحرير ثانية للحفظ في المكان", Toast.LENGTH_LONG).show();
        } else {
            String edited = body.getText().toString();
            editing = false;
            if (lastUri == null) { Toast.makeText(this, "لا ملف للحفظ فيه", Toast.LENGTH_SHORT).show(); return; }
            // backup of original before first save
            try {
                File bak = new File(getCacheDir(), "backup-" + name);
                if (!bak.exists()) {
                    FileOutputStream fos = new FileOutputStream(bak);
                    fos.write(originalText.getBytes("UTF-8")); fos.close();
                }
            } catch (Exception ignored) {}
            currentText = edited;
            writeUri(lastUri, edited);
            showText(edited, name, Parsers.isCodeExt(currentKind), markdown, null);
        }
    }
    void replaceDialog() {
        if (!(bodyView instanceof EditText)) return;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        EditText find = new EditText(this); find.setHint("ابحث عن");
        EditText repl = new EditText(this); repl.setHint("استبدل بـ");
        col.addView(find); col.addView(repl);
        new AlertDialog.Builder(this).setTitle("بحث واستبدال")
            .setView(col)
            .setPositiveButton("استبدال الكل", (d, w) -> {
                String f = find.getText().toString();
                if (f.isEmpty()) return;
                EditText body = (EditText) bodyView;
                String src = editing ? body.getText().toString() : currentText;
                int count = src.split(Pattern.quote(f), -1).length - 1;
                String out = src.replace(f, repl.getText().toString());
                currentText = out;
                if (editing) body.setText(out);
                Toast.makeText(this, "استُبدل " + count + " موضعًا" + (editing ? "" : " (افتح التحرير للحفظ)"),
                    Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("إلغاء", null).show();
    }
    CharSequence highlightCode(String code) {
        SpannableStringBuilder out = new SpannableStringBuilder(code);
        applySpan(out, code, "(?m)(//.*$|#.*$)", night ? 0xFF8A9A5B : 0xFF6A737D);
        applySpan(out, code, "(\"[^\"]*\"|'[^']*')", night ? 0xFFFFB86B : 0xFFB35C00);
        applySpan(out, code, "\\b(class|def|function|return|if|else|for|while|import|from|public|private|static|void|int|new|val|var|let|const|package|extends|try|catch|throw|async|await)\\b",
            night ? 0xFF82AAFF : 0xFF0033B3);
        applySpan(out, code, "\\b\\d+(\\.\\d+)?\\b", night ? 0xFFF78C6C : 0xFFAA3300);
        return out;
    }
    void applySpan(SpannableStringBuilder out, String s, String regex, int color) {
        Matcher m = Pattern.compile(regex).matcher(s);
        while (m.find()) out.setSpan(new ForegroundColorSpan(color), m.start(), m.end(),
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    void showTable(List<List<String>> rows, String raw, String name) {
        currentText = raw; originalText = raw; currentKind = Parsers.extOf(name);
        LinearLayout r = scaffold(name, true);
        LinearLayout tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.HORIZONTAL);
        tools.setPadding(dp(8), 0, dp(8), dp(4));
        tools.addView(btn("إلى Markdown", v -> saveAs(REQ_SAVE_MD, baseName(name) + ".md",
            "text/markdown", toMarkdown(name, raw))));
        tools.addView(tv("  اضغط عنوان عمود للفرز", 13));
        r.addView(tools);
        ScrollView sv = new ScrollView(this);
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        TableLayout table = new TableLayout(this);
        table.setPadding(dp(8), dp(8), dp(8), dp(24));
        buildTable(table, rows, name, raw);
        hsv.addView(table); sv.addView(hsv);
        r.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
    }
    void buildTable(TableLayout table, List<List<String>> rows, String name, String raw) {
        table.removeAllViews();
        int cols = 0; for (List<String> row : rows) cols = Math.max(cols, row.size());
        for (int i = 0; i < rows.size(); i++) {
            TableRow tr = new TableRow(this);
            if (i == 0) tr.setBackgroundColor(night ? 0xFF1D3A28 : 0xFFDDEBD9);
            else if (i % 2 == 0) tr.setBackgroundColor(night ? 0xFF1A1A1A : 0xFFF7F0E0);
            for (int c = 0; c < cols; c++) {
                TextView cell = tv(c < rows.get(i).size() ? rows.get(i).get(c) : "", 14);
                cell.setPadding(dp(10), dp(7), dp(10), dp(7));
                cell.setMaxWidth(dp(260));
                if (i == 0) {
                    cell.setTypeface(cairo, Typeface.BOLD);
                    final int col = c;
                    cell.setOnClickListener(v -> {
                        List<List<String>> sorted = new ArrayList<>(rows);
                        List<List<String>> bodyRows = new ArrayList<>(sorted.subList(1, sorted.size()));
                        Collections.sort(bodyRows, (a, b) -> {
                            String x = col < a.size() ? a.get(col) : "";
                            String y = col < b.size() ? b.get(col) : "";
                            try { return Double.compare(Double.parseDouble(x), Double.parseDouble(y)); }
                            catch (Exception e) { return x.compareTo(y); }
                        });
                        List<List<String>> all = new ArrayList<>();
                        all.add(rows.get(0)); all.addAll(bodyRows);
                        buildTable(table, all, name, raw);
                    });
                }
                tr.addView(cell);
            }
            table.addView(tr);
        }
    }
    // Folder: browse, search across, convert whole folder to Markdown
    void showFolder(Uri tree) {
        LinearLayout r = scaffold("مجلد", true);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(14), dp(8), dp(14), dp(24));
        EditText q = new EditText(this);
        q.setHint("بحث في المجلد (اسم ومحتوى نصي)");
        col.addView(q);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(btn("بحث", v -> fillFolderList(tree, list, q.getText().toString().trim())));
        col.addView(btn("تحويل المجلد كله إلى Markdown", v -> convertFolder(tree)));
        col.addView(list);
        sv.addView(col);
        r.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1f));
        fillFolderList(tree, list, "");
    }
    List<Uri[]> folderFiles(Uri tree) {
        List<Uri[]> out = new ArrayList<>();
        try {
            String docId = DocumentsContract.getTreeDocumentId(tree);
            collectFolder(tree, docId, "", out, 0);
        } catch (Exception ignored) {}
        return out;
    }
    void collectFolder(Uri tree, String docId, String prefix, List<Uri[]> out, int depth) {
        if (depth > 6 || out.size() > 500) return;
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId);
        try (Cursor c = getContentResolver().query(children,
                new String[]{DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE}, null, null, null)) {
            if (c == null) return;
            while (c.moveToNext()) {
                String id = c.getString(0), name = c.getString(1), mime = c.getString(2);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime)) {
                    collectFolder(tree, id, prefix + name + "/", out, depth + 1);
                } else {
                    Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, id);
                    out.add(new Uri[]{doc, Uri.parse(prefix + name)});
                }
            }
        } catch (Exception ignored) {}
    }
    void fillFolderList(Uri tree, LinearLayout list, String query) {
        list.removeAllViews();
        list.addView(tv("جارٍ المسح…", 14));
        new Thread(() -> {
            List<Uri[]> files = folderFiles(tree);
            List<Uri[]> shown = new ArrayList<>();
            for (Uri[] f : files) {
                String path = f[1].toString();
                if (query.isEmpty() || path.toLowerCase().contains(query.toLowerCase())) { shown.add(f); continue; }
                String e = Parsers.extOf(path);
                if (e.matches("md|txt|log|csv|json|xml|html|yaml|yml") || Parsers.isCodeExt(e)) {
                    try {
                        String t = Parsers.decodeText(readAll(f[0]));
                        if (t.toLowerCase().contains(query.toLowerCase())) shown.add(f);
                    } catch (Exception ignored) {}
                }
            }
            runOnUiThread(() -> {
                list.removeAllViews();
                list.addView(tv(shown.size() + " ملفًا", 14));
                for (Uri[] f : shown) {
                    Button b = btn(f[1].toString(), v -> openUri(f[0]));
                    b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    b.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(46)));
                    list.addView(b);
                }
            });
        }).start();
    }
    void convertFolder(Uri tree) {
        Toast.makeText(this, "جارٍ التحويل…", Toast.LENGTH_SHORT).show();
        new Thread(() -> {
            StringBuilder out = new StringBuilder("# مجلد محوّل إلى Markdown\n\n");
            for (Uri[] f : folderFiles(tree)) {
                String path = f[1].toString();
                String e = Parsers.extOf(path);
                try {
                    byte[] data = readAll(f[0]);
                    String text = null;
                    switch (e) {
                        case "docx": text = Parsers.parseDocx(data); break;
                        case "pptx": text = Parsers.parsePptx(data); break;
                        case "odt": case "ods": case "odp": text = Parsers.parseOdf(data); break;
                        case "epub": text = Parsers.parseEpub(data); break;
                        case "html": case "htm": text = Parsers.htmlToMarkdown(Parsers.decodeText(data)); break;
                        case "csv": text = Parsers.tableToMarkdown(Parsers.parseCsv(Parsers.decodeText(data), ',')); break;
                        case "tsv": text = Parsers.tableToMarkdown(Parsers.parseCsv(Parsers.decodeText(data), '\t')); break;
                        case "md": case "markdown": case "txt": case "log": case "json": case "xml":
                        case "yaml": case "yml": text = Parsers.decodeText(data); break;
                        default: if (Parsers.isCodeExt(e)) text = "```" + e + "\n" + Parsers.decodeText(data) + "\n```";
                    }
                    if (text != null)
                        out.append("\n## ").append(path).append("\n\n").append(text).append("\n");
                } catch (Exception ignored) {}
            }
            String all = out.toString();
            runOnUiThread(() -> saveAs(REQ_SAVE_FOLDER_MD, "folder.md", "text/markdown", all));
        }).start();
    }
}
