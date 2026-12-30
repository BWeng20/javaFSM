package com.bw.fsm.ui;

import org.jetbrains.annotations.NotNull;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Insets;
import java.awt.LayoutManager;

import javax.swing.SwingUtilities;

/**
 * Arranges the diagram and its controls. The controls are below the diagram. If this would leave not enough height for the
 * diagram, they are placed beside it, e.g. in the wide and low panels of an IDE.
 */
class ChartLayout implements LayoutManager {

    /**
     * Smaller diagrams are not useful.
     */
    private static final int MINIMAL_CHART_WIDTH = 200;
    private static final int MINIMAL_CHART_HEIGHT = 100;

    /**
     * Below the diagram is the normal position, if it has at least this height.
     */
    private static final int GOOD_CHART_HEIGHT = 250;

    private final Component chart;
    private final Component controls;
    private boolean isBeside;

    ChartLayout(@NotNull Component chart, @NotNull Component controls) {
        this.chart = chart;
        this.controls = controls;
    }

    @Override
    public void addLayoutComponent(String name, Component component) {
        // The components are already known.
    }

    @Override
    public void removeLayoutComponent(Component component) {
        // Not needed
    }

    @Override
    public Dimension preferredLayoutSize(Container parent) {
        Dimension chartSize = chart.getPreferredSize();
        Dimension controlSize = controls.getPreferredSize();
        return addInsets(parent, Math.max(chartSize.width, controlSize.width), chartSize.height + controlSize.height);
    }

    @Override
    public Dimension minimumLayoutSize(Container parent) {
        Dimension size = new Dimension(controls.getMinimumSize().width, controls.getPreferredSize().height);
        return isBeside ? addInsets(parent, size.width, Math.max(MINIMAL_CHART_HEIGHT, size.height))
                : addInsets(parent, Math.max(MINIMAL_CHART_WIDTH, size.width), MINIMAL_CHART_HEIGHT + size.height);
    }

    private static @NotNull Dimension addInsets(@NotNull Container parent, int width, int height) {
        Insets insets = parent.getInsets();
        return new Dimension(width + insets.left + insets.right, height + insets.top + insets.bottom);
    }

    @Override
    public void layoutContainer(Container parent) {
        Insets insets = parent.getInsets();
        int width = parent.getWidth() - insets.left - insets.right;
        int height = parent.getHeight() - insets.top - insets.bottom;
        Dimension size = controls.getPreferredSize();
        boolean oldIsBeside = isBeside;
        isBeside = height - size.height < GOOD_CHART_HEIGHT && width - size.width >= MINIMAL_CHART_WIDTH;
        if (isBeside) {
            chart.setBounds(insets.left, insets.top, width - size.width, height);
            controls.setBounds(insets.left + width - size.width, insets.top, size.width, height);
        } else {
            int chartHeight = Math.max(0, height - size.height);
            chart.setBounds(insets.left, insets.top, width, chartHeight);
            controls.setBounds(insets.left, insets.top + chartHeight, width, size.height);
        }
        if (isBeside != oldIsBeside) {
            // The minimum size is different now.
            SwingUtilities.invokeLater(parent::revalidate);
        }
    }
}
