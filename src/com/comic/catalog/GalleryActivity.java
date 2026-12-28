package com.comic.catalog;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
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
import android.util.Base64;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import java.io.FileOutputStream;
import java.util.LinkedList;
import java.util.Queue;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public class GalleryActivity extends Activity {
    private static final String[] IMG_EXTS = {".jpg", ".jpeg", ".png", ".webp", ".gif", ".bmp", ".avif"};
    private static class PageItem {
        File file;
        String entryName;
        String sortKey;
        PageItem(File f, String e, String k) { file = f; entryName = e; sortKey = k; }
    }
    private List<PageItem> pages = new ArrayList<>();
    private ZipFile cbzZip = null;
    private LruCache<String, Bitmap> memCache;
    private ExecutorService pool = Executors.newFixedThreadPool(3);
    private Handler uiHandler = new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private GridView gridView;
    private GridAdapter gridAdapter;
    private ZoomLayout zoomBox;
    private ListView readerList;
    private ReaderAdapter readerAdapter;
    private LinearLayout headerBar;
    private TextView titleView, counterView;
    private Spinner colsSpinner;
    private SunView sunBtn;
    private boolean isReaderMode = false, maxBright = false, headerHidden = false;
    private String folderTitle = "";
    private int screenW, screenH, numCols = 3;
    private float swipeStartX = 0f, swipeStartY = 0f;
    private WebView[] avifWebs = new WebView[3];
    private boolean[] avifReady = new boolean[3];
    private boolean[] avifBusy = new boolean[3];
    private AvifTask[] curAvifTasks = new AvifTask[3];
    private static class AvifTask {
        PageItem item; int tw; ImageView iv; boolean fw; String key;
        AvifTask(PageItem i, int t, ImageView v, boolean f, String k) { item=i; tw=t; iv=v; fw=f; key=k; }
    }
    private LinkedList<AvifTask> avifQueue = new LinkedList<>();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        updateScreenMetrics();
        numCols = getSharedPreferences("ComicPrefs", MODE_PRIVATE).getInt("gal_cols", 3);
        int maxMem = (int) (Runtime.getRuntime().maxMemory() / 1024);
        memCache = new LruCache<String, Bitmap>(Math.min(maxMem / 4, 65536)) {
            @Override
            protected int sizeOf(String k, Bitmap bmp) { return bmp.getByteCount() / 1024; }
        };
        String path = getIntent().getStringExtra("path");
        folderTitle = getIntent().getStringExtra("title");
        if (folderTitle == null) folderTitle = "";
        if (path != null) {
            File target = new File(path);
            if (target.isFile() && target.getName().toLowerCase().endsWith(".cbz")) loadCbz(target);
            else loadFiles(target, false);
        }
        Collections.sort(pages, new Comparator<PageItem>() {
            public int compare(PageItem a, PageItem b) { return a.sortKey.compareToIgnoreCase(b.sortKey); }
        });
        buildUI();
    }

    private void updateScreenMetrics() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        screenW = dm.widthPixels;
        screenH = dm.heightPixels;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        updateScreenMetrics();
        if (gridAdapter != null) {
            gridAdapter.updateCellSize();
            gridAdapter.notifyDataSetChanged();
        }
        if (zoomBox != null) zoomBox.resetZoom();
        if (readerAdapter != null) readerAdapter.notifyDataSetChanged();
    }

    private void loadCbz(File cbz) {
        try {
            cbzZip = new ZipFile(cbz);
            Enumeration<? extends ZipEntry> en = cbzZip.entries();
            while (en.hasMoreElements()) {
                ZipEntry ze = en.nextElement();
                if (!ze.isDirectory() && isImg(ze.getName())) {
                    String n = ze.getName();
                    String base = n.contains("/") ? n.substring(n.lastIndexOf('/') + 1) : n;
                    pages.add(new PageItem(cbz, n, base));
                }
            }
        } catch (Exception ignored) {}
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
            else if (f.isFile() && isImg(f.getName())) pages.add(new PageItem(f, null, f.getName()));
        }
        if (pages.isEmpty() && !rec) for (File s : subs) loadFiles(s, true);
    }

    private boolean isImg(String n) {
        String l = n.toLowerCase();
        for (String e : IMG_EXTS) if (l.endsWith(e)) return true;
        return false;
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

    private void setHeaderVisible(boolean vis) {
        if (vis && headerHidden) {
            headerHidden = false;
            headerBar.animate().translationY(0).setDuration(180).start();
        } else if (!vis && !headerHidden) {
            headerHidden = true;
            headerBar.animate().translationY(-headerBar.getHeight()).setDuration(180).start();
        }
    }

    private void toggleBrightness() {
        maxBright = !maxBright;
        WindowManager.LayoutParams lp = getWindow().getAttributes();
        lp.screenBrightness = maxBright ? 1.0f : -1.0f;
        getWindow().setAttributes(lp);
        if (sunBtn != null) sunBtn.invalidate();
    }

    private void buildUI() {
        root = new FrameLayout(this);
        root.setBackground(createPatternBg());
        int pad = dp(8), hh = dp(46);

        gridView = new GridView(this);
        gridView.setNumColumns(numCols);
        gridView.setHorizontalSpacing(dp(1));
        gridView.setVerticalSpacing(dp(1));
        gridView.setPadding(dp(1), hh, dp(1), dp(2));
        gridView.setClipToPadding(false);
        gridView.setBackgroundColor(Color.TRANSPARENT);
        gridView.setCacheColorHint(Color.TRANSPARENT);
        gridView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        gridAdapter = new GridAdapter();
        gridView.setAdapter(gridAdapter);
        gridView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> p, View v, int pos, long id) { openReaderAt(pos); }
        });
        attachScrollHide(gridView);
        gridView.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(AbsListView v, int s) { resetGridChildren(); }
            @Override public void onScroll(AbsListView v, int f, int vis, int tot) {}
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
        readerAdapter = new ReaderAdapter();
        readerList.setAdapter(readerAdapter);
        readerList.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView v, int s) {}
            @Override
            public void onScroll(AbsListView v, int f, int vis, int tot) {
                if (isReaderMode && tot > 0) counterView.setText((f + 1) + " / " + tot);
            }
        });
        attachScrollHide(readerList);
        zoomBox.addView(readerList, new FrameLayout.LayoutParams(-1, -1));
        root.addView(zoomBox, new FrameLayout.LayoutParams(-1, -1));

        headerBar = new LinearLayout(this);
        headerBar.setOrientation(LinearLayout.HORIZONTAL);
        headerBar.setGravity(Gravity.CENTER_VERTICAL);
        headerBar.setBackgroundColor(0xEB121212);
        headerBar.setPadding(pad, 0, pad, 0);

        TextView backBtn = new TextView(this);
        backBtn.setText("←");
        backBtn.setTextColor(Color.WHITE);
        backBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        backBtn.setPadding(dp(8), dp(6), dp(12), dp(6));
        backBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { handleBackAction(); }
        });
        headerBar.addView(backBtn);

        titleView = new TextView(this);
        titleView.setText(folderTitle);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        titleView.setSingleLine(true);
        headerBar.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));

        final TextView colsBtn = new TextView(this);
        colsBtn.setText(numCols + " ▾");
        colsBtn.setTextColor(0xFFDDDDDD);
        colsBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        colsBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(0xFF1E1E1E);
        cbg.setCornerRadius(dp(4));
        cbg.setStroke(1, 0xFF444444);
        colsBtn.setBackground(cbg);
        colsBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final android.widget.PopupWindow pw = new android.widget.PopupWindow(GalleryActivity.this);
                LinearLayout box = new LinearLayout(GalleryActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                GradientDrawable pbg = new GradientDrawable();
                pbg.setColor(0xFF1E1E1E);
                pbg.setCornerRadius(dp(6));
                pbg.setStroke(1, 0xFF444444);
                box.setBackground(pbg);
                for (int c = 3; c <= 6; c++) {
                    final int val = c;
                    TextView item = new TextView(GalleryActivity.this);
                    item.setText(val + " в ряд");
                    item.setTextColor(val == numCols ? 0xFFBB86FC : Color.WHITE);
                    item.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    item.setPadding(dp(14), dp(9), dp(14), dp(9));
                    item.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View iv) {
                            pw.dismiss();
                            if (val != numCols) {
                                numCols = val;
                                colsBtn.setText(numCols + " ▾");
                                getSharedPreferences("ComicPrefs", MODE_PRIVATE).edit().putInt("gal_cols", numCols).apply();
                                gridView.setNumColumns(numCols);
                                gridAdapter.updateCellSize();
                                gridAdapter.notifyDataSetChanged();
                            }
                        }
                    });
                    box.addView(item);
                }
                pw.setContentView(box);
                pw.setWidth(ViewGroup.LayoutParams.WRAP_CONTENT);
                pw.setHeight(ViewGroup.LayoutParams.WRAP_CONTENT);
                pw.setOutsideTouchable(true);
                pw.setFocusable(true);
                pw.showAsDropDown(colsBtn, 0, dp(4));
            }
        });
        colsBtn.setTag("colsBtn");
        headerBar.addView(colsBtn, new LinearLayout.LayoutParams(-2, -2));

        sunBtn = new SunView(this);
        sunBtn.setVisibility(View.GONE);
        sunBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggleBrightness(); }
        });
        headerBar.addView(sunBtn, new LinearLayout.LayoutParams(dp(34), dp(34)));

        counterView = new TextView(this);
        counterView.setText(String.valueOf(pages.size()));
        counterView.setTextColor(0xFFBBBBBB);
        counterView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        counterView.setPadding(dp(6), 0, dp(4), 0);
        headerBar.addView(counterView);

        root.addView(headerBar, new FrameLayout.LayoutParams(-1, hh));
        initAvifDecoder();
        setContentView(root);
    }

    private void initAvifDecoder() {
        String html = "<html><body><img id='im'/><canvas id='cv'></canvas><script>" +
                "function dec(u,tw,q){var i=document.getElementById('im');i.onload=function(){" +
                "var sc=Math.min(1,tw/i.naturalWidth),w=Math.max(1,Math.round(i.naturalWidth*sc)),h=Math.max(1,Math.round(i.naturalHeight*sc));" +
                "var c=document.getElementById('cv');c.width=w;c.height=h;c.getContext('2d').drawImage(i,0,0,w,h);" +
                "AvifBridge.onDecoded(c.toDataURL('image/jpeg',q));};i.onerror=function(){AvifBridge.onDecoded('');};i.src=u;}" +
                "</script></body></html>";
        for (int idx = 0; idx < 3; idx++) {
            final int slot = idx;
            WebView wv = new WebView(this);
            wv.getSettings().setJavaScriptEnabled(true);
            wv.getSettings().setAllowFileAccess(true);
            wv.getSettings().setAllowFileAccessFromFileURLs(true);
            wv.getSettings().setAllowUniversalAccessFromFileURLs(true);
            wv.addJavascriptInterface(new Object() {
                @JavascriptInterface
                public void onDecoded(final String b64) {
                    uiHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            final AvifTask t = curAvifTasks[slot];
                            curAvifTasks[slot] = null;
                            avifBusy[slot] = false;
                            if (t != null && b64 != null && b64.contains(",")) {
                                pool.execute(new Runnable() {
                                    @Override
                                    public void run() {
                                        try {
                                            final byte[] raw = Base64.decode(b64.substring(b64.indexOf(",") + 1), Base64.DEFAULT);
                                            if (!t.fw) {
                                                File cacheDir = new File(getCacheDir(), "avif_t");
                                                if (!cacheDir.exists()) cacheDir.mkdirs();
                                                File out = new File(cacheDir, Math.abs(t.key.hashCode()) + ".jpg");
                                                FileOutputStream fos = new FileOutputStream(out);
                                                fos.write(raw);
                                                fos.close();
                                            }
                                            BitmapFactory.Options o = new BitmapFactory.Options();
                                            o.inPreferredConfig = Bitmap.Config.RGB_565;
                                            final Bitmap bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
                                            if (bmp != null) {
                                                memCache.put(t.key, bmp);
                                                uiHandler.post(new Runnable() {
                                                    @Override
                                                    public void run() { if (t.key.equals(t.iv.getTag())) applyBitmap(t.iv, bmp, t.fw); }
                                                });
                                            }
                                        } catch (Exception ignored) {}
                                    }
                                });
                            }
                            pumpSlot(slot);
                        }
                    });
                }
            }, "AvifBridge");
            wv.setWebViewClient(new WebViewClient() {
                @Override
                public void onPageFinished(WebView view, String url) {
                    avifReady[slot] = true;
                    pumpSlot(slot);
                }
            });
            wv.loadDataWithBaseURL("file:///", html, "text/html", "UTF-8", null);
            avifWebs[slot] = wv;
            root.addView(wv, new FrameLayout.LayoutParams(1, 1));
        }
    }

    private void pumpAllAvif() {
        for (int i = 0; i < 3; i++) pumpSlot(i);
    }

    private void pumpSlot(final int slot) {
        if (!avifReady[slot] || avifBusy[slot]) return;
        AvifTask t = null;
        while (!avifQueue.isEmpty()) {
            AvifTask cand = avifQueue.pollLast();
            if (cand != null && cand.key.equals(cand.iv.getTag())) { t = cand; break; }
        }
        if (t == null) return;
        Bitmap cached = memCache.get(t.key);
        if (cached != null) {
            applyBitmap(t.iv, cached, t.fw);
            pumpSlot(slot);
            return;
        }
        avifBusy[slot] = true;
        curAvifTasks[slot] = t;
        final AvifTask task = t;
        pool.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    String uri = "";
                    if (task.item.entryName != null && cbzZip != null) {
                        File tmpDir = new File(getCacheDir(), "avif_tmp");
                        if (!tmpDir.exists()) tmpDir.mkdirs();
                        File out = new File(tmpDir, Math.abs(task.item.entryName.hashCode()) + ".avif");
                        if (!out.exists()) {
                            ZipEntry ze = cbzZip.getEntry(task.item.entryName);
                            if (ze != null) {
                                InputStream is = cbzZip.getInputStream(ze);
                                FileOutputStream fos = new FileOutputStream(out);
                                byte[] buf = new byte[8192]; int r;
                                while ((r = is.read(buf)) != -1) fos.write(buf, 0, r);
                                fos.close(); is.close();
                            }
                        }
                        uri = "file://" + out.getAbsolutePath();
                    } else {
                        uri = "file://" + task.item.file.getAbsolutePath();
                    }
                    final String fUri = uri.replace("'", "\'");
                    final String q = task.fw ? "0.85" : "0.65";
                    uiHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if (avifWebs[slot] != null) avifWebs[slot].evaluateJavascript("dec('" + fUri + "'," + task.tw + "," + q + ")", null);
                        }
                    });
                } catch (Exception e) {
                    uiHandler.post(new Runnable() {
                        @Override
                        public void run() { avifBusy[slot] = false; pumpSlot(slot); }
                    });
                }
            }
        });
    }

    private void attachScrollHide(View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            float lastY = 0f;
            @Override
            public boolean onTouch(View view, MotionEvent ev) {
                if (ev.getPointerCount() > 1) return false;
                int act = ev.getActionMasked();
                if (act == MotionEvent.ACTION_DOWN) lastY = ev.getY();
                else if (act == MotionEvent.ACTION_MOVE) {
                    float dy = ev.getY() - lastY;
                    if (dy < -dp(12)) setHeaderVisible(false);
                    else if (dy > dp(12)) setHeaderVisible(true);
                    lastY = ev.getY();
                }
                return false;
            }
        });
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getPointerCount() == 1) {
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) {
                swipeStartX = ev.getX();
                swipeStartY = ev.getY();
            } else if (act == MotionEvent.ACTION_UP) {
                float dx = ev.getX() - swipeStartX;
                float dy = Math.abs(ev.getY() - swipeStartY);
                if (dx > dp(85) && dy < dp(45)) {
                    if (!isReaderMode || !zoomBox.isZoomed()) {
                        handleBackAction();
                        return true;
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void resetGridChildren() {
        if (gridView == null) return;
        for (int i = 0; i < gridView.getChildCount(); i++) {
            View ch = gridView.getChildAt(i);
            ch.animate().cancel();
            ch.setScaleX(1f);
            ch.setScaleY(1f);
            if(ch instanceof FrameLayout && ((FrameLayout)ch).getChildCount()>0 && ((FrameLayout)ch).getChildAt(0) instanceof ImageView) ((ImageView)((FrameLayout)ch).getChildAt(0)).clearColorFilter();
        }
    }

    private void openReaderAt(int pos) {
        resetGridChildren();
        isReaderMode = true;
        zoomBox.resetZoom();
        gridView.setVisibility(View.GONE);
        headerBar.findViewWithTag("colsBtn").setVisibility(View.GONE);
        sunBtn.setVisibility(View.VISIBLE);
        zoomBox.setVisibility(View.VISIBLE);
        setHeaderVisible(true);
        readerList.setSelection(pos);
        counterView.setText((pos + 1) + " / " + pages.size());
    }

    private void handleBackAction() {
        if (isReaderMode) {
            isReaderMode = false;
            if (maxBright) toggleBrightness();
            zoomBox.resetZoom();
            zoomBox.setVisibility(View.GONE);
            sunBtn.setVisibility(View.GONE);
            headerBar.findViewWithTag("colsBtn").setVisibility(View.VISIBLE);
            gridView.setVisibility(View.VISIBLE);
            setHeaderVisible(true);
            counterView.setText(String.valueOf(pages.size()));
        } else {
            finish();
            overridePendingTransition(0, 0);
        }
    }

    @Override public void onBackPressed() { handleBackAction(); }

    @Override
    protected void onDestroy() {
        avifQueue.clear();
        for (int i = 0; i < 3; i++) {
            if (avifWebs[i] != null) { avifWebs[i].destroy(); avifWebs[i] = null; }
        }
        pool.shutdownNow();
        memCache.evictAll();
        if (cbzZip != null) try { cbzZip.close(); } catch (Exception ignored) {}
        super.onDestroy();
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private void loadBitmapAsync(final PageItem item, final int tw, final ImageView iv, final boolean fw) {
        final String key = (item.entryName != null ? item.entryName : item.file.getAbsolutePath()) + "_" + tw;
        iv.setTag(key);
        Bitmap c = memCache.get(key);
        if (c != null) { applyBitmap(iv, c, fw); return; }
        iv.setImageDrawable(null);
        if (item.sortKey.toLowerCase().endsWith(".avif")) {
            File cacheDir = new File(getCacheDir(), "avif_t");
            final File diskThumb = new File(cacheDir, Math.abs(key.hashCode()) + ".jpg");
            if (!fw && diskThumb.exists() && diskThumb.length() > 0) {
                pool.execute(new Runnable() {
                    @Override
                    public void run() {
                        if (!key.equals(iv.getTag())) return;
                        final Bitmap b = BitmapFactory.decodeFile(diskThumb.getAbsolutePath());
                        if (b != null) {
                            memCache.put(key, b);
                            uiHandler.post(new Runnable() {
                                @Override
                                public void run() { if (key.equals(iv.getTag())) applyBitmap(iv, b, false); }
                            });
                        }
                    }
                });
                return;
            }
            avifQueue.addLast(new AvifTask(item, tw, iv, fw, key));
            pumpAllAvif();
            return;
        }
        pool.execute(new Runnable() {
            @Override
            public void run() {
                if (!key.equals(iv.getTag())) return;
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    if (item.entryName != null && cbzZip != null) {
                        ZipEntry ze = cbzZip.getEntry(item.entryName);
                        if (ze == null) return;
                        InputStream is1 = cbzZip.getInputStream(ze);
                        BitmapFactory.decodeStream(is1, null, o);
                        is1.close();
                    } else {
                        BitmapFactory.decodeFile(item.file.getAbsolutePath(), o);
                    }
                    if (o.outWidth <= 0 || o.outHeight <= 0) return;
                    int s = 1;
                    while ((o.outWidth / s) > tw * 1.4) s *= 2;
                    boolean isAvif = item.sortKey.toLowerCase().endsWith(".avif");
                    o.inJustDecodeBounds = false;
                    o.inSampleSize = s;
                    o.inPreferredConfig = isAvif ? Bitmap.Config.ARGB_8888 : Bitmap.Config.RGB_565;
                    Bitmap tmp = null;
                    if (item.entryName != null && cbzZip != null) {
                        ZipEntry ze = cbzZip.getEntry(item.entryName);
                        InputStream is2 = cbzZip.getInputStream(ze);
                        tmp = BitmapFactory.decodeStream(is2, null, o);
                        is2.close();
                    } else {
                        tmp = BitmapFactory.decodeFile(item.file.getAbsolutePath(), o);
                    }
                    if (tmp == null && s > 1) {
                        o.inSampleSize = 1;
                        if (item.entryName != null && cbzZip != null) {
                            ZipEntry ze = cbzZip.getEntry(item.entryName);
                            InputStream is3 = cbzZip.getInputStream(ze);
                            tmp = BitmapFactory.decodeStream(is3, null, o);
                            is3.close();
                        } else {
                            tmp = BitmapFactory.decodeFile(item.file.getAbsolutePath(), o);
                        }
                    }
                    final Bitmap bmp = tmp;
                    if (bmp != null) {
                        memCache.put(key, bmp);
                        uiHandler.post(new Runnable() {
                            @Override
                            public void run() { if (key.equals(iv.getTag())) applyBitmap(iv, bmp, fw); }
                        });
                    }
                } catch (Exception ignored) {}
            }
        });
    }

    private void applyBitmap(ImageView iv, Bitmap bmp, boolean fw) {
        if (fw) {
            int h = (int) ((float) screenW * bmp.getHeight() / bmp.getWidth());
            ViewGroup.LayoutParams lp = iv.getLayoutParams();
            if (lp != null && (lp.width != screenW || lp.height != h)) {
                lp.width = screenW;
                lp.height = h;
                iv.setLayoutParams(lp);
            }
        }
        iv.setImageBitmap(bmp);
    }
    private class GridAdapter extends BaseAdapter {
        private int cw, ch;
        GridAdapter() { updateCellSize(); }
        void updateCellSize() {
            cw = Math.max(1, (screenW - dp(numCols + 1)) / numCols);
            ch = (int) (cw * 1.45f);
        }
        @Override public int getCount() { return pages.size(); }
        @Override public Object getItem(int i) { return pages.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override
        public View getView(int pos, View cv, ViewGroup p) {
            final FrameLayout cell;
            ImageView iv;
            TextView num;
            if (cv == null) {
                cell = new FrameLayout(GalleryActivity.this);
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0x66181818);
                bg.setCornerRadius(dp(4));
                bg.setStroke(1, 0x22FFFFFF);
                cell.setBackground(bg);
                cell.setClipToOutline(true);
                iv = new ImageView(GalleryActivity.this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                cell.addView(iv, new FrameLayout.LayoutParams(-1, -1));
                num = new TextView(GalleryActivity.this);
                num.setBackgroundColor(0xB8000000);
                num.setTextColor(0xFFCCCCCC);
                num.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                num.setPadding(dp(4), dp(1), dp(4), dp(1));
                FrameLayout.LayoutParams nlp = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.END);
                nlp.setMargins(0, 0, dp(2), dp(2));
                cell.addView(num, nlp);
                final ImageView fIv = iv;
                cell.setOnTouchListener(new View.OnTouchListener() {
                    @Override
                    public boolean onTouch(View v, MotionEvent e) {
                        int a = e.getActionMasked();
                        if (a == MotionEvent.ACTION_DOWN) {
                            v.animate().scaleX(0.92f).scaleY(0.92f).setDuration(120).start();
                            fIv.setColorFilter(0x40000000);
                        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
                            v.animate().scaleX(1f).scaleY(1f).setDuration(120).start();
                            fIv.clearColorFilter();
                        }
                        return false;
                    }
                });
            } else {
                cell = (FrameLayout) cv;
                iv = (ImageView) cell.getChildAt(0);
                num = (TextView) cell.getChildAt(1);
            }
            cell.animate().cancel();
            cell.setScaleX(1f);
            cell.setScaleY(1f);
            iv.clearColorFilter();
            ViewGroup.LayoutParams lp = cell.getLayoutParams();
            if (lp == null) cell.setLayoutParams(new AbsListView.LayoutParams(cw, ch));
            else if (lp.width != cw || lp.height != ch) { lp.width = cw; lp.height = ch; cell.setLayoutParams(lp); }
            num.setText(String.valueOf(pos + 1));
            loadBitmapAsync(pages.get(pos), cw, iv, false);
            return cell;
        }
    }

    private class ReaderAdapter extends BaseAdapter {
        @Override public int getCount() { return pages.size(); }
        @Override public Object getItem(int i) { return pages.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override
        public View getView(int pos, View cv, ViewGroup p) {
            ImageView iv;
            if (cv == null) {
                iv = new ImageView(GalleryActivity.this);
                iv.setScaleType(ImageView.ScaleType.FIT_XY);
                iv.setBackgroundColor(Color.TRANSPARENT);
                iv.setLayoutParams(new AbsListView.LayoutParams(screenW, (int) (screenW * 1.4f)));
            } else {
                iv = (ImageView) cv;
                ViewGroup.LayoutParams lp = iv.getLayoutParams();
                if (lp != null && lp.width != screenW) { lp.width = screenW; lp.height = (int) (screenW * 1.4f); iv.setLayoutParams(lp); }
            }
            loadBitmapAsync(pages.get(pos), screenW, iv, true);
            return iv;
        }
    }

    private class SunView extends View {
        private Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        SunView(Context ctx) {
            super(ctx);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
        }
        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), cx = w / 2f, cy = h / 2f, r = Math.min(w, h) * 0.2f;
            paint.setColor(maxBright ? 0xFFFFD54F : 0xFF888888);
            paint.setStrokeWidth(dp(2));
            c.drawCircle(cx, cy, r, paint);
            for (int i = 0; i < 8; i++) {
                double ang = i * Math.PI / 4.0;
                float r1 = r * 1.45f, r2 = r * 1.85f;
                c.drawLine((float) (cx + Math.cos(ang) * r1), (float) (cy + Math.sin(ang) * r1), (float) (cx + Math.cos(ang) * r2), (float) (cy + Math.sin(ang) * r2), paint);
            }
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
                    else {
                        float f = scale / prev;
                        posX = d.getFocusX() - (d.getFocusX() - posX) * f;
                        posY = d.getFocusY() - (d.getFocusY() - posY) * f;
                        clamp();
                    }
                    invalidate();
                    return true;
                }
                @Override public void onScaleEnd(ScaleGestureDetector d) { isScaling = false; }
            });
            gd = new GestureDetector(ctx, new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDoubleTap(MotionEvent e) {
                    if (scale > 1.05f) resetZoom();
                    else {
                        scale = 2.2f;
                        posX = e.getX() * (1f - scale);
                        posY = e.getY() * (1f - scale);
                        clamp();
                        invalidate();
                    }
                    return true;
                }
            });
        }
        public boolean isZoomed() { return scale > 1.05f; }
        public void resetZoom() { scale = 1f; posX = 0f; posY = 0f; invalidate(); }
        private void clamp() {
            float minX = getWidth() * (1f - scale), minY = getHeight() * (1f - scale);
            posX = Math.max(minX, Math.min(0f, posX));
            posY = Math.max(minY, Math.min(0f, posY));
        }
        @Override
        public boolean dispatchTouchEvent(MotionEvent ev) {
            sgd.onTouchEvent(ev);
            gd.onTouchEvent(ev);
            int act = ev.getActionMasked();
            if (act == MotionEvent.ACTION_DOWN) { lastX = ev.getX(); lastY = ev.getY(); }
            else if (act == MotionEvent.ACTION_MOVE && scale > 1.01f && !isScaling && ev.getPointerCount() == 1) {
                posX += ev.getX() - lastX;
                posY += ev.getY() - lastY;
                clamp();
                lastX = ev.getX();
                lastY = ev.getY();
                invalidate();
                return true;
            }
            if (isScaling || ev.getPointerCount() > 1) return true;
            MotionEvent tr = MotionEvent.obtain(ev);
            tr.setLocation((ev.getX() - posX) / scale, (ev.getY() - posY) / scale);
            boolean r = super.dispatchTouchEvent(tr);
            tr.recycle();
            return r;
        }
        @Override
        protected void dispatchDraw(Canvas c) {
            c.save();
            c.translate(posX, posY);
            c.scale(scale, scale);
            super.dispatchDraw(c);
            c.restore();
        }
    }
}
