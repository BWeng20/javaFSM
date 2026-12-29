package com.bw.fsm.serializer;

import com.bw.fsm.*;
import com.bw.fsm.datamodel.SourceCode;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;

class FsmReaderTest {

    private static final String SIMPLE = """
            <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="s0" version="1.0" datamodel="ecmascript">
             <state id="s0"><transition event="go" target="s1"/></state>
             <state id="s1"><transition event="go" target="end"/></state>
             <final id="end"><onentry><log expr="'Finished!!!'"/></onentry></final>
            </scxml>""";

    private static byte[] write(Fsm fsm) throws IOException {
        final ByteArrayOutputStream os = new ByteArrayOutputStream();
        new FsmWriter(new DefaultProtocolWriter(os)).write(fsm);
        return os.toByteArray();
    }

    private static Fsm read(byte[] content) throws IOException {
        return new FsmReader(new DefaultProtocolReader(new ByteArrayInputStream(content))).read();
    }

    /**
     * Writes and reads the document.
     */
    private static Fsm convert(String xml) throws IOException {
        return read(write(new ScxmlReader().parse_from_xml(xml)));
    }

    /**
     * The file was written by rFSM from its "tests/data/simple.scxml".
     */
    @Test
    void read_file() throws Exception {
        URL source = FsmReaderTest.class.getResource("/simple.rfsm");
        try (InputStream is = source.openStream()) {
            Fsm fsm = new FsmReader(new DefaultProtocolReader(is)).read();
            assertEquals(5, fsm.statesNames.size());
            // <log> and <script>
            assertEquals(2, fsm.statesNames.get("end").onentry.getFirst().content.size());
        }
    }

    private static List<String> describe(Fsm fsm) {
        return fsm.statesNames.values().stream().map(state -> {
            final StringBuilder sb = new StringBuilder(state.name);
            sb.append(" in ").append(state.parent == null ? "" : state.parent.name).append(':');
            for (State child : state.states)
                sb.append(' ').append(child.name);
            sb.append(" ->");
            if (state.initial != null)
                for (State target : state.initial.target)
                    sb.append(" initial ").append(target.name);
            for (Transition transition : state.transitions.data)
                for (State target : transition.target)
                    sb.append(' ').append(target.name);
            return sb.toString();
        }).sorted().toList();
    }

    /**
     * States are referenced before they are read.
     */
    @Test
    void nested_states_keep_their_ids() throws IOException {
        final Fsm fsm = new ScxmlReader().parse_from_xml("""
                <scxml initial="b2" datamodel="ecmascript">
                      <state id="a"><transition event="go" target="c"/></state>
                      <state id="b" initial="b2">
                        <state id="b1"/>
                        <state id="b2"><transition event="go" target="a"/></state>
                      </state>
                      <final id="c"/>
                    </scxml>""");
        final Fsm result = read(write(fsm));
        assertTrue(describe(fsm).contains("b2 in b: -> a"), describe(fsm).toString());
        assertEquals(describe(fsm), describe(result));
    }

    @Test
    void incomplete_files_should_fail() throws IOException {
        final byte[] content = write(new ScxmlReader().parse_from_xml(SIMPLE));
        for (int length = 0; length < content.length; ++length) {
            final byte[] part = Arrays.copyOf(content, length);
            assertThrows(IOException.class, () -> read(part), length + " bytes");
        }
        assertDoesNotThrow(() -> read(content));
    }

    /**
     * Older versions of the SCXML reader accepted unknown states.
     */
    @Test
    void unknown_states_should_fail() throws IOException {
        final Fsm fsm = new ScxmlReader().parse_from_xml(SIMPLE);
        fsm.statesNames.get("s1").doc_id = 0;
        final byte[] content = write(fsm);
        assertThrows(IOException.class, () -> read(content));
    }

    private static final String NESTED = """
            <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="p" version="1.0" datamodel="ecmascript">
             <datamodel><data id="d" expr="[1,2]"/></datamodel>
             <state id="p" initial="a"><history id="h"><transition target="b"/></history>
              <onentry><if cond="d"><log expr="1"/><else/><raise event="x"/></if></onentry><onexit><log expr="2"/></onexit>
              <state id="a"><transition event="go x" cond="true" target="b"/>
                <invoke type="scxml" src="x.scxml" namelist="d"><param name="n" expr="1"/></invoke></state>
              <state id="b"><transition event="back" target="h"/><transition event="end" target="end"/></state></state>
             <final id="end"><donedata><param name="n" expr="1"/></donedata></final>
            </scxml>""";

