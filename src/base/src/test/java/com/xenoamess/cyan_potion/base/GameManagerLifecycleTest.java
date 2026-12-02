package com.xenoamess.cyan_potion.base;

import com.xenoamess.cyan_potion.base.audio.AudioManager;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTreeNode;
import com.xenoamess.cyan_potion.base.io.input.gamepad.GamepadInputManager;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.runtime.SaveManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.steam.SteamManager;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.system.MemoryStack;

import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.Function;

import static com.xenoamess.commons.as_final_field.AsFinalFieldUtils.asFinalFieldSet;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightAfterResourceManagerCreate;
import static com.xenoamess.cyan_potion.base.plugins.CodePluginPosition.rightBeforeUpdate;
import static com.xenoamess.multi_language.MultiLanguageStructure.ENGLISH;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameManagerLifecycleTest {
    @Test
    void nativeResourceOwnershipFollowsTheThreadThatStartsTheGame() {
        var finished = new IllegalStateException("resource ownership checked");
        var manager = new GameManager() {
            @Override
            protected void initGameSettings() {
                assertTrue(getResourceManager().isGameThread());
                throw finished;
            }
        };
        assertTrue(manager.getResourceManager().isGameThread());

        CompletableFuture.runAsync(() -> {
            assertFalse(manager.getResourceManager().isGameThread());
            assertSame(finished, assertThrows(IllegalStateException.class, manager::startup));
            assertFalse(manager.getResourceManager().isGameThread());
        }).orTimeout(15, TimeUnit.SECONDS).join();
    }

    @Test
    void preservesStartupFailureAndLeavesForeignFontAndColdAudioAlone() {
        var startupFailure = new IllegalStateException("settings");
        var cleanupFailure = new IllegalArgumentException("cleanup");
        var closes = new AtomicInteger();
        var audioCloses = new AtomicInteger();
        var foreignFontCloses = new AtomicInteger();
        var font = new Font(new ResourceManager(null), ResourceInfo.of(Font.class, "test", "")) {
            @Override
            public void close() {
                foreignFontCloses.incrementAndGet();
            }
        };
        Font previousDefault = Font.getDefaultFont();
        Font previousCurrent = Font.getCurrentFont();
        asFinalFieldSet(Font.class, "defaultFont", previousDefault, font);
        Font.setCurrentFont(font);
        try {
            var manager = new GameManager() {
                private final AudioManager audio = new AudioManager(this) {
                    @Override
                    public void close() {
                        audioCloses.incrementAndGet();
                    }
                };

                @Override
                protected void initGameSettings() {
                    throw startupFailure;
                }

                @Override
                public AudioManager getAudioManager() {
                    return audio;
                }

                @Override
                public void close() {
                    assertTrue(isGameThread());
                    closes.incrementAndGet();
                    super.close();
                    throw cleanupFailure;
                }
            };

            assertSame(startupFailure, assertThrows(IllegalStateException.class, manager::startup));
            assertArrayEquals(new Throwable[]{cleanupFailure}, startupFailure.getSuppressed());
            assertFalse(manager.isAlive());
            assertTrue(manager.getScheduledExecutorService().isShutdown());
            assertThrows(IllegalStateException.class, manager::startup);
            assertEquals(1, closes.get());
            assertEquals(0, audioCloses.get());
            assertEquals(0, foreignFontCloses.get());
            assertSame(font, Font.getDefaultFont());
            assertSame(font, Font.getCurrentFont());
        } finally {
            asFinalFieldSet(Font.class, "defaultFont", font, previousDefault);
            Font.setCurrentFont(previousCurrent);
        }
    }

    @Test
    void releasesOwnedDefaultFontForNextManager() {
        Font previousDefault = Font.getDefaultFont();
        Font previousCurrent = Font.getCurrentFont();
        asFinalFieldSet(Font.class, "defaultFont", previousDefault, null);
        Font.setCurrentFont(null);
        try {
            var fontDescriptor = ResourceInfo.of(Font.class, "test", "startup-font");
            for (int attempt = 0; attempt < 2; attempt++) {
                var manager = new LifecycleGame(false) {
                    @Override
                    protected void initGameSettings() {
                        super.initGameSettings();
                        getDataCenter().getGameSettings().setDefaultFontResourceJsonString(fontDescriptor.toString());
                    }
                };
                var fontCloses = new AtomicInteger();
                var font = new Font(manager.getResourceManager(), fontDescriptor) {
                    @Override
                    public synchronized boolean startLoad() {
                        assertSame(this, Font.getDefaultFont());
                        return true;
                    }

                    @Override
                    public void close() {
                        fontCloses.incrementAndGet();
                    }
                };
                manager.getResourceManager().putResource(fontDescriptor, font);
                manager.startup();

                assertEquals(1, manager.draws);
                assertEquals(1, fontCloses.get());
                assertNull(Font.getDefaultFont());
                assertNull(Font.getCurrentFont());
            }
        } finally {
            asFinalFieldSet(Font.class, "defaultFont", Font.getDefaultFont(), previousDefault);
            Font.setCurrentFont(previousCurrent);
        }
    }

    @Test
    void invokesConfiguredStartupPluginsInOrder() {
        assertCompletedPluginStartup(new PluginLifecycleGame(false));
    }

    @Test
    void continuesConfiguredStartupHooksAfterSamePositionRegistration() {
        var manager = new PluginLifecycleGame(true);
        assertCompletedPluginStartup(manager);
        assertEquals(3, manager.getCodePluginManager()
                .getCodePluginFunctions(rightAfterResourceManagerCreate).size());
    }

    @Test
    void aPluginRegisteredDuringAFrameRunsOnTheNextFrame() {
        var manager = new LifecycleGame(false) {
            @Override
            protected void draw() {
                if (draws == 0) {
                    draws++;
                } else {
                    super.draw();
                }
            }
        };
        var plugins = manager.getCodePluginManager();
        List<String> calls = new ArrayList<>();
        plugins.putCodePlugin(rightBeforeUpdate, game -> {
            if (calls.isEmpty()) {
                plugins.putCodePlugin(rightBeforeUpdate, laterFrame -> {
                    calls.add("added");
                    return null;
                });
            }
            calls.add("first");
            return null;
        });
        plugins.putCodePlugin(rightBeforeUpdate, game -> {
            calls.add("second");
            return null;
        });

        manager.startup();

        assertEquals(2, manager.draws);
        assertEquals(List.of("first", "second", "first", "second", "added"), calls);
    }

    private static void assertCompletedPluginStartup(PluginLifecycleGame manager) {
        manager.startup();
        assertTrue(manager.startupPluginRan);
        assertNotNull(manager.getResourceManager().getResourceLoader(Texture.class, Texture.STRING_PICTURE));
        assertEquals(1, manager.draws);
    }

    @Test
    void closesPublishedComponentsBeforeResourcesAndContinuesAfterCleanupFailure() {
        var primary = new IllegalArgumentException("starting component");
        var manager = new LifecycleGame(false) {
            @Override
            protected void setStartingContent() {
                new EmptyComponent(getGameWindow()) {
                    @Override
                    public void close() {
                        stages.add("component close");
                        super.close();
                    }
                }.addToGameWindowComponentTree(getGameWindowComponentTree().getRoot());
                throw primary;
            }
        };
        manager.failResourceClose = true;

        assertSame(primary, assertThrows(IllegalArgumentException.class, manager::startup));
        assertEquals(List.of("Steam init", "resources init", "window init", "audio init", "gamepad init",
                "component close", "audio sources close", "resources close", "audio close", "window close",
                "gamepad close", "Steam close"),
                manager.stages);
        assertFalse(manager.isAlive());
        assertTrue(manager.getScheduledExecutorService().isShutdown());

        var freshManager = new LifecycleGame(false);
        freshManager.startup();
        assertEquals(1, freshManager.draws);
        assertEquals(1, freshManager.stages.stream().filter("resources close"::equals).count());
        assertFalse(freshManager.isAlive());
        assertTrue(freshManager.getScheduledExecutorService().isShutdown());
    }

    @Test
    void aWorkerCloseDuringSettingsSkipsTheRemainingStartupAndLoop() {
        var manager = new LifecycleGame(false) {
            @Override
            protected void initGameSettings() {
                super.initGameSettings();
                CompletableFuture.runAsync(this::close).orTimeout(5, TimeUnit.SECONDS).join();
                assertFalse(isAlive());
            }

            @Override
            protected void loop() {
                stages.add("loop");
            }
        };

        manager.startup();

        assertAll(
                () -> assertEquals(List.of(), manager.stages.stream().filter(stage -> stage.endsWith(" init")).toList()),
                () -> assertFalse(manager.stages.contains("loop")),
                () -> assertFalse(manager.isAlive()),
                () -> assertTrue(manager.getScheduledExecutorService().isShutdown()));
    }

    @Test
    void shutdownAfterWindowInitializationSkipsAudioAndTheLoopButStillClosesTheWindow() {
        List<Thread> cleanupThreads = new ArrayList<>();
        var manager = new LifecycleGame(false) {
            @Override
            protected void initGameWindow() {
                super.initGameWindow();
                shutdown();
            }

            @Override
            protected void loop() {
                stages.add("loop");
            }

            @Override
            public void close() {
                cleanupThreads.add(Thread.currentThread());
                super.close();
            }
        };

        manager.startup();

        assertAll(
                () -> assertEquals(List.of("Steam init", "resources init", "window init"),
                        manager.stages.stream().filter(stage -> stage.endsWith(" init")).toList()),
                () -> assertFalse(manager.stages.contains("loop")),
                () -> assertEquals(1, manager.stages.stream().filter("window close"::equals).count()),
                () -> assertEquals(List.of(Thread.currentThread()), cleanupThreads),
                () -> assertTrue(manager.getScheduledExecutorService().isShutdown()));
    }

    @Test
    void startupAndRepeatedCloseReleaseSubManagersOnceEvenDuringReentry() {
        var resourceCloses = new AtomicInteger();
        var manager = new LifecycleGame(false) {
            private final ResourceManager resources = new ResourceManager(this) {
                @Override
                public void init() {
                    stages.add("resources init");
                }

                @Override
                public void close() {
                    if (resourceCloses.incrementAndGet() == 1) {
                        getGameManager().close();
                    }
                    super.close();
                }
            };

            @Override
            public ResourceManager getResourceManager() {
                return resources;
            }
        };

        try (manager) {
            manager.startup();
            assertEquals(1, manager.draws);
        }

        assertAll(
                () -> assertEquals(1, resourceCloses.get()),
                () -> assertEquals(1, manager.stages.stream().filter("window close"::equals).count()),
                () -> assertEquals(1, manager.stages.stream().filter("Steam close"::equals).count()));
        assertThrows(IllegalStateException.class, manager::startup);
    }

    @Test
    void workerCloseRequestsShutdownAndLeavesCleanupToTheStartupThread() {
        List<Thread> cleanupThreads = new ArrayList<>();
        var manager = new LifecycleGame(false) {
            @Override
            protected void loop() {
                CompletableFuture.runAsync(this::close).orTimeout(5, TimeUnit.SECONDS).join();
                assertFalse(isAlive());
                assertFalse(stages.contains("window close"));
            }

            @Override
            public void close() {
                int stageCount = stages.size();
                super.close();
                if (stages.size() != stageCount) {
                    cleanupThreads.add(Thread.currentThread());
                }
            }
        };

        manager.startup();

        assertEquals(List.of(Thread.currentThread()), cleanupThreads);
        assertEquals(1, manager.stages.stream().filter("window close"::equals).count());
    }

    @Test
    void shutdownWakesTheFrameWaitOnTheStartupThread() throws Exception {
        assertStopWakesFrameWait(GameManager::shutdown);
    }

    @Test
    void workerCloseWakesTheFrameWaitOnTheStartupThread() throws Exception {
        assertStopWakesFrameWait(GameManager::close);
    }

    private static void assertStopWakesFrameWait(Consumer<GameManager> stop) throws Exception {
        var waiting = new CountDownLatch(1);
        var manager = new LifecycleGame(false) {
            @Override
            protected void loop() {
                getDataCenter().getGameSettings().setLogicFPS(1);
                getDataCenter().getGameSettings().setMaxFPS(1);
                runLoop(() -> 0L, nanos -> {
                    assertEquals(TimeUnit.SECONDS.toNanos(1), nanos);
                    waiting.countDown();
                    LockSupport.park(this);
                });
                assertFalse(Thread.currentThread().isInterrupted());
            }
        };
        var startup = new FutureTask<Void>(manager::startup, null);
        var owner = new Thread(startup, "parked-game-thread-test");
        owner.setDaemon(true);
        owner.start();
        try {
            assertTrue(waiting.await(5, TimeUnit.SECONDS));
            stop.accept(manager);
            startup.get(1, TimeUnit.SECONDS);
        } finally {
            manager.shutdown();
            LockSupport.unpark(owner);
            startup.get(5, TimeUnit.SECONDS);
        }
        assertTrue(manager.getScheduledExecutorService().isShutdown());
        assertEquals(1, manager.stages.stream().filter("window close"::equals).count());
    }

    @Test
    void cancelsFutureTimersBeforeResourceCleanupAndLetsActiveWorkersFinish() throws Exception {
        var shutdownAtCleanup = new AtomicBoolean();
        var manager = new GameManager() {
            private final ResourceManager resources = new ResourceManager(this) {
                @Override
                public void close() {
                    shutdownAtCleanup.set(getGameManager().getScheduledExecutorService().isShutdown());
                    super.close();
                }
            };

            @Override
            public ResourceManager getResourceManager() {
                return resources;
            }
        };
        var executor = manager.getScheduledExecutorService();
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var active = executor.submit(() -> {
                started.countDown();
                return release.await(10, TimeUnit.SECONDS);
            });
            assertTrue(started.await(5, TimeUnit.SECONDS));
            var delayed = executor.schedule(() -> { }, 1, TimeUnit.DAYS);

            manager.close();
            release.countDown();

            assertAll(
                    () -> assertTrue(shutdownAtCleanup.get()),
                    () -> assertTrue(delayed.isCancelled()),
                    () -> assertTrue(active.get(5, TimeUnit.SECONDS)),
                    () -> assertTrue(executor.awaitTermination(2, TimeUnit.SECONDS)));
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void standaloneProtectedLoopStillCloses() {
        var closes = new AtomicInteger();
        var manager = new GameManager() {
            @Override
            public void close() {
                closes.incrementAndGet();
                super.close();
            }
        };
        manager.loop();
        assertEquals(1, closes.get());
        assertTrue(manager.getScheduledExecutorService().isShutdown());
    }

    @Test
    void missingTextAndWindowClassReturnCatchableExceptions(@TempDir Path directory) {
        var manager = new GameManager();
        var settings = new GameSettings(null);
        Path missing = directory.resolve("missing-text.x8l");
        settings.setTextFilePath(missing.toUri().toString());
        settings.setGameWindowClassName("missing.GameWindow");
        manager.getDataCenter().setGameSettings(settings);
        try {
            var textFailure = assertThrows(IllegalStateException.class, manager::loadText);
            assertTrue(textFailure.getMessage().contains(missing.toUri().toString()));
            assertNotNull(textFailure.getCause());

            var windowFailure = assertThrows(IllegalStateException.class, manager::initGameWindow);
            assertTrue(windowFailure.getMessage().contains("missing.GameWindow"));
            assertInstanceOf(ClassNotFoundException.class, windowFailure.getCause());
        } finally {
            manager.close();
        }
    }

    @Test
    void configuredWindowUsesTheMostSpecificAvailableManagerConstructor() {
        try (var baseSubclass = new GameManager() {};
             var derivedManager = new SpecializedManager() {};
             var exactManager = new SpecializedManager()) {
            assertSame(GameManager.class, openConfiguredWindow(baseSubclass).constructorType);
            assertSame(SpecializedManager.class, openConfiguredWindow(derivedManager).constructorType);
            assertSame(SpecializedManager.class, openConfiguredWindow(exactManager).constructorType);
        }
    }

    @Test
    void reportsTheSelectedWindowConstructorFailure() {
        try (var manager = new FailingWindowManager()) {
            var failure = assertThrows(IllegalStateException.class, () -> openConfiguredWindow(manager));
            assertSame(manager.failure, failure.getCause());
            assertNull(manager.getGameWindow());
        }
    }

    @Test
    void closesStartingContentAfterAPartialAttachmentAndPreservesTheFailure() {
        try (var manager = new GameManager()) {
            openConfiguredWindow(manager);
            manager.getDataCenter().getGameSettings().setLogoClassName(FailedAttachmentComponent.class.getName());
            var tree = manager.getGameWindowComponentTree();
            tree.init();

            var failure = assertThrows(IllegalStateException.class, manager::setStartingContent);
            assertEquals("starting content attachment failed", failure.getMessage());
            assertTrue(tree.getRoot().getChildren().isEmpty());
            assertEquals(1, failure.getSuppressed().length);
            var cleanup = assertInstanceOf(IllegalArgumentException.class, failure.getSuppressed()[0]);
            assertEquals("starting content cleanup failed", cleanup.getMessage());
        }
    }

    private static ConfiguredWindow openConfiguredWindow(GameManager manager) {
        var settings = new GameSettings(null);
        settings.setGameWindowClassName(ConfiguredWindow.class.getName());
        settings.setAutoShowGameWindowAfterInit(false);
        manager.getDataCenter().setGameSettings(settings);
        manager.initGameWindow();
        return (ConfiguredWindow) manager.getGameWindow();
    }

    public static class ConfiguredWindow extends GameWindow {
        private final Class<? extends GameManager> constructorType;

        public ConfiguredWindow(GameManager manager) {
            super(manager);
            constructorType = GameManager.class;
        }

        public ConfiguredWindow(SpecializedManager manager) {
            super(manager);
            constructorType = SpecializedManager.class;
        }

        public ConfiguredWindow(FailingWindowManager manager) {
            super(manager);
            throw manager.failure;
        }

        @Override
        public void init() {
        }
    }

    public static class SpecializedManager extends GameManager {
    }

    public static class FailingWindowManager extends SpecializedManager {
        private final IllegalArgumentException failure = new IllegalArgumentException("window construction failed");
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_AUDIO_TESTS", matches = "true")
    void earlyFailurePreservesExistingOpenAlContext() {
        long device = SOFTLoopback.alcLoopbackOpenDeviceSOFT((ByteBuffer) null);
        assertNotEquals(0L, device);
        var library = ALC.getFunctionProvider();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var deviceCapabilities = ALC.createCapabilities(device);
            long context = ALC10.alcCreateContext(device, stack.ints(
                    SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT, SOFTLoopback.ALC_STEREO_SOFT,
                    SOFTLoopback.ALC_FORMAT_TYPE_SOFT, SOFTLoopback.ALC_SHORT_SOFT,
                    ALC10.ALC_FREQUENCY, 48000, 0));
            assertNotEquals(0L, context);
            try {
                assertTrue(ALC10.alcMakeContextCurrent(context));
                AL.createCapabilities(deviceCapabilities);
                var primary = new IllegalArgumentException("before audio initialization");
                var manager = new GameManager() {
                    @Override
                    protected void initGameSettings() {
                        throw primary;
                    }
                };
                assertSame(primary, assertThrows(IllegalArgumentException.class, manager::startup));
                assertSame(library, ALC.getFunctionProvider());
                assertEquals(context, ALC10.alcGetCurrentContext());
                assertEquals(AL10.AL_NO_ERROR, AL10.alGetError());
                assertTrue(manager.getScheduledExecutorService().isShutdown());
            } finally {
                if (ALC.getFunctionProvider() == library) {
                    ALC10.alcMakeContextCurrent(0L);
                    AL.setCurrentProcess(null);
                    ALC10.alcDestroyContext(context);
                }
            }
        } finally {
            if (ALC.getFunctionProvider() == library) {
                boolean closed = ALC10.alcCloseDevice(device);
                ALC.setCapabilities(null);
                assertTrue(closed);
            }
        }
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "CYAN_POTION_NATIVE_TESTS", matches = "true")
    void closesNativeWindowAfterSceneConstructionFailsAndStartsFreshManager() {
        var brokenManager = new LifecycleGame(true);
        brokenManager.logo = FailingComponent.class;
        try {
            var failure = assertThrows(IllegalStateException.class, brokenManager::startup);
            assertTrue(failure.getMessage().contains(FailingComponent.class.getName()));
            assertSame(FailingComponent.FAILURE, failure.getCause());
            assertFalse(brokenManager.isAlive());
            assertTrue(brokenManager.getScheduledExecutorService().isShutdown());
            assertEquals(0L, brokenManager.getGameWindow().getWindow());
            GLFW.glfwGetPrimaryMonitor();
            assertEquals(GLFW.GLFW_NOT_INITIALIZED, GLFW.glfwGetError(null));
        } finally {
            brokenManager.getGameWindow().close();
        }

        var freshManager = new LifecycleGame(true);
        try {
            freshManager.startup();
            assertEquals(1, freshManager.draws);
            assertEquals(0L, freshManager.getGameWindow().getWindow());
        } finally {
            freshManager.getGameWindow().close();
        }
    }

    public static class EmptyComponent extends AbstractGameWindowComponent {
        public EmptyComponent(GameWindow window) {
            super(window);
        }

        @Override
        protected void initProcessors() {
        }
    }

    public static final class FailingComponent extends EmptyComponent {
        private static final RuntimeException FAILURE = new IllegalArgumentException("scene initialization");

        public FailingComponent(GameWindow window) {
            super(window);
            assertNotEquals(0L, window.getWindow());
            assertEquals(window.getWindow(), GLFW.glfwGetCurrentContext());
            throw FAILURE;
        }
    }

    public static final class FailedAttachmentComponent extends EmptyComponent {
        public FailedAttachmentComponent(GameWindow window) {
            super(window);
        }

        @Override
        public void addToGameWindowComponentTree(GameWindowComponentTreeNode parent) {
            super.addToGameWindowComponentTree(parent);
            throw new IllegalStateException("starting content attachment failed");
        }

        @Override
        public void close() {
            super.close();
            throw new IllegalArgumentException("starting content cleanup failed");
        }
    }

    private static final class PluginLifecycleGame extends LifecycleGame {
        private static final Function<GameManager, Void> STARTUP_PLUGIN = manager -> {
            var game = (PluginLifecycleGame) manager;
            assertNull(manager.getResourceManager().getResourceLoader(Texture.class, Texture.STRING_PICTURE));
            game.startupPluginRan = true;
            if (game.registerDuringStartup) {
                manager.getCodePluginManager().putCodePlugin(rightAfterResourceManagerCreate, ignored -> null);
            }
            return null;
        };

        private final boolean registerDuringStartup;
        private boolean startupPluginRan;

        private PluginLifecycleGame(boolean registerDuringStartup) {
            super(false);
            this.registerDuringStartup = registerDuringStartup;
        }

        @Override
        protected void initGameSettings() {
            super.initGameSettings();
            var plugins = getDataCenter().getGameSettings().getCodePluginManagerSettings();
            plugins.add(Pair.of(rightAfterResourceManagerCreate,
                    "SimpleFunctionObject:" + PluginLifecycleGame.class.getName() + ":STARTUP_PLUGIN"));
            plugins.add(Pair.of(rightAfterResourceManagerCreate,
                    "SimpleFunctionObject:" + Texture.class.getName() + ":PUT_TEXTURE_LOADERS"));
        }
    }

    private static class LifecycleGame extends GameManager {
        final List<String> stages = new ArrayList<>();
        private final GameWindow window;
        private final boolean nativeWindow;
        boolean failResourceClose;
        int draws;
        Class<? extends EmptyComponent> logo = EmptyComponent.class;

        private final ResourceManager resources = new ResourceManager(this) {
            @Override
            public void init() {
                stages.add("resources init");
            }

            @Override
            public void close() {
                stages.add("resources close");
                if (failResourceClose) {
                    throw new IllegalStateException("resource cleanup");
                }
                super.close();
            }
        };

        private final SteamManager steam = new SteamManager(this) {
            @Override
            public void init() {
                stages.add("Steam init");
            }

            @Override
            public void close() {
                stages.add("Steam close");
            }
        };

        private final AudioManager audio = new AudioManager(this) {
            @Override
            public void init() {
                stages.add("audio init");
            }

            @Override
            public void closeSources() {
                stages.add("audio sources close");
            }

            @Override
            public void close() {
                stages.add("audio close");
            }
        };

        private final GamepadInputManager gamepad = new GamepadInputManager(this) {
            @Override
            public void init() {
                stages.add("gamepad init");
            }

            @Override
            public void close() {
                stages.add("gamepad close");
            }
        };

        private final SaveManager save = new SaveManager(this) {
            @Override
            public void init() {
            }
        };

        LifecycleGame(boolean nativeWindow) {
            this.nativeWindow = nativeWindow;
            window = nativeWindow ? new GameWindow(this) : new GameWindow(this) {
                @Override
                public void init() {
                    stages.add("window init");
                }

                @Override
                public void pollEvents() {
                }

                @Override
                public void update() {
                }

                @Override
                public void close() {
                    stages.add("window close");
                }
            };
        }

        @Override
        protected void initGameSettings() {
            var settings = new GameSettings(null);
            settings.setNoConsoleThread(true);
            settings.setLogicWindowWidth(320);
            settings.setLogicWindowHeight(180);
            settings.setTitleTextID("lifecycle");
            settings.setLogoClassName(logo.getName());
            settings.setAutoShowGameWindowAfterInit(nativeWindow && logo == EmptyComponent.class);
            if (nativeWindow) {
                Path assets = Path.of("resources");
                if (!Files.isDirectory(assets)) {
                    assets = Path.of("../../resources");
                }
                settings.setIconFilePath(assets.resolve("www/icon/icon.png").toUri().toString());
                settings.setShaderFolderPath(assets.resolve("shaders").toUri().toString());
            }
            getDataCenter().setGameSettings(settings);
        }

        @Override
        protected void loadText() {
            var text = new MultiLanguageStructure();
            text.putText(ENGLISH, "lifecycle", "Cyan Potion lifecycle test");
            text.setCurrentLanguage(ENGLISH);
            getDataCenter().setTextStructure(text);
        }

        @Override
        protected void draw() {
            if (nativeWindow) {
                assertTrue(window.isFramebufferDrawable());
                super.draw();
            }
            draws++;
            shutdown();
        }

        @Override
        public GameWindow getGameWindow() {
            return window;
        }

        @Override
        public ResourceManager getResourceManager() {
            return resources;
        }

        @Override
        public SteamManager getSteamManager() {
            return steam;
        }

        @Override
        public AudioManager getAudioManager() {
            return audio;
        }

        @Override
        public GamepadInputManager getGamepadInputManager() {
            return gamepad;
        }

        @Override
        public SaveManager getSaveManager() {
            return save;
        }
    }
}
