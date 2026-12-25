package pl.cooldownview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.BossEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Wykrywa uzycia itemow przez innych graczy i odlicza ICH COOLDOWNY.
 * Pokazuje tylko itemy, ktorych czas odnowienia da sie ustalic:
 * 1) wpisany recznie w configu,
 * 2) odczytany z samego itemu (komponent use_cooldown albo opis/lore z napisem "cooldown ... 30s"),
 * 3) nauczony z Twoich wlasnych paskow (bossbar) typu "Blok widmo 38s".
 * Itemy bez znanego cooldownu sa ignorowane.
 */
public final class Tracker {

    public static final class Timer {
        String key;
        String name;
        ItemStack icon;
        long startMs;
        long endMs;
    }

    private static final class PState {
        float prevSwing;
        boolean wasUsing;
    }

    private static final Map<UUID, PState> STATES = new HashMap<>();
    private static final Map<UUID, Map<String, Timer>> TIMERS = new HashMap<>();

    public static UUID targetId;
    public static String targetName = "";
    public static AbstractClientPlayer target;

    private static int tickCount;
    private static boolean dirty;
    private static Field bossMapField;
    private static boolean bossFieldTried;

    private static final Pattern BAR = Pattern.compile("^(.*?)[\\s:|\\-\u2013]*((?:\\d+\\s*[hHmMsS]\\s*)+)$");
    private static final Pattern PART = Pattern.compile("(\\d+)\\s*([hHmMsS])");
    private static final Pattern USE_CD = Pattern.compile("use_cooldown\\W{1,6}UseCooldown\\[seconds=([0-9]+(?:\\.[0-9]+)?)");
    private static final Pattern LORE_CD = Pattern.compile(
            "(?i)(cooldown|odnowieni\\w*|odnawia\\w*|prze\u0142adowani\\w*|przeladowani\\w*|\u0142adowani\\w*|czas odnowienia)\\D{0,25}?(\\d+(?:[.,]\\d+)?)\\s*(minut\\w*|min|m|sekund\\w*|sek|s)?");

    private Tracker() {
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            STATES.clear();
            TIMERS.clear();
            targetId = null;
            target = null;
            return;
        }
        tickCount++;
        long now = System.currentTimeMillis();

