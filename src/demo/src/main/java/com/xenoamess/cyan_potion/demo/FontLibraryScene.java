package com.xenoamess.cyan_potion.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.game_window_components.AbstractGameWindowComponent;
import com.xenoamess.cyan_potion.base.io.input.keyboard.KeyboardEvent;
import com.xenoamess.cyan_potion.base.render.FramebufferCapture;
import com.xenoamess.cyan_potion.base.render.Model;
import com.xenoamess.cyan_potion.base.render.Texture;
import com.xenoamess.cyan_potion.base.visual.Colors;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.cyan_potion.base.visual.FontLibrary;
import com.xenoamess.cyan_potion.mcp.AutomationBridge;
import com.xenoamess.cyan_potion.mcp.AutomationTarget;
import org.joml.Vector4f;
import org.joml.Vector4fc;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static com.xenoamess.cyan_potion.mcp.AutomationBridge.JSON;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN;
import static org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.glfwSetWindowTitle;
import static org.lwjgl.opengl.GL11.GL_COLOR_BUFFER_BIT;
import static org.lwjgl.opengl.GL11.glClear;
import static org.lwjgl.opengl.GL11.glClearColor;

/** Draws several named fonts in one frame and exposes gallery paging to MCP. */
public final class FontLibraryScene extends AbstractGameWindowComponent implements AutomationTarget {
    private static final String FONT_PAGE = "font_page";
    private static final int PAGE_SIZE = 4;
    private static final Vector4fc PAPER = new Vector4f(0.12f, 0.17f, 0.20f, 1);
    private static final Vector4fc INK = new Vector4f(0.94f, 0.97f, 0.94f, 1);
    private static final Vector4fc ACCENT = new Vector4f(0.57f, 0.86f, 0.78f, 1);
    private static final Vector4fc MUTED = new Vector4f(0.67f, 0.76f, 0.79f, 1);

    private final FontLibrary library;
    private final Font interfaceFont;
    private final Texture white;
    private final AutomationBridge bridge;
    private final DemoCaption title = new DemoCaption(42, 28, 32, INK, "中文字体库");
    private final DemoCaption controls = new DemoCaption(42, 614, 20, MUTED, "Page Up / Page Down 翻页");
    private final DemoCaption pagination = new DemoCaption(835, 43, 20, ACCENT, "");
    private List<Card> cards = List.of();
    private int page;

    public FontLibraryScene(GameWindow window) throws IOException {
        super(window);
        library = getGameManager().getFontLibrary();
        interfaceFont = library.load("source-han-sans");
        white = Colors.RESOURCE_INFO_WHITE.fetchResource(getResourceManager());
        showPage(1);
        glfwSetWindowTitle(window.getWindow(), "Cyan Potion Font Library");
        bridge = new AutomationBridge(this, FontLibraryDemo.sessionFile(getGameManager().getArgsMap()), 0);
    }

    @Override
    protected void initProcessors() {
        registerProcessor(KeyboardEvent.class, event -> {
            if (event.getAction() != GLFW_PRESS) {
                return event;
            }
            int step = switch (event.getKey()) {
                case GLFW_KEY_PAGE_UP -> -1;
                case GLFW_KEY_PAGE_DOWN -> 1;
                default -> 0;
            };
            if (step == 0) {
                return event;
            }
            int target = page + step;
            if (target >= 1 && target <= pageCount()) {
                showPage(target);
                bridge.record(FONT_PAGE, JSON.createObjectNode().put("page", target), state());
            }
            return null;
        });
    }

    private int pageCount() {
        return (library.entries().size() + PAGE_SIZE - 1) / PAGE_SIZE;
    }

