package com.eashell.service;

import com.eashell.util.Constants;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ConsoleBufferTest {
    private final ConsoleBuffer buffer = new ConsoleBuffer();

    private List<String> lines() {
        return buffer.getLines().stream().map(ConsoleLine::text).toList();
    }

    @Test
    void joinsALineThatArrivesInPieces() {
        buffer.write("Hel");
        assertEquals(List.of("Hel"), lines());
        buffer.write("lo\nwor");
        buffer.write("ld");
        assertEquals(List.of("Hello", "world"), lines());
    }

    @Test
    void anUnfinishedPromptIsVisibleAtOnce() {
        buffer.write("Deploy? (y/n) ");
        assertEquals(List.of("Deploy? (y/n) "), lines());
        buffer.writeInput("y");
        buffer.write("ok\n");
        assertEquals(List.of("Deploy? (y/n) y", "ok"), lines());
        assertEquals(ConsoleLine.Tone.INPUT, buffer.getLines().get(0).tone());
    }

    @Test
    void windowsLineEndingsKeepTheLine() {
        buffer.write("one\r\ntwo\r");
        buffer.write("\nthree\r\r\n");
        assertEquals(List.of("one", "two", "three"), lines());
    }

    @Test
    void aBareCarriageReturnRewindsEvenAcrossChunks() {
        buffer.write("10%\r20%\r");
        assertEquals(List.of("20%"), lines());
        buffer.write("30%");
        assertEquals(List.of("30%"), lines());
        buffer.write("\rdone\nnext");
        assertEquals(List.of("done", "next"), lines());
    }

    @Test
    void blankLinesSurvive() {
        buffer.write("a\n\n\nb");
        assertEquals(List.of("a", "", "", "b"), lines());
    }

    @Test
    void tabsGoToTheNextStop() {
        buffer.write("ab\tc");
        assertEquals(List.of("ab      c"), lines());
    }

    @Test
    void theOldestLinesAreDropped() {
        for (int i = 0; i < Constants.MAX_CONSOLE_LINES + 10; i++) {
            buffer.write("line " + i + "\n");
        }
        assertEquals(Constants.MAX_CONSOLE_LINES, lines().size());
        assertEquals("line 10", lines().get(0));
        buffer.write("x\n".repeat(Constants.MAX_CONSOLE_LINES * 2));
        assertEquals(Constants.MAX_CONSOLE_LINES, lines().size());
    }

    @Test
    void aVeryLongLineIsSplit() {
        buffer.write("x".repeat(Constants.MAX_CONSOLE_LINE_LENGTH + 5) + "\n");
        assertEquals(2, lines().size());
        assertEquals("xxxxx", lines().get(1));
    }

    @Test
    void onlyUnmistakableLinesAreColored() {
        for (String text : List.of("Error: no such file", "error TS2304: Cannot find name", "npm ERR! code 1",
                "TypeError: x is not a function", "not ok 3 - coupon", "[ERROR] build failed", "FAILED: link",
                "java.lang.IllegalStateException: closed".substring("java.lang.".length()), "fatal: not a repository")) {
            assertEquals(ConsoleLine.Tone.ERROR, ConsoleLine.of(text).tone(), text);
        }
        for (String text : List.of("0 errors", "error-handler.js 2 kB", "no warnings", "ok 1 - handles an error",
                "Failed tests are listed below", "# fail 0", "Warnings are off", "")) {
            assertEquals(ConsoleLine.Tone.PLAIN, ConsoleLine.of(text).tone(), text);
        }
        assertEquals(ConsoleLine.Tone.WARNING, ConsoleLine.of("npm WARN deprecated x").tone());
        assertEquals(ConsoleLine.Tone.WARNING, ConsoleLine.of("warning: unused variable").tone());
    }
}
