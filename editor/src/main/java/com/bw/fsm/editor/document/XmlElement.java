package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * An element with its position in the text.
 */
final class XmlElement {

    private static final String XMLNS = "xmlns";

    final String name;
    /**
     * Null for the root.
     */
    final @Nullable XmlElement parent;
    final List<XmlElement> children = new ArrayList<>();
    final List<XmlAttribute> attributes = new ArrayList<>();

    /**
     * Offset of the start tag.
     */
    final int start;
    /**
     * Offset behind the name in the start tag.
     */
    final int nameEnd;
    /**
     * Offset behind the start tag.
     */
    int contentStart;
    /**
     * Offset of the end tag. Same as {@link #contentStart} if there is none.
     */
    int contentEnd;
    /**
     * Offset behind the element.
     */
    int end;

    /**
     * Checks if a position in the text is inside of this element, including its tags.
     */
    boolean contains(int offset) {
        return offset >= start && offset < end;
    }

    XmlElement(@NotNull String name, @Nullable XmlElement parent, int start, int nameEnd) {
        this.name = name;
        this.parent = parent;
        this.start = start;
        this.nameEnd = nameEnd;
    }

    /**
     * True for the root of a text that has no root element. It has no tags and can't get attributes.
     */
    boolean isVirtual() {
        return name.isEmpty();
    }

    /**
     * True for elements like &lt;state/>.
     */
    boolean hasNoEndTag() {
        return contentEnd == end && !isVirtual();
    }

    @Nullable XmlAttribute getAttribute(@NotNull String attributeName) {
        for (XmlAttribute attribute : attributes) {
            if (attribute.name().equals(attributeName)) {
                return attribute;
            }
        }
        return null;
    }

    @Nullable String getValue(@NotNull String attributeName) {
        XmlAttribute attribute = getAttribute(attributeName);
        return attribute == null ? null : attribute.value();
    }

    /**
     * Gets the attribute of a namespace. All prefixes of the namespace are accepted.
     */
    @Nullable XmlAttribute getAttribute(@NotNull String namespace, @NotNull String localName) {
        for (XmlAttribute attribute : attributes) {
            int colon = attribute.name().indexOf(':');
            if (colon > 0 && attribute.name().substring(colon + 1).equals(localName)
                    && namespace.equals(getNamespace(attribute.name().substring(0, colon)))) {
                return attribute;
            }
        }
        return null;
    }

    @NotNull String getPrefix() {
        int colon = name.indexOf(':');
        return colon < 0 ? "" : name.substring(0, colon);
    }

    @NotNull String getLocalName() {
        return name.substring(name.indexOf(':') + 1);
    }

    /**
     * Gets the namespace of a prefix.
     *
     * @param prefix The prefix or an empty string for the default namespace.
     * @return null if the prefix is unknown.
     */
    @Nullable String getNamespace(@NotNull String prefix) {
        String declaration = prefix.isEmpty() ? XMLNS : XMLNS + ':' + prefix;
        for (XmlElement element = this; element != null; element = element.parent) {
            String namespace = element.getValue(declaration);
            if (namespace != null) {
                return namespace;
            }
        }
        return null;
    }

    /**
     * Gets all namespaces that are valid in this element, by prefix.
     */
    @NotNull Map<String, String> getNamespaces() {
        Map<String, String> namespaces = parent == null ? new TreeMap<>() : parent.getNamespaces();
        for (XmlAttribute attribute : attributes) {
            if (attribute.name().equals(XMLNS)) {
                namespaces.put("", attribute.value());
            } else if (attribute.name().startsWith(XMLNS + ':')) {
                namespaces.put(attribute.name().substring(XMLNS.length() + 1), attribute.value());
            }
        }
        return namespaces;
    }

    /**
     * Finds a prefix for attributes of the namespace that is valid in this element.
     *
     * @return null if there is none.
     */
    @Nullable String findPrefix(@NotNull String namespace) {
        for (XmlElement element = this; element != null; element = element.parent) {
            for (XmlAttribute attribute : element.attributes) {
                if (attribute.name().startsWith(XMLNS + ':') && attribute.value().equals(namespace)) {
                    String prefix = attribute.name().substring(XMLNS.length() + 1);
                    // Possibly declared again with another namespace.
                    if (namespace.equals(getNamespace(prefix))) {
                        return prefix;
                    }
                }
            }
        }
        return null;
    }
}
