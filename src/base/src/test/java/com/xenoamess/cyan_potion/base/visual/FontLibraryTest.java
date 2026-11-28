package com.xenoamess.cyan_potion.base.visual;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.memory.ResourceManager;
import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.lwjgl.stb.STBTTAlignedQuad;
import org.lwjgl.system.MemoryStack;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FontLibraryTest {
    @Test
    void asciiKeysShareOneResourcePerFileWithoutChangingTheCurrentFont() {
        GameManager game = gameWithFonts();
        try (ResourceManager resources = game.getResourceManager()) {
            FontLibrary library = game.getFontLibrary();
            assertSame(library, game.getFontLibrary());
            assertEquals(0, resources.usage().residentResources());
            assertTrue(library.entries().stream().anyMatch(entry -> entry.id().equals("plangothic-p2")));
            Font previous = Font.getCurrentFont();
            Font serif = library.resolve("source-han-serif");
            assertSame(serif, library.resolve(" SOURCE HAN SERIF "));
            assertSame(library.resolve("maple-mono-cn"), library.resolve("Maple Mono CN"));
            assertFalse(serif.isInMemory());

            Font title = library.load("smiley-sans");
            assertSame(serif, library.load("source-han-serif"));
            assertNotSame(serif, title);
            assertSame(previous, Font.getCurrentFont());
            assertTrue(serif.isInMemory() && title.isInMemory());
            assertThrows(IllegalArgumentException.class, () -> library.load("unknown font"));
            serif.close();
            assertSame(serif, library.load("Source Han Serif"));
            assertTrue(title.isInMemory());
        }
    }

    @Test
    void localizedDisplayTextDoesNotBecomeALoadingKey() {
        GameManager game = gameWithFonts();
        try (ResourceManager resources = game.getResourceManager()) {
            FontLibrary library = game.getFontLibrary();
            assertTrue(library.entries().stream().anyMatch(entry -> entry.name().equals("思源宋体")));
            assertThrows(IllegalArgumentException.class, () -> library.resolve("思源宋体"));
            assertThrows(IllegalArgumentException.class, () -> library.resolve("思源宋體"));
            assertThrows(IllegalArgumentException.class, () -> library.resolve("LXGW Wen\u212Aai"));
        }
    }

    @Test
    void densePagesRetainGlyphsThatDidNotFitTheOriginalAtlas() {
        GameManager game = gameWithFonts();
        try (ResourceManager resources = game.getResourceManager();
                MemoryStack stack = MemoryStack.stackPush()) {
            for (String id : List.of("genyo-gothic", "genryu-min")) {
                Font font = game.getFontLibrary().load(id);
                var x = stack.floats(0);
                var y = stack.floats(0);
                STBTTAlignedQuad quad = STBTTAlignedQuad.malloc(stack);
                for (int codePoint : "丁七万上下中".codePoints().toArray()) {
                    x.put(0, 0);
                    assertEquals(codePoint / Font.EACH_CHAR_NUM, font.writeGlyphQuad(codePoint, x, y, quad));
                    assertTrue(quad.x1() > quad.x0() && quad.y1() > quad.y0() && x.get(0) > 0,
                            () -> id + " U+" + Integer.toHexString(codePoint));
                    assertTrue(quad.s0() >= 0 && quad.s1() <= 1 && quad.t0() >= 0 && quad.t1() <= 1);
                }
            }
        }
    }

    @Test
    void validatesCatalogKeysAndFileBasenames(@TempDir Path directory) throws Exception {
        Path catalog = directory.resolve("catalog.json");
        try (ResourceManager resources = new ResourceManager(null)) {
            String resourceDirectory = directory.toUri().toString();
            Files.writeString(catalog, """
                    [{"id":"one","name":"字体","file":"one.ttf"},
                     {"id":"two","name":"字体","file":"two.ttf"}]
                    """);
            assertEquals(2, new FontLibrary(resources, resourceDirectory).entries().size());
            Files.writeString(catalog, """
                    [{"id":"one","name":"字体","file":"one.ttf","aliases":["TITLE FONT"]},
                     {"id":"two","name":"Another Font","file":"two.ttf","aliases":["title font"]}]
                    """);
            assertThrows(IllegalArgumentException.class, () -> new FontLibrary(resources, resourceDirectory));
            Files.writeString(catalog, """
                    [{"id":"one","name":"字体","file":"one.ttf","aliases":["字体"]}]
                    """);
            assertThrows(IllegalArgumentException.class, () -> new FontLibrary(resources, resourceDirectory));
            Files.writeString(catalog, """
                    [{"id":"one","name":"字体","file":"../one.ttf"}]
                    """);
            assertThrows(IllegalStateException.class, () -> new FontLibrary(resources, resourceDirectory));
            Files.writeString(catalog, """
                    [{"id":"one","name":"字体","file":"字体.ttf"}]
                    """);
            assertThrows(IllegalStateException.class, () -> new FontLibrary(resources, resourceDirectory));
        }
    }

    private static GameManager gameWithFonts() {
        GameManager game = new GameManager();
        GameSettings settings = new GameSettings(null);
        settings.setDefaultResourcesFolderPath(DrawTextStructTest.assetsPath().toAbsolutePath().toUri().toString());
        game.getDataCenter().setGameSettings(settings);
        Font.PUT_FONT_LOADER_TTF_FILE.apply(game);
        return game;
    }
}
