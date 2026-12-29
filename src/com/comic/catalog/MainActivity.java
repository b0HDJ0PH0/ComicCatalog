package com.comic.catalog;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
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
import java.io.InputStream;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class MainActivity extends Activity {
    private WebView webView;
    private SharedPreferences prefs;
    private static final String[] IMG_EXTS = {".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".avif"};

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);setTaskDescription(new android.app.ActivityManager.TaskDescription("ComicCatalog",null,0xFF141414));
        if (Build.VERSION.SDK_INT >= 24) {
            try {
                Method m = StrictMode.class.getMethod("disableDeathOnFileUriExposure");
                m.invoke(null);
            } catch (Exception ignored) {}
        }
        if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE", "android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
        }
        prefs = getSharedPreferences("ComicPrefs", MODE_PRIVATE);
        webView = new WebView(this);
        webView.setBackgroundColor(Color.TRANSPARENT);
        webView.setBackground(createPatternBg());
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setAllowFileAccess(true);
        ws.setAllowUniversalAccessFromFileURLs(true);
        ws.setDomStorageEnabled(true);
        webView.addJavascriptInterface(new Bridge(), "Android");
        webView.setWebViewClient(new WebViewClient());
        setContentView(webView);
        cleanDir(new File(getCacheDir(),"avif_tmp"));webView.loadUrl("file:///android_asset/index.html");
    }

    private BitmapDrawable createPatternBg() {
        int sz = 40;
        Bitmap bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        c.drawColor(Color.BLACK);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0x949C92AC);
        p.setStyle(Paint.Style.FILL);
        drawPoly(c, p, new float[]{0,38.59f, 2.83f,35.76f, 4.24f,37.17f, 1.41f,40, 0,40});
        drawPoly(c, p, new float[]{0,1.4f, 2.83f,4.23f, 4.24f,2.82f, 1.41f,0, 0,0});
        drawPoly(c, p, new float[]{38.59f,40, 35.76f,37.17f, 37.17f,35.76f, 40,38.59f, 40,40});
        drawPoly(c, p, new float[]{40,1.41f, 37.17f,4.24f, 35.76f,2.83f, 38.59f,0, 40,0});
        drawPoly(c, p, new float[]{20,18.6f, 22.83f,15.77f, 24.24f,17.18f, 21.41f,20, 24.24f,22.83f, 22.83f,24.24f, 20,21.41f, 17.17f,24.24f, 15.76f,22.83f, 18.59f,20, 15.76f,17.17f, 17.17f,15.76f});
        BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
        bd.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
        return bd;
    }

    private void drawPoly(Canvas c, Paint p, float[] pts) {
        Path path = new Path();
        path.moveTo(pts[0], pts[1]);
        for (int i = 2; i < pts.length; i += 2) path.lineTo(pts[i], pts[i + 1]);
        path.close();
        c.drawPath(path, p);
    }

    private void cleanDir(File d){if(d!=null&&d.exists()){File[]fs=d.listFiles();if(fs!=null)for(File f:fs)f.delete();}} private long dirSize(File d){if(d==null||!d.exists())return 0;long s=0;File[]fs=d.listFiles();if(fs!=null)for(File f:fs)s+=f.isDirectory()?dirSize(f):f.length();return s;}
