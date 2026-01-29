# Drain4J 基準測試指南

此目錄包含用於比較 Drain4J (Java) 與 Drain3 (Python) 效能的基準測試工具。

## 目錄結構

```
benchmark/
├── README.md                 # 本文件
├── requirements.txt          # Python 依賴套件
├── download_datasets.sh      # 標準資料集下載腳本
├── run_benchmark.sh          # 自動化基準測試腳本
├── benchmark_drain3.py       # Drain3 效能測試腳本
└── validate_correctness.py   # 正確性驗證腳本
```

## 環境需求

### Java 環境 (Drain4J)

- **Java**: JDK 11 或以上版本
- **Maven**: 3.6 或以上版本

驗證安裝：

```bash
java -version
mvn -version
```

### Python 環境 (Drain3)

- **Python**: 3.8 或以上版本
- **pip**: 最新版本

驗證安裝：

```bash
python3 --version
pip3 --version
```

## 快速開始

### 1. 設定 Python 虛擬環境

建議使用虛擬環境隔離依賴：

```bash
cd benchmark

# 建立虛擬環境
python3 -m venv venv

# 啟動虛擬環境
source venv/bin/activate  # Linux/macOS
# 或
venv\Scripts\activate     # Windows

# 安裝依賴套件
pip install -r requirements.txt
```

驗證 Drain3 安裝：

```bash
python -c "from drain3 import TemplateMiner; print('drain3 OK')"
```

### 2. 下載標準資料集（選擇性）

若要使用標準 LogHub 資料集進行測試：

```bash
# 下載所有資料集
./download_datasets.sh

# 或只下載特定資料集
./download_datasets.sh HDFS
./download_datasets.sh Apache Hadoop
```

**可用的資料集：**

| 名稱   | 行數         | 說明                    |
|--------|--------------|-------------------------|
| HDFS   | 11,175,629   | HDFS 分散式檔案系統日誌 |
| Hadoop | 394,308      | Hadoop MapReduce 日誌   |
| Spark  | 33,236,604   | Apache Spark 日誌       |
| BGL    | 4,747,963    | Blue Gene/L 超級電腦日誌|
| Apache | 2,000        | Apache Web 伺服器日誌   |

資料集將下載至 `../benchmark-data/` 目錄。

### 3. 執行基準測試

#### 方法一：使用自動化腳本（推薦）

```bash
# 使用預設參數（合成資料，100,000 行）
./run_benchmark.sh

# 指定資料集和行數
./run_benchmark.sh --dataset hdfs --lines 200000

# 只執行 Drain4J 測試
./run_benchmark.sh --skip-drain3

# 只執行 Drain3 測試
./run_benchmark.sh --skip-drain4j

# 顯示詳細輸出
./run_benchmark.sh --verbose
```

**完整參數說明：**

```
Options:
  -d, --dataset <name>     指定資料集 (預設: synthetic)
                           可選: synthetic, apache, hdfs, hadoop, bgl
  -n, --lines <count>      指定日誌行數 (預設: 100000)
  -w, --warmup <count>     指定 warmup 行數 (預設: 1000)
  --skip-drain3            跳過 Drain3 benchmark
  --skip-drain4j           跳過 Drain4J benchmark
  --skip-report            跳過報告產生
  -v, --verbose            顯示詳細輸出
  -h, --help               顯示說明
```

#### 方法二：手動執行個別腳本

**執行 Drain3 效能測試：**

```bash
# 使用指定的日誌檔案
python benchmark_drain3.py --input ../benchmark-data/HDFS/HDFS.log \
    --max-lines 100000 \
    --warmup 1000 \
    --dataset HDFS \
    --output ../benchmark-results/drain3-result.json
```

**執行 Drain4J JMH 效能測試：**

```bash
cd ..  # 回到專案根目錄
mvn compile test-compile -DskipTests
mvn exec:exec -Pbenchmark
```

## 結果檔案位置與格式

### 輸出檔案位置

| 檔案類型       | 路徑                                                    |
|----------------|---------------------------------------------------------|
| Drain3 結果    | `../benchmark-results/drain3-result-<timestamp>.json`   |
| Drain4J 結果   | `../target/drain4j-benchmark-result.json`               |
| 比較報告       | `../benchmark-results/benchmark-report-<timestamp>.md`  |

### Drain3 結果格式 (JSON)

