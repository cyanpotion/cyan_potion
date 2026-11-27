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

package com.xenoamess.cyan_potion.base.io;

import org.apache.commons.lang3.SystemUtils;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for FilePathUtil path normalization.
 *
 * @author XenoAmess
 * @version 0.167.4
 */
public class PathUtilTest {

    @Test
    public void testNormalizeNull() {
        assertNull(FilePathUtil.normalize((String) null));
        assertNull(FilePathUtil.normalize((File) null));
        assertNull(FilePathUtil.normalize((java.nio.file.Path) null));
    }

    @Test
    public void testNormalizeForwardSlash() {
        String input = "path/to/file.txt";
        String result = FilePathUtil.normalize(input);
        assertEquals("path/to/file.txt", result);
    }

    @Test
    public void testNormalizeBackslash() {
        String input = "path\\to\\file.txt";
        String result = FilePathUtil.normalize(input);
        assertEquals("path/to/file.txt", result);
    }

    @Test
    public void testNormalizeMixedSeparators() {
        String input = "path/to\\file.txt";
        String result = FilePathUtil.normalize(input);
        assertEquals("path/to/file.txt", result);
    }

    @Test
    public void testNormalizeTrailingSlash() {
        String input = "path/to/dir/";
        String result = FilePathUtil.normalize(input);
        assertEquals("path/to/dir", result);
    }

    @Test
    public void testNormalizeRootPath() {
        String input = "/";
        String result = FilePathUtil.normalize(input);
        assertEquals("/", result);
    }

    @Test
    public void testNormalizeWindowsDriveRoot() {
        assertEquals("C:/", FilePathUtil.normalize("C:\\"));
        assertEquals("z:/", FilePathUtil.normalize("z:/"));
    }

    @Test
    public void testNormalizeWindowsPath() {
        String input = "C:\\Users\\test\\file.txt";
        String result = FilePathUtil.normalize(input);
        assertEquals("C:/Users/test/file.txt", result);
    }

    @Test
    public void testNormalizeFromFile() {
        File file = new File(new File("path", "to"), "file.txt");
        String result = FilePathUtil.normalize(file);
        // The result depends on the OS, but backslashes should be converted
        assertNotNull(result);
        assertFalse(result.contains("\\"));
    }

    @Test
    public void testNormalizeFromPath() {
        java.nio.file.Path path = Paths.get("path").resolve("to").resolve("file.txt");
        String result = FilePathUtil.normalize(path);
        // The result depends on the OS, but backslashes should be converted
        assertNotNull(result);
        assertFalse(result.contains("\\"));
    }

    @Test
    public void testIsAbsolutePathUnix() {
        assertTrue(FilePathUtil.isAbsolutePath("/home/user/file.txt"));
        assertTrue(FilePathUtil.isAbsolutePath("/"));
    }

    @Test
    public void testIsAbsolutePathWindows() {
        assertTrue(FilePathUtil.isAbsolutePath("C:/Users/file.txt"));
        assertTrue(FilePathUtil.isAbsolutePath("C:\\Users\\file.txt"));
        assertTrue(FilePathUtil.isAbsolutePath("C:/"));
        assertTrue(FilePathUtil.isAbsolutePath("z:\\"));
        assertFalse(FilePathUtil.isAbsolutePath("C:"));
        assertFalse(FilePathUtil.isAbsolutePath("c:file.txt"));
        assertFalse(FilePathUtil.isAbsolutePath("\u00e9:/file.txt"));
    }

    @Test
    public void testIsAbsolutePathWindowsUnc() {
        assertTrue(FilePathUtil.isAbsolutePath("\\\\server\\share"));
        assertTrue(FilePathUtil.isAbsolutePath("\\\\server\\share\\file.txt"));
        assertTrue(FilePathUtil.isAbsolutePath("\\/server/share"));
        assertTrue(FilePathUtil.isAbsolutePath("\\\\\\server\\\\share"));
        assertTrue(FilePathUtil.isAbsolutePath("//server/share"));
        assertFalse(FilePathUtil.isAbsolutePath("\\\\server"));
        assertFalse(FilePathUtil.isAbsolutePath("\\\\server\\\\"));
        assertFalse(FilePathUtil.isAbsolutePath("\\\\\\"));
        assertFalse(FilePathUtil.isAbsolutePath("\\file.txt"));
    }

