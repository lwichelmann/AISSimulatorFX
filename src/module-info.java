// SPDX-License-Identifier: MIT
module de.soulfoxer.aissimulatorfx {
    requires javafx.controls;
    requires javafx.fxml;

    exports de.soulfoxer to javafx.graphics;
    opens de.soulfoxer to javafx.fxml;
}
