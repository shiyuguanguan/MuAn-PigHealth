# V1 典型案例

run_id：`20261003_114717`

## 风险规则典型案例

- case_id：`C27-YELLOW`
- 输入：{"totalCount":120,"affectedCount":8,"deathCount":0,"temperature":39.8,"appetiteChange":"无明显变化","diarrhea":true,"vomiting":false,"respiratorySymptoms":false,"neurologicalSymptoms":false,"duration":"1天"}
- expected：

```json
{
  "riskStatus": "ASSESSED",
  "riskLevel": "YELLOW"
}
```
- actual：

```json
{
  "riskStatus": "ASSESSED",
  "riskLevel": "YELLOW"
}
```
- 是否通过：是
- 说明：规则输入得到预期YELLOW结果，风险等级判断一致。

## FOLLOW_UP“新增5头”案例

- case_id：`D36-NEW-5`
- 输入：今天新增5头发病。
- expected：

```json
{
  "ageStage": "20日龄仔猪",
  "totalCount": 120,
  "affectedCount": 13,
  "deathCount": 0,
  "temperature": 39.8,
  "appetiteChange": "无明显变化",
  "diarrhea": true,
  "vomiting": false,
  "respiratorySymptoms": false,
  "neurologicalSymptoms": false,
  "duration": "1天",
  "medicationHistory": "暂未用药",
  "otherSymptoms": [
    "精神状态较差"
  ],
  "affectedCountChange": 5,
  "deathCountChange": 0
}
```
- actual：

```json
{
  "ageStage": "20日龄仔猪",
  "totalCount": 120,
  "affectedCount": 13,
  "deathCount": 0,
  "temperature": 39.8,
  "appetiteChange": "无明显变化",
  "diarrhea": true,
  "vomiting": false,
  "respiratorySymptoms": false,
  "neurologicalSymptoms": false,
  "duration": "1天",
  "medicationHistory": "暂未用药",
  "otherSymptoms": [
    "精神状态较差"
  ],
  "affectedCountChange": 5,
  "deathCountChange": 0
}
```
- 是否通过：是
- 说明：将8头按增量语义更新为13头，并记录变化量5头。

## FOLLOW_UP“当前共13头”案例

- case_id：`D39-TOTAL-13`
- 输入：目前共13头发病，仍无死亡。
- expected：

```json
{
  "ageStage": "20日龄仔猪",
  "totalCount": 120,
  "affectedCount": 13,
  "deathCount": 0,
  "temperature": 39.8,
  "appetiteChange": "无明显变化",
  "diarrhea": true,
  "vomiting": false,
  "respiratorySymptoms": false,
  "neurologicalSymptoms": false,
  "duration": "1天",
  "medicationHistory": "暂未用药",
  "otherSymptoms": [
    "精神状态较差"
  ],
  "affectedCountChange": 5,
  "deathCountChange": 0
}
```
- actual：

```json
{
  "ageStage": "20日龄仔猪",
  "totalCount": 120,
  "affectedCount": 13,
  "deathCount": 0,
  "temperature": 39.8,
  "appetiteChange": "无明显变化",
  "diarrhea": true,
  "vomiting": false,
  "respiratorySymptoms": false,
  "neurologicalSymptoms": false,
  "duration": "1天",
  "medicationHistory": "暂未用药",
  "otherSymptoms": [
    "精神状态较差"
  ],
  "affectedCountChange": 5,
  "deathCountChange": 0
}
```
- 是否通过：是
- 说明：按总量语义将当前发病数设置为13头，没有重复累加。

## 主动补问成功案例

- case_id：`B19-MULTI-MISSING`
- 输入：首次输入：20日龄仔猪，存栏120头，8头出现水样腹泻。

补充回答：没有呕吐，目前没有死亡，体温39.8℃，症状持续1天。
- expected：

```json
{
  "ageStage": "20日龄仔猪",
  "totalCount": 120,
  "affectedCount": 8,
  "deathCount": 0,
  "temperature": 39.8,
  "diarrhea": true,
  "vomiting": false,
  "duration": "1天"
}
```
- actual：

```json
{
  "ageStage": "20日龄仔猪",
  "totalCount": 120,
  "affectedCount": 8,
  "deathCount": 0,
  "temperature": 39.8,
  "appetiteChange": null,
  "diarrhea": true,
  "vomiting": false,
  "respiratorySymptoms": null,
  "neurologicalSymptoms": null,
  "duration": "1天",
  "medicationHistory": null,
  "otherSymptoms": [
    "水样腹泻"
  ]
}
```
- 是否通过：是
- 说明：一次回答补齐呕吐、死亡、体温和持续时间后停止追问，completed为true。
