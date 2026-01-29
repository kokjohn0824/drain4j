#!/usr/bin/env python3
"""
Drain3 效能基準測試腳本
用於與 Drain4J 進行效能比較

此腳本測量 Drain3 的:
- 吞吐量 (lines/sec)
- 平均延遲 (μs/line)
- 叢集數量
- 記憶體使用量

使用方式:
    python benchmark_drain3.py --input logs.txt --output result.json
    python benchmark_drain3.py -i logs.txt -n 100000 -w 1000 -o result.json
"""

import time
import json
import argparse
import sys
import tracemalloc
import gc
from pathlib import Path
from typing import List, Dict, Any, Optional
from dataclasses import dataclass, asdict, field
from datetime import datetime

try:
    from drain3 import TemplateMiner
    from drain3.template_miner_config import TemplateMinerConfig
except ImportError:
    print("錯誤: 需要安裝 drain3", file=sys.stderr)
    print("請執行: pip install drain3>=0.9.11", file=sys.stderr)
    sys.exit(1)


# ============================================================================
# 資料類別
# ============================================================================

@dataclass
class BenchmarkResult:
    """
    基準測試結果。
    
    包含所有測量的效能指標，可直接序列化為 JSON。
    """
    # 實作資訊
    implementation: str = "Drain3"
    version: str = ""
    
    # 資料集資訊
    dataset: str = "unknown"
    input_file: str = ""
    
    # 處理統計
    total_lines: int = 0
    warmup_lines: int = 0
    
    # 效能指標
    total_time_ms: float = 0.0
    throughput_lines_per_sec: float = 0.0
    avg_time_per_line_us: float = 0.0
    
    # 叢集資訊
    cluster_count: int = 0
    
    # 記憶體指標
    memory_peak_mb: float = 0.0
    memory_current_mb: float = 0.0
    
    # 參數設定
    parameters: Dict[str, Any] = field(default_factory=dict)
    
    # 時間戳記
    timestamp: str = ""


@dataclass
class DrainParameters:
    """
    Drain3 演算法參數。
    
    預設值與 Drain4J 相同，確保公平比較。
    """
    depth: int = 4           # 樹深度 (Drain4J: maxDepth=4)
    sim_th: float = 0.4      # 相似度閾值 (Drain4J: similarityThreshold=0.4)
    max_children: int = 100  # 最大子節點數 (Drain4J: maxChildren=100)
    max_clusters: Optional[int] = None  # 最大叢集數 (None = 無限制)


# ============================================================================
# 日誌載入
# ============================================================================

def load_logs(file_path: Path, max_lines: int = 0) -> List[str]:
    """
    載入日誌檔案。
    
    Args:
        file_path: 日誌檔案路徑
        max_lines: 最大讀取行數 (0 = 全部)
        
    Returns:
        日誌行列表
        
    Raises:
        FileNotFoundError: 若檔案不存在
        IOError: 若讀取失敗
    """
    if not file_path.exists():
        raise FileNotFoundError(f"找不到檔案: {file_path}")
    
    logs: List[str] = []
    
    # 支援 gzip 壓縮檔案
    if file_path.suffix.lower() == '.gz':
        import gzip
        open_func = lambda p: gzip.open(p, 'rt', encoding='utf-8', errors='ignore')
    else:
        open_func = lambda p: open(p, 'r', encoding='utf-8', errors='ignore')
    
    with open_func(file_path) as f:
        for i, line in enumerate(f):
            if max_lines > 0 and i >= max_lines:
                break
            stripped = line.strip()
            if stripped:  # 忽略空行
                logs.append(stripped)
    
    return logs


# ============================================================================
# 基準測試核心
# ============================================================================

def create_template_miner(params: DrainParameters) -> TemplateMiner:
    """
    建立配置好的 TemplateMiner 實例。
    
    Args:
        params: Drain 演算法參數
        
    Returns:
        配置好的 TemplateMiner
    """
    config = TemplateMinerConfig()
    
    # 不載入外部配置檔
    config.profiling_enabled = False
    
    # 設定 Drain 參數
    config.drain_depth = params.depth
    config.drain_sim_th = params.sim_th
    config.drain_max_children = params.max_children
    
    # 設定最大叢集數（如果有指定）
    if params.max_clusters is not None:
        config.drain_max_clusters = params.max_clusters
    
    return TemplateMiner(config=config)


def run_warmup(logs: List[str], warmup_lines: int, params: DrainParameters) -> None:
    """
    執行 warmup 以確保 Python 解譯器和 drain3 已完全初始化。
    
    Args:
        logs: 日誌列表
        warmup_lines: warmup 行數
        params: Drain 參數
    """
    if warmup_lines <= 0:
        return
    
    warmup_miner = create_template_miner(params)
    warmup_count = min(warmup_lines, len(logs))
    
    for i in range(warmup_count):
        warmup_miner.add_log_message(logs[i])
    
    # 清理 warmup 資源
    del warmup_miner
    gc.collect()


