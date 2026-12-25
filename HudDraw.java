package pl.cooldownview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Rysowanie okienka: [glowa + nick] / [pancerz z paskami + to co w rece] / [cooldowny].
 * Uzywane w grze i na ekranie ustawien (/cdhud).
 */
public final class HudDraw {

    /** Jeden wiersz cooldownu. frac = ile zostalo (1.0 = dopiero uzyl, 0 = zaraz mozna). */
    public record Row(ItemStack icon, String name, String time, int color, float frac) {
    }

    /** Dane do narysowania (dla prawdziwego gracza albo przykladowe na ekranie ustawien). */
    public static final class View {
        public AbstractClientPlayer player;
        public String nick;
        public final ItemStack[] armor = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
        public ItemStack hand = ItemStack.EMPTY;
        public ItemStack offhand = ItemStack.EMPTY;
        public List<Row> rows = List.of();
    }

    private static final int PAD = 5;
    private static final int CELL = 20;
    private static final int HEAD = 12;
    private static final int HEADER_H = 14;
    private static final int ROW_H = 20;
    private static final int GAP = 5;

    private static final int BG = 0xD00B1016;
    private static final int ACCENT = 0xFF3AA0FF;
    private static final int BORDER = 0x663AA0FF;
    private static final int SEP = 0x33FFFFFF;

    private HudDraw() {
    }

    // ---------- uklad ----------

    private static boolean hasHeader(View v) {
        return (Cfg.showHead && v.player != null) || v.nick != null;
    }

    private static List<ItemStack> handItems(View v) {
        List<ItemStack> l = new ArrayList<>();
        if (!Cfg.showHand) {
            return l;
        }
        if (!v.hand.isEmpty()) {
            l.add(v.hand);
        }
        if (!v.offhand.isEmpty()) {
            l.add(v.offhand);
        }
        return l;
    }

    private static boolean hasArmorRow(View v) {
        if (Cfg.showArmor) {
            for (ItemStack a : v.armor) {
                if (!a.isEmpty()) {
                    return true;
                }
            }
        }
        return !handItems(v).isEmpty();
    }

    public static boolean hasBody(View v) {
        return hasArmorRow(v) || !v.rows.isEmpty();
    }

    private static String countText(ItemStack s) {
        return "x" + s.getCount();
    }

    /** Rozmiar w jednostkach lokalnych (bez skali). */
    public static int[] localSize(Font f, View v) {
        boolean hdr = hasHeader(v);
        boolean arm = hasArmorRow(v);
        boolean cd = !v.rows.isEmpty();

        int w = 0;
        int h = PAD * 2;
        int sections = 0;

        if (hdr) {
            int hw = (Cfg.showHead && v.player != null ? HEAD + 4 : 0) + (v.nick != null ? f.width(v.nick) : 0);
            w = Math.max(w, hw);
            h += HEADER_H;
            sections++;
        }
        if (arm) {
            int aw = Cfg.showArmor ? 4 * CELL : 0;
            List<ItemStack> hs = handItems(v);
            if (!hs.isEmpty()) {
                if (Cfg.showArmor) {
                    aw += 8;
                }
                for (int i = 0; i < hs.size(); i++) {
                    aw += CELL + f.width(countText(hs.get(i))) + (i > 0 ? 6 : 0);
                }
            }
            w = Math.max(w, aw);
            h += CELL;
            sections++;
        }
        if (cd) {
            for (Row r : v.rows) {
                w = Math.max(w, 20 + f.width(r.name()) + 12 + f.width(r.time()));
            }
            h += v.rows.size() * ROW_H;
            sections++;
        }
        if (sections > 1) {
            h += (sections - 1) * GAP;
        }
        return new int[]{w + PAD * 2, h};
    }

    /** Rozmiar na ekranie (po przeskalowaniu). */
    public static int[] screenSize(Font f, View v) {
        int[] l = localSize(f, v);
        return new int[]{(int) Math.ceil(l[0] * Cfg.scale), (int) Math.ceil(l[1] * Cfg.scale)};
    }

    // ---------- rysowanie ----------

    private static int barColor(float pct) {
        int r = pct < 0.5f ? 255 : (int) (255 * (1f - pct) * 2f);
        int g = pct > 0.5f ? 255 : (int) (255 * pct * 2f);
        return 0xFF000000 | (Math.max(0, Math.min(255, r)) << 16) | (Math.max(0, Math.min(255, g)) << 8) | 0x20;
    }

    private static void slot(GuiGraphics g, ItemStack s, int x, int y) {
        if (s.isEmpty()) {
            g.fill(x + 2, y, x + 18, y + 16, 0x22FFFFFF);
            return;
        }
        g.renderItem(s, x + 2, y);
        if (s.isDamageableItem() && s.getMaxDamage() > 0) {
            float pct = 1f - s.getDamageValue() / (float) s.getMaxDamage();
            pct = Math.max(0f, Math.min(1f, pct));
            int bw = Math.max(1, Math.round(16 * pct));
            g.fill(x + 2, y + 17, x + 18, y + 19, 0xFF14181C);
            g.fill(x + 2, y + 17, x + 2 + bw, y + 19, barColor(pct));
        }
    }

