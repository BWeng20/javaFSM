package com.bw.fsm.executableContent;

import com.bw.fsm.Data;
import com.bw.fsm.ExecutableContent;
import com.bw.fsm.ExecutableContentBlock;
import com.bw.fsm.Fsm;
import com.bw.fsm.datamodel.Datamodel;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

public class ForEach implements ExecutableContent {

    public Data array;
    public String item;
    public @Nullable String index;
    public @Nullable ExecutableContentBlock content;

    public static final String INDEX_TEMP = "__$index";

    @Override
    public boolean execute(@NotNull Datamodel datamodel, @NotNull Fsm fsm) {
        String idx = (this.index == null || this.index.isEmpty()) ? INDEX_TEMP : index;
        return datamodel.execute_for_each(array, item, idx, () -> {
            if (content != null) {
                for (var e : content.content) {
                    if (!e.execute(datamodel, fsm)) {
                        return false;
                    }
                }
            }
            return true;
        });
    }

    @Override
    public int get_type() {
        return TYPE_FOREACH;
    }

    @Override
    public @NotNull Map<String, Object> get_trace() {
        return ExecutableContent.toMap("array", this.array,
                "item", this.item,
                "index", this.index,
                "content", this.content);
    }

    public ForEach() {
        array = Data.None.NONE;
    }

    @Override
    public String toString() {
        StringBuilder stringBuilder = new StringBuilder(50);
        stringBuilder.append("ForEach {");
        boolean comma = false;
        if (item != null) {
            stringBuilder.append("item:").append(item);
            comma = true;
        }
        if (index != null && !index.isEmpty()) {
            if (comma)
                stringBuilder.append(',');
            comma = true;
            stringBuilder.append("index:").append(index);
        }
        if (content != null) {
            if (comma)
                stringBuilder.append(',');
            stringBuilder.append("content:").append(content);
        }
        return stringBuilder.append('}').toString();
    }
}
