package net.lyu323.photoclean;

import android.content.ContentResolver;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** 分组引擎：先按元数据分桶，再只对必要对象解码，避免 O(n^2) 与全量解码。 */
public final class Grouper {

    public static final class Group {
        public final String title;
        public final int reason; // 0 精确 / 1 相似 / 2 大文件 / 3 老截图 / 4 老视频
        public final List<Photo> items = new ArrayList<Photo>();
        public Group(String t, int r) { title = t; reason = r; }
    }

    public interface Tick {
        void tick(int done, int total);
    }

    public interface Cancel {
        boolean cancelled();
    }

    private Grouper() {}

    private static final Comparator<Photo> NEWEST = new Comparator<Photo>() {
        public int compare(Photo a, Photo b) {
            if (a.dateAdded != b.dateAdded) return Long.compare(b.dateAdded, a.dateAdded);
            return Long.compare(b.size, a.size);
        }
    };

    public static List<Photo> onlyImages(List<Photo> all) {
        List<Photo> out = new ArrayList<Photo>();
        for (Photo p : all) if (!p.isVideo()) out.add(p);
        return out;
    }

    public static List<Photo> onlyVideos(List<Photo> all) {
        List<Photo> out = new ArrayList<Photo>();
        for (Photo p : all) if (p.isVideo()) out.add(p);
        return out;
    }

    /** 精确重复：先按 size 分桶，同大小才逐字节 MD5，最后按 MD5 成组。图片与视频都适用。 */
    public static List<Group> exact(ContentResolver cr, List<Photo> all, Tick cb) {
        Map<Long, List<Photo>> bySize = new HashMap<Long, List<Photo>>();
        for (Photo p : all) {
            if (p.size <= 0) continue;
            List<Photo> l = bySize.get(p.size);
            if (l == null) { l = new ArrayList<Photo>(); bySize.put(p.size, l); }
            l.add(p);
        }
        List<List<Photo>> todo = new ArrayList<List<Photo>>();
        for (List<Photo> l : bySize.values()) if (l.size() > 1) todo.add(l);

        int total = 0;
        for (List<Photo> l : todo) total += l.size();
        int done = 0;
        Map<String, List<Photo>> byMd5 = new HashMap<String, List<Photo>>();
        for (List<Photo> l : todo) {
            for (Photo p : l) {
                p.md5 = Hashes.md5(cr, p.uri);
                done++;
                if (cb != null && done % 20 == 0) cb.tick(done, total);
                if (p.md5 == null) continue;
                List<Photo> g = byMd5.get(p.md5);
                if (g == null) { g = new ArrayList<Photo>(); byMd5.put(p.md5, g); }
                g.add(p);
            }
        }
        if (cb != null) cb.tick(total, total);

        List<Group> out = new ArrayList<Group>();
        for (List<Photo> g : byMd5.values()) {
            if (g.size() < 2) continue;
            Collections.sort(g, NEWEST);
            boolean hasVideo = false;
            for (Photo p : g) if (p.isVideo()) hasVideo = true;
            Group gr = new Group((hasVideo ? "重复" : "内容完全相同") + " · "
                    + g.size() + " 项", 0);
            gr.items.addAll(g);
            out.add(gr);
        }
        Collections.sort(out, new Comparator<Group>() {
            public int compare(Group a, Group b) { return b.items.size() - a.items.size(); }
        });
        return out;
    }

    public static List<Group> similar(ContentResolver cr, List<Photo> all,
                                      int threshold, Tick cb) {
        return similar(cr, all, threshold, cb, null);
    }

