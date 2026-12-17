// SPDX-License-Identifier: MIT
package aisfx;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.canvas.Canvas;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.Duration;

public final class SimulatorController {
    @FXML private StackPane mapPane;
    @FXML private Canvas worldCanvas;
    @FXML private Canvas markerCanvas;
    @FXML private TableView<Ship> shipTable;
    @FXML private TableColumn<Ship, String> roleColumn;
    @FXML private TableColumn<Ship, String> mmsiColumn;
    @FXML private TableColumn<Ship, String> nameColumn;
    @FXML private TableColumn<Ship, String> typeColumn;
    @FXML private VBox shipEditor;
    @FXML private VBox networkEditor;
    @FXML private TextField mmsiField;
    @FXML private TextField nameField;
    @FXML private ComboBox<String> shipType;
    @FXML private TextField latitudeField;
    @FXML private TextField longitudeField;
    @FXML private TextField courseField;
    @FXML private TextField speedField;
    @FXML private CheckBox ownShip;
    @FXML private ComboBox<Simulation.Protocol> protocol;
    @FXML private TextField addressField;
    @FXML private TextField portField;
    @FXML private Label addressLabel;
    @FXML private Label status;
    @FXML private Button loadButton;
    @FXML private Button startButton;
    @FXML private Button stopButton;

    private final ObservableList<Ship> ships = FXCollections.observableArrayList();
    private WorldMap map;
    private Timeline timer;
    private Simulation simulation;
    private Path scenarioPath;

