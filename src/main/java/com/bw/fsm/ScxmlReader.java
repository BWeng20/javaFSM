package com.bw.fsm;

import com.bw.fsm.datamodel.SourceCode;
import com.bw.fsm.executableContent.*;
import com.bw.fsm.executableContent.Log;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import javax.xml.stream.*;
import javax.xml.stream.events.EntityDeclaration;
import java.io.*;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Reads SCXML files via SAX parser and produces an FSM model.<br>
 */
@SuppressWarnings("unused")
public class ScxmlReader {

    public static final String TAG_SCXML = "scxml";
    public static final String ATTR_NAME = "name";
    public static final String ATTR_BINDING = "binding";
    public static final String ATTR_DATAMODEL = "datamodel";
    public static final String TAG_DATAMODEL = "datamodel";
    public static final String TAG_DATA = "data";
    public static final String TAG_VERSION = "version";
    public static final String TAG_INITIAL = "initial";
    public static final String ATTR_ID = "id";
    public static final String TAG_STATE = "state";
    public static final String ATTR_INITIAL = "initial";
    public static final String TAG_HISTORY = "history";
    public static final String TAG_PARALLEL = "parallel";
    public static final String TAG_FINAL = "final";
    public static final String TAG_TRANSITION = "transition";
    public static final String ATTR_COND = "cond";
    public static final String TAG_EVENT = "event";
    public static final String TAG_TYPE = "type";
    public static final String TAG_ON_ENTRY = "onentry";
    public static final String TAG_ON_EXIT = "onexit";
    public static final String TAG_INVOKE = "invoke";
    public static final String ATTR_SRCEXPR = "srcexpr";
    public static final String ATTR_AUTOFORWARD = "autoforward";
    public static final String TAG_FINALIZE = "finalize";
    public static final String TAG_DONEDATA = "donedata";
    public static final String TAG_INCLUDE = "include";
    public static final String TAG_HREF = "href";
    public static final String ATTR_PARSE = "parse";
    public static final String ATTR_XPOINTER = "xpointer";
    public static final String TAG_RAISE = "raise";
    public static final String TAG_SEND = "send";
    public static final String ATTR_EVENT = "event";

    // Executable content
    public static final String ATTR_EVENTEXPR = "eventexpr";
    public static final String ATTR_TARGET = "target";
    public static final String ATTR_TARGETEXPR = "targetexpr";
    public static final String TARGET_INTERNAL = "_internal";
    public static final String ATTR_TYPE = "type";
    public static final String ATTR_TYPEEXPR = "typeexpr";
    public static final String ATTR_IDLOCATION = "idlocation";
    public static final String ATTR_DELAY = "delay";
    public static final String ATTR_DELAYEXPR = "delayexpr";
    public static final String ATTR_NAMELIST = "namelist";
    public static final String TAG_PARAM = "param";
    public static final String TAG_CONTENT = "content";
    public static final String TAG_LOG = "log";
    public static final String TAG_SCRIPT = "script";
    public static final String ATTR_SRC = "src";
    public static final String TAG_ASSIGN = "assign";
    public static final String ATTR_LOCATION = "location";
    public static final String TAG_IF = "if";
    public static final String TAG_FOR_EACH = "foreach";
    public static final String ATTR_ARRAY = "array";
    public static final String ATTR_ITEM = "item";
    public static final String ATTR_INDEX = "index";
    public static final String TAG_CANCEL = "cancel";
    public static final String ATTR_SENDIDEXPR = "sendidexpr";
    public static final String ATTR_SENDID = "sendid";
    public static final String TAG_ELSE = "else";
    public static final String TAG_ELSEIF = "elseif";
    public static final String ATTR_LABEL = "label";
    public static final String ATTR_EXPR = "expr";
    public static final String NS_XINCLUDE = "http://www.w3.org/2001/XInclude";
    public static final String NS_SCXML = "http://www.w3.org/2005/07/scxml";
    public static final AtomicInteger ID_COUNTER = new AtomicInteger(1);
    static final AtomicInteger DOC_ID_COUNTER = new AtomicInteger(1);
    static final AtomicInteger SOURCE_ID_COUNTER = new AtomicInteger(1);
    static final Pattern xml_declaration = Pattern.compile("^\\uFEFF?\\s*<\\?xml\\s.*?\\?>", Pattern.DOTALL);
    static final Pattern split_whitespace = Pattern.compile("\\s+");

    static XMLInputFactory factory = create_factory();

    IncludePaths includePaths = new IncludePaths();
    private AccessLimits access_limits = AccessLimits.UNLIMITED;

    /**
     * External entities could be used to read any file, so they are never loaded. The same applies to external DTDs.
     */
    private static @NotNull XMLInputFactory create_factory() {
        final XMLInputFactory factory = XMLInputFactory.newInstance();
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setXMLResolver((public_id, system_id, base_uri, namespace) -> InputStream.nullInputStream());
        return factory;
    }

    /**
     * Read and parse the FSM from an XML file
     */
    public @NotNull Fsm parse_from_xml_file(@NotNull Path path) throws IOException {
        return parse_from_source_file(SourceFile.local(path));
    }

    @NotNull Fsm parse_from_source_file(@NotNull SourceFile file) throws IOException {
        com.bw.fsm.Log.info("Reading " + file);
        final Fsm fsm;
        if (file.get_path() == null) {
            final String xml = file.read();
            fsm = parse(new StringReader(xml.startsWith("\uFEFF") ? xml.substring(1) : xml), file, false);
        } else {
            try (InputStream input = new BufferedInputStream(Files.newInputStream(file.get_path()))) {
                fsm = parse(input, file, false);
            }
        }
        if (fsm.name == null)
            fsm.name = file.toString();
        return fsm;
    }

    /**
     * Read and parse the FSM from a URL
     */
    public @NotNull Fsm parse_from_url(@NotNull URL url) throws IOException {
        return parse_from_url(url.toString());
    }

    /**
     * Read and parse the FSM from a URL or a path.
     */
    public @NotNull Fsm parse_from_url(@NotNull String uri) throws IOException {
        return parse_from_url_in_file(uri, null);
    }

    /**
     * Read and parse the FSM from a URL or a path. Relative paths start at the file that contains the URL.
     */
    private @NotNull Fsm parse_from_url_in_file(@NotNull String uri, @Nullable SourceFile containing_file)
            throws IOException {
        final long start = System.currentTimeMillis();
        final SourceFile file = find_file(uri, containing_file);
        final Fsm fsm;
        if (file != null) {
            fsm = parse_from_source_file(file);
        } else {
            try (InputStream input = access_limits.open(uri)) {
                fsm = parse(input, null, false);
            }
        }
        if (StaticOptions.debug_reader)
            com.bw.fsm.Log.debug("'%s' loaded in %dms", uri, System.currentTimeMillis() - start);
        return fsm;
    }

    /**
     * Read and parse the FSM of a new session.
     *
     * @param containing_file The file of the FSM that starts the session or null.
     */
    @NotNull Fsm parse_for_session(@NotNull String uri, @Nullable SourceFile containing_file) throws IOException {
        return parse_from_url_in_file(uri, containing_file);
    }

    /**
     * Finds the file of an FSM.
     *
     * @param containing_file The file that contains the URL or null.
     * @return null if it has to be loaded from the web.
     */
    @Nullable
    SourceFile find_file(@NotNull String uri, @Nullable SourceFile containing_file) throws IOException {
        try {
            // Paths can contain characters that are not legal in a URL.
            final Path path = Paths.get(uri);
            if ((containing_file == null || path.getRoot() != null)
                    && includePaths.is_usable(path, access_limits))
                return SourceFile.local(path);
        } catch (InvalidPathException e) {
            // Possibly a URL
        }
        final String path = get_local_path(uri);
        return path == null ? null : includePaths.resolve(path, containing_file, true, access_limits);
    }

