#!/usr/bin/env python3
"""
Drain3 輸出腳本 - 用於正確性驗證

此腳本使用 Drain3 處理日誌檔案，輸出詳細的叢集結果，
供 Java 正確性驗證器 (Drain4J) 比對使用。

使用範例:
    python validate_correctness.py --input logs.txt --output result.json
    python validate_correctness.py --input logs.txt --output result.json --max-lines 1000
"""

import argparse
import json
import sys
from typing import Any, Dict, List, Optional

from drain3 import TemplateMiner
from drain3.template_miner_config import TemplateMinerConfig


def create_template_miner() -> TemplateMiner:
    """建立並設定 Drain3 TemplateMiner 實例。"""
    config = TemplateMinerConfig()
    # 使用預設配置，確保與 Drain4J 的預設行為一致
    return TemplateMiner(config=config)


def process_log_file(
    input_path: str,
    max_lines: Optional[int] = None
) -> Dict[str, Any]:
    """
    處理日誌檔案並返回叢集結果。

    Args:
        input_path: 輸入日誌檔案路徑
        max_lines: 最大處理行數 (None 表示處理所有行)

    Returns:
        包含處理結果的字典
    """
    template_miner = create_template_miner()
    line_results: List[Dict[str, Any]] = []
    total_lines = 0

    with open(input_path, 'r', encoding='utf-8') as f:
        for line_number, line in enumerate(f, start=1):
            if max_lines is not None and line_number > max_lines:
                break

            line = line.rstrip('\n\r')
            if not line:
                # 跳過空行，但仍計入總行數
                total_lines = line_number
                continue

            # 使用 Drain3 處理日誌行
            result = template_miner.add_log_message(line)
            cluster_id = result.cluster_id
            template = result.get_template()

            line_results.append({
                'line_number': line_number,
                'cluster_id': cluster_id,
                'template': template
            })

            total_lines = line_number

    # 建構 clusters 列表
    clusters: List[Dict[str, Any]] = []
    for cluster in template_miner.drain.clusters:
        clusters.append({
            'id': cluster.cluster_id,
            'size': cluster.size,
            'template': cluster.get_template()
        })

    return {
        'total_lines': total_lines,
        'cluster_count': len(clusters),
        'clusters': clusters,
        'line_results': line_results
    }


def main() -> int:
    """主程式進入點。"""
    parser = argparse.ArgumentParser(
        description='Drain3 輸出腳本 - 用於正確性驗證',
        formatter_class=argparse.RawDescriptionHelpFormatter,
        epilog="""
使用範例:
    python validate_correctness.py --input logs.txt --output result.json
    python validate_correctness.py --input logs.txt --output result.json --max-lines 1000
        """
    )
    parser.add_argument(
        '--input', '-i',
        required=True,
        help='輸入日誌檔案路徑'
    )
    parser.add_argument(
        '--output', '-o',
        required=True,
        help='輸出 JSON 結果檔案路徑'
    )
    parser.add_argument(
        '--max-lines', '-m',
        type=int,
        default=None,
        help='限制處理的最大行數 (預設: 處理所有行)'
    )

    args = parser.parse_args()

    try:
        print(f"正在處理日誌檔案: {args.input}")
        if args.max_lines:
            print(f"最大處理行數: {args.max_lines}")

        result = process_log_file(args.input, args.max_lines)

        # 輸出 JSON 結果
        with open(args.output, 'w', encoding='utf-8') as f:
            json.dump(result, f, ensure_ascii=False, indent=2)

        print(f"處理完成!")
        print(f"  總行數: {result['total_lines']}")
        print(f"  叢集數量: {result['cluster_count']}")
        print(f"  結果已寫入: {args.output}")

        return 0

    except FileNotFoundError:
        print(f"錯誤: 找不到輸入檔案 '{args.input}'", file=sys.stderr)
        return 1
    except PermissionError:
        print(f"錯誤: 無法存取檔案", file=sys.stderr)
        return 1
    except Exception as e:
        print(f"錯誤: {e}", file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
