package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.awt.geom.Point2D;
import java.nio.file.Path;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * An SCXML text that can be changed.<br>
 * Each change creates new nodes, the old ones can't be used anymore.
 */
public final class ScxmlDocument {

    private static final String NS_SCXML = "http://www.w3.org/2005/07/scxml";
    private static final String NS_XINCLUDE = "http://www.w3.org/2001/XInclude";
    private static final String INCLUDE = "include";
    private static final Pattern ID = Pattern.compile("[\\p{L}_][\\p{L}\\p{M}\\p{N}._-]*");
    private static final String DONE_STATE = "done.state.";
    private static final int MAX_UNDO = 200;
    private static final float PASTE_DISTANCE = 20;
    /**
     * The elements that are possible inside of states.
     */
    private static final Map<StateNode.Kind, Set<String>> CONTENT = Map.of(
            StateNode.Kind.STATE, Set.of("onentry", "onexit", "transition", "initial", "state", "parallel", "final",
                    "history", "datamodel", "invoke"),
            StateNode.Kind.PARALLEL, Set.of("onentry", "onexit", "transition", "state", "parallel", "history",
                    "datamodel", "invoke"),
            StateNode.Kind.FINAL, Set.of("onentry", "onexit", "donedata"),
            StateNode.Kind.HISTORY, Set.of("transition"),
            StateNode.Kind.SCXML, Set.of("state", "parallel", "final", "datamodel", "script"));
    /**
     * The elements that are shown by the diagram, all others are only text.
     */
    private static final Set<String> DIAGRAM_ELEMENTS = Set.of("state", "parallel", "final", "history", "transition",
            "initial");
    private static final Set<String> FRAGMENT_STATES = Set.of("state", "parallel", "final", "history");
    /**
     * All elements that are possible in a file for "xi:include".
     */
    private static final Set<String> FRAGMENT_ELEMENTS = Set.of("onentry", "onexit", "transition", "initial", "datamodel",
            "data", "invoke", "donedata", "raise", "if", "foreach", "log", "assign", "script", "send", "cancel", INCLUDE);
    private static final Set<String> EXECUTABLE_CONTENT = Set.of("raise", "if", "foreach", "log", "assign", "script",
            "send", "cancel");

    private XmlDocument xml;
    private StateNode root;
    private final Map<String, StateNode> states = new HashMap<>();
    private String savedText;
    /**
     * Null if the document is not stored.
     */
    private @Nullable Path file;
    private List<Path> includePaths = List.of();
    private TextSource source = TextSource.FILES;
    private IncludeReader includeReader = new IncludeReader(includePaths, source);
    private final List<Problem> includeProblems = new ArrayList<>();

    private final Deque<XmlDocument> undoStack = new ArrayDeque<>();
    private final Deque<XmlDocument> redoStack = new ArrayDeque<>();

    /**
     * Reads a document.
     *
     * @param text The SCXML text, without byte order mark.
     * @throws DocumentException If the text is no SCXML.
     */
    public ScxmlDocument(@NotNull String text) throws DocumentException {
        this(text, null);
    }

    /**
     * Reads a document with included files. If these can't be read, the document is not complete.
     *
     * @param text The SCXML text, without byte order mark.
     * @param file The file of the document or null.
     * @throws DocumentException If the text is no SCXML.
     */
    public ScxmlDocument(@NotNull String text, @Nullable Path file) throws DocumentException {
        this.file = file == null ? null : file.toAbsolutePath().normalize();
        setXml(new XmlDocument(text));
        savedText = text;
    }

    private ScxmlDocument(@NotNull XmlDocument xml, @NotNull Path file, @NotNull List<Path> includePaths,
                          @NotNull TextSource source) throws DocumentException {
        this.source = source;
        this.file = file.toAbsolutePath().normalize();
        this.includePaths = List.copyOf(includePaths);
        includeReader = new IncludeReader(this.includePaths, source);
        setXml(xml);
        savedText = xml.text;
    }

    /**
     * Reads a document or a file that is made to be included by others. Such a fragment has no &lt;scxml> element, but
     * at least one state.
     *
     * @param includePaths The folders to search if an included file is not found beside the file that includes it.
     * @throws DocumentException If the text is no SCXML.
     */
    public static @NotNull ScxmlDocument open(@NotNull String text, @NotNull Path file, @NotNull List<Path> includePaths)
            throws DocumentException {
        return open(text, file, includePaths, TextSource.FILES);
    }

    /**
     * Same as {@link #open(String, Path, List)}, but with another source for the included files.
     */
    public static @NotNull ScxmlDocument open(@NotNull String text, @NotNull Path file, @NotNull List<Path> includePaths,
                                              @NotNull TextSource source) throws DocumentException {
        XmlDocument fragment;
        try {
            fragment = XmlDocument.parseFragment(text);
        } catch (DocumentException e) {
            // For example with a DOCTYPE. If it is really wrong, the message has to fit to a complete document.
            return new ScxmlDocument(new XmlDocument(text), file, includePaths, source);
        }
        List<String> names = fragment.root.children.stream().map(ScxmlDocument::getScxmlName).toList();
        if (names.stream().anyMatch(FRAGMENT_STATES::contains)) {
            return new ScxmlDocument(fragment, file, includePaths, source);
        }
        if (!names.isEmpty() && names.stream().allMatch(FRAGMENT_ELEMENTS::contains)) {
            throw new DocumentException("\"" + file.getFileName() + "\" contains no states, only "
                    + names.stream().distinct().map(name -> '<' + name + '>').collect(Collectors.joining(", "))
                    + ". Such a file can only be changed with a text editor");
        }
        return new ScxmlDocument(new XmlDocument(text), file, includePaths, source);
    }

    private void setXml(@NotNull XmlDocument newXml) throws DocumentException {
        if (!newXml.root.isVirtual() && !"scxml".equals(getScxmlName(newXml.root))) {
            throw new DocumentException("The root element is no <scxml>");
        }
        xml = newXml;
        states.clear();
        includeProblems.clear();
        root = readState(newXml.root, StateNode.Kind.SCXML, null, new Source(null, Collections.singletonList(file)));
    }

