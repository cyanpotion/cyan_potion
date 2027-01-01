/*
 * MIT License
 *
 * Copyright (c) 2020 XenoAmess
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE.
 */

package com.xenoamess.cyan_potion.base;

import com.codedisaster.steamworks.SteamApps;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.commons.as_final_field.AsFinalField;
import com.xenoamess.cyan_potion.base.audio.AudioManager;
import com.xenoamess.cyan_potion.base.console.ConsoleTalkThreadManager;
import com.xenoamess.cyan_potion.base.events.EmptyEvent;
import com.xenoamess.cyan_potion.base.events.Event;
import com.xenoamess.cyan_potion.base.events.MainThreadEvent;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTree;
import com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components.EventProcessor;
import com.xenoamess.cyan_potion.base.io.input.gamepad.GamepadInputManager;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.keyboard.CharEvent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.TextEvent;
import com.xenoamess.cyan_potion.base.localization.GameLanguages;
import com.xenoamess.cyan_potion.base.localization.TranslationWatcher;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.plugins.CodePluginManager;
import com.xenoamess.cyan_potion.base.plugins.CodePluginPosition;
import com.xenoamess.cyan_potion.base.runtime.RuntimeManager;
import com.xenoamess.cyan_potion.base.runtime.SaveManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.setting_file.SettingFileParsers;
import com.xenoamess.cyan_potion.base.setting_file.SettingsFiles;
import com.xenoamess.cyan_potion.base.steam.SteamManager;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.base.visual.FontLibrary;
import com.xenoamess.cyan_potion.i18n.I18n;
import com.xenoamess.x8l.ContentNode;
import com.xenoamess.x8l.X8lTree;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Closeable;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.LockSupport;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

import static com.xenoamess.cyan_potion.base.GameManagerConfig.getString;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterAudioManagerInit;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterGameWindowInit;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterGamepadInputManagerInit;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterLogicFrame;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterResourceManagerCreate;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterSolveEvents;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterUpdate;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeAudioManagerInit;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeGameWindowInit;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeGamepadInputManagerInit;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeLogicFrame;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeResourceManagerCreate;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeSolveEvents;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeUpdate;
import static com.xenoamess.commons.as_final_field.AsFinalFieldUtils.asFinalFieldSet;

