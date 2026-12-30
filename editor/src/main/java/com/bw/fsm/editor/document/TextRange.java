package com.bw.fsm.editor.document;

/**
 * The position of a start tag in the text of a document. Only valid until the document is changed.
 *
 * @param start The offset of the first character.
 * @param end   The offset behind the last character.
 */
public record TextRange(int start, int end) {

    static TextRange of(XmlElement element) {
        // The virtual root of a fragment contains everything, but has no tag.
        return new TextRange(element.start, element.isVirtual() ? element.start : element.contentStart);
    }
}
