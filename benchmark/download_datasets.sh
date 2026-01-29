#!/usr/bin/env bash
#
# LogHub 資料集下載腳本
# 用於下載標準日誌資料集進行 Drain4J 基準測試
#
# 使用方式:
#   ./download_datasets.sh           # 下載所有資料集
#   ./download_datasets.sh HDFS      # 只下載 HDFS 資料集
#   ./download_datasets.sh HDFS Hadoop Apache  # 下載指定的多個資料集
#
# 支援的資料集:
#   - HDFS     (11,175,629 行) - 分散式系統日誌
#   - Hadoop   (394,308 行)    - MapReduce 日誌
#   - Spark    (33,236,604 行) - 大數據處理日誌
#   - BGL      (4,747,963 行)  - 超級電腦日誌
#   - Apache   (2,000 行)      - Web 伺服器日誌
#

set -e

# 顏色定義
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m' # No Color

# 腳本路徑
SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(dirname "$SCRIPT_DIR")"
DATA_DIR="$PROJECT_ROOT/benchmark-data"

# LogHub 下載基礎 URL
# 使用 Zenodo 上的 LogHub 資料集
LOGHUB_BASE_URL="https://zenodo.org/record/3227177/files"

# 資料集清單
ALL_DATASETS="HDFS Hadoop Spark BGL Apache"

# 取得資料集對應的檔案名稱
get_dataset_filename() {
    local dataset="$1"
    case "$dataset" in
        HDFS)   echo "HDFS_1.tar.gz" ;;
        Hadoop) echo "Hadoop.tar.gz" ;;
        Spark)  echo "Spark.tar.gz" ;;
        BGL)    echo "BGL.tar.gz" ;;
        Apache) echo "Apache.tar.gz" ;;
        *)      echo "" ;;
    esac
}

# 正規化資料集名稱 (處理大小寫)
normalize_dataset_name() {
    local input="$1"
    local upper=$(echo "$input" | tr '[:lower:]' '[:upper:]')
    
    case "$upper" in
        HDFS)   echo "HDFS" ;;
        HADOOP) echo "Hadoop" ;;
        SPARK)  echo "Spark" ;;
        BGL)    echo "BGL" ;;
        APACHE) echo "Apache" ;;
        *)      echo "" ;;
    esac
}

# 列印帶顏色的訊息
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

# 顯示使用說明
show_usage() {
    echo "Usage: $0 [DATASET...]"
    echo ""
    echo "下載 LogHub 標準日誌資料集用於基準測試"
    echo ""
    echo "可用的資料集:"
    echo "  HDFS     - HDFS 分散式檔案系統日誌 (11,175,629 行)"
    echo "  Hadoop   - Hadoop MapReduce 日誌 (394,308 行)"
    echo "  Spark    - Apache Spark 日誌 (33,236,604 行)"
    echo "  BGL      - Blue Gene/L 超級電腦日誌 (4,747,963 行)"
    echo "  Apache   - Apache Web 伺服器日誌 (2,000 行)"
    echo ""
    echo "選項:"
    echo "  --help, -h    顯示此說明"
    echo "  --list, -l    列出所有可用資料集"
    echo "  --force, -f   強制重新下載 (不詢問確認)"
    echo ""
    echo "範例:"
    echo "  $0              # 下載所有資料集"
    echo "  $0 HDFS         # 只下載 HDFS"
    echo "  $0 HDFS Apache  # 下載 HDFS 和 Apache"
    echo "  $0 -f HDFS      # 強制重新下載 HDFS"
}

# 列出所有可用資料集
list_datasets() {
    echo "可用的資料集:"
    echo ""
    printf "  %-10s %-25s %s\n" "名稱" "檔案" "說明"
    printf "  %-10s %-25s %s\n" "----" "----" "----"
    printf "  %-10s %-25s %s\n" "HDFS" "HDFS_1.tar.gz" "分散式系統日誌 (11M+ 行)"
    printf "  %-10s %-25s %s\n" "Hadoop" "Hadoop.tar.gz" "MapReduce 日誌 (394K 行)"
    printf "  %-10s %-25s %s\n" "Spark" "Spark.tar.gz" "大數據處理日誌 (33M+ 行)"
    printf "  %-10s %-25s %s\n" "BGL" "BGL.tar.gz" "超級電腦日誌 (4.7M 行)"
    printf "  %-10s %-25s %s\n" "Apache" "Apache.tar.gz" "Web 伺服器日誌 (2K 行)"
}

# 檢查必要的工具
check_dependencies() {
    local missing_deps=""
    
    if ! command -v curl &> /dev/null && ! command -v wget &> /dev/null; then
        missing_deps="$missing_deps curl或wget"
    fi
    
    if ! command -v tar &> /dev/null; then
        missing_deps="$missing_deps tar"
    fi
    
    if [ -n "$missing_deps" ]; then
        print_error "缺少必要的工具:$missing_deps"
        exit 1
    fi
}

# 下載檔案 (支援 curl 和 wget，顯示進度)
download_file() {
    local url="$1"
    local output="$2"
    
    print_info "下載中: $url"
    print_info "輸出至: $output"
    
    if command -v curl &> /dev/null; then
        # 使用 curl 下載，顯示進度條
        curl -L --progress-bar -o "$output" "$url"
        return $?
    elif command -v wget &> /dev/null; then
        # 使用 wget 下載，顯示進度
        wget --progress=bar:force -O "$output" "$url" 2>&1
        return $?
    fi
    
    return 1
}

