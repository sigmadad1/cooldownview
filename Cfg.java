package pl.cooldownview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Ustawienia moda zapisywane w config/cooldownview.json */
public final class Cfg {
    /** Pozycja lewego gornego rogu okienka jako ulamek ekranu (0..1). */
    public static float hudX = 0.78f;
    public static float hudY = 0.55f;
    /** Rozmiar okienka (1.0 = 100%). */
    public static float scale = 1.0f;

    public static boolean showNick = true;
    public static boolean showHead = true;
    public static boolean showArmor = true;
    public static boolean showHand = true;
    public static boolean showCooldowns = true;
    public static int maxDistance = 64;

    /** Czasy wpisane recznie (sekundy). Klucz: nazwa itemu malymi literami, np. "blok widmo". */
    public static final Map<String, Integer> manual = new TreeMap<>();
    /** Czasy nauczone automatycznie z Twoich wlasnych paskow (bossbar). */
    public static final Map<String, Integer> learned = new TreeMap<>();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private Cfg() {
    }

    private static Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("cooldownview.json");
    }

    /** Zamienia nazwe itemu na klucz: male litery, bez kolorow i znaczkow. */
    public static String norm(String s) {
        if (s == null) {
            return "";
        }
        s = s.replaceAll("\u00a7.", "");
        StringBuilder b = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                b.append(Character.toLowerCase(c));
                space = false;
            } else if (Character.isWhitespace(c) || c == '_' || c == '-') {
                if (!space && b.length() > 0) {
                    b.append(' ');
                    space = true;
                }
            }
        }
        return b.toString().trim();
    }

    private static boolean bool(JsonObject o, String name, boolean def) {
        return o.has(name) ? o.get(name).getAsBoolean() : def;
    }

    public static void load() {
        try {
            Path f = file();
            if (!Files.exists(f)) {
                save();
                return;
            }
            JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
            if (o.has("hudX")) {
                hudX = o.get("hudX").getAsFloat();
            }
            if (o.has("hudY")) {
                hudY = o.get("hudY").getAsFloat();
            }
            if (o.has("scale")) {
                scale = Math.max(0.5f, Math.min(3.0f, o.get("scale").getAsFloat()));
            }
            showNick = bool(o, "showNick", showNick);
            showHead = bool(o, "showHead", showHead);
            showArmor = bool(o, "showArmor", showArmor);
            showHand = bool(o, "showHand", showHand);
            showCooldowns = bool(o, "showCooldowns", showCooldowns);
            if (o.has("maxDistance")) {
                maxDistance = Math.max(5, Math.min(128, o.get("maxDistance").getAsInt()));
            }
            readMap(o, "manual", manual);
            readMap(o, "learned", learned);
        } catch (Exception e) {
            System.err.println("[CooldownView] Nie udalo sie wczytac configu: " + e);
        }
    }

    private static void readMap(JsonObject o, String name, Map<String, Integer> target) {
        target.clear();
        if (!o.has(name) || !o.get(name).isJsonObject()) {
            return;
        }
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(name).entrySet()) {
            try {
                String key = norm(e.getKey());
                int v = e.getValue().getAsInt();
                if (!key.isEmpty() && v > 0) {
                    target.put(key, v);
                }
            } catch (Exception ignored) {
                // zly wpis - pomijamy
            }
        }
    }

    private static JsonObject toJson(Map<String, Integer> m) {
        JsonObject j = new JsonObject();
        for (Map.Entry<String, Integer> e : m.entrySet()) {
            j.addProperty(e.getKey(), e.getValue());
        }
        return j;
    }

    public static void save() {
        try {
            JsonObject o = new JsonObject();
            o.addProperty("hudX", hudX);
            o.addProperty("hudY", hudY);
            o.addProperty("scale", scale);
            o.addProperty("showNick", showNick);
            o.addProperty("showHead", showHead);
            o.addProperty("showArmor", showArmor);
            o.addProperty("showHand", showHand);
            o.addProperty("showCooldowns", showCooldowns);
            o.addProperty("maxDistance", maxDistance);
            o.add("manual", toJson(manual));
            o.add("learned", toJson(learned));
            Path f = file();
            Files.createDirectories(f.getParent());
            Files.writeString(f, GSON.toJson(o));
        } catch (Exception e) {
            System.err.println("[CooldownView] Nie udalo sie zapisac configu: " + e);
        }
    }
}
