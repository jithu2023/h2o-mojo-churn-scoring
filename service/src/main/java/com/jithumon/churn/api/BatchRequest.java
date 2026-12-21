package com.jithumon.churn.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

public record BatchRequest(@NotEmpty List<@Valid InvestorFeatures> investors) {
}
