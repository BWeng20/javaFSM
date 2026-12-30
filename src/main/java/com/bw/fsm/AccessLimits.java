package com.bw.fsm;

import com.bw.fsm.eventIoProcessor.RemoteAddress;
import com.bw.fsm.eventIoProcessor.RemoteServer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Limits which files, web addresses and other programs can be used by FSMs. Files of the own {@link FsmPackage} and of
 * the {@link IncludePaths} are always allowed.<br>
 * CPU time, memory and custom actions are not limited.
 */
public final class AccessLimits {

    /**
     * Value of the options to allow everything.
     */
    private static final String ALL = "all";

    /**
     * Option for the folders uploaded FSMs can use, separated like other paths of the system.
     */
    public static final Arguments.Option FOLDERS_ARGUMENT = new Arguments.Option("access:folders").withValue();

    /**
     * Option for the web addresses uploaded FSMs can load from, separated by commas or spaces.
     */
    public static final Arguments.Option WEB_ARGUMENT = new Arguments.Option("access:web").withValue();

    /**
     * Option for the programs on other computers uploaded FSMs can send events to, separated by commas or spaces.
     */
    public static final Arguments.Option EVENTS_ARGUMENT = new Arguments.Option("access:events").withValue();

    /**
     * Everything is allowed.
     */
    public static final AccessLimits UNLIMITED = new AccessLimits(null, null, null);

    /**
     * Only the own package, the include paths and events to programs on the same computer are allowed.
     */
    public static final AccessLimits STRICT = new AccessLimits(List.of(), List.of(), List.of());

    private static final int MAX_REDIRECTS = 5;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 30_000;

    /**
     * Hosts of the same computer. Other notations are treated like other computers.
     */
    private static final Pattern LOCAL_SERVER = Pattern.compile("(localhost|127(\\.\\d{1,3}){3}|\\[::1]):\\d+");

    /**
     * Encoded characters that a server could use to leave a folder.
     */
    private static final Pattern ENCODED_PATH = Pattern.compile("%(2e|2f|5c)", Pattern.CASE_INSENSITIVE);

    /**
     * All addresses that start with the path are allowed.
     */
    private record WebAddress(@NotNull String scheme, @NotNull String host, int port, @NotNull String path) {

        static @NotNull WebAddress of(@NotNull URI uri) throws IllegalArgumentException {
            final String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https"))
                throw new IllegalArgumentException("'http://' or 'https://' is expected");
            if (uri.getHost() == null || uri.getRawUserInfo() != null)
                throw new IllegalArgumentException("wrong host");
            final int port = uri.getPort() >= 0 ? uri.getPort() : scheme.equals("http") ? 80 : 443;
            final String path = uri.getRawPath();
            return new WebAddress(scheme, uri.getHost().toLowerCase(Locale.ROOT), port,
                    path == null || path.isEmpty() ? "/" : path);
        }

        boolean contains(@NotNull WebAddress other) {
            if (!scheme.equals(other.scheme) || !host.equals(other.host) || port != other.port)
                return false;
            if (path.equals("/"))
                return true;
            if (other.path.contains("/../") || other.path.endsWith("/..") || ENCODED_PATH.matcher(other.path).find())
                return false;
            return other.path.equals(path) || other.path.startsWith(path.endsWith("/") ? path : path + "/");
        }
    }

    /**
     * All are allowed if null.
     */
    private final @Nullable List<Path> folders;
    private final @Nullable List<WebAddress> web;
    private final @Nullable List<RemoteServer> events;

    /**
     * @param folders Allowed folders with all sub-folders. Null allows all.
     * @param web     Allowed web addresses, e.g. "https://example.com/scripts/". All addresses that start with it are
     *                allowed. Null allows all.
     * @param events  Programs on other computers that can receive events, e.g. "ws://example.com:5600". Programs on the
     *                same computer are always allowed. Null allows all.
     * @throws IllegalArgumentException If an address is not valid.
     */
    public AccessLimits(@Nullable Collection<Path> folders, @Nullable Collection<String> web,
                        @Nullable Collection<String> events) throws IllegalArgumentException {
        this.folders = folders == null ? null : List.copyOf(folders);
        this.web = web == null ? null : web.stream().map(AccessLimits::parse_web).toList();
        this.events = events == null ? null : events.stream().map(AccessLimits::parse_server).toList();
    }

    /**
     * Reads the limits for uploaded FSMs from the arguments of the program. Without them, the limits are strict.
     *
     * @throws IllegalArgumentException If a value is not valid.
     */
    public static @NotNull AccessLimits from_arguments(@NotNull Map<String, String> options)
            throws IllegalArgumentException {
        final String folders = options.getOrDefault(FOLDERS_ARGUMENT.name, "");
        return new AccessLimits(folders.equals(ALL) ? null : folders.isBlank() ? List.of() : IOTool.splitPaths(folders),
                split(options.get(WEB_ARGUMENT.name)), split(options.get(EVENTS_ARGUMENT.name)));
    }

