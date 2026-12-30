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
 * diagram, they are placed beside it, e.g. in the wide and low panels of an IDE. There, they are narrow if the height is
 * sufficient.
 */
class ChartLayout implements LayoutManager {

    /**
     * Controls that can be arranged in a wide and low or in a narrow and high form.
     */
    interface Controls {
        void setNarrow(boolean narrow);

        /**
         * Gets the size for one of the arrangements, also if it is not the current one.
         */
        @NotNull Dimension getPreferredSize(boolean narrow);
    }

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
    private final Controls arrangement;
    private boolean isBeside;

    <T extends Component & Controls> ChartLayout(@NotNull Component chart, @NotNull T controls) {
        this.chart = chart;
        this.controls = controls;
        this.arrangement = controls;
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
        if (isBeside) {
            Insets insets = parent.getInsets();
            Dimension wide = arrangement.getPreferredSize(false);
            if (fitsBeside(parent.getWidth() - insets.left - insets.right, wide)) {
                // The wide form is used if the height is reduced.
                size.height = Math.min(size.height, wide.height);
            }
        }
        return isBeside ? addInsets(parent, size.width, Math.max(MINIMAL_CHART_HEIGHT, size.height))
                : addInsets(parent, Math.max(MINIMAL_CHART_WIDTH, size.width), MINIMAL_CHART_HEIGHT + size.height);
    }

    private static boolean fitsBeside(int width, @NotNull Dimension controlSize) {
        return width - controlSize.width >= MINIMAL_CHART_WIDTH;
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
        boolean oldIsBeside = isBeside;
        Dimension wide = arrangement.getPreferredSize(false);
        Dimension narrow = arrangement.getPreferredSize(true);
        isBeside = height - wide.height < GOOD_CHART_HEIGHT && fitsBeside(width, narrow);
        arrangement.setNarrow(isBeside && (narrow.height <= height || !fitsBeside(width, wide)));
        Dimension size = controls.getPreferredSize();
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
