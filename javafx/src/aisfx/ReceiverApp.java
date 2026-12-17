// SPDX-License-Identifier: MIT
package aisfx;

import java.nio.file.Path;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Screen;
import javafx.stage.Stage;

public final class ReceiverApp extends Application {
    private ReceiverController controller;

    public static void main(String[] args) {
        launch(ReceiverApp.class, args);
    }

    @Override public void start(Stage stage) throws Exception {
        Path layout = Path.of("src", "aisfx", "receiver.fxml");
        FXMLLoader loader = new FXMLLoader(layout.toUri().toURL());
        loader.setClassLoader(ReceiverApp.class.getClassLoader());
        loader.setControllerFactory(type -> new ReceiverController());
        Scene scene = new Scene(loader.load(), 910, 740);
        controller = loader.getController();
        stage.setTitle("AIS-Empfänger · JavaFX");
        stage.setMinWidth(690);
        stage.setMinHeight(560);
        stage.setScene(scene);
        boolean demo = getParameters().getRaw().contains("--demo");
        if (demo) {
            placeForDemo(stage, false);
        }
        stage.show();
        if (demo) {
            controller.startDemo();
        }
    }

    static void placeForDemo(Stage stage, boolean simulator) {
        var desktop = Screen.getPrimary().getVisualBounds();
        double split = desktop.getWidth() * 0.53;
        if (desktop.getWidth() >= 1700) {
            stage.setX(desktop.getMinX() + (simulator ? 0 : split));
            stage.setWidth((simulator ? split : desktop.getWidth() - split) - 6);
        } else {
            stage.setX(desktop.getMinX() + (simulator ? 0 : 80));
        }
        stage.setY(desktop.getMinY() + (desktop.getWidth() >= 1700 || simulator ? 8 : 50));
        stage.setHeight(Math.min(850, desktop.getHeight() - 70));
    }

    @Override public void stop() {
        if (controller != null) {
            controller.close();
        }
    }
}
