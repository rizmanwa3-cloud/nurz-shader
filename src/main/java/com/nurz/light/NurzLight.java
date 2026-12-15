package com.nurz.light;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(value = NurzLight.ID, dist = Dist.CLIENT)
public final class NurzLight {
    public static final String ID = "nurzlight";
    public static final Logger LOG = LoggerFactory.getLogger("NURZ Light");

    private static final KeyMapping TOGGLE = new KeyMapping(
            "key.nurzlight.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.nurzlight");

    private final WorldSampler sampler = new WorldSampler();
    private final LightRenderer renderer = new LightRenderer();

    public NurzLight(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, Config.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        modBus.addListener((RegisterKeyMappingsEvent event) -> event.register(TOGGLE));
        NeoForge.EVENT_BUS.addListener(this::onTick);
        NeoForge.EVENT_BUS.addListener(this::onRender);
    }

    private void onTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        while (TOGGLE.consumeClick()) {
            boolean on = !Config.ENABLED.get();
            Config.ENABLED.set(on);
            Config.ENABLED.save();
            if (mc.player != null) {
                mc.player.displayClientMessage(Component.literal("NURZ Light: " + (on ? "ON" : "OFF")), true);
            }
        }
        if (Config.ENABLED.get() && !mc.isPaused()) {
            sampler.tick(mc);
        }
    }

    private void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || !Config.ENABLED.get()) {
            return;
        }
        renderer.render(event, sampler);
    }
}
