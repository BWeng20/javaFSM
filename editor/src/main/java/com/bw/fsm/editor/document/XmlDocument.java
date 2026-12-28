package com.bw.fsm.editor.document;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.StringReader;

/**
 * The structure of an XML text with the positions of all elements and attributes.
 */
final class XmlDocument {

    final String text;
    final XmlElement root;

    private int position;

    /**
     * Reads the structure.
     *
     * @throws DocumentException If the text is no well-formed XML.
     */
    XmlDocument(String text) throws DocumentException {
        checkWellFormed(text);
        this.text = text;
        this.root = readElements();
    }

    /**
     * Also finds all errors, so {@link #readElements()} can rely on a correct syntax.
     */
    private static void checkWellFormed(String text) throws DocumentException {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        try {
            XMLStreamReader reader = factory.createXMLStreamReader(new StringReader(text));
            while (reader.hasNext()) {
                reader.next();
            }
        } catch (XMLStreamException e) {
            throw new DocumentException("No valid XML: " + e.getMessage(), e);
        }
    }

    private XmlElement readElements() {
        XmlElement first = null;
        XmlElement current = null;
        while ((position = text.indexOf('<', position)) >= 0) {
            if (text.startsWith("<?", position)) {
                skipBehind("?>");
            } else if (text.startsWith("<!--", position)) {
                skipBehind("-->");
            } else if (text.startsWith("<![CDATA[", position)) {
                skipBehind("]]>");
            } else if (text.startsWith("<!", position)) {
                skipDoctype();
            } else if (text.startsWith("</", position)) {
                current.contentEnd = position;
                skipBehind(">");
                current.end = position;
                current = current.parent;
            } else {
                XmlElement element = readStartTag(current);
                if (current != null) {
                    current.children.add(element);
                } else {
                    first = element;
                }
                if (text.charAt(position - 2) == '/') {
                    element.contentEnd = element.end = position;
                } else {
                    current = element;
                }
            }
        }
        return first;
    }

    private void skipBehind(String end) {
        position = text.indexOf(end, position) + end.length();
    }

    private void skipDoctype() {
        int depth = 0;
        char quote = 0;
        for (; ; ++position) {
            char c = text.charAt(position);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (text.startsWith("<!--", position)) {
                skipBehind("-->");
                --position;
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '<') {
                ++depth;
            } else if (c == '>' && --depth == 0) {
                ++position;
                return;
            }
        }
    }

    private XmlElement readStartTag(XmlElement parent) {
        int start = position++;
        String name = readName();
        XmlElement element = new XmlElement(name, parent, start, position);
        while (true) {
            skipSpace();
            char c = text.charAt(position);
            if (c == '>' || c == '/') {
                position += c == '>' ? 1 : 2;
                element.contentStart = position;
                return element;
            }
            int attributeStart = position;
            String attributeName = readName();
            skipSpace();
            ++position; // =
            skipSpace();
            int valueEnd = text.indexOf(text.charAt(position), position + 1);
            String value = decode(text.substring(position + 1, valueEnd));
            position = valueEnd + 1;
            element.attributes.add(new XmlAttribute(attributeName, value, attributeStart, position));
        }
    }

    private String readName() {
        int start = position;
        while ("=/>".indexOf(text.charAt(position)) < 0 && !isSpace(text.charAt(position))) {
            ++position;
        }
        return text.substring(start, position);
    }

    private void skipSpace() {
        while (isSpace(text.charAt(position))) {
            ++position;
        }
    }

    static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    private static String decode(String value) {
        // Line breaks in attributes are spaces.
        String normalized = value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').replace('\t', ' ');
        if (normalized.indexOf('&') < 0) {
            return normalized;
        }
        StringBuilder result = new StringBuilder(normalized.length());
        int i = 0;
        while (i < normalized.length()) {
            char c = normalized.charAt(i);
            int end = c == '&' ? normalized.indexOf(';', i) : -1;
            if (end < 0) {
                result.append(c);
                ++i;
            } else {
                String entity = normalized.substring(i + 1, end);
                switch (entity) {
                    case "lt" -> result.append('<');
                    case "gt" -> result.append('>');
                    case "amp" -> result.append('&');
                    case "quot" -> result.append('"');
                    case "apos" -> result.append('\'');
                    default -> {
                        if (entity.startsWith("#x")) {
                            result.appendCodePoint(Integer.parseInt(entity.substring(2), 16));
                        } else if (entity.startsWith("#")) {
                            result.appendCodePoint(Integer.parseInt(entity.substring(1)));
                        } else {
                            // Declared in the DOCTYPE, which is not supported.
                            result.append('&').append(entity).append(';');
                        }
                    }
                }
                i = end + 1;
            }
        }
        return result.toString();
    }

    static String encode(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
                .replace("\r\n", "&#10;").replace("\n", "&#10;").replace("\t", "&#9;");
    }
}