def run_benchmark(
    logs: List[str],
    params: DrainParameters,
    warmup_lines: int = 1000
) -> BenchmarkResult:
    """
    執行 Drain3 基準測試。
    
    Args:
        logs: 要處理的日誌列表
        params: Drain 參數
        warmup_lines: warmup 行數
        
    Returns:
        BenchmarkResult 包含所有測量指標
    """
    # 執行 warmup
    print(f"執行 warmup ({warmup_lines} 行)...", file=sys.stderr)
    run_warmup(logs, warmup_lines, params)
    
    # 強制執行 GC 清理
    gc.collect()
    
    # 啟動記憶體追蹤
    tracemalloc.start()
    
    # 建立新的 TemplateMiner
    template_miner = create_template_miner(params)
    
    # 正式測試
    print(f"開始基準測試 ({len(logs)} 行)...", file=sys.stderr)
    start_time = time.perf_counter()
    
    for log in logs:
        template_miner.add_log_message(log)
    
    end_time = time.perf_counter()
    
    # 取得記憶體統計
    current_mem, peak_mem = tracemalloc.get_traced_memory()
    tracemalloc.stop()
    
    # 計算指標
    total_time_ms = (end_time - start_time) * 1000
    total_lines = len(logs)
    
    if total_time_ms > 0:
        throughput = total_lines / (total_time_ms / 1000)
        avg_time_us = (total_time_ms * 1000) / total_lines
    else:
        throughput = 0
        avg_time_us = 0
    
    # 取得叢集數量
    cluster_count = len(template_miner.drain.clusters)
    
    # 取得 drain3 版本
    try:
        import drain3
        drain3_version = getattr(drain3, '__version__', 'unknown')
    except Exception:
        drain3_version = 'unknown'
    
    return BenchmarkResult(
        implementation="Drain3",
        version=drain3_version,
        dataset="",  # 由呼叫者填入
        input_file="",  # 由呼叫者填入
        total_lines=total_lines,
        warmup_lines=warmup_lines,
        total_time_ms=total_time_ms,
        throughput_lines_per_sec=throughput,
        avg_time_per_line_us=avg_time_us,
        cluster_count=cluster_count,
        memory_peak_mb=peak_mem / (1024 * 1024),
        memory_current_mb=current_mem / (1024 * 1024),
        parameters={
            "depth": params.depth,
            "sim_th": params.sim_th,
            "max_children": params.max_children,
            "max_clusters": params.max_clusters
        },
        timestamp=datetime.now().isoformat()
    )


# ============================================================================
# 結果輸出
# ============================================================================

def print_result_summary(result: BenchmarkResult) -> None:
    """
    列印結果摘要到 stderr。
    
    Args:
        result: 基準測試結果
    """
    print("\n" + "=" * 50, file=sys.stderr)
    print("  Drain3 效能基準測試結果", file=sys.stderr)
    print("=" * 50, file=sys.stderr)
    print(f"  版本:           {result.version}", file=sys.stderr)
    print(f"  資料集:         {result.dataset}", file=sys.stderr)
    print(f"  輸入檔案:       {result.input_file}", file=sys.stderr)
    print("-" * 50, file=sys.stderr)
    print(f"  總行數:         {result.total_lines:,}", file=sys.stderr)
    print(f"  Warmup 行數:    {result.warmup_lines:,}", file=sys.stderr)
    print(f"  總時間:         {result.total_time_ms:.2f} ms", file=sys.stderr)
    print(f"  吞吐量:         {result.throughput_lines_per_sec:,.0f} lines/sec", file=sys.stderr)
    print(f"  平均延遲:       {result.avg_time_per_line_us:.2f} μs/line", file=sys.stderr)
    print("-" * 50, file=sys.stderr)
    print(f"  叢集數量:       {result.cluster_count:,}", file=sys.stderr)
    print("-" * 50, file=sys.stderr)
    print(f"  記憶體 (當前):  {result.memory_current_mb:.2f} MB", file=sys.stderr)
    print(f"  記憶體 (峰值):  {result.memory_peak_mb:.2f} MB", file=sys.stderr)
    print("-" * 50, file=sys.stderr)
    print(f"  參數設定:", file=sys.stderr)
    print(f"    - depth:        {result.parameters.get('depth')}", file=sys.stderr)
    print(f"    - sim_th:       {result.parameters.get('sim_th')}", file=sys.stderr)
    print(f"    - max_children: {result.parameters.get('max_children')}", file=sys.stderr)
    print("=" * 50, file=sys.stderr)


