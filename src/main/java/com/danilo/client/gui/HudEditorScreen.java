package com.danilo.client.gui;

import com.danilo.client.module.Config;
import com.danilo.client.module.Module;
import com.danilo.client.module.Modules;
import com.danilo.client.render.HudRender;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Editor do HUD: arraste cada bloco com o mouse, mude tamanho, cor e fundo ali mesmo. */
public class HudEditorScreen extends Screen {
    private static final int BAR_W = 150, TOOL_W = 168;

    private final Screen parent;
    private Module selected, dragging;
    private double grabX, grabY;
    private boolean adding = false, guideX = false, guideY = false;

    public HudEditorScreen(Screen parent) {
        super(Text.literal("Editar HUD"));
        this.parent = parent;
        HudRender.editing = true;
    }

    private static List<Module> huds() {
        List<Module> l = new ArrayList<>();
        for (Module m : Modules.ALL) if (m.category.equals("HUD") && m != Modules.HEALTH) l.add(m);
        return l;
    }

    private Module at(double mx, double my) {
        Module found = null;                 // o ultimo desenhado fica por cima
        for (Map.Entry<Module, int[]> e : HudRender.BOUNDS.entrySet()) {
            int[] b = e.getValue();
            if (Ui.in(mx, my, b[0], b[1], b[2], b[3])) found = e.getKey();
        }
        return found;
    }

    private int barX() { return width / 2 - (BAR_W * 3 + 12) / 2; }
    private int barY() { return height - 30; }

    private int toolX(int[] b) { return Math.max(4, Math.min(width - TOOL_W - 4, b[0] + b[2] / 2 - TOOL_W / 2)); }
    private int toolY(int[] b) { return b[1] + b[3] + 26 < height - 34 ? b[1] + b[3] + 5 : b[1] - 25; }

    private static final String[] TOOLS = {"-", "+", "Cor", "Fundo", "Tirar"};
    private static final int[] TOOL_WIDTHS = {20, 20, 36, 44, 36};

    private int gridCols() { return width >= 560 ? 4 : 3; }
    private int gridW() { return gridCols() * 128 + 8; }
    private int gridH() { return ((huds().size() + gridCols() - 1) / gridCols()) * 20 + 8; }
    private int gridX() { return (width - gridW()) / 2; }
    private int gridY() { return barY() - gridH() - 6; }

