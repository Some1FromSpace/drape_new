package dev.drape.core;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Draws the whole menu with Java2D, so it gets smooth corners and any TrueType font. */
public final class MenuPainter {
    public static final int WIDTH = 440;
    public static final int HEIGHT = 280;
    public static final int ROWS = 6;
    public static final int COLUMNS = 7, GRID_ROWS = 3;
    public static final List<String> TABS = List.of("All", "Animated", "Official", "Yours");
    /** Where the live cape preview goes, in menu units. */
    public static final int PREVIEW_X = 252, PREVIEW_Y = 64, PREVIEW_W = 85, PREVIEW_H = 136;

    public record Hit(String id, int x, int y, int w, int h) {
        public boolean contains(double px, double py) {
            return px >= x && py >= y && px < x + w && py < y + h;
        }
    }

    /** Gallery tile: where it sits and where its cape picture goes, in menu units. */
    public record Tile(String id, String name, boolean failed, boolean loaded) {
        public static int x(int i) { return 13 + i % COLUMNS * 60; }
        public static int y(int i) { return 58 + i / COLUMNS * 69; }
        public int pictureX(int i) { return x(i) + 12; }
        public int pictureY(int i) { return y(i) + 5; }
    }

    public record State(List<String> capes, String selected, int scroll, String keyName,
                        boolean capturingKey, boolean hasSound, boolean playing,
                        boolean confirmDelete, String status, boolean error, String hover,
                        boolean gallery, int tab, List<Tile> tiles, boolean more, List<String> visuals) {}

    public record Result(BufferedImage image, List<Hit> hits) {}

    private static final Color TEXT = new Color(255, 255, 255, 240);
    private static final Color DIM = new Color(235, 238, 248, 160);
    private static final Color ACCENT = new Color(10, 132, 255);

    private final Font regular;
    private final Font bold;

    public MenuPainter(Path customFont) {
        Font custom = null;
        if (customFont != null && Files.exists(customFont)) {
            try {
                custom = Font.createFont(Font.TRUETYPE_FONT, customFont.toFile());
            } catch (IOException | FontFormatException ignored) {
                // fall back to the bundled font
            }
        }
        regular = custom != null ? custom : bundled("inter.ttf");
        bold = custom != null ? custom.deriveFont(Font.BOLD) : bundled("inter-semibold.ttf");
    }

