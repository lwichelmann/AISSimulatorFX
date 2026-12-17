// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

record Ship(String mmsi, String name, String type, double latitude, double longitude,
            double course, double speed, boolean ownShip) {
    static final List<String> TYPES = List.of("Tanker", "Fischereifahrzeug", "Frachtschiff", "Unbekannt");

    Ship {
        if (!mmsi.matches("[0-9]{9}") || mmsi.equals("000000000")) {
            throw new IllegalArgumentException("Die MMSI muss aus neun Ziffern bestehen und darf nicht null sein.");
        }
        if (name.isBlank() || !name.matches("[A-Z0-9 .&'()/+\\-]{1,20}")) {
            throw new IllegalArgumentException("Der Name braucht 1–20 AIS-Zeichen, etwa Großbuchstaben und Ziffern.");
        }
        if (!TYPES.contains(type)) {
            throw new IllegalArgumentException("Unbekannter Schiffstyp.");
        }
        range(latitude, -90, 90, "Breite");
        range(longitude, -180, 180, "Länge");
        range(course, 0, 359.9, "Kurs");
        range(speed, 0, 102.1, "Geschwindigkeit");
    }

    private static void range(double value, double lower, double upper, String label) {
        if (!(value >= lower && value <= upper)) {
            throw new IllegalArgumentException(label + " muss zwischen " + lower + " und " + upper + " liegen.");
        }
    }

    static void validateFleet(List<Ship> ships) {
        Set<String> identifiers = new HashSet<>();
        boolean foundOwnShip = false;
        for (Ship ship : ships) {
            if (!identifiers.add(ship.mmsi())) {
                throw new IllegalArgumentException("Jedes Schiff braucht eine eigene MMSI.");
            }
            if (ship.ownShip()) {
                if (foundOwnShip) {
                    throw new IllegalArgumentException("Ein Szenario kann nur ein Eigenschiff enthalten.");
                }
                foundOwnShip = true;
            }
        }
    }

    int aisType() {
        return switch (type) {
            case "Tanker" -> 80;
            case "Fischereifahrzeug" -> 30;
            case "Frachtschiff" -> 70;
            default -> 0;
        };
    }

    Position positionAt(double elapsed) {
        double latitudeRadians = Math.toRadians(latitude);
        double bearing = Math.toRadians(course);
        double angle = speed * elapsed * 1.852 / (3600 * 6371);
        double sine = Math.sin(latitudeRadians) * Math.cos(angle)
                + Math.cos(latitudeRadians) * Math.sin(angle) * Math.cos(bearing);
        double nextLatitude = Math.asin(Math.clamp(sine, -1, 1));
        double offset = Math.atan2(Math.sin(bearing) * Math.sin(angle) * Math.cos(latitudeRadians),
                Math.cos(angle) - Math.sin(latitudeRadians) * Math.sin(nextLatitude));
        return new Position(Math.toDegrees(nextLatitude), (longitude + Math.toDegrees(offset) + 540) % 360 - 180);
    }

    record Position(double latitude, double longitude) {}
}
