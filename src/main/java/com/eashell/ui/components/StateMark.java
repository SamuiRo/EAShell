package com.eashell.ui.components;

import com.eashell.service.RunState;
import javafx.scene.Node;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

/**
 * A run's state as a mark. The states differ by shape, not only by color:
 *
 *   idle      a small dull dot         running   a lit pearl
 *   waiting   an empty ring            succeeded a check
 *   stopped   a small square           failed    a cross
 */
public class StateMark extends StackPane {
    public StateMark() {
        getStyleClass().add("state-mark");
        setState(RunState.IDLE);
    }

    public void setState(RunState state) {
        Node mark;
        switch (state) {
            case RUNNING -> mark = region("mark-pearl");
            case WAITING, STOPPING -> mark = region("mark-ring");
            case SUCCEEDED -> mark = icon(Icons.CHECK, "mark-check");
            case FAILED -> mark = icon(Icons.CROSS, "mark-cross");
            case STOPPED -> mark = region("mark-square");
            default -> mark = region("mark-dot");
        }
        getChildren().setAll(mark);
    }

    private static Region region(String styleClass) {
        Region region = new Region();
        region.getStyleClass().add(styleClass);
        return region;
    }

    private static Node icon(Icons icon, String styleClass) {
        Node node = icon.create();
        node.getStyleClass().add(styleClass);
        return node;
    }
}
