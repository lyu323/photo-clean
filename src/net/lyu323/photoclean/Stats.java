package net.lyu323.photoclean;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 全部基于内存中的 MediaStore 元数据聚合，不读 EXIF、不读位置、不写文件。 */
public final class Stats {

    public static final class Dir {
        public final String name;
        public long bytes;
        public int count;
        Dir(String n) { name = n; }
    }

    private Stats() {}

    public static List<Dir> byDir(List<Photo> all) {
        Map<String, Dir> m = new HashMap<String, Dir>();
        for (Photo p : all) {
            String k = (p.bucket == null || p.bucket.length() == 0) ? "其他" : p.bucket;
            Dir d = m.get(k);
            if (d == null) { d = new Dir(k); m.put(k, d); }
            d.bytes += p.size;
            d.count++;
        }
        List<Dir> out = new ArrayList<Dir>(m.values());
        Collections.sort(out, new Comparator<Dir>() {
            public int compare(Dir a, Dir b) { return Long.compare(b.bytes, a.bytes); }
        });
        return out;
    }

    public static List<String> dirNames(List<Photo> all) {
        List<String> out = new ArrayList<String>();
        for (Dir d : byDir(all)) out.add(d.name);
        return out;
    }

    /**
     * 最近 12 个自然月的新增张数。labels 输出 "M月"，下标 11 = 本月。
     * 用本机默认时区与日历，不联网对时。
     */
    public static long[] last12(List<Photo> all, String[] labels) {
        long[] out = new long[12];
        Calendar now = Calendar.getInstance();
        int curY = now.get(Calendar.YEAR);
        int curM = now.get(Calendar.MONTH);
        Calendar cal = Calendar.getInstance();
        for (int i = 0; i < 12; i++) {
            cal.set(curY, curM - (11 - i), 1, 0, 0, 0);
            int y = cal.get(Calendar.YEAR);
            int mo = cal.get(Calendar.MONTH);
            labels[i] = (mo + 1) + "月";
            cal.add(Calendar.MONTH, 1);
            int ny = cal.get(Calendar.YEAR);
            int nm = cal.get(Calendar.MONTH);
            long start = millis(y, mo);
            long end = millis(ny, nm);
            for (Photo p : all) {
                long ms = p.dateAdded * 1000L;
                if (ms >= start && ms < end) out[i]++;
            }
        }
        return out;
    }

    private static long millis(int y, int m) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m, 1, 0, 0, 0);
        return c.getTimeInMillis();
    }
}
