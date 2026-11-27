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

import com.xenoamess.cyan_potion.base.DataCenter;

import java.io.IOException;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.AsynchronousSocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * <p>Console class.</p>
 *
 * @author XenoAmess
 * @version 0.162.3
 */
public class Console implements Runnable {
    private final AtomicBoolean alive = new AtomicBoolean(true);
    private final int consolePort;

    /**
     * <p>Constructor for Console.</p>
     */
    @SuppressWarnings("unused")
    public Console() {
        this(DataCenter.DEFAULT_CONSOLE_PORT);
    }

    /**
     * <p>Constructor for Console.</p>
     *
     * @param consolePort a int.
     */
    public Console(int consolePort) {
        this.consolePort = consolePort;
    }

    /**
     * <p>Getter for the field <code>alive</code>.</p>
     *
     * @return a boolean.
     */
    public boolean getAlive() {
        return this.alive.get();
    }

    /**
     * <p>Setter for the field <code>alive</code>.</p>
     *
     * @param alive a boolean.
     */
    @SuppressWarnings("unused")
    public void setAlive(boolean alive) {
        this.alive.set(alive);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void run() {
        try {
            forwardInput();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            failure.printStackTrace();
        }
    }

    private void forwardInput() throws IOException, InterruptedException, ExecutionException {
        try (AsynchronousSocketChannel socketChannel = AsynchronousSocketChannel.open()) {
            InetSocketAddress inetSocketAddress = new InetSocketAddress(InetAddress.getLoopbackAddress(), this.consolePort);
            socketChannel.connect(inetSocketAddress).get();

            Scanner scanner = new Scanner(System.in);
            while (this.getAlive() && scanner.hasNextLine()) {
                String line = scanner.nextLine() + "\n";
                ByteBuffer data = ByteBuffer.wrap(line.getBytes(StandardCharsets.UTF_8));
                while (data.hasRemaining()) {
                    socketChannel.write(data).get();
                }
            }
        }
    }

    /**
     * if args[0] is a number, then return it.
     * otherwise return DataCenter.DEFAULT_CONSOLE_PORT
     *
     * @param args args.
     * @return console port int.
     * @see DataCenter#DEFAULT_CONSOLE_PORT
     */
    public static int getConsolePort(String[] args) {
        int res = DataCenter.DEFAULT_CONSOLE_PORT;
        try {
            if (args != null && args.length >= 1) {
                res = Integer.parseInt(args[0]);
            }
        } catch (NumberFormatException e) {
            res = DataCenter.DEFAULT_CONSOLE_PORT;
        }

        return res;
    }


    /**
     * Forwards standard input to the engine's loopback console. The command exits with an error
     * if it cannot connect or send a command.
     *
     * @param args optional console port, defaulting to {@link DataCenter#DEFAULT_CONSOLE_PORT}
     * @throws IllegalStateException if the console cannot forward input
     */
    public static void main(String[] args) {
        int port = getConsolePort(args);
        try {
            new Console(port).forwardInput();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Console interrupted while forwarding input to loopback port " + port,
                    interrupted);
        } catch (IOException | ExecutionException failure) {
            throw new IllegalStateException("Cannot forward console input to loopback port " + port, failure);
        }
    }
}
