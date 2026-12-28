package com.bw.layout;

import static org.testng.Assert.assertEquals;

import java.util.List;
import org.testng.annotations.Test;

public class LayoutQualityTest {

    private final LayoutGraph graph = new LayoutGraph();

    private LayoutNode add(String id, LayoutNode parent, int x, int y, int width, int height) {
        LayoutNode node = graph.addNode(id, parent, 0, 0);
        node.x = x;
        node.y = y;
        node.width = width;
        node.height = height;
        return node;
    }

    private void connect(LayoutNode from, LayoutNode to, LayoutPoint... points) {
        graph.addEdge(from, to).points = List.of(points);
    }

    @Test
    public void problemsAreCounted() {
        graph.getRoot().width = 1000;
        graph.getRoot().height = 1000;
        LayoutNode a = add("a", null, 0, 0, 100, 100);
        LayoutNode b = add("b", null, 0, 200, 100, 100);
        LayoutNode outer = add("outer", null, 0, 120, 100, 60);
        add("inner", outer, 10, 130, 80, 40);
        // Passes "outer" with "inner".
        connect(a, b, new LayoutPoint(50, 100), new LayoutPoint(50, 200));
        // Follows the border of "outer".
        connect(a, b, new LayoutPoint(100, 100), new LayoutPoint(100, 200));
        assertEquals(LayoutQuality.measure(graph), new LayoutQuality(0, 1, 0));

        // Crosses both edges and passes only "inner", as it starts at "outer".
        connect(outer, b, new LayoutPoint(0, 150), new LayoutPoint(120, 150), new LayoutPoint(120, 250),
                new LayoutPoint(100, 250));
        assertEquals(LayoutQuality.measure(graph), new LayoutQuality(0, 2, 2));

        // Overlaps "a" and is not completely inside the root.
        add("c", null, 90, 90, 1000, 20);
        assertEquals(LayoutQuality.measure(graph).overlappingNodes(), 2);
    }
}
