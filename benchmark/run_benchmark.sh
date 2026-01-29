#!/usr/bin/env bash
#
# Drain4J vs Drain3 自動化基準測試腳本
# 
# 此腳本自動化執行完整的基準測試流程：
# 1. 執行 Drain3 Python benchmark
# 2. 執行 Drain4J JMH benchmark  
# 3. 產生比較報告
#
# 使用方式:
#   ./run_benchmark.sh                           # 使用預設參數執行
#   ./run_benchmark.sh --dataset synthetic       # 指定資料集
#   ./run_benchmark.sh --lines 50000             # 指定日誌行數
#   ./run_benchmark.sh --dataset hdfs --lines 200000  # 組合參數
#
# 支援的資料集:
#   - synthetic (預設) - 合成日誌資料
#   - apache           - Apache Web Server 日誌
#   - hdfs             - HDFS 分散式檔案系統日誌
#   - hadoop           - Hadoop MapReduce 日誌
#   - bgl              - Blue Gene/L 超級電腦日誌
#

set -e

# ============================================================================
# 顏色定義
# ============================================================================

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
CYAN='\033[0;36m'
BOLD='\033[1m'
NC='\033[0m' # No Color

# ============================================================================
# 路徑設定
# ============================================================================

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(dirname "$SCRIPT_DIR")"
BENCHMARK_DIR="$SCRIPT_DIR"
DATA_DIR="$PROJECT_ROOT/benchmark-data"
RESULTS_DIR="$PROJECT_ROOT/benchmark-results"

# ============================================================================
# 預設參數
# ============================================================================

DEFAULT_DATASET="synthetic"
DEFAULT_LINE_COUNT=100000
DEFAULT_WARMUP=1000

# ============================================================================
# 變數
# ============================================================================

DATASET="$DEFAULT_DATASET"
LINE_COUNT="$DEFAULT_LINE_COUNT"
WARMUP="$DEFAULT_WARMUP"
SKIP_DRAIN3=false
SKIP_DRAIN4J=false
SKIP_REPORT=false
VERBOSE=false
TIMESTAMP=$(date +"%Y%m%d_%H%M%S")

# ============================================================================
# 輔助函數
# ============================================================================

print_banner() {
    echo ""
    echo -e "${CYAN}╔══════════════════════════════════════════════════════════════╗${NC}"
    echo -e "${CYAN}║                                                              ║${NC}"
    echo -e "${CYAN}║${BOLD}        Drain4J vs Drain3 效能基準測試腳本                   ${NC}${CYAN}║${NC}"
    echo -e "${CYAN}║                                                              ║${NC}"
    echo -e "${CYAN}╚══════════════════════════════════════════════════════════════╝${NC}"
    echo ""
}

print_info() {
    echo -e "${BLUE}[INFO]${NC} $1"
}

print_success() {
    echo -e "${GREEN}[SUCCESS]${NC} $1"
}

print_warning() {
    echo -e "${YELLOW}[WARNING]${NC} $1"
}

print_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

print_step() {
    local step=$1
    local total=$2
    local message=$3
    echo ""
    echo -e "${BOLD}════════════════════════════════════════════════════════════════${NC}"
    echo -e "${BOLD}  步驟 $step/$total: $message${NC}"
    echo -e "${BOLD}════════════════════════════════════════════════════════════════${NC}"
    echo ""
}

show_usage() {
    echo "Usage: $0 [OPTIONS]"
    echo ""
    echo "自動化執行 Drain4J vs Drain3 效能基準測試"
    echo ""
    echo "Options:"
    echo "  -d, --dataset <name>     指定資料集 (預設: $DEFAULT_DATASET)"
    echo "                           可選: synthetic, apache, hdfs, hadoop, bgl"
    echo "  -n, --lines <count>      指定日誌行數 (預設: $DEFAULT_LINE_COUNT)"
    echo "  -w, --warmup <count>     指定 warmup 行數 (預設: $DEFAULT_WARMUP)"
    echo "  --skip-drain3            跳過 Drain3 benchmark"
    echo "  --skip-drain4j           跳過 Drain4J benchmark"
    echo "  --skip-report            跳過報告產生"
    echo "  -v, --verbose            顯示詳細輸出"
    echo "  -h, --help               顯示此說明"
    echo ""
    echo "Examples:"
    echo "  $0                                    # 使用預設參數"
    echo "  $0 --dataset synthetic --lines 50000 # 使用合成資料 50000 行"
    echo "  $0 -d hdfs -n 200000                  # 使用 HDFS 資料 200000 行"
    echo "  $0 --skip-drain3                      # 只執行 Drain4J benchmark"
    echo ""
    echo "輸出檔案位置:"
    echo "  Drain3 結果:  \$PROJECT_ROOT/benchmark-results/drain3-result-<timestamp>.json"
    echo "  Drain4J 結果: \$PROJECT_ROOT/target/drain4j-benchmark-result.json"
    echo "  比較報告:     \$PROJECT_ROOT/benchmark-results/benchmark-report-<timestamp>.md"
}

