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

import com.fasterxml.jackson.annotation.JsonIgnore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.awt.HeadlessException;
import java.awt.Toolkit;
import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.io.Reader;
import java.io.StringWriter;
import java.util.Arrays;

/**
 * <p>ClipboardUtil class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
public class ClipboardUtil {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(ClipboardUtil.class);

    /**
     * Don't let anyone instantiate this class.
     */
    private ClipboardUtil() {
        //shall never
    }

    /**
     * <p>setText.</p>
     *
     * @param text text
     */
    public static void setText(String text) {
        Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
        Transferable trans = new StringSelection(text);
        clipboard.setContents(trans, null);
    }

    /**
     * <p>getText.</p>
     *
     * @return return
     */
    public static String getText() {
        try {
            Clipboard clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            return getText(clipboard.getContents(null));
        } catch (HeadlessException | IllegalStateException | SecurityException unavailable) {
            return "";
        }
    }

    static String getText(Transferable contents) {
        if (contents == null) {
            return "";
        }
        try {
            if (contents.isDataFlavorSupported(DataFlavor.stringFlavor)) {
                Object data = contents.getTransferData(DataFlavor.stringFlavor);
                if (data instanceof String text) {
                    return text;
                }
            }
        } catch (UnsupportedFlavorException | IOException | IllegalArgumentException failure) {
            LOGGER.warn("Cannot read clipboard string", failure);
        }

        try {
            DataFlavor[] plainTextFlavors = Arrays.stream(contents.getTransferDataFlavors())
                    .filter(flavor -> flavor.isMimeTypeEqual("text/plain") && flavor.isFlavorTextType())
                    .toArray(DataFlavor[]::new);
            DataFlavor plainText = DataFlavor.selectBestTextFlavor(plainTextFlavors);
            if (plainText != null) {
                try (Reader reader = plainText.getReaderForText(contents)) {
                    StringWriter text = new StringWriter();
                    reader.transferTo(text);
                    return text.toString();
                }
            }
        } catch (UnsupportedFlavorException | IOException | IllegalArgumentException failure) {
            LOGGER.warn("Cannot read clipboard text", failure);
        }
        return "";
    }
}
