#!/usr/bin/env python3
"""正式案例只读核验：不启动后端、不调用Ollama、不写数据库。"""

from __future__ import annotations

import csv
import json
from pathlib import Path

from run_experiment import ExperimentRunner


ROOT = Path(__file__).resolve().parents[2]


def same(expected, actual):
    if isinstance(expected, (int, float)) and not isinstance(expected, bool):
        try:
            return abs(float(expected) - float(actual)) <= .01
        except (TypeError, ValueError):
            return False
    if isinstance(expected, list):
        return isinstance(actual, list) and sorted(map(str, expected)) == sorted(map(str, actual))
    return expected == actual


def normalize_follow_up(merged, previous, extracted):
    return {
        "ageStage": extracted.get("ageStage") or previous.get("ageStage"),
        "totalCount": extracted.get("totalCount") if extracted.get("totalCount") is not None else previous.get("totalCount"),
        "affectedCount": merged.get("affectedCount"), "deathCount": merged.get("deathCount"),
        "temperature": merged.get("temperature"), "appetiteChange": merged.get("feedIntakeChange"),
        "diarrhea": merged.get("diarrhea"), "vomiting": merged.get("vomiting"),
        "respiratorySymptoms": merged.get("respiratorySymptoms"),
        "neurologicalSymptoms": merged.get("neurologicalSymptoms"),
        "duration": merged.get("symptomDuration"), "medicationHistory": merged.get("medication"),
        "otherSymptoms": merged.get("otherSymptoms"),
        "affectedCountChange": merged.get("affectedCountChange"),
        "deathCountChange": merged.get("deathCountChange"),
    }


def main():
    runner = ExperimentRunner(ROOT / "experiment/config/experiment-config.yml", "final")
    runner.verify_cases_lock()
    cases = runner.load_and_validate_cases()

    failures = []
    for case in cases:
        if case["experiment_group"] in {"RISK", "RAG"}:
            state = json.loads(case["initial_state_json"] if case["experiment_group"] == "RISK"
                               else case["expected_final_state_json"])
            actual = runner.risk(state)
            if actual.get("assessmentStatus") != case["expected_risk_status"]:
                failures.append(f"{case['case_id']}: risk status")
            if case["expected_risk_level"] and actual.get("riskLevel") != case["expected_risk_level"]:
                failures.append(f"{case['case_id']}: risk level")

    extracted = {
        "D36-NEW-5": [{"affectedCount": 5}],
        "D37-INCREASE-3": [{"affectedCount": 3}],
        "D38-ANOTHER-2": [{"affectedCount": 2}],
        "D39-TOTAL-13": [{"affectedCount": 13, "deathCount": 0}],
        "D40-CURRENT-10": [{"affectedCount": 10}],
        "D41-DEATH-INCREMENT": [{"affectedCount": 8, "deathCount": 2}],
        "D42-TEMP-UPDATE": [{"temperature": 40.1}],
        "D43-NEW-SYMPTOM": [{"vomiting": True}],
        "D44-NULL-INHERIT": [{"otherSymptoms": ["精神状态较差"]}],
        "D45-MULTI-MERGE": [{"affectedCount": 3}, {"affectedCount": 14, "deathCount": 0, "temperature": 40.2}],
    }
    for case in (item for item in cases if item["experiment_group"] == "FOLLOW_UP"):
        previous = json.loads(case["initial_state_json"])
        texts = [case["follow_up_text"]]
        if case.get("follow_up_text_2"):
            texts.append(case["follow_up_text_2"])
        actual = {}
        for text, state in zip(texts, extracted[case["case_id"]]):
            actual = normalize_follow_up(runner.follow_up(previous, state, text), previous, state)
            previous = actual
        expected = json.loads(case["expected_follow_up_state_json"])
        for key, value in expected.items():
            if not same(value, actual.get(key)):
                failures.append(f"{case['case_id']}: follow-up {key}, expected={value}, actual={actual.get(key)}")

    if failures:
        raise SystemExit("\n".join(failures))
    print(f"validated_cases={len(cases)}")
    print(f"sha256={runner.cases_sha256}")
    print("risk_expectations=15/15")
    print("follow_up_expectations=10/10")
    print("database_writes=0")
    print("ollama_calls=0")


if __name__ == "__main__":
    main()
