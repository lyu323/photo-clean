package net.lyu323.photoclean;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 批量标记引擎：只改内存里的 selected 标记，从不删除任何文件。
 * 所有操作都跳过 locked（保留）项，默认零勾选的红线不变。
 */
public final class Batch {

    public static final class Rule {
        public int days = 0;          // 0 不限 / 30 / 90 / 365 天前
        public long minSize = 0L;     // 最小体积
        public int kind = -1;         // -1 全部 / 0 图片 / 1 视频
        public String path = "";      // 一级路径，空 = 全部
        public String keyword = "";   // 文件名或路径包含
        public boolean add = true;    // true 加入待清理 / false 移出
    }

    private static final Comparator<Photo> BEST = new Comparator<Photo>() {
        public int compare(Photo a, Photo b) {
            if (a.dateAdded != b.dateAdded) return Long.compare(b.dateAdded, a.dateAdded);
            return Long.compare(b.size, a.size);
        }
    };

    private Batch() {}

    /** 保留每组最新的一张（跳过保留项），其余标为待清理。 */
    public static int keepBest(Grouper.Group g) {
        List<Photo> l = new ArrayList<Photo>(g.items);
        Collections.sort(l, BEST);
        int keep = -1;
        for (int i = 0; i < l.size(); i++) {
            if (!l.get(i).locked) { keep = i; break; }
        }
        int n = 0;
        for (int i = 0; i < l.size(); i++) {
            Photo p = l.get(i);
            if (p.locked) { p.selected = false; continue; }
            boolean want = (i != keep);
            if (want && !p.selected) n++;
            p.selected = want;
        }
        return n;
    }

    /**
     * 一键智能标记：重复组 + 相似组的非最佳项 + 老截图 + 老视频（仅大于 20MB）。
     * 大文件/大视频不自动标记，避免误伤珍贵原件。
     */
    public static int smart(List<Grouper.Group> exact,
                            List<Grouper.Group> similar,
                            List<Grouper.Group> shots,
                            List<Grouper.Group> oldVideos) {
        int n = 0;
        for (Grouper.Group g : exact) n += keepBest(g);
        for (Grouper.Group g : similar) n += keepBest(g);
        for (Grouper.Group g : shots) {
            for (Photo p : g.items) {
                if (p.locked) { p.selected = false; continue; }
                if (!p.selected) n++;
                p.selected = true;
            }
        }
        for (Grouper.Group g : oldVideos) {
            for (Photo p : g.items) {
                if (p.locked) { p.selected = false; continue; }
                if (p.size < 20L * 1048576L) continue;
                if (!p.selected) n++;
                p.selected = true;
            }
        }
        return n;
    }

    /** 按规则批量加入 / 移出待清理，返回本次实际改变的项数。 */
    public static int apply(List<Photo> all, Rule r) {
        long cutoff = System.currentTimeMillis() / 1000L - (long) r.days * 86400L;
        String kw = r.keyword.toLowerCase();
        int n = 0;
        for (Photo p : all) {
            if (p.locked) { p.selected = false; continue; }
            if (r.days > 0 && (p.dateAdded <= 0 || p.dateAdded >= cutoff)) continue;
            if (r.minSize > 0 && p.size < r.minSize) continue;
            if (r.kind == 0 && p.isVideo()) continue;
            if (r.kind == 1 && !p.isVideo()) continue;
            if (r.path.length() > 0 && !r.path.equals(p.topPath())) continue;
            if (kw.length() > 0 && !(p.name.toLowerCase().contains(kw)
                    || p.path().toLowerCase().contains(kw))) continue;
            boolean want = r.add;
            if (p.selected != want) { p.selected = want; n++; }
        }
        return n;
    }

    /** 对指定列表全选 / 全不选，跳过保留项。 */
    public static int setAll(List<Photo> list, boolean on) {
        int n = 0;
        for (Photo p : list) {
            if (p.locked) { p.selected = false; continue; }
            if (p.selected != on) { p.selected = on; n++; }
        }
        return n;
    }

    public static int invert(List<Photo> list) {
        int n = 0;
        for (Photo p : list) {
            if (p.locked) { p.selected = false; continue; }
            p.selected = !p.selected;
            n++;
        }
        return n;
    }

    public static int clear(List<Photo> all) {
        int n = 0;
        for (Photo p : all) if (p.selected) { p.selected = false; n++; }
        return n;
    }
}
