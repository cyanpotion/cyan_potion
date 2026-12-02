package com.xenoamess.cyan_potion.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

/** Implemented by a game. The bridge invokes these methods on the automation queue owner. */
public interface AutomationTarget {
    JsonNode state();
    List<Command> commands();

    /** Checks whether the name occurs in the current command catalog, without validating its arguments. */
    default boolean supportsCommand(String name) {
        for (Command command : commands()) {
            if (command.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Executes a command and returns its JSON result, or {@code null} for a successful command without data. */
    JsonNode execute(String command, JsonNode arguments);

    /** Captures the current frame and returns its PNG bytes. */
    byte[] screenshot() throws Exception;

    /**
     * Captures the current frame on the queue owner for later PNG encoding.
     * An override must hand off detached pixels so the encoder can run without the game state or graphics context.
     * The bridge can share the result among consecutive requests for the same rendered frame.
     *
     * @return the prepared frame's encoder
     * @throws Exception if the current frame cannot be captured
     */
    default PreparedScreenshot prepareScreenshot() throws Exception {
        byte[] png = screenshot().clone();
        return () -> png;
    }

    /** A prepared frame detached from the automation queue owner. */
    @FunctionalInterface
    interface PreparedScreenshot {
        /**
         * Encodes the frame on the requesting HTTP worker.
         *
         * @return the PNG bytes
         * @throws Exception if PNG encoding fails
         */
        byte[] encodePng() throws Exception;
    }

    record Command(String name, String description, JsonNode inputSchema) { }
}