# ============================================================================
# 參數解析
# ============================================================================

parse_args() {
    while [[ $# -gt 0 ]]; do
        case "$1" in
            -d|--dataset)
                if [[ -z "$2" || "$2" == -* ]]; then
                    print_error "選項 $1 需要參數"
                    exit 1
                fi
                DATASET="$2"
                shift 2
                ;;
            -n|--lines)
                if [[ -z "$2" || "$2" == -* ]]; then
                    print_error "選項 $1 需要參數"
                    exit 1
                fi
                LINE_COUNT="$2"
                shift 2
                ;;
            -w|--warmup)
                if [[ -z "$2" || "$2" == -* ]]; then
                    print_error "選項 $1 需要參數"
                    exit 1
                fi
                WARMUP="$2"
                shift 2
                ;;
            --skip-drain3)
                SKIP_DRAIN3=true
                shift
                ;;
            --skip-drain4j)
                SKIP_DRAIN4J=true
                shift
                ;;
            --skip-report)
                SKIP_REPORT=true
                shift
                ;;
            -v|--verbose)
                VERBOSE=true
                shift
                ;;
            -h|--help)
                show_usage
                exit 0
                ;;
            *)
                print_error "未知的選項: $1"
                echo "使用 '$0 --help' 查看說明"
                exit 1
                ;;
        esac
    done
}

# ============================================================================
# 環境檢查
# ============================================================================

check_dependencies() {
    print_info "檢查必要的相依工具..."
    
    local missing_deps=""
    
    # 檢查 Java
    if ! command -v java &> /dev/null; then
        missing_deps="$missing_deps java"
    else
        local java_version=$(java -version 2>&1 | head -n 1)
        if [[ $VERBOSE == true ]]; then
            print_info "Java: $java_version"
        fi
    fi
    
    # 檢查 Maven
    if ! command -v mvn &> /dev/null; then
        missing_deps="$missing_deps maven"
    else
        if [[ $VERBOSE == true ]]; then
            local mvn_version=$(mvn -version 2>&1 | head -n 1)
            print_info "Maven: $mvn_version"
        fi
    fi
    
    # 檢查 Python (用於 Drain3)
    if [[ $SKIP_DRAIN3 == false ]]; then
        if ! command -v python3 &> /dev/null; then
            missing_deps="$missing_deps python3"
        else
            if [[ $VERBOSE == true ]]; then
                local python_version=$(python3 --version 2>&1)
                print_info "Python: $python_version"
            fi
        fi
    fi
    
    if [[ -n "$missing_deps" ]]; then
        print_error "缺少必要的工具:$missing_deps"
        exit 1
    fi
    
    print_success "所有必要工具已就緒"
}

check_drain3_installation() {
    if [[ $SKIP_DRAIN3 == true ]]; then
        return 0
    fi
    
    print_info "檢查 Drain3 Python 套件..."
    
    if ! python3 -c "import drain3" &> /dev/null; then
        print_warning "Drain3 尚未安裝，嘗試安裝..."
        
        if [[ -f "$BENCHMARK_DIR/requirements.txt" ]]; then
            pip3 install -r "$BENCHMARK_DIR/requirements.txt"
        else
            pip3 install drain3>=0.9.11
        fi
        
        if ! python3 -c "import drain3" &> /dev/null; then
            print_error "無法安裝 Drain3，請手動執行: pip3 install drain3"
            exit 1
        fi
    fi
    
    print_success "Drain3 已就緒"
}

# ============================================================================
# 資料集處理
# ============================================================================

get_input_file() {
    local dataset_lower=$(echo "$DATASET" | tr '[:upper:]' '[:lower:]')
    
    case "$dataset_lower" in
        synthetic)
            # 合成資料不需要輸入檔案
            echo ""
            ;;
        apache)
            echo "$DATA_DIR/Apache/Apache.log"
            ;;
        hdfs)
            echo "$DATA_DIR/HDFS/HDFS.log"
            ;;
        hadoop)
            echo "$DATA_DIR/Hadoop/Hadoop.log"
            ;;
        bgl)
            echo "$DATA_DIR/BGL/BGL.log"
            ;;
        *)
            echo ""
            ;;
    esac
}

