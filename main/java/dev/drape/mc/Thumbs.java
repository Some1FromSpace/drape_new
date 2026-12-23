package dev.drape.mc;

import com.mojang.blaze3d.platform.NativeImage;
import dev.drape.core.CapeImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Textures for the gallery tiles on screen, loaded in the background. Render thread only. */
final class Thumbs {
    private static final ExecutorService LOADER = Executors.newFixedThreadPool(3, task -> {
        Thread t = new Thread(task, "Drape gallery");
        t.setDaemon(true);
        return t;
    });

    static final class Thumb {
        private CompletableFuture<CapeImage> loading;
        private int frame;
        Identifier texture;
        DynamicTexture pixels;
        CapeImage image;
        boolean failed;
    }

    private final Map<String, Thumb> thumbs = new HashMap<>();
    private int nextId;

    /** Returns the tile's picture, starting to load it if needed, and advances its animation. */
    Thumb get(String id) {
        Thumb t = thumbs.computeIfAbsent(id, key -> {
            Thumb created = new Thumb();
            created.loading = CompletableFuture.supplyAsync(() -> {
                try {
                    return CapeImage.load(DrapeClient.library.fetch(key));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, LOADER);
            return created;
        });
        if (t.image == null && !t.failed && t.loading.isDone()) {
            if (t.loading.isCompletedExceptionally()) {
                t.failed = true;
            } else {
                t.image = t.loading.join();
                t.texture = Identifier.fromNamespaceAndPath("drape", "gallery/" + nextId++);
                int w = t.image.width(), h = t.image.height();
                t.pixels = new DynamicTexture(() -> "Drape gallery cape", new NativeImage(w, h, true));
                Minecraft.getInstance().getTextureManager().register(t.texture, t.pixels);
                CapeTexture.upload(t.pixels, t.image.frames().get(0));
            }
        }
        if (t.image != null && t.image.frames().size() > 1) {
            int frame = t.image.frameAt(System.currentTimeMillis());
            if (frame != t.frame) {
                t.frame = frame;
                CapeTexture.upload(t.pixels, t.image.frames().get(frame));
            }
        }
        return t;
    }

    void forget(String id) {
        release(thumbs.remove(id));
    }

    /** Frees everything that is no longer on screen. */
    void keep(Set<String> visible) {
        thumbs.entrySet().removeIf(e -> {
            if (visible.contains(e.getKey())) return false;
            release(e.getValue());
            return true;
        });
    }

    private static void release(Thumb t) {
        if (t != null && t.texture != null) Minecraft.getInstance().getTextureManager().release(t.texture);
    }
}
