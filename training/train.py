"""Train an SIP churn model with H2O-3 AutoML and export it as a MOJO.

Outputs (written to ../model and ../service/src/test/resources):
  churn_model.zip         the leader model as a MOJO, loaded by the Java service
  h2o-genmodel.jar        the MOJO runtime matching this H2O version (local runs only)
  model_card.json         metrics, threshold, leaderboard and feature schema
  leaderboard.csv         full AutoML leaderboard
  parity_fixture.csv      held-out rows + H2O in-cluster probabilities, used by the
                          Java test suite to prove MOJO scoring matches training-time scoring
"""

from __future__ import annotations

import argparse
import json
import shutil
from pathlib import Path

import h2o
from h2o.automl import H2OAutoML

TARGET = "churned_90d"
CATEGORICAL = ["city_tier", "channel", "risk_profile", "kyc_status"]


def main() -> None:
    root = Path(__file__).resolve().parent.parent
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", type=Path, default=root / "data" / "investors.csv")
    parser.add_argument("--max-models", type=int, default=12)
    parser.add_argument("--max-runtime-secs", type=int, default=420)
    parser.add_argument("--seed", type=int, default=7)
    args = parser.parse_args()

    model_dir = root / "model"
    fixture_dir = root / "service" / "src" / "test" / "resources"
    model_dir.mkdir(exist_ok=True)
    fixture_dir.mkdir(parents=True, exist_ok=True)

    h2o.init(nthreads=-1, max_mem_size="4G")
    h2o.no_progress()

    frame = h2o.import_file(str(args.data))
    for col in CATEGORICAL + [TARGET]:
        frame[col] = frame[col].asfactor()

    train, valid, test = frame.split_frame(ratios=[0.7, 0.15], seed=args.seed)
    features = [c for c in frame.columns if c != TARGET]

    aml = H2OAutoML(
        max_models=args.max_models,
        max_runtime_secs=args.max_runtime_secs,
        seed=args.seed,
        sort_metric="AUC",
        include_algos=["GBM", "GLM", "DRF", "StackedEnsemble"],
        project_name="sip_churn",
    )
    aml.train(x=features, y=TARGET, training_frame=train, validation_frame=valid)

    leader = aml.leader
    perf = leader.model_performance(test)
    threshold = float(perf.find_threshold_by_max_metric("f1"))

    # Explainability: variable importance from the best tree model on the board
    # (a stacked ensemble has no single importance table of its own).
    board = aml.leaderboard.as_data_frame(use_multi_thread=True)
    board.to_csv(model_dir / "leaderboard.csv", index=False)
    tree_id = next(m for m in board["model_id"] if m.startswith(("GBM", "DRF")))
    varimp = h2o.get_model(tree_id).varimp(use_pandas=True)[["variable", "scaled_importance"]]

    # Export the MOJO plus the matching genmodel runtime jar.
    mojo_path = Path(leader.download_mojo(path=str(model_dir), get_genmodel_jar=True))
    final_mojo = model_dir / "churn_model.zip"
    shutil.move(str(mojo_path), final_mojo)

    # Parity fixture: score held-out rows inside H2O; the Java tests must reproduce these.
    sample = test[:300, :]
    preds = leader.predict(sample).as_data_frame(use_multi_thread=True)
    fixture = sample.as_data_frame(use_multi_thread=True)
    fixture["expected_p_yes"] = preds["yes"]
    fixture.to_csv(fixture_dir / "parity_fixture.csv", index=False)

    schema = []
    for col in features:
        if col in CATEGORICAL:
            schema.append({"name": col, "type": "categorical", "levels": frame[col].levels()[0]})
        else:
            schema.append({"name": col, "type": "numeric"})

    card = {
        "model_id": leader.model_id,
        "algorithm": leader.algo,
        "h2o_version": h2o.__version__,
        "target": TARGET,
        "positive_class": "yes",
        "rows": {"train": train.nrows, "valid": valid.nrows, "test": test.nrows},
        "test_metrics": {
            "auc": round(perf.auc(), 4),
            "pr_auc": round(perf.aucpr(), 4),
            "logloss": round(perf.logloss(), 4),
            "f1_threshold": round(threshold, 4),
            "f1": round(perf.F1(thresholds=[threshold])[0][1], 4),
        },
        "leaderboard_top5": board.head(5)[["model_id", "auc", "logloss", "aucpr"]].round(4).to_dict("records"),
        "variable_importance_model": tree_id,
        "variable_importance": varimp.round(4).to_dict("records"),
        "features": schema,
    }
    (model_dir / "model_card.json").write_text(json.dumps(card, indent=2))
    shutil.copy(model_dir / "model_card.json", root / "service" / "src" / "main" / "resources" / "model_card.json")

    print(json.dumps(card["test_metrics"], indent=2))
    print(f"leader: {leader.model_id}  mojo: {final_mojo} ({final_mojo.stat().st_size / 1024:.0f} KB)")
    h2o.cluster().shutdown()


if __name__ == "__main__":
    main()
