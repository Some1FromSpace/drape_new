package dev.drape.core;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gallery capes that are not the player's own files. An id is "official:slug" (downloaded from
 * Mojang's texture server once, then cached) or "included:slug" (an animated GIF inside the jar).
 */
public final class Catalog {
    public record Entry(String id, String name, String source) {}

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();

    static {
        for (String slug : List.of("aurora-drift", "falling-stars", "lava-flow", "rolling-tide")) {
            String name = Character.toUpperCase(slug.charAt(0)) + slug.substring(1).replace('-', ' ');
            add(new Entry("included:" + slug, name, "/assets/drape/gallery/" + slug + ".gif"));
        }
        try (InputStream in = Catalog.class.getResourceAsStream("/assets/drape/gallery/official.tsv")) {
            if (in != null) {
                new String(in.readAllBytes(), StandardCharsets.UTF_8).lines().forEach(line -> {
                    String[] p = line.split("\t");
                    if (p.length == 3) {
                        add(new Entry("official:" + p[0], p[1], "https://textures.minecraft.net/texture/" + p[2]));
                    }
                });
            }
        } catch (IOException e) {
            System.err.println("[Drape] Could not read the cape list: " + e.getMessage());
        }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    private Catalog() {}

    private static void add(Entry e) { ENTRIES.put(e.id(), e); }

    public static List<Entry> all() { return List.copyOf(ENTRIES.values()); }

    public static Entry get(String id) { return ENTRIES.get(id); }

    public static boolean contains(String id) { return ENTRIES.containsKey(id); }

    /** The name to show for a catalog id or a library file name. */
    public static String name(String id) {
        Entry e = ENTRIES.get(id);
        return e == null ? id : e.name();
    }

    /** Where a catalog cape is kept on disk. */
    static Path cached(Path root, String id) {
        int colon = id.indexOf(':');
        String kind = id.substring(0, colon);
        return root.resolve(kind).resolve(id.substring(colon + 1) + (kind.equals("official") ? ".png" : ".gif"));
    }

    /** Makes sure the cape is on disk. May use the network, so call it off the render thread. */
    static void fetch(Entry e, Path target) throws IOException {
        if (Files.exists(target)) return;
        Files.createDirectories(target.getParent());
        Path part = Files.createTempFile(target.getParent(), "cape", ".part");
        try {
            if (e.source().startsWith("https://")) {
                HttpRequest request = HttpRequest.newBuilder(URI.create(e.source()))
                        .timeout(Duration.ofSeconds(20)).build();
                HttpResponse<Path> response = HTTP.send(request, HttpResponse.BodyHandlers.ofFile(part));
                if (response.statusCode() != 200) throw new IOException("Download failed: " + response.statusCode());
            } else {
                try (InputStream in = Catalog.class.getResourceAsStream(e.source())) {
                    if (in == null) throw new IOException("Missing from the mod jar");
                    Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("Download stopped", ex);
        } finally {
            Files.deleteIfExists(part);
        }
    }
}
