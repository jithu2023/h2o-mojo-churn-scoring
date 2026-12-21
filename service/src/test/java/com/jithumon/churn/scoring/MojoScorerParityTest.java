package com.jithumon.churn.scoring;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Training/serving skew check: every held-out row in parity_fixture.csv was scored
 * inside the H2O cluster at training time. The MOJO served by this service must
 * reproduce those probabilities exactly.
 */
class MojoScorerParityTest {

    private static final Set<String> CATEGORICAL = Set.of("city_tier", "channel", "risk_profile", "kyc_status");
    private static final double TOLERANCE = 1e-9;

    private static MojoScorer scorer;

    @BeforeAll
    static void loadModel() throws Exception {
        scorer = MojoScorer.load(Path.of(System.getProperty("churn.model.path")), "yes");
    }

    @Test
    void mojoMatchesInClusterScoringOnHeldOutRows() throws Exception {
        int rows = 0;
        double maxDiff = 0;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("/parity_fixture.csv"), StandardCharsets.UTF_8))) {
            String[] header = in.readLine().split(",");
            String line;
            while ((line = in.readLine()) != null) {
                String[] values = line.split(",");
                Map<String, Object> row = new HashMap<>();
                double expected = Double.NaN;
                for (int i = 0; i < header.length; i++) {
                    switch (header[i]) {
                        case "churned_90d" -> { }
                        case "expected_p_yes" -> expected = Double.parseDouble(values[i]);
                        default -> row.put(header[i],
                                CATEGORICAL.contains(header[i]) ? values[i] : Double.parseDouble(values[i]));
                    }
                }
                maxDiff = Math.max(maxDiff, Math.abs(scorer.score(row).probability() - expected));
                rows++;
            }
        }
        assertThat(rows).isEqualTo(300);
        assertThat(maxDiff).isLessThan(TOLERANCE);
    }

    @Test
    void unseenCategoricalLevelIsReportedNotRejected() throws Exception {
        MojoScorer.Score score = scorer.score(Map.of(
                "channel", "telegram",
                "kyc_status", "verified",
                "tenure_months", 24));
        assertThat(score.unknownCategories()).containsExactly("channel");
        assertThat(score.probability()).isBetween(0.0, 1.0);
    }

    @Test
    void exposesTrainingFeatureOrder() {
        assertThat(List.of(scorer.featureNames()))
                .hasSize(16)
                .startsWith("tenure_months", "age")
                .contains("missed_sips_6m", "kyc_status");
    }
}
