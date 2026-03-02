package pl.luma;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

public class ModManager {

    private static final Path MODS_DIR = Models.GAME_DIR.resolve("mods");

    public static class ModEntry {
        public final String fileName; // oryginalna nazwa pliku
        public       Path   path;
        public       boolean enabled;

        public ModEntry(Path p) {
            this.path     = p;
            this.fileName = p.getFileName().toString();
            this.enabled  = fileName.endsWith(".jar") && !fileName.endsWith(".jar.disabled");
        }

        /** Wyświetlana nazwa – bez rozszerzeń */
        public String displayName() {
            String n = fileName;
            if (n.endsWith(".jar.disabled")) n = n.substring(0, n.length() - 13); // ".jar.disabled"=13
            else if (n.endsWith(".jar"))     n = n.substring(0, n.length() - 4);
            return n;
        }
    }

    public static List<ModEntry> scan() {
        if (!Files.exists(MODS_DIR)) {
            try { Files.createDirectories(MODS_DIR); } catch (IOException ignored) {}
            return Collections.emptyList();
        }
        List<ModEntry> list = new ArrayList<>();
        try (Stream<Path> s = Files.walk(MODS_DIR, 1)) {
            s.filter(Files::isRegularFile)
                    .filter(p -> { String n = p.getFileName().toString(); return n.endsWith(".jar") || n.endsWith(".jar.disabled"); })
                    .sorted()
                    .forEach(p -> list.add(new ModEntry(p)));
        } catch (IOException e) { System.err.println("ModScan: " + e.getMessage()); }
        return list;
    }

    /**
     * Bezpiecznie zmienia rozszerzenie na tle wątku roboczego.
     * Po ukończeniu wywołuje onDone na JavaFX Application Thread.
     */
    public static void setEnabledAsync(ModEntry mod, boolean enable, Runnable onDone) {
        Thread t = new Thread(() -> {
            try {
                Path src = mod.path;
                Path dst;
                if (enable) {
                    // .jar.disabled → .jar
                    String newName = src.getFileName().toString().replace(".jar.disabled", ".jar");
                    dst = src.getParent().resolve(newName);
                } else {
                    // .jar → .jar.disabled
                    dst = src.getParent().resolve(src.getFileName().toString() + ".disabled");
                }
                Files.move(src, dst, StandardCopyOption.REPLACE_EXISTING);
                mod.path    = dst;
                mod.enabled = enable;
            } catch (IOException ex) {
                System.err.println("Mod toggle error: " + ex.getMessage());
            }
            javafx.application.Platform.runLater(onDone);
        }, "ModToggle");
        t.setDaemon(true);
        t.start();
    }

    public static List<String> enabledPaths() {
        List<String> r = new ArrayList<>();
        for (ModEntry m : scan()) if (m.enabled) r.add("\"" + m.path.toAbsolutePath() + "\"");
        return r;
    }
}