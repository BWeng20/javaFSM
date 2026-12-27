package com.bw.fsm.executableContent;

import com.bw.fsm.*;
import com.bw.fsm.Log;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.expressionEngine.ExpressionException;

import java.util.Map;

public class If implements ExecutableContent {
    public Data condition;
    public ExecutableContentBlock content;
    public ExecutableContentBlock else_content;

    @Override
    public boolean execute(Datamodel datamodel, Fsm fsm) {
        boolean result;
        try {
            result = datamodel.execute_condition(this.condition);
        } catch (ExpressionException e) {
            // W3C: If the evaluation causes an error, the SCXML Processor MUST treat the
            // expression as if it evaluated to 'false' and MUST place the error
            // 'error.execution' in the internal event queue.
            Log.warn("Condition %s can't be evaluated. %s", this.condition, e.getMessage());
            datamodel.internal_error_execution();
            result = false;
        }
        final ExecutableContentBlock block = result ? this.content : this.else_content;
        if (block != null) {
            for (ExecutableContent e : block.content) {
                if (!e.execute(datamodel, fsm)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public int get_type() {
        return TYPE_IF;
    }

    public If(Data condition) {
        this.condition = condition;
    }

    @Override
    public Map<String, Object> get_trace() {
        return ExecutableContent.toMap("condition", this.condition,
                "then", this.content,
                "else", this.else_content);
    }

    @Override
    public String toString() {
        return "If [" + condition + "] then [" + content + "]";
    }
}
