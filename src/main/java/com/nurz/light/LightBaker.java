package com.nurz.light;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Menghitung cahaya berwarna + bayangan ke kisi 3D. Murni Java (tanpa Minecraft) supaya
 * bisa jalan di thread latar. Hanya dipanggil kalau ada blok yang berubah.
 */
public final class LightBaker {
    public static final int SX = 48, SY = 32, SZ = 48; // ukuran area dalam blok
    public static final int RES = 2;                   // sel cahaya per blok per sumbu
    public static final int LX = SX * RES, LY = SY * RES, LZ = SZ * RES;
    public static final int MAX_SOURCES = 96;

    public static final byte AIR = 0, SOLID = 1, GLASS = 2; // GLASS + indeks warna

    /** Salinan data dunia di sekitar pemain. Indeks: x + SX * (y + SY * z). */
    public static final class Snapshot {
        public final int originX, originY, originZ;
        public final byte[] kind = new byte[SX * SY * SZ];
        public final byte[] emission = new byte[SX * SY * SZ];
        public final int[] color = new int[SX * SY * SZ];
        public final byte[] blockLight = new byte[SX * SY * SZ];
        public final byte[] skyLight = new byte[SX * SY * SZ];
        public final int[] glassColors = new int[16];

        public Snapshot(int originX, int originY, int originZ) {
            this.originX = originX;
            this.originY = originY;
            this.originZ = originZ;
        }

        public static int index(int x, int y, int z) {
            return x + SX * (y + SY * z);
        }

        public long fingerprint() {
            long h = 31L * originX + originY;
            h = 31 * h + originZ;
            h = 31 * h + Arrays.hashCode(kind);
            h = 31 * h + Arrays.hashCode(emission);
            h = 31 * h + Arrays.hashCode(color);
            h = 31 * h + Arrays.hashCode(blockLight);
            return 31 * h + Arrays.hashCode(skyLight);
        }
    }

    public static final class Result {
        public final int originX, originY, originZ;
        public final byte[] light;   // RGBA, LX*LY*LZ: rgb = cahaya terlihat, a = tanpa bayangan
        public final byte[] vanilla; // RGBA, SX*SY*SZ: r = cahaya blok, g = cahaya langit
        public final int sources;

        Result(Snapshot s, byte[] light, byte[] vanilla, int sources) {
            this.originX = s.originX;
            this.originY = s.originY;
            this.originZ = s.originZ;
            this.light = light;
            this.vanilla = vanilla;
            this.sources = sources;
        }
    }

    private record Source(int x, int y, int z, int level, int color) {
    }

    private final float[] red = new float[LX * LY * LZ];
    private final float[] green = new float[LX * LY * LZ];
    private final float[] blue = new float[LX * LY * LZ];
    private final float[] potential = new float[LX * LY * LZ];
    private final float[] visible = new float[LX * LY * LZ];
    private final float[] tint = new float[3];

    public Result bake(Snapshot s) {
        Arrays.fill(red, 0);
        Arrays.fill(green, 0);
        Arrays.fill(blue, 0);
        Arrays.fill(potential, 0);
        Arrays.fill(visible, 0);
        List<Source> sources = collectSources(s);
        for (Source source : sources) {
            spread(s, source);
        }
        return new Result(s, packLight(), packVanilla(s), sources.size());
    }

    /** Sumber yang berdempetan (misalnya kolam lava) digabung per kotak 2x2x2. */
    private static List<Source> collectSources(Snapshot s) {
        Map<Long, Source> merged = new HashMap<>();
        for (int z = 0; z < SZ; z++) {
            for (int y = 0; y < SY; y++) {
                for (int x = 0; x < SX; x++) {
                    int i = Snapshot.index(x, y, z);
                    int level = s.emission[i];
                    if (level <= 0) continue;
                    long key = ((long) (x >> 1) << 48) | ((long) (y >> 1) << 40) | ((long) (z >> 1) << 32) | s.color[i];
                    Source old = merged.get(key);
                    if (old == null || old.level < level) {
                        merged.put(key, new Source(x, y, z, level, s.color[i]));
                    }
                }
            }
        }
        List<Source> list = new ArrayList<>(merged.values());
        list.sort(Comparator.<Source>comparingInt(a -> distanceToCenter(a))
                .thenComparingInt(Source::x).thenComparingInt(Source::y).thenComparingInt(Source::z));
        return list.size() > MAX_SOURCES ? list.subList(0, MAX_SOURCES) : list;
    }

    private static int distanceToCenter(Source a) {
        int dx = a.x - SX / 2, dy = a.y - SY / 2, dz = a.z - SZ / 2;
        return dx * dx + dy * dy + dz * dz;
    }

