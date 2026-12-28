package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;

import java.util.Map;

/**
 * Describes what was pasted.
 *
 * @param count    The number of states. They are the last ones in their new parent.
 * @param newNames The new names of states whose names already existed.
 */
public record PasteResult(int count, @NotNull Map<String, String> newNames) {
}