    private static @Nullable List<String> split(@Nullable String addresses) {
        if (addresses == null)
            return List.of();
        return addresses.trim().equals(ALL) ? null
                : Arrays.stream(addresses.split("[,\\s]+")).filter(address -> !address.isEmpty()).toList();
    }

    private static @NotNull WebAddress parse_web(@NotNull String address) {
        try {
            return WebAddress.of(new URI(address).normalize());
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw new IllegalArgumentException(String.format("Illegal web address '%s': %s", address, e.getMessage()), e);
        }
    }

    private static @NotNull RemoteServer parse_server(@NotNull String address) {
        // Addresses always contain the name of a session.
        try {
            final RemoteServer server = RemoteAddress.parse(address.replaceFirst("/+$", "") + "/x").server();
            if (server != null && !server.is_unix())
                return server;
        } catch (IllegalArgumentException e) {
            // Reported below
        }
        throw new IllegalArgumentException(String.format("Illegal address '%s', 'ws://<host>:<port>' is expected", address));
    }

    /**
     * True if only some files are allowed.
     */
    boolean has_file_limits() {
        return folders != null;
    }

    /**
     * Returns true if the file exists and is allowed. Files outside the allowed folders are not touched, as this could
     * already contact some other computer.
     */
    boolean is_usable(@NotNull Path file, @NotNull Collection<Path> include_paths) {
        if (folders == null)
            return Files.exists(file);
        final List<Path> allowed = Stream.concat(folders.stream(), include_paths.stream()).toList();
        final Path absolute = file.toAbsolutePath().normalize();
        if (allowed.stream().noneMatch(folder -> absolute.startsWith(folder.toAbsolutePath().normalize())))
            return false;
        // Links must not lead to other files.
        final Path real = get_real_path(file);
        return real != null && allowed.stream().map(AccessLimits::get_real_path)
                .anyMatch(folder -> folder != null && real.startsWith(folder));
    }

    /**
     * Resolves all links. Returns null if there is no such file.
     */
    private static @Nullable Path get_real_path(@NotNull Path path) {
        try {
            return path.toRealPath();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * Opens a web address. Each redirection is checked too.
     *
     * @throws IOException If it can't be read or if it is not allowed.
     */
    @NotNull InputStream open(@NotNull String address) throws IOException {
        if (web == null)
            return new BufferedInputStream(to_url(address).openStream());
        URI uri = check_web(address);
        for (int i = 0; i <= MAX_REDIRECTS; ++i) {
            final HttpURLConnection connection = (HttpURLConnection) uri.toURL().openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            final int status = connection.getResponseCode();
            final String location = connection.getHeaderField("Location");
            if (status < 300 || status >= 400 || location == null)
                return new BufferedInputStream(connection.getInputStream());
            connection.disconnect();
            try {
                uri = check_web(uri.resolve(location).toString());
            } catch (IllegalArgumentException e) {
                throw new IOException(String.format("'%s' leads to the illegal address '%s'", address, location), e);
            }
        }
        throw new IOException(String.format("'%s' has too many redirections", address));
    }

    private static @NotNull URL to_url(@NotNull String address) throws IOException {
        try {
            return new URI(address).toURL();
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw new IOException(String.format("'%s' is not a valid address", address), e);
        }
    }

    private @NotNull URI check_web(@NotNull String address) throws IOException {
        try {
            final URI uri = new URI(address).normalize();
            final WebAddress requested = WebAddress.of(uri);
            if (web == null || web.stream().anyMatch(allowed -> allowed.contains(requested)))
                return uri;
        } catch (URISyntaxException | IllegalArgumentException e) {
            // Other schemes are not allowed too, e.g. "jar:" can contain a local file.
        }
        throw new IOException(String.format("'%s' is not allowed, see option '-%s'", address, WEB_ARGUMENT.name));
    }

    /**
     * Checks if a new connection to another program is allowed.
     *
     * @throws IOException If it is not allowed.
     */
    public void check_event_target(@NotNull RemoteServer server) throws IOException {
        if (events == null || events.contains(server))
            return;
        if (server.is_unix() ? is_local_path(server.name()) : LOCAL_SERVER.matcher(server.name()).matches())
            return;
        throw new IOException(String.format("Events to '%s' are not allowed, see option '-%s'", server, EVENTS_ARGUMENT.name));
    }

    /**
     * False for a network path of Windows.
     */
    private static boolean is_local_path(@NotNull String path) {
        try {
            final Path root = Path.of(path).getRoot();
            return root != null && !root.toString().startsWith("\\\\");
        } catch (InvalidPathException e) {
            return false;
        }
    }
}
