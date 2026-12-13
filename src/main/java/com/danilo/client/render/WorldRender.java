package com.danilo.client.render;

import com.danilo.client.module.Module;
import com.danilo.client.module.Modules;
import com.mojang.blaze3d.systems.RenderSystem;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.BufferRenderer;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

public class WorldRender {

    public static void render(WorldRenderContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null || mc.player == null) return;
        MatrixStack ms = ctx.matrixStack();
        if (ms == null) return;
        Vec3d cam = ctx.camera().getPos();
        float td = ctx.tickDelta();

        if (Modules.HITBOX.enabled) drawHitboxes(mc, ms, cam, td);
        if (Modules.HEALTH.enabled) drawHealth(mc, ms, cam, td);
        CosmeticRender.render(mc, ms, cam, td);
        HitMarks.render(mc, ms, cam, td);
        Combat.renderTexts(mc, ms, cam, td);
    }

    // ---------- estado de render ----------
    static void begin3d(boolean depth) {
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
    }

    static void end3d() {
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    static double lerp(float td, double prev, double cur) {
        return MathHelper.lerp((double) td, prev, cur);
    }

    // ---------- hitbox ----------
    private static void drawHitboxes(MinecraftClient mc, MatrixStack ms, Vec3d cam, float td) {
        Module m = Modules.HITBOX;
        boolean all = m.b("todos");
        float th = m.f("grossura") * 0.006f;
        int r = (int) m.f("r"), g = (int) m.f("g"), b = (int) m.f("b"), a = (int) m.f("a");

        List<Box> boxes = new ArrayList<>();
        for (Entity e : mc.world.getEntities()) {
            if (e == mc.player || !(e instanceof LivingEntity)) continue;
            if (!all && !(e instanceof PlayerEntity)) continue;
            if (e.squaredDistanceTo(mc.player) > 128 * 128) continue;
            double ox = lerp(td, e.prevX, e.getX()) - e.getX();
            double oy = lerp(td, e.prevY, e.getY()) - e.getY();
            double oz = lerp(td, e.prevZ, e.getZ()) - e.getZ();
            boxes.add(e.getBoundingBox().offset(ox - cam.x, oy - cam.y, oz - cam.z));
        }
        if (boxes.isEmpty()) return;

        Matrix4f mat = ms.peek().getPositionMatrix();
        begin3d(!m.b("paredes"));
        BufferBuilder bb = Tessellator.getInstance().getBuffer();
        bb.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        for (Box box : boxes) box(bb, mat, box, th, r, g, b, a);
        BufferRenderer.drawWithGlobalProgram(bb.end());
        end3d();
    }

    private static void box(BufferBuilder bb, Matrix4f m, Box b, float th, int r, int g, int bl, int a) {
        double[] xs = {b.minX, b.maxX}, ys = {b.minY, b.maxY}, zs = {b.minZ, b.maxZ};
        for (int i = 0; i < 2; i++)
            for (int j = 0; j < 2; j++)
                for (int k = 0; k < 2; k++) {
                    if (i == 0) line(bb, m, xs[0], ys[j], zs[k], xs[1], ys[j], zs[k], th, r, g, bl, a);
                    if (j == 0) line(bb, m, xs[i], ys[0], zs[k], xs[i], ys[1], zs[k], th, r, g, bl, a);
                    if (k == 0) line(bb, m, xs[i], ys[j], zs[0], xs[i], ys[j], zs[1], th, r, g, bl, a);
                }
    }

    /** Linha grossa: um retangulo virado para a camera (as coordenadas ja sao relativas a camera). */
    static void line(BufferBuilder bb, Matrix4f m, double ax, double ay, double az,
                             double bx, double by, double bz, float th, int r, int g, int bl, int a) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double mx = (ax + bx) / 2, my = (ay + by) / 2, mz = (az + bz) / 2;
        double sx = dy * mz - dz * my, sy = dz * mx - dx * mz, sz = dx * my - dy * mx;
        double len = Math.sqrt(sx * sx + sy * sy + sz * sz);
        if (len < 1e-9) return;
        double k = th / 2.0 / len;
        sx *= k; sy *= k; sz *= k;
        bb.vertex(m, (float) (ax - sx), (float) (ay - sy), (float) (az - sz)).color(r, g, bl, a).next();
        bb.vertex(m, (float) (ax + sx), (float) (ay + sy), (float) (az + sz)).color(r, g, bl, a).next();
        bb.vertex(m, (float) (bx + sx), (float) (by + sy), (float) (bz + sz)).color(r, g, bl, a).next();
        bb.vertex(m, (float) (bx - sx), (float) (by - sy), (float) (bz - sz)).color(r, g, bl, a).next();
    }

    // ---------- barra de vida ----------
    private static final java.util.Map<java.util.UUID, float[]> ANIM = new java.util.HashMap<>(); // [0]=vida mostrada, [1]=rastro de dano
    private static long lastNs = System.nanoTime();
    private static final Identifier ICONS = new Identifier("textures/gui/icons.png");

    private static void drawHealth(MinecraftClient mc, MatrixStack ms, Vec3d cam, float td) {
        Module m = Modules.HEALTH;
        float w = m.f("largura"), h = m.f("altura");
        float scale = m.f("escala");
        int bgAlpha = (int) m.f("fundo");
        double maxDist = m.f("distancia");
        boolean through = m.b("paredes"), number = m.b("numero");
        boolean outline = m.b("contorno"), dyn = m.b("cor_dinamica"), trail = m.b("rastro_dano");
        boolean seg = m.b("segmentos"), icon = m.b("icone"), states = m.b("estados"), absorb = m.b("absorcao");
        TextRenderer tr = mc.textRenderer;
        VertexConsumerProvider.Immediate imm = mc.getBufferBuilders().getEntityVertexConsumers();

        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - lastNs) / 1_000_000_000f);
        lastNs = now;
        if (ANIM.size() > 256) ANIM.clear();

        for (Entity e : mc.world.getEntities()) {
            if (!(e instanceof PlayerEntity player) || e == mc.player) continue;
            if (player.isInvisible() || e.squaredDistanceTo(mc.player) > maxDist * maxDist) continue;

            float max = Math.max(1f, player.getMaxHealth());
            float hp = player.getHealth();
            float pct = MathHelper.clamp(hp / max, 0f, 1f);
            float[] a = ANIM.computeIfAbsent(e.getUuid(), k -> new float[]{pct, pct});
            // ao curar a barra enche devagar; ao levar dano, o branco vai sumindo
            a[0] = pct > a[0] ? a[0] + (pct - a[0]) * Math.min(1f, dt * 8f) : pct;
            a[1] = a[1] > pct ? Math.max(pct, a[1] - dt * 0.5f) : pct;
            float shown = a[0], ghost = a[1];

            double x = lerp(td, e.prevX, e.getX()) - cam.x;
            double y = lerp(td, e.prevY, e.getY()) + e.getHeight() + m.f("offset") - cam.y;
            double z = lerp(td, e.prevZ, e.getZ()) - cam.z;

            ms.push();
            ms.translate(x, y, z);
            ms.multiply(mc.getEntityRenderDispatcher().getRotation());
            float s = 0.025f * scale;
            ms.scale(-s, -s, s);
            Matrix4f mat = ms.peek().getPositionMatrix();

            // cores conforme o estado (igual ao All HUD Bars)
            int topC, botC;
            if (states && player.hasStatusEffect(StatusEffects.WITHER)) { topC = 0x5A5A5A; botC = 0x1E1E1E; }
            else if (states && player.hasStatusEffect(StatusEffects.POISON)) { topC = 0xBEC83C; botC = 0x788C14; }
            else if (states && player.getFrozenTicks() > 0) { topC = 0xAAE1FF; botC = 0x5AAAEB; }
            else if (dyn) {
                float hue = pct * 0.33f;
                topC = MathHelper.hsvToRgb(hue, 0.55f, 1.0f);
                botC = MathHelper.hsvToRgb(hue, 0.85f, 0.75f);
            } else {
                int cr = m.i("r"), cg = m.i("g"), cb = m.i("b");
                botC = (cr << 16) | (cg << 8) | cb;
                topC = (Math.min(255, cr + 70) << 16) | (Math.min(255, cg + 70) << 8) | Math.min(255, cb + 70);
            }

            float ic = icon ? h + 2 : 0, gap = icon ? 3 : 0;
            float gw = ic + gap + w;
            float x1 = -gw / 2 + ic + gap, x2 = x1 + w, y1 = -h, y2 = 0;

            begin3d(!through);
            BufferBuilder bb = Tessellator.getInstance().getBuffer();
            bb.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            // moldura (sem os cantinhos = parece arredondada)
            quad(bb, mat, x1, y1 - 1, x2, y1, 0, 0, 0, 120);
            quad(bb, mat, x1, y2, x2, y2 + 1, 0, 0, 0, 120);
            quad(bb, mat, x1 - 1, y1, x1, y2, 0, 0, 0, 120);
            quad(bb, mat, x2, y1, x2 + 1, y2, 0, 0, 0, 120);
            // fundo (o que falta de vida fica transparente)
            rquad(bb, mat, x1, y1, x2, y2, 10, 12, 14, bgAlpha);
            // rastro de dano
            if (trail && ghost > shown + 0.001f)
                quad(bb, mat, x1 + w * shown, y1, x1 + w * ghost, y2, 255, 255, 255, 190);
            // vida atual: degrade + brilho no topo
            if (shown > 0.001f) {
                float fx = x1 + w * shown;
                vrquad(bb, mat, x1, y1, fx, y2,
                        (topC >> 16) & 255, (topC >> 8) & 255, topC & 255,
                        (botC >> 16) & 255, (botC >> 8) & 255, botC & 255, 235);
                if (fx - x1 > 3) quad(bb, mat, x1 + 1, y1, fx - 1, y1 + 1, 255, 255, 255, 55);
            }
            // divisorias a cada 2 de vida (1 coracao)
            if (seg) {
                int n = Math.max(1, Math.min(20, Math.round(max / 2f)));
                for (int i = 1; i < n; i++) {
                    float sx = x1 + w * i / n;
                    quad(bb, mat, sx - 0.4f, y1, sx + 0.4f, y2, 0, 0, 0, 70);
                }
            }
            // absorcao: barrinha dourada embaixo
            float absV = player.getAbsorptionAmount();
            if (absorb && absV > 0f) {
                quad(bb, mat, x1, y2 + 2, x2, y2 + 4, 0, 0, 0, 110);
                quad(bb, mat, x1, y2 + 2, x1 + w * Math.min(1f, absV / max), y2 + 4, 255, 215, 60, 240);
            }
            BufferRenderer.drawWithGlobalProgram(bb.end());

            // coracao ao lado
            if (icon) {
                float sx = -gw / 2, sy = y1 - (ic - h) / 2f;
                sprite(mat, sx, sy, ic, 16, 0);                       // vazio
                if (shown > 0.001f) sprite(mat, sx, sy, ic, pct > 0.5f ? 52 : 61, 0);  // cheio ou meio
            }
            end3d();

            if (number) {
                String txt = String.valueOf((int) Math.ceil(hp));
                if (absorb && absV > 0f) txt += "+" + (int) Math.ceil(absV);
                float tx = (x1 + x2) / 2f - tr.getWidth(txt) / 2f, ty = y1 + (h - 8) / 2f;
                TextRenderer.TextLayerType layer = through
                        ? TextRenderer.TextLayerType.SEE_THROUGH : TextRenderer.TextLayerType.NORMAL;
                if (outline) {
                    float[][] offs = {{-0.7f, 0}, {0.7f, 0}, {0, -0.7f}, {0, 0.7f}};
                    for (float[] o : offs)
                        tr.draw(txt, tx + o[0], ty + o[1], 0xFFFFFFFF, false, mat, imm, layer, 0, 0xF000F0);
                }
                tr.draw(txt, tx, ty, 0xFF000000, false, mat, imm, layer, 0, 0xF000F0);
                imm.draw();
            }
            ms.pop();
        }
    }

    /** Desenha um coracao (9x9) da textura de icones do jogo. */
    private static void sprite(Matrix4f m, float x, float y, float size, int u, int v) {
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
        RenderSystem.setShaderTexture(0, ICONS);
        BufferBuilder bb = Tessellator.getInstance().getBuffer();
        bb.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        float u0 = u / 256f, v0 = v / 256f, u1 = (u + 9) / 256f, v1 = (v + 9) / 256f;
        bb.vertex(m, x, y + size, 0).texture(u0, v1).color(255, 255, 255, 255).next();
        bb.vertex(m, x + size, y + size, 0).texture(u1, v1).color(255, 255, 255, 255).next();
        bb.vertex(m, x + size, y, 0).texture(u1, v0).color(255, 255, 255, 255).next();
        bb.vertex(m, x, y, 0).texture(u0, v0).color(255, 255, 255, 255).next();
        BufferRenderer.drawWithGlobalProgram(bb.end());
    }

    private static void quad(BufferBuilder bb, Matrix4f m, float x1, float y1, float x2, float y2,
                             int r, int g, int b, int a) {
        bb.vertex(m, x1, y2, 0).color(r, g, b, a).next();
        bb.vertex(m, x2, y2, 0).color(r, g, b, a).next();
        bb.vertex(m, x2, y1, 0).color(r, g, b, a).next();
        bb.vertex(m, x1, y1, 0).color(r, g, b, a).next();
    }

    /** Retangulo com cantos cortados. */
    private static void rquad(BufferBuilder bb, Matrix4f m, float x1, float y1, float x2, float y2,
                              int r, int g, int b, int a) {
        if (x2 - x1 < 3) { quad(bb, m, x1, y1, x2, y2, r, g, b, a); return; }
        quad(bb, m, x1 + 1, y1, x2 - 1, y2, r, g, b, a);
        quad(bb, m, x1, y1 + 1, x1 + 1, y2 - 1, r, g, b, a);
        quad(bb, m, x2 - 1, y1 + 1, x2, y2 - 1, r, g, b, a);
    }

    /** Retangulo com degrade vertical (cima -> baixo). */
    private static void vquad(BufferBuilder bb, Matrix4f m, float x1, float y1, float x2, float y2,
                              int tr, int tg, int tb, int br, int bg, int bbl, int a) {
        bb.vertex(m, x1, y2, 0).color(br, bg, bbl, a).next();
        bb.vertex(m, x2, y2, 0).color(br, bg, bbl, a).next();
        bb.vertex(m, x2, y1, 0).color(tr, tg, tb, a).next();
        bb.vertex(m, x1, y1, 0).color(tr, tg, tb, a).next();
    }

    /** Degrade vertical com cantos cortados. */
    private static void vrquad(BufferBuilder bb, Matrix4f m, float x1, float y1, float x2, float y2,
                               int tr, int tg, int tb, int br, int bg, int bbl, int a) {
        if (x2 - x1 < 3) { vquad(bb, m, x1, y1, x2, y2, tr, tg, tb, br, bg, bbl, a); return; }
        vquad(bb, m, x1 + 1, y1, x2 - 1, y2, tr, tg, tb, br, bg, bbl, a);
        int mr = (tr + br) / 2, mg = (tg + bg) / 2, mb = (tb + bbl) / 2;
        quad(bb, m, x1, y1 + 1, x1 + 1, y2 - 1, mr, mg, mb, a);
        quad(bb, m, x2 - 1, y1 + 1, x2, y2 - 1, mr, mg, mb, a);
    }
}
