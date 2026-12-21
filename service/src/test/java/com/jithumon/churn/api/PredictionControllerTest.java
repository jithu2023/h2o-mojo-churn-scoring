package com.jithumon.churn.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PredictionControllerTest {

    /** Long-tenure, engaged investor with a verified KYC. */
    static final String LOYAL = """
            {"tenure_months": 72, "age": 38, "city_tier": "tier1", "channel": "app",
             "risk_profile": "moderate", "kyc_status": "verified", "active_sips": 4,
             "monthly_sip_amount": 15000, "missed_sips_6m": 0, "num_funds": 6,
             "portfolio_value": 1450000, "xirr_pct": 14.2, "max_drawdown_pct": 6.1,
             "app_logins_30d": 18, "support_tickets_90d": 0, "redemption_requests_90d": 0}
            """;

    /** Missing SIPs, redeeming, KYC on hold: the signals the model ranks highest. */
    static final String AT_RISK = """
            {"tenure_months": 5, "age": 26, "city_tier": "tier3", "channel": "distributor",
             "risk_profile": "conservative", "kyc_status": "on_hold", "active_sips": 1,
             "monthly_sip_amount": 1000, "missed_sips_6m": 4, "num_funds": 1,
             "portfolio_value": 4200, "xirr_pct": -3.5, "max_drawdown_pct": 21.0,
             "app_logins_30d": 0, "support_tickets_90d": 3, "redemption_requests_90d": 2}
            """;

    @Autowired
    MockMvc mvc;

    @Test
    void scoresALoyalInvestorAsLowRisk() throws Exception {
        mvc.perform(post("/api/v1/predictions").contentType(MediaType.APPLICATION_JSON).content(LOYAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.churn_risk").value(false))
                .andExpect(jsonPath("$.risk_band").value("LOW"))
                .andExpect(jsonPath("$.warnings", hasSize(0)));
    }

    @Test
    void scoresAnAtRiskInvestorAsHighRisk() throws Exception {
        mvc.perform(post("/api/v1/predictions").contentType(MediaType.APPLICATION_JSON).content(AT_RISK))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.churn_risk").value(true))
                .andExpect(jsonPath("$.risk_band").value("HIGH"));
    }

    @Test
    void warnsOnAnUnseenCategoryInsteadOfFailing() throws Exception {
        String newChannel = LOYAL.replace("\"app\"", "\"whatsapp\"");
        mvc.perform(post("/api/v1/predictions").contentType(MediaType.APPLICATION_JSON).content(newChannel))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warnings", hasSize(1)));
    }

    @Test
    void rejectsInvalidInputWithProblemDetails() throws Exception {
        String negativeAge = LOYAL.replace("\"age\": 38", "\"age\": -1");
        mvc.perform(post("/api/v1/predictions").contentType(MediaType.APPLICATION_JSON).content(negativeAge))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.age").exists());
    }

    @Test
    void scoresABatch() throws Exception {
        String batch = "{\"investors\": [" + LOYAL + "," + AT_RISK + "]}";
        mvc.perform(post("/api/v1/predictions/batch").contentType(MediaType.APPLICATION_JSON).content(batch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[1].risk_band").value("HIGH"));
    }

    @Test
    void servesTheModelCard() throws Exception {
        mvc.perform(get("/api/v1/model"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.features", hasSize(16)))
                .andExpect(jsonPath("$.test_metrics.auc").isNumber());
    }

    @Test
    void reportsHealthOnceTheModelIsLoaded() throws Exception {
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk());
    }
}
