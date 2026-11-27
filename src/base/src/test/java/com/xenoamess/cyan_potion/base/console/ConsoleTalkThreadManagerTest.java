package com.xenoamess.cyan_potion.base.console;

import com.xenoamess.cyan_potion.base.GameManager;
import com.xenoamess.cyan_potion.base.events.Event;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConsoleTalkThreadManagerTest {
    @Test
    void dispatchesUtf8LinesAcrossReadsAndIgnoresUnterminatedLineAtEof() throws Exception {
        TestGameManager game = new TestGameManager();
        try (ConsoleTalkThreadManager console = new ConsoleTalkThreadManager(game, 0)) {
            console.init();
            InetSocketAddress address = console.localAddress();
            assertTrue(address.getAddress().isLoopbackAddress());

            try (Socket client = connect(address)) {
                String firstLine = "a".repeat(4095) + "\u82f1\ud83d\ude80";
                byte[] input = (firstLine + "\r\nsecond\nunfinished").getBytes(StandardCharsets.UTF_8);
                client.getOutputStream().write(input, 0, 4096);
                client.getOutputStream().write(input, 4096, input.length - 4096);
                client.shutdownOutput();

                assertEquals(firstLine, game.commands.poll(5, TimeUnit.SECONDS));
                assertEquals("second", game.commands.poll(5, TimeUnit.SECONDS));
                assertEquals(-1, client.getInputStream().read());
                assertTrue(game.commands.isEmpty());
            }
        }
    }

    @Test
    void closesAcceptedConnectionsAndCanListenAgain() throws Exception {
        TestGameManager game = new TestGameManager();
        try (ConsoleTalkThreadManager console = new ConsoleTalkThreadManager(game, 0)) {
            console.init();
            try (Socket idle = connect(console.localAddress()); Socket active = connect(console.localAddress())) {
                sendLine(idle, "idle");
                assertEquals("idle", game.commands.poll(5, TimeUnit.SECONDS));
                sendLine(active, "active");
                assertEquals("active", game.commands.poll(5, TimeUnit.SECONDS));

                console.close();
                console.close();

                assertPeerClosed(idle);
                assertPeerClosed(active);
            }

            console.init();
            try (Socket client = connect(console.localAddress())) {
                sendLine(client, "restarted");
                assertEquals("restarted", game.commands.poll(5, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    void consoleCommandReportsConnectionFailure(@TempDir Path directory) throws Exception {
        try (TestGameManager game = new TestGameManager();
             ConsoleTalkThreadManager console = new ConsoleTalkThreadManager(game, 0)) {
            console.init();
            int port = console.localAddress().getPort();
            runConsole(directory, port, "status\r\nsecond\n", 0);
            assertEquals("status", game.commands.poll(5, TimeUnit.SECONDS));
            assertEquals("second", game.commands.poll(5, TimeUnit.SECONDS));

            console.close();
            String diagnostic = runConsole(directory, port, "", 1);
            assertTrue(diagnostic.contains("Cannot forward console input to loopback port " + port), diagnostic);
        }
    }

    private static String runConsole(Path directory, int port, String input, int expectedExitCode) throws Exception {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Path classes = Path.of(Console.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Process process = new ProcessBuilder(java.toString(), "-Djava.io.tmpdir=" + directory,
                "-cp", classes.toString(), Console.class.getName(), Integer.toString(port))
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .start();
        try {
            try (var stdin = process.getOutputStream()) {
                stdin.write(input.getBytes(StandardCharsets.UTF_8));
            }
            assertTrue(process.waitFor(15, TimeUnit.SECONDS), "Console command did not exit");
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            assertEquals(expectedExitCode, process.exitValue(), output);
            return output;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    private static Socket connect(InetSocketAddress address) throws IOException {
        Socket socket = new Socket();
        try {
            socket.connect(address, 5000);
            socket.setSoTimeout(5000);
            return socket;
        } catch (IOException failure) {
            socket.close();
            throw failure;
        }
    }

    private static void sendLine(Socket client, String line) throws IOException {
        client.getOutputStream().write((line + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static void assertPeerClosed(Socket client) throws IOException {
        try {
            assertEquals(-1, client.getInputStream().read());
        } catch (SocketException reset) {
            // Some platforms reset the connection when closing a pending asynchronous read.
        }
    }

    private static final class TestGameManager extends GameManager {
        private final BlockingQueue<String> commands = new LinkedBlockingQueue<>();

        @Override
        public void eventListAdd(Event event) {
            super.eventListAdd(event);
            if (event instanceof ConsoleEvent command) {
                commands.add(command.getCommand());
            }
        }
    }
}