validate_dataset() {
    local dataset_lower=$(echo "$DATASET" | tr '[:upper:]' '[:lower:]')
    
    case "$dataset_lower" in
        synthetic)
            print_info "使用合成資料集 (synthetic)"
            return 0
            ;;
        apache|hdfs|hadoop|bgl)
            local input_file=$(get_input_file)
            if [[ -n "$input_file" && -f "$input_file" ]]; then
                print_info "使用資料集: $DATASET"
                print_info "輸入檔案: $input_file"
                return 0
            else
                print_warning "資料集 '$DATASET' 的檔案不存在: $input_file"
                print_warning "請執行 './download_datasets.sh $DATASET' 下載資料集"
                print_warning "將使用合成資料替代"
                DATASET="synthetic"
                return 0
            fi
            ;;
        *)
            print_error "未知的資料集: $DATASET"
            print_info "可用的資料集: synthetic, apache, hdfs, hadoop, bgl"
            exit 1
            ;;
    esac
}

# ============================================================================
# 建立結果目錄
# ============================================================================

setup_results_directory() {
    print_info "建立結果目錄..."
    
    if [[ ! -d "$RESULTS_DIR" ]]; then
        mkdir -p "$RESULTS_DIR"
        print_info "已建立: $RESULTS_DIR"
    fi
    
    # 建立時間戳記子目錄（選擇性）
    CURRENT_RESULTS_DIR="$RESULTS_DIR"
    
    print_success "結果目錄已就緒: $CURRENT_RESULTS_DIR"
}

# ============================================================================
# Drain3 Benchmark
# ============================================================================

run_drain3_benchmark() {
    if [[ $SKIP_DRAIN3 == true ]]; then
        print_warning "跳過 Drain3 benchmark"
        return 0
    fi
    
    print_step 1 3 "執行 Drain3 效能基準測試"
    
    local drain3_script="$BENCHMARK_DIR/benchmark_drain3.py"
    local drain3_result="$CURRENT_RESULTS_DIR/drain3-result-$TIMESTAMP.json"
    
    if [[ ! -f "$drain3_script" ]]; then
        print_error "找不到 Drain3 benchmark 腳本: $drain3_script"
        exit 1
    fi
    
    local cmd="python3 $drain3_script"
    
    # 處理資料集
    local input_file=$(get_input_file)
    if [[ -n "$input_file" && -f "$input_file" ]]; then
        cmd="$cmd --input $input_file"
    else
        # 合成資料需要產生臨時檔案
        print_info "產生合成測試資料..."
        local temp_log="$CURRENT_RESULTS_DIR/synthetic_logs_$TIMESTAMP.txt"
        generate_synthetic_logs "$temp_log" "$LINE_COUNT"
        cmd="$cmd --input $temp_log"
    fi
    
    cmd="$cmd --max-lines $LINE_COUNT"
    cmd="$cmd --warmup $WARMUP"
    cmd="$cmd --dataset $DATASET"
    cmd="$cmd --output $drain3_result"
    
    print_info "執行命令: $cmd"
    echo ""
    
    if eval "$cmd"; then
        print_success "Drain3 benchmark 完成"
        print_info "結果已儲存至: $drain3_result"
        DRAIN3_RESULT_FILE="$drain3_result"
    else
        print_error "Drain3 benchmark 執行失敗"
        exit 1
    fi
}

generate_synthetic_logs() {
    local output_file="$1"
    local count="$2"
    
    python3 << EOF
import random

templates = [
    "User {user} logged in from {ip}",
    "Connection established from {ip}:{port}",
    "Error processing request: {error}",
    "File {file} uploaded successfully, size: {size} bytes",
    "Database query executed in {time}ms",
    "Session {session} expired for user {user}",
    "Cache miss for key: {key}",
    "Memory usage: {mem}MB / {total}MB",
    "Request to {path} completed with status {status}",
    "Service {service} health check: {state}",
]

def random_ip():
    return f"{random.randint(1,255)}.{random.randint(0,255)}.{random.randint(0,255)}.{random.randint(1,254)}"

def generate_log(template):
    return template.format(
        user=f"user{random.randint(1, 1000)}",
        ip=random_ip(),
        port=random.randint(1024, 65535),
        error=random.choice(["timeout", "connection refused", "invalid input", "permission denied"]),
        file=f"file_{random.randint(1, 10000)}.dat",
        size=random.randint(100, 1000000),
        time=random.randint(1, 5000),
        session=f"sess_{random.randint(10000, 99999)}",
        key=f"cache_key_{random.randint(1, 1000)}",
        mem=random.randint(100, 8000),
        total=8192,
        path=f"/api/v1/{random.choice(['users', 'orders', 'products', 'auth'])}",
        status=random.choice([200, 201, 400, 404, 500]),
        service=random.choice(["auth", "api", "db", "cache", "queue"]),
        state=random.choice(["healthy", "degraded", "unhealthy"])
    )

with open("$output_file", "w") as f:
    for _ in range($count):
        template = random.choice(templates)
        f.write(generate_log(template) + "\n")

print(f"Generated $count synthetic log lines")
EOF
}

