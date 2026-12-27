package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.tracer.TraceMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps FSM packages in memory and starts them as often as needed.<br>
 * Each start creates a "run": the started session with all sessions that are invoked by it, directly or indirectly.
 * Runs can't send events to each other, except by other I/O processors.<br>
 * All runs use the same I/O processors and custom actions.
 */
// TODO: Global restrictions, e.g. which files and web addresses can be used by FSMs.
public final class FsmServer {

    /**
     * Maximal time until a run has to be ended before it's started again.
     */
    private static final long STOP_TIMEOUT_MS = 5000;

    /**
     * Number of ended runs that are still listed.
     */
    private static final int MAX_ENDED_RUNS = 100;

    private static final AtomicInteger RUN_ID_COUNTER = new AtomicInteger(1);

    public enum RunPhase {
        running,
        /**
         * The sessions are cancelled, but some of them are still active.
         */
        stopping,
        ended
    }

    /**
     * The newest version of a package.
     */
    public record PackageInfo(String name, int version) {
    }

    /**
     * @param run            Number of the run.
     * @param package_name   Name of the package
     * @param version        Version of the package
     * @param session        The session that was started, all others are invoked by it.
     */
    public record RunInfo(int run, String package_name, int version, int session, RunPhase phase) {
    }

    private record RunEntry(Run run, String package_name, int version, int session) {
    }

    /**
     * Content of a version: a package or the address of a document that is read with each start.
     */
    private record Source(@Nullable FsmPackage content, @Nullable String uri) {
    }

    /**
     * A package that was read and can be started.
     */
    private record Prepared(String package_name, int version, Fsm fsm) {
    }

    private final FsmExecutor executor;
    private final ActionWrapper actions;
    private final TraceMode trace;

    /**
     * All versions of the packages by name. The first version is 1.
     */
    private final Map<String, List<Source>> packages = new TreeMap<>();
    private final TreeMap<Integer, RunEntry> runs = new TreeMap<>();

    /**
     * Number of runs that are currently stopped to start them again.
     */
    private int restarts = 0;

    public FsmServer(@NotNull FsmExecutor executor, @NotNull ActionWrapper actions, @NotNull TraceMode trace) {
        this.executor = executor;
        this.actions = actions;
        this.trace = trace;
    }

    /**
     * Checks a package and adds it as new version. Nothing is started.<br>
     * Older versions are kept, as they are possibly still used.
     *
     * @return The version.
     */
    public int upload(String name, FsmPackage fsm_package) throws RequestException {
        final List<String> errors = new ArrayList<>();
        if (name.isEmpty())
            errors.add("The package needs a name");
        else
            check(SourceFile.main_of(fsm_package), new HashSet<>(), errors);
        if (!errors.isEmpty())
            throw new RequestException(String.format("Package '%s' was rejected", name), errors);
        synchronized (this) {
            final List<Source> versions = packages.computeIfAbsent(name, n -> new ArrayList<>());
            versions.add(new Source(fsm_package, null));
            return versions.size();
        }
    }

    /**
     * Adds a local file or a document from the web, the name of the package is the same as the uri.
     * It's read each time it is started, so modifications are considered.
     */
    public synchronized void add_document(String uri) {
        packages.computeIfAbsent(uri, u -> new ArrayList<>(List.of(new Source(null, u))));
    }

    /**
     * Checks an FSM and all FSMs that are invoked by a fixed "src". Calculated paths and documents from the web are
     * only known if the FSM is running.
     */
    private void check(SourceFile file, Set<String> checked, List<String> errors) {
        if (!checked.add(file.unique_name()))
            return;
        final Fsm fsm;
        try {
            fsm = executor.create_reader().parse_from_source_file(file);
        } catch (IOException | RuntimeException e) {
            errors.add(String.format("%s: %s", file, get_message(e)));
            return;
        }
        fsm.statesNames.values().stream().sorted(Fsm.state_document_order).forEach(state -> {
            for (Invoke invoke : state.invoke.data) {
                if (invoke.src == null || invoke.src.is_empty())
                    continue;
                try {
                    final SourceFile child = executor.create_reader().find_file(invoke.src.toString(), file);
                    if (child == null)
                        continue;
                    if (!child.is_binary())
                        check(child, checked, errors);
                    else if (child.get_path() == null)
                        errors.add(String.format("%s: Packages can't contain binary FSMs", child));
                } catch (IOException e) {
                    errors.add(String.format("%s: State '%s': %s", file, state.name, get_message(e)));
                }
            }
        });
    }

