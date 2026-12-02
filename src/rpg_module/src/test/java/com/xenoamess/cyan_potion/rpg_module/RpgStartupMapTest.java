package com.xenoamess.cyan_potion.rpg_module;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.memory.AbstractResource;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.base.visual.AbstractPictureInterface;
import com.xenoamess.cyan_potion.base.visual.Picture;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.HorizontalRectangle;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import com.xenoamess.cyan_potion.rpg_module.event_unit_program_language_grammar.GrammarMap;
import com.xenoamess.cyan_potion.rpg_module.game_map.GameMap;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameSystemJson;
import com.xenoamess.cyan_potion.rpg_module.render.TextureUtils;
import com.xenoamess.cyan_potion.rpg_module.render.WalkingAnimation4Dirs;
import com.xenoamess.cyan_potion.rpg_module.render.WalkingAnimation4DirsResource;
import com.xenoamess.cyan_potion.rpg_module.units.Unit;
import com.xenoamess.cyan_potion.rpg_module.world.World;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4fc;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_RIGHT;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_UP;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;

class RpgStartupMapTest {
    @TempDir
    Path root;

    @Test
    void systemLoadingReportsTheActualResourceAndParserFailure() throws Exception {
        Path system = root.resolve("System.json");
        assertInvalidSystem(system);
        for (String content : List.of("[", "null", "{} []")) {
            Files.writeString(system, content);
            assertInvalidSystem(system);
        }
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        GameSystemJson builtIn = read(resources.resolve("www/data/System.json"));
        assertEquals(1, builtIn.startMapId);
        assertEquals(17, builtIn.startX);
        assertEquals(13, builtIn.startY);
    }

