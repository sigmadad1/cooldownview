package pl.cooldownview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.function.BooleanSupplier;

/** Ekran ustawien: przeciagnij okienko myszka, zmien rozmiar i wlacz/wylacz elementy. */
public final class EditScreen extends Screen {

    private boolean dragging;
    private boolean wasDown;
    private int offX;
    private int offY;

    public EditScreen() {
        super(Component.literal("CooldownView"));
    }

    private static Component onOff(String label, boolean v) {
        return Component.literal(label + ": " + (v ? "TAK" : "NIE"));
    }

    private void toggle(int x, int y, String label, BooleanSupplier get, Runnable flip) {
        this.addRenderableWidget(Button.builder(onOff(label, get.getAsBoolean()), b -> {
            flip.run();
            b.setMessage(onOff(label, get.getAsBoolean()));
        }).bounds(x, y, 100, 20).build());
    }

    @Override
    protected void init() {
        int cx = this.width / 2;
        int x0 = cx - 155;
        int x1 = cx - 50;
        int x2 = cx + 55;
        int r1 = this.height - 72;
        int r2 = this.height - 48;
        int r3 = this.height - 24;

        toggle(x0, r1, "Nick", () -> Cfg.showNick, () -> Cfg.showNick = !Cfg.showNick);
        toggle(x1, r1, "G\u0142owa", () -> Cfg.showHead, () -> Cfg.showHead = !Cfg.showHead);
        toggle(x2, r1, "Pancerz", () -> Cfg.showArmor, () -> Cfg.showArmor = !Cfg.showArmor);

        toggle(x0, r2, "W r\u0119ce", () -> Cfg.showHand, () -> Cfg.showHand = !Cfg.showHand);
        toggle(x1, r2, "Cooldowny", () -> Cfg.showCooldowns, () -> Cfg.showCooldowns = !Cfg.showCooldowns);
        this.addRenderableWidget(Button.builder(Component.literal("Resetuj"), b -> {
            Cfg.hudX = 0.78f;
            Cfg.hudY = 0.55f;
            Cfg.scale = 1.0f;
        }).bounds(x2, r2, 100, 20).build());

        this.addRenderableWidget(Button.builder(Component.literal("Rozmiar  -"), b ->
                Cfg.scale = Math.max(0.5f, Math.round((Cfg.scale - 0.1f) * 10f) / 10f)
        ).bounds(x0, r3, 100, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Rozmiar  +"), b ->
                Cfg.scale = Math.min(3.0f, Math.round((Cfg.scale + 0.1f) * 10f) / 10f)
        ).bounds(x1, r3, 100, 20).build());
        this.addRenderableWidget(Button.builder(Component.literal("Gotowe"), b -> this.onClose())
                .bounds(x2, r3, 100, 20).build());
    }

    private static ItemStack dmg(Item item, float left) {
        ItemStack s = new ItemStack(item);
        s.setDamageValue((int) ((1f - left) * s.getMaxDamage()));
        return s;
    }

    private static HudDraw.View sample() {
        Minecraft mc = Minecraft.getInstance();
        HudDraw.View v = new HudDraw.View();
        v.player = mc.player;
        v.nick = Cfg.showNick ? (mc.player != null ? mc.player.getName().getString() : "NickGracza") : null;
        v.armor[0] = dmg(Items.NETHERITE_HELMET, 0.92f);
        v.armor[1] = dmg(Items.NETHERITE_CHESTPLATE, 0.55f);
        v.armor[2] = dmg(Items.NETHERITE_LEGGINGS, 0.28f);
        v.armor[3] = dmg(Items.NETHERITE_BOOTS, 0.08f);
        v.hand = new ItemStack(Items.GOLDEN_APPLE, 12);
        v.offhand = new ItemStack(Items.TOTEM_OF_UNDYING, 1);
        v.rows = Cfg.showCooldowns ? List.of(
                new HudDraw.Row(new ItemStack(Items.OBSIDIAN), "Blok widmo", "38s", 0xFFFFFF55, 0.63f),
                new HudDraw.Row(new ItemStack(Items.ENDER_PEARL), "Per\u0142a", "4.2s", 0xFF55FF55, 0.2f)
        ) : List.of();
        return v;
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, 0x88000000);
        super.render(g, mouseX, mouseY, partialTick);

        HudDraw.View v = sample();
        int[] s = HudDraw.screenSize(this.font, v);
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

        HudDraw.draw(g, this.font, v, x, y);

        String hint = "Przeci\u0105gnij okienko myszk\u0105  \u2022  Rozmiar: " + Math.round(Cfg.scale * 100f) + "%";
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
