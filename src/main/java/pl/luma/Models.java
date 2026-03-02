package pl.luma;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.*;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.List;

/** Wszystkie modele danych + zapis/odczyt JSON */
public class Models {

    public static final Path GAME_DIR   = Paths.get("C:\\LumaClient");
    public static final Path CONFIG_FILE = GAME_DIR.resolve("launcher_config.json");

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    // ── Installation ──────────────────────────────────────────────────────────
    public enum Engine { VANILLA, FABRIC, FORGE }

    public static class Installation {
        public String  name      = "Luma Main";
        public String  version   = "1.21.4";
        public Engine  engine    = Engine.VANILLA;
        public boolean isDefault = true;

        public Installation() {}
        public Installation(String name, String version, Engine engine) {
            this.name = name; this.version = version; this.engine = engine;
        }

        public String engineLabel() {
            return switch (engine) {
                case FABRIC  -> "Fabric";
                case FORGE   -> "Forge";
                default      -> "Vanilla";
            };
        }

        public String engineColor() {
            return switch (engine) {
                case FABRIC  -> "#b5e853";
                case FORGE   -> "#f97316";
                default      -> "#a855f7";
            };
        }
    }

    // ── Config ────────────────────────────────────────────────────────────────
    public static class Config {
        public String               username       = "Gracz";
        public int                  ramMb          = 2048;
        public String               resolution     = "1280x720";
        public String               authMode       = "OFFLINE";
        public String               lastToken      = "";
        public String               lastUuid       = "";
        public List<Installation>   installations  = new ArrayList<>();

        public Config() {
            installations.add(new Installation("Luma Main", "1.21.4", Engine.VANILLA));
        }
    }

    // ── Persistence ───────────────────────────────────────────────────────────
    public static Config loadConfig() {
        if (Files.exists(CONFIG_FILE)) {
            try (Reader r = new FileReader(CONFIG_FILE.toFile())) {
                Config c = GSON.fromJson(r, Config.class);
                if (c != null) {
                    if (c.installations == null || c.installations.isEmpty())
                        c.installations = new ArrayList<>(List.of(new Installation("Luma Main","1.21.4",Engine.VANILLA)));
                    return c;
                }
            } catch (Exception ignored) {}
        }
        return new Config();
    }

    public static void saveConfig(Config cfg) {
        try {
            Files.createDirectories(GAME_DIR);
            try (Writer w = new FileWriter(CONFIG_FILE.toFile())) {
                GSON.toJson(cfg, w);
            }
        } catch (Exception e) {
            System.err.println("Config save error: " + e.getMessage());
        }
    }
}