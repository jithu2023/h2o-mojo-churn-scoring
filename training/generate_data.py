"""Generate a synthetic mutual-fund investor dataset for SIP churn prediction.

The data is synthetic: no real investor records are used. Feature names and
ranges mirror what a retail mutual-fund platform tracks (SIP behaviour,
portfolio performance, engagement, KYC status), and the label is drawn from a
logistic model over those features plus noise, so the relationships are
learnable but not trivially separable.

Label: churned_90d = 1 if the investor stops all SIPs / redeems fully within
the next 90 days.
"""

from __future__ import annotations

import argparse
from pathlib import Path

import numpy as np
import pandas as pd

CITY_TIERS = ["tier1", "tier2", "tier3"]
CHANNELS = ["app", "web", "distributor"]
RISK_PROFILES = ["conservative", "moderate", "aggressive"]
KYC_STATUS = ["verified", "pending_rekyc", "on_hold"]


def generate(n_rows: int, seed: int) -> pd.DataFrame:
    rng = np.random.default_rng(seed)

    tenure_months = rng.gamma(shape=2.2, scale=14.0, size=n_rows).clip(1, 180).round()
    active_sips = rng.poisson(lam=2.0, size=n_rows).clip(0, 12)
    monthly_sip_amount = np.where(
        active_sips > 0,
        rng.lognormal(mean=8.3, sigma=0.7, size=n_rows).round(-2).clip(500, 200_000),
        0,
    )
    missed_sips_6m = rng.binomial(n=6, p=rng.beta(1.2, 8.0, size=n_rows)) * (active_sips > 0)
    portfolio_value = (
        monthly_sip_amount * tenure_months * rng.uniform(0.8, 1.4, size=n_rows)
        + rng.lognormal(mean=10.0, sigma=1.4, size=n_rows) * rng.binomial(1, 0.35, size=n_rows)
    ).round(0)
    xirr_pct = rng.normal(loc=11.0, scale=7.0, size=n_rows).round(2)
    max_drawdown_pct = np.abs(rng.normal(loc=9.0, scale=6.0, size=n_rows)).round(2)
    app_logins_30d = rng.poisson(lam=np.exp(rng.normal(1.3, 0.8, size=n_rows))).clip(0, 120)
    support_tickets_90d = rng.poisson(lam=0.4, size=n_rows)
    redemption_requests_90d = rng.poisson(lam=0.25, size=n_rows)
    num_funds = (active_sips + rng.poisson(lam=1.5, size=n_rows)).clip(1, 25)
    age = rng.normal(loc=34, scale=9, size=n_rows).clip(18, 75).round()

    city_tier = rng.choice(CITY_TIERS, size=n_rows, p=[0.5, 0.32, 0.18])
    channel = rng.choice(CHANNELS, size=n_rows, p=[0.62, 0.23, 0.15])
    risk_profile = rng.choice(RISK_PROFILES, size=n_rows, p=[0.25, 0.5, 0.25])
    kyc_status = rng.choice(KYC_STATUS, size=n_rows, p=[0.88, 0.09, 0.03])

    # Latent churn propensity: a hand-specified logistic model with interactions.
    logit = (
        -1.3
        + 0.55 * missed_sips_6m
        - 0.018 * tenure_months
        - 0.35 * np.log1p(active_sips)
        - 0.03 * app_logins_30d
        + 0.45 * support_tickets_90d
        + 0.9 * redemption_requests_90d
        - 0.04 * (xirr_pct - 11.0)
        + 0.05 * np.maximum(max_drawdown_pct - 12.0, 0) * (risk_profile == "conservative")
        + 0.8 * (kyc_status == "pending_rekyc")
        + 1.6 * (kyc_status == "on_hold")
        + 0.25 * (channel == "distributor")
        + 0.15 * (city_tier == "tier3")
        - 0.2 * np.log10(portfolio_value + 10)
        + 0.6 * (active_sips == 0)
        + rng.normal(0, 0.6, size=n_rows)
    )
    prob = 1.0 / (1.0 + np.exp(-logit))
    churned = rng.binomial(1, prob)

    return pd.DataFrame(
        {
            "tenure_months": tenure_months.astype(int),
            "age": age.astype(int),
            "city_tier": city_tier,
            "channel": channel,
            "risk_profile": risk_profile,
            "kyc_status": kyc_status,
            "active_sips": active_sips.astype(int),
            "monthly_sip_amount": monthly_sip_amount,
            "missed_sips_6m": missed_sips_6m.astype(int),
            "num_funds": num_funds.astype(int),
            "portfolio_value": portfolio_value,
            "xirr_pct": xirr_pct,
            "max_drawdown_pct": max_drawdown_pct,
            "app_logins_30d": app_logins_30d.astype(int),
            "support_tickets_90d": support_tickets_90d.astype(int),
            "redemption_requests_90d": redemption_requests_90d.astype(int),
            "churned_90d": np.where(churned == 1, "yes", "no"),
        }
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--rows", type=int, default=25_000)
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--out", type=Path, default=Path("data/investors.csv"))
    args = parser.parse_args()

    df = generate(args.rows, args.seed)
    args.out.parent.mkdir(parents=True, exist_ok=True)
    df.to_csv(args.out, index=False)
    rate = (df["churned_90d"] == "yes").mean()
    print(f"wrote {len(df):,} rows to {args.out} (churn rate {rate:.1%})")


if __name__ == "__main__":
    main()