    /**
     * Writes an FSM that was modified to an illegal one and returns the message of the reader.
     */
    private static String read_modified(Consumer<Fsm> modification) throws IOException {
        final Fsm fsm = new ScxmlReader().parse_from_xml(NESTED);
        modification.accept(fsm);
        final byte[] content = write(fsm);
        return assertThrows(IOException.class, () -> read(content)).getMessage();
    }

    @Test
    void damaged_references_should_fail() throws IOException {
        final State missing = new State("missing");
        missing.doc_id = 0;
        final State unknown = new State("unknown");
        unknown.doc_id = 999;
        final Map<String, Consumer<Fsm>> tests = new LinkedHashMap<>();
        tests.put("The target of a transition refers to no state",
                fsm -> fsm.statesNames.get("a").transitions.head().target.add(missing));
        tests.put("A history of state 'p' refers to no state", fsm -> fsm.statesNames.get("p").history.push(missing));
        tests.put("A child of state 'p' refers to no state", fsm -> fsm.statesNames.get("p").states.add(missing));
        // The writer replaces the id
        tests.put("Unknown state #", fsm -> fsm.statesNames.get("a").transitions.head().target.add(unknown));
        // As in files of old rFSM versions
        tests.put("Executable content of state 'p' is missing", fsm -> fsm.statesNames.get("p").onentry.add(null));
        tests.put("State 'a' has several parents", fsm -> fsm.statesNames.get("end").states.add(fsm.statesNames.get("a")));
        tests.put("State 'b' has no parent", fsm -> fsm.statesNames.get("p").states.remove(fsm.statesNames.get("b")));
        // Would be an endless loop
        tests.put("State 'p' has several parents", fsm -> fsm.statesNames.get("p").parent = fsm.statesNames.get("a"));
        for (var test : tests.entrySet()) {
            final String message = read_modified(test.getValue());
            assertTrue(message.contains("damaged") && message.contains(test.getKey()), test.getKey() + ": " + message);
        }
    }

    /**
     * Any wrong byte has to be reported or the result has to be a complete FSM.
     */
    @Test
    void damaged_files_should_not_crash() throws IOException {
        final byte[] content = write(new ScxmlReader().parse_from_xml(NESTED));
        read(content);
        int accepted = 0;
        for (int position = 0; position < content.length; ++position) {
            for (int bit = 0; bit < 8; ++bit) {
                final byte[] damaged = content.clone();
                damaged[position] ^= (byte) (1 << bit);
                final Fsm fsm;
                try {
                    fsm = read(damaged);
                } catch (IOException e) {
                    continue;
                }
                ++accepted;
                for (State state : fsm.statesNames.values()) {
                    final List<Transition> transitions = new ArrayList<>(state.transitions.data);
                    if (state.initial != null)
                        transitions.add(state.initial);
                    for (Transition transition : transitions)
                        assertTrue(transition.source != null && transition.target.stream().allMatch(fsm.statesNames::containsValue));
                    assertFalse(state.onentry.contains(null) || state.onexit.contains(null));
                }
            }
        }
        // E.g. changed names
        assertTrue(accepted > 0);
    }

    /**
     * The sizes in the file must not be used to reserve memory.
     */
    @Test
    void huge_sizes_should_fail() throws IOException {
        final ByteArrayOutputStream os = new ByteArrayOutputStream();
        final ProtocolWriter writer = new DefaultProtocolWriter(os);
        writer.write_str(DefaultProtocolDefinitions.FSM_SERIALIZER_VERSION);
        writer.write_str("");
        writer.write_str("null");
        writer.write_long(BindingType.Early.get_ordinal());
        writer.write_long(0);
        // One transition with a wrong number of events
        for (int value : new int[]{1, 1, 1, 1, 0, Integer.MAX_VALUE})
            writer.write_long(value);
        assertTimeoutPreemptively(Duration.ofSeconds(10),
                () -> assertThrows(IOException.class, () -> read(os.toByteArray())));
    }