    @Test
    void missingStartupMapDoesNotRegisterRuntimeVariables() throws Exception {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("MapInfos.json"), "[null]");
        Files.writeString(data.resolve("Tilesets.json"), "[null]");
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            for (int mapId : new int[]{0, 2, -1}) {
                writeStart(data, mapId, -1, -1);
                var failure = assertThrows(IllegalStateException.class, () -> new World(new GameWindow(manager)));
                assertTrue(failure.getMessage().contains("System.json"));
                assertTrue(failure.getMessage().contains("missing startMapId " + mapId));
            }
            manager.getRuntimeManager().save();
            assertTrue(manager.getSaveManager().getCurrentSaveFileObject().load().isEmpty());
        }
    }

    @Test
    void rejectsStartingTilesOutsideTheSelectedMapBeforeRegisteringRuntimeVariables() throws IOException {
        Path data = writeTwoMaps();
        try (GameManager manager = new GameManager()) {
            GameSettings settings = configureSettingsAndSaves(manager);
            GameWindow window = new GameWindow(manager);
            for (int[] tile : new int[][]{{3, 0}, {0, 4}, {-1, 0}, {0, -1}}) {
                assertOutsideMap(data, window, tile[0], tile[1]);
            }

            settings.getViews().put(World.STRING_SCALE, "invalid");
            assertOutsideMap(data, window, 3, 0);
            settings.getViews().remove(World.STRING_SCALE);
            manager.getRuntimeManager().save();
            assertTrue(manager.getSaveManager().getCurrentSaveFileObject().load().isEmpty());

            writeStart(data, 2, 2, 3);
            World world = new World(window);
            assertEquals(2, world.getGameMap().getID());
            assertNotNull(world.getTile(2, 3));
            assertEquals(64, world.getPlayer().getCenterPosX());
            assertEquals(96, world.getPlayer().getCenterPosY());
            assertEquals(64, world.getCamera().getPosX());
            assertEquals(96, world.getCamera().getPosY());
            manager.getRuntimeManager().save();
            assertEquals(1, manager.getSaveManager().getCurrentSaveFileObject().load().size());
        }
    }

    @Test
    void rejectsDuplicateMapIdsBeforeOpeningMapsAndCanRetryWithSparseIds() throws IOException {
        Path data = writeTwoMaps();
        Path mapIndex = writeDuplicateMapIndex(data);
        writeStart(data, 1, 0, 0);
        var rows = GameMap.getGameMapInfoJsons(DataCenter.getObjectMapper(),
                ResourceManager.resolveFile(mapIndex.toUri().toString()));
        assertEquals("Original", rows.get(1).getName());
        assertNull(rows.get(2));
        assertEquals("Duplicate", rows.get(3).getName());

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            GameWindow window = new GameWindow(manager);
            assertDuplicateMapId(window);

            Path firstMap = data.resolve("Map001.json");
            Files.writeString(firstMap, "[");
            assertDuplicateMapId(window);
            manager.getRuntimeManager().save();
            assertTrue(manager.getSaveManager().getCurrentSaveFileObject().load().isEmpty());

            writeMap(firstMap, 2, 5);
            writeMap(data.resolve("Map003.json"), 3, 4);
            Files.writeString(mapIndex, """
                    [null,{"id":3,"name":"Third"},null,{"id":1,"name":"Original"}]
                    """);
            writeStart(data, 3, 2, 3);
            World world = new World(window);
            var maps = world.getRpgModuleDataCenter().getGameMaps();
            assertEquals(4, maps.size());
            assertNull(maps.get(0));
            assertEquals("Original", maps.get(1).getGameMapInfoJson().getName());
            assertNull(maps.get(2));
            assertSame(maps.get(3), world.getGameMap());
            assertEquals("Third", world.getGameMap().getGameMapInfoJson().getName());
            assertNotNull(world.getTile(2, 3));
            manager.getRuntimeManager().save();
            assertEquals(1, manager.getSaveManager().getCurrentSaveFileObject().load().size());
        }
    }

    @Test
    void rejectsMissingTilesetsForNonstartingMapsAndCanRetryWithASparseTileset() throws IOException {
        Path data = writeTwoMaps();
        writeSparseTilesets(data);
        writeStart(data, 1, 0, 0);
        Path secondMapFile = data.resolve("Map002.json");

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            GameWindow window = new GameWindow(manager);
            for (int missingId : new int[]{2, 4, -1, 0}) {
                writeMap(secondMapFile, 3, 4, missingId);
                var failure = assertThrows(IllegalStateException.class, () -> new World(window));
                String message = failure.getMessage();
                assertTrue(message.contains(secondMapFile.toUri().toString()));
                assertTrue(message.contains("tilesetId " + missingId));
                assertTrue(message.contains("Tilesets.json"));
            }
            manager.getRuntimeManager().save();
            assertTrue(manager.getSaveManager().getCurrentSaveFileObject().load().isEmpty());

            writeMap(secondMapFile, 3, 4, 3);
            World world = new World(window);
            var dataCenter = world.getRpgModuleDataCenter();
            var secondMap = dataCenter.getGameMaps().get(2);
            assertNull(dataCenter.getGameTilesets().get(2));
            assertSame(dataCenter.getGameTilesets().get(3), secondMap.getGameTileset());
            world.loadGameMap(secondMap);
            assertSame(secondMap, world.getGameMap());
            assertNotNull(world.getTile(0, 0));
            manager.getRuntimeManager().save();
            assertEquals(1, manager.getSaveManager().getCurrentSaveFileObject().load().size());
        }
    }

    @Test
    void rejectsDuplicateTilesetIdsBeforeOpeningSheetsAndCanRetry() throws IOException {
        copyBuiltInMapAssets();
        Path tilesets = root.resolve("www/data/Tilesets.json");
        String ground = """
                {"id":1,"tilesetNames":["","","","","rpd_tileset_A5","rpd_tileset_B","","",""]}
                """;
        String empty = """
                {"id":%d,"tilesetNames":["","","","","","","","",""]}
                """;
        String duplicate = "[null," + ground + ",null," + empty.formatted(1) + "]";
        Files.writeString(tilesets, duplicate);
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            GameWindow window = new GameWindow(manager);
            assertDuplicateTilesetId(window, tilesets);

            Files.writeString(tilesets, duplicate.replace("rpd_tileset_A5", "missing-atlas"));
            assertDuplicateTilesetId(window, tilesets);
            manager.getRuntimeManager().save();
            assertTrue(manager.getSaveManager().getCurrentSaveFileObject().load().isEmpty());

            Files.writeString(tilesets, "[null," + empty.formatted(3) + ",null," + ground + "]");
            World world = new World(window);
            var loadedTilesets = world.getRpgModuleDataCenter().getGameTilesets();
            assertSame(loadedTilesets.get(1), world.getGameMap().getGameTileset());
            assertNull(loadedTilesets.get(2));
            assertEquals(3, loadedTilesets.get(3).getGameTilesetJson().getId());
            var expectedTexture = loadedTilesets.get(1).getGameTilesetTextureByID(1603);
            assertNotNull(expectedTexture);
            assertSame(expectedTexture, world.getTile(0, 0).getBindables().get(0));
            manager.getRuntimeManager().save();
            assertEquals(1, manager.getSaveManager().getCurrentSaveFileObject().load().size());
        }
    }

    @Test
    void reportsMissingTextureBeforeOpeningTheNextAtlas() throws IOException {
        copyBuiltInMapAssets();
        Path tilesets = root.resolve("www/data/Tilesets.json");
        var mapper = DataCenter.getObjectMapper();
        var table = mapper.readTree(Files.readString(tilesets));
        ((ArrayNode) table.at("/1/tilesetNames")).set(6, mapper.getNodeFactory().textNode("unavailable-c"));
        Files.writeString(tilesets, mapper.writeValueAsString(table));

        var missingTextureRequests = new AtomicInteger();
        try (GameManager manager = new GameManager() {
            private final ResourceManager resources = new ResourceManager(this) {
                @Override
                public <T extends AbstractResource> T fetchResource(Class<T> resourceClass, String type,
                                                                    String file, String... values) {
                    if (TextureUtils.STRING_B.equals(type)) {
                        missingTextureRequests.incrementAndGet();
                        return null;
                    }
                    return super.fetchResource(resourceClass, type, file, values);
                }
            };

            @Override
            public ResourceManager getResourceManager() {
                return resources;
            }
        }) {
            configureSettingsAndSaves(manager);
            var window = new GameWindow(manager);
            assertThrows(NullPointerException.class, () -> new World(window));
            assertTrue(missingTextureRequests.get() > 0);
        }
    }

    @Test
    void sharesAtlasesWithoutMergingTilesetSlotsOrLaterLoads() throws IOException {
        copyBuiltInMapAssets();
        Path a2Atlas = root.resolve("www/img/tilesets/shared-a2.png");
        var completeA2 = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
        assertTrue(ImageIO.write(completeA2, "png", a2Atlas.toFile()));
        Path tilesets = root.resolve("www/data/Tilesets.json");
        var mapper = DataCenter.getObjectMapper();
        var table = (ArrayNode) mapper.readTree(Files.readString(tilesets));
        var stockEntry = (ObjectNode) table.get(1);
        ((ArrayNode) stockEntry.get("tilesetNames")).set(1, mapper.getNodeFactory().textNode("shared-a2"));
        var alternateEntry = stockEntry.deepCopy().put("id", 2);
        var alternateNames = (ArrayNode) alternateEntry.get("tilesetNames");
        alternateNames.set(6, alternateNames.get(5));
        table.set(2, alternateEntry);
        Files.writeString(tilesets, mapper.writeValueAsString(table));

        var a2Lookups = new AtomicInteger();
        try (GameManager manager = new GameManager() {
            private final ResourceManager resources = new ResourceManager(this) {
                @Override
                public <T extends AbstractResource> T fetchResource(Class<T> resourceClass, String type,
                                                                    String file, String... values) {
                    if (TextureUtils.STRING_A2.equals(type)) a2Lookups.incrementAndGet();
                    return super.fetchResource(resourceClass, type, file, values);
                }
            };

            @Override
            public ResourceManager getResourceManager() {
                return resources;
            }
        }) {
            configureSettingsAndSaves(manager);
            GameWindow window = new GameWindow(manager);
            World world = new World(window);
            var stock = world.getGameMap().getGameTileset();
            var alternate = world.getRpgModuleDataCenter().getGameTileset(2);
            assertNotSame(stock.getIdTextureMap(), alternate.getIdTextureMap());
            assertEquals(1920, stock.getIdTextureMap().size());
            assertEquals(1536, a2Lookups.get());
            for (var entry : stock.getIdTextureMap().entrySet()) {
                assertSame(entry.getValue(), alternate.getGameTilesetTextureByID(entry.getKey()));
            }
            Texture b = alternate.getGameTilesetTextureByID(0);
            Texture c = alternate.getGameTilesetTextureByID(256);
            assertNotSame(b, c);
            assertEquals("B", b.getResourceInfo().getType());
            assertEquals("C", c.getResourceInfo().getType());
            assertArrayEquals(new String[]{"0", "0"}, alternate.getGameTilesetTextureByID(2816)
                    .getResourceInfo().getValues());
            assertArrayEquals(new String[]{"31", "47"}, alternate.getGameTilesetTextureByID(4351)
                    .getResourceInfo().getValues());

            var shortA2 = new BufferedImage(64, 47, BufferedImage.TYPE_INT_ARGB);
            assertTrue(ImageIO.write(shortA2, "png", a2Atlas.toFile()));
            var invalid = assertThrows(IllegalArgumentException.class, () -> new World(window));
            assertTrue(invalid.getMessage().contains(a2Atlas.toUri().toString()));
            assertEquals(1536, a2Lookups.get());

            Files.delete(root.resolve("www/img/tilesets/rpd_tileset_B.png"));
            var error = assertThrows(IllegalStateException.class, () -> new World(window));
            assertTrue(error.getMessage().contains("rpd_tileset_B.png"));
        }
    }

    @Test
    void loadsTheBuiltInMapWithOmittedAndNullAtlasSlots() throws IOException {
        copyBuiltInMapAssets();
        assertAll(
                () -> assertBuiltInMapWithTilesetNames("""
                        ["", "", "", "", "rpd_tileset_A5", "rpd_tileset_B"]
                        """),
                () -> assertBuiltInMapWithTilesetNames("""
                        ["", null, "", "", "rpd_tileset_A5", "rpd_tileset_B", null, "", ""]
                        """));
    }

    private void assertBuiltInMapWithTilesetNames(String names) throws IOException {
        Files.writeString(root.resolve("www/data/Tilesets.json"), """
                [null,{"id":1,"tilesetNames":%s},{"id":2}]
                """.formatted(names));
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            World world = new World(new GameWindow(manager));
            var tileset = world.getGameMap().getGameTileset();
            var terrain = tileset.getGameTilesetTextureByID(1603);
            assertNotNull(terrain);
            assertSame(terrain, world.getTile(0, 0).getBindables().get(0));
            assertNotNull(tileset.getGameTilesetTextureByID(1));
            assertTrue(world.getRpgModuleDataCenter().getGameTileset(2).getIdTextureMap().isEmpty());
        }
    }

    @Test
    void reloadsARepeatedMapEventInstanceOnlyOncePerFrame() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            var window = new GameWindow(manager) {
                private Bindable eventImage;
                private int eventDraws;

                @Override
                public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                       float width, float height, Model model, Vector4fc colorScale,
                                                       float rotateRadius) {
                    if (bindable == eventImage) {
                        eventDraws++;
                    }
                }
            };
            window.setLogicWindowSize(640, 480);
            World world = new World(window);
            GameMap map = world.getGameMap();
            var event = map.getEventUnits().get(0);
            assertEquals("EV001", event.getEventUnitJson().name);
            window.eventImage = assertInstanceOf(Texture.class,
                    assertInstanceOf(Picture.class, event.getPicture()).getBindable());
            map.getEventUnits().add(event);
            manager.setTimeToLastUpdate(0.02);
            event.setMovement(1, 0);

            for (int reload = 0; reload < 2; reload++) {
                world.loadGameMap(map);
                assertEquals(List.of(world.getPlayer(), event), world.getDynamicEntityList());
                assertEquals(2, map.getEventUnits().size());
                assertTrue(event.getShape().isRegistered());
                float before = event.getCenterPosX();
                world.update();
                assertEquals(before + 1, event.getCenterPosX());
                window.eventDraws = 0;
                world.draw();
                assertEquals(1, window.eventDraws);
            }

            var distinctEvent = new EventUnit(world, event.getEventUnitJson(), map.getGameTileset());
            map.getEventUnits().add(distinctEvent);
            world.loadGameMap(map);
            assertEquals(List.of(world.getPlayer(), event, distinctEvent), world.getDynamicEntityList());
            assertTrue(distinctEvent.getShape().isRegistered());
        }
    }

    @Test
    void publicMapSetterReplacesEventsAndAppliesOwnershipChecks() throws IOException {
        copyBuiltInMapAssets();
        Path data = root.resolve("www/data");
        var mapper = DataCenter.getObjectMapper();
        var secondMapData = (ObjectNode) mapper.readTree(Files.readString(data.resolve("Map001.json")));
        var secondEventData = (ObjectNode) secondMapData.get("events").get(1);
        secondEventData.put("name", "EV002");
        secondEventData.put("x", 20);
        secondEventData.put("y", 13);
        Files.writeString(data.resolve("Map002.json"), mapper.writeValueAsString(secondMapData));
        Files.writeString(data.resolve("MapInfos.json"), "[null,{\"id\":1},{\"id\":2}]");

        try (var manager = new GameManager(); var foreignManager = new GameManager()) {
            configureSettingsAndSaves(manager);
            var foreignSettings = new GameSettings(null);
            foreignSettings.setDefaultResourcesFolderPath(root.toUri().toString());
            foreignManager.getDataCenter().setGameSettings(foreignSettings);
            World world = new World(new GameWindow(manager));
            World foreign = new World(new GameWindow(foreignManager));
            var formerEvent = world.getGameMap().getEventUnits().get(0);
            GameMap destination = world.getRpgModuleDataCenter().getGameMaps().get(2);
            var arrivingEvent = destination.getEventUnits().get(0);
            var player = world.getPlayer();
            assertFalse(player.canMove(-128, -64));
            assertTrue(player.canMove(96, 0));

            world.setGameMap(destination);

            assertSame(destination, world.getGameMap());
            assertFalse(formerEvent.getShape().isRegistered());
            assertTrue(arrivingEvent.getShape().isRegistered());
            assertEquals(List.of(player, arrivingEvent), world.getDynamicEntityList());
            assertTrue(player.canMove(-128, -64));
            assertFalse(player.canMove(96, 0));

            world.setGameMap(destination);
            assertThrows(IllegalArgumentException.class, () -> world.setGameMap(foreign.getGameMap()));
            assertThrows(NullPointerException.class, () -> world.setGameMap(null));
            assertSame(destination, world.getGameMap());
            assertTrue(arrivingEvent.getShape().isRegistered());
            assertEquals(List.of(player, arrivingEvent), world.getDynamicEntityList());
        }
    }

    @Test
    void restoresTheCollisionShapeOfAnActiveEventImmediately() throws IOException {
        copyBuiltInMapAssets();
        Path data = root.resolve("www/data");
        Files.copy(data.resolve("Map001.json"), data.resolve("Map002.json"));
        Files.writeString(data.resolve("MapInfos.json"), "[null,{\"id\":1},{\"id\":2}]");
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            World world = new World(new GameWindow(manager));
            var event = world.getGameMap().getEventUnits().get(0);
            assertEquals("EV001", event.getEventUnitJson().name);
            var original = event.getShape();
            var player = world.getPlayer();
            assertTrue(original.isRegistered());
            assertFalse(player.canMove(-128, -64));

            event.setShape(null);
            assertFalse(original.isRegistered());
            assertTrue(player.canMove(-128, -64));

            var invalid = new HorizontalRectangle(null, new Vector3f(original.getCenterPos()),
                    new Vector3f(400_000, 400_000, 0));
            assertThrows(IllegalArgumentException.class, () -> event.setShape(invalid));
            assertNull(event.getShape());
            assertNull(invalid.getEntity());
            assertFalse(invalid.isRegistered());
            assertTrue(player.canMove(-128, -64));

            event.setShape(original);
            assertSame(original, event.getShape());
            assertTrue(original.isRegistered());
            assertFalse(player.canMove(-128, -64));
            assertFalse(player.tryMove(-128, -64));

            GameMap second = world.getRpgModuleDataCenter().getGameMaps().get(2);
            var inactiveEvent = second.getEventUnits().get(0);
            var inactiveShape = inactiveEvent.getShape();
            inactiveEvent.setShape(null);
            inactiveEvent.setShape(inactiveShape);
            assertFalse(inactiveShape.isRegistered());

            world.loadGameMap(second);
            assertFalse(original.isRegistered());
            assertTrue(inactiveShape.isRegistered());
            assertFalse(player.canMove(-128, -64));
        }
    }

    @Test
    void switchesMapsDuringAnEventUpdate() throws IOException {
        assertMapLoadDuringEventUpdate(2);
    }

    @Test
    void reloadsTheCurrentMapDuringAnEventUpdate() throws IOException {
        assertMapLoadDuringEventUpdate(1);
    }

    private void assertMapLoadDuringEventUpdate(int destinationId) throws IOException {
        copyBuiltInMapAssets();
        Path data = root.resolve("www/data");
        Files.copy(data.resolve("Map001.json"), data.resolve("Map002.json"));
        Files.writeString(data.resolve("MapInfos.json"), "[null,{\"id\":1},{\"id\":2}]");
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }) {
            configureSettingsAndSaves(manager);
            GameWindow window = manager.getGameWindow();
            window.setLogicWindowSize(640, 480);
            World world = new World(window);
            GameMap sourceMap = world.getGameMap();
            GameMap destination = world.getRpgModuleDataCenter().getGameMaps().get(destinationId);
            EventUnit original = sourceMap.getEventUnits().get(0);
            EventUnit transfer = new EventUnit(world, original.getEventUnitJson(), sourceMap.getGameTileset()) {
                private boolean pending = true;

                @Override
                public void update() {
                    if (pending) {
                        pending = false;
                        world.loadGameMap(destination);
                    }
                }
            };
            original.setShape(null);
            original.setMovement(0, 2);
            sourceMap.getEventUnits().add(0, transfer);
            world.loadGameMap(sourceMap);

            var laterUnit = new Unit(world, 0, 0, 32, 32, Unit.DEFAULT_UNIT_LAYER, null) {
                private int updates;

                @Override
                public void update() {
                    updates++;
                }
            };
            world.getDynamicEntityList().add(laterUnit);
            boolean reloading = destination == sourceMap;
            EventUnit arriving = reloading ? original : destination.getEventUnits().get(0);
            arriving.setMovement(0, 2);
            float startY = arriving.getCenterPosY();
            float originalY = original.getCenterPosY();

            manager.getGameWindowComponentTree().init();
            manager.getGameWindowComponentTree().getRoot().newNode(world);
            manager.setTimeToLastUpdate(0.02);
            manager.getGameWindowComponentTree().update();

            assertSame(destination, world.getGameMap());
            assertEquals(reloading, transfer.getShape().isRegistered());
            if (!reloading) {
                assertTrue(arriving.getShape().isRegistered());
            }
            assertEquals(0, laterUnit.updates);
            assertEquals(startY, arriving.getCenterPosY());
            assertEquals(originalY, original.getCenterPosY());

            manager.getGameWindowComponentTree().update();

            assertEquals(1, laterUnit.updates);
            assertEquals(startY + 2, arriving.getCenterPosY());
        }
    }

    @Test
    void drawsTheBuiltInMapEdgesImmediatelyAfterEnlargingTheWindow() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager).getViews().put(World.STRING_SCALE, "2");
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            var window = new GameWindow(manager) {
                private float left = Float.POSITIVE_INFINITY;
                private float top = Float.POSITIVE_INFINITY;

                @Override
                public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                       float width, float height, Model model, Vector4fc colorScale,
                                                       float rotateRadius) {
                    if (bindable instanceof Texture texture
                            && TextureUtils.STRING_A5.equals(texture.getResourceInfo().getType())) {
                        left = Math.min(left, centerPosX - width / 2);
                        top = Math.min(top, centerPosY - height / 2);
                    }
                }
            };
            window.setLogicWindowSize(320, 240);
            World world = new World(window);
            var player = world.getPlayer();
            assertTrue(player.tryMove(-player.getCenterPosX(), 0));
            assertTrue(player.tryMove(0, -player.getCenterPosY()));
            manager.setTimeToLastUpdate(0.5);
            world.update();
            world.draw();
            assertAll(
                    () -> assertEquals(64, world.getCamera().getPosX()),
                    () -> assertEquals(44, world.getCamera().getPosY()),
                    () -> assertEquals(0, window.left),
                    () -> assertEquals(0, window.top));

            window.setLogicWindowSize(640, 480);
            window.left = Float.POSITIVE_INFINITY;
            window.top = Float.POSITIVE_INFINITY;
            world.draw();

            assertAll(
                    () -> assertEquals(144, world.getCamera().getPosX()),
                    () -> assertEquals(104, world.getCamera().getPosY()),
                    () -> assertEquals(0, window.left),
                    () -> assertEquals(0, window.top),
                    () -> assertEquals(0, player.getCenterPosX()),
                    () -> assertEquals(0, player.getCenterPosY()));
        }
    }

    @Test
    void drawsTheSmallerMapImmediatelyAfterSwitching() throws IOException {
        copyBuiltInMapAssets();
        Path data = root.resolve("www/data");
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"},{"id":2,"name":"Small room"}]
                """);
        Files.writeString(data.resolve("Map002.json"), """
                {"width":2,"height":2,"tilesetId":1,"data":[1536,0,0,0],"events":[null]}
                """);

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager).getViews().put(World.STRING_SCALE, "2");
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            var drawn = new ArrayList<Bindable>();
            GameWindow window = new GameWindow(manager) {
                @Override
                public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                       float width, float height, Model model, Vector4fc colorScale,
                                                       float rotateRadius) {
                    drawn.add(bindable);
                }
            };
            window.setLogicWindowSize(320, 240);
            World world = new World(window);
            assertEquals(544, world.getCamera().getPosX());
            assertEquals(416, world.getCamera().getPosY());

            world.loadGameMap(world.getRpgModuleDataCenter().getGameMaps().get(2));
            float cameraX = world.getCamera().getPosX();
            float cameraY = world.getCamera().getPosY();
            Bindable tile = world.getTile(0, 0).getBindables().get(0);
            assertNotNull(tile);
            world.draw();

            assertAll(
                    () -> assertEquals(1, drawn.stream().filter(bindable -> bindable == tile).count()),
                    () -> assertEquals(16, cameraX),
                    () -> assertEquals(16, cameraY),
                    () -> assertEquals(544, world.getPlayer().getCenterPosX()),
                    () -> assertEquals(416, world.getPlayer().getCenterPosY()));
        }
    }

    @Test
    void keepsTheFiniteAxisBoundedOnSingleAxisLoopMaps() throws IOException {
        copyBuiltInMapAssets();
        Path mapFile = root.resolve("www/data/Map001.json");
        var mapper = DataCenter.getObjectMapper();
        var mapData = (ObjectNode) mapper.readTree(Files.readString(mapFile));
        for (int scrollType : new int[]{1, 2, 3}) {
            Files.writeString(mapFile, mapper.writeValueAsString(mapData.put("scrollType", scrollType)));
            try (GameManager manager = new GameManager() {
                private final GameWindow window = new GameWindow(this);

                @Override
                public GameWindow getGameWindow() {
                    return window;
                }
            }) {
                configureSettingsAndSaves(manager);
                GameWindow window = manager.getGameWindow();
                window.setLogicWindowSize(640, 480);
                World world = new World(window);
                var player = world.getPlayer();
                boolean loopsX = scrollType != 1;
                boolean loopsY = scrollType != 2;
                assertTrue(player.tryMove(-player.getCenterPosX(), 0));
                assertTrue(player.tryMove(0, -player.getCenterPosY()));
                assertEquals(loopsX, player.canMove(-1, 0));
                assertEquals(loopsY, player.canMove(0, -1));
                assertEquals(loopsX, player.tryMove(-1, 0));
                if (loopsX) {
                    assertTrue(player.tryMove(1, 0));
                }
                assertEquals(loopsY, player.tryMove(0, -1));
                if (loopsY) {
                    assertTrue(player.tryMove(0, 1));
                }

                manager.getGameWindowComponentTree().init();
                manager.getGameWindowComponentTree().getRoot().newNode(world);
                manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_LEFT), new Key(Keymap.XENOAMESS_KEY_LEFT));
                manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_UP), new Key(Keymap.XENOAMESS_KEY_UP));
                manager.setTimeToLastUpdate(0.02);
                int key = scrollType == 2 ? GLFW_KEY_UP : GLFW_KEY_LEFT;
                new KeyboardEvent(0, key, 0, GLFW_PRESS, 0).apply(manager);
                manager.getGameWindowComponentTree().update();
                new KeyboardEvent(0, key, 0, GLFW_RELEASE, 0).apply(manager);
                assertEquals(scrollType == 3 ? -2 : 0, player.getCenterPosX());
                assertEquals(0, player.getCenterPosY());
                assertEquals(player.getCenterPosX(), player.getShape().getCenterPosX());
                assertEquals(player.getCenterPosY(), player.getShape().getCenterPosY());

                float lastX = (world.getGameMap().getWidth() - 1) * RpgModuleDataCenter.TILE_SIZE;
                float lastY = (world.getGameMap().getHeight() - 1) * RpgModuleDataCenter.TILE_SIZE;
                assertTrue(player.tryMove(lastX - player.getCenterPosX(), 0));
                assertTrue(player.tryMove(0, lastY - player.getCenterPosY()));
                assertEquals(loopsX, player.canMove(1, 0));
                assertEquals(loopsY, player.canMove(0, 1));
            }
        }
    }

    @Test
    void rejectsMovesBeyondTheNonloopingMapAndAllowsRecoveryAfterSwitching() throws IOException {
        copyBuiltInMapAssets();
        Path data = root.resolve("www/data");
        Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Field"},{"id":2,"name":"Small room"},{"id":3,"name":"Looping room"}]
                """);
        writeMap(data.resolve("Map002.json"), 2, 2);
        Files.writeString(data.resolve("Map003.json"), """
                {"width":2,"height":2,"tilesetId":1,"scrollType":2,"data":[0,0,0,0]}
                """);
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }) {
            configureSettingsAndSaves(manager);
            manager.getGameWindow().setLogicWindowSize(320, 240);
            var componentTree = manager.getGameWindowComponentTree();
            componentTree.init();
            World world = new World(manager.getGameWindow());
            componentTree.getRoot().newNode(world);
            var player = world.getPlayer();
            assertTrue(player.tryMove(-player.getCenterPosX(), 0));
            assertEquals(0, player.getCenterPosX());
            boolean canCrossLeft = player.canMove(-1, 0);
            boolean canCrossRight = player.canMove(3169, 0);
            boolean canCrossTop = player.canMove(0, -417);
            boolean canCrossBottom = player.canMove(0, 2753);

            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_LEFT), new Key(Keymap.XENOAMESS_KEY_LEFT));
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_RIGHT), new Key(Keymap.XENOAMESS_KEY_RIGHT));
            manager.setTimeToLastUpdate(0.02);
            new KeyboardEvent(0, GLFW_KEY_LEFT, 0, GLFW_PRESS, 0).apply(manager);
            componentTree.update();
            float positionAfterLeft = player.getCenterPosX();
            boolean crossedDirectly = player.tryMove(-1, 0);
            float shapeAfterDirectMove = player.getShape().getCenterPosX();

            new KeyboardEvent(0, GLFW_KEY_LEFT, 0, GLFW_RELEASE, 0).apply(manager);
            new KeyboardEvent(0, GLFW_KEY_RIGHT, 0, GLFW_PRESS, 0).apply(manager);
            componentTree.update();
            assertAll(
                    () -> assertFalse(canCrossLeft),
                    () -> assertFalse(canCrossRight),
                    () -> assertFalse(canCrossTop),
                    () -> assertFalse(canCrossBottom),
                    () -> assertEquals(0, positionAfterLeft),
                    () -> assertFalse(crossedDirectly),
                    () -> assertEquals(0, shapeAfterDirectMove),
                    () -> assertEquals(2, player.getCenterPosX()));

            world.loadGameMap(world.getRpgModuleDataCenter().getGameMaps().get(2));
            assertEquals(416, player.getCenterPosY());
            assertFalse(player.canMove(0, 1));
            assertTrue(player.tryMove(0, -1));
            assertEquals(415, player.getCenterPosY());
            assertTrue(player.tryMove(0, 32 - 415));
            assertFalse(player.tryMove(0, 1));

            world.loadGameMap(world.getRpgModuleDataCenter().getGameMaps().get(3));
            assertTrue(player.tryMove(-3, 0));
            assertEquals(-1, player.getCenterPosX());
        }
    }

    @Test
    void requiresTheNamedA2FileBeforeRegisteringItsVariants() throws IOException {
        copyBuiltInMapAssets();
        var mapper = DataCenter.getObjectMapper();
        Path mapFile = root.resolve("www/data/Map001.json");
        var map = mapper.readTree(mapFile.toFile());
        ((ArrayNode) map.path("data")).set(0, mapper.getNodeFactory().numberNode(2816));
        mapper.writeValue(mapFile.toFile(), map);

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            World world = new World(new GameWindow(manager));
            assertNull(world.getTile(0, 0).getBindables().get(0));
            assertNotNull(world.getTile(1, 0).getBindables().get(0));
        }

        Path tilesetFile = root.resolve("www/data/Tilesets.json");
        var tilesets = mapper.readTree(tilesetFile.toFile());
        ((ArrayNode) tilesets.at("/1/tilesetNames")).set(1, mapper.getNodeFactory().textNode("startup-a2"));
        mapper.writeValue(tilesetFile.toFile(), tilesets);
        Path atlas = root.resolve("www/img/tilesets/startup-a2.png");

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            GameWindow window = new GameWindow(manager);
            var failure = assertThrows(IllegalStateException.class, () -> new World(window));
            assertTrue(failure.getMessage().contains("RPG A2 tile atlas"));
            assertTrue(failure.getMessage().contains(atlas.toUri().toString()));
            assertInstanceOf(FileNotFoundException.class, failure.getCause());
            var resources = manager.getResourceManager();
            var descriptors = resources.getDefaultResourcesURIMap().get(Texture.class);
            assertTrue(descriptors == null || descriptors.keySet().stream()
                    .noneMatch(info -> TextureUtils.STRING_A2.equals(info.getType())));

            var tooShort = new BufferedImage(64, 47, BufferedImage.TYPE_INT_ARGB);
            assertTrue(ImageIO.write(tooShort, "png", atlas.toFile()));
            assertAll(
                    () -> {
                        var invalid = assertThrows(IllegalArgumentException.class, () -> new World(window));
                        assertTrue(invalid.getMessage().contains(atlas.toUri().toString()));
                        assertTrue(invalid.getMessage().contains("64 × 47"));
                    },
                    () -> assertTrue(resources.getDefaultResourcesURIMap().get(Texture.class).keySet().stream()
                            .noneMatch(info -> TextureUtils.STRING_A2.equals(info.getType()))));

            var image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_ARGB);
            assertTrue(ImageIO.write(image, "png", atlas.toFile()));
            World world = new World(window);
            var tileset = world.getGameMap().getGameTileset();
            Texture firstVariant = tileset.getGameTilesetTextureByID(2816);
            Texture lastVariant = tileset.getGameTilesetTextureByID(4351);
            assertSame(firstVariant, world.getTile(0, 0).getBindables().get(0));
            assertArrayEquals(new String[]{"0", "0"}, firstVariant.getResourceInfo().getValues());
            assertArrayEquals(new String[]{"31", "47"}, lastVariant.getResourceInfo().getValues());
            assertTextureFile(atlas, firstVariant);
            assertEquals(1536, tileset.getIdTextureMap().values().stream()
                    .filter(texture -> TextureUtils.STRING_A2.equals(texture.getResourceInfo().getType())).count());
            assertTrue(resources.getInMemoryResources().isEmpty());
        }
    }

    @Test
    void resolvesLiteralPercentNamesForMapCharacterAndTilesetImages() throws IOException {
        copyBuiltInMapAssets();
        String characterName = "r2c_male_test% night";
        Path characters = root.resolve("www/img/characters");
        Path character = Files.copy(characters.resolve("r2c_male_test.png"), characters.resolve(characterName + ".png"));
        String atlasName = "rpd_tileset_A5%23night";
        Path atlases = root.resolve("www/img/tilesets");
        Path atlas = Files.copy(atlases.resolve("rpd_tileset_A5.png"), atlases.resolve(atlasName + ".png"));
        Files.copy(atlas, atlases.resolve("rpd_tileset_A5#night.png"));

        var mapper = DataCenter.getObjectMapper();
        Path mapFile = root.resolve("www/data/Map001.json");
        var map = mapper.readTree(mapFile.toFile());
        var image = (ObjectNode) map.at("/events/1/pages/0/image");
        image.put("characterName", characterName);
        mapper.writeValue(mapFile.toFile(), map);
        Path tilesetFile = root.resolve("www/data/Tilesets.json");
        var tilesets = mapper.readTree(tilesetFile.toFile());
        var names = (ArrayNode) tilesets.at("/1/tilesetNames");
        names.set(4, mapper.getNodeFactory().textNode(atlasName));
        mapper.writeValue(tilesetFile.toFile(), tilesets);

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            World world = new World(new GameWindow(manager));
            Texture terrain = assertInstanceOf(Texture.class, world.getTile(0, 0).getBindables().get(0));
            Picture eventPicture = assertInstanceOf(Picture.class, world.getGameMap().getEventUnits().get(0).getPicture());
            Texture sprite = assertInstanceOf(Texture.class, eventPicture.getBindable());
            assertAll(() -> assertTextureFile(atlas, terrain), () -> assertTextureFile(character, sprite));
        }
    }

    private static void assertTextureFile(Path expected, Texture texture) throws IOException {
        var actual = texture.getResourceInfo().getFileObject();
        assertNotNull(actual, expected.toString());
        assertTrue(actual.exists());
        assertEquals(ResourceManager.resolveFile(expected.toUri().toString()).getName(), actual.getName());
    }

    @Test
    void resolvesCommentAndGoldCommandsFromTheLoadedEventPage() throws IOException {
        copyBuiltInMapAssets();
        Path mapFile = root.resolve("www/data/Map001.json");
        var mapper = DataCenter.getObjectMapper();
        var mapJson = mapper.readTree(mapFile.toFile());
        var page = (ObjectNode) mapJson.at("/events/1/pages/0");
        page.set("list", mapper.readTree("""
                [{"code":108,"indent":0,"parameters":["Shop event"]},
                 {"code":125,"indent":0,"parameters":[0,0,10]},
                 {"code":125,"indent":0,"parameters":[1,0,3]},
                 {"code":0,"indent":0,"parameters":[]}]
                """));
        mapper.writeValue(mapFile.toFile(), mapJson);

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            World world = new World(new GameWindow(manager));
            var event = world.getGameMap().getEventUnits().get(0);
            var loaded = event.getEventPages().get(0).getPageJson().list;
            assertEquals(List.of(108, 125, 125, 0), loaded.stream().map(line -> line.code).toList());
            assertEquals(List.of("Shop event"), loaded.get(0).parameters);
            assertEquals(List.of(0, 0, 10), loaded.get(1).parameters);
            assertEquals(List.of(1, 0, 3), loaded.get(2).parameters);

            String commentName = GrammarMap.getMethodName(loaded.get(0).code);
            String goldName = GrammarMap.getMethodName(loaded.get(1).code);
            assertAll(
                    () -> assertTrue("COMMENT".equals(commentName) || "COMMENT_0".equals(commentName), commentName),
                    () -> assertTrue("CHANGE_GOLD_0".equals(goldName) || "CHANGE_GOLD_1".equals(goldName), goldName),
                    () -> assertEquals(loaded.get(0).code, GrammarMap.getMethodNum("COMMENT_0")),
                    () -> assertEquals(loaded.get(1).code, GrammarMap.getMethodNum("CHANGE_GOLD_0")),
                    () -> assertEquals(loaded.get(2).code, GrammarMap.getMethodNum("CHANGE_GOLD_1")));
        }
    }

    @Test
    void preservesEmptyEventPageSlotsAndUsesTheFirstActualPage() throws IOException {
        copyBuiltInMapAssets();
        var mapper = DataCenter.getObjectMapper();
        Path mapFile = root.resolve("www/data/Map001.json");
        var map = mapper.readTree(mapFile.toFile());
        var pages = (ArrayNode) map.at("/events/1/pages");
        var firstPage = (ObjectNode) pages.get(0);
        var laterPage = firstPage.deepCopy();
        firstPage.put("through", true);
        firstPage.put("priorityType", 2);
        pages.insertNull(0);
        pages.add(laterPage);
        pages.addNull();
        var noPageEvent = mapper.createObjectNode().put("id", 2).put("x", 20).put("y", 20);
        noPageEvent.putArray("pages").addNull().addNull();
        ((ArrayNode) map.path("events")).set(2, noPageEvent);
        mapper.writeValue(mapFile.toFile(), map);

        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            World world = new World(new GameWindow(manager));
            var events = world.getGameMap().getEventUnits();
            var event = events.get(0);
            var eventPages = event.getEventPages();
            assertEquals(4, eventPages.size());
            assertNull(eventPages.get(0).getPageJson());
            assertSame(event.getEventUnitJson().pages.get(1), eventPages.get(1).getPageJson());
            assertEquals(0, eventPages.get(1).getPageJson().list.get(0).code);
            assertFalse(eventPages.get(2).getPageJson().through);
            assertNull(eventPages.get(3).getPageJson());
            assertEquals(Unit.DEFAULT_UNIT_LAYER + 1, event.getLayer());
            var picture = assertInstanceOf(Picture.class, event.getPicture());
            var sprite = assertInstanceOf(Texture.class, picture.getBindable());
            assertTextureFile(root.resolve("www/img/characters/r2c_male_test.png"), sprite);
            assertNull(event.getShape());

            var withoutPage = events.get(1);
            assertEquals(2, withoutPage.getEventPages().size());
            assertTrue(withoutPage.getEventPages().stream().allMatch(slot -> slot.getPageJson() == null));
            assertNull(assertInstanceOf(Picture.class, withoutPage.getPicture()).getBindable());
            assertTrue(withoutPage.getShape().isRegistered());
            var player = world.getPlayer();
            assertTrue(player.canMove(event.getCenterPosX() - player.getCenterPosX(),
                    event.getCenterPosY() - player.getCenterPosY()));
            assertFalse(player.canMove(withoutPage.getCenterPosX() - player.getCenterPosX(),
                    withoutPage.getCenterPosY() - player.getCenterPosY()));
        }
    }

    @Test
    void keepsTheLatestExplicitFacingWithoutAWorldUpdate() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            var window = new GameWindow(manager) {
                private Bindable last;

                @Override
                public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                       float width, float height, Model model, Vector4fc colorScale,
                                                       float rotateRadius) {
                    last = bindable;
                }
            };
            window.setLogicWindowSize(640, 480);
            World world = new World(window);
            Unit player = world.getPlayer();
            var animation = assertInstanceOf(WalkingAnimation4Dirs.class, player.getPicture());
            animation.setTexturePointer(2.25f);
            for (int[] facingAndFrame : new int[][]{{270, 4}, {225, 4}, {90, 7}, {315, 7}}) {
                player.setFaceDir(facingAndFrame[0]);
                world.draw();
                var texture = assertInstanceOf(Texture.class, window.last);
                assertArrayEquals(new String[]{"0", Integer.toString(facingAndFrame[1])},
                        texture.getResourceInfo().getValues());
            }

            Path atlas = root.resolve("www/img/characters/r2c_male_test.png");
            Texture customFrame = manager.getResourceManager().fetchResource(
                    Texture.class, TextureUtils.STRING_CHARACTER, atlas.toUri().toString(), "0", "9");
            animation.getFaceDirFrameMap().put(135,
                    List.of(new Picture(customFrame), new Picture(customFrame), new Picture(customFrame)));
            player.setFaceDir(135);
            world.draw();
            assertSame(customFrame, window.last);
            player.setFaceDir(225);
            world.draw();
            assertSame(customFrame, window.last);
            assertEquals(2.25f, animation.getTexturePointer());
        }
    }

    @Test
    void fillsMissingDefaultWalkingTracksAfterDrawingAnEarlyExtension() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            var window = new GameWindow(manager) {
                private Bindable last;

                @Override
                public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                       float width, float height, Model model, Vector4fc colorScale,
                                                       float rotateRadius) {
                    last = bindable;
                }
            };
            window.setLogicWindowSize(640, 480);
            World world = new World(window);
            Unit player = world.getPlayer();
            var animation = assertInstanceOf(WalkingAnimation4Dirs.class, player.getPicture());
            Path atlas = root.resolve("www/img/characters/r2c_male_test.png");
            Texture customFrame = manager.getResourceManager().fetchResource(
                    Texture.class, TextureUtils.STRING_CHARACTER, atlas.toUri().toString(), "0", "7");
            List<AbstractPictureInterface> customTrack =
                    List.of(new Picture(customFrame), new Picture(customFrame), new Picture(customFrame));
            animation.getFaceDirFrameMap().put(135, customTrack);
            animation.getFaceDirFrameMap().put(90, customTrack);
            animation.getFaceDirFrameMap().put(225, List.of());

            player.setFaceDir(135);
            player.update();
            world.draw();
            assertSame(customFrame, window.last);
            assertFalse(animation.getFaceDirFrameMap().containsKey(180));

            player.setFaceDir(180);
            world.draw();
            Texture down = assertInstanceOf(Texture.class, window.last);
            assertArrayEquals(new String[]{"0", "1"}, down.getResourceInfo().getValues());
            assertSame(customTrack, animation.getFaceDirFrameMap().get(135));
            assertSame(customTrack, animation.getFaceDirFrameMap().get(90));

            player.setFaceDir(270);
            var left = assertInstanceOf(Picture.class, animation.getFrame(1));
            assertArrayEquals(new String[]{"0", "4"},
                    assertInstanceOf(Texture.class, left.getBindable()).getResourceInfo().getValues());
            player.setFaceDir(90);
            world.draw();
            assertSame(customFrame, window.last);

            player.setFaceDir(225);
            player.update();
            world.draw();
            assertSame(customFrame, window.last);
            player.setFaceDir(135);
            player.setFaceDir(225);
            animation.close();
            assertSame(down, assertInstanceOf(Picture.class, animation.getFrame(1)).getBindable());
        }
    }

    @Test
    void closesWalkingResourcesWithoutClearingThePublishedFrames() throws IOException {
        copyBuiltInMapAssets();
        for (boolean immutable : new boolean[]{false, true}) {
            try (GameManager manager = new GameManager()) {
                configureSettingsAndSaves(manager);
                var resources = manager.getResourceManager();
                resources.putResourceLoader(WalkingAnimation4DirsResource.class, TextureUtils.STRING_CHARACTER,
                        resource -> {
                            boolean loaded = WalkingAnimation4DirsResource.loadAsWalkingAnimation4DirsResource(resource);
                            if (loaded && immutable) {
                                resource.setWalkingTextures(List.copyOf(resource.getWalkingTextures()));
                            }
                            return loaded;
                        });
                World world = new World(new GameWindow(manager));
                var animation = assertInstanceOf(WalkingAnimation4Dirs.class, world.getPlayer().getPicture());
                var firstPicture = assertInstanceOf(Picture.class, animation.getFrame(1));
                var firstTexture = assertInstanceOf(Texture.class, firstPicture.getBindable());
                assertTextureFile(root.resolve("www/img/characters/r2c_male_test.png"), firstTexture);
                var resource = animation.getResourceInfo().fetchResource(resources);
                List<Texture> publishedFrames = resource.getWalkingTextures();
                assertEquals(12, publishedFrames.size());

                resource.close();

                assertFalse(resource.isInMemory());
                assertTrue(resource.getWalkingTextures().isEmpty());
                assertEquals(12, publishedFrames.size());
                animation.close();
                var reloadedPicture = assertInstanceOf(Picture.class, animation.getFrame(1));
                assertSame(firstTexture, reloadedPicture.getBindable());
                assertTrue(resource.isInMemory());
                List<Texture> reloadedFrames = resource.getWalkingTextures();

                resources.close();

                assertFalse(resource.isInMemory());
                assertTrue(resource.getWalkingTextures().isEmpty());
                assertEquals(12, reloadedFrames.size());
            }
        }
    }

    @Test
    void readsWalkingFramesBeforeDrawingAndAfterClosingTheAnimation() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            World world = new World(new GameWindow(manager));
            var animation = assertInstanceOf(WalkingAnimation4Dirs.class, world.getPlayer().getPicture());
            assertEquals(4, animation.getFrameNum());
            assertTrue(animation.getFaceDirFrameMap().isEmpty());

            Picture first = assertInstanceOf(Picture.class, animation.getFrame(0));
            Texture firstTexture = assertInstanceOf(Texture.class, first.getBindable());
            assertArrayEquals(new String[]{"0", "0"}, firstTexture.getResourceInfo().getValues());
            assertTextureFile(root.resolve("www/img/characters/r2c_male_test.png"), firstTexture);
            Picture middle = assertInstanceOf(Picture.class, animation.getFrame(3));
            assertSame(middle, animation.getFrame(1));
            assertSame(middle, animation.getCurrentPicture(manager));

            animation.close();
            assertTrue(animation.getFaceDirFrameMap().isEmpty());
            var reloaded = assertInstanceOf(Picture.class, animation.getFrame(3));
            assertNotSame(middle, reloaded);
            assertSame(middle.getBindable(), reloaded.getBindable());
            assertSame(reloaded, animation.getCurrentPicture(manager));
        }
    }

    @Test
    void blocksShortDiagonalMotionThroughTheBuiltInEventCorner() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }) {
            configureSettingsAndSaves(manager);
            GameWindow window = manager.getGameWindow();
            window.setLogicWindowSize(640, 480);
            World world = new World(window);
            var player = world.getPlayer();
            var event = world.getGameMap().getEventUnits().get(0);
            assertEquals("EV001", event.getEventUnitJson().name);
            assertTrue(event.getShape().isRegistered());
            assertTrue(player.tryMove(450 - player.getCenterPosX(), 381 - player.getCenterPosY()));
            assertFalse(player.canMove(-4, 4));
            assertFalse(player.tryMove(-4, 4));

            manager.getGameWindowComponentTree().init();
            manager.getGameWindowComponentTree().getRoot().newNode(world);
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_LEFT), new Key(Keymap.XENOAMESS_KEY_LEFT));
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_DOWN), new Key(Keymap.XENOAMESS_KEY_DOWN));
            manager.setTimeToLastUpdate(0.06);
            new KeyboardEvent(0, GLFW_KEY_LEFT, 0, GLFW_PRESS, 0).apply(manager);
            new KeyboardEvent(0, GLFW_KEY_DOWN, 0, GLFW_PRESS, 0).apply(manager);
            manager.getGameWindowComponentTree().update();
            new KeyboardEvent(0, GLFW_KEY_LEFT, 0, GLFW_RELEASE, 0).apply(manager);
            new KeyboardEvent(0, GLFW_KEY_DOWN, 0, GLFW_RELEASE, 0).apply(manager);
            assertAll(
                    () -> assertEquals(450, player.getCenterPosX()),
                    () -> assertEquals(381, player.getCenterPosY()),
                    () -> assertEquals(450, player.getShape().getCenterPosX()),
                    () -> assertEquals(381, player.getShape().getCenterPosY()));

            assertTrue(player.tryMove(0, 1));
            assertTrue(player.canMove(-4, 4));
            assertTrue(player.tryMove(-4, 4), "Touching only the expanded corner should permit the step");
            assertEquals(446, player.getCenterPosX());
            assertEquals(386, player.getCenterPosY());
        }
    }

    @Test
    void longPlayerStepsCannotCrossTheBuiltInBlockingEvent() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this);

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }) {
            configureSettingsAndSaves(manager);
            GameWindow window = manager.getGameWindow();
            window.setLogicWindowSize(640, 480);
            World world = new World(window);
            var player = world.getPlayer();
            var event = world.getGameMap().getEventUnits().get(0);
            assertEquals("EV001", event.getEventUnitJson().name);
            assertTrue(event.getShape().isRegistered());
            assertTrue(player.tryMove(0, -64));
            assertEquals(event.getCenterPosY(), player.getCenterPosY());

            assertFalse(player.canMove(-200, 0));
            assertFalse(player.tryMove(-200, 0));
            assertEquals(544, player.getCenterPosX());

            manager.getGameWindowComponentTree().init();
            manager.getGameWindowComponentTree().getRoot().newNode(world);
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_LEFT), new Key(Keymap.XENOAMESS_KEY_LEFT));
            manager.setTimeToLastUpdate(2);
            new KeyboardEvent(0, GLFW_KEY_LEFT, 0, GLFW_PRESS, 0).apply(manager);
            manager.getGameWindowComponentTree().update();
            new KeyboardEvent(0, GLFW_KEY_LEFT, 0, GLFW_RELEASE, 0).apply(manager);
            assertEquals(544, player.getCenterPosX());
            assertEquals(544, player.getShape().getCenterPosX());

            assertTrue(player.tryMove(0, 32));
            assertFalse(player.canMove(-200, -60));
            assertTrue(player.canMove(-200, 0));
            assertTrue(player.tryMove(-200, 0), "A long step may run alongside the event");
            assertEquals(344, player.getCenterPosX());

            assertTrue(player.tryMove(0, -32));
            assertFalse(player.canMove(200, 0));
            var otherPlane = new Vector3f(event.getShape().getCenterPos()).add(0, 0, 1);
            event.setShape(new HorizontalRectangle(null, otherPlane, new Vector3f(event.getShape().getSize())));
            assertTrue(event.getShape().isRegistered());
            assertTrue(player.canMove(200, 0));
            event.setShape(null);
            assertTrue(player.canMove(200, 0));
            assertTrue(player.tryMove(200, 0));
            assertEquals(544, player.getCenterPosX());
        }
    }

    @Test
    void playsDefaultAndCustomWalkingTracksDuringKeyboardMovement() throws IOException {
        copyBuiltInMapAssets();
        List<Bindable> drawn = new ArrayList<>();
        try (GameManager manager = new GameManager() {
            private final GameWindow window = new GameWindow(this) {
                @Override
                public void drawBindableRelativeCenter(Bindable bindable, float centerPosX, float centerPosY,
                                                       float width, float height, Model model, Vector4fc colorScale,
                                                       float rotateRadius) {
                    drawn.add(bindable);
                }
            };

            @Override
            public GameWindow getGameWindow() {
                return window;
            }
        }) {
            configureSettingsAndSaves(manager);
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            GameWindow window = manager.getGameWindow();
            window.setLogicWindowSize(640, 480);
            World world = new World(window);
            var player = world.getPlayer();
            var animation = assertInstanceOf(WalkingAnimation4Dirs.class, player.getPicture());
            String atlas = root.resolve("www/img/characters/r2c_male_test.png").toUri().toString();
            List<AbstractPictureInterface> extended = new ArrayList<>();
            for (int frame = 6; frame < 10; frame++) {
                extended.add(new Picture(manager.getResourceManager().fetchResource(Texture.class,
                        TextureUtils.STRING_CHARACTER, atlas, "0", Integer.toString(frame))));
            }

            var tree = manager.getGameWindowComponentTree();
            tree.init();
            tree.getRoot().newNode(world);
            manager.getKeymap().put(new Key(Key.TYPE_KEY, GLFW_KEY_RIGHT), new Key(Keymap.XENOAMESS_KEY_RIGHT));
            manager.setTimeToLastUpdate(0.25);
            player.setFaceDir(90);
            animation.getFaceDirFrameMap().put(90, List.of(extended.get(0)));
            world.draw();
            assertEquals(0, animation.getIndex());
            Texture standingFrame = assertInstanceOf(Texture.class, drawn.get(drawn.size() - 1));
            assertArrayEquals(new String[]{"0", "6"}, standingFrame.getResourceInfo().getValues());

            new KeyboardEvent(0, GLFW_KEY_RIGHT, 0, GLFW_PRESS, 0).apply(manager);
            for (int trackLength = 1; trackLength <= 4; trackLength++) {
                int[] expectedIndices = switch (trackLength) {
                    case 1 -> new int[]{0, 0, 0, 0};
                    case 2 -> new int[]{1, 0, 1, 0};
                    case 3 -> new int[]{1, 2, 1, 0};
                    default -> new int[]{1, 2, 3, 0};
                };
                if (trackLength == 3) {
                    animation.getFaceDirFrameMap().remove(90);
                } else {
                    animation.getFaceDirFrameMap().put(90, List.copyOf(extended.subList(0, trackLength)));
                    assertSame(extended.get(0), animation.getFrame(0));
                    for (int step = 1; step < expectedIndices.length; step++) {
                        assertSame(extended.get(expectedIndices[step - 1]), animation.getFrame(step));
                    }
                    assertThrows(IndexOutOfBoundsException.class, () -> animation.getFrame(-1));
                    assertThrows(IndexOutOfBoundsException.class, () -> animation.getFrame(4));
                }
                for (int index : expectedIndices) {
                    tree.update();
                    drawn.clear();
                    world.draw();
                    Texture frame = assertInstanceOf(Texture.class, drawn.get(drawn.size() - 1));
                    assertEquals(index, animation.getIndex());
                    assertArrayEquals(new String[]{"0", Integer.toString(6 + index)},
                            frame.getResourceInfo().getValues());
                }
            }
        }
    }

    @Test
    void normalizesMovementToThePerUpdateSpeedOnTheBuiltInMap() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            World world = new World(new GameWindow(manager));
            var player = world.getPlayer();
            manager.setTimeToLastUpdate(0.033);
            float speedLimit = player.getMoveSpeed().getValue();
            for (var input : List.of(new Vector2f(0.75f, -0.375f), new Vector2f(8.125f, -6.875f))) {
                float length = input.length();
                float dx = length > speedLimit ? input.x * speedLimit / length : input.x;
                float dy = length > speedLimit ? input.y * speedLimit / length : input.y;
                float expectedX = player.getCenterPosX() + dx;
                float expectedY = player.getCenterPosY() + dy;

                player.setMovement(input.x, input.y);
                player.update();

                assertEquals(Float.floatToRawIntBits(expectedX), Float.floatToRawIntBits(player.getCenterPosX()));
                assertEquals(Float.floatToRawIntBits(expectedY), Float.floatToRawIntBits(player.getCenterPosY()));
                assertEquals(expectedX, player.getShape().getCenterPosX());
                assertEquals(expectedY, player.getShape().getCenterPosY());
            }
        }
    }

    @Test
    void facesUpForBothSignsOfZeroHorizontalMovement() throws IOException {
        copyBuiltInMapAssets();
        try (GameManager manager = new GameManager()) {
            configureSettingsAndSaves(manager);
            WalkingAnimation4DirsResource.PUT_WALKING_ANIMATION_4_DIRS_RESOURCE_LOADERS.apply(manager);
            manager.setTimeToLastUpdate(0.02);
            World world = new World(new GameWindow(manager));
            var player = world.getPlayer();
            var walking = assertInstanceOf(WalkingAnimation4Dirs.class, player.getPicture());
            walking.getCurrentPicture(manager);

            var directions = new ArrayList<Integer>();
            var textureFrames = new ArrayList<String>();
            for (float movementX : new float[]{-0.0f, 0.0f}) {
                player.setMovement(movementX, -2);
                player.update();
                directions.add(player.getFaceDir());
                Picture picture = assertInstanceOf(Picture.class, walking.getCurrentPicture(manager));
                Texture texture = assertInstanceOf(Texture.class, picture.getBindable());
                assertTextureFile(root.resolve("www/img/characters/r2c_male_test.png"), texture);
                textureFrames.add(texture.getResourceInfo().getValues()[1]);
            }

            assertAll(
                    () -> assertEquals(List.of(0, 0), directions),
                    () -> assertEquals(List.of("9", "9"), textureFrames),
                    () -> assertEquals(544, player.getCenterPosX()),
                    () -> assertEquals(412, player.getCenterPosY()));
        }
    }

    private void copyBuiltInMapAssets() throws IOException {
        Path resources = Files.isDirectory(Path.of("resources")) ? Path.of("resources") : Path.of("../../resources");
        for (String path : List.of("www/data/System.json", "www/data/MapInfos.json", "www/data/Map001.json",
                "www/data/Tilesets.json",
                "www/img/tilesets/rpd_tileset_A5.png", "www/img/tilesets/rpd_tileset_B.png",
                "www/img/characters/r2c_male_test.png")) {
            Path destination = root.resolve(path);
            Files.createDirectories(destination.getParent());
            Files.copy(resources.resolve(path), destination);
        }
    }

    private static void assertDuplicateTilesetId(GameWindow window, Path tilesets) {
        var failure = assertThrows(IllegalStateException.class, () -> new World(window));
        String message = failure.getMessage();
        assertTrue(message.contains(tilesets.toUri().toString()), message);
        assertTrue(message.contains("duplicate tileset ID 1"), message);
        assertTrue(message.contains("slots 1 and 3"), message);
    }

    private static void writeSparseTilesets(Path data) throws IOException {
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","",""]},null,
                      {"id":3,"tilesetNames":["","","","","","","","",""]}]
                """);
    }

    private static void assertDuplicateMapId(GameWindow window) {
        var failure = assertThrows(IllegalStateException.class, () -> new World(window));
        assertTrue(failure.getMessage().contains("MapInfos.json"));
        assertTrue(failure.getMessage().contains("duplicate map ID 1"));
        assertTrue(failure.getMessage().contains("slots 1 and 3"));
    }

    private static Path writeDuplicateMapIndex(Path data) throws IOException {
        return Files.writeString(data.resolve("MapInfos.json"), """
                [null,{"id":1,"name":"Original"},null,{"id":1,"name":"Duplicate"}]
                """);
    }

    private static void assertOutsideMap(Path data, GameWindow window, int startX, int startY) throws IOException {
        writeStart(data, 2, startX, startY);
        var failure = assertThrows(IllegalStateException.class, () -> new World(window));
        String message = failure.getMessage();
        assertTrue(message.contains("System.json"));
        assertTrue(message.contains("startMapId 2"));
        assertTrue(message.contains("(" + startX + ", " + startY + ")"));
        assertTrue(message.contains("3 x 4"));
    }

    private GameSettings configureSettingsAndSaves(GameManager manager) {
        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(root.toUri().toString());
        settings.setGameName("rpg-startup-check");
        settings.setGameVersion("test");
        manager.getDataCenter().setGameSettings(settings);
        manager.getSaveManager().setCurrentSaveFilePath(root.resolve("saves").toString() + "/");
        manager.getSaveManager().init();
        return settings;
    }

    private Path writeTwoMaps() throws IOException {
        Path data = Files.createDirectories(root.resolve("www/data"));
        Files.writeString(data.resolve("MapInfos.json"), "[null,{\"id\":1},{\"id\":2}]");
        Files.writeString(data.resolve("Tilesets.json"), """
                [null,{"id":1,"tilesetNames":["","","","","","","","",""]}]
                """);
        writeMap(data.resolve("Map001.json"), 2, 5);
        writeMap(data.resolve("Map002.json"), 3, 4);
        return data;
    }

    private static void writeMap(Path map, int width, int height) throws IOException {
        writeMap(map, width, height, 1);
    }

    private static void writeMap(Path map, int width, int height, int tilesetId) throws IOException {
        String tiles = String.join(",", Collections.nCopies(width * height, "0"));
        Files.writeString(map, """
                {"width":%d,"height":%d,"tilesetId":%d,"data":[%s]}
                """.formatted(width, height, tilesetId, tiles));
    }

    private static void writeStart(Path data, int mapId, int startX, int startY) throws IOException {
        Files.writeString(data.resolve("System.json"), """
                {"startMapId":%d,"startX":%d,"startY":%d}
                """.formatted(mapId, startX, startY));
    }

    private static void assertInvalidSystem(Path system) {
        var failure = assertThrows(IllegalStateException.class, () -> read(system));
        assertTrue(failure.getMessage().contains("System.json"));
        assertNotNull(failure.getCause());
    }

    private static GameSystemJson read(Path system) {
        return GameSystemJson.getGameSystemJson(DataCenter.getObjectMapper(),
                ResourceManager.resolveFile(system.toAbsolutePath().toUri().toString()));
    }
}
