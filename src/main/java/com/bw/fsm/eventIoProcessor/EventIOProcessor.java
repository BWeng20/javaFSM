package com.bw.fsm.eventIoProcessor;

import com.bw.fsm.Event;
import com.bw.fsm.datamodel.GlobalData;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Interface for Event I/O Processors.<br>
 * As the I/O Processors hold session related data, an instance of this interface must be bound to one session,
 * but may share backends with other sessions, e.g. an http server.
 */
public abstract class EventIOProcessor {

    public static final String SYS_IO_PROCESSORS = "_ioprocessors";

    /**
     * Returns the location of this session and processor.
     */
    public abstract @NotNull String get_location(@NotNull Integer id);

    /**
     * Returns the type names of this processor.
     */
    public abstract @NotNull List<String> get_types();

    public abstract boolean send(@NotNull GlobalData global, @NotNull String target, @NotNull Event event);

    public abstract void shutdown();
}
