package com.bw.fsm.ui;

import com.bw.fsm.editor.AppIcon;
import com.bw.fsm.ui.client.BrowserConnection;
import com.bw.fsm.ui.client.Connection;
import com.bw.fsm.ui.client.PackageFiles;
import com.bw.fsm.ui.client.PackageInfo;
import com.bw.fsm.ui.client.TraceConnection;
import com.bw.fsm.ui.client.TraceProtocol;
import com.bw.fsm.ui.sessions.FsmRun;
import com.bw.fsm.ui.sessions.SessionStore;
import com.bw.fsm.ui.sessions.SessionTree;
import com.bw.fsm.ui.sessions.TraceSession;
import com.bw.fsm.ui.sessions.TraceTableModel;
import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.fonts.roboto.FlatRobotoFont;
import com.formdev.flatlaf.util.SystemInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A basic UI to monitor, control, upload and start FSMs. Connects to the trace server of a running program.
 */
public class TraceClient extends JPanel {

    private static final String DEFAULT_ADDRESS = "127.0.0.1:4711";
    /**
     * Web pages connect to this port.
     */
    private static final int BROWSER_PORT = 4712;
    /**
     * Time between two attempts to connect to a server that is not started yet.
     */
    private static final int RETRY_DELAY_MS = 500;
    private static final Set<String> LOCAL_HOSTS = Set.of("127.0.0.1", "localhost", "[::1]");

    private final JLabel connectionStatusLabel;
    private final JTextField address;
    private final JPasswordField token;
    private final JButton startStop;
    private final JButton waitForBrowser;
    private final SessionTree sessionTree;
    private final DiagramPanel diagram;
    private final JTable traceTable;
    private final TraceTableModel traceModel;
    private final ControlPanel controlPanel;
    private final ServerPanel serverPanel;

    private final transient SessionStore store = new SessionStore(new StoreListener());
    private final transient SessionFiles files = new SessionFiles(store::getSession);
    private transient @Nullable Connection connection;
    private transient @Nullable TraceProtocol protocol;
    /**
     * Only running between two attempts to connect.
     */
    private final Timer retryTimer = new Timer(RETRY_DELAY_MS, e -> start());
    private boolean waitForServer;
    private boolean isLocalServer;
    private transient @Nullable Runnable readyListener;
    /**
     * Has to be called as soon as all runs are known.
     */
    private transient @Nullable Runnable waitingStart;

    public TraceClient() {
        this(true);
    }

