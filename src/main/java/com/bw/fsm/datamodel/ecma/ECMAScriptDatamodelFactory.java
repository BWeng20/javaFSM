package com.bw.fsm.datamodel.ecma;

import com.bw.fsm.datamodel.Datamodel;
import com.bw.fsm.datamodel.DatamodelFactory;
import com.bw.fsm.datamodel.GlobalData;

import org.jetbrains.annotations.NotNull;

import java.util.Map;

public class ECMAScriptDatamodelFactory extends DatamodelFactory {
    @Override
    public @NotNull Datamodel create(@NotNull GlobalData global_data, @NotNull Map<String, String> options) {
        ECMAScriptDatamodel datamodel = new ECMAScriptDatamodel(global_data);
        options.forEach(datamodel::set_option);
        return datamodel;
    }
}
