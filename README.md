# H2O MOJO Churn Scoring

[![CI](https://github.com/jithu2023/h2o-mojo-churn-scoring/actions/workflows/ci.yml/badge.svg)](https://github.com/jithu2023/h2o-mojo-churn-scoring/actions/workflows/ci.yml)

Train a model with **H2O-3 AutoML** in Python, export it as a **MOJO**, and serve it from a
**Spring Boot (Java 21)** REST service that runs in **Docker** and on **Kubernetes**.

The use case comes from mutual-fund platforms: predict which investors will stop all their SIPs
(systematic investment plans) within 90 days, so a retention team can reach them first.

```mermaid
flowchart LR
    A[generate_data.py<br/>investor features] --> B[train.py<br/>H2O-3 AutoML]
    B -->|leader model| C[churn_model.zip<br/>MOJO]
    B --> D[model_card.json<br/>metrics, threshold, schema]
    B --> E[parity_fixture.csv<br/>held-out rows + H2O scores]
    C --> F[Spring Boot service<br/>h2o-genmodel]
    D --> F
    E -.->|CI test| F
    F --> G[Docker image] --> H[Kubernetes<br/>Deployment + HPA]
```

## Why a MOJO

A MOJO (Model ObJect, Optimized) is a self-contained scoring artifact. The service needs only
the small `h2o-genmodel` library: no H2O cluster, no Python and no JVM tuning for training at
serve time. The same model that won the AutoML leaderboard is the one answering requests.

## Results

25,000 investors (70/15/15 train/valid/test split, 15.2% churn rate). AutoML trained GBM, GLM,
DRF and two stacked ensembles; the **all-models stacked ensemble** won.

| Held-out test set | Value |
|---|---|
| AUC | 0.748 |
| PR-AUC | 0.351 (2.3x the 0.152 baseline) |
| Log loss | 0.365 |
| F1 at chosen threshold | 0.400 (threshold 0.198, max-F1) |

Top of the leaderboard (5-fold cross-validated AUC):

| Model | AUC | PR-AUC |
|---|---|---|
| StackedEnsemble_AllModels | 0.760 | 0.390 |
| StackedEnsemble_BestOfFamily | 0.759 | 0.388 |
| GBM grid, model 3 | 0.756 | 0.378 |
| GBM 5 | 0.753 | 0.369 |
| GBM 1 | 0.749 | 0.372 |

Strongest predictors (scaled importance from the best GBM): missed SIPs in the last 6 months
(1.00), redemption requests (0.86), KYC status (0.62), portfolio value (0.55), tenure (0.41).
The full leaderboard is in [`model/leaderboard.csv`](model/leaderboard.csv).

### Training/serving parity

`train.py` scores 300 held-out rows inside the H2O cluster and saves them to
`service/src/test/resources/parity_fixture.csv`. `MojoScorerParityTest` scores the same rows
through the MOJO in Java and fails if any probability differs by more than 1e-9.
Measured difference: **9.7e-17** (floating-point noise). Scoring one row through the MOJO
takes about **0.07 ms** on a 2-vCPU machine, excluding HTTP.

## API

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/predictions` | Score one investor |
| POST | `/api/v1/predictions/batch` | Score up to 1,000 investors |
| GET | `/api/v1/model` | Model card: algorithm, metrics, threshold, schema, importance |
| GET | `/actuator/health/readiness` | Readiness (model loaded) |
| GET | `/actuator/prometheus` | Metrics, including `churn_scoring_latency` percentiles |

```bash
curl -s localhost:8080/api/v1/predictions \
  -H 'Content-Type: application/json' \
  -d @examples/at_risk_investor.json
```

```json
{
  "churn_probability": 0.9803,
  "churn_risk": true,
  "risk_band": "HIGH",
  "threshold": 0.1981,
  "model_id": "…",
  "warnings": []
}
```

Behaviour worth knowing:

- **Unseen categories don't fail the request.** A new `channel` value is scored as missing and
  reported in `warnings`, so upstream schema drift is visible without causing outages.
- **Validation** rejects impossible inputs (negative age, more than 6 missed SIPs in 6 months)
  with RFC 7807 problem details.
- **Threshold** defaults to the max-F1 threshold picked on the test set; set
  `DECISION_THRESHOLD` to trade recall for precision without retraining.
- **Risk bands:** HIGH at P ≥ 0.5, MEDIUM between the threshold and 0.5, LOW below.

## Run it

**Train** (Python 3.11+, Java 17+ for the H2O backend):

```bash
pip install -r training/requirements.txt
python training/generate_data.py      # data/investors.csv (seeded, reproducible)
python training/train.py              # model/churn_model.zip + model card + parity fixture
```

**Serve locally:**

```bash
cd service
mvn spring-boot:run                   # reads ../model/churn_model.zip
```

**Docker:**

```bash
docker build -t churn-scoring .
docker run -p 8080:8080 churn-scoring
```

**Kubernetes:**

```bash
kubectl apply -f k8s/
```

Two replicas behind a ClusterIP service, a CPU-based HPA (2 to 6 pods), startup/readiness/
liveness probes on Actuator, a non-root read-only container and zero-downtime rolling updates.

## Project layout

```
training/   data generator, AutoML training + MOJO export
data/       generated dataset
model/      exported MOJO, model card, leaderboard
service/    Spring Boot scoring service and tests
k8s/        Deployment, Service, ConfigMap, HPA
.github/    CI: Java tests, data reproducibility check, Docker build
```

## Notes

- **The data is synthetic.** It is generated from a hand-specified logistic model over
  realistic mutual-fund features (SIP behaviour, returns, drawdown, engagement, KYC status)
  plus noise. The pipeline is the point: swap in real data and rerun `train.py`.
- **Version pinning.** The MOJO format is tied to the H2O version that wrote it, so
  `h2o-genmodel` in `pom.xml` matches the Python `h2o` version. Newer H2O-3 releases I tried
  (3.46.0.12, 3.48.0.1) gate MOJO export behind an H2O-3 Secure licence; 3.46.0.9 does not.
