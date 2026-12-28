package com.bw.fsm.executableContent;

import com.bw.fsm.Data;
import com.bw.fsm.ExecutableContent;
import com.bw.fsm.Fsm;
import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.expressionEngine.ExpressionException;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class Log implements ExecutableContent {

    public @Nullable String label;
    public Data expression;

    @Override
    public boolean execute(@NotNull Datamodel datamodel, @NotNull Fsm fsm) {
        final String message;
        try {
            message = this.get_message(datamodel);
        } catch (ExpressionException e) {
            datamodel.internal_error_execution();
            return false;
        }
        datamodel.log(message);
        return true;
    }

    /**
     * Returns the text to log: "label: value".
     *
     * @throws ExpressionException If the evaluation of the expression fails.
     */
    public @NotNull String get_message(@NotNull Datamodel datamodel) throws ExpressionException {
        String text = this.label == null ? "" : this.label.trim();
        // Without an expression, there is no value to log.
        if (!this.expression.is_empty() || text.isEmpty()) {
            Data value = datamodel.execute_log_expression(this.expression);
            if (value instanceof Data.Error)
                throw new ExpressionException(value.toString());
            if (text.isEmpty()) {
                text = value.toString();
            } else {
                // The label possibly already ends with a ':'.
                if (text.endsWith(":"))
                    text = text.substring(0, text.length() - 1).stripTrailing();
                text = text + ": " + value;
            }
        }
        return text;
    }

    @Override
    public int get_type() {
        return TYPE_LOG;
    }

    @Override
    public @NotNull Map<String, Object> get_trace() {
        return ExecutableContent.toMap("expression", this.expression);
    }

    @Override
    public String toString() {
        StringBuilder stringBuilder = new StringBuilder(50);
        stringBuilder.append("Log {");
        if (label != null)
            stringBuilder.append('#').append(label).append(' ');
        if (expression != null)
            stringBuilder.append(expression);
        return stringBuilder.append('}').toString();
    }

    public Log(@Nullable String label, @Nullable Data expression) {
        this.label = label;
        this.expression = expression == null ? Data.None.NONE : expression;
    }
}