    private void showPage(int target) {
        if (target == page) {
            return;
        }
        List<FontLibrary.Entry> entries = library.entries();
        int from = (target - 1) * PAGE_SIZE;
        List<Card> next = new ArrayList<>(PAGE_SIZE);
        for (FontLibrary.Entry entry : entries.subList(from, Math.min(from + PAGE_SIZE, entries.size()))) {
            int index = next.size();
            float x = 42 + index % 2 * 466;
            float y = 104 + index / 2 * 244;
            Font font = library.load(entry.id());
            String sample = entry.sample() == null ? entry.name() : entry.sample();
            next.add(new Card(entry.id(), x, y, font,
                    new DemoCaption(x + 23, y + 20, 23, ACCENT, entry.name()),
                    new DemoCaption(x + 23, y + 56, 16, MUTED, entry.id()),
                    new DemoCaption(x + 24, y + 93, 46, INK, sample),
                    new DemoCaption(x + 24, y + 166, 18, INK, sample)));
        }
        cards = List.copyOf(next);
        page = target;
        pagination.setText(page + " / " + pageCount());
    }

    @Override
    public boolean update() {
        bridge.drain();
        return true;
    }

    @Override
    public boolean draw() {
        render();
        return true;
    }

    private void render() {
        GameWindow window = getGameWindow();
        glClearColor(0.07f, 0.10f, 0.12f, 1);
        glClear(GL_COLOR_BUFFER_BIT);
        window.bindGlViewportToFullWindow();
        for (Card card : cards) {
            window.drawBindableRelativeCenter(white, card.x() + 222, card.y() + 110, 444, 220,
                    Model.COMMON_MODEL, PAPER);
            card.name().draw(window, interfaceFont);
            card.idLabel().draw(window, interfaceFont);
            card.large().draw(window, card.font());
            card.small().draw(window, card.font());
        }
        title.draw(window, interfaceFont);
        controls.draw(window, interfaceFont);
        pagination.draw(window, interfaceFont);
    }

    @Override
    public ObjectNode state() {
        ObjectNode state = JSON.createObjectNode().put("runtime", "native")
                .put("page", page).put("pageCount", pageCount()).put("fontCount", library.entries().size());
        state.putObject("viewport").put("width", getGameWindow().getLogicWindowWidth())
                .put("height", getGameWindow().getLogicWindowHeight());
        var displayed = state.putArray("displayed");
        for (Card card : cards) {
            displayed.add(card.id());
        }
        return state;
    }

    @Override
    public List<Command> commands() {
        ObjectNode schema = JSON.createObjectNode().put("type", "object").put("additionalProperties", false);
        schema.putArray("required").add("page");
        schema.putObject("properties").putObject("page").put("type", "integer")
                .put("minimum", 1).put("maximum", pageCount());
        return List.of(new Command(FONT_PAGE, "Show a page of live font samples", schema));
    }

    @Override
    public boolean supportsCommand(String command) {
        return FONT_PAGE.equals(command);
    }

    @Override
    public ObjectNode execute(String command, JsonNode arguments) {
        if (!supportsCommand(command) || arguments == null || !arguments.isObject() || arguments.size() != 1) {
            throw new IllegalArgumentException("font_page expects a page number");
        }
        JsonNode requested = arguments.path("page");
        if (!requested.canConvertToInt() || !requested.canConvertToExactIntegral()
                || requested.intValue() < 1 || requested.intValue() > pageCount()) {
            throw new IllegalArgumentException("Page must be an integer between 1 and " + pageCount());
        }
        showPage(requested.intValue());
        return state();
    }

    @Override
    public byte[] screenshot() throws Exception {
        return prepareScreenshot().encodePng();
    }

    @Override
    public PreparedScreenshot prepareScreenshot() {
        GameWindow window = getGameWindow();
        if (!window.isFramebufferDrawable()) {
            throw new IllegalStateException("The game window has no drawable framebuffer");
        }
        render();
        BufferedImage image = FramebufferCapture.readBackBuffer(window, false);
        return () -> DemoScreenshot.encodePng(image);
    }

    @Override
    public void close() {
        try {
            bridge.close();
        } finally {
            super.close();
        }
    }

    private record Card(String id, float x, float y, Font font, DemoCaption name, DemoCaption idLabel,
                        DemoCaption large, DemoCaption small) {
    }
}
