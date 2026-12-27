package com.bw.fsm;

import com.bw.fsm.executableContent.ForEach;
import com.bw.fsm.executableContent.If;
import com.bw.fsm.executableContent.Log;
import com.bw.fsm.executableContent.SendParameters;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ScxmlReaderTest {

    /**
     * Checks for and returns the initial S0 state, uses in some tests
     */
    State getS0(Fsm fsm) {
        Assertions.assertNotNull(fsm);
        Assertions.assertNotNull(fsm.pseudo_root);
        Assertions.assertNotNull(fsm.pseudo_root.initial);
        Assertions.assertEquals(1, fsm.pseudo_root.initial.target.size());
        State s0 = fsm.pseudo_root.initial.target.get(0);
        Assertions.assertEquals("s0", s0.name);
        return s0;
    }

    @Test
    void state() throws IOException {

        String scxml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="s0" version="1.0" datamodel="ecmascript">
                    <state id="s0"/>
                </scxml>""";

        ScxmlReader reader = new ScxmlReader();
        Fsm fsm = reader.parse(null, new ByteArrayInputStream(scxml.getBytes(StandardCharsets.UTF_8)));

        Assertions.assertNotNull(fsm);
        Assertions.assertNotNull(fsm.pseudo_root);
        Assertions.assertEquals(1, fsm.pseudo_root.states.size(), "Needs to read the state and not more.");
    }

    @Test
    void data() throws IOException {
        String scxml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml" version="1.0" datamodel="ecmascript">
                    <datamodel>
                        <data id="Var1" expr="0"/>
                        <data id="Var2"/>
                        <data id="Var3"/>
                        <data id="Var4" expr="7"/>
                        <data id="Var5">
                            [1,2,3]
                        </data>
                    </datamodel>\
                </scxml>""";

        ScxmlReader reader = new ScxmlReader();
        Fsm fsm = reader.parse(null, new ByteArrayInputStream(scxml.getBytes(StandardCharsets.UTF_8)));

        Assertions.assertNotNull(fsm);
        Assertions.assertNotNull(fsm.pseudo_root);
        Assertions.assertEquals(5, fsm.pseudo_root.data.size());
        Assertions.assertEquals(new Data.Source("0"), fsm.pseudo_root.data.get("Var1"));
        Assertions.assertTrue(fsm.pseudo_root.data.get("Var2").is_empty());
        Assertions.assertTrue(fsm.pseudo_root.data.get("Var3").is_empty());
        Assertions.assertEquals(new Data.Source("7"), fsm.pseudo_root.data.get("Var4"));
        Assertions.assertEquals(new Data.Source("[1,2,3]"), fsm.pseudo_root.data.get("Var5"));
    }

    @Test
    void transition() throws IOException {
        String scxml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="s0" version="1.0" datamodel="ecmascript">
                    <state id="s0">
                      <transition event="ev1 ev2.*" cond="true" target="s1"/>\
                      <transition event="*" cond="false" target="s1"/>\
                    </state>
                    <state id="s1">
                    </state>
                </scxml>""";

        ScxmlReader reader = new ScxmlReader();
        Fsm fsm = reader.parse(null, new ByteArrayInputStream(scxml.getBytes(StandardCharsets.UTF_8)));


        State s0 = getS0(fsm);
        Assertions.assertEquals(2, s0.transitions.size());

        Transition t0 = s0.transitions.data.get(0);
        Assertions.assertEquals(s0, t0.source);
        Assertions.assertNotNull(t0.cond);
        Assertions.assertEquals(2, t0.events.size());
        Assertions.assertEquals(1, t0.target.size());
        Assertions.assertEquals("ev1", t0.events.get(0));
        Assertions.assertEquals("ev2", t0.events.get(1));
        Assertions.assertFalse(t0.wildcard);

        State s1 = t0.target.get(0);
        Assertions.assertEquals("s1", s1.name);
        Assertions.assertEquals(0, s1.transitions.size());

        Transition t1 = s0.transitions.data.get(1);
        Assertions.assertEquals(s0, t1.source);
        Assertions.assertNotNull(t1.cond);
        Assertions.assertEquals(1, t1.events.size());
        Assertions.assertEquals(1, t1.target.size());
        Assertions.assertEquals("*", t1.events.get(0));
        Assertions.assertTrue(t1.wildcard);
        Assertions.assertEquals(s1, t1.target.get(0));

    }

    @Test
    void executableContent_if() throws IOException {
        String scxml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="s0" version="1.0" datamodel="ecmascript">
                    <state id="s0">
                        <onentry>
                            <if cond="false">
                              <log label="Test" expr="'Yes'"/>\
                            <else/>
                              <log label="Test" expr="'No'"/>\
                              <log label="Test" expr="'Again No'"/>\
                            </if>
                            <log label="Test" expr="'End'"/>\
                        </onentry>\
                    </state>
                </scxml>""";

        ScxmlReader reader = new ScxmlReader();
        Fsm fsm = reader.parse(null, new ByteArrayInputStream(scxml.getBytes(StandardCharsets.UTF_8)));

        State s0 = getS0(fsm);

        Assertions.assertEquals(1, s0.onentry.size());

        ExecutableContentBlock block = s0.onentry.get(0);
        Assertions.assertEquals(2, block.content.size(), "'if' and last 'log' must be placed in two entries");
        var ecIf = block.content.get(0);
        Assertions.assertInstanceOf(If.class, ecIf);
        var ifEc = (If) ecIf;
        Assertions.assertEquals(1, ifEc.content.content.size());
        Assertions.assertInstanceOf(Log.class, ifEc.content.content.get(0));
        Assertions.assertEquals(new Data.Source("'Yes'"), ((Log) ifEc.content.content.get(0)).expression);
        Assertions.assertEquals("Test", ((Log) ifEc.content.content.get(0)).label);

        Assertions.assertEquals(2, ifEc.else_content.content.size());
        Assertions.assertInstanceOf(Log.class, ifEc.else_content.content.get(0));
        Assertions.assertEquals(new Data.Source("'No'"), ((Log) ifEc.else_content.content.get(0)).expression);

        Assertions.assertInstanceOf(Log.class, ifEc.else_content.content.get(1));
        Assertions.assertEquals(new Data.Source("'Again No'"), ((Log) ifEc.else_content.content.get(1)).expression);

        var ecLog = block.content.get(1);
        Assertions.assertInstanceOf(Log.class, ecLog);
        Assertions.assertEquals(new Data.Source("'End'"), ((Log) ecLog).expression);

    }

    @Test
    void executableContent_elseif() throws IOException {
        String scxml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="s0" version="1.0" datamodel="ecmascript">
                    <state id="s0">
                        <onentry>
                            <if cond="false">
                              <log label="Test" expr="'Yes'"/>\
                            <elseif cond="true"/>
                              <log label="Test" expr="'elseif'"/>\
                            <else/>
                              <log label="Test" expr="'else'"/>\
                            </if>
                            <log label="Test" expr="'End'"/>\
                        </onentry>\
                    </state>
                </scxml>""";

        ScxmlReader reader = new ScxmlReader();
        Fsm fsm = reader.parse(null, new ByteArrayInputStream(scxml.getBytes(StandardCharsets.UTF_8)));

        State s0 = getS0(fsm);

        Assertions.assertEquals(1, s0.onentry.size());
        ExecutableContentBlock block = s0.onentry.get(0);
        Assertions.assertEquals(2, block.content.size(), "'if' and last 'log' must be placed in two entries");
        var ecIf = block.content.get(0);
        Assertions.assertInstanceOf(If.class, ecIf);
        var ifEc = (If) ecIf;
        Assertions.assertEquals(1, ifEc.content.content.size());
        Assertions.assertInstanceOf(Log.class, ifEc.content.content.get(0));
        Assertions.assertEquals(new Data.Source("'Yes'"), ((Log) ifEc.content.content.get(0)).expression);
        Assertions.assertEquals("Test", ((Log) ifEc.content.content.get(0)).label);

        Assertions.assertEquals(1, ifEc.else_content.content.size());
        Assertions.assertInstanceOf(If.class, ifEc.else_content.content.get(0), "Generated content for an elseif region shall be 'if'");

        If elseIf = (If) ifEc.else_content.content.get(0);
        Assertions.assertInstanceOf(Log.class, elseIf.content.content.get(0));
        Assertions.assertEquals(new Data.Source("'elseif'"), ((Log) elseIf.content.content.get(0)).expression);
        Assertions.assertEquals(new Data.Source("'else'"), ((Log) elseIf.else_content.content.get(0)).expression);

        var ecLog = block.content.get(1);
        Assertions.assertInstanceOf(Log.class, ecLog);
        Assertions.assertEquals(new Data.Source("'End'"), ((Log) ecLog).expression);
    }

    @Test
    void executableContent_foreach_wo_index() throws IOException {
        String scxml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="s0" version="1.0" datamodel="ecmascript">
                    <state id="s0">
                        <onentry>
                            <foreach item="Var2" array="Var3">
                               <log label="Test" expr="Var2"/>\
                            </foreach>\
                            <log expr="'End'"/>\
                        </onentry>\
                    </state>
                </scxml>""";

        ScxmlReader reader = new ScxmlReader();
        Fsm fsm = reader.parse(null, new ByteArrayInputStream(scxml.getBytes(StandardCharsets.UTF_8)));

        State s0 = getS0(fsm);

        Assertions.assertEquals(1, s0.onentry.size());
        ExecutableContentBlock region = s0.onentry.get(0);
        Assertions.assertEquals(2, region.content.size(), "'foreach' and last 'log' must be placed in two entries");
        var ecforEach = region.content.get(0);
        Assertions.assertInstanceOf(ForEach.class, ecforEach);
        var forEachEc = (ForEach) ecforEach;

        Assertions.assertNull(forEachEc.index);
        Assertions.assertEquals("Var2", forEachEc.item);
        Assertions.assertEquals(new Data.Source("Var3"), forEachEc.array);
        Assertions.assertEquals(1, forEachEc.content.content.size());
    }

    @Test
    void executableContent_foreach_w_index() throws IOException {
        String scxml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <scxml xmlns="http://www.w3.org/2005/07/scxml" initial="s0" version="1.0" datamodel="ecmascript">
                    <state id="s0">
                        <onentry>
                            <foreach index="index" item="Var2" array="Var3">
                               <log label="Test" expr="Var2"/>\
                            </foreach>\
                            <log expr="'End'"/>\
                        </onentry>\
                    </state>
                </scxml>""";

        ScxmlReader reader = new ScxmlReader();
        Fsm fsm = reader.parse(null, new ByteArrayInputStream(scxml.getBytes(StandardCharsets.UTF_8)));

        State s0 = getS0(fsm);

        Assertions.assertEquals(1, s0.onentry.size());
        ExecutableContentBlock block = s0.onentry.get(0);
        Assertions.assertEquals(2, block.content.size(), "'foreach' and last 'log' must be placed in two entries");
        var ecforEach = block.content.get(0);
        Assertions.assertInstanceOf(ForEach.class, ecforEach);
        var forEachEc = (ForEach) ecforEach;

        Assertions.assertEquals("index", forEachEc.index);
        Assertions.assertEquals("Var2", forEachEc.item);
        Assertions.assertEquals(new Data.Source("Var3"), forEachEc.array);
        Assertions.assertEquals(1, forEachEc.content.content.size());
    }

    private static Fsm parse(String xml) throws IOException {
        return new ScxmlReader().parse_from_xml(xml);
    }

    /**
     * Returns the message of the exception.
     */
    private static String assert_fails(String xml) {
        return assertThrows(Exception.class, () -> parse(xml), xml).getMessage();
    }

    /**
     * The root element is no state, so it must never be part of the configuration.
     */
    @Test
    void root_is_not_entered() {
        for (String initial : new String[]{"", "initial='s'"})
            FsmTestTool.assert_passes("<scxml datamodel='null' " + initial
                    + "><state id='s'><transition target='pass'/></state><final id='pass'/></scxml>");
    }

    /**
     * Runs the content in "onentry" with all available datamodels. After that, "condition" has to
     * be true for event "e".
     */
    private static void assert_text(String content, String condition) {
        for (String datamodel : FsmTestTool.get_datamodels())
            FsmTestTool.assert_passes("""
                    <scxml datamodel="{datamodel}">
                      <datamodel>
                        <data id="v" expr="1"/><data id="d">'a &lt; b'</data>
                        <data id="c"><![CDATA['a < b &lt;']]></data>
                      </datamodel>
                      <state id="s0"><onentry>{content}<raise event="e"/></onentry>
                        <transition event="e" cond="{condition}" target="pass"/>
                        <transition event="*" target="fail"/>
                      </state>
                    <final id="pass"/><final id="fail"/></scxml>""".replace("{datamodel}", datamodel)
                    .replace("{content}", content).replace("{condition}", condition));
    }

    @Test
    void text_of_elements_is_decoded() {
        assert_text("", "d == 'a &lt; b'");
        assert_text("", "c == 'a &lt; b &amp;lt;'");
        final String[][] scripts = {
                {"v = 'a &lt; b'", "a &lt; b"},
                {"v = &quot;&#97; &gt; &#x62; &apos;&quot;", "a > b '"},
                {"<![CDATA[v = 'a < b']]>", "a &lt; b"},
                // References inside CDATA are normal text
                {"<![CDATA[v = 'a &lt; b']]>", "a &amp;lt; b"},
                // Decoded only once
                {"v = 'a &amp;lt; b'", "a &amp;lt; b"},
                {"\n v = <![CDATA['<a>']]> <!-- comment --> \n", "&lt;a>"},
        };
        for (String[] test : scripts)
            assert_text("<script>" + test[0] + "</script>", "v == &quot;" + test[1] + "&quot;");
        assert_text("<assign location='v'>a &lt; &quot;b&quot;</assign>", "v == 'a &lt; &quot;b&quot;'");
        final String[][] contents = {
                {"a &lt; b &amp; c", "a &lt; b &amp; c"},
                {"<![CDATA[a < b]]>", "a &lt; b"},
                // Content with elements is XML and has to be unchanged.
                {"<a>x &amp; y</a>", "&lt;a>x &amp;amp; y&lt;/a>"},
        };
        for (String[] test : contents)
            assert_text("<send event='e' target='#_internal'><content>" + test[0] + "</content></send>",
                    "_event.data == '" + test[1] + "'");
    }

    /**
     * Content with elements has to be a complete XML document, also if it uses prefixes that are declared outside.
     */
    @Test
    void content_with_elements_is_xml() throws IOException {
        final Fsm fsm = parse("""
                <scxml xmlns='http://www.w3.org/2005/07/scxml' xmlns:x='http://x.org'><state id='s'><onentry><send event='e'>
                <content>
                  <!-- comment --><x:a k='&lt;"&amp;' x:l="'"> <b/> &lt;&amp; <x:c xmlns:x='http://y.org'/></x:a>
                </content></send></onentry></state></scxml>""");
        final var send = (SendParameters) fsm.statesNames.get("s").onentry.get(0).content.get(0);
        assertEquals("<x:a xmlns:x=\"http://x.org\" k=\"&lt;&quot;&amp;\" x:l=\"'\"> <b/> &lt;&amp; <x:c xmlns:x=\"http://y.org\"/></x:a>",
                send.content.content.toString());
    }

    /**
     * The names of the elements can have a namespace prefix, also if they contain text.
     */
    @Test
    void elements_can_have_a_prefix() {
        final String document = """
                <scxml datamodel='DATAMODEL'>
                    <datamodel><data id='v'>'a'</data><data id='w'/><data id='x'/></datamodel>
                    <script>w = v + '&lt;'</script>
                    <state id='s0'>
                      <onentry>
                        <assign location='x'>a &lt; b</assign>
                        <send event='e'><content>text</content></send>
                      </onentry>
                      <transition event='e' cond="w + x == 'a&lt;a &lt; b' &amp;&amp; _event.data == 'text'" target='s1'/>
                      <transition event='*' target='fail'/>
                    </state>
                    <state id='s1'>
                      <invoke type='scxml'><content>
                        <scxml datamodel='DATAMODEL'><script>v = 1</script><final id='f'>
                          <donedata><content>done</content></donedata></final></scxml>
                      </content></invoke>
                      <transition event='done.invoke' cond="_event.data == 'done'" target='pass'/>
                      <transition event='*' target='fail'/>
                    </state>
                    <final id='pass'/><final id='fail'/></scxml>""";
        for (String datamodel : FsmTestTool.get_datamodels()) {
            final String xml = document.replace("DATAMODEL", datamodel);
            FsmTestTool.assert_passes(xml);
            final String namespace = " xmlns:s='http://www.w3.org/2005/07/scxml' datamodel";
            // All elements
            FsmTestTool.assert_passes(xml.replace("</", "\0").replace("<", "<s:").replace("\0", "</s:")
                    .replaceFirst(" datamodel", namespace));
            // Only some of the elements
            FsmTestTool.assert_passes(xml.replace("script>", "s:script>").replaceFirst(" datamodel", namespace));
        }
    }

    /**
     * Elements of other namespaces are ignored with their content.
     */
    @Test
    void foreign_elements_are_ignored() {
        final String document = """
                <s:scxml datamodel='DATAMODEL'
                      xmlns:s='http://www.w3.org/2005/07/scxml' xmlns:x='http://x.org'>
                    <x:state id='x0'><s:state id='x1'/><state id='x2'/></x:state>
                    <x:state id='x3'/>
                    <x:include href='missing.xml'/>
                    <x:script>illegal (</x:script>
                    <s:state id='s0'>
                      <y:final id='s1' xmlns:y='http://y.org'><y:final/><onentry/></y:final>
                      <s:onentry>
                        <x:raise event='foreign'/>
                        <x:if cond='true'><s:raise event='foreign'/></x:if>
                        <s:raise event='e'/>
                      </s:onentry>
                      <x:transition target='fail'/>
                      <s:transition event='e' target='s1'><x:raise event='foreign'/></s:transition>
                      <s:transition event='*' target='fail'/>
                    </s:state>
                    <!-- The prefix has another meaning inside this element only -->
                    <other xmlns:s='http://x.org'><s:state id='s1'><s:transition target='fail'/></s:state>
                    </other>
                    <s:state id='s1' xmlns:x='http://www.w3.org/2005/07/scxml'>
                      <x:transition target='pass'/>
                    </s:state>
                    <s:final id='pass'/><s:final id='fail'/></s:scxml>""";
        for (String datamodel : FsmTestTool.get_datamodels())
            FsmTestTool.assert_passes(document.replace("DATAMODEL", datamodel));
        assert_fails("<x:scxml xmlns:x='http://x.org'><final id='pass'/></x:scxml>");
        assert_fails("<scxml xmlns:x='http://x.org'><x:a><x:b></x:a><final id='pass'/></scxml>");
    }

    @Test
    void invoked_content_can_be_escaped() {
        final String[] contents = {
                "<scxml><final id='f'/></scxml>",
                "<!-- comment --><scxml><final id='f'/></scxml>",
                "<![CDATA[<scxml><final id='f'/></scxml>]]>",
                "&lt;scxml>&lt;final id='f'/>&lt;/scxml>",
        };
        for (String content : contents)
            FsmTestTool.assert_passes("<scxml><state id='s0'><invoke type='scxml'><content>" + content + "</content></invoke>"
                    + "<transition event='done.invoke' target='pass'/><transition event='*' target='fail'/></state>"
                    + "<final id='pass'/><final id='fail'/></scxml>");
    }

    @Test
    void illegal_documents_should_fail() {
        for (String xml : new String[]{
                "", "No SCXML", "<!-- comment -->", "<state id='a'/>",
                "<scxml initial='Main'><state id='Main' initial='A'><initial><transition/></initial></state></scxml>",
                "<scxml initial='Main'><state id='Main'><initial><transition><script src='xml/example/script.js'>println();</script></transition></initial></state></scxml>",
                "<scxml initial='Main'><state id='Main' initial='A'></parallel></scxml>",
                "<scxml><state><include href='include.scxml' parse='xml'/></state></scxml>",
                "<scxml><state><include href='include.scxml'/></state></scxml>",
                "<scxml><state><include href='include.scxml' parse='text' xpointer='#123'/></state></scxml>",
                "<scxml><state><include href='missing.scxml' parse='text'/></state></scxml>",
                "<scxml><state><transition type='bla'></transition></state></scxml>",
                "<scxml><state><transition><assign location='x' expr='123'>123</assign></transition></state></scxml>",
                "<scxml binding='bogus'><state id='a'/></scxml>",
                "<scxml><state id='a'><datamodel><state id='b'/></datamodel></state></scxml>"})
            assert_fails(xml);
        assertTrue(assert_fails("<scxml><state id='a'><transition><raise/></transition></state></scxml>")
                .contains("requires attribute"));
        assertDoesNotThrow(() -> parse("<scxml><state><transition type='internal'/><transition type='external'/></state></scxml>"));
    }

    @Test
    void unknown_states_should_fail() {
        final String[][] tests = {
                {"<state id='a'><transition target='nowhere'/></state>", "Unknown state 'nowhere', used by state 'a'"},
                {"<state id='a'><transition event='x' target='b nowhere'/></state><state id='b'/>",
                        "Unknown state 'nowhere', used by state 'a'"},
                {"<state id='a' initial='nowhere'><state id='b'/></state>",
                        "Unknown state 'nowhere', used by state 'a'"},
                {"<state id='a'><initial><transition target='nowhere'/></initial><state id='b'/></state>",
                        "Unknown state 'nowhere', used by state 'a'"},
                {"<state id='a'><history id='h'><transition target='nowhere'/></history><state id='b'/></state>",
                        "Unknown state 'nowhere', used by state 'h'"},
                // Names are case-sensitive.
                {"<state id='a'><transition target='B'/></state><state id='b'/>",
                        "Unknown state 'B', used by state 'a'"},
                // All of them are reported.
                {"<state id='a'><transition event='x' target='n1'/><transition target='n2'/></state><state id='b'><transition target='n1'/></state>",
                        "Unknown state 'n1', used by state 'a', state 'b'. Unknown state 'n2', used by state 'a'"},
        };
        for (String[] test : tests)
            assertEquals(test[1], assert_fails("<scxml>" + test[0] + "</scxml>"), test[0]);
        assertEquals("Unknown state 'nowhere', used by <scxml>",
                assert_fails("<scxml initial='nowhere'><state id='a'/></scxml>"));
    }

    @TempDir
    Path folder;

    private void write(String name, String content) throws IOException {
        final Path file = folder.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    /**
     * States can be used before they are declared, also if they are in different files.
     */
    @Test
    void states_of_included_files_are_known() throws IOException {
        // An included file can contain several elements.
        write("part.xml", "<?xml version='1.0' encoding='UTF-8'?>\n<!-- comment -->"
                + "<state id='b'><transition event='x' target='c'/></state><state id='b2'/>");
        final IncludePaths paths = new IncludePaths();
        paths.add(folder);
        final ScxmlReader reader = new ScxmlReader().withIncludePaths(paths);
        final String document = "<scxml initial='b' xmlns:xi='http://www.w3.org/2001/XInclude'>"
                + "<state id='a'><transition event='x' target='b'/></state>"
                + "<xi:include href='part.xml' parse='text'/><final id='LAST'/></scxml>";
        final Fsm fsm = reader.parse_from_xml(document.replace("LAST", "c"));
        assertEquals(List.of("a", "b", "b2", "c"), fsm.pseudo_root.states.stream().map(s -> s.name).toList());
        assertEquals("Unknown state 'c', used by state 'b'",
                assertThrows(IOException.class, () -> reader.parse_from_xml(document.replace("LAST", "d"))).getMessage());
    }

    /**
     * Relative paths start at the file that contains them, regardless of files loaded before.
     */
    @Test
    void relative_paths_start_at_the_containing_file() throws IOException {
        final String[][] files = {
                {"sub/a.txt", "1"},
                {"sub/a.js", "a = 1"},
                {"b.txt", "2"},
                {"b.js", "b = 2"},
                {"sub/part.xml",
                        "<state id='part'><datamodel><data id='p1' src='../b.txt'/><data id='p2' src='a.txt'/></datamodel><onentry><script src='a.js'/></onentry></state>"},
                {"main.scxml",
                        "<scxml><datamodel><data id='d1' src='sub/a.txt'/><data id='d2' src='b.txt'/></datamodel><state id='s'><onentry><script src='sub/a.js'/><script src='b.js'/></onentry></state><include href='sub/part.xml' parse='text'/><state id='t'><onentry><script src='b.js'/></onentry></state></scxml>"},
        };
        for (String[] file : files)
            write(file[0], file[1]);
        final Path main = folder.resolve("main.scxml");
        for (Fsm fsm : new Fsm[]{new ScxmlReader().parse_from_xml_file(main), new ScxmlReader().parse_from_url(main.toString()),
                new ScxmlReader().parse_from_url(main.toUri().toURL())}) {
            assertEquals("1", fsm.pseudo_root.data.get("d1").toString());
            assertEquals("2", fsm.pseudo_root.data.get("d2").toString());
            assertEquals("2", fsm.statesNames.get("part").data.get("p1").toString());
            assertEquals("1", fsm.statesNames.get("part").data.get("p2").toString());
        }
    }

    @Test
    void missing_files_are_reported() {
        final String path = folder.resolve("missing.scxml").toString();
        for (String uri : new String[]{path, path.replace('\\', '/'), "file:missing.scxml", "missing.scxml"}) {
            final String message = assertThrows(IOException.class, () -> new ScxmlReader().parse_from_url(uri), uri).getMessage();
            assertTrue(message.startsWith("Can not resolve"), message);
            assertTrue(message.contains("missing.scxml"), message);
        }
    }

    @Test
    void drive_letters_are_detected() {
        for (String path : new String[]{"C:/a.scxml", "c:\\a.scxml", "D:a.scxml"})
            assertTrue(ScxmlReader.has_drive_letter(path), path);
        final String[] others = {
                "http://localhost/a.scxml",
                "file:a.scxml",
                "file:///C:/a.scxml",
                "a.scxml",
                "a/b:c.scxml",
                "/a.scxml",
                "1:a.scxml",
                "C",
                "",
        };
        for (String path : others)
            assertFalse(ScxmlReader.has_drive_letter(path), path);
    }

    /**
     * Files can be loaded by absolute paths, also if they contain characters that are illegal in a URL.
     */
    @Test
    void absolute_paths_are_no_urls() throws IOException {
        write("a folder/script.js", "a = 1");
        final String script = folder.resolve("a folder/script.js").toString();
        write("a folder/main.scxml", "<scxml><script src='" + script + "'/><datamodel><data id='d' src='"
                + script.replace('\\', '/') + "'/></datamodel><final id='f'/></scxml>");
        final String document = folder.resolve("a folder/main.scxml").toString();
        for (String path : new String[]{document, document.replace('\\', '/')}) {
            final Fsm fsm = new ScxmlReader().parse_from_url(path);
            assertNotNull(fsm.script);
            assertEquals("a = 1", fsm.pseudo_root.data.get("d").toString());
        }
    }

    @Test
    void content_of_last_block_is_not_lost() throws IOException {
        final Fsm fsm = parse("<scxml initial='A'><state id='A'><onentry><raise event='x'/></onentry>"
                + "<onexit><raise event='y'/></onexit>"
                + "<transition event='x' target='A'><raise event='z'/></transition></state></scxml>");
        final State state = fsm.statesNames.get("A");
        assertEquals(1, state.onentry.size());
        assertEquals(1, state.onentry.get(0).content.size());
        assertEquals(1, state.onexit.size());
        assertEquals(1, state.onexit.get(0).content.size());
        assertEquals(1, state.transitions.data.get(0).content.content.size());
    }

    @Test
    void attributes_of_log_are_optional() throws IOException {
        final Object[][] tests = {
                {"", 0},
                {"label='l'", 1},
                {"expr='1'", 1},
                {"label='l' expr='1'", 1},
        };
        for (Object[] test : tests) {
            // The second element ensures that there is always some content.
            final Fsm fsm = parse("<scxml><state id='A'><onentry><log " + test[0] + "/><raise event='x'/></onentry></state></scxml>");
            assertEquals((int) test[1] + 1, fsm.statesNames.get("A").onentry.get(0).content.size(), (String) test[0]);
        }
    }
}
