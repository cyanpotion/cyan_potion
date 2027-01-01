package com.xenoamess.cyan_potion.base.localization;

import com.xenoamess.cyan_potion.base.setting_file.GameSettings;
import com.xenoamess.cyan_potion.i18n.I18n;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.HashMap;
import java.util.Map;

/** Optional development poller. The game's worker executor owns the schedule and cancels it on shutdown. */
public final class TranslationWatcher implements Runnable {
    private static final Logger LOG = LoggerFactory.getLogger(TranslationWatcher.class);
    private final GameSettings settings;
    private final I18n texts;
    private Map<Path, Stamp> previous;
    private boolean scanFailed;

    private record Stamp(long size, FileTime modified, Object fileKey) {
        Stamp(BasicFileAttributes attributes) {
            this(attributes.size(), attributes.lastModifiedTime(), attributes.fileKey());
        }
    }

    public TranslationWatcher(GameSettings settings, I18n texts) throws IOException {
        this.settings = settings;
        this.texts = texts;
        previous = scan();
    }

    @Override
    public void run() {
        Map<Path, Stamp> next;
        try {
            next = scan();
        } catch (IOException | RuntimeException failure) {
            if (!scanFailed) LOG.warn("Cannot scan translation files", failure);
            scanFailed = true;
            return;
        }
        if (!scanFailed && previous.equals(next)) return;
        scanFailed = false;
        previous = next;
        try {
            texts.reload();
        } catch (IOException | RuntimeException failure) {
            LOG.warn("Cannot reload translations, waiting for the next edit", failure);
        }
    }

    private Map<Path, Stamp> scan() throws IOException {
        Map<Path, Stamp> result = new HashMap<>();
        for (var layer : GameLanguages.layers(settings)) {
            Path root = layer.root();
            if (layer.optional() && Files.notExists(root)) continue;
            if (layer.legacy()) {
                result.put(root, new Stamp(Files.readAttributes(root, BasicFileAttributes.class)));
                continue;
            }
            try (var files = Files.find(root, Integer.MAX_VALUE, (file, attributes) ->
                    attributes.isRegularFile() && file.toString().endsWith(".json"))) {
                for (var file : files.toList()) {
                    result.put(file, new Stamp(Files.readAttributes(file, BasicFileAttributes.class)));
                }
            }
        }
        return result;
    }
}