    private static Font bundled(String file) {
        try (InputStream in = MenuPainter.class.getResourceAsStream("/assets/drape/font/" + file)) {
            if (in == null) throw new IOException("missing " + file);
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (IOException | FontFormatException e) {
            return new Font(Font.SANS_SERIF, Font.PLAIN, 12);
        }
    }

    /** @param px image pixels per menu unit, so text stays sharp at any GUI scale */
    public Result paint(State s, double px) {
        BufferedImage image = new BufferedImage((int) Math.ceil(WIDTH * px), (int) Math.ceil(HEIGHT * px),
                BufferedImage.TYPE_INT_ARGB);
        List<Hit> hits = new ArrayList<>();
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.scale(px, px);

        // Window: tinted glass with a bright rim and a soft sheen.
        Shape window = round(0.5, 0.5, WIDTH - 1, HEIGHT - 1, 18);
        g.setPaint(new GradientPaint(0, 0, new Color(62, 68, 92, 190), WIDTH, HEIGHT, new Color(22, 24, 36, 215)));
        g.fill(window);
        g.setPaint(new GradientPaint(0, 0, new Color(255, 255, 255, 55), 0, 90, new Color(255, 255, 255, 0)));
        g.fill(window);
        rim(g, window);

        // Traffic lights. Red closes.
        light(g, 14, new Color(255, 95, 87));
        light(g, 27, new Color(254, 188, 46));
        light(g, 40, new Color(40, 200, 64));
        hits.add(new Hit("close", 11, 10, 14, 14));
        text(g, bold, 12, TEXT, s.gallery() ? "Gallery" : s.visuals().isEmpty() ? "Drape" : "Visuals",
                WIDTH / 2, 20, true);
        if (!s.visuals().isEmpty()) {
            button(g, hits, s, "back", "Back", 368, 8, 60, false);
            visuals(g, hits, s);
            text(g, regular, 8, DIM, "Some servers restrict visual mods, so check their rules.", WIDTH / 2, 266, true);
            g.dispose();
            return new Result(image, hits);
        }
        if (s.gallery()) {
            gallery(g, hits, s);
            g.dispose();
            return new Result(image, hits);
        }

        // Sidebar
        glass(g, round(10, 32, 150, 238, 12), new Color(255, 255, 255, 22));
        text(g, bold, 9, DIM, "LIBRARY", 20, 47, false);
        List<String> entries = new ArrayList<>();
        entries.add("");
        entries.addAll(s.capes());
        for (int row = 0; row < ROWS && row + s.scroll() < entries.size(); row++) {
            String name = entries.get(row + s.scroll());
            String id = "cape:" + name;
            int y = 54 + row * 26;
            boolean on = name.equals(s.selected());
            if (on || id.equals(s.hover())) {
                g.setColor(on ? new Color(10, 132, 255, 225) : new Color(255, 255, 255, 30));
                g.fill(round(16, y, 138, 23, 8));
            }
            text(g, regular, 10, TEXT, fit(g, regular, 10, name.isEmpty() ? "No cape" : Catalog.name(name), 122), 24, y + 15, false);
            hits.add(new Hit(id, 16, y, 138, 23));
        }
        if (entries.size() > ROWS) {
            text(g, regular, 8, DIM, "Scroll for more", 85, 220, true);
        }
        button(g, hits, s, "visuals", "Visuals", 368, 8, 60, false);
        button(g, hits, s, "gallery", "Gallery", 16, 236, 66, true);
        button(g, hits, s, "folder", "Folder", 88, 236, 66, false);

        // Preview card
        glass(g, round(170, 32, 260, 200, 12), new Color(255, 255, 255, 18));
        String title = s.selected().isEmpty() ? "No cape" : Catalog.name(s.selected());
        text(g, bold, 11, TEXT, fit(g, bold, 11, title, 236), 300, 50, true);
        g.setColor(new Color(0, 0, 0, 55));
        g.fill(round(PREVIEW_X - 6, PREVIEW_Y - 6, PREVIEW_W + 12, PREVIEW_H + 12, 10));
        if (s.selected().isEmpty()) {
            text(g, regular, 10, DIM, "Drop a file", 294, 128, true);
            text(g, regular, 10, DIM, "on this window", 294, 142, true);
        }
        text(g, regular, 8, DIM, "PNG / GIF up to 4096px  ·  MP3 up to 10 MB", 300, 221, true);
        if (!s.selected().isEmpty()) {
            if (s.hasSound()) {
                button(g, hits, s, "sound", s.playing() ? "Stop" : "Play", 366, 112, 52, false);
            } else {
                text(g, regular, 8, DIM, "Drop an MP3", 392, 120, true);
                text(g, regular, 8, DIM, "to add sound", 392, 131, true);
            }
            if (!Catalog.contains(s.selected())) {
                button(g, hits, s, "delete", s.confirmDelete() ? "Sure?" : "Delete", 366, 140, 52, false);
            }
        }

        // Key setting
        text(g, regular, 10, TEXT, "Open menu key", 174, 253, false);
        button(g, hits, s, "key", s.capturingKey() ? "Press a key…" : s.keyName(), 322, 240, 104, s.capturingKey());
        Color statusColor = s.error() ? new Color(255, 130, 120) : DIM;
        text(g, regular, 8, statusColor, fit(g, regular, 8, s.status(), 256), 174, 269, false);

        g.dispose();
        return new Result(image, hits);
    }

    private static final String[] CATEGORIES = {"Combat", "Movement", "World", "HUD", "Cosmetic"};
    private static final int[][] ROWS_IN = {
        {Visuals.HIT, Visuals.HIT_STYLE, Visuals.AMOUNT, Visuals.TARGET},
        {Visuals.JUMP, Visuals.RING, Visuals.CIRCLE, Visuals.TRAIL, Visuals.TRAIL_STYLE},
        {Visuals.SKYBOX, Visuals.ATMOSPHERE, Visuals.STRENGTH, Visuals.SKY, Visuals.FOG, Visuals.AMBIENT, Visuals.COLOR, Visuals.SIZE},
        {Visuals.HUD, Visuals.INFO, Visuals.CORNER, Visuals.BACKDROP, Visuals.FPS, Visuals.CPS, Visuals.ARMOR, Visuals.POTIONS, Visuals.INVENTORY},
        {Visuals.HAT, Visuals.AURA, Visuals.COLOR}};

    /** Category tabs, then one card per setting; clicking a card cycles its value. */
    private void visuals(Graphics2D g, List<Hit> hits, State s) {
        int tab = Math.max(0, Math.min(s.tab(), CATEGORIES.length - 1));
        for (int i = 0; i < CATEGORIES.length; i++) {
            button(g, hits, s, "tab:" + i, CATEGORIES[i], 30 + i * 77, 34, 72, i == tab);
        }
        int y = 62;
        int step = ROWS_IN[tab].length > 8 ? 22 : 25; // squeeze the longest page to fit
        for (int index : ROWS_IN[tab]) {
            String label = s.visuals().get(index);
            int colon = label.indexOf(": ");
            String name = label.substring(0, colon), value = label.substring(colon + 2);
            String id = "vis:" + index;
            glass(g, round(50, y, 340, step - 2, 8), new Color(255, 255, 255, id.equals(s.hover()) ? 50 : 22));
            text(g, bold, 9, TEXT, name, 62, y + 15, false);
            int swatch = Visuals.swatch(value);
            if (swatch >= 0) {
                g.setColor(new Color(swatch));
                g.fill(round(288, y + 6, 11, 11, 5.5));
            }
            g.setColor(value.equals("Off") ? new Color(0, 0, 0, 70) : ACCENT);
            g.fill(round(306, y + 4, 76, 15, 7.5));
            text(g, bold, 8, TEXT, value, 344, y + 15, true);
            hits.add(new Hit(id, 50, y, 340, step - 2));
            y += step;
        }
    }

    private void gallery(Graphics2D g, List<Hit> hits, State s) {
        button(g, hits, s, "back", "Back", 368, 8, 60, false);
        for (int i = 0; i < TABS.size(); i++) {
            button(g, hits, s, "tab:" + i, TABS.get(i), 76 + i * 73, 32, 69, i == s.tab());
        }
        for (int i = 0; i < s.tiles().size(); i++) {
            Tile t = s.tiles().get(i);
            int x = Tile.x(i), y = Tile.y(i);
            String id = "cape:" + t.id();
            boolean on = t.id().equals(s.selected());
            Color fill = on ? new Color(10, 132, 255, 150)
                    : new Color(255, 255, 255, id.equals(s.hover()) ? 55 : 20);
            glass(g, round(x, y, 56, 65, 8), fill);
            g.setColor(new Color(0, 0, 0, 60));
            g.fill(round(t.pictureX(i), t.pictureY(i), 30, 48, 2));
            if (!t.loaded()) {
                text(g, regular, 7, DIM, t.failed() ? "Retry" : "Loading", x + 28, y + 32, true);
            }
            text(g, regular, 7, TEXT, fit(g, regular, 7, t.name(), 52), x + 28, y + 61, true);
            hits.add(new Hit(id, x, y, 56, 65));
        }
        if (s.tiles().isEmpty()) {
            text(g, regular, 10, DIM, "Drop a PNG or GIF here to add your first cape", WIDTH / 2, 150, true);
        }
        Color color = s.error() ? new Color(255, 130, 120) : DIM;
        text(g, regular, 8, color, fit(g, regular, 8, s.status(), 320), 13, 273, false);
        if (s.more()) text(g, regular, 8, DIM, "Scroll for more", 372, 273, false);
    }

    private void button(Graphics2D g, List<Hit> hits, State s, String id, String label,
                        int x, int y, int w, boolean active) {
        Shape shape = round(x, y, w, 21, 10.5);
        Color fill = active ? ACCENT : new Color(255, 255, 255, id.equals(s.hover()) ? 70 : 36);
        glass(g, shape, fill);
        text(g, bold, 9, TEXT, fit(g, bold, 9, label, w - 10), x + w / 2, y + 14, true);
        hits.add(new Hit(id, x, y, w, 21));
    }

    private static Shape round(double x, double y, double w, double h, double r) {
        return new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2);
    }

