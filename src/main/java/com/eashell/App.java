package com.eashell;

import com.eashell.model.SettingsRepository;
import com.eashell.ui.MainWindow;
import com.eashell.ui.dialogs.DialogButtons;
import com.eashell.util.I18n;
import com.eashell.util.Language;
import com.eashell.util.SingleInstanceLock;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.Stage;

import java.util.Locale;
import java.util.Objects;

/**
 * EA Shell - Developer Script Launcher
 * Main application entry point
 */
public class App extends Application {

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primaryStage) {
        // First of all, so that even the "already running" warning below is translated.
        // Reading settings.json before taking the lock is harmless - it is only read here.
        Language language = new SettingsRepository().load().getLanguage();
        I18n.setLanguage(language);
        // Also the JVM default: JavaFX's own built-in text (e.g. the TextArea context menu)
        // follows it, and otherwise could show up in the OS language next to an English UI.
        Locale.setDefault(language.getLocale());

        if (!SingleInstanceLock.tryAcquire()) {
            DialogButtons.messageBox(Alert.AlertType.WARNING, I18n.t("app.alreadyRunning")).showAndWait();
            Platform.exit();
            return;
        }

        try {
            Image icon = new Image(
                    Objects.requireNonNull(
                            getClass().getResourceAsStream("/app.png")
                    )
            );

            primaryStage.getIcons().add(icon);
        } catch (Exception e) {
            System.err.println("Unable to load icon: " + e.getMessage());
            e.printStackTrace();
        }

        MainWindow mainWindow = new MainWindow(primaryStage);
        mainWindow.show();
    }

    @Override
    public void stop() {
        SingleInstanceLock.release();
    }
}