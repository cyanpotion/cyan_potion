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
import com.xenoamess.cyan_potion.base.SubManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.AsynchronousServerSocketChannel;
import java.nio.channels.AsynchronousSocketChannel;
import java.nio.channels.Channel;
import java.nio.channels.CompletionHandler;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;


/**
 * A thread to deal with console input.
 * Console input is designed to be used when debug.
 * When the GameManager init, it will start a ConsoleThread.
 * You can run Console to start a Console, and write your commands to Console.
 * The commands you wrote will be sent to ConsoleThread using TCP-IP
 * This thread uses TCP-IP and player will receive prompting message about it.
 * If you don't need this feature, you can just change config to not to start
 * the thread.
 * <p>
 * A thread to deal with console input.
 * Console input is designed to be used when debug.
 * When the GameManager init,it will start a ConsoleThread.
 * You can run Console to start a Console,and write your commands to Console.
 * The commands you wrote will be sent to ConsoleThread using TCP-IP
 * This thread uses TCP-IP and player will receive prompting message about it.
 * If you don't need this feature, you can just change config to not to start
 * the thread.
 *
 * @author XenoAmess
 * @version 0.162.3
 * @see Console
 * @see GameManager
 * @see com.xenoamess.cyan_potion.base.GameManagerConfig
 */
public class ConsoleTalkThreadManager extends SubManager {
    @JsonIgnore
    private static final transient Logger LOGGER =
            LoggerFactory.getLogger(ConsoleTalkThreadManager.class);

    private final InetSocketAddress bindAddress;
    private final Set<AsynchronousSocketChannel> clients = new HashSet<>();
    private AsynchronousServerSocketChannel listener;
    private final CompletionHandler<AsynchronousSocketChannel, AsynchronousServerSocketChannel> acceptHandler =
            new CompletionHandler<>() {
                @Override
                public void completed(AsynchronousSocketChannel client, AsynchronousServerSocketChannel server) {
                    synchronized (ConsoleTalkThreadManager.this) {
                        if (listener != server) {
                            closeChannel(client);
                            return;
                        }
                        clients.add(client);
                        server.accept(server, this);
                    }
                    new ClientReader(client).readNext();
                }

                @Override
                public void failed(Throwable failure, AsynchronousServerSocketChannel server) {
                    synchronized (ConsoleTalkThreadManager.this) {
                        if (listener == server) {
                            LOGGER.warn("Console could not accept a local connection", failure);
                            close();
                        }
                    }
                }
            };

    /**
     * <p>Constructor for ConsoleThread.</p>
     *
     * @param gameManager gameManager
     */
    public ConsoleTalkThreadManager(GameManager gameManager) {
        this(gameManager, gameManager.getDataCenter().getConsolePort());
    }

    ConsoleTalkThreadManager(GameManager gameManager, int port) {
        super(gameManager);
        bindAddress = new InetSocketAddress(InetAddress.getLoopbackAddress(), port);
    }

    @Override
    public synchronized void init() {
        if (listener != null) {
            return;
        }
        try {
            listener = AsynchronousServerSocketChannel.open();
            listener.bind(bindAddress);
            listener.accept(listener, acceptHandler);
        } catch (IOException failure) {
            close();
            LOGGER.warn("Console could not listen on {}", bindAddress, failure);
        }
    }

    synchronized InetSocketAddress localAddress() throws IOException {
        return (InetSocketAddress) listener.getLocalAddress();
    }

    private final class ClientReader implements CompletionHandler<Integer, Void> {
        private final AsynchronousSocketChannel client;
        private final ByteBuffer buffer = ByteBuffer.allocate(4096);
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();

        private ClientReader(AsynchronousSocketChannel client) {
            this.client = client;
        }

        private void readNext() {
            try {
                client.read(buffer, null, this);
            } catch (RuntimeException failure) {
                failed(failure, null);
            }
        }

        @Override
        public void completed(Integer bytesRead, Void ignored) {
            if (bytesRead == -1) {
                disconnect(client);
                return;
            }
            buffer.flip();
            try {
                while (buffer.hasRemaining()) {
                    byte next = buffer.get();
                    if (next == '\n') {
                        byte[] command = line.toByteArray();
                        line.reset();
                        int length = command.length;
                        if (length > 0 && command[length - 1] == '\r') {
                            length--;
                        }
                        publish(client, new String(command, 0, length, StandardCharsets.UTF_8));
                    } else {
                        line.write(next);
                    }
                }
            } catch (RuntimeException failure) {
                failed(failure, ignored);
                return;
            }
            buffer.clear();
            readNext();
        }

        @Override
        public void failed(Throwable failure, Void ignored) {
            if (disconnect(client)) {
                LOGGER.warn("Console could not read a local connection", failure);
            }
        }
    }

    private synchronized void publish(AsynchronousSocketChannel client, String command) {
        if (clients.contains(client)) {
            dealWithCommand(command);
        }
    }

    private synchronized boolean disconnect(AsynchronousSocketChannel client) {
        boolean wasConnected = clients.remove(client);
        closeChannel(client);
        return wasConnected;
    }

    /**
     * <p>dealWithCommand.</p>
     *
     * @param command command
     */
    protected void dealWithCommand(String command) {
        this.getGameManager().eventListAdd(new ConsoleEvent(command));
    }

    @SuppressWarnings("unused")
    @Override
    public void update() {
        //do nothing
    }

    @Override
    public synchronized void close() {
        AsynchronousServerSocketChannel server = listener;
        listener = null;
        if (server != null) {
            closeChannel(server);
        }
        var connectedClients = Set.copyOf(clients);
        clients.clear();
        for (AsynchronousSocketChannel client : connectedClients) {
            closeChannel(client);
        }
    }

    private static void closeChannel(Channel channel) {
        try {
            channel.close();
        } catch (IOException failure) {
            LOGGER.warn("Console could not close a local channel", failure);
        }
    }
}
