package pl.luma;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.function.Consumer;

public class AuthService {

    public enum AuthMode { OFFLINE, MICROSOFT }

    public static final class PlayerSession {
        public final String   username;
        public final String   uuid;
        public final String   accessToken;
        public final AuthMode mode;

        public PlayerSession(String u, String id, String token, AuthMode m) {
            this.username = u; this.uuid = id; this.accessToken = token; this.mode = m;
        }
        public String getUuidNoDashes() { return uuid.replace("-", ""); }
    }

    // ── Offline ───────────────────────────────────────────────────────────────
    public static PlayerSession loginOffline(String username) {
        username = username == null ? "" : username.trim();
        if (username.isBlank())                        throw new IllegalArgumentException("Nazwa nie może być pusta.");
        if (username.length() > 16)                    throw new IllegalArgumentException("Nazwa max 16 znaków.");
        if (!username.matches("[a-zA-Z0-9_\\-]+"))     throw new IllegalArgumentException("Niedozwolone znaki.");
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:"+username).getBytes(StandardCharsets.UTF_8));
        return new PlayerSession(username, uuid.toString(), "0", AuthMode.OFFLINE);
    }

    // ── Microsoft OAuth ───────────────────────────────────────────────────────
    private static final String CLIENT_ID    = "00000000402b5328";
    private static final String REDIRECT_URI = "https://login.live.com/oauth20_desktop.srf";
    private static final String AUTH_URL =
            "https://login.live.com/oauth20_authorize.srf?client_id=" + CLIENT_ID +
                    "&response_type=code&redirect_uri=" + enc(REDIRECT_URI) +
                    "&scope=" + enc("XboxLive.signin offline_access");

    private final Gson gson = new Gson();

    public void loginMicrosoft(Stage owner, Consumer<PlayerSession> onSuccess, Consumer<String> onError) {
        Platform.runLater(() -> {
            Stage win = new Stage();
            win.initOwner(owner);
            win.initModality(Modality.WINDOW_MODAL);
            win.initStyle(StageStyle.DECORATED);
            win.setTitle("Logowanie Microsoft – LumaClient");
            win.setWidth(500); win.setHeight(640);

            WebView wv = new WebView();
            WebEngine eng = wv.getEngine();

            Label info = new Label("Zaloguj się do konta Microsoft...");
            info.setStyle("-fx-text-fill:#888;-fx-font-size:11px;");

            Button cancel = new Button("Anuluj");
            cancel.setStyle("-fx-background-color:#1c1c21;-fx-text-fill:#888;-fx-background-radius:6px;-fx-cursor:hand;-fx-padding:5 12 5 12;");
            cancel.setOnAction(e -> win.close());

            HBox bar = new HBox(10, info, cancel);
            bar.setPadding(new Insets(8,12,8,12));
            bar.setAlignment(Pos.CENTER_LEFT);
            bar.setStyle("-fx-background-color:#0a0a0c;");
            HBox.setHgrow(info, javafx.scene.layout.Priority.ALWAYS);

            BorderPane root = new BorderPane(wv);
            root.setBottom(bar);
            root.setStyle("-fx-background-color:#0a0a0c;");
            win.setScene(new Scene(root));
            win.show();

            eng.locationProperty().addListener((obs, old, url) -> {
                if (url == null || !url.startsWith(REDIRECT_URI)) return;
                String code = param(url, "code");
                String err  = param(url, "error");
                win.close();
                if (err != null) { onError.accept("Microsoft odmówił: " + err); return; }
                if (code == null) { onError.accept("Brak kodu autoryzacji."); return; }
                Thread t = new Thread(() -> {
                    try { Platform.runLater(() -> onSuccess.accept(exchangeCode(code))); }
                    catch (Exception ex) { Platform.runLater(() -> onError.accept(ex.getMessage())); }
                }, "OAuth");
                t.setDaemon(true); t.start();
            });
            eng.load(AUTH_URL);
        });
    }

