package com.eashell.ui.components;

import com.eashell.service.ConsoleBuffer;
import com.eashell.service.ConsoleLine;
import com.eashell.util.Constants;
import com.eashell.util.I18n;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.IndexedCell;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuItem;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.LineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.PathElement;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.util.Duration;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * CONSOLE OUTPUT - a read-only text view built from lines
 *
 * A ListView instead of a TextArea, because a TextArea can neither color a line nor make a
 * link clickable, and slows down with long output. What a TextArea gave for free is done here:
 * selecting text across lines with the mouse (double click = word, triple = line), Ctrl+A,
 * Ctrl+C and a context menu.
 *
 * It follows the output only while it is scrolled to the end, so reading earlier lines isn't
 * interrupted; followingProperty() tells the panel when to offer "jump to the end".
 */
public class ConsoleView extends ListView<ConsoleLine> {
    private static final Pattern LINK = Pattern.compile("https?://[^\\s\"'<>()\\[\\]]*[^\\s\"'<>()\\[\\].,;:!?]");

    private static final double BEYOND_THE_END = 100_000;

    /** A place in the text. Line indexes move when old lines are dropped - see onLinesChanged. */
    private record Place(int line, int column) implements Comparable<Place> {
        @Override
        public int compareTo(Place o) {
            return line != o.line ? Integer.compare(line, o.line) : Integer.compare(column, o.column);
        }
    }

    private final ReadOnlyBooleanWrapper following = new ReadOnlyBooleanWrapper(true);
    // Weak: refresh() replaces every cell, and the old ones must not pile up here.
    private final Set<LineCell> cells = Collections.newSetFromMap(new WeakHashMap<>());
    private final Consumer<String> onOpenLink;
    private final ListChangeListener<ConsoleLine> linesListener = this::onLinesChanged;
    private ConsoleBuffer buffer;
    private boolean wrapText = true;

    private Place anchor; // where the selection was started
    private Place head;   // where it ends now
    private double dragX;
    private double dragY;
    private final Timeline dragScroll = new Timeline(new KeyFrame(Duration.millis(30), e -> scrollWhileDragging()));

    private final Timeline settle = new Timeline(new KeyFrame(Duration.millis(60), e -> settleAtEnd()));

    public ConsoleView(Consumer<String> onOpenLink) {
        this.onOpenLink = onOpenLink;
        getStyleClass().add("console");
        setCellFactory(list -> new LineCell());
        dragScroll.setCycleCount(Animation.INDEFINITE);

        addEventFilter(MouseEvent.MOUSE_PRESSED, this::onPressed);
        addEventFilter(MouseEvent.MOUSE_DRAGGED, this::onDragged);
        addEventFilter(MouseEvent.MOUSE_RELEASED, e -> {
            dragScroll.stop();
            updateFollowing();
        });
        addEventFilter(ScrollEvent.SCROLL, e -> { // a filter: the list consumes the event itself
            if (e.getDeltaY() > 0) {
                following.set(false); // at once, or output arriving meanwhile would jump back down
            }
            updateFollowing();
        });
        addEventFilter(KeyEvent.KEY_PRESSED, this::onKey);
        setContextMenu(createMenu());
        // A smaller window would push the last lines out of sight.
        heightProperty().addListener((obs, old, now) -> keepEndVisible());
        widthProperty().addListener((obs, old, now) -> keepEndVisible());
    }

    public ReadOnlyBooleanProperty followingProperty() {
        return following.getReadOnlyProperty();
    }

    /** Shows another run's output. */
    public void show(ConsoleBuffer next) {
        if (next == buffer) {
            return;
        }
        if (buffer != null) {
            buffer.getLines().removeListener(linesListener);
        }
        buffer = next;
        clearSelection();
        setItems(next == null ? FXCollections.observableArrayList() : next.getLines());
        if (next != null) {
            next.getLines().addListener(linesListener);
        }
        jumpToEnd();
    }

    public void setWrapText(boolean wrapText) {
        if (wrapText == this.wrapText) {
            return; // called on every change in Settings
        }
        this.wrapText = wrapText;
        refresh();
        requestLayout();
    }

    public void jumpToEnd() {
        following.set(true);
        scrollToEnd();
    }

    private void keepEndVisible() {
        if (following.get()) {
            scrollToEnd();
        }
    }

    private void scrollToEnd() {
        if (!getItems().isEmpty()) {
            scrollTo(getItems().size() - 1);
            Platform.runLater(this::settleAtEnd);
            settle.playFromStart();
        }
    }

