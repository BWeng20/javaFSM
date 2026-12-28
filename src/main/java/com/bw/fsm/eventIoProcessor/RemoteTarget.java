package com.bw.fsm.eventIoProcessor;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Receiver of an event inside a program, either a name or exactly one session.
 *
 * @param name    Name of a package or a name that was set by the program. Null if a session is addressed.
 * @param program Random identification of the program that contains the session. Null if a name is addressed.
 * @param session Only used with a program.
 */
public record RemoteTarget(@Nullable String name, @Nullable String program, long session) {

    /**
     * Start of the path of all addresses that belong to exactly one session.
     */
    private static final String SESSION_PATH = "_scxml/";
    private static final Pattern SESSION_PATTERN = Pattern.compile(SESSION_PATH + "([^/]+)/(\\d{1,18})");

    public static @NotNull RemoteTarget of_session(@NotNull String program, long session) {
        return new RemoteTarget(null, program, session);
    }

    /**
     * Converts the decoded path of an address, without the first "/".
     */
    public static @NotNull RemoteTarget parse(@NotNull String path) throws IllegalArgumentException {
        if (path.isEmpty())
            throw new IllegalArgumentException("The address contains no session or package");
        if (!path.startsWith(SESSION_PATH))
            return new RemoteTarget(path, null, 0);
        final Matcher matcher = SESSION_PATTERN.matcher(path);
        if (!matcher.matches())
            throw new IllegalArgumentException(String.format("Illegal session address '%s'", path));
        return of_session(matcher.group(1), Long.parseLong(matcher.group(2)));
    }

    @Override
    public String toString() {
        return name != null ? name : SESSION_PATH + program + "/" + session;
    }
}
