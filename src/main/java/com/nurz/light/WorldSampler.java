package com.nurz.light;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.BeaconBeamBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Menyalin dunia sedikit demi sedikit tiap tick, lalu menghitung cahaya di thread latar. */
public final class WorldSampler {
    private static final int SLICES_PER_TICK = 6;
    private static final int SNAP = 8;

    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "NURZ Light baker");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });
    private final AtomicReference<LightBaker.Result> ready = new AtomicReference<>();
    private final AtomicBoolean baking = new AtomicBoolean();
    private final LightBaker baker = new LightBaker();

    private ClientLevel level;
    private LightBaker.Snapshot snapshot;
    private int slice;
    private long lastFingerprint;
    private volatile int generation;

    /** Hasil baru untuk diunggah ke GPU, atau null. */
    public LightBaker.Result poll() {
        return ready.getAndSet(null);
    }

    /** Naik setiap ganti dunia, supaya hasil lama tidak dipakai. */
    public int generation() {
        return generation;
    }

    public void tick(Minecraft mc) {
        if (mc.level != level) {
            level = mc.level;
            snapshot = null;
            lastFingerprint = 0;
            ready.set(null);
            generation++;
        }
        if (level == null || mc.player == null || baking.get()) {
            return;
        }
        if (snapshot == null) {
            BlockPos center = mc.gameRenderer.getMainCamera().getBlockPosition();
            snapshot = new LightBaker.Snapshot(
                    snap(center.getX()) - LightBaker.SX / 2,
                    snap(center.getY()) - LightBaker.SY / 2,
                    snap(center.getZ()) - LightBaker.SZ / 2);
            slice = 0;
        }
        int end = Math.min(LightBaker.SZ, slice + SLICES_PER_TICK);
        for (; slice < end; slice++) {
            copySlice(snapshot, slice);
        }
        if (slice < LightBaker.SZ) {
            return;
        }
        LightBaker.Snapshot done = snapshot;
        snapshot = null;
        long fingerprint = done.fingerprint();
        if (fingerprint == lastFingerprint) {
            return; // tidak ada yang berubah: tidak perlu dihitung ulang
        }
        lastFingerprint = fingerprint;
        int current = generation;
        baking.set(true);
        worker.execute(() -> {
            try {
                LightBaker.Result result = baker.bake(done);
                if (current == generation) {
                    ready.set(result);
                }
            } catch (Throwable error) {
                NurzLight.LOG.error("Gagal menghitung cahaya", error);
            } finally {
                baking.set(false);
            }
        });
    }

    private static int snap(int value) {
        return Math.floorDiv(value + SNAP / 2, SNAP) * SNAP;
    }

    private void copySlice(LightBaker.Snapshot s, int z) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < LightBaker.SY; y++) {
            for (int x = 0; x < LightBaker.SX; x++) {
                pos.set(s.originX + x, s.originY + y, s.originZ + z);
                int i = LightBaker.Snapshot.index(x, y, z);
                BlockState state = level.getBlockState(pos);
                s.blockLight[i] = (byte) level.getBrightness(LightLayer.BLOCK, pos);
                s.skyLight[i] = (byte) level.getBrightness(LightLayer.SKY, pos);
                if (state.isAir()) {
                    continue;
                }
                int emission = state.getLightEmission(level, pos);
                if (emission > 0) {
                    s.emission[i] = (byte) Math.min(15, emission);
                    s.color[i] = LightColors.forBlock(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
                }
                if (state.isSolidRender(level, pos)) {
                    s.kind[i] = LightBaker.SOLID;
                } else if (emission == 0 && state.getBlock() instanceof BeaconBeamBlock glass) {
                    int dye = glass.getColor().ordinal();
                    s.kind[i] = (byte) (LightBaker.GLASS + dye);
                    s.glassColors[dye] = glass.getColor().getTextureDiffuseColor();
                }
            }
        }
    }
}
