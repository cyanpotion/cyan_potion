package com.xenoamess.cyan_potion.i18n;

import java.util.Objects;

/** A widget's translation binding. Resolve on its UI thread, and replace the binding when arguments change. */
public final class LocalizedText {
    private final String key;
    private final Object[] arguments;
    private I18n source;
    private long revision;
    private String value;

    public LocalizedText(String key, Object... arguments) {
        this.key = Objects.requireNonNull(key);
        this.arguments = arguments.clone();
    }

    public String key() {
        return key;
    }

    public String resolve(I18n texts) {
        if (texts == null) return "[" + key + "]";
        long current = texts.revision();
        if (source != texts || revision != current) {
            value = arguments.length == 0 ? texts.get(key) : texts.format(key, arguments);
            source = texts;
            revision = current;
        }
        return value;
    }
}
