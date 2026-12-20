package pl.cooldownview;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Ekran ustawien: przeciagnij okienko myszka w dowolne miejsce. */
public final class EditScreen extends Screen {

    private boolean dragging;
    private boolean wasDown;
    private int offX;
    private int offY;

    public EditScreen() {
        super(Component.literal("CooldownView"));
    }

    private static Component nickText() {
        return Component.literal("Nick gracza: " + (Cfg.showNick ? "TAK" : "NIE"));
    }

    private static Component unknownText() {
        return Component.literal("Nieznane czasy: " + (Cfg.showUnknown ? "POKAZUJ" : "UKRYJ"));
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        this.addRenderableWidget(Button.builder(nickText(), b -> {
            Cfg.showNick = !Cfg.showNick;
            b.setMessage(nickText());
        }).bounds(cx - 155, this.height - 52, 150, 20).build());

        this.addRenderableWidget(Button.builder(unknownText(), b -> {
            Cfg.showUnknown = !Cfg.showUnknown;
            b.setMessage(unknownText());
        }).bounds(cx + 5, this.height - 52, 150, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Resetuj pozycj\u0119"), b -> {
            Cfg.hudX = 0.78f;
            Cfg.hudY = 0.62f;
        }).bounds(cx - 155, this.height - 28, 150, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Gotowe"), b -> this.onClose())
                .bounds(cx + 5, this.height - 28, 150, 20).build());
    }

    private static List<HudDraw.Row> sample() {
        return List.of(
                new HudDraw.Row(new ItemStack(Items.OBSIDIAN), "Blok widmo", "38s", 0xFFFFFF55),
                new HudDraw.Row(new ItemStack(Items.ENDER_PEARL), "Per\u0142a", "4.2s", 0xFF55FF55));
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0x88000000);
        super.render(g, mouseX, mouseY, partialTick);

        String nick = Cfg.showNick ? "NickGracza" : null;
        List<HudDraw.Row> rows = sample();
        int[] s = HudDraw.size(this.font, nick, rows);
        int x = clamp((int) (Cfg.hudX * this.width), 0, Math.max(0, this.width - s[0]));
        int y = clamp((int) (Cfg.hudY * this.height), 0, Math.max(0, this.height - s[1]));

        boolean down = GLFW.glfwGetMouseButton(GLFW.glfwGetCurrentContext(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
        if (down) {
            boolean inside = mouseX >= x && mouseX <= x + s[0] && mouseY >= y && mouseY <= y + s[1];
            if (!dragging && !wasDown && inside) {
                dragging = true;
                offX = mouseX - x;
                offY = mouseY - y;
            }
            if (dragging) {
                x = clamp(mouseX - offX, 0, Math.max(0, this.width - s[0]));
                y = clamp(mouseY - offY, 0, Math.max(0, this.height - s[1]));
                Cfg.hudX = x / (float) this.width;
                Cfg.hudY = y / (float) this.height;
            }
        } else {
            dragging = false;
        }
        wasDown = down;

        HudDraw.draw(g, this.font, nick, rows, x, y);

        String hint = "Przeci\u0105gnij okienko myszk\u0105 w wybrane miejsce";
        g.drawString(this.font, hint, this.width / 2 - this.font.width(hint) / 2, 12, 0xFFFFFFFF, true);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        Cfg.save();
        super.onClose();
    }
}
