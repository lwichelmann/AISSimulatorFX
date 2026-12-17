// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.net.SocketAddress;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

final class ReceivedFleet {
    private static final String ARMOR = "0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVW`abcdefghijklmnopqrstuvw";
    private static final long FRESH = Duration.ofSeconds(8).toNanos();
    private final Map<Integer, Vessel> contacts = new TreeMap<>();
    private final Map<FragmentKey, Fragment> fragments = new HashMap<>();
    private final Vessel own = new Vessel();
    private long rejected;
    private long count;
    private long lastMessage;

    void accept(String line, SocketAddress source, long now) {
        count++;
        lastMessage = now;
        try {
            decode(line, source, now);
        } catch (IllegalArgumentException error) {
            rejected++;
        }
    }

    private void decode(String line, SocketAddress source, long now) {
        boolean ownVessel = line.startsWith("!AIVDO,");
        boolean rmc = line.startsWith("$GPRMC,") || line.startsWith("$GNRMC,");
        if (!ownVessel && !rmc && !line.startsWith("!AIVDM,")) {
            return;
        }
        int star = line.lastIndexOf('*');
        if (star != line.length() - 3 || star < 1 || !line.substring(star + 1).matches("[0-9A-Fa-f]{2}")) {
            throw new IllegalArgumentException("NMEA-Prüfsumme fehlt.");
        }
        int checksum = 0;
        for (int i = 1; i < star; i++) {
            checksum ^= line.charAt(i);
        }
        if (checksum != Integer.parseInt(line.substring(star + 1), 16)) {
            throw new IllegalArgumentException("Ungültige NMEA-Prüfsumme.");
        }
        String[] parts = line.substring(0, star).split(",", -1);
        if (rmc) {
            if (parts.length < 7) {
                throw new IllegalArgumentException("Unvollständiger RMC-Satz.");
            }
            if (parts[2].equals("A")) {
                own.position = new Position(coordinate(parts[3], parts[4], "N", "S"),
                        coordinate(parts[5], parts[6], "E", "W"));
                own.positionAt = now;
            } else {
                own.position = null;
            }
            return;
        }
        if (parts.length != 7 || !parts[6].matches("[0-5]") || parts[5].isEmpty()) {
            throw new IllegalArgumentException("Ungültige VDM/VDO-Felder.");
        }
        String payload = parts[5];
        int fill = Integer.parseInt(parts[6]);
        if (parts[1].equals("2")) {
            var key = new FragmentKey(source, parts[0], parts[3], parts[4]);
            fragments.values().removeIf(fragment -> now - fragment.receivedAt() > FRESH);
            if (parts[2].equals("1") && fill == 0) {
                fragments.put(key, new Fragment(payload, now));
                return;
            }
            if (!parts[2].equals("2")) {
                throw new IllegalArgumentException("Ungültiges AIS-Fragment.");
            }
            Fragment first = fragments.remove(key);
            if (first == null) {
                return;
            }
            payload = first.payload() + payload;
        } else if (!parts[1].equals("1") || !parts[2].equals("1")) {
            return;
        }

        Bits bits = new Bits(payload, fill);
        int type = bits.unsigned(0, 6);
        if (type >= 1 && type <= 3 && bits.length() == 168) {
            Vessel vessel = vessel(bits.unsigned(8, 30), ownVessel);
            vessel.position = new Position(bits.signed(89, 27) / 600000.0, bits.signed(61, 28) / 600000.0);
            vessel.positionAt = now;
        } else if (type == 5 && (bits.length() == 424
                || (bits.length() == 426 && bits.unsigned(424, 2) == 0))) {
            Vessel vessel = vessel(bits.unsigned(8, 30), ownVessel);
            vessel.name = bits.text(112, 20);
            vessel.shipType = bits.unsigned(232, 8);
        } else if (type == 18 && bits.length() == 168) {
            Vessel vessel = vessel(bits.unsigned(8, 30), ownVessel);
            vessel.position = new Position(bits.signed(85, 27) / 600000.0, bits.signed(57, 28) / 600000.0);
            vessel.positionAt = now;
        }
    }

    private Vessel vessel(int mmsi, boolean ownVessel) {
        if (ownVessel) {
            own.mmsi = mmsi;
            return own;
        }
        return contacts.computeIfAbsent(mmsi, number -> {
            var vessel = new Vessel();
            vessel.mmsi = number;
            return vessel;
        });
    }

