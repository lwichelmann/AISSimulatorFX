// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import javafx.geometry.Point2D;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;
import javafx.scene.shape.FillRule;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.TextAlignment;

final class WorldMap {
    private static final Color SEA = Color.web("#e7f2f7");
    private static final Color LAND = Color.web("#cddacf");
    private static final Color COAST = Color.web("#8ba295");
    private static final Color GRID = Color.web("#a9c5d3");
    private static final Color TEXT = Color.web("#365565");
    private static final Color OWN = Color.web("#146070");
    private static final Color TARGET = Color.web("#a44832");
    private final Canvas background;
    private final Canvas overlay;
    private final List<Polygon> overview;
    private final List<Polygon> detail;
    private List<Marker> markers = List.of();
    private Ship.Position preview;
    private double centerLat;
    private double centerLon;
    private double zoom = 1;
    private Point2D anchor;
    private boolean dragged;

    WorldMap(Canvas background, Canvas overlay, String data, Consumer<Ship.Position> place,
             Consumer<Ship.Position> hover) {
        this.background = background;
        this.overlay = overlay;
        if (!(Json.parse(data) instanceof java.util.Map<?, ?> world)) {
            throw new IllegalArgumentException("Die Kartendatei hat ein ungültiges Format.");
        }
        overview = readLevel(world.get("overview"));
        detail = readLevel(world.get("detail"));
        background.widthProperty().addListener(_ -> draw());
        background.heightProperty().addListener(_ -> draw());
        overlay.widthProperty().addListener(_ -> drawMarkers());
        overlay.heightProperty().addListener(_ -> drawMarkers());
        overlay.setOnMouseEntered(event -> hover.accept(positionAtCursor(event.getX(), event.getY())));
        overlay.setOnMouseMoved(event -> hover.accept(positionAtCursor(event.getX(), event.getY())));
        overlay.setOnMouseExited(_ -> hover.accept(null));
        overlay.setOnMousePressed(event -> {
            if (event.isPrimaryButtonDown()) {
                anchor = new Point2D(event.getX(), event.getY());
                dragged = false;
            }
        });
        overlay.setOnMouseDragged(event -> {
            if (anchor == null || !event.isPrimaryButtonDown()) {
                return;
            }
            Point2D next = new Point2D(event.getX(), event.getY());
            if (dragged || anchor.distance(next) >= 4) {
                dragged = true;
                offset((anchor.getX() - next.getX()) / scale(), (next.getY() - anchor.getY()) / scale());
                anchor = next;
            }
            hover.accept(positionAtCursor(event.getX(), event.getY()));
        });
        overlay.setOnMouseReleased(event -> {
            if (anchor != null && !dragged) {
                Ship.Position position = positionAtCursor(event.getX(), event.getY());
                if (position != null) {
                    place.accept(position);
                }
            }
            anchor = null;
        });
        overlay.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                zoomAt(event.getDeltaY() > 0 ? 1.45 : 1 / 1.45, event.getX(), event.getY());
                hover.accept(positionAtCursor(event.getX(), event.getY()));
                event.consume();
            }
        });
        kiel();
    }

    private static List<Polygon> readLevel(Object value) {
        if (!(value instanceof List<?> polygons)) {
            throw new IllegalArgumentException("In der Kartendatei fehlt eine Detailebene.");
        }
        List<Polygon> result = new ArrayList<>();
        for (Object shape : polygons) {
            List<Ring> rings = new ArrayList<>();
            for (Object ringData : (List<?>) shape) {
                var coordinates = (List<?>) ringData;
                double[] longitude = new double[coordinates.size()];
                double[] latitude = new double[coordinates.size()];
                for (int i = 0; i < coordinates.size(); i++) {
                    var point = (List<?>) coordinates.get(i);
                    longitude[i] = ((Number) point.get(0)).doubleValue();
                    latitude[i] = ((Number) point.get(1)).doubleValue();
                }
                rings.add(new Ring(longitude, latitude));
            }
            var shell = rings.getFirst();
            double west = java.util.Arrays.stream(shell.longitude()).min().orElseThrow();
            double east = java.util.Arrays.stream(shell.longitude()).max().orElseThrow();
            double south = java.util.Arrays.stream(shell.latitude()).min().orElseThrow();
            double north = java.util.Arrays.stream(shell.latitude()).max().orElseThrow();
            result.add(new Polygon(rings, west, east, south, north));
        }
        return result;
    }

    void kiel() {
        centerLat = 54.43;
        centerLon = 10.22;
        zoom = 550;
        draw();
    }

    void world() {
        centerLat = centerLon = 0;
        zoom = 1;
        draw();
    }

    void focus(Ship.Position position) {
        centerLat = position.latitude();
        centerLon = position.longitude();
        zoom = Math.max(20, zoom);
        draw();
    }

    void zoom(double factor) {
        zoomAt(factor, background.getWidth() / 2, background.getHeight() / 2);
    }

    private void zoomAt(double factor, double x, double y) {
        var before = unproject(x, y);
        zoom = Math.clamp(zoom * factor, 1, 2300);
        var after = unproject(x, y);
        offset(before.longitude() - after.longitude(), before.latitude() - after.latitude());
    }

    private void offset(double longitude, double latitude) {
        centerLon = Math.clamp(centerLon + longitude, -180, 180);
        centerLat = Math.clamp(centerLat + latitude, -90, 90);
        draw();
    }

    private double scale() {
        return Math.max(1, Math.min(background.getWidth() / 360, background.getHeight() / 180)) * zoom;
    }

    private Ship.Position unproject(double x, double y) {
        return new Ship.Position(centerLat - (y - background.getHeight() / 2) / scale(),
                centerLon + (x - background.getWidth() / 2) / scale());
    }

    private Ship.Position positionAtCursor(double x, double y) {
        Ship.Position position = unproject(x, y);
        if (x < 0 || y < 0 || x > overlay.getWidth() || y > overlay.getHeight()
                || Math.abs(position.latitude()) > 90 || Math.abs(position.longitude()) > 180) {
            return null;
        }
        return position;
    }

    private void draw() {
        double width = background.getWidth();
        double height = background.getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        double scale = scale();
        double originX = width / 2 - centerLon * scale;
        double originY = height / 2 + centerLat * scale;
        var topLeft = unproject(0, 0);
        var bottomRight = unproject(width, height);
        GraphicsContext graphics = background.getGraphicsContext2D();
        graphics.setFill(SEA);
        graphics.fillRect(0, 0, width, height);
        graphics.setFillRule(FillRule.EVEN_ODD);
        graphics.setFill(LAND);
        graphics.setStroke(COAST);
        graphics.setLineWidth(0.65);
        for (Polygon polygon : zoom >= 7 ? detail : overview) {
            if (polygon.east() < topLeft.longitude() || polygon.west() > bottomRight.longitude()
                    || polygon.north() < bottomRight.latitude() || polygon.south() > topLeft.latitude()) {
                continue;
            }
            graphics.beginPath();
            for (Ring ring : polygon.rings()) {
                graphics.moveTo(originX + ring.longitude()[0] * scale, originY - ring.latitude()[0] * scale);
                for (int i = 1; i < ring.longitude().length; i++) {
                    graphics.lineTo(originX + ring.longitude()[i] * scale, originY - ring.latitude()[i] * scale);
                }
                graphics.closePath();
            }
            graphics.fill();
            graphics.stroke();
        }
        drawGrid(graphics, topLeft, bottomRight, originX, originY, scale);
        drawMarkers();
    }

    private void drawGrid(GraphicsContext graphics, Ship.Position topLeft, Ship.Position bottomRight,
                          double originX, double originY, double scale) {
        double step = 90;
        for (double candidate : new double[]{0.025, 0.05, 0.1, 0.25, 0.5, 1, 2, 5, 10, 15, 30, 45}) {
            if (candidate * scale >= 65) {
                step = candidate;
                break;
            }
        }
        graphics.setLineDashes(3, 5);
        graphics.setFill(TEXT);
        graphics.setStroke(GRID);
        graphics.setFont(Font.font(11));
        int firstLon = (int) Math.ceil(Math.max(-180, topLeft.longitude()) / step);
        int lastLon = (int) Math.floor(Math.min(180, bottomRight.longitude()) / step);
        for (int i = firstLon; i <= lastLon; i++) {
            double x = originX + i * step * scale;
            graphics.strokeLine(x, 0, x, background.getHeight());
            graphics.fillText(degrees(i * step), x + 3, background.getHeight() - 6);
        }
        int firstLat = (int) Math.ceil(Math.max(-90, bottomRight.latitude()) / step);
        int lastLat = (int) Math.floor(Math.min(90, topLeft.latitude()) / step);
        for (int i = firstLat; i <= lastLat; i++) {
            double y = originY - i * step * scale;
            graphics.strokeLine(0, y, background.getWidth(), y);
            graphics.fillText(degrees(i * step), 5, y - 3);
        }
        graphics.setLineDashes();
        if (zoom >= 75) {
            graphics.fillText("Kiel", originX + 10.135 * scale, originY - 54.323 * scale);
        }
    }

    private static String degrees(double number) {
        return String.format(Locale.ROOT, "%.3f", number).replaceFirst("\\.?0+$", "") + "°";
    }

    void setMarkers(List<Marker> markers) {
        this.markers = List.copyOf(markers);
        drawMarkers();
    }

    void setPreview(Ship.Position preview) {
        this.preview = preview;
        drawMarkers();
    }

    private void drawMarkers() {
        double width = overlay.getWidth();
        double height = overlay.getHeight();
        double scale = scale();
        GraphicsContext graphics = overlay.getGraphicsContext2D();
        graphics.clearRect(0, 0, width, height);
        graphics.setTextAlign(TextAlignment.LEFT);
        graphics.setFont(Font.font("System", FontWeight.BOLD, 12));
        for (Marker marker : markers) {
            Ship.Position position = marker.position();
            double x = width / 2 + (position.longitude() - centerLon) * scale;
            double y = height / 2 - (position.latitude() - centerLat) * scale;
            if (x < 0 || x > width || y < 0 || y > height) {
                continue;
            }
            double bearing = Math.toRadians(marker.ship().course());
            double dx = Math.sin(bearing);
            double dy = -Math.cos(bearing);
            graphics.setFill(marker.ship().ownShip() ? OWN : TARGET);
            graphics.fillPolygon(new double[]{x + 12 * dx, x - 5 * dx + 5 * dy, x - 5 * dx - 5 * dy},
                    new double[]{y + 12 * dy, y - 5 * dy - 5 * dx, y - 5 * dy + 5 * dx}, 3);
            graphics.setFill(TEXT);
            graphics.fillText(marker.ship().name(), x + 10, y + 15);
        }
        if (preview != null) {
            double x = width / 2 + (preview.longitude() - centerLon) * scale;
            double y = height / 2 - (preview.latitude() - centerLat) * scale;
            graphics.setStroke(OWN);
            graphics.setLineWidth(1.5);
            graphics.setLineDashes(2, 2);
            graphics.strokeOval(x - 7, y - 7, 14, 14);
            graphics.setLineDashes();
        }
    }

    record Marker(Ship ship, Ship.Position position) {}
    private record Ring(double[] longitude, double[] latitude) {}
    private record Polygon(List<Ring> rings, double west, double east, double south, double north) {}
}
