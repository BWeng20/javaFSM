package com.bw.fsm.executableContent;

import com.bw.fsm.Data;
import com.bw.fsm.ExecutableContent;
import com.bw.fsm.Fsm;
import com.bw.fsm.datamodel.Datamodel;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class Cancel implements ExecutableContent {

    public @Nullable String send_id = null;
    public Data send_id_expr = Data.None.NONE;

    /**
     * <b>W3c says:</b><br>
     * The &lt;cancel> element is used to cancel a delayed &lt;send> event.<br>
     * The SCXML Processor MUST NOT allow \<cancel> to affect events that were not raised in the
     * same session. The Processor SHOULD make its best attempt to cancel all delayed events with
     * the specified id. Note, however, that it can not be guaranteed to succeed, for example if
     * the event has already been delivered by the time the &lt;cancel> tag executes.
     */
    @Override
    public boolean execute(@NotNull Datamodel datamodel, @NotNull Fsm fsm) {
        Data send_id_data;
        if (send_id_expr != null && !send_id_expr.is_empty()) {
            send_id_data = datamodel.execute_expression(send_id_expr);
            if (send_id_data instanceof Data.Error) {
                datamodel.internal_error_execution();
                return false;
            }
        } else {
            send_id_data = new Data.String(this.send_id == null ? "" : this.send_id);
        }
        var timer = datamodel.global().delayed_send.remove(send_id_data.toString());
        if (timer != null)
            timer.cancel();
        return true;
    }

    @Override
    public int get_type() {
        return TYPE_CANCEL;
    }


    @Override
    public @NotNull Map<String, Object> get_trace() {
        return ExecutableContent.toMap("send_id", send_id, "send_id_expr", send_id_expr);
    }

}
