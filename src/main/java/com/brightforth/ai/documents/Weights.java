package com.brightforth.ai.documents;

import java.util.List;

/** How much of a table's width each column should get. */
final class Weights {
    private Weights() {
    }

    static float[] of(DocSpec.Section s) {
        float[] weights = new float[s.columns().size()];
        for (int i = 0; i < weights.length; i++) {
            int longest = s.columns().get(i).length();
            for (List<String> row : s.rows()) {
                longest = Math.max(longest, row.get(i).length());
            }
            weights[i] = Math.max(5, Math.min(34, longest)) + 2;
        }
        return weights;
    }
}
