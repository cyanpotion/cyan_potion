package com.xenoamess.cyan_potion.base;

import com.xenoamess.commons.version.Version;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PackageVersionTest {
    @Test
    void reportsTheBuiltVersion() {
        String version = PackageVersion.VERSION.toString();

        assertNotEquals(Version.VERSION_MISSING, version);
        assertFalse(version.isBlank() || version.contains("${"), () -> "Unresolved package version: " + version);
    }
}