/**
 * <p>GameManager class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode
@ToString
public class GameManager implements Closeable {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(GameManager.class);

    /**
     * Constant <code>LINE_SEGMENT="---------------------------------------"{trunked}</code>
     */
    public static final String LINE_SEGMENT = "----------------------------------------";

    private static final int MAX_CATCH_UP_STEPS = 5;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;

    private final AtomicBoolean alive = new AtomicBoolean(false);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Thread constructionThread = Thread.currentThread();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile Thread gameThread;
    private GamePerformanceProbe performanceProbe;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean startupAttempted;

    // The startup thread marks this before invoking the overridable close method during cleanup.
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean startupFinishing;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile boolean closeStarted;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private boolean audioInitializationStarted;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Font startupFont;
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Font languageFont;
    private long languageRevision = -1;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private volatile Thread eventDispatchThread;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter(AccessLevel.PROTECTED)
    private final List<Event> eventList = new ArrayList<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter(AccessLevel.PROTECTED)
    private final List<Event> eventListCache = new ArrayList<>();
    private final Set<Event> eventFollowUps = new LinkedHashSet<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<Supplier<Event>> deferredEventProcessors = new ArrayList<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    @AsFinalField
    private ConsoleTalkThreadManager consoleTalkThreadManager;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    @AsFinalField
    private GameWindow gameWindow;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final CallbackManager callbackManager = new CallbackManager(this);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final DataCenter dataCenter = new DataCenter(this);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final CodePluginManager codePluginManager = new CodePluginManager();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Runnable[] logicUpdateStages = {
            () -> codePluginManager.apply(this, rightBeforeLogicFrame),
            () -> codePluginManager.apply(this, rightBeforeSolveEvents),
            this::solveEventsWithProbe,
            () -> codePluginManager.apply(this, rightAfterSolveEvents),
            () -> codePluginManager.apply(this, rightBeforeUpdate),
            this::update
    };

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final Keymap keymap = new Keymap();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final GamepadInputManager gamepadInputManager = new GamepadInputManager(this);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final GameWindowComponentTree gameWindowComponentTree = new GameWindowComponentTree(this);

    @Getter
    @Setter
    private volatile long nowFrameIndex = 0L;

    @Getter
    private final Map<String, String> argsMap = new HashMap<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final AudioManager audioManager = new AudioManager(this);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final ResourceManager resourceManager = new ResourceManager(this);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private FontLibrary fontLibrary;

    /** Opens the font catalog in this game's resource directory on first use. */
    public synchronized FontLibrary getFontLibrary() {
        if (fontLibrary == null) {
            String root = dataCenter.getGameSettings().getDefaultResourcesFolderPath();
            fontLibrary = new FontLibrary(resourceManager, root + "www/fonts/");
        }
        return fontLibrary;
    }

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final RuntimeManager runtimeManager = new RuntimeManager(this);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final SaveManager saveManager = new SaveManager(this);

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @Getter
    private final SteamManager steamManager = new SteamManager(this);

    /**
     * Runs game worker tasks. Timers that are still waiting for their delay are cancelled on close.
     */
    @Getter
    private final ScheduledExecutorService scheduledExecutorService = createWorkerExecutor();

    @Getter
    @Setter
    private double timeToLastUpdate = 0;

    @Getter
    @Setter
    private long currentTimeMillis = 0;

    @Getter
    @Setter
    private boolean canRender = false;

    private long presentedFrames;

    private static ScheduledExecutorService createWorkerExecutor() {
        var executor = new ScheduledThreadPoolExecutor(10);
        executor.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        executor.setRemoveOnCancelPolicy(true);
        return executor;
    }

    /**
     * <p>generateArgsMap.</p>
     *
     * @param args an array of {@link java.lang.String} objects.
     * @return return
     */
    public static Map<String, String> generateArgsMap(String[] args) {
        Map<String, String> res = new LinkedHashMap<>();
        if (args == null) {
            return res;
        }
        for (String au : args) {
            int index = au.indexOf('=');
            if (index == -1) {
                res.put(au, "");
            } else {
                res.put(au.substring(0, index), au.substring(index + 1));
            }
        }
        return res;
    }

    /**
     * <p>generateArgsArray.</p>
     *
     * @param argsMap argsMap.
     * @return return
     */
    @SuppressWarnings("unused")
    public static String[] generateArgsArray(Map<String, String> argsMap) {
        ArrayList<String> res = new ArrayList<>();
        if (argsMap == null) {
            return res.toArray(new String[0]);
        }
        for (Map.Entry<String, String> au : argsMap.entrySet()) {
            res.add(au.getKey() + '=' + au.getValue());
        }
        return res.toArray(new String[0]);
    }


    /**
     * <p>Constructor for GameManager.</p>
     *
     * @param args an array of {@link java.lang.String} objects.
     */
    public GameManager(String[] args) {
        this(generateArgsMap(args));
    }

    /**
     * <p>Constructor for GameManager.</p>
     */
    public GameManager() {
        this(new String[0]);
    }


    /**
     * <p>Constructor for GameManager.</p>
     *
     * @param argsMap argsMap
     */
    public GameManager(Map<String, String> argsMap) {
        super();
        this.setArgsMap(argsMap);
        if (LOGGER.isInfoEnabled()) {
            LOGGER.info("Cyan Potion {} on {} ({}) with Java {}", PackageVersion.VERSION,
                    System.getProperty("os.name"), System.getProperty("os.arch"), System.getProperty("java.version"));
        }
    }

    /**
     * Queues an event while the manager accepts dispatch work.
     *
     * @param event event
     */
    public void eventListAdd(Event event) {
        if (event == null) {
            return;
        }
        synchronized (eventList) {
            if (!closeStarted) {
                eventList.add(event);
            }
        }
    }

    private void initConsoleThread() {
        if (this.getDataCenter().getGameSettings().isNoConsoleThread()) {
            this.consoleTalkThreadManager = null;
        } else {
            this.consoleTalkThreadManager = new ConsoleTalkThreadManager(this);
        }
        if (getConsoleTalkThreadManager() != null) {
            this.getConsoleTalkThreadManager().init();
        }
    }