    private void spread(Snapshot s, Source src) {
        float ex = src.x + 0.5f, ey = src.y + 0.6f, ez = src.z + 0.5f;
        float cr = ((src.color >> 16) & 255) / 255f;
        float cg = ((src.color >> 8) & 255) / 255f;
        float cb = (src.color & 255) / 255f;
        int reach = src.level * RES;
        int minX = Math.max(0, src.x * RES - reach), maxX = Math.min(LX - 1, (src.x + 1) * RES + reach);
        int minY = Math.max(0, src.y * RES - reach), maxY = Math.min(LY - 1, (src.y + 1) * RES + reach);
        int minZ = Math.max(0, src.z * RES - reach), maxZ = Math.min(LZ - 1, (src.z + 1) * RES + reach);
        for (int z = minZ; z <= maxZ; z++) {
            float pz = (z + 0.5f) / RES;
            for (int y = minY; y <= maxY; y++) {
                float py = (y + 0.5f) / RES;
                for (int x = minX; x <= maxX; x++) {
                    float px = (x + 0.5f) / RES;
                    float dx = px - ex, dy = py - ey, dz = pz - ez;
                    float d2 = dx * dx + dy * dy + dz * dz;
                    if (d2 >= src.level * src.level) continue;
                    int bx = x / RES, by = y / RES, bz = z / RES;
                    boolean own = bx == src.x && by == src.y && bz == src.z;
                    if (!own && s.kind[Snapshot.index(bx, by, bz)] == SOLID) continue;
                    float strength = (src.level - (float) Math.sqrt(d2)) / 15f;
                    int i = x + LX * (y + LY * z);
                    if (strength > potential[i]) potential[i] = strength;
                    if (!trace(s, px, py, pz, ex, ey, ez, src)) continue;
                    float r = cr * tint[0], g = cg * tint[1], b = cb * tint[2];
                    float weight = strength * strength;
                    red[i] += r * weight;
                    green[i] += g * weight;
                    blue[i] += b * weight;
                    float seen = strength * Math.max(tint[0], Math.max(tint[1], tint[2]));
                    if (seen > visible[i]) visible[i] = seen;
                }
            }
        }
    }

    /** Jalan blok demi blok dari titik ke sumber. false = terhalang. Kaca mewarnai cahaya. */
    private boolean trace(Snapshot s, float px, float py, float pz, float ex, float ey, float ez, Source src) {
        tint[0] = tint[1] = tint[2] = 1f;
        int x = (int) px, y = (int) py, z = (int) pz;
        float dx = ex - px, dy = ey - py, dz = ez - pz;
        int sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1;
        float tdx = dx == 0 ? Float.MAX_VALUE : Math.abs(1f / dx);
        float tdy = dy == 0 ? Float.MAX_VALUE : Math.abs(1f / dy);
        float tdz = dz == 0 ? Float.MAX_VALUE : Math.abs(1f / dz);
        float tx = dx == 0 ? Float.MAX_VALUE : (dx > 0 ? x + 1 - px : px - x) * tdx;
        float ty = dy == 0 ? Float.MAX_VALUE : (dy > 0 ? y + 1 - py : py - y) * tdy;
        float tz = dz == 0 ? Float.MAX_VALUE : (dz > 0 ? z + 1 - pz : pz - z) * tdz;
        int lastGlass = -1;
        for (int step = 0; step < 48; step++) {
            if (x == src.x && y == src.y && z == src.z) return true;
            int kind = s.kind[Snapshot.index(x, y, z)];
            if (kind == SOLID) return false;
            if (kind >= GLASS && kind != lastGlass) {
                int c = s.glassColors[kind - GLASS];
                tint[0] *= 0.08f + 0.92f * ((c >> 16) & 255) / 255f;
                tint[1] *= 0.08f + 0.92f * ((c >> 8) & 255) / 255f;
                tint[2] *= 0.08f + 0.92f * (c & 255) / 255f;
            }
            lastGlass = kind >= GLASS ? kind : -1;
            if (tx <= ty && tx <= tz) {
                if (tx > 1) return true;
                x += sx;
                tx += tdx;
            } else if (ty <= tz) {
                if (ty > 1) return true;
                y += sy;
                ty += tdy;
            } else {
                if (tz > 1) return true;
                z += sz;
                tz += tdz;
            }
            if (x < 0 || y < 0 || z < 0 || x >= SX || y >= SY || z >= SZ) return true;
        }
        return true;
    }

    private byte[] packLight() {
        byte[] out = new byte[LX * LY * LZ * 4];
        for (int i = 0; i < LX * LY * LZ; i++) {
            float max = Math.max(red[i], Math.max(green[i], blue[i]));
            if (max > 0) {
                float scale = visible[i] / max;
                out[i * 4] = toByte(red[i] * scale);
                out[i * 4 + 1] = toByte(green[i] * scale);
                out[i * 4 + 2] = toByte(blue[i] * scale);
            }
            out[i * 4 + 3] = toByte(potential[i]);
        }
        return out;
    }

    /** Blok padat meminjam nilai tetangganya supaya tepi permukaan tidak gelap saat dihaluskan. */
    private static byte[] packVanilla(Snapshot s) {
        byte[] out = new byte[SX * SY * SZ * 4];
        int[][] around = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int z = 0; z < SZ; z++) {
            for (int y = 0; y < SY; y++) {
                for (int x = 0; x < SX; x++) {
                    int i = Snapshot.index(x, y, z);
                    int block = s.blockLight[i], sky = s.skyLight[i];
                    if (s.kind[i] == SOLID) {
                        for (int[] d : around) {
                            int nx = x + d[0], ny = y + d[1], nz = z + d[2];
                            if (nx < 0 || ny < 0 || nz < 0 || nx >= SX || ny >= SY || nz >= SZ) continue;
                            int n = Snapshot.index(nx, ny, nz);
                            block = Math.max(block, s.blockLight[n]);
                            sky = Math.max(sky, s.skyLight[n]);
                        }
                    }
                    out[i * 4] = (byte) (block * 17);
                    out[i * 4 + 1] = (byte) (sky * 17);
                    out[i * 4 + 3] = (byte) 255;
                }
            }
        }
        return out;
    }

    private static byte toByte(float v) {
        return (byte) Math.round(Math.max(0f, Math.min(1f, v)) * 255f);
    }
}
