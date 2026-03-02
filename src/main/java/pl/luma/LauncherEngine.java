package pl.luma;

import com.google.gson.*;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;
import java.util.stream.Stream;

public class LauncherEngine {

    private static final String MC_MANIFEST = "https://launchermeta.mojang.com/mc/game/version_manifest.json";

    // MainClass per engine – fallback gdy brak w JSON
    private static final Map<Models.Engine, String> ENGINE_MAIN = Map.of(
            Models.Engine.VANILLA, "net.minecraft.client.main.Main",
            Models.Engine.FABRIC,  "net.fabricmc.loader.impl.launch.knot.KnotClient",
            Models.Engine.FORGE,   "cpw.mods.bootstraplauncher.BootstrapLauncher"
    );

    private static final String[] GC_FLAGS = {
            "-XX:+UseG1GC","-XX:+UnlockExperimentalVMOptions","-XX:G1NewSizePercent=20",
            "-XX:G1ReservePercent=20","-XX:MaxGCPauseMillis=50","-XX:G1HeapRegionSize=32M",
            "-XX:+DisableExplicitGC","-XX:+AlwaysPreTouch","-Dfile.encoding=UTF-8"
    };

    private final Consumer<String>          onStatus;
    private final BiConsumer<Double, Long>  onProgress;
    private final Consumer<String>          onLog;
    private final Gson gson = new Gson();

    public LauncherEngine(Consumer<String> onStatus, BiConsumer<Double,Long> onProgress, Consumer<String> onLog) {
        this.onStatus = onStatus; this.onProgress = onProgress; this.onLog = onLog;
    }

    public void launchGame(AuthService.PlayerSession session, Models.Installation install, int ramMb) throws IOException {
        Path binDir      = Models.GAME_DIR.resolve("bin");
        Path nativesDir  = Models.GAME_DIR.resolve("natives");
        Path assetsDir   = Models.GAME_DIR.resolve("assets");
        Path librariesDir= Models.GAME_DIR.resolve("libraries");
        for (Path d : List.of(binDir, nativesDir, assetsDir, librariesDir)) Files.createDirectories(d);

        status("Pobieranie manifestu Mojang...");
        String versionUrl = resolveVersionUrl(install.version);
        JsonObject versionJson = fetchJson(versionUrl);

        status("Sprawdzanie client.jar...");
        Path clientJar = downloadClientJar(versionJson, binDir, install.version);

        status("Biblioteki...");
        List<Path> libs = downloadLibraries(versionJson, librariesDir, nativesDir);

        status("Budowanie classpath...");
        List<String> cp = buildClasspath(binDir, librariesDir, clientJar, libs);

        status("Uruchamianie " + install.name + " (" + install.engineLabel() + " " + install.version + ")...");
        onProgress.accept(1.0, -1L);
        startProcess(buildCommand(session, versionJson, install, cp, ramMb, nativesDir, assetsDir));
    }

    private String resolveVersionUrl(String version) throws IOException {
        JsonObject manifest = fetchJson(MC_MANIFEST);
        for (JsonElement el : manifest.getAsJsonArray("versions")) {
            JsonObject v = el.getAsJsonObject();
            if (version.equals(v.get("id").getAsString())) return v.get("url").getAsString();
        }
        throw new IOException("Nie znaleziono wersji: " + version);
    }

    private Path downloadClientJar(JsonObject vj, Path binDir, String version) throws IOException {
        Path target = binDir.resolve("client-" + version + ".jar");
        JsonObject dl = vj.getAsJsonObject("downloads").getAsJsonObject("client");
        String url = dl.get("url").getAsString();
        long size  = dl.get("size").getAsLong();
        if (Files.exists(target) && Files.size(target) == size) return target;
        status("Pobieranie client.jar (" + human(size) + ")...");
        download(url, target, size);
        return target;
    }

    private List<Path> downloadLibraries(JsonObject vj, Path libDir, Path natDir) throws IOException {
        JsonArray libs = vj.getAsJsonArray("libraries");
        List<Path> result = new ArrayList<>();
        int total = libs.size(), i = 0;
        for (JsonElement el : libs) {
            i++;
            JsonObject lib = el.getAsJsonObject();
            if (lib.has("rules") && !ruleAllowed(lib.getAsJsonArray("rules"))) continue;
            if (!lib.has("downloads")) continue;
            JsonObject dl = lib.getAsJsonObject("downloads");
            if (dl.has("artifact")) {
                JsonObject art = dl.getAsJsonObject("artifact");
                Path target = libDir.resolve(art.get("path").getAsString().replace("/", File.separator));
                Files.createDirectories(target.getParent());
                long size = art.get("size").getAsLong();
                if (!Files.exists(target) || Files.size(target) != size) {
                    status("Lib " + i + "/" + total + ": " + target.getFileName());
                    download(art.get("url").getAsString(), target, -1);
                    onProgress.accept((double) i / total, size);
                }
                result.add(target);
            }
            if (dl.has("classifiers")) {
                String nk = nativeKey();
                JsonObject cls = dl.getAsJsonObject("classifiers");
                if (nk != null && cls.has(nk)) {
                    JsonObject nat = cls.getAsJsonObject(nk);
                    Path nt = natDir.resolve(Paths.get(nat.get("path").getAsString()).getFileName());
                    if (!Files.exists(nt)) download(nat.get("url").getAsString(), nt, -1);
                }
            }
        }
        return result;
    }