    // The flow guesses its length from the line heights it knows, and after a change of width it
    // knows the old ones: it believes to be at the end, and asking for the end again does nothing.
    // So step back a little, let the lines be measured, and scroll further than there is.
    private void settleAtEnd() {
        VirtualFlow<?> flow = flow();
        if (flow == null || !following.get() || getItems().isEmpty()) {
            return;
        }
        layout();
        if (hiddenBelow(flow) > 1) {
            flow.setPosition(0.999);
            layout();
            flow.scrollPixels(BEYOND_THE_END);
        }
    }

    private void onLinesChanged(ListChangeListener.Change<? extends ConsoleLine> change) {
        while (change.next()) {
            boolean droppedFromTop = change.wasRemoved() && !change.wasAdded() && change.getFrom() == 0;
            if (droppedFromTop && !following.get()) {
                holdPlace(change.getRemovedSize());
            }
            if (droppedFromTop && anchor != null) {
                int dropped = change.getRemovedSize();
                if (Math.min(anchor.line, head.line) < dropped) {
                    clearSelection();
                } else {
                    anchor = new Place(anchor.line - dropped, anchor.column);
                    head = new Place(head.line - dropped, head.column);
                }
            }
        }
        keepEndVisible();
    }

    // The list keeps its scroll position as a fraction. With a full buffer every new line pushes
    // an old one out at the top, so the text would run away from under the reader's eyes.
    private void holdPlace(int dropped) {
        VirtualFlow<?> flow = flow();
        IndexedCell<?> first = flow == null ? null : flow.getFirstVisibleCell();
        if (first != null) {
            // A line that is mostly above the edge isn't the one being read.
            boolean hidden = first.getBoundsInParent().getMaxY() < first.getHeight() / 2;
            flow.scrollToTop(Math.max(0, first.getIndex() + (hidden ? 1 : 0) - dropped));
        }
    }

    private VirtualFlow<?> flow() {
        return lookup(".virtual-flow") instanceof VirtualFlow<?> flow ? flow : null;
    }

    // How much of the last line is below the edge; infinite if it isn't there at all.
    private double hiddenBelow(VirtualFlow<?> flow) {
        IndexedCell<?> last = flow.getLastVisibleCell();
        if (last == null || last.getIndex() < getItems().size() - 1) {
            return Double.MAX_VALUE;
        }
        double edge = flow.lookup(".clipped-container") instanceof Region view ? view.getHeight() : flow.getHeight();
        return last.getBoundsInParent().getMaxY() - edge;
    }

    private void updateFollowing() {
        Platform.runLater(() -> {
            VirtualFlow<?> flow = flow();
            following.set(flow == null || getItems().isEmpty() || hiddenBelow(flow) < 2);
        });
    }

    // =========================================================================
    // SELECTION
    // =========================================================================

    private void onPressed(MouseEvent e) {
        if (isOnScrollBar(e)) {
            following.set(false); // updated on release
            return;
        }
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        requestFocus();
        e.consume(); // the ListView would select a whole row
        Place place = placeAt(e.getSceneX(), e.getSceneY());
        if (place == null) {
            return;
        }
        String text = getItems().get(place.line).text();
        if (e.getClickCount() == 2) {
            int from = place.column;
            int to = place.column;
            while (from > 0 && isWordPart(text, from - 1)) {
                from--;
            }
            while (to < text.length() && isWordPart(text, to)) {
                to++;
            }
            select(new Place(place.line, from), new Place(place.line, to));
        } else if (e.getClickCount() >= 3) {
            select(new Place(place.line, 0), new Place(place.line, text.length()));
        } else if (e.isShiftDown() && anchor != null) {
            select(anchor, place);
        } else {
            select(place, place);
        }
    }

    private void onDragged(MouseEvent e) {
        if (!e.isPrimaryButtonDown() || anchor == null || isOnScrollBar(e)) {
            return;
        }
        e.consume();
        dragX = e.getSceneX();
        dragY = e.getSceneY();
        Place place = placeAt(dragX, dragY);
        if (place != null) {
            select(anchor, place);
        }
        double y = sceneToLocal(dragX, dragY).getY();
        if (y < 0 || y > getHeight()) {
            following.set(false);
            dragScroll.play();
        } else {
            dragScroll.stop();
        }
    }

    private void scrollWhileDragging() {
        VirtualFlow<?> flow = flow();
        double y = sceneToLocal(dragX, dragY).getY();
        if (flow == null || (y >= 0 && y <= getHeight())) {
            dragScroll.stop();
            return;
        }
        flow.scrollPixels(y < 0 ? y : y - getHeight());
        Place place = placeAt(dragX, dragY);
        if (place != null) {
            select(anchor, place);
        }
    }