    /**
     * @param showAddress False if the user can't select the server, because the connection is controlled by the program
     *                    that contains this panel.
     */
    public TraceClient(boolean showAddress) {
        super(new BorderLayout(5, 5));
        retryTimer.setRepeats(false);

        connectionStatusLabel = new JLabel(IconTool.getIcon("connection"));
        address = new JTextField(DEFAULT_ADDRESS, 24);
        token = new JPasswordField(12);
        startStop = new JButton("Connect");
        ControlRow.reserveSpace(startStop, "Disconnect");
        startStop.addActionListener(e -> toggle());
        waitForBrowser = new JButton("Wait for a browser");
        waitForBrowser.setToolTipText("Web pages with rFSM have to connect to ws://127.0.0.1:" + BROWSER_PORT);
        waitForBrowser.addActionListener(e -> startWaiting());
        address.addActionListener(e -> toggle());
        token.addActionListener(e -> toggle());

        JLabel addressLabel = new JLabel("Address");
        addressLabel.setLabelFor(address);
        JLabel tokenLabel = new JLabel("Token");
        tokenLabel.setLabelFor(token);
        token.setToolTipText("Only needed if the server was started with a token");

        JPanel controls = new ControlRow();
        controls.add(addressLabel);
        controls.add(address);
        controls.add(tokenLabel);
        controls.add(token);
        controls.add(startStop);
        controls.add(waitForBrowser);
        controls.setVisible(showAddress);

        sessionTree = new SessionTree(session -> showSelected());
        diagram = new DiagramPanel();
        traceModel = new TraceTableModel();
        traceTable = new JTable(traceModel);
        traceTable.getColumnModel().getColumn(0).setMinWidth(100);
        traceTable.getColumnModel().getColumn(0).setMaxWidth(140);

        JSplitPane left = new JSplitPane(JSplitPane.VERTICAL_SPLIT, new JScrollPane(sessionTree),
                new JScrollPane(traceTable));
        left.setResizeWeight(0.4);
        left.setPreferredSize(new Dimension(420, 600));
        left.setMinimumSize(new Dimension(200, 100));
        controlPanel = new ControlPanel(new ControlListener());
        JPanel right = new JPanel(new ChartLayout(diagram, controlPanel));
        right.add(diagram);
        right.add(controlPanel);
        JSplitPane center = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        center.setPreferredSize(new Dimension(1100, 700));

        JPanel status = new JPanel(new BorderLayout());
        status.setBorder(BorderFactory.createEmptyBorder(3, 5, 3, 5));
        status.add(BorderLayout.LINE_START, connectionStatusLabel);

        // Is only shown if the server can start FSMs.
        serverPanel = new ServerPanel(new ServerListener());
        serverPanel.setVisible(false);
        JPanel top = new JPanel(new BorderLayout());
        top.add(BorderLayout.NORTH, controls);
        top.add(BorderLayout.SOUTH, serverPanel);

        add(BorderLayout.NORTH, top);
        add(BorderLayout.CENTER, center);
        add(BorderLayout.SOUTH, status);
        setStatus(Color.RED, "Not connected");
    }

    /**
     * Gets the diagram, e.g. to change its colors.
     */
    public @NotNull DiagramPanel getDiagram() {
        return diagram;
    }

    /**
     * Sets the folders that are searched for included files to show the layout of the editor.
     */
    public void setIncludePaths(@NotNull List<Path> includePaths) {
        files.setIncludePaths(includePaths);
    }

    /**
     * Contains the space for the panel of the server, also if it is not visible yet.
     */
    @Override
    public Dimension getMinimumSize() {
        Dimension size = super.getMinimumSize();
        if (!serverPanel.isVisible()) {
            Dimension serverSize = serverPanel.getMinimumSize();
            size.width = Math.max(size.width, serverSize.width);
            size.height += serverSize.height;
        }
        return size;
    }

    private void toggle() {
        if (connection == null && !retryTimer.isRunning()) {
            start();
        } else {
            stop();
        }
    }

    /**
     * Connects to the specified server.
     */
    public void connect(@NotNull String serverAddress) {
        stop();
        address.setText(serverAddress);
        start();
    }

    /**
     * Connects to a server that is possibly not started yet. Tries it again until {@link #disconnect()} is called.
     *
     * @param serverToken Token to log in, can be empty.
     * @param listener    Called once as soon as the sessions of the server are known. Can be null.
     */
    public void connectWhenAvailable(@NotNull String serverAddress, @NotNull String serverToken,
                                     @Nullable Runnable listener) {
        stop();
        address.setText(serverAddress);
        token.setText(serverToken);
        waitForServer = true;
        readyListener = listener;
        start();
    }

    /**
     * Closes the connection or stops to wait for the server. The last status of the sessions is still shown.
     */
    public void disconnect() {
        stop();
    }

    /**
     * Checks if the client is connected and if the sessions of the server are known.
     */
    public boolean isReady() {
        return protocol != null && protocol.isReady();
    }

    /**
     * Uploads a file with all files it needs and starts it. If the last version is still running, it is replaced.
     * Errors are shown to the user.
     *
     * @param file The SCXML file. Its name is used for the package.
     * @param data JSON object with initial values for the data of the FSM, can be empty.
     */
    public void uploadAndStart(@NotNull Path file, @NotNull String data) {
        uploadAndStart(file, "", data);
    }

