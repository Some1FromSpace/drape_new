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
    public static final int HIT = 0, JUMP = 1, TRAIL = 2, HUD = 3, COLOR = 4, SKY = 5, FOG = 6;
    private static final String[] KEYS = {"hit", "jump", "trail", "hud", "color", "sky", "fog"};
    private static final String[] NAMES = {
        "Hit particles", "Jump circles", "Trail", "HUD", "Effect color", "Sky color", "Fog color"};
    private static final String[] COLOR_NAMES = {"Blue", "Purple", "Pink", "Red", "Orange", "Green"};
    private static final int[] COLORS = {0x3D9BFF, 0xA66BFF, 0xFF6BC1, 0xFF4D4D, 0xFF9F33, 0x45D483};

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

    private static int choices(int i) {
        if (i == COLOR) return COLORS.length;
        return i == SKY || i == FOG ? COLORS.length + 1 : 2; // sky and fog: 0 is "Off"
    }

    public boolean on(int i) { return values[i] != 0; }

    /** The particle and HUD color as 0xRRGGBB. */
    public int color() { return COLORS[values[COLOR]]; }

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
        for (int i = 0; i < KEYS.length; i++) {
            String value;
            if (i == COLOR) value = COLOR_NAMES[values[i]];
            else if (i == SKY || i == FOG) value = values[i] == 0 ? "Off" : COLOR_NAMES[values[i] - 1];
            else value = values[i] == 0 ? "Off" : "On";
            out.add(NAMES[i] + ": " + value);
        }
        return out;
    }
}
