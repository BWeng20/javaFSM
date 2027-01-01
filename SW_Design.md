# The Software Design

This project executes state machines (FSMs) that are written in SCXML, the W3C format for Harel statecharts. It is a library that is
embedded in an application. How to use it is described in the [README](README.md), this document explains how it is built.

The application uses it in three steps:

1. **Load:** a file with the FSM is read and converted to a model of states and transitions.
2. **Start:** the FSM is started as a _session_. Each session has its own data and its own active states, so the same file can be started
   several times. Sessions run in parallel and can start other ones by `<invoke>`.
3. **Exchange events:** the session waits for events, from the application, from other sessions or from other programs. An event can trigger
   transitions, and these can execute scripts, change data or send events. The session ends if it reaches a final state or is cancelled.

The FSM itself only implements the algorithm of the W3C. Everything else is connected by interfaces, so an application can also add
its own implementations:

+ **[Datamodel](#datamodel):** keeps the data of a session and executes its scripts and conditions, e.g. in ECMAScript.
+ **Event I/O Processor:** transports events to other sessions or programs.
+ **[Tracer](#traces):** is informed about everything that happens in a session. Tools use it to monitor and control sessions.
+ **[Custom Actions](README.md#custom-actions):** functions of the application that can be called by scripts.

Each session is executed by [its own thread](#sessions).

## Structure of javaFSM

The main classes and their relations. `TraceServer`, `TraceConnection` and `TraceHistory` are part of the subproject `javaFSM-traceServer`, the others
of the core.

```mermaid
---
title: Structure of javaFSM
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

| Part                 | Description                                                                                                                                                                                                  |
|----------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `XML`, `RFSM`        | The files with the FSMs: SCXML or the binary format.                                                                                                                                                         |
| `Reader`             | Creates the model of the FSM from a file. SCXML is parsed by a SAX parser, see [ScxmlReader](src/main/java/com/bw/fsm/ScxmlReader.java) and [FsmReader](src/main/java/com/bw/fsm/serializer/FsmReader.java). |
| `Fsm`                | The model of one FSM and the algorithm that executes it, see [Fsm](src/main/java/com/bw/fsm/Fsm.java).                                                                                                       |
| `Datamodel`          | The data of a session and the engine for its scripts, see [Datamodel](#datamodel).                                                                                                                           |
| `FsmExecutor`        | Starts and manages all active sessions, see [FsmExecutor](src/main/java/com/bw/fsm/FsmExecutor.java).                                                                                                        |
| `FsmServer`          | Optional. Keeps uploaded packages, starts, stops and restarts them, see [Packages and Runs](#packages-and-runs).                                                                                             |
| `EventIOProcessor`   | Sends and receives events: between sessions (SCXML), with other programs by WebSocket or domain sockets.                                                                                                     |
| `Tracer`, `Trace...` | Optional. Monitor and control the sessions, see [Traces](#traces).                                                                                                                                           |

## Details

The Fsm implements the algorithm described in the W3C Recommendation.

Names from the W3C pseudo-code-algorithm are kept were feasible.

### Datamodel 

All scripts and conditional expressions are executed by the Datamodel. W3C defines that implementations may freely choose the script language to support.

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

### Sessions

Each session is executed by its own worker thread. Events are sent to the external event-queue of the session, a
[BlockingQueue](src/main/java/com/bw/fsm/BlockingQueue.java). The thread waits there until an event arrives.

Delayed events are managed by a timer of the session, its thread is only started with the first delayed event. Changes of the system clock
don't affect the delays.

### Packages and Runs

The [FsmServer](src/main/java/com/bw/fsm/FsmServer.java) keeps uploaded FSMs ("packages") in memory and starts them as "runs". A run consists of the
started session and all sessions that are invoked by it. Sessions of different runs can't send events to each other, except by other I/O processors.

Uploaded FSMs can only access what is allowed by the [AccessLimits](src/main/java/com/bw/fsm/AccessLimits.java) of the server. The limits belong to the run: each run
has its own `FsmExecutor`, which passes them to the reader of all invoked FSMs. Files are checked in `IncludePaths`, web addresses with all their redirections in `AccessLimits`
and the targets of events in the `WebSocketEndpoint`.

### Traces

A _trace_ is the message that something has happened inside a session, e.g. "state `red` was entered" or "event `next` was received".
The FSM reports this to its [Tracer](src/main/java/com/bw/fsm/tracer/Tracer.java). There are two kinds of traces:

|                | Printed Traces                                                      | Structured Traces                                                                                                  |
|----------------|---------------------------------------------------------------------|--------------------------------------------------------------------------------------------------------------------|
| Made for       | People, as text in the log                                          | Programs like the Trace Client, as JSON                                                                            |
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

#### Structured Traces

The `RecordTracer` adds the traces of all sessions to a common [TraceHistory](server/src/main/java/com/bw/fsm/server/TraceHistory.java), which keeps
a fixed number of them. They are also printed as usual.

**Activation:** the classes are part of `javaFSM-traceServer`. Your program has to create a history and set the factory that creates the Tracers:

```java
TraceHistory history = new TraceHistory(10_000);
Tracer.set_tracer_factory(RecordTracer.create_factory(history));
```

+ **Set the factory before the first session is started.** Each session gets its Tracer at its start and keeps it. Sessions that are already
  running are not recorded and are not visible for clients.
+ The factory is used for all sessions of the program, also for invoked ones. If it is set again, only sessions that are started later use the new one.
+ The switches `trace`, `trace_state` and `trace_event` have to be active, as in the variant `javaFSM-trace`.
+ The trace mode has no influence. With `TraceMode.NONE`, everything is recorded, but nearly nothing is printed.
+ No server is needed to read the history.

#### TraceServer

The [TraceServer](server/src/main/java/com/bw/fsm/server/TraceServer.java) creates no traces. It makes the structured ones available for other
programs, e.g. the [Trace Client](README.md#trace-client), and also works in the other direction:

+ **Monitor:** the server sends the traces of the `TraceHistory` to its clients by WebSocket. The history keeps a fixed number of traces, so a client that
  connects later can also get the older ones that are still kept. A slow client never blocks the FSM, instead it misses the oldest traces.
+ **Control:** clients send requests to the server, e.g. to send an event to a session, to pause it or to start an uploaded FSM. The effect is
  visible in the traces.

**Activation:** the tool `javaFSM-traceServer` starts the server if the option `-trace:port` is given. In your own programs, activate the
[structured traces](#structured-traces) first and create a `TraceServer` with the same history. Without the factory, the server runs, but its clients
see no sessions. Both ways are described in the [README](README.md#trace-server).

+ The server runs until `close` is called.
+ The server itself can also be started later. Its clients can also get the older traces that are still kept.
+ `TraceServerOptions.local` only accepts connections from the same computer. For other addresses, a token is mandatory.

The messages are described in the [Trace Protocol](https://github.com/BWeng20/ruFSM/blob/main/doc/TraceProtocol.md) of rFSM. They are handled by
[TraceConnection](server/src/main/java/com/bw/fsm/server/TraceConnection.java), which doesn't depend on the network.

### Graphical Editor

The subproject [javaFSM-editor](README.md#graphical-editor) doesn't use the runtime, because it also has to handle incomplete files and must 
not lose content that the runtime ignores.

| Package                      | Description                                                                                                                                     |
|------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------|
| `com.bw.svg`                 | Writes SVG.                                                                                                                                     |
| `com.bw.graph`               | Draws and edits graphs, knows nothing about FSMs. A `VisualModel` contains the visuals of one level, `GraphPane` shows it.                      |
| `com.bw.layout`              | Arranges graphs with nested nodes, see [StateLayouter](editor/src/main/java/com/bw/layout/StateLayouter.java). Has no dependencies.               |
| `com.bw.fsm.editor.document` | The SCXML text and its changes, see [ScxmlDocument](editor/src/main/java/com/bw/fsm/editor/document/ScxmlDocument.java).                        |
| `com.bw.fsm.editor.view`     | The visuals of states and transitions, the panel to edit them and the [SVG export](editor/src/main/java/com/bw/fsm/editor/view/SvgExport.java). |

+ **The text is the only truth:** each change replaces only the affected parts of the text. Then the text is parsed again and the diagram is 
  created from the result. So everything else in the file stays as it was, and undo only has to restore the last text.
+ The visuals never change the document directly. They report an `EditAction` that is executed by the panel. If this fails, the diagram is
  created again from the unchanged text.
+ **Included files:** their states are read into the same model, but they know the include element they come from. All changes of them are rejected,
  because their text positions belong to another file.
+ **Fragments:** a file without `<scxml>` element gets a virtual root element that has no text. So all other code can handle it like a complete
  document, only attributes of the root are not possible.
+ **Texts of transitions:** [TextPlacement](editor/src/main/java/com/bw/fsm/editor/view/TextPlacement.java) moves the texts at a state, so they 
  don't cover each other. States without a stored size are enlarged before.
+ **Layout:** `com.bw.layout` only knows boxes and edges. [LevelLayout](editor/src/main/java/com/bw/fsm/editor/view/LevelLayout.java) uses it for 
  the states without a stored position, one diagram at a time. The trace client uses the same package for all levels at once, see
  [ChartGraph](ui/src/main/java/com/bw/fsm/ui/chart/ChartGraph.java). The start arrows are not part of it,
  [StartRoute](editor/src/main/java/com/bw/fsm/editor/view/StartRoute.java) leads them around the states, also around those with a stored position.
+ **States** are drawn by [StateDrawing](editor/src/main/java/com/bw/fsm/editor/view/StateDrawing.java), also in the trace client. The differences are
  defined by a [StateShape](editor/src/main/java/com/bw/fsm/editor/view/StateShape.java): the editor shows an image of the inner states, the trace client
  only the name. The colors and lines of both are defined by [FsmStyles](editor/src/main/java/com/bw/fsm/editor/view/FsmStyles.java).
+ **Read-only view:** [FsmViewPanel](editor/src/main/java/com/bw/fsm/editor/view/FsmViewPanel.java) shows the same visuals with highlighted elements in the
  trace client. The trace protocol doesn't contain the SCXML text, so [SessionFiles](ui/src/main/java/com/bw/fsm/ui/SessionFiles.java) keeps the uploaded
  files or reads them if the server is on the same computer. [SessionDocument](ui/src/main/java/com/bw/fsm/ui/SessionDocument.java) compares the text with the
  running FSM. If it doesn't fit, only the overview is available.
+ The SVG export uses the same visuals, but its own colors, and needs no screen.

### Logging

All messages of the runtime use the class [Log](src/main/java/com/bw/fsm/Log.java), also the default tracer. No logging library is needed.

+ The levels are `debug`, `info`, `warn`, `error` and `panic`. Each line contains the level, the thread and the milliseconds since the start.
  As each session has its own thread, e.g. `sm_2`, the thread shows which session wrote the line.
+ `debug` is only printed if the static switch `debug` is on, see [Main Features](README.md#main-features). The other levels can't be turned off.
+ `panic` also throws an `InternalError`.
+ By default, `error` and `panic` are written to `System.err`, everything else to `System.out`.
+ `Log.setLogFile` and `Log.setLogStream` redirect the output of the current thread. A session takes over the stream of the thread that
  starts it, so the output of each session can be written to its own file. The W3C tests use this.

### Manual Tests

The easiest way is the [Trace Server](README.md#trace-server) together with the [Trace Client](README.md#trace-client). The client shows the active 
states, sends events and executes a session step by step:

```
gradlew :javaFSM-traceServer:run --args="-trace:port 4711 ../src/examples/resources/TrafficLight.scxml"
gradlew :javaFSM-traceClient:run --args="127.0.0.1:4711"
```

To only see the traces, start the first program with `-trace all` instead of `-trace:port 4711`.

The class [Main](src/main/java/com/bw/fsm/Main.java) executes several FSMs that are listed in a run configuration, a JSON or YAML file. It can 
also define include paths, the trace mode and a time limit for each FSM, see the [example](cfg/example_run_configuration.json) and the
[schema](schema/run_configuration_schema.json). Events can't be entered there.

### Automated Testing

`gradlew test` executes the unit tests of all subprojects. The tests of the runtime are in `src/test` and are executed for both published 
variants (minimal and trace), as each one is compiled with other switches. Tests of features that a variant doesn't contain are skipped.
The variant `javaFSM-test` only adds debug output and is executed by the W3C tests.

`gradlew :javaFSM-test:w3cTest` executes the tests of the W3C, see [W3C Tests Readme](W3C_TESTS_README.md).

For tests of your own FSMs, use the application [Tester](src/test/java/com/bw/fsm/Tester.java), which is part of the variant `javaFSM-test`. 
Its arguments are a test specification and one or more FSMs:

```
java com.bw.fsm.Tester test_config.json MyFSM.scxml
```

The FSM has to end within `timeout_milliseconds` and has to reach the states of `final_configuration`. Otherwise, the exit code is 1.
The specification is described by a [schema](schema/test_specification_schema.json), [test_config.json](w3ctest/test_config.json) of the W3C tests is
an example. The `events` are not evaluated yet, so the FSM has to send all needed events itself.

### Nullability Code Annotations

This project is using jetbrains annotations to model restrictions of arguments and return values.<br>
It is only used for static checks during development and shall not support any runtime checks.<br> 
There is no technical reason to use this specific library. It was chosen because IntelliJ was also used as primary IDE.<br>
The anotation library is not needed during runtime. 