    /**
     * Same rules as in the runtime: elements without a prefix are always handled as SCXML.
     *
     * @return The name without prefix or an empty string for elements of other namespaces.
     */
    private static @NotNull String getScxmlName(@NotNull XmlElement element) {
        String prefix = element.getPrefix();
        return prefix.isEmpty() || NS_SCXML.equals(element.getNamespace(prefix)) ? element.getLocalName() : "";
    }

    private @NotNull StateNode readState(@NotNull XmlElement element, @NotNull StateNode.Kind kind,
                                         @Nullable StateNode parent, @NotNull Source source) {
        StateNode state = new StateNode(element, kind, parent, source.include(), source.getIncludedPath());
        if (state.getId() != null) {
            states.putIfAbsent(state.getId(), state);
        }
        readContent(state, element, source);
        return state;
    }

    /**
     * Reads the inner states and transitions of a state.
     *
     * @param container The state itself or the content of an included file.
     */
    private void readContent(@NotNull StateNode state, @NotNull XmlElement container, @NotNull Source source) {
        for (XmlElement child : container.children) {
            if (isInclude(child)) {
                readInclude(state, child, source);
                continue;
            }
            switch (getScxmlName(child)) {
                case "state" -> state.children.add(readState(child, StateNode.Kind.STATE, state, source));
                case "parallel" -> state.children.add(readState(child, StateNode.Kind.PARALLEL, state, source));
                case "final" -> state.children.add(readState(child, StateNode.Kind.FINAL, state, source));
                case "history" -> state.children.add(readState(child, StateNode.Kind.HISTORY, state, source));
                case "transition" -> state.transitions.add(new TransitionNode(child, state, source.include(),
                        source.getIncludedPath()));
                case "initial" -> {
                    for (XmlElement transition : child.children) {
                        if (state.initial == null && "transition".equals(getScxmlName(transition))) {
                            state.initial = new TransitionNode(transition, state, source.include(), source.getIncludedPath());
                        }
                    }
                }
                default -> {
                    // Not part of the diagram
                }
            }
        }
    }

    private void readInclude(@NotNull StateNode state, @NotNull XmlElement include, @NotNull Source source) {
        try {
            IncludeReader.IncludedFile included = includeReader.read(include, source.files().getLast());
            if (source.files().contains(included.path())) {
                throw new DocumentException("\"" + include.getValue("href") + "\" includes itself");
            }
            List<Path> files = new ArrayList<>(source.files());
            files.add(included.path());
            readContent(state, included.root(), new Source(source.include() == null ? include : source.include(), files));
        } catch (DocumentException e) {
            includeProblems.add(new Problem(state, null, e.getMessage(), true));
        }
    }

    /**
     * Describes where an element comes from.
     *
     * @param include The include element in the document or null if the element is part of the document itself.
     * @param files   The document, all files that include each other and the file with the element.
     */
    private record Source(@Nullable XmlElement include, @NotNull List<@Nullable Path> files) {

        @Nullable Path getIncludedPath() {
            return include == null ? null : files.getLast();
        }
    }

    /**
     * Checks if all states are known. This is not the case for fragments and if included files can't be read.
     */
    public boolean isComplete() {
        return !isFragment() && includeProblems.isEmpty();
    }

    /**
     * True if this file has no &lt;scxml> element, because it is made to be included by others.
     */
    public boolean isFragment() {
        return root.isFragment();
    }

    /**
     * Gets the included files that can't be read.
     */
    @NotNull List<Problem> getIncludeProblems() {
        return includeProblems;
    }

    /**
     * Sets the file of this document. Relative paths of included files start there. Reads all included files again.
     *
     * @param newFile The file or null if the document is not stored.
     */
    public void setFile(@Nullable Path newFile) {
        file = newFile == null ? null : newFile.toAbsolutePath().normalize();
        readIncludes();
    }

    /**
     * Sets the folders to search if an included file is not found beside the file that includes it. Reads all included
     * files again.
     */
    public void setIncludePaths(@NotNull List<Path> newPaths) {
        includePaths = List.copyOf(newPaths);
        readIncludes();
    }

