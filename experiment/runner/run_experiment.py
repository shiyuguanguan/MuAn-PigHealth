#!/usr/bin/env python3
"""猪语智诊本地自动化实验运行器（仅使用 Python 标准库）。"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import math
import os
import socket
import statistics
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
from datetime import datetime
from pathlib import Path


STATE_FIELDS = [
    "ageStage", "totalCount", "affectedCount", "deathCount", "temperature",
    "appetiteChange", "diarrhea", "vomiting", "respiratorySymptoms",
    "neurologicalSymptoms", "duration", "medicationHistory", "otherSymptoms",
]


def load_config(path: Path) -> dict:
    result = {}
    for raw in path.read_text(encoding="utf-8-sig").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or ":" not in line:
            continue
        key, value = line.split(":", 1)
        value = value.strip()
        if value.lower() in {"true", "false"}:
            result[key.strip()] = value.lower() == "true"
        elif value.isdigit():
            result[key.strip()] = int(value)
        else:
            result[key.strip()] = value
    return result


def json_value(value, default):
    if value is None or not str(value).strip():
        return default
    return json.loads(value)


def sql_quote(value: str) -> str:
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


class ExperimentRunner:
    def __init__(self, config_path: Path, mode: str = "pilot"):
        self.config_path = config_path.resolve()
        self.root = self.config_path.parents[2]
        self.exp = self.root / "experiment"
        self.config = load_config(self.config_path)
        self.mode = mode
        self.run_id = datetime.now().strftime("%Y%m%d_%H%M%S")
        self.port = int(self.config["backend_port"])
        self.base_url = f"http://127.0.0.1:{self.port}"
        self.jar = self.root / self.config["backend_jar"]
        self.adapter_classes = self.exp / "runner" / ".classes"
        self.backend_classes = self.root / "backend" / "target" / "classes"
        self.cases_path = self.exp / "cases" / ("cases_final.csv" if mode == "final" else "cases.csv")
        self.hash_path = self.exp / "cases" / "cases_final.sha256"
        self.expected_case_count = 50 if mode == "final" else 10
        self.results_dir = self.exp / "results" / ("final" if mode == "final" else "")
        self.logs_dir = self.exp / "logs" / ("final" if mode == "final" else "")
        self.figures_dir = self.exp / "figures"
        self.report_dir = self.exp / "report"
        for directory in (self.results_dir, self.logs_dir, self.figures_dir, self.report_dir):
            directory.mkdir(parents=True, exist_ok=True)
        self.raw_path = self.results_dir / "raw_results.csv"
        self.log_path = self.logs_dir / "experiment-run.log"
        self.errors_path = self.logs_dir / "errors.log"
        self.model_log_path = self.logs_dir / "ollama-calls.log"
        self.case_logs_dir = self.logs_dir / "cases" / self.run_id
        self.case_logs_dir.mkdir(parents=True, exist_ok=True)
        self.backend_log_path = self.logs_dir / f"backend-experiment-{self.run_id}.log"
        self.metadata_path = self.results_dir / "run_metadata.json"
        self.process = None
        self.backend_log_handle = None
        self.backend_offset = 0
        self.token = None
        self.experiment_user_id = None
        self.created_db_case_ids = []
        self.cleaned_case_count = 0
        self.protected_before = None
        self.protected_after = None
        self.cases_sha256 = ""
        self.rows = []
        self.rag_sources = []
        self.manual_reviews = []

    def log(self, message: str):
        line = f"[{datetime.now().isoformat(timespec='seconds')}] {message}"
        print(line, flush=True)
        with self.log_path.open("a", encoding="utf-8") as handle:
            handle.write(line + "\n")

    def mysql(self, sql: str) -> str:
        cfg = self.config
        command = [
            str(cfg["mysql_command"]), "--default-character-set=utf8mb4", "--batch",
            "--skip-column-names", f"-h{cfg['db_host']}", f"-P{cfg['db_port']}",
            f"-u{cfg['db_user']}", f"-p{cfg['db_password']}", str(cfg["db_name"]),
            "-e", sql,
        ]
        completed = subprocess.run(command, cwd=self.root, text=True, encoding="utf-8",
                                   errors="replace", capture_output=True, timeout=30)
        if completed.returncode != 0:
            raise RuntimeError(f"MySQL 命令失败: {completed.stderr.strip()}")
        return completed.stdout.strip()

    def adapter(self, mode: str, value: str | Path) -> dict | str:
        loader_path = f"{self.adapter_classes},{self.backend_classes}"
        command = [
            "java", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
            f"-Dloader.main=ExperimentAdapters", f"-Dloader.path={loader_path}",
            "-cp", str(self.jar), "org.springframework.boot.loader.launch.PropertiesLauncher",
            mode, str(value),
        ]
        completed = subprocess.run(command, cwd=self.root, text=True, encoding="utf-8",
                                   errors="replace", capture_output=True, timeout=60)
        if completed.returncode != 0:
            raise RuntimeError(f"实验适配器 {mode} 失败: {completed.stderr.strip()} {completed.stdout.strip()}")
        output = completed.stdout.strip().splitlines()[-1]
        return output if mode == "hash" else json.loads(output)

    def write_properties(self, sections: dict[str, dict], description: str = "") -> Path:
        fd, filename = tempfile.mkstemp(prefix="pig-exp-", suffix=".properties")
        os.close(fd)
        lines = []
        for prefix, values in sections.items():
            for key, value in values.items():
                if value is None:
                    continue
                if isinstance(value, list):
                    value = "|".join(str(item) for item in value)
                text = str(value).lower() if isinstance(value, bool) else str(value)
                text = text.replace("\\", "\\\\").replace("\n", "\\n")
                lines.append(f"{prefix}.{key}={text}")
        if description:
            lines.append("description=" + description.replace("\\", "\\\\").replace("\n", "\\n"))
        Path(filename).write_text("\n".join(lines) + "\n", encoding="utf-8")
        return Path(filename)

    def risk(self, state: dict) -> dict:
        path = self.write_properties({"state": state})
        try:
            return self.adapter("risk", path)
        finally:
            path.unlink(missing_ok=True)

    def follow_up(self, previous: dict, extracted: dict, description: str) -> dict:
        path = self.write_properties({"previous": previous, "extracted": extracted}, description)
        try:
            return self.adapter("followup", path)
        finally:
            path.unlink(missing_ok=True)

    def protected_signature(self) -> dict:
        case_id = int(self.config["protected_case_id"])
        user_id = int(self.config["protected_user_id"])
        sql = f"""
