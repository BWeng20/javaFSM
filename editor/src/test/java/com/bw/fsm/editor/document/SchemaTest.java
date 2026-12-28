package com.bw.fsm.editor.document;

import static org.testng.Assert.expectThrows;

import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;
import org.xml.sax.SAXException;

import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.transform.Source;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;

/**
 * Checks that the attributes written by the editor match the schemas of the project.
 */
public class SchemaTest {

    private Schema schema;

    @BeforeClass
    public void loadSchema() throws SAXException, IOException {
        // This element is not declared, so the schema can't be used as it is.
        String scxmlSchema = Files.readString(Path.of("../schema/scxml.xsd")).replace("<xsd:element ref=\"validate\"/>", "");
        schema = SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI).newSchema(new Source[]{
                
                new StreamSource(new StringReader(scxmlSchema)), new StreamSource(new File("../schema/graph.xsd"))});
    }

    private void validate(String text) throws SAXException, IOException {
        schema.newValidator().validate(new StreamSource(new StringReader(text)));
    }

    private static String createText(String attribute) {
        return "<scxml xmlns='http://www.w3.org/2005/07/scxml' version='1.0' xmlns:md='" + GraphExtension.NAMESPACE
                + "'><state id='a'><transition target='a' " + attribute + "/></state></scxml>";
    }

    @Test
    public void exampleIsValid() throws IOException, SAXException {
        validate(Files.readString(Path.of("../src/examples/resources/TrafficLight.scxml")));
    }

    @Test
    public void writtenLayoutIsValid() throws DocumentException, IOException, SAXException {
        ScxmlDocument document = new ScxmlDocument(createText("event='x'"));
        PosAndBounds position = new PosAndBounds(new Point2D.Float(1.2345f, -2), new Rectangle2D.Float(0, 1, 100000, 0.5f));
        document.setPositions(new DiagramLayout(Map.of(document.getState("a"), position), Map.of(document.getRoot(), position), Map.of()));
        document.setSourcePosition(document.getState("a").getTransitions().getFirst(), new Point2D.Float(1, 2));
        document.setTargetPositions(document.getState("a").getTransitions().getFirst(), List.of(new Point2D.Float(1, 2)));
        document.setControlPoints(document.getState("a").getTransitions().getFirst(),
                List.of(new Point2D.Float(1, 2), new Point2D.Float(0.001f, 1e7f)));
        validate(document.getText());
    }

    @Test
    public void wrongLayoutIsInvalid() throws IOException, SAXException {
        validate(createText("md:target-pos='1 2 3 4'"));
        validate(createText("md:target-pos=' 1.5 -2 '"));
        expectThrows(SAXException.class, () -> validate(createText("md:target-pos='1 2 3'")));
        expectThrows(SAXException.class, () -> validate(createText("md:source-pos='1 2 3 4'")));
        expectThrows(SAXException.class, () -> validate(createText("md:source-pos='12'")));
    }
}
