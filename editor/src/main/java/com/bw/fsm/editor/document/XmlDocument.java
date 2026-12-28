package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.StringReader;
import java.util.Map;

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
    XmlDocument(@NotNull String text) throws DocumentException {
        checkWellFormed(text);
        this.text = text;
        this.root = readElements();
    }

    /**
     * Reads elements without a root element.
     *
     * @param namespaces The known namespaces by prefix.
     * @return The document, its root contains the elements.
     * @throws DocumentException If the text is not well-formed or contains text outside of elements.
     */
    static @NotNull XmlDocument parseContent(@NotNull String content, @NotNull Map<String, String> namespaces)
            throws DocumentException {
        StringBuilder start = new StringBuilder("<content");
        namespaces.forEach((prefix, namespace) -> start.append(" xmlns").append(prefix.isEmpty() ? "" : ":")
                .append(prefix).append("=\"").append(encode(namespace)).append('"'));
        String all = start.append('>') + content + "</content>";
        try {
            XMLStreamReader reader = createReader(all);
            int depth = 0;
            while (reader.hasNext()) {
                switch (reader.next()) {
                    case XMLStreamConstants.START_ELEMENT -> ++depth;
                    case XMLStreamConstants.END_ELEMENT -> --depth;
                    case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> {
                        if (depth == 1 && !reader.isWhiteSpace()) {
                            throw new DocumentException("Text is only possible inside of elements: "
                                    + reader.getText().strip());
                        }
                    }
                    default -> {
                        // Nothing to check
                    }
                }
            }
        } catch (XMLStreamException e) {
            String message = e.getMessage();
            int position = message.indexOf("Message: ");
            // The column would include the added element.
            throw new DocumentException("Line " + e.getLocation().getLineNumber() + ": "
                    + (position < 0 ? message : message.substring(position + "Message: ".length())), e);
        }
        return new XmlDocument(all);
    }

    private static @NotNull XMLStreamReader createReader(@NotNull String text) throws XMLStreamException {
        XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        return factory.createXMLStreamReader(new StringReader(text));
    }

    /**
     * Also finds all errors, so {@link #readElements()} can rely on a correct syntax.
     */
    private static void checkWellFormed(@NotNull String text) throws DocumentException {
        try {
            XMLStreamReader reader = createReader(text);
            while (reader.hasNext()) {
                reader.next();
            }
        } catch (XMLStreamException e) {
            throw new DocumentException("No valid XML: " + e.getMessage(), e);
        }
    }

    private @NotNull XmlElement readElements() {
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

    private void skipBehind(@NotNull String end) {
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

    private @NotNull XmlElement readStartTag(@Nullable XmlElement parent) {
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

    private @NotNull String readName() {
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

    private static @NotNull String decode(@NotNull String value) {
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

    static @NotNull String encode(@NotNull String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")
                .replace("\r\n", "&#10;").replace("\n", "&#10;").replace("\t", "&#9;");
    }
}
