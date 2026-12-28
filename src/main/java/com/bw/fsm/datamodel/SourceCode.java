package com.bw.fsm.datamodel;

import org.jetbrains.annotations.NotNull;

import java.util.Objects;

public class SourceCode {

    public SourceCode(@NotNull String source, int id) {
        this(source, id, false);
    }

    /**
     * @param is_text See {@link #is_text}
     */
    public SourceCode(@NotNull String source, int id, boolean is_text) {
        this.source = source;
        this.source_id = id;
        this.is_text = is_text;
    }

    public final String source;

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (o instanceof SourceCode sourceCode) {
            return Objects.equals(this.source, sourceCode.source);
        }
        return false;
    }

    @Override
    public java.lang.String toString() {
        return source;
    }


    /// The unique Id of the script. Unique only inside the current life-cycle.\
    /// Invalid if 0
    public final int source_id;

    /**
     * True if this is the text of a &lt;data> element and not an expression.
     * The interpretation of such text depends on the datamodel.
     */
    public final boolean is_text;

    public boolean is_empty() {
        return source == null || source.isEmpty();
    }
}