def save_result_json(result: BenchmarkResult, output_path: Path) -> None:
    """
    將結果儲存為 JSON 檔案。
    
    Args:
        result: 基準測試結果
        output_path: 輸出檔案路徑
    """
    result_dict = asdict(result)
    
    with open(output_path, 'w', encoding='utf-8') as f:
        json.dump(result_dict, f, indent=2, ensure_ascii=False)
    
    print(f"結果已儲存至: {output_path}", file=sys.stderr)


# ============================================================================
# 主程式
# ============================================================================

def parse_args() -> argparse.Namespace:
    """
    解析命令列參數。
    
    Returns:
        解析後的參數
    """
    parser = argparse.ArgumentParser(
        description='Drain3 效能基準測試腳本',
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
範例:
    # 基本使用
    python benchmark_drain3.py --input access.log

    # 限制行數並輸出 JSON
    python benchmark_drain3.py -i access.log -n 100000 -o result.json

    # 使用自訂參數
    python benchmark_drain3.py -i access.log --depth 5 --sim-th 0.5

    # 完整範例
    python benchmark_drain3.py \\
        --input ../benchmark-data/HDFS/HDFS.log \\
        --max-lines 100000 \\
        --warmup 1000 \\
        --dataset HDFS \\
        --output drain3-result.json
        """
    )
    
    # 必要參數
    parser.add_argument(
        '--input', '-i',
        required=True,
        type=str,
        help='輸入日誌檔案路徑'
    )
    
    # 選擇性參數 - 資料處理
    parser.add_argument(
        '--max-lines', '-n',
        type=int,
        default=0,
        help='最大處理行數 (0 = 全部，預設: 0)'
    )
    
    parser.add_argument(
        '--warmup', '-w',
        type=int,
        default=1000,
        help='Warmup 行數 (預設: 1000)'
    )
    
    # 選擇性參數 - 輸出
    parser.add_argument(
        '--output', '-o',
        type=str,
        help='輸出 JSON 檔案路徑'
    )
    
    parser.add_argument(
        '--dataset', '-d',
        type=str,
        default='unknown',
        help='資料集名稱 (用於結果標記，預設: unknown)'
    )
    
    # 選擇性參數 - Drain 參數
    parser.add_argument(
        '--depth',
        type=int,
        default=4,
        help='Drain 樹深度 (預設: 4，與 Drain4J 相同)'
    )
    
    parser.add_argument(
        '--sim-th',
        type=float,
        default=0.4,
        help='相似度閾值 (預設: 0.4，與 Drain4J 相同)'
    )
    
    parser.add_argument(
        '--max-children',
        type=int,
        default=100,
        help='最大子節點數 (預設: 100，與 Drain4J 相同)'
    )
    
    parser.add_argument(
        '--max-clusters',
        type=int,
        default=None,
        help='最大叢集數 (預設: 無限制)'
    )
    
    # 其他選項
    parser.add_argument(
        '--quiet', '-q',
        action='store_true',
        help='安靜模式，只輸出 JSON'
    )
    
    return parser.parse_args()


def main() -> int:
    """
    主程式入口點。
    
    Returns:
        退出碼 (0 = 成功, 非 0 = 失敗)
    """
    args = parse_args()
    
    # 建立參數物件
    params = DrainParameters(
        depth=args.depth,
        sim_th=args.sim_th,
        max_children=args.max_children,
        max_clusters=args.max_clusters
    )
    
    # 載入日誌
    input_path = Path(args.input)
    if not args.quiet:
        print(f"載入日誌檔案: {input_path}", file=sys.stderr)
    
    try:
        logs = load_logs(input_path, args.max_lines)
    except FileNotFoundError as e:
        print(f"錯誤: {e}", file=sys.stderr)
        return 1
    except Exception as e:
        print(f"載入日誌時發生錯誤: {e}", file=sys.stderr)
        return 1
    
    if not args.quiet:
        print(f"已載入 {len(logs):,} 行日誌", file=sys.stderr)
    
    if len(logs) == 0:
        print("錯誤: 沒有載入任何日誌行", file=sys.stderr)
        return 1
    
    # 執行基準測試
    try:
        result = run_benchmark(logs, params, args.warmup)
    except Exception as e:
        print(f"執行基準測試時發生錯誤: {e}", file=sys.stderr)
        import traceback
        traceback.print_exc(file=sys.stderr)
        return 1
    
    # 填入額外資訊
    result.dataset = args.dataset
    result.input_file = str(input_path.absolute())
    
    # 輸出結果
    if args.output:
        output_path = Path(args.output)
        save_result_json(result, output_path)
    else:
        # 輸出到 stdout
        result_dict = asdict(result)
        print(json.dumps(result_dict, indent=2, ensure_ascii=False))
    
    # 顯示摘要
    if not args.quiet:
        print_result_summary(result)
    
    return 0


if __name__ == '__main__':
    sys.exit(main())