    @FXML private void initialize() {
        shipTable.setItems(ships);
        roleColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().ownShip() ? "Eigenschiff" : "AIS"));
        mmsiColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().mmsi()));
        nameColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().name()));
        typeColumn.setCellValueFactory(row -> new ReadOnlyStringWrapper(row.getValue().type()));
        shipTable.getSelectionModel().selectedItemProperty().addListener((_, _, ship) -> {
            if (ship != null && simulation == null) {
                showShip(ship);
            }
        });
        shipType.getItems().setAll(Ship.TYPES);
        shipType.setValue("Unbekannt");
        protocol.getItems().setAll(Simulation.Protocol.values());
        protocol.setValue(Simulation.Protocol.UDP);
        protocol.valueProperty().addListener((_, _, value) ->
                addressLabel.setText(value == Simulation.Protocol.TCP ? "Bind-Adresse" : "Zieladresse"));
        for (Canvas canvas : List.of(worldCanvas, markerCanvas)) {
            canvas.widthProperty().bind(mapPane.widthProperty());
            canvas.heightProperty().bind(mapPane.heightProperty());
        }
    }

    void attachMap(Path data) throws IOException {
        map = new WorldMap(worldCanvas, markerCanvas, data, this::placeOnMap);
    }

    void loadDemo(Path path) throws IOException {
        applyScenario(path, Scenario.load(path));
        portField.setText("10111");
    }

    @FXML private void zoomIn() { map.zoom(1.45); }
    @FXML private void zoomOut() { map.zoom(1 / 1.45); }
    @FXML private void showKiel() { map.kiel(); }
    @FXML private void showWorld() { map.world(); }

    @FXML private void focusShip() {
        Ship selected = shipTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            status.setText("Wähle zuerst ein Schiff in der Liste aus.");
            return;
        }
        map.focus(simulation == null ? selected.positionAt(0) : simulation.position(selected));
    }

    private void placeOnMap(Ship.Position position) {
        if (simulation != null) {
            return;
        }
        latitudeField.setText(String.format(Locale.ROOT, "%.6f", position.latitude()));
        longitudeField.setText(String.format(Locale.ROOT, "%.6f", position.longitude()));
        map.setPreview(position);
        status.setText("Startposition gewählt. Klicke auf Hinzufügen oder Übernehmen.");
    }

    private void showShip(Ship ship) {
        mmsiField.setText(ship.mmsi());
        nameField.setText(ship.name());
        shipType.setValue(ship.type());
        latitudeField.setText(Double.toString(ship.latitude()));
        longitudeField.setText(Double.toString(ship.longitude()));
        courseField.setText(Double.toString(ship.course()));
        speedField.setText(Double.toString(ship.speed()));
        ownShip.setSelected(ship.ownShip());
        map.setPreview(null);
    }

    @FXML private void newShip() {
        shipTable.getSelectionModel().clearSelection();
        for (TextField field : List.of(mmsiField, nameField, latitudeField, longitudeField, courseField, speedField)) {
            field.clear();
        }
        shipType.setValue("Unbekannt");
        ownShip.setSelected(false);
        map.setPreview(null);
        mmsiField.requestFocus();
    }

    @FXML private void addShip() { saveShip(-1); }

    @FXML private void updateShip() {
        int index = shipTable.getSelectionModel().getSelectedIndex();
        if (index < 0) {
            status.setText("Wähle ein Schiff zum Bearbeiten aus.");
            return;
        }
        saveShip(index);
    }

    private void saveShip(int index) {
        try {
            Ship ship = new Ship(mmsiField.getText().strip(), nameField.getText().strip().toUpperCase(Locale.ROOT),
                    shipType.getValue(), decimal(latitudeField), decimal(longitudeField),
                    decimal(courseField), decimal(speedField), ownShip.isSelected());
            var changed = new ArrayList<>(ships);
            if (index < 0) {
                changed.add(ship);
            } else {
                changed.set(index, ship);
            }
            Ship.validateFleet(changed);
            if (index < 0) {
                ships.add(ship);
            } else {
                ships.set(index, ship);
            }
            shipTable.getSelectionModel().select(ship);
            map.setPreview(null);
            showMarkers(null);
            status.setText(ships.size() + " Schiffe bereit.");
        } catch (NumberFormatException error) {
            status.setText("Gib für Breite, Länge, Kurs und Tempo jeweils eine Zahl ein.");
        } catch (IllegalArgumentException error) {
            status.setText(error.getMessage());
        }
    }

    private static double decimal(TextField field) {
        return Double.parseDouble(field.getText().strip().replace(',', '.'));
    }

    @FXML private void removeShip() {
        Ship selected = shipTable.getSelectionModel().getSelectedItem();
        if (selected != null) {
            ships.remove(selected);
            newShip();
            showMarkers(null);
            status.setText(ships.size() + " Schiffe bereit.");
        }
    }

    @FXML private void loadScenario() {
        File selected = chooser("Szenario laden").showOpenDialog(window());
        if (selected == null) {
            return;
        }
        try {
            List<Ship> loaded = Scenario.load(selected.toPath());
            if (!ships.isEmpty()) {
                Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                        "Die aktuelle Schiffsliste durch das geladene Szenario ersetzen?", ButtonType.CANCEL, ButtonType.OK);
                confirm.initOwner(window());
                if (!confirm.showAndWait().equals(Optional.of(ButtonType.OK))) {
                    return;
                }
            }
            applyScenario(selected.toPath(), loaded);
        } catch (IOException | IllegalArgumentException error) {
            problem("Laden fehlgeschlagen", error);
        }
    }

    private void applyScenario(Path path, List<Ship> loaded) {
        ships.setAll(loaded);
        scenarioPath = path;
        newShip();
        if (!ships.isEmpty()) {
            Ship reference = ships.stream().filter(Ship::ownShip).findFirst().orElse(ships.getFirst());
            map.focus(reference.positionAt(0));
        }
        showMarkers(null);
        status.setText(path.getFileName() + " geladen · " + ships.size() + " Schiffe.");
    }

    @FXML private void saveScenario() {
        FileChooser picker = chooser("Szenario speichern");
        if (scenarioPath != null) {
            picker.setInitialFileName(scenarioPath.getFileName().toString());
        }
        File selected = picker.showSaveDialog(window());
        if (selected == null) {
            return;
        }
        try {
            Scenario.save(selected.toPath(), List.copyOf(ships));
            scenarioPath = selected.toPath();
            status.setText(selected.getName() + " gespeichert · " + ships.size() + " Schiffe.");
        } catch (IOException | IllegalArgumentException error) {
            problem("Speichern fehlgeschlagen", error);
        }
    }

    private FileChooser chooser(String title) {
        FileChooser picker = new FileChooser();
        picker.setTitle(title);
        picker.getExtensionFilters().add(new FileChooser.ExtensionFilter("AIS-Szenario", "*.json"));
        if (scenarioPath != null && scenarioPath.toAbsolutePath().getParent().toFile().isDirectory()) {
            picker.setInitialDirectory(scenarioPath.toAbsolutePath().getParent().toFile());
        }
        return picker;
    }

    private Window window() { return mapPane.getScene().getWindow(); }

    private void problem(String title, Exception error) {
        Alert alert = new Alert(Alert.AlertType.ERROR, error.getMessage(), ButtonType.OK);
        alert.setHeaderText(title);
        alert.initOwner(window());
        alert.showAndWait();
    }

    @FXML private void start() {
        try {
            simulation = new Simulation(List.copyOf(ships), protocol.getValue(), addressField.getText().strip(),
                    Integer.parseInt(portField.getText().strip()));
            map.setPreview(null);
            setRunning(true);
            timer = new Timeline(new KeyFrame(Duration.seconds(1), _ -> tick()));
            timer.setCycleCount(Timeline.INDEFINITE);
            if (tick()) {
                timer.play();
            }
        } catch (NumberFormatException error) {
            status.setText("Gib einen Port zwischen 1 und 65535 ein.");
        } catch (IOException | IllegalArgumentException error) {
            status.setText("Start fehlgeschlagen. " + error.getMessage());
        }
    }

    private boolean tick() {
        try {
            showMarkers(simulation.tick());
            status.setText("Läuft · " + ships.size() + " Schiffe · " + protocol.getValue() + " "
                    + addressField.getText() + ":" + portField.getText());
            return true;
        } catch (IOException error) {
            stop();
            status.setText("Netzwerkfehler. " + error.getMessage());
            return false;
        }
    }

    @FXML private void stop() {
        close();
        setRunning(false);
        showMarkers(null);
        status.setText("Gestoppt.");
    }

    private void setRunning(boolean running) {
        shipEditor.setDisable(running);
        networkEditor.setDisable(running);
        loadButton.setDisable(running);
        startButton.setDisable(running);
        stopButton.setDisable(!running);
    }

    private void showMarkers(Map<String, Ship.Position> positions) {
        map.setMarkers(ships.stream().map(ship -> new WorldMap.Marker(ship, positions == null
                ? new Ship.Position(ship.latitude(), ship.longitude()) : positions.get(ship.mmsi()))).toList());
    }

    void close() {
        if (timer != null) {
            timer.stop();
            timer = null;
        }
        if (simulation != null) {
            simulation.close();
            simulation = null;
        }
    }
}
