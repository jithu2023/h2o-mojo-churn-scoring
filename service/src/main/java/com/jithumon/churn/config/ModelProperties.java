package com.jithumon.churn.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * @param path          location of the MOJO zip (env MODEL_PATH in containers)
 * @param positiveClass response level treated as "churn"
 * @param threshold     optional override of the decision threshold; when null the
 *                      max-F1 threshold from model_card.json is used
 * @param maxBatchSize  upper bound on rows per batch request
 */
@Validated
@ConfigurationProperties(prefix = "churn.model")
public record ModelProperties(
        @NotBlank String path,
        @NotBlank String positiveClass,
        @DecimalMin("0.0") @DecimalMax("1.0") Double threshold,
        int maxBatchSize) {
}
