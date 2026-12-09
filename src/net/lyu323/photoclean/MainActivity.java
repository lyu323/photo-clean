package net.lyu323.photoclean;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.ContentResolver;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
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
 * 相册清理 v1.3.0：浅色系统风、批量标记、图片+视频、路径浏览。
 * 隐私与不误删红线不变：零联网、零落盘、默认零勾选、保留锁定、二次确认、系统回收站。
 */
public class MainActivity extends Activity {

    private static final int REQ_PERM = 1001;
    private static final int REQ_DELETE = 1002;
    private static final int MAX_BATCH = 200;
    private static final int PAGE = 12;
    private static final int PAGE_MAX = 48;
    private static final int DAY_INIT = 8;
    private static final int DAY_STEP = 8;

    private static final int TAB_ALBUM = 0, TAB_DUP = 1, TAB_SIM = 2,
            TAB_LARGE = 3, TAB_VIDEO = 4, TAB_PATH = 5,
            TAB_STORE = 6, TAB_PENDING = 7, TAB_ABOUT = 8;

    private static final String[] TABS = {
            "相册", "重复", "相似", "大文件", "视频", "路径", "存储", "待清理", "关于"
    };

    private final List<Photo> all = new ArrayList<Photo>();
    private final List<Grouper.Group> gExact = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gSimilar = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gLarge = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gShot = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gOldVideo = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gVideo = new ArrayList<Grouper.Group>();
    private final Map<String, Integer> expanded = new HashMap<String, Integer>();

    private boolean exactDone = false, similarDone = false, busy = false;
    private int tab = TAB_ALBUM;
    private int threshold = 6, simScope = 0, sortMode = 0;
    private int dayShow = DAY_INIT;
    private int typeFilter = 0;          // 0 全部 / 1 图片 / 2 视频
    private String keyword = "", filterDir = "", filterPath = "";
    private AtomicBoolean cancelFlag = new AtomicBoolean(false);

    private LinearLayout contentWrap, tools, bottom;
    private TextView stat, stat2, status, keepCount;
    private EditText search;
    private Button btnDir, btnPath, btnSort, btnScope, btnClear, btnCancel, btnDelete;
    private final Button[] typeBtns = new Button[3];
    private final Button[] tabBtns = new Button[TABS.length];
    private ProgressBar bar;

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
        int l = Ui.dp(this, 14), t = Ui.dp(this, 12),
                r = Ui.dp(this, 14), b = Ui.dp(this, 4);
        root.setPadding(l, t, r, b);

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Ui.tv(this, "相册清理", 21, Ui.C_TEXT, true),
                new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        keepCount = Ui.tv(this, "保留 0 项", 12, Ui.C_SUB, false);
        head.addView(keepCount);
        root.addView(head);

        LinearLayout statCard = Ui.card(this);
        stat = Ui.tv(this, "尚未扫描", 15, Ui.C_TEXT, true);
        stat2 = Ui.tv(this, "已选 0 项", 12, Ui.C_SUB, false);
        stat2.setPadding(0, Ui.dp(this, 3), 0, 0);
        statCard.addView(stat);
        statCard.addView(stat2);
        status = Ui.tv(this, "", 11, Ui.C_SUB, false);
        status.setPadding(0, Ui.dp(this, 6), 0, 0);
        status.setVisibility(View.GONE);
        statCard.addView(status);
        btnCancel = Ui.chip(this, "取消分析", false, new View.OnClickListener() {
            public void onClick(View v) {
                cancelFlag.set(true);
                status.setText("正在取消…");
            }
        });
        btnCancel.setVisibility(View.GONE);
        statCard.addView(btnCancel, Ui.lp(this, 6));
        bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setVisibility(View.GONE);
        statCard.addView(bar, Ui.lp(this, 8));
        root.addView(statCard, Ui.lp(this, 10));

