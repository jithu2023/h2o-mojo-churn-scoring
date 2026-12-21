package com.jithumon.churn.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jithumon.churn.scoring.MojoScorer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;

@Configuration
public class ScoringConfig {

    private static final Logger log = LoggerFactory.getLogger(ScoringConfig.class);

    /** Loaded once at startup: a missing or corrupt MOJO fails fast instead of on the first request. */
    @Bean
    public MojoScorer mojoScorer(ModelProperties props) throws IOException {
        MojoScorer scorer = MojoScorer.load(Path.of(props.path()), props.positiveClass());
        log.info("Loaded MOJO {} ({}) from {}", scorer.modelId(), scorer.modelCategory(), props.path());
        return scorer;
    }

    @Bean
    public JsonNode modelCard(ObjectMapper mapper) throws IOException {
        try (InputStream in = new ClassPathResource("model_card.json").getInputStream()) {
            return mapper.readTree(in);
        }
    }

    /** Readiness only turns green once the model is in memory. */
    @Bean
    public HealthIndicator modelHealth(MojoScorer scorer) {
        return () -> Health.up()
                .withDetail("modelId", scorer.modelId())
                .withDetail("features", scorer.featureNames().length)
                .build();
    }
}
