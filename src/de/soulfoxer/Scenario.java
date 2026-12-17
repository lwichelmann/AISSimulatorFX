// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class Scenario {
    private static final Set<String> SHIP_FIELDS = Set.of(
            "mmsi", "name", "ship_type", "latitude", "longitude", "course", "speed", "own_ship");

    static List<Ship> load(Path path) throws IOException {
        return parse(Files.readString(path));
    }

    static List<Ship> parse(String json) {
        if (!(Json.parse(json) instanceof Map<?, ?> data)
                || !Long.valueOf(1).equals(data.get("version")) || !(data.get("ships") instanceof List<?> rows)) {
            throw new IllegalArgumentException("Die Datei ist kein AIS-Szenario der Version 1.");
        }
        List<Ship> ships = new ArrayList<>();
        for (Object row : rows) {
            if (!(row instanceof Map<?, ?> fields) || !SHIP_FIELDS.containsAll(fields.keySet())
                    || !(fields.get("mmsi") instanceof String mmsi) || !(fields.get("name") instanceof String name)
                    || !(fields.get("ship_type") instanceof String type)
                    || !(fields.get("latitude") instanceof Number latitude)
                    || !(fields.get("longitude") instanceof Number longitude)
                    || !(fields.get("course") instanceof Number course)
                    || !(fields.get("speed") instanceof Number speed)
                    || (fields.containsKey("own_ship") && !(fields.get("own_ship") instanceof Boolean))) {
                throw new IllegalArgumentException("Schiff " + (ships.size() + 1) + " hat ungültige oder fehlende Felder.");
            }
            ships.add(new Ship(mmsi, name, type, latitude.doubleValue(), longitude.doubleValue(),
                    course.doubleValue(), speed.doubleValue(), Boolean.TRUE.equals(fields.get("own_ship"))));
        }
        Ship.validateFleet(ships);
        return ships;
    }

    static void save(Path path, List<Ship> ships) throws IOException {
        Ship.validateFleet(ships);
        StringBuilder json = new StringBuilder("{\n  \"version\": 1,\n  \"ships\": [");
        String separator = "\n";
        for (Ship ship : ships) {
            // Ship validates the text fields to an AIS alphabet that excludes JSON escape characters.
            json.append(separator).append("""
                      {
                        "mmsi": "%s",
                        "name": "%s",
                        "ship_type": "%s",
                        "latitude": %s,
                        "longitude": %s,
                        "course": %s,
                        "speed": %s,
                        "own_ship": %s
                      }""".formatted(ship.mmsi(), ship.name(), ship.type(), ship.latitude(), ship.longitude(),
                    ship.course(), ship.speed(), ship.ownShip()));
            separator = ",\n";
        }
        json.append("\n  ]\n}\n");
        Path absolute = path.toAbsolutePath();
        Path temporary = Files.createTempFile(absolute.getParent(), ".ais-", ".tmp");
        try {
            Files.writeString(temporary, json);
            try {
                Files.move(temporary, absolute, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
