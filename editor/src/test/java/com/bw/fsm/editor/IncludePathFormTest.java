package com.bw.fsm.editor;

import org.testng.annotations.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.expectThrows;

public class IncludePathFormTest {

    @Test
    public void foldersAreRead() throws Exception {
        Path folder = Files.createTempDirectory("paths").toAbsolutePath().normalize();
        try {
            assertEquals(new IncludePathForm(List.of()).getPaths(), List.of());
            assertEquals(new IncludePathForm(List.of(folder)).getPaths(), List.of(folder));
            Path missing = folder.resolve("missing");
            expectThrows(IllegalArgumentException.class, () -> new IncludePathForm(List.of(folder, missing)).getPaths());
            assertEquals(IncludePathForm.parse(" " + folder + " ;;" + missing + ";" + folder, ";"), List.of(folder, missing));
        } finally {
            Files.delete(folder);
        }
    }
}