    /**
     * Uploads a file with all files it needs and starts it. If the last version is still running, it is replaced.
     * If the server on this computer was started with this file, it reads it again, so nothing is uploaded.
     * Errors are shown to the user.
     *
     * @param file The SCXML file. Its name is used for the package.
     * @param name The name of the run. Only a run with this name is replaced. If empty, the newest one is replaced and
     *             keeps its name.
     * @param data JSON object with initial values for the data of the FSM, can be empty.
     */
    public void uploadAndStart(@NotNull Path file, @NotNull String name, @NotNull String data) {
        if (!isReady() || !protocol.isFsmServer()) {
            controlPanel.showError("The server can't start files");
            return;
        }
        controlPanel.showError(" ");
        if (store.hasUnknownRuns()) {
            // Only directly after the connection. One of them is possibly the one to replace.
            waitingStart = () -> uploadAndStart(file, name, data);
            return;
        }
        TraceProtocol usedProtocol = protocol;
        FsmRun startedRun = isLocalServer ? findRun(store.getActiveRuns(file), name) : null;
        if (startedRun != null) {
            usedProtocol.restartRun(startedRun);
            return;
        }
        String packageName = ServerPanel.getPackageName(file);
        try {
            usedProtocol.upload(packageName, new PackageFiles(file), errors -> {
                if (!errors.isEmpty()) {
                    controlPanel.showError(String.join(", ", errors));
                    return;
                }
                try {
                    FsmRun oldRun = findRun(store.getActiveRuns(packageName), name);
                    if (oldRun == null) {
                        usedProtocol.startPackage(name, packageName, data);
                    } else {
                        usedProtocol.restartRun(oldRun);
                    }
                } catch (IllegalArgumentException | IllegalStateException e) {
                    controlPanel.showError(e.getMessage());
                }
            });
        } catch (IOException | IllegalArgumentException e) {
            controlPanel.showError(e.getMessage());
        }
    }

    private static @Nullable FsmRun findRun(@NotNull List<FsmRun> runs, @NotNull String name) {
        return runs.stream().filter(run -> name.isBlank() || name.trim().equals(run.name())).findFirst().orElse(null);
    }

    /**
     * Closes the connection. The last status of the sessions is still shown.
     */
    protected void stop() {
        waitForServer = false;
        readyListener = null;
        if (retryTimer.isRunning()) {
            retryTimer.stop();
            setConnected(false);
            setStatus(Color.RED, "Not connected");
        }
        if (connection != null) {
            connection.close();
            setDisconnected("Not connected");
        }
    }

    protected void start() {
        URI uri;
        try {
            uri = TraceConnection.toUri(address.getText());
        } catch (IllegalArgumentException e) {
            setStatus(Color.RED, "Illegal address. " + e.getMessage());
            return;
        }
        setStatus(Color.ORANGE, "Connecting to " + uri);
        setConnected(true);
        isLocalServer = LOCAL_HOSTS.contains(uri.getHost());
        files.setServer(isLocalServer);
        connection = new TraceConnection(uri, SwingUtilities::invokeLater, new ConnectionListener());
        createProtocol(new String(token.getPassword()));
    }

    /**
     * Waits for a web page with FSMs, as it can't accept connections itself.
     */
    protected void startWaiting() {
        stop();
        setConnected(true);
        isLocalServer = false;
        files.setServer(false);
        connection = new BrowserConnection(BROWSER_PORT, SwingUtilities::invokeLater, new BrowserListener());
        createProtocol("");
    }

    private void createProtocol(@NotNull String serverToken) {
        protocol = new TraceProtocol(store, serverToken, connection::send, new ProtocolListener());
        showSelected();
    }

    private void setDisconnected(@NotNull String message) {
        TraceProtocol closedProtocol = protocol;
        connection = null;
        protocol = null;
        waitingStart = null;
        closedProtocol.connectionClosed();
        serverPanel.disconnected();
        setConnected(false);
        setStatus(Color.RED, message);
        showSelected();
    }

