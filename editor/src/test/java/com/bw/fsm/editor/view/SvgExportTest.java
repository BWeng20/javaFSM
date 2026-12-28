package com.bw.fsm.editor.view;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.ScxmlFile;

import org.testng.annotations.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.StringReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.DocumentBuilderFactory;

public class SvgExportTest {

    private static Document parse(String svg) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(svg)));
    }

    private static List<String> getTexts(Document svg) {
        NodeList nodes = svg.getElementsByTagName("text");
        List<String> texts = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); ++i) {
            texts.add(nodes.item(i).getTextContent().trim());
        }
        return texts;
    }

    @Test
    public void exampleIsExported() throws Exception {
        ScxmlDocument document = new ScxmlDocument(
                new ScxmlFile(Path.of("../src/examples/resources/TrafficLight.scxml")).getText());

        Document svg = parse(SvgExport.toSvg(document, document.getRoot()));
        assertNull(svg.getDocumentElement().getNamespaceURI());
        List<String> texts = getTexts(svg);
        assertTrue(texts.containsAll(List.of("off", "on", "end", "[switch.on]", "[switch.off/error.*]", "red")), "" + texts);
        // Stored position of "off", the first rectangle is the background.
        Element off = (Element) svg.getElementsByTagName("rect").item(1);
        assertEquals(off.getAttribute("x") + " " + off.getAttribute("y"), "50 20");

        texts = getTexts(parse(SvgExport.toSvg(document, document.getState("on"))));
        assertTrue(texts.containsAll(List.of("red", "yellow", "green", "?In('green')")), "" + texts);
        assertFalse(texts.contains("off"));
    }

    @Test
    public void allTransitionsAreExported() throws Exception {
        ScxmlDocument document = new ScxmlDocument("""
                <scxml>
                    <state id="a">
                        <state id="a1">
                            <transition event="stay" cond="x"/>
                            <transition event="leave error" target="b"/>
                            <transition event="split" target="a2 b"/>
                            <transition event="loop" target="a1"/>
                            <transition/>
                        </state>
                        <state id="a2"/>
                    </state>
                    <state id="b"/>
                </scxml>""");
        List<String> texts = getTexts(parse(SvgExport.toSvg(document, document.getState("a"))));
        assertTrue(texts.containsAll(List.of("[stay] ?x", "[leave/error] → b", "[split]", "→ b", "[loop]",
                "(empty)")), "" + texts);
    }

    @Test
    public void parallelStatesAreDashed() throws Exception {
        for (String name : List.of("state", "parallel")) {
            ScxmlDocument document = new ScxmlDocument("<scxml><" + name + " id='a'/></scxml>");
            String svg = SvgExport.toSvg(document, document.getRoot());
            parse(svg);
            assertEquals(svg.contains("stroke-dasharray:7 4"), name.equals("parallel"), svg);
        }
    }

    @Test
    public void specialCharactersAreEscaped() throws Exception {
        ScxmlDocument document = new ScxmlDocument(
                "<scxml name='&lt;&amp;'><state id='a'><transition cond='1 &lt; 2 &amp;&amp; 3 > 2' target='a'/></state></scxml>");
        Document svg = parse(SvgExport.toSvg(document, document.getRoot()));
        assertEquals(svg.getElementsByTagName("title").item(0).getTextContent().trim(), "<&");
        assertTrue(getTexts(svg).contains("?1 < 2 && 3 > 2"));
    }

    @Test
    public void incompleteDocumentsAreExported() throws Exception {
        for (String content : List.of("", "<state/>", "<state id='a'><transition target='unknown'/><transition event='x'/></state>",
                "<parallel><state id='a'/><state id='a'/></parallel>", "<history id='h'/>",
                "<state id='a'><initial/><state id='b'><transition target='c a'/></state></state><state id='c'/>")) {
            ScxmlDocument document = new ScxmlDocument("<scxml>" + content + "</scxml>");
            parse(SvgExport.toSvg(document, document.getRoot()));
        }
    }

    @Test
    public void stateWithoutInnerStatesIsRejected() throws Exception {
        ScxmlDocument document = new ScxmlDocument("<scxml><state id='a'/></scxml>");
        expectThrows(IllegalArgumentException.class, () -> SvgExport.toSvg(document, document.getState("a")));
    }
}
