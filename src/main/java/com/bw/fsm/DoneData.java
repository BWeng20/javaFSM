package com.bw.fsm;

import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.executableContent.Parameter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class DoneData {
    /* content of &lt;content> child. */
    public @Nullable CommonContent content;

    /**
     * &lt;param> children
     */
    public @Nullable List<Parameter> params;

    public void push_param(@NotNull Parameter param) {
        if (params == null)
            params = new ArrayList<>(1);
        params.add(param);
    }

    /**
     * Creates the "done" event with the evaluated parameters or the content as "_event.data".
     */
    @NotNull Event create_event(@NotNull String prefix, @Nullable String id, @NotNull Datamodel datamodel) {
        List<ParamPair> values = new ArrayList<>();
        datamodel.evaluate_params(this.params, values);
        Data data = this.content == null ? null : datamodel.evaluate_event_content(this.content);
        // TODO: EventType::external ?
        return new Event(prefix, id, values.isEmpty() ? null : values, data, EventType.external);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (o instanceof DoneData doneData) {
            return Objects.equals(content, doneData.content) && Objects.equals(params, doneData.params);
        }
        return false;
    }
}
