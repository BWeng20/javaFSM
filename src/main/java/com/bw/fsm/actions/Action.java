package com.bw.fsm.actions;

import com.bw.fsm.Data;
import com.bw.fsm.datamodel.GlobalData;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/// Interface to inject custom actions into the datamodel.
public interface Action {
    /// Executes the action.
    Data execute(@NotNull List<Data> arguments, @NotNull GlobalData global) throws Exception;
}
