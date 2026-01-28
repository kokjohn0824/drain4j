#!/usr/bin/env python3
"""
Agent Orchestrator - 使用 Cursor Agent (Headless Mode) 作為 Subagents

使用 `agent` CLI 指令來協調多個 AI agents：
1. Planning Agent: 分析 milestone 並產生 tickets
2. Coding Agents: 領取 tickets 並實作程式碼
3. Review Agent: 程式碼審查
4. Test Agent: 執行測試
5. Commit Agent: 提交變更

參考: https://cursor.com/cn/docs/cli/headless

用法:
    python agent_orchestrator.py plan docs/06-milestone-benchmarking-drain3.md
    python agent_orchestrator.py work --parallel 3
    python agent_orchestrator.py full docs/01-milestone-core-mvp.md
"""

import argparse
import asyncio
import json
import logging
import os
import shutil
import subprocess
import sys
import uuid
from dataclasses import dataclass, field, asdict
from datetime import datetime
from enum import Enum
from pathlib import Path
from typing import List, Optional, Dict, Any, Tuple

# ============================================================================
# 設定與常數
# ============================================================================

PROJECT_ROOT = Path(__file__).parent.parent
TICKETS_DIR = PROJECT_ROOT / ".tickets"
LOGS_DIR = PROJECT_ROOT / ".agent-logs"
MAX_PARALLEL_AGENTS = 3

# Agent CLI 設定
AGENT_CMD = os.environ.get("AGENT_CMD", "agent")
AGENT_OUTPUT_FORMAT = os.environ.get("AGENT_OUTPUT_FORMAT", "text")
AGENT_FORCE = os.environ.get("AGENT_FORCE", "true").lower() == "true"

# 設定 logging
logging.basicConfig(
    level=logging.INFO,
    format='%(asctime)s [%(levelname)s] %(message)s',
    datefmt='%Y-%m-%d %H:%M:%S'
)
logger = logging.getLogger(__name__)


# ============================================================================
# 資料模型
# ============================================================================

class TicketStatus(Enum):
    PENDING = "pending"
    IN_PROGRESS = "in_progress"
    COMPLETED = "completed"
    FAILED = "failed"


class TicketType(Enum):
    FEATURE = "feature"
    TEST = "test"
    REFACTOR = "refactor"
    DOCS = "docs"
    BUGFIX = "bugfix"


@dataclass
class Ticket:
    """工作票據"""
    id: str
    title: str
    description: str
    type: TicketType = TicketType.FEATURE
    priority: int = 5
    status: TicketStatus = TicketStatus.PENDING
    estimated_complexity: str = "medium"
    dependencies: List[str] = field(default_factory=list)
    acceptance_criteria: List[str] = field(default_factory=list)
    files_to_create: List[str] = field(default_factory=list)
    files_to_modify: List[str] = field(default_factory=list)
    created_at: str = field(default_factory=lambda: datetime.now().isoformat())
    completed_at: Optional[str] = None
    agent_output: Optional[str] = None

    def to_dict(self) -> Dict[str, Any]:
        data = asdict(self)
        data['type'] = self.type.value
        data['status'] = self.status.value
        return data

    @classmethod
    def from_dict(cls, data: Dict[str, Any]) -> 'Ticket':
        data = data.copy()
        data['type'] = TicketType(data.get('type', 'feature'))
        data['status'] = TicketStatus(data.get('status', 'pending'))
        # 移除不在 dataclass 中的欄位
        valid_fields = {f.name for f in cls.__dataclass_fields__.values()}
        data = {k: v for k, v in data.items() if k in valid_fields}
        return cls(**data)

    def save(self, base_dir: Path):
        """儲存 ticket 到對應狀態目錄"""
        status_dir = base_dir / self.status.value
        status_dir.mkdir(parents=True, exist_ok=True)
        
        # 從其他狀態目錄移除
        for status in TicketStatus:
            old_file = base_dir / status.value / f"{self.id}.json"
            if old_file.exists() and status != self.status:
                old_file.unlink()
        
        # 儲存到新位置
        file_path = status_dir / f"{self.id}.json"
        with open(file_path, 'w', encoding='utf-8') as f:
            json.dump(self.to_dict(), f, indent=2, ensure_ascii=False)
        
        return file_path


@dataclass
class AgentResult:
    """Agent 執行結果"""
    success: bool
    output: str
    error: Optional[str] = None
    duration_seconds: float = 0.0
    exit_code: int = 0


# ============================================================================
# Cursor Agent 呼叫器
# ============================================================================

