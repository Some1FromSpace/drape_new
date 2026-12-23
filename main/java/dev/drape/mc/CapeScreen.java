package dev.drape.mc;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import dev.drape.core.CapeImage;
import dev.drape.core.Catalog;
import dev.drape.core.Library;
import dev.drape.core.MenuPainter;
import dev.drape.core.Sound;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;

public final class CapeScreen extends Screen {
    private static final Identifier MENU = Identifier.fromNamespaceAndPath("drape", "menu");

    private final Library library = DrapeClient.library;
    private MenuPainter painter = new MenuPainter(library.customFont());
    private DynamicTexture texture;
    private List<String> capes = library.list();
    private List<MenuPainter.Hit> hits = List.of();
    private MenuPainter.State drawn;
    private int left, top, panelW, panelH, textureW, textureH;
    private int scroll;
    private boolean capturingKey, confirmDelete, error;
    private String hover = "";
    private String status = "Only you can see this cape. Press F5 to look at it.";

    private static final long OPEN_MS = 220, CLOSE_MS = 160;

    private final Thumbs thumbs = new Thumbs();
    private List<MenuPainter.Tile> tiles = List.of();
    private boolean gallery, more, showVisuals;
    private int tab, galleryRow;
    private long openedAt, closingAt;

    public CapeScreen() {
        super(Component.literal("Drape"));
    }

    @Override
    protected void init() {
        double fit = Math.min(1.0, Math.min((width - 8.0) / MenuPainter.WIDTH, (height - 8.0) / MenuPainter.HEIGHT));
        panelW = (int) Math.round(MenuPainter.WIDTH * fit);
        panelH = (int) Math.round(MenuPainter.HEIGHT * fit);
        left = (width - panelW) / 2;
        top = (height - panelH) / 2;
        drawn = null; // repaint at the new size
    }

    private void repaint() {
        String selected = library.selected();
        MenuPainter.State state = new MenuPainter.State(capes, selected, scroll,
                DrapeClient.openKey.getTranslatedKeyMessage().getString(), capturingKey,
                !selected.isEmpty() && Files.exists(library.soundFor(selected)), Sound.isPlaying(),
                confirmDelete, status, error, hover, gallery, tab, tiles, more,
                showVisuals ? DrapeClient.visuals.labels() : List.of());
        if (state.equals(drawn)) return;
        drawn = state;

        int guiScale = (int) minecraft.getWindow().getGuiScale();
        double px = (double) panelW * guiScale / MenuPainter.WIDTH;
        MenuPainter.Result result = painter.paint(state, px);
        hits = result.hits();
        int w = result.image().getWidth(), h = result.image().getHeight();
        if (texture == null || w != textureW || h != textureH) {
            releaseTexture();
            textureW = w;
            textureH = h;
            texture = new DynamicTexture(() -> "Drape menu", new NativeImage(w, h, true));
            minecraft.getTextureManager().register(MENU, texture);
        }
        CapeTexture.upload(texture, result.image());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        // The game has already blurred the world behind this screen.
        long now = Util.getMillis();
        if (openedAt == 0) openedAt = now;
        float shown = Math.min(1f, (now - openedAt) / (float) OPEN_MS);
        float ease = 1 - (1 - shown) * (1 - shown) * (1 - shown);
        if (closingAt != 0) {
            float gone = Math.min(1f, (now - closingAt) / (float) CLOSE_MS);
            ease *= 1 - gone * gone;
        }
        int tint = (Math.round(ease * 255) << 24) | 0xFFFFFF;
        float zoom = 0.9f + 0.1f * ease;

        refreshTiles();
        hover = closingAt == 0 ? hitAt(mouseX, mouseY) : "";
        repaint();

        graphics.pose().pushMatrix();
        graphics.pose().translate(width / 2f, height / 2f + (1 - ease) * 10);
        graphics.pose().scale(zoom, zoom);
        graphics.pose().translate(-width / 2f, -height / 2f);
        graphics.blit(RenderPipelines.GUI_TEXTURED, MENU, left, top, 0, 0,
                panelW, panelH, textureW, textureH, textureW, textureH, tint);

        if (gallery) {
            for (int i = 0; i < tiles.size(); i++) {
                MenuPainter.Tile tile = tiles.get(i);
                Thumbs.Thumb thumb = thumbs.get(tile.id());
                if (thumb.image != null) {
                    drawCape(graphics, thumb.texture, thumb.image,
                            tile.pictureX(i), tile.pictureY(i), 30, 48, tint);
                }
            }
        } else if (!showVisuals && CapeTexture.cape() != null) {
            drawCape(graphics, CapeTexture.ID, CapeTexture.cape(), MenuPainter.PREVIEW_X,
                    MenuPainter.PREVIEW_Y, MenuPainter.PREVIEW_W, MenuPainter.PREVIEW_H, tint);
        }
        graphics.pose().popMatrix();
    }

