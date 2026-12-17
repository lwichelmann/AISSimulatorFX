// SPDX-License-Identifier: MIT
package de.soulfoxer;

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
        FXMLLoader loader = new FXMLLoader(AisApp.class.getResource("simulator.fxml"));
        loader.setClassLoader(AisApp.class.getClassLoader());
        loader.setControllerFactory(type -> new SimulatorController());
        Scene scene = new Scene(loader.load(), 1240, 740);
        controller = loader.getController();
        controller.attachMap();
        stage.setTitle("AIS-Kontaktsimulator · JavaFX");
        stage.setMinWidth(940);
        stage.setMinHeight(690);
        stage.setScene(scene);
        if (getParameters().getRaw().contains("--demo")) {
            controller.loadDemo();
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
