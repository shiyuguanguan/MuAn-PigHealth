# 数据库脚本说明

## 执行顺序

1. `pig_health_smart_medicine.sql`：基础业务表结构和必要公共基础数据。
2. `health_event_batch1.sql`：健康病例 `health_case` 和健康事件 `health_event`。

## 初始化命令

```powershell
mysql -u root -p -e "CREATE DATABASE IF NOT EXISTS pig_health_smart_medicine CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
cmd.exe /c "mysql -u root -p pig_health_smart_medicine < doc\SQL\pig_health_smart_medicine.sql"
cmd.exe /c "mysql -u root -p pig_health_smart_medicine < doc\SQL\health_event_batch1.sql"
```

比赛提交版基础SQL保留完整表结构，并保留疾病百科、疾病分类、兽药、文章、新闻及其关联基础数据；用户、会话、反馈、浏览记录和本地文件记录不包含测试数据。