class CursorAgentCaller:
    """
    Cursor Agent 呼叫器
    
    使用 `agent` CLI 指令執行 headless mode 操作。
    參考: https://cursor.com/cn/docs/cli/headless
    """
    
    def __init__(
        self,
        dry_run: bool = False,
        output_format: str = "text",
        force: bool = True
    ):
        self.dry_run = dry_run
        self.output_format = output_format
        self.force = force
        self.logs_dir = LOGS_DIR
        self.logs_dir.mkdir(parents=True, exist_ok=True)
    
    def check_agent_available(self) -> bool:
        """檢查 agent 指令是否可用"""
        return shutil.which(AGENT_CMD) is not None
    
    async def call(
        self,
        prompt: str,
        context_files: Optional[List[str]] = None,
        timeout: int = 600,
        working_dir: Optional[Path] = None
    ) -> AgentResult:
        """
        呼叫 Cursor Agent
        
        Args:
            prompt: 給 agent 的提示
            context_files: 需要讀取的上下文檔案
            timeout: 超時秒數
            working_dir: 工作目錄
        
        Returns:
            AgentResult: 執行結果
        """
        start_time = datetime.now()
        log_file = self.logs_dir / f"agent-{start_time.strftime('%Y%m%d%H%M%S')}-{uuid.uuid4().hex[:8]}.log"
        
        if self.dry_run:
            logger.info(f"[DRY RUN] Would call agent with prompt: {prompt[:100]}...")
            return AgentResult(
                success=True,
                output="[DRY RUN] Agent call skipped",
                duration_seconds=0.0
            )
        
        # 建構指令
        cmd = [AGENT_CMD, "-p"]
        
        if self.force:
            cmd.append("--force")
        
        cmd.extend(["--output-format", self.output_format])
        
        # 組合 prompt 和 context 檔案
        full_prompt = prompt
        if context_files:
            files_str = " ".join(context_files)
            full_prompt = f"{prompt}\n\n相關檔案: {files_str}"
        
        cmd.append(full_prompt)
        
        # 記錄呼叫資訊
        with open(log_file, 'w', encoding='utf-8') as f:
            f.write(f"=== Agent Call ===\n")
            f.write(f"Timestamp: {start_time.isoformat()}\n")
            f.write(f"Command: {' '.join(cmd[:5])}...\n")
            f.write(f"Prompt length: {len(prompt)}\n")
            f.write(f"Context files: {context_files}\n")
            f.write(f"=== Output ===\n")
        
        try:
            # 執行 agent 指令
            process = await asyncio.create_subprocess_exec(
                *cmd,
                stdout=asyncio.subprocess.PIPE,
                stderr=asyncio.subprocess.PIPE,
                cwd=working_dir or PROJECT_ROOT
            )
            
            stdout, stderr = await asyncio.wait_for(
                process.communicate(),
                timeout=timeout
            )
            
            output = stdout.decode('utf-8', errors='replace')
            error_output = stderr.decode('utf-8', errors='replace')
            
            # 記錄輸出
            with open(log_file, 'a', encoding='utf-8') as f:
                f.write(output)
                if error_output:
                    f.write(f"\n=== Stderr ===\n{error_output}")
                f.write(f"\n=== End ===\n")
                f.write(f"Exit code: {process.returncode}\n")
            
            duration = (datetime.now() - start_time).total_seconds()
            
            # 處理串流 JSON 輸出
            if self.output_format == "stream-json":
                await self._process_stream_output(output)
            
            success = process.returncode == 0
            
            if success:
                logger.info(f"Agent 執行完成，耗時 {duration:.2f}s，Log: {log_file}")
            else:
                logger.error(f"Agent 執行失敗 (exit code: {process.returncode})")
            
            return AgentResult(
                success=success,
                output=output,
                error=error_output if error_output else None,
                duration_seconds=duration,
                exit_code=process.returncode
            )
            
        except asyncio.TimeoutError:
            logger.error(f"Agent 呼叫超時 ({timeout}s)")
            return AgentResult(
                success=False,
                output="",
                error=f"Timeout after {timeout} seconds",
                exit_code=-1
            )
        except FileNotFoundError:
            logger.error(f"找不到 agent 指令: {AGENT_CMD}")
            return AgentResult(
                success=False,
                output="",
                error=f"Agent command not found: {AGENT_CMD}",
                exit_code=-1
            )
        except Exception as e:
            logger.error(f"Agent 呼叫異常: {e}")
            return AgentResult(
                success=False,
                output="",
                error=str(e),
                exit_code=-1
            )
    
    async def _process_stream_output(self, output: str):
        """處理串流 JSON 輸出並顯示進度"""
        for line in output.strip().split('\n'):
            if not line:
                continue
            try:
                data = json.loads(line)
                msg_type = data.get('type')
                subtype = data.get('subtype')
                
                if msg_type == 'system' and subtype == 'init':
                    model = data.get('model', 'unknown')
                    logger.info(f"使用模型: {model}")
                
                elif msg_type == 'tool_call':
                    if subtype == 'started':
                        if 'writeToolCall' in data.get('tool_call', {}):
                            path = data['tool_call']['writeToolCall'].get('args', {}).get('path', 'unknown')
                            logger.info(f"寫入檔案: {path}")
                        elif 'readToolCall' in data.get('tool_call', {}):
                            path = data['tool_call']['readToolCall'].get('args', {}).get('path', 'unknown')
                            logger.info(f"讀取檔案: {path}")
                
                elif msg_type == 'result':
                    duration = data.get('duration_ms', 0)
                    logger.info(f"完成，耗時 {duration}ms")
                    
            except json.JSONDecodeError:
                pass  # 忽略非 JSON 行
    
    async def call_for_json_output(
        self,
        prompt: str,
        output_file: Path,
        context_files: Optional[List[str]] = None,
        timeout: int = 600
    ) -> Tuple[bool, Optional[Dict]]:
        """
        呼叫 agent 並期望 JSON 輸出
        
        Args:
            prompt: 提示詞
            output_file: 期望的輸出檔案路徑
            context_files: 上下文檔案
            timeout: 超時秒數
        
        Returns:
            (success, json_data)
        """
        if self.dry_run:
            logger.info(f"[DRY RUN] Would create JSON output: {output_file}")
            # 產生 mock 資料
            mock_data = self._create_mock_json(prompt)
            output_file.parent.mkdir(parents=True, exist_ok=True)
            with open(output_file, 'w', encoding='utf-8') as f:
                json.dump(mock_data, f, indent=2, ensure_ascii=False)
            return True, mock_data
        
        # 修改 prompt 要求輸出到檔案
        full_prompt = f"""{prompt}

請將結果以 JSON 格式寫入檔案: {output_file}"""
        
        result = await self.call(
            full_prompt,
            context_files=context_files,
            timeout=timeout
        )
        
        if result.success and output_file.exists():
            try:
                with open(output_file, 'r', encoding='utf-8') as f:
                    data = json.load(f)
                return True, data
            except json.JSONDecodeError as e:
                logger.error(f"無法解析 JSON 輸出: {e}")
                return False, None
        
        return False, None
    
    def _create_mock_json(self, prompt: str) -> Dict:
        """建立 mock JSON 回應"""
        if "規劃" in prompt or "planning" in prompt.lower():
            return {
                "tickets": [
                    {
                        "id": "TICKET-001-setup",
                        "title": "設定專案結構",
                        "description": "建立 Maven 專案結構與基本設定",
                        "type": "feature",
                        "priority": 1,
                        "estimated_complexity": "low",
                        "dependencies": [],
                        "acceptance_criteria": ["pom.xml 存在", "專案可編譯"],
                        "files_to_create": ["pom.xml"],
                        "files_to_modify": []
                    },
                    {
                        "id": "TICKET-002-config",
                        "title": "實作設定類別",
                        "description": "建立 DrainConfig 與 MaskConfig",
                        "type": "feature",
                        "priority": 2,
                        "estimated_complexity": "low",
                        "dependencies": ["TICKET-001-setup"],
                        "acceptance_criteria": ["設定類別可正常使用"],
                        "files_to_create": ["src/main/java/com/cht/drain4j/config/DrainConfig.java"],
                        "files_to_modify": []
                    },
                    {
                        "id": "TICKET-003-core",
                        "title": "實作核心引擎",
                        "description": "建立 DrainEngine 核心演算法",
                        "type": "feature",
                        "priority": 3,
                        "estimated_complexity": "high",
                        "dependencies": ["TICKET-002-config"],
                        "acceptance_criteria": ["核心演算法可運作", "有單元測試"],
                        "files_to_create": ["src/main/java/com/cht/drain4j/core/DrainEngine.java"],
                        "files_to_modify": []
                    }
                ]
            }
        return {"status": "completed", "message": "Task completed"}