# ============================================================================
# Drain4J Benchmark
# ============================================================================

run_drain4j_benchmark() {
    if [[ $SKIP_DRAIN4J == true ]]; then
        print_warning "跳過 Drain4J benchmark"
        return 0
    fi
    
    print_step 2 3 "執行 Drain4J JMH 效能基準測試"
    
    cd "$PROJECT_ROOT"
    
    # 編譯專案
    print_info "編譯專案..."
    if ! mvn compile test-compile -q -DskipTests; then
        print_error "專案編譯失敗"
        exit 1
    fi
    print_success "專案編譯完成"
    
    # 執行 JMH benchmark
    print_info "執行 JMH benchmark..."
    print_info "資料集: $DATASET, 行數: $LINE_COUNT"
    echo ""
    
    local jmh_result="$PROJECT_ROOT/target/drain4j-benchmark-result.json"
    
    # 使用 exec-maven-plugin 執行 benchmark
    # 設定特定的參數組合以減少測試時間
    local mvn_cmd="mvn exec:exec -Pbenchmark -q"
    
    if [[ $VERBOSE == true ]]; then
        mvn_cmd="mvn exec:exec -Pbenchmark"
    fi
    
    # 執行 benchmark
    if eval "$mvn_cmd"; then
        print_success "Drain4J JMH benchmark 完成"
        print_info "結果已儲存至: $jmh_result"
        DRAIN4J_RESULT_FILE="$jmh_result"
    else
        print_error "Drain4J JMH benchmark 執行失敗"
        exit 1
    fi
}

# ============================================================================
# 報告產生
# ============================================================================

generate_report() {
    if [[ $SKIP_REPORT == true ]]; then
        print_warning "跳過報告產生"
        return 0
    fi
    
    print_step 3 3 "產生效能比較報告"
    
    local report_file="$CURRENT_RESULTS_DIR/benchmark-report-$TIMESTAMP.md"
    
    cd "$PROJECT_ROOT"
    
    # 建立報告產生命令
    local cmd="mvn exec:java -q"
    cmd="$cmd -Dexec.mainClass=com.cht.drain4j.bench.BenchmarkReportGenerator"
    cmd="$cmd -Dexec.classpathScope=test"
    cmd="$cmd -Dexec.args=\""
    
    # JMH 結果
    if [[ -n "$DRAIN4J_RESULT_FILE" && -f "$DRAIN4J_RESULT_FILE" ]]; then
        cmd="$cmd --jmh $DRAIN4J_RESULT_FILE"
    fi
    
    # Drain3 結果
    if [[ -n "$DRAIN3_RESULT_FILE" && -f "$DRAIN3_RESULT_FILE" ]]; then
        cmd="$cmd --drain3 $DRAIN3_RESULT_FILE"
    fi
    
    cmd="$cmd --output $report_file\""
    
    print_info "產生報告中..."
    
    if eval "$cmd" 2>/dev/null; then
        print_success "報告產生完成"
        print_info "報告已儲存至: $report_file"
        REPORT_FILE="$report_file"
    else
        # 如果 Maven 方式失敗，嘗試手動產生簡單報告
        print_warning "無法使用 Maven 產生報告，改用簡易報告..."
        generate_simple_report "$report_file"
    fi
}

