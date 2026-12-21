package com.jithumon.churn.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One investor, as the model sees them. Field names match the training columns
 * one-to-one (JSON is snake_case), so {@link #toFeatureMap()} is the only place the API and model meet.
 */
public record InvestorFeatures(
        @NotNull @Min(1) @Max(600) Integer tenureMonths,
        @NotNull @Min(18) @Max(100) Integer age,
        @NotBlank String cityTier,
        @NotBlank String channel,
        @NotBlank String riskProfile,
        @NotBlank String kycStatus,
        @NotNull @PositiveOrZero Integer activeSips,
        @NotNull @PositiveOrZero Double monthlySipAmount,
        @NotNull @Min(0) @Max(6) @JsonProperty("missed_sips_6m") Integer missedSips6m,
        @NotNull @Min(1) Integer numFunds,
        @NotNull @PositiveOrZero Double portfolioValue,
        @NotNull Double xirrPct,
        @NotNull @PositiveOrZero Double maxDrawdownPct,
        @NotNull @PositiveOrZero @JsonProperty("app_logins_30d") Integer appLogins30d,
        @NotNull @PositiveOrZero @JsonProperty("support_tickets_90d") Integer supportTickets90d,
        @NotNull @PositiveOrZero @JsonProperty("redemption_requests_90d") Integer redemptionRequests90d) {

    public Map<String, Object> toFeatureMap() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("tenure_months", tenureMonths);
        m.put("age", age);
        m.put("city_tier", cityTier);
        m.put("channel", channel);
        m.put("risk_profile", riskProfile);
        m.put("kyc_status", kycStatus);
        m.put("active_sips", activeSips);
        m.put("monthly_sip_amount", monthlySipAmount);
        m.put("missed_sips_6m", missedSips6m);
        m.put("num_funds", numFunds);
        m.put("portfolio_value", portfolioValue);
        m.put("xirr_pct", xirrPct);
        m.put("max_drawdown_pct", maxDrawdownPct);
        m.put("app_logins_30d", appLogins30d);
        m.put("support_tickets_90d", supportTickets90d);
        m.put("redemption_requests_90d", redemptionRequests90d);
        return m;
    }
}
