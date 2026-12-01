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

package com.xenoamess.cyan_potion.rpg_module.world;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.DataCenter;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.GameWindowComponentTreeNode;
import com.xenoamess.cyan_potion.base.io.input.key.Key;
import com.xenoamess.cyan_potion.base.io.input.key.Keymap;
import com.xenoamess.cyan_potion.base.math.FrameFloat;
import com.xenoamess.cyan_potion.base.memory.ResourceInfo;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.render.Bindable;
import com.xenoamess.cyan_potion.coordinate.AbstractEntityScene;
import com.xenoamess.cyan_potion.coordinate.entity.AbstractDynamicEntity;
import com.xenoamess.cyan_potion.coordinate.physic.shapes.AbstractShape;
import com.xenoamess.cyan_potion.rpg_module.GameRuntime;
import com.xenoamess.cyan_potion.rpg_module.RpgModuleDataCenter;
import com.xenoamess.cyan_potion.rpg_module.event_unit.EventUnit;
import com.xenoamess.cyan_potion.rpg_module.game_map.GameMap;
import com.xenoamess.cyan_potion.rpg_module.game_map.GameTile;
import com.xenoamess.cyan_potion.rpg_module.game_map.GameTileset;
import com.xenoamess.cyan_potion.rpg_module.jsons.GameSystemJson;
import com.xenoamess.cyan_potion.rpg_module.render.WalkingAnimation4DirsResource;
import com.xenoamess.cyan_potion.rpg_module.units.Player;
import com.xenoamess.cyan_potion.rpg_module.units.Unit;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static com.xenoamess.cyan_potion.rpg_module.render.TextureUtils.STRING_CHARACTER;

