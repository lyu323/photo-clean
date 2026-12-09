package net.lyu323.photoclean;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 相册清理 v1.2.0。
 * 首页 = 像系统相册一样的时间线照片墙；点开 = 全屏缩放预览。
 * 清理能力退到后续 Tab。隐私与不误删红线不变：
 * 零联网、零落盘、默认零勾选、★锁定、二次确认、系统回收站。
 */
public class MainActivity extends Activity {

    private static final int REQ_PERM = 1001;
    private static final int REQ_DELETE = 1002;
    private static final int MAX_BATCH = 200;
    private static final int PAGE = 12;
    private static final int PAGE_MAX = 48;
    private static final int DAY_INIT = 8;
    private static final int DAY_STEP = 8;

    private static final int TAB_ALBUM = 0, TAB_OVERVIEW = 1, TAB_EXACT = 2,
            TAB_SIMILAR = 3, TAB_LARGE = 4, TAB_SHOT = 5,
            TAB_STATS = 6, TAB_PENDING = 7;

    private static final String[] TABS = {
            "▦ 相册", "◈ 概览", "≡ 完全相同", "◎ 相似图",
            "▤ 大文件", "🕘 老截图", "◔ 统计", "☑ 待清理"
    };

    private final List<Photo> all = new ArrayList<Photo>();
    private final List<Grouper.Group> gExact = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gSimilar = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gLarge = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gShot = new ArrayList<Grouper.Group>();
    private final Map<String, Integer> expanded = new HashMap<String, Integer>();

    private boolean exactDone = false;
    private boolean similarDone = false;
    private boolean busy = false;
    private int tab = TAB_ALBUM;
    private int threshold = 6;
    private int simScope = 0;
    private int sortMode = 0;
    private int dayShow = DAY_INIT;
    private String keyword = "";
    private String filterDir = "";
    private AtomicBoolean cancelFlag = new AtomicBoolean(false);

    private LinearLayout contentWrap;
    private LinearLayout tools;
    private LinearLayout bottom;
    private TextView stat, stat2, status;
    private TextView lockCount;
    private Chart.Ring topRing;
    private EditText search;
    private Button btnDir, btnSort, btnScope, btnClear, btnCancel, btnDelete;
    private ProgressBar bar;
    private final Button[] tabBtns = new Button[TABS.length];

    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExecutorService pool;
    private Thumbs thumbs;
    private Runnable searchPending;

    private final Viewer.Host viewerHost = new Viewer.Host() {
        public void onChanged() { updateCounts(); }
        public void onClosed() { render(); }
    };

