/* Aktarıcı · © 2026 Ege Ertekin · GPL-3.0 (LICENSE) */
package tv.aktarici;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Apple ikili plist okuyucu/yazici. Tipler: Map, List, String, Long, Double, Boolean, byte[]. */
final class BPlist {
    private final byte[] d; private int offSize, refSize, table, count;
    private BPlist(byte[] d) { this.d = d; }

    static Map<?, ?> parseDict(byte[] d) {
        try {
            if (d.length < 40 || !new String(d, 0, 6, StandardCharsets.US_ASCII).equals("bplist")) return new LinkedHashMap<>();
            BPlist p = new BPlist(d); int t = d.length - 32;
            p.offSize = d[t + 6]; p.refSize = d[t + 7];
            p.count = (int) Util.be64(d, t + 8); p.table = (int) Util.be64(d, t + 24);
            Object o = p.read((int) Util.be64(d, t + 16), 0);
            return o instanceof Map ? (Map<?, ?>) o : new LinkedHashMap<>();
        } catch (RuntimeException e) { return new LinkedHashMap<>(); }
    }
    private long num(int o, int n) { long v = 0; while (n-- > 0) v = v << 8 | d[o++] & 255; return v; }

    private Object read(int ref, int depth) {
        if (ref < 0 || ref >= count || depth > 16) throw new IllegalArgumentException();
        int o = (int) num(table + ref * offSize, offSize), m = d[o] & 255, type = m >> 4, n = m & 15;
        o++;
        switch (type) {
            case 0: return n == 9 ? Boolean.TRUE : n == 8 ? Boolean.FALSE : null;
            case 1: { int len = 1 << n; return num(o + Math.max(0, len - 8), Math.min(len, 8)); }
            case 2: return n == 2 ? (Object) (double) Float.intBitsToFloat((int) num(o, 4)) : (Object) Double.longBitsToDouble(num(o, 8));
            case 3: return Double.longBitsToDouble(num(o, 8));
            case 8: return num(o, n + 1);
            default:
        }
        if (n == 15) { int len = 1 << (d[o] & 15); n = (int) num(o + 1, len); o += 1 + len; }
        if (n < 0 || n > d.length) throw new IllegalArgumentException();
        switch (type) {
            case 4: return java.util.Arrays.copyOfRange(d, o, o + n);
            case 5: return new String(d, o, n, StandardCharsets.UTF_8);
            case 6: return new String(d, o, n * 2, StandardCharsets.UTF_16BE);
            case 10: case 12: {
                List<Object> l = new ArrayList<>();
                for (int i = 0; i < n; i++) l.add(read((int) num(o + i * refSize, refSize), depth + 1));
                return l;
            }
            case 13: {
                Map<Object, Object> r = new LinkedHashMap<>();
                for (int i = 0; i < n; i++)
                    r.put(read((int) num(o + i * refSize, refSize), depth + 1), read((int) num(o + (n + i) * refSize, refSize), depth + 1));
                return r;
            }
            default: throw new IllegalArgumentException();
        }
    }

    // ---- yazma ----
    static byte[] write(Object root) {
        List<byte[]> objs = new ArrayList<>();
        add(root, objs);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] magic = "bplist00".getBytes(StandardCharsets.US_ASCII);
        o.write(magic, 0, 8);
        int[] off = new int[objs.size()];
        for (int i = 0; i < off.length; i++) { off[i] = o.size(); byte[] b = objs.get(i); o.write(b, 0, b.length); }
        int table = o.size();
        for (int x : off) put(o, x, 4);
        put(o, 0, 6); o.write(4); o.write(2);
        put(o, off.length, 8); put(o, 0, 8); put(o, table, 8);
        return o.toByteArray();
    }
    private static void put(ByteArrayOutputStream o, long v, int n) { while (n-- > 0) o.write((int) (v >>> (8 * n))); }
    private static void head(ByteArrayOutputStream o, int type, int n) {
        if (n < 15) o.write(type << 4 | n); else { o.write(type << 4 | 15); o.write(0x12); put(o, n, 4); }
    }
    private static int add(Object v, List<byte[]> objs) {
        int id = objs.size(); objs.add(null);
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (v instanceof Boolean) o.write((Boolean) v ? 9 : 8);
        else if (v instanceof Double) { o.write(0x23); put(o, Double.doubleToLongBits((Double) v), 8); }
        else if (v instanceof Number) {
            long x = ((Number) v).longValue();
            int e = x < 0 || x > 0xffffffffL ? 3 : x > 0xffff ? 2 : x > 0xff ? 1 : 0;
            o.write(0x10 | e); put(o, x, 1 << e);
        } else if (v instanceof byte[]) { byte[] b = (byte[]) v; head(o, 4, b.length); o.write(b, 0, b.length); }
        else if (v instanceof List) {
            List<?> l = (List<?>) v; head(o, 10, l.size());
            for (Object x : l) put(o, add(x, objs), 2);
        } else if (v instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) v; head(o, 13, m.size());
            for (Object k : m.keySet()) put(o, add(k, objs), 2);
            for (Object x : m.values()) put(o, add(x, objs), 2);
        } else {
            String s = String.valueOf(v); boolean ascii = true;
            for (int i = 0; i < s.length(); i++) ascii &= s.charAt(i) < 128;
            byte[] b = s.getBytes(ascii ? StandardCharsets.US_ASCII : StandardCharsets.UTF_16BE);
            head(o, ascii ? 5 : 6, s.length()); o.write(b, 0, b.length);
        }
        objs.set(id, o.toByteArray());
        return id;
    }
}