    /**
     * True if the path starts with a drive letter, like "C:/test.scxml". It would be a valid URL
     * with the scheme "c".
     */
    static boolean has_drive_letter(@NotNull String path) {
        return path.length() >= 2 && path.charAt(1) == ':'
                && (path.charAt(0) >= 'a' && path.charAt(0) <= 'z' || path.charAt(0) >= 'A' && path.charAt(0) <= 'Z');
    }

    /**
     * Get the path from a path or a file-URL. Returns null for an address in the web.
     */
    static @Nullable String get_local_path(@NotNull String uri) {
        if (has_drive_letter(uri))
            return uri;
        try {
            final URI parsed = new URI(uri);
            if (parsed.getScheme() == null)
                return uri;
            if (!"file".equalsIgnoreCase(parsed.getScheme()))
                return null;
            return parsed.getPath() == null ? parsed.getSchemeSpecificPart() : parsed.getPath();
        } catch (URISyntaxException e) {
            if (StaticOptions.debug_reader)
                com.bw.fsm.Log.debug("%s is not a URI (%s). Try loading as relative path...", uri, e.getMessage());
            return uri;
        }
    }

    /**
     * Reads the FSM from an XML String
     */
    public @NotNull Fsm parse_from_xml(@NotNull String xml) throws IOException {
        return parse_content(xml, null);
    }

    /**
     * Reads the FSM from an XML String that is part of some file.
     */
    @NotNull Fsm parse_content(@NotNull String xml, @Nullable SourceFile containing_file) throws IOException {
        return parse(new StringReader(xml), containing_file, true);
    }

    /**
     * Reads the FSM from a stream.
     *
     * @param workingDir Folder for relative paths or null.
     */
    public @NotNull Fsm parse(@Nullable Path workingDir, @NotNull InputStream input) throws IOException {
        final StatefulReader statefulReader = new StatefulReader();
        statefulReader.include_paths.add(workingDir);
        return parse(statefulReader, input, true);
    }

    private @NotNull Fsm parse(@NotNull Object input, @Nullable SourceFile file, boolean search_working_directory)
            throws IOException {
        final StatefulReader statefulReader = new StatefulReader();
        statefulReader.file = file;
        return parse(statefulReader, input, search_working_directory);
    }

    /**
     * @param input InputStream or Reader.
     */
    private @NotNull Fsm parse(@NotNull StatefulReader statefulReader, @NotNull Object input,
                               boolean search_working_directory) throws IOException {
        statefulReader.include_paths.add(this.includePaths);
        statefulReader.access_limits = this.access_limits;
        statefulReader.search_working_directory = search_working_directory;
        try {
            statefulReader.process(input instanceof InputStream stream
                    ? factory.createXMLStreamReader(stream)
                    : factory.createXMLStreamReader((Reader) input), 0);
        } catch (XMLStreamException xs) {
            throw new IOException(xs.getMessage(), xs);
        } catch (InternalError e) {
            // Thrown by Log.panic if the document is illegal.
            throw new IOException(e.getMessage(), e);
        }
        final Fsm fsm = statefulReader.fsm;
        if (fsm.pseudo_root == null)
            throw new IOException(String.format("Missing <%s> element", TAG_SCXML));
        // All states are declared now, also the ones of included files.
        final String unknown_states = fsm.check_state_references();
        if (unknown_states != null)
            throw new IOException(unknown_states);
        fsm.source_file = statefulReader.file;
        return fsm;
    }

    protected static class ReaderStackItem {
        State current_state;
        Transition current_transition;
        String current_tag;

        ReaderStackItem() {
            current_tag = "";
        }

        ReaderStackItem(@NotNull ReaderStackItem o) {
            current_state = o.current_state;
            current_transition = o.current_transition;
            current_tag = o.current_tag;
        }
    }

    protected static class Attributes {

        Map<String, String> values = new HashMap<>();

        public Attributes(@NotNull XMLStreamReader element) {
            int N = element.getAttributeCount();
            for (int i = 0; i < N; ++i) {
                // Attributes with a prefix belong to some other namespace.
                final String prefix = element.getAttributePrefix(i);
                if (prefix == null || prefix.isEmpty())
                    values.put(element.getAttributeLocalName(i), element.getAttributeValue(i));
            }
        }

        public @Nullable String getValue(@NotNull String name) {
            return this.values.get(name);
        }
    }

    protected static class StatefulReader implements StaticOptions {

        // True if reader in inside a scxml element
        boolean in_scxml;
        int id_count;
        /// The file that is currently read or null.
        @Nullable
        SourceFile file;
        boolean search_working_directory;
        // The resulting fsm
        Fsm fsm;
        ReaderStackItem current;
        Stack<ReaderStackItem> stack;

        protected static @Nullable String strip_suffix(@NotNull String v, @NotNull String suffix) {
            if (v.endsWith(suffix)) {
                return v.substring(0, v.length() - suffix.length());
            } else {
                return null;
            }
        }

        static class ExecutableContentStackItem {
            /**
             * the element for which the item was pushed (that replaced current)
             */
            String for_tag;

            /**
             * the pushed block
             */
            @Nullable ExecutableContentBlock block;

            ExecutableContentStackItem(@NotNull String tag, @Nullable ExecutableContentBlock block) {
                this.for_tag = tag;
                this.block = block;
            }

            @Override
            public String toString() {
                return "#" + for_tag + " " + block;
            }
        }

        Stack<ExecutableContentStackItem> executable_content_stack;
        @Nullable ExecutableContentBlock current_executable_content;
        IncludePaths include_paths = new IncludePaths();
        AccessLimits access_limits = AccessLimits.UNLIMITED;

        public StatefulReader() {
            in_scxml = false;
            id_count = 0;
            stack = new Stack<>();
            executable_content_stack = new Stack<>();
            current_executable_content = null;
            current = new ReaderStackItem();

            fsm = new Fsm();
        }

        /**
         * Checks if the current element belongs to some other namespace than SCXML or XInclude, for example
         * data of a graphical editor. Such elements are ignored with their content.<br>
         * Elements without a prefix are always handled as SCXML.
         */
        private static boolean is_foreign(@NotNull XMLStreamReader reader) {
            final String prefix = reader.getPrefix();
            final String namespace = reader.getNamespaceURI();
            return prefix != null && !prefix.isEmpty()
                    && !NS_SCXML.equals(namespace) && !NS_XINCLUDE.equals(namespace);
        }

        /**
         * Reads all elements.
         *
         * @param ignored_depth Number of outer elements to ignore.
         */
        void process(@NotNull XMLStreamReader reader, int ignored_depth) throws XMLStreamException, IOException {
            int depth = 0;
            while (reader.hasNext()) {
                switch (reader.next()) {
                    case XMLStreamConstants.START_ELEMENT -> {
                        if (depth < ignored_depth) {
                            ++depth;
                        } else if (is_foreign(reader)) {
                            if (debug)
                                com.bw.fsm.Log.debug("Ignored foreign element %s", reader.getName());
                            for (int level = 1; level > 0; ) {
                                switch (reader.next()) {
                                    case XMLStreamConstants.START_ELEMENT -> ++level;
                                    case XMLStreamConstants.END_ELEMENT -> --level;
                                    default -> {
                                    }
                                }
                            }
                        } else {
                            ++depth;
                            start_element(reader.getLocalName(), new Attributes(reader), reader);
                            // The content was read including the end-tag
                            if (reader.isEndElement())
                                --depth;
                        }
                    }
                    case XMLStreamConstants.END_ELEMENT -> {
                        if (depth > ignored_depth)
                            end_element(reader.getLocalName());
                        --depth;
                    }
                    case XMLStreamConstants.DTD -> check_entities(reader);
                    default -> {
                    }
                }
            }
        }

        /**
         * Without this check, the content of external entities would be missing without a message.
         */
        private static void check_entities(@NotNull XMLStreamReader reader) throws IOException {
            if (reader.getProperty("javax.xml.stream.entities") instanceof Iterable<?> entities) {
                for (Object entity : entities) {
                    if (entity instanceof EntityDeclaration declaration && declaration.getSystemId() != null)
                        throw new IOException(String.format("The external entity '%s' is not supported", declaration.getName()));
                }
            }
        }

