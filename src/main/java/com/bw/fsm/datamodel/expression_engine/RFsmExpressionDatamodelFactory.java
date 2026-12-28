package com.bw.fsm.datamodel.expression_engine;

import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.datamodel.DatamodelFactory;
import com.bw.fsm.datamodel.GlobalData;

import org.jetbrains.annotations.NotNull;

import java.util.Map;

public class RFsmExpressionDatamodelFactory extends DatamodelFactory {
    @Override
    public @NotNull Datamodel create(@NotNull GlobalData global_data, @NotNull Map<String, String> options) {
        return new RFsmExpressionDatamodel(global_data);
    }
}
