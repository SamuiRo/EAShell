package com.eashell.ui.components;

import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

/**
 * The app's own icon set: 16 x 16 outlines of one weight, colored by CSS (.icon), so they
 * follow the theme and look the same on every machine - unlike the emoji they replace.
 */
public enum Icons {
    PLAY("M4.5 2.5 L13.5 8 L4.5 13.5 Z", true),
    STOP("M3.5 3.5 H12.5 V12.5 H3.5 Z", true),
    RESTART("M13 8 A5 5 0 1 1 11.2 4.2 M11.6 1.6 V4.6 H8.6", false),
    PLUS("M8 2.5 V13.5 M2.5 8 H13.5", false),
    SEARCH("M11.5 7 A4.5 4.5 0 1 1 2.5 7 A4.5 4.5 0 1 1 11.5 7 M10.3 10.3 L14 14", false),
    SETTINGS("M2 4.5 H8.2 M12.2 4.5 H14 M12.2 4.5 A2 2 0 1 1 8.2 4.5 A2 2 0 1 1 12.2 4.5 "
            + "M2 11.5 H3.8 M7.8 11.5 H14 M7.8 11.5 A2 2 0 1 1 3.8 11.5 A2 2 0 1 1 7.8 11.5", false),
    HELP("M5.2 5.6 A2.8 2.8 0 1 1 8 8.6 V10.2 M8 13.2 V13.3", false),
    LINK("M6.6 9.4 A2.7 2.7 0 0 0 10.4 9.4 L13 6.8 A2.7 2.7 0 0 0 9.2 3 L8.3 3.9 "
            + "M9.4 6.6 A2.7 2.7 0 0 0 5.6 6.6 L3 9.2 A2.7 2.7 0 0 0 6.8 13 L7.7 12.1", false),
    EDIT("M2.5 13.5 L3.2 10.4 L10.9 2.7 L13.3 5.1 L5.6 12.8 Z", false),
    TRASH("M2.5 4.2 H13.5 M6 4.2 V2.5 H10 V4.2 M4 4.2 L4.7 13.5 H11.3 L12 4.2", false),
    FOLDER("M1.8 12.8 V3.2 H6.2 L7.8 5.2 H14.2 V12.8 Z", false),
    NOTE("M3 2.5 H13 V9.5 L9 13.5 H3 Z M13 9.5 H9 V13.5", false),
    MORE("M3.4 8 A0.4 0.4 0 1 1 3.4 7.99 M8.4 8 A0.4 0.4 0 1 1 8.4 7.99 M13.4 8 A0.4 0.4 0 1 1 13.4 7.99", false),
    DOWN("M8 2.5 V13 M3.5 8.5 L8 13 L12.5 8.5", false),
    CHECK("M3 8.4 L6.5 12 L13 4.6", false),
    CROSS("M4 4 L12 12 M12 4 L4 12", false),
    CLEAR("M2.5 4 H13.5 M2.5 8 H9 M2.5 12 H6.5 M10.5 9.8 L14 13.3 M14 9.8 L10.5 13.3", false);

    private static final double SIZE = 16;

    private final String path;
    private final boolean filled;

    Icons(String path, boolean filled) {
        this.path = path;
        this.filled = filled;
    }

    public Node create() {
        SVGPath shape = new SVGPath();
        shape.setContent(path);
        shape.getStyleClass().add(filled ? "icon-filled" : "icon");
        // Unmanaged at its own coordinates: centering by the outline's bounds would shift
        // every icon by a different fraction of a pixel.
        shape.setManaged(false);
        StackPane box = new StackPane(shape);
        box.setMinSize(SIZE, SIZE);
        box.setPrefSize(SIZE, SIZE);
        box.setMaxSize(SIZE, SIZE);
        box.setMouseTransparent(true);
        return box;
    }

    /** An icon-only button. The tooltip doubles as its accessible name. */
    public Button button(String tooltip, Runnable action) {
        Button button = new Button(null, create());
        button.getStyleClass().add("icon-button");
        button.setTooltip(new Tooltip(tooltip));
        button.setAccessibleText(tooltip);
        button.setOnAction(e -> action.run());
        return button;
    }
}