        protected void push(@NotNull String tag) {
            this.stack.push(new ReaderStackItem(this.current));
            this.current.current_tag = tag;
        }

        protected void pop() {
            if (!this.stack.empty())
                this.current = this.stack.pop();
        }

        protected @NotNull String generate_name() {
            ++this.id_count;
            return String.format("__id%d", this.id_count);
        }

        protected @NotNull Data create_source(@NotNull String src) {
            return new Data.Source(new SourceCode(
                    src,
                    SOURCE_ID_COUNTER.incrementAndGet()));
        }

        private static String @NotNull [] split(@NotNull String list) {
            final String trimmed = list.trim();
            return trimmed.isEmpty() ? new String[0] : split_whitespace.split(trimmed);
        }

        protected void parse_location_expressions(@NotNull String location_expr, @NotNull List<String> targets) {
            targets.addAll(List.of(split(location_expr)));
        }

        protected void parse_state_specification(@NotNull String target_name, @NotNull List<State> targets) {
            Arrays.stream(split(target_name)).forEach(
                    target -> targets.add(this.get_or_create_state(target, false)));
        }

        protected boolean parse_boolean(@Nullable String value, boolean defaultVaLue) {
            return (value != null) ? "true".equalsIgnoreCase(value) : defaultVaLue;
        }

        protected @NotNull State get_current_state() {
            State id = this.current.current_state;
            if (id == null) {
                com.bw.fsm.Log.panic("Internal error: Current State is unknown");
            }
            return id;
        }

        protected @NotNull Transition get_current_transition() {
            Transition transition = this.current.current_transition;
            if (transition == null) {
                com.bw.fsm.Log.panic("Internal error: Current Transition is unknown");
            }
            return transition;
        }

        /**
         * Starts a new block of executable content.<br>
         * A stack is used to handle nested executable content.
         * This stack works independent of the main element stack, but should be
         * considered as synchronized with it.<br>
         * <b>Arguments</b>
         * <table><caption>Arguments</caption>
         * <tr><td>stack</td><td>If true, the current block is put on stack,
         *     continued after the matching {@link #end_executable_content_block(String)}.
         *     If false, the current stack is discarded.</td></tr>
         * <tr><td>tag</td><td>Tag for which this block was started. Used to mark the block for later clean-up.
         * </td></tr></table>
         */
        protected @NotNull ExecutableContentBlock start_executable_content_block(boolean stack, @NotNull String tag) {
            if (stack) {
                if (debug)
                    com.bw.fsm.Log.debug(" push executable content block [%s]", this.current_executable_content);
                this.executable_content_stack.push(new ExecutableContentStackItem(tag, this.current_executable_content));
            } else {
                this.executable_content_stack.clear();
            }
            this.current_executable_content = new ExecutableContentBlock((ExecutableContent) null, tag);
            if (debug)
                com.bw.fsm.Log.debug(" start executable content block [%s]", this.current_executable_content);
            return this.current_executable_content;
        }

        /// Get the last entry for the current content block.
        protected @Nullable ExecutableContent get_last_executable_content_entry_for_block(
                @Nullable ExecutableContentBlock ec_id) {
            if (ec_id == null || ec_id.content.isEmpty())
                return null;
            return ec_id.content.getLast();
        }

        /**
         * Ends the current executable content block and returns the old block.
         * The current id is reset to 0 or popped from stack if the stack is not empty.
         * See {@link #start_executable_content_block(boolean, String)}.
         */
        protected @NotNull ExecutableContentBlock end_executable_content_block(@Nullable String tag) {
            if (this.current_executable_content == null) {
                com.bw.fsm.Log.panic("Try to get executable content in unsupported document part.");
                return null;
            } else {
                if (debug)
                    com.bw.fsm.Log.debug(" end executable content block [%s]", this.current_executable_content);
                ExecutableContentBlock ec = this.current_executable_content;
                ExecutableContentStackItem item = this.executable_content_stack.isEmpty() ? null : this.executable_content_stack.pop();
                if (item != null) {
                    this.current_executable_content = item.block;
                    if (debug)
                        com.bw.fsm.Log.debug(" pop executable content block [%s]", item);
                    if (this.current_executable_content != null) {
                        if (tag != null && !tag.equals(item.for_tag)) {
                            this.end_executable_content_block(tag);
                        }
                    }
                } else {
                    this.current_executable_content = null;
                }
                return ec;
            }
        }

        /**
         * Adds content to the current executable content block.
         */
        protected void add_executable_content(@NotNull ExecutableContent ec) {
            if (this.current_executable_content == null) {
                com.bw.fsm.Log.panic("Try to add executable content to unsupported document part.");
            } else {
                if (StaticOptions.debug_reader)
                    com.bw.fsm.Log.debug(
                            "Adding Executable Content [%s] to [%s]",
                            ec,
                            this.current_executable_content
                    );
                this.current_executable_content.content.add(ec);
            }
        }

        protected @NotNull String get_parent_tag() {
            String r = "";
            if (!this.stack.isEmpty()) {
                r = this.stack.peek().current_tag;
            }
            return r;
        }

        protected @NotNull String verify_parent_tag(@NotNull String name, String @NotNull [] allowed_parents) {
            String parent_tag = this.get_parent_tag();
            if (!Arrays.asList(allowed_parents).contains(parent_tag)) {
                com.bw.fsm.Log.panic(
                        "<%s> inside <%s>. Only allowed inside %s",
                        name, parent_tag, String.join(",", allowed_parents)
                );
            }
            return parent_tag;
        }

        protected @NotNull State get_or_create_state(@NotNull String name, boolean parallel) {
            State state = this.fsm.statesNames.get(name);
            if (state == null) {
                state = new State(name);
                state.id = this.fsm.statesNames.size() + 1;
                state.is_parallel = parallel;
                this.fsm.statesNames.put(state.name, state);
            } else {
                if (parallel) {
                    state.is_parallel = true;
                }
            }
            return state;
        }

        protected @NotNull State get_or_create_state_with_attributes(@NotNull Attributes attr, boolean parallel,
                                                                     @Nullable State parent) {
            String sname = attr.getValue(ATTR_ID);
            if (sname == null) {
                sname = this.generate_name();
            }
            State state = this.get_or_create_state(sname, parallel);

            String initialName = attr.getValue(ATTR_INITIAL);
            if (initialName != null) {
                // Create initial-transition with the initial states
                Transition initial = new Transition();
                initial.id = ID_COUNTER.incrementAndGet();
                initial.doc_id = DOC_ID_COUNTER.incrementAndGet();
                initial.transition_type = TransitionType.Internal;
                initial.source = state;
                initial.events = Collections.emptyList();
                this.parse_state_specification(initialName, initial.target);
                if (StaticOptions.debug_reader)
                    com.bw.fsm.Log.debug(
                            " %s.initial = %s -> %s",
                            sname, initialName,
                            initial);
                state.initial = initial;
            }

            state.doc_id = DOC_ID_COUNTER.incrementAndGet();

            if (parent != null) {
                state.parent = parent;
                if (debug)
                    com.bw.fsm.Log.debug(
                            " state #%s %s%s parent %s",
                            state, (parallel ? "(parallel) " : ""), sname, parent.name
                    );
                if (!parent.states.contains(state)) {
                    parent.states.add(state);
                }
            } else {
                if (debug)
                    com.bw.fsm.Log.debug(
                            " state #%s %s%s no parent",
                            state, (parallel ? "(parallel) " : ""), sname);
            }

            return state;
        }

        protected @NotNull String get_required_attr(@NotNull String tag, @NotNull String attribute,
                                                    @NotNull Attributes attributes) {
            String attr = attributes.getValue(attribute);
            if (attr == null) {
                com.bw.fsm.Log.panic("<%s> requires attribute %s", tag, attribute);
            }
            return attr;
        }

