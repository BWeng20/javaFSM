package com.bw.layout;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

import java.util.List;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;

public class StateLayouterTest {

    @DataProvider
    public Object[][] seeds() {
        Object[][] seeds = new Object[60][];
        for (int i = 0; i < seeds.length; i++) {
            seeds[i] = new Object[]{(long) i, 1 + i, i * 2};
        }
        return seeds;
    }

    private static LayoutGraph layout(LayoutGraph graph) {
        new StateLayouter().layout(graph);
        return graph;
    }

    @Test(dataProvider = "seeds")
    public void nodesNeverOverlap(long seed, int nodes, int edges) {
        LayoutGraph graph = layout(RandomGraphs.create(seed, nodes, edges, false));
        assertEquals(LayoutQuality.measure(graph).overlappingNodes(), 0);
    }

    @Test(dataProvider = "seeds")
    public void edgesOfTheSameLevelPassNoNodes(long seed, int nodes, int edges) {
        LayoutGraph graph = layout(RandomGraphs.create(seed, nodes, edges, true));
        assertEquals(LayoutQuality.measure(graph).passedNodes(), 0);
    }

    @Test(dataProvider = "seeds")
    public void edgesConnectTheBorders(long seed, int nodes, int edges) {
        for (LayoutEdge edge : layout(RandomGraphs.create(seed, nodes, edges, false)).getEdges()) {
            List<LayoutPoint> points = edge.getPoints();
            assertTrue(points.size() > 1, edge.toString());
            assertOnBorder(points.getFirst(), edge.getFrom(), edge);
            assertOnBorder(points.getLast(), edge.getTo(), edge);
        }
    }

    private static void assertOnBorder(LayoutPoint point, LayoutNode node, LayoutEdge edge) {
        int right = node.getX() + node.getWidth();
        int bottom = node.getY() + node.getHeight();
        boolean isInside = point.x() >= node.getX() && point.x() <= right && point.y() >= node.getY()
                && point.y() <= bottom;
        boolean isOnLine = point.x() == node.getX() || point.x() == right || point.y() == node.getY()
                || point.y() == bottom;
        assertTrue(isInside && isOnLine, point + " is not on the border of " + node + ", edge " + edge);
    }

    @Test(dataProvider = "seeds")
    public void resultIsRepeatable(long seed, int nodes, int edges) {
        LayoutGraph graph = layout(RandomGraphs.create(seed, nodes, edges, false));
        String expected = graph.getNodes() + " " + graph.getEdges();
        assertEquals(layout(graph).getNodes() + " " + graph.getEdges(), expected);
        graph = layout(RandomGraphs.create(seed, nodes, edges, false));
        assertEquals(graph.getNodes() + " " + graph.getEdges(), expected);
    }

    @Test
    public void emptyGraph() {
        LayoutGraph graph = layout(new LayoutGraph());
        assertEquals(graph.getRoot().getWidth(), 0);
        assertEquals(graph.getRoot().getHeight(), 0);
    }

