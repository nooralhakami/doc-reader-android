package com.nooralhakami.docreader;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import org.json.JSONObject;

/**
 * In-app update check against update.json in the GitHub repository.
 * Noor controls that file: latestVersionCode, minSupportedVersionCode,
 * forceUpdate, apkUrl, releaseNotes.
 * Optional update: user may postpone (snoozed 24h per version).
 * Forced update: forceUpdate=true OR installed code < minSupportedVersionCode
 * -> non-cancelable dialog, the only action is updating.
 */
public class Updater {
    static final String UPDATE_URL =
        "https://raw.githubusercontent.com/nooralhakami/doc-reader-android/main/update.json";
    static final long AUTO_INTERVAL_MS = 12L * 60 * 60 * 1000;
    static final long SNOOZE_MS = 24L * 60 * 60 * 1000;

    final Activity act;
    final SharedPreferences prefs;

    Updater(Activity a, SharedPreferences p) { act = a; prefs = p; }

    int currentCode() {
        try { return (int) act.getPackageManager()
            .getPackageInfo(act.getPackageName(), 0).getLongVersionCode(); }
        catch (Exception e) { return 0; }
    }
    String currentName() {
        try { return act.getPackageManager()
            .getPackageInfo(act.getPackageName(), 0).versionName; }
        catch (Exception e) { return "?"; }
    }

    /** Automatic check on launch (throttled, respects the user's toggle). */
    void autoCheck() {
        if (!prefs.getBoolean("autoUpdate", true)) return;
        long last = prefs.getLong("lastUpdateCheck", 0);
        if (System.currentTimeMillis() - last < AUTO_INTERVAL_MS) return;
        check(false);
    }

    /** Manual "search for updates" — always reports the result. */
    void manualCheck() { check(true); }

    void check(boolean manual) {
        prefs.edit().putLong("lastUpdateCheck", System.currentTimeMillis()).apply();
        new Thread(() -> {
            try {
                String body = httpGet(UPDATE_URL);
                JSONObject j = new JSONObject(body);
                int latest = j.optInt("latestVersionCode", 0);
                int minSupported = j.optInt("minSupportedVersionCode", 0);
                boolean force = j.optBoolean("forceUpdate", false) || currentCode() < minSupported;
                String version = j.optString("latestVersion", "");
                String notes = j.optString("releaseNotes", "");
                String apkUrl = j.optString("apkUrl", "");
                String pageUrl = j.optString("downloadPageUrl",
                    "https://github.com/nooralhakami/doc-reader-android/releases/latest");
                act.runOnUiThread(() -> {
                    if (latest > currentCode()) {
                        if (!force && !manual) {
                            long snoozeUntil = prefs.getLong("snooze_" + latest, 0);
                            if (System.currentTimeMillis() < snoozeUntil) return;
                        }
                        showUpdateDialog(version, notes, apkUrl, pageUrl, force, latest);
                    } else if (manual) {
                        toast("أنت على أحدث إصدار (" + currentName() + ")");
                    }
                });
            } catch (Exception e) {
                if (manual) act.runOnUiThread(() ->
                    toast("تعذر البحث عن تحديثات، تحقق من الإنترنت"));
            }
        }).start();
    }

    void showUpdateDialog(String version, String notes, String apkUrl,
                          String pageUrl, boolean force, int latest) {
        if (act.isFinishing()) return;
        String msg = "الإصدار " + version + " متاح (الحالي " + currentName() + ")."
            + (notes.isEmpty() ? "" : "\n\n" + notes)
            + (force ? "\n\nهذا تحديث إجباري، حدّث للمتابعة." : "");
        AlertDialog.Builder b = new AlertDialog.Builder(act)
            .setTitle(force ? "تحديث إجباري" : "تحديث متاح")
            .setMessage(msg)
            .setCancelable(!force)
            .setPositiveButton("تحديث الآن", (d, w) -> download(apkUrl, pageUrl, force));
        if (!force) b.setNegativeButton("لاحقًا", (d, w) ->
            prefs.edit().putLong("snooze_" + latest,
                System.currentTimeMillis() + SNOOZE_MS).apply());
        AlertDialog dlg = b.create();
        dlg.setCanceledOnTouchOutside(!force);
        dlg.show();
    }

    void download(String apkUrl, String pageUrl, boolean force) {
        if (apkUrl == null || apkUrl.isEmpty()) { openPage(pageUrl); return; }
        ProgressDialog pd = new ProgressDialog(act);
        pd.setTitle("تنزيل التحديث");
        pd.setMessage("جارٍ التنزيل…");
        pd.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        pd.setCancelable(false);
        pd.show();
        new Thread(() -> {
            try {
                File dir = new File(act.getCacheDir(), "updates");
                dir.mkdirs();
                File out = new File(dir, "DocReader-update.apk");
                HttpURLConnection c = (HttpURLConnection) new URL(apkUrl).openConnection();
                c.setConnectTimeout(20000); c.setReadTimeout(60000);
                c.setRequestProperty("User-Agent", "DocReader");
                int total = c.getContentLength();
                try (InputStream in = c.getInputStream();
                     OutputStream os = new FileOutputStream(out)) {
                    byte[] buf = new byte[65536]; int n; long done = 0;
                    while ((n = in.read(buf)) > 0) {
                        os.write(buf, 0, n); done += n;
                        if (total > 0) {
                            int pct = (int) (done * 100 / total);
                            act.runOnUiThread(() -> pd.setProgress(pct));
                        }
                    }
                }
                act.runOnUiThread(() -> { pd.dismiss(); install(out); });
            } catch (Exception e) {
                act.runOnUiThread(() -> {
                    pd.dismiss();
                    toast("فشل التنزيل، أفتح صفحة التحميل");
                    openPage(pageUrl);
                    if (force) check(true); // forced: bring the dialog back
                });
            }
        }).start();
    }

    void install(File apk) {
        try {
            Uri uri = new Uri.Builder().scheme("content")
                .authority(act.getPackageName() + ".fileprovider")
                .appendPath(apk.getName()).build();
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, "application/vnd.android.package-archive");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                     | Intent.FLAG_ACTIVITY_NEW_TASK);
            act.startActivity(i);
        } catch (Exception e) {
            toast("تعذر فتح المثبّت، نزّل التحديث من صفحة التحميل");
        }
    }

    void openPage(String url) {
        try { act.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (Exception ignored) {}
    }

    void toast(String s) { Toast.makeText(act, s, Toast.LENGTH_LONG).show(); }

    static String httpGet(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000); c.setReadTimeout(20000);
        c.setRequestProperty("User-Agent", "DocReader");
        c.setRequestProperty("Cache-Control", "no-cache");
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(c.getInputStream(), "UTF-8"))) {
            StringBuilder sb = new StringBuilder(); String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }
}