        /**
         * Reads from a URL or a path.
         */
        protected @NotNull String read_from_uri(@NotNull String uri) throws IOException {
            final String path = get_local_path(uri);
            if (path != null)
                return get_resolved_path(path).read();
            if (debug)
                com.bw.fsm.Log.debug("read from URL %s", uri);
            try (InputStream is = access_limits.open(uri)) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        }

        /**
         * Finds the file relative to the current file or include paths.
         */
        private @NotNull SourceFile get_resolved_path(@NotNull String path) throws IOException {
            return include_paths.resolve(path, this.file, this.search_working_directory, access_limits);
        }

        /**
         * A new "parallel" element started
         */
        protected @NotNull State start_parallel(@NotNull Attributes attr) {
            this.verify_parent_tag(TAG_PARALLEL, new String[]{TAG_SCXML, TAG_STATE, TAG_PARALLEL});
            State state = this.get_or_create_state_with_attributes(attr, true, this.current.current_state);
            this.current.current_state = state;
            return state;
        }

        /**
         * A new "final" element started
         */
        protected @NotNull State start_final(@NotNull Attributes attr) {
            this.verify_parent_tag(TAG_FINAL, new String[]{TAG_SCXML, TAG_STATE});
            State state = this.get_or_create_state_with_attributes(attr, false, this.current.current_state);
            state.is_final = true;
            this.current.current_state = state;
            return state;
        }

        /**
         * A new "donedata" element started
         */
        protected void start_donedata() {
            verify_parent_tag(TAG_DONEDATA, new String[]{TAG_FINAL});
            get_current_state().donedata = new DoneData();
        }

        /**
         * A new "history" element started
         */
        protected @NotNull State start_history(@NotNull Attributes attr) {
            this.verify_parent_tag(TAG_HISTORY, new String[]{TAG_STATE, TAG_PARALLEL});
            // Don't add history-states to "states" (parent = null)
            var hstate = get_or_create_state_with_attributes(attr, false, null);
            if (current.current_state != null) {
                var parent_state = get_current_state();
                parent_state.history.push(hstate);
            }
            // Assign parent manually, as we didn't provide get_or_create_state_with_attributes the parent.
            hstate.parent = current.current_state;

            String type_name = attr.getValue(TAG_TYPE);
            if (type_name != null) {
                hstate.history_type = HistoryType.fromString(type_name);
            } else {
                hstate.history_type = HistoryType.Shallow;
            }
            current.current_state = hstate;
            return hstate;
        }

        /**
         * A new "state" element started
         */
        protected @NotNull State start_state(@NotNull Attributes attr) {
            this.verify_parent_tag(TAG_STATE, new String[]{TAG_SCXML, TAG_STATE, TAG_PARALLEL});
            State state = this.get_or_create_state_with_attributes(attr, false, this.current.current_state);
            this.current.current_state = state;
            return state;
        }

        // A "datamodel" element started (node, not attribute)
        protected void start_datamodel() {
            this.verify_parent_tag(TAG_DATAMODEL, new String[]{TAG_SCXML, TAG_STATE, TAG_PARALLEL});
        }

        protected void start_data(@NotNull Attributes attr, @NotNull XMLStreamReader reader) throws IOException {
            this.verify_parent_tag(TAG_DATA, new String[]{TAG_DATAMODEL});

            String id = get_required_attr(TAG_DATA, ATTR_ID, attr);
            String src = attr.getValue(ATTR_SRC);

            String expr = attr.getValue(ATTR_EXPR);
            String content = this.read_content(TAG_DATA, reader);

            // W3C:
            // In a conformant SCXML document, a \<data}> element may have either a 'src' or an 'expr' attribute,
            // but must not have both. Furthermore, if either attribute is present, the element must not have any children.
            // Thus 'src', 'expr' and children are mutually exclusive in the <data> element.

            // Only "expr" is an expression. The interpretation of text depends on the datamodel.
            boolean is_text = true;
            String data_value;
            if (src != null) {
                if (!(expr == null && content.isEmpty())) {
                    com.bw.fsm.Log.panic(
                            "<%s> shall have only %s, %s or children, but not some combination of it.",
                            TAG_DATA, ATTR_SRC, ATTR_EXPR
                    );
                }
                // W3C:
                // Gives the location from which the data object should be fetched.
                // If the 'src' attribute is present, the Platform must fetch the specified object
                // at the time specified by the 'binding' attribute of \<scxml\> and must assign it as
                // the value of the data element
                data_value = this.read_from_uri(src);
                if (StaticOptions.debug_reader)
                    com.bw.fsm.Log.debug("src='%s':\n%s", src, data_value);
            } else if (expr != null) {
                if (!content.isEmpty()) {
                    com.bw.fsm.Log.panic(
                            "<%s> shall have only %s, %s or children, but not some combination of it.",
                            TAG_DATA, ATTR_SRC, ATTR_EXPR
                    );
                }
                data_value = expr;
                is_text = false;
            } else {
                data_value = content;
            }
            this.get_current_state()
                    .data
                    .put(id, new Data.Source(new SourceCode(data_value, SOURCE_ID_COUNTER.incrementAndGet(), is_text)));
        }

        /// A "initial" element started (the element, not the attribute)
        protected void start_initial() {
            String parent_tag = this
                    .verify_parent_tag(
                            TAG_INITIAL,
                            new String[]{TAG_STATE, TAG_PARALLEL}
                    );
            if (get_current_state().initial != null) {
                com.bw.fsm.Log.panic(
                        "<%s> must not be specified if %s-attribute was given",
                        TAG_INITIAL, ATTR_INITIAL);
            }
        }

        protected void start_invoke(@NotNull Attributes attr) {
            String parent_tag = this
                    .verify_parent_tag(
                            TAG_INVOKE,
                            new String[]{TAG_STATE, TAG_PARALLEL}
                    );

            var invoke = new Invoke();
            invoke.doc_id = DOC_ID_COUNTER.incrementAndGet();

            String type_opt = attr.getValue(ATTR_TYPE);
            if (type_opt != null) {
                invoke.type_name = create_source(type_opt);
            }
            String typeexpr = attr.getValue(ATTR_TYPEEXPR);
            if (typeexpr != null) {
                invoke.type_expr = create_source(typeexpr);
            }

            // W3c: Must not occur with the 'srcexpr' attribute or the <content> element.
            String src = attr.getValue(ATTR_SRC);
            if (src != null) {
                invoke.src = create_source(src);
            }
            String srcexpr = attr.getValue(ATTR_SRCEXPR);
            if (srcexpr != null) {
                invoke.src_expr = create_source(srcexpr);
            }

            // TODO--
            String id = attr.getValue(ATTR_ID);
            if (id != null) {
                invoke.invoke_id = id;
            }

            invoke.parent_state_name = get_current_state().name;

            String idlocation = attr.getValue(ATTR_IDLOCATION);
            if (idlocation != null) {
                invoke.external_id_location = idlocation;
            }

            String name_list = attr.getValue(ATTR_NAMELIST);
            if (name_list != null) {
                parse_location_expressions(name_list, invoke.name_list);
            }
            invoke.autoforward = parse_boolean(attr.getValue(ATTR_AUTOFORWARD), false);
            get_current_state().invoke.push(invoke);
        }

        protected void start_finalize(@NotNull Attributes attr) {
            String parent_tag = this
                    .verify_parent_tag(
                            TAG_FINALIZE,
                            new String[]{TAG_INVOKE}
                    );
            start_executable_content_block(false, TAG_FINALIZE);
        }

        protected void end_finalize() {
            get_current_state().invoke.last().finalize = end_executable_content_block(TAG_FINALIZE);
        }

