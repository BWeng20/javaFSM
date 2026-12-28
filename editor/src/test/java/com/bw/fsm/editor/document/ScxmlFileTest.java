package com.bw.fsm.editor.document;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class ScxmlFileTest {

    private Path path;

    @BeforeMethod
    public void createFile() throws IOException {
        path = Files.createTempFile("editor", ".scxml");
    }

    @AfterMethod
    public void deleteFile() throws IOException {
        Files.delete(path);
    }

    private void checkEncoding(String text, Charset charset) throws IOException {
        Files.writeString(path, text, charset);
        byte[] content = Files.readAllBytes(path);
        ScxmlFile file = new ScxmlFile(path);
        assertEquals(file.getText(), text.replace("\uFEFF", ""));
        file.write(file.getText());
        assertEquals(Files.readAllBytes(path), content);
    }

    @Test
    public void encodingIsKept() throws IOException {
        checkEncoding("<scxml name='\u00e4'/>", StandardCharsets.UTF_8);
        checkEncoding("\uFEFF<scxml name='\u00e4'/>", StandardCharsets.UTF_8);
        checkEncoding("\uFEFF<scxml name='\u00e4'/>", StandardCharsets.UTF_16LE);
        checkEncoding("<?xml version='1.0' encoding='ISO-8859-1'?><scxml name='\u00e4'/>", StandardCharsets.ISO_8859_1);
    }

    @Test
    public void unknownCharactersAreNotReplaced() throws IOException {
        String text = "<?xml version='1.0' encoding='ISO-8859-1'?><scxml/>";
        Files.writeString(path, text);
        ScxmlFile file = new ScxmlFile(path);
        expectThrows(IOException.class, () -> file.write(text + "\u20ac"));
        assertEquals(Files.readString(path), text);
    }

    @Test
    public void outsideChangesAreDetected() throws IOException {
        Files.writeString(path, "<scxml/>");
        ScxmlFile file = new ScxmlFile(path);
        file.write("<scxml></scxml>");
        assertFalse(file.isChangedOutside());
        Files.writeString(path, "<scxml/>");
        assertTrue(file.isChangedOutside());
    }
}
