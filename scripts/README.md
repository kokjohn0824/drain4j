# Agent Orchestrator - 使用 Cursor Agent (Headless Mode) 作為 Subagents

這個目錄包含用於協調多個 Cursor Agent 的腳本，使用 `agent` CLI 指令以 headless mode 執行。

**參考文件**: https://cursor.com/cn/docs/cli/headless

## 前置需求

1. 安裝 Cursor 並確保 `agent` 指令可用
2. 安裝 `jq` (用於 JSON 處理)

```bash
# 檢查 agent 指令是否可用
which agent

# macOS 安裝 jq
brew install jq
```

## 概念架構

```
┌─────────────────────────────────────────────────────────────────┐
│                     Agent Orchestrator                          │
│                                                                 │
│  ┌──────────────┐    ┌──────────────┐    ┌──────────────┐     │
│  │   Planning   │───▶│   Coding     │───▶│   Review     │     │
│  │    Agent     │    │   Agents     │    │    Agent     │     │
│  └──────────────┘    └──────────────┘    └──────────────┘     │
│         │                   │                   │              │
│         ▼                   ▼                   ▼              │
│  ┌──────────────┐    ┌──────────────┐    ┌──────────────┐     │
│  │   Tickets    │    │    Code      │    │   Approval   │     │
│  │  (JSON)      │    │   Changes    │    │   / Reject   │     │
│  └──────────────┘    └──────────────┘    └──────────────┘     │
│                             │                   │              │
│                             ▼                   ▼              │
│                      ┌──────────────┐    ┌──────────────┐     │
│                      │    Test      │    │   Commit     │     │
│                      │    Agent     │    │    Agent     │     │
│                      └──────────────┘    └──────────────┘     │
└─────────────────────────────────────────────────────────────────┘
```

## Agent CLI 指令說明

腳本使用以下 `agent` 指令格式：

```bash
# 基本呼叫 (不修改檔案)
agent -p "你的提示詞"

# 允許修改檔案 (使用 --force)
agent -p --force "將此代碼重構為現代 ES6+ 語法"

# 使用不同輸出格式
agent -p --force --output-format text "任務描述"
agent -p --force --output-format json "任務描述"
agent -p --force --output-format stream-json "任務描述"

# 串流輸出並追蹤進度
agent -p --force --output-format stream-json --stream-partial-output "任務描述"
```

## 可用腳本

### 1. Bash 版本: `agent-orchestrator.sh`

```bash
# 查看說明
./agent-orchestrator.sh help

# 分析 milestone 並產生 tickets
./agent-orchestrator.sh plan docs/06-milestone-benchmarking-drain3.md

# 處理所有 pending tickets
./agent-orchestrator.sh work

# 使用串流輸出觀看即時進度
./agent-orchestrator.sh work --output-format stream-json

# 處理單一 ticket
./agent-orchestrator.sh work-one TICKET-xxxxx

# 執行程式碼審查
./agent-orchestrator.sh review

# 執行測試
./agent-orchestrator.sh test

# 提交單一 ticket 變更
./agent-orchestrator.sh commit TICKET-xxxxx

# 批次提交所有 completed tickets
./agent-orchestrator.sh commit-all

# 查看狀態
./agent-orchestrator.sh status

# 重試失敗的 tickets
./agent-orchestrator.sh retry

# 清除所有資料
./agent-orchestrator.sh clean

# 執行完整 pipeline
./agent-orchestrator.sh full docs/01-milestone-core-mvp.md

# Dry-run 模式 (不實際執行 agent)
./agent-orchestrator.sh full docs/01-milestone-core-mvp.md --dry-run

# 設定最大並行數
./agent-orchestrator.sh work --parallel 5

# 不使用 --force (agent 只提議變更)
./agent-orchestrator.sh work --no-force
```

### 2. Python 版本: `agent_orchestrator.py`

```bash
# 查看說明
python agent_orchestrator.py --help

# 分析 milestone 並產生 tickets
python agent_orchestrator.py plan docs/06-milestone-benchmarking-drain3.md

# 處理所有 pending tickets (平行執行)
python agent_orchestrator.py work --parallel 3

# 使用串流輸出
python agent_orchestrator.py work --output-format stream-json

# 處理單一 ticket
python agent_orchestrator.py work-one TICKET-xxxxx

# 執行程式碼審查
python agent_orchestrator.py review

# 執行測試
python agent_orchestrator.py test

# 提交單一 ticket 變更
python agent_orchestrator.py commit TICKET-xxxxx

# 批次提交所有 completed tickets
python agent_orchestrator.py commit-all

# 查看狀態
python agent_orchestrator.py status

# 重試失敗的 tickets
python agent_orchestrator.py retry

# 清除所有資料
python agent_orchestrator.py clean

# 執行完整 pipeline
python agent_orchestrator.py full docs/01-milestone-core-mvp.md

# Dry-run 模式
python agent_orchestrator.py --dry-run full docs/01-milestone-core-mvp.md

# 不使用 --force
python agent_orchestrator.py --no-force work
```

## Agent 類型說明

| Agent | 職責 | 使用的 agent 選項 |
|-------|------|------------------|
| **Planning Agent** | 分析 milestone 文件，分解為 tickets | `--force --output-format json` |
| **Coding Agent** | 領取 ticket，實作程式碼 | `--force` |
| **Review Agent** | 審查程式碼變更，檢查品質 | `--force` |
| **Test Agent** | 執行測試，分析結果 | `--force` |
| **Commit Agent** | 產生 commit message，提交變更 | `--force` |

## 常用工作流程

