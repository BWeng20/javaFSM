package com.bw.fsm.ui;

import com.bw.fsm.editor.document.DocumentException;
import com.bw.fsm.editor.document.ScxmlDocument;
import com.bw.fsm.editor.document.TextSource;
import com.bw.fsm.ui.client.PackageFiles;
import com.bw.fsm.ui.sessions.FsmRun;
import com.bw.fsm.ui.sessions.TraceSession;

import com.fasterxml.jackson.databind.JsonNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.IntFunction;

/**
 * Finds the SCXML documents of the sessions. They are not part of the trace protocol, so only the files that were
 * uploaded by this client and the ones of a server on the same computer are known.
 */
final class SessionFiles {

    private record PackageVersion(@NotNull String name, int version) {
    }

    /**
     * @param file   The file with the FSM.
     * @param source The versions of the files that are used by the server.
     */
    private record Source(@NotNull Path file, @NotNull TextSource source) {
    }

    /**
     * @param model    The model of the session.
     * @param run      The run of the session, its package is possibly known later.
     * @param document The result or null if there is none.
     */
    private record Attempt(@NotNull JsonNode model, @Nullable FsmRun run, @Nullable SessionDocument document) {
    }

    private final IntFunction<TraceSession> sessions;
    private final Map<PackageVersion, Source> uploads = new HashMap<>();
    /**
     * The files can be changed while the FSM is running, so they are read only once.
     */
    private final Map<TraceSession, Attempt> attempts = new WeakHashMap<>();
    private List<Path> includePaths = List.of();
    private boolean isLocalServer;

    /**
     * @param sessions Gets a session by id or null.
     */
    SessionFiles(@NotNull IntFunction<TraceSession> sessions) {
        this.sessions = sessions;
    }

    /**
     * Has to be called for each new connection.
     *
     * @param isLocal True if the files of the server can be read.
     */
    void setServer(boolean isLocal) {
        isLocalServer = isLocal;
        uploads.clear();
    }

    void setIncludePaths(@NotNull List<Path> newPaths) {
        includePaths = List.copyOf(newPaths);
    }

    void addUpload(@NotNull String packageName, int version, @NotNull PackageFiles.Snapshot files) {
        TextSource source = path -> {
            String text = files.contents().get(path.toString());
            // Files of the include paths are not uploaded.
            return text == null ? TextSource.FILES.read(path) : removeByteOrderMark(text);
        };
        uploads.put(new PackageVersion(packageName, version), new Source(files.main(), source));
    }

    private static @NotNull String removeByteOrderMark(@NotNull String text) {
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    /**
     * Gets the document of a session.
     *
     * @return null if it is not known.
     */
    @Nullable SessionDocument getDocument(@NotNull TraceSession session) {
        JsonNode model = session.getModel();
        if (model == null) {
            return null;
        }
        Attempt attempt = attempts.get(session);
        if (attempt == null || attempt.document() == null
                && (attempt.model() != model || !Objects.equals(attempt.run(), session.getRun()))) {
            attempt = new Attempt(model, session.getRun(), read(session, model));
            attempts.put(session, attempt);
        }
        return attempt.document();
    }

    private @Nullable SessionDocument read(@NotNull TraceSession session, @NotNull JsonNode model) {
        Source source = getSource(session);
        if (source == null) {
            return null;
        }
        try {
            String text = source.source().read(source.file());
            return text == null ? null : SessionDocument.create(
                    ScxmlDocument.open(text, source.file(), includePaths, source.source()), model);
        } catch (IOException | DocumentException e) {
            // The server has possibly used another version.
            return null;
        }
    }

    private @Nullable Source getSource(@NotNull TraceSession session) {
        String file = session.getFile();
        try {
            if (session.getParentId() != null) {
                TraceSession parent = sessions.apply(session.getParentId());
                Source source = parent == null || file.isEmpty() ? null : getSource(parent);
                return source == null ? null
                        : new Source(source.file().resolveSibling(toRelative(file)).normalize(), source.source());
            }
            FsmRun run = session.getRun();
            Source upload = run == null || !run.isKnown() ? null
                    : uploads.get(new PackageVersion(run.packageName(), run.version()));
            if (upload != null) {
                return upload;
            }
            Path path = Path.of(file);
            return isLocalServer && path.isAbsolute() ? new Source(path.normalize(), TextSource.FILES) : null;
        } catch (InvalidPathException e) {
            // For example a web address
            return null;
        }
    }

    /**
     * The runtimes search files relative to the invoking one first, also with a leading slash.
     */
    private static @NotNull String toRelative(@NotNull String file) {
        return file.replaceFirst("^file:", "").replaceFirst("^[/\\\\]+", "");
    }
}
