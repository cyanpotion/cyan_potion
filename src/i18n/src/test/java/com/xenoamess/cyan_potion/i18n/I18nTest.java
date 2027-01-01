package com.xenoamess.cyan_potion.i18n;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class I18nTest {
    @TempDir Path root;

    private Path write(String file, String content) throws IOException {
        Path path = root.resolve(file);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, content);
    }

    private I18n load(List<String> warnings, String... preferences) throws IOException {
        return new I18n(reload -> {
            var builder = new Catalog.Builder().put("en", "title", "Engine", "builtin");
            for (String layer : List.of("game", "mod", "user")) {
                JsonPacks.read(builder, root.resolve(layer), !layer.equals("game"), reload ? null : warnings::add);
            }
            return builder.build();
        }, preferences);
    }

    @Test
    void perKeyFallbackHonorsLayerOrderAndExplicitEmptyValues() throws Exception {
        write("game/languages.json", """
                {"defaultLanguage":"en","languages":{
                  "en":{}, "zh-CN":{"name":"简体中文","font":"cjk","fallback":["zh-TW"]},
                  "zh-TW":{"fallback":["zh-CN","en"]}}}
                """);
        write("game/en/ui.json", """
                {"title":"Game","exit":"Exit","play":"Play"}
                """);
        write("game/zh-CN/ui.json", """
                {"title":"游戏","play":"开始","empty":"placeholder"}
                """);
        write("mod/zh-CN/extra/menu.json", """
                {"play":"冒险","empty":""}
                """);
        Path path = write("user/zh-CN/ui.json", """
                {"title":"我的游戏"}
                """);
        write("user/en/ui.json", """
                {"play":"Adventure","exit":"Quit"}
                """);
        I18n i18n = load(new ArrayList<>(), "unknown", "zh_cn", "en");
        assertEquals(List.of("zh-CN", "zh-TW", "en"), i18n.lookupOrder());
        assertEquals("简体中文", i18n.settings().name());
        assertEquals("cjk", i18n.settings().font());
        assertFalse(i18n.settings().wordWrap());
        assertEquals("我的游戏", i18n.get("title"));
        assertEquals(path.toString(), i18n.resolve("title").source());
        assertEquals("冒险", i18n.get("play"));
        assertEquals("", i18n.get("empty"));
        assertEquals("Quit", i18n.get("exit"));
        assertEquals("[absent]", i18n.get("absent"));
        assertEquals("[absent]", i18n.get("absent"));
        assertEquals(1, i18n.missing().size());
        assertFalse(i18n.setLanguage("xx"));
        assertTrue(i18n.setLanguage("en-US"));
        assertTrue(i18n.settings().wordWrap());
        i18n.setShowKeys(true);
        assertEquals("Game [title]", i18n.get("title"));
    }

    @Test
    void startupSkipsBrokenFilesAndReloadOnlyPublishesCompletePacks() throws Exception {
        write("game/en/ui.json", "{\"title\":\"Game\"}");
        var warnings = new ArrayList<String>();
        Path broken = write("user/en/ui.json", "{\"title\":\"Partial\",\"bad\":42}");
        I18n i18n = load(warnings);
        assertEquals("Game", i18n.get("title"));
        assertTrue(warnings.get(0).contains(broken.toString()));
        Files.writeString(broken, "{\"title\":\"Override\"}");
        i18n.reload();
        assertEquals("Override", i18n.get("title"));
        long revision = i18n.revision();
        for (String invalid : List.of("{", "{\"a\":\"b\",\"a\":\"c\"}", "{} {}", "null")) {
            Files.writeString(broken, invalid);
            assertThrows(IOException.class, i18n::reload);
            assertEquals(revision, i18n.revision());
            assertEquals("Override", i18n.get("title"));
        }
        Files.delete(broken);
        write("user/languages.json", """
                {"languages":{"x-pirate":{"name":"Pirate","fallback":["en"],"wordWrap":false}}}
                """);
        write("user/x-pirate/ui.json", "{\"title\":\"Ahoy\"}");
        i18n.reload();
        assertTrue(i18n.setLanguage("x-pirate"));
        assertEquals("Ahoy", i18n.get("title"));
        assertFalse(i18n.settings().wordWrap());
        Path other = write("user/x-pirate/other.json", "{\"title\":\"Again\"}");
        assertTrue(assertThrows(IOException.class, i18n::reload).getMessage().contains(other.toString()));
        assertEquals("Ahoy", i18n.get("title"));
    }

    @Test
    void badUserManifestCannotReplaceTheGameDefaultOrLeakPartialMetadata() throws Exception {
        write("game/en/ui.json", "{\"title\":\"Game\"}");
        write("user/languages.json", """
                {"defaultLanguage":"missing","languages":{"en":{"font":"oops"}}}
                """);
        var warnings = new ArrayList<String>();
        I18n i18n = load(warnings);
        assertEquals("", i18n.settings().font());
        assertEquals(1, warnings.size());
        assertThrows(IOException.class, i18n::reload);
        assertEquals("Game", i18n.get("title"));
    }

    @Test
    void invalidPlayerPatternUsesTheNextReadableLanguageForBoundText() {
        var texts = new I18n(new Catalog.Builder()
                .put("en", "name", "Hello {who}", "original")
                .put("de", "name", "{who", "mod").build());
        var binding = new LocalizedText("name", "who", "Sam");
        texts.setLanguage("de");
        assertEquals("Hello Sam", binding.resolve(texts));
        assertEquals("{who", texts.get("name"));
        var other = new I18n(new Catalog.Builder().put("en", "name", "Hi {who}", "fixture").build());
        assertEquals("Hi Sam", binding.resolve(other));
    }

    @Test
    void formatsUsingTheResolvedLanguageAndAuditsArgumentNames() {
        var i18n = new I18n(new Catalog.Builder()
                .put("en", "loot", "{name} got {n, plural, one{# coin} other{# coins}}", "game")
                .put("en", "hello", "Hello {name}", "game")
                .put("fr", "hello", "Salut {who}", "mod")
                .put("fr", "bad", "{broken", "mod").build());
        assertTrue(i18n.setLanguage("fr"));
        assertEquals("Sam got 1 coin", i18n.format("loot", "n", 1, "name", "Sam"));
        assertEquals("Sam got 2 coins", i18n.format("loot", Map.of("n", 2, "name", "Sam")));
        assertEquals("Salut {who}", i18n.get("hello"));
        assertThrows(IllegalArgumentException.class, () -> i18n.format("hello", "who"));
        assertEquals(3, i18n.audit().size());
    }
}