SELECT CONCAT_WS('|',hc.total_count,COALESCE(hc.current_risk_level,'NULL'),
 (SELECT COUNT(*) FROM health_event WHERE case_id=hc.id),
 (SELECT COUNT(*) FROM health_event WHERE case_id=hc.id AND event_type='FOLLOW_UP'),
 COALESCE(JSON_UNQUOTE(JSON_EXTRACT((SELECT payload_json FROM health_event WHERE case_id=hc.id ORDER BY event_time DESC,id DESC LIMIT 1),'$.affectedCount')),'NULL'))
FROM health_case hc WHERE hc.id={case_id} AND hc.user_id={user_id};"""
        output = self.mysql(sql).splitlines()
        if len(output) != 1:
            raise RuntimeError("正式视频病例保护检查失败：未找到唯一病例")
        total, risk, events, followups, affected = output[0].split("|")
        return {"total_count": int(total), "risk_level": risk, "event_count": int(events),
                "follow_up_count": int(followups), "affected_count": int(affected)}

    def assert_protected(self, signature: dict):
        expected = {
            "total_count": int(self.config["protected_total_count"]),
            "risk_level": str(self.config["protected_risk_level"]),
            "event_count": int(self.config["protected_event_count"]),
            "follow_up_count": int(self.config["protected_follow_up_count"]),
            "affected_count": int(self.config["protected_affected_count"]),
        }
        if signature != expected:
            raise RuntimeError(f"正式视频病例签名异常，已中止实验: actual={signature}, expected={expected}")

    def ensure_account(self):
        account = str(self.config["experiment_account"])
        existing = self.mysql(f"SELECT id FROM user WHERE user_account={sql_quote(account)} ORDER BY id LIMIT 1;")
        if not existing:
            encoded = str(self.adapter("hash", str(self.config["experiment_password"])))
            sql = ("INSERT INTO user(user_account,user_name,user_pwd,user_email,role_status,create_time,update_time) VALUES ("
                   f"{sql_quote(account)},{sql_quote('实验运行账号')},{sql_quote(encoded)},"
                   f"{sql_quote(str(self.config['experiment_email']))},0,NOW(),NOW());")
            self.mysql(sql)
            existing = self.mysql(f"SELECT id FROM user WHERE user_account={sql_quote(account)} ORDER BY id LIMIT 1;")
        self.experiment_user_id = int(existing.splitlines()[0])
        self.log(f"实验隔离账号就绪: {account} (user_id={self.experiment_user_id})")

    def verify_cases_lock(self):
        if not self.cases_path.exists():
            raise RuntimeError(f"案例文件不存在: {self.cases_path}")
        self.cases_sha256 = hashlib.sha256(self.cases_path.read_bytes()).hexdigest()
        if self.mode != "final":
            return
        if not self.hash_path.exists():
            raise RuntimeError("final 模式缺少 cases_final.sha256，拒绝运行")
        expected = self.hash_path.read_text(encoding="ascii").strip().split()[0]
        if self.cases_sha256 != expected:
            raise RuntimeError(
                f"cases_final.csv 校验失败，拒绝运行: actual={self.cases_sha256}, expected={expected}"
            )

    def load_and_validate_cases(self) -> list[dict]:
        with self.cases_path.open(encoding="utf-8-sig", newline="") as handle:
            cases = list(csv.DictReader(handle))
        if len(cases) != self.expected_case_count:
            raise RuntimeError(
                f"{self.mode} 模式必须恰好 {self.expected_case_count} 条，当前读取到 {len(cases)} 条"
            )
        ids = [case.get("case_id", "") for case in cases]
        if any(not case_id for case_id in ids) or len(ids) != len(set(ids)):
            raise RuntimeError("案例 case_id 为空或重复")
        json_columns = [name for name in cases[0] if name.endswith("_json")]
        for case in cases:
            for column in json_columns:
                if case.get(column):
                    try:
                        json.loads(case[column])
                    except json.JSONDecodeError as exception:
                        raise RuntimeError(f"{case['case_id']} 的 {column} 不是有效JSON: {exception}") from exception
        if self.mode == "final":
            expected = {"EXTRACTION": 15, "COMPLETION": 10, "RISK": 10, "FOLLOW_UP": 10, "RAG": 5}
            actual = {group: sum(case["experiment_group"] == group for case in cases) for group in expected}
            if actual != expected:
                raise RuntimeError(f"final 分组数量不符合15/10/10/10/5: {actual}")
        return cases

    def port_in_use(self) -> bool:
        with socket.socket() as sock:
            sock.settimeout(0.2)
            return sock.connect_ex(("127.0.0.1", self.port)) == 0

    def start_backend(self):
        if self.port_in_use():
            raise RuntimeError(f"实验端口 {self.port} 已被占用，请先释放后重试")
        self.backend_log_handle = self.backend_log_path.open("w", encoding="utf-8")
        command = [
            "java", "-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
            "-jar", str(self.jar), f"--server.port={self.port}",
        ]
        self.process = subprocess.Popen(command, cwd=self.root, stdout=self.backend_log_handle,
                                        stderr=subprocess.STDOUT, text=True, encoding="utf-8",
                                        errors="replace")
        deadline = time.time() + int(self.config["startup_timeout_seconds"])
        while time.time() < deadline:
            if self.process.poll() is not None:
                raise RuntimeError(f"实验后端启动失败，退出码 {self.process.returncode}，详见 {self.backend_log_path}")
            try:
                result = self.api("POST", "/user/login", form={
                    "userAccount": self.config["experiment_account"],
                    "password": self.config["experiment_password"],
                }, authenticated=False)
                self.token = result["tokenValue"]
                self.backend_offset = self.backend_log_path.stat().st_size
                self.log(f"实验后端已启动: {self.base_url}")
                return
            except Exception:
                time.sleep(2)
        raise RuntimeError("实验后端启动超时")

    def stop_backend(self):
        if self.process and self.process.poll() is None:
            self.process.terminate()
            try:
                self.process.wait(timeout=15)
            except subprocess.TimeoutExpired:
                self.process.kill()
                self.process.wait(timeout=5)
        if self.backend_log_handle:
            self.backend_log_handle.close()

    def api(self, method: str, path: str, body=None, form=None, authenticated=True):
        url = self.base_url + path
        headers = {"Accept": "application/json"}
        data = None
        if body is not None:
            data = json.dumps(body, ensure_ascii=False).encode("utf-8")
            headers["Content-Type"] = "application/json; charset=utf-8"
        elif form is not None:
            data = urllib.parse.urlencode(form).encode("utf-8")
            headers["Content-Type"] = "application/x-www-form-urlencoded"
        if authenticated and self.token:
            headers["satoken"] = self.token
        request = urllib.request.Request(url, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(request, timeout=int(self.config["request_timeout_seconds"])) as response:
                payload = json.loads(response.read().decode("utf-8"))
        except urllib.error.HTTPError as error:
            raw = error.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"HTTP {error.code}: {raw}") from error
        if payload.get("code") != 200:
            raise RuntimeError(f"API失败 {path}: {payload.get('message')} (code={payload.get('code')})")
        return payload.get("data")

    def call_conversation(self, payload: dict, case_id: str) -> tuple[dict, str, float]:
        before = self.backend_log_path.stat().st_size
        started = time.perf_counter()
        result = self.api("POST", "/healthCase/completion/conversation", body=payload)
        elapsed = (time.perf_counter() - started) * 1000
        time.sleep(0.25)
        with self.backend_log_path.open("r", encoding="utf-8", errors="replace") as handle:
            handle.seek(before)
            block = handle.read()
        relevant = [line for line in block.splitlines() if
                    "健康信息抽取已使用真实 Ollama 模型" in line or
                    "健康信息抽取已在一次格式重试后使用真实 Ollama 模型" in line or
                    "健康信息模型抽取不可用，使用保守规则抽取" in line]
        with self.model_log_path.open("a", encoding="utf-8") as handle:
            for line in relevant:
                handle.write(f"run_id={self.run_id} case_id={case_id} {line}\n")
        fallback = "unknown"
        if any("使用保守规则抽取" in line for line in relevant):
            fallback = "true"
        elif any("真实 Ollama 模型" in line for line in relevant):
            fallback = "false"
        return result, fallback, elapsed

    @staticmethod
    def state_subset(state: dict) -> dict:
        return {key: state.get(key) for key in STATE_FIELDS}

    def run_case(self, case: dict) -> dict:
        case_id = case["case_id"]
        group = case["experiment_group"]
        initial = json_value(case.get("initial_state_json"), {})
        expected_state = json_value(case.get("expected_extracted_state_json"), {})
        expected_final = json_value(case.get("expected_final_state_json"), {})
        expected_follow = json_value(case.get("expected_follow_up_state_json"), {})
        result = {
            "run_id": self.run_id, "started_at": datetime.now().isoformat(timespec="seconds"),
            "case_id": case_id, "experiment_group": group,
            "scenario_name": case.get("scenario_name", ""), "status": "SUCCESS",
            "success": "true", "error_type": "", "error_message": "",
            "model_name": "", "model_fallback": "not_applicable", "fallback_detected": "not_applicable",
            "response_time_ms": "", "latency_ms": "",
            "expected_state_json": json.dumps(expected_state or expected_final or expected_follow, ensure_ascii=False),
            "actual_state_json": "{}", "initial_actual_state_json": "{}",
            "expected_missing_fields_json": case.get("expected_missing_fields_json", "[]"),
            "actual_missing_fields_json": "[]", "questions_json": "[]", "question_targets_json": "[]",
            "actual_questions_json": "[]", "actual_question_targets_json": "[]",
            "final_questions_json": "[]", "follow_up_round": "", "round_count": "", "completed": "",
            "actual_follow_up_state_json": "{}", "expected_risk_status": case.get("expected_risk_status", ""),
            "expected_risk_level": case.get("expected_risk_level", ""), "actual_risk_status": "",
            "actual_risk_level": "", "knowledge_retrieved": "", "source_count": 0,
            "source_titles_json": "[]", "response_nonempty": "", "db_case_id": "",
            "source_names_json": "[]",
            "manual_review_required": case.get("manual_review_required", "false"),
            "boundary_tag": case.get("boundary_tag", ""),
        }
        elapsed_total = 0.0

        if group in {"EXTRACTION", "EXTRACTION_RISK", "COMPLETION", "RAG"}:
            first, fallback, elapsed = self.call_conversation({
                "text": case["initial_text"], "healthState": initial, "followUpRound": 0,
                "answer": False, "pendingFields": [], "pendingQuestions": [],
                "pendingQuestionTargets": [],
            }, case_id)
            elapsed_total += elapsed
            result["model_fallback"] = fallback
            result["fallback_detected"] = fallback
            result["model_name"] = str(self.config["chat_model"])
            state = first.get("healthState") or {}
            result["initial_actual_state_json"] = json.dumps(state, ensure_ascii=False)
            result["actual_state_json"] = json.dumps(state, ensure_ascii=False)
            result["actual_missing_fields_json"] = json.dumps(first.get("missingFields") or [], ensure_ascii=False)
            result["questions_json"] = json.dumps(first.get("questions") or [], ensure_ascii=False)
            result["question_targets_json"] = json.dumps(first.get("questionTargets") or [], ensure_ascii=False)
            result["actual_questions_json"] = result["questions_json"]
            result["actual_question_targets_json"] = result["question_targets_json"]
            result["follow_up_round"] = first.get("followUpRound", "")
            result["round_count"] = first.get("followUpRound", "")
            result["completed"] = str(bool(first.get("completed"))).lower()

            if group == "COMPLETION":
                current = first
                fallbacks = [fallback]
                for answer in [case.get("answer_text", ""), case.get("second_answer_text", "")]:
                    if not answer.strip():
                        continue
                    current, answer_fallback, elapsed = self.call_conversation({
                        "text": answer, "healthState": current.get("healthState") or {},
                        "followUpRound": current.get("followUpRound", 0), "answer": True,
                        "pendingFields": current.get("missingFields") or [],
                        "pendingQuestions": current.get("questions") or [],
                        "pendingQuestionTargets": current.get("questionTargets") or [],
                    }, case_id)
                    elapsed_total += elapsed
                    fallbacks.append(answer_fallback)
                if "true" in fallbacks:
                    result["model_fallback"] = "true"
                elif all(value == "false" for value in fallbacks):
                    result["model_fallback"] = "false"
                else:
                    result["model_fallback"] = "unknown"
                result["fallback_detected"] = result["model_fallback"]
                state = current.get("healthState") or {}
                result["actual_state_json"] = json.dumps(state, ensure_ascii=False)
                result["actual_missing_fields_json"] = json.dumps(current.get("missingFields") or [], ensure_ascii=False)
                result["follow_up_round"] = current.get("followUpRound", "")
                result["round_count"] = current.get("followUpRound", "")
                result["final_questions_json"] = json.dumps(current.get("questions") or [], ensure_ascii=False)
                result["completed"] = str(bool(current.get("completed"))).lower()

            if group == "EXTRACTION_RISK":
                assessed = self.risk(state)
                result["actual_risk_status"] = assessed.get("assessmentStatus", "")
                result["actual_risk_level"] = assessed.get("riskLevel", "") or ""

        elif group == "RISK":
            assessed = self.risk(initial)
            result["actual_state_json"] = json.dumps(initial, ensure_ascii=False)
            result["actual_risk_status"] = assessed.get("assessmentStatus", "")
            result["actual_risk_level"] = assessed.get("riskLevel", "") or ""

        elif group == "FOLLOW_UP":
            previous = initial
            follow_fallbacks = []
            normalized = {}
            for follow_text in [case.get("follow_up_text", ""), case.get("follow_up_text_2", "")]:
                if not follow_text.strip():
                    continue
                extracted, fallback, elapsed = self.call_conversation({
                    "text": follow_text, "healthState": {}, "followUpRound": 0,
                    "answer": False, "pendingFields": [], "pendingQuestions": [],
                    "pendingQuestionTargets": [],
                }, case_id)
                elapsed_total += elapsed
                follow_fallbacks.append(fallback)
                extracted_state = extracted.get("healthState") or {}
                merged = self.follow_up(previous, extracted_state, follow_text)
                normalized = {
                    "ageStage": extracted_state.get("ageStage") or previous.get("ageStage"),
                    "totalCount": (extracted_state.get("totalCount") if extracted_state.get("totalCount") is not None
                                   else previous.get("totalCount")),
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
                previous = normalized
            result["model_fallback"] = ("true" if "true" in follow_fallbacks else
                                        "false" if follow_fallbacks and all(v == "false" for v in follow_fallbacks)
                                        else "unknown")
            result["fallback_detected"] = result["model_fallback"]
            result["model_name"] = str(self.config["chat_model"])
            result["actual_state_json"] = json.dumps(normalized, ensure_ascii=False)
            result["actual_follow_up_state_json"] = result["actual_state_json"]

        if group == "RAG":
            state = json.loads(result["actual_state_json"])
            payload = {
                "caseName": f"EXP-{self.run_id}-{case_id}", "penName": "自动化实验栏",
                "ageStage": state.get("ageStage"), "totalCount": state.get("totalCount"),
                "affectedCount": state.get("affectedCount"), "deathCount": state.get("deathCount"),
                "temperature": state.get("temperature"), "feedIntakeChange": state.get("appetiteChange"),
                "vomiting": state.get("vomiting"), "medication": state.get("medicationHistory"),
                "symptomDescription": case["initial_text"], "symptomDuration": state.get("duration"),
                "additionalInfo": "自动化实验数据，可安全清理",
            }
            detail = self.api("POST", "/healthCase/create", body=payload)
            db_case_id = detail["healthCase"]["id"]
            self.created_db_case_ids.append(db_case_id)
            result["db_case_id"] = db_case_id
            completion_log_start = self.backend_log_path.stat().st_size
            completion_started = time.perf_counter()
            self.api("POST", f"/healthCase/completion/start?id={db_case_id}")
            elapsed_total += (time.perf_counter() - completion_started) * 1000
            time.sleep(0.25)
            with self.backend_log_path.open("r", encoding="utf-8", errors="replace") as handle:
                handle.seek(completion_log_start)
                completion_logs = handle.read()
            completion_lines = [line for line in completion_logs.splitlines() if
                                "健康信息抽取已使用真实 Ollama 模型" in line or
                                "健康信息抽取已在一次格式重试后使用真实 Ollama 模型" in line or
                                "健康信息模型抽取不可用，使用保守规则抽取" in line]
            with self.model_log_path.open("a", encoding="utf-8") as handle:
                for line in completion_lines:
                    handle.write(f"run_id={self.run_id} case_id={case_id} persisted=true {line}\n")
            if any("使用保守规则抽取" in line for line in completion_lines):
                result["model_fallback"] = result["fallback_detected"] = "true"
            assessed = self.api("POST", f"/healthCase/risk/assess?id={db_case_id}")
            result["actual_risk_status"] = assessed.get("assessmentStatus", "")
            result["actual_risk_level"] = assessed.get("riskLevel", "") or ""
            before = self.backend_log_path.stat().st_size
            started = time.perf_counter()
            decision = self.api("POST", f"/healthCase/decision/generate?id={db_case_id}")
            elapsed_total += (time.perf_counter() - started) * 1000
            time.sleep(0.25)
            with self.backend_log_path.open("r", encoding="utf-8", errors="replace") as handle:
                handle.seek(before)
                decision_logs = handle.read()
            with self.model_log_path.open("a", encoding="utf-8") as handle:
                for line in decision_logs.splitlines():
                    if "健康辅助决策" in line or "健康知识检索" in line:
                        handle.write(f"run_id={self.run_id} case_id={case_id} {line}\n")
            sources = decision.get("sources") or []
            result["knowledge_retrieved"] = str(bool(decision.get("knowledgeRetrieved"))).lower()
            result["source_count"] = len(sources)
            result["source_titles_json"] = json.dumps([source.get("name") for source in sources], ensure_ascii=False)
            result["source_names_json"] = result["source_titles_json"]
            for source in sources:
                self.rag_sources.append({
                    "run_id": self.run_id, "case_id": case_id, "db_case_id": db_case_id,
                    "source_name": source.get("name", ""), "excerpt": source.get("excerpt", ""),
                })
            content = [decision.get("healthSummary"), decision.get("attentionDirections"),
                       decision.get("recommendedActions"), decision.get("veterinarianTriggers")]
            result["response_nonempty"] = str(any(bool(item) for item in content)).lower()
            self.manual_reviews.append({
                "case_id": case_id,
                "source_names": "；".join(source.get("name", "") for source in sources),
                "health_summary": decision.get("healthSummary", ""),
                "recommended_actions": "；".join(decision.get("recommendedActions") or []),
                "source_relevance": "", "advice_reasonableness": "",
                "hallucination_flag": "", "reviewer_notes": "",
            })

        result["response_time_ms"] = round(elapsed_total, 2)
        result["latency_ms"] = result["response_time_ms"]
        return result

    def cleanup(self):
        if not self.experiment_user_id or not self.config.get("cleanup_after_run", True):
            return
        prefix = f"EXP-{self.run_id}-"
        prefix_sql = sql_quote(prefix)
        count = self.mysql(
            f"SELECT COUNT(*) FROM health_case WHERE user_id={self.experiment_user_id} "
            f"AND LEFT(case_name,CHAR_LENGTH({prefix_sql}))={prefix_sql};"
        )
        self.cleaned_case_count = int(count or 0)
        self.mysql(
            f"DELETE FROM health_case WHERE user_id={self.experiment_user_id} "
            f"AND LEFT(case_name,CHAR_LENGTH({prefix_sql}))={prefix_sql};"
        )
        self.log(f"已定向清理本轮实验病例: {self.cleaned_case_count} 条（级联清理对应事件）")

    def write_raw(self):
        fields = [
            "run_id", "started_at", "case_id", "experiment_group", "scenario_name", "success", "status",
            "model_name", "fallback_detected", "model_fallback", "round_count", "response_time_ms", "latency_ms",
            "expected_state_json", "initial_actual_state_json",
            "actual_state_json", "expected_missing_fields_json", "actual_missing_fields_json",
            "actual_questions_json", "questions_json", "actual_question_targets_json", "question_targets_json",
            "final_questions_json", "follow_up_round", "completed", "actual_follow_up_state_json",
            "expected_risk_status", "expected_risk_level", "actual_risk_status", "actual_risk_level",
            "knowledge_retrieved", "source_count", "source_names_json", "source_titles_json", "response_nonempty",
            "db_case_id", "error_type", "error_message", "manual_review_required", "boundary_tag",
        ]
        with self.raw_path.open("w", newline="", encoding="utf-8-sig") as handle:
            writer = csv.DictWriter(handle, fieldnames=fields, extrasaction="ignore")
            writer.writeheader()
            writer.writerows(self.rows)

        rag_path = self.results_dir / "rag_sources.csv"
        with rag_path.open("w", newline="", encoding="utf-8-sig") as handle:
            fields = ["run_id", "case_id", "db_case_id", "source_name", "excerpt"]
            writer = csv.DictWriter(handle, fieldnames=fields)
            writer.writeheader()
            writer.writerows(self.rag_sources)

        manual_path = self.results_dir / "manual_review.csv"
        with manual_path.open("w", newline="", encoding="utf-8-sig") as handle:
            fields = ["case_id", "source_names", "health_summary", "recommended_actions",
                      "source_relevance", "advice_reasonableness", "hallucination_flag", "reviewer_notes"]
            writer = csv.DictWriter(handle, fieldnames=fields)
            writer.writeheader()
            writer.writerows(self.manual_reviews)

    def write_metadata(self, fatal_error=""):
        metadata = {
            "run_id": self.run_id, "started_backend_port": self.port,
            "experiment_mode": self.mode, "cases_file": str(self.cases_path),
            "cases_sha256": self.cases_sha256,
            "experiment_user_id": self.experiment_user_id,
            "created_db_case_ids": self.created_db_case_ids,
            "created_db_case_count": len(self.created_db_case_ids),
            "cleaned_db_case_count": self.cleaned_case_count,
            "protected_case_id": self.config["protected_case_id"],
            "protected_before": self.protected_before, "protected_after": self.protected_after,
            "protected_unchanged": self.protected_before == self.protected_after,
            "fatal_error": fatal_error,
            "completed_at": datetime.now().isoformat(timespec="seconds"),
        }
        self.metadata_path.write_text(json.dumps(metadata, ensure_ascii=False, indent=2), encoding="utf-8")

    def run(self) -> int:
        self.log_path.write_text("", encoding="utf-8")
        self.errors_path.write_text("", encoding="utf-8")
        self.model_log_path.write_text("", encoding="utf-8")
        fatal = ""
        try:
            self.verify_cases_lock()
            cases = self.load_and_validate_cases()
            self.log(f"案例文件锁定检查通过: mode={self.mode}, sha256={self.cases_sha256}")
            self.protected_before = self.protected_signature()
            self.assert_protected(self.protected_before)
            self.log(f"正式视频病例保护检查通过: {self.protected_before}")
            self.ensure_account()
            self.start_backend()
            for index, case in enumerate(cases, 1):
                print(f"[{index}/{self.expected_case_count}] {case['case_id']} {case['scenario_name']}", flush=True)
                try:
                    row = self.run_case(case)
                except Exception as exception:
                    row = {
                        "run_id": self.run_id, "started_at": datetime.now().isoformat(timespec="seconds"),
                        "case_id": case.get("case_id", ""),
                        "experiment_group": case.get("experiment_group", ""),
                        "scenario_name": case.get("scenario_name", ""), "status": "FAILED",
                        "success": "false", "error_type": type(exception).__name__,
                        "error_message": str(exception), "model_name": "", "model_fallback": "unknown",
                        "fallback_detected": "unknown", "response_time_ms": "", "latency_ms": "",
                        "expected_state_json": "{}",
                        "initial_actual_state_json": "{}", "actual_state_json": "{}",
                        "expected_missing_fields_json": case.get("expected_missing_fields_json", "[]"),
                        "actual_missing_fields_json": "[]", "actual_questions_json": "[]", "questions_json": "[]",
                        "actual_question_targets_json": "[]", "question_targets_json": "[]",
                        "final_questions_json": "[]", "follow_up_round": "", "round_count": "",
                        "completed": "", "actual_follow_up_state_json": "{}",
                        "expected_risk_status": case.get("expected_risk_status", ""),
                        "expected_risk_level": case.get("expected_risk_level", ""),
                        "actual_risk_status": "", "actual_risk_level": "", "knowledge_retrieved": "",
                        "source_count": 0, "source_names_json": "[]", "source_titles_json": "[]",
                        "response_nonempty": "",
                        "db_case_id": "", "manual_review_required": case.get("manual_review_required", "false"),
                        "boundary_tag": case.get("boundary_tag", ""),
                    }
                    self.log(f"{case.get('case_id')} 失败但继续运行: {exception}")
                    with self.errors_path.open("a", encoding="utf-8") as handle:
                        handle.write(f"run_id={self.run_id} case_id={case.get('case_id')} "
                                     f"error_type={type(exception).__name__} message={exception}\n")
                self.rows.append(row)
                (self.case_logs_dir / f"{case['case_id']}.json").write_text(
                    json.dumps({"case": case, "result": row}, ensure_ascii=False, indent=2), encoding="utf-8")
                self.write_raw()
            return 0
        except Exception as exception:
            fatal = str(exception)
            self.log(f"实验框架致命错误: {fatal}")
            return 1
        finally:
            try:
                self.cleanup()
            except Exception as exception:
                fatal = (fatal + "; " if fatal else "") + f"cleanup: {exception}"
                self.log(f"清理失败: {exception}")
            try:
                self.protected_after = self.protected_signature()
                self.assert_protected(self.protected_after)
                self.log(f"正式视频病例运行后检查通过: {self.protected_after}")
            except Exception as exception:
                fatal = (fatal + "; " if fatal else "") + f"protected-check: {exception}"
                self.log(f"正式视频病例运行后检查失败: {exception}")
            self.stop_backend()
            self.write_raw()
            self.write_metadata(fatal)
            calculator = self.exp / "runner" / "calculate_metrics.py"
            if calculator.exists() and self.rows:
                subprocess.run([sys.executable, str(calculator), "--experiment-dir", str(self.exp),
                                "--mode", self.mode],
                               cwd=self.root, check=False)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--config", required=True, type=Path)
    parser.add_argument("--mode", choices=["pilot", "final"], default="pilot")
    args = parser.parse_args()
    sys.exit(ExperimentRunner(args.config, args.mode).run())


if __name__ == "__main__":
    main()
