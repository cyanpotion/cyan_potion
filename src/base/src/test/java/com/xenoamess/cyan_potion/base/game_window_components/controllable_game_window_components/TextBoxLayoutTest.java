package com.xenoamess.cyan_potion.base.game_window_components.controllable_game_window_components;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.GameWindow;
import com.xenoamess.cyan_potion.base.visual.Font;
import com.xenoamess.multi_language.MultiLanguageStructure;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextBoxLayoutTest {
    @Test
    void keepsAnOverwideFirstWordOnEachExplicitLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (Font font = fixtureFont(box)) {
            List<Glyph> glyphs = layout(box, font, "  OVER\nWIDE");

            assertEquals(10, glyphs.size());
            assertEquals(List.of(36f, 56f), glyphs.stream().map(Glyph::baseline).distinct().toList());
            assertTrue(font.getFontTextures().isEmpty());
        }
    }

    @Test
    void keepsAnOverwideSupplementaryGlyphOnTheFirstLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(false);
        try (Font font = fixtureFont(box)) {
            List<Glyph> glyphs = layout(box, font, "\uD842\uDFB7Z");

            assertEquals(2, glyphs.size());
            assertTrue(glyphs.get(0).page() >= Font.PIC_NUM);
            assertEquals(36f, glyphs.get(0).baseline());
            assertEquals(56f, glyphs.get(1).baseline());
            assertTrue(font.getFontTextures().isEmpty());
        }
    }

    @Test
    void stillWrapsAWordAfterTextOnTheCurrentLine() {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        try (Font font = fixtureFont(box)) {
            float realWidth = font.measureText("A B", 0).width() * font.getScale(20) + 1;
            box.setWidth(realWidth * 2);

            List<Glyph> explicit = layout(box, font, "A \nBC");
            List<Glyph> automatic = layout(box, font, "A BC");

            assertEquals(List.of(36f, 56f), automatic.stream().map(Glyph::baseline).distinct().toList());
            assertEquals(explicit, automatic);
        }
    }

    @Test
    void wrapsWhenTheGraveAccentExtendsPastTheFinalAccent() {
        assertWrapsStackedAccents("x\u0300\u0301");
    }

    @Test
    void wrapsWhenTheCaronExtendsPastTheFinalAccent() {
        assertWrapsStackedAccents("W\u030C\u0301");
    }

    private static void assertWrapsStackedAccents(String word) {
        TextBox box = narrowTextBox();
        box.setWordWrap(true);
        box.setWidth(160);
        try (Font font = fixtureFont(box)) {
            List<Glyph> unwrapped = layout(box, font, "A " + word);
            float earlierRight = unwrapped.get(unwrapped.size() - 2).right();
            float lastRight = unwrapped.get(unwrapped.size() - 1).right();
            assertTrue(earlierRight > lastRight);

            float realWidth = (earlierRight + lastRight) * 0.5f - 10;
            box.setWidth(realWidth * 2);

            List<Glyph> explicit = layout(box, font, "A \n" + word);
            List<Glyph> automatic = layout(box, font, "A " + word);
            assertEquals(List.of(36f, 56f), automatic.stream().map(Glyph::baseline).distinct().toList());
            assertEquals(explicit, automatic);
        }
    }

    private static TextBox narrowTextBox() {
        GameManager manager = new GameManager();
        MultiLanguageStructure texts = new MultiLanguageStructure();
        texts.putText(MultiLanguageStructure.ENGLISH, "text-box-test", "Text box layout");
        texts.setCurrentLanguage(MultiLanguageStructure.ENGLISH);
        manager.getDataCenter().setTextStructure(texts);
        Font.PUT_FONT_LOADER_TTF_FILE.apply(manager);
        GameWindow window = new GameWindow(manager);
        window.setLogicWindowSize(200, 100);
        window.setRealWindowSize(100, 80);
        TextBox box = new TextBox(window);
        box.init(20, 25, 2, 60);
        box.setCharHeight(25);
        return box;
    }

    private static Font fixtureFont(TextBox box) {
        Path assets = Path.of("resources");
        if (!Files.isDirectory(assets)) {
            assets = Path.of("../../resources").normalize();
        }
        Path asset = assets.resolve("www/fonts/SourceHanSans-Normal.ttc");
        assertTrue(Files.isRegularFile(asset), asset.toString());
        Font font = box.getGameWindow().getGameManager().getResourceManager()
                .fetchResource(Font.class, Font.STRING_TTF_FILE, asset.toUri().toString());
        assertNotNull(font);
        return font;
    }

    private static List<Glyph> layout(TextBox box, Font font, String text) {
        box.setContentString(text);
        List<Glyph> glyphs = new ArrayList<>();
        box.layoutText(box.getContentString(), font, (page, left, baseline, scale, quad) ->
                glyphs.add(new Glyph(page, left + quad.x0() * scale, left + quad.x1() * scale, baseline)));
        return glyphs;
    }

    private record Glyph(int page, float left, float right, float baseline) { }
}