# ============================================================================
# Agent 類別
# ============================================================================

class BaseAgent:
    """Agent 基礎類別"""
    
    def __init__(self, caller: CursorAgentCaller):
        self.caller = caller
        self.name = self.__class__.__name__
    
    async def run(self, **kwargs) -> AgentResult:
        raise NotImplementedError


class PlanningAgent(BaseAgent):
    """規劃 Agent - 分析 milestone 並產生 tickets"""
    
    async def run(self, milestone_file: Path) -> List[Ticket]:
        logger.info(f"[PlanningAgent] 分析 milestone: {milestone_file}")
        
        if not milestone_file.exists():
            raise FileNotFoundError(f"Milestone file not found: {milestone_file}")
        
        tickets_output = TICKETS_DIR / "generated-tickets.json"
        
        prompt = f"""你是一個專案規劃 Agent。請分析 milestone 文件並產生 tickets。

請讀取檔案 {milestone_file} 的內容，然後產生 JSON 格式的 tickets 列表。

每個 ticket 包含:
- id: 唯一識別碼 (格式: TICKET-xxx-描述)
- title: 簡短標題
- description: 詳細描述
- type: 類型 (feature/test/refactor/docs)
- priority: 優先級 (1-5, 1最高)
- estimated_complexity: 複雜度 (low/medium/high)
- dependencies: 依賴的其他 ticket ID 列表
- acceptance_criteria: 驗收標準列表
- files_to_create: 需要建立的檔案
- files_to_modify: 需要修改的檔案

請確保：
1. Tickets 之間的依賴關係正確
2. 每個 ticket 都是獨立可完成的工作單元
3. 複雜的任務要拆分成多個小 tickets
4. 按照優先級排序

格式為: {{"tickets": [...]}}"""

        success, data = await self.caller.call_for_json_output(
            prompt,
            tickets_output,
            context_files=[str(milestone_file)]
        )
        
        if not success or not data:
            logger.error("[PlanningAgent] 無法產生 tickets")
            return []
        
        # 解析 tickets
        tickets = []
        for t in data.get("tickets", []):
            try:
                ticket = Ticket(
                    id=t.get("id", f"TICKET-{uuid.uuid4().hex[:8]}"),
                    title=t.get("title", "Untitled"),
                    description=t.get("description", ""),
                    type=TicketType(t.get("type", "feature")),
                    priority=t.get("priority", 5),
                    estimated_complexity=t.get("estimated_complexity", "medium"),
                    dependencies=t.get("dependencies", []),
                    acceptance_criteria=t.get("acceptance_criteria", []),
                    files_to_create=t.get("files_to_create", []),
                    files_to_modify=t.get("files_to_modify", [])
                )
                tickets.append(ticket)
            except Exception as e:
                logger.warning(f"解析 ticket 失敗: {e}")
        
        logger.info(f"[PlanningAgent] 產生 {len(tickets)} 個 tickets")
        return tickets


