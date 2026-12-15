package com.nurz.light;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue ENABLED;
    public static final ModConfigSpec.DoubleValue SHADOW_STRENGTH;
    public static final ModConfigSpec.DoubleValue COLOR_STRENGTH;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        ENABLED = b.define("enabled", true);
        SHADOW_STRENGTH = b.defineInRange("shadowStrength", 0.70, 0.0, 1.0);
        COLOR_STRENGTH = b.defineInRange("colorStrength", 0.65, 0.0, 1.0);
        SPEC = b.build();
    }

    private Config() {
    }
}