        protected void start_transition(@NotNull Attributes attr) {
            String parent_tag = this
                    .verify_parent_tag(
                            TAG_TRANSITION,
                            new String[]{TAG_HISTORY, TAG_INITIAL, TAG_STATE, TAG_PARALLEL}
                    );

            Transition t = new Transition();
            t.id = ID_COUNTER.incrementAndGet();
            t.doc_id = DOC_ID_COUNTER.incrementAndGet();

            // Start script.
            this.start_executable_content_block(false, TAG_TRANSITION);

            String event = attr.getValue(TAG_EVENT);
            if (event != null) {
                t.events = Arrays.stream(split(event))
                        .map(s -> {
                            // Strip redundant "." and ".*" suffix
                            var rt = s;
                            var do_it = true;
                            while (do_it) {
                                do_it = false;
                                String r = strip_suffix(rt, ".*");
                                if (r != null) {
                                    do_it = true;
                                    rt = r;
                                }
                                r = strip_suffix(rt, ".");
                                if (r != null) {
                                    do_it = true;
                                    rt = r;
                                }
                            }
                            return rt;
                        })
                        .collect(Collectors.toList());
                t.wildcard = t.events.contains("*");
            } else {
                t.events = Collections.emptyList();
            }

            String cond = attr.getValue(ATTR_COND);
            if (cond != null) {
                t.cond = this.create_source(cond);
            }

            String target = attr.getValue(ATTR_TARGET);
            if (target != null) {
                this.parse_state_specification(target, t.target);
            }

            String trans_type = attr.getValue(TAG_TYPE);
            if (trans_type != null) {
                t.transition_type = TransitionType.map_transition_type(trans_type);
            }

            State state = this.get_current_state();

            if (TAG_INITIAL.equals(parent_tag)) {
                if (state.initial != null) {
                    com.bw.fsm.Log.panic("<initial> must not be specified if initial-attribute was given");
                }
                if (StaticOptions.debug_reader)
                    com.bw.fsm.Log.debug(" %s#%s.initial = %s", state.name, state.id, t);
                state.initial = t;
            } else {
                state.transitions.push(t);
            }
            t.source = state;
            this.current.current_transition = t;
        }

        protected void end_transition() {
            var ec = this.end_executable_content_block(TAG_TRANSITION);
            Transition trans = this.get_current_transition();
            // Assign the collected content to the transition.
            trans.content = ec;
        }

        protected void start_script(@NotNull Attributes attr, @NotNull XMLStreamReader reader) throws IOException {
            boolean at_root = TAG_SCXML.equals(this.get_parent_tag());
            if (!at_root) {
                this.verify_parent_tag(
                        TAG_SCRIPT,
                        new String[]{
                                TAG_SCXML,
                                TAG_TRANSITION,
                                TAG_ON_EXIT,
                                TAG_ON_ENTRY,
                                TAG_IF,
                                TAG_FOR_EACH,
                                TAG_FINALIZE}
                );
            }
            if (at_root) {
                this.start_executable_content_block(false, TAG_SCRIPT);
            }

            Expression s = new Expression();

            String file_src = attr.getValue(ATTR_SRC);
            if (file_src != null) {
                // W3C:
                // If the script can not be downloaded within a platform-specific timeout interval,
                // the document is considered non-conformant, and the platform must reject it.
                String source = this.read_from_uri(file_src);
                if (StaticOptions.debug_reader)
                    com.bw.fsm.Log.debug("src='%s':\n%s", file_src, source);
                s.content = this.create_source(source);
            }

            String script_text = this.read_content(TAG_SCRIPT, reader);

            if (!script_text.isEmpty()) {
                if (!s.content.is_empty()) {
                    com.bw.fsm.Log.panic("<script> with 'src' attribute shall not have content.");
                }
                s.content = this.create_source(script_text);
            }

            this.add_executable_content(s);
            if (at_root) {
                this.fsm.script = this.end_executable_content_block(TAG_SCRIPT);
            }
        }

        protected void start_for_each(@NotNull Attributes attr) {
            verify_parent_tag(
                    TAG_FOR_EACH,
                    new String[]{
                            TAG_ON_ENTRY,
                            TAG_ON_EXIT,
                            TAG_TRANSITION,
                            TAG_FOR_EACH,
                            TAG_IF,
                            TAG_FINALIZE}
            );

            var fe = new ForEach();
            fe.array = this.create_source(get_required_attr(TAG_FOR_EACH, ATTR_ARRAY, attr));
            fe.item = get_required_attr(TAG_FOR_EACH, ATTR_ITEM, attr);
            fe.index = attr.getValue(ATTR_INDEX);
            this.add_executable_content(fe);
            fe.content = this.start_executable_content_block(true, TAG_FOR_EACH);
        }

        protected void end_for_each() {
            this.end_executable_content_block(TAG_FOR_EACH);
        }

        protected void start_cancel(@NotNull Attributes attr) {
            this.verify_parent_tag(
                    TAG_CANCEL,
                    new String[]{
                            TAG_TRANSITION,
                            TAG_ON_EXIT,
                            TAG_ON_ENTRY,
                            TAG_IF,
                            TAG_FOR_EACH,
                    }
            );

            String sendid = attr.getValue(ATTR_SENDID);
            String sendidexpr = attr.getValue(ATTR_SENDIDEXPR);

            Cancel cancel = new Cancel();

            if (sendid != null) {
                if (sendidexpr != null) {
                    com.bw.fsm.Log.panic(
                            "%s: attributes %s and %s must not occur both", TAG_CANCEL, ATTR_SENDID, ATTR_SENDIDEXPR);
                }
                cancel.send_id = sendid;
            } else if (sendidexpr != null) {
                cancel.send_id_expr = create_source(sendidexpr);
            } else {
                com.bw.fsm.Log.panic("%s: attribute %s or %s must be given", TAG_CANCEL, ATTR_SENDID, ATTR_SENDIDEXPR);
            }
            add_executable_content(cancel);
        }

        protected void start_on_entry(@NotNull Attributes _attr) {
            this.verify_parent_tag(TAG_ON_ENTRY, new String[]{TAG_STATE, TAG_PARALLEL, TAG_FINAL});
            this.start_executable_content_block(false, TAG_ON_ENTRY);
        }

        protected void end_on_entry() {
            ExecutableContentBlock ec_block = this.end_executable_content_block(TAG_ON_ENTRY);
            State state = this.get_current_state();
            state.onentry.add(ec_block);
        }

        protected void start_on_exit(@NotNull Attributes _attr) {
            this.verify_parent_tag(TAG_ON_EXIT, new String[]{TAG_STATE, TAG_PARALLEL, TAG_FINAL});
            this.start_executable_content_block(false, TAG_ON_EXIT);
        }

        protected void end_on_exit() {
            ExecutableContentBlock ec_block = this.end_executable_content_block(TAG_ON_EXIT);
            // Add the collected content to the on-exit.
            this.get_current_state().onexit.add(ec_block);
        }

        protected void start_if(@NotNull Attributes attr) {
            this.verify_parent_tag(
                    TAG_IF,
                    new String[]{
                            TAG_ON_ENTRY,
                            TAG_ON_EXIT,
                            TAG_TRANSITION,
                            TAG_FOR_EACH,
                            TAG_IF,
                            TAG_FINALIZE
                    }
            );

            If ec_if = new If(this.create_source(this.get_required_attr(TAG_IF, ATTR_COND, attr)));
            this.add_executable_content(ec_if);
            ExecutableContentBlock parent_content_id = this.current_executable_content;

            this.start_executable_content_block(true, TAG_IF);
            ExecutableContentBlock if_cid = this.current_executable_content;

            ExecutableContent if_ec = this.get_last_executable_content_entry_for_block(parent_content_id);
            if (if_ec instanceof If evc_if) {
                evc_if.content = if_cid;
            } else {
                com.bw.fsm.Log.panic(
                        "Internal Error: Executable Content missing in start_if in block #%s",
                        parent_content_id
                );
            }
        }

        protected void end_if() {
            this.end_executable_content_block(TAG_IF);
        }