/**
 * <p>World class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@EqualsAndHashCode(callSuper = true)
@ToString
public class World extends AbstractEntityScene {
    @JsonIgnore
    private static final transient Logger LOGGER = LoggerFactory.getLogger(World.class);

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final EntityDrawOrder entityDrawOrder = new EntityDrawOrder();

    /**
     * "scale"
     */
    public static final String STRING_SCALE = "scale";

    @Getter
    @Setter
    private int viewX;

    @Getter
    @Setter
    private int viewY;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private int viewLogicalWidth;

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private int viewLogicalHeight;

    @Getter
    @Setter
    private Player player;

    @Getter
    private GameMap gameMap;

    @JsonIgnore
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private final Set<EventUnit> activeMapEvents = Collections.newSetFromMap(new IdentityHashMap<>());

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private long mapLoadRevision;

    @Getter
    @Setter
    private Matrix4f scaleMatrix4f;

    @Getter
    @Setter
    private RpgModuleDataCenter rpgModuleDataCenter;

    /**
     * <p>recalculateScaleMatrix4f.</p>
     */
    protected void recalculateScaleMatrix4f() {
        this.setScaleMatrix4f(new Matrix4f().setTranslation(new Vector3f(0)));
        this.getScaleMatrix4f().scale(this.getScale());
    }

    /**
     * <p>changeScale.</p>
     *
     * @param newScale a float.
     * @throws IllegalArgumentException if the scale is not finite and positive
     */
    public void changeScale(float newScale) {
        this.setScale(newScale);
    }

    /**
     * Sets the RPG viewport scale and updates the corresponding tile range and matrix.
     *
     * @param newScale the viewport scale
     * @throws IllegalArgumentException if the scale is not finite and positive
     */
    @Override
    public void setScale(float newScale) {
        if (!Float.isFinite(newScale) || newScale <= 0) {
            throw new IllegalArgumentException("RPG viewport scale must be finite and positive, got " + newScale);
        }
        super.setScale(newScale);
        recalculateScaleMatrix4f();
        this.calculateView(this.getGameWindow());
    }

    /**
     * Activates a map and attaches its events.
     *
     * @param gameMap the map to load
     * @see #loadGameMap(GameMap)
     */
    public void setGameMap(GameMap gameMap) {
        this.loadGameMap(gameMap);
    }

    /**
     * Checks whether an event instance is attached to the current map.
     *
     * @param event the event to check
     * @return whether the event is attached
     */
    public synchronized boolean isActiveMapEvent(EventUnit event) {
        return activeMapEvents.contains(event);
    }

    /**
     * <p>loadGameMap.</p>
     *
     * @param gameMap gameMap
     * @throws IllegalArgumentException if the map or one of its events belongs to a different world,
     *                                  or an event is outside the collision index limits
     */
    public synchronized void loadGameMap(GameMap gameMap) {
        Objects.requireNonNull(gameMap);
        if (gameMap.getWorld() != this) {
            throw new IllegalArgumentException("RPG map belongs to a different world");
        }
        List<EventUnit> nextEvents = List.copyOf(gameMap.getEventUnits());
        for (EventUnit event : nextEvents) {
            if (event.getScene() != this) {
                throw new IllegalArgumentException("RPG map contains an event from a different world");
            }
        }
        // Validate the full destination before detaching any events from the current map.
        for (EventUnit event : nextEvents) {
            AbstractShape shape = event.getShape();
            if (shape != null) {
                shape.getBoxes();
            }
        }
        for (EventUnit event : activeMapEvents) {
            AbstractShape shape = event.getShape();
            if (shape != null) {
                shape.unregister();
            }
        }
        getDynamicEntityList().removeIf(activeMapEvents::contains);
        activeMapEvents.clear();

        GameMap previousMap = getGameMap();
        this.gameMap = gameMap;
        for (EventUnit event : nextEvents) {
            if (activeMapEvents.contains(event)) {
                continue;
            }
            event.registerShape();
            activeMapEvents.add(event);
            getDynamicEntityList().add(event);
        }
        if (previousMap != null && previousMap != gameMap) {
            clampCameraToMap(gameMap);
        }
        mapLoadRevision++;
    }


    /**
     * <p>Constructor for World.</p>
     *
     * @param gameWindow gameWindow
     */
    public World(GameWindow gameWindow) {
        super(gameWindow);

        DataCenter dataCenter = getGameManager().getDataCenter();
        String systemPath = dataCenter.getGameSettings().getDefaultResourcesFolderPath() + "www/data/System.json";
        LOGGER.debug("Loading RPG system from {}", systemPath);
        GameSystemJson system = GameSystemJson.getGameSystemJson(DataCenter.getObjectMapper(),
                ResourceManager.resolveFile(systemPath));
        setRpgModuleDataCenter(new RpgModuleDataCenter(this));
        getRpgModuleDataCenter().setGameSystemJson(system);
        GameTileset.init(this);
        GameMap.init(this);

        var maps = getRpgModuleDataCenter().getGameMaps();
        int startMapId = system.startMapId;
        GameMap startMap = startMapId >= 0 && startMapId < maps.size() ? maps.get(startMapId) : null;
        if (startMap == null) {
            throw new IllegalStateException("RPG system " + systemPath + " references missing startMapId " + startMapId);
        }
        int startX = system.startX;
        int startY = system.startY;
        int mapWidth = startMap.getWidth();
        int mapHeight = startMap.getHeight();
        if (startX < 0 || startX >= mapWidth || startY < 0 || startY >= mapHeight) {
            throw new IllegalStateException("RPG system " + systemPath + " starts at (" + startX + ", " + startY
                    + ") outside startMapId " + startMapId + " (" + mapWidth + " x " + mapHeight + ")");
        }
        String configuredScale = dataCenter.getGameSettings().getViews().get(STRING_SCALE);
        this.changeScale(configuredScale == null ? DataCenter.SCALE : Float.parseFloat(configuredScale));
        getRpgModuleDataCenter().setGameRuntime(new GameRuntime(dataCenter));

        this.loadGameMap(startMap);

        this.setPlayer(new Player(this,
                startX * RpgModuleDataCenter.TILE_SIZE,
                startY * RpgModuleDataCenter.TILE_SIZE,
                RpgModuleDataCenter.TILE_SIZE,
                RpgModuleDataCenter.TILE_SIZE,
                Unit.DEFAULT_UNIT_LAYER,
                ResourceInfo.of(
                        WalkingAnimation4DirsResource.class,
                        STRING_CHARACTER,
                        this.getGameManager().getDataCenter().getGameSettings().getDefaultResourcesFolderPath() + "www/img/characters/r2c_male_test.png",
                        "0"
                ),
                this.getGameWindow().getGameManager().getResourceManager()));
        this.getPlayer().registerShape();
        getDynamicEntityList().add(getPlayer());

        this.getCamera().setPos(this.getPlayer().getCenterPosX(), this.getPlayer().getCenterPosY());
        LOGGER.debug("Started RPG map {} ({} x {}) at tile ({}, {}), map index slots: {}",
                startMapId, mapWidth, mapHeight, startX, startY, maps.size());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    protected void initProcessors() {
        //do nothing
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void addToGameWindowComponentTree(GameWindowComponentTreeNode gameWindowComponentTreeNode) {
        super.addToGameWindowComponentTree(gameWindowComponentTreeNode);
    }

    /**
     * <p>calculateView.</p>
     *
     * @param gameWindow gameWindow
     */
    public void calculateView(GameWindow gameWindow) {
        int logicalWidth = gameWindow.getLogicWindowWidth();
        int logicalHeight = gameWindow.getLogicWindowHeight();
        float scaledTileSize = RpgModuleDataCenter.TILE_SIZE * this.getScale();
        setViewX((int) Math.ceil(logicalWidth / scaledTileSize + 4));
        setViewY((int) Math.ceil(logicalHeight / scaledTileSize + 4));
        viewLogicalWidth = logicalWidth;
        viewLogicalHeight = logicalHeight;
    }


    /**
     * <p>correctCamera.</p>
     */
    public void correctCamera() {
        clampCameraToMap(getGameMap());
    }

    private void clampCameraToMap(GameMap map) {
        var camera = getCamera();
        GameWindow window = getGameWindow();
        float scale = getScale();
        camera.setPos(clampCameraAxis(camera.getPosX(), map.getWidth(), window.getLogicWindowWidth(), scale),
                clampCameraAxis(camera.getPosY(), map.getHeight(), window.getLogicWindowHeight(), scale));
    }

    static float clampCameraAxis(float position, int mapTiles, int logicalPixels, float scale) {
        float halfTile = RpgModuleDataCenter.TILE_SIZE / 2f;
        float halfMap = mapTiles * halfTile;
        float halfView = logicalPixels / 2f / scale;
        float center = halfMap - halfTile;
        float radius = Math.max(0, halfMap - halfView);
        return Math.max(center - radius, Math.min(center + radius, position));
    }

    /**
     * <p>getTile.</p>
     *
     * @param x a int.
     * @param y a int.
     * @return return
     */
    public GameTile getTile(int x, int y) {
        if (x < 0 || x >= getGameMap().getWidth()) {
            return null;
        }
        if (y < 0 || y >= getGameMap().getHeight()) {
            return null;
        }

        int ti = x + y * getGameMap().getWidth();
        if (ti >= getGameMap().getGameTiles().size() || ti < 0) {
            return null;
        }
        return getGameMap().getGameTiles().get(ti);
    }

    private static final Key UP_KEY = new Key(Keymap.XENOAMESS_KEY_UP);
    private static final Key LEFT_KEY = new Key(Keymap.XENOAMESS_KEY_LEFT);
    private static final Key DOWN_KEY = new Key(Keymap.XENOAMESS_KEY_DOWN);
    private static final Key RIGHT_KEY = new Key(Keymap.XENOAMESS_KEY_RIGHT);

    /**
     * <p>preparePlayerMovement.</p>
     *
     * @param player player
     */
    public void preparePlayerMovement(Unit player) {
        preparePlayerMovement(player, false);
    }

    /** Samples movement while allowing a focused editor to capture keyboard input. */
    protected void preparePlayerMovement(Unit player, boolean keyboardCaptured) {
        player.setMovement(0, 0);
        Keymap keymap = getGameManager().getKeymap();
        if (isMovementKeyDown(keymap, UP_KEY, keyboardCaptured)) {
            player.setMovementY(player.getMovementY() - player.getMoveSpeed().getValue());
        }
        if (isMovementKeyDown(keymap, LEFT_KEY, keyboardCaptured)) {
            player.setMovementX(player.getMovementX() - player.getMoveSpeed().getValue());
        }
        if (isMovementKeyDown(keymap, DOWN_KEY, keyboardCaptured)) {
            player.setMovementY(player.getMovementY() + player.getMoveSpeed().getValue());
        }
        if (isMovementKeyDown(keymap, RIGHT_KEY, keyboardCaptured)) {
            player.setMovementX(player.getMovementX() + player.getMoveSpeed().getValue());
        }
    }

    private static boolean isMovementKeyDown(Keymap keymap, Key key, boolean keyboardCaptured) {
        return keyboardCaptured ? keymap.isKeyDownExcludingRawType(key, Key.TYPE_KEY) : keymap.isKeyDown(key);
    }

    @SuppressWarnings("unused")
    public static final float CAMERA_LERP = 5F;

    private FrameFloat lerpFloat;

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean update() {
        this.preparePlayerMovement(this.getPlayer());

        long updateMapRevision = mapLoadRevision;
        for (AbstractDynamicEntity dynamicEntity : this.getDynamicEntityList()) {
            dynamicEntity.update();
            if (updateMapRevision != mapLoadRevision) {
                break;
            }
        }

        if (lerpFloat == null) {
            lerpFloat = new FrameFloat(this.getGameManager(), CAMERA_LERP);
        }
        var camera = getCamera();
        float cameraX = camera.getPosX();
        float cameraY = camera.getPosY();
        var player = getPlayer();
        float playerX = player.getCenterPosX();
        float playerY = player.getCenterPosY();
        float followAmount = Math.min(lerpFloat.getValue(), 1f);
        // Match the rounding of JOML's vector interpolation on each axis.
        camera.setPos(cameraX + (playerX - cameraX) * followAmount,
                cameraY + (playerY - cameraY) * followAmount);
        this.correctCamera();
        return true;
    }

    /**
     * Allows subclasses that use the default tile drawing path to share draw state across tile layers.
     * A subclass with custom tile drawing can keep receiving each layer through drawBindableAbsolute.
     */
    protected boolean canDrawResidentTileLayersTogether() {
        return getClass() == World.class;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean draw() {
        GameWindow window = this.getGameWindow();
        if (window.getLogicWindowWidth() != viewLogicalWidth || window.getLogicWindowHeight() != viewLogicalHeight) {
            calculateView(window);
            correctCamera();
        }
        int tileSize = RpgModuleDataCenter.TILE_SIZE;
        var camera = getCamera();
        float scale = getScale();
        int viewColumns = getViewX();
        int viewRows = getViewY();
        int firstX = (int) (camera.getPosX() / tileSize) - viewColumns / 2 + 1;
        int firstY = (int) (camera.getPosY() / tileSize) - viewRows / 2;
        int endX = Math.min(getGameMap().getWidth(), firstX + viewColumns);
        int endY = Math.min(getGameMap().getHeight(), firstY + viewRows);
        boolean useLayerBatch = window.getClass() == GameWindow.class && canDrawResidentTileLayersTogether();

        for (int x = Math.max(0, firstX); x < endX; x++) {
            float worldX = (float) x * tileSize;
            for (int y = Math.max(0, firstY); y < endY; y++) {
                GameTile tile = getTile(x, y);
                if (tile != null) {
                    float worldY = (float) y * tileSize;
                    var bindables = tile.getBindables();
                    if (useLayerBatch && bindables.size() > 1 && window.tryDrawResidentTextureLayers(bindables,
                            absolutePosToRelativeX(camera, worldX, scale),
                            absolutePosToRelativeY(camera, worldY, scale), tileSize * scale)) {
                        continue;
                    }
                    for (int layer = 0; layer < bindables.size(); layer++) {
                        Bindable bindable = bindables.get(layer);
                        if (bindable != null) {
                            drawBindableAbsolute(camera, scale, bindable, worldX, worldY, tileSize);
                        }
                    }
                }
            }
        }

        entityDrawOrder.draw(this);
        return true;
    }
}
