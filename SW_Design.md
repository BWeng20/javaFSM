# The Software Design

SCXML is parsed via a SAX parser.
The resulting model is then executed by a worker thread. The FSM waits for events and process transition until a final state is reached.<br>
Multiple FSM can work in parallel and communicate via their external event-queues (using communication queues).

A Datamodel-instance is associated with each FSM-instance.

All active FSM-sessions are managed by the FsmExecutor. 

The FsmServer keeps uploaded FSMs ("packages") in memory and starts them as "runs". A run consists of the started session and all 
sessions that are invoked by it. Sessions of different runs can't send events to each other, except by other I/O processors.

## Details

The Fsm implements the algorithm described in the W3C Recommendation. The main loop is executed in a work-thread. The application sends events via a "BlockingQueue".
All scripts and conditional expressions are executed by the Datamodel. W3C defines that implementations may freely choose the script language to support. 

Delayed events are managed by a timer of the session, its thread is only started with the first delayed event. Changes of the system clock
don't affect the delays.

Names from the W3C pseudo-code-algorithm are kept were feasible.

### Traces

A _trace_ is the message that something has happened inside a session, e.g. "state `red` was entered" or "event `next` was received".
The FSM reports this to its [Tracer](src/main/java/com/bw/fsm/tracer/Tracer.java). There are two kinds of traces:

|                | Printed Traces                                                      | Structured Traces                                                                                                  |
|----------------|---------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------|
| Made for       | People, as text in the log                                          | Programs like the Trace UI, as JSON                                                                                |
| Content        | Selected by the trace mode, e.g. `-trace events`                    | Always all sessions, states, transitions and events                                                                |
| Implemented by | [DefaultTracer](src/main/java/com/bw/fsm/tracer/DefaultTracer.java) | [RecordTracer](server/src/main/java/com/bw/fsm/server/RecordTracer.java), it stores the traces in a `TraceHistory` |
| Part of        | All variants with the switch `trace`                                | `javaFSM-traceServer`                                                                                              |

#### Switches