    private PlayerSession exchangeCode(String code) throws Exception {
        // 1. Kod → MS Access Token
        String msJson = postForm("https://login.live.com/oauth20_token.srf",
                "client_id="+CLIENT_ID+"&code="+enc(code)+"&grant_type=authorization_code&redirect_uri="+enc(REDIRECT_URI));
        String msToken = gson.fromJson(msJson, JsonObject.class).get("access_token").getAsString();

        // 2. MS → Xbox Live
        JsonObject xblProps = new JsonObject();
        xblProps.addProperty("AuthMethod","RPS"); xblProps.addProperty("SiteName","user.auth.xboxlive.com");
        xblProps.addProperty("RpsTicket","d="+msToken);
        JsonObject xblBody = new JsonObject();
        xblBody.add("Properties",xblProps); xblBody.addProperty("RelyingParty","http://auth.xboxlive.com"); xblBody.addProperty("TokenType","JWT");
        JsonObject xblResp = gson.fromJson(postJson("https://user.auth.xboxlive.com/user/authenticate", xblBody.toString()), JsonObject.class);
        String xblToken = xblResp.get("Token").getAsString();
        String uhs = xblResp.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0).getAsJsonObject().get("uhs").getAsString();

        // 3. Xbox → XSTS
        JsonArray userTokens = new JsonArray(); userTokens.add(xblToken);
        JsonObject xstsProps = new JsonObject(); xstsProps.add("UserTokens",userTokens); xstsProps.addProperty("SandboxId","RETAIL");
        JsonObject xstsBody = new JsonObject(); xstsBody.add("Properties",xstsProps); xstsBody.addProperty("RelyingParty","rp://api.minecraftservices.com/"); xstsBody.addProperty("TokenType","JWT");
        String xstsToken = gson.fromJson(postJson("https://xsts.auth.xboxlive.com/xsts/authorize", xstsBody.toString()), JsonObject.class).get("Token").getAsString();

        // 4. XSTS → MC Token
        JsonObject mcBody = new JsonObject(); mcBody.addProperty("identityToken","XBL3.0 x="+uhs+";"+xstsToken);
        String mcToken = gson.fromJson(postJson("https://api.minecraftservices.com/authentication/login_with_xbox", mcBody.toString()), JsonObject.class).get("access_token").getAsString();

        // 5. Profil gracza
        JsonObject profile = gson.fromJson(get("https://api.minecraftservices.com/minecraft/profile", mcToken), JsonObject.class);
        String rawUuid = profile.get("id").getAsString();
        String fmtUuid = rawUuid.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})","$1-$2-$3-$4-$5");
        String mcName  = profile.get("name").getAsString();

        return new PlayerSession(mcName, fmtUuid, mcToken, AuthMode.MICROSOFT);
    }

    // ── HTTP helpers ──────────────────────────────────────────────────────────
    private String postForm(String url, String body) throws Exception {
        HttpURLConnection c = open(url); c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded"); c.setDoOutput(true);
        c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        return read(c);
    }
    private String postJson(String url, String json) throws Exception {
        HttpURLConnection c = open(url); c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type","application/json"); c.setRequestProperty("Accept","application/json"); c.setDoOutput(true);
        c.getOutputStream().write(json.getBytes(StandardCharsets.UTF_8));
        return read(c);
    }
    private String get(String url, String token) throws Exception {
        HttpURLConnection c = open(url); c.setRequestProperty("Authorization","Bearer "+token); return read(c);
    }
    private HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        c.setRequestProperty("User-Agent","LumaClient/1.0.0"); c.setConnectTimeout(15000); c.setReadTimeout(30000); return c;
    }
    private String read(HttpURLConnection c) throws Exception {
        InputStream is = c.getResponseCode() < 400 ? c.getInputStream() : c.getErrorStream();
        StringBuilder sb = new StringBuilder(); char[] buf = new char[4096]; int n;
        try (Reader r = new InputStreamReader(is, StandardCharsets.UTF_8)) { while((n=r.read(buf))!=-1) sb.append(buf,0,n); }
        return sb.toString();
    }
    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
    private static String param(String url, String key) {
        int i = url.indexOf(key+"="); if(i<0) return null;
        int s = i+key.length()+1; int e = url.indexOf('&',s); return e<0 ? url.substring(s) : url.substring(s,e);
    }
}