    @Test
    public void childrenAreBelowTheContentOfTheParent() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode parent = graph.addNode("parent", null, 500, 33);
        LayoutNode child = graph.addNode("child", parent, 80, 40);
        layout(graph);
        assertEquals(child.getY(), parent.getY() + 33 + LayoutOptions.DEFAULT.padding());
        assertEquals(parent.getWidth(), 500);
        assertEquals(child.getX() - parent.getX(), (500 - 80) / 2);
    }

    @Test
    public void firstNodeOfALoopIsOnTop() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode a = graph.addNode("a", null, 80, 40);
        LayoutNode b = graph.addNode("b", null, 80, 40);
        LayoutNode c = graph.addNode("c", null, 80, 40);
        graph.addEdge(c, a);
        graph.addEdge(b, c);
        graph.addEdge(a, b);
        layout(graph);
        assertTrue(a.getY() < b.getY() && b.getY() < c.getY(), graph.getNodes().toString());
    }

    @Test
    public void chainIsAStraightLine() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode previous = graph.addNode("0", null, 80, 40);
        for (int i = 1; i < 5; i++) {
            LayoutNode node = graph.addNode("" + i, null, 80 + i * 10, 40);
            graph.addEdge(previous, node);
            previous = node;
        }
        layout(graph);
        for (LayoutEdge edge : graph.getEdges()) {
            assertEquals(edge.getPoints().size(), 2, edge.toString());
            assertEquals(edge.getPoints().get(0).x(), edge.getPoints().get(1).x(), edge.toString());
        }
    }

    @Test
    public void waypointsPassTheRowsBetween() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode a = graph.addNode("a", null, 80, 40);
        LayoutNode b = graph.addNode("b", null, 80, 40);
        LayoutNode c = graph.addNode("c", null, 80, 40);
        LayoutEdge next = graph.addEdge(a, b);
        graph.addEdge(b, c);
        LayoutEdge down = graph.addEdge(a, c);
        LayoutEdge up = graph.addEdge(c, a);
        layout(graph);
        assertEquals(next.getWaypoints(), List.of());
        assertEquals(down.getWaypoints().stream().map(LayoutPoint::y).toList(), List.of(b.getY(), b.getY() + 40));
        assertEquals(up.getWaypoints().stream().map(LayoutPoint::y).toList(), List.of(b.getY() + 40, b.getY()));
        assertTrue(up.getPoints().containsAll(up.getWaypoints()));
    }

    @Test
    public void unneededCrossingsAreRemoved() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode start = graph.addNode("start", null, 80, 40);
        LayoutNode[] upper = new LayoutNode[4];
        for (int i = 0; i < upper.length; i++) {
            upper[i] = graph.addNode("upper" + i, null, 80, 40);
            graph.addEdge(start, upper[i]);
        }
        for (int i = upper.length - 1; i >= 0; i--) {
            graph.addEdge(upper[i], graph.addNode("lower" + i, null, 80, 40));
        }
        layout(graph);
        assertEquals(LayoutQuality.measure(graph).crossings(), 0);
    }

    @Test
    public void longChainsAndDeepNestingArePossible() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode previous = null;
        for (int i = 0; i < 20000; i++) {
            LayoutNode node = graph.addNode("n" + i, null, 80, 40);
            if (previous != null) {
                graph.addEdge(previous, node);
            }
            previous = node;
        }
        LayoutNode parent = null;
        for (int i = 0; i < 1000; i++) {
            parent = graph.addNode("p" + i, parent, 80, 20);
        }
        layout(graph);
        assertTrue(previous.getY() > 20000 * 40);
        assertTrue(parent.getX() > 1000);
    }

    @Test
    public void illegalGraphsAreRejected() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode node = graph.addNode("a", null, 80, 40);
        LayoutNode other = new LayoutGraph().addNode("a", null, 80, 40);
        for (Runnable illegal : List.<Runnable>of(
                () -> graph.addNode("a", null, 80, 40),
                () -> graph.addNode(null, null, 80, 40),
                () -> graph.addNode("b", null, -1, 40),
                () -> graph.addNode("b", other, 80, 40),
                () -> graph.addEdge(node, other),
                () -> graph.addEdge(node, null),
                () -> graph.addEdge(graph.getRoot(), node),
                () -> new LayoutOptions(0, 1, 1, 1))) {
            org.testng.Assert.assertThrows(IllegalArgumentException.class, illegal::run);
        }
        assertEquals(graph.getNodes().size(), 1);
        assertEquals(graph.getEdges().size(), 0);
    }

    @Test
    public void firstNodeIsAlwaysOnTop() {
        LayoutGraph graph = new LayoutGraph();
        LayoutNode first = graph.addNode("first", null, 80, 40);
        LayoutNode next = graph.addNode("next", null, 80, 40);
        // Both can't be reached from the first one.
        LayoutNode before = graph.addNode("before", null, 80, 40);
        LayoutNode history = graph.addNode("history", null, 80, 40);
        graph.addEdge(first, next);
        graph.addEdge(before, history);
        LayoutEdge edge = graph.addEdge(history, first);
        layout(graph);
        assertTrue(first.getY() < next.getY() && first.getY() < history.getY(), "" + graph.getNodes());
        assertTrue(first.getY() <= before.getY(), "" + graph.getNodes());
        // The edge keeps its direction.
        assertEquals(edge.getPoints().getFirst().y(), history.getY());
        assertEquals(edge.getPoints().getLast().y(), first.getY() + first.getHeight());
    }
}
