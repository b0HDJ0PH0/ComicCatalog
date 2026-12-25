package com.comic.catalog;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
private static final String[] IMG_EXTS = {".jpg",".jpeg",".png",".webp",".gif",".bmp"};

@Override protected void onCreate(Bundle b) {
super.onCreate(b);
if (Build.VERSION.SDK_INT >= 24) {
try {
Method m = StrictMode.class.getMethod("disableDeathOnFileUriExposure");
m.invoke(null);
} catch (Exception ignored) {}
}
if (Build.VERSION.SDK_INT >= 23) {
requestPermissions(new String[]{"android.permission.READ_EXTERNAL_STORAGE","android.permission.WRITE_EXTERNAL_STORAGE"}, 1);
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

@Override public void onBackPressed() {
webView.evaluateJavascript("typeof handleBack==='function'?handleBack():false", new android.webkit.ValueCallback<String>() {
@Override public void onReceiveValue(String v) {
if (!"true".equals(v)) {
if (webView.canGoBack()) webView.goBack();
else MainActivity.super.onBackPressed();
}
}
});
}
public class Bridge {
@JavascriptInterface public void deleteCustomXmlForDir(final String dirPath) {
new Thread(new Runnable() {
@Override public void run() {
int deleted = 0;
try {
File root = new File(dirPath.trim());
if (root.exists() && root.isDirectory()) deleted = deleteXmlRecursive(root);
} catch (Exception ignored) {}
final int res = deleted;
runOnUiThread(new Runnable() {
@Override public void run() {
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
if (low.contains("custom") && low.endsWith(".xml")) {
if (f.delete()) cnt++;
}
}
}
return cnt;
}

@JavascriptInterface public String getPathsJson() {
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

@JavascriptInterface public void savePathsJson(String json) {
prefs.edit().putString("paths_json", json).apply();
}

@JavascriptInterface public void overwriteCustomXmlForDir(final String dirPath, final String tagWord) {
new Thread(new Runnable() {
@Override public void run() {
int updated = 0;
try {
File root = new File(dirPath.trim());
String tag = (tagWord == null || tagWord.trim().isEmpty()) ? "unknown" : tagWord.trim();
if (root.exists() && root.isDirectory()) updated = overwriteXmlRecursive(root, root, tag);
} catch (Exception ignored) {}
final int res = updated;
runOnUiThread(new Runnable() {
@Override public void run() {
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
if (low.endsWith(".xml") && (low.contains("comic") || low.contains("info"))
    && !low.equals("comickinfo_custom.xml") && !low.equals("comicinfo_custom.xml")) {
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

@JavascriptInterface public String loadCache() {
try {
File f = new File(getFilesDir(), "cache.json");
if (!f.exists()) return "";
FileInputStream fis = new FileInputStream(f);
byte[] d = new byte[(int)f.length()];
fis.read(d);
fis.close();
return new String(d, "UTF-8");
} catch (Exception e) { return ""; }
}

@JavascriptInterface public void startScanAsync() {
new Thread(new Runnable() {
@Override public void run() {
scanComicsInternal();
runOnUiThread(new Runnable() {
@Override public void run() { webView.evaluateJavascript("onScanComplete()", null); }
});
}
}).start();
}
private String scanComicsInternal() {
File thumbsDir = new File(getCacheDir(), "thumbs2");
if (!thumbsDir.exists()) thumbsDir.mkdirs();
JSONArray list = new JSONArray();
try {
JSONArray paths = new JSONArray(getPathsJson());
for (int i = 0; i < paths.length(); i++) {
JSONObject p = paths.getJSONObject(i);
if (p.optBoolean("enabled", true)) {
File rootDir = new File(p.optString("path", "").trim());
if (rootDir.exists() && rootDir.isDirectory()) walk(rootDir, rootDir, thumbsDir, list);
}
}
} catch (Exception ignored) {}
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
File origXml = null, customXml = null;
List<File> subDirs = new ArrayList<>();
int imgCount = 0;
for (File f : files) {
if (f.isDirectory()) subDirs.add(f);
else {
String low = f.getName().toLowerCase();
if (isImg(low)) imgCount++;
if (low.equals("comickinfo_custom.xml") || low.equals("comicinfo_custom.xml")) customXml = f;
else if (low.endsWith(".xml") && (low.contains("comic") || low.contains("info"))) origXml = f;
}
}
if (imgCount < 2 && customXml != null) {
try { customXml.delete(); } catch (Exception ignored) {}
customXml = null;
}
File xmlFile = (origXml != null) ? origXml : customXml;
if (xmlFile != null || (!dir.equals(rootDir) && imgCount >= 2)) {
try {
List<String> tags = (xmlFile != null) ? parseTags(xmlFile) : new ArrayList<String>();
File cover = findCover(dir, rootDir);
String thumbUri = "", origUri = "";
if (cover != null) {
origUri = "file://" + cover.getAbsolutePath();
File tf = getOrCreateThumb(cover, thumbsDir);
thumbUri = tf != null ? "file://" + tf.getAbsolutePath() : origUri;
}
JSONObject obj = new JSONObject();
obj.put("folder", dir.getName());
obj.put("path", dir.getAbsolutePath());
obj.put("cover", thumbUri);
obj.put("orig", origUri);
obj.put("mtime", dir.lastModified());
obj.put("tags", new JSONArray(tags));
list.put(obj);
final int cnt = list.length();
if (cnt % 15 == 0) {
runOnUiThread(new Runnable() {
@Override public void run() { webView.evaluateJavascript("onScanProgress(" + cnt + ")", null); }
});
}
} catch (Exception ignored) {}
}
for (File sub : subDirs) walk(sub, rootDir, thumbsDir, list);
}
private File createCustomXmlWithTag(File dir, String tag) {
try {
File out = new File(dir, "comickinfo_custom.xml");
String t = dir.getName().replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
String g = tag.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
String xml = "<?xml version='1.0' encoding='UTF-8' ?>\n" +
"<ComicInfo xmlns:xsd=\"http://w3.org\" xmlns:xsi=\"http://w3.org\">\n" +
"  <Title>" + t + "</Title>\n  <Genre>" + g + "</Genre>\n" +
"  <ty:PublishingStatusTachiyomi xmlns:ty=\"http://w3.org\">Completed</ty:PublishingStatusTachiyomi>\n" +
"  <mh:SourceMihon xmlns:mh=\"http://w3.org\">Local</mh:SourceMihon>\n</ComicInfo>\n";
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
int reqW = 160, reqH = 240, inSample = 1;
if (o.outHeight > reqH || o.outWidth > reqW) {
int hh = o.outHeight / 2, hw = o.outWidth / 2;
while ((hh / inSample) >= reqH && (hw / inSample) >= reqW) inSample *= 2;
}
o.inJustDecodeBounds = false; o.inSampleSize = inSample;
Bitmap bmp = BitmapFactory.decodeFile(orig.getAbsolutePath(), o);
if (bmp == null) return null;
FileOutputStream fos = new FileOutputStream(out);
bmp.compress(Bitmap.CompressFormat.JPEG, 70, fos);
fos.close(); bmp.recycle();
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

private List<String> parseTags(File xml) throws Exception {
List<String> tags = new ArrayList<>();
XmlPullParser p = XmlPullParserFactory.newInstance().newPullParser();
FileInputStream fis = new FileInputStream(xml);
p.setInput(fis, "UTF-8");
int ev = p.getEventType(); boolean inG = false;
while (ev != XmlPullParser.END_DOCUMENT) {
if (ev == XmlPullParser.START_TAG && "Genre".equalsIgnoreCase(p.getName())) inG = true;
else if (ev == XmlPullParser.TEXT && inG) {
String txt = p.getText();
if (txt != null) for (String part : txt.split(",")) {
String t = part.trim();
if (!t.isEmpty()) tags.add(t);
}
} else if (ev == XmlPullParser.END_TAG && "Genre".equalsIgnoreCase(p.getName())) inG = false;
ev = p.next();
}
fis.close();
if (tags.isEmpty()) tags.add("unknown");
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
for (File f : files) if (f.isDirectory()) {
File sc = findFirstImg(f);
if (sc != null) return sc;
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
return null;
}

private boolean isImg(String n) {
String l = n.toLowerCase();
for (String e : IMG_EXTS) if (l.endsWith(e)) return true;
return false;
}

@JavascriptInterface public void openGallery(String path, String title) {
Intent i = new Intent(MainActivity.this, GalleryActivity.class);
i.putExtra("path", path); i.putExtra("title", title);
startActivity(i); overridePendingTransition(0, 0);
}

@JavascriptInterface public void copyPath(String path) {
ClipboardManager cm = (ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
cm.setPrimaryClip(ClipData.newPlainText("path", path));
Vibrator v = (Vibrator)getSystemService(Context.VIBRATOR_SERVICE);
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