    @Override
    public void render(DrawContext ctx, int mx, int my, float delta) {
        Ui.refreshTheme();
        ctx.fill(0, 0, width, height, 0x70000000);
        if (guideX) ctx.fill(width / 2, 0, width / 2 + 1, height, Ui.argb(0xB0, Ui.ORANGE));
        if (guideY) ctx.fill(0, height / 2, width, height / 2 + 1, Ui.argb(0xB0, Ui.ORANGE));
        HudRender.render(ctx, delta);

        Module hover = at(mx, my);
        for (Map.Entry<Module, int[]> e : HudRender.BOUNDS.entrySet()) {
            int[] b = e.getValue();
            boolean sel = e.getKey() == selected;
            int col = sel ? Ui.ORANGE : (e.getKey() == hover ? 0xD0FFFFFF : 0x50FFFFFF);
            Ui.ring(ctx, b[0] - 2, b[1] - 2, b[2] + 4, b[3] + 4, 6, col);
        }

        if (selected == null && !adding) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Arraste para mover  -  roda do mouse muda o tamanho  -  botao direito abre as opcoes",
                    width / 2, height / 2 - 4, 0xFFC8CDD6);
        }

        int[] b = selected == null ? null : HudRender.BOUNDS.get(selected);
        if (b != null && dragging == null && !adding) {
            int x = toolX(b), y = toolY(b);
            Ui.shadow(ctx, x, y, TOOL_W, 20, 6);
            Ui.round(ctx, x, y, TOOL_W, 20, 6, 0xF0141821);
            int bx = x + 2;
            for (int i = 0; i < TOOLS.length; i++) {
                int w = TOOL_WIDTHS[i];
                if (Ui.in(mx, my, bx, y + 2, w, 16)) Ui.round(ctx, bx, y + 2, w, 16, 4, Ui.argb(0x90, Ui.ORANGE));
                int col = i == 2 ? Ui.hudColor(selected.i("cor")) : (i == 3 && !selected.b("fundo") ? 0xFF6C727C : 0xFFFFFFFF);
                ctx.drawCenteredTextWithShadow(textRenderer, TOOLS[i], bx + w / 2, y + 6, col);
                bx += w + 2;
            }
        }

        if (adding) {
            int x = gridX(), y = gridY();
            Ui.shadow(ctx, x, y, gridW(), gridH(), 8);
            Ui.round(ctx, x, y, gridW(), gridH(), 8, 0xF0141821);
            List<Module> l = huds();
            for (int i = 0; i < l.size(); i++) {
                Module m = l.get(i);
                int cx = x + 4 + (i % gridCols()) * 128, cy = y + 4 + (i / gridCols()) * 20;
                boolean hv = Ui.in(mx, my, cx + 1, cy + 1, 126, 18);
                Ui.round(ctx, cx + 1, cy + 1, 126, 18, 5, m.enabled ? Ui.argb(hv ? 0xC0 : 0x90, Ui.ORANGE) : (hv ? 0x40FFFFFF : 0x18FFFFFF));
                String n = textRenderer.trimToWidth(m.name, 118);
                ctx.drawText(textRenderer, n, cx + 6, cy + 6, m.enabled ? 0xFFFFFFFF : 0xFF9AA0A9, false);
            }
        }

        String[] bar = {adding ? "Fechar lista" : "Adicionar / tirar", "Resetar posicoes", "Pronto"};
        for (int i = 0; i < 3; i++) {
            int x = barX() + i * (BAR_W + 6);
            Ui.button(ctx, textRenderer, x, barY(), BAR_W, 20, bar[i], true, Ui.in(mx, my, x, barY(), BAR_W, 20),
                    i == 2 ? Ui.ORANGE : 0xF0222834);
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < 3; i++) {
            if (Ui.in(mx, my, barX() + i * (BAR_W + 6), barY(), BAR_W, 20)) {
                if (i == 0) adding = !adding;
                else if (i == 1) for (Module m : huds()) { m.get("x").value = m.get("x").def; m.get("y").value = m.get("y").def; m.get("escala").value = 1; }
                else close();
                return true;
            }
        }
        if (adding) {
            List<Module> l = huds();
            for (int i = 0; i < l.size(); i++) {
                int cx = gridX() + 4 + (i % gridCols()) * 128, cy = gridY() + 4 + (i / gridCols()) * 20;
                if (Ui.in(mx, my, cx + 1, cy + 1, 126, 18)) { l.get(i).enabled = !l.get(i).enabled; return true; }
            }
            adding = false;
            return true;
        }
        int[] sb = selected == null ? null : HudRender.BOUNDS.get(selected);
        if (sb != null) {
            int x = toolX(sb), y = toolY(sb), bx = x + 2;
            for (int i = 0; i < TOOLS.length; i++) {
                if (Ui.in(mx, my, bx, y + 2, TOOL_WIDTHS[i], 16)) { tool(i); return true; }
                bx += TOOL_WIDTHS[i] + 2;
            }
            if (Ui.in(mx, my, x, y, TOOL_W, 20)) return true;
        }
        Module m = at(mx, my);
        selected = m;
        if (m != null) {
            if (button == 1) {
                HudRender.editing = false;
                client.setScreen(new SettingsScreen(this, m));
                return true;
            }
            int[] b = HudRender.BOUNDS.get(m);
            dragging = m;
            grabX = mx - b[0];
            grabY = my - b[1];
        }
        return true;
    }

    private void tool(int i) {
        if (i == 0) selected.get("escala").set(selected.f("escala") - 0.1);
        else if (i == 1) selected.get("escala").set(selected.f("escala") + 0.1);
        else if (i == 2) selected.get("cor").set((selected.i("cor") + 1) % 8);
        else if (i == 3) selected.get("fundo").set(selected.b("fundo") ? 0 : 1);
        else { selected.enabled = false; selected = null; }
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging == null) return false;
        int[] b = HudRender.BOUNDS.get(dragging);
        if (b == null) return true;
        double x = Math.max(0, Math.min(width - b[2], mx - grabX));
        double y = Math.max(0, Math.min(height - b[3], my - grabY));
        // gruda no meio da tela
        guideX = Math.abs(x + b[2] / 2.0 - width / 2.0) < 4;
        guideY = Math.abs(y + b[3] / 2.0 - height / 2.0) < 4;
        if (guideX) x = (width - b[2]) / 2.0;
        if (guideY) y = (height - b[3]) / 2.0;
        dragging.get("x").set(x * 100.0 / width);
        dragging.get("y").set(y * 100.0 / height);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = null;
        guideX = guideY = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        Module m = at(mx, my);
        if (m != null) {
            selected = m;
            m.get("escala").set(m.f("escala") + (amount > 0 ? 0.1 : -0.1));
        }
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_RIGHT_SHIFT) { close(); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void init() { HudRender.editing = true; }

    @Override
    public void close() { client.setScreen(parent); }

    @Override
    public void removed() {
        HudRender.editing = false;
        Config.save();
    }

    @Override
    public boolean shouldPause() { return false; }
}