# 解壓縮 tar.gz 檔案
extract_tarball() {
    local tarball="$1"
    local target_dir="$2"
    
    print_info "解壓縮中: $tarball"
    
    # 建立目標目錄
    mkdir -p "$target_dir"
    
    # 解壓縮並顯示進度
    if tar -xzvf "$tarball" -C "$target_dir"; then
        print_success "解壓縮完成"
        # 刪除壓縮檔以節省空間
        rm -f "$tarball"
        print_info "已刪除壓縮檔: $tarball"
        return 0
    else
        print_error "解壓縮失敗: $tarball"
        return 1
    fi
}

# 顯示資料集資訊
show_dataset_info() {
    local dataset_name="$1"
    local target_dir="$DATA_DIR/$dataset_name"
    
    if [ -d "$target_dir" ]; then
        print_info "資料集資訊:"
        
        # 計算檔案數量和大小
        local file_count=$(find "$target_dir" -type f | wc -l | tr -d ' ')
        local total_size=$(du -sh "$target_dir" 2>/dev/null | cut -f1)
        
        echo "  位置: $target_dir"
        echo "  檔案數: $file_count"
        echo "  大小: $total_size"
        
        # 顯示日誌檔案行數 (如果存在)
        local log_file="$target_dir/${dataset_name}.log"
        if [ -f "$log_file" ]; then
            local line_count=$(wc -l < "$log_file" | tr -d ' ')
            echo "  日誌行數: $line_count"
        fi
    fi
}

# 下載單一資料集
download_dataset() {
    local dataset_name="$1"
    local force_download="$2"
    local file_name=$(get_dataset_filename "$dataset_name")
    
    if [ -z "$file_name" ]; then
        print_error "未知的資料集: $dataset_name"
        print_info "使用 '$0 --list' 查看可用的資料集"
        return 1
    fi
    
    local url="${LOGHUB_BASE_URL}/${file_name}?download=1"
    local target_dir="$DATA_DIR/$dataset_name"
    local tarball="$DATA_DIR/${file_name}"
    
    echo ""
    echo "========================================"
    print_info "處理資料集: $dataset_name"
    echo "========================================"
    
    # 檢查是否已經存在
    if [ -d "$target_dir" ] && [ "$(ls -A "$target_dir" 2>/dev/null)" ]; then
        if [ "$force_download" = "true" ]; then
            print_warning "資料集已存在，強制重新下載..."
            rm -rf "$target_dir"
        else
            print_warning "資料集已存在: $target_dir"
            echo -n "是否重新下載? (y/N): "
            read -r answer
            if [ "$answer" != "y" ] && [ "$answer" != "Y" ]; then
                print_info "跳過: $dataset_name"
                return 0
            fi
            rm -rf "$target_dir"
        fi
    fi
    
    # 下載
    if ! download_file "$url" "$tarball"; then
        print_error "下載失敗: $dataset_name"
        return 1
    fi
    
    print_success "下載完成: $tarball"
    
    # 解壓縮
    if ! extract_tarball "$tarball" "$DATA_DIR"; then
        return 1
    fi
    
    # 顯示資料集資訊
    show_dataset_info "$dataset_name"
    
    return 0
}

# 主函數
main() {
    local force_download="false"
    local datasets_to_download=""
    
    echo "============================================"
    echo "  LogHub 資料集下載腳本"
    echo "  用於 Drain4J 基準測試"
    echo "============================================"
    echo ""
    
    # 處理參數
    while [ $# -gt 0 ]; do
        case "$1" in
            --help|-h)
                show_usage
                exit 0
                ;;
            --list|-l)
                list_datasets
                exit 0
                ;;
            --force|-f)
                force_download="true"
                shift
                ;;
            -*)
                print_error "未知的選項: $1"
                show_usage
                exit 1
                ;;
            *)
                datasets_to_download="$datasets_to_download $1"
                shift
                ;;
        esac
    done
    
    # 檢查相依工具
    check_dependencies
    
    # 建立資料目錄
    mkdir -p "$DATA_DIR"
    print_info "資料目錄: $DATA_DIR"
    
    # 決定要下載的資料集
    if [ -z "$datasets_to_download" ]; then
        # 沒有指定參數，下載所有資料集
        datasets_to_download="$ALL_DATASETS"
        print_info "將下載所有資料集: $datasets_to_download"
    else
        print_info "將下載指定的資料集:$datasets_to_download"
    fi
    
    # 統計結果
    local success_count=0
    local fail_count=0
    
    # 下載每個資料集
    for dataset in $datasets_to_download; do
        # 正規化名稱
        local dataset_name=$(normalize_dataset_name "$dataset")
        
        if [ -z "$dataset_name" ]; then
            print_error "未知的資料集: $dataset"
            fail_count=$((fail_count + 1))
            continue
        fi
        
        if download_dataset "$dataset_name" "$force_download"; then
            success_count=$((success_count + 1))
        else
            fail_count=$((fail_count + 1))
        fi
    done
    
    # 顯示總結
    echo ""
    echo "============================================"
    echo "  下載完成"
    echo "============================================"
    echo ""
    print_info "成功: $success_count"
    if [ $fail_count -gt 0 ]; then
        print_error "失敗: $fail_count"
    fi
    echo ""
    print_info "資料集位置: $DATA_DIR"
    echo ""
    
    # 列出已下載的資料集
    if [ -d "$DATA_DIR" ]; then
        echo "已下載的資料集:"
        for dir in "$DATA_DIR"/*/; do
            if [ -d "$dir" ]; then
                local name=$(basename "$dir")
                local size=$(du -sh "$dir" 2>/dev/null | cut -f1)
                printf "  %-10s %s\n" "$name" "$size"
            fi
        done
    fi
    
    # 返回適當的退出碼
    if [ $fail_count -gt 0 ]; then
        exit 1
    fi
    exit 0
}

# 執行主函數
main "$@"
