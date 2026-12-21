package com.jithumon.churn.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.jithumon.churn.api.InvestorFeatures;
import com.jithumon.churn.api.PredictionResponse;
import com.jithumon.churn.config.ModelProperties;
import com.jithumon.churn.scoring.MojoScorer;
import hex.genmodel.easy.exception.PredictException;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ChurnService {

    /** At or above this probability an investor is HIGH risk regardless of the F1 threshold. */
    static final double HIGH_RISK_PROBABILITY = 0.5;

    private final MojoScorer scorer;
    private final double threshold;
    private final int maxBatchSize;
    private final Timer scoringTimer;
    private final MeterRegistry registry;

    public ChurnService(MojoScorer scorer,
                        JsonNode modelCard,
                        ModelProperties props,
                        MeterRegistry registry) {
        this.scorer = scorer;
        // An explicit DECISION_THRESHOLD wins; otherwise use the max-F1 threshold
        // chosen on the held-out test set at training time.
        this.threshold = props.threshold() != null
                ? props.threshold()
                : modelCard.path("test_metrics").path("f1_threshold").asDouble(0.5);
        this.maxBatchSize = props.maxBatchSize();
        this.registry = registry;
        this.scoringTimer = Timer.builder("churn.scoring.latency")
                .description("Time to score one investor with the MOJO")
                .publishPercentiles(0.5, 0.95, 0.99)
                .register(registry);
    }

    public PredictionResponse predict(InvestorFeatures investor) throws PredictException {
        MojoScorer.Score score;
        Timer.Sample sample = Timer.start(registry);
        try {
            score = scorer.score(investor.toFeatureMap());
        } finally {
            sample.stop(scoringTimer);
        }
        String band = band(score.probability());
        registry.counter("churn.predictions", "band", band).increment();

        List<String> warnings = score.unknownCategories().stream()
                .map(col -> "Unseen value for '" + col + "' was scored as missing")
                .toList();
        return new PredictionResponse(
                score.probability(),
                score.probability() >= threshold,
                band,
                threshold,
                scorer.modelId(),
                warnings);
    }

    public List<PredictionResponse> predictBatch(List<InvestorFeatures> investors) throws PredictException {
        if (investors.size() > maxBatchSize) {
            throw new IllegalArgumentException(
                    "Batch of " + investors.size() + " exceeds the limit of " + maxBatchSize);
        }
        List<PredictionResponse> out = new ArrayList<>(investors.size());
        for (InvestorFeatures investor : investors) {
            out.add(predict(investor));
        }
        return out;
    }

    String band(double probability) {
        if (probability >= HIGH_RISK_PROBABILITY) {
            return "HIGH";
        }
        return probability >= threshold ? "MEDIUM" : "LOW";
    }
}
