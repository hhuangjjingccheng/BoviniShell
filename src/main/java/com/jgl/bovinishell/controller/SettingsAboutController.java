package com.jgl.bovinishell.controller;

import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

public class SettingsAboutController implements ISettingsPage {
    private static final Logger log = LoggerFactory.getLogger(SettingsAboutController.class);

    @FXML private Label versionLabel;
    @FXML private TextArea noticesArea;

    private final BooleanProperty dirty = new SimpleBooleanProperty(false);

    public void init() {
        // Here we could load version dynamically from a properties file or manifest if needed
        versionLabel.setText("Version: 1.0.0");

        // Load NOTICES.txt
        try (InputStream is = getClass().getResourceAsStream("/NOTICES.txt")) {
            if (is != null) {
                String notices = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                noticesArea.setText(notices);
            } else {
                noticesArea.setText("NOTICES.txt not found.");
            }
        } catch (Exception e) {
            log.error("Failed to load NOTICES.txt", e);
            noticesArea.setText("Failed to load notices.");
        }
    }

    @Override
    public BooleanProperty dirtyProperty() {
        return dirty;
    }

    @Override
    public void applyChanges() {
        // About page is read-only, nothing to apply
    }

    @Override
    public void cancelChanges() {
        // Nothing to cancel
    }
}
