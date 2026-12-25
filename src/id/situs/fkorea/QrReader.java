package id.situs.fkorea;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Finds and reads the QR code of the web page's remote control in a camera picture. It reads only
 * the one kind that page makes (qrSvg in ../fkorea-web/index.html): version 2, level M, bytes.
 */
public class QrReader {
    private static final int N = 25;          // modules on a side
    private static final int WORDS = 44;      // of which 28 are data
    private static final int CHECKS = 16;

    /** The middle of one of the three big corner squares. */
    private static class Corner {
        double x, y, size; // size: pixels per module
        int count = 1;
    }

    private final int w, h;
    private final boolean[] dark;

    private QrReader(boolean[] dark, int w, int h) {
        this.dark = dark;
        this.w = w;
        this.h = h;
    }

    /** The text of the code, or null. `gray` holds at least w * h bytes of brightness, row by row. */
    public static String read(byte[] gray, int w, int h) {
        long[] sums = new long[(w + 1) * (h + 1)];
        for (int y = 0; y < h; y++) {
            long row = 0;
            for (int x = 0; x < w; x++) {
                row += gray[y * w + x] & 255;
                sums[(y + 1) * (w + 1) + x + 1] = sums[y * (w + 1) + x + 1] + row;
            }
        }
        int side = Math.min(w, h);
        for (int window : new int[]{side / 5, side / 12, side * 2}) {
            String text = new QrReader(darker(gray, sums, w, h, window), w, h).read();
            if (text != null) return text;
        }
        return null;
    }

    /** Which pixels are darker than what is around them. */
    private static boolean[] darker(byte[] gray, long[] sums, int w, int h, int window) {
        boolean[] out = new boolean[w * h];
        int r = Math.max(4, window / 2);
        for (int y = 0; y < h; y++) {
            int y0 = Math.max(0, y - r), y1 = Math.min(h, y + r + 1);
            for (int x = 0; x < w; x++) {
                int x0 = Math.max(0, x - r), x1 = Math.min(w, x + r + 1);
                long sum = sums[y1 * (w + 1) + x1] - sums[y0 * (w + 1) + x1] - sums[y1 * (w + 1) + x0] + sums[y0 * (w + 1) + x0];
                long area = (long) (x1 - x0) * (y1 - y0);
                out[y * w + x] = ((gray[y * w + x] & 255) + 6) * area < sum;
            }
        }
        return out;
    }

