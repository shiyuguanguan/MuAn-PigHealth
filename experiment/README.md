# 穆安之策：本地自动化实验框架

该目录用于调用项目现有的本地 Ollama、健康信息抽取、主动补问、风险规则、FOLLOW_UP 合并和 RAG 能力。实验代码不进入业务 Controller 或 Service，也不复制风险规则。

本项目专项测试累计执行5000条案例。当前提交包保留50条代表性案例及其完整示例结果，用于附录展示和人工复核；5000条总体统计结果、日志和汇总指标由项目方另行归档。代表性案例展示副本位于 `cases/representative_50/`。

## 前置条件

- Windows PowerShell
- Java 21、`javac`
- Python 3.10+
- Maven（仅在后端 JAR 不存在时使用）
- MySQL 8 客户端命令 `mysql`
- MySQL、Redis、Ollama 已启动
- Ollama 已安装 `qwen2.5:7b` 与 `nomic-embed-text`

## 一键运行

在项目根目录执行：

```powershell
.\experiment\runner\run_experiment.ps1
```

代表性50条复核批次可执行：

```powershell
powershell.exe -ExecutionPolicy Bypass -File .\experiment\runner\run_experiment.ps1 -final
```

为保持脚本兼容，`final` 模式仍从 `cases/cases_final.csv` 读取这50条代表性案例，并先校验其 SHA256；与
`cases/cases_final.sha256` 不一致时立即拒绝运行。正式输出写入
`results/final/`、`logs/final/` 和 `report/final_experiment_report.md`，不会覆盖
`results/pilot/` 中已经归档的 10 条试跑结果。

脚本会自动：

1. 检查正式视频病例 18 的保护签名；
2. 编译实验专用 Java 反射适配器；
3. 创建或复用独立账号 `experiment_runner`；
4. 在独立端口启动当前后端 JAR，并捕获完整日志；
5. 顺序运行 `cases/cases.csv` 中的10条案例；
6. 单条失败时记录错误并继续；
7. 生成原始结果、字段结果、汇总指标和报告；
8. 按实验账号和本次 `EXP-<run_id>-` 前缀清理实验病例；
9. 再次检查正式视频病例 18 未被修改；
10. 关闭本次启动的实验后端进程。

## 隔离说明

- A/B类实验通过无状态会话接口调用真实 Service，不写数据库。
- C类风险实验通过反射调用现有 `RiskAssessmentServiceImpl.evaluate()`，不复制规则、不写数据库。
- D类FOLLOW_UP实验通过反射调用现有 `ensureRuleCounts()` 与 `merge()`，只使用临时对象。
- E类RAG实验使用独立实验账号和临时病例，运行结束后精确清理。
- 脚本禁止使用演示账号 `User`，并在运行前后验证病例18仍为120头、8头发病、YELLOW、仅INITIAL。

## 输出

- `results/raw_results.csv`：逐案例原始结果
- `results/field_results.csv`：逐字段比较结果
- `results/summary_metrics.csv`：自动统计指标
- `results/rag_sources.csv`：RAG来源
- `logs/experiment-run.log`：runner日志
- `logs/ollama-calls.log`：真实模型/fallback识别依据
- `logs/errors.log`：错误详情
- `report/experiment_report.md`：本次试跑报告

试跑结果只表示当前软件实现与预设规则/期望值的一致性，不代表临床诊断准确率。
