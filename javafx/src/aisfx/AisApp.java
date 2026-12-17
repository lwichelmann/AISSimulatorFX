// SPDX-License-Identifier: MIT
package aisfx;

import java.nio.file.Files;
import java.nio.file.Path;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

public final class AisApp extends Application {
    private SimulatorController controller;

    public static void main(String[] args) {
        launch(AisApp.class, args);
    }

    @Override public void start(Stage stage) throws Exception {
        Path layout = Path.of("src", "aisfx", "simulator.fxml");
        FXMLLoader loader = new FXMLLoader(layout.toUri().toURL());
        loader.setClassLoader(AisApp.class.getClassLoader());
        loader.setControllerFactory(type -> new SimulatorController());
        Scene scene = new Scene(loader.load(), 1240, 740);
        controller = loader.getController();
        Path map = Path.of("..", "ais_world_land.json");
        if (!Files.isRegularFile(map)) {
            throw new java.io.IOException("Die Kartendatei fehlt: " + map.toAbsolutePath().normalize());
        }
        controller.attachMap(map);
        stage.setTitle("AIS-Kontaktsimulator · JavaFX");
        stage.setMinWidth(940);
        stage.setMinHeight(690);
        stage.setScene(scene);
        if (getParameters().getRaw().contains("--demo")) {
            controller.loadDemo(Path.of("kiel-demo.json"));
            ReceiverApp.placeForDemo(stage, true);
        }
        stage.show();
    }

    @Override public void stop() {
        if (controller != null) {
            controller.close();
        }
    }
}
