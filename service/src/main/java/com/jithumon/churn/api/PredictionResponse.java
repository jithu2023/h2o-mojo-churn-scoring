package com.jithumon.churn.api;

import java.util.List;

/**
 * @param churnProbability  P(investor stops all SIPs within 90 days)
 * @param churnRisk         true when the probability crosses the decision threshold
 * @param riskBand          LOW / MEDIUM / HIGH, for a retention team to act on
 * @param threshold         the threshold used for {@code churnRisk}
 * @param warnings          e.g. categorical values the model never saw in training
 */
public record PredictionResponse(
        double churnProbability,
        boolean churnRisk,
        String riskBand,
        double threshold,
        String modelId,
        List<String> warnings) {
}
