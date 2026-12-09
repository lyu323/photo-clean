package net.lyu323.photoclean;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 全部基于内存中的 MediaStore 元数据聚合，不读 EXIF、不读位置、不写文件。 */
public final class Stats {

    public static final class Dir {
        public final String name;
        public long bytes;
        public int count;
        Dir(String n) { name = n; }
    }

    /** 相册时间线：一个自然日一组，按时间倒序。 */
    public static final class Day {
        public final String key;      // yyyyMMdd
        public final String label;    // 今天 / 昨天 / M月D日 周X
        public final List<Photo> items = new ArrayList<Photo>();
        public long bytes;
        Day(String k, String l) { key = k; label = l; }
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
     * 按「添加时间」的自然日分组，倒序。
     * 只按 dateAdded 的秒数转本机日历，不读 EXIF 拍摄时间、不联网对时。
     */
    public static List<Day> byDay(List<Photo> src) {
        List<Photo> all = new ArrayList<Photo>(src);
        Collections.sort(all, new Comparator<Photo>() {
            public int compare(Photo a, Photo b) {
                return Long.compare(b.dateAdded, a.dateAdded);
            }
        });
        Calendar now = Calendar.getInstance();
        long today = dayKey(now);
        Calendar yest = Calendar.getInstance();
        yest.add(Calendar.DAY_OF_MONTH, -1);
        long yesterday = dayKey(yest);

        Map<String, Day> map = new LinkedHashMap<String, Day>();
        SimpleDateFormat md = new SimpleDateFormat("M月d日", Locale.CHINA);
        SimpleDateFormat w = new SimpleDateFormat("EEE", Locale.CHINA);
        Calendar cal = Calendar.getInstance();
        for (Photo p : all) {
            cal.setTimeInMillis(p.dateAdded * 1000L);
            long k = dayKey(cal);
            String key = String.valueOf(k);
            Day d = map.get(key);
            if (d == null) {
                String label;
                if (k == today) label = "今天";
                else if (k == yesterday) label = "昨天";
                else label = md.format(cal.getTime()) + " · " + w.format(cal.getTime());
                d = new Day(key, label);
                map.put(key, d);
            }
            d.items.add(p);
            d.bytes += p.size;
        }
        return new ArrayList<Day>(map.values());
    }

    private static long dayKey(Calendar c) {
        return (long) c.get(Calendar.YEAR) * 10000L
                + (c.get(Calendar.MONTH) + 1) * 100L
                + c.get(Calendar.DAY_OF_MONTH);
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
