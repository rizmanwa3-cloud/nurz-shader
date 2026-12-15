package com.nurz.light;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Satu pass layar penuh setelah dunia digambar. Tidak memakai mixin dan tidak menyentuh
 * shader blok, jadi tidak bergantung pada Sodium.
 */
public final class LightRenderer {
    private int program;
    private int vertexArray;
    private int depthTexture;
    private int depthWidth;
    private int depthHeight;
    private int lightTexture;
    private int vanillaTexture;
    private boolean failed;
    private boolean hasData;
    private int originX, originY, originZ;
    private int generation = -1;

    private int uInverse, uOrigin, uSize, uDay, uShadow, uColor;
    private final float[] matrix = new float[16];

    public void render(RenderLevelStageEvent event, WorldSampler sampler) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (failed || level == null) {
            return;
        }
        if (generation != sampler.generation()) {
            generation = sampler.generation();
            hasData = false;
        }
        try {
            if (program == 0) {
                create();
            }
        } catch (Exception error) {
            failed = true;
            NurzLight.LOG.error("Shader gagal dibuat, efek dimatikan", error);
            return;
        }
        LightBaker.Result result = sampler.poll();
        if (result != null) {
            upload(result);
        }
        if (!hasData) {
            return;
        }
        draw(mc.getMainRenderTarget(), event, level);
    }

    private void draw(RenderTarget target, RenderLevelStageEvent event, ClientLevel level) {
        int width = target.width;
        int height = target.height;
        int previousProgram = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        int previousVertexArray = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        int previousActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);

        // salin kedalaman layar (tidak boleh dibaca langsung dari framebuffer yang sedang ditulis)
        GlStateManager._bindTexture(depthTexture);
        if (width != depthWidth || height != depthHeight) {
            depthWidth = width;
            depthHeight = height;
            GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL14.GL_DEPTH_COMPONENT24, width, height, 0,
                    GL11.GL_DEPTH_COMPONENT, GL11.GL_FLOAT, (ByteBuffer) null);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);

        target.bindWrite(true);
        GlStateManager._disableDepthTest();
        GlStateManager._depthMask(false);
        GlStateManager._disableCull();
        GlStateManager._enableBlend();
        // hasil = 2 * shader * layar, jadi 0.5 berarti tidak berubah
        GlStateManager._blendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_SRC_COLOR, GL11.GL_ZERO, GL11.GL_ONE);

        GlStateManager._glUseProgram(program);
        Vec3 camera = event.getCamera().getPosition();
        new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert().get(matrix);
        GL20.glUniformMatrix4fv(uInverse, false, matrix);
        GL20.glUniform3f(uOrigin, (float) (originX - camera.x), (float) (originY - camera.y), (float) (originZ - camera.z));
        GL20.glUniform3f(uSize, LightBaker.SX, LightBaker.SY, LightBaker.SZ);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float day = Math.max(0f, Math.min(1f, (level.getSkyDarken(partial) - 0.2f) / 0.8f));
        GL20.glUniform1f(uDay, day);
        GL20.glUniform1f(uShadow, Config.SHADOW_STRENGTH.get().floatValue());
        GL20.glUniform1f(uColor, Config.COLOR_STRENGTH.get().floatValue());

        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, lightTexture);
        GlStateManager._activeTexture(GL13.GL_TEXTURE2);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, vanillaTexture);
        GlStateManager._glBindVertexArray(vertexArray);
        GL11.glDrawArrays(GL11.GL_TRIANGLES, 0, 3);

        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        GlStateManager._activeTexture(GL13.GL_TEXTURE1);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GlStateManager._bindTexture(previousTexture);
        GlStateManager._activeTexture(previousActive);
        GlStateManager._glBindVertexArray(previousVertexArray);
        GlStateManager._glUseProgram(previousProgram);
        RenderSystem.defaultBlendFunc();
        GlStateManager._disableBlend();
        GlStateManager._enableCull();
        GlStateManager._depthMask(true);
        GlStateManager._enableDepthTest();
    }

    private void upload(LightBaker.Result result) {
        // Minecraft meninggalkan pengaturan unpack dari unggahan tekstur lain, jadi direset dulu
        GL21.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, 0);
        upload3d(lightTexture, result.light, LightBaker.LX, LightBaker.LY, LightBaker.LZ);
        upload3d(vanillaTexture, result.vanilla, LightBaker.SX, LightBaker.SY, LightBaker.SZ);
        originX = result.originX;
        originY = result.originY;
        originZ = result.originZ;
        hasData = true;
    }

    private static void upload3d(int texture, byte[] data, int x, int y, int z) {
        ByteBuffer buffer = MemoryUtil.memAlloc(data.length);
        try {
            buffer.put(data).flip();
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
            GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL11.GL_RGBA8, x, y, z, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buffer);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        } finally {
            MemoryUtil.memFree(buffer);
        }
    }

    private void create() throws IOException {
        int vertex = compile(GL20.GL_VERTEX_SHADER, "composite.vsh");
        int fragment = compile(GL20.GL_FRAGMENT_SHADER, "composite.fsh");
        int created = GL20.glCreateProgram();
        GL20.glAttachShader(created, vertex);
        GL20.glAttachShader(created, fragment);
        GL20.glLinkProgram(created);
        GL20.glDeleteShader(vertex);
        GL20.glDeleteShader(fragment);
        if (GL20.glGetProgrami(created, GL20.GL_LINK_STATUS) == 0) {
            throw new IllegalStateException(GL20.glGetProgramInfoLog(created));
        }
        int previous = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GlStateManager._glUseProgram(created);
        GL20.glUniform1i(GL20.glGetUniformLocation(created, "uDepth"), 0);
        GL20.glUniform1i(GL20.glGetUniformLocation(created, "uLight"), 1);
        GL20.glUniform1i(GL20.glGetUniformLocation(created, "uVanilla"), 2);
        GlStateManager._glUseProgram(previous);
        uInverse = GL20.glGetUniformLocation(created, "uInverseViewProjection");
        uOrigin = GL20.glGetUniformLocation(created, "uOrigin");
        uSize = GL20.glGetUniformLocation(created, "uSize");
        uDay = GL20.glGetUniformLocation(created, "uDay");
        uShadow = GL20.glGetUniformLocation(created, "uShadowStrength");
        uColor = GL20.glGetUniformLocation(created, "uColorStrength");
        vertexArray = GL30.glGenVertexArrays();

        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        depthTexture = GL11.glGenTextures();
        GlStateManager._bindTexture(depthTexture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GlStateManager._bindTexture(previousTexture);
        lightTexture = create3d();
        vanillaTexture = create3d();
        program = created;
    }

    private static int create3d() {
        int texture = GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, texture);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL12.GL_CLAMP_TO_EDGE);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        return texture;
    }

    private static int compile(int type, String name) throws IOException {
        String path = "/assets/nurzlight/shaders/" + name;
        String source;
        try (InputStream stream = LightRenderer.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IOException("Tidak ditemukan: " + path);
            }
            source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        int shader = GL20.glCreateShader(type);
        GL20.glShaderSource(shader, source);
        GL20.glCompileShader(shader);
        if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0) {
            throw new IllegalStateException(name + ": " + GL20.glGetShaderInfoLog(shader));
        }
        return shader;
    }
}
