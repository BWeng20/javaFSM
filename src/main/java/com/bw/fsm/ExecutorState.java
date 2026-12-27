package com.bw.fsm;

import com.bw.fsm.eventIoProcessor.EventIOProcessor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ExecutorState {
    public final List<EventIOProcessor> processors = new ArrayList<>();
    public final Map<Integer, ScxmlSession> sessions = new HashMap<>();
    /**
     * See {@link FsmExecutor#set_session_name(Integer, String)}. Has to be synchronized with the sessions.
     */
    final Map<Integer, String> session_names = new HashMap<>();
    public final Map<String, String> datamodel_options = new HashMap<>();

    /**
     * See {@link FsmExecutor#ERROR_LIMIT_OPTION}.
     */
    public int error_limit = FsmExecutor.DEFAULT_ERROR_LIMIT;
}
