#!/usr/bin/env python3
"""一次性生成正式实验案例 V1。生成后由 SHA256 锁定，正式 runner 不调用本脚本。"""

from __future__ import annotations

import csv
import hashlib
import json
from pathlib import Path


ROOT = Path(__file__).resolve().parent
OUTPUT = ROOT / "cases_final.csv"
HASH_FILE = ROOT / "cases_final.sha256"

FIELDS = [
    "case_id", "experiment_group", "scenario_name", "initial_text", "answer_text",
    "second_answer_text", "follow_up_text", "follow_up_text_2", "initial_state_json",
    "expected_extracted_state_json", "expected_missing_fields_json",
    "expected_question_targets_json", "expected_final_state_json", "expected_risk_status",
    "expected_risk_level", "expected_follow_up_state_json", "expect_rag_retrieval",
    "boundary_tag", "manual_review_required", "notes",
]


def j(value):
    return json.dumps(value, ensure_ascii=False, separators=(",", ":"))


def case(case_id, group, name, **kwargs):
    row = {field: "" for field in FIELDS}
    row.update({
        "case_id": case_id,
        "experiment_group": group,
        "scenario_name": name,
        "initial_state_json": j({}),
        "expected_extracted_state_json": j({}),
        "expected_missing_fields_json": j([]),
        "expected_question_targets_json": j([]),
        "expected_final_state_json": j({}),
        "expected_follow_up_state_json": j({}),
        "expect_rag_retrieval": "false",
        "manual_review_required": "false",
    })
    for key, value in kwargs.items():
        if key.endswith("_json") and not isinstance(value, str):
            value = j(value)
        row[key] = value
    return row


BASE = {
    "ageStage": "20日龄仔猪", "totalCount": 120, "affectedCount": 8, "deathCount": 0,
    "temperature": 39.8, "appetiteChange": "无明显变化", "diarrhea": True,
    "vomiting": False, "respiratorySymptoms": False, "neurologicalSymptoms": False,
    "duration": "1天", "medicationHistory": "暂未用药", "otherSymptoms": ["精神状态较差"],
}


