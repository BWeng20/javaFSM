package com.bw.fsm.ui;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertSame;

import com.bw.fsm.editor.document.StateNode;
import com.bw.fsm.ui.client.PackageFiles;
import com.bw.fsm.ui.sessions.SessionStore;
import com.bw.fsm.ui.sessions.TraceSession;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

public class SessionFilesTest {

    private static final String MODEL = """
            {'states':[{'name':'on','kind':'state','states':[{'name':'__id1','kind':'state'},
                 {'name':'__id2','kind':'state','transitions':[{'events':['a']}]},
                 {'name':'h','kind':'deepHistory','transitions':[{'targets':['__id9']}]}]},
               {'name':'off','kind':'final'}]}""".replace("__id9", "off");
    private static final String STATES = """
            <state id='on'><history id='h' type='deep'><transition target='off'/></history>
            <state/><state><transition event='a.*'/></state></state>""";

    private static final class NoListener implements SessionStore.Listener {
        @Override
        public void sessionsReplaced() {
        }

        @Override
        public void sessionAdded(TraceSession session) {
        }

        @Override
        public void sessionRemoved(TraceSession session) {
        }

        @Override
        public void sessionsChanged(Collection<TraceSession> sessions) {
        }
    }

    private Path folder;
    private SessionStore store;
    private SessionFiles files;

    @BeforeMethod
    public void createFolder() throws IOException {
        folder = Files.createTempDirectory("session-files").toRealPath();
        store = new SessionStore(new NoListener());
        files = new SessionFiles(store::getSession);
    }

    @AfterMethod
    public void deleteFolder() throws IOException {
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private static JsonNode json(String text) throws IOException {
        return new ObjectMapper().readTree(text.replace('\'', '"'));
    }

    private Path write(String name, String text) throws IOException {
        return Files.writeString(folder.resolve(name), text);
    }

    private TraceSession addSession(String description) throws IOException {
        store.replaceSessions(json("[{'session':1,'name':'x','phase':'running','activeStates':[]," + description + "}]"));
        store.setModel(1, json(MODEL));
        return store.getSession(1);
    }

    @Test
    public void uploadedVersionIsUsed() throws IOException {
        write("part.xml", STATES);
        Path main = write("main.scxml", """
                <scxml xmlns:xi='http://www.w3.org/2001/XInclude'><xi:include href='part.xml' parse='text'/>
                <final id='off'/></scxml>""");
        files.addUpload("main", 2, new PackageFiles(main).getSnapshot());
        // Changes after the upload are not relevant.
        write("part.xml", "<state id='other'/>");
        write("main.scxml", "<scxml/>");

        TraceSession session = addSession("'run':7,'file':'main.scxml'");
        assertNull(files.getDocument(session));
        store.addRuns(json("[{'run':7,'package':'main','version':2}]"));
        SessionDocument document = files.getDocument(session);
        assertNotNull(document);
        assertSame(files.getDocument(session), document);

        store.addTraces(json("""
                [{'session':1,'type':'transitionTaken','source':'__id2','index':0},
                 {'session':1,'type':'stateEntered','state':'on'},
                 {'session':1,'type':'stateEntered','state':'__id2'}]"""));
        StateNode on = document.getDocument().getState("on");
        assertEquals(document.getActiveStates(session), List.of(on, on.getChildren().get(2)));
        assertEquals(document.getLastTransitions(session), on.getChildren().get(2).getTransitions());

        store.replaceSessions(json("[{'session':1,'phase':'running','run':8}]"));
        store.setModel(1, json(MODEL));
        store.addRuns(json("[{'run':8,'package':'main','version':1}]"));
        assertNull(files.getDocument(store.getSession(1)));
    }

    @Test
    public void onlyFilesOfLocalServersAreRead() throws IOException {
        Path file = write("a.scxml", "<scxml>" + STATES + "<final id='off'/></scxml>");
        String description = "'file':'" + file.toString().replace('\\', '/') + "'";
        assertNull(files.getDocument(addSession(description)));
        files.setServer(true);
        assertNotNull(files.getDocument(addSession(description)));
        assertNull(files.getDocument(addSession("'file':'https://host/a.scxml'")));
        assertNull(files.getDocument(addSession("'phase':'running'")));
        for (String changed : List.of("<scxml>" + STATES + "</scxml>", "no xml",
                "<scxml>" + STATES + "<state id='off'/></scxml>",
                "<scxml>" + STATES.replace("a.*", "b") + "<final id='off'/></scxml>",
                "<scxml>" + STATES.replace("target='off'", "target='on'") + "<final id='off'/></scxml>")) {
            write("a.scxml", changed);
            assertNull(files.getDocument(addSession(description)), changed);
        }
    }

    @Test
    public void invokedFilesAreRelativeToTheParent() throws IOException {
        Files.createDirectory(folder.resolve("sub"));
        write("sub/child.scxml", "<scxml>" + STATES + "<final id='off'/></scxml>");
        Path main = write("main.scxml",
                "<scxml><state id='s'><invoke src='sub/child.scxml'/></state></scxml>");
        files.addUpload("main", 1, new PackageFiles(main).getSnapshot());
        store.replaceSessions(json("""
                [{'session':1,'phase':'running','run':1,'file':'main.scxml'},
                 {'session':2,'phase':'running','run':1,'parent':1,'file':'sub/child.scxml'},
                 {'session':3,'phase':'running','run':1,'parent':1}]"""));
        store.addRuns(json("[{'run':1,'package':'main','version':1}]"));
        store.setModel(2, json(MODEL));
        store.setModel(3, json(MODEL));
        assertNotNull(files.getDocument(store.getSession(2)));
        // Part of the text of the parent
        assertNull(files.getDocument(store.getSession(3)));
    }
}