Traces are selected at compile time by the switches in `StaticOptions`, see [README](README.md#main-features). Without `trace`, the FSM contains no
calls for traces, so they cost nothing.

| Switch         | Content                                                                          | Active in                       |
|----------------|----------------------------------------------------------------------------------|---------------------------------|
| `trace`        | The base: the FSM calls its Tracer. All other switches need it.                  | `javaFSM-trace`, `javaFSM-test` |
| `trace_state`  | Traces of sessions, states and transitions.                                      | `javaFSM-trace`, `javaFSM-test` |
| `trace_event`  | Traces of events.                                                                | `javaFSM-trace`, `javaFSM-test` |
| `trace_method` | Traces of the method calls of the FSM runtime, only to debug the runtime itself. | `javaFSM-test`                  |
| `trace_script` | Prints all executed ECMAScript code, independent of the trace mode.              | `javaFSM-test`                  |

The method traces are not useful for users of the library: they show the internal steps of the W3C algorithm, not the ones of your FSM.
So only the variant to debug the runtime contains them, and they are never part of the structured traces.

#### Printed Traces

The [TraceMode](src/main/java/com/bw/fsm/tracer/TraceMode.java) selects at runtime what a session prints. The matching switch is needed too:

| Mode                   | Needed Switch  | Printed                                                                                              |
|------------------------|----------------|------------------------------------------------------------------------------------------------------|
| `states`               | `trace_state`  | Start and end of the session, transitions, entered and left states.                                  |
| `events`               | `trace_event`  | Sent and received events, internal and external ones.                                                |
| `methods`              | `trace_method` | Only for debugging the runtime: method calls (`>>>`) with arguments, their end (`<<<`) with results. |
| `all`                  |                | Everything the active switches support.                                                              |
| `arguments`, `results` |                | Reserved, currently without effect.                                                                  |

The mode can be set

+ for the tools by the option `-trace <mode>`, the default is `states`,
+ in your own programs by the parameter of the method that starts the FSM. `TraceMode.NONE` prints only the results of conditions, these are printed
  in all modes,
+ for a running session by an external event `trace.<mode>.on` or `trace.<mode>.off`, e.g. `trace.events.on`. So several modes can be combined.
  The FSM also handles this event like any other.

Example with the mode `states`, the number is the id of the session:

```
Trace #2 > Session started <light>
Trace #2 > Enter <red> #2
Trace #2 > Transition <red> -> <green>
Trace #2 > Exit <red> #2
Trace #2 > Enter <green> #3
```

To do something else with the traces, extend `Tracer` or `DefaultTracer` and call `Tracer.set_tracer_factory` before the FSMs are started. Each session
gets its own Tracer.

#### TraceServer

The [TraceServer](server/src/main/java/com/bw/fsm/server/TraceServer.java) creates no traces. It makes the structured ones available for other
programs, e.g. the [Trace UI](README.md#trace-ui), and also works in the other direction:

+ **Monitor:** the server sends the traces of the `TraceHistory` to its clients by WebSocket. The history keeps a fixed number of traces, so a client that
  connects later can also get the older ones that are still kept. A slow client never blocks the FSM, instead it misses the oldest traces.
+ **Control:** clients send requests to the server, e.g. to send an event to a session, to pause it or to start an uploaded FSM. The effect is
  visible in the traces.

**Activation:** the tool `javaFSM-traceServer` starts the server if the option `-trace:port` is given. In your own programs, create a `TraceServer`.
Both are described in the [README](README.md#trace-server).

The messages are described in the [Trace Protocol](https://github.com/BWeng20/ruFSM/blob/main/doc/TraceProtocol.md) of rFSM. They are handled by
[TraceConnection](server/src/main/java/com/bw/fsm/server/TraceConnection.java), which doesn't depend on the network.

## Structure

```mermaid
---
title: Basic Structure
config:
  layout: elk
  look: handDrawn
  theme: neutral
---
erDiagram
    XML }o--|| Reader : "parsed by"
    RFSM }o--|| Reader : "parsed by"
    Reader ||--o{ Fsm : creates

    FsmServer ||--|| FsmExecutor : "starts FSMs by"
    FsmExecutor ||--o{ Fsm : manages
    FsmExecutor ||..o{ EventIOProcessor : manages

    Fsm ||..|| Datamodel : calls
    Fsm }o..o{ EventIOProcessor : "sends events by"
    Datamodel }o..o{ EventIOProcessor : references
    Fsm ||..|| Tracer : "reports to"

    Tracer }o--o| TraceHistory : "adds traces to"
    TraceServer ||--o{ TraceConnection : "creates for each client"
    TraceConnection }o--|| TraceHistory : "reads traces of"
    TraceConnection }o--o| FsmServer : controls
```

| Part                 | Description                                                                                                                                                                 |
|----------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `XML`, `RFSM`        | The files with the FSMs: SCXML or the binary format.                                                                                                                        |
| `Reader`             | Creates the model of the FSM from a file, see [ScxmlReader](src/main/java/com/bw/fsm/ScxmlReader.java) and [FsmReader](src/main/java/com/bw/fsm/serializer/FsmReader.java). |
| `FsmServer`          | Optional. Keeps uploaded packages, starts, stops and restarts them, see [FsmServer](src/main/java/com/bw/fsm/FsmServer.java).                                               |
| `EventIOProcessor`   | Sends and receives events: between sessions (SCXML), with other programs by WebSocket or domain sockets.                                                                    |
| `Tracer`, `Trace...` | Optional. Monitor and control the sessions, see [Traces](#traces).                                                                                                          |

### Datamodel 

SCXML defines an API to _"storing, reading, and modifying a set of data that is internal to the state machine"_.
See the abstract base class [Datamodel](src/main/java/com/bw/fsm/datamodel/Datamodel.java) for details.

The projekt contains these Datamodel implementations:
+ [ECMAScript-Datamodel](src/main/java/com/bw/fsm/datamodel/ecma/ECMAScriptDatamodel.java)</br>
  Uses EMCA as script language<br>It is implemented via GraalVM.js.
+ [Expression-Engine-Datamodel](src/main/java/com/bw/fsm/datamodel/expression_engine/RFsmExpressionDatamodel.java)<br>
  A datamodel based on a fast expression like language. As this language is a java based re-implementation of our RUST version,
  it is __not__ using JE (Java Expression Language).<br>
+ The _"Nulldatamodel"_</br>
  The mandatory Null-Datamodel is a dummy implementation with no real functionality.
  It's only here because W3C requires it and as fallback in case no datamodel is needed by the FSM.
  <br>

### Logging

_TODO_

### Manual Tests

_TODO_

`java com.bw.fsm.Fsm MySM.scxml`

The scxml will be parsed and the resulting FSM will be executed. The app prompts for events that are send via the external-event-queue. Enter 'help' to display some usage
information.

### Automated Testing

_TODO_

For automated tests the application [Tester](src/test/java/com/bw/fsm/Tester.java) can be used. 
The schema for the configuration files is _[schema/test_specification_schema.json](schema/test_specification_schema.json)_.

For a practical application of automated testing see how the W3C tests are applied:
[W3C Tests Readme](W3C_TESTS_README.md).

### Nullability Code Annotations

This project is using jetbrains annotations to model restrictions of arguments and return values.<br>
It is only used for static checks during development and shall not support any runtime checks.<br> 
There is no technical reason to use this specific library. It was chosen because IntelliJ was also used as primary IDE.<br>
The anotation library is not needed during runtime. 