//    /**
//     * <p>registerCyanPotionURLStreamHandlerFactory.</p>
//     */
//    public void registerCyanPotionURLStreamHandlerFactory() {
//        try {
//            URLStreamHandlerFactorySet factorySet = URLStreamHandlerFactorySet.wrapURLStreamHandlerFactory();
//            factorySet.register(new CyanPotionURLStreamHandlerFactory());
//        } catch (IllegalAccessException e) {
//            LOGGER.error("URLStreamHandlerFactorySet wrapURLStreamHandlerFactory failed.", e);
//        }
//    }

    /**
     * Starts the game and closes its resources on the calling thread when it exits.
     * Use a new manager for each startup attempt.
     */
    public void startup() {
        synchronized (this) {
            if (gameThread != null || this.isAlive()) {
                return;
            }
            if (startupAttempted || closeStarted || this.getScheduledExecutorService().isShutdown()) {
                throw new IllegalStateException("Use a new GameManager to start another game");
            }
            startupAttempted = true;
            gameThread = Thread.currentThread();
            alive.set(true);
        }
        performanceProbe = GamePerformanceProbe.fromProperty(Thread.currentThread());
        var previousProbe = GamePerformanceProbe.useOnCurrentThread(performanceProbe);
        try {
            runWithCleanup(() -> {
                if (performanceProbe != null) performanceProbe.begin(GamePerformanceProbe.Phase.STARTUP);
                try {
                    initialize();
                } finally {
                    if (performanceProbe != null) performanceProbe.end();
                }
                if (isAlive()) {
                    this.loop();
                }
            });
        } finally {
            GamePerformanceProbe.useOnCurrentThread(previousProbe);
            if (performanceProbe != null) {
                performanceProbe.close();
                performanceProbe = null;
            }
            alive.set(false);
            gameThread = null;
        }
    }

    /** Returns the active performance probe when this run has diagnostics enabled. */
    public GamePerformanceProbe performanceProbe() {
        return performanceProbe;
    }

    private void initialize() {
        List<Runnable> stages = List.of(
                this::initGameSettings,
                this::initKeyMap,
                this::initCodePluginManager,
                () -> getSteamManager().init(),
                this::loadText,
                this::initConsoleThread,
                () -> codePluginManager.apply(this, rightBeforeResourceManagerCreate),
                () -> getResourceManager().init(),
                () -> codePluginManager.apply(this, rightAfterResourceManagerCreate),
                () -> codePluginManager.apply(this, rightBeforeGameWindowInit),
                () -> {
                    initGameWindow();
                    GamePerformanceProbe.mark(GamePerformanceProbe.Milestone.WINDOW_READY);
                },
                () -> codePluginManager.apply(this, rightAfterGameWindowInit),
                () -> codePluginManager.apply(this, rightBeforeAudioManagerInit),
                () -> {
                    audioInitializationStarted = true;
                    getAudioManager().init();
                },
                () -> codePluginManager.apply(this, rightAfterAudioManagerInit),
                () -> codePluginManager.apply(this, rightBeforeGamepadInputManagerInit),
                this::startGamepadInput,
                () -> getSaveManager().init(),
                () -> getGameWindowComponentTree().init(),
                this::setStartingContent,
                this::startDefaultFont
        );
        for (Runnable stage : stages) {
            if (!isAlive()) {
                return;
            }
            stage.run();
        }
    }

    private void startGamepadInput() {
        Runnable afterReady = () -> {
            if (getGamepadInputManager().readiness() == GamepadInputManager.Readiness.READY) {
                GamePerformanceProbe.mark(GamePerformanceProbe.Milestone.GAMEPAD_READY);
            }
            codePluginManager.apply(this, rightAfterGamepadInputManagerInit);
        };
        if (getDataCenter().isAsyncJamepad() && !getDataCenter().isUsingJXInput()
                && org.lwjgl.system.Platform.get() == org.lwjgl.system.Platform.WINDOWS) {
            getGamepadInputManager().startAsyncJamepad(afterReady);
        } else {
            getGamepadInputManager().init();
            if (isAlive()) afterReady.run();
        }
    }

    private void startDefaultFont() {
        GameSettings settings = getDataCenter().getGameSettings();
        String name = settings.getDefaultFontName();
        String descriptor = settings.getDefaultFontResourceJsonString();

        if (!StringUtils.isBlank(name)) {
            startupFont = getFontLibrary().resolve(name);
        } else if (!StringUtils.isBlank(descriptor)) {
            startupFont = resourceManager.fetchResource(Font.class, descriptor);
            if (startupFont == null) {
                throw new IllegalStateException("Cannot resolve the default font " + descriptor);
            }
        }
        if (startupFont != null) {
            Font.setDefaultFont(startupFont);
            startupFont.startLoad();
            Font.setCurrentFont(startupFont);
        }
        updateLanguageFont();
    }

    private void updateLanguageFont() {
        I18n i18n = getI18n();
        if (i18n == null || languageRevision == i18n.revision()) return;
        languageRevision = i18n.revision();
        String name = i18n.settings().font();
        Font next = null;
        if (!name.isBlank() && !"default".equals(name)) {
            try {
                next = getFontLibrary().load(name);
            } catch (RuntimeException failure) {
                LOGGER.warn("Cannot load font {} for {}", name, i18n.language(), failure);
            }
        }
        if (next != null || languageFont != null) Font.setCurrentFont(next == null ? startupFont : next);
        languageFont = next;
    }

    /**
     * <p>loadSettingTree.</p>
     *
     * @param dataCenter a {@link com.xenoamess.cyan_potion.base.DataCenter} object.
     * @return a {@link com.xenoamess.x8l.X8lTree} object.
     */
    protected X8lTree loadSettingTree(DataCenter dataCenter) {
        String settingFilePath = settingFilePath();
        LOGGER.debug("SettingsFilePath : {}", settingFilePath);

        try {
            X8lTree settingsTree = SettingsFiles.load(settingFilePath);
            settingsTree.trimForce();
            X8lTree patch = dataCenter.getPatchSettingsTree();
            if (patch != null) {
                var sections = settingsTree.getRoot().getContentNodesFromChildrenThatNameIs("settingFile");
                if (sections.isEmpty()) {
                    throw new IllegalArgumentException("Missing settingFile section");
                }
                ContentNode settingNode = sections.get(0);
                for (ContentNode patchSection : patch.getRoot().getContentNodesFromChildren()) {
                    ContentNode copy = patchSection.copy();
                    copy.trimForce();
                    settingNode.append(copy);
                }
            }
            return settingsTree;
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Cannot load game settings from " + settingFilePath, failure);
        }
    }

    private String settingFilePath() {
        String explicit = getString(getArgsMap(), "SettingFilePath");
        return explicit == null ? SettingsFiles.defaultPath("settings/DefaultSettings") : explicit;
    }

    /**
     * <p>initGameSettings.</p>
     */
    protected void initGameSettings() {
        DataCenter dataCenter = getDataCenter();
        X8lTree settingsTree = loadSettingTree(dataCenter);
        try {
            var settings = SettingFileParsers.parseForWindowStartup(settingsTree);
            GameManagerConfig.applyLwjglDebug(settings.isDebug());
            dataCenter.setGameSettings(settings);
        } catch (RuntimeException failure) {
            throw new IllegalStateException("Cannot parse game settings from " + settingFilePath(), failure);
        }
    }

    /**
     * <p>initKeyMap.</p>
     */
    protected void initKeyMap() {
        for (Pair<String, String> entry : this.getDataCenter().getGameSettings().getKeymapSettings()) {
            this.getKeymap().put(entry.getKey(), entry.getValue());
        }
    }

    /**
     * <p>initCodePluginManager.</p>
     */
    protected void initCodePluginManager() {
        for (Pair<CodePluginPosition, String> entry :
                this.getDataCenter().getGameSettings().getCodePluginManagerSettings()
        ) {
            this.codePluginManager.putCodePlugin(entry.getKey(), entry.getValue());
        }
    }


    /** Loads explicit player settings before Steam, system locale and the game's default. */
    protected void loadText() {
        GameSettings settings = getDataCenter().getGameSettings();
        String steam = getSteamManager().isRunWithSteam() ? new SteamApps().getCurrentGameLanguage() : null;
        try {
            getDataCenter().setI18n(GameLanguages.open(settings, getArgsMap().get("Language"), steam, Locale.getDefault()));
        } catch (IOException | RuntimeException failure) {
            throw new IllegalStateException("Cannot load game text from " + settings.getTextFilePath(), failure);
        }
        if (settings.isDebug() && GameManagerConfig.getBoolean(settings.getCommonSettings(), "watchTranslations")) {
            try {
                var watcher = new TranslationWatcher(settings, getI18n());
                getScheduledExecutorService().scheduleWithFixedDelay(watcher, 1, 1, TimeUnit.SECONDS);
            } catch (IOException | RuntimeException failure) {
                LOGGER.warn("Translation monitoring unavailable, use F5 to reload", failure);
            }
        }
    }

    public I18n getI18n() {
        return getDataCenter().getI18n();
    }

    /** Leaves the active catalog in place if any file fails to reload. */
    public boolean reloadTranslations() {
        if (getI18n() == null) return false;
        try {
            getI18n().reload();
            return true;
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Could not reload translations", failure);
            return false;
        }
    }


    /**
     * shutdown.
     */
    public void shutdown() {
        setAlive(false);
    }

    private void stopLoop() {
        alive.set(false);
        Thread owner = gameThread;
        if (owner != null && owner != Thread.currentThread()) {
            LockSupport.unpark(owner);
        }
    }

    /**
     * Closes the manager once. While startup owns the game, requests shutdown so the startup
     * thread can release resources as it exits.
     */
    @Override
    public void close() {
        synchronized (this) {
            if (closeStarted) {
                return;
            }
            Thread owner = gameThread;
            if (owner != null && (owner != Thread.currentThread() || !startupFinishing)) {
                stopLoop();
                return;
            }
            closeStarted = true;
        }
        closeStep("running state", () -> setAlive(false));
        synchronized (eventList) {
            eventList.clear();
            deferredEventProcessors.clear();
        }
        closeStep("worker executor", () -> getScheduledExecutorService().shutdown());
        closeStep("graphics context", () -> {
            GameWindow window = getGameWindow();
            if (window != null) {
                window.activateGraphicsContextForCleanup();
            }
        });
        closeStep("component tree", () -> getGameWindowComponentTree().close());
        closeStep("callbacks", () -> getCallbackManager().close());
        closeStep("console", () -> {
            ConsoleTalkThreadManager console = getConsoleTalkThreadManager();
            if (console != null) {
                console.close();
            }
        });
        closeStep("audio sources", () -> {
            AudioManager audio = getAudioManager();
            if (ownsAudio(audio)) {
                audio.closeSources();
            }
        });
        closeStep("data center", () -> getDataCenter().close());
        closeStep("resources", () -> getResourceManager().close());
        closeStep("audio manager", () -> {
            AudioManager audio = getAudioManager();
            if (ownsAudio(audio)) {
                audioInitializationStarted = false;
                audio.close();
            }
        });
        closeStep("default font references", this::clearStartupFont);
        closeStep("window", () -> {
            GameWindow window = getGameWindow();
            if (window != null) {
                window.close();
            }
        });
        closeStep("gamepad manager", () -> getGamepadInputManager().close());
        closeStep("runtime manager", () -> getRuntimeManager().close());
        closeStep("save manager", () -> getSaveManager().close());
        closeStep("Steam manager", () -> getSteamManager().close());
    }

    private boolean ownsAudio(AudioManager audio) {
        return audioInitializationStarted || audio.getOpenalDevice() != -1 || audio.getOpenalContext() != -1;
    }

    private void clearStartupFont() {
        if (languageFont != null && Font.getCurrentFont() == languageFont) Font.setCurrentFont(null);
        languageFont = null;
        Font font = startupFont;
        startupFont = null;
        if (font != null) {
            if (Font.getDefaultFont() == font) {
                asFinalFieldSet(Font.class, "defaultFont", font, null);
            }
            if (Font.getCurrentFont() == font) {
                Font.setCurrentFont(null);
            }
        }
    }

    private static void closeStep(String name, Runnable cleanup) {
        try {
            cleanup.run();
        } catch (RuntimeException | Error failure) {
            LOGGER.error("Error closing {}", name, failure);
        }
    }

    /**
     * first fetch the window class name from the getCommonSettings
     * then this.setGameWindow(gameWindow);
     * then set the real width and height of this window.
     * if the width/height is larger than the screen, then it become to width/height of the screen, and the other is
     * scaled.
     * for example, if scree's width be 1024, height be 800, and real width/height in the config file is 2048/800,
     * then the real width will be 1024/400.
     * I think this shall be a precise example.
     * If you find things not work this way you can just put a bug issue.
     */
    protected void initGameWindow() {
        if (this.getGameWindow() == null) {
            String gameWindowClassName = this.getDataCenter().getGameSettings().getGameWindowClassName();
            try {
                Class<? extends GameWindow> windowClass = this.getClass().getClassLoader()
                        .loadClass(gameWindowClassName).asSubclass(GameWindow.class);
                this.gameWindow = createGameWindow(windowClass);
            } catch (ReflectiveOperationException | ClassCastException failure) {
                Throwable cause = failure instanceof InvocationTargetException invocation
                        ? invocation.getCause() : failure;
                throw new IllegalStateException("Cannot create game window " + gameWindowClassName, cause);
            }
        }

        synchronized (eventList) {
            eventList.clear();
        }

        var settings = getDataCenter().getGameSettings();
        int logicWidth = settings.getLogicWindowWidth();
        int logicHeight = settings.getLogicWindowHeight();
        int realWidth = settings.getRealWindowWidth();
        int realHeight = settings.getRealWindowHeight();
        getGameWindow().setLogicWindowSize(logicWidth, logicHeight);
        getGameWindow().setRealWindowSize(realWidth > 0 ? realWidth : logicWidth,
                realHeight > 0 ? realHeight : logicHeight);

        this.getGameWindow().setFullScreen(this.getDataCenter().getGameSettings().isFullScreen());
        this.getGameWindowComponentTree().init(gameWindow);
        this.getGameWindow().init();

        if (this.getDataCenter().getGameSettings().isAutoShowGameWindowAfterInit()) {
            this.getGameWindow().showWindow();
            this.getGameWindow().focusWindow();
        }
    }

    private GameWindow createGameWindow(Class<? extends GameWindow> windowClass) throws ReflectiveOperationException {
        Class<?> managerType = getClass();
        while (true) {
            try {
                return windowClass.getConstructor(managerType).newInstance(this);
            } catch (NoSuchMethodException missing) {
                if (managerType == GameManager.class) {
                    throw missing;
                }
                managerType = managerType.getSuperclass();
            }
        }
    }

    /**
     * load logoClassName from config.
     * then load the logo and add it into the componentTree.
     * this shall be only called once(when starting the game).
     * this is used like a "made with CyanPotion" or something.(sounds like that one in Unity).
     * Noticed that unlike "made with Unity", this logo can be removed through overload the functions, and it is
     * legal to do so.
     * If you want to do that, you shall override this function and related functions in the logo class.
     */
    protected void setStartingContent() {
        final AbstractGameWindowComponent logo =
                AbstractGameWindowComponent.createGameWindowComponentFromClassName(
                        this.getGameWindow(),
                        this.getDataCenter().getGameSettings().getLogoClassName()
                );
        try {
            logo.addToGameWindowComponentTree(this.getGameWindowComponentTree().getRoot());
        } catch (RuntimeException | Error attachmentFailure) {
            try {
                logo.close();
            } catch (RuntimeException | Error cleanupFailure) {
                if (attachmentFailure != cleanupFailure) {
                    attachmentFailure.addSuppressed(cleanupFailure);
                }
            }
            throw attachmentFailure;
        }
    }

    /**
     * Advances one logic frame unless the game stops before the update starts.
     */
    protected void loopOnce() {
        boolean requireRunning = gameThread != null || isAlive();
        for (Runnable stage : logicUpdateStages) {
            if (closeStarted || (requireRunning && !isAlive())) {
                return;
            }
            stage.run();
        }
        this.codePluginManager.apply(this, rightAfterUpdate);

        setNowFrameIndex(getNowFrameIndex() + 1);
        this.getResourceManager().suggestGc();

        this.codePluginManager.apply(this, rightAfterLogicFrame);
    }

    /**
     * the main loop of the game engine.
     */
    protected void loop() {
        if (gameThread == Thread.currentThread()) {
            runLoop(System::nanoTime, LockSupport::parkNanos);
        } else {
            runWithCleanup(() -> runLoop(System::nanoTime, LockSupport::parkNanos));
        }
    }

    private void runWithCleanup(Runnable action) {
        Throwable primary = null;
        try {
            action.run();
        } catch (RuntimeException | Error failure) {
            primary = failure;
            throw failure;
        } finally {
            try {
                if (gameThread == Thread.currentThread()) {
                    startupFinishing = true;
                }
                this.close();
            } catch (RuntimeException | Error cleanupFailure) {
                if (primary == null) {
                    throw cleanupFailure;
                }
                if (primary != cleanupFailure) {
                    primary.addSuppressed(cleanupFailure);
                }
            }
        }
    }

    void runLoop(LongSupplier clock, LongConsumer waitForFrame) {
        try {
            runFrames(clock, waitForFrame);
        } finally {
            setCanRender(false);
        }
    }

    private void runFrames(LongSupplier clock, LongConsumer waitForFrame) {
        Thread loopThread = Thread.currentThread();
        double timeForFPS = 0;
        long framesAtLastReport = presentedFrames;
        long lastTick = clock.getAsLong();
        long updateCredit = 0;
        long drawCredit = 0;
        int previousUpdateFps = 0;
        int previousDrawFps = 0;

        while (this.isAlive() && !loopThread.isInterrupted()) {
            long frameStart = clock.getAsLong();
            long passedNanos = Math.max(0, frameStart - lastTick);
            double passed = (double) passedNanos / NANOS_PER_SECOND;
            lastTick = frameStart;
            timeForFPS += passed;

            GameSettings settings = this.getDataCenter().getGameSettings();
            int maxFps = settings.getMaxFPS();
            int logicFps = settings.getLogicFPS();
            int updateFps = logicFps > 0 ? logicFps : maxFps;
            if (updateFps > 0) {
                if (previousUpdateFps > 0 && previousUpdateFps != updateFps) {
                    updateCredit = updateCredit * updateFps / previousUpdateFps;
                }
                // Split whole seconds first so multiplying a long elapsed time by the rate cannot overflow.
                long wholeSteps = Math.min(passedNanos / NANOS_PER_SECOND, MAX_CATCH_UP_STEPS) * updateFps;
                updateCredit += (passedNanos % NANOS_PER_SECOND) * updateFps;
                long updates = Math.min(MAX_CATCH_UP_STEPS, wholeSteps + updateCredit / NANOS_PER_SECOND);
                updateCredit %= NANOS_PER_SECOND;
                double step = 1.0 / updateFps;
                for (int i = 0; i < updates && isAlive() && !loopThread.isInterrupted(); i++) {
                    this.setCurrentTimeMillis(System.currentTimeMillis());
                    this.setTimeToLastUpdate(step);
                    setCanRender(true);
                    updateWithProbe();
                }
            } else {
                this.setCurrentTimeMillis(System.currentTimeMillis());
                double carriedTime = previousUpdateFps > 0
                        ? (double) updateCredit / NANOS_PER_SECOND / previousUpdateFps : 0;
                this.setTimeToLastUpdate(passed + carriedTime);
                updateCredit = 0;
                setCanRender(true);
                updateWithProbe();
            }
            previousUpdateFps = updateFps;

            if (!isAlive() || loopThread.isInterrupted()) {
                break;
            }

            boolean drawNow = isCanRender();
            int drawFps = logicFps > 0 ? maxFps : 0;
            if (drawFps > 0) {
                if (previousDrawFps > 0 && previousDrawFps != drawFps) {
                    drawCredit = drawCredit * drawFps / previousDrawFps;
                }
                drawCredit += (passedNanos % NANOS_PER_SECOND) * drawFps;
                // Present at most once even after several presentation deadlines were missed.
                drawNow = passedNanos >= NANOS_PER_SECOND || drawCredit >= NANOS_PER_SECOND;
                drawCredit %= NANOS_PER_SECOND;
            } else {
                drawCredit = 0;
                if (logicFps > 0) drawNow = true;
            }
            previousDrawFps = drawFps;

            if (drawNow) {
                setCanRender(false);
                this.setCurrentTimeMillis(System.currentTimeMillis());
                if (performanceProbe != null) performanceProbe.begin(GamePerformanceProbe.Phase.DRAW);
                try {
                    draw();
                } finally {
                    if (performanceProbe != null) performanceProbe.end();
                }
                if (timeForFPS >= 10) {
                    long frames = presentedFrames;
                    LOGGER.info("FPS : {}", (frames - framesAtLastReport) / timeForFPS);
                    timeForFPS = 0;
                    framesAtLastReport = frames;
                }
            } else if (updateFps > 0) {
                long nextDeadline = nanosUntilDeadline(updateCredit, updateFps);
                if (drawFps > 0) nextDeadline = Math.min(nextDeadline, nanosUntilDeadline(drawCredit, drawFps));
                long wait = nextDeadline - (clock.getAsLong() - frameStart);
                if (wait > 0) {
                    waitForFrame.accept(wait);
                }
            }
        }
    }

    private static long nanosUntilDeadline(long credit, int rate) {
        return (NANOS_PER_SECOND - credit + rate - 1) / rate;
    }

    private void updateWithProbe() {
        if (performanceProbe != null) performanceProbe.begin(GamePerformanceProbe.Phase.UPDATE);
        try {
            loopOnce();
            GamePerformanceProbe.mark(GamePerformanceProbe.Milestone.FIRST_UPDATE);
        } finally {
            if (performanceProbe != null) performanceProbe.end();
        }
    }

    /**
     * Due to lwjgl's feature, some functions can only be invoked by main thread.
     * that is when this come.
     * when solving an event and finding it contains functions that shall only be called in main thread,
     * you can just invoke this function to delay it.
     * it will be dealt with main thread later in this loop frame.
     *
     * @param eventProcessor eventProcessor
     * @param event          a {@link com.xenoamess.cyan_potion.base.events.Event} object.
     * @param <T>            class of the event
     */
    public <T extends Event> void delayMainThreadEventProcess(EventProcessor<? super T> eventProcessor, T event) {
        synchronized (eventList) {
            if (closeStarted) {
                return;
            }
            deferredEventProcessors.add(() -> {
                Event result = eventProcessor.apply(event);
                return result == event ? null : result;
            });
        }
    }

    /**
     * Returns whether the current thread owns the game loop or has the current
     * batch before startup. Outside dispatch, an unstarted manager uses its construction thread.
     *
     * @return whether game-thread processors can run immediately
     */
    public boolean isGameThread() {
        Thread owner = gameThread;
        if (owner == null) {
            owner = eventDispatchThread;
        }
        return Thread.currentThread() == (owner == null ? constructionThread : owner);
    }

    /**
     * Polls native input and dispatches one batch on the game thread. Encodable code points
     * from consecutive character events produce a text event before the next ordinary event.
     * Events posted by handlers stay in the queue for the next batch. Empty character markers
     * and null follow-ups are ignored. Once closing begins, pending dispatch work is discarded.
     */
    public void solveEvents() {
        Thread dispatcher = Thread.currentThread();
        synchronized (eventList) {
            Thread owner = gameThread;
            if (closeStarted || eventDispatchThread != null || (owner != null && owner != dispatcher)) {
                return;
            }
            eventDispatchThread = dispatcher;
        }
        try {
            getGameWindow().pollEvents();
            synchronized (eventList) {
                int queuedEvents = eventList.size();
                if (queuedEvents > 0) {
                    // Copy directly into the reusable batch without ArrayList.addAll's temporary array.
                    for (int index = 0; index < queuedEvents; index++) {
                        eventListCache.add(eventList.get(index));
                    }
                    eventList.clear();
                }
            }
            List<CharEvent> charEvents = null;
            for (Event event : eventListCache) {
                if (event instanceof MainThreadEvent) {
                    continue;
                }
                if (event instanceof CharEvent character) {
                    if (character instanceof EmptyEvent) {
                        continue;
                    }
                    if (TextEvent.isUnicodeScalarValue(character.getCodepoint())) {
                        if (charEvents == null) {
                            charEvents = new ArrayList<>();
                        }
                        charEvents.add(character);
                    }
                } else if (charEvents != null) {
                    applyEvent(new TextEvent(getGameWindow().getWindow(), charEvents));
                    charEvents = null;
                }
                applyEvent(event);
            }
            if (charEvents != null) {
                applyEvent(new TextEvent(getGameWindow().getWindow(), charEvents));
            }
            for (Event event : eventListCache) {
                if (event instanceof MainThreadEvent) {
                    applyEvent(event);
                }
            }
            for (Supplier<Event> processor : takeDeferredEventProcessors()) {
                if (closeStarted) {
                    break;
                }
                try {
                    Event result = processor.get();
                    if (result != null) {
                        eventFollowUps.add(result);
                    }
                } catch (RuntimeException failure) {
                    LOGGER.error("Deferred event processor failed", failure);
                }
            }
        } finally {
            synchronized (eventList) {
                if (!closeStarted && !eventFollowUps.isEmpty()) {
                    eventList.addAll(eventFollowUps);
                }
                eventFollowUps.clear();
                eventListCache.clear();
                eventDispatchThread = null;
            }
        }
    }

    private void solveEventsWithProbe() {
        long started = GamePerformanceProbe.beginWork();
        try {
            solveEvents();
        } finally {
            GamePerformanceProbe.endWork(GamePerformanceProbe.Work.INPUT, started);
        }
    }

    private void applyEvent(Event event) {
        if (closeStarted) {
            return;
        }
        try {
            Set<Event> result = event.apply(this);
            if (result != null && !result.isEmpty()) {
                for (Event followUp : result) {
                    if (followUp != null) {
                        eventFollowUps.add(followUp);
                    }
                }
            }
        } catch (RuntimeException failure) {
            LOGGER.error("Failed to dispatch {}", event.getClass().getName(), failure);
        }
    }

    private List<Supplier<Event>> takeDeferredEventProcessors() {
        synchronized (eventList) {
            if (deferredEventProcessors.isEmpty()) {
                return List.of();
            }
            List<Supplier<Event>> processors = deferredEventProcessors;
            deferredEventProcessors = new ArrayList<>();
            return processors;
        }
    }

    /**
     * <p>update.</p>
     */
    protected void update() {
        updateLanguageFont();
        this.getGamepadInputManager().update();
        this.getGameWindow().update();
        this.getGameWindowComponentTree().update();
        this.getAudioManager().update();
        this.getSteamManager().update();
    }

    /**
     * <p>draw.</p>
     */
    protected void draw() {
        getGameWindow().draw();
    }

    long nextPresentationFrame() {
        return presentedFrames + 1;
    }

    void recordPresentedFrame() {
        presentedFrames++;
        var probe = performanceProbe;
        if (probe != null) {
            GamePerformanceProbe.mark(GamePerformanceProbe.Milestone.FIRST_PRESENT);
            probe.frame(System.nanoTime());
            if (probe.countersDue()) {
                probe.resources(getResourceManager().usage());
                getGameWindow().samplePerformanceCounters(probe);
            }
        }
    }


    /**
     * <p>Getter for the field <code>alive</code>.</p>
     *
     * @return a boolean.
     */
    public boolean isAlive() {
        return alive.get();
    }

    /**
     * <p>Setter for the field <code>alive</code>.</p>
     *
     * @param newAlive a boolean.
     */
    public void setAlive(boolean newAlive) {
        if (newAlive) {
            alive.set(true);
        } else {
            stopLoop();
        }
    }

    /**
     * <p>Setter for the field <code>argsMap</code>.</p>
     *
     * @param argsMap argsMap
     */
    public void setArgsMap(Map<String, String> argsMap) {
        this.argsMap.clear();
        if (argsMap != null) {
            this.argsMap.putAll(argsMap);
        }
    }
}