    private static void sep(GuiGraphics g, int w, int cy) {
        g.fill(PAD, cy + 2, w - PAD, cy + 3, SEP);
    }

    private static void drawLocal(GuiGraphics g, Font f, View v, int w, int h) {
        g.fill(0, 0, w, h, BG);
        g.fill(0, 0, w, 1, BORDER);
        g.fill(0, h - 1, w, h, BORDER);
        g.fill(0, 0, 1, h, BORDER);
        g.fill(w - 1, 0, w, h, BORDER);
        g.fill(0, 0, w, 2, ACCENT);

        boolean hdr = hasHeader(v);
        boolean arm = hasArmorRow(v);
        boolean cd = !v.rows.isEmpty();
        int cy = PAD;

        if (hdr) {
            int tx = PAD;
            if (Cfg.showHead && v.player != null) {
                PlayerFaceRenderer.draw(g, v.player.getSkin(), PAD, cy, HEAD);
                tx += HEAD + 4;
            }
            if (v.nick != null) {
                g.drawString(f, v.nick, tx, cy + 2, 0xFFFFFFFF, true);
            }
            cy += HEADER_H;
            if (arm || cd) {
                sep(g, w, cy);
                cy += GAP;
            }
        }

        if (arm) {
            int ax = PAD;
            if (Cfg.showArmor) {
                for (int i = 0; i < 4; i++) {
                    slot(g, v.armor[i], ax + i * CELL, cy);
                }
                ax += 4 * CELL;
            }
            List<ItemStack> hs = handItems(v);
            if (!hs.isEmpty()) {
                if (Cfg.showArmor) {
                    g.fill(ax + 3, cy, ax + 4, cy + 17, SEP);
                    ax += 8;
                }
                for (int i = 0; i < hs.size(); i++) {
                    ItemStack s = hs.get(i);
                    if (i > 0) {
                        ax += 6;
                    }
                    slot(g, s, ax, cy);
                    String ct = countText(s);
                    g.drawString(f, ct, ax + CELL, cy + 4, s.getCount() > 1 ? 0xFFFFFFFF : 0xFFAAAAAA, true);
                    ax += CELL + f.width(ct);
                }
            }
            cy += CELL;
            if (cd) {
                sep(g, w, cy);
                cy += GAP;
            }
        }

        if (cd) {
            for (Row r : v.rows) {
                g.renderItem(r.icon(), PAD, cy);
                g.drawString(f, r.name(), PAD + 20, cy + 4, 0xFFFF5555, true);
                g.drawString(f, r.time(), w - PAD - f.width(r.time()), cy + 4, r.color(), true);
                int bx0 = PAD;
                int bx1 = w - PAD;
                g.fill(bx0, cy + 17, bx1, cy + 19, 0xFF14181C);
                float fr = Math.max(0f, Math.min(1f, r.frac()));
                int bw = Math.round((bx1 - bx0) * fr);
                if (bw > 0) {
                    g.fill(bx0, cy + 17, bx0 + bw, cy + 19, r.color());
                }
                cy += ROW_H;
            }
        }
    }

    /** Rysuje okienko z lewym gornym rogiem w (sx, sy) na ekranie, z uwzglednieniem skali. */
    public static void draw(GuiGraphics g, Font f, View v, int sx, int sy) {
        int[] s = localSize(f, v);
        g.pose().pushMatrix();
        g.pose().translate((float) sx, (float) sy);
        g.pose().scale(Cfg.scale, Cfg.scale);
        drawLocal(g, f, v, s[0], s[1]);
        g.pose().popMatrix();
    }

    // ---------- dane z prawdziwego gracza ----------

    public static View viewOf(AbstractClientPlayer p, String nick) {
        View v = new View();
        v.player = p;
        v.nick = nick;
        v.armor[0] = p.getItemBySlot(EquipmentSlot.HEAD);
        v.armor[1] = p.getItemBySlot(EquipmentSlot.CHEST);
        v.armor[2] = p.getItemBySlot(EquipmentSlot.LEGS);
        v.armor[3] = p.getItemBySlot(EquipmentSlot.FEET);
        v.hand = p.getMainHandItem();
        v.offhand = p.getOffhandItem();
        v.rows = Cfg.showCooldowns ? Tracker.rowsFor(p.getUUID(), System.currentTimeMillis()) : List.of();
        return v;
    }

    public static void renderHud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui) {
            return;
        }
        AbstractClientPlayer p = Tracker.target;
        if (p == null) {
            return;
        }
        View v = viewOf(p, Cfg.showNick ? Tracker.targetName : null);
        if (!hasBody(v)) {
            return;
        }
        int sw = mc.getWindow().getGuiScaledWidth();
        int sh = mc.getWindow().getGuiScaledHeight();
        int[] s = screenSize(mc.font, v);
        int x = Math.max(0, Math.min(Math.max(0, sw - s[0]), (int) (Cfg.hudX * sw)));
        int y = Math.max(0, Math.min(Math.max(0, sh - s[1]), (int) (Cfg.hudY * sh)));
        draw(g, mc.font, v, x, y);
    }
}