    private static void glass(Graphics2D g, Shape shape, Color fill) {
        g.setColor(fill);
        g.fill(shape);
        rim(g, shape);
    }

    private static void rim(Graphics2D g, Shape shape) {
        Rectangle2D b = shape.getBounds2D();
        g.setStroke(new BasicStroke(0.8f));
        g.setPaint(new GradientPaint((float) b.getX(), (float) b.getY(), new Color(255, 255, 255, 120),
                (float) b.getX(), (float) b.getMaxY(), new Color(255, 255, 255, 25)));
        g.draw(shape);
    }

    private static void light(Graphics2D g, double cx, Color color) {
        g.setColor(color);
        g.fill(new Ellipse2D.Double(cx, 13, 8, 8));
    }

    private static Font sized(Graphics2D g, Font font, float size) {
        Font f = font.deriveFont(size);
        g.setFont(f);
        return f;
    }

    private static String fit(Graphics2D g, Font font, float size, String text, int width) {
        sized(g, font, size);
        FontMetrics m = g.getFontMetrics();
        if (m.stringWidth(text) <= width) return text;
        int n = text.length();
        while (n > 0 && m.stringWidth(text.substring(0, n) + "…") > width) n--;
        return text.substring(0, n) + "…";
    }

    private static void text(Graphics2D g, Font font, float size, Color color, String text,
                             int x, int y, boolean centered) {
        sized(g, font, size);
        g.setComposite(AlphaComposite.SrcOver);
        g.setColor(color);
        float left = centered ? x - g.getFontMetrics().stringWidth(text) / 2f : x;
        g.drawString(text, left, y);
    }
}