    /**
     * The datamodel needs to distinguish text and expressions.
     */
    @Test
    void shall_keep_type_of_data() throws IOException {
        final String xml = "<scxml><datamodel><data id='t'>a text</data><data id='e' expr='1'/></datamodel><final id='f'/></scxml>";
        for (Fsm fsm : new Fsm[]{new ScxmlReader().parse_from_xml(xml), convert(xml)}) {
            final Map<String, Data> data = fsm.pseudo_root.data;
            final SourceCode text = ((Data.Source) data.get("t")).source;
            assertEquals("a text", text.source);
            assertTrue(text.is_text);
            final SourceCode expression = ((Data.Source) data.get("e")).source;
            assertEquals("1", expression.source);
            assertFalse(expression.is_text);
        }
    }

    /**
     * rFSM can't start an FSM with an empty name of the datamodel.
     */
    @Test
    void missing_datamodel_is_written_as_null() throws IOException {
        assertEquals("NULL", convert("<scxml><final id='f'/></scxml>").datamodel);
        assertEquals("ecmascript", convert("<scxml datamodel='ecmascript'><final id='f'/></scxml>").datamodel);
    }

    /**
     * The length of texts is limited by the format.
     */
    @Test
    void long_texts_are_rejected() throws IOException {
        final String document = "<scxml><datamodel><data id='t' expr='TEXT'/></datamodel><final id='f'/></scxml>";
        final String longest = "x".repeat(4095);
        assertEquals(longest, convert(document.replace("TEXT", longest)).pseudo_root.data.get("t").toString());
        // The length is counted in bytes
        for (String text : new String[]{longest + "x", "\u00e4".repeat(2048)})
            assertThrows(IOException.class, () -> convert(document.replace("TEXT", text)));
    }

    /**
     * All kinds of executable content have to work after they were read.
     */
    @Test
    void content_is_complete() throws IOException {
        final String document = """
                <scxml datamodel='{datamodel}' initial='s0' binding='late'>
                  <datamodel><data id='n' expr='0'/><data id='list' expr='[1,2,3]'/><data id='id'/></datamodel>
                  <script>n = 1</script>
                  <state id='s0'>
                    <onentry>
                      <foreach array='list' item='i' index='x'><assign location='n' expr='n + i'/></foreach>
                      <if cond='n == 1'><raise event='wrong'/><elseif cond='n == 7'/><raise event='right'/><else/><raise event='wrong'/></if>
                      <send event='late' delay='20ms' id='cancelled'/><cancel sendid='cancelled'/>
                      <send eventexpr='"timer"' delayexpr='"50ms"' idlocation='id' namelist='n'><param name='p' expr='n + 1'/></send>
                      <log label='n' expr='n'/>
                    </onentry>
                    <transition event='right'/>
                    <transition event='timer' cond='_event.data.n == 7 and _event.data.p == 8 and _event.sendid == id' target='s1'/>
                    <transition event='*' target='fail'/>
                  </state>
                  <state id='s1' initial='p'>
                    <parallel id='p'>
                      <state id='p1'><history id='h' type='deep'><transition target='p12'/></history><state id='p11'/><state id='p12'/></state>
                      <state id='p2'><invoke id='child' type='scxml' autoforward='true'><param name='v' expr='n'/><content>
                        <scxml datamodel='{datamodel}'><datamodel><data id='v' expr='0'/></datamodel>
                          <final id='f'><onentry><send target='#_parent' event='update'/></onentry><donedata><param name='v' expr='v'/></donedata></final></scxml></content>
                        <finalize><assign location='n' expr='14'/></finalize></invoke></state>
                    </parallel>
                    <transition event='update'/>
                    <transition event='done.invoke.child' cond='_event.data.v == 7 and n == 14' target='pass'/>
                    <transition event='*' target='fail'/>
                  </state>
                  <final id='pass'/><final id='fail'/>
                </scxml>""";
        for (String datamodel : FsmTestTool.get_datamodels()) {
            String xml = document.replace("{datamodel}", datamodel);
            if (!"rfsm-expression".equals(datamodel))
                xml = xml.replace(" and ", " &amp;&amp; ");
            assertEquals("pass", FsmTestTool.run(new ScxmlReader().parse_from_xml(xml), Map.of(), 5000), datamodel);
            assertEquals("pass", FsmTestTool.run(convert(xml), Map.of(), 5000), datamodel);
        }
    }
}
