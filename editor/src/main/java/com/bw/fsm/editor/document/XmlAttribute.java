package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;

/**
 * An attribute with its position in the text.
 *
 * @param name  The name, including the prefix.
 * @param value The value without entities.
 * @param start The offset of the name.
 * @param end   The offset behind the closing quote.
 */
record XmlAttribute(@NotNull String name, @NotNull String value, int start, int end) {
}
