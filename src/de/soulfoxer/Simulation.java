// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.DatagramChannel;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class Simulation implements AutoCloseable {
    private static final int BUFFER_LIMIT = 65536;
    enum Protocol { UDP, TCP }

    private final long started = System.nanoTime();
    private final List<Report> fleet = new ArrayList<>();
    private final Map<SocketChannel, ByteBuffer> clients = new LinkedHashMap<>();
    private final InetSocketAddress endpoint;
    private final DatagramChannel udp;
    private final ServerSocketChannel tcp;

    Simulation(List<Ship> ships, Protocol protocol, String address, int port) throws IOException {
        if (ships.isEmpty()) {
            throw new IllegalArgumentException("Lege mindestens ein Schiff an.");
        }
        Ship.validateFleet(ships);
        if (port < 1 || port > 65535 || address.isBlank()) {
            throw new IllegalArgumentException("Gib eine Adresse und einen Port zwischen 1 und 65535 ein.");
        }
        endpoint = new InetSocketAddress(InetAddress.getByName(address), port);
        for (Ship ship : ships) {
            fleet.add(new Report(ship, AisMessages.metadata(ship, fleet.size() % 10)));
        }
        if (protocol == Protocol.UDP) {
            tcp = null;
            udp = DatagramChannel.open(StandardProtocolFamily.INET);
            try {
                udp.configureBlocking(false);
                udp.setOption(StandardSocketOptions.SO_BROADCAST, true);
            } catch (IOException error) {
                udp.close();
                throw error;
            }
        } else {
            udp = null;
            tcp = ServerSocketChannel.open();
            try {
                tcp.configureBlocking(false);
                tcp.bind(endpoint);
            } catch (IOException error) {
                tcp.close();
                throw error;
            }
        }
    }

    Ship.Position position(Ship ship) {
        return ship.positionAt((System.nanoTime() - started) / 1e9);
    }

    Map<String, Ship.Position> tick() throws IOException {
        var timestamp = ZonedDateTime.now(ZoneOffset.UTC);
        double elapsed = (System.nanoTime() - started) / 1e9;
        Map<String, Ship.Position> positions = new LinkedHashMap<>();
        ByteArrayOutputStream batch = new ByteArrayOutputStream();
        for (Report report : fleet) {
            Ship ship = report.ship();
            Ship.Position position = ship.positionAt(elapsed);
            positions.put(ship.mmsi(), position);
            String message = AisMessages.position(ship, position, timestamp.getSecond()) + report.metadata();
            if (ship.ownShip()) {
                message += AisMessages.rmc(ship, position, timestamp);
            }
            byte[] data = message.getBytes(StandardCharsets.US_ASCII);
            if (udp != null) {
                udp.send(ByteBuffer.wrap(data), endpoint);
            } else {
                batch.writeBytes(data);
            }
        }
        if (tcp != null) {
            sendTcp(batch.toByteArray());
        }
        return positions;
    }

    private void sendTcp(byte[] update) throws IOException {
        while (clients.size() < 16) {
            SocketChannel client = tcp.accept();
            if (client == null) {
                break;
            }
            try {
                client.configureBlocking(false);
                clients.put(client, ByteBuffer.allocate(BUFFER_LIMIT));
            } catch (IOException error) {
                client.close();
                throw error;
            }
        }
        Iterator<Map.Entry<SocketChannel, ByteBuffer>> iterator = clients.entrySet().iterator();
        while (iterator.hasNext()) {
            var client = iterator.next();
            ByteBuffer pending = client.getValue();
            try {
                if (update.length > pending.remaining()) {
                    throw new IOException("TCP-Ausgabepuffer voll.");
                }
                pending.put(update).flip();
                client.getKey().write(pending);
                pending.compact();
            } catch (IOException error) {
                iterator.remove();
                closeChannel(client.getKey());
            }
        }
    }

    @Override public void close() {
        closeChannel(udp);
        closeChannel(tcp);
        clients.keySet().forEach(Simulation::closeChannel);
        clients.clear();
    }

    private static void closeChannel(java.nio.channels.Channel channel) {
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException ignored) {
                // Continue closing the other connections.
            }
        }
    }

    private record Report(Ship ship, String metadata) {}
}