    private static final Comparator<Photo> BEST = new Comparator<Photo>() {
        public int compare(Photo a, Photo b) {
            if (a.dateAdded != b.dateAdded) return Long.compare(b.dateAdded, a.dateAdded);
            return Long.compare(b.size, a.size);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        pool = Executors.newFixedThreadPool(2);
        thumbs = new Thumbs(getContentResolver());
        buildUi();
        ensurePermission();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cancelFlag.set(true);
        if (thumbs != null) thumbs.close();
        if (pool != null) pool.shutdownNow();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.C_BG);
        int l = Ui.dp(this, 14), t = Ui.dp(this, 14),
                r = Ui.dp(this, 14), b = Ui.dp(this, 6);
        root.setPadding(l, t, r, b);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout ht = new LinearLayout(this);
        ht.setOrientation(LinearLayout.VERTICAL);
        ht.addView(Ui.tv(this, "相册清理", 22, Ui.C_TEXT, true));
        TextView sub = Ui.tv(this, "纯本地 · 零联网 · 零上传 · 只进系统回收站",
                11, Ui.C_SUB, false);
        sub.setPadding(0, Ui.dp(this, 2), 0, 0);
        ht.addView(sub);
        head.addView(ht, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        lockCount = Ui.tv(this, "★ 0", 12, Ui.C_LOCK, true);
        head.addView(lockCount);
        root.addView(head);

        LinearLayout statCard = Ui.card(this);
        statCard.setOrientation(LinearLayout.HORIZONTAL);
        statCard.setGravity(Gravity.CENTER_VERTICAL);
        Chart.Ring ring = new Chart.Ring(this);
        statCard.addView(ring, new LinearLayout.LayoutParams(
                Ui.dp(this, 78), Ui.dp(this, 78)));
        LinearLayout st = new LinearLayout(this);
        st.setOrientation(LinearLayout.VERTICAL);
        st.setPadding(Ui.dp(this, 12), 0, 0, 0);
        stat = Ui.tv(this, "尚未扫描", 14, Ui.C_TEXT, true);
        stat2 = Ui.tv(this, "已勾选 0 张", 12, Ui.C_ACCENT, true);
        status = Ui.tv(this, "等待授权", 11, Ui.C_SUB, false);
        status.setPadding(0, Ui.dp(this, 4), 0, 0);
        st.addView(stat);
        st.addView(stat2);
        st.addView(status);
        btnCancel = Ui.chip(this, "■ 取消分析", false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        cancelFlag.set(true);
                        status.setText("已请求取消，正在收尾…");
                    }
                });
        btnCancel.setVisibility(View.GONE);
        st.addView(btnCancel, Ui.lp(this, 6));
        statCard.addView(st, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(statCard, Ui.lp(this, 12));
        topRing = ring;

        bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        root.addView(bar, Ui.lp(this, 8));

        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setBackground(Ui.round(this, Ui.C_CARD, Ui.C_EDGE, 12));
        tools.setPadding(Ui.dp(this, 8), Ui.dp(this, 8),
                Ui.dp(this, 8), Ui.dp(this, 8));
        search = new EditText(this);
        search.setHint("搜文件名（本机内存过滤）");
        search.setTextSize(12);
        search.setTextColor(Ui.C_TEXT);
        search.setHintTextColor(Ui.C_SUB);
        search.setSingleLine(true);
        search.setBackground(Ui.round(this, Ui.C_CARD2, Ui.C_EDGE, 9));
        search.setPadding(Ui.dp(this, 10), Ui.dp(this, 8),
                Ui.dp(this, 10), Ui.dp(this, 8));
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable e) {
                ui.removeCallbacks(searchPending);
                searchPending = new Runnable() {
                    public void run() {
                        keyword = search.getText().toString().trim();
                        dayShow = DAY_INIT;
                        render();
                    }
                };
                ui.postDelayed(searchPending, 250);
            }
        });
        tools.addView(search);
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        btnDir = Ui.chip(this, "📁 全部目录", false,
                new View.OnClickListener() {
                    public void onClick(View v) { dirDialog(); }
                });
        btnSort = Ui.chip(this, "↕ 最新", false,
                new View.OnClickListener() {
                    public void onClick(View v) { sortDialog(); }
                });
        btnScope = Ui.chip(this, "◎ 范围", false,
                new View.OnClickListener() {
                    public void onClick(View v) { scopeDialog(); }
                });
        btnClear = Ui.chip(this, "✕ 清除", false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        keyword = "";
                        search.setText("");
                        filterDir = "";
                        dayShow = DAY_INIT;
                        render();
                    }
                });
        chips.addView(btnDir);
        chips.addView(btnSort);
        chips.addView(btnScope);
        chips.addView(btnClear);
        tools.addView(chips, Ui.lp(this, 6));
        root.addView(tools, Ui.lp(this, 8));

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(Ui.round(this, Ui.C_CARD, Ui.C_EDGE, 12));
        tabs.setPadding(Ui.dp(this, 4), Ui.dp(this, 4),
                Ui.dp(this, 4), Ui.dp(this, 4));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            Button b2 = new Button(this);
            b2.setText(TABS[i]);
            b2.setTextSize(10);
            b2.setAllCaps(false);
            b2.setMinWidth(0);
            b2.setMinHeight(0);
            b2.setPadding(Ui.dp(this, 4), Ui.dp(this, 8),
                    Ui.dp(this, 4), Ui.dp(this, 6));
            b2.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { tab = idx; render(); }
            });
            cell.addView(b2, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            final View ind = new View(this);
            ind.setBackground(Ui.round(this, Ui.C_ACCENT, Ui.C_ACCENT, 2));
            ind.setVisibility(View.GONE);
            cell.addView(ind, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 2)));
            tabs.addView(cell, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            tabBtns[i] = b2;
            b2.setTag(ind);
        }
        hsv.addView(tabs);
        root.addView(hsv, Ui.lp(this, 8));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        contentWrap = new LinearLayout(this);
        contentWrap.setOrientation(LinearLayout.VERTICAL);
        sv.addView(contentWrap, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setBackgroundColor(Ui.C_BG);
        Button bScan = Ui.action(this, "▶ 重新扫描", Ui.C_ACCENT,
                new View.OnClickListener() {
                    public void onClick(View v) { scan(); }
                });
        Button bSim = Ui.action(this, "⚡ 分析相似", Ui.C_ACCENT2,
                new View.OnClickListener() {
                    public void onClick(View v) { computeSimilar(); }
                });
        btnDelete = Ui.action(this, "🗑 回收站 (0)", Ui.C_DANGER,
                new View.OnClickListener() {
                    public void onClick(View v) { confirmDelete(); }
                });
        bottom.addView(bScan, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(bSim, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(btnDelete, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bottom, Ui.lp(this, 10));

        setContentView(root);
        Ui.safeInsets(this, root, bottom, l, t, r, b);
        topRing.set(0f, "0", "待扫描", Ui.C_ACCENT);
        render();
    }

    private String readPerm() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? Manifest.permission.READ_MEDIA_IMAGES
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private void ensurePermission() {
        if (checkSelfPermission(readPerm()) == PackageManager.PERMISSION_GRANTED) {
            scan();
        } else {
            status.setText("需要「照片」读取权限，仅用于本机扫描，不联网");
            requestPermissions(new String[]{readPerm()}, REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] perms, int[] grant) {
        if (request == REQ_PERM && grant.length > 0
                && grant[0] == PackageManager.PERMISSION_GRANTED) {
            scan();
        } else {
            status.setText("未授权，本 App 不会读取任何照片");
        }
    }

    private void scan() {
        if (busy) return;
        busy = true;
        cancelFlag.set(true);
        cancelFlag = new AtomicBoolean(false);
        if (thumbs != null) thumbs.clear();
        status.setText("正在读取相册索引（只读元数据，不解码、不上传）…");
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        btnCancel.setVisibility(View.GONE);
        all.clear();
        gExact.clear();
        gSimilar.clear();
        gLarge.clear();
        gShot.clear();
        expanded.clear();
        exactDone = false;
        similarDone = false;
        keyword = "";
        filterDir = "";
        dayShow = DAY_INIT;
        search.setText("");

        final AtomicBoolean flag = cancelFlag;
        pool.execute(new Runnable() {
            public void run() {
                final List<Photo> r = MediaScanner.scan(MainActivity.this,
                        new MediaScanner.Progress() {
                            public void onProgress(final int d, final int t) {
                                ui.post(new Runnable() {
                                    public void run() {
                                        bar.setProgress(t == 0 ? 0 : d * 100 / t);
                                        status.setText("读取索引 " + d + " / " + t);
                                    }
                                });
                            }
                        });
                ui.post(new Runnable() {
                    public void run() {
                        if (flag.get()) { busy = false; return; }
                        all.addAll(r);
                        computeExact();
                    }
                });
            }
        });
    }

    private void computeExact() {
        status.setText("正在比对内容完全相同的图片（大小分桶 → 逐字节 MD5）…");
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        final ContentResolver cr = getContentResolver();
        pool.execute(new Runnable() {
            public void run() {
                final List<Grouper.Group> r = Grouper.exact(cr, all,
                        new Grouper.Tick() {
                            public void tick(final int d, final int t) {
                                ui.post(new Runnable() {
                                    public void run() {
                                        bar.setProgress(t == 0 ? 100 : d * 100 / t);
                                    }
                                });
                            }
                        });
                ui.post(new Runnable() {
                    public void run() {
                        gExact.clear();
                        gExact.addAll(r);
                        gLarge.clear();
                        gLarge.addAll(Grouper.large(all, 40));
                        gShot.clear();
                        gShot.addAll(Grouper.oldScreenshots(all, 30));
                        exactDone = true;
                        busy = false;
                        bar.setVisibility(View.GONE);
                        btnCancel.setVisibility(View.GONE);
                        status.setText("扫描完成 · 共 " + all.size()
                                + " 张 · 全程在本机，零联网");
                        render();
                    }
                });
            }
        });
    }

    private String scopeName() {
        switch (simScope) {
            case 1: return "全部 " + all.size() + " 张";
            case 2: return "仅大于 1 MB";
            case 3: return "仅截图目录";
            default: return "最近 " + Math.min(1500, all.size()) + " 张";
        }
    }

    private List<Photo> scopeList() {
        List<Photo> src = new ArrayList<Photo>(all);
        if (simScope == 1) return src;
        if (simScope == 0) {
            Collections.sort(src, BEST);
            return new ArrayList<Photo>(src.subList(0, Math.min(1500, src.size())));
        }
        List<Photo> out = new ArrayList<Photo>();
        for (Photo p : src) {
            if (simScope == 2 && p.size > 1048576L) out.add(p);
            if (simScope == 3) {
                String b = p.bucket == null ? "" : p.bucket.toLowerCase();
                if (b.contains("screenshot") || b.contains("截屏")
                        || b.contains("截图")) out.add(p);
            }
        }
        return out;
    }

    private void computeSimilar() {
        if (busy) { Ui.toast(this, "正在处理上一项，稍等一下"); return; }
        if (all.isEmpty()) { Ui.toast(this, "请先扫描相册"); return; }
        busy = true;
        similarDone = false;
        cancelFlag.set(true);
        cancelFlag = new AtomicBoolean(false);
        final AtomicBoolean flag = cancelFlag;
        final List<Photo> scope = scopeList();
        status.setText("感知哈希 · 范围「" + scopeName() + "」· 可随时取消…");
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        btnCancel.setVisibility(View.VISIBLE);
        final ContentResolver cr = getContentResolver();
        final int th = threshold;
        pool.execute(new Runnable() {
            public void run() {
                final List<Grouper.Group> r = Grouper.similar(cr, scope, th,
                        new Grouper.Tick() {
                            public void tick(final int d, final int t) {
                                ui.post(new Runnable() {
                                    public void run() {
                                        bar.setProgress(t == 0 ? 100 : d * 100 / t);
                                        if (!flag.get())
                                            status.setText("感知哈希 " + d + " / " + t);
                                    }
                                });
                            }
                        },
                        new Grouper.Cancel() {
                            public boolean cancelled() { return flag.get(); }
                        });
                ui.post(new Runnable() {
                    public void run() {
                        busy = false;
                        bar.setVisibility(View.GONE);
                        btnCancel.setVisibility(View.GONE);
                        if (flag.get()) {
                            similarDone = false;
                            gSimilar.clear();
                            status.setText("已取消相似分析，未做任何改动");
                        } else {
                            gSimilar.clear();
                            gSimilar.addAll(r);
                            similarDone = true;
                            status.setText("相似分析完成 · " + gSimilar.size()
                                    + " 组 · 范围 " + scopeName());
                        }
                        render();
                    }
                });
            }
        });
    }

    private int selectedCount() {
        int n = 0;
        for (Photo p : all) if (p.selected) n++;
        return n;
    }

    private int lockedCount() {
        int n = 0;
        for (Photo p : all) if (p.locked) n++;
        return n;
    }

    private long totalBytes() {
        long s = 0;
        for (Photo p : all) s += p.size;
        return s;
    }

    private long sumMinusOne(Grouper.Group g) {
        if (g.items.isEmpty()) return 0L;
        List<Photo> l = new ArrayList<Photo>(g.items);
        Collections.sort(l, BEST);
        long s = 0;
        for (int i = 1; i < l.size(); i++) s += l.get(i).size;
        return s;
    }

    private long reclaimable() {
        long s = 0;
        for (Grouper.Group g : gExact) s += sumMinusOne(g);
        for (Grouper.Group g : gSimilar) s += sumMinusOne(g);
        return s;
    }

    private void updateCounts() {
        int sel = selectedCount();
        stat.setText("共 " + all.size() + " 张 · " + Ui.size(totalBytes()));
        stat2.setText("已勾选 " + sel + " 张 ｜ ★ 锁定 " + lockedCount() + " 张");
        lockCount.setText("★ " + lockedCount());
        btnDelete.setText("🗑 回收站 (" + sel + ")");
        btnDelete.setEnabled(sel > 0);
        btnDelete.setAlpha(sel > 0 ? 1f : 0.55f);
        btnDir.setText(filterDir.length() == 0 ? "📁 全部目录"
                : "📁 " + (filterDir.length() > 5
                        ? filterDir.substring(0, 5) + "…" : filterDir));
        btnDir.setBackground(Ui.round(this,
                filterDir.length() == 0 ? Ui.C_CARD2 : Ui.C_SEL,
                filterDir.length() == 0 ? Ui.C_EDGE : Ui.C_ACCENT, 9));
        btnSort.setText(sortMode == 0 ? "↕ 最新"
                : (sortMode == 1 ? "↕ 最大" : "↕ 名称"));
        btnScope.setText("◎ " + scopeName());
        btnClear.setVisibility((keyword.length() > 0 || filterDir.length() > 0)
                ? View.VISIBLE : View.GONE);
    }

    private void render() {
        for (int i = 0; i < tabBtns.length; i++) {
            boolean on = (i == tab);
            tabBtns[i].setBackground(
                    Ui.round(this, on ? Ui.C_SEL : Ui.C_CARD,
                            on ? Ui.C_ACCENT : Ui.C_EDGE, 10));
            tabBtns[i].setTextColor(on ? Ui.C_ACCENT : Ui.C_SUB);
            tabBtns[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            Object o = tabBtns[i].getTag();
            if (o instanceof View) ((View) o).setVisibility(on ? View.VISIBLE : View.GONE);
        }
        boolean showTools = (tab == TAB_ALBUM)
                || (tab >= TAB_EXACT && tab <= TAB_SHOT)
                || (tab == TAB_PENDING);
        tools.setVisibility(showTools ? View.VISIBLE : View.GONE);
        btnScope.setVisibility(tab == TAB_SIMILAR ? View.VISIBLE : View.GONE);
        updateCounts();
        contentWrap.removeAllViews();

        if (topRing != null) {
            long tot = totalBytes();
            float ratio = tot == 0 ? 0f : (float) reclaimable() / (float) tot;
            topRing.set(ratio, Ui.size(reclaimable()), "可释放", Ui.C_ACCENT);
        }

        switch (tab) {
            case TAB_ALBUM: renderAlbum(); break;
            case TAB_OVERVIEW: renderOverview(); break;
            case TAB_EXACT: renderGroups(gExact, "完全相同",
                    "按大小分桶后逐字节校验，只有内容完全一致才成组", exactDone); break;
            case TAB_SIMILAR: renderThreshold(); renderGroups(gSimilar, "相似图",
                    "dHash 感知哈希 + 4 段分桶 · 距离 ≤ " + threshold
                            + " · 范围 " + scopeName(), similarDone); break;
            case TAB_LARGE: renderGroups(gLarge, "大文件",
                    "按体积排序，方便先处理最占空间的；默认不勾选", true); break;
            case TAB_SHOT: renderGroups(gShot, "30 天前截图",
                    "仅按目录名与添加时间筛选，不解码、不默认勾选", true); break;
            case TAB_STATS: renderStats(); break;
            case TAB_PENDING: renderPending(); break;
            default: renderAlbum(); break;
        }
    }

    private boolean visible(Photo p) {
        if (keyword.length() > 0 && !p.name.toLowerCase()
                .contains(keyword.toLowerCase())) return false;
        if (filterDir.length() > 0 && !filterDir.equals(p.bucket)) return false;
        return true;
    }

    /** 首页：像系统相册一样按自然日分组的照片墙。 */
    private void renderAlbum() {
        List<Photo> vis = new ArrayList<Photo>();
        for (Photo p : all) if (visible(p)) vis.add(p);

        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "▦ 相册", 17, Ui.C_TEXT, true));
        TextView t = Ui.tv(this,
                "按添加时间分组 · 点开全屏放大 / 双指缩放 / 左右滑动\n"
                        + "右上角 ✓ 标为待清理 · 长按 ★ 锁定保留 · 全程本机",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        h.addView(t);
        h.addView(Ui.bar(this, all.isEmpty() ? 0f
                : (float) vis.size() / (float) all.size(), Ui.C_ACCENT));
        contentWrap.addView(h, Ui.lp(this, 0));

        if (vis.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "当前筛选下没有图片", 14, Ui.C_WARN, true));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }

        List<Stats.Day> days = Stats.byDay(vis);
        int show = Math.min(dayShow, days.size());
        int shownPhotos = 0;
        List<Photo> flat = new ArrayList<Photo>();
        for (int i = 0; i < show; i++) flat.addAll(days.get(i).items);

        for (int i = 0; i < show; i++) {
            final Stats.Day d = days.get(i);
            LinearLayout dc = Ui.card(this);
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(Ui.tv(this, d.label, 16, Ui.C_TEXT, true),
                    new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(Ui.tv(this, d.items.size() + " 张 · "
                    + Ui.size(d.bytes), 11, Ui.C_SUB, false));
            dc.addView(head);
            int offset = shownPhotos;
            dc.addView(grid(d.items, d.items.size(), "album#" + d.key,
                    true, flat, offset), Ui.lp(this, 10));
            contentWrap.addView(dc, Ui.lp(this, 10));
            shownPhotos += d.items.size();
        }

        LinearLayout more = Ui.card(this);
        more.addView(Ui.tv(this, "已显示最近 " + show + " / " + days.size()
                + " 天 · " + shownPhotos + " 张", 12, Ui.C_SUB, false));
        if (show < days.size()) {
            more.addView(Ui.chip(this, "↓ 加载更早 " + DAY_STEP + " 天", false,
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            dayShow += DAY_STEP;
                            render();
                        }
                    }), Ui.lp(this, 8));
        } else {
            more.addView(Ui.tv(this, "✓ 已经到最早的照片了", 12, Ui.C_ACCENT, true));
        }
        contentWrap.addView(more, Ui.lp(this, 10));
    }

    /** 图形化照片墙 / 列表网格。点图 = 全屏预览；右上小勾 = 快速待清理；长按 = ★ 锁定。 */
    private View grid(final List<Photo> list, final int count, final String key,
                      final boolean wall, final List<Photo> seq, final int base) {
        int cols = wall ? 4 : 3;
        int px = wall ? Ui.dp(this, 78) : Ui.dp(this, 96);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                if (i > 0) row.setPadding(0, Ui.dp(this, 5), 0, 0);
                wrap.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            final Photo p = list.get(i);
            final int idx = base + i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            int gap = Ui.dp(this, 4);
            cp.setMargins(i % cols == 0 ? 0 : gap, 0,
                    i % cols == cols - 1 ? 0 : gap, 0);
            cell.setLayoutParams(cp);

            ImageView iv = new ImageView(this);
            FrameLayout box = Ui.thumbBox(this, px, iv);
            thumbs.attach(p, iv, px);

            final TextView badge = Ui.tv(this,
                    p.locked ? "★" : (p.selected ? "✓" : ""), 10, Ui.C_BG, true);
            badge.setBackground(Ui.round(this,
                    p.locked ? Ui.C_LOCK : Ui.C_ACCENT,
                    p.locked ? Ui.C_LOCK : Ui.C_ACCENT, 8));
            badge.setPadding(Ui.dp(this, 5), Ui.dp(this, 2),
                    Ui.dp(this, 5), Ui.dp(this, 2));
            badge.setVisibility((p.locked || p.selected) ? View.VISIBLE : View.GONE);
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START);
            bp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), 0, 0);
            box.addView(badge, bp);

            final TextView check = Ui.tv(this,
                    p.locked ? "★" : (p.selected ? "✓" : "＋"), 11, Ui.C_BG, true);
            check.setBackground(Ui.round(this,
                    p.locked ? Ui.C_LOCK : (p.selected ? Ui.C_ACCENT : Ui.C_CARD2),
                    p.locked ? Ui.C_LOCK : (p.selected ? Ui.C_ACCENT : Ui.C_EDGE), 8));
            check.setPadding(Ui.dp(this, 7), Ui.dp(this, 3),
                    Ui.dp(this, 7), Ui.dp(this, 3));
            FrameLayout.LayoutParams cp2 = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.END);
            cp2.setMargins(0, Ui.dp(this, 4), Ui.dp(this, 4), 0);
            check.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (p.locked) { Ui.toast(MainActivity.this, "★ 已锁定，先长按解锁"); return; }
                    p.selected = !p.selected;
                    check.setText(p.selected ? "✓" : "＋");
                    check.setBackground(Ui.round(MainActivity.this,
                            p.selected ? Ui.C_ACCENT : Ui.C_CARD2,
                            p.selected ? Ui.C_ACCENT : Ui.C_EDGE, 8));
                    badge.setText(p.selected ? "✓" : "");
                    badge.setVisibility(p.selected ? View.VISIBLE : View.GONE);
                    updateCounts();
                }
            });
            box.addView(check, cp2);

            box.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Viewer.show(MainActivity.this, seq, idx, viewerHost);
                }
            });
            box.setOnLongClickListener(new View.OnLongClickListener() {
                public boolean onLongClick(View v) {
                    p.locked = !p.locked;
                    if (p.locked) p.selected = false;
                    render();
                    Ui.toast(MainActivity.this,
                            p.locked ? "★ 已锁定保留，批量操作会跳过" : "已解锁");
                    return true;
                }
            });
            cell.addView(box);

            if (!wall) {
                TextView nm = Ui.tv(this, p.name, 10, Ui.C_TEXT, false);
                nm.setSingleLine(true);
                nm.setPadding(0, Ui.dp(this, 4), 0, 0);
                nm.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Viewer.show(MainActivity.this, seq, idx, viewerHost);
                    }
                });
                cell.addView(nm);
                TextView d = Ui.tv(this, Ui.size(p.size) + " · "
                        + Ui.date(p.dateAdded), 9, Ui.C_SUB, false);
                d.setSingleLine(true);
                cell.addView(d);
            }
            row.addView(cell);
        }
        return wrap;
    }

    private void renderOverview() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.tv(this, "安全承诺", 16, Ui.C_ACCENT, true));
        String[] lines = {
                "· 不申请 INTERNET 权限，源码里没有任何网络调用",
                "· 不上传照片、不读 EXIF 位置、不读剪贴板、不收集设备信息",
                "· 大图预览与缩略图只进内存，不落盘、退出即清空",
                "· 默认一张都不勾选，★ 可锁定保留，删除前二次确认",
                "· 只调用系统「移入回收站」，30 天内可恢复，绝不永久删除",
                "· 无后台服务、无定时清理、无开机自启、无第三方 SDK"
        };
        for (String s : lines) {
            TextView t = Ui.tv(this, s, 12, Ui.C_SUB, false);
            t.setPadding(0, Ui.dp(this, 5), 0, 0);
            c.addView(t);
        }
        contentWrap.addView(c, Ui.lp(this, 10));

        addEntry("▦ 相册 · 时间线", null, "像系统相册一样浏览 / 全屏放大", TAB_ALBUM);
        addEntry("≡ 完全相同", gExact, exactDone ? "内容逐字节一致" : "扫描后自动生成", TAB_EXACT);
        addEntry("◎ 相似图", gSimilar,
                similarDone ? "dHash 距离 ≤ " + threshold : "点底部「⚡ 分析相似」", TAB_SIMILAR);
        addEntry("▤ 大文件", gLarge, "体积 Top 40", TAB_LARGE);
        addEntry("🕘 老截图", gShot, "30 天前", TAB_SHOT);
        addEntry("◔ 统计图表", null, "目录分布 / 近 12 月 / 占比", TAB_STATS);

        LinearLayout hint = Ui.card(this);
        hint.addView(Ui.tv(this, "怎么做到不误删", 15, Ui.C_TEXT, true));
        TextView t = Ui.tv(this,
                "1) 相册页点缩略图全屏放大确认，底部可 ★ 锁定 / 标为待清理\n"
                        + "2) 缩略图右上角 ✓ 也能快速勾选，长按 ★ 锁定保留\n"
                        + "3) 到「☑ 待清理」图形化复核，再点底部回收站\n"
                        + "4) 系统还会再弹一次确认，删除进的是系统回收站",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        hint.addView(t);
        contentWrap.addView(hint, Ui.lp(this, 10));
    }

    private void addEntry(final String name, List<Grouper.Group> groups,
                          String note, final int target) {
        long bytes = 0;
        if (groups != null) for (Grouper.Group g : groups) bytes += sumMinusOne(g);
        LinearLayout c = Ui.card(this);
        c.addView(Ui.tv(this, name + (groups == null ? "" : " · " + groups.size() + " 组"),
                16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, note + (groups == null ? "" : " ｜ 预计可释放 "
                + Ui.size(bytes)), 12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        c.addView(t);
        if (groups != null) {
            long tot = totalBytes();
            c.addView(Ui.bar(this, tot == 0 ? 0f : (float) bytes / (float) tot,
                    Ui.C_ACCENT));
        }
        c.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { tab = target; render(); }
        });
        contentWrap.addView(c, Ui.lp(this, 10));
    }

    private void renderThreshold() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.tv(this, "相似度阈值 " + threshold + "（越小越严格）",
                13, Ui.C_TEXT, true));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.addView(Ui.small(this, "− 更严格", new View.OnClickListener() {
            public void onClick(View v) {
                threshold = Math.max(0, threshold - 2);
                computeSimilar();
            }
        }));
        row.addView(Ui.small(this, "＋ 更宽松", new View.OnClickListener() {
            public void onClick(View v) {
                threshold = Math.min(12, threshold + 2);
                computeSimilar();
            }
        }));
        row.addView(Ui.small(this, "↻ 重新分析", new View.OnClickListener() {
            public void onClick(View v) { computeSimilar(); }
        }));
        c.addView(row, Ui.lp(this, 6));
        contentWrap.addView(c, Ui.lp(this, 10));
    }

    private List<Photo> filtered(Grouper.Group g) {
        List<Photo> out = new ArrayList<Photo>();
        for (Photo p : g.items) if (visible(p)) out.add(p);
        if (sortMode == 1) {
            Collections.sort(out, new Comparator<Photo>() {
                public int compare(Photo a, Photo b) { return Long.compare(b.size, a.size); }
            });
        } else if (sortMode == 2) {
            Collections.sort(out, new Comparator<Photo>() {
                public int compare(Photo a, Photo b) { return a.name.compareToIgnoreCase(b.name); }
            });
        } else {
            Collections.sort(out, BEST);
        }
        return out;
    }

    private void renderGroups(List<Grouper.Group> groups, String title,
                              String note, boolean ready) {
        LinearLayout head = Ui.card(this);
        head.addView(Ui.tv(this, title, 16, Ui.C_TEXT, true));
        TextView n = Ui.tv(this, note, 12, Ui.C_SUB, false);
        n.setPadding(0, Ui.dp(this, 4), 0, 0);
        head.addView(n);
        long rel = 0;
        for (Grouper.Group g : groups) rel += sumMinusOne(g);
        TextView s = Ui.tv(this, groups.size() + " 组 · 可释放 "
                + Ui.size(rel), 13, Ui.C_ACCENT, true);
        s.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        head.addView(s);
        long tot = totalBytes();
        head.addView(Ui.bar(this, tot == 0 ? 0f : (float) rel / (float) tot,
                Ui.C_ACCENT));
        if (!ready) {
            TextView w = Ui.tv(this, "尚未分析 · 点底部「⚡ 分析相似」",
                    12, Ui.C_WARN, false);
            w.setPadding(0, Ui.dp(this, 8), 0, 0);
            head.addView(w);
        }
        contentWrap.addView(head, Ui.lp(this, 0));

        if (groups.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, ready ? "✓ 没有发现可清理项" : "等待分析",
                    14, Ui.C_ACCENT, true));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }

        int idx = 0, rendered = 0;
        for (int k = 0; k < groups.size(); k++) {
            final Grouper.Group g = groups.get(k);
            final String key = title + "#" + idx;
            final List<Photo> vis = filtered(g);
            if (vis.isEmpty()) { idx++; continue; }   // 筛选下空组整卡跳过
            rendered++;
            int shown = expanded.containsKey(key)
                    ? expanded.get(key) : Math.min(6, vis.size());

            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this,
                    g.title + " · 可释放 " + Ui.size(sumMinusOne(g)),
                    15, Ui.C_TEXT, true));
            long gtot = 0;
            for (Photo p : g.items) gtot += p.size;
            c.addView(Ui.bar(this,
                    gtot == 0 ? 0f : (float) sumMinusOne(g) / (float) gtot,
                    Ui.C_ACCENT2), Ui.lp(this, 8));

            LinearLayout ops = new LinearLayout(this);
            ops.setOrientation(LinearLayout.HORIZONTAL);
            ops.addView(Ui.small(this, "保留最佳·标其余",
                    new View.OnClickListener() {
                        public void onClick(View v) { keepBest(g); render(); }
                    }));
            ops.addView(Ui.small(this, "全不选",
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            for (Photo p : g.items) p.selected = false;
                            render();
                        }
                    }));
            c.addView(ops, Ui.lp(this, 8));

            c.addView(grid(vis, Math.min(shown, vis.size()), key,
                    false, vis, 0), Ui.lp(this, 8));
            TextView foot = Ui.tv(this,
                    "显示 " + Math.min(shown, vis.size()) + " / " + vis.size()
                            + " 张 · 点图放大 · 右上 ✓ 勾选 · 长按 ★ 锁定",
                    11, Ui.C_SUB, false);
            foot.setPadding(0, Ui.dp(this, 6), 0, 0);
            c.addView(foot);
            if (shown < vis.size() && shown < PAGE_MAX) {
                final int next = Math.min(PAGE_MAX, shown + PAGE);
                c.addView(Ui.small(this,
                        "展开更多（+" + (next - shown) + "）",
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                expanded.put(key, next);
                                render();
                            }
                        }), Ui.lp(this, 6));
            } else if (shown >= PAGE_MAX) {
                TextView m = Ui.tv(this,
                        "已到单组显示上限，用上方搜索 / 目录筛选缩小范围",
                        11, Ui.C_WARN, false);
                c.addView(m, Ui.lp(this, 6));
            }
            contentWrap.addView(c, Ui.lp(this, 10));
            idx++;
        }
        if (rendered == 0) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "当前筛选下没有匹配的图片", 14, Ui.C_WARN, true));
            c.addView(Ui.tv(this, "点「✕ 清除」或换一个目录", 12, Ui.C_SUB, false));
            contentWrap.addView(c, Ui.lp(this, 10));
        }
    }

    private void keepBest(Grouper.Group g) {
        List<Photo> l = new ArrayList<Photo>(g.items);
        Collections.sort(l, BEST);
        int keep = -1;
        for (int i = 0; i < l.size(); i++) {
            if (!l.get(i).locked) { keep = i; break; }
        }
        int skipped = 0;
        for (int i = 0; i < l.size(); i++) {
            Photo p = l.get(i);
            if (p.locked) { p.selected = false; skipped++; }
            else p.selected = (i != keep);
        }
        if (skipped > 0) Ui.toast(this, "已跳过 " + skipped + " 张 ★ 锁定照片");
    }

    private void renderStats() {
        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "◔ 图形化统计", 17, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, "全部由本机元数据实时绘制，不联网、不上传",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        h.addView(t);
        contentWrap.addView(h, Ui.lp(this, 0));

        LinearLayout rings = Ui.card(this);
        rings.setOrientation(LinearLayout.HORIZONTAL);
        long tot = totalBytes();
        Chart.Ring r1 = new Chart.Ring(this);
        r1.set(tot == 0 ? 0f : (float) reclaimable() / (float) tot,
                Ui.size(reclaimable()), "可释放", Ui.C_ACCENT);
        rings.addView(r1, new LinearLayout.LayoutParams(0, Ui.dp(this, 116), 1f));
        Chart.Ring r2 = new Chart.Ring(this);
        int n = all.size();
        r2.set(n == 0 ? 0f : (float) selectedCount() / (float) n,
                String.valueOf(selectedCount()), "已勾选", Ui.C_DANGER);
        rings.addView(r2, new LinearLayout.LayoutParams(0, Ui.dp(this, 116), 1f));
        contentWrap.addView(rings, Ui.lp(this, 10));

        LinearLayout bc = Ui.card(this);
        bc.addView(Ui.tv(this, "按相册目录 · 占用 Top 6", 15, Ui.C_TEXT, true));
        List<Stats.Dir> dirs = Stats.byDir(all);
        List<Chart.Item> items = new ArrayList<Chart.Item>();
        int[] palette = {Ui.C_ACCENT, Ui.C_ACCENT2, Ui.C_WARN,
                Ui.C_LOCK, Ui.C_DANGER, Ui.C_SUB};
        for (int i = 0; i < Math.min(6, dirs.size()); i++) {
            Stats.Dir d = dirs.get(i);
            items.add(new Chart.Item(d.name, d.bytes, palette[i % palette.length]));
        }
        Chart.Bars bars = new Chart.Bars(this);
        bars.set(items);
        bc.addView(bars, Ui.lp(this, 8));
        TextView legend = Ui.tv(this, "共 " + dirs.size() + " 个目录 · "
                + (dirs.isEmpty() ? "—" : "最大：" + dirs.get(0).name + " "
                + Ui.size(dirs.get(0).bytes) + " / " + dirs.get(0).count + " 张"),
                11, Ui.C_SUB, false);
        legend.setPadding(0, Ui.dp(this, 6), 0, 0);
        bc.addView(legend);
        contentWrap.addView(bc, Ui.lp(this, 10));

        LinearLayout mc = Ui.card(this);
        mc.addView(Ui.tv(this, "近 12 个月新增张数", 15, Ui.C_TEXT, true));
        String[] labels = new String[12];
        long[] months = Stats.last12(all, labels);
        Chart.Months ms = new Chart.Months(this);
        ms.set(months, labels);
        mc.addView(ms, Ui.lp(this, 8));
        contentWrap.addView(mc, Ui.lp(this, 10));

        LinearLayout sc = Ui.card(this);
        sc.addView(Ui.tv(this, "本次会话状态", 15, Ui.C_TEXT, true));
        String[] ss = {
                "总张数 " + n + " ｜ 总占用 " + Ui.size(tot),
                "完全相同 " + gExact.size() + " 组 ｜ 相似图 " + gSimilar.size() + " 组",
                "大文件 " + gLarge.size() + " 组 ｜ 老截图 " + gShot.size() + " 组",
                "★ 锁定 " + lockedCount() + " 张 ｜ 已勾选 " + selectedCount() + " 张",
                "锁定与筛选仅在本次会话内存有效，退出即清空"
        };
        for (String x : ss) {
            TextView y = Ui.tv(this, x, 12, Ui.C_SUB, false);
            y.setPadding(0, Ui.dp(this, 5), 0, 0);
            sc.addView(y);
        }
        contentWrap.addView(sc, Ui.lp(this, 10));
    }

    private void renderPending() {
        final List<Photo> sel = new ArrayList<Photo>();
        long bytes = 0;
        for (Photo p : all) if (p.selected) { sel.add(p); bytes += p.size; }

        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "☑ 待清理清单 · " + sel.size() + " 张",
                16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this,
                "这里只是清单，不会删除任何东西。点底部按钮后，"
                        + "本 App 会再确认一次，并由系统弹窗移入回收站。",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        h.addView(t);
        long tot = totalBytes();
        h.addView(Ui.bar(this, tot == 0 ? 0f : (float) bytes / (float) tot,
                Ui.C_DANGER));
        TextView s = Ui.tv(this, "合计 " + Ui.size(bytes)
                + " ｜ 单批上限 " + MAX_BATCH + " 张",
                13, Ui.C_WARN, true);
        s.setPadding(0, Ui.dp(this, 8), 0, 0);
        h.addView(s);
        contentWrap.addView(h, Ui.lp(this, 0));

        if (sel.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "清单是空的 · 默认一张都不勾选",
                    14, Ui.C_ACCENT, true));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }
        List<Photo> vis = new ArrayList<Photo>();
        for (Photo p : sel) if (visible(p)) vis.add(p);
        int shown = expanded.containsKey("pending")
                ? expanded.get("pending") : Math.min(12, vis.size());
        LinearLayout c = Ui.card(this);
        if (vis.isEmpty()) {
            c.addView(Ui.tv(this, "当前筛选下没有匹配的待清理图片",
                    14, Ui.C_WARN, true));
        } else {
            c.addView(grid(vis, Math.min(shown, vis.size()), "pending",
                    true, vis, 0));
            if (shown < vis.size() && shown < PAGE_MAX) {
                final int next = Math.min(PAGE_MAX, shown + PAGE);
                c.addView(Ui.small(this, "展开更多（+" + (next - shown) + "）",
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                expanded.put("pending", next);
                                render();
                            }
                        }), Ui.lp(this, 8));
            }
        }
        c.addView(Ui.small(this, "✕ 取消全部勾选",
                new View.OnClickListener() {
                    public void onClick(View v) {
                        for (Photo p : all) p.selected = false;
                        render();
                    }
                }), Ui.lp(this, 8));
        contentWrap.addView(c, Ui.lp(this, 10));
    }

    private void dirDialog() {
        final List<String> names = Stats.dirNames(all);
        final String[] opts = new String[names.size() + 1];
        opts[0] = "全部目录";
        for (int i = 0; i < names.size(); i++) opts[i + 1] = names.get(i);
        new AlertDialog.Builder(this)
                .setTitle("选择相册目录（本机筛选）")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        filterDir = (w == 0) ? "" : opts[w];
                        dayShow = DAY_INIT;
                        render();
                    }
                })
                .show();
    }

    private void sortDialog() {
        final String[] opts = {"最新优先", "体积最大优先", "文件名 A–Z"};
        new AlertDialog.Builder(this)
                .setTitle("排序方式（仅影响显示）")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        sortMode = w;
                        render();
                    }
                })
                .show();
    }

    private void scopeDialog() {
        final String[] opts = {
                "最近 " + Math.min(1500, all.size()) + " 张（推荐，最快）",
                "全部 " + all.size() + " 张（较慢，可取消）",
                "仅大于 1 MB 的图片",
                "仅截图目录"
        };
        new AlertDialog.Builder(this)
                .setTitle("相似分析范围")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        simScope = w;
                        render();
                        computeSimilar();
                    }
                })
                .show();
    }

    private void confirmDelete() {
        final List<Photo> sel = new ArrayList<Photo>();
        int skipped = 0;
        for (Photo p : all) {
            if (!p.selected) continue;
            if (p.locked) { p.selected = false; skipped++; }
            else sel.add(p);
        }
        if (skipped > 0) Ui.toast(this, "已跳过 " + skipped + " 张 ★ 锁定照片");
        if (sel.isEmpty()) {
            Ui.toast(this, "还没有勾选任何照片");
            render();
            return;
        }
        if (sel.size() > MAX_BATCH) {
            Ui.toast(this, "一次最多 " + MAX_BATCH + " 张，请分批处理（防手滑）");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Ui.toast(this, "系统低于 Android 11，请在系统相册手动删除；本 App 不代删");
            return;
        }
        long bytes = 0;
        for (Photo p : sel) bytes += p.size;
        new AlertDialog.Builder(this)
                .setTitle("移入系统回收站？")
                .setMessage("将 " + sel.size() + " 张照片（" + Ui.size(bytes)
                        + "）移入系统回收站。\n\n"
                        + "· 30 天内可在系统相册恢复\n"
                        + "· 本 App 不会永久删除、不会上传任何数据\n"
                        + "· 系统还会再弹一次确认")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认移入回收站",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) {
                                doDelete(sel);
                            }
                        })
                .show();
    }

    private void doDelete(List<Photo> sel) {
        List<Uri> uris = new ArrayList<Uri>();
        for (Photo p : sel) uris.add(p.uri);
        try {
            PendingIntent pi = MediaStore.createDeleteRequest(
                    getContentResolver(), uris);
            startIntentSenderForResult(pi.getIntentSender(), REQ_DELETE,
                    null, 0, 0, 0);
        } catch (Exception e) {
            Ui.toast(this, "无法发起系统删除请求：" + e.getClass().getSimpleName());
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == REQ_DELETE) {
            Ui.toast(this, result == RESULT_OK
                    ? "已提交系统回收站，正在重新扫描"
                    : "已取消，未删除任何照片");
            scan();
        }
    }
}
