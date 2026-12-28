package com.bw.fsm.editor.document;

import java.awt.geom.Point2D;
import java.util.AbstractMap.SimpleEntry;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * An SCXML text that can be changed.<br>
 * Each change creates new nodes, the old ones can't be used anymore.
 */
public final class ScxmlDocument {

    private static final String NS_SCXML = "http://www.w3.org/2005/07/scxml";
    private static final Pattern ID = Pattern.compile("[\\p{L}_][\\p{L}\\p{M}\\p{N}._-]*");
    private static final String DONE_STATE = "done.state.";
    private static final int MAX_UNDO = 200;
    /**
     * The elements that are possible inside of states.
     */
    private static final Map<StateNode.Kind, Set<String>> CONTENT = Map.of(
            StateNode.Kind.STATE, Set.of("onentry", "onexit", "transition", "initial", "state", "parallel", "final",
                    "history", "datamodel", "invoke"),
            StateNode.Kind.PARALLEL, Set.of("onentry", "onexit", "transition", "state", "parallel", "history",
                    "datamodel", "invoke"),
            StateNode.Kind.FINAL, Set.of("onentry", "onexit", "donedata"),
            StateNode.Kind.HISTORY, Set.of("transition"));

    private XmlDocument xml;
    private StateNode root;
    private final Map<String, StateNode> states = new HashMap<>();
    private String savedText;

    private final Deque<XmlDocument> undoStack = new ArrayDeque<>();
    private final Deque<XmlDocument> redoStack = new ArrayDeque<>();

    /**
     * Reads a document.
     *
     * @param text The SCXML text, without byte order mark.
     * @throws DocumentException If the text is no SCXML.
     */
    public ScxmlDocument(String text) throws DocumentException {
        setXml(new XmlDocument(text));
        savedText = text;
    }

    private void setXml(XmlDocument newXml) throws DocumentException {
        if (!"scxml".equals(getScxmlName(newXml.root))) {
            throw new DocumentException("The root element is no <scxml>");
        }
        xml = newXml;
        states.clear();
        root = readState(newXml.root, StateNode.Kind.SCXML, null);
    }

    /**
     * Same rules as in the runtime: elements without a prefix are always handled as SCXML.
     *
     * @return The name without prefix or an empty string for elements of other namespaces.
     */
    private static String getScxmlName(XmlElement element) {
        String prefix = element.getPrefix();
        return prefix.isEmpty() || NS_SCXML.equals(element.getNamespace(prefix)) ? element.getLocalName() : "";
    }

    private StateNode readState(XmlElement element, StateNode.Kind kind, StateNode parent) {
        StateNode state = new StateNode(element, kind, parent);
        if (state.getId() != null) {
            states.putIfAbsent(state.getId(), state);
        }
        for (XmlElement child : element.children) {
            switch (getScxmlName(child)) {
                case "state" -> state.children.add(readState(child, StateNode.Kind.STATE, state));
                case "parallel" -> state.children.add(readState(child, StateNode.Kind.PARALLEL, state));
                case "final" -> state.children.add(readState(child, StateNode.Kind.FINAL, state));
                case "history" -> state.children.add(readState(child, StateNode.Kind.HISTORY, state));
                case "transition" -> state.transitions.add(new TransitionNode(child, state));
                case "initial" -> {
                    for (XmlElement transition : child.children) {
                        if (state.initial == null && "transition".equals(getScxmlName(transition))) {
                            state.initial = new TransitionNode(transition, state);
                        }
                    }
                }
                default -> {
                    // Not part of the diagram
                }
            }
        }
        return state;
    }

    static List<String> split(String list) {
        return list == null || list.isBlank() ? List.of() : List.of(list.trim().split("\\s+"));
    }

    public String getText() {
        return xml.text;
    }

    /**
     * Gets the node of the document itself, it contains all others.
     */
    public StateNode getRoot() {
        return root;
    }

    /**
     * Gets the ids of all states, in no specific order.
     */
    public Set<String> getStateIds() {
        return Collections.unmodifiableSet(states.keySet());
    }