    private List<String> buildClasspath(Path binDir, Path libDir, Path clientJar, List<Path> libs) throws IOException {
        List<String> cp = new ArrayList<>();
        for (Path dir : List.of(binDir, libDir)) {
            if (!Files.exists(dir)) continue;
            try (Stream<Path> s = Files.walk(dir)) {
                s.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".jar"))
                        .sorted().forEach(p -> { String q = "\"" + p.toAbsolutePath() + "\""; if (!cp.contains(q)) cp.add(q); });
            }
        }
        if (cp.isEmpty()) {
            cp.add("\"" + clientJar.toAbsolutePath() + "\"");
            libs.forEach(p -> cp.add("\"" + p.toAbsolutePath() + "\""));
        }
        return cp;
    }

    private List<String> buildCommand(AuthService.PlayerSession session, JsonObject vj,
                                      Models.Installation install, List<String> cp,
                                      int ramMb, Path natDir, Path assetsDir) {
        List<String> cmd = new ArrayList<>();
        cmd.add(ProcessHandle.current().info().command().orElse("java"));
        cmd.add("-Xms512m"); cmd.add("-Xmx" + ramMb + "m");
        Collections.addAll(cmd, GC_FLAGS);
        cmd.add("-Djava.library.path=\"" + natDir.toAbsolutePath() + "\"");
        cmd.add("-Dminecraft.launcher.brand=LumaClient");
        cmd.add("-cp"); cmd.add(String.join(isWin() ? ";" : ":", cp));

        // mainClass – z JSON lub fallback per engine
        String mainClass = vj.has("mainClass") ? vj.get("mainClass").getAsString() : ENGINE_MAIN.get(install.engine);
        // Fabric/Forge override gdy w JSON jest vanilla mainClass
        if (install.engine != Models.Engine.VANILLA && "net.minecraft.client.main.Main".equals(mainClass))
            mainClass = ENGINE_MAIN.get(install.engine);
        cmd.add(mainClass);

        cmd.add("--username");    cmd.add(session.username);
        cmd.add("--version");     cmd.add(install.version);
        cmd.add("--gameDir");     cmd.add("\"" + Models.GAME_DIR.toAbsolutePath() + "\"");
        cmd.add("--assetsDir");   cmd.add("\"" + assetsDir.toAbsolutePath() + "\"");
        cmd.add("--uuid");        cmd.add(session.getUuidNoDashes());
        cmd.add("--accessToken"); cmd.add(session.accessToken);
        cmd.add("--userType");    cmd.add(session.mode == AuthService.AuthMode.OFFLINE ? "legacy" : "msa");
        cmd.add("--versionType"); cmd.add("LumaClient");
        if (vj.has("assetIndex")) { cmd.add("--assetIndex"); cmd.add(vj.getAsJsonObject("assetIndex").get("id").getAsString()); }
        return cmd;
    }

    private void startProcess(List<String> cmd) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(Models.GAME_DIR.toFile()); pb.redirectErrorStream(true);
        pb.environment().put("JAVA_TOOL_OPTIONS","");
        Process proc = pb.start();
        Thread th = new Thread(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(proc.getInputStream()))) {
                String line; while ((line = r.readLine()) != null) { final String l = line; onLog.accept(l); }
            } catch (Exception ignored) {}
        }, "MC-Log"); th.setDaemon(true); th.start();
        proc.onExit().thenAccept(p -> status(p.exitValue() == 0 ? "Gra zakończona." : "Błąd gry (kod " + p.exitValue() + ")."));
    }

    private JsonObject fetchJson(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setRequestProperty("User-Agent","LumaClient/1.0.0"); c.setConnectTimeout(15000); c.setReadTimeout(30000);
        try (Reader r = new InputStreamReader(c.getInputStream(), java.nio.charset.StandardCharsets.UTF_8)) { return gson.fromJson(r, JsonObject.class); }
    }

    private void download(String url, Path target, long expected) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setRequestProperty("User-Agent","LumaClient/1.0.0"); c.setConnectTimeout(15000); c.setReadTimeout(60000);
        if (expected < 0) expected = c.getContentLengthLong();
        try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(target.toFile())) {
            byte[] buf = new byte[8192]; long dl = 0; int r;
            while ((r = in.read(buf)) != -1) { out.write(buf,0,r); dl+=r; if(expected>0) onProgress.accept((double)dl/expected, dl); }
        }
    }

    private boolean ruleAllowed(JsonArray rules) {
        boolean allow = false; String os = isWin() ? "windows" : isMac() ? "osx" : "linux";
        for (JsonElement e : rules) {
            JsonObject rule = e.getAsJsonObject(); String action = rule.get("action").getAsString();
            boolean match = !rule.has("os") || os.equals(rule.getAsJsonObject("os").get("name").getAsString());
            if ("allow".equals(action) && match) allow = true;
            if ("disallow".equals(action) && match) allow = false;
        }
        return allow;
    }

    private boolean isWin() { return System.getProperty("os.name","").toLowerCase().contains("win"); }
    private boolean isMac() { return System.getProperty("os.name","").toLowerCase().contains("mac"); }
    private String nativeKey() { return isWin() ? "natives-windows" : isMac() ? "natives-osx" : "natives-linux"; }
    private String human(long b) { if(b<1024)return b+"B"; if(b<1<<20)return String.format("%.0fKB",b/1024.0); return String.format("%.1fMB",b/(1024.0*1024)); }
    private void status(String m) { onStatus.accept(m); }
}