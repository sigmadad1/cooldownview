package pl.cooldownview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Rysowanie okienka z cooldownami (uzywane w grze i na ekranie ustawien). */
public final class HudDraw {

    public record Row(ItemStack icon, String name, String time, int color) {
    }

    private HudDraw() {
    }

    public static int[] size(Font f, String nick, List<Row> rows) {
        int w = nick != null ? f.width(nick) : 0;
        for (Row r : rows) {
            w = Math.max(w, 22 + f.width(r.name()) + 12 + f.width(r.time()));
        }
        int h = (nick != null ? 12 : 0) + rows.size() * 18;
        return new int[]{w + 10, h + 6};
    }

    public static void draw(GuiGraphics g, Font f, String nick, List<Row> rows, int x, int y) {
        int[] s = size(f, nick, rows);
        g.fill(x, y, x + s[0], y + s[1], 0xAA000000);
        int cy = y + 3;
        if (nick != null) {
            g.drawString(f, nick, x + 5, cy, 0xFFFFFFFF, true);
            cy += 12;
        }
        for (Row r : rows) {
            g.renderItem(r.icon(), x + 5, cy);
            g.drawString(f, r.name(), x + 25, cy + 4, 0xFFFF5555, true);
            g.drawString(f, r.time(), x + s[0] - 5 - f.width(r.time()), cy + 4, r.color(), true);
            cy += 18;
        }
    }

    public static void renderHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui) {
            return;
        }
        if (Tracker.targetId == null) {
            return;
        }
        List<Row> rows = Tracker.rowsFor(Tracker.targetId, System.currentTimeMillis());
        if (rows.isEmpty()) {
            return;
        }
        String nick = Cfg.showNick ? Tracker.targetName : null;
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int[] s = size(mc.font, nick, rows);
        int x = Math.max(0, Math.min(sw - s[0], (int) (Cfg.hudX * sw)));
        int y = Math.max(0, Math.min(sh - s[1], (int) (Cfg.hudY * sh)));
        draw(g, mc.font, nick, rows, x, y);
    }
}