    private static boolean isOnScrollBar(MouseEvent e) {
        for (Node n = e.getPickResult().getIntersectedNode(); n != null; n = n.getParent()) {
            if (n.getStyleClass().contains("scroll-bar")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWordPart(String text, int i) {
        char c = text.charAt(i);
        return Character.isLetterOrDigit(c) || "_-./\\:@".indexOf(c) >= 0; // keeps paths and URLs whole
    }

    // The cell under (or nearest to) a scene point, and the character in it.
    private Place placeAt(double sceneX, double sceneY) {
        LineCell nearest = null;
        double distance = Double.MAX_VALUE;
        for (LineCell cell : cells) {
            if (cell.isEmpty() || !cell.isVisible() || cell.getScene() == null || cell.getIndex() >= getItems().size()) {
                continue;
            }
            double y = cell.sceneToLocal(sceneX, sceneY).getY();
            double d = y < 0 ? -y : Math.max(0, y - cell.getHeight());
            if (d < distance) {
                distance = d;
                nearest = cell;
            }
        }
        if (nearest == null) {
            return null;
        }
        return new Place(nearest.getIndex(), nearest.columnAt(sceneX, sceneY));
    }

    private void select(Place from, Place to) {
        anchor = from;
        head = to;
        cells.forEach(LineCell::paintSelection);
    }

    private void clearSelection() {
        select(null, null);
    }

    private void selectAll() {
        if (!getItems().isEmpty()) {
            int last = getItems().size() - 1;
            select(new Place(0, 0), new Place(last, getItems().get(last).text().length()));
        }
    }

    private String selectedText() {
        if (anchor == null || anchor.equals(head)) {
            return "";
        }
        Place from = anchor.compareTo(head) < 0 ? anchor : head;
        Place to = from == anchor ? head : anchor;
        StringBuilder sb = new StringBuilder();
        for (int i = from.line; i <= Math.min(to.line, getItems().size() - 1); i++) {
            String text = getItems().get(i).text();
            int start = i == from.line ? Math.min(from.column, text.length()) : 0;
            int end = i == to.line ? Math.min(to.column, text.length()) : text.length();
            sb.append(text, Math.min(start, end), end);
            if (i < to.line) {
                sb.append(System.lineSeparator());
            }
        }
        return sb.toString();
    }

    private void copy(String text) {
        if (!text.isEmpty()) {
            ClipboardContent content = new ClipboardContent();
            content.putString(text);
            Clipboard.getSystemClipboard().setContent(content);
        }
    }

    private void onKey(KeyEvent e) {
        if (e.isShortcutDown() && e.getCode() == KeyCode.C) {
            copy(selectedText());
            e.consume();
        } else if (e.isShortcutDown() && e.getCode() == KeyCode.A) {
            selectAll();
            e.consume();
        } else if (e.isShortcutDown() && e.getCode() == KeyCode.END) {
            jumpToEnd();
            e.consume();
        } else if (e.getCode().isNavigationKey()) {
            following.set(false);
            updateFollowing();
        }
    }

    private ContextMenu createMenu() {
        MenuItem copy = new MenuItem(I18n.t("console.copy"));
        copy.setOnAction(e -> copy(selectedText()));
        MenuItem copyAll = new MenuItem(I18n.t("console.copyAll"));
        copyAll.setOnAction(e -> {
            selectAll();
            copy(selectedText());
        });
        MenuItem clear = new MenuItem(I18n.t("console.clear"));
        clear.setOnAction(e -> {
            if (buffer != null) {
                clearSelection();
                buffer.clear();
            }
        });
        ContextMenu menu = new ContextMenu(copy, copyAll, clear);
        menu.setOnShowing(e -> {
            copy.setDisable(selectedText().isEmpty());
            copyAll.setDisable(getItems().isEmpty());
            clear.setDisable(getItems().isEmpty());
        });
        return menu;
    }

    // =========================================================================
    // ONE LINE
    // =========================================================================

    private class LineCell extends ListCell<ConsoleLine> {
        private final TextFlow flow = new TextFlow();
        private final Path selection = new Path();
        private final StackPane content = new StackPane(selection, flow);

        LineCell() {
            cells.add(this);
            selection.getStyleClass().add("console-selection");
            selection.setManaged(false);
            selection.setMouseTransparent(true);
            setText(null);
            setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            setGraphic(content);
        }

        @Override
        protected void updateItem(ConsoleLine line, boolean empty) {
            super.updateItem(line, empty);
            flow.getChildren().clear();
            content.setVisible(!empty);
            if (empty || line == null) {
                return;
            }
            String tone = "console-" + line.tone().name().toLowerCase();
            String text = line.text();
            Matcher matcher = LINK.matcher(text);
            int done = 0;
            while (matcher.find()) {
                addText(text.substring(done, matcher.start()), tone);
                Text link = addText(matcher.group(), "console-link");
                String url = matcher.group();
                link.setCursor(Cursor.HAND);
                link.setOnMouseClicked(e -> {
                    if (e.getButton() == MouseButton.PRIMARY && selectedText().isEmpty()) {
                        onOpenLink.accept(url);
                    }
                });
                done = matcher.end();
            }
            addText(text.substring(done), tone);
            paintSelection();
        }

        private Text addText(String value, String styleClass) {
            Text text = new Text(value);
            text.getStyleClass().addAll("console-text", styleClass);
            if (!value.isEmpty() || flow.getChildren().isEmpty()) {
                flow.getChildren().add(text);
            }
            return text;
        }

        int columnAt(double sceneX, double sceneY) {
            Point2D p = flow.sceneToLocal(sceneX, sceneY);
            int length = getItem() == null ? 0 : getItem().text().length();
            if (p.getY() < 0) {
                return 0;
            }
            if (p.getY() > flow.getHeight()) {
                return length;
            }
            return Math.max(0, Math.min(length, flow.hitTest(p).getInsertionIndex()));
        }

        void paintSelection() {
            selection.getElements().clear();
            if (isEmpty() || getItem() == null || anchor == null || anchor.equals(head)) {
                return;
            }
            Place from = anchor.compareTo(head) < 0 ? anchor : head;
            Place to = from == anchor ? head : anchor;
            int line = getIndex();
            if (line < from.line || line > to.line) {
                return;
            }
            int length = getItem().text().length();
            int start = line == from.line ? from.column : 0;
            int end = line == to.line ? to.column : length;
            if (start < end) {
                selection.getElements().setAll(flow.rangeShape(start, end));
                closeGaps();
            }
        }

        // The shape is one rectangle per visual line (a MoveTo and four LineTo), as tall as the
        // letters. Stretches each to the full line, so selected lines touch.
        private void closeGaps() {
            List<PathElement> parts = selection.getElements();
            double height = fontSize() * Constants.CONSOLE_LINE_HEIGHT;
            for (int i = 0; i + 4 < parts.size(); i += 5) {
                if (!(parts.get(i) instanceof MoveTo start)) {
                    return;
                }
                double top = start.getY();
                for (int j = i + 1; j < i + 5; j++) {
                    if (parts.get(j) instanceof LineTo corner && corner.getY() > top) {
                        corner.setY(top + height);
                    }
                }
            }
            selection.setTranslateY(-(height - fontSize()) / 2);
        }

        private double textWidth() {
            return Math.max(40, ConsoleView.this.getWidth() - 2 * Constants.CONSOLE_PADDING - 10);
        }

        @Override
        protected double computePrefWidth(double height) {
            return wrapText ? 1 : flow.prefWidth(-1) + 2 * Constants.CONSOLE_PADDING;
        }

        @Override
        protected double computePrefHeight(double width) {
            if (flow.getChildren().isEmpty()) {
                return super.computePrefHeight(width);
            }
            flow.applyCss(); // a line that was just added doesn't know its font yet
            flow.setLineSpacing(fontSize() * (Constants.CONSOLE_LINE_HEIGHT - Constants.CONSOLE_FONT_LINE_HEIGHT));
            // TextFlow leaves out the gap after its last line, and a cell usually is one line:
            // without adding it, separate lines would stand closer together than wrapped ones.
            return Math.round(flow.prefHeight(wrapText ? textWidth() : -1)
                    + fontSize() * (Constants.CONSOLE_LINE_HEIGHT - 1));
        }

        private double fontSize() {
            return flow.getChildren().get(0) instanceof Text text ? text.getFont().getSize() : 0;
        }

        @Override
        protected void layoutChildren() {
            double w = wrapText ? textWidth() : flow.prefWidth(-1) + 1;
            content.resizeRelocate(Constants.CONSOLE_PADDING, 0, w, getHeight());
            flow.resizeRelocate(0, 0, w, getHeight());
            paintSelection();
        }
    }
}
