package com.bw.fsm.editor.document;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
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
    @Nullable TransitionNode initial;
    /**
     * The include element in the document that contains this state. Null if it is part of the document itself.
     */
    final @Nullable XmlElement include;
    private final @Nullable Path includedPath;
    private final @Nullable StateNode parent;
    private final Kind kind;

    /**
     * @param includedPath The file that contains the element or null if this is the document itself.
     */
    StateNode(@NotNull XmlElement element, @NotNull Kind kind, @Nullable StateNode parent, @Nullable XmlElement include,
              @Nullable Path includedPath) {
        this.element = element;
        this.include = include;
        this.includedPath = includedPath;
        this.kind = kind;
        this.parent = parent;
    }

    /**
     * True if this state is part of an included file. It can't be changed.
     */
    public boolean isIncluded() {
        return include != null;
    }

    /**
     * Gets the path of the included file, as it is written in the document.
     *
     * @return null if this is part of the document itself.
     */
    public @Nullable String getIncludedFile() {
        return include == null ? null : include.getValue("href");
    }

    /**
     * Gets the file that really contains this state, also if it is included by another included file.
     *
     * @return null if this is part of the document itself.
     */
    public @Nullable Path getIncludedPath() {
        return includedPath;
    }

    /**
     * True for the root of a file without an &lt;scxml> element, that is made to be included by others.
     */
    public boolean isFragment() {
        return element.isVirtual();
    }

    /**
     * Gets the element that represents this state in the document.
     */
    @NotNull XmlElement getOwnElement() {
        return include == null ? element : include;
    }

    /**
     * Gets the position of the start tag in the text of the document. For an included state, this is the tag that
     * includes it.
     */
    public @NotNull TextRange getTextRange() {
        return TextRange.of(getOwnElement());
    }

    /**
     * Searches the innermost state that contains a position in the text of the document. Included states are ignored.
     *
     * @return This state if no inner one contains the position.
     */
    public @NotNull StateNode findStateAt(int offset) {
        for (StateNode child : children) {
            if (child.include == null && child.element.contains(offset)) {
                return child.findStateAt(offset);
            }
        }
        return this;
    }

    /**
     * Gets the transition of this state that contains a position in the text of the document.
     *
     * @return null if there is none. Included transitions are ignored.
     */
    public @Nullable TransitionNode getTransitionAt(int offset) {
        return transitions.stream().filter(transition -> !transition.isIncluded()
                && transition.getOwnElement().contains(offset)).findFirst().orElse(null);
    }

    /**
     * Gets the id. States without id are allowed.
     *
     * @return The id or null.
     */
    public @Nullable String getId() {
        return kind == Kind.SCXML ? null : element.getValue("id");
    }

    /**
     * Gets the text to show.
     */
    public @NotNull String getDisplayName() {
        String name = kind == Kind.SCXML ? element.getValue("name") : getId();
        return name == null ? "" : name;
    }

    public @NotNull Kind getKind() {
        return kind;
    }

    /**
     * Gets the type. Null for the document itself.
     */
    public @Nullable StateType getType() {
        return switch (kind) {
            case SCXML -> null;
            case STATE -> StateType.STATE;
            case PARALLEL -> StateType.PARALLEL;
            case FINAL -> StateType.FINAL;
            case HISTORY -> isDeepHistory() ? StateType.DEEP_HISTORY : StateType.SHALLOW_HISTORY;
        };
    }

    /**
     * True if only this state is entered with the parent.
     */
    public boolean isInitial() {
        // The initial state of a fragment is defined by the file that includes it.
        if (parent == null || parent.kind == Kind.PARALLEL || parent.isFragment()) {
            return false;
        }
        List<String> ids = parent.initial == null ? parent.getInitialIds() : parent.initial.getData().targets();
        if (ids.isEmpty()) {
            return this == parent.children.stream().filter(child -> child.kind != Kind.HISTORY).findFirst().orElse(null);
        }
        return ids.equals(List.of(getId() == null ? "" : getId()));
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
    public @Nullable StateNode getParent() {
        return parent;
    }

    /**
     * Gets the indices of this state and its parents in their parents, from outside to inside.
     */
    public @NotNull List<Integer> getPath() {
        List<Integer> path = new ArrayList<>();
        for (StateNode node = this; node.parent != null; node = node.parent) {
            path.addFirst(node.parent.children.indexOf(node));
        }
        return path;
    }

    /**
     * Finds an inner state by its path.
     *
     * @return null if there is no such state.
     */
    public @Nullable StateNode find(@NotNull List<Integer> path) {
        StateNode state = this;
        for (int index : path) {
            if (index >= state.children.size()) {
                return null;
            }
            state = state.children.get(index);
        }
        return state;
    }

    /**
     * Gets the inner states in document order.
     */
    public @NotNull List<StateNode> getChildren() {
        return Collections.unmodifiableList(children);
    }

    /**
     * Finds the inner state that is or contains another state.
     *
     * @return null if the other state is outside of this one or null.
     */
    public @Nullable StateNode getChildWith(@Nullable StateNode target) {
        StateNode child = target;
        while (child != null && child.parent != this) {
            child = child.parent;
        }
        return child;
    }

    /**
     * Gets the transitions of this state, without the initial one.
     */
    public @NotNull List<TransitionNode> getTransitions() {
        return Collections.unmodifiableList(transitions);
    }

    /**
     * Gets the transition of the "initial" element.
     *
     * @return null if there is no such element.
     */
    public @Nullable TransitionNode getInitial() {
        return initial;
    }

    /**
     * Gets the ids of the "initial" attribute.
     */
    public @NotNull List<String> getInitialIds() {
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
    public @Nullable PosAndBounds getPosition() {
        return getLayout(GraphExtension.ATTR_POS);
    }

    /**
     * Gets the stored position of the start node inside this state.
     *
     * @return null if nothing is stored.
     */
    public @Nullable PosAndBounds getStartPosition() {
        return getLayout(GraphExtension.ATTR_START_POS);
    }

    private @Nullable PosAndBounds getLayout(@NotNull String attribute) {
        XmlAttribute value = element.getAttribute(GraphExtension.NAMESPACE, attribute);
        return value == null ? null : PosAndBounds.parse(value.value());
    }

    @Override
    public String toString() {
        return kind + " " + getDisplayName();
    }
}
