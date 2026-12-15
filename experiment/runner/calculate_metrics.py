#!/usr/bin/env python3
"""根据锁定期望值计算客观指标，并生成图表数据和实验报告。"""

from __future__ import annotations

import argparse
import csv
import json
import math
import statistics
from pathlib import Path


def parse_json(value, default):
    try:
        return json.loads(value) if value else default
    except (json.JSONDecodeError, TypeError):
        return default


def equal_value(expected, actual):
    if isinstance(expected, (int, float)) and not isinstance(expected, bool):
        try:
            return math.isclose(float(expected), float(actual), rel_tol=0, abs_tol=0.01)
        except (TypeError, ValueError):
            return False
    if isinstance(expected, list):
        return isinstance(actual, list) and sorted(map(str, expected)) == sorted(map(str, actual))
    return expected == actual


def pct(numerator, denominator):
    return round(numerator / denominator * 100, 2) if denominator else 0.0


def percentile(values, quantile):
    if not values:
        return None
    ordered = sorted(values)
    position = (len(ordered) - 1) * quantile
    lower = math.floor(position)
    upper = math.ceil(position)
    if lower == upper:
        return ordered[lower]
    return ordered[lower] + (ordered[upper] - ordered[lower]) * (position - lower)


def write_csv(path, rows, fields):
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open("w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, fieldnames=fields)
        writer.writeheader()
        writer.writerows(rows)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--experiment-dir", required=True, type=Path)
    parser.add_argument("--mode", choices=["pilot", "final"], default="pilot")
    args = parser.parse_args()
    exp = args.experiment_dir.resolve()
    final = args.mode == "final"
    results = exp / "results" / ("final" if final else "")
    cases_path = exp / "cases" / ("cases_final.csv" if final else "cases.csv")
    figure_data = exp / "figures" / "data" / ("final" if final else "pilot")
    figure_generated = exp / "figures" / "generated" / ("final" if final else "pilot")
    report_path = exp / "report" / ("final_experiment_report.md" if final else "experiment_report.md")
    figure_data.mkdir(parents=True, exist_ok=True)
    figure_generated.mkdir(parents=True, exist_ok=True)
    report_path.parent.mkdir(parents=True, exist_ok=True)

    with (results / "raw_results.csv").open(encoding="utf-8-sig", newline="") as handle:
        rows = list(csv.DictReader(handle))
    with cases_path.open(encoding="utf-8-sig", newline="") as handle:
        cases_by_id = {row["case_id"]: row for row in csv.DictReader(handle)}
    metadata = parse_json((results / "run_metadata.json").read_text(encoding="utf-8"), {})

    field_rows, case_pass = [], {}
    for row in rows:
        case = cases_by_id[row["case_id"]]
        group = row["experiment_group"]
        expected = (
            parse_json(case.get("expected_extracted_state_json"), {}) if group in {"EXTRACTION", "EXTRACTION_RISK"}
            else parse_json(case.get("expected_final_state_json"), {}) if group in {"COMPLETION", "RAG"}
            else parse_json(case.get("expected_follow_up_state_json"), {}) if group == "FOLLOW_UP"
            else {}
        )
        actual = parse_json(row.get("actual_state_json"), {})
        checks = []
        for field, expected_value in expected.items():
            actual_value = actual.get(field)
            correct = equal_value(expected_value, actual_value)
            checks.append(correct)
            field_rows.append({
                "run_id": row["run_id"], "case_id": row["case_id"], "experiment_group": group,
                "field": field, "expected": json.dumps(expected_value, ensure_ascii=False),
                "actual": json.dumps(actual_value, ensure_ascii=False), "correct": str(correct).lower(),
            })
        rule_ok = True
        if case.get("expected_risk_status"):
            rule_ok &= row.get("actual_risk_status") == case["expected_risk_status"]
        if case.get("expected_risk_level"):
            rule_ok &= row.get("actual_risk_level") == case["expected_risk_level"]
        if case.get("expect_rag_retrieval", "").lower() == "true":
            rule_ok &= row.get("knowledge_retrieved") == "true" and int(row.get("source_count") or 0) > 0
        case_pass[row["case_id"]] = row.get("success") == "true" and all(checks) and rule_ok

    write_csv(results / "field_results.csv", field_rows,
              ["run_id", "case_id", "experiment_group", "field", "expected", "actual", "correct"])

    metrics = []
    def add(group, metric, value, numerator="", denominator="", note=""):
        metrics.append({"group": group, "metric": metric, "value": value,
                        "numerator": numerator, "denominator": denominator, "note": note})

    # A. 信息抽取
    a_fields = [r for r in field_rows if r["experiment_group"] in {"EXTRACTION", "EXTRACTION_RISK"}]
    a_correct = sum(r["correct"] == "true" for r in a_fields)
    add("A", "字段级严格正确率(%)", pct(a_correct, len(a_fields)), a_correct, len(a_fields))
    expected_present = [r for r in a_fields if parse_json(r["expected"], None) is not None]
    actual_present = sum(parse_json(r["actual"], None) is not None for r in expected_present)
    add("A", "字段完整率(%)", pct(actual_present, len(expected_present)), actual_present, len(expected_present))
    expected_null = [r for r in a_fields if parse_json(r["expected"], "sentinel") is None]
    wrong_fill = sum(parse_json(r["actual"], None) is not None for r in expected_null)
    add("A", "错误补全率(%)", pct(wrong_fill, len(expected_null)), wrong_fill, len(expected_null),
        "期望为null但实际被填值")
    extraction_plot = []
    for field in sorted({r["field"] for r in a_fields}):
        selected = [r for r in a_fields if r["field"] == field]
        correct = sum(r["correct"] == "true" for r in selected)
        value = pct(correct, len(selected))
        add("A", f"字段正确率:{field}(%)", value, correct, len(selected))
        extraction_plot.append({"field": field, "accuracy_percent": value,
                                "correct": correct, "total": len(selected)})

    # B. 主动补问
    b_rows = [r for r in rows if r["experiment_group"] == "COMPLETION"]
    tp = asked_total = expected_total = completion_pass = 0
    retained_total = retained_correct = repeated = later_questions = correct_stops = 0
    round_values = []
    for row in b_rows:
        case = cases_by_id[row["case_id"]]
        expected_missing = set(parse_json(case.get("expected_missing_fields_json"), []))
        targets = parse_json(row.get("actual_question_targets_json"), [])
        asked = {field for target in targets for field in target}
        tp += len(expected_missing & asked)
        asked_total += len(asked)
        expected_total += len(expected_missing)
        completion_pass += case_pass[row["case_id"]]
        initial_state = parse_json(row.get("initial_actual_state_json"), {})
        final_state = parse_json(row.get("actual_state_json"), {})
        candidates = {k: v for k, v in initial_state.items() if v is not None}
        retained_total += len(candidates)
        retained_correct += sum(equal_value(v, final_state.get(k)) for k, v in candidates.items())
        first_questions = set(parse_json(row.get("actual_questions_json"), []))
        final_questions = set(parse_json(row.get("final_questions_json"), []))
        repeated += len(first_questions & final_questions)
        later_questions += len(final_questions)
        correct_stops += row.get("completed") == "true" and not final_questions
        if row.get("round_count"):
            round_values.append(float(row["round_count"]))
    precision = tp / asked_total if asked_total else 1.0
    recall = tp / expected_total if expected_total else 1.0
    f1 = 2 * precision * recall / (precision + recall) if precision + recall else 0.0
    add("B", "missing field Precision(%)", round(precision * 100, 2), tp, asked_total)
    add("B", "missing field Recall(%)", round(recall * 100, 2), tp, expected_total)
    add("B", "missing field F1(%)", round(f1 * 100, 2))
    add("B", "补全成功率(%)", pct(completion_pass, len(b_rows)), completion_pass, len(b_rows))
    add("B", "字段保留率(%)", pct(retained_correct, retained_total), retained_correct, retained_total)
    add("B", "重复追问率(%)", pct(repeated, later_questions), repeated, later_questions)
    invalid_questions = asked_total - tp
    add("B", "无效追问率(%)", pct(invalid_questions, asked_total), invalid_questions, asked_total,
        "仅按问题目标字段是否属于预设missingFields自动判断；措辞质量仍需人工评价")
    add("B", "正确停止率(%)", pct(correct_stops, len(b_rows)), correct_stops, len(b_rows))
    add("B", "平均轮数", round(statistics.mean(round_values), 2) if round_values else 0)

    # C. 风险规则。正式批次只统计预先定义的10条RISK案例。
    c_rows = [r for r in rows if r["experiment_group"] == "RISK"]
    c_correct = sum(case_pass[r["case_id"]] for r in c_rows)
    add("C", "总规则一致率(%)", pct(c_correct, len(c_rows)), c_correct, len(c_rows))
    risk_plot = []
    for level in ["GREEN", "YELLOW", "ORANGE", "RED", "INSUFFICIENT"]:
        selected = [r for r in c_rows if
                    (r.get("expected_risk_level") or r.get("expected_risk_status")) == level]
        if selected:
            correct = sum((r.get("actual_risk_level") or r.get("actual_risk_status")) == level for r in selected)
            value = pct(correct, len(selected))
            add("C", f"{level}通过率(%)", value, correct, len(selected))
            risk_plot.append({"risk_level": level, "pass_percent": value,
                              "correct": correct, "total": len(selected)})
    boundary = [r for r in c_rows if r.get("boundary_tag")]
    boundary_correct = sum(case_pass[r["case_id"]] for r in boundary)
    add("C", "边界条件通过率(%)", pct(boundary_correct, len(boundary)), boundary_correct, len(boundary))

    # D. FOLLOW_UP
    d_rows = [r for r in rows if r["experiment_group"] == "FOLLOW_UP"]
    increment = [r for r in d_rows if "increment" in r.get("boundary_tag", "")]
    total_semantic = [r for r in d_rows if "total" in r.get("boundary_tag", "")]
    add("D", "增量语义正确率(%)", pct(sum(case_pass[r["case_id"]] for r in increment), len(increment)))
    add("D", "总量语义正确率(%)", pct(sum(case_pass[r["case_id"]] for r in total_semantic), len(total_semantic)))
    d_fields = [r for r in field_rows if r["experiment_group"] == "FOLLOW_UP"]
    d_correct = sum(r["correct"] == "true" for r in d_fields)
    add("D", "状态合并正确率(%)", pct(d_correct, len(d_fields)), d_correct, len(d_fields))
    preserve_total = preserve_correct = 0
    for row in d_rows:
        case = cases_by_id[row["case_id"]]
        initial = parse_json(case.get("initial_state_json"), {})
        expected = parse_json(case.get("expected_follow_up_state_json"), {})
        actual = parse_json(row.get("actual_follow_up_state_json"), {})
        for key, initial_value in initial.items():
            if key in expected and equal_value(expected[key], initial_value):
                preserve_total += 1
                preserve_correct += equal_value(initial_value, actual.get(key))
    add("D", "字段保留率(%)", pct(preserve_correct, preserve_total), preserve_correct, preserve_total)
    flow_success = sum(r.get("success") == "true" for r in d_rows)
    add("D", "流程成功率(%)", pct(flow_success, len(d_rows)), flow_success, len(d_rows))

    # E. RAG/稳定性
    e_rows = [r for r in rows if r["experiment_group"] == "RAG"]
    retrieved = sum(r.get("knowledge_retrieved") == "true" for r in e_rows)
    source_counts = [int(r.get("source_count") or 0) for r in e_rows]
    with_sources = sum(value > 0 for value in source_counts)
    nonempty = sum(r.get("response_nonempty") == "true" for r in e_rows)
    e_timings = [float(r["latency_ms"]) for r in e_rows if r.get("latency_ms")]
    add("E", "knowledgeRetrieved比例(%)", pct(retrieved, len(e_rows)), retrieved, len(e_rows))
    add("E", "有来源返回率(%)", pct(with_sources, len(e_rows)), with_sources, len(e_rows))
    add("E", "平均来源数量", round(statistics.mean(source_counts), 2) if source_counts else 0)
    add("E", "回答非空率(%)", pct(nonempty, len(e_rows)), nonempty, len(e_rows))
    add("E", "平均耗时(ms)", round(statistics.mean(e_timings), 2) if e_timings else None)
    add("E", "P50耗时(ms)", round(percentile(e_timings, .50), 2) if e_timings else None)
    add("E", "P95耗时(ms)", round(percentile(e_timings, .95), 2) if e_timings and final else "pilot不报告")
    e_success = sum(r.get("success") == "true" for r in e_rows)
    add("E", "流程成功率(%)", pct(e_success, len(e_rows)), e_success, len(e_rows))
    real_model = sum(r.get("fallback_detected") == "false" for r in rows)
    fallback = sum(r.get("fallback_detected") == "true" for r in rows)
    add("E", "真实模型路径案例数", real_model)
    add("E", "fallback案例数", fallback)

    write_csv(results / "summary_metrics.csv", metrics,
              ["group", "metric", "value", "numerator", "denominator", "note"])

    # 图表数据全部由最终原始结果和汇总指标生成。
    group_plot = []
    for group in ["EXTRACTION", "COMPLETION", "RISK", "FOLLOW_UP", "RAG"]:
        selected = [r for r in rows if r["experiment_group"] == group]
        passed = sum(case_pass[r["case_id"]] for r in selected)
        group_plot.append({"experiment_group": group, "pass_percent": pct(passed, len(selected)),
                           "passed": passed, "total": len(selected)})
    completion_plot = [{"metric": m["metric"], "value": m["value"]} for m in metrics
                       if m["group"] == "B" and isinstance(m["value"], (int, float))]
    follow_plot = [{"metric": m["metric"], "value": m["value"]} for m in metrics
                   if m["group"] == "D" and isinstance(m["value"], (int, float))]
    latency_plot = [{"case_id": r["case_id"], "experiment_group": r["experiment_group"],
                     "latency_ms": r.get("latency_ms", "")} for r in rows if r.get("latency_ms")]
    write_csv(figure_data / "group_success_rates.csv", group_plot,
              ["experiment_group", "pass_percent", "passed", "total"])
    write_csv(figure_data / "extraction_field_accuracy.csv", extraction_plot,
              ["field", "accuracy_percent", "correct", "total"])
    write_csv(figure_data / "completion_metrics.csv", completion_plot, ["metric", "value"])
    write_csv(figure_data / "risk_level_accuracy.csv", risk_plot,
              ["risk_level", "pass_percent", "correct", "total"])
    write_csv(figure_data / "followup_metrics.csv", follow_plot, ["metric", "value"])
    write_csv(figure_data / "latency_distribution.csv", latency_plot,
              ["case_id", "experiment_group", "latency_ms"])

    charts_generated = False
    try:
        import matplotlib.pyplot as plt
        def bar_chart(labels, values, title, ylabel, filename):
            plt.figure(figsize=(9, 5))
            plt.bar(labels, values, color="#2F6B5F")
            plt.title(title); plt.ylabel(ylabel); plt.xticks(rotation=35, ha="right")
            plt.tight_layout(); plt.savefig(figure_generated / filename, dpi=160); plt.close()
        bar_chart([r["experiment_group"] for r in group_plot], [r["pass_percent"] for r in group_plot],
                  "Experiment group pass rate", "Percent", "01_group_success.png")
        bar_chart([r["field"] for r in extraction_plot], [r["accuracy_percent"] for r in extraction_plot],
                  "Extraction field accuracy", "Percent", "02_extraction_fields.png")
        bar_chart([r["metric"] for r in completion_plot], [float(r["value"]) for r in completion_plot],
                  "Active questioning metrics", "Value", "03_completion_metrics.png")
        bar_chart([r["risk_level"] for r in risk_plot], [r["pass_percent"] for r in risk_plot],
                  "Risk rule pass rate", "Percent", "04_risk_levels.png")
        bar_chart([r["metric"] for r in follow_plot], [float(r["value"]) for r in follow_plot],
                  "Follow-up metrics", "Value", "05_followup_metrics.png")
        plt.figure(figsize=(9, 5)); plt.hist([float(r["latency_ms"]) for r in latency_plot], bins=10, color="#C98934")
        plt.title("Response latency distribution"); plt.xlabel("Milliseconds"); plt.ylabel("Cases")
        plt.tight_layout(); plt.savefig(figure_generated / "06_latency_distribution.png", dpi=160); plt.close()
        charts_generated = True
    except (ImportError, ValueError):
        pass

    successful = sum(r.get("success") == "true" for r in rows)
    run_id = rows[0]["run_id"] if rows else "unknown"
    report = [
        f"# {'正式50条' if final else '10条pilot'}自动化实验报告", "",
        f"- 运行编号：`{run_id}`", f"- 案例文件SHA256：`{metadata.get('cases_sha256', '')}`",
        f"- 执行案例：{len(rows)}条；流程成功：{successful}条",
        f"- 真实模型路径：{real_model}条；fallback：{fallback}条",
        f"- 临时病例：{metadata.get('created_db_case_count', 0)}条；已清理：{metadata.get('cleaned_db_case_count', 0)}条",
        f"- 正式病例#{metadata.get('protected_case_id')}未变化：{metadata.get('protected_unchanged')}",
        f"- 自动图表已生成：{charts_generated}", "", "## 案例结果", "",
        "| 案例 | 分组 | 流程成功 | 严格期望通过 | 风险 | fallback | 数据库病例 |",
        "|---|---|---|---|---|---|---|",
    ]
    for row in rows:
        report.append(
            f"| {row['case_id']} | {row['experiment_group']} | {row['success']} | "
            f"{'是' if case_pass[row['case_id']] else '否'} | "
            f"{row.get('actual_risk_level') or row.get('actual_risk_status') or '-'} | "
            f"{row.get('fallback_detected') or '-'} | {row.get('db_case_id') or '-'} |"
        )
    report.extend(["", "## 汇总指标", "", "| 组别 | 指标 | 数值 | 备注 |", "|---|---|---:|---|"])
    report.extend(f"| {m['group']} | {m['metric']} | {m['value']} | {m['note']} |" for m in metrics)
    report.extend([
        "", "## 解释边界", "",
        "- 字段指标使用运行前锁定的严格匹配标准，不因模型输出调整期望值。",
        "- 风险一致率只表示当前BATCH3_RULES_V1输出与预设规则期望一致，不代表临床诊断准确率。",
        "- RAG来源相关性、建议合理性和幻觉情况留在manual_review.csv中，由人工评价。",
    ])
    report_path.write_text("\n".join(report) + "\n", encoding="utf-8")
    print(f"指标与报告已生成: {report_path}")


if __name__ == "__main__":
    main()