class CodingAgent(BaseAgent):
    """編碼 Agent - 實作 ticket 所描述的功能"""
    
    async def run(self, ticket: Ticket) -> AgentResult:
        logger.info(f"[CodingAgent] 處理 ticket: {ticket.id} - {ticket.title}")
        
        ticket.status = TicketStatus.IN_PROGRESS
        ticket.save(TICKETS_DIR)
        
        # 準備 acceptance criteria
        criteria_str = "\n".join(f"- {c}" for c in ticket.acceptance_criteria) or "- 程式碼可編譯"
        files_create_str = ", ".join(ticket.files_to_create) or "無"
        files_modify_str = ", ".join(ticket.files_to_modify) or "無"
        
        prompt = f"""你是一個專業的 Java 開發 Agent。請根據以下 ticket 實作程式碼。

專案根目錄: {PROJECT_ROOT}

## Ticket 資訊
- ID: {ticket.id}
- 標題: {ticket.title}
- 描述: {ticket.description}
- 類型: {ticket.type.value}
- 複雜度: {ticket.estimated_complexity}

## 需要建立的檔案
{files_create_str}

## 需要修改的檔案
{files_modify_str}

## 驗收標準
{criteria_str}

## 請執行以下步驟:
1. 閱讀相關的現有程式碼 (如果有)
2. 實作 ticket 所描述的功能
3. 確保程式碼符合 Java 最佳實踐
4. 新增必要的 import 語句
5. 確保程式碼可以編譯
6. 如果適當，新增對應的單元測試

完成後，說明你所做的變更。"""

        # 收集 context 檔案
        context_files = []
        for f in ticket.files_to_modify:
            file_path = PROJECT_ROOT / f
            if file_path.exists():
                context_files.append(str(file_path))
        
        result = await self.caller.call(
            prompt,
            context_files=context_files if context_files else None,
            timeout=600
        )
        
        if result.success:
            ticket.status = TicketStatus.COMPLETED
            ticket.completed_at = datetime.now().isoformat()
            ticket.agent_output = result.output[:1000]  # 截斷過長輸出
            logger.info(f"[CodingAgent] Ticket {ticket.id} 完成")
        else:
            ticket.status = TicketStatus.FAILED
            ticket.agent_output = result.error
            logger.error(f"[CodingAgent] Ticket {ticket.id} 失敗: {result.error}")
        
        ticket.save(TICKETS_DIR)
        return result


