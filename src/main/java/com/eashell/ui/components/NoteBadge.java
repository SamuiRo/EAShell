package com.eashell.ui.components;

import com.eashell.util.Constants;
import com.eashell.util.I18n;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * NOTE BADGE - a small note icon next to a group's name
 *
 * With a note: always visible; hovering shows the note in a tooltip.
 * Without one (editable items only): invisible until the group header is hovered
 * (CSS: .note-badge.note-empty), then click to add a note - so empty notes cost no space and
 * no visual noise. Read-only items (linked projects) get no badge at all without a note.
 * A script's own note needs no badge: ScriptPanel shows it in full.
 *
 * Clicks are consumed so a badge in a TitledPane header doesn't also collapse the group.
 */
public class NoteBadge extends StackPane {

    /**
     * @param note   current note, or null
     * @param onEdit called on click; null = read-only (caller shouldn't create a badge for a
     *               read-only item without a note)
     */
    public NoteBadge(String note, Runnable onEdit) {
        super(Icons.NOTE.create());
        getStyleClass().add("note-badge");
        boolean hasNote = note != null && !note.isBlank();
        if (!hasNote) {
            getStyleClass().add("note-empty");
        }

        String tip = hasNote ? note : I18n.t("note.add");
        Tooltip tooltip = new Tooltip(tip);
        tooltip.setWrapText(true);
        tooltip.setMaxWidth(Constants.NOTE_TOOLTIP_MAX_WIDTH);
        tooltip.setShowDelay(Duration.millis(Constants.NOTE_TOOLTIP_SHOW_DELAY_MS));
        tooltip.setShowDuration(Duration.INDEFINITE); // long notes need reading time
        tooltip.getStyleClass().add("note-tooltip");
        Tooltip.install(this, tooltip);

        if (onEdit != null) {
            getStyleClass().add("note-editable");
            setOnMouseClicked(e -> {
                e.consume();
                onEdit.run();
            });
        }
    }
}
