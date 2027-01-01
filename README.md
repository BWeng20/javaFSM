# Finite State Machine (FSM) Implementation in Java

![logo](logo.svg)

This project implements an embeddable and extendable Harel Statechart interpreter.</br>
Multiple state machines can be read into the runtime and executed in parallel.
Different FSMs can communicate with each other internally or externally via events.

A datamodel can be used to maintain data and execute business logic.

For a RUST version of the same implementation see [ruFSM](https://github.com/BWeng20/ruFSM).<br>
Both versions have the same features and API and can in fact work together.


## SW Design

This crate implements a _State Chart XML_ (SCXML) interpreter, according to the W3C Recommendations. See https://www.w3.org/TR/scxml/</br>
For the detailed design, see [SW Design](SW_Design.md)

## Main Features

Input of the FSM Interpreter are SCXML files (_"State Chart extensible Markup Language"_, see W3C for details of the schema).<br>
It describes Harel State Tables with states, transitions and how these element communicate with each other and the extern world.<br>
Also it describes a datamodel, which defines and stores writable data and can execute code to work on it.

Users can choose between different datamodels, extend them or even create new ones.

Some features of this library can be removed by static switches, 
the compiled JVM code will not contain any reverence of it if a switch is turned off.<br>
<b>They can't be changed during runtime</b>.<br>

These switches can be used to increase performance and reduce the library size and runtime dependencies. 
But you need to compile the source separately for each configuration.<br>

The file "StaticOptions.java" is generated from a [template](src/main/templates/StaticOptions.template) which is feed by configuration 
setting in the build-script. See `StaticOptionsConfig` in the build scripts for [Main](build.gradle) and the variants [Trace-Build](traceBuild/build.gradle) 
and [Minimal-Build](minimalBuild/build.gradle).

You can add new variants easily.

| Switch (StaticOptions) | Description                                                                           | Runtime dependency<br/>if switched on |
|------------------------|---------------------------------------------------------------------------------------|---------------------------------------|
| debug                  | Adds debug output to FSM execution, only to debug the runtime itself                  |                                       |
| debug_reader           | Adds debug output to the SCXML reader (a lot)                                         |                                       |
| trace                  | Enables tracing of the FSM algorithm                                                  |                                       |
| trace_method           | Only to debug the FSM runtime itself: traces its method calls (if "trace" is enabled) |                                       |
| trace_event            | Enables tracing of events in the FSM (if "trace" is enabled)                          |                                       |
| trace_state            | Enables tracing of state changes in the FSM (if "trace" is enabled)                   |                                       |
| trace_script           | Prints all executed ECMAScript code (if "trace" is enabled)                           |                                       |
| ecma                   | Enabled ECMA Datamodel                                                                | graalvm.js                            |


## Distributed variants

The project defines some pre-configured subprojects to be used in case no custom implementations are needed. 
This may be unlikely, but perhaps this is usefully for evaluation and demonstration.<br>
Build them via their gradle tasks - the tasks also support creating distributions.

| Variant name          | Description                                                                                              |
|-----------------------|----------------------------------------------------------------------------------------------------------|
| javaFSM-minimal       | A minimal build without ECMA support and without traceing.                                               |
| javaFSM-trace         | A build with traces of sessions, states, transitions and events.                                         |
| javaFSM-test          | A build to execute the W3C Test suit and to debug the runtime itself, with all debug output and traces.  |
| javaFSM-webSocket     | Exchanges events with FSMs of other programs, see [Event I/O Processors](#event-io-processors).         |
| javaFSM-traceServer   | A tool to execute FSMs that can be monitored and controlled, see [Trace Server](#trace-server).          |
| javaFSM-traceClient   | A UI to monitor and control running FSMs, see [Trace Client](#trace-client).                             |
| javaFSM-editor        | A graphical editor for SCXML files, see [Graphical Editor](#graphical-editor).                           |

The build needs a JDK 25. Gradle finds it by itself if it is installed in one of the usual places, `JAVA_HOME` can point to 
any other JDK from 17 on. The result runs with Java 21 or newer. Both versions are defined in [java-version.gradle](java-version.gradle), 
the one for Gradle itself in [gradle-daemon-jvm.properties](gradle/gradle-daemon-jvm.properties).

### Maven Artifacts

Each variant except `javaFSM-test` is an own artifact with the group `io.github.bweng20`, e.g. for Gradle:

```groovy
implementation 'io.github.bweng20:javaFSM-trace:1.0.0'
implementation 'io.github.bweng20:javaFSM-webSocket:1.0.0'
```

or for Maven:

```xml
<dependency>
  <groupId>io.github.bweng20</groupId>
  <artifactId>javaFSM-trace</artifactId>
  <version>1.0.0</version>
</dependency>
```

+ **Use either `javaFSM-minimal` or `javaFSM-trace`, never both.** They contain the same classes, compiled with different switches. Gradle reports
  this as a conflict, Maven doesn't.
+ `javaFSM-webSocket` works with both, so you have to add one of them yourself.
+ `javaFSM-traceServer` already contains the dependency to `javaFSM-trace`.

To publish a new version:

1. Set the version in [gradle.properties](gradle.properties). A published version can't be changed anymore.
2. `gradlew generateCentralBundle` creates `build/distributions/javaFSM-<version>-bundle.zip` with all artifacts. They are signed, this needs
   `signing.keyId`, `signing.password` and `signing.secretKeyRingFile` in the `gradle.properties` of your user folder.
3. Upload the file at https://central.sonatype.com/publishing/deployments, wait for the validation and press "Publish".

The common settings are in [publish.gradle](publish.gradle). `gradlew publishToMavenLocal` installs the artifacts only on your computer and needs no key.

## About SCXML files

SCXML is an XML format, so you need some parser. FSMs will not get easily huge, but XML parsing is expensive.
As alternative this project has a binary (but platform independent) file format. 
It has no XML parser dependency, and it is much faster.</br>
But you need to convert your SCXML files with the tool [ScxmlToFsm](src/main/java/com/bw/fsm/serializer/ScxmlToFsm.java):

```
gradlew :javaFSM-minimal:scxmlToFsm --args="<scxml-file> <rfsm-file>"
```

It is also part of the [fat jar of the Trace Client](#trace-client):

```
java -cp fsm-trace-client.jar com.bw.fsm.serializer.ScxmlToFsm <scxml-file> <rfsm-file>
```

Use the option `-includePaths <paths>` if included files are in other folders. An FSM without the attribute `name` gets the name of the file, without folder and extension. The tool `scxml_to_fsm` of 
[ruFSM](https://github.com/BWeng20/ruFSM) has the same arguments and creates identical files.
Texts inside the binary format, e.g. scripts, are limited to 4095 bytes.

Relative paths of scripts, data, includes and invoked FSMs start at the file that contains them. 
After that, the include paths are searched. 

FSM can create SCXML source dynamically via the scripting features. Such stuff will again need XML parsing.<br>
But we think this can easily be avoided.

## Errors

Errors that cause new errors would block a session forever. Therefore, the number of `error.execution` events that a 
session gets before it waits for the next external event is limited to 10.<br>
Use option `-error:limit <number>` to change this, 0 turns the limit off. In your own programs, use 
`FsmExecutor.set_global_options_from_arguments` with `"error:limit"`.

## Tracer

The Tracer package can be used to monitor the FSM.<br/>
The default-tracer simply prints the traced actions.

The Tracer has different flags to control what is traced, see Enum [TraceMode](src/main/java/com/bw/fsm/tracer/TraceMode.java) for details.<br>
Remind, that these runtime flags only work, if these features are statically enabled (see above). For details see [SW Design](SW_Design.md#traces).

Each session has its own tracer. Use `Tracer.set_tracer_factory` to create your own ones.

### Trace Server

The subproject `javaFSM-traceServer` contains a WebSocket server that sends the sessions, their states and all traces to 
local clients. The clients can also control the sessions, upload FSMs, start, stop and restart them.
It uses the same [Trace Protocol](https://github.com/BWeng20/ruFSM/blob/main/doc/TraceProtocol.md) as ruFSM, so clients work with both.

**The server is only started if the option `-trace:port <number>` is given:**

```
gradlew :javaFSM-traceServer:run --args="-trace:port 4711 light.scxml"
```

Now a client, e.g. the [Trace Client](#trace-client), can connect to `127.0.0.1:4711`. The option `-trace` is not needed, it only selects what is printed.

Without a file, the tool waits for clients that upload and start FSMs, and runs until it is stopped. With files 
(`[<name>=]<scxml-file> ...`), it starts them immediately and ends if all runs have ended. In this case, `-trace:port` can be omitted 
if no client is needed. `gradlew :javaFSM-traceServer:installDist` creates a version with a start script in `server/build/install`. 
Option `-help` lists all options. If started by Gradle, relative file names refer to the folder `server`.

The tool can only be reached from the same computer. With `-trace:token <text>`, clients have to log in.

#### Access of Uploaded FSMs

FSMs that are specified as argument can use all files and web addresses. Uploaded FSMs, and all FSMs invoked by them, are limited:

| Access                                                      | Allowed by default                                                  | Option to allow more                          |
|-------------------------------------------------------------|---------------------------------------------------------------------|-----------------------------------------------|
| Files: scripts, data, includes and invoked FSMs             | Files of the uploaded package and of the folders of `-includePaths` | `-access:folders <paths>`                     |
| The same from the web                                       | None                                                                | `-access:web https://example.com/scripts/`    |
| [Events to other programs](#event-io-processors)            | Programs on the same computer                                       | `-access:events ws://example.com:5600`        |

Several addresses are separated by commas, use quotes in this case. A web address allows all addresses that start with it. All three options
accept `all`. Answers to a received event are always possible as long as the other program is connected.

CPU time, memory and custom actions are not limited. Scripts can't access files or Java classes. In your own program, use
[AccessLimits](src/main/java/com/bw/fsm/AccessLimits.java) as argument of the `FsmServer`.

External entities of XML documents are never loaded, independent of these options.

To use the server in your own program, add `javaFSM-traceServer`, which uses the variant `javaFSM-trace`. The variant `javaFSM-minimal` 
has no traces and can't be used. Set the tracer factory before the first session is started:

```java
TraceHistory history = new TraceHistory(10_000);
Tracer.set_tracer_factory(RecordTracer.create_factory(history));
TraceServer server = new TraceServer(history, TraceServerOptions.local(4711, null), null);
```

The last argument is an optional [FsmServer](src/main/java/com/bw/fsm/FsmServer.java), needed to upload and start FSMs. 
This class can also be used without a trace server.

### Trace Client

The subproject `javaFSM-traceClient` shows the sessions of a running program, their traces and a diagram with the active 
states. It can also send events to the sessions, pause them, execute them step 
by step, evaluate expressions and cancel them. FSMs can be uploaded with all files they need, started, stopped and 
restarted. It is not designed for production, but you can use it as base for own extensions.

The list of traces can be filtered: it shows only traces with a word that starts with the entered text, the title contains the number of shown and
existing ones. _Copy_ copies the selected traces or, without a selection, all shown ones. _Clear_ only removes them from the list. The last 1000 traces
of each session are kept.

_Overview_ shows all levels of the FSM at once, _Editor Layout_ the diagram as in the [editor](#graphical-editor), one level at a time. The latter needs the
SCXML file: it has to be uploaded by this client or the server has to run on the same computer. If the file was changed since the start of the
FSM, it is possibly not available.

It connects to a trace server via WebSocket, either the [one of this project](#trace-server) or the one of 
[ruFSM](https://github.com/BWeng20/ruFSM). Start the server with `-trace:port 4711` and then the client: 

```
gradlew :javaFSM-traceClient:run --args="127.0.0.1:4711"
```

FSMs that ruFSM executes [in a web page](https://github.com/BWeng20/ruFSM/blob/main/wasm/README.md) can't accept connections.
For them, press "Wait for a browser", then the page can connect to `ws://127.0.0.1:4712`. Only pages of a web server on the 
same computer are accepted.

To get a single file with the client, the [converter for SCXML files](#about-scxml-files) and all libraries, use

```
gradlew :javaFSM-traceClient:fatJar
```

The result `ui/build/dist/fsm-trace-client.jar` can be started with `java -jar`. It is also attached to the [releases](https://github.com/BWeng20/javaFSM/releases). 
The README of ruFSM links to the file of a specific release.

## Graphical Editor

The subproject `javaFSM-editor` shows an SCXML file as diagram and can change it. It doesn't execute FSMs. 

```
gradlew :javaFSM-editor:run --args="../src/examples/resources/TrafficLight.scxml"
```

+ States with inner states contain a small image of them. A double-click on the image shows the inner states, the buttons below the 
  diagram go back.
+ Transitions without target and transitions that leave the shown state are listed below their source, e.g. `[error.*] → off`.
+ States, start nodes, the ends of transitions and control points can be moved with the mouse.
+ A selected transition shows the points of its path. Hollow ones are calculated, e.g. to avoid other states, filled ones are stored in the 
  file. If one of the calculated points is moved or a new point is added, all points of the transition are stored and it doesn't adapt to 
  the layout anymore. "Use Automatic Path" in the context menu removes the stored points. Transitions with several targets have no points 
  that can be moved.
+ A double-click on the name renames a state, together with all references in the file. Only uses of `In()` inside of expressions have to be 
  changed manually.
+ Shift + drag from one state to another draws a new transition, then a dialog asks for events and condition. To get a transition to the 
  same state, leave the state and go back. Shift + drag from the start node sets the initial state.
+ If the target end of a transition is dropped on another state, this becomes the new target. The end of the start arrow sets the 
  initial state this way.
+ A double-click on a transition changes type, events, condition, targets and the actions (executable content as XML). 
+ A double-click on the body of a state shows everything that is not part of the diagram as XML text, e.g. `onentry`, `onexit`, `datamodel` 
  and `invoke`. The menu entry "Edit Content..." does the same for the shown state or, at the top level, for the whole state machine.
+ The context menu adds and deletes states, transitions and control points and arranges the states.
+ The context menu of a state also changes its type (state, parallel, final, history) and sets the initial state. Only types that are 
  possible at this place are offered. If the state has content that the new type can't have, e.g. transitions in a final state, nothing 
  is changed. Parallel states have a dashed frame.
+ Ctrl + mouse wheel changes the zoom, also Ctrl + `+` and Ctrl + `-`. Ctrl + `0` shows the original size, Ctrl + `9` the whole diagram.
+ The size of a selected state can be changed at its lower right corner. The image of the inner states is adapted.
+ Dragging the background moves the whole diagram, also if it fits into the window. The position of each level is remembered until the
  document is closed, it is not stored in the file. Ctrl + `0` and Ctrl + `9` move the diagram back.
+ A diagram that fits into the window is shown in its center until it is moved or changed.
+ States can also be moved to the left of all others and above them. If there is no space, the positions of the whole diagram are changed,
  but on the screen, the others stay where they are. This is not possible if the diagram contains states of an included file.
+ Ctrl + click selects several states, Ctrl + drag on the background all states inside a rectangle. They can be moved, deleted and copied 
  together. If the name of a copied state already exists, the copy gets a new one.
+ Problems like unknown targets, states that can't be reached or histories without a default state are listed below the diagram. A click 
  shows the state or transition. Errors, e.g. unknown targets, prevent the start of the state machine, warnings don't.
+ The "Delete" key deletes the selected states or the selected transition.

All other content of the file, also formatting and comments, is kept.

The shown diagram can be exported as SVG image. This is also possible without UI, optionally for the inner states of one state:

```
gradlew :javaFSM-editor:installDist
editor/build/install/fsm-editor/bin/fsm-editor -export image.svg file.scxml [state]
```

The layout is stored inside the SCXML file, by additional attributes with the namespace 
`http://berndwengenroth.de/GraphExtension/1.0`. They are described in [graph.xsd](schema/graph.xsd) and ignored by the runtime:

| Attribute          | Element                         | Description                                                             |
|--------------------|---------------------------------|-------------------------------------------------------------------------|
| `pos`              | state, parallel, final, history | Position and bounds of the state: `x y`, then `x y width height`.       |
| `start-pos`        | scxml, state, parallel          | Position and bounds of the start node inside.                           |
| `source-pos`       | transition                      | Start of the transition, relative to the source.                        |
| `target-pos`       | transition                      | End of the transition, relative to the target. One position per target. |
| `path-control-pos` | transition                      | Control points of the path, only with a single target.                  |

States without position are arranged automatically, in the direction of the transitions from left to right. "Arrange States" in the 
context menu removes all stored positions and sizes of the shown diagram and arranges it again. States with many transitions get more space for 
their texts.

The content of included files (`xi:include`) is shown in gray and can only be changed in these files. "Open ..." in the context menu of a gray 
state or transition opens the file that contains it. Such files are also edited if they have no `<scxml>` element, but they need at least 
one state. Their initial state is defined by the file that includes them. Positions that are stored in such a file are used by all diagrams 
that include it.

Included files are searched like by the runtime: relative to the file that includes them, then in the include paths. These are set with 
"Include Paths..." in the "File" menu or by an option, also for the export:

```
editor/build/install/fsm-editor/bin/fsm-editor -includePaths "lib;other/lib" file.scxml
```

The paths are separated by the path separator of the system, ";" for Windows and ":" for others.

Limits: the list of transitions below a state can't be moved separately.

## Event I/O Processors

Event I/O Processors transport the events of `<send>` to other sessions or programs. These are supported:

| Processor            | `type` of `<send>`                                                 | Receivers                                                                           | Needed Subproject   |
|----------------------|--------------------------------------------------------------------|-------------------------------------------------------------------------------------|---------------------|
| SCXML                | none, `scxml` or `http://www.w3.org/TR/scxml/#SCXMLEventProcessor` | The own session, its parent, invoked sessions and other sessions of the same program | always available    |
| SCXML with WebSocket | the same                                                           | Also FSMs of other programs, by WebSocket or [Unix domain socket](https://github.com/BWeng20/ruFSM/blob/main/doc/EventProtocol.md#domain-sockets) (also on Windows) | `javaFSM-webSocket` |

The Basic HTTP Event I/O Processor of the W3C is not implemented, in contrast to [ruFSM](https://github.com/BWeng20/ruFSM#event-io-processors).

**Selection:** at runtime, the attribute `type` (or `typeexpr`) of each `<send>` selects the processor. Without it, the SCXML processor is used.
WebSocket has no own type, here the SCXML processor decides by the target:

```xml
<!-- To the own session, to the parent and to an FSM of another program -->
<send event="next"/>
<send target="#_parent" event="next"/>
<send target="ws://127.0.0.1:5600/light" event="next"/>
```

If the type is unknown, the sender gets `error.execution`. The same happens for `ws:` targets if WebSocket is not used.
If the event can't be delivered, the sender gets `error.communication`.

**Receiving:** the system variable `_ioprocessors` contains the available processors and the address of the session for each of them,
e.g. `_ioprocessors['scxml'].location`. The receiver of an event can answer with `targetexpr="_event.origin"`.
In the FSM server, sessions of different [runs](SW_Design.md#packages-and-runs) can only reach each other by WebSocket.

### WebSocket and Domain Sockets

The protocol, the addresses and all rules are described in the [Event Protocol](https://github.com/BWeng20/ruFSM/blob/main/doc/EventProtocol.md)
of ruFSM, so FSMs of both projects can exchange events.

The [tool](#trace-server) contains this feature. This starts the same FSM two times, other programs reach them by
`ws://127.0.0.1:5600/bernd` and `ws://127.0.0.1:5600/anna`:

```
gradlew :javaFSM-traceServer:run --args="-ws:port 5600 bernd=light.scxml anna=light.scxml"
```

Without an own name, it is the name of the package in the [FsmServer](src/main/java/com/bw/fsm/FsmServer.java) or the name of the file
without its extension.

+ Without `-ws:port`, FSMs can only send events and get answers.
+ With `-ws:token <text>`, all programs need the same token.
+ Programs on the same computer can also use a [Unix domain socket](https://github.com/BWeng20/ruFSM/blob/main/doc/EventProtocol.md#domain-sockets),
  which is faster: start the receiver with a path, e.g.
  `-ws:port /run/user/1000/fsm.sock`, and send to `ws+unix:///run/user/1000/fsm.sock:/bernd`. This also works on Windows.

### Processors in your own Programs

A new `FsmExecutor` only contains the SCXML processor. To use WebSocket, add the subproject `javaFSM-webSocket` and start it before the first session:

```java
WebSocketEndpoint.start(WebSocketOptions.local(5600, null), executor);
```

`WebSocketOptions.local` also accepts the `Path` of a domain socket. Use `FsmExecutor.set_session_name` to set the name of a session.
`FsmExecutor.shutdown` waits up to two seconds until the last events are delivered.

Own processors extend the class [EventIOProcessor](src/main/java/com/bw/fsm/eventIoProcessor/EventIOProcessor.java) and are added by
`FsmExecutor.add_processor` before the FSM is started. Their `get_types` returns the values of `type` that select them.

## How To Use

FSMs normally are used embedded inside other software to control some state-full workflow.<br/>
The transitions or the states trigger operations in the business workflow .  
To bind the business logic to a state machine different approaches exits. In hard-coded FSMs methods-calls are directly
linked to the transitions or state-actions during compile-time. Most state machine frameworks work this way.<br/>

This project loads FSMs during runtime, so the binding to the FSM needs to be dynamical.<br/>
SCXML defines a _Datamodel_ for this purpose.

### Datamodel

For details about the Datamodel-concept in SCXML see the W3C documentation. This lib provides some implementations of
the Datamodel, but you can implement your own models as well.<br/>
The Datamodel in SCXML is responsible to execute scripts and formulas. Custom business logic can be implemented this way.<br/>
For some huge project, it may be feasible to implement the Datamodel-trait with some optimized way to trigger the
business-functionality.<br/>

For a simpler approach (without implement a full Datamodel), see "Custom Actions" below.
You can also find some examples inside folder "src/examples".<br/>
Each Datamodel has a unique identifier, that can be selected in the SCXML-source, so you can provide multiple model-implementation in
one binary and use them in parallel in different FSMs.

To add new data-models, use the function `register_datamodel` of [DatamodelFactory](src/main/java/com/bw/fsm/datamodel/DatamodelFactory.java).

### Provided Datamodel Implementations

+ ECMAScript-Datamodel, use `datamodel="ecmascript"`. Available if the switch `ecma` is turned on.
  Scripts are executed in strict mode only if option `-datamodel:ecma:strict` is set. 
  It uses GraalJS 25.0, tested with Java 21 and 24 to 27. Since Java 24, the JVM shows warnings about native access
  and `sun.misc.Unsafe`. The first ones can be avoided with the JVM option `--enable-native-access=ALL-UNNAMED`.
+ The Null-Datamodel, use `datamodel="null"`
+ Internal Expression Engine Datamodel, use `datamodel="rfsm-expression"`. It is always available.

As interpreting JavaScript is expensive and if you need only basic logic in your scripts, 
use "rfsm-expression" instead.

For details see the [Expression-Engine-Readme](src/main/java/com/bw/fsm/expressionEngine/README.md).

### Custom Actions

You can use the trait "Action" to add custom functions to the FSM. See the Examples for a How-To.
Each FSM instance can have a different set of Actions. Action are inherited by child-sessions.

If using ECMAScript- or RfsmExpressions-Datamodel, these actions can be called like normal methods.
Arguments and return values will be converted from and to JavaScript/Data-values. See enum "Data" for supported data-types.

Actions have full access to the data and states of the FSM.

## Tests

For basic functions the project contains several unit tests. The current status of these tests can be seen on the
repository start page.

More complex tests are done by test scripts that executes SCXML-files provided by the W3C.</br>
Currently, the project passed all 160 of the mandatory automated tests from the W3C test-suite.
For the detailed test process see [W3C Test Readme](W3C_TESTS_README.md) and for the results [Test Report](W3C_TEST_REPORT.MD).
