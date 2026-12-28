package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.tracer.TraceMode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static com.bw.fsm.FsmTestTool.*;
import static org.junit.jupiter.api.Assertions.*;

class DelayedEventsTest {

    private static boolean has_timer_thread(String name) {
        return Thread.getAllStackTraces().keySet().stream().anyMatch(thread -> thread.getName().equals("timer_" + name));
    }

    @Test
    void delayed_events_keep_their_order() {
        final long start = System.nanoTime();
        assert_passes("""
                <scxml initial="a">
                  <state id="a">
                    <onentry>
                      <send event="third" delay="200ms"/>
                      <send event="first" delay="100ms"/>
                      <send event="canceled" id="c" delay="50ms"/>
                      <send event="second" delay="100ms"/>
                      <cancel sendid="c"/>
                    </onentry>
                    <transition event="first" target="b"/><transition event="*" target="fail"/>
                  </state>
                  <state id="b"><transition event="second" target="c"/><transition event="*" target="fail"/></state>
                  <state id="c"><transition event="third" target="pass"/><transition event="*" target="fail"/></state>
                  <final id="pass"/><final id="fail"/>
                </scxml>""");
        final long time_ms = (System.nanoTime() - start) / 1_000_000;
        assertTrue(time_ms >= 199, () -> "Took " + time_ms + " ms");
    }

    @Test
    void timer_ends_with_the_session() throws IOException, InterruptedException {
        get_datamodels();
        final Fsm fsm = new ScxmlReader().parse_from_xml("""
                <scxml initial="a" name="DelayedEventsTest">
                  <state id="a"><onentry><send event="never" delay="1h"/><send event="started" delay="1ms"/></onentry>
                    <transition event="started" target="b"/></state>
                  <state id="b"><transition event="end" target="pass"/></state><final id="pass"/>
                </scxml>""");
        final ScxmlSession session = fsm.start_fsm_with_data(new ActionWrapper(), new FsmExecutor(false), List.of(), TraceMode.NONE);
        for (int i = 0; i < 200 && !has_timer_thread(fsm.name); ++i)
            Thread.sleep(10);
        assertTrue(has_timer_thread(fsm.name));
        session.sender.enqueue(Event.new_simple("end"));
        assertEquals("pass", finish(session, 5000));
        for (int i = 0; i < 200 && has_timer_thread(fsm.name); ++i)
            Thread.sleep(10);
        assertFalse(has_timer_thread(fsm.name));
    }
}