        protected void start_else_if(@NotNull Attributes attr) {
            this.verify_parent_tag(TAG_ELSEIF, new String[]{TAG_IF});

            // Close parent <if> content block
            this.end_executable_content_block(TAG_IF);

            ExecutableContentBlock if_id = this.current_executable_content;

            // Start new "else" block - will contain only one "if", replacing current "if" stack element.
            this.start_executable_content_block(true, TAG_IF);
            ExecutableContentBlock else_id = this.current_executable_content;

            // Add new "if"
            If else_if = new If(this.create_source(get_required_attr(TAG_IF, ATTR_COND, attr)));
            this.add_executable_content(else_if);

            ExecutableContentBlock else_if_content_id = this.start_executable_content_block(true, TAG_ELSEIF);

            // Put together
            ExecutableContent else_if_ec = this.get_last_executable_content_entry_for_block(else_id);
            if (else_if_ec instanceof If evc_if) {
                evc_if.content = else_if_content_id;
            } else {
                com.bw.fsm.Log.panic(
                        "Internal Error: Executable Content missing in start_else_if in block #%s",
                        else_id
                );
            }

            while (if_id != null) {
                // Find matching "if" level for the new "else if"
                ExecutableContent if_ec = this.get_last_executable_content_entry_for_block(if_id);
                if (if_ec instanceof If evc_if) {
                    if (evc_if.else_content != null) {
                        // Some higher "if". Go inside else-block.
                        if_id = evc_if.else_content;
                    } else {
                        // Match, set "else-block".
                        if_id = null;
                        evc_if.else_content = else_id;
                    }
                } else {
                    com.bw.fsm.Log.panic("Internal Error: Executable Content missing in start_else_if");
                }
            }

        }

        protected void start_else(@NotNull Attributes _attr) {
            this.verify_parent_tag(TAG_ELSE, new String[]{TAG_IF});

            // Close parent <if> content block
            this.end_executable_content_block(TAG_IF);

            ExecutableContentBlock if_id = this.current_executable_content;

            // Start new "else" block, replacing "If" block.
            ExecutableContentBlock else_id = this.start_executable_content_block(true, TAG_IF);

            // Put together. Set deepest else
            while (if_id != null) {
                ExecutableContent if_ec = this.get_last_executable_content_entry_for_block(if_id);
                if (if_ec instanceof If evc_if) {

                    if (evc_if.else_content != null) {
                        if_id = evc_if.else_content;
                    } else {
                        if_id = null;
                        evc_if.else_content = else_id;
                    }
                } else {
                    com.bw.fsm.Log.panic("Internal Error: Executable Content missing in start_else");
                }
            }
        }

        protected void start_send(@NotNull Attributes attr) {
            this.verify_parent_tag(
                    TAG_SEND,
                    new String[]{
                            TAG_TRANSITION,
                            TAG_ON_EXIT,
                            TAG_ON_ENTRY,
                            TAG_IF,
                            TAG_FOR_EACH
                    }
            );
            var send_params = new SendParameters();

            String eventName = attr.getValue(ATTR_EVENT);
            String eventexpr = attr.getValue(ATTR_EVENTEXPR);

            if (eventName != null) {
                if (eventexpr != null) {
                    com.bw.fsm.Log.panic("%s: attributes %s and %s must not occur both",
                            TAG_SEND, ATTR_EVENT, ATTR_EVENTEXPR);
                }
                send_params.event = this.create_source(eventName);
            } else if (eventexpr != null) {
                send_params.event_expr = this.create_source(eventexpr);
            }

            String target = attr.getValue(ATTR_TARGET);
            String targetexpr = attr.getValue(ATTR_TARGETEXPR);
            if (target != null) {
                if (targetexpr != null) {
                    com.bw.fsm.Log.panic("%s: attributes %s and %s must not occur both",
                            TAG_SEND, ATTR_TARGET, ATTR_TARGETEXPR);
                }
                send_params.target = this.create_source(target);
            } else if (targetexpr != null) {
                send_params.target_expr = this.create_source(targetexpr);
            }

            String type_attr = attr.getValue(ATTR_TYPE);
            String typeexpr = attr.getValue(ATTR_TYPEEXPR);
            if (type_attr != null) {
                if (typeexpr != null) {
                    com.bw.fsm.Log.panic("%s: attributes %s and %s must not occur both",
                            TAG_SEND, ATTR_TYPE, ATTR_TYPEEXPR);
                }
                send_params.type_value = this.create_source(type_attr);
            } else if (typeexpr != null) {
                send_params.type_expr = this.create_source(typeexpr);
            }

            String id = attr.getValue(ATTR_ID);
            String idlocation = attr.getValue(ATTR_IDLOCATION);
            if (id != null) {
                if (idlocation != null) {
                    com.bw.fsm.Log.panic("%s: attributes %s and %s must not occur both", TAG_SEND, ATTR_ID, ATTR_IDLOCATION);
                }
                send_params.name = id;
            } else if (idlocation != null) {
                send_params.name_location = idlocation;
            }

            String delay_attr = attr.getValue(ATTR_DELAY);
            String delay_expr_attr = attr.getValue(ATTR_DELAYEXPR);

            if (delay_expr_attr != null) {
                if (delay_attr != null) {
                    com.bw.fsm.Log.panic("%s: attributes %s and %s must not occur both",
                            TAG_SEND, ATTR_DELAY, ATTR_DELAYEXPR);
                }
                send_params.delay_expr = this.create_source(delay_expr_attr);
            } else if (delay_attr != null) {
                if ((!delay_attr.isEmpty()) && TARGET_INTERNAL.equals(type_attr)) {
                    com.bw.fsm.Log.panic(
                            "%s: %s with %s %s is not possible",
                            TAG_SEND,
                            ATTR_DELAY,
                            ATTR_TARGET,
                            type_attr
                    );
                }
                long delayms = ExecutableContent.parse_duration_to_milliseconds(delay_attr);
                if (delayms < 0) {
                    com.bw.fsm.Log.panic(
                            "%s: %s with illegal value '%s'",
                            TAG_SEND,
                            ATTR_DELAY,
                            delay_attr
                    );
                } else {
                    send_params.delay_ms = delayms;
                }
            }

            String name_list = attr.getValue(ATTR_NAMELIST);
            if (name_list != null) {
                this.parse_location_expressions(name_list, send_params.name_list);
            }
            send_params.parent_state_name = this.get_current_state().name;
            this.add_executable_content(send_params);

        }

        /**
         * Reads the content of the current element, including the end-tag.
         * Text is decoded. Content that contains elements is returned as XML, without comments.<br>
         * Calls "pop" to remove the element from stack.
         */
        protected @NotNull String read_content(@NotNull String tag, @NotNull XMLStreamReader reader)
                throws IOException {
            final StringBuilder text = new StringBuilder();
            final StringBuilder xml = new StringBuilder();
            // Prefixes that are declared by the current elements inside the content.
            final Deque<Set<String>> prefixes = new ArrayDeque<>();
            boolean has_elements = false;
            // True if the last start-tag is not closed.
            boolean is_open = false;
            try {
                while (true) {
                    final int event = reader.next();
                    if (is_open && event != XMLStreamConstants.END_ELEMENT) {
                        xml.append('>');
                        is_open = false;
                    }
                    switch (event) {
                        case XMLStreamConstants.START_ELEMENT -> {
                            has_elements = true;
                            is_open = true;
                            prefixes.push(append_start_tag(xml, reader, prefixes));
                        }
                        case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA,
                             XMLStreamConstants.SPACE, XMLStreamConstants.ENTITY_REFERENCE -> {
                            final String part = reader.getText();
                            if (part != null) {
                                text.append(part);
                                append_escaped(xml, part, false);
                            }
                        }
                        case XMLStreamConstants.END_ELEMENT -> {
                            if (prefixes.isEmpty()) {
                                pop();
                                return (has_elements ? xml : text).toString().trim();
                            }
                            prefixes.pop();
                            if (is_open)
                                xml.append("/>");
                            else
                                xml.append("</").append(get_qualified_name(reader.getPrefix(), reader.getLocalName())).append('>');
                            is_open = false;
                        }
                        default -> {
                            // Comments etc.
                        }
                    }
                }
            } catch (XMLStreamException e) {
                throw new IOException(e);
            }
        }