@Override
    public void onBackPressed() {
        webView.evaluateJavascript("typeof handleBack==='function'?handleBack():false", new android.webkit.ValueCallback<String>() {
            @Override
            public void onReceiveValue(String v) {
                if (!"true".equals(v)) {
                    if (webView.canGoBack()) webView.goBack();
                    else MainActivity.super.onBackPressed();
                }
            }
        });
    }

    public class Bridge {
        @JavascriptInterface
        public void deleteCustomXmlForDir(final String dirPath) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    int deleted = 0;
                    try {
                        File root = new File(dirPath.trim());
                        if (root.exists() && root.isDirectory()) deleted = deleteXmlRecursive(root);
                    } catch (Exception ignored) {}
                    final int res = deleted;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            toast("Удалено XML: " + res);
                            webView.evaluateJavascript("onXmlGenComplete(" + res + ")", null);
                        }
                    });
                }
            }).start();
        }

        private int deleteXmlRecursive(File dir) {
            int cnt = 0;
            File[] fs = dir.listFiles();
            if (fs == null) return 0;
            for (File f : fs) {
                if (f.isDirectory()) cnt += deleteXmlRecursive(f);
                else {
                    String low = f.getName().toLowerCase();
                    if (low.contains("custom") && low.endsWith(".xml") && f.delete()) cnt++;
                }
            }
            return cnt;
        }

        @JavascriptInterface
        public String getPathsJson() {
            String raw = prefs.getString("paths_json", "");
            if (!raw.isEmpty()) return raw;
            String old = prefs.getString("comics_dir", "/storage/emulated/0/Comics");
            try {
                JSONArray a = new JSONArray();
                JSONObject o = new JSONObject();
                o.put("path", old);
                o.put("enabled", true);
                a.put(o);
                return a.toString();
            } catch (Exception e) { return "[]"; }
        }

        @JavascriptInterface
        public void savePathsJson(String json) { prefs.edit().putString("paths_json", json).apply(); }

        private String escXml(String s){return s==null?"":s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;");}
private void writeTagsXmlFile(File xmlFile,String title,List<String> tags)throws Exception{
    List<String> g=new ArrayList<>(),w=new ArrayList<>(),p=new ArrayList<>();
    for(String t:tags){
        if(t.startsWith("g:"))g.add(t.substring(2));
        else if(t.startsWith("w:"))w.add(t.substring(2));
        else if(t.startsWith("p:"))p.add(t.substring(2));
    }
    StringBuilder sb=new StringBuilder();
    sb.append("<?xml version='1.0' encoding='UTF-8' ?>\n<ComicInfo xmlns:xsd=\"http://w3.org\" xmlns:xsi=\"http://w3.org\">\n");
    sb.append("  <Title>").append(escXml(title)).append("</Title>\n");
    if(!g.isEmpty())sb.append("  <Genre>").append(escXml(android.text.TextUtils.join(", ",g))).append("</Genre>\n");
    if(!w.isEmpty())sb.append("  <Writer>").append(escXml(android.text.TextUtils.join(", ",w))).append("</Writer>\n");
    if(!p.isEmpty())sb.append("  <Penciller>").append(escXml(android.text.TextUtils.join(", ",p))).append("</Penciller>\n");
    sb.append("  <ty:PublishingStatusTachiyomi xmlns:ty=\"http://w3.org\">Completed</ty:PublishingStatusTachiyomi>\n");
    sb.append("  <mh:SourceMihon xmlns:mh=\"http://w3.org\">Local</mh:SourceMihon>\n</ComicInfo>\n");
    FileOutputStream fos=new FileOutputStream(xmlFile);
    fos.write(sb.toString().getBytes("UTF-8"));
    fos.close();
}
@JavascriptInterface public boolean updateItemTags(String itemPath,String tagsJson){
    try{
        JSONArray ja=new JSONArray(tagsJson);
        List<String> newTags=new ArrayList<>();
        for(int i=0;i<ja.length();i++)newTags.add(ja.getString(i));
        File target=new File(itemPath);
        File xml=null;
        String title=target.getName();
        if(target.exists()&&target.isDirectory()){
            File[]fs=target.listFiles();
            if(fs!=null)for(File f:fs){
                String low=f.getName().toLowerCase();
                if(low.endsWith(".xml")&&(low.contains("comic")||low.contains("info"))){xml=f;break;}
            }
            if(xml==null)xml=new File(target,"comickinfo_custom.xml");
        }else if(target.exists()&&target.isFile()){
            title=stripCbz(target.getName());
            xml=new File(target.getParentFile(),title+".xml");
        }
        if(xml!=null){
            writeTagsXmlFile(xml,title,newTags);
            toast("XML сохранён: "+xml.getName());
        }else{
            toast("Файл не найден: "+itemPath);
        }
        String raw=loadCache();
        if(!raw.isEmpty()){
            JSONArray arr=new JSONArray(raw);
            for(int i=0;i<arr.length();i++){
                JSONObject o=arr.getJSONObject(i);
                if(itemPath.equals(o.optString("path",""))){o.put("tags",ja);break;}
            }
            saveCache(arr.toString());
        }
        return true;
    }catch(Exception e){toast("Ошибка XML: "+e.getMessage());return false;}
}
@JavascriptInterface public String getTodoJson(){return prefs.getString("todo_json","[]");}
@JavascriptInterface public void saveTodoJson(String json){prefs.edit().putString("todo_json",json).apply();}
@JavascriptInterface
        public String getFavoritesJson() { return prefs.getString("favorites_json", "[]"); }

        @JavascriptInterface
        public void saveFavoritesJson(String json) { prefs.edit().putString("favorites_json", json).apply(); }

        @JavascriptInterface
        public String renameItem(String oldPath, String newName) {
            try {
                File src = new File(oldPath);
                if (!src.exists() || newName == null || newName.trim().isEmpty()) return "";
                String clean = newName.trim().replaceAll("[\\\\/:*?\"<>|]", "_");
                if (src.isFile() && src.getName().toLowerCase().endsWith(".cbz") && !clean.toLowerCase().endsWith(".cbz")) {
                    clean += ".cbz";
                }
                File dst = new File(src.getParentFile(), clean);
                if (dst.exists()) return "";
                if (src.renameTo(dst)) {
                    updateCacheAfterRename(oldPath, dst.getAbsolutePath(), dst.getName());
                    return dst.getAbsolutePath();
                }
            } catch (Exception ignored) {}
            return "";
        }

        private void updateCacheAfterRename(String oldPath, String newPath, String newTitle) {
            try {
                String raw = loadCache();
                if (raw.isEmpty()) return;
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String p = o.optString("path", "");
                    if (p.equals(oldPath)) {
                        o.put("path", newPath);
                        o.put("folder", stripCbz(newTitle));
                    } else if (p.startsWith(oldPath + "/")) {
                        o.put("path", newPath + p.substring(oldPath.length()));
                    }
                    String pp = o.optString("parentPath", "");
                    if (pp.equals(oldPath)) o.put("parentPath", newPath);
                    else if (pp.startsWith(oldPath + "/")) o.put("parentPath", newPath + pp.substring(oldPath.length()));
                }
                saveCache(arr.toString());
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public boolean deleteItem(String targetPath) {
            try {
                File f = new File(targetPath);
                if (!f.exists()) return false;
                deleteRecursive(f);
                String raw = loadCache();
                if (!raw.isEmpty()) {
                    JSONArray arr = new JSONArray(raw);
                    JSONArray next = new JSONArray();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject o = arr.getJSONObject(i);
                        String p = o.optString("path", "");
                        if (!p.equals(targetPath) && !p.startsWith(targetPath + "/")) next.put(o);
                    }
                    saveCache(next.toString());
                }
                return true;
            } catch (Exception e) { return false; }
        }

        private void deleteRecursive(File f) {
            if (f.isDirectory()) {
                File[] ch = f.listFiles();
                if (ch != null) for (File c : ch) deleteRecursive(c);
            }
            f.delete();
        }
        @JavascriptInterface
        public void overwriteCustomXmlForDir(final String dirPath, final String tagWord) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    int updated = 0;
                    try {
                        File root = new File(dirPath.trim());
                        String tag = (tagWord == null || tagWord.trim().isEmpty()) ? "unknown" : tagWord.trim();
                        if (root.exists() && root.isDirectory()) updated = overwriteXmlRecursive(root, root, tag);
                    } catch (Exception ignored) {}
                    final int res = updated;
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            toast("Обновлено XML: " + res);
                            webView.evaluateJavascript("onXmlGenComplete(" + res + ")", null);
                        }
                    });
                }
            }).start();
        }

        private int overwriteXmlRecursive(File dir, File root, String tag) {
            int cnt = 0;
            File[] fs = dir.listFiles();
            if (fs == null) return 0;
            boolean hasOrigXml = false;
            int imgCount = 0;
            List<File> subs = new ArrayList<>();
            for (File f : fs) {
                if (f.isDirectory()) subs.add(f);
                else {
                    String low = f.getName().toLowerCase();
                    if (isImg(low)) imgCount++;
                    if (low.endsWith(".xml") && (low.contains("comic") || low.contains("info")) && !low.equals("comickinfo_custom.xml") && !low.equals("comicinfo_custom.xml")) {
                        hasOrigXml = true;
                    }
                }
            }
            if (!hasOrigXml && !dir.equals(root) && imgCount >= 2) {
                if (createCustomXmlWithTag(dir, tag) != null) cnt++;
            }
            for (File s : subs) cnt += overwriteXmlRecursive(s, root, tag);
            return cnt;
        }

        @JavascriptInterface
        public String loadCache() {
            try {
                File f = new File(getFilesDir(), "cache.json");
                if (!f.exists()) return "";
                FileInputStream fis = new FileInputStream(f);
                byte[] d = new byte[(int) f.length()];
                fis.read(d);
                fis.close();
                return new String(d, "UTF-8");
            } catch (Exception e) { return ""; }
        }

        private void saveCache(String res) {
            try {
                File f = new File(getFilesDir(), "cache.json");
                FileOutputStream fos = new FileOutputStream(f);
                fos.write(res.getBytes("UTF-8"));
                fos.close();
            } catch (Exception ignored) {}
        }

        @JavascriptInterface
        public void startScanAsync() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    scanComicsInternal();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() { webView.evaluateJavascript("onScanComplete()", null); }
                    });
                }
            }).start();
        }

        private String scanComicsInternal() {
            File thumbsDir = new File(getCacheDir(), "thumbs2");
            if (!thumbsDir.exists()) thumbsDir.mkdirs();
            JSONArray list = new JSONArray();
            Set<String> seenPaths = new HashSet<>();
            try {
                JSONArray paths = new JSONArray(getPathsJson());
                for (int i = 0; i < paths.length(); i++) {
                    JSONObject p = paths.getJSONObject(i);
                    if (p.optBoolean("enabled", true)) {
                        File rootDir = new File(p.optString("path", "").trim());
                        if (rootDir.exists() && rootDir.isDirectory()) walk(rootDir, rootDir, thumbsDir, list, seenPaths);
                    }
                }
            } catch (Exception ignored) {}
            String res = list.toString();
            saveCache(res);
            return res;
        }

        private boolean walk(File dir, File rootDir, File thumbsDir, JSONArray list, Set<String> seen) {
            File[] files = dir.listFiles();
            if (files == null) return false;
            Arrays.sort(files, new Comparator<File>() {
                public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
            });
            File origXml = null, customXml = null;
            List<File> subDirs = new ArrayList<>();
            List<File> cbzFiles = new ArrayList<>();
            int imgCount = 0;
            for (File f : files) {
                if (f.isDirectory()) subDirs.add(f);
                else {
                    String low = f.getName().toLowerCase();
                    if (isImg(low)) imgCount++;
                    else if (low.endsWith(".cbz")) cbzFiles.add(f);
                    else if (low.equals("comickinfo_custom.xml") || low.equals("comicinfo_custom.xml")) customXml = f;
                    else if (low.endsWith(".xml") && (low.contains("comic") || low.contains("info"))) origXml = f;
                }
            }
            if (imgCount < 2 && customXml != null) {
                try { customXml.delete(); } catch (Exception ignored) {}
                customXml = null;
            }
            boolean hasChildAlbums = false;
            for (File sub : subDirs) if (walk(sub, rootDir, thumbsDir, list, seen)) hasChildAlbums = true;
            for (File cbz : cbzFiles) if (processCbz(cbz, rootDir, thumbsDir, list, seen)) hasChildAlbums = true;
            File xmlFile = (origXml != null) ? origXml : customXml;
            boolean isAlbum = (xmlFile != null || (!dir.equals(rootDir) && imgCount >= 2));
            boolean isGroup = (!dir.equals(rootDir) && !isAlbum && hasChildAlbums);
            if ((isAlbum || isGroup) && !seen.contains(dir.getAbsolutePath())) {
                seen.add(dir.getAbsolutePath());
                try {
                    List<String> tags = (xmlFile != null) ? parseTags(new FileInputStream(xmlFile)) : new ArrayList<String>();
                    String[] uris = resolveCoverUris(dir, rootDir, thumbsDir);
                    JSONObject obj = new JSONObject();
                    obj.put("folder", dir.getName());
                    obj.put("path", dir.getAbsolutePath());
                    obj.put("parentPath", dir.getParentFile() != null ? dir.getParentFile().getAbsolutePath() : "");
                    obj.put("isRootChild", dir.getParentFile() != null && dir.getParentFile().equals(rootDir));
                    obj.put("isGroup", isGroup);
                    obj.put("isCbz", false);
                    obj.put("cover", uris[0]);
                    obj.put("orig", uris[1]);
                    obj.put("mtime", dir.lastModified());
                    obj.put("tags", new JSONArray(tags));
                    list.put(obj);
                    notifyProgress(list.length());
                } catch (Exception ignored) {}
            }
            return isAlbum || hasChildAlbums;
        }

        private boolean processCbz(File cbz, File rootDir, File thumbsDir, JSONArray list, Set<String> seen) {
            if (seen.contains(cbz.getAbsolutePath())) return true;
            ZipFile zf = null;
            try {
                zf = new ZipFile(cbz);
                List<String> imgs = new ArrayList<>();
                ZipEntry xmlEntry = null;
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry ze = en.nextElement();
                    if (ze.isDirectory()) continue;
                    String n = ze.getName(), low = n.toLowerCase();
                    if (isImg(low)) imgs.add(n);
                    else if (low.endsWith("comicinfo.xml")) xmlEntry = ze;
                }
                if (imgs.isEmpty() && xmlEntry == null) return false;
                Collections.sort(imgs, new Comparator<String>() {
                    public int compare(String a, String b) { return a.compareToIgnoreCase(b); }
                });
                String coverEntry = null;
                for (String im : imgs) {
                    String base = im.contains("/") ? im.substring(im.lastIndexOf('/') + 1).toLowerCase() : im.toLowerCase();
                    if (base.startsWith("cover.")) { coverEntry = im; break; }
                }
                if (coverEntry == null && !imgs.isEmpty()) coverEntry = imgs.get(0);
                List<String> tags = (xmlEntry != null) ? parseTags(zf.getInputStream(xmlEntry)) : new ArrayList<String>();
                String thumbUri = "";
                if (coverEntry != null) {
                    File tf = getOrCreateCbzThumb(cbz, zf, coverEntry, thumbsDir);
                    if (tf != null) thumbUri = "file://" + tf.getAbsolutePath();
                }
                seen.add(cbz.getAbsolutePath());
                JSONObject obj = new JSONObject();
                obj.put("folder", stripCbz(cbz.getName()));
                obj.put("path", cbz.getAbsolutePath());
                obj.put("parentPath", cbz.getParentFile() != null ? cbz.getParentFile().getAbsolutePath() : "");
                obj.put("isRootChild", cbz.getParentFile() != null && cbz.getParentFile().equals(rootDir));
                obj.put("isGroup", false);
                obj.put("isCbz", true);
                obj.put("cover", thumbUri);
                obj.put("orig", thumbUri);
                obj.put("mtime", cbz.lastModified());
                obj.put("tags", new JSONArray(tags));
                list.put(obj);
                notifyProgress(list.length());
                return true;
            } catch (Exception e) { return false; } finally {
                if (zf != null) try { zf.close(); } catch (Exception ignored) {}
            }
        }

        private long getFirstFileMtime(File dir){File[]fs=dir.listFiles();if(fs==null)return dir.lastModified();Arrays.sort(fs,new Comparator<File>(){public int compare(File a,File b){return a.getName().compareToIgnoreCase(b.getName());}});for(File f:fs)if(f.isFile()&&isImg(f.getName()))return f.lastModified();for(File f:fs)if(f.isDirectory()){long t=getFirstFileMtime(f);if(t>0)return t;}return dir.lastModified();}