    private boolean at(double x, double y) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        return ix >= 0 && iy >= 0 && ix < w && iy < h && dark[iy * w + ix];
    }

    private String read() {
        List<Corner> found = corners();
        found.sort((a, b) -> b.count - a.count);
        if (found.size() > 9) found = found.subList(0, 9);
        for (int i = 0; i < found.size(); i++)
            for (int j = i + 1; j < found.size(); j++)
                for (int k = j + 1; k < found.size(); k++) {
                    String text = tryCorners(found.get(i), found.get(j), found.get(k));
                    if (text != null) return text;
                }
        return null;
    }

    // --- Finding the corners: dark and light in the proportion 1:1:3:1:1, across and down

    private List<Corner> corners() {
        List<Corner> found = new ArrayList<>();
        int[] runs = new int[5];
        for (int y = 0; y < h; y += 2) {
            java.util.Arrays.fill(runs, 0);
            boolean now = false;
            int length = 0;
            for (int x = 0; x <= w; x++) {
                boolean d = x < w && dark[y * w + x];
                if (x < w && d == now) {
                    length++;
                    continue;
                }
                System.arraycopy(runs, 1, runs, 0, 4);
                runs[4] = length;
                if (now && isCorner(runs)) check(found, x - runs[4] - runs[3] - runs[2] / 2.0, y + 0.5);
                now = d;
                length = 1;
            }
        }
        return found;
    }

    private static double total(int[] r) {
        return r[0] + r[1] + r[2] + r[3] + r[4];
    }

    private static boolean isCorner(int[] r) {
        double m = total(r) / 7, slack = m * 0.6;
        return m >= 1.2 && Math.abs(r[0] - m) < slack && Math.abs(r[1] - m) < slack && Math.abs(r[2] - 3 * m) < 2 * slack
                && Math.abs(r[3] - m) < slack && Math.abs(r[4] - m) < slack;
    }

    private void check(List<Corner> found, double x, double y) {
        double[] down = across(x, y, 0, 1);
        if (down == null) return;
        y += down[0];
        double[] side = across(x, y, 1, 0);
        if (side == null) return;
        x += side[0];
        if (Math.max(down[1], side[1]) > 1.8 * Math.min(down[1], side[1])) return;
        double size = (down[1] + side[1]) / 2;
        for (Corner c : found) {
            if (Math.hypot(c.x - x, c.y - y) < 2.5 * c.size) {
                c.x = (c.x * c.count + x) / (c.count + 1);
                c.y = (c.y * c.count + y) / (c.count + 1);
                c.size = (c.size * c.count + size) / (c.count + 1);
                c.count++;
                return;
            }
        }
        Corner c = new Corner();
        c.x = x;
        c.y = y;
        c.size = size;
        found.add(c);
    }

    /** Measures a corner from a point in its middle: how far off the middle that is, and the module size. */
    private double[] across(double x, double y, int dx, int dy) {
        if (!at(x, y)) return null;
        int[] runs = new int[5];
        int[] ends = new int[2];
        for (int way = 0; way < 2; way++) {
            int sign = way == 0 ? -1 : 1, step = way == 0 ? 1 : 0;
            for (int part = 0; part < 3; part++) {
                boolean want = part != 1;
                int n = 0;
                while (n < Math.max(w, h)) {
                    double px = x + sign * step * dx, py = y + sign * step * dy;
                    if (px < 0 || py < 0 || px >= w || py >= h || at(px, py) != want) break;
                    n++;
                    step++;
                }
                if (n == 0) return null;
                runs[2 + sign * part] += n;
                if (part == 0) ends[way] = n;
            }
        }
        if (!isCorner(runs)) return null;
        return new double[]{(ends[1] - ends[0] - 1) / 2.0, total(runs) / 7};
    }

    // --- Reading the modules

    private String tryCorners(Corner a, Corner b, Corner c) {
        double ab = Math.hypot(a.x - b.x, a.y - b.y), bc = Math.hypot(b.x - c.x, b.y - c.y), ac = Math.hypot(a.x - c.x, a.y - c.y);
        // top left is opposite the longest side
        Corner tl = a, tr = b, bl = c;
        double longest = bc, one = ab, two = ac;
        if (ac >= ab && ac >= bc) {
            tl = b;
            tr = a;
            longest = ac;
            two = bc;
        } else if (ab >= bc && ab >= ac) {
            tl = c;
            tr = a;
            bl = b;
            longest = ab;
            one = ac;
            two = bc;
        }
        if (Math.min(one, two) < 0.55 * Math.max(one, two)) return null;
        double square = longest * longest / (one * one + two * two);
        if (square < 0.6 || square > 1.5) return null;
        double small = Math.min(a.size, Math.min(b.size, c.size)), big = Math.max(a.size, Math.max(b.size, c.size));
        double modules = (one + two) / 2 / ((a.size + b.size + c.size) / 3);
        if (big > 2 * small || modules < 9 || modules > 27) return null;
        if ((tr.x - tl.x) * (bl.y - tl.y) - (tr.y - tl.y) * (bl.x - tl.x) < 0) {
            Corner t = tr;
            tr = bl;
            bl = t;
        }

        double ux = (tr.x - tl.x) / 18, uy = (tr.y - tl.y) / 18, vx = (bl.x - tl.x) / 18, vy = (bl.y - tl.y) / 18;
        double flatX = tl.x + 15 * (ux + vx), flatY = tl.y + 15 * (uy + vy);
        // The small square near the fourth corner says how the code is tilted.
        double best = 0, bestX = flatX, bestY = flatY;
        for (double i = -5; i <= 5; i += 0.25) {
            for (double j = -5; j <= 5; j += 0.25) {
                double x = flatX + i * ux + j * vx, y = flatY + i * uy + j * vy;
                int same = 0;
                for (int my = -2; my <= 2; my++)
                    for (int mx = -2; mx <= 2; mx++)
                        if (at(x + mx * ux + my * vx, y + mx * uy + my * vy) == (Math.max(Math.abs(mx), Math.abs(my)) != 1)) same++;
                double score = same - 0.1 * Math.hypot(i, j);
                if (score > best) {
                    best = score;
                    bestX = x;
                    bestY = y;
                }
            }
        }
        String text = sample(tl, tr, bl, bestX, bestY);
        return text != null ? text : sample(tl, tr, bl, flatX, flatY);
    }

    private String sample(Corner tl, Corner tr, Corner bl, double ax, double ay) {
        double[] p = perspective(new double[][]{{3.5, 3.5, tl.x, tl.y}, {21.5, 3.5, tr.x, tr.y}, {3.5, 21.5, bl.x, bl.y}, {18.5, 18.5, ax, ay}});
        if (p == null) return null;
        boolean[][] m = new boolean[N][N];
        for (int y = 0; y < N; y++) {
            for (int x = 0; x < N; x++) {
                int votes = 0;
                for (int i = -1; i <= 1; i++) {
                    for (int j = -1; j <= 1; j++) {
                        double mx = x + 0.5 + i * 0.2, my = y + 0.5 + j * 0.2, d = p[6] * mx + p[7] * my + 1;
                        if (at((p[0] * mx + p[1] * my + p[2]) / d, (p[3] * mx + p[4] * my + p[5]) / d)) votes++;
                    }
                }
                m[y][x] = votes > 4;
            }
        }
        return decode(m);
    }

    /** The eight numbers that turn a place in the code into one in the picture. Rows: code x, y, picture x, y. */
    private static double[] perspective(double[][] points) {
        double[][] a = new double[8][];
        for (int i = 0; i < 4; i++) {
            double x = points[i][0], y = points[i][1], px = points[i][2], py = points[i][3];
            a[2 * i] = new double[]{x, y, 1, 0, 0, 0, -x * px, -y * px, px};
            a[2 * i + 1] = new double[]{0, 0, 0, x, y, 1, -x * py, -y * py, py};
        }
        for (int c = 0; c < 8; c++) {
            int top = c;
            for (int r = c + 1; r < 8; r++) if (Math.abs(a[r][c]) > Math.abs(a[top][c])) top = r;
            double[] t = a[c];
            a[c] = a[top];
            a[top] = t;
            if (Math.abs(a[c][c]) < 1e-9) return null;
            for (int r = 0; r < 8; r++) {
                if (r == c) continue;
                double f = a[r][c] / a[c][c];
                for (int k = c; k < 9; k++) a[r][k] -= f * a[c][k];
            }
        }
        double[] out = new double[8];
        for (int i = 0; i < 8; i++) out[i] = a[i][8] / a[i][i];
        return out;
    }

    // --- From modules to text

    static String decode(boolean[][] m) {
        int mask = maskOf(m);
        if (mask < 0) return null;
        int[] words = new int[WORDS];
        int n = 0;
        boolean up = true;
        for (int right = N - 1; right > 0; right -= 2, up = !up) {
            if (right == 6) right--;
            for (int i = 0; i < N; i++) {
                int y = up ? N - 1 - i : i;
                for (int x = right; x > right - 2; x--) {
                    if (isFixed(x, y) || n >= WORDS * 8) continue;
                    if (m[y][x] != masked(mask, x, y)) words[n / 8] |= 128 >> (n % 8);
                    n++;
                }
            }
        }
        if (!repair(words) || words[0] >> 4 != 4) return null;
        int length = (words[0] & 15) << 4 | words[1] >> 4;
        if (length > 26) return null;
        byte[] text = new byte[length];
        for (int i = 0; i < length; i++) text[i] = (byte) ((words[i + 1] & 15) << 4 | words[i + 2] >> 4);
        return new String(text, StandardCharsets.UTF_8);
    }

    private static boolean isFixed(int x, int y) {
        return x == 6 || y == 6 || (x < 9 && y < 9) || (x >= N - 8 && y < 9) || (x < 9 && y >= N - 8) || (Math.abs(x - 18) <= 2 && Math.abs(y - 18) <= 2);
    }

    private static boolean masked(int mask, int x, int y) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0;
            case 6: return (x * y % 2 + x * y % 3) % 2 == 0;
            default: return ((x + y) % 2 + x * y % 3) % 2 == 0;
        }
    }

    /** Which mask the code says it uses; it says so twice. */
    private static int maskOf(boolean[][] m) {
        int one = 0, two = 0;
        for (int i = 0; i < 15; i++) {
            boolean a = i < 6 ? m[i][8] : i < 8 ? m[i + 1][8] : i == 8 ? m[8][7] : m[8][14 - i];
            boolean b = i < 8 ? m[8][N - 1 - i] : m[N - 15 + i][8];
            if (a) one |= 1 << i;
            if (b) two |= 1 << i;
        }
        for (int mask = 0; mask < 8; mask++) { // level M is 00
            int rest = mask << 10;
            for (int i = 14; i >= 10; i--) if ((rest >> i & 1) != 0) rest ^= 0x537 << (i - 10);
            int want = (mask << 10 | rest) ^ 0x5412;
            if (Math.min(Integer.bitCount(one ^ want), Integer.bitCount(two ^ want)) <= 3) return mask;
        }
        return -1;
    }

    // --- Reed-Solomon: repairs up to 8 wrong words

    private static final int[] EXP = new int[512], LOG = new int[256];

    static {
        for (int i = 0, x = 1; i < 255; i++) {
            EXP[i] = EXP[i + 255] = x;
            LOG[x] = i;
            x <<= 1;
            if (x > 255) x ^= 0x11D;
        }
    }

    private static int mul(int a, int b) {
        return a == 0 || b == 0 ? 0 : EXP[LOG[a] + LOG[b]];
    }

    private static int inverse(int a) {
        return EXP[255 - LOG[a]];
    }

    /** The value of a polynomial, lowest power first. */
    private static int value(int[] poly, int x) {
        int r = 0;
        for (int i = poly.length - 1; i >= 0; i--) r = mul(r, x) ^ poly[i];
        return r;
    }

    private static int[] syndromes(int[] words) {
        int[] s = new int[CHECKS];
        for (int i = 0; i < CHECKS; i++) for (int word : words) s[i] = mul(s[i], EXP[i]) ^ word;
        return s;
    }

    private static boolean clean(int[] syndromes) {
        for (int s : syndromes) if (s != 0) return false;
        return true;
    }

    private static boolean repair(int[] words) {
        int[] s = syndromes(words);
        if (clean(s)) return true;
        // Berlekamp-Massey: the polynomial whose roots say where the errors are
        int[] where = new int[CHECKS + 1], before = new int[CHECKS + 1];
        where[0] = before[0] = 1;
        int errors = 0, gap = 1, last = 1;
        for (int n = 0; n < CHECKS; n++) {
            int d = s[n];
            for (int i = 1; i <= errors; i++) d ^= mul(where[i], s[n - i]);
            if (d == 0) {
                gap++;
                continue;
            }
            int[] old = where.clone();
            int f = mul(d, inverse(last));
            for (int i = gap; i <= CHECKS; i++) where[i] ^= mul(f, before[i - gap]);
            if (2 * errors <= n) {
                errors = n + 1 - errors;
                before = old;
                last = d;
                gap = 1;
            } else gap++;
        }
        if (errors > CHECKS / 2) return false;
        int[] size = new int[CHECKS]; // s * where
        for (int i = 0; i < CHECKS; i++) for (int j = 0; j <= i; j++) size[i] ^= mul(s[j], where[i - j]);
        int[] slope = new int[CHECKS];
        for (int i = 1; i <= CHECKS; i += 2) slope[i - 1] = where[i];
        int fixed = 0;
        for (int i = 0; i < words.length; i++) {
            int power = words.length - 1 - i, back = EXP[(255 - power) % 255];
            if (value(where, back) != 0) continue;
            int d = value(slope, back);
            if (d == 0) return false;
            words[i] ^= mul(EXP[power], mul(value(size, back), inverse(d)));
            fixed++;
        }
        return fixed == errors && clean(syndromes(words));
    }
}
