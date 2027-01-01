package com.eashell.service;

import java.util.regex.Pattern;

/** One line of program output, with a hint of how to color it. */
public record ConsoleLine(String text, Tone tone) {
    public enum Tone { PLAIN, WARNING, ERROR, INPUT }

    // Only the unmistakable shapes: a wrongly red line costs more trust than a missed one.
    // "0 errors", "error-handler.js" or "no warnings" must stay plain.
    private static final Pattern ERROR = Pattern.compile(
            "^\\s*(?:not ok\\b|(?:npm )?(?:ERR!|ERROR|FATAL|FAILED?)(?=[:\\s!\\]])|\\[(?:ERROR|FATAL)]"
                    + "|(?:fatal|error|\\w*Error|\\w*Exception)(?: \\w+\\d+)?:\\s|Traceback \\(most recent)");
    private static final Pattern WARNING = Pattern.compile(
            "^\\s*(?:\\[WARN(?:ING)?]|(?:npm )?WARN(?:ING)?(?=[:\\s!\\]])|[Ww]arning:\\s)");

    public static ConsoleLine of(String text) {
        if (ERROR.matcher(text).find()) {
            return new ConsoleLine(text, Tone.ERROR);
        }
        return new ConsoleLine(text, WARNING.matcher(text).find() ? Tone.WARNING : Tone.PLAIN);
    }
}
