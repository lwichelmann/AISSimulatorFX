// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class AisMessages {
    private static final String ARMOR = "0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVW`abcdefghijklmnopqrstuvw";
    private static final DateTimeFormatter RMC_TIME = DateTimeFormatter.ofPattern("HHmmss");
    private static final DateTimeFormatter RMC_DATE = DateTimeFormatter.ofPattern("ddMMyy");

    static String position(Ship ship, Ship.Position position, int second) {
        Bits bits = new Bits(168);
        bits.set(0, 6, 1);
        bits.set(8, 30, Integer.parseInt(ship.mmsi()));
        bits.set(42, 8, -128);
        bits.set(50, 10, (int) Math.round(ship.speed() * 10));
        bits.set(60, 1, 1);
        bits.set(61, 28, (int) Math.round(position.longitude() * 600000));
        bits.set(89, 27, (int) Math.round(position.latitude() * 600000));
        bits.set(116, 12, (int) Math.round(ship.course() * 10));
        bits.set(128, 9, (int) ship.course());
        bits.set(137, 6, second);
        return sentence('!', formatter(ship) + ",1,1,,A," + bits.encoded() + ",0");
    }

    static String metadata(Ship ship, int sequence) {
        Bits bits = new Bits(426);
        bits.set(0, 6, 5);
        bits.set(8, 30, Integer.parseInt(ship.mmsi()));
        for (int i = 0; i < ship.name().length(); i++) {
            bits.set(112 + 6 * i, 6, ship.name().charAt(i));
        }
        bits.set(232, 8, ship.aisType());
        bits.set(270, 4, 1);
        bits.set(283, 5, 24);
        bits.set(288, 6, 60);
        bits.set(422, 1, 1);
        String encoded = bits.encoded();
        return sentence('!', formatter(ship) + ",2,1," + sequence + ",A," + encoded.substring(0, 59) + ",0")
                + sentence('!', formatter(ship) + ",2,2," + sequence + ",A," + encoded.substring(59) + ",2");
    }

    static String rmc(Ship ship, Ship.Position position, ZonedDateTime time) {
        String latitude = coordinate(position.latitude(), 2, 'N', 'S');
        String longitude = coordinate(position.longitude(), 3, 'E', 'W');
        String body = String.format(Locale.ROOT, "GPRMC,%s,A,%s,%s,%.1f,%.1f,%s,,,A",
                time.format(RMC_TIME), latitude, longitude, ship.speed(), ship.course(), time.format(RMC_DATE));
        return sentence('$', body);
    }

    private static String coordinate(double value, int width, char positive, char negative) {
        long total = Math.round(Math.abs(value) * 600000);
        return String.format(Locale.ROOT, "%0" + width + "d%07.4f,%c",
                total / 600000, (total % 600000) / 10000.0, value >= 0 ? positive : negative);
    }

    private static String formatter(Ship ship) {
        return ship.ownShip() ? "AIVDO" : "AIVDM";
    }

    private static String sentence(char prefix, String body) {
        int checksum = 0;
        for (int i = 0; i < body.length(); i++) {
            checksum ^= body.charAt(i);
        }
        return prefix + body + String.format(Locale.ROOT, "*%02X\r\n", checksum);
    }

    private record Bits(int[] symbols) {
        Bits(int size) {
            this(new int[size / 6]);
        }

        void set(int offset, int width, int value) {
            for (int i = 0; i < width; i++) {
                int bit = offset + i;
                symbols[bit / 6] |= ((value >>> (width - 1 - i)) & 1) << (5 - bit % 6);
            }
        }

        String encoded() {
            StringBuilder result = new StringBuilder(symbols.length);
            for (int symbol : symbols) {
                result.append(ARMOR.charAt(symbol));
            }
            return result.toString();
        }
    }
}