    @Test
    public void testIsAbsolutePathRelative() {
        assertFalse(FilePathUtil.isAbsolutePath("relative/path.txt"));
        assertFalse(FilePathUtil.isAbsolutePath("./file.txt"));
        assertFalse(FilePathUtil.isAbsolutePath("../file.txt"));
    }

    @Test
    public void testIsAbsolutePathNull() {
        assertFalse(FilePathUtil.isAbsolutePath(null));
        assertFalse(FilePathUtil.isAbsolutePath(""));
    }

    @Test
    public void testGetConfigDir() {
        String configDir = FilePathUtil.getConfigDir();
        assertNotNull(configDir);
        assertTrue(configDir.endsWith("cyan_potion"));
        assertFalse(configDir.contains("\\"));
    }

    @Test
    public void testGetDataDir() {
        String dataDir = FilePathUtil.getDataDir();
        assertNotNull(dataDir);
        assertTrue(dataDir.endsWith("cyan_potion"));
        assertFalse(dataDir.contains("\\"));
    }

    @Test
    public void testXdgDirectoriesRequireAbsoluteOverrides(@TempDir Path tempDirectory)
            throws IOException, InterruptedException {
        String config = "XDG_CONFIG_HOME";
        String data = "XDG_DATA_HOME";
        String defaultConfig = "/home/path-probe/.config/cyan_potion";
        String defaultData = "/home/path-probe/.local/share/cyan_potion";
        verifyXdgDirectories(tempDirectory, Map.of(), defaultConfig, defaultData);
        verifyXdgDirectories(tempDirectory, Map.of(config, "", data, ""), defaultConfig, defaultData);
        verifyXdgDirectories(tempDirectory, Map.of(config, "relative/config", data, "C:/data"),
                defaultConfig, defaultData);
        verifyXdgDirectories(tempDirectory, Map.of(config, "/override config/", data, "/"),
                "/override config/cyan_potion", "/cyan_potion");
        verifyXdgDirectories(tempDirectory, Map.of(config, "/etc/custom", data, "./relative"),
                "/etc/custom/cyan_potion", defaultData);
    }

    private static void verifyXdgDirectories(Path tempDirectory, Map<String, String> overrides,
                                             String expectedConfig, String expectedData)
            throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty("java.home"), "bin", SystemUtils.IS_OS_WINDOWS ? "java.exe" : "java");
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var builder = new ProcessBuilder(java.toString(), "-Dos.name=Linux", "-Duser.home=/home/path-probe",
                "-Djava.io.tmpdir=" + tempDirectory, "-cp", classpath, XdgDirectoryProbe.class.getName(),
                expectedConfig, expectedData);
        Map<String, String> environment = builder.environment();
        environment.remove("XDG_CONFIG_HOME");
        environment.remove("XDG_DATA_HOME");
        environment.putAll(overrides);
        Path log = tempDirectory.resolve("xdg-probe.log");
        Process probe = builder.redirectErrorStream(true).redirectOutput(log.toFile()).start();
        if (!probe.waitFor(30, TimeUnit.SECONDS)) {
            probe.destroyForcibly();
            fail("The XDG directory probe timed out");
        }
        assertEquals(0, probe.exitValue(), Files.readString(log));
    }

    public static final class XdgDirectoryProbe {
        public static void main(String[] args) {
            var expected = List.of(args);
            var observed = List.of(FilePathUtil.getConfigDir(), FilePathUtil.getDataDir());
            if (!observed.equals(expected)) {
                throw new AssertionError("Expected " + expected + " but got " + observed);
            }
        }
    }

    @Test
    public void testEnsureDirectoryExists() {
        String testDir = System.getProperty("java.io.tmpdir") + "/cyan_potion_test_" + System.currentTimeMillis();
        assertTrue(FilePathUtil.ensureDirectoryExists(testDir));
        
        // Cleanup
        File dir = new File(testDir);
        dir.delete();
    }

    @Test
    public void testEnsureDirectoryExistsNull() {
        assertFalse(FilePathUtil.ensureDirectoryExists(null));
    }
}
