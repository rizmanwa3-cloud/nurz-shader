package com.nurz.light;

/** Warna cahaya berdasarkan nama blok, supaya blok dari mod lain juga ikut terbaca. */
public final class LightColors {
    private LightColors() {
    }

    public static int forBlock(String path) {
        if (path.contains("soul") || path.contains("sculk")) return 0x35A8FF;
        if (path.contains("redstone_lamp")) return 0xFFC873;
        if (path.contains("redstone")) return 0xFF2414;
        if (path.contains("sea_lantern") || path.contains("conduit")) return 0x86DCFF;
        if (path.contains("verdant_froglight")) return 0x62FF72;
        if (path.contains("pearlescent_froglight")) return 0xFF72E8;
        if (path.contains("ochre_froglight")) return 0xFFC53C;
        if (path.contains("shroomlight")) return 0xFF7E2C;
        if (path.contains("lava") || path.contains("magma")) return 0xFF5A0C;
        if (path.equals("fire")) return 0xFF7418;
        if (path.contains("amethyst")) return 0xA952FF;
        if (path.contains("portal") || path.contains("crying") || path.contains("respawn")) return 0x9A24FF;
        if (path.contains("end_rod")) return 0xD6CCFF;
        if (path.contains("beacon")) return 0xE8F2FF;
        if (path.contains("glow_lichen") || path.contains("sea_pickle")) return 0x9CFFC0;
        if (path.contains("glowstone")) return 0xFFC873;
        return 0xFFB066; // obor, lentera, dan lainnya
    }
}
