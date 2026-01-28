#!/bin/bash
#
# Agent Orchestrator - 使用 Cursor Agent (Headless Mode) 作為 Subagents
#
# 用法:
#   ./agent-orchestrator.sh <command> [options]
#
# 這個腳本使用 `agent` CLI 指令來：
# 1. 使用 Planning Agent 分析 milestone 並產生 tickets
# 2. 使用 Coding Agents 領取 tickets 並實作程式碼
# 3. 使用 Review Agent 檢查程式碼品質
# 4. 使用 Commit Agent 提交變更
#
# 參考: https://cursor.com/cn/docs/cli/headless
#

set -euo pipefail

# ============================================================================
# 設定
# ============================================================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(dirname "$SCRIPT_DIR")"
TICKETS_DIR="$PROJECT_ROOT/.tickets"
LOGS_DIR="$PROJECT_ROOT/.agent-logs"
MAX_PARALLEL_AGENTS=3

# Agent 指令設定
AGENT_CMD="${AGENT_CMD:-agent}"
AGENT_OUTPUT_FORMAT="${AGENT_OUTPUT_FORMAT:-text}"  # text, json, stream-json
AGENT_FORCE="${AGENT_FORCE:-true}"  # 是否使用 --force 允許修改檔案

# 顏色輸出
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
CYAN='\033[0;36m'
NC='\033[0m' # No Color

# ============================================================================
# 工具函數
# ============================================================================

log_info() {
    echo -e "${BLUE}[INFO]${NC} $1"
}

log_success() {
    echo -e "${GREEN}[SUCCESS]${NC} $1"
}

