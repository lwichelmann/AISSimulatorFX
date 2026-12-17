// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.function.BiConsumer;

final class NmeaInput implements AutoCloseable {
    private static final long TCP_CONNECT_TIMEOUT = Duration.ofSeconds(5).toNanos();
    private final long opened = System.nanoTime();
    private final DatagramChannel udp;
    private final SocketChannel tcp;
    private final ByteBuffer buffer = ByteBuffer.allocate(65536);
    private final StringBuilder pending = new StringBuilder();
    private boolean discardLine;

    NmeaInput(Simulation.Protocol protocol, String address, int port) throws IOException {
        if (address.isBlank() || port < 1 || port > 65535) {
            throw new IllegalArgumentException("Gib eine Adresse und einen Port zwischen 1 und 65535 ein.");
        }
        var endpoint = new InetSocketAddress(address, port);
        if (endpoint.isUnresolved()) {
            throw new IllegalArgumentException("Adresse nicht gefunden: " + address);
        }
        if (protocol == Simulation.Protocol.UDP) {
            tcp = null;
            udp = DatagramChannel.open();
            try {
                udp.configureBlocking(false);
                udp.bind(endpoint);
            } catch (IOException error) {
                udp.close();
                throw error;
            }
        } else {
            udp = null;
            tcp = SocketChannel.open();
            try {
                tcp.configureBlocking(false);
                tcp.connect(endpoint);
            } catch (IOException error) {
                tcp.close();
                throw error;
            }
        }
    }

    boolean connecting() { return tcp != null && !tcp.isConnected(); }

    void read(BiConsumer<String, SocketAddress> accept) throws IOException {
        if (udp != null) {
            for (int i = 0; i < 128; i++) {
                buffer.clear();
                SocketAddress source = udp.receive(buffer);
                if (source == null) {
                    return;
                }
                buffer.flip();
                StandardCharsets.US_ASCII.decode(buffer).toString().lines()
                        .forEach(line -> accept.accept(line, source));
            }
            return;
        }
        if (connecting() && !tcp.finishConnect()) {
            if (System.nanoTime() - opened > TCP_CONNECT_TIMEOUT) {
                throw new IOException("Keine TCP-Verbindung innerhalb von fünf Sekunden.");
            }
            return;
        }
        SocketAddress source = tcp.getRemoteAddress();
        for (int i = 0; i < 8; i++) {
            buffer.clear();
            int count = tcp.read(buffer);
            if (count < 0) {
                throw new EOFException("Die Gegenstelle hat die TCP-Verbindung geschlossen.");
            }
            if (count == 0) {
                return;
            }
            buffer.flip();
            while (buffer.hasRemaining()) {
                char character = (char) (buffer.get() & 255);
                if (character == '\n') {
                    if (!discardLine) {
                        accept.accept(pending.toString().stripTrailing(), source);
                    }
                    pending.setLength(0);
                    discardLine = false;
                } else if (!discardLine) {
                    if (pending.length() == 1024) {
                        discardLine = true;
                        pending.setLength(0);
                    } else {
                        pending.append(character);
                    }
                }
            }
        }
    }

    @Override public void close() {
        try {
            if (udp != null) udp.close();
            if (tcp != null) tcp.close();
        } catch (IOException ignored) {
            // Both transports own a single channel and are never open at the same time.
        }
    }
}
