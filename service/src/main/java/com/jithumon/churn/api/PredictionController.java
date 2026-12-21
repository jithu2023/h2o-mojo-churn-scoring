package com.jithumon.churn.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.jithumon.churn.service.ChurnService;
import hex.genmodel.easy.exception.PredictException;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
public class PredictionController {

    private final ChurnService churnService;
    private final JsonNode modelCard;

    public PredictionController(ChurnService churnService, JsonNode modelCard) {
        this.churnService = churnService;
        this.modelCard = modelCard;
    }

    @PostMapping("/predictions")
    public PredictionResponse predict(@Valid @RequestBody InvestorFeatures investor) throws PredictException {
        return churnService.predict(investor);
    }

    @PostMapping("/predictions/batch")
    public List<PredictionResponse> predictBatch(@Valid @RequestBody BatchRequest request) throws PredictException {
        return churnService.predictBatch(request.investors());
    }

    /** Model card: algorithm, test metrics, threshold, feature schema and importance. */
    @GetMapping("/model")
    public JsonNode model() {
        return modelCard;
    }
}