### 流程 1: 完整自動化 (full)
```bash
./agent-orchestrator.sh full docs/01-milestone-core-mvp.md
```

### 流程 2: 分步執行 (跳過測試)
```bash
# 1. 分析並產生 tickets
./agent-orchestrator.sh plan docs/01-milestone-core-mvp.md

# 2. 處理所有 tickets
./agent-orchestrator.sh work --parallel 3

# 3. 批次提交 (跳過 test 和 review)
./agent-orchestrator.sh commit-all

# 4. 手動 push
git push origin main
```

### 流程 3: 處理後手動審查
```bash
# 1. 執行 plan 和 work
./agent-orchestrator.sh plan docs/01-milestone-core-mvp.md
./agent-orchestrator.sh work

# 2. 手動審查程式碼...

# 3. 批次提交
./agent-orchestrator.sh commit-all
```

## 輸出格式說明

| 格式 | 說明 | 適用場景 |
|------|------|----------|
| `text` | 純文字輸出 (預設) | 一般使用 |
| `json` | 結構化 JSON 輸出 | 程式化處理 |
| `stream-json` | 串流 JSON 輸出 | 即時進度追蹤 |

### 串流輸出範例

使用 `stream-json` 格式可以追蹤 agent 的即時進度：

```bash
./agent-orchestrator.sh work --output-format stream-json
```

輸出類似：
```
[AGENT] 使用模型: claude-3-opus
[AGENT] 讀取檔案: src/main/java/App.java
[AGENT] 寫入檔案: src/main/java/Config.java
[SUCCESS] 完成，耗時 5234ms
```

## Tickets 生命週期

```
                    ┌─────────┐
                    │ pending │
                    └────┬────┘
                         │
                         ▼
                  ┌─────────────┐
                  │ in_progress │
                  └──────┬──────┘
                         │
              ┌──────────┴──────────┐
              ▼                     ▼
        ┌───────────┐         ┌────────┐
        │ completed │         │ failed │
        └───────────┘         └────────┘
              │                     │
              │    ┌────────┐       │
              └───▶│ commit │◀──────┘ (retry)
                   └────────┘
```

Tickets 儲存在 `.tickets/` 目錄:
```
.tickets/
├── pending/           # 待處理
├── in_progress/       # 處理中
├── completed/         # 已完成
└── failed/            # 失敗
```

## Ticket JSON 格式

```json
{
  "id": "TICKET-abc123",
  "title": "實作 DrainConfig 類別",
  "description": "建立 Drain 演算法的設定類別...",
  "type": "feature",
  "priority": 1,
  "status": "pending",
  "estimated_complexity": "medium",
  "dependencies": ["TICKET-xyz789"],
  "acceptance_criteria": [
    "程式碼可編譯",
    "有對應的單元測試"
  ],
  "files_to_create": [
    "src/main/java/com/cht/drain4j/config/DrainConfig.java"
  ],
  "files_to_modify": [],
  "created_at": "2026-01-28T10:30:00",
  "completed_at": null,
  "agent_output": null
}
```

## 環境變數

| 變數 | 說明 | 預設值 |
|------|------|--------|
| `AGENT_CMD` | Agent 執行檔路徑 | `agent` |
| `AGENT_OUTPUT_FORMAT` | 輸出格式 | `text` |
| `AGENT_FORCE` | 是否使用 --force | `true` |

## 完整 Pipeline 流程

```bash
# 執行完整流程
./agent-orchestrator.sh full docs/06-milestone-benchmarking-drain3.md

# 或使用 Python 版本
python agent_orchestrator.py full docs/06-milestone-benchmarking-drain3.md
```

這會依序執行:
1. **Planning**: 分析 milestone，產生 tickets
2. **Coding**: 迭代處理所有 tickets (處理依賴關係)
3. **Testing**: 執行測試
4. **Review**: 審查程式碼
5. **Commit**: 提交變更

## 錯誤處理

### 重試失敗的 tickets

```bash
# 查看狀態
./agent-orchestrator.sh status

# 重試失敗的 tickets
./agent-orchestrator.sh retry

# 重新執行
./agent-orchestrator.sh work
```

### 清除並重新開始

```bash
./agent-orchestrator.sh clean
./agent-orchestrator.sh full docs/01-milestone-core-mvp.md
```

## 注意事項

1. **--force 選項**: 使用 `--force` 時，agent 會實際修改檔案。不使用時，agent 只會提議變更。

2. **依賴管理**: 腳本會自動跳過有未完成依賴的 tickets，並在下一次迭代時處理。

3. **平行處理**: 使用 `--parallel` 選項可以加速處理，但要注意可能的資源競爭。

4. **Dry-run 模式**: 使用 `--dry-run` 可以預覽會執行的動作，不實際呼叫 agent。

5. **Log 檔案**: 所有 agent 呼叫都會記錄在 `.agent-logs/` 目錄，方便除錯。

## 範例工作流程

```bash
# 1. 分析 milestone
./agent-orchestrator.sh plan docs/01-milestone-core-mvp.md

# 2. 查看產生的 tickets
./agent-orchestrator.sh status

# 3. 先用 dry-run 測試
./agent-orchestrator.sh work --dry-run

# 4. 實際執行
./agent-orchestrator.sh work --parallel 3

# 5. 查看結果
./agent-orchestrator.sh status

# 6. 如果有失敗，重試
./agent-orchestrator.sh retry
./agent-orchestrator.sh work

# 7. 執行測試
./agent-orchestrator.sh test

# 8. 程式碼審查
./agent-orchestrator.sh review

# 9. 提交變更
./agent-orchestrator.sh commit TICKET-001-setup
```