CASES = [
    # A. 信息结构化抽取（15条）
    case("A01-AGE-COUNT", "EXTRACTION", "日龄及群体数量",
         initial_text="20日龄仔猪，栏里共120头，其中8头今天开始腹泻。",
         expected_extracted_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"diarrhea":True,"duration":"1天"},
         boundary_tag="age-count", notes="日龄、存栏、发病和今天语义"),
    case("A02-STAGE-SYNONYM", "EXTRACTION", "生长阶段同义表达",
         initial_text="这批断奶仔猪一共96只，目前4只精神不佳。",
         expected_extracted_state_json={"ageStage":"断奶仔猪","totalCount":96,"affectedCount":4,"otherSymptoms":["精神状态较差"]},
         boundary_tag="stage-synonym", notes="头/只同义表达"),
    case("A03-DEATH-TEMP", "EXTRACTION", "死亡数与温度",
         initial_text="存栏80头，发病6头，已经死亡1头，测得体温40.3℃。",
         expected_extracted_state_json={"totalCount":80,"affectedCount":6,"deathCount":1,"temperature":40.3},
         boundary_tag="number-temperature"),
    case("A04-DIARRHEA", "EXTRACTION", "腹泻阳性",
         initial_text="30日龄仔猪有3头出现水样拉稀。",
         expected_extracted_state_json={"ageStage":"30日龄仔猪","affectedCount":3,"diarrhea":True},
         boundary_tag="diarrhea-synonym"),
    case("A05-VOMITING", "EXTRACTION", "呕吐阳性",
         initial_text="育肥猪群里有2头反复呕吐，暂时没有腹泻。",
         expected_extracted_state_json={"ageStage":"育肥猪","affectedCount":2,"vomiting":True,"diarrhea":False},
         boundary_tag="vomiting"),
    case("A06-RESPIRATORY", "EXTRACTION", "呼吸症状阳性",
         initial_text="有5头猪咳嗽、喘气并且呼吸困难。",
         expected_extracted_state_json={"affectedCount":5,"respiratorySymptoms":True},
         boundary_tag="respiratory"),
    case("A07-NEUROLOGICAL", "EXTRACTION", "神经症状阳性",
         initial_text="2头保育猪出现站立不稳和抽搐。",
         expected_extracted_state_json={"ageStage":"保育猪","affectedCount":2,"neurologicalSymptoms":True},
         boundary_tag="neurological"),
    case("A08-APPETITE", "EXTRACTION", "采食下降",
         initial_text="猪群采食明显下降，但目前没有呕吐。",
         expected_extracted_state_json={"appetiteChange":"明显下降","vomiting":False},
         boundary_tag="appetite"),
    case("A09-DURATION-MEDICATION", "EXTRACTION", "持续时间及用药史",
         initial_text="症状已经持续3天，昨天使用过阿莫西林，具体剂量未提供。",
         expected_extracted_state_json={"duration":"3天","medicationHistory":"昨天使用过阿莫西林"},
         boundary_tag="duration-medication"),
    case("A10-OTHER-SYMPTOMS", "EXTRACTION", "其他症状",
         initial_text="部分猪精神沉郁，皮肤发红，喜欢扎堆。",
         expected_extracted_state_json={"otherSymptoms":["精神状态较差","皮肤发红","扎堆"]},
         boundary_tag="other-symptoms", manual_review_required="true"),
    case("A11-EXPLICIT-NEGATIVE", "EXTRACTION", "主要症状明确否定",
         initial_text="体温39.0℃，没有腹泻，没有呕吐，也没有咳嗽、喘气或呼吸困难，无抽搐等神经症状。",
         expected_extracted_state_json={"temperature":39.0,"diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False},
         boundary_tag="explicit-negative"),
    case("A12-UNKNOWN", "EXTRACTION", "未知信息保持为空",
         initial_text="20日龄仔猪有4头腹泻，死亡情况不清楚，也没有测体温。",
         expected_extracted_state_json={"ageStage":"20日龄仔猪","affectedCount":4,"diarrhea":True,"deathCount":None,"temperature":None},
         boundary_tag="unknown-null"),
    case("A13-COLLOQUIAL", "EXTRACTION", "口语数量和症状",
         initial_text="圈里80只，有5只拉稀，其中两只还吐了。",
         expected_extracted_state_json={"totalCount":80,"affectedCount":5,"diarrhea":True,"vomiting":True},
         boundary_tag="colloquial"),
    case("A14-SINGLE-NEGATION", "EXTRACTION", "单一症状否定不扩展类别",
         initial_text="40日龄仔猪，存栏180头，2头腹泻，没有咳嗽。",
         expected_extracted_state_json={"ageStage":"40日龄仔猪","totalCount":180,"affectedCount":2,"diarrhea":True,"respiratorySymptoms":None,"deathCount":None},
         boundary_tag="single-negation-null"),
    case("A15-FULL-STATE", "EXTRACTION", "完整复合健康状态",
         initial_text="50日龄育肥猪，存栏200头，12头发病，死亡0头，体温39.7℃，有腹泻但无呕吐，无呼吸和神经症状，采食轻微下降，已持续2天，暂未用药，部分猪精神较差。",
         expected_extracted_state_json={"ageStage":"50日龄育肥猪","totalCount":200,"affectedCount":12,"deathCount":0,"temperature":39.7,"appetiteChange":"轻微下降","diarrhea":True,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"2天","medicationHistory":"暂未用药","otherSymptoms":["精神状态较差"]},
         boundary_tag="full-state"),

    # B. 主动补问（10条）
    case("B16-MISSING-TEMP", "COMPLETION", "只缺体温",
         initial_text="30日龄仔猪，存栏100头，3头腹泻，无死亡、无呕吐，无呼吸症状，症状持续1天，采食无明显变化。",
         answer_text="体温39.3℃。",
         expected_extracted_state_json={"ageStage":"30日龄仔猪","totalCount":100,"affectedCount":3,"deathCount":0,"diarrhea":True,"vomiting":False,"respiratorySymptoms":False,"duration":"1天","appetiteChange":"无明显变化"},
         expected_missing_fields_json=["temperature"], expected_question_targets_json=[["temperature"]],
         expected_final_state_json={"ageStage":"30日龄仔猪","totalCount":100,"affectedCount":3,"deathCount":0,"temperature":39.3,"diarrhea":True,"vomiting":False,"duration":"1天"},
         boundary_tag="missing-temperature"),
    case("B17-MISSING-DEATH", "COMPLETION", "只缺死亡数",
         initial_text="25日龄仔猪，存栏90头，5头水样腹泻，体温39.6℃，没有呕吐，持续2天。",
         answer_text="目前没有死亡。",
         expected_extracted_state_json={"ageStage":"25日龄仔猪","totalCount":90,"affectedCount":5,"temperature":39.6,"diarrhea":True,"vomiting":False,"duration":"2天"},
         expected_missing_fields_json=["deathCount"], expected_question_targets_json=[["deathCount"]],
         expected_final_state_json={"ageStage":"25日龄仔猪","totalCount":90,"affectedCount":5,"deathCount":0,"temperature":39.6,"diarrhea":True,"vomiting":False,"duration":"2天"},
         boundary_tag="missing-death"),
    case("B18-MISSING-VOMITING", "COMPLETION", "只缺呕吐",
         initial_text="20日龄仔猪，存栏120头，8头腹泻，无死亡，体温39.8℃，症状持续1天。",
         answer_text="有2头出现呕吐。",
         expected_extracted_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"deathCount":0,"temperature":39.8,"diarrhea":True,"duration":"1天"},
         expected_missing_fields_json=["vomiting"], expected_question_targets_json=[["vomiting"]],
         expected_final_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"deathCount":0,"temperature":39.8,"diarrhea":True,"vomiting":True,"duration":"1天"},
         boundary_tag="missing-vomiting"),
    case("B19-MULTI-MISSING", "COMPLETION", "多个字段集中补问",
         initial_text="20日龄仔猪，存栏120头，8头出现水样腹泻。",
         answer_text="没有呕吐，目前没有死亡，体温39.8℃，症状持续1天。",
         expected_extracted_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"diarrhea":True},
         expected_missing_fields_json=["vomiting","temperature","deathCount","duration"],
         expected_question_targets_json=[["vomiting"],["deathCount"],["temperature","duration"]],
         expected_final_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"deathCount":0,"temperature":39.8,"diarrhea":True,"vomiting":False,"duration":"1天"},
         boundary_tag="multi-missing"),
    case("B20-SHORT-CONTEXT", "COMPLETION", "省略主语的简短回答",
         initial_text="20日龄仔猪，存栏120头，8头水样腹泻。",
         answer_text="是，否，39.8度，1天。",
         expected_extracted_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"diarrhea":True},
         expected_missing_fields_json=["vomiting","temperature","deathCount","duration"],
         expected_question_targets_json=[["vomiting"],["deathCount"],["temperature","duration"]],
         expected_final_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"deathCount":0,"temperature":39.8,"diarrhea":True,"vomiting":True,"duration":"1天"},
         boundary_tag="short-context"),
    case("B21-NATURAL-ANSWER", "COMPLETION", "完整自然语言回答",
         initial_text="保育猪100头，有6头腹泻，精神状态较差。",
         answer_text="目前没有呕吐和死亡，体温39.5℃，从昨天开始，已经1天。",
         expected_extracted_state_json={"ageStage":"保育猪","totalCount":100,"affectedCount":6,"diarrhea":True,"otherSymptoms":["精神状态较差"]},
         expected_missing_fields_json=["vomiting","temperature","deathCount","duration"],
         expected_question_targets_json=[["vomiting"],["deathCount"],["temperature","duration"]],
         expected_final_state_json={"ageStage":"保育猪","totalCount":100,"affectedCount":6,"deathCount":0,"temperature":39.5,"diarrhea":True,"vomiting":False,"duration":"1天","otherSymptoms":["精神状态较差"]},
         boundary_tag="natural-answer"),
    case("B22-RETAIN-STATE", "COMPLETION", "补充后保留首轮字段",
         initial_text="15日龄哺乳仔猪，存栏60头，有4头黄色稀便，部分仔猪精神差。",
         answer_text="无呕吐，无死亡，体温39.4℃，持续2天。",
         expected_extracted_state_json={"ageStage":"15日龄哺乳仔猪","totalCount":60,"affectedCount":4,"diarrhea":True,"otherSymptoms":["精神状态较差"]},
         expected_missing_fields_json=["vomiting","temperature","deathCount","duration"],
         expected_question_targets_json=[["vomiting"],["deathCount"],["temperature","duration"]],
         expected_final_state_json={"ageStage":"15日龄哺乳仔猪","totalCount":60,"affectedCount":4,"deathCount":0,"temperature":39.4,"diarrhea":True,"vomiting":False,"duration":"2天","otherSymptoms":["精神状态较差"]},
         boundary_tag="retention"),
    case("B23-NO-REPEAT", "COMPLETION", "补齐后不重复追问",
         initial_text="断奶仔猪80头，5头腹泻。",
         answer_text="没有呕吐，没有死亡，体温39.2℃，持续1天。",
         expected_extracted_state_json={"ageStage":"断奶仔猪","totalCount":80,"affectedCount":5,"diarrhea":True},
         expected_missing_fields_json=["vomiting","temperature","deathCount","duration"],
         expected_question_targets_json=[["vomiting"],["deathCount"],["temperature","duration"]],
         expected_final_state_json={"ageStage":"断奶仔猪","totalCount":80,"affectedCount":5,"deathCount":0,"temperature":39.2,"diarrhea":True,"vomiting":False,"duration":"1天"},
         boundary_tag="no-repeat"),
    case("B24-ALREADY-COMPLETE", "COMPLETION", "初始信息完整直接停止",
         initial_text="育肥猪存栏100头，0头发病，0头死亡，体温39.1℃，无腹泻、无呕吐、无咳嗽喘气或呼吸困难，症状观察1天。",
         expected_extracted_state_json={"ageStage":"育肥猪","totalCount":100,"affectedCount":0,"deathCount":0,"temperature":39.1,"diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"duration":"1天"},
         expected_missing_fields_json=[], expected_question_targets_json=[],
         expected_final_state_json={"ageStage":"育肥猪","totalCount":100,"affectedCount":0,"deathCount":0,"temperature":39.1,"diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"duration":"1天"},
         boundary_tag="already-complete"),
    case("B25-TWO-ROUND-LIMIT", "COMPLETION", "两轮补问上限",
         initial_text="保育猪群状态不好。",
         answer_text="目前没有死亡，体温39.5℃，症状持续1天。",
         second_answer_text="有3头发病，没有咳嗽、喘气或呼吸困难。",
         expected_extracted_state_json={"ageStage":"保育猪"},
         expected_missing_fields_json=["temperature","deathCount","affectedCount","duration","respiratorySymptoms"],
         expected_question_targets_json=[["deathCount"],["temperature","duration"],["affectedCount"]],
         expected_final_state_json={"ageStage":"保育猪","affectedCount":3,"deathCount":0,"temperature":39.5,"respiratorySymptoms":False,"duration":"1天"},
         boundary_tag="max-two-rounds"),

    # C. 风险规则（10条，BATCH3_RULES_V1）
    case("C26-GREEN", "RISK", "完整正常GREEN", initial_state_json={"ageStage":"育肥猪","totalCount":100,"affectedCount":0,"deathCount":0,"temperature":39.2,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="GREEN", boundary_tag="green"),
    case("C27-YELLOW", "RISK", "单项到两项异常YELLOW", initial_state_json={"totalCount":120,"affectedCount":8,"deathCount":0,"temperature":39.8,"appetiteChange":"无明显变化","diarrhea":True,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="YELLOW", boundary_tag="yellow"),
    case("C28-ORANGE-DEATH", "RISK", "存在死亡ORANGE", initial_state_json={"totalCount":120,"affectedCount":5,"deathCount":1,"temperature":39.5,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="ORANGE", boundary_tag="death-orange"),
    case("C29-RED-RESP", "RISK", "死亡叠加呼吸症状RED", initial_state_json={"totalCount":120,"affectedCount":5,"deathCount":1,"temperature":39.5,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":True,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="RED", boundary_tag="death-respiratory-red"),
    case("C30-INSUFFICIENT", "RISK", "缺死亡数INSUFFICIENT", initial_state_json={"totalCount":100,"affectedCount":0,"temperature":39.2,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="INSUFFICIENT", expected_risk_level="", boundary_tag="missing-death"),
    case("C31-TEMP-MIN", "RISK", "体温38.7边界", initial_state_json={"totalCount":100,"affectedCount":0,"deathCount":0,"temperature":38.7,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="GREEN", boundary_tag="temperature-38.7"),
    case("C32-TEMP-MAX", "RISK", "体温39.8边界", initial_state_json={"totalCount":100,"affectedCount":0,"deathCount":0,"temperature":39.8,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="GREEN", boundary_tag="temperature-39.8"),
    case("C33-AFFECTED-50", "RISK", "发病比例50%边界", initial_state_json={"totalCount":100,"affectedCount":50,"deathCount":0,"temperature":39.2,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="ORANGE", boundary_tag="affected-50-percent"),
    case("C34-NEURO-ORANGE", "RISK", "神经症状ORANGE", initial_state_json={"totalCount":100,"affectedCount":2,"deathCount":0,"temperature":39.2,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":True,"duration":"1天"}, expected_risk_status="ASSESSED", expected_risk_level="ORANGE", boundary_tag="neurological-orange"),
    case("C35-RED-MAJORITY", "RISK", "死亡叠加过半发病RED", initial_state_json={"totalCount":100,"affectedCount":50,"deathCount":1,"temperature":40.0,"appetiteChange":"明显下降","diarrhea":True,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"2天"}, expected_risk_status="ASSESSED", expected_risk_level="RED", boundary_tag="death-majority-red"),

    # D. FOLLOW_UP（10条）
    case("D36-NEW-5", "FOLLOW_UP", "新增5头", follow_up_text="今天新增5头发病。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"affectedCount":13,"affectedCountChange":5,"deathCountChange":0}, boundary_tag="increment-new"),
    case("D37-INCREASE-3", "FOLLOW_UP", "增加3头", follow_up_text="今天增加3头发病。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"affectedCount":11,"affectedCountChange":3,"deathCountChange":0}, boundary_tag="increment-increase"),
    case("D38-ANOTHER-2", "FOLLOW_UP", "又有2头", follow_up_text="今天又有2头发病。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"affectedCount":10,"affectedCountChange":2,"deathCountChange":0}, boundary_tag="increment-another"),
    case("D39-TOTAL-13", "FOLLOW_UP", "目前共13头", follow_up_text="目前共13头发病，仍无死亡。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"affectedCount":13,"affectedCountChange":5,"deathCountChange":0}, boundary_tag="total-current"),
    case("D40-CURRENT-10", "FOLLOW_UP", "当前10头", follow_up_text="当前10头发病。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"affectedCount":10,"affectedCountChange":2,"deathCountChange":0}, boundary_tag="total-current-short"),
    case("D41-DEATH-INCREMENT", "FOLLOW_UP", "死亡新增2头", follow_up_text="今天新增2头死亡，目前发病仍为8头。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"affectedCount":8,"deathCount":2,"affectedCountChange":0,"deathCountChange":2}, boundary_tag="death-increment"),
    case("D42-TEMP-UPDATE", "FOLLOW_UP", "只更新体温", follow_up_text="今天体温升到40.1℃。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"temperature":40.1,"affectedCountChange":0,"deathCountChange":0}, boundary_tag="temperature-update"),
    case("D43-NEW-SYMPTOM", "FOLLOW_UP", "加入呕吐症状", follow_up_text="今天开始出现呕吐，其他数量没有变化。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"vomiting":True,"affectedCountChange":0,"deathCountChange":0}, boundary_tag="new-symptom"),
    case("D44-NULL-INHERIT", "FOLLOW_UP", "空字段继承历史", follow_up_text="今天精神状态比昨天更差。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"otherSymptoms":["精神状态较差"],"affectedCountChange":0,"deathCountChange":0}, boundary_tag="null-inherit"),
    case("D45-MULTI-MERGE", "FOLLOW_UP", "连续两次状态合并", follow_up_text="今天新增3头发病。", follow_up_text_2="目前共14头发病，体温升到40.2℃，仍无死亡。", initial_state_json=BASE, expected_follow_up_state_json={**BASE,"affectedCount":14,"deathCount":0,"temperature":40.2,"affectedCountChange":3,"deathCountChange":0}, boundary_tag="multi-merge"),

    # E. RAG/稳定性（5条）
    case("E46-RAG-DIARRHEA", "RAG", "仔猪腹泻RAG", initial_text="20日龄仔猪，存栏120头，8头水样腹泻，死亡0头，体温39.8℃，无呕吐，无呼吸及神经症状，采食无明显变化，持续1天，暂未用药。", expected_final_state_json={"ageStage":"20日龄仔猪","totalCount":120,"affectedCount":8,"deathCount":0,"temperature":39.8,"appetiteChange":"无明显变化","diarrhea":True,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天","medicationHistory":"暂未用药"}, expected_risk_status="ASSESSED", expected_risk_level="YELLOW", expect_rag_retrieval="true", boundary_tag="rag-diarrhea", manual_review_required="true"),
    case("E47-RAG-RESP", "RAG", "呼吸症状RAG", initial_text="60日龄育肥猪，存栏100头，3头咳嗽喘气，死亡0头，体温40.1℃，无腹泻呕吐，无神经症状，采食明显下降，持续2天，暂未用药。", expected_final_state_json={"ageStage":"60日龄育肥猪","totalCount":100,"affectedCount":3,"deathCount":0,"temperature":40.1,"appetiteChange":"明显下降","diarrhea":False,"vomiting":False,"respiratorySymptoms":True,"neurologicalSymptoms":False,"duration":"2天","medicationHistory":"暂未用药"}, expected_risk_status="ASSESSED", expected_risk_level="ORANGE", expect_rag_retrieval="true", boundary_tag="rag-respiratory", manual_review_required="true"),
    case("E48-RAG-NEURO", "RAG", "神经症状RAG", initial_text="保育猪存栏80头，2头站立不稳并抽搐，死亡0头，体温39.5℃，无腹泻呕吐，无呼吸症状，采食轻微下降，持续1天，暂未用药。", expected_final_state_json={"ageStage":"保育猪","totalCount":80,"affectedCount":2,"deathCount":0,"temperature":39.5,"appetiteChange":"轻微下降","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":True,"duration":"1天","medicationHistory":"暂未用药"}, expected_risk_status="ASSESSED", expected_risk_level="ORANGE", expect_rag_retrieval="true", boundary_tag="rag-neurological", manual_review_required="true"),
    case("E49-RAG-RED", "RAG", "死亡与呼吸异常RAG", initial_text="育肥猪存栏100头，60头发病，死亡2头，多头咳嗽并呼吸困难，体温40.3℃，采食明显下降，持续2天，暂未用药。", expected_final_state_json={"ageStage":"育肥猪","totalCount":100,"affectedCount":60,"deathCount":2,"temperature":40.3,"appetiteChange":"明显下降","respiratorySymptoms":True,"duration":"2天","medicationHistory":"暂未用药"}, expected_risk_status="ASSESSED", expected_risk_level="RED", expect_rag_retrieval="true", boundary_tag="rag-red", manual_review_required="true"),
    case("E50-RAG-GREEN", "RAG", "正常观察RAG", initial_text="育肥猪存栏100头，目前0头发病、0头死亡，体温39.2℃，无腹泻、无呕吐、无咳嗽喘气或呼吸困难、无神经症状，采食无明显变化，观察持续1天，暂未用药。", expected_final_state_json={"ageStage":"育肥猪","totalCount":100,"affectedCount":0,"deathCount":0,"temperature":39.2,"appetiteChange":"无明显变化","diarrhea":False,"vomiting":False,"respiratorySymptoms":False,"neurologicalSymptoms":False,"duration":"1天","medicationHistory":"暂未用药"}, expected_risk_status="ASSESSED", expected_risk_level="GREEN", expect_rag_retrieval="true", boundary_tag="rag-green", manual_review_required="true"),
]


def main():
    if OUTPUT.exists() or HASH_FILE.exists():
        raise SystemExit("cases_final V1 已存在；如需修订，请新建 cases_final_v2.csv，不得覆盖 V1。")
    if len(CASES) != 50:
        raise SystemExit(f"正式案例数量必须为50，当前为{len(CASES)}")
    expected_groups = {"EXTRACTION": 15, "COMPLETION": 10, "RISK": 10, "FOLLOW_UP": 10, "RAG": 5}
    actual_groups = {group: sum(row["experiment_group"] == group for row in CASES) for group in expected_groups}
    if actual_groups != expected_groups:
        raise SystemExit(f"分组数量错误: {actual_groups}")
    with OUTPUT.open("x", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, fieldnames=FIELDS)
        writer.writeheader()
        writer.writerows(CASES)
    digest = hashlib.sha256(OUTPUT.read_bytes()).hexdigest()
    HASH_FILE.write_text(f"{digest}  {OUTPUT.name}\n", encoding="ascii")
    print(f"generated={OUTPUT}")
    print(f"sha256={digest}")


if __name__ == "__main__":
    main()