    private void setConnected(boolean connected) {
        address.setEditable(!connected);
        token.setEditable(!connected);
        startStop.setText(connected ? "Disconnect" : "Connect");
        waitForBrowser.setEnabled(!connected);
    }

    private void setStatus(@NotNull Color color, @NotNull String message) {
        connectionStatusLabel.setForeground(color);
        connectionStatusLabel.setText(message);
    }

    private void showSelected() {
        TraceSession session = sessionTree.getSelected();
        if (session != null && session.getChart() == null && protocol != null) {
            protocol.requestModel(session.getId());
        }
        boolean isReady = protocol != null && protocol.isReady();
        controlPanel.setSession(isReady ? session : null);
        serverPanel.setVisible(isReady && protocol.isFsmServer());
        FsmRun run = isReady && session != null ? session.getRun() : null;
        serverPanel.setRun(run, run != null && store.isActive(run));
        diagram.setSession(session, session == null ? null : files.getDocument(session));

        // Follow the traces, except if the user looks at older ones.
        Rectangle visible = traceTable.getVisibleRect();
        boolean atEnd = visible.y + visible.height >= traceTable.getHeight() - traceTable.getRowHeight();
        traceModel.setTraces(session == null ? List.of() : session.getTraces());
        if (atEnd) {
            SwingUtilities.invokeLater(() ->
                    traceTable.scrollRectToVisible(traceTable.getCellRect(traceTable.getRowCount() - 1, 0, true)));
        }
    }

    private final class ControlListener implements ControlPanel.Listener {
        @Override
        public void sendEvent(@NotNull TraceSession session, @NotNull String event, @NotNull String data) {
            protocol.sendEvent(session.getId(), event, data);
        }

        @Override
        public void cancelSession(@NotNull TraceSession session) {
            protocol.cancelSession(session.getId());
        }

        @Override
        public void pauseSession(@NotNull TraceSession session) {
            protocol.pauseSession(session.getId());
        }

        @Override
        public void resumeSession(@NotNull TraceSession session) {
            protocol.resumeSession(session.getId());
        }

        @Override
        public void stepSession(@NotNull TraceSession session) {
            protocol.stepSession(session.getId());
        }

        @Override
        public void evaluate(@NotNull TraceSession session, @NotNull String expression,
                             @NotNull Consumer<String> resultListener) {
            protocol.evaluate(session.getId(), expression, resultListener);
        }
    }

    private final class ServerListener implements ServerPanel.Listener {
        @Override
        public void upload(@NotNull String packageName, @NotNull PackageFiles files,
                           @NotNull Consumer<List<String>> resultListener) {
            getProtocol().upload(packageName, files, resultListener);
        }

        @Override
        public void startPackage(@NotNull String name, @NotNull String packageName, @NotNull String data) {
            getProtocol().startPackage(name, packageName, data);
        }

        @Override
        public void stopRun(@NotNull FsmRun run) {
            getProtocol().stopRun(run);
        }

        @Override
        public void restartRun(@NotNull FsmRun run) {
            getProtocol().restartRun(run);
        }

        @Override
        public @NotNull List<FsmRun> getActiveRuns(@NotNull String packageName) {
            return store.getActiveRuns(packageName);
        }

        @Override
        public void updatePackages() {
            getProtocol().requestPackages();
        }

        @Override
        public void showError(@NotNull String message) {
            controlPanel.showError(message);
        }

        private @NotNull TraceProtocol getProtocol() {
            if (protocol == null) {
                // Possible while a dialog is open.
                throw new IllegalStateException("Not connected");
            }
            return protocol;
        }
    }

    private final class ProtocolListener implements TraceProtocol.Listener {
        @Override
        public void commandFailed(@NotNull String message) {
            controlPanel.showError(message);
        }

        @Override
        public void packagesChanged(@NotNull List<PackageInfo> packages) {
            serverPanel.setPackages(packages);
        }

