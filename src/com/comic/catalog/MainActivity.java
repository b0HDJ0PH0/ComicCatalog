package com.comic.catalog;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.StrictMode;
import android.os.Vibrator;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class MainActivity extends Activity {
    private WebView webView;
    private SharedPreferences prefs;
    private static final String[] IMG_EXTS = {".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp"};

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= 24) {
            try {
                Method m = StrictMode.class.getMethod("disableDeathOnFileUriExposure");
                m.invoke(null);
            } catch (Exception ignored) {}
        }

        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{
                "android.permission.READ_EXTERNAL_STORAGE",
                "android.permission.WRITE_EXTERNAL_STORAGE"
            }, 1);
        }

        prefs = getSharedPreferences("ComicPrefs", MODE_PRIVATE);
        webView = new WebView(this);
        webView.setBackgroundColor(0xFF000000);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowUniversalAccessFromFileURLs(true);
        ws.setDomStorageEnabled(true);

        webView.addJavascriptInterface(new Bridge(), "Android");
        webView.setWebViewClient(new WebViewClient());
        setContentView(webView);
        webView.loadUrl("file:///android_asset/index.html");
    }

    @Override
    public void onBackPressed() {
        if (webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    public class Bridge {
        @JavascriptInterface
        public String getPath() { return prefs.getString("comics_dir", "/storage/emulated/0/Comics"); }

        @JavascriptInterface
        public void setPath(String path) { prefs.edit().putString("comics_dir", path.trim()).apply(); }

        @JavascriptInterface
        public String loadCache() {
            try {
                File f = new File(getFilesDir(), "cache.json");
                if (!f.exists()) return "";
                FileInputStream fis = new FileInputStream(f);
                byte[] data = new byte[(int) f.length()];
                fis.read(data);
                fis.close();
                return new String(data, "UTF-8");
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public String scanComics() {
            File rootDir = new File(getPath());
            File thumbsDir = new File(getCacheDir(), "thumbs2");
            if (!thumbsDir.exists()) thumbsDir.mkdirs();

            JSONArray list = new JSONArray();
            if (rootDir.exists() && rootDir.isDirectory()) {
                walk(rootDir, rootDir, thumbsDir, list);
            }
            String res = list.toString();
            try {
                File f = new File(getFilesDir(), "cache.json");
                FileOutputStream fos = new FileOutputStream(f);
                fos.write(res.getBytes("UTF-8"));
                fos.close();
            } catch (Exception ignored) {}
            return res;
        }

        private void walk(File dir, File rootDir, File thumbsDir, JSONArray list) {
            File[] files = dir.listFiles();
            if (files == null) return;
            Arrays.sort(files, new Comparator<File>() {
                public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
            });

            File xmlFile = null;
            List<File> subDirs = new ArrayList<>();
            for (File f : files) {
                if (f.isDirectory()) subDirs.add(f);
                else {
                    String low = f.getName().toLowerCase();
                    if (low.endsWith(".xml") && (low.contains("comic") || low.contains("info"))) xmlFile = f;
                }
            }

            if (xmlFile != null) {
                try {
                    List<String> tags = parseTags(xmlFile);
                    File cover = findCover(dir, rootDir);
                    String thumbUri = "";
                    String origUri = "";
                    if (cover != null) {
                        origUri = "file://" + cover.getAbsolutePath();
                        File thumbFile = getOrCreateThumb(cover, thumbsDir);
                        thumbUri = thumbFile != null ? "file://" + thumbFile.getAbsolutePath() : origUri;
                    }
                    JSONObject obj = new JSONObject();
                    obj.put("folder", dir.getName());
                    obj.put("path", dir.getAbsolutePath());
                    obj.put("cover", thumbUri);
                    obj.put("orig", origUri);
                    obj.put("tags", new JSONArray(tags));
                    list.put(obj);
                } catch (Exception ignored) {}
            }
            for (File sub : subDirs) walk(sub, rootDir, thumbsDir, list);
        }

        private File getOrCreateThumb(File orig, File thumbsDir) {
            try {
                String hash = md5(orig.getAbsolutePath());
                File out = new File(thumbsDir, hash + ".jpg");
                if (out.exists() && out.length() > 0) return out;

                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(orig.getAbsolutePath(), opts);

                int reqW = 160, reqH = 240;
                int inSample = 1;
                if (opts.outHeight > reqH || opts.outWidth > reqW) {
                    int halfH = opts.outHeight / 2, halfW = opts.outWidth / 2;
                    while ((halfH / inSample) >= reqH && (halfW / inSample) >= reqW) inSample *= 2;
                }

                opts.inJustDecodeBounds = false;
                opts.inSampleSize = inSample;
                Bitmap bmp = BitmapFactory.decodeFile(orig.getAbsolutePath(), opts);
                if (bmp == null) return null;

                FileOutputStream fos = new FileOutputStream(out);
                bmp.compress(Bitmap.CompressFormat.JPEG, 70, fos);
                fos.close();
                bmp.recycle();
                return out;
            } catch (Exception e) { return null; }
        }

        private String md5(String s) throws Exception {
            MessageDigest md = MessageDigest.getInstance("MD5");
            byte[] digest = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        }

        private List<String> parseTags(File xml) throws Exception {
            List<String> tags = new ArrayList<>();
            XmlPullParser parser = XmlPullParserFactory.newInstance().newPullParser();
            FileInputStream fis = new FileInputStream(xml);
            parser.setInput(fis, "UTF-8");
            int event = parser.getEventType();
            boolean inGenre = false;
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && "Genre".equalsIgnoreCase(parser.getName())) inGenre = true;
                else if (event == XmlPullParser.TEXT && inGenre) {
                    String text = parser.getText();
                    if (text != null) {
                        for (String part : text.split(",")) {
                            String t = part.trim();
                            if (!t.isEmpty()) tags.add(t);
                        }
                    }
                } else if (event == XmlPullParser.END_TAG && "Genre".equalsIgnoreCase(parser.getName())) inGenre = false;
                event = parser.next();
            }
            fis.close();
            return tags;
        }

        private File findCover(File dir, File rootDir) {
            File[] files = dir.listFiles();
            if (files != null) {
                Arrays.sort(files, new Comparator<File>() {
                    public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
                });
                File firstImg = null;
                for (File f : files) {
                    if (f.isFile() && isImg(f.getName())) {
                        if (firstImg == null) firstImg = f;
                        if (f.getName().toLowerCase().startsWith("cover.")) return f;
                    }
                }
                if (firstImg != null) return firstImg;
            }
            File parent = dir.getParentFile();
            if (parent != null && !parent.equals(rootDir)) {
                File[] pFiles = parent.listFiles();
                if (pFiles != null) {
                    for (File f : pFiles) {
                        if (f.isFile() && isImg(f.getName()) && f.getName().toLowerCase().startsWith("cover.")) return f;
                    }
                }
            }
            return null;
        }

        private boolean isImg(String name) {
            String low = name.toLowerCase();
            for (String ext : IMG_EXTS) if (low.endsWith(ext)) return true;
            return false;
        }

        @JavascriptInterface
        public void openComic(String folderPath, String fileUri) {
            // Трюк №1: передаем CDisplayEx папку как комикс (application/x-cbz)
            try {
                Intent cIntent = new Intent(Intent.ACTION_VIEW);
                cIntent.setDataAndType(Uri.fromFile(new File(folderPath)), "application/x-cbz");
                cIntent.setPackage("com.progdigy.cdisplay");
                cIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(cIntent);
                return;
            } catch (Exception ignored) {}

            // Трюк №2: открываем картинку в галерее
            if (fileUri != null && !fileUri.isEmpty()) {
                try {
                    Intent intent = new Intent(Intent.ACTION_VIEW);
                    intent.setDataAndType(Uri.parse(fileUri), "image/*");
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(Intent.createChooser(intent, "Открыть в..."));
                } catch (Exception e) { toast("Ошибка: " + e.getMessage()); }
            }
        }

        @JavascriptInterface
        public void copyPath(String path) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("path", path));
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(45);
            toast("Скопировано: " + path);
        }

        private void toast(final String msg) {
            runOnUiThread(new Runnable() {
                public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show(); }
            });
        }
    }
}
