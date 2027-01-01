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

package com.xenoamess.cyan_potion.base.console;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.events.EmptyEvent;
import com.xenoamess.cyan_potion.base.events.Event;
import lombok.Data;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;

/**
 * <p>ConsoleEvent class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
@Data
public class ConsoleEvent implements Event {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(ConsoleEvent.class);

    private static class EmptyConsoleEvent extends ConsoleEvent implements EmptyEvent {
        EmptyConsoleEvent() {
            super("");
        }

        @Override
        public Set<Event> apply(GameManager gameManager) {
            return null;
        }
    }

    /**
     * use this instead of null for safety.
     *
     * @see EmptyEvent
     */
    public static final ConsoleEvent EMPTY = new ConsoleEvent.EmptyConsoleEvent();

    private final String command;

    /**
     * <p>Constructor for ConsoleEvent.</p>
     *
     * @param command command
     */
    public ConsoleEvent(String command) {
        super();
        this.command = command;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Set<Event> apply(GameManager gameManager) {
        if (gameManager.getDataCenter().isDebugEnabled()) {
            LOGGER.debug("{}", this);
            var texts = gameManager.getI18n();
            if (texts != null && command.startsWith("i18n.")) {
                String[] parts = command.strip().split("\\s+", 2);
                String argument = parts.length == 2 ? parts[1] : "";
                switch (parts[0]) {
                    case "i18n.reload" -> gameManager.reloadTranslations();
                    case "i18n.language" -> {
                        if (!argument.isEmpty() && !texts.setLanguage(argument)) {
                            LOGGER.warn("Unknown language {}", argument);
                        }
                        LOGGER.info("Language {} in {}", texts.language(), texts.catalog().languages().keySet());
                    }
                    case "i18n.showKeys" -> texts.setShowKeys(!texts.showKeys());
                    case "i18n.missing" -> LOGGER.info("Missing translations {}", texts.missing());
                    case "i18n.audit" -> texts.audit().forEach(LOGGER::warn);
                    case "i18n.source" -> LOGGER.info("{} = {}", argument, texts.resolve(argument));
                    default -> LOGGER.warn("Unknown translation command {}", parts[0]);
                }
            }
        }
        return new HashSet<>();
    }

}