```json
{
  "implementation": "Drain3",
  "version": "0.9.11",
  "dataset": "HDFS",
  "input_file": "/path/to/HDFS.log",
  "total_lines": 100000,
  "warmup_lines": 1000,
  "total_time_ms": 2345.67,
  "throughput_lines_per_sec": 42650.0,
  "avg_time_per_line_us": 23.45,
  "cluster_count": 48,
  "memory_peak_mb": 128.5,
  "memory_current_mb": 96.2,
  "parameters": {
    "depth": 4,
    "sim_th": 0.4,
    "max_children": 100,
    "max_clusters": null
  },
  "timestamp": "2024-01-15T10:30:00"
}
```

### Drain4J JMH 結果格式 (JSON)

JMH 產生標準的 benchmark 結果格式：

```json
[
  {
    "benchmark": "com.cht.drain4j.bench.Drain4JBenchmark.benchmarkProcessing",
    "mode": "thrpt",
    "threads": 1,
    "forks": 2,
    "warmupIterations": 3,
    "measurementIterations": 5,
    "primaryMetric": {
      "score": 125000.0,
      "scoreUnit": "ops/s"
    }
  }
]
```

## 解讀比較報告

自動產生的比較報告 (`benchmark-report-<timestamp>.md`) 包含以下內容：

### 效能指標對照表

| 指標                         | 說明                                     |
|------------------------------|------------------------------------------|
| **吞吐量 (Throughput)**      | 每秒處理的日誌行數 (lines/sec)           |
| **平均延遲 (Avg Latency)**   | 每行日誌的平均處理時間 (μs/line)         |
| **叢集數量 (Cluster Count)** | 最終產生的日誌模板數量                   |
| **記憶體使用 (Memory)**      | 峰值/當前記憶體使用量 (MB)               |

### 解讀建議

1. **吞吐量比較**
   - Drain4J 吞吐量通常應高於 Drain3（Java JIT 優化）
   - 差異倍數 > 2x 表示顯著效能提升

2. **叢集數量一致性**
   - 兩者叢集數量應相近（±10%）
   - 差異過大可能表示參數設定不一致

3. **記憶體效率**
   - 比較相同資料量下的記憶體使用
   - 考量 JVM 堆疊 vs Python 記憶體管理差異

### 範例報告解讀

```
Drain4J 吞吐量: 150,000 lines/sec
Drain3 吞吐量:  45,000 lines/sec
效能比例: 3.33x (Drain4J 快 233%)
```

這表示在相同資料集和參數下，Drain4J 的處理速度約為 Drain3 的 3.33 倍。

## 正確性驗證

若需驗證 Drain4J 與 Drain3 的輸出一致性：

```bash
# 產生 Drain3 正確性驗證結果
python validate_correctness.py \
    --input ../benchmark-data/Apache/Apache.log \
    --output drain3-validation.json \
    --max-lines 1000
```

輸出包含每行日誌的叢集分配結果，可與 Drain4J 輸出比對。

## 常見問題

### Q: 如何使用自訂日誌檔案？

```bash
python benchmark_drain3.py --input /path/to/your/logs.txt --output result.json
```

### Q: 如何調整 Drain 演算法參數？

```bash
python benchmark_drain3.py --input logs.txt \
    --depth 5 \
    --sim-th 0.5 \
    --max-children 150
```

對應的 Drain4J 參數：
- `--depth` → `maxDepth`
- `--sim-th` → `similarityThreshold`
- `--max-children` → `maxChildren`

### Q: 出現 "drain3 not found" 錯誤？

確保已啟動虛擬環境並安裝依賴：

```bash
source venv/bin/activate
pip install -r requirements.txt
```

### Q: 基準測試結果差異很大？

1. 確保使用相同的資料集和行數
2. 確保 Drain 參數設定一致
3. 避免在高負載系統上執行測試
4. 增加 warmup 行數以獲得更穩定的結果

## 進階用法

### 批次測試多個資料集

```bash
for dataset in apache hdfs hadoop; do
    ./run_benchmark.sh --dataset $dataset --lines 50000
done
```

### 自訂 JMH 參數

編輯 `pom.xml` 中的 benchmark profile 設定，或直接修改 JMH 測試類別。

## 相關資源

- [Drain3 GitHub](https://github.com/IBM/Drain3)
- [LogHub 資料集](https://github.com/logpai/loghub)
- [JMH 文件](https://openjdk.java.net/projects/code-tools/jmh/)
