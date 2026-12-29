package com.bw.fsm;

import com.bw.fsm.actions.ActionWrapper;
import com.bw.fsm.tracer.TraceMode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * Keeps FSM packages in memory and starts them as often as needed.<br>
 * Each start creates a "run": the started session with all sessions that are invoked by it, directly or indirectly.
 * Runs can't send events to each other, except by other I/O processors and by the addresses of a
 * {@link com.bw.fsm.eventIoProcessor.RemoteEndpoint}.<br>
 * All runs use the same I/O processors and custom actions.<br>
 * Uploaded FSMs can only use what is allowed by the {@link AccessLimits}, the ones of
 * {@link #add_document(String)} can use everything.
 */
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

    private static final Pattern NAME_PATTERN = Pattern.compile("[\\p{L}\\p{N}_.-]+");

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
    public record PackageInfo(@NotNull String name, int version) {
    }

    /**
     * @param run            Number of the run.
     * @param name           The name if one was specified, see {@link #start(String, String, Integer, List)}.
     * @param package_name   Name of the package
     * @param version        Version of the package
     * @param session        The session that was started, all others are invoked by it.
     */
    public record RunInfo(int run, @Nullable String name, @NotNull String package_name, int version, int session,
                          @NotNull RunPhase phase) {
    }

    private record RunEntry(@NotNull Run run, @Nullable String name, @NotNull String package_name, int version,
                            int session) {
    }

    /**
     * Content of a version: a package or the address of a document that is read with each start.
     */
    private record Source(@Nullable FsmPackage content, @Nullable String uri) {
    }

    /**
     * A package that was read and can be started.
     *
     * @param default_name Used if the run gets no name.
     */
    private record Prepared(@NotNull String package_name, int version, @NotNull String default_name, @NotNull Fsm fsm,
                            @NotNull AccessLimits limits) {
    }

    private final FsmExecutor executor;
    private final ActionWrapper actions;
    private final TraceMode trace;
    private final AccessLimits upload_limits;

    /**
     * All versions of the packages by name. The first version is 1.
     */
    private final Map<String, List<Source>> packages = new TreeMap<>();
    private final TreeMap<Integer, RunEntry> runs = new TreeMap<>();

    /**
     * Number of runs that are currently stopped to start them again.
     */
    private int restarts = 0;

    /**
     * Creates a server with {@link AccessLimits#STRICT} for uploaded FSMs.
     */
    public FsmServer(@NotNull FsmExecutor executor, @NotNull ActionWrapper actions, @NotNull TraceMode trace) {
        this(executor, actions, trace, AccessLimits.STRICT);
    }

    /**
     * @param upload_limits What uploaded FSMs and all FSMs invoked by them can access.
     */
    public FsmServer(@NotNull FsmExecutor executor, @NotNull ActionWrapper actions, @NotNull TraceMode trace,
                     @NotNull AccessLimits upload_limits) {
        this.upload_limits = upload_limits;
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
    public int upload(@NotNull String name, @NotNull FsmPackage fsm_package) throws RequestException {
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
    public synchronized void add_document(@NotNull String uri) {
        packages.computeIfAbsent(uri, u -> new ArrayList<>(List.of(new Source(null, u))));
    }

    /**
     * Checks an FSM and all FSMs that are invoked by a fixed "src". Calculated paths and documents from the web are
     * only known if the FSM is running.
     */
    private void check(@NotNull SourceFile file, @NotNull Set<String> checked, @NotNull List<String> errors) {
        if (!checked.add(file.unique_name()))
            return;
        final Fsm fsm;
        try {
            fsm = executor.create_reader(upload_limits).parse_from_source_file(file);
        } catch (IOException | RuntimeException e) {
            errors.add(String.format("%s: %s", file, get_message(e)));
            return;
        }
        fsm.statesNames.values().stream().sorted(Fsm.state_document_order).forEach(state -> {
            for (Invoke invoke : state.invoke.data) {
                if (invoke.src == null || invoke.src.is_empty())
                    continue;
                try {
                    final SourceFile child = executor.create_reader(upload_limits)
                            .find_file(invoke.src.toString(), file);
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

    private static @NotNull String get_message(@NotNull Exception e) {
        return e.getMessage() == null ? e.toString() : e.getMessage();
    }

    /**
     * All packages.
     */
    public synchronized @NotNull List<PackageInfo> get_packages() {
        return packages.entrySet().stream().map(p -> new PackageInfo(p.getKey(), p.getValue().size())).toList();
    }

    /**
     * All active runs and the last ended ones.
     */
    public synchronized @NotNull List<RunInfo> get_runs() {
        return runs.values().stream().map(this::get_info).toList();
    }

    private @NotNull RunInfo get_info(@NotNull RunEntry entry) {
        final RunPhase phase = !executor.is_active(entry.run) ? RunPhase.ended
                : entry.run.stopped ? RunPhase.stopping : RunPhase.running;
        return new RunInfo(entry.run.id, entry.name, entry.package_name, entry.version, entry.session, phase);
    }

    /**
     * Starts a package.
     *
     * @param version The newest one is used if null.
     * @param data    Initial values for the top-level data of the FSM.
     */
    public @NotNull RunInfo start(@NotNull String package_name, @Nullable Integer version, @NotNull List<ParamPair> data)
            throws RequestException {
        return start(null, package_name, version, data);
    }

    /**
     * Starts a package with a name, so the same package can be used several times.
     *
     * @param name    Must not be used by another active run. If null, the name of the package or of the file is used,
     *                this one needs not to be unique.
     * @param version The newest one is used if null.
     * @param data    Initial values for the top-level data of the FSM.
     */
    public @NotNull RunInfo start(@Nullable String name, @NotNull String package_name, @Nullable Integer version,
                                  @NotNull List<ParamPair> data)
            throws RequestException {
        if (name != null && !is_legal_name(name))
            throw new RequestException(String.format(
                    "Illegal name '%s', only letters, digits, '_', '-' and '.' are possible", name));
        return launch(prepare(package_name, version), name, data);
    }

    private static boolean is_legal_name(@NotNull String name) {
        return NAME_PATTERN.matcher(name).matches();
    }

    /**
     * Splits an argument like "bernd=light.scxml" into the name of the run and the file.
     *
     * @return The name and the file. The name is null if there is none, also if there is a file with exactly this name.
     */
    public static @NotNull Map.Entry<@Nullable String, String> split_name(@NotNull String argument) {
        final int end = argument.indexOf('=');
        if (end > 0 && end < argument.length() - 1 && is_legal_name(argument.substring(0, end))
                && !new File(argument).exists())
            return new AbstractMap.SimpleImmutableEntry<>(argument.substring(0, end), argument.substring(end + 1));
        return new AbstractMap.SimpleImmutableEntry<>(null, argument);
    }

    /**
     * Gets the file name without the extension.
     */
    static @NotNull String get_name_of_file(@NotNull String uri) {
        final String path = uri.split("[?#]", 2)[0];
        final String file = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1);
        final int end = file.lastIndexOf('.');
        return end > 0 ? file.substring(0, end) : file;
    }

    private @NotNull Prepared prepare(@NotNull String name, @Nullable Integer version) throws RequestException {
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
                fsm = executor.create_reader(upload_limits).parse_from_source_file(SourceFile.main_of(source.content));
                fsm.file = source.content.get_main();
            }
            return source.content == null
                    ? new Prepared(name, used_version, get_name_of_file(name), fsm, AccessLimits.UNLIMITED)
                    : new Prepared(name, used_version, name, fsm, upload_limits);
        } catch (IOException | RuntimeException e) {
            throw new RequestException(String.format("Can't read '%s': %s", name, get_message(e)));
        }
    }

    private synchronized @NotNull RunInfo launch(@NotNull Prepared prepared, @Nullable String name,
                                                 @NotNull List<ParamPair> data)
            throws RequestException {
        if (name != null && executor.is_name_used(name))
            throw new RequestException(String.format("The name '%s' is already used", name));
        final Run run = new Run(RUN_ID_COUNTER.getAndIncrement());
        final ScxmlSession session = prepared.fsm.start_fsm_with_data(
                actions, new FsmExecutor(executor, run, prepared.limits), data, trace);
        executor.set_session_name(session.session_id, name == null ? prepared.default_name : name);
        final RunEntry entry = new RunEntry(run, name, prepared.package_name, prepared.version, session.session_id);
        runs.put(run.id, entry);
        if (runs.size() > MAX_ENDED_RUNS) {
            final List<Integer> ended = runs.values().stream()
                    .filter(e -> !executor.is_active(e.run)).map(e -> e.run.id).toList();
            for (int i = 0; i < ended.size() - MAX_ENDED_RUNS; ++i)
                runs.remove(ended.get(i));
        }
        return get_info(entry);
    }

    private synchronized @NotNull RunEntry get_entry(int run) throws RequestException {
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
     * Stops a run and starts another version of the same package with the same name and fresh data.<br>
     * Waits until the old run is ended. If the new version can't be started, the old run continues.
     *
     * @param version The newest one is used if null.
     */
    public @NotNull RunInfo restart(int run, @Nullable Integer version, @NotNull List<ParamPair> data)
            throws RequestException {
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
            return launch(prepared, entry.name, data);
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
