# 牧安知策——猪群健康智能协作平台

## 项目简介

牧安知策是一套面向生猪养殖健康管理的智能协作平台。系统将自然语言健康信息抽取、受控主动补问、可解释风险规则、连续健康事件更新以及本地知识库增强生成（RAG）组合在同一业务流程中，帮助用户记录猪群状态、补齐关键信息、理解风险依据并持续跟踪变化。

系统输出仅用于养殖健康管理辅助，不构成疾病确诊、处方或用药剂量建议。

## 主要功能

- 健康病例与 INITIAL 健康事件创建、持久化和回读。
- 基于本地 Qwen 的健康信息结构化抽取。
- 关键字段缺失判断、最多两轮的受控主动补问与状态合并。
- GREEN、YELLOW、ORANGE、RED、INSUFFICIENT 可解释规则分级。
- 基于 SimpleVectorStore、`nomic-embed-text` 和 Qwen 的知识增强辅助决策。
- FOLLOW_UP 后续健康记录、增量/总量语义识别、风险与建议动态更新。
- 单病例健康变化轨迹及历史病例展示。
- 本地自动化专项测试及 V1 正式测试佐证材料。

## 技术栈

| 层级 | 技术 |
|---|---|
| 用户端 | Vue 3、Vite、Element Plus、Axios、Pinia |
| 管理端 | Vue 3、Vite、Element Plus |
| 后端 | Java 21、Spring Boot 3.3.5、MyBatis-Plus |
| 登录鉴权 | Sa-Token |
| 数据库 | MySQL 8 |
| 辅助组件 | Redis、MinIO（文件功能需要时配置） |
| 本地模型 | Ollama、Qwen2.5:7b、nomic-embed-text |
| RAG | Spring AI、SimpleVectorStore、本地知识文件 |

## 目录结构

```text
.
├─ backend/                       Spring Boot 后端
│  └─ src/main/resources/
│     ├─ application.yml          环境变量化配置
│     └─ knowledge/               本地RAG知识文件
├─ frontend/
│  ├─ web/                        用户端Web项目
│  └─ admin/                      管理端Web项目
├─ miniapp/                       小程序端源码
├─ doc/
│  ├─ SQL/                        数据库初始化脚本
│  ├─ 核心代码说明.md
│  └─ 运行与部署说明.md
└─ experiment/                    自动化专项测试与正式证据
```

## 环境要求

- Windows 10/11（现有脚本以 PowerShell 为主）
- JDK 21
- Maven 3.9+
- Node.js 18+、npm 9+
- MySQL 8.0+
- Redis 6+
- Ollama（默认监听 `11434`）

```powershell
java -version
mvn -version
node -v
npm -v
ollama --version
```

## 数据库初始化

先创建数据库，再依次执行基础结构/数据和健康事件表脚本：

```powershell
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS pig_health_smart_medicine CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
cmd.exe /c "mysql -u root -p pig_health_smart_medicine < doc\SQL\pig_health_smart_medicine.sql"
cmd.exe /c "mysql -u root -p pig_health_smart_medicine < doc\SQL\health_event_batch1.sql"
```

比赛提交版 SQL 已移除用户、会话、反馈、浏览历史和本地文件记录，仅保留表结构及疾病百科、兽药、文章、新闻等必要公共基础数据。系统用户可通过注册页面创建。

## Ollama 模型准备

启动 Ollama：

```powershell
ollama serve
```

另开一个终端下载并检查模型：

```powershell
ollama pull qwen2.5:7b
ollama pull nomic-embed-text
ollama list
```

默认模型配置位于 `backend/src/main/resources/application.yml`：

- 对话/结构化抽取：`qwen2.5:7b`
- 向量嵌入：`nomic-embed-text`
- 服务地址：`http://127.0.0.1:11434`

## 后端启动

数据库密码不写入仓库。PowerShell 中先设置当前终端所需环境变量：

```powershell
$env:DB_USERNAME="root"
$env:DB_PASSWORD="你的MySQL密码"
cd .\backend
mvn clean spring-boot:run
```

也可以打包后运行：

```powershell
cd .\backend
mvn clean package -DskipTests
java -jar .\target\backend-1.0.0.jar
```

后端默认地址：`http://127.0.0.1:19999`

接口文档：`http://127.0.0.1:19999/doc.html`

## 用户端前端启动

```powershell
cd .\frontend\web
npm install
npm run dev
```

默认访问地址通常为：`http://127.0.0.1:5173`

## 管理端启动

```powershell
cd .\frontend\admin
npm install
npm run dev
```

如果用户端已占用5173，Vite通常会自动选择下一个可用端口。

## 推荐启动顺序

1. 启动 MySQL 并完成数据库初始化。
2. 启动 Redis。
3. 启动 Ollama，并确认两个模型已下载。
4. 设置数据库环境变量并启动后端。
5. 启动 `frontend/web`。
6. 如需后台管理，再启动 `frontend/admin`。

## 本地知识库

知识文件位于：

```text
backend/src/main/resources/knowledge/
```

后端默认从该目录加载知识内容。需要覆盖目录时，可通过 `knowledge.storage.root` 配置相对路径或绝对路径；比赛提交版不包含任何本机绝对路径配置。

## 专项实验

本项目专项测试累计执行 **5000条案例**。提交包中保留其中 **50条具有代表性的案例**及完整示例结果，用于快速复核信息抽取、主动补问、风险规则、FOLLOW_UP 和 RAG/稳定性五类能力；5000条总体统计结果、日志和汇总指标由项目方另行归档。

代表性案例展示副本位于：

```text
experiment/cases/representative_50/
```

为保持自动化脚本及SHA256校验兼容，实验运行入口仍使用 `experiment/cases/cases_final.csv`，两者内容一致。

正式V1证据位于：

```text
experiment/evidence/V1_20261003_114717/
```

如需重新运行实验：

1. 将 `experiment/config/experiment-config.example.yml` 复制为 `experiment-config.yml`。
2. 填写独立实验账号、数据库密码和受保护病例信息。
3. 先完成后端打包，再执行：

```powershell
powershell.exe -ExecutionPolicy Bypass -File .\experiment\runner\run_experiment.ps1 -final
```

不要使用正式演示病例执行批量实验。

## 更多文档

- [核心代码说明](doc/核心代码说明.md)
- [运行与部署说明](doc/运行与部署说明.md)
- [数据库脚本说明](doc/SQL/README.md)
- [V1实验佐证材料](experiment/evidence/V1_20261003_114717/EVIDENCE_INDEX.md)

## 安全说明

- 数据库、邮件、MinIO和实验账号密码不得提交到版本库。
- 后端数据库账号密码通过 `DB_USERNAME`、`DB_PASSWORD` 环境变量提供。
- 邮件账号和SMTP授权码通过 `MAIL_USERNAME`、`MAIL_PASSWORD` 提供。
- `experiment/config/experiment-config.yml` 为本机文件，已加入 `.gitignore`。
- 提交包不包含 `node_modules`、`target`、`dist`、IDE配置、缓存或临时日志。