    /**
     * Finds a state by its id.
     *
     * @return null if there is no such state.
     */
    public StateNode getState(String id) {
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

    private void restore(Deque<XmlDocument> from, Deque<XmlDocument> to) {
        XmlDocument current = xml;
        try {
            setXml(from.pop());
        } catch (DocumentException e) {
            throw new IllegalStateException(e);
        }
        to.push(current);
    }

    private void apply(XmlEdits edits) throws DocumentException {
        String text = edits.apply();
        if (text.equals(xml.text)) {
            return;
        }
        XmlDocument old = xml;
        setXml(new XmlDocument(text));
        undoStack.push(old);
        if (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    /**
     * Collects layout attributes. The namespace is only declared if it is needed.
     */
    private final class LayoutEdits {

        private final XmlEdits edits;
        private String declaredPrefix;

        LayoutEdits(XmlEdits edits) {
            this.edits = edits;
        }

        void set(XmlElement element, String attribute, String value) {
            XmlAttribute old = element.getAttribute(GraphExtension.NAMESPACE, attribute);
            if (old != null) {
                edits.setAttribute(element, old.name(), value);
            } else if (value != null) {
                edits.setAttribute(element, getPrefix(element) + ':' + attribute, value);
            }
        }

        void setAll(DiagramLayout layout) {
            layout.positions().forEach((state, position) ->
                    set(state.element, GraphExtension.ATTR_POS, position.toXml()));
            layout.startPositions().forEach((state, position) ->
                    set(state.element, GraphExtension.ATTR_START_POS, position.toXml()));
            layout.paths().forEach((transition, points) ->
                    set(transition.element, GraphExtension.ATTR_PATH_CONTROL_POS, PosAndBounds.toXml(points)));
        }

        private String getPrefix(XmlElement element) {
            String prefix = element.findPrefix(GraphExtension.NAMESPACE);
            if (prefix != null) {
                return prefix;
            }
            if (declaredPrefix == null) {
                declaredPrefix = GraphExtension.DEFAULT_PREFIX;
                // The prefix must not be used for something else anywhere.
                for (int i = 1; xml.text.contains("xmlns:" + declaredPrefix); ++i) {
                    declaredPrefix = GraphExtension.DEFAULT_PREFIX + i;
                }
                edits.setAttribute(xml.root, "xmlns:" + declaredPrefix, GraphExtension.NAMESPACE);
            }
            return declaredPrefix;
        }
    }

    /**
     * Stores the positions of states, start nodes and control points.
     */
    public void setPositions(DiagramLayout layout) throws DocumentException {
        XmlEdits edits = new XmlEdits(xml);
        new LayoutEdits(edits).setAll(layout);
        apply(edits);
    }

    /**
     * Removes the stored layout of one diagram. The diagrams of the inner states are not changed.
     *
     * @param parent The state whose inner states are shown by the diagram.
     */
    public void removeLayout(StateNode parent) throws DocumentException {
        XmlEdits edits = new XmlEdits(xml);
        LayoutEdits layout = new LayoutEdits(edits);
        layout.set(parent.element, GraphExtension.ATTR_START_POS, null);
        List<TransitionNode> transitions = new ArrayList<>();
        if (parent.initial != null) {
            transitions.add(parent.initial);
        }
        for (StateNode state : parent.children) {
            layout.set(state.element, GraphExtension.ATTR_POS, null);
            transitions.addAll(state.transitions);
        }
        for (TransitionNode transition : transitions) {
            layout.set(transition.element, GraphExtension.ATTR_SOURCE_POS, null);
            layout.set(transition.element, GraphExtension.ATTR_TARGET_POS, null);
            layout.set(transition.element, GraphExtension.ATTR_PATH_CONTROL_POS, null);
        }
        apply(edits);
    }

    /**
     * Stores the position of the source connector.
     */
    public void setSourcePosition(TransitionNode transition, Point2D.Float position) throws DocumentException {
        setTransitionLayout(transition, GraphExtension.ATTR_SOURCE_POS, List.of(position));
    }

    /**
     * Stores the positions of all target connectors.
     */
    public void setTargetPositions(TransitionNode transition, List<Point2D.Float> positions) throws DocumentException {
        setTransitionLayout(transition, GraphExtension.ATTR_TARGET_POS, positions);
    }

    /**
     * Stores the control points.
     *
     * @param points The points. Empty to use the default form.
     */
    public void setControlPoints(TransitionNode transition, List<Point2D.Float> points) throws DocumentException {
        setTransitionLayout(transition, GraphExtension.ATTR_PATH_CONTROL_POS, points);
    }

    private void setTransitionLayout(TransitionNode transition, String attribute, List<Point2D.Float> points)
            throws DocumentException {
        XmlEdits edits = new XmlEdits(xml);
        new LayoutEdits(edits).set(transition.element, attribute, points.isEmpty() ? null : PosAndBounds.toXml(points));
        apply(edits);
    }

    private void checkNewId(String id) throws DocumentException {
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
    public void renameState(StateNode state, String newId, PosAndBounds position) throws DocumentException {
        checkNewId(newId);
        XmlEdits edits = new XmlEdits(xml);
        edits.setAttribute(state.element, "id", newId);
        if (position != null) {
            new LayoutEdits(edits).set(state.element, GraphExtension.ATTR_POS, position.toXml());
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
    private static void changeReferences(StateNode state, XmlEdits edits, Function<String, String> change) {
        List<String> initialIds = state.getInitialIds();
        List<String> newInitialIds = changeIds(initialIds, change);
        if (!initialIds.equals(newInitialIds)) {
            edits.setAttribute(state.element, "initial", newInitialIds.isEmpty() ? null : String.join(" ", newInitialIds));
        }
        if (state.initial != null) {
            changeTargets(state.initial, state.initial.element.parent, edits, change);
        }
        for (TransitionNode transition : state.transitions) {
            changeTargets(transition, transition.element, edits, change);
        }
        for (StateNode child : state.children) {
            changeReferences(child, edits, change);
        }
    }

    private static void changeTargets(TransitionNode transition, XmlElement removedElement, XmlEdits edits,
                                      Function<String, String> change) {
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

    private static void removeTargetLayout(TransitionNode transition, XmlEdits edits) {
        for (String attribute : List.of(GraphExtension.ATTR_TARGET_POS, GraphExtension.ATTR_PATH_CONTROL_POS)) {
            XmlAttribute old = transition.element.getAttribute(GraphExtension.NAMESPACE, attribute);
            if (old != null) {
                edits.setAttribute(transition.element, old.name(), null);
            }
        }
    }

    private static List<String> changeIds(List<String> ids, Function<String, String> change) {
        return ids.stream().map(change).filter(Objects::nonNull).toList();
    }

    /**
     * The runtime creates an event with the id if a state is done.
     */
    private static void changeDoneEvents(StateNode state, XmlEdits edits, String oldId, String newId) {
        String oldEvent = DONE_STATE + oldId;
        for (TransitionNode transition : state.transitions) {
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
    public boolean isUsedInExpressions(String id) {
        return Pattern.compile("\\bIn\\s*\\(\\s*(['\"]|&apos;|&quot;)" + Pattern.quote(id) + "(['\"]|&apos;|&quot;)")
                .matcher(xml.text).find();
    }

    /**
     * Adds a state.
     *
     * @param position The position or null.
     * @param others   The positions of the other states that have to be stored too.
     */
    public void addState(StateNode parent, String id, StateType type, PosAndBounds position, DiagramLayout others)
            throws DocumentException {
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
            attributes += ' ' + layout.getPrefix(parent.element) + ':' + GraphExtension.ATTR_POS + "=\""
                    + position.toXml() + '"';
        }
        edits.append(parent.element, '<' + getName(parent.element, type.getElementName()) + attributes + "/>");
        apply(edits);
    }

    private static void checkParent(StateType type, StateNode parent) throws DocumentException {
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
    public void changeType(StateNode state, StateType type) throws DocumentException {
        if (state.getType() == type) {
            return;
        }
        if (state.getParent() == null) {
            throw new DocumentException("The type of the state machine itself can't be changed");
        }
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
                .filter(name -> !name.isEmpty() && !CONTENT.get(type.getKind()).contains(name))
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

    private static void checkHistoryTransitions(List<TransitionData> transitions) throws DocumentException {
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
    public void setInitial(StateNode state) throws DocumentException {
        StateNode parent = state.getParent();
        if (parent == null || parent.getKind() == StateNode.Kind.PARALLEL) {
            throw new DocumentException("Only one of several alternative states can be the initial one");
        }
        if (state.getId() == null) {
            throw new DocumentException("The initial state needs a name");
        }
        if (state.isInitial()) {
            return;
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

    private static String getName(XmlElement sibling, String localName) {
        return sibling.getPrefix().isEmpty() ? localName : sibling.getPrefix() + ':' + localName;
    }

    /**
     * Removes a state with its transitions and all references to it. The inner states are moved to the parent.
     */
    public void removeState(StateNode state) throws DocumentException {
        if (state.getParent() == null) {
            throw new DocumentException("The state machine itself can't be deleted");
        }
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
        edits.replaceByChildren(state.element, kept.stream().map(child -> child.element).toList());
        changeReferences(root, edits, id -> removedIds.contains(id) ? null : id);
        apply(edits);
    }

    private void checkTransition(StateNode source, TransitionData data, List<String> oldTargets) throws DocumentException {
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

    public void addTransition(StateNode source, TransitionData data) throws DocumentException {
        checkTransition(source, data, List.of());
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
        text.append("/>");
        if (!source.transitions.isEmpty()) {
            edits.insertBehind(source.transitions.getLast().element, text.toString());
        } else if (!source.children.isEmpty()) {
            edits.insertBefore(source.children.getFirst().element, text.toString());
        } else {
            edits.append(source.element, text.toString());
        }
        apply(edits);
    }

    /**
     * Gets all attributes, also the ones that are not set.
     */
    private static List<Map.Entry<String, String>> getAttributes(TransitionData data) {
        List<Map.Entry<String, String>> attributes = new ArrayList<>();
        attributes.add(new SimpleEntry<>("event", join(data.events())));
        attributes.add(new SimpleEntry<>("cond", data.condition()));
        attributes.add(new SimpleEntry<>("target", join(data.targets())));
        attributes.add(new SimpleEntry<>("type", data.internal() ? "internal" : null));
        return attributes;
    }

    private static String join(List<String> values) {
        return values.isEmpty() ? null : String.join(" ", values);
    }

    /**
     * Changes a transition. The executable content is kept.
     */
    public void changeTransition(TransitionNode transition, TransitionData data) throws DocumentException {
        TransitionData old = transition.getData();
        if (old.equals(data)) {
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
        apply(edits);
    }

    public void removeTransition(TransitionNode transition) throws DocumentException {
        if (transition == transition.getSource().initial) {
            throw new DocumentException("Initial transitions can't be deleted");
        }
        XmlEdits edits = new XmlEdits(xml);
        edits.remove(transition.element);
        apply(edits);
    }
}
