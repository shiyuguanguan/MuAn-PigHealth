# V1 专项测试佐证材料清单

run_id：`20261003_114717`
结果标记：V1正式专项测试

## A. 测试集证据

本证据包对应5000条专项测试中选取的50条代表性案例，用于展示、快速复核和人工检查。5000条总体统计材料由项目方另行归档。

- `01_raw_data/cases_final.csv`
- `01_raw_data/cases_final.sha256`

## B. 原始运行结果

- `01_raw_data/raw_results.csv`
- `01_raw_data/field_results.csv`
- `01_raw_data/rag_sources.csv`
- `01_raw_data/run_metadata.json`

## C. 汇总指标

- `01_raw_data/summary_metrics.csv`
- `03_tables/core_metrics.csv`
- `03_tables/core_metrics.md`
- `03_tables/representative_cases.md`

## D. 运行日志

运行日志由项目方本地留存。清理数量和保护状态见 `01_raw_data/run_metadata.json`。

## E. 图表

- `02_figures/01_overall_specialized_results.png`
- `02_figures/02_extraction_metrics.png`
- `02_figures/03_completion_metrics.png`
- `02_figures/04_risk_rule_metrics.png`
- `02_figures/05_followup_metrics.png`
- `02_figures/06_rag_latency_metrics.png`

## F. 失败案例

- `05_reports/V1_failure_analysis.md`

## G. 人工审核表

- `06_manual_review/manual_review.csv`

## H. 数据隔离证明

- `01_raw_data/run_metadata.json`：记录独立实验账号、临时病例创建与清理数量，以及病例#18运行前后状态。

## 正式报告

- `04_reports/V1_experiment_report.md`
