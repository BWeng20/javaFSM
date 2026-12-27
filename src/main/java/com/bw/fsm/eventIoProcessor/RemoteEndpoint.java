package com.bw.fsm.eventIoProcessor;

import com.bw.fsm.Event;
import com.bw.fsm.datamodel.GlobalData;

import java.io.IOException;

/**
 * Exchanges events with sessions of other programs. Used by the {@link ScxmlEventIOProcessor}, see
 * {@link com.bw.fsm.FsmExecutor#set_remote_endpoint(RemoteEndpoint)}.<br>
 * The core contains no implementation, as it would need additional libraries.
 */
public interface RemoteEndpoint {

    /**
     * The address of a session for other programs.
     */
    String get_location(int session_id);

    /**
     * Returns true if the address belongs to this program.
     */
    boolean is_local(RemoteAddress address);

    /**
     * Sends an event to another program without waiting for it.
     *
     * @param global Belongs to the sending session. It gets "error.communication" if the event was possibly not delivered.
     * @throws IOException If the event can't be sent. In this case the session gets no error from here.
     */
    void send(RemoteAddress address, Event event, GlobalData global) throws IOException;

    /**
     * Waits for a short time until all events are delivered and closes all connections.
     */
    void shutdown();
}
