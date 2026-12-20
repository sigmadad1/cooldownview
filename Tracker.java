package pl.cooldownview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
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
 * Wykrywa uzycia itemow przez innych graczy (zamach reka / rozpoczecie uzywania itemu)
 * i odlicza ich cooldowny. Czasy odnowienia bierze z configu albo uczy sie ich
 * z Twoich wlasnych paskow (bossbar) typu "Blok widmo 38s".
 */
public final class Tracker {

    public static final class Timer {
        String key;
        String name;
        ItemStack icon;
        long startMs;
        /** 0 = nie znamy czasu odnowienia */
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

    private static int tickCount;
    private static boolean dirty;
    private static Field bossMapField;
    private static boolean bossFieldTried;

    private static final Set<String> RARE = Set.of(
            "ender_pearl", "chorus_fruit", "wind_charge", "golden_apple", "enchanted_golden_apple");

    private static final Pattern BAR = Pattern.compile("^(.*?)[\\s:|\\-\u2013]*((?:\\d+\\s*[hHmMsS]\\s*)+)$");
    private static final Pattern PART = Pattern.compile("(\\d+)\\s*([hHmMsS])");

    private Tracker() {
    }

    public static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null) {
            STATES.clear();
            TIMERS.clear();
            targetId = null;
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
                Timer t = it.next();
                boolean gone = t.endMs != 0 ? now >= t.endMs : now - t.startMs > 90_000L;
                if (gone) {
                    it.remove();
                }
            }
        }

        pickTarget(mc, seen);

        if (tickCount % 10 == 0) {
            learnFromBossbars(mc);
        }
        if (dirty && tickCount % 100 == 0) {
            dirty = false;
            Cfg.save();
        }
    }

    private static void pickTarget(Minecraft mc, Set<UUID> seen) {
        targetId = null;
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
        boolean custom = st.has(DataComponents.CUSTOM_NAME);
        boolean tool = isTool(idPath);

        Integer dur = Cfg.manual.get(key);
        if (dur == null) {
            dur = Cfg.manual.get(Cfg.norm(idPath.replace('_', ' ')));
        }
        if (dur == null && !tool) {
            dur = Cfg.learned.get(key);
        }
        if (dur == null) {
            if (!Cfg.showUnknown || tool) {
                return;
            }
            if (!custom && !RARE.contains(idPath)) {
                return;
            }
        }

        Map<String, Timer> m = TIMERS.computeIfAbsent(p.getUUID(), k -> new LinkedHashMap<>());
        Timer ex = m.get(key);
        if (ex != null) {
            boolean stillRunning = ex.endMs != 0 ? now < ex.endMs : now - ex.startMs < 3000L;
            if (stillRunning) {
                return;
            }
        }
        Timer t = new Timer();
        t.key = key;
        t.name = cleanName(rawName);
        t.icon = st.copyWithCount(1);
        t.startMs = now;
        t.endMs = dur == null ? 0L : now + dur * 1000L;
        m.put(key, t);
    }

    // ---------- uczenie sie z Twoich paskow ----------

    private static void learnFromBossbars(Minecraft mc) {
        try {
            Object overlay = mc.gui.getBossOverlay();
            if (overlay == null) {
                return;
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
                return;
            }
            Object m = bossMapField.get(overlay);
            if (!(m instanceof Map<?, ?> map)) {
                return;
            }
            for (Object v : map.values()) {
                if (v instanceof BossEvent be) {
                    parseBar(be.getName().getString());
                }
            }
        } catch (Throwable ignored) {
            // uczenie jest dodatkiem - nigdy nie moze wywalic gry
        }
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
        List<Timer> known = new ArrayList<>();
        List<Timer> unknown = new ArrayList<>();
        for (Timer t : m.values()) {
            if (t.endMs != 0) {
                if (t.endMs > now) {
                    known.add(t);
                }
            } else {
                unknown.add(t);
            }
        }
        known.sort((a, b) -> Long.compare(a.endMs, b.endMs));
        for (Timer t : known) {
            double rem = (t.endMs - now) / 1000.0;
            int color = rem <= 5 ? 0xFF55FF55 : 0xFFFFFF55;
            out.add(new HudDraw.Row(t.icon, t.name, fmt(rem), color));
        }
        for (Timer t : unknown) {
            long ago = (now - t.startMs) / 1000L;
            out.add(new HudDraw.Row(t.icon, t.name, ago + "s temu", 0xFFAAAAAA));
        }
        return out;
    }
}