    /** Draws the back of a cape; x, y, w and h are in menu units. */
    private void drawCape(GuiGraphics graphics, Identifier id, CapeImage cape,
                          int x, int y, int w, int h, int tint) {
        double unit = (double) panelW / MenuPainter.WIDTH;
        int s = cape.scale();
        graphics.blit(RenderPipelines.GUI_TEXTURED, id,
                left + (int) Math.round(x * unit), top + (int) Math.round(y * unit),
                s, s,
                (int) Math.round(w * unit), (int) Math.round(h * unit),
                10 * s, 16 * s, cape.width(), cape.height(), tint);
    }

    private List<String> galleryIds() {
        List<String> ids = new ArrayList<>();
        // Tabs: 0 All, 1 Animated, 2 Official, 3 Yours.
        if (tab != 2) {
            for (String name : capes) {
                if (tab != 1 || Library.extension(name).equals("gif")) ids.add(name);
            }
        }
        if (tab != 3) {
            for (Catalog.Entry entry : Catalog.all()) {
                boolean animated = entry.id().startsWith("included:");
                if (tab == 0 || (tab == 1) == animated) ids.add(entry.id());
            }
        }
        return ids;
    }

    private void refreshTiles() {
        if (!gallery) return;
        List<String> ids = galleryIds();
        int rows = (ids.size() + MenuPainter.COLUMNS - 1) / MenuPainter.COLUMNS;
        galleryRow = Math.max(0, Math.min(galleryRow, rows - MenuPainter.GRID_ROWS));
        more = rows > MenuPainter.GRID_ROWS;
        int from = galleryRow * MenuPainter.COLUMNS;
        int to = Math.min(ids.size(), from + MenuPainter.COLUMNS * MenuPainter.GRID_ROWS);
        List<MenuPainter.Tile> next = new ArrayList<>();
        Set<String> visible = new HashSet<>();
        for (String id : ids.subList(from, to)) {
            Thumbs.Thumb thumb = thumbs.get(id);
            visible.add(id);
            next.add(new MenuPainter.Tile(id, Catalog.name(id), thumb.failed, thumb.image != null));
        }
        thumbs.keep(visible);
        tiles = next;
    }

