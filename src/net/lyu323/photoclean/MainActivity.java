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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 相册清理主界面。
 * 设计原则：默认零勾选、逐组复核、可本地预览、删除前二次确认、
 * 最终只调用系统「移入回收站」。不后台运行、不自动清理、不永久删除。
 */
public class MainActivity extends Activity {

    private static final int REQ_PERM = 1001;
    private static final int REQ_DELETE = 1002;
    private static final int MAX_BATCH = 200;
    private static final String[] TABS =
            {"概览", "完全相同", "相似图", "大文件", "老截图", "待清理"};

    private final List<Photo> all = new ArrayList<Photo>();
    private final List<Grouper.Group> gExact = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gSimilar = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gLarge = new ArrayList<Grouper.Group>();
    private final List<Grouper.Group> gShot = new ArrayList<Grouper.Group>();
    private final Set<String> expanded = new HashSet<String>();
    private boolean exactDone = false;
    private boolean similarDone = false;
    private boolean busy = false;
    private int tab = 0;
    private int threshold = 6;

    private LinearLayout contentWrap;
    private TextView stat;
    private TextView status;
    private ProgressBar bar;
    private Button btnDelete;
    private final Button[] tabBtns = new Button[TABS.length];
    private final Handler ui = new Handler(Looper.getMainLooper());
    private ExecutorService pool;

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
        buildUi();
        ensurePermission();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (pool != null) pool.shutdownNow();
    }

    private void buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Ui.C_BG);
        root.setPadding(Ui.dp(this, 14), Ui.dp(this, 16),
                Ui.dp(this, 14), Ui.dp(this, 12));

        root.addView(Ui.tv(this, "相册清理", 22, Ui.C_TEXT, true));
        TextView sub = Ui.tv(this,
                "纯本地 · 零联网 · 零上传 · 只进系统回收站", 12, Ui.C_SUB, false);
        sub.setPadding(0, Ui.dp(this, 2), 0, Ui.dp(this, 12));
        root.addView(sub);

        LinearLayout statCard = Ui.card(this);
        stat = Ui.tv(this, "尚未扫描", 14, Ui.C_TEXT, true);
        status = Ui.tv(this, "等待授权", 12, Ui.C_SUB, false);
        status.setPadding(0, Ui.dp(this, 4), 0, 0);
        statCard.addView(stat);
        statCard.addView(status);
        root.addView(statCard, Ui.lp(this, 0));

        bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        bar.setProgress(0);
        bar.setVisibility(View.GONE);
        root.addView(bar, Ui.lp(this, 8));

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackground(Ui.round(this, Ui.C_CARD, Ui.C_EDGE, 12));
        tabs.setPadding(Ui.dp(this, 4), Ui.dp(this, 4),
                Ui.dp(this, 4), Ui.dp(this, 4));
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(TABS[i]);
            b.setTextSize(10);
            b.setAllCaps(false);
            b.setMinWidth(0);
            b.setMinHeight(0);
            b.setPadding(Ui.dp(this, 2), Ui.dp(this, 8),
                    Ui.dp(this, 2), Ui.dp(this, 8));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { tab = idx; render(); }
            });
            tabs.addView(b, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabBtns[i] = b;
        }
        root.addView(tabs, Ui.lp(this, 10));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        contentWrap = new LinearLayout(this);
        contentWrap.setOrientation(LinearLayout.VERTICAL);
        sv.addView(contentWrap, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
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
        status.setText("正在读取相册索引（只读元数据，不解码、不上传）…");
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        all.clear();
        gExact.clear();
        gSimilar.clear();
        gLarge.clear();
        gShot.clear();
        expanded.clear();
        exactDone = false;
        similarDone = false;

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
                        status.setText("扫描完成 · 共 " + all.size()
                                + " 张 · 全程在本机，零联网");
                        render();
                    }
                });
            }
        });
    }

    private void computeSimilar() {
        if (busy) {
            Ui.toast(this, "正在处理上一项，稍等一下");
            return;
        }
        if (all.isEmpty()) {
            Ui.toast(this, "请先扫描相册");
            return;
        }
        busy = true;
        similarDone = false;
        status.setText("正在计算感知哈希（采样解码 + 分桶索引 + 并发受限）…");
        bar.setVisibility(View.VISIBLE);
        bar.setProgress(0);
        final ContentResolver cr = getContentResolver();
        final int th = threshold;
        pool.execute(new Runnable() {
            public void run() {
                final List<Grouper.Group> r = Grouper.similar(cr, all, th,
                        new Grouper.Tick() {
                            public void tick(final int d, final int t) {
                                ui.post(new Runnable() {
                                    public void run() {
                                        bar.setProgress(t == 0 ? 100 : d * 100 / t);
                                        status.setText("感知哈希 " + d + " / " + t);
                                    }
                                });
                            }
                        });
                ui.post(new Runnable() {
                    public void run() {
                        gSimilar.clear();
                        gSimilar.addAll(r);
                        similarDone = true;
                        busy = false;
                        bar.setVisibility(View.GONE);
                        status.setText("相似分析完成 · " + gSimilar.size() + " 组");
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

    private void updateCounts() {
        int sel = selectedCount();
        stat.setText("共 " + all.size() + " 张 · " + Ui.size(totalBytes())
                + " ｜ 已勾选 " + sel + " 张");
        btnDelete.setText("🗑 回收站 (" + sel + ")");
    }

    private void render() {
        for (int i = 0; i < tabBtns.length; i++) {
            boolean on = (i == tab);
            tabBtns[i].setBackground(
                    Ui.round(this, on ? Ui.C_SEL : Ui.C_CARD,
                            on ? Ui.C_ACCENT : Ui.C_EDGE, 10));
            tabBtns[i].setTextColor(on ? Ui.C_ACCENT : Ui.C_SUB);
            tabBtns[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        updateCounts();
        contentWrap.removeAllViews();

        switch (tab) {
            case 0:
                renderOverview();
                break;
            case 1:
                renderGroups(gExact, "完全相同",
                        "按大小分桶后逐字节校验，只有内容完全一致才成组", exactDone);
                break;
            case 2:
                renderThreshold();
                renderGroups(gSimilar, "相似图",
                        "dHash 感知哈希 + 4 段分桶索引，距离 ≤ " + threshold, similarDone);
                break;
            case 3:
                renderGroups(gLarge, "大文件",
                        "按体积排序，方便先处理最占空间的；默认不勾选", true);
                break;
            case 4:
                renderGroups(gShot, "30 天前截图",
                        "仅按目录名与添加时间筛选，不解码、不默认勾选", true);
                break;
            default:
                renderPending();
                break;
        }
    }

    private void renderOverview() {
        LinearLayout c = Ui.card(this);
        c.addView(Ui.tv(this, "安全承诺", 16, Ui.C_ACCENT, true));
        String[] lines = {
                "· 不申请 INTERNET 权限，源码里没有任何网络调用",
                "· 不上传照片、不读 EXIF 位置、不读剪贴板、不收集设备信息",
                "· 全部计算在本机内存完成，退出即清空；allowBackup=false",
                "· 默认一张都不勾选，删除前必须二次确认",
                "· 只调用系统「移入回收站」，30 天内可恢复，绝不永久删除",
                "· 无后台服务、无定时清理、无开机自启、无第三方 SDK"
        };
        for (String s : lines) {
            TextView t = Ui.tv(this, s, 12, Ui.C_SUB, false);
            t.setPadding(0, Ui.dp(this, 5), 0, 0);
            c.addView(t);
        }
        contentWrap.addView(c, Ui.lp(this, 10));

        addStatCard("完全相同", gExact,
                exactDone ? "内容逐字节一致" : "扫描后自动生成");
        addStatCard("相似图", gSimilar,
                similarDone ? "dHash 距离 ≤ " + threshold : "点底部「⚡ 分析相似」开始");
        addStatCard("大文件", gLarge, "体积 Top 40");
        addStatCard("老截图", gShot, "30 天前");

        LinearLayout hint = Ui.card(this);
        hint.addView(Ui.tv(this, "怎么做到不误删", 15, Ui.C_TEXT, true));
        TextView t = Ui.tv(this,
                "1) 先在各分组里点「保留最佳·标其余」，或自己逐张勾选\n"
                        + "2) 点任意一行的文字可本地放大预览，确认是哪张\n"
                        + "3) 到「待清理」复核清单，再点底部回收站按钮\n"
                        + "4) 系统还会再弹一次确认，删除进的是系统回收站",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 6), 0, 0);
        hint.addView(t);
        contentWrap.addView(hint, Ui.lp(this, 10));
    }

    private void addStatCard(String name, List<Grouper.Group> groups, String note) {
        long bytes = 0;
        for (Grouper.Group g : groups) bytes += sumMinusOne(g);
        LinearLayout c = Ui.card(this);
        c.addView(Ui.tv(this, name + " · " + groups.size() + " 组",
                16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this, note + " ｜ 预计可释放 " + Ui.size(bytes),
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        c.addView(t);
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
        c.addView(row, Ui.lp(this, 6));
        contentWrap.addView(c, Ui.lp(this, 10));
    }

    private void renderGroups(List<Grouper.Group> groups, final String title,
                              String note, boolean ready) {
        LinearLayout head = Ui.card(this);
        head.addView(Ui.tv(this, title, 16, Ui.C_TEXT, true));
        TextView n = Ui.tv(this, note, 12, Ui.C_SUB, false);
        n.setPadding(0, Ui.dp(this, 4), 0, 0);
        head.addView(n);
        if (!ready) {
            TextView w = Ui.tv(this, "尚未分析，点底部「⚡ 分析相似」",
                    12, Ui.C_WARN, false);
            w.setPadding(0, Ui.dp(this, 6), 0, 0);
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

        int gi = 0;
        for (int idx = 0; idx < groups.size(); idx++) {
            final Grouper.Group g = groups.get(idx);
            final String key = title + "#" + gi;
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this,
                    g.title + " · 可释放 " + Ui.size(sumMinusOne(g)),
                    15, Ui.C_TEXT, true));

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
            c.addView(ops, Ui.lp(this, 6));

            boolean open = expanded.contains(key);
            int limit = open ? g.items.size() : Math.min(6, g.items.size());
            for (int i = 0; i < limit; i++) c.addView(row(g.items.get(i)));
            if (g.items.size() > 6) {
                final boolean isOpen = open;
                c.addView(Ui.small(this,
                        isOpen ? "收起" : ("展开其余 " + (g.items.size() - 6) + " 张"),
                        new View.OnClickListener() {
                            public void onClick(View v) {
                                if (isOpen) expanded.remove(key);
                                else expanded.add(key);
                                render();
                            }
                        }), Ui.lp(this, 4));
            }
            contentWrap.addView(c, Ui.lp(this, 10));
            gi++;
        }
    }

    private View row(final Photo p) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, Ui.dp(this, 5), 0, Ui.dp(this, 5));

        CheckBox cb = new CheckBox(this);
        cb.setChecked(p.selected);
        cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean on) {
                p.selected = on;
                updateCounts();
            }
        });
        r.addView(cb);

        LinearLayout txt = new LinearLayout(this);
        txt.setOrientation(LinearLayout.VERTICAL);
        txt.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView n = Ui.tv(this, p.name, 13,
                p.selected ? Ui.C_DANGER : Ui.C_TEXT, false);
        n.setSingleLine(true);
        TextView d = Ui.tv(this,
                Ui.size(p.size) + " · " + Ui.date(p.dateAdded)
                        + (p.width > 0 ? " · " + p.width + "×" + p.height : "")
                        + " · " + p.bucket,
                11, Ui.C_SUB, false);
        txt.addView(n);
        txt.addView(d);
        txt.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { preview(p); }
        });
        r.addView(txt);
        return r;
    }

    private void keepBest(Grouper.Group g) {
        List<Photo> l = new ArrayList<Photo>(g.items);
        Collections.sort(l, BEST);
        for (int i = 0; i < l.size(); i++) l.get(i).selected = (i > 0);
    }

    private void renderPending() {
        List<Photo> sel = new ArrayList<Photo>();
        for (Photo p : all) if (p.selected) sel.add(p);

        LinearLayout h = Ui.card(this);
        h.addView(Ui.tv(this, "待清理清单 · " + sel.size() + " 张",
                16, Ui.C_TEXT, true));
        TextView t = Ui.tv(this,
                "这里只是清单，不会删除任何东西。点底部按钮后，"
                        + "本 App 会再确认一次，并由系统弹窗移入回收站。",
                12, Ui.C_SUB, false);
        t.setPadding(0, Ui.dp(this, 4), 0, 0);
        h.addView(t);
        contentWrap.addView(h, Ui.lp(this, 0));

        if (sel.isEmpty()) {
            LinearLayout c = Ui.card(this);
            c.addView(Ui.tv(this, "清单是空的 · 默认一张都不勾选",
                    14, Ui.C_ACCENT, true));
            contentWrap.addView(c, Ui.lp(this, 10));
            return;
        }
        LinearLayout c = Ui.card(this);
        for (Photo p : sel) c.addView(row(p));
        contentWrap.addView(c, Ui.lp(this, 10));
    }

    /** 本地大图预览：只读本机 Uri，采样解码，不写文件、不上传。 */
    private void preview(Photo p) {
        AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setTitle(p.name);
        b.setMessage(Ui.size(p.size) + " · " + Ui.date(p.dateAdded)
                + "\n" + p.bucket);
        ImageView iv = new ImageView(this);
        iv.setPadding(8, 8, 8, 8);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(Ui.dp(this, 380));
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        Bitmap bm = loadSampled(p.uri, 720);
        if (bm != null) iv.setImageBitmap(bm);
        else iv.setImageResource(android.R.drawable.ic_menu_gallery);
        b.setView(iv);
        b.setPositiveButton("关闭", null);
        b.show();
    }

    private Bitmap loadSampled(Uri uri, int target) {
        ContentResolver cr = getContentResolver();
        try {
            BitmapFactory.Options p = new BitmapFactory.Options();
            p.inJustDecodeBounds = true;
            InputStream in = cr.openInputStream(uri);
            if (in == null) return null;
            BitmapFactory.decodeStream(in, null, p);
            in.close();
            int max = Math.max(p.outWidth, p.outHeight);
            int s = 1;
            while (max / (s * 2) > target && s < 32) s *= 2;
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inSampleSize = s;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            InputStream in2 = cr.openInputStream(uri);
            if (in2 == null) return null;
            Bitmap bm = BitmapFactory.decodeStream(in2, null, o);
            in2.close();
            return bm;
        } catch (Exception e) {
            return null;
        }
    }

    private void confirmDelete() {
        final List<Photo> sel = new ArrayList<Photo>();
        for (Photo p : all) if (p.selected) sel.add(p);
        if (sel.isEmpty()) {
            Ui.toast(this, "还没有勾选任何照片");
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