private String stripCbz(String n) {
            return n.toLowerCase().endsWith(".cbz") ? n.substring(0, n.length() - 4) : n;
        }

        private void notifyProgress(final int cnt) {
            if (cnt % 15 == 0) {
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() { webView.evaluateJavascript("onScanProgress(" + cnt + ")", null); }
                });
            }
        }

        private String[] resolveCoverUris(File dir, File rootDir, File thumbsDir) {
            File cover = findCover(dir, rootDir);
            if (cover != null) {
                String origUri = "file://" + cover.getAbsolutePath();
                File tf = getOrCreateThumb(cover, thumbsDir);
                String thumbUri = tf != null ? "file://" + tf.getAbsolutePath() : origUri;
                return new String[]{thumbUri, origUri};
            }
            File cbz = findFirstCbz(dir);
            if (cbz != null) {
                ZipFile zf = null;
                try {
                    zf = new ZipFile(cbz);
                    List<String> imgs = new ArrayList<>();
                    Enumeration<? extends ZipEntry> en = zf.entries();
                    while (en.hasMoreElements()) {
                        ZipEntry ze = en.nextElement();
                        if (!ze.isDirectory() && isImg(ze.getName().toLowerCase())) imgs.add(ze.getName());
                    }
                    Collections.sort(imgs, new Comparator<String>() {
                        public int compare(String a, String b) { return a.compareToIgnoreCase(b); }
                    });
                    if (!imgs.isEmpty()) {
                        File tf = getOrCreateCbzThumb(cbz, zf, imgs.get(0), thumbsDir);
                        if (tf != null) {
                            String u = "file://" + tf.getAbsolutePath();
                            return new String[]{u, u};
                        }
                    }
                } catch (Exception ignored) {} finally {
                    if (zf != null) try { zf.close(); } catch (Exception ignored) {}
                }
            }
            return new String[]{"", ""};
        }
        private File findFirstCbz(File dir) {
            File[] fs = dir.listFiles();
            if (fs == null) return null;
            Arrays.sort(fs, new Comparator<File>() {
                public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
            });
            for (File f : fs) if (f.isFile() && f.getName().toLowerCase().endsWith(".cbz")) return f;
            for (File f : fs) if (f.isDirectory()) { File r = findFirstCbz(f); if (r != null) return r; }
            return null;
        }

        private File getOrCreateCbzThumb(File cbz, ZipFile zf, String entryName, File thumbsDir) {
            try {
                String hash = md5(cbz.getAbsolutePath() + "::" + entryName);
                File out = new File(thumbsDir, hash + ".jpg");
                if (out.exists() && out.length() > 0) return out;
                ZipEntry ze = zf.getEntry(entryName);
                if (ze == null) return null;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                InputStream is1 = zf.getInputStream(ze);
                BitmapFactory.decodeStream(is1, null, o);
                is1.close();
                if (o.outWidth <= 0 || o.outHeight <= 0) return null;
                int reqW = 160, reqH = 240, inSample = 1;
                if (o.outHeight > reqH || o.outWidth > reqW) {
                    int hh = o.outHeight / 2, hw = o.outWidth / 2;
                    while ((hh / inSample) >= reqH && (hw / inSample) >= reqW) inSample *= 2;
                }
                o.inJustDecodeBounds = false;
                o.inSampleSize = inSample;
                InputStream is2 = zf.getInputStream(ze);
                Bitmap bmp = BitmapFactory.decodeStream(is2, null, o);
                is2.close();
                if (bmp == null) return null;
                FileOutputStream fos = new FileOutputStream(out);
                bmp.compress(Bitmap.CompressFormat.JPEG, 70, fos);
                fos.close();
                bmp.recycle();
                return out;
            } catch (Exception e) { return null; }
        }

        private File createCustomXmlWithTag(File dir, String tag) {
            try {
                File out = new File(dir, "comickinfo_custom.xml");
                String t = dir.getName().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
                String g = tag.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
                String xml = "<?xml version='1.0' encoding='UTF-8' ?>\n<ComicInfo xmlns:xsd=\"http://w3.org\" xmlns:xsi=\"http://w3.org\">\n  <Title>" + t + "</Title>\n  <Genre>" + g + "</Genre>\n  <ty:PublishingStatusTachiyomi xmlns:ty=\"http://w3.org\">Completed</ty:PublishingStatusTachiyomi>\n  <mh:SourceMihon xmlns:mh=\"http://w3.org\">Local</mh:SourceMihon>\n</ComicInfo>\n";
                FileOutputStream fos = new FileOutputStream(out);
                fos.write(xml.getBytes("UTF-8"));
                fos.close();
                return out;
            } catch (Exception e) { return null; }
        }

        private File getOrCreateThumb(File orig, File thumbsDir) {
            try {
                String hash = md5(orig.getAbsolutePath());
                File out = new File(thumbsDir, hash + ".jpg");
                if (out.exists() && out.length() > 0) return out;
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(orig.getAbsolutePath(), o);
                if (o.outWidth <= 0 || o.outHeight <= 0) return null;
                int reqW = 160, reqH = 240, inSample = 1;
                if (o.outHeight > reqH || o.outWidth > reqW) {
                    int hh = o.outHeight / 2, hw = o.outWidth / 2;
                    while ((hh / inSample) >= reqH && (hw / inSample) >= reqW) inSample *= 2;
                }
                o.inJustDecodeBounds = false;
                o.inSampleSize = inSample;
                Bitmap bmp = BitmapFactory.decodeFile(orig.getAbsolutePath(), o);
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
            byte[] d = md.digest(s.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        }

        private List<String> parseTags(InputStream is) throws Exception {
            List<String> tags = new ArrayList<>();
            XmlPullParser p = XmlPullParserFactory.newInstance().newPullParser();
            p.setInput(is, "UTF-8");
            int ev = p.getEventType();
            String curType = null;
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String tn = p.getName();
                    if ("Genre".equalsIgnoreCase(tn)) curType = "g:";
                    else if ("Penciller".equalsIgnoreCase(tn)) curType = "p:";
                    else if ("Writer".equalsIgnoreCase(tn)) curType = "w:";
                } else if (ev == XmlPullParser.TEXT && curType != null) {
                    String txt = p.getText();
                    if (txt != null) for (String part : txt.split(",")) {
                        String t = part.trim();
                        if (!t.isEmpty()) tags.add(curType + t);
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    String tn = p.getName();
                    if ("Genre".equalsIgnoreCase(tn) || "Penciller".equalsIgnoreCase(tn) || "Writer".equalsIgnoreCase(tn)) curType = null;
                }
                ev = p.next();
            }
            is.close();
            return tags;
        }

        private File findCover(File dir, File rootDir) {
            File[] files = dir.listFiles();
            if (files != null) {
                Arrays.sort(files, new Comparator<File>() {
                    public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
                });
                File first = null;
                for (File f : files) {
                    if (f.isFile() && isImg(f.getName())) {
                        if (first == null) first = f;
                        if (f.getName().toLowerCase().startsWith("cover.")) return f;
                    }
                }
                if (first != null) return first;
                for (File f : files) {
                    if (f.isDirectory()) {
                        File sc = findFirstImg(f);
                        if (sc != null) return sc;
                    }
                }
            }
            File parent = dir.getParentFile();
            if (parent != null && !parent.equals(rootDir)) {
                File[] pf = parent.listFiles();
                if (pf != null) for (File f : pf) {
                    if (f.isFile() && isImg(f.getName()) && f.getName().toLowerCase().startsWith("cover.")) return f;
                }
            }
            return null;
        }

        private File findFirstImg(File dir) {
            File[] fs = dir.listFiles();
            if (fs == null) return null;
            Arrays.sort(fs, new Comparator<File>() {
                public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
            });
            for (File f : fs) if (f.isFile() && isImg(f.getName())) return f;
            for (File f : fs) if (f.isDirectory()) { File r = findFirstImg(f); if (r != null) return r; }
            return null;
        }

        private boolean isImg(String n) {
            String l = n.toLowerCase();
            for (String e : IMG_EXTS) if (l.endsWith(e)) return true;
            return false;
        }

        @JavascriptInterface
        public void openGallery(String path, String title) {
            Intent i = new Intent(MainActivity.this, GalleryActivity.class);
            i.putExtra("path", path);
            i.putExtra("title", title);
            startActivityForResult(i,101);
            overridePendingTransition(0, 0);
        }

        @JavascriptInterface
        public void copyPath(String path) {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(ClipData.newPlainText("path", path));
            vibrateShort();
            toast("Скопировано: " + path);
        }

        @JavascriptInterface
        public void vibrateShort() {
            Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
            if (v != null) v.vibrate(20);
        }

        private void toast(final String msg) {
            runOnUiThread(new Runnable() {
                public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_SHORT).show(); }
            });
        }
    }
}
