package com.xenoamess.cyan_potion.base.io;

import org.junit.jupiter.api.Test;

import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.util.Map;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ClipboardUtilTest {
    private static final DataFlavor PLAIN_READER =
            new DataFlavor("text/plain;class=java.io.Reader", "Plain text reader");
    private static final DataFlavor PLAIN_UTF8 =
            new DataFlavor("text/plain;charset=UTF-8;class=java.io.InputStream", "UTF-8 plain text");

    @Test
    void readsAPlainTextReaderFromTheClipboard() {
        String text = "\u4E2D\uD842\uDFB7";
        assertEquals(text, readClipboard(Map.of(PLAIN_READER, new StringReader(text))));
    }

    @Test
    void decodesAPlainUtf8StreamFromTheClipboard() {
        String text = "Text \u4E2D\uD842\uDFB7";
        assertEquals(text, readClipboard(Map.of(PLAIN_UTF8, new ByteArrayInputStream(text.getBytes(UTF_8)))));
    }

    @Test
    void prefersTheStringFlavorWhenBothAreAvailable() {
        assertEquals("preferred", readClipboard(Map.of(
                DataFlavor.stringFlavor, "preferred", PLAIN_READER, new StringReader("fallback"))));
    }

    @Test
    void fallsBackToPlainTextWhenTheStringTransferFails() {
        String text = "Text \u4E2D\uD842\uDFB7";
        assertEquals(text, readClipboard(Map.of(
                DataFlavor.stringFlavor, new IOException("Clipboard string is unavailable"),
                PLAIN_UTF8, new ByteArrayInputStream(text.getBytes(UTF_8)))));
    }

    @Test
    void returnsEmptyTextForHtmlOrAnEmptyClipboard() {
        DataFlavor html = new DataFlavor("text/html;class=java.io.Reader", "HTML reader");
        assertEquals("", readClipboard(Map.of(html, new StringReader("<b>text</b>"))));
        assertEquals("", ClipboardUtil.getText(new Clipboard("empty").getContents(null)));
    }

    @Test
    void returnsEmptyTextWhenPlainTextDataHasTheWrongType() {
        assertEquals("", readClipboard(Map.of(PLAIN_READER, 42)));
    }

    private static String readClipboard(Map<DataFlavor, ?> values) {
        Clipboard clipboard = new Clipboard("test");
        clipboard.setContents(new Transferable() {
            @Override
            public DataFlavor[] getTransferDataFlavors() {
                return values.keySet().toArray(DataFlavor[]::new);
            }

            @Override
            public boolean isDataFlavorSupported(DataFlavor flavor) {
                return values.containsKey(flavor);
            }

            @Override
            public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException, IOException {
                if (!isDataFlavorSupported(flavor)) {
                    throw new UnsupportedFlavorException(flavor);
                }
                Object value = values.get(flavor);
                if (value instanceof IOException failure) {
                    throw failure;
                }
                return value;
            }
        }, null);
        return ClipboardUtil.getText(clipboard.getContents(null));
    }
}
