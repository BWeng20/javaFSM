package com.bw.fsm.executableContent;

import com.bw.fsm.Data;
import com.bw.fsm.ExecutableContent;
import com.bw.fsm.Fsm;
import com.bw.fsm.datamodel.Datamodel;

import org.jetbrains.annotations.NotNull;

import java.util.Map;

public class Expression implements ExecutableContent {
    public Data content = new Data.Source("");

    @Override
    public boolean execute(@NotNull Datamodel datamodel, @NotNull Fsm fsm) {
        if (this.content.is_empty())
            return true;
        if (datamodel.execute(this.content) instanceof Data.Error) {
            datamodel.internal_error_execution();
            return false;
        }
        return true;
    }

    @Override
    public int get_type() {
        return TYPE_EXPRESSION;
    }


    @Override
    public @NotNull Map<String, Object> get_trace() {
        return ExecutableContent.toMap("content", content);
    }

    @Override
    public String toString() {
        return "Expression {" + content + "}";
    }
}
