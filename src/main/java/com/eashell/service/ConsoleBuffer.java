package com.eashell.service;

import com.eashell.util.Constants;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import java.util.ArrayList;
import java.util.List;

/**
 * The console's text as a list of lines, with a terminal's carriage-return behavior.
 *
 * Only a *bare* \r rewinds to the start of the line (progress bars collapse into one updating
 * line); \r\n is an ordinary Windows line ending and keeps it (IMPROVEMENTS item 33). Whether
 * a \r is bare is known from the next character only, and that may come with the next chunk,
 * so the decision is carried over in pendingCarriageReturn. Runs of \r (\r\r\n) count as one.
 *
 * Not thread-safe: the list is shown by the UI, so it is written on the FX thread only.
 */
public class ConsoleBuffer {
    private final ObservableList<ConsoleLine> lines = FXCollections.observableArrayList();
    private final StringBuilder current = new StringBuilder(); // the last, unfinished line
    private boolean currentShown = false;                      // is it the list's last element?
    private boolean pendingCarriageReturn = false;

    public ObservableList<ConsoleLine> getLines() {
        return lines;
    }

    public void write(String text) {
        List<ConsoleLine> fresh = new ArrayList<>();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (pendingCarriageReturn && c != '\r') {
                pendingCarriageReturn = false;
                if (c != '\n') {
                    current.setLength(0);
                }
            }
            if (c == '\r') {
                pendingCarriageReturn = true;
            } else if (c == '\n') {
                fresh.add(ConsoleLine.of(current.toString()));
                current.setLength(0);
            } else {
                if (c == '\t') { // to the next tab stop, as a terminal does
                    current.append(" ".repeat(Constants.CONSOLE_TAB_WIDTH - current.length() % Constants.CONSOLE_TAB_WIDTH));
                } else {
                    current.append(c);
                }
                if (current.length() >= Constants.MAX_CONSOLE_LINE_LENGTH) { // e.g. minified code
                    fresh.add(ConsoleLine.of(current.toString()));
                    current.setLength(0);
                }
            }
        }
        boolean showCurrent = current.length() > 0;
        if (showCurrent) {
            fresh.add(ConsoleLine.of(current.toString()));
        }
        publish(fresh);
        currentShown = showCurrent;
    }

    /** What the user typed. It continues the unfinished line, as in a terminal: "Go on? (y/n) y". */
    public void writeInput(String text) {
        String line = current + text;
        current.setLength(0);
        publish(List.of(new ConsoleLine(line, ConsoleLine.Tone.INPUT)));
        currentShown = false;
    }

    public void clear() {
        lines.clear();
        current.setLength(0);
        currentShown = false;
    }

    private void publish(List<ConsoleLine> fresh) {
        if (currentShown) {
            if (fresh.isEmpty()) {
                lines.remove(lines.size() - 1);
                return;
            }
            lines.set(lines.size() - 1, fresh.get(0));
            fresh = fresh.subList(1, fresh.size());
        }
        if (fresh.size() > Constants.MAX_CONSOLE_LINES) {
            fresh = fresh.subList(fresh.size() - Constants.MAX_CONSOLE_LINES, fresh.size());
        }
        int excess = lines.size() + fresh.size() - Constants.MAX_CONSOLE_LINES;
        if (excess > 0) {
            lines.remove(0, excess);
        }
        if (!fresh.isEmpty()) {
            lines.addAll(fresh);
        }
    }
}