        // 类型分段：全部 / 图片 / 视频
        LinearLayout seg = new LinearLayout(this);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(Ui.round(this, Ui.C_CARD, Ui.C_EDGE, 9));
        seg.setPadding(Ui.dp(this, 4), Ui.dp(this, 4),
                Ui.dp(this, 4), Ui.dp(this, 4));
        final String[] typeNames = {"全部", "图片", "视频"};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button b2 = Ui.chip(this, typeNames[i], i == 0,
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            typeFilter = idx;
                            dayShow = DAY_INIT;
                            render();
                        }
                    });
            seg.addView(b2, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            typeBtns[i] = b2;
        }
        root.addView(seg, Ui.lp(this, 8));

        tools = new LinearLayout(this);
        tools.setOrientation(LinearLayout.VERTICAL);
        tools.setBackground(Ui.round(this, Ui.C_CARD, Ui.C_EDGE, 9));
        tools.setPadding(Ui.dp(this, 10), Ui.dp(this, 10),
                Ui.dp(this, 10), Ui.dp(this, 10));
        search = new EditText(this);
        search.setHint("搜文件名或路径");
        search.setTextSize(13);
        search.setTextColor(Ui.C_TEXT);
        search.setHintTextColor(Ui.C_SUB);
        search.setSingleLine(true);
        search.setBackground(Ui.round(this, Ui.C_CARD2, Ui.C_EDGE, 8));
        search.setPadding(Ui.dp(this, 12), Ui.dp(this, 10),
                Ui.dp(this, 12), Ui.dp(this, 10));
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
        btnDir = Ui.chip(this, "相册目录", false, new View.OnClickListener() {
            public void onClick(View v) { dirDialog(); }
        });
        btnPath = Ui.chip(this, "路径", false, new View.OnClickListener() {
            public void onClick(View v) { pathDialog(); }
        });
        btnSort = Ui.chip(this, "最新", false, new View.OnClickListener() {
            public void onClick(View v) { sortDialog(); }
        });
        btnScope = Ui.chip(this, "范围", false, new View.OnClickListener() {
            public void onClick(View v) { scopeDialog(); }
        });
        btnClear = Ui.chip(this, "清除筛选", false, new View.OnClickListener() {
            public void onClick(View v) {
                keyword = ""; search.setText("");
                filterDir = ""; filterPath = "";
                dayShow = DAY_INIT; render();
            }
        });
        chips.addView(btnDir);
        chips.addView(btnPath);
        chips.addView(btnSort);
        chips.addView(btnScope);
        chips.addView(btnClear);
        tools.addView(chips, Ui.lp(this, 6));
        root.addView(tools, Ui.lp(this, 8));

        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(Ui.round(this, Ui.C_CARD, Ui.C_EDGE, 9));
        tabs.setPadding(Ui.dp(this, 3), Ui.dp(this, 3),
                Ui.dp(this, 3), Ui.dp(this, 3));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            Button b2 = Ui.tab(this, TABS[i], i == 0,
                    new View.OnClickListener() {
                        public void onClick(View v) { tab = idx; render(); }
                    });
            cell.addView(b2, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            final View ind = new View(this);
            ind.setBackground(Ui.round(this, Ui.C_ACCENT, Ui.C_ACCENT, 1));
            ind.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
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
        bottom.addView(Ui.action(this, "重新扫描", Ui.C_CARD,
                new View.OnClickListener() {
                    public void onClick(View v) { scan(); }
                }), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bottom.addView(Ui.action(this, "批量标记", Ui.C_ACCENT,
                new View.OnClickListener() {
                    public void onClick(View v) { batchDialog(); }
                }), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btnDelete = Ui.action(this, "回收站 (0)", Ui.C_DANGER,
                new View.OnClickListener() {
                    public void onClick(View v) { confirmDelete(); }
                });
        bottom.addView(btnDelete, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bottom, Ui.lp(this, 8));

        setContentView(root);
        Ui.safeInsets(this, root, bottom, l, t, r, b);
        render();
    }

    private String[] readPerms() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return new String[]{Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO};
        }
        return new String[]{Manifest.permission.READ_EXTERNAL_STORAGE};
    }

    private void ensurePermission() {
        String[] ps = readPerms();
        boolean ok = true;
        for (String p : ps) {
            if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) ok = false;
        }
        if (ok) scan();
        else {
            setStatus("需要读取图片与视频的权限，仅用于本机扫描");
            requestPermissions(ps, REQ_PERM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] perms, int[] grant) {
        if (request == REQ_PERM && grant.length > 0) {
            boolean ok = true;
            for (int g : grant) if (g != PackageManager.PERMISSION_GRANTED) ok = false;
            if (ok) scan();
            else setStatus("部分权限未授予，已跳过对应类型，不会读取任何其他数据");
        }
    }

    private void setStatus(String s) {
        status.setText(s);
        status.setVisibility(s == null || s.length() == 0 ? View.GONE : View.VISIBLE);
    }

    private void scan() {
        if (busy) return;
        busy = true;
        cancelFlag.set(true);
        cancelFlag = new AtomicBoolean(false);
        if (thumbs != null) thumbs.clear();
        setStatus("正在读取本机媒体索引…");
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        btnCancel.setVisibility(View.GONE);
        all.clear();
        gExact.clear(); gSimilar.clear(); gLarge.clear();
        gShot.clear(); gOldVideo.clear(); gVideo.clear();
        expanded.clear();
        exactDone = false; similarDone = false;
        keyword = ""; filterDir = ""; filterPath = "";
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
                                        setStatus("读取索引 " + d + " / " + t);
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
        setStatus("正在校验内容完全相同的文件…");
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
                        gExact.clear(); gExact.addAll(r);
                        gLarge.clear(); gLarge.addAll(Grouper.large(all, 40));
                        gShot.clear(); gShot.addAll(Grouper.oldScreenshots(all, 30));
                        gOldVideo.clear(); gOldVideo.addAll(Grouper.oldVideos(all, 30));
                        buildVideoGroups();
                        exactDone = true;
                        busy = false;
                        bar.setVisibility(View.GONE);
                        btnCancel.setVisibility(View.GONE);
                        setStatus("已扫描 " + all.size() + " 项，未做任何改动");
                        render();
                    }
                });
            }
        });
    }

    private void buildVideoGroups() {
        gVideo.clear();
        for (Grouper.Group g : gExact) {
            boolean hasVideo = false;
            for (Photo p : g.items) if (p.isVideo()) hasVideo = true;
            if (hasVideo) {
                Grouper.Group v = new Grouper.Group("重复视频 · " + g.items.size() + " 项", 0);
                v.items.addAll(g.items);
                gVideo.add(v);
            }
        }
        gVideo.addAll(Grouper.large(Grouper.onlyVideos(all), 20));
        gVideo.addAll(gOldVideo);
    }

    private String scopeName() {
        switch (simScope) {
            case 1: return "全部图片";
            case 2: return "大于 1 MB";
            case 3: return "仅截图目录";
            default: return "最近 " + Math.min(1500, Grouper.onlyImages(all).size()) + " 张";
        }
    }

    private List<Photo> scopeList() {
        List<Photo> src = Grouper.onlyImages(all);
        if (simScope == 1) return src;
        if (simScope == 0) {
            Collections.sort(src, BEST);
            return new ArrayList<Photo>(src.subList(0, Math.min(1500, src.size())));
        }
        List<Photo> out = new ArrayList<Photo>();
        for (Photo p : src) {
            if (simScope == 2 && p.size > 1048576L) out.add(p);
            if (simScope == 3) {
                String b = (p.bucket + " " + p.relPath).toLowerCase();
                if (b.contains("screenshot") || b.contains("截屏")
                        || b.contains("截图")) out.add(p);
            }
        }
        return out;
    }

    private void computeSimilar() {
        if (busy) { Ui.toast(this, "正在处理上一项"); return; }
        if (all.isEmpty()) { Ui.toast(this, "请先扫描"); return; }
        busy = true;
        similarDone = false;
        cancelFlag.set(true);
        cancelFlag = new AtomicBoolean(false);
        final AtomicBoolean flag = cancelFlag;
        final List<Photo> scope = scopeList();
        setStatus("相似分析 · " + scopeName() + "，可随时取消");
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
                                        if (!flag.get()) setStatus("相似分析 " + d + " / " + t);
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
                            setStatus("已取消相似分析，未做任何改动");
                        } else {
                            gSimilar.clear(); gSimilar.addAll(r);
                            similarDone = true;
                            setStatus("相似分析完成，" + gSimilar.size() + " 组");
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
        stat.setText(all.size() + " 项 · " + Ui.size(totalBytes()));
        stat2.setText("已选 " + sel + " 项 · 保留 " + lockedCount() + " 项"
                + (reclaimable() > 0 ? " · 预计可释放 " + Ui.size(reclaimable()) : ""));
        keepCount.setText("保留 " + lockedCount() + " 项");
        btnDelete.setText("回收站 (" + sel + ")");
        btnDelete.setEnabled(sel > 0);
        btnDelete.setAlpha(sel > 0 ? 1f : 0.5f);
        btnDir.setText(filterDir.length() == 0 ? "相册目录"
                : shortName(filterDir));
        btnDir.setBackground(Ui.round(this,
                filterDir.length() == 0 ? Ui.C_CARD : Ui.C_SEL,
                filterDir.length() == 0 ? Ui.C_EDGE : Ui.C_ACCENT, 8));
        btnDir.setTextColor(filterDir.length() == 0 ? Ui.C_SUB : Ui.C_ACCENT);
        btnPath.setText(filterPath.length() == 0 ? "路径" : shortName(filterPath));
        btnPath.setBackground(Ui.round(this,
                filterPath.length() == 0 ? Ui.C_CARD : Ui.C_SEL,
                filterPath.length() == 0 ? Ui.C_EDGE : Ui.C_ACCENT, 8));
        btnPath.setTextColor(filterPath.length() == 0 ? Ui.C_SUB : Ui.C_ACCENT);
        btnSort.setText(sortMode == 0 ? "最新" : (sortMode == 1 ? "最大"
                : (sortMode == 2 ? "名称" : (sortMode == 3 ? "路径" : "时长"))));
        btnScope.setText(scopeName());
        btnClear.setVisibility((keyword.length() > 0
                || filterDir.length() > 0 || filterPath.length() > 0)
                ? View.VISIBLE : View.GONE);
        for (int i = 0; i < 3; i++) {
            boolean on = (i == typeFilter);
            typeBtns[i].setBackground(Ui.round(this,
                    on ? Ui.C_SEL : Ui.C_CARD,
                    on ? Ui.C_ACCENT : Ui.C_EDGE, 8));
            typeBtns[i].setTextColor(on ? Ui.C_ACCENT : Ui.C_SUB);
            typeBtns[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    private String shortName(String s) {
        return s.length() > 6 ? s.substring(0, 6) + "…" : s;
    }

    private boolean visible(Photo p) {
        if (typeFilter == 1 && p.isVideo()) return false;
        if (typeFilter == 2 && !p.isVideo()) return false;
        if (keyword.length() > 0) {
            String s = (p.name + " " + p.path()).toLowerCase();
            if (!s.contains(keyword.toLowerCase())) return false;
        }
        if (filterDir.length() > 0 && !filterDir.equals(p.bucket)) return false;
        if (filterPath.length() > 0 && !filterPath.equals(p.topPath())) return false;
        return true;
    }

    private List<Photo> visibleAll() {
        List<Photo> out = new ArrayList<Photo>();
        for (Photo p : all) if (visible(p)) out.add(p);
        return out;
    }

    private void render() {
        for (int i = 0; i < tabBtns.length; i++) {
            boolean on = (i == tab);
            tabBtns[i].setBackground(Ui.round(this,
                    on ? Ui.C_SEL : Color.TRANSPARENT,
                    on ? Ui.C_SEL : Color.TRANSPARENT, 0));
            tabBtns[i].setTextColor(on ? Ui.C_ACCENT : Ui.C_SUB);
            tabBtns[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            Object o = tabBtns[i].getTag();
            if (o instanceof View) ((View) o).setVisibility(on ? View.VISIBLE : View.GONE);
        }
        boolean showTools = tab == TAB_ALBUM || tab == TAB_DUP || tab == TAB_SIM
                || tab == TAB_LARGE || tab == TAB_VIDEO || tab == TAB_PATH
                || tab == TAB_PENDING;
        tools.setVisibility(showTools ? View.VISIBLE : View.GONE);
        btnScope.setVisibility(tab == TAB_SIM ? View.VISIBLE : View.GONE);
        updateCounts();
        contentWrap.removeAllViews();

        switch (tab) {
            case TAB_ALBUM: renderAlbum(); break;
            case TAB_DUP: renderGroups(gExact, "重复文件",
                    "按大小分桶后逐字节校验，图片与视频都适用", exactDone); break;
            case TAB_SIM: renderSimilar(); break;
            case TAB_LARGE: renderGroups(gLarge, "大文件",
                    "图片与视频按体积排序，默认不勾选", true); break;
            case TAB_VIDEO: renderVideo(); break;
            case TAB_PATH: renderPath(); break;
            case TAB_STORE: renderStore(); break;
            case TAB_PENDING: renderPending(); break;
            case TAB_ABOUT: renderAbout(); break;
            default: renderAlbum(); break;
        }
    }

    private void renderAlbum() {
        List<Photo> vis = visibleAll();
        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "相册", 16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, "按添加时间分组 · 点开可全屏放大或播放 · 长按设为保留",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        h.addView(t);
        h.addView(Ui.bar(this, all.isEmpty() ? 0f
                : (float) vis.size() / (float) all.size(), Ui.C_ACCENT));
        contentWrap.addView(h, Ui.lp(this, 0));

        if (vis.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "当前筛选下没有文件", 14, Ui.C_WARN, true));
            c.addView(Ui.tv(this, "可点「清除筛选」或切换类型", 12, Ui.C_SUB, false));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }

        List<Stats.Day> days = Stats.byDay(vis);
        int show = Math.min(dayShow, days.size());
        List<Photo> flat = new ArrayList<Photo>();
        for (int i = 0; i < show; i++) flat.addAll(days.get(i).items);
        int offset = 0;
        for (int i = 0; i < show; i++) {
            final Stats.Day d = days.get(i);
            LinearLayout dc = Ui.card(this);
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(Ui.tv(this, d.label, 15, Ui.C_TEXT, true),
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(Ui.tv(this, d.items.size() + " 项 · "
                    + Ui.size(d.bytes), 11, Ui.C_SUB, false));
            Button pick = Ui.small(this, "选整天", new View.OnClickListener() {
                public void onClick(View v) {
                    int n = Batch.setAll(d.items, true);
                    Ui.toast(MainActivity.this, "已选中 " + n + " 项");
                    render();
                }
            });
            head.addView(pick);
            dc.addView(head);
            final int off = offset;
            dc.addView(grid(d.items, d.items.size(), "album#" + d.key,
                    true, flat, off), Ui.lp(this, 10));
            contentWrap.addView(dc, Ui.lp(this, 10));
            offset += d.items.size();
        }

        LinearLayout more = Ui.card(this);
        more.addView(Ui.tv(this, "已显示最近 " + show + " / " + days.size()
                + " 天 · " + offset + " 项", 12, Ui.C_SUB, false));
        if (show < days.size()) {
            more.addView(Ui.chip(this, "加载更早 " + DAY_STEP + " 天", false,
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            dayShow += DAY_STEP;
                            render();
                        }
                    }), Ui.lp(this, 8));
        } else {
            more.addView(Ui.tv(this, "已经到最早的文件了", 12, Ui.C_ACCENT, true));
        }
        contentWrap.addView(more, Ui.lp(this, 10));
    }

    /** 缩略图网格。列宽按屏幕实算，铺满整列，不再出现右侧空色块。 */
    private View grid(final List<Photo> list, final int count, final String key,
                      final boolean wall, final List<Photo> seq, final int base) {
        int cols = wall ? 4 : 3;
        int gap = Ui.dp(this, 4);
        int screen = getResources().getDisplayMetrics().widthPixels;
        int avail = screen - Ui.dp(this, 14) * 2 - Ui.dp(this, 14) * 2;
        int colPx = Math.max(Ui.dp(this, 56), (avail - gap * (cols - 1)) / cols);

        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout row = null;
        for (int i = 0; i < count; i++) {
            if (i % cols == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                if (i > 0) row.setPadding(0, gap, 0, 0);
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
            cp.setMargins(i % cols == 0 ? 0 : gap, 0,
                    i % cols == cols - 1 ? 0 : gap, 0);
            cell.setLayoutParams(cp);

            ImageView iv = new ImageView(this);
            FrameLayout box = Ui.thumbBox(this, colPx, iv);
            thumbs.attach(p, iv, colPx);

            final TextView badge = Ui.tv(this,
                    p.locked ? "保留" : (p.selected ? "已选" : ""), 9,
                    Color.WHITE, true);
            badge.setBackground(Ui.round(this,
                    p.locked ? Ui.C_LOCK : Ui.C_ACCENT,
                    p.locked ? Ui.C_LOCK : Ui.C_ACCENT, 4));
            badge.setPadding(Ui.dp(this, 5), Ui.dp(this, 2),
                    Ui.dp(this, 5), Ui.dp(this, 2));
            badge.setVisibility((p.locked || p.selected) ? View.VISIBLE : View.GONE);
            FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
            bp.setMargins(Ui.dp(this, 4), Ui.dp(this, 4), 0, 0);
            box.addView(badge, bp);

            final TextView check = Ui.tv(this,
                    p.locked ? "保留" : (p.selected ? "已选" : "选"), 9,
                    p.selected ? Color.WHITE : Ui.C_TEXT, true);
            check.setBackground(Ui.round(this,
                    p.locked ? Ui.C_LOCK_SOFT
                            : (p.selected ? Ui.C_ACCENT : Ui.C_CARD),
                    p.locked ? Ui.C_LOCK : (p.selected ? Ui.C_ACCENT : Ui.C_EDGE), 4));
            check.setPadding(Ui.dp(this, 6), Ui.dp(this, 3),
                    Ui.dp(this, 6), Ui.dp(this, 3));
            FrameLayout.LayoutParams cp2 = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END);
            cp2.setMargins(0, Ui.dp(this, 4), Ui.dp(this, 4), 0);
            check.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (p.locked) { Ui.toast(MainActivity.this, "已设为保留，先取消保留"); return; }
                    p.selected = !p.selected;
                    check.setText(p.selected ? "已选" : "选");
                    check.setTextColor(p.selected ? Color.WHITE : Ui.C_TEXT);
                    check.setBackground(Ui.round(MainActivity.this,
                            p.selected ? Ui.C_ACCENT : Ui.C_CARD,
                            p.selected ? Ui.C_ACCENT : Ui.C_EDGE, 4));
                    badge.setText(p.selected ? "已选" : "");
                    badge.setVisibility(p.selected ? View.VISIBLE : View.GONE);
                    updateCounts();
                }
            });
            box.addView(check, cp2);

            if (p.isVideo()) {
                TextView dur = Ui.tv(this, "视频 " + Ui.duration(p.duration),
                        9, Color.WHITE, true);
                dur.setBackground(Ui.round(this, Color.parseColor("#99000000"),
                        Color.parseColor("#99000000"), 4));
                dur.setPadding(Ui.dp(this, 5), Ui.dp(this, 2),
                        Ui.dp(this, 5), Ui.dp(this, 2));
                FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        Gravity.BOTTOM | Gravity.END);
                dp.setMargins(0, 0, Ui.dp(this, 4), Ui.dp(this, 4));
                box.addView(dur, dp);
            }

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
                            p.locked ? "已设为保留，批量操作会跳过" : "已取消保留");
                    return true;
                }
            });
            cell.addView(box, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, colPx));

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
                        + p.topPath(), 9, Ui.C_SUB, false);
                d.setSingleLine(true);
                d.setTextIsSelectable(true);
                cell.addView(d);
            }
            row.addView(cell);
        }
        return wrap;
    }

    private void renderSimilar() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.tv(this, "相似图片", 15, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, "仅对图片做感知哈希，距离 ≤ " + threshold
                + " · 范围 " + scopeName(), 12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(t);
        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        ops.addView(Ui.small(this, "更严格", new View.OnClickListener() {
            public void onClick(View v) {
                threshold = Math.max(0, threshold - 2); computeSimilar();
            }
        }));
        ops.addView(Ui.small(this, "更宽松", new View.OnClickListener() {
            public void onClick(View v) {
                threshold = Math.min(12, threshold + 2); computeSimilar();
            }
        }));
        ops.addView(Ui.small(this, "分析相似", new View.OnClickListener() {
            public void onClick(View v) { computeSimilar(); }
        }));
        c.addView(ops, Ui.lp(this, 8));
        contentWrap.addView(c, Ui.lp(this, 0));
        renderGroups(gSimilar, "相似图片", "建议放大确认后再标记", similarDone);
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
        } else if (sortMode == 3) {
            Collections.sort(out, new Comparator<Photo>() {
                public int compare(Photo a, Photo b) { return a.path().compareToIgnoreCase(b.path()); }
            });
        } else if (sortMode == 4) {
            Collections.sort(out, new Comparator<Photo>() {
                public int compare(Photo a, Photo b) { return Long.compare(b.duration, a.duration); }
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
        TextView s = Ui.tv(this, groups.size() + " 组 · 预计可释放 "
                + Ui.size(rel), 13, Ui.C_ACCENT, true);
        s.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 8));
        head.addView(s);
        long tot = totalBytes();
        head.addView(Ui.bar(this, tot == 0 ? 0f : (float) rel / (float) tot,
                Ui.C_ACCENT));
        if (!ready) {
            TextView w = Ui.tv(this, "尚未分析，可点「批量标记」里的智能标记，或先分析相似",
                    12, Ui.C_WARN, false);
            w.setPadding(0, Ui.dp(this, 8), 0, 0);
            head.addView(w);
        }
        contentWrap.addView(head, Ui.lp(this, 0));

        if (groups.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, ready ? "没有发现可清理项" : "等待分析",
                    14, Ui.C_ACCENT, true));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }

        int idx = 0, rendered = 0;
        for (int k = 0; k < groups.size(); k++) {
            final Grouper.Group g = groups.get(k);
            final String key = title + "#" + idx;
            final List<Photo> vis = filtered(g);
            if (vis.isEmpty()) { idx++; continue; }
            rendered++;
            int shown = expanded.containsKey(key)
                    ? expanded.get(key) : Math.min(6, vis.size());

            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, g.title + " · 可释放 "
                    + Ui.size(sumMinusOne(g)), 14, Ui.C_TEXT, true));
            long gtot = 0;
            for (Photo p : g.items) gtot += p.size;
            c.addView(Ui.bar(this,
                    gtot == 0 ? 0f : (float) sumMinusOne(g) / (float) gtot,
                    Ui.C_ACCENT), Ui.lp(this, 8));

            LinearLayout ops = new LinearLayout(this);
            ops.setOrientation(LinearLayout.HORIZONTAL);
            ops.addView(Ui.small(this, "保留最佳", new View.OnClickListener() {
                public void onClick(View v) {
                    int n = Batch.keepBest(g);
                    Ui.toast(MainActivity.this, "已标记 " + n + " 项");
                    render();
                }
            }));
            ops.addView(Ui.small(this, "全不选", new View.OnClickListener() {
                public void onClick(View v) {
                    Batch.setAll(g.items, false);
                    render();
                }
            }));
            c.addView(ops, Ui.lp(this, 8));
            c.addView(grid(vis, Math.min(shown, vis.size()), key,
                    false, vis, 0), Ui.lp(this, 8));
            TextView foot = Ui.tv(this,
                    "显示 " + Math.min(shown, vis.size()) + " / " + vis.size()
                            + " 项 · 点图放大 · 右上选 · 长按保留", 11, Ui.C_SUB, false);
            foot.setPadding(0, Ui.dp(this, 6), 0, 0);
            c.addView(foot);
            if (shown < vis.size() && shown < PAGE_MAX) {
                final int next = Math.min(PAGE_MAX, shown + PAGE);
                c.addView(Ui.small(this, "展开更多（+" + (next - shown) + "）",
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                expanded.put(key, next); render();
                            }
                        }), Ui.lp(this, 6));
            } else if (shown >= PAGE_MAX) {
                TextView m = Ui.tv(this, "已到单组上限，用搜索或路径筛选缩小范围",
                        11, Ui.C_WARN, false);
                c.addView(m, Ui.lp(this, 6));
            }
            contentWrap.addView(c, Ui.lp(this, 10));
            idx++;
        }
        if (rendered == 0) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "当前筛选下没有匹配项", 14, Ui.C_WARN, true));
            c.addView(Ui.tv(this, "点「清除筛选」或切换类型", 12, Ui.C_SUB, false));
            contentWrap.addView(c, Ui.lp(this, 10));
        }
    }

    private void renderVideo() {
        List<Photo> vids = Grouper.onlyVideos(all);
        long bytes = 0, dur = 0;
        for (Photo p : vids) { bytes += p.size; dur += p.duration; }
        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "视频", 16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, vids.size() + " 个 · " + Ui.size(bytes)
                + " · 总时长 " + Ui.duration(dur), 12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        h.addView(t);
        h.addView(Ui.chip(this, "只看全部视频", false, new View.OnClickListener() {
            public void onClick(View v) {
                typeFilter = 2; tab = TAB_ALBUM; render();
            }
        }));
        contentWrap.addView(h, Ui.lp(this, 0));
        renderGroups(gVideo, "视频清理",
                "重复视频（逐字节校验）、体积最大、30 天前视频", true);
    }

    private void renderPath() {
        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "路径", 16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this,
                "按一级路径分组，显示本机真实路径。长按路径可选中复制；"
                        + "部分系统只提供相对路径。", 12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        h.addView(t);
        contentWrap.addView(h, Ui.lp(this, 0));

        List<Photo> vis = visibleAll();
        List<Stats.Dir> paths = Stats.byPath(vis);
        if (paths.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "当前筛选下没有文件", 14, Ui.C_WARN, true));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }
        int shownGroups = expanded.containsKey("pathGroups")
                ? expanded.get("pathGroups") : 6;
        for (int gi = 0; gi < Math.min(shownGroups, paths.size()); gi++) {
            final Stats.Dir d = paths.get(gi);
            final List<Photo> inPath = new ArrayList<Photo>();
            for (Photo p : vis) if (d.name.equals(p.topPath())) inPath.add(p);
            Collections.sort(inPath, BEST);

            LinearLayout c = Ui.card(this);
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.addView(Ui.tv(this, d.name, 14, Ui.C_TEXT, true),
                    new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            head.addView(Ui.tv(this, d.count + " 项 · " + Ui.size(d.bytes),
                    11, Ui.C_SUB, false));
            head.addView(Ui.small(this, "选整组", new View.OnClickListener() {
                public void onClick(View v) {
                    int n = Batch.setAll(inPath, true);
                    Ui.toast(MainActivity.this, "已选中 " + n + " 项");
                    render();
                }
            }));
            c.addView(head);
            c.addView(Ui.divider(this), Ui.lp(this, 10));

            final String key = "path#" + d.name;
            int shown = expanded.containsKey(key)
                    ? expanded.get(key) : Math.min(5, inPath.size());
            for (int i = 0; i < Math.min(shown, inPath.size()); i++) {
                final Photo p = inPath.get(i);
                final int idx = i;
                LinearLayout line = new LinearLayout(this);
                line.setOrientation(LinearLayout.VERTICAL);
                line.setPadding(0, Ui.dp(this, 8), 0, Ui.dp(this, 8));
                line.addView(Ui.tv(this, p.name, 12, Ui.C_TEXT, true));
                TextView path = Ui.tv(this, p.path(), 10, Ui.C_SUB, false);
                path.setTextIsSelectable(true);
                path.setSingleLine(true);
                path.setPadding(0, Ui.dp(this, 2), 0, 0);
                line.addView(path);
                line.addView(Ui.tv(this, Ui.size(p.size) + " · "
                        + Ui.date(p.dateAdded)
                        + (p.isVideo() ? " · " + Ui.duration(p.duration) : ""),
                        10, Ui.C_SUB, false));
                line.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Viewer.show(MainActivity.this, inPath, idx, viewerHost);
                    }
                });
                c.addView(line);
                c.addView(Ui.divider(this));
            }
            if (shown < inPath.size() && shown < PAGE_MAX) {
                final int next = Math.min(PAGE_MAX, shown + PAGE);
                c.addView(Ui.small(this, "展开更多（+" + (next - shown) + "）",
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                expanded.put(key, next); render();
                            }
                        }), Ui.lp(this, 8));
            }
            contentWrap.addView(c, Ui.lp(this, 10));
        }
        if (shownGroups < paths.size()) {
            final int next = Math.min(paths.size(), shownGroups + 6);
            contentWrap.addView(Ui.chip(this, "加载更多路径", false,
                    new View.OnClickListener() {
                        public void onClick(View v) {
                            expanded.put("pathGroups", next); render();
                        }
                    }), Ui.lp(this, 8));
        }
    }

    private void renderStore() {
        long[] k = Stats.byKind(all);
        List<Chart.Item> seg = new ArrayList<Chart.Item>();
        seg.add(new Chart.Item("图片", k[0], Ui.C_ACCENT));
        seg.add(new Chart.Item("视频", k[1], Ui.C_DANGER));

        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "存储", 16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, "仅统计本应用能读取到的图片与视频索引",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 10));
        h.addView(t);
        Chart.Segment s = new Chart.Segment(this);
        s.set(seg);
        h.addView(s);
        h.addView(pathRow("图片", k[0], (int) k[2], 1), Ui.lp(this, 10));
        h.addView(Ui.divider(this));
        h.addView(pathRow("视频", k[1], (int) k[3], 2), Ui.lp(this, 0));
        contentWrap.addView(h, Ui.lp(this, 0));

        LinearLayout bc = Ui.card(this);
        bc.addView(Ui.tv(this, "按路径占用 Top 6", 15, Ui.C_TEXT, true));
        List<Stats.Dir> dirs = Stats.byPath(all);
        List<Chart.Item> items = new ArrayList<Chart.Item>();
        int[] palette = {Ui.C_ACCENT, Ui.C_DANGER, Ui.C_WARN,
                Ui.C_ACCENT_SOFT, Ui.C_LOCK, Ui.C_SUB};
        for (int i = 0; i < Math.min(6, dirs.size()); i++) {
            Stats.Dir d = dirs.get(i);
            items.add(new Chart.Item(d.name, d.bytes, palette[i % palette.length]));
        }
        Chart.Bars bars = new Chart.Bars(this);
        bars.set(items);
        bc.addView(bars, Ui.lp(this, 8));
        contentWrap.addView(bc, Ui.lp(this, 10));

        LinearLayout mc = Ui.card(this);
        mc.addView(Ui.tv(this, "近 12 个月新增", 15, Ui.C_TEXT, true));
        String[] labels = new String[12];
        long[] months = Stats.last12(all, labels);
        Chart.Months ms = new Chart.Months(this);
        ms.set(months, labels);
        mc.addView(ms, Ui.lp(this, 8));
        contentWrap.addView(mc, Ui.lp(this, 10));

        LinearLayout sc = Ui.card(this);
        sc.addView(Ui.tv(this, "本次会话", 15, Ui.C_TEXT, true));
        String[] ss = {
                "共 " + all.size() + " 项 · " + Ui.size(totalBytes()),
                "重复 " + gExact.size() + " 组 · 相似 " + gSimilar.size() + " 组",
                "已选 " + selectedCount() + " 项 · 保留 " + lockedCount() + " 项",
                "筛选、标记与缩略图只存在于本次会话内存，退出即清空"
        };
        for (String x : ss) {
            TextView y = Ui.tv(this, x, 12, Ui.C_SUB, false);
            y.setPadding(0, Ui.dp(this, 5), 0, 0);
            sc.addView(y);
        }
        contentWrap.addView(sc, Ui.lp(this, 10));
    }

    private View pathRow(final String label, final long bytes, final int count,
                         final int targetType) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        View dot = new View(this);
        dot.setBackground(Ui.round(this,
                targetType == 1 ? Ui.C_ACCENT : Ui.C_DANGER,
                targetType == 1 ? Ui.C_ACCENT : Ui.C_DANGER, 4));
        l.addView(dot, new LinearLayout.LayoutParams(
                Ui.dp(this, 9), Ui.dp(this, 9)));
        TextView a = Ui.tv(this, "  " + label, 14, Ui.C_TEXT, false);
        l.addView(a, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        l.addView(Ui.tv(this, Ui.size(bytes) + " · " + count + " 项",
                12, Ui.C_SUB, false));
        l.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                typeFilter = targetType;
                tab = TAB_ALBUM;
                render();
            }
        });
        return l;
    }

    private void renderPending() {
        final List<Photo> sel = new ArrayList<Photo>();
        long bytes = 0;
        for (Photo p : all) if (p.selected) { sel.add(p); bytes += p.size; }

        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "待清理 " + sel.size() + " 项", 16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, "这里只是清单，点底部按钮后还会再确认一次，"
                + "并由系统移入回收站。", 12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 8));
        h.addView(t);
        long tot = totalBytes();
        h.addView(Ui.bar(this, tot == 0 ? 0f : (float) bytes / (float) tot,
                Ui.C_DANGER));
        TextView s = Ui.tv(this, "合计 " + Ui.size(bytes)
                + " · 单批上限 " + MAX_BATCH + " 项", 13, Ui.C_WARN, true);
        s.setPadding(0, Ui.dp(this, 8), 0, 0);
        h.addView(s);
        LinearLayout ops = new LinearLayout(this);
        ops.setOrientation(LinearLayout.HORIZONTAL);
        ops.addView(Ui.small(this, "全选当前", new View.OnClickListener() {
            public void onClick(View v) {
                int n = Batch.setAll(visibleSelected(), true);
                Ui.toast(MainActivity.this, "已选中 " + n + " 项");
                render();
            }
        }));
        ops.addView(Ui.small(this, "反选", new View.OnClickListener() {
            public void onClick(View v) {
                Batch.invert(visibleSelected());
                render();
            }
        }));
        ops.addView(Ui.small(this, "清空全部", new View.OnClickListener() {
            public void onClick(View v) {
                Batch.clear(all);
                render();
            }
        }));
        h.addView(ops, Ui.lp(this, 8));
        contentWrap.addView(h, Ui.lp(this, 0));

        if (sel.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "清单是空的，默认一项都不勾选",
                    14, Ui.C_ACCENT, true));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }
        List<Photo> vis = visibleSelected();
        int shown = expanded.containsKey("pending")
                ? expanded.get("pending") : Math.min(12, vis.size());
        LinearLayout c = Ui.card(this);
        if (vis.isEmpty()) {
            c.addView(Ui.tv(this, "当前筛选下没有待清理项", 14, Ui.C_WARN, true));
        } else {
            c.addView(grid(vis, Math.min(shown, vis.size()), "pending",
                    true, vis, 0));
            if (shown < vis.size() && shown < PAGE_MAX) {
                final int next = Math.min(PAGE_MAX, shown + PAGE);
                c.addView(Ui.small(this, "展开更多（+" + (next - shown) + "）",
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                expanded.put("pending", next); render();
                            }
                        }), Ui.lp(this, 8));
            }
        }
        contentWrap.addView(c, Ui.lp(this, 10));
    }

    private List<Photo> visibleSelected() {
        List<Photo> out = new ArrayList<Photo>();
        for (Photo p : all) if (p.selected && visible(p)) out.add(p);
        return out;
    }

    private void renderAbout() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.tv(this, "关于", 16, Ui.C_TEXT, true));
        String[] lines = {
                "· 不声明联网权限，源码里没有任何网络调用",
                "· 不上传文件、不读位置信息、不读剪贴板、不收集设备信息",
                "· 不写任何文件到磁盘，缩略图与大图只进内存",
                "· 默认一项都不勾选，可设为保留，删除前二次确认",
                "· 只调用系统「移入回收站」，30 天内可恢复",
                "· 无后台服务、无定时清理、无开机自启、无第三方 SDK"
        };
        for (String s : lines) {
            TextView t = Ui.tv(this, s, 12, Ui.C_SUB, false);
            t.setPadding(0, Ui.dp(this, 6), 0, 0);
            c.addView(t);
        }
        contentWrap.addView(c, Ui.lp(this, 0));

        LinearLayout p = Ui.card(this);
        p.addView(Ui.tv(this, "权限", 15, Ui.C_TEXT, true));
        TextView t = Ui.tv(this,
                "Android 13+：读取图片、读取视频。\n"
                        + "Android 8–12：读取外部存储（仅旧系统）。\n"
                        + "除此之外没有任何权限。清理视频必须能读到视频，"
                        + "这个权限只用于本机扫描。", 12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        p.addView(t);
        contentWrap.addView(p, Ui.lp(this, 10));

        LinearLayout e = Ui.card(this);
        e.addView(Ui.tv(this, "使用边界", 15, Ui.C_TEXT, true));
        String[] es = {
                "· Android 11 以下不代删，请到系统相册手动处理",
                "· 时间线按添加时间分组，不读取拍摄位置与 EXIF",
                "· 相似图片是视觉近似，必须放大确认",
                "· 部分系统只提供相对路径，不给绝对路径",
                "· 单批最多 200 项，路径、标记、筛选退出即清空",
                "· 本应用未在真机验证，请先只勾 1 项试一次回收站流程"
        };
        for (String s : es) {
            TextView y = Ui.tv(this, s, 12, Ui.C_SUB, false);
            y.setPadding(0, Ui.dp(this, 6), 0, 0);
            e.addView(y);
        }
        contentWrap.addView(e, Ui.lp(this, 10));
    }

    /** 分段选择器：一行标题 + 一组互斥小按钮。 */
    private final class Seg {
        final Button[] bs;
        int v = 0;
        Seg(String[] opts) {
            bs = new Button[opts.length];
            for (int i = 0; i < opts.length; i++) {
                final int k = i;
                bs[i] = Ui.chip(MainActivity.this, opts[i], i == 0, null);
                bs[i].setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { set(k); }
                });
                bs[i].setLayoutParams(new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
        }
        void set(int k) {
            v = k;
            for (int i = 0; i < bs.length; i++) {
                boolean on = (i == k);
                bs[i].setBackground(Ui.round(MainActivity.this,
                        on ? Ui.C_SEL : Ui.C_CARD,
                        on ? Ui.C_ACCENT : Ui.C_EDGE, 8));
                bs[i].setTextColor(on ? Ui.C_ACCENT : Ui.C_SUB);
                bs[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            }
        }
        LinearLayout view(String label) {
            LinearLayout l = new LinearLayout(MainActivity.this);
            l.setOrientation(LinearLayout.VERTICAL);
            l.addView(Ui.tv(MainActivity.this, label, 11, Ui.C_SUB, false));
            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Ui.dp(MainActivity.this, 5), 0, 0);
            for (Button b : bs) row.addView(b);
            l.addView(row);
            return l;
        }
    }

    private void batchDialog() {
        final Seg sDays = new Seg(new String[]{"不限", "30天前", "90天前", "1年前"});
        final Seg sSize = new Seg(new String[]{"不限", "1MB", "10MB", "50MB", "100MB"});
        final Seg sKind = new Seg(new String[]{"全部", "图片", "视频"});
        final Seg sOp = new Seg(new String[]{"加入待清理", "移出待清理"});
        final String[] rulePath = {""};

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(Ui.dp(this, 18), Ui.dp(this, 8),
                Ui.dp(this, 18), Ui.dp(this, 4));
        TextView tip = Ui.tv(this,
                "标记只改清单，不会删除。当前筛选 " + visibleAll().size()
                        + " 项，保留项始终跳过。", 12, Ui.C_SUB, false);
        tip.setPadding(0, 0, 0, Ui.dp(this, 10));
        box.addView(tip);

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        Button smart = Ui.action(this, "一键智能标记", Ui.C_ACCENT,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        int n = Batch.smart(gExact, gSimilar, gShot, gOldVideo);
                        Ui.toast(MainActivity.this, "已标记 " + n
                                + " 项，请到「待清理」复核");
                        render();
                    }
                });
        Button clear = Ui.action(this, "清空全部", Ui.C_CARD,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        int n = Batch.clear(all);
                        Ui.toast(MainActivity.this, "已清空 " + n + " 项");
                        render();
                    }
                });
        quick.addView(smart, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        quick.addView(clear, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(quick);
        box.addView(Ui.divider(this), Ui.lp(this, 12));

        box.addView(sDays.view("时间"), Ui.lp(this, 10));
        box.addView(sSize.view("最小体积"), Ui.lp(this, 10));
        box.addView(sKind.view("类型"), Ui.lp(this, 10));
        final Button[] pickPath = new Button[1];
        pickPath[0] = Ui.chip(this, "路径：全部", false,
                new View.OnClickListener() {
                    public void onClick(View v) {
                        final List<String> names = Stats.pathNames(all);
                        final String[] opts = new String[names.size() + 1];
                        opts[0] = "全部路径";
                        for (int i = 0; i < names.size(); i++) opts[i + 1] = names.get(i);
                        new AlertDialog.Builder(MainActivity.this)
                                .setTitle("选择路径")
                                .setItems(opts, new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d, int w) {
                                        rulePath[0] = (w == 0) ? "" : opts[w];
                                        pickPath[0].setText(w == 0 ? "路径：全部"
                                                : "路径：" + shortName(opts[w]));
                                    }
                                }).show();
                    }
                });
        box.addView(pickPath[0], Ui.lp(this, 10));
        box.addView(sOp.view("操作"), Ui.lp(this, 10));

        new AlertDialog.Builder(this)
                .setTitle("批量标记")
                .setView(box)
                .setNegativeButton("关闭", null)
                .setPositiveButton("应用规则", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        Batch.Rule r = new Batch.Rule();
                        r.days = new int[]{0, 30, 90, 365}[sDays.v];
                        r.minSize = new long[]{0, 1, 10, 50, 100}[sSize.v] * 1048576L;
                        r.kind = new int[]{-1, 0, 1}[sKind.v];
                        r.path = rulePath[0];
                        r.keyword = "";
                        r.add = (sOp.v == 0);
                        int n = Batch.apply(visibleAll(), r);
                        Ui.toast(MainActivity.this, (r.add ? "已加入 " : "已移出 ")
                                + n + " 项，请到「待清理」复核");
                        render();
                    }
                })
                .show();
    }

    private void dirDialog() {
        final List<String> names = Stats.dirNames(all);
        final String[] opts = new String[names.size() + 1];
        opts[0] = "全部相册目录";
        for (int i = 0; i < names.size(); i++) opts[i + 1] = names.get(i);
        new AlertDialog.Builder(this)
                .setTitle("相册目录")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        filterDir = (w == 0) ? "" : opts[w];
                        dayShow = DAY_INIT;
                        render();
                    }
                }).show();
    }

    private void pathDialog() {
        final List<String> names = Stats.pathNames(all);
        final String[] opts = new String[names.size() + 1];
        opts[0] = "全部路径";
        for (int i = 0; i < names.size(); i++) opts[i + 1] = names.get(i);
        new AlertDialog.Builder(this)
                .setTitle("按路径筛选")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        filterPath = (w == 0) ? "" : opts[w];
                        dayShow = DAY_INIT;
                        render();
                    }
                }).show();
    }

    private void sortDialog() {
        final String[] opts = {"最新优先", "体积最大", "文件名", "路径", "时长（视频）"};
        new AlertDialog.Builder(this)
                .setTitle("排序方式")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        sortMode = w;
                        render();
                    }
                }).show();
    }

    private void scopeDialog() {
        final String[] opts = {
                "最近 1500 张（推荐）", "全部图片", "大于 1 MB 的图片", "仅截图目录"
        };
        new AlertDialog.Builder(this)
                .setTitle("相似分析范围")
                .setItems(opts, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        simScope = w;
                        render();
                        computeSimilar();
                    }
                }).show();
    }

    private void confirmDelete() {
        final List<Photo> sel = new ArrayList<Photo>();
        int skipped = 0;
        for (Photo p : all) {
            if (!p.selected) continue;
            if (p.locked) { p.selected = false; skipped++; }
            else sel.add(p);
        }
        if (skipped > 0) Ui.toast(this, "已跳过 " + skipped + " 项保留文件");
        if (sel.isEmpty()) { Ui.toast(this, "还没有勾选任何项目"); render(); return; }
        if (sel.size() > MAX_BATCH) {
            Ui.toast(this, "一次最多 " + MAX_BATCH + " 项，请分批处理");
            return;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            Ui.toast(this, "系统低于 Android 11，请在系统相册手动删除");
            return;
        }
        long bytes = 0;
        for (Photo p : sel) bytes += p.size;
        new AlertDialog.Builder(this)
                .setTitle("移入系统回收站？")
                .setMessage("将 " + sel.size() + " 项（" + Ui.size(bytes)
                        + "）移入系统回收站。\n\n"
                        + "· 30 天内可在系统相册恢复\n"
                        + "· 本应用不会永久删除、不会上传任何数据\n"
                        + "· 系统还会再弹一次确认")
                .setNegativeButton("取消", null)
                .setPositiveButton("确认移入回收站",
                        new DialogInterface.OnClickListener() {
                            public void onClick(DialogInterface d, int w) { doDelete(sel); }
                        }).show();
    }

    private void doDelete(List<Photo> sel) {
        List<Uri> uris = new ArrayList<Uri>();
        for (Photo p : sel) uris.add(p.uri);
        try {
            PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(), uris);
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
                    : "已取消，未删除任何文件");
            scan();
        }
    }
}
