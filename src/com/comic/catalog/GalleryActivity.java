package com.comic.catalog;
import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class GalleryActivity extends Activity {
private static final String[] IMG_EXTS = {".jpg",".jpeg",".png",".webp",".gif",".bmp"};
private List<File> pages = new ArrayList<>();
private LruCache<String,Bitmap> memCache;
private ExecutorService pool = Executors.newFixedThreadPool(3);
private Handler uiHandler = new Handler(Looper.getMainLooper());
private GridView gridView;
private ZoomLayout zoomBox;
private ListView readerList;
private LinearLayout headerBar;
private TextView titleView, counterView;
private boolean isReaderMode = false;
private String folderTitle = "";
private int screenW, screenH;

@Override protected void onCreate(Bundle b) {
super.onCreate(b);
DisplayMetrics dm = getResources().getDisplayMetrics();
screenW = dm.widthPixels; screenH = dm.heightPixels;
int maxMem = (int)(Runtime.getRuntime().maxMemory() / 1024);
memCache = new LruCache<String,Bitmap>(Math.min(maxMem / 4, 65536)) {
@Override protected int sizeOf(String k, Bitmap bmp) { return bmp.getByteCount() / 1024; }
};
String path = getIntent().getStringExtra("path");
folderTitle = getIntent().getStringExtra("title");
if (folderTitle == null) folderTitle = "";
if (path != null) loadFiles(new File(path), false);
buildUI();
}

private void loadFiles(File dir, boolean rec) {
File[] fs = dir.listFiles();
if (fs == null) return;
Arrays.sort(fs, new Comparator<File>() {
public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
});
List<File> subs = new ArrayList<>();
for (File f : fs) {
if (f.isDirectory()) subs.add(f);
else if (f.isFile() && isImg(f.getName())) pages.add(f);
}
if (pages.isEmpty() && !rec) for (File s : subs) loadFiles(s, true);
}

private boolean isImg(String n) {
String l = n.toLowerCase();
for (String e : IMG_EXTS) if (l.endsWith(e)) return true;
return false;
}

private BitmapDrawable createPatternBg() {
try {
InputStream is = getAssets().open("bkg.webp");
Bitmap raw = BitmapFactory.decodeStream(is);
is.close();
if (raw != null) {
float d = getResources().getDisplayMetrics().density;
int w = Math.max(1, Math.round(raw.getWidth() * d * 0.5f));
int h = Math.max(1, Math.round(raw.getHeight() * d * 0.5f));
Bitmap scaled = Bitmap.createScaledBitmap(raw, w, h, true);
if (scaled != raw) raw.recycle();
BitmapDrawable bd = new BitmapDrawable(getResources(), scaled);
bd.setTileModeXY(Shader.TileMode.REPEAT, Shader.TileMode.REPEAT);
return bd;
}
} catch (Exception ignored) {}
return null;
}
private void buildUI() {
FrameLayout root = new FrameLayout(this);
root.setBackgroundColor(Color.BLACK);
BitmapDrawable pat = createPatternBg();
if (pat != null) root.setBackground(pat);
int pad = dp(8), hh = dp(46);
gridView = new GridView(this);
gridView.setNumColumns(3);
gridView.setHorizontalSpacing(dp(2));
gridView.setVerticalSpacing(dp(2));
gridView.setPadding(0, hh, 0, 0);
gridView.setClipToPadding(false);
gridView.setBackgroundColor(Color.TRANSPARENT);
gridView.setCacheColorHint(Color.TRANSPARENT);
gridView.setSelector(new ColorDrawable(Color.TRANSPARENT));
gridView.setAdapter(new GridAdapter());
gridView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
@Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) { openReaderAt(pos); }
});
root.addView(gridView, new FrameLayout.LayoutParams(-1, -1));
zoomBox = new ZoomLayout(this);
zoomBox.setVisibility(View.GONE);
readerList = new ListView(this);
readerList.setDivider(null);
readerList.setDividerHeight(0);
readerList.setBackgroundColor(Color.TRANSPARENT);
readerList.setCacheColorHint(Color.TRANSPARENT);
readerList.setSelector(new ColorDrawable(Color.TRANSPARENT));
readerList.setAdapter(new ReaderAdapter());
readerList.setOnItemClickListener(new AdapterView.OnItemClickListener() {
@Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
headerBar.setVisibility(headerBar.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
}
});
readerList.setOnScrollListener(new AbsListView.OnScrollListener() {
@Override public void onScrollStateChanged(AbsListView v, int s) {}
@Override public void onScroll(AbsListView v, int f, int vis, int tot) {
if (isReaderMode && tot > 0) counterView.setText((f + 1) + " / " + tot);
}
});
zoomBox.addView(readerList, new FrameLayout.LayoutParams(-1, -1));
root.addView(zoomBox, new FrameLayout.LayoutParams(-1, -1));
headerBar = new LinearLayout(this);
headerBar.setOrientation(LinearLayout.HORIZONTAL);
headerBar.setGravity(Gravity.CENTER_VERTICAL);
headerBar.setBackgroundColor(0xE6121212);
headerBar.setPadding(pad, 0, pad, 0);
TextView backBtn = new TextView(this);
backBtn.setText("←");
backBtn.setTextColor(Color.WHITE);
backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
backBtn.setPadding(dp(10), dp(6), dp(14), dp(6));
backBtn.setOnClickListener(new View.OnClickListener() {
@Override public void onClick(View v) { handleBackAction(); }
});
headerBar.addView(backBtn);
titleView = new TextView(this);
titleView.setText(folderTitle);
titleView.setTextColor(Color.WHITE);
titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
titleView.setSingleLine(true);
headerBar.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
counterView = new TextView(this);
counterView.setText(pages.size() + " стр.");
counterView.setTextColor(0xFFBBBBBB);
counterView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
counterView.setPadding(dp(8), 0, dp(4), 0);
headerBar.addView(counterView);
root.addView(headerBar, new FrameLayout.LayoutParams(-1, hh));
setContentView(root);
}
private void openReaderAt(int pos) {
isReaderMode = true; zoomBox.resetZoom();
gridView.setVisibility(View.GONE); zoomBox.setVisibility(View.VISIBLE);
readerList.setSelection(pos); counterView.setText((pos + 1) + " / " + pages.size());
}
private void handleBackAction() {
if (isReaderMode) {
isReaderMode = false; zoomBox.resetZoom();
zoomBox.setVisibility(View.GONE); gridView.setVisibility(View.VISIBLE);
headerBar.setVisibility(View.VISIBLE); counterView.setText(pages.size() + " стр.");
} else { finish(); overridePendingTransition(0, 0); }
}
@Override public void onBackPressed() { handleBackAction(); }
@Override protected void onDestroy() { pool.shutdownNow(); memCache.evictAll(); super.onDestroy(); }
private int dp(int v) { return (int)(v * getResources().getDisplayMetrics().density); }
private void loadBitmapAsync(final File file, final int tw, final ImageView iv, final boolean fw) {
final String key = file.getAbsolutePath() + "_" + tw;
iv.setTag(key);
Bitmap c = memCache.get(key);
if (c != null) { applyBitmap(iv, c, fw); return; }
iv.setImageDrawable(null);
pool.execute(new Runnable() {
@Override public void run() {
if (!key.equals(iv.getTag())) return;
BitmapFactory.Options o = new BitmapFactory.Options();
o.inJustDecodeBounds = true;
BitmapFactory.decodeFile(file.getAbsolutePath(), o);
if (o.outWidth <= 0 || o.outHeight <= 0) return;
int s = 1;
while ((o.outWidth / s) > tw * 1.4) s *= 2;
o.inJustDecodeBounds = false; o.inSampleSize = s; o.inPreferredConfig = Bitmap.Config.RGB_565;
final Bitmap bmp = BitmapFactory.decodeFile(file.getAbsolutePath(), o);
if (bmp != null) {
memCache.put(key, bmp);
uiHandler.post(new Runnable() {
@Override public void run() { if (key.equals(iv.getTag())) applyBitmap(iv, bmp, fw); }
});
}
}
});
}
private void applyBitmap(ImageView iv, Bitmap bmp, boolean fw) {
if (fw) {
int h = (int)((float)screenW * bmp.getHeight() / bmp.getWidth());
ViewGroup.LayoutParams lp = iv.getLayoutParams();
if (lp != null && lp.height != h) { lp.width = screenW; lp.height = h; iv.setLayoutParams(lp); }
}
iv.setImageBitmap(bmp);
}
private class GridAdapter extends BaseAdapter {
private int cw = screenW / 3, ch = (int)(cw * 1.45f);
@Override public int getCount() { return pages.size(); }
@Override public Object getItem(int i) { return pages.get(i); }
@Override public long getItemId(int i) { return i; }
@Override public View getView(int pos, View cv, ViewGroup p) {
FrameLayout cell; ImageView iv; TextView num;
if (cv == null) {
cell = new FrameLayout(GalleryActivity.this);
cell.setLayoutParams(new AbsListView.LayoutParams(cw, ch));
cell.setBackgroundColor(0x55161616);
iv = new ImageView(GalleryActivity.this);
iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
num = new TextView(GalleryActivity.this);
num.setBackgroundColor(0xB8000000); num.setTextColor(0xFFCCCCCC);
num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
num.setPadding(dp(4), dp(1), dp(4), dp(1));
FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
nlp.setMargins(0, 0, dp(2), dp(2));
cell.addView(num, nlp);
} else { cell = (FrameLayout)cv; iv = (ImageView)cell.getChildAt(0); num = (TextView)cell.getChildAt(1); }
num.setText(String.valueOf(pos + 1));
loadBitmapAsync(pages.get(pos), cw, iv, false);
return cell;
}
}
private class ReaderAdapter extends BaseAdapter {
@Override public int getCount() { return pages.size(); }
@Override public Object getItem(int i) { return pages.get(i); }
@Override public long getItemId(int i) { return i; }
@Override public View getView(int pos, View cv, ViewGroup p) {
ImageView iv;
if (cv == null) {
iv = new ImageView(GalleryActivity.this);
iv.setScaleType(ImageView.ScaleType.FIT_XY);
iv.setBackgroundColor(Color.TRANSPARENT);
iv.setLayoutParams(new AbsListView.LayoutParams(screenW, (int)(screenW * 1.4f)));
} else iv = (ImageView)cv;
loadBitmapAsync(pages.get(pos), screenW, iv, true);
return iv;
}
}
private class ZoomLayout extends FrameLayout {
private float scale = 1f, posX = 0f, posY = 0f, lastX = 0f, lastY = 0f;
private boolean isScaling = false;
private ScaleGestureDetector sgd;
private GestureDetector gd;
public ZoomLayout(Context ctx) {
super(ctx);
sgd = new ScaleGestureDetector(ctx, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
@Override public boolean onScaleBegin(ScaleGestureDetector d) { isScaling = true; return true; }
@Override public boolean onScale(ScaleGestureDetector d) {
float prev = scale;
scale = Math.max(1f, Math.min(3.5f, scale * d.getScaleFactor()));
if (scale == 1f) { posX = 0f; posY = 0f; }
else { float f = scale / prev; posX = d.getFocusX() - (d.getFocusX() - posX) * f; posY = d.getFocusY() - (d.getFocusY() - posY) * f; clamp(); }
invalidate(); return true;
}
@Override public void onScaleEnd(ScaleGestureDetector d) { isScaling = false; }
});
gd = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
@Override public boolean onDoubleTap(MotionEvent e) {
if (scale > 1.05f) resetZoom();
else { scale = 2.2f; posX = e.getX() * (1f - scale); posY = e.getY() * (1f - scale); clamp(); invalidate(); }
return true;
}
});
}
public void resetZoom() { scale = 1f; posX = 0f; posY = 0f; invalidate(); }
private void clamp() {
float minX = getWidth() * (1f - scale), minY = getHeight() * (1f - scale);
posX = Math.max(minX, Math.min(0f, posX));
posY = Math.max(minY, Math.min(0f, posY));
}
@Override public boolean dispatchTouchEvent(MotionEvent ev) {
sgd.onTouchEvent(ev); gd.onTouchEvent(ev);
int act = ev.getActionMasked();
if (act == MotionEvent.ACTION_DOWN) { lastX = ev.getX(); lastY = ev.getY(); }
else if (act == MotionEvent.ACTION_MOVE && scale > 1.01f && !isScaling && ev.getPointerCount() == 1) {
posX += ev.getX() - lastX; posY += ev.getY() - lastY; clamp();
lastX = ev.getX(); lastY = ev.getY(); invalidate(); return true;
}
if (isScaling || ev.getPointerCount() > 1) return true;
MotionEvent tr = MotionEvent.obtain(ev);
tr.setLocation((ev.getX() - posX) / scale, (ev.getY() - posY) / scale);
boolean r = super.dispatchTouchEvent(tr);
tr.recycle(); return r;
}
@Override protected void dispatchDraw(Canvas c) {
c.save(); c.translate(posX, posY); c.scale(scale, scale); super.dispatchDraw(c); c.restore();
}
}
}