generate_simple_report() {
    local output_file="$1"
    
    cat > "$output_file" << EOF
# Drain4J vs Drain3 效能比較報告

> 報告產生時間：$(date "+%Y-%m-%d %H:%M:%S")

## 測試參數

| 參數 | 值 |
|------|-----|
| 資料集 | $DATASET |
| 日誌行數 | $LINE_COUNT |
| Warmup 行數 | $WARMUP |

## 結果檔案

EOF

    if [[ -n "$DRAIN3_RESULT_FILE" && -f "$DRAIN3_RESULT_FILE" ]]; then
        echo "### Drain3 結果" >> "$output_file"
        echo "" >> "$output_file"
        echo "檔案: \`$DRAIN3_RESULT_FILE\`" >> "$output_file"
        echo "" >> "$output_file"
        echo "\`\`\`json" >> "$output_file"
        cat "$DRAIN3_RESULT_FILE" >> "$output_file"
        echo "\`\`\`" >> "$output_file"
        echo "" >> "$output_file"
    fi
    
    if [[ -n "$DRAIN4J_RESULT_FILE" && -f "$DRAIN4J_RESULT_FILE" ]]; then
        echo "### Drain4J JMH 結果" >> "$output_file"
        echo "" >> "$output_file"
        echo "檔案: \`$DRAIN4J_RESULT_FILE\`" >> "$output_file"
        echo "" >> "$output_file"
        echo "> JMH 結果檔案已產生，請使用報告產生器分析詳細數據。" >> "$output_file"
        echo "" >> "$output_file"
    fi
    
    print_success "簡易報告已產生: $output_file"
    REPORT_FILE="$output_file"
}

# ============================================================================
# 結果摘要
# ============================================================================

print_summary() {
    echo ""
    echo -e "${CYAN}╔══════════════════════════════════════════════════════════════╗${NC}"
    echo -e "${CYAN}║                                                              ║${NC}"
    echo -e "${CYAN}║${BOLD}                    基準測試完成                             ${NC}${CYAN}║${NC}"
    echo -e "${CYAN}║                                                              ║${NC}"
    echo -e "${CYAN}╚══════════════════════════════════════════════════════════════╝${NC}"
    echo ""
    
    echo -e "${BOLD}測試參數:${NC}"
    echo "  資料集:       $DATASET"
    echo "  日誌行數:     $LINE_COUNT"
    echo "  Warmup 行數:  $WARMUP"
    echo ""
    
    echo -e "${BOLD}輸出檔案:${NC}"
    
    if [[ -n "$DRAIN3_RESULT_FILE" && -f "$DRAIN3_RESULT_FILE" ]]; then
        echo -e "  Drain3 結果:  ${GREEN}$DRAIN3_RESULT_FILE${NC}"
    fi
    
    if [[ -n "$DRAIN4J_RESULT_FILE" && -f "$DRAIN4J_RESULT_FILE" ]]; then
        echo -e "  Drain4J 結果: ${GREEN}$DRAIN4J_RESULT_FILE${NC}"
    fi
    
    if [[ -n "$REPORT_FILE" && -f "$REPORT_FILE" ]]; then
        echo -e "  比較報告:     ${GREEN}$REPORT_FILE${NC}"
    fi
    
    echo ""
    echo -e "${BOLD}下一步:${NC}"
    echo "  1. 檢視報告: cat $REPORT_FILE"
    echo "  2. 分析 JMH 結果: cat $DRAIN4J_RESULT_FILE | jq ."
    echo "  3. 分析 Drain3 結果: cat $DRAIN3_RESULT_FILE | jq ."
    echo ""
}

# ============================================================================
# 主程式
# ============================================================================

main() {
    print_banner
    
    # 解析參數
    parse_args "$@"
    
    # 顯示設定
    print_info "測試設定:"
    print_info "  資料集: $DATASET"
    print_info "  行數: $LINE_COUNT"
    print_info "  Warmup: $WARMUP"
    echo ""
    
    # 環境檢查
    check_dependencies
    check_drain3_installation
    
    # 驗證資料集
    validate_dataset
    
    # 建立結果目錄
    setup_results_directory
    
    # 計算步驟數
    local total_steps=0
    [[ $SKIP_DRAIN3 == false ]] && ((total_steps++))
    [[ $SKIP_DRAIN4J == false ]] && ((total_steps++))
    [[ $SKIP_REPORT == false ]] && ((total_steps++))
    
    if [[ $total_steps -eq 0 ]]; then
        print_warning "所有步驟都被跳過，沒有任何操作執行"
        exit 0
    fi
    
    # 執行基準測試
    local start_time=$(date +%s)
    
    run_drain3_benchmark
    run_drain4j_benchmark
    generate_report
    
    local end_time=$(date +%s)
    local duration=$((end_time - start_time))
    
    # 顯示摘要
    print_summary
    
    print_info "總執行時間: ${duration} 秒"
    print_success "基準測試流程完成！"
}

# 執行主程式
main "$@"
