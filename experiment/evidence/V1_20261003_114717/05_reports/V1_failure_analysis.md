# V1 失败案例分析

run_id：`20261003_114717`

## 失败案例

- `E46-RAG-DIARRHEA`
- `E48-RAG-NEURO`

两条记录均返回：`发病数量不能小于 0`。

## 1. 失败发生阶段

`raw_results.csv` 与 `errors.log` 记录两条案例在创建临时健康病例时收到 HTTP 500。后端日志显示请求进入 `POST /healthCase/create` 后，由 `HealthCaseServiceImpl.validate` 抛出参数校验异常。因此失败发生在临时病例创建阶段。

## 2. 是否进入 RAG 检索阶段

未进入。两条失败记录的 `db_case_id` 为空、`knowledge_retrieved` 为空、`source_count` 为 0，后端日志在对应创建请求后直接返回 500，没有这两个案例的“健康辅助决策RAG检索完成”记录。

## 3. 是否属于知识检索失败

不属于。SimpleVectorStore、embedding 检索及 Qwen 辅助决策生成均位于病例创建和风险评估之后；这两条案例在到达这些步骤之前已经终止。

## 4. 是否属于上游 HealthState/参数校验问题

是。现有证据指向送入 `/healthCase/create` 的发病数量触发了“小于 0”的业务校验。该结论只描述本次运行链路，不在本轮修改或推断具体代码修复方式。

## 5. RAG 60%指标的正确解释

正式批次包含5条RAG/稳定性案例，其中3条完成病例创建、风险评估、知识检索和生成并返回非空结果，2条在上游病例创建校验阶段失败。因此“流程成功率60%”“Knowledge Retrieved 60%”“有来源返回率60%”均以5条计划案例为分母，表示端到端批次结果，不是检索准确率，也不能据此评价知识相关性。对成功进入RAG阶段的3条案例，现有记录均显示检索到知识并返回来源；来源相关性和建议合理性仍需使用 `manual_review.csv` 人工审核。

## 证据来源

- `01_raw_data/raw_results.csv`
- `05_logs/errors.log`
- `05_logs/experiment-run.log`
- `05_logs/backend-experiment-20261003_114717.log`
