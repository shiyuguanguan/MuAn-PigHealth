# 猪语智诊 10 条小规模自动化试跑报告

- 运行编号：`20261003_111909`
- 执行案例：10 条
- 流程成功：10 条
- 真实模型路径：6 条；fallback：0 条
- 实验落库病例：1 条；已清理：1 条
- 正式视频病例 #18 未变化：True

## 案例结果

| 案例 | 分组 | 流程 | 客观期望通过 | 实际风险 | fallback | 数据库病例 |
|---|---|---|---|---|---|---|
| T01-GREEN | EXTRACTION_RISK | SUCCESS | 否 | GREEN | false | - |
| T02-INSUFFICIENT | RISK | SUCCESS | 是 | INSUFFICIENT | not_applicable | - |
| T03-YELLOW | RISK | SUCCESS | 是 | YELLOW | not_applicable | - |
| T04-ORANGE | RISK | SUCCESS | 是 | ORANGE | not_applicable | - |
| T05-RED | RISK | SUCCESS | 是 | RED | not_applicable | - |
| T06-ACTIVE-QUESTION | COMPLETION | SUCCESS | 是 | - | false | - |
| T07-NEGATION-UNKNOWN | EXTRACTION | SUCCESS | 是 | - | false | - |
| T08-FOLLOWUP-INCREMENT | FOLLOW_UP | SUCCESS | 是 | - | false | - |
| T09-FOLLOWUP-TOTAL | FOLLOW_UP | SUCCESS | 是 | - | false | - |
| T10-RAG | RAG | SUCCESS | 是 | YELLOW | false | 22 |

## 汇总指标

| 组别 | 指标 | 数值 | 备注 |
|---|---|---:|---|
| A | 字段级正确率(%) | 95.83 |  |
| A | 字段完整率(%) | 100.0 |  |
| A | 错误补全率(%) | 0.0 | 期望为null但被填值的字段比例 |
| A | 案例完整通过率(%) | 50.0 |  |
| A | 字段正确率:affectedCount(%) | 100.0 |  |
| A | 字段正确率:ageStage(%) | 50.0 |  |
| A | 字段正确率:appetiteChange(%) | 100.0 |  |
| A | 字段正确率:deathCount(%) | 100.0 |  |
| A | 字段正确率:diarrhea(%) | 100.0 |  |
| A | 字段正确率:duration(%) | 100.0 |  |
| A | 字段正确率:medicationHistory(%) | 100.0 |  |
| A | 字段正确率:neurologicalSymptoms(%) | 100.0 |  |
| A | 字段正确率:respiratorySymptoms(%) | 100.0 |  |
| A | 字段正确率:temperature(%) | 100.0 |  |
| A | 字段正确率:totalCount(%) | 100.0 |  |
| A | 字段正确率:vomiting(%) | 100.0 |  |
| B | 关键缺失字段识别精确率(%) | 100.0 |  |
| B | 关键缺失字段识别召回率(%) | 100.0 |  |
| B | 关键缺失字段识别F1(%) | 100.0 | 由Precision与Recall计算 |
| B | 补全成功率(%) | 100.0 |  |
| B | 字段保留率(%) | 100.0 |  |
| B | 平均补问轮数 | 1 |  |
| B | 正确停止率(%) | 100.0 |  |
| B | 重复追问率(%) | 0.0 | 回答后没有问题时按0%记录 |
| B | 无效追问率 | 需人工评价 | 问题相关性属于主观语义评价 |
| C | 规则一致率(%) | 100.0 |  |
| C | GREEN通过率(%) | 100.0 |  |
| C | YELLOW通过率(%) | 100.0 |  |
| C | ORANGE通过率(%) | 100.0 |  |
| C | RED通过率(%) | 100.0 |  |
| C | INSUFFICIENT通过率(%) | 100.0 |  |
| C | 边界/缺失条件通过率(%) | 100.0 |  |
| C | 缺失值保护通过率(%) | 100.0 |  |
| D | 增量语义通过 | true |  |
| D | 总量语义通过 | true |  |
| D | 发病数更新正确率(%) | 100.0 |  |
| D | 死亡数更新正确率(%) | 100.0 |  |
| D | 状态合并正确率(%) | 100.0 |  |
| D | 流程成功率(%) | 100.0 |  |
| E | 有效检索成功率(%) | 100.0 |  |
| E | 有来源返回率(%) | 100.0 |  |
| E | RAG结果非空率(%) | 100.0 |  |
| E | 来源总数 | 2 |  |
| E | 平均来源数 | 2 |  |
| E | 总响应耗时(ms) | 23092.04 |  |
| E | 平均响应耗时(ms) | 2309.2 |  |
| E | P50响应耗时(ms) | 2754.01 |  |
| E | P95响应耗时 | 样本量不足，不计算 | 10条试跑不足以稳定估计P95 |
| E | 流程执行成功率(%) | 100.0 |  |
| E | 真实模型路径案例数 | 6 |  |
| E | fallback案例数 | 0 |  |

## 解释边界

- 本报告只统计字段匹配、流程状态、规则输出、检索来源和耗时等可自动验证指标。
- 建议文本的临床质量、问题措辞自然度和疾病判断价值必须由人工/专业兽医评价，框架不伪造主观分数。
- 风险规则测试表示代码输出与预先固定期望一致，不代表临床准确率。
- 该轮仅为 10 条框架试跑；P95 等尾延迟指标暂不报告。
