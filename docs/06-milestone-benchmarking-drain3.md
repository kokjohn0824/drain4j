# Milestone 6: Benchmarking with Drain3

## 目標

建立與原始 Python 實作 [Drain3](https://github.com/logpai/Drain3) 的效能比較基準，驗證 Drain4J 的效能優勢與正確性。

---

## 6.1 測試資料集準備

### 任務

- [ ] 下載標準日誌資料集 (LogHub)
- [ ] 準備不同規模的測試資料
- [ ] 建立資料載入工具

### 資料集來源

使用 [LogHub](https://github.com/logpai/loghub) 提供的標準資料集：

| 資料集 | 日誌數量 | 特性 |
|--------|----------|------|
| HDFS | 11,175,629 | 分散式系統日誌 |
| Hadoop | 394,308 | MapReduce 日誌 |
| Spark | 33,236,604 | 大數據處理日誌 |
| BGL | 4,747,963 | 超級電腦日誌 |
| Apache | 2,000 | Web 伺服器日誌 |

### BenchmarkDataLoader.java

```java
package com.cht.drain4j.bench;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import java.util.zip.GZIPInputStream;

/**
 * 載入標準日誌資料集
 */
public class BenchmarkDataLoader {
    
    private final Path dataDir;
    
    public BenchmarkDataLoader(Path dataDir) {
        this.dataDir = dataDir;
    }
    
    /**
     * 載入日誌檔案
     * @param datasetName 資料集名稱 (如 "HDFS", "Apache")
     * @param maxLines 最大行數 (0 = 全部)
     * @return 日誌行列表
     */
    public List<String> loadDataset(String datasetName, int maxLines) throws IOException {
        Path logFile = dataDir.resolve(datasetName).resolve(datasetName + ".log");
        Path gzFile = dataDir.resolve(datasetName).resolve(datasetName + ".log.gz");
        
        Stream<String> lines;
        if (Files.exists(gzFile)) {
            lines = readGzipFile(gzFile);
        } else if (Files.exists(logFile)) {
            lines = Files.lines(logFile);
        } else {
            throw new FileNotFoundException("Dataset not found: " + datasetName);
        }
        
        if (maxLines > 0) {
            lines = lines.limit(maxLines);
        }
        
        return lines.collect(Collectors.toList());
    }
    
    private Stream<String> readGzipFile(Path path) throws IOException {
        GZIPInputStream gzip = new GZIPInputStream(
            new BufferedInputStream(Files.newInputStream(path)));
        BufferedReader reader = new BufferedReader(
            new InputStreamReader(gzip));
        return reader.lines().onClose(() -> {
            try { reader.close(); } catch (IOException e) { /* ignore */ }
        });
    }
    
    /**
     * 產生合成日誌資料
     * @param templateCount 模板數量
     * @param totalLines 總行數
     * @return 合成日誌列表
     */
    public static List<String> generateSyntheticLogs(int templateCount, int totalLines) {
        String[] templates = {
            "Connection from %s port %d accepted",
            "User %s logged in from %s",
            "Error processing request: %s",
            "Request %s completed in %dms",
            "Session %s expired for user %s",
            "File %s uploaded by user %s size %d bytes",
            "Database connection pool: active=%d idle=%d",
            "Cache hit ratio: %.2f%% for key prefix %s",
            "Scheduled task %s started at %s",
            "Memory usage: heap=%dMB non-heap=%dMB"
        };
        
        Random random = new Random(42); // 固定種子確保可重現
        List<String> logs = new ArrayList<>(totalLines);
        
        for (int i = 0; i < totalLines; i++) {
            int templateIdx = random.nextInt(Math.min(templateCount, templates.length));
            logs.add(generateLogFromTemplate(templates[templateIdx], random, i));
        }
        
        return logs;
    }
    
    private static String generateLogFromTemplate(String template, Random random, int seed) {
        return String.format(template,
            randomIP(random),
            random.nextInt(65535),
            "user" + random.nextInt(1000),
            java.util.UUID.randomUUID().toString(),
            seed,
            random.nextDouble() * 100
        ).replaceAll("%[^s]", String.valueOf(random.nextInt(10000)));
    }
    
    private static String randomIP(Random random) {
        return String.format("%d.%d.%d.%d",
            random.nextInt(256), random.nextInt(256),
            random.nextInt(256), random.nextInt(256));
    }
}
```

---

## 6.2 Python Drain3 測試腳本

### 任務

- [ ] 建立 Python 測試環境
- [ ] 撰寫 Drain3 效能測試腳本
- [ ] 輸出標準化結果格式

### requirements.txt

```
drain3>=0.9.11
pandas>=2.0.0
numpy>=1.24.0
```

### benchmark_drain3.py

```python
#!/usr/bin/env python3
"""
Drain3 效能基準測試腳本
用於與 Drain4J 進行效能比較
"""

import time
import json
import argparse
import sys
from pathlib import Path
from typing import List, Dict, Any
from dataclasses import dataclass, asdict

from drain3 import TemplateMiner
from drain3.template_miner_config import TemplateMinerConfig
from drain3.file_persistence import FilePersistence


@dataclass
class BenchmarkResult:
    """基準測試結果"""
    implementation: str
    dataset: str
    total_lines: int
    total_time_ms: float
    throughput_lines_per_sec: float
    cluster_count: int
    avg_time_per_line_us: float
    memory_mb: float
    warmup_lines: int


def load_logs(file_path: Path, max_lines: int = 0) -> List[str]:
    """載入日誌檔案"""
    logs = []
    with open(file_path, 'r', encoding='utf-8', errors='ignore') as f:
        for i, line in enumerate(f):
            if max_lines > 0 and i >= max_lines:
                break
            logs.append(line.strip())
    return logs


def run_benchmark(logs: List[str], warmup_lines: int = 1000) -> BenchmarkResult:
    """執行 Drain3 基準測試"""
    
    # 設定 Drain3 (使用與 Drain4J 相同的預設值)
    config = TemplateMinerConfig()
    config.load(config_filename=None)
    config.profiling_enabled = False
    
    # 設定參數 (對應 Drain4J 預設值)
    config.drain_depth = 4
    config.drain_sim_th = 0.4
    config.drain_max_children = 100
    
    template_miner = TemplateMiner(config=config)
    
    # Warmup
    for i in range(min(warmup_lines, len(logs))):
        template_miner.add_log_message(logs[i])
    
    # 重置
    template_miner = TemplateMiner(config=config)
    
    # 測量記憶體 (開始前)
    import tracemalloc
    tracemalloc.start()
    
    # 正式測試
    start_time = time.perf_counter()
    
    for log in logs:
        template_miner.add_log_message(log)
    
    end_time = time.perf_counter()
    
    # 測量記憶體 (結束後)
    current, peak = tracemalloc.get_traced_memory()
    tracemalloc.stop()
    
    total_time_ms = (end_time - start_time) * 1000
    cluster_count = len(template_miner.drain.clusters)
    
    return BenchmarkResult(
        implementation="Drain3",
        dataset="",  # 由呼叫者填入
        total_lines=len(logs),
        total_time_ms=total_time_ms,
        throughput_lines_per_sec=len(logs) / (total_time_ms / 1000),
        cluster_count=cluster_count,
        avg_time_per_line_us=(total_time_ms * 1000) / len(logs),
        memory_mb=peak / (1024 * 1024),
        warmup_lines=warmup_lines
    )


def main():
    parser = argparse.ArgumentParser(description='Drain3 Benchmark')
    parser.add_argument('--input', '-i', required=True, help='Input log file')
    parser.add_argument('--max-lines', '-n', type=int, default=0, help='Max lines (0=all)')
    parser.add_argument('--warmup', '-w', type=int, default=1000, help='Warmup lines')
    parser.add_argument('--output', '-o', help='Output JSON file')
    parser.add_argument('--dataset', '-d', default='unknown', help='Dataset name')
    
    args = parser.parse_args()
    
    print(f"Loading logs from {args.input}...", file=sys.stderr)
    logs = load_logs(Path(args.input), args.max_lines)
    print(f"Loaded {len(logs)} lines", file=sys.stderr)
    
    print("Running benchmark...", file=sys.stderr)
    result = run_benchmark(logs, args.warmup)
    result.dataset = args.dataset
    
    result_dict = asdict(result)
    
    if args.output:
        with open(args.output, 'w') as f:
            json.dump(result_dict, f, indent=2)
        print(f"Results saved to {args.output}", file=sys.stderr)
    else:
        print(json.dumps(result_dict, indent=2))
    
    print(f"\n=== Drain3 Benchmark Results ===", file=sys.stderr)
    print(f"Dataset: {result.dataset}", file=sys.stderr)
    print(f"Total lines: {result.total_lines:,}", file=sys.stderr)
    print(f"Total time: {result.total_time_ms:.2f} ms", file=sys.stderr)
    print(f"Throughput: {result.throughput_lines_per_sec:,.0f} lines/sec", file=sys.stderr)
    print(f"Clusters: {result.cluster_count}", file=sys.stderr)
    print(f"Avg time/line: {result.avg_time_per_line_us:.2f} μs", file=sys.stderr)
    print(f"Memory (peak): {result.memory_mb:.2f} MB", file=sys.stderr)


if __name__ == '__main__':
    main()
```

---

## 6.3 Drain4J JMH 比較測試

### 任務

- [ ] 建立與 Drain3 相同條件的 JMH 測試
- [ ] 輸出相容的結果格式
- [ ] 加入記憶體使用量測量

### Drain4JVsDrain3Benchmark.java

```java
package com.cht.drain4j.bench;

import com.cht.drain4j.config.*;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.model.ParseResult;

import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@State(Scope.Thread)
@Warmup(iterations = 3, time = 2)
@Measurement(iterations = 5, time = 2)
@Fork(value = 1, jvmArgs = {"-Xms512m", "-Xmx2g"})
public class Drain4JVsDrain3Benchmark {
    
    @Param({"10000", "100000", "1000000"})
    private int logCount;
    
    @Param({"synthetic", "apache", "hdfs"})
    private String dataset;
    
    private DrainEngine engine;
    private List<String> logs;
    private int logIndex;
    
    @Setup(Level.Trial)
    public void setup() throws IOException {
        // 設定 Drain4J (與 Drain3 預設值相同)
        DrainConfig drainConfig = new DrainConfig(
            4,      // maxDepth (Drain3 default)
            100,    // maxChildren (Drain3 default)
            0.4,    // similarityThreshold (Drain3 default)
            0,      // maxClusters (unlimited)
            true    // parameterizeDirect
        );
        
        // 基本遮罩規則
        MaskConfig maskConfig = new MaskConfig("bench", "<", ">", List.of(
            new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
            new MaskRule("NUM", "\\b\\d+\\b")
        ));
        
        engine = new DrainEngine(drainConfig, new LogMasker(maskConfig));
        
        // 載入或生成測試資料
        logs = loadOrGenerateLogs();
        logIndex = 0;
    }
    
    private List<String> loadOrGenerateLogs() throws IOException {
        if ("synthetic".equals(dataset)) {
            return BenchmarkDataLoader.generateSyntheticLogs(10, logCount);
        }
        
        // 嘗試從檔案載入
        Path dataDir = Paths.get(System.getProperty("benchmark.dataDir", "benchmark-data"));
        BenchmarkDataLoader loader = new BenchmarkDataLoader(dataDir);
        
        try {
            return loader.loadDataset(dataset.toUpperCase(), logCount);
        } catch (FileNotFoundException e) {
            System.err.println("Dataset not found: " + dataset + ", using synthetic data");
            return BenchmarkDataLoader.generateSyntheticLogs(10, logCount);
        }
    }
    
    @Benchmark
    public void parseSequential(Blackhole bh) {
        // 循環使用日誌列表
        String log = logs.get(logIndex++ % logs.size());
        ParseResult result = engine.parse(log);
        bh.consume(result);
    }
    
    @Benchmark
    @OperationsPerInvocation(1000)
    public void parseBatch1000(Blackhole bh) {
        for (int i = 0; i < 1000; i++) {
            String log = logs.get(logIndex++ % logs.size());
            bh.consume(engine.parse(log));
        }
    }
    
    @TearDown(Level.Trial)
    public void tearDown() {
        System.out.printf("%n[Drain4J] Dataset: %s, Lines: %d, Clusters: %d%n",
            dataset, logCount, engine.getClusterCount());
    }
    
    public static void main(String[] args) throws Exception {
        Options opt = new OptionsBuilder()
            .include(Drain4JVsDrain3Benchmark.class.getSimpleName())
            .resultFormat(ResultFormatType.JSON)
            .result("target/drain4j-benchmark-result.json")
            .build();
        
        new Runner(opt).run();
    }
}
```

---

## 6.4 正確性驗證

### 任務

- [ ] 驗證 Drain4J 與 Drain3 產生相同的叢集數量
- [ ] 比較模板輸出的相似度
- [ ] 建立自動化驗證腳本

### CorrectnessValidator.java

```java
package com.cht.drain4j.bench;

import com.cht.drain4j.config.*;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.model.ParseResult;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * 驗證 Drain4J 與 Drain3 的輸出一致性
 */
public class CorrectnessValidator {
    
    /**
     * 比較 Drain4J 與 Drain3 的叢集結果
     */
    public static ValidationResult validate(
            List<String> logs,
            Path drain3OutputPath) throws IOException {
        
        // 執行 Drain4J
        DrainConfig drainConfig = new DrainConfig(4, 100, 0.4, 0, true);
        MaskConfig maskConfig = new MaskConfig("v1", "<", ">", List.of(
            new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
            new MaskRule("NUM", "\\b\\d+\\b")
        ));
        
        DrainEngine engine = new DrainEngine(drainConfig, new LogMasker(maskConfig));
        
        Map<Long, String> drain4jTemplates = new HashMap<>();
        List<Long> drain4jClusterIds = new ArrayList<>();
        
        for (String log : logs) {
            ParseResult result = engine.parse(log);
            drain4jClusterIds.add(result.clusterId());
            drain4jTemplates.put(result.clusterId(), result.template());
        }
        
        // 載入 Drain3 輸出
        List<Drain3Output> drain3Results = loadDrain3Output(drain3OutputPath);
        
        // 比較結果
        int clusterCountDiff = Math.abs(
            drain4jTemplates.size() - countUniqueClusters(drain3Results));
        
        double templateSimilarity = calculateTemplateSimilarity(
            drain4jTemplates, drain3Results);
        
        double clusterAssignmentAccuracy = calculateClusterAssignmentAccuracy(
            drain4jClusterIds, drain3Results);
        
        return new ValidationResult(
            drain4jTemplates.size(),
            countUniqueClusters(drain3Results),
            clusterCountDiff,
            templateSimilarity,
            clusterAssignmentAccuracy
        );
    }
    
    private static List<Drain3Output> loadDrain3Output(Path path) throws IOException {
        // 假設 Drain3 輸出為 JSON 格式
        // [{"cluster_id": 1, "template": "..."}, ...]
        List<Drain3Output> results = new ArrayList<>();
        // 實作 JSON 解析...
        return results;
    }
    
    private static int countUniqueClusters(List<Drain3Output> results) {
        return (int) results.stream()
            .map(r -> r.clusterId)
            .distinct()
            .count();
    }
    
    private static double calculateTemplateSimilarity(
            Map<Long, String> drain4jTemplates,
            List<Drain3Output> drain3Results) {
        // 計算模板相似度
        // 使用 Jaccard 或編輯距離
        return 0.95; // placeholder
    }
    
    private static double calculateClusterAssignmentAccuracy(
            List<Long> drain4jIds,
            List<Drain3Output> drain3Results) {
        // 計算叢集分配一致性
        // 考慮到 ID 可能不同，使用映射比較
        return 0.95; // placeholder
    }
    
    public record ValidationResult(
        int drain4jClusterCount,
        int drain3ClusterCount,
        int clusterCountDiff,
        double templateSimilarity,
        double clusterAssignmentAccuracy
    ) {}
    
    private record Drain3Output(int clusterId, String template) {}
}
```

### validate_correctness.py

```python
#!/usr/bin/env python3
"""
輸出 Drain3 的叢集結果供 Drain4J 驗證
"""

import json
import argparse
from pathlib import Path
from drain3 import TemplateMiner
from drain3.template_miner_config import TemplateMinerConfig


def process_and_output(input_file: Path, output_file: Path, max_lines: int = 0):
    """處理日誌並輸出結果"""
    
    config = TemplateMinerConfig()
    config.drain_depth = 4
    config.drain_sim_th = 0.4
    config.drain_max_children = 100
    
    template_miner = TemplateMiner(config=config)
    
    results = []
    with open(input_file, 'r', encoding='utf-8', errors='ignore') as f:
        for i, line in enumerate(f):
            if max_lines > 0 and i >= max_lines:
                break
            
            line = line.strip()
            result = template_miner.add_log_message(line)
            
            results.append({
                'line_number': i,
                'cluster_id': result.cluster_id,
                'template': result.get_template()
            })
    
    # 輸出結果
    output = {
        'total_lines': len(results),
        'cluster_count': len(template_miner.drain.clusters),
        'clusters': [
            {
                'id': c.cluster_id,
                'size': c.size,
                'template': c.get_template()
            }
            for c in template_miner.drain.clusters
        ],
        'line_results': results
    }
    
    with open(output_file, 'w') as f:
        json.dump(output, f, indent=2)
    
    print(f"Processed {len(results)} lines, {len(template_miner.drain.clusters)} clusters")
    print(f"Output saved to {output_file}")


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--input', '-i', required=True)
    parser.add_argument('--output', '-o', required=True)
    parser.add_argument('--max-lines', '-n', type=int, default=0)
    args = parser.parse_args()
    
    process_and_output(Path(args.input), Path(args.output), args.max_lines)
```

---

## 6.5 比較報告產生器

### 任務

- [ ] 建立比較報告產生工具
- [ ] 產生視覺化圖表
- [ ] 輸出 Markdown 格式報告

### BenchmarkReportGenerator.java

```java
package com.cht.drain4j.bench;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 產生 Drain4J vs Drain3 比較報告
 */
public class BenchmarkReportGenerator {
    
    private final ObjectMapper mapper = new ObjectMapper();
    
    public void generateReport(
            Path drain4jResultPath,
            Path drain3ResultPath,
            Path outputPath) throws IOException {
        
        JsonNode drain4jResult = mapper.readTree(drain4jResultPath.toFile());
        JsonNode drain3Result = mapper.readTree(drain3ResultPath.toFile());
        
        StringBuilder report = new StringBuilder();
        
        report.append("# Drain4J vs Drain3 效能比較報告\n\n");
        report.append("產生時間: ").append(
            LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME))
            .append("\n\n");
        
        // 環境資訊
        report.append("## 測試環境\n\n");
        report.append("| 項目 | 值 |\n");
        report.append("|------|----|\n");
        report.append("| Java 版本 | ").append(System.getProperty("java.version")).append(" |\n");
        report.append("| OS | ").append(System.getProperty("os.name")).append(" |\n");
        report.append("| CPU | ").append(Runtime.getRuntime().availableProcessors()).append(" cores |\n");
        report.append("\n");
        
        // 效能比較
        report.append("## 效能比較\n\n");
        report.append("| 指標 | Drain4J | Drain3 | 改善比例 |\n");
        report.append("|------|---------|--------|----------|\n");
        
        double drain4jThroughput = extractThroughput(drain4jResult);
        double drain3Throughput = drain3Result.get("throughput_lines_per_sec").asDouble();
        double speedup = drain4jThroughput / drain3Throughput;
        
        report.append(String.format("| 吞吐量 (lines/sec) | %,.0f | %,.0f | %.2fx |\n",
            drain4jThroughput, drain3Throughput, speedup));
        
        double drain4jLatency = extractLatency(drain4jResult);
        double drain3Latency = drain3Result.get("avg_time_per_line_us").asDouble();
        
        report.append(String.format("| 平均延遲 (μs/line) | %.2f | %.2f | %.2fx |\n",
            drain4jLatency, drain3Latency, drain3Latency / drain4jLatency));
        
        double drain3Memory = drain3Result.get("memory_mb").asDouble();
        report.append(String.format("| 記憶體使用 (MB) | - | %.2f | - |\n", drain3Memory));
        
        report.append("\n");
        
        // 叢集比較
        report.append("## 叢集比較\n\n");
        report.append("| 指標 | Drain4J | Drain3 |\n");
        report.append("|------|---------|--------|\n");
        
        int drain3Clusters = drain3Result.get("cluster_count").asInt();
        report.append(String.format("| 叢集數量 | - | %d |\n", drain3Clusters));
        
        report.append("\n");
        
        // 結論
        report.append("## 結論\n\n");
        if (speedup > 1.0) {
            report.append(String.format("Drain4J 的吞吐量比 Drain3 快 **%.1fx**。\n", speedup));
        } else {
            report.append(String.format("Drain3 的吞吐量比 Drain4J 快 **%.1fx**。\n", 1/speedup));
        }
        
        Files.writeString(outputPath, report.toString());
        System.out.println("Report generated: " + outputPath);
    }
    
    private double extractThroughput(JsonNode jmhResult) {
        // JMH 結果格式解析
        if (jmhResult.isArray() && jmhResult.size() > 0) {
            return jmhResult.get(0).path("primaryMetric").path("score").asDouble();
        }
        return 0;
    }
    
    private double extractLatency(JsonNode jmhResult) {
        double throughput = extractThroughput(jmhResult);
        return throughput > 0 ? 1_000_000.0 / throughput : 0;
    }
    
    public static void main(String[] args) throws IOException {
        if (args.length < 3) {
            System.err.println("Usage: BenchmarkReportGenerator <drain4j-result.json> <drain3-result.json> <output.md>");
            System.exit(1);
        }
        
        new BenchmarkReportGenerator().generateReport(
            Paths.get(args[0]),
            Paths.get(args[1]),
            Paths.get(args[2])
        );
    }
}
```

---

## 6.6 執行腳本

### run_benchmark.sh

```bash
#!/bin/bash
#
# Drain4J vs Drain3 效能比較腳本
#

set -e

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PROJECT_ROOT="$(dirname "$SCRIPT_DIR")"
BENCHMARK_DIR="$PROJECT_ROOT/benchmark-data"
RESULT_DIR="$PROJECT_ROOT/benchmark-results"

# 建立結果目錄
mkdir -p "$RESULT_DIR"

# 參數
DATASET="${1:-synthetic}"
LOG_COUNT="${2:-100000}"
LOG_FILE="$BENCHMARK_DIR/$DATASET/$DATASET.log"

echo "=== Drain4J vs Drain3 Benchmark ==="
echo "Dataset: $DATASET"
echo "Log count: $LOG_COUNT"
echo ""

# 1. 執行 Drain3 基準測試
echo ">>> Running Drain3 benchmark..."
python3 "$PROJECT_ROOT/benchmark/benchmark_drain3.py" \
    --input "$LOG_FILE" \
    --max-lines "$LOG_COUNT" \
    --dataset "$DATASET" \
    --output "$RESULT_DIR/drain3-result.json"

# 2. 執行 Drain4J 基準測試
echo ""
echo ">>> Running Drain4J benchmark..."
cd "$PROJECT_ROOT"
mvn -q exec:java \
    -Dexec.mainClass="com.cht.drain4j.bench.Drain4JVsDrain3Benchmark" \
    -Dexec.args="" \
    -Dbenchmark.dataDir="$BENCHMARK_DIR" \
    -Dbenchmark.logCount="$LOG_COUNT" \
    -Dbenchmark.dataset="$DATASET"

# 3. 產生比較報告
echo ""
echo ">>> Generating comparison report..."
mvn -q exec:java \
    -Dexec.mainClass="com.cht.drain4j.bench.BenchmarkReportGenerator" \
    -Dexec.args="target/drain4j-benchmark-result.json $RESULT_DIR/drain3-result.json $RESULT_DIR/comparison-report.md"

echo ""
echo "=== Benchmark Complete ==="
echo "Results: $RESULT_DIR/comparison-report.md"
```

---

## 驗收標準

- [ ] 可執行 Drain3 Python 效能測試
- [ ] 可執行 Drain4J JMH 效能測試
- [ ] 測試使用相同的參數設定 (maxDepth=4, simTh=0.4, maxChildren=100)
- [ ] 支援標準資料集 (LogHub) 與合成資料
- [ ] 正確性驗證：叢集數量差異 < 5%
- [ ] 產生完整的比較報告
- [ ] 效能目標：Drain4J 吞吐量至少為 Drain3 的 5x

---

## 預期效能目標

| 指標 | Drain3 (Python) | Drain4J (Java) | 預期改善 |
|------|-----------------|----------------|----------|
| 吞吐量 | ~50,000 lines/sec | >250,000 lines/sec | >5x |
| 延遲 | ~20 μs/line | <4 μs/line | >5x |
| 記憶體 | 基準 | 相當或更低 | - |

> 注意：實際數值取決於硬體、資料集特性和設定參數。