    private static String get_message(Exception e) {
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    /**
     * All packages.
     */
    public synchronized List<PackageInfo> get_packages() {
        return packages.entrySet().stream().map(p -> new PackageInfo(p.getKey(), p.getValue().size())).toList();
    }

    /**
     * All active runs and the last ended ones.
     */
    public synchronized List<RunInfo> get_runs() {
        return runs.values().stream().map(this::get_info).toList();
    }

    private RunInfo get_info(RunEntry entry) {
        final RunPhase phase = !executor.is_active(entry.run) ? RunPhase.ended
                : entry.run.stopped ? RunPhase.stopping : RunPhase.running;
        return new RunInfo(entry.run.id, entry.package_name, entry.version, entry.session, phase);
    }

    /**
     * Starts a package.
     *
     * @param version The newest one is used if null.
     * @param data    Initial values for the top-level data of the FSM.
     */
    public RunInfo start(String package_name, @Nullable Integer version, List<ParamPair> data) throws RequestException {
        return launch(prepare(package_name, version), data);
    }

    private Prepared prepare(String name, @Nullable Integer version) throws RequestException {
        final int used_version;
        final Source source;
        synchronized (this) {
            final List<Source> versions = packages.get(name);
            if (versions == null)
                throw new RequestException(String.format("Unknown package '%s'", name));
            used_version = version == null ? versions.size() : version;
            if (used_version < 1 || used_version > versions.size())
                throw new RequestException(String.format("Unknown version %d of package '%s'", used_version, name));
            source = versions.get(used_version - 1);
        }
        try {
            final Fsm fsm;
            if (source.content == null) {
                fsm = executor.load(source.uri, null);
            } else {
                fsm = executor.create_reader().parse_from_source_file(SourceFile.main_of(source.content));
                fsm.file = source.content.get_main();
            }
            return new Prepared(name, used_version, fsm);
        } catch (IOException | RuntimeException e) {
            throw new RequestException(String.format("Can't read '%s': %s", name, get_message(e)));
        }
    }

    private RunInfo launch(Prepared prepared, List<ParamPair> data) {
        final Run run = new Run(RUN_ID_COUNTER.getAndIncrement());
        final ScxmlSession session = prepared.fsm.start_fsm_with_data(
                actions, new FsmExecutor(executor, run), data, trace);
        final RunEntry entry = new RunEntry(run, prepared.package_name, prepared.version, session.session_id);
        synchronized (this) {
            runs.put(run.id, entry);
            if (runs.size() > MAX_ENDED_RUNS) {
                final List<Integer> ended = runs.values().stream()
                        .filter(e -> !executor.is_active(e.run)).map(e -> e.run.id).toList();
                for (int i = 0; i < ended.size() - MAX_ENDED_RUNS; ++i)
                    runs.remove(ended.get(i));
            }
            return get_info(entry);
        }
    }

    private synchronized RunEntry get_entry(int run) throws RequestException {
        final RunEntry entry = runs.get(run);
        if (entry == null)
            throw new RequestException(String.format("Unknown run %d", run));
        return entry;
    }

    /**
     * Cancels all sessions of a run. Doesn't wait until they are ended.
     */
    public void stop(int run) throws RequestException {
        if (!executor.stop_run(get_entry(run).run))
            throw new RequestException(String.format("Run %d is not running", run));
    }

    /**
     * Stops a run and starts another version of the same package with fresh data.<br>
     * Waits until the old run is ended. If the new version can't be started, the old run continues.
     *
     * @param version The newest one is used if null.
     */
    public RunInfo restart(int run, @Nullable Integer version, List<ParamPair> data) throws RequestException {
        final RunEntry entry = get_entry(run);
        final Prepared prepared = prepare(entry.package_name, version);
        synchronized (this) {
            ++restarts;
        }
        try {
            stop(run);
            if (!executor.wait_for_end(entry.run, STOP_TIMEOUT_MS))
                throw new RequestException(String.format(
                        "Run %d doesn't end, so nothing was started. Possibly a script is still executed", run));
            return launch(prepared, data);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RequestException("The restart was interrupted");
        } finally {
            synchronized (this) {
                --restarts;
            }
        }
    }

    /**
     * Waits until all runs are ended and none of them is started again.
     */
    public void wait_for_all() throws InterruptedException {
        while (true) {
            synchronized (this) {
                if (restarts == 0 && !executor.has_sessions())
                    return;
            }
            Thread.sleep(20);
        }
    }
}
