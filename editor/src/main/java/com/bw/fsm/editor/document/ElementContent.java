package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The part of an element that is edited as text. This can be all inner elements or only some of them.
 */
final class ElementContent {

    /**
     * Some elements without any other elements between them, but with the comments.
     */
    private record Block(int start, int end) {
    }

    private final String text;
    private final XmlElement parent;
    private final List<Block> blocks = new ArrayList<>();

    /**
     * @param isContent Selects the inner elements.
     */
    ElementContent(@NotNull XmlDocument document, @NotNull XmlElement parent, @NotNull Predicate<XmlElement> isContent) {
        this.text = document.text;
        this.parent = parent;
        boolean isContinued = false;
        for (XmlElement child : parent.children) {
            if (isContent.test(child)) {
                int start = isContinued ? blocks.removeLast().start() : child.start;
                blocks.add(new Block(start, child.end));
                isContinued = true;
            } else {
                isContinued = false;
            }
        }
    }

    /**
     * Gets the indentation that all lines of a block have in common.
     *
     * @return Empty if there is none. Then the lines are not changed.
     */
    private @NotNull String getIndent(@NotNull Block block) {
        int lineStart = block.start();
        while (lineStart > 0 && (text.charAt(lineStart - 1) == ' ' || text.charAt(lineStart - 1) == '\t')) {
            --lineStart;
        }
        if (lineStart > 0 && text.charAt(lineStart - 1) != '\n') {
            return "";
        }
        String indent = text.substring(lineStart, block.start());
        return text.substring(block.start(), block.end()).lines().skip(1)
                .allMatch(line -> line.isBlank() || line.startsWith(indent)) ? indent : "";
    }

    /**
     * Gets the text, without the common indentation and with simple line breaks.
     */
    @NotNull String getText() {
        List<String> parts = new ArrayList<>();
        for (Block block : blocks) {
            int indent = getIndent(block).length();
            List<String> lines = text.substring(block.start(), block.end()).lines().toList();
            for (int i = 0; i < lines.size(); ++i) {
                String line = lines.get(i);
                parts.add(i == 0 ? line : line.substring(Math.min(indent, line.length())));
            }
        }
        return String.join("\n", parts);
    }

    /**
     * Replaces the text. If there are several blocks, the new text gets the place of the first one.
     */
    void replace(@NotNull XmlEdits edits, @NotNull String newText) {
        String content = String.join("\n", newText.strip().lines().toList());
        if (newText.equals(getText()) || content.equals(getText())) {
            return;
        }
        if (blocks.isEmpty()) {
            if (parent.children.isEmpty()) {
                edits.append(parent, content);
            } else {
                edits.insertBefore(parent.children.getFirst(), content);
            }
            return;
        }
        Block first = blocks.getFirst();
        boolean isAll = text.substring(parent.contentStart, first.start()).isBlank()
                && text.substring(first.end(), parent.contentEnd).isBlank();
        if (content.isEmpty()) {
            blocks.forEach(block -> edits.removeLines(block.start(), block.end()));
        } else if (isAll && content.contains("\n") && !text.substring(parent.contentStart, first.start()).contains("\n")) {
            // Until now, all was in one line.
            edits.setContent(parent, content);
        } else {
            edits.replace(first.start(), first.end(), edits.format(content, getIndent(first)));
            blocks.stream().skip(1).forEach(block -> edits.removeLines(block.start(), block.end()));
        }
    }
}
