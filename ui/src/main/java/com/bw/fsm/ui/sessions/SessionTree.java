package com.bw.fsm.ui.sessions;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import org.netbeans.swing.outline.DefaultOutlineModel;
import org.netbeans.swing.outline.Outline;
import org.openide.util.Lookup;

import javax.swing.ListSelectionModel;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.io.Serial;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Shows sessions, invoked sessions are below their parent.
 */
public class SessionTree extends Outline {

    @Serial
    private static final long serialVersionUID = 1L;

    static {
        // The table loads its icons with the context class loader of the thread that needs one first. In a plug-in, this
        // loader doesn't know the table, and it can't be shown without the icons.
        Thread thread = Thread.currentThread();
        ClassLoader contextLoader = thread.getContextClassLoader();
        thread.setContextClassLoader(Outline.class.getClassLoader());
        try {
            Lookup.getDefault();
        } finally {
            thread.setContextClassLoader(contextLoader);
        }
    }

    private final transient Map<Integer, DefaultMutableTreeNode> nodes = new HashMap<>();
    private final DefaultMutableTreeNode root = new DefaultMutableTreeNode();
    private final DefaultTreeModel treeModel = new DefaultTreeModel(root);
    private transient @Nullable TraceSession selected;
    private @Nullable Integer awaitedId;

    /**
     * @param selectionListener Gets the selected session or null.
     */
    public SessionTree(@NotNull Consumer<TraceSession> selectionListener) {
        setModel(DefaultOutlineModel.createOutlineModel(treeModel, new SessionRowModel(), false, "Session"));
        setRootVisible(false);
        setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        getSelectionModel().addListSelectionListener(event -> {
            TraceSession session = findSelected();
            if (!event.getValueIsAdjusting() && session != selected) {
                selected = session;
                selectionListener.accept(session);
            }
        });
    }

    private @Nullable TraceSession findSelected() {
        int row = getSelectedRow();
        return row >= 0 && getValueAt(row, 0) instanceof DefaultMutableTreeNode node
                && node.getUserObject() instanceof TraceSession session ? session : null;
    }

    /**
     * Gets the selected session or null.
     */
    public @Nullable TraceSession getSelected() {
        return selected;
    }

    /**
     * Shows other sessions. The selection is kept if there is still a session with the same id.
     */
    public void setSessions(@NotNull Collection<TraceSession> sessions) {
        Integer selectedId = selected == null ? null : selected.getId();
        root.removeAllChildren();
        nodes.clear();
        treeModel.nodeStructureChanged(root);
        sessions.forEach(this::insert);
        if (awaitedId != null && nodes.containsKey(awaitedId)) {
            selectSession(awaitedId);
        } else if (selectedId != null && nodes.containsKey(selectedId)) {
            select(nodes.get(selectedId));
        } else if (!sessions.isEmpty()) {
            select((DefaultMutableTreeNode) root.getFirstChild());
        }
    }

    /**
     * Selects a session. If it is still unknown, it will be selected as soon as it is added.
     */
    public void selectSession(int id) {
        DefaultMutableTreeNode node = nodes.get(id);
        awaitedId = node == null ? id : null;
        if (node != null) {
            select(node);
        }
    }

    /**
     * Adds a session. It is selected if it is the first one or if it was awaited.
     */
    public void addSession(@NotNull TraceSession session) {
        DefaultMutableTreeNode node = insert(session);
        if (selected == null || Integer.valueOf(session.getId()).equals(awaitedId)) {
            awaitedId = null;
            select(node);
        }
    }

    private @NotNull DefaultMutableTreeNode insert(@NotNull TraceSession session) {
        DefaultMutableTreeNode node = new DefaultMutableTreeNode(session);
        // The parent is possibly already removed.
        DefaultMutableTreeNode parent = nodes.getOrDefault(session.getParentId(), root);
        nodes.put(session.getId(), node);
        treeModel.insertNodeInto(node, parent, parent.getChildCount());
        expandPath(new TreePath(parent.getPath()));
        return node;
    }

    /**
     * Removes a session. Its children are kept as top-level sessions.
     */
    public void removeSession(@NotNull TraceSession session) {
        DefaultMutableTreeNode node = nodes.remove(session.getId());
        if (node != null) {
            while (node.getChildCount() > 0) {
                DefaultMutableTreeNode child = (DefaultMutableTreeNode) node.getFirstChild();
                treeModel.removeNodeFromParent(child);
                treeModel.insertNodeInto(child, root, root.getChildCount());
            }
            treeModel.removeNodeFromParent(node);
        }
    }

    private void select(@NotNull DefaultMutableTreeNode node) {
        for (int row = 0; row < getRowCount(); row++) {
            if (getValueAt(row, 0) == node) {
                setRowSelectionInterval(row, row);
                scrollRectToVisible(getCellRect(row, 0, true));
                return;
            }
        }
    }
}