        private static @NotNull String get_qualified_name(@Nullable String prefix, @NotNull String local_name) {
            return prefix == null || prefix.isEmpty() ? local_name : prefix + ":" + local_name;
        }

        private static void append_escaped(@NotNull StringBuilder xml, @NotNull String text, boolean is_attribute) {
            for (int i = 0; i < text.length(); ++i) {
                final char c = text.charAt(i);
                switch (c) {
                    case '&' -> xml.append("&amp;");
                    case '<' -> xml.append("&lt;");
                    case '"' -> xml.append(is_attribute ? "&quot;" : "\"");
                    case '\n', '\r', '\t' -> {
                        // Would be converted to spaces in attributes.
                        if (is_attribute || c == '\r')
                            xml.append("&#").append((int) c).append(';');
                        else
                            xml.append(c);
                    }
                    // "]]" is possibly part of the previous text event.
                    case '>' -> xml.append(!is_attribute && ends_with_brackets(xml) ? "&gt;" : ">");
                    default -> xml.append(c);
                }
            }
        }

        private static boolean ends_with_brackets(@NotNull StringBuilder xml) {
            final int length = xml.length();
            return length > 1 && xml.charAt(length - 1) == ']' && xml.charAt(length - 2) == ']';
        }

        private static void append_attribute(@NotNull StringBuilder xml, @NotNull String name, @Nullable String value) {
            xml.append(' ').append(name).append("=\"");
            append_escaped(xml, value == null ? "" : value, true);
            xml.append('"');
        }

        /**
         * Appends the start-tag without the closing bracket. Returns the prefixes that are declared by it.
         */
        private static @NotNull Set<String> append_start_tag(@NotNull StringBuilder xml,
                                                             @NotNull XMLStreamReader reader,
                                                             @NotNull Deque<Set<String>> outer_prefixes) {
            final Set<String> prefixes = new HashSet<>();
            xml.append('<').append(get_qualified_name(reader.getPrefix(), reader.getLocalName()));
            for (int i = 0; i < reader.getNamespaceCount(); i++) {
                final String prefix = reader.getNamespacePrefix(i);
                prefixes.add(prefix == null ? "" : prefix);
                append_attribute(xml, prefix == null || prefix.isEmpty() ? "xmlns" : "xmlns:" + prefix, reader.getNamespaceURI(i));
            }
            append_missing_prefix(xml, reader.getPrefix(), reader.getNamespaceURI(), prefixes, outer_prefixes);
            for (int i = 0; i < reader.getAttributeCount(); i++) {
                append_missing_prefix(xml, reader.getAttributePrefix(i), reader.getAttributeNamespace(i), prefixes, outer_prefixes);
                append_attribute(xml, get_qualified_name(reader.getAttributePrefix(i), reader.getAttributeLocalName(i)),
                        reader.getAttributeValue(i));
            }
            return prefixes;
        }

        /**
         * Declares a prefix that was declared outside the content. It would be illegal XML otherwise.
         */
        private static void append_missing_prefix(@NotNull StringBuilder xml, @Nullable String prefix,
                                                  @Nullable String namespace, @NotNull Set<String> prefixes,
                                                  @NotNull Deque<Set<String>> outer_prefixes) {
            if (prefix == null || prefix.isEmpty() || "xml".equals(prefix) || namespace == null
                    || prefixes.contains(prefix) || outer_prefixes.stream().anyMatch(p -> p.contains(prefix)))
                return;
            prefixes.add(prefix);
            append_attribute(xml, "xmlns:" + prefix, namespace);
        }

        protected void start_content(@NotNull Attributes attr, @NotNull XMLStreamReader reader) throws IOException {
            var parent_tag = this.verify_parent_tag(TAG_CONTENT, new String[]{TAG_SEND, TAG_INVOKE, TAG_DONEDATA});
            var expr = attr.getValue(ATTR_EXPR);
            var content = read_content(TAG_CONTENT, reader);

            // W3C:
            // A conformant SCXML document must not specify both the 'expr' attribute and child content.
            if (expr != null && !content.isEmpty()) {
                com.bw.fsm.Log.panic("<%s> shall have only %s or children, but not both.", TAG_CONTENT, ATTR_EXPR);
            }
            // The interpretation depends on the user of the content.
            final Data contentData = content.isEmpty() ? null : new Data.String(content);

            switch (parent_tag) {
                case TAG_DONEDATA -> {
                    var state = get_current_state();
                    if (state.donedata != null) {
                        state.donedata.content = new CommonContent(contentData, expr);
                    } else {
                        com.bw.fsm.Log.panic("Internal Error: donedata-Option not initialized");
                    }
                }
                case TAG_INVOKE -> {
                    var state = get_current_state();
                    var invoke = state.invoke.last();

                    invoke.content = new CommonContent(contentData, expr);
                }
                case TAG_SEND -> {
                    var ec = get_last_executable_content_entry_for_block(current_executable_content);
                    if (ec != null) {
                        if (ec instanceof SendParameters send) {
                            if (expr != null || contentData != null) {
                                send.content = new CommonContent(contentData, expr);
                            }
                        }
                    }
                }
                default -> com.bw.fsm.Log.panic("Internal Error: invalid parent-tag <%s> in start_content", parent_tag);
            }
        }

        protected void start_param(@NotNull Attributes attr) {
            this.verify_parent_tag(TAG_PARAM, new String[]{TAG_SEND, TAG_INVOKE, TAG_DONEDATA});

            var parent_tag = get_parent_tag();
            var param = new Parameter();

            param.name = get_required_attr(TAG_PARAM, ATTR_NAME, attr);
            param.expr = attr.getValue(ATTR_EXPR);

            param.location = attr.getValue(ATTR_LOCATION);
            if (param.location != null && param.expr != null) {
                com.bw.fsm.Log.panic("%s shall have only %s or %s, but not both.", TAG_PARAM, ATTR_LOCATION, ATTR_EXPR);
            }

            switch (parent_tag) {
                case TAG_SEND -> {
                    var ec = get_last_executable_content_entry_for_block(current_executable_content);
                    if (ec instanceof SendParameters send) {
                        send.push_param(param);
                    } else {
                        com.bw.fsm.Log.panic("Internal Error: unexpected type of executable content");
                    }
                }
                case TAG_INVOKE -> get_current_state().invoke.last().push_param(param);
                case TAG_DONEDATA -> {
                    var state = get_current_state();
                    if (state.donedata != null) {
                        state.donedata.push_param(param);
                    } else {
                        com.bw.fsm.Log.panic("Internal Error: donedata-Option not initialized");
                    }
                }
                default -> com.bw.fsm.Log.panic("Internal Error: invalid parent-tag <%s> in start_param", parent_tag);
            }
        }

        protected void start_log(@NotNull Attributes attr) {
            this.verify_parent_tag(
                    TAG_LOG,
                    new String[]{
                            TAG_TRANSITION,
                            TAG_ON_EXIT,
                            TAG_ON_ENTRY,
                            TAG_IF,
                            TAG_FOR_EACH,
                            TAG_FINALIZE
                    }
            );
            String label = attr.getValue(ATTR_LABEL);
            String expr = attr.getValue(ATTR_EXPR);
            // Both attributes are optional.
            if (label != null || expr != null) {
                this.add_executable_content(new Log(label, this.create_source(expr == null ? "" : expr)));
            }
        }

