package com.bw.fsm.editor.document;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A state of the edited file. Only valid until the document is changed.
 */
public final class StateNode {

    /**
     * The kind of state.
     */
    public enum Kind {
        /**
         * The document itself.
         */
        SCXML,
        STATE,
        PARALLEL,
        FINAL,
        HISTORY
    }

    final XmlElement element;
    final List<StateNode> children = new ArrayList<>();
    final List<TransitionNode> transitions = new ArrayList<>();
    TransitionNode initial;
    private final StateNode parent;
    private final Kind kind;

    StateNode(XmlElement element, Kind kind, StateNode parent) {
        this.element = element;
        this.kind = kind;
        this.parent = parent;
    }

    /**
     * Gets the id. States without id are allowed.
     *
     * @return The id or null.
     */
    public String getId() {
        return kind == Kind.SCXML ? null : element.getValue("id");
    }

    /**
     * Gets the text to show.
     */
    public String getDisplayName() {
        String name = kind == Kind.SCXML ? element.getValue("name") : getId();
        return name == null ? "" : name;
    }

    public Kind getKind() {
        return kind;
    }

    /**
     * True for a history that restores all levels of inner states.
     */
    public boolean isDeepHistory() {
        return kind == Kind.HISTORY && "deep".equals(element.getValue("type"));
    }

    /**
     * Gets the parent. Null for the document itself.
     */
    public StateNode getParent() {
        return parent;
    }

    /**
     * Gets the inner states in document order.
     */
    public List<StateNode> getChildren() {
        return Collections.unmodifiableList(children);
    }

    /**
     * Gets the transitions of this state, without the initial one.
     */
    public List<TransitionNode> getTransitions() {
        return Collections.unmodifiableList(transitions);
    }

    /**
     * Gets the transition of the "initial" element.
     *
     * @return null if there is no such element.
     */
    public TransitionNode getInitial() {
        return initial;
    }

    /**
     * Gets the ids of the "initial" attribute.
     */
    public List<String> getInitialIds() {
        return ScxmlDocument.split(element.getValue("initial"));
    }

    /**
     * True if this state can contain other states.
     */
    public boolean canHaveChildren() {
        return kind != Kind.FINAL && kind != Kind.HISTORY;
    }

    /**
     * Gets the stored position.
     *
     * @return null if nothing is stored.
     */
    public PosAndBounds getPosition() {
        return getLayout(GraphExtension.ATTR_POS);
    }

    /**
     * Gets the stored position of the start node inside this state.
     *
     * @return null if nothing is stored.
     */
    public PosAndBounds getStartPosition() {
        return getLayout(GraphExtension.ATTR_START_POS);
    }

    private PosAndBounds getLayout(String attribute) {
        XmlAttribute value = element.getAttribute(GraphExtension.NAMESPACE, attribute);
        return value == null ? null : PosAndBounds.parse(value.value());
    }

    @Override
    public String toString() {
        return kind + " " + getDisplayName();
    }
}
