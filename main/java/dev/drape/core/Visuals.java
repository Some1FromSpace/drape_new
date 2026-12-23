package dev.drape.core;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/** The visual-effect switches, saved in config/drape/visuals.properties. All start switched off. */
public final class Visuals {
    public static final int HIT = 0, JUMP = 1, TRAIL = 2, HUD = 3, COLOR = 4, SKY = 5, FOG = 6,
            HIT_STYLE = 7, TRAIL_STYLE = 8, AMOUNT = 9, SIZE = 10, CIRCLE = 11,
            CORNER = 12, FPS = 13, CPS = 14, ARMOR = 15, POTIONS = 16, TARGET = 17,
            ATMOSPHERE = 18, STRENGTH = 19, BACKDROP = 20,
            AMBIENT = 21, INFO = 22, RING = 23, SKYBOX = 24,
            HAT = 25, AURA = 26, INVENTORY = 27;
    private static final String[] KEYS = {"hit", "jump", "trail", "hud", "color", "sky", "fog",
        "hitStyle", "trailStyle", "amount", "size", "circle", "corner", "fps", "cps", "armor", "potions", "target",
        "atmosphere", "strength", "backdrop",
        "ambient", "info", "ring", "skybox",
        "hat", "aura", "inventory"};
    private static final String[] NAMES = {
        "Hit particles", "Jump circles", "Trail", "HUD", "Effect color", "Sky color", "Fog color",
        "Hit style", "Trail style", "Hit amount", "Dust size", "Circle size",
        "HUD side", "FPS counter", "CPS counter", "Armor", "Potions", "Target info",
        "Atmosphere", "Weather strength", "HUD style",
        "Ambient fireflies", "Info panel", "Circle style", "Sky scene",
        "China hat", "Aura", "HUD inventory"};
    private static final String[] COLOR_NAMES = {
        "Blue", "Purple", "Pink", "Red", "Orange", "Green", "Yellow", "Cyan", "White", "Rainbow"};
    private static final int[] COLORS = {
        0x3D9BFF, 0xA66BFF, 0xFF6BC1, 0xFF4D4D, 0xFF9F33, 0x45D483, 0xFFE14D, 0x4DE8FF, 0xFFFFFF};
    public static final String[] STYLES = {"Dust", "Stars", "Flames", "Hearts", "Crits"};
    private static final String[] HIT_STYLES = {"Glow", "Stars", "Flames", "Hearts", "Crits"};
    private static final String[] LEVELS = {"Normal", "High", "Low"};
    private static final String[] SIZES = {"Normal", "Big", "Small"};

    private final Path file;
    private final int[] values = new int[KEYS.length];

    public Visuals(Path root) {
        file = root.resolve("visuals.properties");
        if (!Files.exists(file)) return;
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(file)) {
            p.load(r);
            for (int i = 0; i < KEYS.length; i++) {
                values[i] = Math.floorMod(Integer.parseInt(p.getProperty(KEYS[i], "0")), choices(i));
            }
        } catch (IOException | IllegalArgumentException e) {
            System.err.println("[Drape] Could not read visual settings: " + e.getMessage());
        }
    }

    private static String[] options(int i) {
        return switch (i) {
            case HIT, JUMP, TRAIL, HUD, TARGET, AMBIENT, INFO, HAT, AURA -> new String[] {"Off", "On"};
            case FPS, CPS, ARMOR, POTIONS, INVENTORY -> new String[] {"On", "Off"}; // shown unless turned off
            case COLOR -> COLOR_NAMES;
            case SKY, FOG -> {
                String[] out = new String[COLORS.length + 1];
                out[0] = "Off";
                System.arraycopy(COLOR_NAMES, 0, out, 1, COLORS.length);
                yield out;
            }
            case HIT_STYLE -> HIT_STYLES;
            case TRAIL_STYLE -> STYLES;
            case SKYBOX -> new String[] {"Off", "Golden stream", "Aurora", "Snowy"};
            case AMOUNT, STRENGTH -> LEVELS;
            case BACKDROP -> new String[] {"Classic", "Dark", "Glass", "Panels"};
            case RING -> new String[] {"Glow", "Swirl", "Text"};
            case ATMOSPHERE -> new String[] {"Off", "Golden", "Rain", "Snow"};
            case SIZE, CIRCLE -> SIZES;
            default -> new String[] {"Left", "Right"};
        };
    }

    private static int choices(int i) { return options(i).length; }

    /** The preview color for a color name, or -1 if the value is not a color. */
    public static int swatch(String value) {
        for (int i = 0; i < COLORS.length; i++) if (COLOR_NAMES[i].equals(value)) return COLORS[i];
        return -1;
    }

    /** Sky or fog color: the player's own choice first, then the atmosphere's; -1 keeps vanilla. */
    public int skyTint(int setting) {
        if (values[setting] != 0) return tint(setting);
        return new int[] {-1, 0xFFC04D, 0x6B7C93, 0xCFE0F0}[values[ATMOSPHERE]];
    }

    public boolean on(int i) { return values[i] != 0; }

    /** For settings that are shown unless turned off. */
    public boolean shown(int i) { return values[i] == 0; }

    public int value(int i) { return values[i]; }

    /** The particle and HUD color as 0xRRGGBB. */
    public int color() {
        if (values[COLOR] < COLORS.length) return COLORS[values[COLOR]];
        return java.awt.Color.HSBtoRGB(System.currentTimeMillis() % 3000 / 3000f, 0.7f, 1f) & 0xFFFFFF;
    }

    /** The chosen sky or fog color as 0xRRGGBB; only meaningful when {@link #on} is true. */
    public int tint(int i) { return COLORS[Math.max(0, values[i] - 1)]; }

    public void next(int i) throws IOException {
        values[i] = (values[i] + 1) % choices(i);
        Properties p = new Properties();
        for (int k = 0; k < KEYS.length; k++) p.setProperty(KEYS[k], Integer.toString(values[k]));
        try (Writer w = Files.newBufferedWriter(file)) {
            p.store(w, "Drape visuals");
        }
    }

    public List<String> labels() {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < KEYS.length; i++) out.add(NAMES[i] + ": " + options(i)[values[i]]);
        return out;
    }
}
