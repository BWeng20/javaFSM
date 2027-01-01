# Release Notes

## 1.0.1

+ The README describes where to get the [Trace Client](README.md#trace-client), it is no longer part of ruFSM.
+ Editor and trace client can be embedded in other programs, e.g. in an IDE: the text can be changed outside of the diagram, changes can be
  rejected, and the trace client can wait for a server and start a file.
+ Trace Client: the controls are shown beside the diagram if the window is too low.
+ Trace Client: the diagram has the same style as the one of the editor and marks the initial states. Programs that contain it can change its colors.
+ Trace Client: _Editor Layout_ shows the diagram as in the editor, with the active states. Only possible if the client knows the SCXML file.
+ Editor: transitions with several points are drawn without bends and end perpendicular to the border of the state.
+ Editor: calculated points of transitions are visible and can be moved, also the ones of transitions from a state to itself. The menu entry
  _Remove Control Points_ is now called _Use Automatic Path_.
+ Editor and trace client: the diagram can always be moved by dragging the background, also if it fits into the window. Before, it only flickered.
  The position of each level is remembered until the document is closed. Small diagrams are shown in the center of the window.
+ Editor: states can be moved to the left of the diagram and above it.
+ Editor: start nodes have a gap to the border of the diagram and their arrows no longer cross other states. The initial state is always arranged in front of the others, also in the trace client.
+ Editor: the list of problems distinguishes errors, which prevent the start, and warnings.
+ Trace Client: the buttons to control runs are now called _Restart Run_ and _Stop Run_. Programs that contain the client can start files with a
  name. A file the server was started with is restarted instead of uploaded, so the run keeps its name.
+ Trace Client: traces can be filtered, copied and cleared. The selection is kept if there are new traces.
+ Trace Client: the colors of status and errors can be read with light and dark themes.
+ If a history without default transition is entered and its state was not active before, the session ends with a message that names the history.
  Before, it ended with a `NullPointerException`.
+ `javaFSM-editor` contains the XML schemas in the folder `schema`.
+ Uses Jackson 2.23.1.

## 1.0.0

The first release of javaFSM, an interpreter for SCXML state machines (Harel statecharts) in Java.

### Runtime

+ Executes SCXML files according to the [W3C Recommendation](https://www.w3.org/TR/scxml/). All 160 mandatory automated tests of the W3C succeed,
  see the [Test Report](W3C_TEST_REPORT.MD).
+ Datamodels: ECMAScript (by GraalJS), a small expression language without additional libraries and the null datamodel. Applications can add their own.
+ [Custom Actions](README.md#custom-actions): scripts can call functions of the application.
+ A platform-independent [binary format](README.md#about-scxml-files) as alternative to XML, with a converter. ruFSM creates identical files.
+ FSMs can exchange events with FSMs of other programs, also with ruFSM, by WebSocket or Unix domain sockets, see
  [Event I/O Processors](README.md#event-io-processors).
+ Features that are not needed can be removed by [static switches](README.md#main-features). The variant `javaFSM-minimal` contains neither ECMAScript nor traces.

### Tools

+ [Trace Server](README.md#trace-server): executes FSMs that can be monitored and controlled by clients. Files, web addresses and other programs
  that uploaded FSMs can use are limited.
+ [Trace Client](README.md#trace-client): shows sessions, traces and a diagram with the active states, sends events, executes sessions step by step
  and uploads FSMs. Works with javaFSM, ruFSM and FSMs in web pages.
+ [Graphical Editor](README.md#graphical-editor): shows and changes SCXML files as diagram, keeps all other content of the file and exports SVG images.

### Requirements

+ Java 21 or newer. The build needs a JDK 25.

### Known Limits

+ The Basic HTTP Event I/O Processor is not implemented.
+ XML data is not available as DOM object in ECMAScript.
+ Because of these two, 14 of the 33 optional W3C tests fail, see [W3C Tests](W3C_TESTS_README.md#current-status).
+ A session gets at most 10 `error.execution` events before it waits for the next external event, so errors can't cause endless loops.
  The option `-error:limit` changes this.
+ CPU time and memory of uploaded FSMs are not limited.
+ Since Java 24, the JVM shows warnings if ECMAScript is used, see [Datamodels](README.md#provided-datamodel-implementations).