    private void readIncludes() {
        includeReader = new IncludeReader(includePaths, source);
        try {
            setXml(xml);
        } catch (DocumentException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void checkOwn(@NotNull StateNode state) throws DocumentException {
        if (state.isIncluded()) {
            throw new DocumentException("\"" + state.getDisplayName() + "\" is part of the included file \""
                    + state.include.getValue("href") + "\" and can only be changed there");
        }
    }

    private static void checkOwn(@NotNull TransitionNode transition) throws DocumentException {
        if (transition.isIncluded()) {
            throw new DocumentException("The transition is part of the included file \""
                    + transition.include.getValue("href") + "\" and can only be changed there");
        }
    }

    private static boolean isInclude(@NotNull XmlElement element) {
        return element.getLocalName().equals(INCLUDE) && (element.getPrefix().isEmpty()
                || NS_XINCLUDE.equals(element.getNamespace(element.getPrefix())));
    }

    static @NotNull List<String> split(@Nullable String list) {
        return list == null || list.isBlank() ? List.of() : List.of(list.trim().split("\\s+"));
    }

    public @NotNull String getText() {
        return xml.text;
    }

    /**
     * Gets the node of the document itself, it contains all others.
     */
    public @NotNull StateNode getRoot() {
        return root;
    }

    /**
     * Gets the ids of all states, in no specific order.
     */
    public @NotNull Set<String> getStateIds() {
        return Collections.unmodifiableSet(states.keySet());
    }

    /**
     * Finds a state by its id.
     *
     * @return null if there is no such state.
     */
    public @Nullable StateNode getState(@NotNull String id) {
        return states.get(id);
    }

    public boolean isModified() {
        return !savedText.equals(xml.text);
    }

    /**
     * Has to be called after the text was stored.
     */
    public void setSaved() {
        savedText = xml.text;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void undo() {
        restore(undoStack, redoStack);
    }

    public void redo() {
        restore(redoStack, undoStack);
    }

    private void restore(@NotNull Deque<XmlDocument> from, @NotNull Deque<XmlDocument> to) {
        XmlDocument current = xml;
        try {
            setXml(from.pop());
        } catch (DocumentException e) {
            throw new IllegalStateException(e);
        }
        to.push(current);
    }

    private void apply(@NotNull XmlEdits edits) throws DocumentException {
        String text = edits.apply();
        if (text.equals(xml.text)) {
            return;
        }
        XmlDocument old = xml;
        setXml(old.parseChanged(text));
        pushUndo(old);
        redoStack.clear();
    }

    private void pushUndo(@NotNull XmlDocument old) {
        undoStack.push(old);
        if (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
    }

    /**
     * Collects layout attributes. The namespace is only declared if it is needed.
     */
    private final class LayoutEdits {

        private final XmlEdits edits;
        private @Nullable String declaredPrefix;
        /**
         * The elements that got the declaration of the namespace.
         */
        private final Set<XmlElement> declaringElements = new HashSet<>();

        LayoutEdits(@NotNull XmlEdits edits) {
            this.edits = edits;
        }

        private void set(@NotNull XmlElement element, @NotNull String attribute, @Nullable String value) {
            XmlAttribute old = element.getAttribute(GraphExtension.NAMESPACE, attribute);
            if (old != null) {
                edits.setAttribute(element, old.name(), value);
            } else if (value != null) {
                edits.setAttribute(element, getPrefix(element) + ':' + attribute, value);
            }
        }

        void setAll(@NotNull DiagramLayout layout) {
            layout.positions().forEach((state, position) -> set(state, GraphExtension.ATTR_POS, position.toXml()));
            layout.positions().keySet().stream().map(StateNode::getParent).distinct()
                    .forEach(parent -> scaleConnectors(parent, layout.positions()));
            layout.startPositions().forEach((state, position) ->
                    set(state, GraphExtension.ATTR_START_POS, position.toXml()));
            layout.paths().forEach((transition, points) ->
                    set(transition, GraphExtension.ATTR_PATH_CONTROL_POS, PosAndBounds.toXml(points)));
        }

        /**
         * The layout of included files is not changed.
         */
        void set(@NotNull StateNode state, @NotNull String attribute, @Nullable String value) {
            if (!state.isIncluded() && !state.isFragment()) {
                set(state.element, attribute, value);
            }
        }

        void set(@NotNull TransitionNode transition, @NotNull String attribute, @Nullable String value) {
            if (!transition.isIncluded()) {
                set(transition.element, attribute, value);
            }
        }

        /**
         * The connectors are relative to their states. If the size of a state is changed, they have to stay at the border.
         */
        private void scaleConnectors(@NotNull StateNode parent, @NotNull Map<StateNode, PosAndBounds> newPositions) {
            if (parent.initial != null) {
                scaleTargets(parent, parent.initial, newPositions);
            }
            for (StateNode state : parent.children) {
                for (TransitionNode transition : state.transitions) {
                    Point2D.Float source = transition.getSourcePosition();
                    if (source != null) {
                        set(transition, GraphExtension.ATTR_SOURCE_POS,
                                PosAndBounds.toXml(List.of(scale(source, state, newPositions))));
                    }
                    scaleTargets(parent, transition, newPositions);
                }
            }
        }

        private void scaleTargets(@NotNull StateNode parent, @NotNull TransitionNode transition,
                                  @NotNull Map<StateNode, PosAndBounds> newPositions) {
            List<Point2D.Float> positions = transition.getTargetPositions();
            if (!positions.isEmpty()) {
                List<String> ids = transition.getData().targets();
                List<Point2D.Float> scaled = new ArrayList<>();
                for (int i = 0; i < ids.size(); ++i) {
                    scaled.add(scale(positions.get(i), parent.getChildWith(states.get(ids.get(i))), newPositions));
                }
                set(transition, GraphExtension.ATTR_TARGET_POS, PosAndBounds.toXml(scaled));
            }
        }

        private static @NotNull Point2D.Float scale(@NotNull Point2D.Float point, @Nullable StateNode state,
                                                    @NotNull Map<StateNode, PosAndBounds> newPositions) {
            PosAndBounds newPosition = state == null ? null : newPositions.get(state);
            PosAndBounds old = state == null ? null : state.getPosition();
            return newPosition == null || old == null ? point : old.scaleTo(newPosition.bounds(), point);
        }

        private @NotNull String getPrefix(@NotNull XmlElement element) {
            String prefix = element.findPrefix(GraphExtension.NAMESPACE);
            if (prefix != null) {
                return prefix;
            }
            // In a fragment, each state at the top level needs its own declaration.
            XmlElement declaring = element;
            while (declaring.parent != null && !declaring.parent.isVirtual()) {
                declaring = declaring.parent;
            }
            if (declaringElements.add(declaring)) {
                edits.setAttribute(declaring, "xmlns:" + getNewPrefix(), GraphExtension.NAMESPACE);
            }
            return getNewPrefix();
        }

        private @NotNull String getNewPrefix() {
            if (declaredPrefix == null) {
                declaredPrefix = GraphExtension.DEFAULT_PREFIX;
                // The prefix must not be used for something else anywhere.
                for (int i = 1; isUsedForOther(declaredPrefix); ++i) {
                    declaredPrefix = GraphExtension.DEFAULT_PREFIX + i;
                }
            }
            return declaredPrefix;
        }

        private boolean isUsedForOther(@NotNull String prefix) {
            return Pattern.compile("xmlns:" + prefix + "\\s*=\\s*[\"'](.*?)[\"']").matcher(xml.text).results()
                    .anyMatch(result -> !result.group(1).equals(GraphExtension.NAMESPACE));
        }

        /**
         * Gets the text of a layout attribute for a new state.
         */
        @NotNull String getAttribute(@NotNull XmlElement parent, @NotNull String attribute, @NotNull String value) {
            return (parent.isVirtual() ? "xmlns:" + getNewPrefix() + "=\"" + GraphExtension.NAMESPACE + "\" "
                    + getNewPrefix() : getPrefix(parent)) + ':' + attribute + "=\"" + value + '"';
        }
    }

    /**
     * Stores the positions of states, start nodes and control points.
     */
    public void setPositions(@NotNull DiagramLayout layout) throws DocumentException {
        XmlEdits edits = new XmlEdits(xml);
        new LayoutEdits(edits).setAll(layout);
        apply(edits);
    }

    /**
     * Removes the stored layout of one diagram. The diagrams of the inner states are not changed.
     *
     * @param parent The state whose inner states are shown by the diagram.
     */
    public void removeLayout(@NotNull StateNode parent) throws DocumentException {
        XmlEdits edits = new XmlEdits(xml);
        LayoutEdits layout = new LayoutEdits(edits);
        layout.set(parent, GraphExtension.ATTR_START_POS, null);
        List<TransitionNode> transitions = new ArrayList<>();
        if (parent.initial != null) {
            transitions.add(parent.initial);
        }
        for (StateNode state : parent.children) {
            layout.set(state, GraphExtension.ATTR_POS, null);
            transitions.addAll(state.transitions);
        }
        for (TransitionNode transition : transitions) {
            layout.set(transition, GraphExtension.ATTR_SOURCE_POS, null);
            layout.set(transition, GraphExtension.ATTR_TARGET_POS, null);
            layout.set(transition, GraphExtension.ATTR_PATH_CONTROL_POS, null);
        }
        apply(edits);
    }

    /**
     * Stores the position of the source connector.
     */
    public void setSourcePosition(@NotNull TransitionNode transition, @NotNull Point2D.Float position)
            throws DocumentException {
        setTransitionLayout(transition, GraphExtension.ATTR_SOURCE_POS, List.of(position));
    }

    /**
     * Stores the positions of all target connectors.
     */
    public void setTargetPositions(@NotNull TransitionNode transition, @NotNull List<Point2D.Float> positions)
            throws DocumentException {
        setTransitionLayout(transition, GraphExtension.ATTR_TARGET_POS, positions);
    }

    /**
     * Stores the control points.
     *
     * @param points The points. Empty to use the default form.
     */
    public void setControlPoints(@NotNull TransitionNode transition, @NotNull List<Point2D.Float> points)
            throws DocumentException {
        setTransitionLayout(transition, GraphExtension.ATTR_PATH_CONTROL_POS, points);
    }

    private void setTransitionLayout(@NotNull TransitionNode transition, @NotNull String attribute,
                                     @NotNull List<Point2D.Float> points)
            throws DocumentException {
        checkOwn(transition);
        XmlEdits edits = new XmlEdits(xml);
        new LayoutEdits(edits).set(transition, attribute, points.isEmpty() ? null : PosAndBounds.toXml(points));
        apply(edits);
    }

    private void checkNewId(@NotNull String id) throws DocumentException {
        if (!ID.matcher(id).matches()) {
            throw new DocumentException("\"" + id + "\" is no valid name for a state");
        }
        if (states.containsKey(id)) {
            throw new DocumentException("The state \"" + id + "\" already exists");
        }
    }

    /**
     * Renames a state and all references to it, except the ones in expressions and scripts.
     *
     * @param position The new position or null to keep it.
     * @see #isUsedInExpressions(String)
     */
    public void renameState(@NotNull StateNode state, @NotNull String newId, @Nullable PosAndBounds position)
            throws DocumentException {
        checkOwn(state);
        checkNewId(newId);
        XmlEdits edits = new XmlEdits(xml);
        edits.setAttribute(state.element, "id", newId);
        if (position != null) {
            new LayoutEdits(edits).setAll(new DiagramLayout(Map.of(state, position), Map.of(), Map.of()));
        }
        String oldId = state.getId();
        if (oldId != null) {
            changeReferences(root, edits, id -> id.equals(oldId) ? newId : id);
            changeDoneEvents(root, edits, oldId, newId);
        }
        apply(edits);
    }

    /**
     * Changes the ids in all "initial" and "target" attributes. Transitions without a remaining target are removed.
     *
     * @param change Returns the new id or null to remove it.
     */
    private static void changeReferences(@NotNull StateNode state, @NotNull XmlEdits edits,
                                         @NotNull Function<String, @Nullable String> change) {
        List<String> initialIds = state.getInitialIds();
        List<String> newInitialIds = changeIds(initialIds, change);
        if (!initialIds.equals(newInitialIds) && !state.isIncluded()) {
            edits.setAttribute(state.element, "initial", newInitialIds.isEmpty() ? null : String.join(" ", newInitialIds));
        }
        if (state.initial != null && !state.initial.isIncluded()) {
            changeTargets(state.initial, state.initial.element.parent, edits, change);
        }
        for (TransitionNode transition : getOwnTransitions(state)) {
            changeTargets(transition, transition.element, edits, change);
        }
        for (StateNode child : state.children) {
            changeReferences(child, edits, change);
        }
    }

    private static @NotNull List<TransitionNode> getOwnTransitions(@NotNull StateNode state) {
        return state.transitions.stream().filter(transition -> !transition.isIncluded()).toList();
    }

    private static void changeTargets(@NotNull TransitionNode transition, @NotNull XmlElement removedElement,
                                      @NotNull XmlEdits edits, @NotNull Function<String, @Nullable String> change) {
        List<String> targets = transition.getData().targets();
        List<String> newTargets = changeIds(targets, change);
        if (targets.equals(newTargets)) {
            return;
        }
        if (newTargets.isEmpty()) {
            edits.remove(removedElement);
            return;
        }
        edits.setAttribute(transition.element, "target", String.join(" ", newTargets));
        if (targets.size() != newTargets.size()) {
            removeTargetLayout(transition, edits);
        }
    }

    private static void removeTargetLayout(@NotNull TransitionNode transition, @NotNull XmlEdits edits) {
        for (String attribute : List.of(GraphExtension.ATTR_TARGET_POS, GraphExtension.ATTR_PATH_CONTROL_POS)) {
            XmlAttribute old = transition.element.getAttribute(GraphExtension.NAMESPACE, attribute);
            if (old != null) {
                edits.setAttribute(transition.element, old.name(), null);
            }
        }
    }

    private static @NotNull List<String> changeIds(@NotNull List<String> ids,
                                                   @NotNull Function<String, @Nullable String> change) {
        return ids.stream().map(change).filter(Objects::nonNull).toList();
    }

    /**
     * The runtime creates an event with the id if a state is done.
     */
    private static void changeDoneEvents(@NotNull StateNode state, @NotNull XmlEdits edits, @NotNull String oldId,
                                         @NotNull String newId) {
        String oldEvent = DONE_STATE + oldId;
        for (TransitionNode transition : getOwnTransitions(state)) {
            List<String> events = transition.getData().events();
            List<String> newEvents = events.stream()
                    .map(event -> event.equals(oldEvent) || event.equals(oldEvent + ".") || event.equals(oldEvent + ".*")
                            ? DONE_STATE + newId + event.substring(oldEvent.length()) : event)
                    .toList();
            if (!events.equals(newEvents)) {
                edits.setAttribute(transition.element, "event", String.join(" ", newEvents));
            }
        }
        for (StateNode child : state.children) {
            changeDoneEvents(child, edits, oldId, newId);
        }
    }

    /**
     * Checks if an id is used by the function "In" somewhere. These references are not changed automatically.
     */
    public boolean isUsedInExpressions(@NotNull String id) {
        return Pattern.compile("\\bIn\\s*\\(\\s*(['\"]|&apos;|&quot;)" + Pattern.quote(id) + "(['\"]|&apos;|&quot;)")
                .matcher(xml.text).find();
    }

    /**
     * Adds a state.
     *
     * @param position The position or null.
     * @param others   The positions of the other states that have to be stored too.
     */
    public void addState(@NotNull StateNode parent, @NotNull String id, @NotNull StateType type,
                         @Nullable PosAndBounds position, @NotNull DiagramLayout others)
            throws DocumentException {
        checkOwn(parent);
        checkNewId(id);
        if (!parent.canHaveChildren()) {
            throw new DocumentException("\"" + parent.getDisplayName() + "\" can't contain other states");
        }
        checkParent(type, parent);
        XmlEdits edits = new XmlEdits(xml);
        LayoutEdits layout = new LayoutEdits(edits);
        layout.setAll(others);
        String attributes = " id=\"" + id + '"';
        if (type == StateType.DEEP_HISTORY) {
            attributes += " type=\"deep\"";
        }
        if (position != null) {
            attributes += ' ' + layout.getAttribute(parent.element, GraphExtension.ATTR_POS, position.toXml());
        }
        edits.append(parent.element, '<' + getName(parent.element, type.getElementName()) + attributes + "/>");
        apply(edits);
    }

    private static void checkParent(@NotNull StateType type, @NotNull StateNode parent) throws DocumentException {
        if (!type.isAllowedIn(parent)) {
            throw new DocumentException("The type \"" + type + "\" is not possible "
                    + (parent.getKind() == StateNode.Kind.SCXML ? "at the top level" : "inside a parallel state"));
        }
    }

    /**
     * Changes the type of a state. Its content is kept, only the initial state is removed if the new type can't have one.
     *
     * @throws DocumentException If the new type is not possible at this place or can't have the content of the state.
     */
    public void changeType(@NotNull StateNode state, @NotNull StateType type) throws DocumentException {
        if (state.getType() == type) {
            return;
        }
        if (state.getParent() == null) {
            throw new DocumentException("The type of the state machine itself can't be changed");
        }
        checkOwn(state);
        checkParent(type, state.getParent());
        XmlEdits edits = new XmlEdits(xml);
        List<XmlElement> content = new ArrayList<>(state.element.children);
        if (type.getKind() != StateNode.Kind.STATE) {
            edits.setAttribute(state.element, "initial", null);
            for (XmlElement child : state.element.children) {
                // Executable content must not get lost
                if ("initial".equals(getScxmlName(child))
                        && child.children.stream().allMatch(transition -> transition.children.isEmpty())) {
                    edits.remove(child);
                    content.remove(child);
                }
            }
        }
        String wrong = content.stream().map(ScxmlDocument::getScxmlName)
                .filter(name -> !name.isEmpty() && !name.equals(INCLUDE) && !CONTENT.get(type.getKind()).contains(name))
                .distinct().map(name -> '<' + name + '>').collect(Collectors.joining(", "));
        if (!wrong.isEmpty()) {
            throw new DocumentException("The type \"" + type + "\" can't contain " + wrong);
        }
        if (type.getKind() == StateNode.Kind.HISTORY) {
            checkHistoryTransitions(state.transitions.stream().map(TransitionNode::getData).toList());
        }
        if (state.getKind() != type.getKind()) {
            edits.rename(state.element, getName(state.element, type.getElementName()));
        }
        edits.setAttribute(state.element, "type", type == StateType.DEEP_HISTORY ? "deep" : null);
        apply(edits);
    }

    private static void checkHistoryTransitions(@NotNull List<TransitionData> transitions) throws DocumentException {
        if (transitions.size() > 1) {
            throw new DocumentException("A history can only have one transition");
        }
        for (TransitionData data : transitions) {
            if (!data.events().isEmpty() || data.condition() != null || data.targets().isEmpty()) {
                throw new DocumentException("The transition of a history needs a target and can't have events or a condition");
            }
        }
    }

    /**
     * Sets the state that is entered with its parent.
     */
    public void setInitial(@NotNull StateNode state) throws DocumentException {
        StateNode parent = state.getParent();
        if (parent == null || parent.getKind() == StateNode.Kind.PARALLEL) {
            throw new DocumentException("Only one of several alternative states can be the initial one");
        }
        if (parent.isFragment()) {
            throw new DocumentException("The initial state is defined by the file that includes this one");
        }
        if (state.getId() == null) {
            throw new DocumentException("The initial state needs a name");
        }
        if (state.isInitial()) {
            return;
        }
        checkOwn(parent);
        if (parent.initial != null) {
            checkOwn(parent.initial);
        }
        XmlEdits edits = new XmlEdits(xml);
        if (parent.initial == null) {
            edits.setAttribute(parent.element, "initial", state.getId());
        } else {
            edits.setAttribute(parent.initial.element, "target", state.getId());
            removeTargetLayout(parent.initial, edits);
        }
        apply(edits);
    }

    private static @NotNull String getName(@NotNull XmlElement sibling, @NotNull String localName) {
        return sibling.getPrefix().isEmpty() ? localName : sibling.getPrefix() + ':' + localName;
    }

    /**
     * Removes a state with its transitions and all references to it. The inner states are moved to the parent.
     */
    public void removeState(@NotNull StateNode state) throws DocumentException {
        if (state.getParent() == null) {
            throw new DocumentException("The state machine itself can't be deleted");
        }
        checkOwn(state);
        List<StateNode> kept = state.children.stream()
                .filter(child -> child.getKind() != StateNode.Kind.HISTORY)
                // Not allowed there
                .filter(child -> child.getKind() != StateNode.Kind.FINAL
                        || state.getParent().getKind() != StateNode.Kind.PARALLEL)
                .toList();
        Set<String> removedIds = new HashSet<>();
        removedIds.add(state.getId());
        state.children.stream().filter(child -> !kept.contains(child)).map(StateNode::getId).forEach(removedIds::add);

        XmlEdits edits = new XmlEdits(xml);
        edits.replaceByChildren(state.element, kept.stream().map(StateNode::getOwnElement).distinct().toList());
        changeReferences(root, edits, id -> removedIds.contains(id) ? null : id);
        apply(edits);
    }

    /**
     * Removes several states, see {@link #removeState(StateNode)}. This is one step for {@link #undo()}.
     */
    public void removeStates(@NotNull Collection<StateNode> removed) throws DocumentException {
        // From the end to the start, so the paths of the remaining ones stay valid.
        List<List<Integer>> paths = removed.stream()
                .sorted(Comparator.comparingInt((StateNode state) -> state.element.start).reversed())
                .map(StateNode::getPath).toList();
        executeAsOneStep(() -> {
            for (List<Integer> path : paths) {
                removeState(root.find(path));
            }
        });
    }

    /**
     * Several changes that belong together.
     */
    @FunctionalInterface
    public interface Changes {
        void execute() throws DocumentException;
    }

    /**
     * Executes several changes as one step for {@link #undo()}. If one of them is not possible, nothing is changed.
     */
    public void executeAsOneStep(@NotNull Changes changes) throws DocumentException {
        XmlDocument oldXml = xml;
        List<XmlDocument> oldUndo = List.copyOf(undoStack);
        List<XmlDocument> oldRedo = List.copyOf(redoStack);
        try {
            changes.execute();
        } catch (DocumentException e) {
            setXml(oldXml);
            redoStack.clear();
            redoStack.addAll(oldRedo);
            throw e;
        } finally {
            undoStack.clear();
            undoStack.addAll(oldUndo);
        }
        if (xml != oldXml) {
            pushUndo(oldXml);
        }
    }

    /**
     * Creates a document that contains only the given states.
     *
     * @param copied    States with the same parent.
     * @param positions The positions for the copies, also for states without a stored position.
     * @return The text of the document, see {@link #paste}.
     */
    public @NotNull String copy(@NotNull Collection<StateNode> copied, @NotNull Map<StateNode, PosAndBounds> positions)
            throws DocumentException {
        if (copied.isEmpty()) {
            throw new DocumentException("No states are selected");
        }
        for (StateNode state : copied) {
            checkOwn(state);
        }
        StateNode parent = copied.iterator().next().getParent();
        List<StateNode> ordered = parent.children.stream().filter(copied::contains).toList();
        Set<XmlElement> elements = ordered.stream().map(state -> state.element).collect(Collectors.toSet());
        StringBuilder text = new StringBuilder("<").append(getName(parent.element, "scxml"));
        parent.element.getNamespaces().forEach((prefix, namespace) -> text.append(" xmlns")
                .append(prefix.isEmpty() ? "" : ":").append(prefix).append("=\"").append(XmlDocument.encode(namespace))
                .append('"'));
        text.append(" version=\"1.0\">\n").append(new ElementContent(xml, parent.element, elements::contains).getText())
                .append("\n</").append(getName(parent.element, "scxml")).append(">\n");

        ScxmlDocument copy = new ScxmlDocument(text.toString());
        Map<StateNode, PosAndBounds> newPositions = new HashMap<>();
        for (int i = 0; i < ordered.size(); ++i) {
            PosAndBounds position = positions.get(ordered.get(i));
            if (position != null) {
                newPositions.put(copy.root.children.get(i), position);
            }
        }
        copy.setPositions(new DiagramLayout(newPositions, Map.of(), Map.of()));
        return copy.getText();
    }

    /**
     * Adds the states of another document. If their names already exist, they get new ones.
     *
     * @param text     The SCXML text of the other document.
     * @param position The position for the upper left corner or null for a place beside the original ones.
     * @param others   The positions of the existing states that have to be stored too.
     */
    public @NotNull PasteResult paste(@NotNull StateNode parent, @NotNull String text, @Nullable Point2D.Float position,
                                      @NotNull DiagramLayout others)
            throws DocumentException {
        checkOwn(parent);
        ScxmlDocument source;
        try {
            source = new ScxmlDocument(text);
        } catch (DocumentException e) {
            throw new DocumentException("The clipboard contains no states", e);
        }
        if (source.root.children.isEmpty()) {
            throw new DocumentException("The clipboard contains no states");
        }
        for (StateNode state : source.root.children) {
            checkParent(state.getType(), parent);
        }
        Map<String, String> newNames = new TreeMap<>();
        for (String id : new TreeSet<>(source.states.keySet())) {
            if (states.containsKey(id)) {
                String newId = findNewId(id, source);
                newNames.put(id, newId);
                source.renameState(source.getState(id), newId, null);
            }
        }
        source.moveBy(getPasteOffset(source.root, parent, position, others));

        XmlEdits edits = new XmlEdits(xml);
        LayoutEdits layout = new LayoutEdits(edits);
        layout.setAll(others);
        source.addNamespaces(parent.element, layout);
        List<XmlElement> elements = source.root.children.stream().map(state -> state.element).toList();
        edits.append(parent.element, new ElementContent(source.xml, source.root.element, elements::contains).getText());
        apply(edits);
        return new PasteResult(elements.size(), newNames);
    }

    private @NotNull String findNewId(@NotNull String id, @NotNull ScxmlDocument source) {
        String base = id.replaceFirst("_\\d+$", "");
        int number = 2;
        while (states.containsKey(base + '_' + number) || source.states.containsKey(base + '_' + number)) {
            ++number;
        }
        return base + '_' + number;
    }

    private static @NotNull Point2D.Float getPasteOffset(@NotNull StateNode source, @NotNull StateNode parent,
                                                         @Nullable Point2D.Float position, @NotNull DiagramLayout others) {
        List<Point2D.Float> positions = source.children.stream().map(StateNode::getPosition).filter(Objects::nonNull)
                .map(PosAndBounds::position).toList();
        if (positions.isEmpty()) {
            return new Point2D.Float();
        }
        if (position != null) {
            return new Point2D.Float(position.x - (float) positions.stream().mapToDouble(p -> p.x).min().orElse(0),
                    position.y - (float) positions.stream().mapToDouble(p -> p.y).min().orElse(0));
        }
        List<Point2D.Float> existing = Stream.concat(parent.children.stream().map(StateNode::getPosition),
                        others.positions().values().stream()).filter(Objects::nonNull).map(PosAndBounds::position).toList();
        // The original states or older copies must not be covered completely.
        Point2D.Float offset = new Point2D.Float();
        Predicate<Point2D.Float> isUsed = p -> existing.stream()
                .anyMatch(other -> other.distance(p.x + offset.x, p.y + offset.y) < PASTE_DISTANCE / 2);
        while (positions.stream().anyMatch(isUsed)) {
            offset.x += PASTE_DISTANCE;
            offset.y += PASTE_DISTANCE;
        }
        return offset;
    }

    /**
     * Moves everything in the main diagram.
     */
    private void moveBy(@NotNull Point2D.Float offset) throws DocumentException {
        Map<StateNode, PosAndBounds> positions = new HashMap<>();
        Map<TransitionNode, List<Point2D.Float>> paths = new HashMap<>();
        for (StateNode state : root.children) {
            if (state.getPosition() != null) {
                Point2D.Float old = state.getPosition().position();
                positions.put(state, state.getPosition().moveTo(new Point2D.Float(old.x + offset.x, old.y + offset.y)));
            }
            for (TransitionNode transition : state.transitions) {
                if (!transition.getControlPoints().isEmpty()) {
                    paths.put(transition, transition.getControlPoints().stream()
                            .map(p -> new Point2D.Float(p.x + offset.x, p.y + offset.y)).toList());
                }
            }
        }
        setPositions(new DiagramLayout(positions, Map.of(), paths));
    }

    /**
     * Declares all namespaces at the states that are unknown or different at the new place.
     */
    private void addNamespaces(@NotNull XmlElement target, @NotNull LayoutEdits targetLayout) throws DocumentException {
        XmlEdits edits = new XmlEdits(xml);
        for (Map.Entry<String, String> namespace : xml.root.getNamespaces().entrySet()) {
            String prefix = namespace.getKey();
            String existing = target.getNamespace(prefix);
            boolean isKnown = namespace.getValue().equals(existing)
                    // Without any namespace, everything is handled as SCXML.
                    || prefix.isEmpty() && existing == null && NS_SCXML.equals(namespace.getValue())
                    || !prefix.isEmpty() && !xml.text.contains(prefix + ':')
                    || GraphExtension.NAMESPACE.equals(namespace.getValue()) && !target.isVirtual()
                    && prefix.equals(targetLayout.getPrefix(target));
            if (!isKnown) {
                String name = prefix.isEmpty() ? "xmlns" : "xmlns:" + prefix;
                for (StateNode state : root.children) {
                    if (state.element.getAttribute(name) == null) {
                        edits.setAttribute(state.element, name, namespace.getValue());
                    }
                }
            }
        }
        apply(edits);
    }

    private void checkTransition(@NotNull StateNode source, @NotNull TransitionData data,
                                 @NotNull List<String> oldTargets) throws DocumentException {
        if (data.events().isEmpty() && data.condition() == null && data.targets().isEmpty()) {
            throw new DocumentException("A transition needs an event, a condition or a target");
        }
        String unknown = data.targets().stream()
                // Existing targets are possibly declared in included files.
                .filter(id -> !states.containsKey(id) && !oldTargets.contains(id))
                .collect(Collectors.joining(", "));
        if (!unknown.isEmpty()) {
            throw new DocumentException("Unknown target: " + unknown);
        }
        if (source.getKind() == StateNode.Kind.SCXML || source.getKind() == StateNode.Kind.FINAL) {
            throw new DocumentException("\"" + source.getDisplayName() + "\" can't have transitions");
        }
        if (source.getKind() == StateNode.Kind.HISTORY) {
            checkHistoryTransitions(List.of(data));
        }
    }

    /**
     * Gets the names of the elements that are possible in the content of a state.
     *
     * @return Empty if the state can't have such content.
     */
    public static @NotNull Set<String> getContentElements(@NotNull StateNode state) {
        if (state.isFragment()) {
            // Depends on the place where it is included.
            return Set.of();
        }
        Set<String> names = new TreeSet<>(CONTENT.get(state.getKind()));
        names.removeAll(DIAGRAM_ELEMENTS);
        return names;
    }

    private @NotNull ElementContent getElementContent(@NotNull StateNode state) {
        // The included states are part of the diagram. Their order is important, so they must not be moved with the text.
        Set<XmlElement> includes = Stream.concat(state.children.stream().map(child -> child.include),
                state.transitions.stream().map(transition -> transition.include))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        return new ElementContent(xml, state.element,
                child -> !DIAGRAM_ELEMENTS.contains(getScxmlName(child)) && !includes.contains(child));
    }

    private @NotNull ElementContent getElementContent(@NotNull TransitionNode transition) {
        return new ElementContent(xml, transition.element, child -> true);
    }

    /**
     * Gets the XML text of all elements in a state that are not shown by the diagram, e.g. "onentry" or "datamodel".
     */
    public @NotNull String getContent(@NotNull StateNode state) {
        return getElementContent(state).getText();
    }

    /**
     * Gets the XML text of the executable content.
     */
    public @NotNull String getContent(@NotNull TransitionNode transition) {
        return getElementContent(transition).getText();
    }

    /**
     * Replaces the elements of {@link #getContent(StateNode)}.
     *
     * @throws DocumentException If the text is not correct or contains elements that are not possible.
     */
    public void setContent(@NotNull StateNode state, @NotNull String content) throws DocumentException {
        checkOwn(state);
        checkContent(state.element, content, getContentElements(state));
        XmlEdits edits = new XmlEdits(xml);
        getElementContent(state).replace(edits, content);
        apply(edits);
    }

    private static void checkContent(@NotNull XmlElement parent, @NotNull String content, @NotNull Set<String> allowed)
            throws DocumentException {
        String wrong = XmlDocument.parseContent(content, parent.getNamespaces()).root.children.stream()
                .map(ScxmlDocument::getScxmlName)
                .filter(name -> !name.isEmpty() && !name.equals(INCLUDE) && !allowed.contains(name))
                .distinct().map(name -> '<' + name + '>').collect(Collectors.joining(", "));
        if (!wrong.isEmpty()) {
            throw new DocumentException(wrong + " is not possible here. Possible elements: "
                    + String.join(", ", new TreeSet<>(allowed)));
        }
    }

    public void addTransition(@NotNull StateNode source, @NotNull TransitionData data) throws DocumentException {
        addTransition(source, data, "");
    }

    /**
     * Adds a transition.
     *
     * @param content The XML text of the executable content, possibly empty.
     */
    public void addTransition(@NotNull StateNode source, @NotNull TransitionData data, @NotNull String content)
            throws DocumentException {
        checkOwn(source);
        checkTransition(source, data, List.of());
        checkContent(source.element, content, EXECUTABLE_CONTENT);
        if (source.getKind() == StateNode.Kind.HISTORY && !source.transitions.isEmpty()) {
            throw new DocumentException("A history can only have one transition");
        }
        XmlEdits edits = new XmlEdits(xml);
        StringBuilder text = new StringBuilder("<").append(getName(source.element, "transition"));
        getAttributes(data).forEach(attribute -> {
            if (attribute.getValue() != null) {
                text.append(' ').append(attribute.getKey()).append("=\"").append(XmlDocument.encode(attribute.getValue()))
                        .append('"');
            }
        });
        if (content.isBlank()) {
            text.append("/>");
        } else {
            String indent = edits.getIndentStep();
            text.append(">\n").append(indent).append(edits.format(content.strip(), indent)).append("\n</")
                    .append(getName(source.element, "transition")).append('>');
        }
        if (!source.transitions.isEmpty()) {
            edits.insertBehind(source.transitions.getLast().getOwnElement(), text.toString());
        } else if (!source.children.isEmpty()) {
            edits.insertBefore(source.children.getFirst().getOwnElement(), text.toString());
        } else {
            edits.append(source.element, text.toString());
        }
        apply(edits);
    }

    /**
     * Gets all attributes, also the ones that are not set.
     */
    private static @NotNull List<Map.Entry<String, String>> getAttributes(@NotNull TransitionData data) {
        List<Map.Entry<String, String>> attributes = new ArrayList<>();
        attributes.add(new SimpleEntry<>("event", join(data.events())));
        attributes.add(new SimpleEntry<>("cond", data.condition()));
        attributes.add(new SimpleEntry<>("target", join(data.targets())));
        attributes.add(new SimpleEntry<>("type", data.internal() ? "internal" : null));
        return attributes;
    }

    private static @Nullable String join(@NotNull List<String> values) {
        return values.isEmpty() ? null : String.join(" ", values);
    }

    /**
     * Changes a transition. The executable content is kept.
     */
    public void changeTransition(@NotNull TransitionNode transition, @NotNull TransitionData data)
            throws DocumentException {
        checkOwn(transition);
        changeTransition(transition, data, getContent(transition));
    }

    /**
     * Changes a transition and its executable content.
     *
     * @param content The XML text of the executable content, possibly empty.
     */
    public void changeTransition(@NotNull TransitionNode transition, @NotNull TransitionData data,
                                 @NotNull String content) throws DocumentException {
        checkOwn(transition);
        TransitionData old = transition.getData();
        boolean isSameContent = content.equals(getContent(transition));
        if (old.equals(data) && isSameContent) {
            return;
        }
        if (transition == transition.getSource().initial) {
            throw new DocumentException("Initial transitions can't be changed here");
        }
        checkTransition(transition.getSource(), data, old.targets());
        XmlEdits edits = new XmlEdits(xml);
        for (Map.Entry<String, String> attribute : getAttributes(data)) {
            boolean isSameType = attribute.getKey().equals("type") && old.internal() == data.internal();
            if (!isSameType) {
                edits.setAttribute(transition.element, attribute.getKey(), attribute.getValue());
            }
        }
        if (!old.targets().equals(data.targets())) {
            removeTargetLayout(transition, edits);
        }
        if (!isSameContent) {
            checkContent(transition.element, content, EXECUTABLE_CONTENT);
            getElementContent(transition).replace(edits, content);
        }
        apply(edits);
    }

    public void removeTransition(@NotNull TransitionNode transition) throws DocumentException {
        if (transition == transition.getSource().initial) {
            throw new DocumentException("Initial transitions can't be deleted");
        }
        checkOwn(transition);
        XmlEdits edits = new XmlEdits(xml);
        edits.remove(transition.element);
        apply(edits);
    }
}
