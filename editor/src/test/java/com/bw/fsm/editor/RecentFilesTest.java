package com.bw.fsm.editor;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import org.testng.annotations.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.prefs.Preferences;

public class RecentFilesTest {

    @Test
    public void latestFileIsFirst() {
        RecentFiles files = new RecentFiles("");
        files.add(Path.of("a.scxml"));
        files.add(Path.of("b.scxml"));
        files.add(Path.of("a.scxml"));
        assertEquals(files.getFiles(), List.of(Path.of("a.scxml"), Path.of("b.scxml")));
        assertEquals(new RecentFiles(files.toString()).getFiles(), files.getFiles());
        files.remove(Path.of("a.scxml"));
        assertEquals(files.toString(), "b.scxml");
    }

    @Test
    public void numberIsLimited() {
        RecentFiles files = new RecentFiles("");
        for (int i = 0; i < 20; ++i) {
            files.add(Path.of(i + ".scxml"));
        }
        assertEquals(files.getFiles().size(), RecentFiles.MAX_FILES);
        assertEquals(files.getFiles().getFirst(), Path.of("19.scxml"));
        for (int i = 0; i < 10; ++i) {
            files.add(Path.of("x".repeat(1000) + i));
        }
        assertTrue(files.toString().length() <= Preferences.MAX_VALUE_LENGTH);
    }
}
