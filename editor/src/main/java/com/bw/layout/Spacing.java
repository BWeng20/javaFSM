package com.bw.layout;

import org.jetbrains.annotations.NotNull;

/**
 * Places neighbours close to their wanted positions.
 */
final class Spacing {

    private Spacing() {
    }

    /**
     * Moves the positions as little as needed to get the distances. The order is kept.
     *
     * @param positions The wanted positions, replaced by the result.
     * @param distances The minimal distance of each position to the previous one. The first is not used.
     */
    static void spread(double @NotNull [] positions, double @NotNull [] distances) {
        int n = positions.length;
        double[] right = positions.clone();
        double[] left = positions.clone();
        for (int i = 1; i < n; i++) {
            right[i] = Math.max(right[i], right[i - 1] + distances[i]);
        }
        for (int i = n - 2; i >= 0; i--) {
            left[i] = Math.min(left[i], left[i + 1] - distances[i + 1]);
        }
        // Both keep the distances, so the mean does too.
        for (int i = 0; i < n; i++) {
            positions[i] = (left[i] + right[i]) / 2;
        }
    }
}
