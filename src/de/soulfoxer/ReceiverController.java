// SPDX-License-Identifier: MIT
package de.soulfoxer;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Locale;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.util.Duration;

public final class ReceiverController {
    @FXML private ComboBox<Simulation.Protocol> protocol;
    @FXML private TextField address;
    @FXML private TextField port;
    @FXML private Button connect;
    @FXML private Button disconnect;
    @FXML private Label status;
    @FXML private Label ownStatus;
    @FXML private Label countStatus;
    @FXML private TableView<ReceivedFleet.ContactRow> table;
    @FXML private TableColumn<ReceivedFleet.ContactRow, String> mmsi;
    @FXML private TableColumn<ReceivedFleet.ContactRow, String> name;
    @FXML private TableColumn<ReceivedFleet.ContactRow, String> type;
    @FXML private TableColumn<ReceivedFleet.ContactRow, String> latitude;
    @FXML private TableColumn<ReceivedFleet.ContactRow, String> longitude;
    @FXML private TableColumn<ReceivedFleet.ContactRow, String> distance;
    @FXML private TextArea raw;

    private final ObservableList<ReceivedFleet.ContactRow> rows = FXCollections.observableArrayList();
    private final ArrayDeque<String> recent = new ArrayDeque<>();
    private final Timeline polling = new Timeline(new KeyFrame(Duration.millis(200), _ -> poll()));
    private ReceivedFleet fleet = new ReceivedFleet();
    private NmeaInput input;

    @FXML private void initialize() {
        protocol.getItems().setAll(Simulation.Protocol.values());
        protocol.setValue(Simulation.Protocol.UDP);
        protocol.valueProperty().addListener((_, _, value) -> {
            address.setPromptText(value == Simulation.Protocol.UDP ? "Bind-Adresse" : "Serveradresse");
            connect.setText(value == Simulation.Protocol.UDP ? "Empfang starten" : "Verbinden");
        });
        table.setItems(rows);
        mmsi.setCellValueFactory(value -> new ReadOnlyStringWrapper(value.getValue().mmsi()));
        name.setCellValueFactory(value -> new ReadOnlyStringWrapper(value.getValue().name()));
        type.setCellValueFactory(value -> new ReadOnlyStringWrapper(value.getValue().type()));
        latitude.setCellValueFactory(value -> new ReadOnlyStringWrapper(value.getValue().position() != null
                ? format(value.getValue().position().latitude(), 5) : "—"));
        longitude.setCellValueFactory(value -> new ReadOnlyStringWrapper(value.getValue().position() != null
                ? format(value.getValue().position().longitude(), 5) : "—"));
        distance.setCellValueFactory(value -> new ReadOnlyStringWrapper(format(value.getValue().distanceKm(), 2)));
        polling.setCycleCount(Timeline.INDEFINITE);
    }

    private static String format(double value, int places) {
        return Double.isFinite(value) ? String.format(Locale.ROOT, "%." + places + "f", value) : "—";
    }

    void startDemo() {
        port.setText("10111");
        start();
    }

    @FXML private void start() {
        try {
            input = new NmeaInput(protocol.getValue(), address.getText().strip(), Integer.parseInt(port.getText().strip()));
            fleet = new ReceivedFleet();
            rows.clear();
            clearLog();
            setConnected(true);
            poll();
            if (input != null) {
                polling.play();
            }
        } catch (NumberFormatException error) {
            status.setText("Der Port muss eine Zahl zwischen 1 und 65535 sein.");
        } catch (IOException | IllegalArgumentException error) {
            status.setText("Empfang fehlgeschlagen. " + error.getMessage());
        }
    }

    private void poll() {
        long now = System.nanoTime();
        StringBuilder addedLines = new StringBuilder();
        try {
            input.read((line, source) -> {
                if (line.startsWith("!AIVDM,") || line.startsWith("!AIVDO,")
                        || line.startsWith("$GPRMC,") || line.startsWith("$GNRMC,")) {
                    fleet.accept(line, source, now);
                    if (recent.size() == 220) recent.removeFirst();
                    recent.addLast(line);
                    addedLines.append(line).append('\n');
                }
            });
        } catch (IOException error) {
            status.setText(error.getMessage());
            close();
        }
        if (!addedLines.isEmpty()) {
            raw.setText(String.join("\n", recent) + "\n");
            raw.positionCaret(raw.getLength());
        }
        var current = fleet.rows(now);
        if (!rows.equals(current)) {
            rows.setAll(current);
        }
        ownStatus.setText(fleet.ownDescription(now));
        countStatus.setText(rows.size() + " Kontakte · " + fleet.count() + " Sätze"
                + (fleet.rejected() == 0 ? "" : " · " + fleet.rejected() + " ungültig"));
        if (input != null) {
            String state = input.connecting() ? "Verbinde …"
                    : fleet.receiving(now) ? "Empfang aktiv" : "Warte auf AIS-Daten";
            status.setText(state + " · " + protocol.getValue() + " " + address.getText() + ":" + port.getText());
        }
    }

    @FXML private void clearLog() {
        recent.clear();
        raw.clear();
    }

    @FXML private void stop() {
        close();
        status.setText("Empfang gestoppt.");
    }

    private void setConnected(boolean connected) {
        protocol.setDisable(connected);
        address.setDisable(connected);
        port.setDisable(connected);
        connect.setDisable(connected);
        disconnect.setDisable(!connected);
    }

    void close() {
        polling.stop();
        if (input != null) {
            input.close();
            input = null;
        }
        setConnected(false);
    }
}