class ReviewAgent(BaseAgent):
    """審查 Agent - 審查程式碼變更"""
    
    async def run(self, changed_files: List[str]) -> AgentResult:
        logger.info(f"[ReviewAgent] 審查 {len(changed_files)} 個檔案")
        
        if not changed_files:
            return AgentResult(success=True, output="No files to review")
        
        review_output = PROJECT_ROOT / "code-review.md"
        files_str = "\n".join(f"- {f}" for f in changed_files)
        
        prompt = f"""你是一個程式碼審查 Agent。請審查以下變更的檔案並將結果寫入 {review_output}：

變更的檔案:
{files_str}

請檢查:
1. 程式碼品質與風格一致性
2. 潛在的 bugs 或問題
3. 效能考量
4. 安全性問題
5. 測試覆蓋率

請在 {review_output} 中輸出:
- 狀態: APPROVED 或 CHANGES_REQUESTED
- 摘要: 簡短的審查摘要
- 問題: 發現的問題列表 (如果有)
- 建議: 改進建議"""

        return await self.caller.call(
            prompt,
            context_files=[str(PROJECT_ROOT / f) for f in changed_files if (PROJECT_ROOT / f).exists()]
        )


class TestAgent(BaseAgent):
    """測試 Agent - 執行測試"""
    
    async def run(self) -> AgentResult:
        logger.info("[TestAgent] 執行測試")
        
        test_report = PROJECT_ROOT / "test-report.md"
        
        prompt = f"""你是一個測試 Agent。請在專案目錄 {PROJECT_ROOT} 執行以下任務:

1. 檢查專案是否有 pom.xml 或 build.gradle
2. 如果有，執行測試: mvn test 或 gradle test
3. 分析測試結果
4. 如果有測試失敗，分析失敗原因
5. 將結果寫入 {test_report}

請在報告中包含:
- 測試摘要
- 通過/失敗的測試數量
- 失敗測試的詳細資訊 (如果有)
- 修復建議"""

        return await self.caller.call(prompt, timeout=600)


class CommitAgent(BaseAgent):
    """提交 Agent - 產生 commit message 並提交"""
    
    async def run(self, ticket: Ticket) -> AgentResult:
        logger.info(f"[CommitAgent] 準備提交 ticket: {ticket.id}")
        
        # 檢查是否有變更
        result = subprocess.run(
            ["git", "status", "--porcelain"],
            capture_output=True,
            text=True,
            cwd=PROJECT_ROOT
        )
        
        changes = result.stdout.strip()
        if not changes:
            logger.info("[CommitAgent] 沒有變更需要提交")
            return AgentResult(success=True, output="No changes to commit")
        
        prompt = f"""你是一個 Git Commit Agent。請根據以下變更產生適當的 commit 並提交。

專案目錄: {PROJECT_ROOT}
Ticket ID: {ticket.id}
Ticket 標題: {ticket.title}

目前的變更:
{changes}

請:
1. 分析變更內容
2. 執行 git add 將相關檔案加入暫存區
3. 產生符合 Conventional Commits 格式的 commit message
4. 執行 git commit

Commit message 格式:
<type>(<scope>): <description>

[optional body]

Refs: {ticket.id}

Type 應該是: feat, fix, docs, style, refactor, test, chore"""

        return await self.caller.call(prompt)


# ============================================================================
# Orchestrator - 協調器
# ============================================================================