    /** 相似图只对图片做 dHash；4 段 16bit LSH 分桶，把 O(n^2) 降到近似 O(n)。 */
    public static List<Group> similar(final ContentResolver cr, List<Photo> all,
                                      final int threshold, Tick cb,
                                      final Cancel cancel) {
        final int n = all.size();
        int threads = Math.min(4, Math.max(2, Runtime.getRuntime().availableProcessors()));
        ExecutorService es = Executors.newFixedThreadPool(threads);
        try {
            List<Future<?>> fs = new ArrayList<Future<?>>();
            for (int i = 0; i < n; i++) {
                if (cancel != null && cancel.cancelled()) break;
                final Photo p = all.get(i);
                fs.add(es.submit(new Callable<Object>() {
                    public Object call() {
                        if (cancel != null && cancel.cancelled()) return null;
                        p.dhash = Hashes.dHash(cr, p.uri);
                        p.dhashDone = (p.dhash != 0L);
                        return null;
                    }
                }));
            }
            int done = 0;
            for (Future<?> f : fs) {
                if (cancel != null && cancel.cancelled()) break;
                try { f.get(); } catch (Exception ignored) {}
                done++;
                if (cb != null && done % 20 == 0) cb.tick(done, n);
            }
        } finally {
            es.shutdownNow();
        }
        if (cb != null) cb.tick(n, n);
        if (cancel != null && cancel.cancelled()) return new ArrayList<Group>();

        final Map<Long, Integer> pos = new HashMap<Long, Integer>();
        for (int i = 0; i < n; i++) pos.put(all.get(i).id, i);

        List<Map<Integer, List<Photo>>> idx = new ArrayList<Map<Integer, List<Photo>>>();
        for (int s = 0; s < 4; s++) idx.add(new HashMap<Integer, List<Photo>>());
        for (Photo p : all) {
            if (!p.dhashDone) continue;
            for (int s = 0; s < 4; s++) {
                int key = (int) ((p.dhash >>> (s * 16)) & 0xffff);
                List<Photo> l = idx.get(s).get(key);
                if (l == null) { l = new ArrayList<Photo>(); idx.get(s).put(key, l); }
                l.add(p);
            }
        }

        int[] par = new int[n];
        for (int i = 0; i < n; i++) par[i] = i;
        for (int s = 0; s < 4; s++) {
            for (List<Photo> bucket : idx.get(s).values()) {
                if (bucket.size() < 2 || bucket.size() > 500) continue;
                for (int a = 0; a < bucket.size(); a++) {
                    Photo pa = bucket.get(a);
                    Integer ia = pos.get(pa.id);
                    if (ia == null) continue;
                    for (int b = a + 1; b < bucket.size(); b++) {
                        Photo pb = bucket.get(b);
                        Integer ib = pos.get(pb.id);
                        if (ib == null) continue;
                        if (Hashes.hamming(pa.dhash, pb.dhash) <= threshold) {
                            union(par, ia, ib);
                        }
                    }
                }
            }
        }

        Map<Integer, List<Photo>> comp = new HashMap<Integer, List<Photo>>();
        for (int i = 0; i < n; i++) {
            if (!all.get(i).dhashDone) continue;
            int r = find(par, i);
            List<Photo> l = comp.get(r);
            if (l == null) { l = new ArrayList<Photo>(); comp.put(r, l); }
            l.add(all.get(i));
        }
        List<Group> out = new ArrayList<Group>();
        for (List<Photo> l : comp.values()) {
            if (l.size() < 2) continue;
            Collections.sort(l, NEWEST);
            Group g = new Group("视觉相似 · " + l.size() + " 张", 1);
            g.items.addAll(l);
            out.add(g);
        }
        Collections.sort(out, new Comparator<Group>() {
            public int compare(Group a, Group b) { return b.items.size() - a.items.size(); }
        });
        return out;
    }

    private static int find(int[] p, int x) {
        while (p[x] != x) { p[x] = p[p[x]]; x = p[x]; }
        return x;
    }

    private static void union(int[] p, int a, int b) {
        int ra = find(p, a), rb = find(p, b);
        if (ra != rb) p[rb] = ra;
    }

    /** 体积最大的 top 项（图片 + 视频混合）。 */
    public static List<Group> large(List<Photo> all, int top) {
        List<Photo> l = new ArrayList<Photo>(all);
        Collections.sort(l, new Comparator<Photo>() {
            public int compare(Photo a, Photo b) { return Long.compare(b.size, a.size); }
        });
        List<Group> out = new ArrayList<Group>();
        int k = Math.min(top, l.size());
        if (k == 0) return out;
        Group g = new Group("体积最大的 " + k + " 项", 2);
        g.items.addAll(l.subList(0, k));
        out.add(g);
        return out;
    }

    /** 30 天前的截图：只按目录名与时间筛，不解码、不默认勾选。 */
    public static List<Group> oldScreenshots(List<Photo> all, int days) {
        long cutoff = System.currentTimeMillis() / 1000L - (long) days * 86400L;
        List<Photo> l = new ArrayList<Photo>();
        for (Photo p : all) {
            if (p.isVideo()) continue;
            String b = (p.bucket + " " + p.relPath + " " + p.name).toLowerCase();
            boolean shot = b.contains("screenshot") || b.contains("screenshots")
                    || b.contains("截屏") || b.contains("截图");
            if (shot && p.dateAdded > 0 && p.dateAdded < cutoff) l.add(p);
        }
        List<Group> out = new ArrayList<Group>();
        if (l.isEmpty()) return out;
        Collections.sort(l, NEWEST);
        Group g = new Group(days + " 天前的截图 · " + l.size() + " 张", 3);
        g.items.addAll(l);
        out.add(g);
        return out;
    }

    /** 30 天前的视频，单独成组，方便优先释放空间。 */
    public static List<Group> oldVideos(List<Photo> all, int days) {
        long cutoff = System.currentTimeMillis() / 1000L - (long) days * 86400L;
        List<Photo> l = new ArrayList<Photo>();
        for (Photo p : all) {
            if (!p.isVideo()) continue;
            if (p.dateAdded > 0 && p.dateAdded < cutoff) l.add(p);
        }
        List<Group> out = new ArrayList<Group>();
        if (l.isEmpty()) return out;
        Collections.sort(l, NEWEST);
        Group g = new Group(days + " 天前的视频 · " + l.size() + " 个", 4);
        g.items.addAll(l);
        out.add(g);
        return out;
    }
}
