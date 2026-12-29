package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Collects changes of a text and executes them at once, so all offsets refer to the original text.
 */
final class XmlEdits {

    private static final String DEFAULT_INDENT = "    ";

    private record Edit(int start, int end, @NotNull String replacement) {
    }

    private final XmlDocument document;
    private final String text;
    private final String lineBreak;
    private final List<Edit> edits = new ArrayList<>();

    XmlEdits(@NotNull XmlDocument document) {
        this.document = document;
        this.text = document.text;
        this.lineBreak = text.contains("\r\n") ? "\r\n" : "\n";
    }

    /**
     * The offsets of elements from included files would damage the text.
     */
    private void checkOwner(@NotNull XmlElement element) {
        XmlElement root = element;
        while (root.parent != null) {
            root = root.parent;
        }
        if (root != document.root) {
            throw new IllegalArgumentException("<" + element.name + "> is not part of this document");
        }
    }

    void replace(int start, int end, @NotNull String replacement) {
        edits.add(new Edit(start, end, replacement));
    }

    /**
     * Sets or adds an attribute.
     *
     * @param value The new value or null to remove the attribute.
     */
    void setAttribute(@NotNull XmlElement element, @NotNull String name, @Nullable String value) {
        checkOwner(element);
        if (element.isVirtual()) {
            throw new IllegalArgumentException("There is no element for the attribute \"" + name + '"');
        }
        XmlAttribute old = element.getAttribute(name);
        if (value == null) {
            if (old != null) {
                int start = old.start();
                while (XmlDocument.isSpace(text.charAt(start - 1))) {
                    --start;
                }
                replace(start, old.end(), "");
            }
            return;
        }
        String attribute = name + "=\"" + XmlDocument.encode(value) + '"';
        if (old == null) {
            int end = element.attributes.isEmpty() ? element.nameEnd : element.attributes.getLast().end();
            replace(end, end, ' ' + attribute);
        } else if (!old.value().equals(value)) {
            replace(old.start(), old.end(), attribute);
        }
    }

    /**
     * Changes the name of an element.
     */
    void rename(@NotNull XmlElement element, @NotNull String name) {
        checkOwner(element);
        replace(element.start + 1, element.nameEnd, name);
        if (!element.hasNoEndTag()) {
            int start = element.contentEnd + 2;
            replace(start, start + element.name.length(), name);
        }
    }

    /**
     * Removes an element. If nothing else is in the line, the line is removed too.
     */
    void remove(@NotNull XmlElement element) {
        checkOwner(element);
        removeLines(element.start, element.end);
    }

    /**
     * Removes a part of the text. If nothing else is before it in the line, the line break is removed too.
     */
    void removeLines(int start, int end) {
        replace(getStartWithIndent(start), end, "");
    }

    private int getStartWithIndent(int position) {
        int start = getLineStart(position);
        if (start < 0) {
            return position;
        }
        if (start > 0 && text.charAt(start - 1) == '\n') {
            --start;
        }
        if (start > 0 && text.charAt(start - 1) == '\r') {
            --start;
        }
        return start;
    }

    /**
     * Gets the start of the line or -1 if there is something else before the position.
     */
    private int getLineStart(int position) {
        int start = position;
        while (start > 0 && (text.charAt(start - 1) == ' ' || text.charAt(start - 1) == '\t')) {
            --start;
        }
        return start == 0 || text.charAt(start - 1) == '\n' || text.charAt(start - 1) == '\r' ? start : -1;
    }

    @NotNull String getIndent(@NotNull XmlElement element) {
        int start = getLineStart(element.start);
        return start < 0 ? "" : text.substring(start, element.start);
    }

    /**
     * Adapts the line breaks and adds the indentation to all lines except the first one.
     */
    @NotNull String format(@NotNull String xml, @NotNull String indent) {
        return xml.lines().map(line -> line.isBlank() ? "" : indent + line)
                .collect(Collectors.joining(lineBreak)).substring(xml.isEmpty() ? 0 : indent.length());
    }

    void insertBefore(@NotNull XmlElement element, @NotNull String xml) {
        checkOwner(element);
        String indent = getIndent(element);
        replace(element.start, element.start, format(xml, indent) + lineBreak + indent);
    }

    void insertBehind(@NotNull XmlElement element, @NotNull String xml) {
        checkOwner(element);
        String indent = getIndent(element);
        replace(element.end, element.end, lineBreak + indent + format(xml, indent));
    }

    /**
     * Adds an element at the end of the content.
     */
    void append(@NotNull XmlElement parent, @NotNull String xml) {
        checkOwner(parent);
        if (!parent.children.isEmpty()) {
            insertBehind(parent.children.getLast(), xml);
            return;
        }
        String content = getFormattedContent(parent, xml);
        if (parent.hasNoEndTag()) {
            int start = parent.contentStart - 2;
            while (XmlDocument.isSpace(text.charAt(start - 1))) {
                --start;
            }
            replace(start, parent.contentStart, '>' + content + "</" + parent.name + '>');
        } else {
            int start = parent.contentEnd;
            while (start > parent.contentStart && XmlDocument.isSpace(text.charAt(start - 1))) {
                --start;
            }
            replace(start, parent.contentEnd, content);
        }
    }

    /**
     * Replaces everything between start and end tag.
     */
    void setContent(@NotNull XmlElement parent, @NotNull String xml) {
        replace(parent.contentStart, parent.contentEnd, getFormattedContent(parent, xml));
    }

    private @NotNull String getFormattedContent(@NotNull XmlElement parent, @NotNull String xml) {
        if (parent.isVirtual()) {
            return (parent.contentStart == 0 ? "" : lineBreak) + format(xml, "") + lineBreak;
        }
        String indent = getIndent(parent);
        String innerIndent = indent + getIndentStep();
        return lineBreak + innerIndent + format(xml, innerIndent) + lineBreak + indent;
    }

    /**
     * Replaces an element by some of its children.
     */
    void replaceByChildren(@NotNull XmlElement element, @NotNull List<XmlElement> kept) {
        checkOwner(element);
        kept.forEach(this::checkOwner);
        if (kept.isEmpty()) {
            remove(element);
            return;
        }
        String separator = lineBreak + getIndent(element);
        int start = element.start;
        for (XmlElement child : kept) {
            replace(start, child.start, start == element.start ? "" : separator);
            start = child.end;
        }
        replace(start, element.end, "");
    }

    @NotNull String getIndentStep() {
        for (XmlElement child : document.root.children) {
            String indent = getIndent(child);
            if (!indent.isEmpty()) {
                return indent;
            }
        }
        return DEFAULT_INDENT;
    }

    /**
     * Executes all changes. Changes inside of removed parts are ignored.
     */
    @NotNull String apply() {
        List<Edit> sorted = new ArrayList<>(edits);
        sorted.sort(Comparator.comparingInt(Edit::start));
        StringBuilder result = new StringBuilder(text.length() + 200);
        int position = 0;
        for (Edit edit : sorted) {
            if (edit.start() >= position) {
                result.append(text, position, edit.start()).append(edit.replacement());
                position = edit.end();
            }
        }
        return result.append(text, position, text.length()).toString();
    }
}
