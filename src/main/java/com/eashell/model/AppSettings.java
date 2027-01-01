package com.eashell.model;

import com.eashell.util.Constants;
import com.eashell.util.Language;
import com.eashell.util.Theme;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * User preferences + remembered window state, persisted to settings.json next to (never
 * inside) eashell_data.json - UI state must not be mixed into the script file.
 *
 * Gson builds instances through the no-arg constructor, so the field initializers below are
 * the defaults for any field missing from the file (an older settings.json, or none at all).
 * Values are stored as plain types (the theme as its enum name) and sanitized by
 * {@link #normalize()}, so a hand-edited or outdated file can never break startup.
 */
public class AppSettings {
    private String language = Language.DEFAULT.getCode();
    private String theme = Theme.DEFAULT.name();
    private int consoleFontSize = Constants.DEFAULT_CONSOLE_FONT_SIZE;
    private boolean wrapConsoleText = true;
    private boolean confirmDelete = true;
    private boolean rememberWindow = true;
    private boolean animations = true;

    // Absolute paths of linked projects' eashell.json files, in display order. Linking is
    // always an explicit user action - nothing is ever added here automatically.
    private List<String> linkedProjects = new ArrayList<>();

    // Remembered window geometry - null until the window has been closed once.
    private Double windowX;
    private Double windowY;
    private Double windowWidth;
    private Double windowHeight;
    private boolean windowMaximized;
    private Double listWidth;

    public AppSettings() {
    }

    public AppSettings copy() {
        AppSettings c = new AppSettings();
        c.language = language;
        c.theme = theme;
        c.consoleFontSize = consoleFontSize;
        c.wrapConsoleText = wrapConsoleText;
        c.confirmDelete = confirmDelete;
        c.rememberWindow = rememberWindow;
        c.animations = animations;
        c.linkedProjects = new ArrayList<>(linkedProjects);
        c.windowX = windowX;
        c.windowY = windowY;
        c.windowWidth = windowWidth;
        c.windowHeight = windowHeight;
        c.windowMaximized = windowMaximized;
        c.listWidth = listWidth;
        return c;
    }

    /**
     * Replaces out-of-range values with defaults. Called after every load.
     */
    public AppSettings normalize() {
        language = Language.fromCode(language).getCode();
        linkedProjects = linkedProjects == null ? new ArrayList<>()
                : new ArrayList<>(new LinkedHashSet<>(linkedProjects)); // drop duplicates, keep order
        linkedProjects.removeIf(p -> p == null || p.isBlank());
        theme = Theme.fromId(theme).name();
        if (!Constants.CONSOLE_FONT_SIZES.contains(consoleFontSize)) {
            consoleFontSize = Constants.DEFAULT_CONSOLE_FONT_SIZE;
        }
        windowWidth = usableSize(windowWidth, Constants.MIN_RESTORED_WIDTH, Constants.MIN_WINDOW_WIDTH);
        windowHeight = usableSize(windowHeight, Constants.MIN_RESTORED_HEIGHT, Constants.MIN_WINDOW_HEIGHT);
        if (listWidth != null && (listWidth < Constants.LIST_MIN_WIDTH || listWidth > Constants.LIST_MAX_WIDTH)) {
            listWidth = null;
        }
        return this;
    }

    /** Copies only the user-facing preferences (what the settings dialog edits), not geometry. */
    public void applyPreferencesFrom(AppSettings other) {
        language = other.language;
        theme = other.theme;
        consoleFontSize = other.consoleFontSize;
        wrapConsoleText = other.wrapConsoleText;
        confirmDelete = other.confirmDelete;
        rememberWindow = other.rememberWindow;
        animations = other.animations;
    }

    // Too small to be real = forget it; merely smaller than the window may be now = enlarge it.
    private static Double usableSize(Double size, double leastReal, double leastAllowed) {
        return size == null || size < leastReal ? null : Double.valueOf(Math.max(size, leastAllowed));
    }

    /** Live list - MainWindow adds/removes and then saves. */
    public List<String> getLinkedProjects() {
        return linkedProjects;
    }

    public Language getLanguage() {
        return Language.fromCode(language);
    }

    public void setLanguage(Language language) {
        this.language = (language == null ? Language.DEFAULT : language).getCode();
    }

    public Theme getTheme() {
        return Theme.fromId(theme);
    }

    public void setTheme(Theme theme) {
        this.theme = (theme == null ? Theme.DEFAULT : theme).name();
    }

    public int getConsoleFontSize() {
        return consoleFontSize;
    }

    public void setConsoleFontSize(int consoleFontSize) {
        this.consoleFontSize = consoleFontSize;
    }

    public boolean isWrapConsoleText() {
        return wrapConsoleText;
    }

    public void setWrapConsoleText(boolean wrapConsoleText) {
        this.wrapConsoleText = wrapConsoleText;
    }

    public boolean isConfirmDelete() {
        return confirmDelete;
    }

    public void setConfirmDelete(boolean confirmDelete) {
        this.confirmDelete = confirmDelete;
    }

    public boolean isRememberWindow() {
        return rememberWindow;
    }

    public void setRememberWindow(boolean rememberWindow) {
        this.rememberWindow = rememberWindow;
    }

    public boolean isAnimations() {
        return animations;
    }

    public void setAnimations(boolean animations) {
        this.animations = animations;
    }

    public boolean hasWindowGeometry() {
        return windowX != null && windowY != null && windowWidth != null && windowHeight != null;
    }

    public Double getWindowX() {
        return windowX;
    }

    public Double getWindowY() {
        return windowY;
    }

    public Double getWindowWidth() {
        return windowWidth;
    }

    public Double getWindowHeight() {
        return windowHeight;
    }

    public void setWindowGeometry(double x, double y, double width, double height) {
        this.windowX = x;
        this.windowY = y;
        this.windowWidth = width;
        this.windowHeight = height;
    }

    public void clearWindowGeometry() {
        windowX = windowY = windowWidth = windowHeight = null;
        windowMaximized = false;
        listWidth = null;
    }

    public boolean isWindowMaximized() {
        return windowMaximized;
    }

    public void setWindowMaximized(boolean windowMaximized) {
        this.windowMaximized = windowMaximized;
    }

    public Double getListWidth() {
        return listWidth;
    }

    public void setListWidth(Double listWidth) {
        this.listWidth = listWidth;
    }
}