        protected void start_assign(@NotNull Attributes attr, @NotNull XMLStreamReader reader) throws IOException {
            this.verify_parent_tag(
                    TAG_ASSIGN,
                    new String[]{
                            TAG_TRANSITION,
                            TAG_ON_EXIT,
                            TAG_ON_ENTRY,
                            TAG_IF,
                            TAG_FOR_EACH,
                            TAG_FINALIZE
                    }
            );

            Assign assign = new Assign();
            assign.location = this.create_source(get_required_attr(TAG_ASSIGN, ATTR_LOCATION, attr));

            String expr = attr.getValue(ATTR_EXPR);
            if (expr != null) {
                assign.expr = this.create_source(expr);
            }

            String assign_text = this.read_content(TAG_ASSIGN, reader).trim();
            if (!assign_text.isEmpty()) {
                if (!assign.expr.is_empty()) {
                    com.bw.fsm.Log.panic("<assign> with 'expr' attribute shall not have content.");
                }
                assign.expr = this.create_source(
                        '"' + assign_text.replace("\"", "\\\"").replace("\n", " ") + '"');
            }

            this.add_executable_content(assign);
        }

        protected void start_raise(@NotNull Attributes attr) {
            this.verify_parent_tag(
                    TAG_RAISE,
                    new String[]{
                            TAG_TRANSITION,
                            TAG_ON_EXIT,
                            TAG_ON_ENTRY,
                            TAG_IF,
                            TAG_FOR_EACH,
                    }
            );
            var raise = new Raise();
            raise.event = this.get_required_attr(TAG_RAISE, ATTR_EVENT, attr);
            this.add_executable_content(raise);

        }

        protected void start_scxml(@NotNull Attributes attr) {

            if (this.in_scxml) {
                com.bw.fsm.Log.panic("Only one <%s> allowed", TAG_SCXML);
            }
            this.in_scxml = true;
            String name = attr.getValue(ATTR_NAME);
            // @TODO: Use the filename if there is no name?
            if (name != null)
                this.fsm.name = name;
            String datamodel = attr.getValue(ATTR_DATAMODEL);
            if (datamodel != null) {
                if (StaticOptions.debug_reader)
                    com.bw.fsm.Log.debug(" scxml.datamodel = %s", datamodel);
                this.fsm.datamodel = datamodel;
            }
            String binding = attr.getValue(ATTR_BINDING);
            if (binding != null) {
                try {
                    this.fsm.binding = BindingType.fromString(binding);
                } catch (IllegalArgumentException iae) {
                    com.bw.fsm.Log.panic("%s: unsupported value %s", ATTR_BINDING, binding);
                }
            }
            String version = attr.getValue(TAG_VERSION);
            if (version != null) {
                this.fsm.version = version;
                if (StaticOptions.debug_reader)
                    com.bw.fsm.Log.debug(" scxml.version = %s", version);

            }
            this.fsm.pseudo_root = this.get_or_create_state_with_attributes(attr, false, null);
            this.current.current_state = this.fsm.pseudo_root;
        }

        protected void end_scxml() {
            this.set_default_initial(this.fsm.pseudo_root);
        }

        protected void set_default_initial(@NotNull State state) {
            if (state.initial == null) {
                //  W3C: If not specified, the default initial state is the first child state in document order.
                if (!state.states.isEmpty()) {
                    Transition t = new Transition();
                    state.initial = t;
                    t.id = ID_COUNTER.incrementAndGet();
                    t.events = Collections.emptyList();
                    // Same as for the attribute. Otherwise, the root is entered like a state.
                    t.transition_type = TransitionType.Internal;
                    t.source = state;
                    t.target.add(state.states.getFirst());
                }
            }
        }

        protected void end_state() {
            //  W3C: If not specified, the default initial state is the first child state in document order.
            this.set_default_initial(this.current.current_state);
        }


        public void start_element(@NotNull String name, @NotNull Attributes attr, @NotNull XMLStreamReader reader)
                throws IOException {
            this.push(name);

            switch (name) {
                case TAG_INCLUDE -> this.include(attr);
                case TAG_SCXML -> this.start_scxml(attr);
                case TAG_DATAMODEL -> this.start_datamodel();
                case TAG_DATA -> this.start_data(attr, reader);
                case TAG_STATE -> this.start_state(attr);
                case TAG_PARALLEL -> this.start_parallel(attr);
                case TAG_FINAL -> this.start_final(attr);
                case TAG_DONEDATA -> this.start_donedata();
                case TAG_HISTORY -> this.start_history(attr);
                case TAG_INITIAL -> this.start_initial();
                case TAG_INVOKE -> this.start_invoke(attr);
                case TAG_TRANSITION -> this.start_transition(attr);
                case TAG_FINALIZE -> this.start_finalize(attr);
                case TAG_ON_ENTRY -> this.start_on_entry(attr);
                case TAG_ON_EXIT -> this.start_on_exit(attr);
                case TAG_SCRIPT -> this.start_script(attr, reader);
                case TAG_RAISE -> this.start_raise(attr);
                case TAG_SEND -> this.start_send(attr);
                case TAG_PARAM -> this.start_param(attr);
                case TAG_CONTENT -> this.start_content(attr, reader);
                case TAG_LOG -> this.start_log(attr);
                case TAG_ASSIGN -> this.start_assign(attr, reader);
                case TAG_FOR_EACH -> this.start_for_each(attr);
                case TAG_CANCEL -> this.start_cancel(attr);
                case TAG_IF -> this.start_if(attr);
                case TAG_ELSE -> this.start_else(attr);
                case TAG_ELSEIF -> this.start_else_if(attr);
                default -> {
                    if (debug)
                        com.bw.fsm.Log.debug("Ignored tag %s", name);
                }
            }
        }


        /**
         * Handle a XInclude include element.
         * See <a href="https://www.w3.org/TR/xinclude/">xinclude</a>
         * Only parse="text" and "href" with a relative path are supported, also no "xpointer" etc.
         */
        protected void include(@NotNull Attributes attr) throws IOException {
            final String href = get_required_attr(TAG_INCLUDE, TAG_HREF, attr);
            if (!"text".equals(attr.getValue(ATTR_PARSE)))
                com.bw.fsm.Log.panic("%s: only %s='text' is supported", TAG_INCLUDE, ATTR_PARSE);
            if (attr.getValue(ATTR_XPOINTER) != null)
                com.bw.fsm.Log.panic("%s: %s is not supported", TAG_INCLUDE, ATTR_XPOINTER);

            // remove "include" from parent-stack as long as we read the content.
            this.pop();

            final SourceFile included = this.get_resolved_path(href);
            final SourceFile current_file = this.file;
            // The file possibly contains several elements, but XML needs exactly one root element.
            final String xml = xml_declaration.matcher(included.read()).replaceFirst("");
            try {
                this.file = included;
                this.process(factory.createXMLStreamReader(new StringReader("<include>" + xml + "</include>")), 1);
            } catch (XMLStreamException e) {
                throw new IOException(String.format("Failed to read '%s'. %s", included, e.getMessage()), e);
            } finally {
                this.file = current_file;
            }
            this.push(TAG_INCLUDE);
        }

        /**
         * Called from SAX handler if some end-tag was read.
         */
        public void end_element(@NotNull String name) {
            if (!this.current.current_tag.equals(name)) {
                com.bw.fsm.Log.panic(
                        "Illegal end-tag %s, expected %s", name, this.current.current_tag);
            }
            if (StaticOptions.debug_reader)
                com.bw.fsm.Log.debug("End Element %s", name);
            switch (name) {
                case TAG_SCXML -> this.end_scxml();
                case TAG_IF -> this.end_if();
                case TAG_TRANSITION -> this.end_transition();
                case TAG_ON_EXIT -> this.end_on_exit();
                case TAG_ON_ENTRY -> this.end_on_entry();
                case TAG_FOR_EACH -> this.end_for_each();
                case TAG_FINALIZE -> this.end_finalize();
                case TAG_STATE -> this.end_state();
                default -> {
                }
            }
            this.pop();
        }
    }

    public ScxmlReader() {
    }

    public @NotNull ScxmlReader withIncludePaths(@NotNull IncludePaths includePaths) {
        this.includePaths.add(includePaths);
        return this;
    }

    /**
     * Sets the limits for all files and web addresses. By default, everything is allowed.
     */
    public @NotNull ScxmlReader withAccessLimits(@NotNull AccessLimits limits) {
        this.access_limits = limits;
        return this;
    }
}
