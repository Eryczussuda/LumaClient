package pl.luma;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.paint.*;
import javafx.scene.shape.*;
import javafx.scene.text.*;
import javafx.stage.Stage;

import java.util.List;
import java.util.concurrent.*;

/**
 * LumaClient – premium Minecraft launcher UI.
 * Cały interfejs w czystym JavaFX API. Zero FXML. Zero plików zewnętrznych.
 */
public class Main extends Application {

    // ── Kolory ────────────────────────────────────────────────────────────────
    private static final String BG      = "#0a0a0c";
    private static final String CARD    = "#131316";
    private static final String CARD2   = "#18181c";
    private static final String BORDER  = "#1c1c21";
    private static final String BORDER2 = "#27272e";
    private static final String TEXT    = "#f4f4f5";
    private static final String TEXT2   = "#71717a";
    private static final String TEXT3   = "#3f3f46";
    private static final String ACCENT  = "#a855f7";
    private static final String ACCENT2 = "#7c3aed";
    private static final String ACCENT_DIM = "#2d1f45";
    private static final String GREEN   = "#22c55e";
    private static final String GREEN_DIM= "#14281e";
    private static final String ORANGE  = "#f97316";
    private static final String BLUE    = "#0ea5e9";

    // ── State ─────────────────────────────────────────────────────────────────
    private Models.Config              cfg;
    private AuthService.PlayerSession  session;
    private Models.Installation        activeInstall;
    private final AuthService          auth    = new AuthService();
    private final ExecutorService      exec    = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r,"Luma-Worker"); t.setDaemon(true); return t; });
    private boolean                    launching = false;

    // ── UI refs ───────────────────────────────────────────────────────────────
    private StackPane        contentArea;
    private Circle           sidebarDot;
    private Label            sidebarName;

    // Home
    private VBox             installList;
    private Label            playStatus;
    private ProgressBar      playProg;
    private TextArea         console;
    private VBox             consoleBox;
    private Button           playBtn;

    // Mods
    private VBox             modList;
    private Label            modCount;

    // Settings
    private Slider           ramSlider;
    private Label            ramVal;
    private ComboBox<String> resCombo;

    // Profile
    private Circle           profileDot;
    private Label            profileName, profileMode;
    private TextField        offlineField;
    private Button           msBtn;

    // New install dialog
    private VBox             newInstallPane;
    private TextField        newInstallName;
    private ComboBox<String> newInstallVersion;
    private ToggleGroup      engineGroup;
    private VBox             mainHomeContent;

    @Override
    public void start(Stage stage) {
        cfg = Models.loadConfig();
        if (cfg.installations.isEmpty()) cfg.installations.add(new Models.Installation());
        activeInstall = cfg.installations.get(0);
        try { session = AuthService.loginOffline(cfg.username); } catch (Exception e) { session = AuthService.loginOffline("Gracz"); }

        BorderPane root = new BorderPane();
        root.setStyle("-fx-background-color:" + BG + ";");

        root.setLeft(buildSidebar(stage));
        contentArea = new StackPane();
        contentArea.setStyle("-fx-background-color:" + BG + ";");
        root.setCenter(contentArea);

        contentArea.getChildren().addAll(
                buildHomePanel(),
                buildModsPanel(),
                buildSettingsPanel(),
                buildProfilePanel(stage)
        );
        showView(0);

        Scene scene = new Scene(root, 960, 580);
        stage.setTitle("LumaClient");
        stage.setScene(scene);
        stage.setResizable(false);
        stage.show();
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  SIDEBAR – tylko ikony + dot na dole
    // ═════════════════════════════════════════════════════════════════════════

    private VBox buildSidebar(Stage stage) {
        VBox sb = new VBox();
        sb.setPrefWidth(72);
        sb.setAlignment(Pos.TOP_CENTER);
        sb.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:" + BORDER + ";-fx-border-width:0 1 0 0;");

        // Logo glyph
        Label logo = new Label("☽");
        logo.setStyle("-fx-text-fill:" + ACCENT + ";-fx-font-size:26px;-fx-effect:dropshadow(gaussian," + ACCENT + ",16,0.6,0,0);-fx-cursor:hand;");
        VBox.setMargin(logo, new Insets(22, 0, 20, 0));

        // Separator
        Region sep1 = hSep();

        // Nav icons
        String[] icons   = {"⌂", "◉", "⚙", "◯"};
        String[] tips    = {"Dom", "Mody", "Ustawienia", "Profil"};
        VBox navIcons = new VBox(4);
        navIcons.setAlignment(Pos.TOP_CENTER);
        navIcons.setPadding(new Insets(12, 0, 12, 0));
        VBox.setVgrow(navIcons, Priority.ALWAYS);

        for (int i = 0; i < icons.length; i++) {
            final int idx = i;
            Button btn = new Button(icons[i]);
            Tooltip.install(btn, new Tooltip(tips[i]));
            btn.setStyle(sideIconStyle(false));
            btn.setPrefSize(48, 48);
            btn.setOnAction(e -> showView(idx));
            btn.setOnMouseEntered(e -> btn.setStyle(sideIconStyle(true)));
            btn.setOnMouseExited(e -> btn.setStyle(sideIconStyle(false)));
            navIcons.getChildren().add(btn);
        }

        Region fill = new Region(); VBox.setVgrow(fill, Priority.ALWAYS);

        // Player dot
        sidebarDot = new Circle(14);
        sidebarDot.setFill(Color.web(ACCENT));
        sidebarDot.setStroke(Color.web(BORDER2));
        sidebarDot.setStrokeWidth(2);
        sidebarDot.setStyle("-fx-cursor:hand;");
        sidebarDot.setOnMouseClicked(e -> showView(3));
        Tooltip.install(sidebarDot, new Tooltip(session.username));

        sidebarName = new Label(initials(session.username));
        sidebarName.setStyle("-fx-text-fill:white;-fx-font-size:11px;-fx-font-weight:bold;");

        StackPane dotWrap = new StackPane(sidebarDot, sidebarName);
        VBox.setMargin(dotWrap, new Insets(0, 0, 18, 0));

        sb.getChildren().addAll(logo, sep1, navIcons, fill, dotWrap);
        return sb;
    }

    private String sideIconStyle(boolean hover) {
        return "-fx-background-color:" + (hover ? BORDER : "transparent") + ";" +
                "-fx-text-fill:" + (hover ? TEXT : TEXT2) + ";" +
                "-fx-font-size:18px;-fx-background-radius:10px;-fx-cursor:hand;";
    }

    private void showView(int idx) {
        for (int i = 0; i < contentArea.getChildren().size(); i++) {
            boolean v = i == idx;
            contentArea.getChildren().get(i).setVisible(v);
            contentArea.getChildren().get(i).setManaged(v);
        }
        if (idx == 1) refreshMods();
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  HOME – lista instalacji + przycisk graj
    // ═════════════════════════════════════════════════════════════════════════

    private VBox buildHomePanel() {
        VBox panel = new VBox();
        panel.setStyle("-fx-background-color:" + BG + ";");

        // Top bar
        HBox topBar = new HBox();
        topBar.setPadding(new Insets(18, 28, 18, 28));
        topBar.setAlignment(Pos.CENTER_LEFT);
        topBar.setStyle("-fx-border-color:" + BORDER + ";-fx-border-width:0 0 1 0;");
        Label title = label("Twoje instalacje", 15, TEXT, true);
        HBox.setHgrow(title, Priority.ALWAYS);
        Button newBtn = accentBtn("+ Nowa instalacja");
        newBtn.setOnAction(e -> toggleNewInstallPane());
        topBar.getChildren().addAll(title, newBtn);

        // New install form (hidden by default)
        newInstallPane = buildNewInstallPane();
        newInstallPane.setVisible(false); newInstallPane.setManaged(false);

        // Install list
        installList = new VBox(8);
        installList.setPadding(new Insets(16, 28, 16, 28));

        ScrollPane scroll = new ScrollPane(installList);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color:transparent;-fx-background:" + BG + ";");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        // Status + console
        playStatus = label("Wybierz instalację i kliknij Graj", 11, TEXT2, false);
        playProg = new ProgressBar(0);
        playProg.setMaxWidth(Double.MAX_VALUE); playProg.setPrefHeight(3);
        playProg.setVisible(false);
        playProg.setStyle("-fx-accent:" + ACCENT + ";-fx-background-color:" + CARD + ";-fx-background-radius:2px;");

        console = new TextArea();
        console.setEditable(false); console.setWrapText(true); console.setPrefHeight(110);
        console.setStyle("-fx-background-color:#06060a;-fx-control-inner-background:#06060a;" +
                "-fx-text-fill:#22c55e;-fx-font-family:Consolas;-fx-font-size:10px;" +
                "-fx-border-color:" + BORDER + ";-fx-border-radius:8px;-fx-background-radius:8px;");
        Button toggleConsole = ghostBtn("Konsola ▾");
        toggleConsole.setOnAction(e -> {
            consoleBox.setVisible(!consoleBox.isVisible()); consoleBox.setManaged(consoleBox.isVisible());
        });

        consoleBox = new VBox(4, console);
        consoleBox.setVisible(false); consoleBox.setManaged(false);
        consoleBox.setPadding(new Insets(0, 28, 12, 28));

        HBox statusBar = new HBox(10, playStatus, toggleConsole);
        statusBar.setPadding(new Insets(8, 28, 8, 28));
        statusBar.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(playStatus, Priority.ALWAYS);

        mainHomeContent = new VBox(topBar, newInstallPane, scroll, playProg, statusBar, consoleBox);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        panel.getChildren().add(mainHomeContent);
        VBox.setVgrow(mainHomeContent, Priority.ALWAYS);

        refreshInstallList();
        return panel;
    }

    private VBox buildNewInstallPane() {
        VBox pane = new VBox(14);
        pane.setPadding(new Insets(20, 28, 20, 28));
        pane.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:" + BORDER + ";-fx-border-width:0 0 1 0;");

        Label title = label("Nowa instalacja", 13, TEXT, true);

        // Row 1: name + version
        newInstallName = textField("Np. Survival Server");
        newInstallVersion = new ComboBox<>();
        newInstallVersion.getItems().addAll("1.21.4","1.21.1","1.20.4","1.20.1","1.19.4","1.18.2","1.17.1","1.16.5");
        newInstallVersion.setValue("1.21.4");
        newInstallVersion.setPrefWidth(130);
        styleCombo(newInstallVersion);

        HBox row1 = new HBox(10, grow(newInstallName), newInstallVersion);
        row1.setAlignment(Pos.CENTER_LEFT);

        // Row 2: engine toggles
        engineGroup = new ToggleGroup();
        HBox engines = new HBox(8);
        for (Models.Engine eng : Models.Engine.values()) {
            ToggleButton tb = new ToggleButton(eng.name().charAt(0) + eng.name().substring(1).toLowerCase());
            tb.setToggleGroup(engineGroup); tb.setUserData(eng);
            if (eng == Models.Engine.VANILLA) tb.setSelected(true);
            tb.setStyle(engineToggleStyle(eng, false));
            tb.selectedProperty().addListener((o, ov, nv) -> tb.setStyle(engineToggleStyle(eng, nv)));
            engines.getChildren().add(tb);
        }
        Label engLabel = label("Silnik:", 12, TEXT2, false);

        // Buttons
        Button create = accentBtn("Utwórz");
        Button cancel = ghostBtn("Anuluj");
        cancel.setOnAction(e -> { newInstallPane.setVisible(false); newInstallPane.setManaged(false); });
        create.setOnAction(e -> {
            String name = newInstallName.getText().trim();
            if (name.isBlank()) name = "Nowa instalacja";
            Models.Engine eng = engineGroup.getSelectedToggle() != null
                    ? (Models.Engine) engineGroup.getSelectedToggle().getUserData() : Models.Engine.VANILLA;
            Models.Installation inst = new Models.Installation(name, newInstallVersion.getValue(), eng);
            cfg.installations.add(inst);
            Models.saveConfig(cfg);
            newInstallPane.setVisible(false); newInstallPane.setManaged(false);
            refreshInstallList();
        });

        HBox btnRow = new HBox(8, create, cancel);

        pane.getChildren().addAll(title, row1, new HBox(8, engLabel, engines), btnRow);
        return pane;
    }

    private void toggleNewInstallPane() {
        boolean show = !newInstallPane.isVisible();
        newInstallPane.setVisible(show); newInstallPane.setManaged(show);
        if (show) newInstallName.requestFocus();
    }

    private void refreshInstallList() {
        installList.getChildren().clear();
        if (cfg.installations.isEmpty()) {
            installList.getChildren().add(label("Brak instalacji. Kliknij '+ Nowa instalacja'.", 12, TEXT3, false));
            return;
        }
        for (Models.Installation inst : cfg.installations) {
            installList.getChildren().add(buildInstallCard(inst));
        }
    }

    private HBox buildInstallCard(Models.Installation inst) {
        HBox card = new HBox(14);
        card.setPadding(new Insets(14, 18, 14, 18));
        card.setAlignment(Pos.CENTER_LEFT);
        boolean active = inst == activeInstall;
        card.setStyle(installCardStyle(active));

        // Engine icon circle
        StackPane iconBox = new StackPane();
        iconBox.setPrefSize(40, 40);
        iconBox.setMinSize(40, 40);
        Circle iconBg = new Circle(20);
        iconBg.setFill(Color.web(CARD2));
        iconBg.setStroke(Color.web(inst.engineColor()));
        iconBg.setStrokeWidth(1.5);
        Label iconLbl = new Label(engineGlyph(inst.engine));
        iconLbl.setStyle("-fx-text-fill:" + inst.engineColor() + ";-fx-font-size:14px;");
        iconBox.getChildren().addAll(iconBg, iconLbl);

        // Text
        VBox textBox = new VBox(3);
        HBox.setHgrow(textBox, Priority.ALWAYS);
        Label nameLbl = label(inst.name, 13, TEXT, true);
        HBox badges = new HBox(6);
        badges.getChildren().add(badge(inst.version, TEXT2, CARD2));
        badges.getChildren().add(badge(inst.engineLabel(), inst.engineColor(), CARD2));
        textBox.getChildren().addAll(nameLbl, badges);

        // Play button
        playBtn = new Button("▶  Graj");
        playBtn.setStyle(
                "-fx-background-color:" + ACCENT + ";-fx-text-fill:white;-fx-font-size:12px;-fx-font-weight:bold;" +
                        "-fx-padding:8 18 8 18;-fx-background-radius:8px;-fx-cursor:hand;" +
                        "-fx-effect:dropshadow(gaussian," + ACCENT + ",10,0.3,0,2);"
        );
        playBtn.setOnMouseEntered(e -> playBtn.setStyle(
                "-fx-background-color:#c084fc;-fx-text-fill:white;-fx-font-size:12px;-fx-font-weight:bold;" +
                        "-fx-padding:8 18 8 18;-fx-background-radius:8px;-fx-cursor:hand;" +
                        "-fx-effect:dropshadow(gaussian,#c084fc,14,0.4,0,3);"
        ));
        playBtn.setOnMouseExited(e -> { if (!launching) resetPlayBtn(); });

        // Delete
        Button del = ghostBtn("✕");
        del.setStyle(del.getStyle() + "-fx-font-size:11px;");
        del.setOnAction(e -> {
            cfg.installations.remove(inst);
            if (activeInstall == inst) activeInstall = cfg.installations.isEmpty() ? null : cfg.installations.get(0);
            Models.saveConfig(cfg);
            refreshInstallList();
        });

        card.setOnMouseClicked(e -> {
            activeInstall = inst;
            refreshInstallList();
        });
        playBtn.setOnAction(e -> onPlayClicked(inst));

        card.getChildren().addAll(iconBox, textBox, playBtn, del);

        card.setOnMouseEntered(ev -> { if (inst != activeInstall) card.setStyle(installCardStyle(true)); });
        card.setOnMouseExited(ev ->  { if (inst != activeInstall) card.setStyle(installCardStyle(false)); });

        return card;
    }

    private String installCardStyle(boolean active) {
        return "-fx-background-color:" + (active ? CARD2 : CARD) + ";" +
                "-fx-background-radius:12px;" +
                "-fx-border-color:" + (active ? ACCENT2 : BORDER) + ";" +
                "-fx-border-radius:12px;-fx-border-width:1px;-fx-cursor:hand;";
    }

    private void onPlayClicked(Models.Installation inst) {
        if (launching) return;
        activeInstall = inst;
        launching = true;
        playBtn.setDisable(true); playBtn.setText("Uruchamianie...");
        playProg.setVisible(true); playProg.setProgress(ProgressBar.INDETERMINATE_PROGRESS);
        consoleBox.setVisible(true); consoleBox.setManaged(true);
        playStatus.setText("Inicjalizacja...");
        appendLog("[LumaClient] Instalacja: " + inst.name + " | " + inst.engineLabel() + " " + inst.version);
        appendLog("[LumaClient] Gracz: " + session.username + " | RAM: " + cfg.ramMb + "MB");

        final AuthService.PlayerSession s = session;
        final int ram = cfg.ramMb;
        exec.submit(() -> {
            LauncherEngine eng = new LauncherEngine(
                    msg          -> Platform.runLater(() -> playStatus.setText(msg)),
                    (pct, bytes) -> Platform.runLater(() -> playProg.setProgress(pct)),
                    line         -> Platform.runLater(() -> appendLog(line))
            );
            try {
                eng.launchGame(s, inst, ram);
                Platform.runLater(() -> { playProg.setProgress(1.0); playStatus.setText("✓ Minecraft uruchomiony!"); resetPlayBtn(); });
            } catch (Exception ex) {
                String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                Platform.runLater(() -> { playProg.setVisible(false); playStatus.setText("✕ " + msg); appendLog("[ERR] " + msg); resetPlayBtn(); });
            }
        });
    }

    private void resetPlayBtn() {
        launching = false;
        if (playBtn != null) { playBtn.setDisable(false); playBtn.setText("▶  Graj"); }
        playProg.setVisible(false);
    }

    private void appendLog(String line) {
        console.appendText(line + "\n");
        console.setScrollTop(Double.MAX_VALUE);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  MODS
    // ═════════════════════════════════════════════════════════════════════════

    private VBox buildModsPanel() {
        VBox panel = new VBox();
        panel.setStyle("-fx-background-color:" + BG + ";");

        HBox bar = new HBox(10);
        bar.setPadding(new Insets(18, 28, 18, 28));
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setStyle("-fx-border-color:" + BORDER + ";-fx-border-width:0 0 1 0;");
        Label title = label("Mody", 15, TEXT, true);
        HBox.setHgrow(title, Priority.ALWAYS);
        modCount = label("0 modów", 11, TEXT2, false);
        Button refresh = ghostBtn("↻ Odśwież");
        refresh.setOnAction(e -> refreshMods());
        Button openDir = ghostBtn("📂 Folder");
        openDir.setOnAction(e -> { try { java.awt.Desktop.getDesktop().open(Models.GAME_DIR.resolve("mods").toFile()); } catch (Exception ex) { playStatus.setText(ex.getMessage()); } });
        bar.getChildren().addAll(title, modCount, refresh, openDir);

        modList = new VBox(6);
        modList.setPadding(new Insets(14, 28, 14, 28));
        ScrollPane scroll = new ScrollPane(modList);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background-color:transparent;-fx-background:" + BG + ";");
        VBox.setVgrow(scroll, Priority.ALWAYS);

        panel.getChildren().addAll(bar, scroll);
        return panel;
    }

    private void refreshMods() {
        modList.getChildren().clear();
        List<ModManager.ModEntry> mods = ModManager.scan();
        modCount.setText(mods.size() + " mod" + (mods.size() == 1 ? "" : "ów"));

        if (mods.isEmpty()) {
            Label empty = label("Brak modów w C:\\LumaClient\\mods", 12, TEXT3, false);
            modList.getChildren().add(empty);
            return;
        }

        for (ModManager.ModEntry mod : mods) {
            modList.getChildren().add(buildModRow(mod));
        }
    }

    private HBox buildModRow(ModManager.ModEntry mod) {
        HBox row = new HBox(12);
        row.setPadding(new Insets(11, 16, 11, 16));
        row.setAlignment(Pos.CENTER_LEFT);
        row.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:10px;-fx-border-color:" + BORDER + ";-fx-border-radius:10px;-fx-border-width:1px;");

        Circle dot = new Circle(4);
        dot.setFill(Color.web(mod.enabled ? GREEN : TEXT3));

        Label name = label(mod.displayName(), 13, TEXT, false);
        HBox.setHgrow(name, Priority.ALWAYS);

        long size = 0; try { size = java.nio.file.Files.size(mod.path); } catch (Exception ignored) {}
        Label sizeLbl = label(human(size), 10, TEXT3, false);

        ToggleButton tog = new ToggleButton(mod.enabled ? "Włączony" : "Wyłączony");
        tog.setSelected(mod.enabled);
        tog.setStyle(togStyle(mod.enabled));

        tog.setOnAction(e -> {
            tog.setDisable(true);
            boolean toEnable = tog.isSelected();
            ModManager.setEnabledAsync(mod, toEnable, () -> {
                tog.setText(mod.enabled ? "Włączony" : "Wyłączony");
                tog.setSelected(mod.enabled);
                tog.setStyle(togStyle(mod.enabled));
                dot.setFill(Color.web(mod.enabled ? GREEN : TEXT3));
                tog.setDisable(false);
            });
        });

        row.getChildren().addAll(dot, name, sizeLbl, tog);
        return row;
    }

    private String togStyle(boolean on) {
        return on
                ? "-fx-background-color:" + GREEN_DIM + ";-fx-text-fill:" + GREEN + ";-fx-background-radius:6px;-fx-border-color:" + GREEN + ";-fx-border-radius:6px;-fx-border-width:1px;-fx-font-size:11px;-fx-cursor:hand;-fx-padding:5 12 5 12;"
                : "-fx-background-color:" + CARD2 + ";-fx-text-fill:" + TEXT2 + ";-fx-background-radius:6px;-fx-border-color:" + BORDER2 + ";-fx-border-radius:6px;-fx-border-width:1px;-fx-font-size:11px;-fx-cursor:hand;-fx-padding:5 12 5 12;";
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  SETTINGS
    // ═════════════════════════════════════════════════════════════════════════

    private VBox buildSettingsPanel() {
        VBox panel = new VBox(20);
        panel.setPadding(new Insets(28, 32, 28, 32));
        panel.setStyle("-fx-background-color:" + BG + ";");

        panel.getChildren().add(label("Ustawienia", 18, TEXT, true));

        // RAM card
        VBox ramCard = card();
        HBox ramHeader = new HBox();
        ramHeader.setAlignment(Pos.CENTER_LEFT);
        Label ramTitle = label("Pamięć RAM", 13, TEXT, true);
        HBox.setHgrow(ramTitle, Priority.ALWAYS);
        ramVal = label(ramLabel(cfg.ramMb), 14, ACCENT, true);
        ramHeader.getChildren().addAll(ramTitle, ramVal);

        ramSlider = new Slider(512, 16384, cfg.ramMb);
        ramSlider.setBlockIncrement(512);
        ramSlider.setMaxWidth(Double.MAX_VALUE);
        ramSlider.setStyle("-fx-control-inner-background:" + CARD2 + ";");
        ramSlider.valueProperty().addListener((o, ov, n) -> {
            int s = (int)(Math.round(n.doubleValue()/512)*512);
            if (s != n.intValue()) ramSlider.setValue(s);
            ramVal.setText(ramLabel(s));
            cfg.ramMb = s;
            Models.saveConfig(cfg); // auto-save
        });

        HBox hints = new HBox();
        hints.getChildren().addAll(label("512 MB",10,TEXT3,false), grow(new Region()), label("16 GB",10,TEXT3,false));

        ramCard.getChildren().addAll(ramHeader, ramSlider, hints);

        // Resolution card
        VBox resCard = card();
        resCard.getChildren().add(label("Rozdzielczość gry", 13, TEXT, true));
        resCombo = new ComboBox<>();
        resCombo.getItems().addAll("854x480","1280x720","1366x768","1600x900","1920x1080","2560x1440");
        resCombo.setValue(cfg.resolution);
        resCombo.setMaxWidth(Double.MAX_VALUE);
        styleCombo(resCombo);
        resCombo.valueProperty().addListener((o,ov,n) -> { cfg.resolution = n; Models.saveConfig(cfg); });
        resCard.getChildren().add(resCombo);

        // Info
        Label info = label("Ustawienia zapisują się automatycznie.", 11, TEXT3, false);

        panel.getChildren().addAll(ramCard, resCard, info);
        return panel;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  PROFILE
    // ═════════════════════════════════════════════════════════════════════════

    private VBox buildProfilePanel(Stage stage) {
        VBox panel = new VBox(20);
        panel.setPadding(new Insets(28, 32, 28, 32));
        panel.setStyle("-fx-background-color:" + BG + ";");

        panel.getChildren().add(label("Profil", 18, TEXT, true));

        // Current session card
        HBox sessionCard = new HBox(16);
        sessionCard.setPadding(new Insets(18));
        sessionCard.setAlignment(Pos.CENTER_LEFT);
        sessionCard.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:14px;-fx-border-color:" + BORDER + ";-fx-border-radius:14px;-fx-border-width:1px;");

        profileDot = new Circle(22); profileDot.setFill(Color.web(ACCENT));
        StackPane dotPane = new StackPane(profileDot, label(initials(session.username), 12, "white", true));

        VBox info = new VBox(4);
        HBox.setHgrow(info, Priority.ALWAYS);
        profileName = label(session.username, 15, TEXT, true);
        profileMode = label(session.mode == AuthService.AuthMode.OFFLINE ? "Offline" : "Microsoft ✓", 12, ACCENT, false);
        info.getChildren().addAll(profileName, profileMode);
        sessionCard.getChildren().addAll(dotPane, info);

        // Offline card
        VBox offCard = card();
        offCard.getChildren().add(label("Logowanie Offline", 13, TEXT, true));
        offlineField = textField(session.username);
        Button offBtn = accentBtn("Zaloguj");
        offBtn.setOnAction(e -> {
            try {
                session = AuthService.loginOffline(offlineField.getText().trim());
                cfg.username = session.username; Models.saveConfig(cfg);
                updateSessionDisplay(); showView(0);
            } catch (IllegalArgumentException ex) {
                offlineField.setStyle(offlineField.getStyle().replace(BORDER, "#ef4444"));
            }
        });
        HBox offRow = new HBox(10, grow(offlineField), offBtn);
        offRow.setAlignment(Pos.CENTER_LEFT);
        offCard.getChildren().add(offRow);

        // Microsoft card
        VBox msCard = card();
        msCard.getChildren().add(label("Konto Microsoft", 13, TEXT, true));
        Label msHint = label("Zaloguj się przez Microsoft aby grać na oryginalnych serwerach.", 12, TEXT2, false);
        msHint.setWrapText(true);
        msBtn = new Button("Zaloguj przez Microsoft");
        msBtn.setMaxWidth(Double.MAX_VALUE);
        msBtn.setStyle("-fx-background-color:#0078d4;-fx-text-fill:white;-fx-font-size:13px;-fx-padding:12 0 12 0;-fx-background-radius:10px;-fx-cursor:hand;");
        msBtn.setOnAction(e -> {
            msBtn.setDisable(true); msBtn.setText("Otwieranie...");
            auth.loginMicrosoft(stage,
                    s -> { session = s; cfg.username = s.username; cfg.lastToken = s.accessToken; cfg.lastUuid = s.uuid; Models.saveConfig(cfg); updateSessionDisplay(); msBtn.setDisable(false); msBtn.setText("Zaloguj przez Microsoft"); showView(0); },
                    err -> { msBtn.setDisable(false); msBtn.setText("Zaloguj przez Microsoft"); playStatus.setText("✕ " + err); }
            );
        });
        msCard.getChildren().addAll(msHint, msBtn);

        panel.getChildren().addAll(sessionCard, offCard, msCard);
        return panel;
    }

    private void updateSessionDisplay() {
        if (profileName  != null) profileName.setText(session.username);
        if (profileMode  != null) profileMode.setText(session.mode == AuthService.AuthMode.OFFLINE ? "Offline" : "Microsoft ✓");
        if (sidebarName  != null) sidebarName.setText(initials(session.username));
        if (sidebarDot   != null) sidebarDot.setFill(Color.web(session.mode == AuthService.AuthMode.OFFLINE ? ACCENT : BLUE));
        if (profileDot   != null) profileDot.setFill(Color.web(session.mode == AuthService.AuthMode.OFFLINE ? ACCENT : BLUE));
        if (offlineField != null) offlineField.setText(session.username);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Widget helpers
    // ═════════════════════════════════════════════════════════════════════════

    private Label label(String text, int size, String color, boolean bold) {
        Label l = new Label(text);
        l.setStyle("-fx-text-fill:" + color + ";-fx-font-size:" + size + "px;" + (bold ? "-fx-font-weight:bold;" : ""));
        return l;
    }

    private VBox card() {
        VBox c = new VBox(12);
        c.setPadding(new Insets(16, 18, 16, 18));
        c.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:12px;-fx-border-color:" + BORDER + ";-fx-border-radius:12px;-fx-border-width:1px;");
        return c;
    }

    private Button accentBtn(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color:" + ACCENT_DIM + ";-fx-text-fill:" + ACCENT + ";-fx-font-size:12px;-fx-padding:8 16 8 16;-fx-background-radius:8px;-fx-cursor:hand;-fx-border-color:" + ACCENT2 + ";-fx-border-radius:8px;-fx-border-width:1px;");
        b.setOnMouseEntered(e -> b.setStyle("-fx-background-color:" + ACCENT2 + ";-fx-text-fill:white;-fx-font-size:12px;-fx-padding:8 16 8 16;-fx-background-radius:8px;-fx-cursor:hand;-fx-border-color:" + ACCENT + ";-fx-border-radius:8px;-fx-border-width:1px;"));
        b.setOnMouseExited(e -> b.setStyle("-fx-background-color:" + ACCENT_DIM + ";-fx-text-fill:" + ACCENT + ";-fx-font-size:12px;-fx-padding:8 16 8 16;-fx-background-radius:8px;-fx-cursor:hand;-fx-border-color:" + ACCENT2 + ";-fx-border-radius:8px;-fx-border-width:1px;"));
        return b;
    }

    private Button ghostBtn(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color:transparent;-fx-text-fill:" + TEXT2 + ";-fx-font-size:11px;-fx-padding:6 12 6 12;-fx-background-radius:7px;-fx-cursor:hand;-fx-border-color:" + BORDER + ";-fx-border-radius:7px;-fx-border-width:1px;");
        b.setOnMouseEntered(e -> b.setStyle("-fx-background-color:" + CARD + ";-fx-text-fill:" + TEXT + ";-fx-font-size:11px;-fx-padding:6 12 6 12;-fx-background-radius:7px;-fx-cursor:hand;-fx-border-color:" + BORDER2 + ";-fx-border-radius:7px;-fx-border-width:1px;"));
        b.setOnMouseExited(e -> b.setStyle("-fx-background-color:transparent;-fx-text-fill:" + TEXT2 + ";-fx-font-size:11px;-fx-padding:6 12 6 12;-fx-background-radius:7px;-fx-cursor:hand;-fx-border-color:" + BORDER + ";-fx-border-radius:7px;-fx-border-width:1px;"));
        return b;
    }

    private TextField textField(String val) {
        TextField tf = new TextField(val);
        tf.setStyle("-fx-background-color:" + CARD2 + ";-fx-text-fill:" + TEXT + ";-fx-prompt-text-fill:" + TEXT3 + ";" +
                "-fx-border-color:" + BORDER + ";-fx-border-radius:8px;-fx-background-radius:8px;" +
                "-fx-border-width:1.5px;-fx-padding:9 13 9 13;-fx-font-size:13px;");
        tf.focusedProperty().addListener((o,ov,nv) -> tf.setStyle(tf.getStyle()
                .replace(nv ? BORDER : ACCENT, nv ? ACCENT : BORDER)));
        return tf;
    }

    private <T> void styleCombo(ComboBox<T> cb) {
        cb.setStyle("-fx-background-color:" + CARD2 + ";-fx-border-color:" + BORDER + ";-fx-border-radius:8px;-fx-background-radius:8px;-fx-border-width:1px;-fx-padding:2 4 2 4;");
    }

    private Label badge(String text, String fg, String bg) {
        Label l = new Label(text);
        l.setStyle("-fx-background-color:" + bg + ";-fx-text-fill:" + fg + ";-fx-font-size:10px;-fx-padding:2 7 2 7;-fx-background-radius:4px;-fx-border-color:" + BORDER + ";-fx-border-radius:4px;-fx-border-width:1px;");
        return l;
    }

    private Region hSep() {
        Region r = new Region(); r.setStyle("-fx-background-color:" + BORDER + ";"); r.setMinHeight(1); r.setMaxHeight(1); return r;
    }

    private <T extends Region> T grow(T node) { HBox.setHgrow(node, Priority.ALWAYS); return node; }

    private String engineGlyph(Models.Engine e) { return switch(e){ case FABRIC -> "F"; case FORGE -> "⚒"; default -> "V"; }; }

    private String engineToggleStyle(Models.Engine e, boolean sel) {
        String c = switch(e){ case FABRIC -> GREEN; case FORGE -> ORANGE; default -> ACCENT; };
        return sel
                ? "-fx-background-color:" + dimOf(c) + ";-fx-text-fill:" + c + ";-fx-border-color:" + c + ";-fx-border-radius:8px;-fx-border-width:1px;-fx-background-radius:8px;-fx-cursor:hand;-fx-padding:6 14 6 14;-fx-font-size:12px;"
                : "-fx-background-color:" + CARD2 + ";-fx-text-fill:" + TEXT2 + ";-fx-border-color:" + BORDER + ";-fx-border-radius:8px;-fx-border-width:1px;-fx-background-radius:8px;-fx-cursor:hand;-fx-padding:6 14 6 14;-fx-font-size:12px;";
    }

    private String dimOf(String hex) {
        return switch(hex) { case GREEN -> GREEN_DIM; case ORANGE -> "#2d1a0a"; default -> ACCENT_DIM; };
    }

    private String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        return String.valueOf(name.charAt(0)).toUpperCase();
    }

    private String ramLabel(int mb) { return mb >= 1024 ? String.format("%.1f GB", mb/1024.0) : mb + " MB"; }
    private String human(long b) { if(b<1024)return b+"B"; if(b<1<<20)return String.format("%.0fKB",b/1024.0); return String.format("%.1fMB",b/(1024.0*1024)); }

    public static void main(String[] args) { launch(args); }
}