class AgentOrchestrator:
    """Agent 協調器"""
    
    def __init__(
        self,
        dry_run: bool = False,
        max_parallel: int = MAX_PARALLEL_AGENTS,
        output_format: str = "text",
        force: bool = True
    ):
        self.dry_run = dry_run
        self.max_parallel = max_parallel
        self.caller = CursorAgentCaller(
            dry_run=dry_run,
            output_format=output_format,
            force=force
        )
        
        # 初始化目錄
        for status in TicketStatus:
            (TICKETS_DIR / status.value).mkdir(parents=True, exist_ok=True)
        LOGS_DIR.mkdir(parents=True, exist_ok=True)
    
    def check_prerequisites(self) -> bool:
        """檢查前置條件"""
        if not self.caller.check_agent_available():
            logger.error(f"找不到 '{AGENT_CMD}' 指令")
            logger.info("請確保已安裝 Cursor CLI 並且 agent 指令可用")
            logger.info("參考: https://cursor.com/cn/docs/cli/headless")
            return False
        return True
    
    async def plan(self, milestone_file: Path) -> List[Ticket]:
        """執行規劃階段"""
        agent = PlanningAgent(self.caller)
        tickets = await agent.run(milestone_file)
        
        # 儲存 tickets
        for ticket in tickets:
            ticket.save(TICKETS_DIR)
            logger.info(f"  Created: {ticket.id} - {ticket.title}")
        
        return tickets
    
    async def work(self) -> Dict[str, int]:
        """處理所有 pending tickets"""
        results = {"completed": 0, "failed": 0, "skipped": 0}
        
        # 迭代處理直到沒有可處理的 tickets
        max_iterations = 20
        for iteration in range(max_iterations):
            pending_dir = TICKETS_DIR / TicketStatus.PENDING.value
            pending_files = list(pending_dir.glob("*.json"))
            
            if not pending_files:
                break
            
            # 載入並過濾可處理的 tickets
            processable = []
            for f in pending_files:
                with open(f, 'r', encoding='utf-8') as fp:
                    ticket = Ticket.from_dict(json.load(fp))
                
                if self._check_dependencies(ticket):
                    processable.append(ticket)
            
            if not processable:
                if pending_files:
                    logger.warning(f"還有 {len(pending_files)} 個 tickets 但依賴未滿足")
                    results["skipped"] = len(pending_files)
                break
            
            logger.info(f"Iteration {iteration + 1}: 處理 {len(processable)} 個 tickets")
            
            # 平行處理
            semaphore = asyncio.Semaphore(self.max_parallel)
            
            async def process_one(ticket: Ticket):
                async with semaphore:
                    agent = CodingAgent(self.caller)
                    result = await agent.run(ticket)
                    return result.success
            
            tasks = [process_one(t) for t in processable]
            task_results = await asyncio.gather(*tasks, return_exceptions=True)
            
            for r in task_results:
                if isinstance(r, Exception):
                    results["failed"] += 1
                elif r:
                    results["completed"] += 1
                else:
                    results["failed"] += 1
        
        return results
    
    async def review(self) -> AgentResult:
        """執行程式碼審查"""
        result = subprocess.run(
            ["git", "diff", "--name-only", "HEAD"],
            capture_output=True,
            text=True,
            cwd=PROJECT_ROOT
        )
        
        changed_files = [f.strip() for f in result.stdout.strip().split('\n') if f.strip()]
        
        if not changed_files:
            logger.info("沒有變更的檔案需要審查")
            return AgentResult(success=True, output="No files to review")
        
        agent = ReviewAgent(self.caller)
        return await agent.run(changed_files)
    
    async def test(self) -> AgentResult:
        """執行測試"""
        agent = TestAgent(self.caller)
        return await agent.run()
    
    async def commit(self, ticket_id: str) -> AgentResult:
        """提交變更"""
        ticket_file = TICKETS_DIR / TicketStatus.COMPLETED.value / f"{ticket_id}.json"
        
        if not ticket_file.exists():
            return AgentResult(success=False, error=f"Ticket not found: {ticket_id}")
        
        with open(ticket_file, 'r', encoding='utf-8') as f:
            ticket = Ticket.from_dict(json.load(f))
        
        agent = CommitAgent(self.caller)
        return await agent.run(ticket)
    
    async def commit_all(self, sequential: bool = True) -> Dict[str, Any]:
        """批次提交所有 completed tickets"""
        completed_dir = TICKETS_DIR / TicketStatus.COMPLETED.value
        completed_files = list(completed_dir.glob("*.json"))
        
        if not completed_files:
            logger.info("沒有 completed tickets 需要提交")
            return {"committed": 0, "failed": 0, "skipped": 0}
        
        results = {"committed": 0, "failed": 0, "skipped": 0}
        
        # 載入並按優先級排序
        tickets = []
        for f in completed_files:
            try:
                with open(f, 'r', encoding='utf-8') as fp:
                    ticket = Ticket.from_dict(json.load(fp))
                    tickets.append(ticket)
            except Exception as e:
                logger.warning(f"無法載入 ticket {f.stem}: {e}")
                results["skipped"] += 1
        
        if not tickets:
            logger.info("沒有可提交的 tickets")
            return results
        
        # 按優先級排序 (priority 小的先提交)
        tickets.sort(key=lambda t: t.priority)
        
        total = len(tickets)
        logger.info("=" * 50)
        logger.info("批次提交所有 Completed Tickets")
        logger.info("=" * 50)
        logger.info(f"準備提交 {total} 個 tickets\n")
        
        for idx, ticket in enumerate(tickets, 1):
            logger.info(f"[{idx}/{total}] 提交 ticket: {ticket.id} - {ticket.title}")
            
            agent = CommitAgent(self.caller)
            result = await agent.run(ticket)
            
            if result.success:
                results["committed"] += 1
                if "No changes to commit" in result.output:
                    logger.info(f"  └─ {ticket.id}: 沒有變更需要提交 (跳過)")
                    results["skipped"] += 1
                    results["committed"] -= 1  # 調整計數
                else:
                    logger.info(f"  └─ {ticket.id}: 提交成功 ✓")
            else:
                results["failed"] += 1
                logger.error(f"  └─ {ticket.id}: 提交失敗 ✗ - {result.error}")
        
        logger.info("")
        logger.info("=" * 50)
        logger.info(f"提交完成: 成功 {results['committed']}, 失敗 {results['failed']}, 跳過 {results['skipped']}")
        logger.info("=" * 50)
        
        return results
    
    async def full_pipeline(self, milestone_file: Path) -> Dict[str, Any]:
        """執行完整 pipeline"""
        logger.info("=" * 60)
        logger.info("開始執行完整 Pipeline")
        logger.info("=" * 60)
        
        results = {}
        
        # Step 1: Planning
        logger.info("\n[Step 1/5] Planning...")
        tickets = await self.plan(milestone_file)
        results['planning'] = {'tickets_created': len(tickets)}
        
        # Step 2: Coding
        logger.info("\n[Step 2/5] Coding...")
        work_results = await self.work()
        results['coding'] = work_results
        
        # Step 3: Testing
        logger.info("\n[Step 3/5] Testing...")
        test_result = await self.test()
        results['testing'] = {'success': test_result.success}
        
        # Step 4: Review
        logger.info("\n[Step 4/5] Review...")
        review_result = await self.review()
        results['review'] = {'success': review_result.success}
        
        # Step 5: Commit
        logger.info("\n[Step 5/5] Committing...")
        completed_dir = TICKETS_DIR / TicketStatus.COMPLETED.value
        commit_count = 0
        
        for ticket_file in completed_dir.glob("*.json"):
            ticket_id = ticket_file.stem
            commit_result = await self.commit(ticket_id)
            if commit_result.success:
                commit_count += 1
        
        results['committing'] = {'commits': commit_count}
        
        logger.info("\n" + "=" * 60)
        logger.info("Pipeline 完成!")
        logger.info("=" * 60)
        
        return results
    
    def _check_dependencies(self, ticket: Ticket) -> bool:
        """檢查 ticket 的依賴是否都已完成"""
        completed_dir = TICKETS_DIR / TicketStatus.COMPLETED.value
        
        for dep_id in ticket.dependencies:
            if not (completed_dir / f"{dep_id}.json").exists():
                return False
        
        return True
    
    def get_status(self) -> Dict[str, Any]:
        """取得 tickets 狀態統計"""
        status = {}
        tickets_by_status = {}
        
        for s in TicketStatus:
            status_dir = TICKETS_DIR / s.value
            if status_dir.exists():
                files = list(status_dir.glob("*.json"))
                status[s.value] = len(files)
                
                # 載入 ticket 詳情
                tickets_by_status[s.value] = []
                for f in files:
                    try:
                        with open(f, 'r', encoding='utf-8') as fp:
                            data = json.load(fp)
                            tickets_by_status[s.value].append({
                                'id': data.get('id'),
                                'title': data.get('title', 'Unknown')
                            })
                    except:
                        pass
            else:
                status[s.value] = 0
                tickets_by_status[s.value] = []
        
        return {'counts': status, 'tickets': tickets_by_status}
    
    def retry_failed(self):
        """重試失敗的 tickets"""
        failed_dir = TICKETS_DIR / TicketStatus.FAILED.value
        pending_dir = TICKETS_DIR / TicketStatus.PENDING.value
        
        count = 0
        for ticket_file in failed_dir.glob("*.json"):
            ticket_file.rename(pending_dir / ticket_file.name)
            count += 1
            logger.info(f"移動 {ticket_file.stem} 到 pending")
        
        return count
    
    def clean(self):
        """清除所有 tickets 和 logs"""
        import shutil
        if TICKETS_DIR.exists():
            shutil.rmtree(TICKETS_DIR)
        if LOGS_DIR.exists():
            shutil.rmtree(LOGS_DIR)
        
        # 重新建立目錄
        for status in TicketStatus:
            (TICKETS_DIR / status.value).mkdir(parents=True, exist_ok=True)
        LOGS_DIR.mkdir(parents=True, exist_ok=True)