        Set<UUID> seen = new HashSet<>();
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player) {
                continue;
            }
            UUID id = p.getUUID();
            seen.add(id);
            PState s = STATES.computeIfAbsent(id, k -> new PState());

            float sw = p.getAttackAnim(1.0f);
            boolean swingStart = sw > 0f && (s.prevSwing == 0f || sw < s.prevSwing);
            s.prevSwing = sw;

            boolean using = p.isUsingItem();
            if (using && !s.wasUsing) {
                trigger(p, p.getUseItem(), now);
            }
            s.wasUsing = using;

            if (swingStart) {
                ItemStack st = p.getMainHandItem();
                if (st.isEmpty()) {
                    st = p.getOffhandItem();
                }
                trigger(p, st, now);
            }
        }
        STATES.keySet().retainAll(seen);
        TIMERS.keySet().retainAll(seen);

        for (Map<String, Timer> m : TIMERS.values()) {
            Iterator<Timer> it = m.values().iterator();
            while (it.hasNext()) {
                if (now >= it.next().endMs) {
                    it.remove();
                }
            }
        }

        pickTarget(mc);

        if (tickCount % 10 == 0) {
            for (String text : bossTexts(mc)) {
                parseBar(text);
            }
        }
        if (dirty && tickCount % 100 == 0) {
            dirty = false;
            Cfg.save();
        }
    }

    private static void pickTarget(Minecraft mc) {
        targetId = null;
        target = null;
        targetName = "";
        Vec3 eye = mc.player.getEyePosition();
        Vec3 end = eye.add(mc.player.getViewVector(1.0f).scale(Cfg.maxDistance));
        double best = Double.MAX_VALUE;
        for (AbstractClientPlayer p : mc.level.players()) {
            if (p == mc.player) {
                continue;
            }
            AABB box = p.getBoundingBox().inflate(0.25);
            Optional<Vec3> hit = box.clip(eye, end);
            if (hit.isPresent()) {
                double d = eye.distanceToSqr(hit.get());
                if (d < best && mc.player.hasLineOfSight(p)) {
                    best = d;
                    targetId = p.getUUID();
                    target = p;
                    targetName = p.getName().getString();
                }
            }
        }
    }

    private static boolean isTool(String id) {
        return id.endsWith("_sword") || id.endsWith("_axe") || id.endsWith("_pickaxe")
                || id.endsWith("_shovel") || id.endsWith("_hoe") || id.equals("mace")
                || id.equals("trident") || id.equals("bow") || id.equals("crossbow")
                || id.equals("shears") || id.equals("fishing_rod") || id.equals("shield")
                || id.equals("elytra");
    }

    private static String cleanName(String s) {
        return s.replaceAll("\u00a7.", "").replaceAll("[\\uE000-\\uF8FF]", "").trim();
    }

    // ---------- ustalanie cooldownu itemu ----------

    private static String components(ItemStack st) {
        try {
            return String.valueOf(st.getComponents());
        } catch (Throwable t) {
            return "";
        }
    }

    /** Komponent use_cooldown (serwer moze go nadawac swoim itemom). */
    static Integer fromComponent(String comps) {
        Matcher m = USE_CD.matcher(comps);
        if (m.find()) {
            try {
                double s = Double.parseDouble(m.group(1));
                if (s >= 2.0) {
                    return (int) Math.round(s);
                }
            } catch (NumberFormatException ignored) {
                // pomijamy
            }
        }
        return null;
    }

    /** Opis (lore) itemu z napisem w stylu "Cooldown: 30s" / "Odnowienie: 1m". */
    static Integer fromLore(String comps) {
        int a = comps.indexOf("minecraft:lore");
        if (a < 0) {
            return null;
        }
        int b = comps.indexOf("minecraft:", a + 14);
        String lore = b < 0 ? comps.substring(a) : comps.substring(a, b);
        Matcher m = LORE_CD.matcher(lore);
        while (m.find()) {
            try {
                double n = Double.parseDouble(m.group(2).replace(',', '.'));
                String unit = m.group(3) == null ? "s" : m.group(3).toLowerCase(Locale.ROOT);
                double secs = unit.startsWith("m") ? n * 60 : n;
                if (secs >= 2 && secs <= 7200) {
                    return (int) Math.round(secs);
                }
            } catch (NumberFormatException ignored) {
                // pomijamy
            }
        }
        return null;
    }

    static Integer durationFor(ItemStack st, String idPath, String key, String comps) {
        Integer d = Cfg.manual.get(key);
        if (d == null) {
            d = Cfg.manual.get(Cfg.norm(idPath.replace('_', ' ')));
        }
        if (d != null) {
            return d;
        }
        d = fromComponent(comps);
        if (d != null) {
            return d;
        }
        d = fromLore(comps);
        if (d != null) {
            return d;
        }
        if (!isTool(idPath)) {
            return Cfg.learned.get(key);
        }
        return null;
    }

    private static void trigger(AbstractClientPlayer p, ItemStack st, long now) {
        if (st.isEmpty()) {
            return;
        }
        String idPath = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
        String rawName = st.getHoverName().getString();
        String key = Cfg.norm(rawName);
        if (key.isEmpty()) {
            return;
        }
        Integer dur = durationFor(st, idPath, key, components(st));
        if (dur == null) {
            return; // item bez cooldownu - ignorujemy
        }

        Map<String, Timer> m = TIMERS.computeIfAbsent(p.getUUID(), k -> new LinkedHashMap<>());
        Timer ex = m.get(key);
        if (ex != null && now < ex.endMs) {
            return;
        }
        Timer t = new Timer();
        t.key = key;
        t.name = cleanName(rawName);
        t.icon = st.copyWithCount(1);
        t.startMs = now;
        t.endMs = now + dur * 1000L;
        m.put(key, t);
    }

    // ---------- uczenie sie z Twoich paskow ----------

    private static List<String> bossTexts(Minecraft mc) {
        List<String> out = new ArrayList<>();
        try {
            Object overlay = mc.gui.getBossOverlay();
            if (overlay == null) {
                return out;
            }
            if (bossMapField == null && !bossFieldTried) {
                bossFieldTried = true;
                for (Field f : overlay.getClass().getDeclaredFields()) {
                    if (Map.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        bossMapField = f;
                        break;
                    }
                }
            }
            if (bossMapField == null) {
                return out;
            }
            Object m = bossMapField.get(overlay);
            if (!(m instanceof Map<?, ?> map)) {
                return out;
            }
            for (Object v : map.values()) {
                if (v instanceof BossEvent be) {
                    out.add(be.getName().getString());
                }
            }
        } catch (Throwable ignored) {
            // uczenie jest dodatkiem - nigdy nie moze wywalic gry
        }
        return out;
    }

    private static void parseBar(String raw) {
        try {
            String s = raw.replaceAll("\u00a7.", "").replace('\n', ' ').trim();
            Matcher m = BAR.matcher(s);
            if (!m.matches()) {
                return;
            }
            String key = Cfg.norm(m.group(1));
            if (key.isEmpty()) {
                return;
            }
            int secs = 0;
            Matcher t = PART.matcher(m.group(2));
            while (t.find()) {
                int n = Integer.parseInt(t.group(1));
                switch (Character.toLowerCase(t.group(2).charAt(0))) {
                    case 'h' -> secs += n * 3600;
                    case 'm' -> secs += n * 60;
                    default -> secs += n;
                }
            }
            if (secs <= 0 || secs > 7200) {
                return;
            }
            Integer old = Cfg.learned.get(key);
            if (old == null || secs > old) {
                Cfg.learned.put(key, secs);
                dirty = true;
            }
        } catch (Exception ignored) {
            // niepoprawny tekst paska - pomijamy
        }
    }

    // ---------- diagnostyka: /cdhud info ----------

    private static void say(Minecraft mc, String msg) {
        mc.player.displayClientMessage(Component.literal(msg), false);
    }

    public static void info(Minecraft mc) {
        if (mc.player == null) {
            return;
        }
        ItemStack st = mc.player.getMainHandItem();
        if (st.isEmpty()) {
            say(mc, "[CooldownView] Trzymaj item w rece i wpisz /cdhud info");
            return;
        }
        String idPath = BuiltInRegistries.ITEM.getKey(st.getItem()).getPath();
        String name = st.getHoverName().getString();
        String key = Cfg.norm(name);
        String comps = components(st);
        say(mc, "[CooldownView] item=" + idPath + " nazwa=" + name + " klucz=" + key);
        say(mc, "[CooldownView] cooldown: manual=" + Cfg.manual.get(key)
                + " komponent=" + fromComponent(comps)
                + " lore=" + fromLore(comps)
                + " nauczony=" + Cfg.learned.get(key));
        for (int i = 0; i < comps.length(); i += 220) {
            say(mc, "[CD-komponenty] " + comps.substring(i, Math.min(comps.length(), i + 220)));
        }
        List<String> bars = bossTexts(mc);
        say(mc, "[CooldownView] paski (bossbar): " + (bars.isEmpty() ? "brak" : String.join(" || ", bars)));
    }

    // ---------- dane dla HUD ----------

    public static String fmt(double s) {
        int t = (int) Math.ceil(s);
        if (t >= 60) {
            return (t / 60) + "m " + String.format(Locale.ROOT, "%02d", t % 60) + "s";
        }
        if (s < 10) {
            return String.format(Locale.ROOT, "%.1fs", Math.max(0, s));
        }
        return t + "s";
    }

    public static List<HudDraw.Row> rowsFor(UUID id, long now) {
        List<HudDraw.Row> out = new ArrayList<>();
        Map<String, Timer> m = TIMERS.get(id);
        if (m == null || m.isEmpty()) {
            return out;
        }
        List<Timer> list = new ArrayList<>();
        for (Timer t : m.values()) {
            if (t.endMs > now) {
                list.add(t);
            }
        }
        list.sort((a, b) -> Long.compare(a.endMs, b.endMs));
        for (Timer t : list) {
            double rem = (t.endMs - now) / 1000.0;
            int color = rem <= 5 ? 0xFF55FF55 : 0xFFFFFF55;
            float total = Math.max(1f, (t.endMs - t.startMs) / 1000f);
            float frac = Math.max(0f, Math.min(1f, (float) rem / total));
            out.add(new HudDraw.Row(t.icon, t.name, fmt(rem), color, frac));
        }
        return out;
    }
}
