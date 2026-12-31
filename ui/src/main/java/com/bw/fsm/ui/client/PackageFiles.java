package com.bw.fsm.ui.client;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An SCXML file with all local files it needs: scripts, data, includes and invoked FSMs.<br>
 * Only fixed paths can be followed, files with calculated paths have to be added explicitly.
 */
public final class PackageFiles {

    /**
     * At least two characters, to distinguish it from the drives of Windows.
     */
    private static final Pattern SCHEME = Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]+):(.*)", Pattern.DOTALL);
    private static final Pattern DRIVE = Pattern.compile("[a-zA-Z]:.*", Pattern.DOTALL);

    /**
     * The files at the time of an upload.
     *
     * @param main     The file with the FSM to start.
     * @param contents Contents by absolute path.
     */
    public record Snapshot(@NotNull Path main, @NotNull Map<String, String> contents) {
    }

    private final Path main;
    /**
     * Contents by absolute path. The folders are only cut off at the end, as "../" can lead to a folder above the main
     * file. No instances of Path, as the server also distinguishes upper and lower case if this computer doesn't.
     */
    private final Map<String, String> files = new LinkedHashMap<>();
    private final List<String> notes = new ArrayList<>();
    private final Set<Path> added = new LinkedHashSet<>();

    /**
     * Reads the file with the FSM to start and all files it needs.
     *
     * @throws IOException If the main file can't be read. Problems with other files are only noted.
     */
    public PackageFiles(@NotNull Path mainFile) throws IOException {
        main = normalize(mainFile);
        readWithReferences(main);
    }

    /**
     * Reads all files again, as they were possibly modified.
     *
     * @throws IOException If the main file or an added file can't be read.
     */
    public void reload() throws IOException {
        files.clear();
        notes.clear();
        readWithReferences(main);
        for (Path file : added) {
            readWithReferences(file);
        }
    }

    private static @NotNull Path normalize(@NotNull Path file) {
        return file.toAbsolutePath().normalize();
    }

    /**
     * Adds a file and all files it needs.
     *
     * @throws IOException If the file can't be read or if it is on another drive.
     */
    public void add(@NotNull Path file) throws IOException {
        Path path = normalize(file);
        readWithReferences(path);
        added.add(path);
    }

    private void readWithReferences(@NotNull Path path) throws IOException {
        if (!path.getRoot().equals(main.getRoot())) {
            throw new IOException(path + " has to be on the same drive as " + main);
        }
        if (!files.containsKey(path.toString())) {
            String content = read(path);
            files.put(path.toString(), content);
            if (isXml(path)) {
                addReferences(path, content);
            }
        }
    }

    private static @NotNull String read(@NotNull Path file) throws IOException {
        try {
            return Files.readString(file);
        } catch (CharacterCodingException e) {
            throw new IOException(file + " is no text file with UTF-8 encoding", e);
        } catch (IOException e) {
            throw new IOException("Can't read " + file, e);
        }
    }

    private boolean isXml(@NotNull Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return file.equals(main) || name.endsWith(".scxml") || name.endsWith(".xml");
    }

    private void addReferences(@NotNull Path file, @NotNull String content) {
        String xml = content.startsWith("\uFEFF") ? content.substring(1) : content;
        if (!xml.startsWith("<?") && !xml.startsWith("<!DOCTYPE")) {
            // Included files are possibly fragments without a single root element.
            xml = "<fragment>" + xml + "</fragment>";
        }
        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        // Same as in the server, a missing declaration of a namespace is no error.
        factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, false);
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(xml));
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT) {
                    addReferences(file, reader);
                }
            }
            reader.close();
        } catch (XMLStreamException e) {
            // The server checks the file, it has the better message.
            note(file, "Is no valid XML, so possibly some files are missing");
        }
    }

    private void addReferences(@NotNull Path file, @NotNull XMLStreamReader reader) {
        String element = reader.getLocalName();
        element = element.substring(element.indexOf(':') + 1);
        switch (element) {
            case "script", "data", "invoke" -> {
                String expression = reader.getAttributeValue(null, "srcexpr");
                if (expression != null && element.equals("invoke")) {
                    note(file, "The path \"" + expression + "\" is calculated. Add the file if it is needed");
                }
                addReference(file, element, reader.getAttributeValue(null, "src"));
            }
            case "include" -> addReference(file, element, reader.getAttributeValue(null, "href"));
            default -> {
                // Has no files.
            }
        }
    }

    private void addReference(@NotNull Path file, @NotNull String element, @Nullable String reference) {
        if (reference == null || reference.isBlank()) {
            return;
        }
        String path = reference;
        Matcher matcher = SCHEME.matcher(reference);
        if (matcher.matches()) {
            if (!"file".equalsIgnoreCase(matcher.group(1))) {
                note(file, "\"" + reference + "\" is loaded from the web, the server has to allow this");
                return;
            }
            path = matcher.group(2);
        }
        // Also with a leading "/" the server searches relative to the file first.
        path = path.replaceFirst("^[/\\\\]+", "");
        if (DRIVE.matcher(path).matches()) {
            note(file, "\"" + reference + "\" is an absolute path, the server uses the file on its own computer if this is allowed");
            return;
        }
        if (element.equals("invoke") && path.toLowerCase(Locale.ROOT).endsWith(".rfsm")) {
            note(file, "\"" + reference + "\" is a binary FSM, these can't be uploaded");
            return;
        }
        try {
            Path referenced = file.resolveSibling(path.replace('\\', '/'));
            if (Files.isRegularFile(referenced)) {
                readWithReferences(normalize(referenced));
            } else {
                note(file, "\"" + reference + "\" was not found, the server searches it in its include paths");
            }
        } catch (InvalidPathException | IOException e) {
            note(file, e.getMessage());
        }
    }

    private void note(@NotNull Path file, @NotNull String text) {
        String note = file.getFileName() + ": " + text;
        if (!notes.contains(note)) {
            notes.add(note);
        }
    }

    /**
     * Gets hints about files that are not part of the package.
     */
    public @NotNull List<String> getNotes() {
        return Collections.unmodifiableList(notes);
    }

    private @NotNull Path getFolder() {
        Path folder = main.getParent();
        for (String file : files.keySet()) {
            while (!Path.of(file).startsWith(folder)) {
                folder = folder.getParent();
            }
        }
        return folder;
    }

    private static @NotNull String getName(@NotNull Path folder, @NotNull Path file) {
        return folder.relativize(file).toString().replace('\\', '/');
    }

    /**
     * Gets the local folder that contains the file with the FSM to start.
     */
    public @NotNull Path getMainFolder() {
        return main.getParent();
    }

    /**
     * Gets the name of the file with the FSM to start.
     */
    public @NotNull String getMainName() {
        return getName(getFolder(), main);
    }

    /**
     * Gets a copy of the current contents.
     */
    public @NotNull Snapshot getSnapshot() {
        return new Snapshot(main, Map.copyOf(files));
    }

    /**
     * Gets all contents by name. Names are relative to the innermost folder that contains all files.
     */
    public @NotNull Map<String, String> getContents() {
        Path folder = getFolder();
        Map<String, String> contents = new TreeMap<>();
        files.forEach((file, content) -> contents.put(getName(folder, Path.of(file)), content));
        return contents;
    }
}