# ============================================================================
# CLI 入口
# ============================================================================

def main():
    parser = argparse.ArgumentParser(
        description='Agent Orchestrator - 使用 Cursor Agent (Headless Mode) 作為 Subagents',
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
使用 `agent` CLI 指令執行 headless mode 操作。
參考: https://cursor.com/cn/docs/cli/headless

範例:
  %(prog)s plan docs/06-milestone-benchmarking-drain3.md
  %(prog)s work --parallel 5
  %(prog)s work --output-format stream-json  # 顯示即時進度
  %(prog)s full docs/01-milestone-core-mvp.md --dry-run
  %(prog)s retry && %(prog)s work
  %(prog)s status
        """
    )
    
    subparsers = parser.add_subparsers(dest='command', help='可用指令')
    
    # plan 指令
    plan_parser = subparsers.add_parser('plan', help='分析 milestone 並產生 tickets')
    plan_parser.add_argument('milestone', type=Path, help='Milestone 檔案路徑')
    
    # work 指令
    work_parser = subparsers.add_parser('work', help='處理 pending tickets')
    work_parser.add_argument('--parallel', type=int, default=MAX_PARALLEL_AGENTS,
                            help=f'最大並行數 (預設: {MAX_PARALLEL_AGENTS})')
    
    # work-one 指令
    work_one_parser = subparsers.add_parser('work-one', help='處理單一 ticket')
    work_one_parser.add_argument('ticket_id', help='Ticket ID')
    
    # review 指令
    subparsers.add_parser('review', help='執行程式碼審查')
    
    # test 指令
    subparsers.add_parser('test', help='執行測試')
    
    # commit 指令
    commit_parser = subparsers.add_parser('commit', help='提交變更')
    commit_parser.add_argument('ticket_id', help='Ticket ID')
    
    # commit-all 指令
    commit_all_parser = subparsers.add_parser('commit-all', help='批次提交所有 completed tickets')
    commit_all_parser.add_argument('--sequential', action='store_true',
                                   help='依序提交 (預設: 每個 ticket 一個 commit)')
    
    # status 指令
    subparsers.add_parser('status', help='顯示 tickets 狀態')
    
    # retry 指令
    subparsers.add_parser('retry', help='重試失敗的 tickets')
    
    # clean 指令
    subparsers.add_parser('clean', help='清除所有 tickets 和 logs')
    
    # full 指令
    full_parser = subparsers.add_parser('full', help='執行完整 pipeline')
    full_parser.add_argument('milestone', type=Path, help='Milestone 檔案路徑')
    
    # 全域選項
    parser.add_argument('--dry-run', action='store_true', help='不實際執行 agent')
    parser.add_argument('--verbose', '-v', action='store_true', help='詳細輸出')
    parser.add_argument('--output-format', choices=['text', 'json', 'stream-json'],
                       default='text', help='Agent 輸出格式')
    parser.add_argument('--no-force', action='store_true',
                       help='不使用 --force，agent 只提議變更')
    
    args = parser.parse_args()
    
    if args.verbose:
        logging.getLogger().setLevel(logging.DEBUG)
    
    if not args.command:
        parser.print_help()
        return 1
    
    # 建立 orchestrator
    orchestrator = AgentOrchestrator(
        dry_run=args.dry_run,
        max_parallel=getattr(args, 'parallel', MAX_PARALLEL_AGENTS),
        output_format=args.output_format,
        force=not args.no_force
    )
    
    # 檢查前置條件 (除了 dry-run 和 status)
    if args.command not in ['status', 'clean', 'retry'] and not args.dry_run:
        if not orchestrator.check_prerequisites():
            return 1
    
    # 執行指令
    if args.command == 'plan':
        asyncio.run(orchestrator.plan(args.milestone))
    
    elif args.command == 'work':
        results = asyncio.run(orchestrator.work())
        print(f"\n完成: {results['completed']}, 失敗: {results['failed']}, 跳過: {results.get('skipped', 0)}")
    
    elif args.command == 'work-one':
        ticket_file = TICKETS_DIR / TicketStatus.PENDING.value / f"{args.ticket_id}.json"
        if not ticket_file.exists():
            logger.error(f"Ticket 不存在: {args.ticket_id}")
            return 1
        
        with open(ticket_file, 'r', encoding='utf-8') as f:
            ticket = Ticket.from_dict(json.load(f))
        
        agent = CodingAgent(orchestrator.caller)
        asyncio.run(agent.run(ticket))
    
    elif args.command == 'review':
        result = asyncio.run(orchestrator.review())
        if result.output:
            print(result.output)
    
    elif args.command == 'test':
        result = asyncio.run(orchestrator.test())
        if result.output:
            print(result.output)
    
    elif args.command == 'commit':
        result = asyncio.run(orchestrator.commit(args.ticket_id))
        if result.output:
            print(result.output)
    
    elif args.command == 'commit-all':
        results = asyncio.run(orchestrator.commit_all(sequential=args.sequential))
        print(f"\n提交完成: 成功 {results['committed']}, 失敗 {results['failed']}, 跳過 {results['skipped']}")
    
    elif args.command == 'status':
        status = orchestrator.get_status()
        print("\nTickets 狀態:")
        print("-" * 40)
        for s, count in status['counts'].items():
            print(f"  {s:15} : {count}")
        print("-" * 40)
        print(f"  {'Total':15} : {sum(status['counts'].values())}")
        
        # 顯示詳細資訊
        for s, tickets in status['tickets'].items():
            if tickets:
                print(f"\n{s.capitalize()} tickets:")
                for t in tickets:
                    print(f"  - {t['id']}: {t['title']}")
    
    elif args.command == 'retry':
        count = orchestrator.retry_failed()
        print(f"已將 {count} 個失敗的 tickets 移回 pending")
    
    elif args.command == 'clean':
        orchestrator.clean()
        print("已清除所有 tickets 和 logs")
    
    elif args.command == 'full':
        results = asyncio.run(orchestrator.full_pipeline(args.milestone))
        print("\nPipeline 結果:")
        print(json.dumps(results, indent=2))
    
    return 0


if __name__ == '__main__':
    sys.exit(main())