    List<ContactRow> rows(long now) {
        List<ContactRow> rows = new ArrayList<>();
        Position reference = fresh(own, now) ? own.position : null;
        for (Vessel vessel : contacts.values()) {
            double distance = reference != null && fresh(vessel, now)
                    ? distanceKm(reference, vessel.position) : Double.NaN;
            rows.add(new ContactRow(String.format(Locale.ROOT, "%09d", vessel.mmsi), vessel.name,
                    typeName(vessel.shipType), vessel.position, distance));
        }
        rows.sort(java.util.Comparator.comparingDouble(ContactRow::distanceKm));
        return rows;
    }

    String ownDescription(long now) {
        if (!fresh(own, now)) {
            return "Warte auf aktuelle Eigenschiffsposition";
        }
        String name = own.name.isBlank() ? "Eigenschiff" : own.name;
        return String.format(Locale.ROOT, "%s · %.5f°, %.5f°", name, own.position.latitude(), own.position.longitude());
    }

    long count() { return count; }
    long rejected() { return rejected; }
    boolean receiving(long now) { return count > 0 && now - lastMessage <= FRESH; }

    private static boolean fresh(Vessel vessel, long now) {
        return vessel.position != null && Math.abs(vessel.position.latitude()) <= 90
                && Math.abs(vessel.position.longitude()) <= 180 && now - vessel.positionAt <= FRESH;
    }

    private static double distanceKm(Position a, Position b) {
        double dLat = Math.toRadians(b.latitude() - a.latitude());
        double dLon = Math.toRadians(b.longitude() - a.longitude());
        double d = Math.pow(Math.sin(dLat / 2), 2) + Math.cos(Math.toRadians(a.latitude()))
                * Math.cos(Math.toRadians(b.latitude())) * Math.pow(Math.sin(dLon / 2), 2);
        return 12742 * Math.asin(Math.sqrt(Math.clamp(d, 0, 1)));
    }

    private static double coordinate(String degreesMinutes, String direction, String positive, String negative) {
        if (!degreesMinutes.matches("[0-9]+(\\.[0-9]+)?")
                || !(direction.equals(positive) || direction.equals(negative))) {
            throw new IllegalArgumentException("Ungültige RMC-Koordinate.");
        }
        double raw = Double.parseDouble(degreesMinutes);
        if (!Double.isFinite(raw) || raw % 100 >= 60) {
            throw new IllegalArgumentException("Ungültige RMC-Koordinate.");
        }
        double value = Math.floor(raw / 100) + (raw % 100) / 60;
        return direction.equals(negative) ? -value : value;
    }

    private static String typeName(int type) {
        if (type == 30) return "Fischereifahrzeug";
        if (type >= 70 && type <= 79) return "Frachtschiff";
        if (type >= 80 && type <= 89) return "Tanker";
        return type == 0 ? "—" : Integer.toString(type);
    }

    record Position(double latitude, double longitude) {}
    record ContactRow(String mmsi, String name, String type, Position position, double distanceKm) {}
    private record FragmentKey(SocketAddress source, String formatter, String sequence, String channel) {}
    private record Fragment(String payload, long receivedAt) {}

    private static final class Vessel {
        int mmsi;
        String name = "";
        int shipType;
        Position position;
        long positionAt;
    }

    private record Bits(String payload, int fill) {
        int length() { return payload.length() * 6 - fill; }

        int unsigned(int offset, int width) {
            if (offset + width > length()) {
                throw new IllegalArgumentException("AIS-Nachricht zu kurz.");
            }
            int value = 0;
            for (int bit = offset; bit < offset + width; bit++) {
                int symbol = ARMOR.indexOf(payload.charAt(bit / 6));
                if (symbol < 0) {
                    throw new IllegalArgumentException("Ungültiges AIS-Zeichen.");
                }
                value = (value << 1) | ((symbol >> (5 - bit % 6)) & 1);
            }
            return value;
        }

        int signed(int offset, int width) {
            int value = unsigned(offset, width);
            int sign = 1 << (width - 1);
            return (value ^ sign) - sign;
        }

        String text(int offset, int length) {
            StringBuilder result = new StringBuilder(length);
            for (int i = 0; i < length; i++) {
                int value = unsigned(offset + i * 6, 6);
                if (value == 0) break;
                result.append((char) (value < 32 ? value + 64 : value));
            }
            return result.toString().stripTrailing();
        }
    }
}
