# AISSimulatorFX

Das Projekt verwendet JDK 25 und das JavaFX-SDK 25. Die Java-Klassen liegen unter `src/de/soulfoxer`, die Moduldefinition unter `src/module-info.java` und die mitgelieferten Ressourcen unter `resources/de/soulfoxer`.

## IntelliJ IDEA

Öffne den Projektordner und starte **AIS Simulator** oder **AIS Empfänger**. Die Projektbibliothek erwartet JavaFX 25.0.5.1 unter `~/java-sdks/javafx-sdk-25.0.5.1/lib`. Liegt dein SDK woanders, ändere den Pfad unter **File → Project Structure → Libraries**. Falls IntelliJ das Project SDK `openjdk-25` nicht kennt, wähle unter **Project Structure → Project** dein installiertes JDK 25 aus.

## Eclipse

1. Verwende eine Eclipse-Version mit Java-25-Unterstützung. Falls nötig, füge unter **Window → Preferences → Java → Installed JREs** dein JDK 25 hinzu und ordne es unter **Execution Environments** dem Eintrag **JavaSE-25** zu.
2. Setze unter **Window → Preferences → Java → Build Path → Classpath Variables** die Variable `JAVAFX_LIB` auf den `lib`-Ordner des JavaFX-25-SDKs, zum Beispiel `C:\Users\<Name>\java-sdks\javafx-sdk-25.0.5.1\lib`. Falls die Variable schon existiert, aktualisiere ihren Pfad.
3. Importiere den Projektordner über **File → Import → General → Existing Projects into Workspace**.
4. Wähle unter **Run → Run Configurations → Java Application** das Profil **AIS Simulator** oder **AIS Empfänger**.