        @Override
        public void runStarted(int sessionId) {
            sessionTree.selectSession(sessionId);
        }

        @Override
        public void packageUploaded(@NotNull String packageName, int version, @NotNull PackageFiles.Snapshot snapshot) {
            files.addUpload(packageName, version, snapshot);
        }
    }

    private class ConnectionListener implements Connection.Listener {
        @Override
        public void messageReceived(@NotNull String message) {
            try {
                waitForServer = false;
                protocol.handle(message);
                // The model can't be requested before the sessions are known.
                if (sessionTree.getSelected() != null) {
                    protocol.requestModel(sessionTree.getSelected().getId());
                }
                setStatus(Color.GREEN, "Connected to " + protocol.getProgram());
                if (readyListener != null && protocol.isReady()) {
                    Runnable listener = readyListener;
                    readyListener = null;
                    listener.run();
                }
                if (waitingStart != null && !store.hasUnknownRuns()) {
                    Runnable starter = waitingStart;
                    waitingStart = null;
                    starter.run();
                }
            } catch (TraceProtocol.ProtocolException | RuntimeException e) {
                connection.close();
                setDisconnected("Disconnected: " + e.getMessage());
            }
        }

        @Override
        public void connectionClosed(@NotNull String reason) {
            setDisconnected("Disconnected: " + reason);
            if (waitForServer) {
                setConnected(true);
                setStatus(Color.ORANGE, "Waiting for " + address.getText());
                retryTimer.start();
            }
        }
    }

    private final class BrowserListener extends ConnectionListener implements BrowserConnection.Listener {

        private String waitingMessage = "";

        @Override
        public void waitingForPage(@NotNull String pageAddress) {
            waitingMessage = "Waiting for a web page to connect to " + pageAddress;
            setStatus(Color.ORANGE, waitingMessage);
        }

        @Override
        public void waitingFailed(@NotNull String reason) {
            setDisconnected(reason);
        }

        /**
         * The page was possibly only loaded again, so wait for the next one.
         */
        @Override
        public void connectionClosed(@NotNull String reason) {
            protocol.connectionClosed();
            serverPanel.disconnected();
            createProtocol("");
            setStatus(Color.ORANGE, reason + ". " + waitingMessage);
        }
    }

    private final class StoreListener implements SessionStore.Listener {
        @Override
        public void sessionsReplaced() {
            sessionTree.setSessions(store.getSessions());
            showSelected();
        }

        @Override
        public void sessionAdded(@NotNull TraceSession session) {
            sessionTree.addSession(session);
        }

        @Override
        public void sessionRemoved(@NotNull TraceSession session) {
            sessionTree.removeSession(session);
        }

        @Override
        public void sessionsChanged(@NotNull Collection<TraceSession> sessions) {
            sessionTree.repaint();
            TraceSession selected = sessionTree.getSelected();
            // The run of the selected session also depends on the other sessions of this run.
            if (selected != null && (sessions.contains(selected) || selected.getRun() != null)) {
                showSelected();
            }
        }
    }

    /**
     * Starts the UI. If an address is specified as argument, it is connected at once.
     */
    public static void main(String @NotNull [] args) {
        SwingUtilities.invokeLater(() -> {
            FlatRobotoFont.installLazy();
            if (SystemInfo.isLinux) {
                JFrame.setDefaultLookAndFeelDecorated(true);
                JDialog.setDefaultLookAndFeelDecorated(true);
            }
            FlatDarkLaf.setup();

            JFrame frame = new JFrame("FSM Trace Client");
            AppIcon.set(frame, "fsm-trace-client");
            TraceClient panel = new TraceClient();
            frame.setContentPane(panel);
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.pack();
            // All controls have to be visible.
            frame.setMinimumSize(frame.getMinimumSize());
            frame.setLocationByPlatform(true);
            frame.setVisible(true);
            if (args.length > 0) {
                panel.connect(args[0]);
            }
        });
    }
}
