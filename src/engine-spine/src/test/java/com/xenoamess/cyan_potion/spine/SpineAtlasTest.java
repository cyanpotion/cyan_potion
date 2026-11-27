package com.xenoamess.cyan_potion.spine;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.GdxRuntimeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpineAtlasTest {
    private static final String PAGE_NAME = "caf\u00e9.png";
    private static final String REGION_NAME = "t\u00eate-\uFFFD";
    private static final String LEGACY_ENCODING = "windows-1252";

    @TempDir
    Path directory;

    @Test
    void readsUtf8AtlasNamesWithAWindowsDefaultCharset() throws IOException, InterruptedException {
        verifyUtf8Atlas("");
    }

    @Test
    void skipsUtf8BomBeforeTheFirstPageName() throws IOException, InterruptedException {
        verifyUtf8Atlas("\uFEFF");
    }

    @Test
    void skipsUtf8BomBeforeALeadingBlankLine() throws IOException, InterruptedException {
        verifyUtf8Atlas("\uFEFF\r\n");
    }

    @Test
    void reportsMalformedUtf8AtTheAtlasPath() throws IOException {
        String content = """
            page.png
            size: 2, 2
            filter: Nearest, Nearest
            region-?
              bounds: 0, 0, 2, 2
            """;
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        bytes[content.indexOf('?')] = (byte) 0xff;
        Path atlas = Files.write(directory.resolve("malformed.atlas"), bytes);

        var failure = assertThrows(GdxRuntimeException.class, () -> SpineRenderer.readAtlasData(atlas));
        assertEquals("Invalid UTF-8 in Spine atlas " + new FileHandle(atlas.toFile()).path(), failure.getMessage());
        assertInstanceOf(MalformedInputException.class, failure.getCause());
    }

    private void verifyUtf8Atlas(String prefix) throws IOException, InterruptedException {
        var image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        assertTrue(ImageIO.write(image, "png", directory.resolve(PAGE_NAME).toFile()));
        Path atlas = Files.writeString(directory.resolve("texture.atlas"), prefix + """
            %s
            size: 2, 2
            filter: Nearest, Nearest
            %s
              bounds: 0, 0, 2, 2
            """.formatted(PAGE_NAME, REGION_NAME), StandardCharsets.UTF_8);
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path output = directory.resolve("atlas-probe.log");
        Process probe = new ProcessBuilder(java.toString(), "-Dfile.encoding=" + LEGACY_ENCODING,
            "-Djava.awt.headless=true", "-Djava.io.tmpdir=" + directory, "-cp", System.getProperty("java.class.path"),
            AtlasProbe.class.getName(), atlas.toString())
            .redirectErrorStream(true)
            .redirectOutput(output.toFile())
            .start();
        try {
            assertTrue(probe.waitFor(30, TimeUnit.SECONDS), "The atlas reader subprocess timed out");
            assertEquals(0, probe.exitValue(), new String(Files.readAllBytes(output), StandardCharsets.UTF_8));
        } finally {
            if (probe.isAlive()) {
                probe.destroyForcibly();
            }
        }
    }

    public static final class AtlasProbe {
        public static void main(String[] args) {
            assertEquals(Charset.forName(LEGACY_ENCODING), Charset.defaultCharset());
            var atlas = SpineRenderer.readAtlasData(Path.of(args[0]));
            var pageFile = atlas.getPages().first().textureFile;
            assertAll(
                () -> assertEquals(1, atlas.getPages().size),
                () -> assertEquals(1, atlas.getRegions().size),
                () -> assertEquals(PAGE_NAME, pageFile.name()),
                () -> assertTrue(pageFile.exists(), "The atlas page image must resolve relative to the atlas"),
                () -> assertEquals(REGION_NAME, atlas.getRegions().first().name));
        }
    }
}