    private String hitAt(double mouseX, double mouseY) {
        double x = (mouseX - left) * MenuPainter.WIDTH / panelW;
        double y = (mouseY - top) * MenuPainter.HEIGHT / panelH;
        for (MenuPainter.Hit hit : hits) {
            if (hit.contains(x, y)) return hit.id();
        }
        return "";
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (closingAt != 0 || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        String id = hitAt(event.x(), event.y());
        if (!id.equals("delete")) confirmDelete = false;
        if (!id.equals("key")) capturingKey = false;
        try {
            if (id.startsWith("cape:")) {
                String name = id.substring(5);
                Thumbs.Thumb thumb = gallery ? thumbs.get(name) : null;
                if (thumb != null && thumb.failed) {
                    thumbs.forget(name);
                    say("Trying again…");
                } else if (thumb != null && thumb.image == null) {
                    say("Still loading " + Catalog.name(name));
                } else {
                    equip(name);
                }
            } else if (id.equals("gallery")) {
                gallery = true;
                say("Click a cape to wear it.");
            } else if (id.equals("visuals")) {
                showVisuals = true;
                tab = 0;
            } else if (id.startsWith("vis:")) {
                try {
                    DrapeClient.visuals.next(Integer.parseInt(id.substring(4)));
                } catch (IOException e) {
                    say("Could not save that setting");
                }
            } else if (id.equals("back")) {
                showVisuals = false;
                leaveGallery();
            } else if (id.startsWith("tab:")) {
                tab = Integer.parseInt(id.substring(4));
                galleryRow = 0;
            } else if (id.equals("close")) {
                onClose();
            } else if (id.equals("folder")) {
                Util.getPlatform().openPath(library.folder());
                say("Add files there, then reopen this menu.");
            } else if (id.equals("key")) {
                capturingKey = true;
                say("Press the new key, or Escape to cancel.");
            } else if (id.equals("sound")) {
                if (Sound.isPlaying()) Sound.stop();
                else playSound(library.selected());
            } else if (id.equals("delete")) {
                if (!confirmDelete) {
                    confirmDelete = true;
                } else {
                    confirmDelete = false;
                    String name = library.selected();
                    Sound.stop();
                    CapeTexture.show("");
                    library.delete(name);
                    capes = library.list();
                    scroll = 0;
                    say("Deleted " + name);
                }
            }
        } catch (IOException e) {
            fail(e);
        }
        return true;
    }

    private void equip(String name) throws IOException {
        Sound.stop();
        CapeTexture.show(name);
        library.select(name);
        if (name.isEmpty()) {
            say("Cape removed. Your normal cape is back.");
        } else {
            say("Equipped " + Catalog.name(name));
            playSound(name);
        }
    }

    private void playSound(String cape) {
        Sound.play(library.soundFor(cape), minecraft.options.getSoundSourceVolume(SoundSource.MASTER));
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        if (closingAt != 0 || showVisuals) return;
        // Images first, so an MP3 dropped with them attaches to the new cape.
        List<Path> ordered = files.stream()
                .sorted((a, b) -> Boolean.compare(isSound(a), isSound(b)))
                .toList();
        for (Path file : ordered) {
            try {
                String type = Library.extension(file.getFileName().toString());
                switch (type) {
                    case "png", "gif" -> {
                        equip(library.addImage(file));
                        capes = library.list();
                        scroll = Math.max(0, capes.indexOf(library.selected()) + 2 - MenuPainter.ROWS);
                        if (gallery) { tab = 3; galleryRow = Integer.MAX_VALUE; }
                    }
                    case "mp3" -> {
                        library.addSound(library.selected(), file);
                        playSound(library.selected());
                        say("Sound added");
                    }
                    case "ttf", "otf" -> {
                        library.setFont(file);
                        painter = new MenuPainter(library.customFont());
                        drawn = null;
                        say("Menu font changed");
                    }
                    default -> throw new IOException("Use PNG, GIF, MP3 or TTF files");
                }
            } catch (IOException e) {
                fail(e);
            }
        }
    }

    private static boolean isSound(Path file) {
        return Library.extension(file.getFileName().toString()).equals("mp3");
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (closingAt != 0) return true;
        if (capturingKey) {
            InputConstants.Key key = InputConstants.getKey(event);
            capturingKey = false;
            if (key.getValue() == InputConstants.KEY_ESCAPE) {
                say("Key unchanged");
            } else {
                DrapeClient.openKey.setKey(key);
                KeyMapping.resetMapping();
                minecraft.options.save();
                say("Menu key saved");
            }
            return true;
        }
        if (DrapeClient.openKey.matches(event)) {
            onClose();
            return true;
        }
        if ((gallery || showVisuals) && event.key() == InputConstants.KEY_ESCAPE) {
            showVisuals = false;
            leaveGallery();
            return true;
        }
        return super.keyPressed(event); // Escape closes
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (gallery) {
            galleryRow = Math.max(0, galleryRow - (int) Math.signum(scrollY)); // upper bound: refreshTiles
            return true;
        }
        int max = Math.max(0, capes.size() + 1 - MenuPainter.ROWS);
        scroll = Math.max(0, Math.min(max, scroll - (int) Math.signum(scrollY)));
        return true;
    }

    private void leaveGallery() {
        gallery = false;
        tiles = List.of();
        thumbs.keep(Set.of());
    }

    /** Starts the closing animation; {@link #tick} removes the screen when it has finished. */
    @Override
    public void onClose() {
        if (closingAt == 0) closingAt = Util.getMillis();
    }

    @Override
    public void tick() {
        if (closingAt != 0 && Util.getMillis() - closingAt >= CLOSE_MS) super.onClose();
    }

    private void say(String message) {
        status = message;
        error = false;
    }

    private void fail(IOException e) {
        status = e.getMessage() == null ? "That did not work" : e.getMessage();
        error = true;
    }

    private void releaseTexture() {
        if (texture != null) {
            minecraft.getTextureManager().release(MENU);
            texture = null;
        }
    }

    @Override
    public void removed() {
        releaseTexture();
        thumbs.keep(Set.of());
        drawn = null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