log_warn() {
    echo -e "${YELLOW}[WARN]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

log_agent() {
    echo -e "${CYAN}[AGENT]${NC} $1"
}

# 確保目錄存在
ensure_dirs() {
    mkdir -p "$TICKETS_DIR"/{pending,in-progress,completed,failed}
    mkdir -p "$LOGS_DIR"
}

# 產生唯一 ticket ID
generate_ticket_id() {
    echo "TICKET-$(date +%Y%m%d%H%M%S)-$(openssl rand -hex 4)"
}

# 檢查 agent 指令是否可用
check_agent_available() {
    if ! command -v "$AGENT_CMD" &> /dev/null; then
        log_error "找不到 '$AGENT_CMD' 指令"
        log_info "請確保已安裝 Cursor CLI 並且 agent 指令可用"
        log_info "參考: https://cursor.com/cn/docs/cli/headless"
        return 1
    fi
    return 0
}

# ============================================================================
# Cursor Agent 呼叫函數
# ============================================================================

# 呼叫 Cursor Agent (headless mode)
# 用法: call_cursor_agent <prompt> [context_files...]
call_cursor_agent() {
    local prompt="$1"
    shift
    local context_files=("$@")
    local log_file="$LOGS_DIR/agent-$(date +%Y%m%d%H%M%S)-$$.log"
    local exit_code=0
    
    log_agent "執行 Agent..."
    
    if [[ "${DRY_RUN:-false}" == "true" ]]; then
        log_warn "[DRY RUN] 跳過實際 agent 呼叫"
        log_info "Prompt: ${prompt:0:200}..."
        return 0
    fi
    
    # 建構 agent 指令
    local agent_args=("-p")
    
    # 加入 --force 允許修改檔案
    if [[ "$AGENT_FORCE" == "true" ]]; then
        agent_args+=("--force")
    fi
    
    # 設定輸出格式
    agent_args+=("--output-format" "$AGENT_OUTPUT_FORMAT")
    
    # 組合 prompt 和 context 檔案
    local full_prompt="$prompt"
    if [[ ${#context_files[@]} -gt 0 ]]; then
        full_prompt="$prompt

相關檔案: ${context_files[*]}"
    fi
    
    agent_args+=("$full_prompt")
    
    # 記錄呼叫資訊
    {
        echo "=== Agent Call ==="
        echo "Timestamp: $(date -Iseconds)"
        echo "Prompt: $prompt"
        echo "Context files: ${context_files[*]:-none}"
        echo "Args: ${agent_args[*]}"
        echo "=== Output ==="
    } > "$log_file"
    
    # 執行 agent 指令
    if [[ "$AGENT_OUTPUT_FORMAT" == "stream-json" ]]; then
        # 串流模式 - 顯示即時進度
        "$AGENT_CMD" "${agent_args[@]}" 2>&1 | tee -a "$log_file" | while IFS= read -r line; do
            local type=$(echo "$line" | jq -r '.type // empty' 2>/dev/null)
            local subtype=$(echo "$line" | jq -r '.subtype // empty' 2>/dev/null)
            
            case "$type" in
                "system")
                    if [[ "$subtype" == "init" ]]; then
                        local model=$(echo "$line" | jq -r '.model // "unknown"')
                        log_agent "使用模型: $model"
                    fi
                    ;;
                "tool_call")
                    if [[ "$subtype" == "started" ]]; then
                        if echo "$line" | jq -e '.tool_call.writeToolCall' > /dev/null 2>&1; then
                            local path=$(echo "$line" | jq -r '.tool_call.writeToolCall.args.path // "unknown"')
                            log_agent "寫入檔案: $path"
                        elif echo "$line" | jq -e '.tool_call.readToolCall' > /dev/null 2>&1; then
                            local path=$(echo "$line" | jq -r '.tool_call.readToolCall.args.path // "unknown"')
                            log_agent "讀取檔案: $path"
                        fi
                    fi
                    ;;
                "result")
                    local duration=$(echo "$line" | jq -r '.duration_ms // 0')
                    log_success "完成，耗時 ${duration}ms"
                    ;;
            esac
        done
        exit_code=${PIPESTATUS[0]}
    else
        # 一般模式
        "$AGENT_CMD" "${agent_args[@]}" >> "$log_file" 2>&1
        exit_code=$?
    fi
    
    # 記錄結束
    {
        echo "=== End ==="
        echo "Exit code: $exit_code"
    } >> "$log_file"
    
    if [[ $exit_code -eq 0 ]]; then
        log_success "Agent 執行完成，Log: $log_file"
    else
        log_error "Agent 執行失敗 (exit code: $exit_code)"
        log_error "查看 log: $log_file"
    fi
    
    return $exit_code
}

# 使用 JSON 輸出格式呼叫 agent 並解析結果
call_cursor_agent_json() {
    local prompt="$1"
    local output_file="$2"
    shift 2
    local context_files=("$@")
    local log_file="$LOGS_DIR/agent-json-$(date +%Y%m%d%H%M%S)-$$.log"
    
    log_agent "執行 Agent (JSON 模式)..."
    
    # 確保輸出目錄存在
    mkdir -p "$(dirname "$output_file")"
    
    if [[ "${DRY_RUN:-false}" == "true" ]]; then
        log_warn "[DRY RUN] 跳過實際 agent 呼叫"
        # 產生 mock 資料
        create_mock_response "$prompt" "$output_file"
        return 0
    fi
    
    local agent_args=("-p" "--force" "--output-format" "json")
    
    # 組合 prompt
    local full_prompt="$prompt

請將結果以 JSON 格式輸出到檔案: $output_file"
    
    if [[ ${#context_files[@]} -gt 0 ]]; then
        full_prompt="$full_prompt

相關檔案: ${context_files[*]}"
    fi
    
    agent_args+=("$full_prompt")
    
    # 執行
    "$AGENT_CMD" "${agent_args[@]}" > "$log_file" 2>&1
    local exit_code=$?
    
    if [[ $exit_code -eq 0 ]] && [[ -f "$output_file" ]]; then
        log_success "Agent 執行完成"
        return 0
    else
        log_error "Agent 執行失敗或未產生輸出檔案"
        return 1
    fi
}

# 建立 mock 回應 (用於 dry-run 或測試)
create_mock_response() {
    local prompt="$1"
    local output_file="$2"
    
    if echo "$prompt" | grep -q "規劃"; then
        # Planning agent mock response
        cat > "$output_file" << 'EOF'
{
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
EOF
    else
        cat > "$output_file" << 'EOF'
{
  "status": "completed",
  "message": "Task completed successfully"
}
EOF
    fi
}

# ============================================================================
# Planning Agent - 分析 Milestone 並產生 Tickets
# ============================================================================

run_planning_agent() {
    local milestone_file="$1"
    local tickets_output="$TICKETS_DIR/generated-tickets.json"
    
    log_info "=========================================="
    log_info "執行 Planning Agent"
    log_info "分析 Milestone: $milestone_file"
    log_info "=========================================="
    
    if [[ ! -f "$milestone_file" ]]; then
        log_error "Milestone 檔案不存在: $milestone_file"
        return 1
    fi
    
    local prompt
    prompt="你是一個專案規劃 Agent。請分析以下 milestone 文件，並將其分解為可執行的 tickets。

請讀取檔案 ${milestone_file} 的內容，然後產生 JSON 格式的 tickets 列表。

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

請將結果寫入 ${tickets_output}，格式為:
{\"tickets\": [...]}"

    call_cursor_agent_json "$prompt" "$tickets_output" "$milestone_file"
    
    # 解析並分發 tickets
    if [[ -f "$tickets_output" ]]; then
        distribute_tickets "$tickets_output"
    else
        log_error "未產生 tickets 檔案"
        return 1
    fi
}

# 分發 tickets 到 pending 目錄
distribute_tickets() {
    local tickets_json="$1"
    
    log_info "分發 tickets..."
    
    if command -v jq &> /dev/null && [[ -s "$tickets_json" ]]; then
        local ticket_count=$(jq -r '.tickets | length' "$tickets_json" 2>/dev/null || echo "0")
        
        if [[ "$ticket_count" -gt 0 ]]; then
            for i in $(seq 0 $((ticket_count - 1))); do
                local ticket_id=$(jq -r ".tickets[$i].id" "$tickets_json")
                jq ".tickets[$i]" "$tickets_json" > "$TICKETS_DIR/pending/${ticket_id}.json"
                log_info "建立 ticket: $ticket_id"
            done
            log_success "共建立 $ticket_count 個 tickets"
        else
            log_warn "沒有產生任何 tickets"
        fi
    else
        log_error "無法解析 tickets JSON 或 jq 未安裝"
        return 1
    fi
}

# ============================================================================
# Coding Agent - 領取並實作 Ticket
# ============================================================================

run_coding_agent() {
    local ticket_file="$1"
    local ticket_id=$(basename "$ticket_file" .json)
    
    log_info "=========================================="
    log_info "執行 Coding Agent"
    log_info "處理 Ticket: $ticket_id"
    log_info "=========================================="
    
    # 移動到 in-progress
    mv "$ticket_file" "$TICKETS_DIR/in-progress/"
    local working_ticket="$TICKETS_DIR/in-progress/${ticket_id}.json"
    
    local ticket_content=$(cat "$working_ticket")
    local title=$(echo "$ticket_content" | jq -r '.title // "Unknown"')
    local description=$(echo "$ticket_content" | jq -r '.description // ""')
    local files_to_create=$(echo "$ticket_content" | jq -r '.files_to_create[]? // empty' | tr '\n' ' ')
    local files_to_modify=$(echo "$ticket_content" | jq -r '.files_to_modify[]? // empty' | tr '\n' ' ')
    local acceptance_criteria=$(echo "$ticket_content" | jq -r '.acceptance_criteria[]? // empty' | sed 's/^/- /')
    
    local prompt="你是一個專業的 Java 開發 Agent。請根據以下 ticket 實作程式碼。

專案根目錄: $PROJECT_ROOT

## Ticket 資訊
- ID: $ticket_id
- 標題: $title
- 描述: $description

## 需要建立的檔案
$files_to_create

## 需要修改的檔案
$files_to_modify

## 驗收標準
$acceptance_criteria

## 請執行以下步驟:
1. 閱讀相關的現有程式碼 (如果有)
2. 實作 ticket 所描述的功能
3. 確保程式碼符合 Java 最佳實踐
4. 新增必要的 import 語句
5. 確保程式碼可以編譯
6. 如果適當，新增對應的單元測試

完成後，說明你所做的變更。"

    # 收集 context 檔案
    local -a context_files=()
    if [[ -n "$files_to_modify" ]]; then
        for f in $files_to_modify; do
            if [[ -f "$PROJECT_ROOT/$f" ]]; then
                context_files+=("$PROJECT_ROOT/$f")
            fi
        done
    fi
    
    if call_cursor_agent "$prompt" ${context_files[@]+"${context_files[@]}"}; then
        # 成功 - 移動到 completed
        mv "$working_ticket" "$TICKETS_DIR/completed/"
        log_success "Ticket $ticket_id 完成"
        return 0
    else
        # 失敗 - 移動到 failed
        mv "$working_ticket" "$TICKETS_DIR/failed/"
        log_error "Ticket $ticket_id 失敗"
        return 1
    fi
}

# ============================================================================
# Review Agent - 程式碼審查
# ============================================================================

run_review_agent() {
    local files_to_review="$1"
    
    log_info "=========================================="
    log_info "執行 Review Agent"
    log_info "=========================================="
    
    if [[ -z "$files_to_review" ]]; then
        log_warn "沒有檔案需要審查"
        return 0
    fi
    
    local review_output="$PROJECT_ROOT/code-review.md"
    
    local prompt="你是一個程式碼審查 Agent。請審查以下變更的檔案並將結果寫入 $review_output：

變更的檔案:
$files_to_review

請檢查:
1. 程式碼品質與風格一致性
2. 潛在的 bugs 或問題
3. 效能考量
4. 安全性問題
5. 測試覆蓋率

請在 $review_output 中輸出:
- 狀態: APPROVED 或 CHANGES_REQUESTED
- 摘要: 簡短的審查摘要
- 問題: 發現的問題列表 (如果有)
- 建議: 改進建議"

    call_cursor_agent "$prompt"
    
    # 檢查審查結果
    if [[ -f "$review_output" ]] && grep -q "APPROVED" "$review_output" 2>/dev/null; then
        log_success "程式碼審查通過"
        return 0
    else
        log_warn "程式碼審查需要修改或無法判定"
        return 1
    fi
}

# ============================================================================
# Test Agent - 執行測試
# ============================================================================

run_test_agent() {
    log_info "=========================================="
    log_info "執行 Test Agent"
    log_info "=========================================="
    
    local test_report="$PROJECT_ROOT/test-report.md"
    
    local prompt="你是一個測試 Agent。請在專案目錄 $PROJECT_ROOT 執行以下任務:

1. 檢查專案是否有 pom.xml 或 build.gradle
2. 如果有，執行測試: mvn test 或 gradle test
3. 分析測試結果
4. 如果有測試失敗，分析失敗原因
5. 將結果寫入 $test_report

請在報告中包含:
- 測試摘要
- 通過/失敗的測試數量
- 失敗測試的詳細資訊 (如果有)
- 修復建議"

    call_cursor_agent "$prompt"
}

# ============================================================================
# Commit Agent - 提交變更
# ============================================================================

run_commit_agent() {
    local ticket_id="$1"
    
    log_info "=========================================="
    log_info "執行 Commit Agent"
    log_info "Ticket: $ticket_id"
    log_info "=========================================="
    
    # 檢查是否有變更
    local changes=$(git -C "$PROJECT_ROOT" status --porcelain 2>/dev/null || echo "")
    if [[ -z "$changes" ]]; then
        log_warn "沒有變更需要提交"
        return 0
    fi
    
    local prompt="你是一個 Git Commit Agent。請根據以下變更產生適當的 commit 並提交。

專案目錄: $PROJECT_ROOT
Ticket ID: $ticket_id

目前的變更:
$changes

請:
1. 分析變更內容
2. 執行 git add 將相關檔案加入暫存區
3. 產生符合 Conventional Commits 格式的 commit message
4. 執行 git commit

Commit message 格式:
<type>(<scope>): <description>

[optional body]

Refs: $ticket_id

Type 應該是: feat, fix, docs, style, refactor, test, chore"

    if [[ "${DRY_RUN:-false}" == "true" ]]; then
        log_warn "[DRY RUN] 會執行: git add 和 git commit"
        return 0
    fi
    
    call_cursor_agent "$prompt"
}

# ============================================================================
# Commit All - 批次提交所有 completed tickets
# ============================================================================

run_commit_all() {
    log_info "=========================================="
    log_info "批次提交所有 Completed Tickets"
    log_info "=========================================="
    
    local completed_tickets=("$TICKETS_DIR/completed"/*.json)
    
    if [[ ! -e "${completed_tickets[0]}" ]]; then
        log_warn "沒有 completed tickets 需要提交"
        return 0
    fi
    
    local committed=0
    local failed=0
    local skipped=0
    
    # 取得 ticket 數量
    local total=0
    for ticket_file in "${completed_tickets[@]}"; do
        [[ -f "$ticket_file" ]] && total=$((total + 1))
    done
    
    log_info "準備提交 $total 個 tickets"
    echo ""
    
    # 依序處理每個 ticket
    for ticket_file in "${completed_tickets[@]}"; do
        [[ -f "$ticket_file" ]] || continue
        
        local ticket_id=$(basename "$ticket_file" .json)
        local title=$(jq -r '.title // "Unknown"' "$ticket_file" 2>/dev/null)
        
        log_info "[$((committed + failed + skipped + 1))/$total] 提交 ticket: $ticket_id - $title"
        
        if run_commit_agent "$ticket_id"; then
            committed=$((committed + 1))
            log_success "  $ticket_id: 提交成功"
        else
            # 檢查是否是因為沒有變更
            local changes=$(git -C "$PROJECT_ROOT" status --porcelain 2>/dev/null || echo "")
            if [[ -z "$changes" ]]; then
                skipped=$((skipped + 1))
                log_info "  $ticket_id: 沒有變更需要提交"
            else
                failed=$((failed + 1))
                log_error "  $ticket_id: 提交失敗"
            fi
        fi
    done
    
    echo ""
    log_info "=========================================="
    log_success "提交完成: 成功 $committed, 失敗 $failed, 跳過 $skipped"
    log_info "=========================================="
}

# ============================================================================
# Worker - 處理 Tickets
# ============================================================================

process_pending_tickets() {
    local max_parallel="${1:-$MAX_PARALLEL_AGENTS}"
    
    log_info "開始處理 pending tickets (最多 $max_parallel 個並行)"
    
    local pending_tickets=("$TICKETS_DIR/pending"/*.json)
    
    if [[ ! -e "${pending_tickets[0]}" ]]; then
        log_warn "沒有 pending tickets"
        return 0
    fi
    
    local running_jobs=0
    local pids=()
    local processed=0
    local failed=0
    
    for ticket_file in "${pending_tickets[@]}"; do
        [[ -f "$ticket_file" ]] || continue
        
        # 檢查依賴是否滿足
        if ! check_dependencies "$ticket_file"; then
            log_warn "Ticket $(basename "$ticket_file") 有未完成的依賴，跳過"
            continue
        fi
        
        # 等待有空位
        while [[ $running_jobs -ge $max_parallel ]]; do
            wait -n 2>/dev/null || true
            running_jobs=$((running_jobs - 1))
        done
        
        # 啟動 coding agent (背景執行)
        (
            if run_coding_agent "$ticket_file"; then
                exit 0
            else
                exit 1
            fi
        ) &
        
        local new_pid=$!
        pids+=("$new_pid")
        running_jobs=$((running_jobs + 1))
        
        log_info "啟動 agent 處理 $(basename "$ticket_file"), PID: $new_pid"
    done
    
    # 等待所有 jobs 完成
    log_info "等待所有 agents 完成..."
    for pid in "${pids[@]}"; do
        if wait "$pid" 2>/dev/null; then
            processed=$((processed + 1))
        else
            failed=$((failed + 1))
        fi
    done
    
    log_success "處理完成: 成功 $processed, 失敗 $failed"
}

# 檢查 ticket 的依賴是否都已完成
check_dependencies() {
    local ticket_file="$1"
    
    if ! command -v jq &> /dev/null; then
        return 0  # 沒有 jq，假設依賴都滿足
    fi
    
    local deps=$(jq -r '.dependencies[]?' "$ticket_file" 2>/dev/null)
    
    for dep in $deps; do
        [[ -z "$dep" ]] && continue
        if [[ ! -f "$TICKETS_DIR/completed/${dep}.json" ]]; then
            return 1  # 依賴未完成
        fi
    done
    
    return 0
}

# ============================================================================
# 狀態與報告
# ============================================================================

show_status() {
    log_info "=========================================="
    log_info "Tickets 狀態"
    log_info "=========================================="
    
    local pending=$(find "$TICKETS_DIR/pending" -name "*.json" 2>/dev/null | wc -l | tr -d ' ')
    local in_progress=$(find "$TICKETS_DIR/in-progress" -name "*.json" 2>/dev/null | wc -l | tr -d ' ')
    local completed=$(find "$TICKETS_DIR/completed" -name "*.json" 2>/dev/null | wc -l | tr -d ' ')
    local failed=$(find "$TICKETS_DIR/failed" -name "*.json" 2>/dev/null | wc -l | tr -d ' ')
    
    echo ""
    printf "  %-15s : %d\n" "Pending" "$pending"
    printf "  %-15s : %d\n" "In Progress" "$in_progress"
    printf "  %-15s : %d\n" "Completed" "$completed"
    printf "  %-15s : %d\n" "Failed" "$failed"
    echo ""
    
    if [[ $pending -gt 0 ]]; then
        echo "Pending tickets:"
        for f in "$TICKETS_DIR/pending"/*.json; do
            [[ -f "$f" ]] || continue
            local id=$(basename "$f" .json)
            local title=$(jq -r '.title // "Unknown"' "$f" 2>/dev/null)
            echo "  - $id: $title"
        done
    fi
    
    if [[ $completed -gt 0 ]]; then
        echo ""
        echo "Completed tickets:"
        for f in "$TICKETS_DIR/completed"/*.json; do
            [[ -f "$f" ]] || continue
            local id=$(basename "$f" .json)
            local title=$(jq -r '.title // "Unknown"' "$f" 2>/dev/null)
            echo "  - $id: $title"
        done
    fi
    
    if [[ $failed -gt 0 ]]; then
        echo ""
        echo "Failed tickets:"
        for f in "$TICKETS_DIR/failed"/*.json; do
            [[ -f "$f" ]] || continue
            local id=$(basename "$f" .json)
            local title=$(jq -r '.title // "Unknown"' "$f" 2>/dev/null)
            echo "  - $id: $title"
        done
    fi
}

# 重試失敗的 tickets
retry_failed_tickets() {
    log_info "重試失敗的 tickets..."
    
    local failed_tickets=("$TICKETS_DIR/failed"/*.json)
    
    if [[ ! -e "${failed_tickets[0]}" ]]; then
        log_warn "沒有失敗的 tickets"
        return 0
    fi
    
    for ticket_file in "${failed_tickets[@]}"; do
        [[ -f "$ticket_file" ]] || continue
        local ticket_id=$(basename "$ticket_file" .json)
        log_info "重新移動 $ticket_id 到 pending..."
        mv "$ticket_file" "$TICKETS_DIR/pending/"
    done
    
    log_success "已將失敗的 tickets 移回 pending"
}

# 清除所有 tickets 和 logs
clean_all() {
    log_warn "清除所有 tickets 和 logs..."
    rm -rf "$TICKETS_DIR" "$LOGS_DIR"
    ensure_dirs
    log_success "已清除"
}

# ============================================================================
# 完整 Pipeline
# ============================================================================

run_full_pipeline() {
    local milestone_file="$1"
    
    log_info "=========================================="
    log_info "執行完整 Pipeline"
    log_info "Milestone: $milestone_file"
    log_info "=========================================="
    
    # Step 1: Planning
    log_info ""
    log_info "Step 1/5: Planning..."
    if ! run_planning_agent "$milestone_file"; then
        log_error "Planning 失敗"
        return 1
    fi
    
    # Step 2: Coding (迭代直到沒有 pending tickets)
    log_info ""
    log_info "Step 2/5: Coding..."
    local max_iterations=10
    local iteration=0
    
    while [[ $iteration -lt $max_iterations ]]; do
        local pending=$(find "$TICKETS_DIR/pending" -name "*.json" 2>/dev/null | wc -l | tr -d ' ')
        if [[ $pending -eq 0 ]]; then
            break
        fi
        
        log_info "Coding iteration $((iteration + 1)), pending: $pending"
        process_pending_tickets
        iteration=$((iteration + 1))
    done
    
    # Step 3: Testing
    log_info ""
    log_info "Step 3/5: Testing..."
    run_test_agent || true
    
    # Step 4: Review
    log_info ""
    log_info "Step 4/5: Review..."
    local changed_files=$(git -C "$PROJECT_ROOT" diff --name-only HEAD~1 2>/dev/null || \
                         git -C "$PROJECT_ROOT" diff --name-only 2>/dev/null || echo "")
    if [[ -n "$changed_files" ]]; then
        run_review_agent "$changed_files" || true
    fi
    
    # Step 5: Commit
    log_info ""
    log_info "Step 5/5: Committing..."
    for ticket_file in "$TICKETS_DIR/completed"/*.json; do
        [[ -f "$ticket_file" ]] || continue
        local ticket_id=$(basename "$ticket_file" .json)
        run_commit_agent "$ticket_id" || true
    done
    
    log_success "=========================================="
    log_success "Pipeline 完成!"
    log_success "=========================================="
    
    show_status
}

# ============================================================================
# 主要流程
# ============================================================================

show_usage() {
    cat << EOF
用法: $(basename "$0") <command> [options]

使用 Cursor Agent (Headless Mode) 作為 Subagents 來自動化開發流程。
參考: https://cursor.com/cn/docs/cli/headless

Commands:
  plan <milestone-file>    分析 milestone 並產生 tickets
  work                     處理所有 pending tickets
  work-one <ticket-id>     處理單一 ticket
  review [files]           執行程式碼審查
  test                     執行測試
  commit <ticket-id>       提交單一 ticket 的變更
  commit-all               批次提交所有 completed tickets
  status                   顯示 tickets 狀態
  retry                    重試失敗的 tickets
  clean                    清除所有 tickets 和 logs
  full <milestone-file>    完整流程: plan -> work -> test -> review -> commit

Options:
  --dry-run               不實際執行 agent，只顯示會做什麼
  --parallel <n>          設定最大並行 agents 數量 (預設: $MAX_PARALLEL_AGENTS)
  --output-format <fmt>   agent 輸出格式: text, json, stream-json (預設: text)
  --no-force              不使用 --force，agent 只提議變更而不實際修改

範例:
  # 分析 milestone 並產生 tickets
  $(basename "$0") plan docs/06-milestone-benchmarking-drain3.md

  # 處理所有 pending tickets (平行)
  $(basename "$0") work --parallel 5

  # 使用串流輸出觀看即時進度
  $(basename "$0") work --output-format stream-json

  # 執行完整流程 (dry-run)
  $(basename "$0") full docs/01-milestone-core-mvp.md --dry-run

  # 重試失敗的 tickets
  $(basename "$0") retry && $(basename "$0") work

  # 批次提交所有 completed tickets
  $(basename "$0") commit-all

環境變數:
  AGENT_CMD               Agent 執行檔路徑 (預設: agent)
  AGENT_OUTPUT_FORMAT     輸出格式 (預設: text)
  AGENT_FORCE             是否使用 --force (預設: true)
EOF
}

main() {
    local command="${1:-help}"
    shift || true
    
    # 收集非選項參數
    local -a args=()
    
    # 解析選項和參數
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --dry-run)
                export DRY_RUN=true
                log_warn "Dry-run 模式啟用"
                shift
                ;;
            --parallel)
                MAX_PARALLEL_AGENTS="$2"
                shift 2
                ;;
            --output-format)
                AGENT_OUTPUT_FORMAT="$2"
                shift 2
                ;;
            --no-force)
                AGENT_FORCE="false"
                shift
                ;;
            -*)
                log_error "未知選項: $1"
                show_usage
                exit 1
                ;;
            *)
                # 非選項參數
                args+=("$1")
                shift
                ;;
        esac
    done
    
    # 確保目錄存在
    ensure_dirs
    
    case "$command" in
        plan)
            [[ ${#args[@]} -eq 0 ]] && { log_error "請提供 milestone 檔案路徑"; exit 1; }
            run_planning_agent "${args[0]}"
            ;;
        work)
            process_pending_tickets "$MAX_PARALLEL_AGENTS"
            ;;
        work-one)
            [[ ${#args[@]} -eq 0 ]] && { log_error "請提供 ticket ID"; exit 1; }
            local ticket_file="$TICKETS_DIR/pending/${args[0]}.json"
            [[ -f "$ticket_file" ]] || { log_error "Ticket 不存在: ${args[0]}"; exit 1; }
            run_coding_agent "$ticket_file"
            ;;
        review)
            local files="${args[0]:-$(git -C "$PROJECT_ROOT" diff --name-only 2>/dev/null)}"
            run_review_agent "$files"
            ;;
        test)
            run_test_agent
            ;;
        commit)
            [[ ${#args[@]} -eq 0 ]] && { log_error "請提供 ticket ID"; exit 1; }
            run_commit_agent "${args[0]}"
            ;;
        commit-all)
            run_commit_all
            ;;
        status)
            show_status
            ;;
        retry)
            retry_failed_tickets
            ;;
        clean)
            clean_all
            ;;
        full)
            [[ ${#args[@]} -eq 0 ]] && { log_error "請提供 milestone 檔案路徑"; exit 1; }
            run_full_pipeline "${args[0]}"
            ;;
        help|--help|-h)
            show_usage
            ;;
        *)
            log_error "未知指令: $command"
            show_usage
            exit 1
            ;;
    esac
}

# 執行主程式
main "$@"
