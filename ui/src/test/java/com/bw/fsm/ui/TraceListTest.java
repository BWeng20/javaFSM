package com.bw.fsm.ui;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;

import com.bw.fsm.ui.sessions.SessionStore;
import com.bw.fsm.ui.sessions.TraceSession;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import javax.swing.AbstractButton;
import javax.swing.JTable;
import java.awt.Component;
import java.awt.Container;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

public class TraceListTest {

    private final SessionStore store = new SessionStore(new SessionStore.Listener() {
        @Override
        public void sessionsReplaced() {
            // Not needed
        }

        @Override
        public void sessionAdded(TraceSession session) {
            // Not needed
        }

        @Override
        public void sessionRemoved(TraceSession session) {
            // Not needed
        }

        @Override
        public void sessionsChanged(Collection<TraceSession> sessions) {
            list.setSession(session);
        }
    });
    private TraceList list;
    private JTable table;
    private TraceSession session;

    @BeforeMethod
    public void setUp() throws Exception {
        list = new TraceList();
        table = list.getTable();
        store.replaceSessions(new ObjectMapper().readTree(
                "[{\"session\":1,\"name\":\"\",\"phase\":\"running\",\"activeStates\":[]}]"));
        session = store.getSession(1);
    }

    private void enter(String... states) throws Exception {
        store.addTraces(new ObjectMapper().readTree(Arrays.stream(states)
                .map(state -> "{\"session\":1,\"type\":\"stateEntered\",\"timeMs\":0,\"state\":\"" + state + "\"}")
                .collect(Collectors.joining(",", "[", "]"))));
    }

    private List<String> getTexts() {
        return IntStream.range(0, table.getRowCount()).mapToObj(row -> table.getValueAt(row, 1).toString()
                .replaceAll(".*[ <]([a-z0-9]+)>?$", "$1")).toList();
    }

    private AbstractButton findButton(Container container, String text) {
        for (Component child : container.getComponents()) {
            if (child instanceof AbstractButton button && text.equals(button.getText())) {
                return button;
            }
            AbstractButton button = child instanceof Container inner ? findButton(inner, text) : null;
            if (button != null) {
                return button;
            }
        }
        return null;
    }

    private String getTitle() {
        return table.getColumnModel().getColumn(1).getHeaderValue().toString();
    }

    @Test
    public void tracesAreFiltered() throws Exception {
        enter("red", "green", "red2");
        assertEquals(getTexts(), List.of("red", "green", "red2"));
        assertEquals(getTitle(), "Trace");
        list.getFilter().setText(" RED ");
        assertEquals(getTexts(), List.of("red", "red2"));
        assertEquals(getTitle(), "Trace (2 of 3)");
        enter("yellow", "red3");
        assertEquals(getTexts(), List.of("red", "red2", "red3"));
        assertEquals(getTitle(), "Trace (3 of 5)");
        list.getFilter().setText("unknown");
        assertEquals(getTitle(), "Trace (0 of 5)");
        assertFalse(findButton(list, "Copy").isEnabled());
        assertTrue(findButton(list, "Clear").isEnabled());
        list.getFilter().setText("");
        assertEquals(getTexts().size(), 5);
    }

    @Test
    public void filterFindsStartOfWords() {
        for (String text : List.of("Entered red", "Received time.red", "Transition RED \u2192 green", "Raised e {\"red\":1}",
                "Exited isRed", "Entered red2", "Entered s_red")) {
            assertTrue(TraceList.matches(text, "red"), text);
        }
        assertFalse(TraceList.matches("Entered green", "red"));
        assertFalse(TraceList.matches("", "red"));
        assertTrue(TraceList.matches("Entered green", "entered gr"));
        assertTrue(TraceList.matches("Received time.red", ".RED"));
        assertFalse(TraceList.matches("Exited HIRED", "red"));
    }

    @Test
    public void tracesAreRemoved() throws Exception {
        assertFalse(findButton(list, "Clear").isEnabled());
        enter("a", "b");
        list.getFilter().setText("a");
        findButton(list, "Clear").doClick();
        list.getFilter().setText("");
        assertEquals(getTexts(), List.of());
        assertFalse(findButton(list, "Clear").isEnabled());
        // Only the list is cleared.
        assertEquals(List.copyOf(session.getActiveStates()), List.of("a", "b"));
        enter("c");
        assertEquals(getTexts(), List.of("c"));
    }

    @Test
    public void selectedTracesAreCopied() throws Exception {
        enter("a", "b", "c");
        String[] all = list.getTextToCopy().split("\n");
        assertEquals(all.length, 3);
        assertTrue(all[1].matches("\\d\\d:\\d\\d:\\d\\d\\.\\d{3}\t.*b.*"), all[1]);
        table.setRowSelectionInterval(1, 2);
        assertEquals(list.getTextToCopy(), all[1] + "\n" + all[2]);
    }

    /**
     * Otherwise nothing could be copied while the FSM is running. The traces of this test are equal, only the instances are different.
     */
    @Test
    public void newTracesKeepTheSelection() throws Exception {
        enter(IntStream.range(0, 999).mapToObj(i -> "x").toArray(String[]::new));
        table.setRowSelectionInterval(500, 501);
        enter("x");
        assertEquals(table.getRowCount(), 1000);
        assertEquals(table.getSelectedRows(), new int[]{500, 501});
        // Now the oldest ones are removed.
        enter("x", "x", "y");
        assertEquals(table.getRowCount(), 1000);
        assertEquals(table.getSelectedRows(), new int[]{497, 498});
        assertEquals(getTexts().getLast(), "y");
        enter(IntStream.range(0, 498).mapToObj(i -> "z").toArray(String[]::new));
        assertEquals(table.getSelectedRows(), new int[]{0});
        enter("z");
        assertEquals(table.getSelectedRows(), new int[0]);
        list.setSession(null);
        assertEquals(table.getRowCount(), 0);
    }
}
