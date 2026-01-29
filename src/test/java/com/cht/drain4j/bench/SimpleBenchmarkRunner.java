package com.cht.drain4j.bench;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.model.ParseResult;

import java.io.*;
import java.nio.file.*;
import java.util.*;

/**
 * 簡單的 Drain4J 效能測試執行器
 * 用於與 Drain3 Python 進行公平比較
 */
public class SimpleBenchmarkRunner {

    public static void main(String[] args) throws Exception {
        // 預設參數
        String inputFile = "benchmark-results/synthetic_logs.txt";
        int maxLines = 100000;
        int warmupLines = 1000;
        String dataset = "synthetic";
        String outputFile = "benchmark-results/drain4j-result.json";

        // 解析命令列參數
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--input", "-i" -> inputFile = args[++i];
                case "--max-lines", "-n" -> maxLines = Integer.parseInt(args[++i]);
                case "--warmup", "-w" -> warmupLines = Integer.parseInt(args[++i]);
                case "--dataset", "-d" -> dataset = args[++i];
                case "--output", "-o" -> outputFile = args[++i];
            }
        }

        System.err.println("=".repeat(60));
        System.err.println(" Drain4J 效能基準測試");
        System.err.println("=".repeat(60));
        System.err.println();

        // 載入日誌
        System.err.printf("載入日誌檔案: %s%n", inputFile);
        List<String> logs = loadLogs(Paths.get(inputFile), maxLines);
        System.err.printf("已載入 %,d 行日誌%n", logs.size());

        // 建立 Drain4J 引擎 (與 Drain3 相同參數)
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

        // Warmup
        System.err.printf("執行 warmup (%d 行)...%n", warmupLines);
        DrainEngine warmupEngine = new DrainEngine(drainConfig, new LogMasker(maskConfig));
        int warmupCount = Math.min(warmupLines, logs.size());
        for (int i = 0; i < warmupCount; i++) {
            warmupEngine.parse(logs.get(i));
        }
        warmupEngine = null;
        System.gc();

        // 正式測試
        System.err.printf("開始基準測試 (%d 行)...%n", logs.size());
        DrainEngine engine = new DrainEngine(drainConfig, new LogMasker(maskConfig));

        long startTime = System.nanoTime();

        for (String log : logs) {
            engine.parse(log);
        }

        long endTime = System.nanoTime();

        // 計算結果
        double totalTimeMs = (endTime - startTime) / 1_000_000.0;
        double throughput = logs.size() / (totalTimeMs / 1000.0);
        double avgTimeUs = (totalTimeMs * 1000.0) / logs.size();
        int clusterCount = engine.getClusterCount();

        // 取得記憶體使用
        Runtime runtime = Runtime.getRuntime();
        runtime.gc();
        long usedMemory = runtime.totalMemory() - runtime.freeMemory();
        double memoryMb = usedMemory / (1024.0 * 1024.0);

        // 輸出 JSON 結果
        String jsonResult = String.format("""
            {
              "implementation": "Drain4J",
              "version": "1.0.0-SNAPSHOT",
              "dataset": "%s",
              "input_file": "%s",
              "total_lines": %d,
              "warmup_lines": %d,
              "total_time_ms": %.2f,
              "throughput_lines_per_sec": %.0f,
              "avg_time_per_line_us": %.2f,
              "cluster_count": %d,
              "memory_peak_mb": %.2f,
              "memory_current_mb": %.2f,
              "parameters": {
                "depth": 4,
                "sim_th": 0.4,
                "max_children": 100,
                "max_clusters": null
              },
              "timestamp": "%s"
            }
            """,
            dataset,
            Paths.get(inputFile).toAbsolutePath(),
            logs.size(),
            warmupLines,
            totalTimeMs,
            throughput,
            avgTimeUs,
            clusterCount,
            memoryMb,
            memoryMb,
            java.time.Instant.now().toString()
        );

        // 寫入結果檔案
        Files.writeString(Paths.get(outputFile), jsonResult);
        System.err.printf("結果已儲存至: %s%n", outputFile);

        // 輸出摘要
        System.err.println();
        System.err.println("=".repeat(50));
        System.err.println("  Drain4J 效能基準測試結果");
        System.err.println("=".repeat(50));
        System.err.printf("  版本:           %s%n", "1.0.0-SNAPSHOT");
        System.err.printf("  資料集:         %s%n", dataset);
        System.err.printf("  輸入檔案:       %s%n", Paths.get(inputFile).toAbsolutePath());
        System.err.println("-".repeat(50));
        System.err.printf("  總行數:         %,d%n", logs.size());
        System.err.printf("  Warmup 行數:    %,d%n", warmupLines);
        System.err.printf("  總時間:         %.2f ms%n", totalTimeMs);
        System.err.printf("  吞吐量:         %,.0f lines/sec%n", throughput);
        System.err.printf("  平均延遲:       %.2f μs/line%n", avgTimeUs);
        System.err.println("-".repeat(50));
        System.err.printf("  叢集數量:       %,d%n", clusterCount);
        System.err.println("-".repeat(50));
        System.err.printf("  記憶體使用:     %.2f MB%n", memoryMb);
        System.err.println("-".repeat(50));
        System.err.println("  參數設定:");
        System.err.println("    - depth:        4");
        System.err.println("    - sim_th:       0.4");
        System.err.println("    - max_children: 100");
        System.err.println("=".repeat(50));

        // 輸出 JSON 到 stdout
        System.out.println(jsonResult);
    }

    private static List<String> loadLogs(Path filePath, int maxLines) throws IOException {
        List<String> logs = new ArrayList<>();
        try (BufferedReader reader = Files.newBufferedReader(filePath)) {
            String line;
            int count = 0;
            while ((line = reader.readLine()) != null && (maxLines <= 0 || count < maxLines)) {
                if (!line.isBlank()) {
                    logs.add(line);
                    count++;
                }
            }
        }
        return logs;
    }
}
