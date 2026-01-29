package com.cht.drain4j.bench;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * DrainEngine 效能基準測試。
 * <p>
 * 使用 JMH (Java Microbenchmark Harness) 測試 DrainEngine 的解析效能，
 * 包含單行解析和批次解析測試，並支援不同數量的遮罩規則。
 * </p>
 *
 * <h2>執行方式</h2>
 * <pre>{@code
 * // 透過 main 方法執行
 * java -cp ... com.cht.drain4j.bench.DrainBenchmark
 *
 * // 或透過 Maven 執行
 * mvn test -Dtest=DrainBenchmark
 * }</pre>
 *
 * @see DrainEngine
 * @see org.openjdk.jmh.annotations.Benchmark
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@State(Scope.Benchmark)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
public class DrainBenchmark {

    /**
     * 遮罩規則數量參數。
     * <p>
     * 測試不同規則數量對效能的影響：10、50、100。
     * </p>
     */
    @Param({"10", "50", "100"})
    private int maskRuleCount;

    /**
     * DrainEngine 實例，在每次迭代前初始化。
     */
    private DrainEngine engine;

    /**
     * 測試用的日誌訊息列表。
     */
    private List<String> testLogMessages;

    /**
     * 單行測試用的日誌訊息。
     */
    private String singleLogMessage;

    /**
     * 批次測試的日誌數量。
     */
    private static final int BATCH_SIZE = 100;

    /**
     * 設定測試環境。
     * <p>
     * 在每次 trial 開始前執行，初始化 DrainEngine 和測試資料。
     * </p>
     */
    @Setup(Level.Trial)
    public void setup() {
        // 建立遮罩規則
        List<MaskRule> rules = createMaskRules(maskRuleCount);

        // 建立 MaskConfig
        MaskConfig maskConfig = MaskConfig.builder()
                .version("1.0")
                .rules(rules)
                .build();

        // 建立 Masker
        Masker masker = new LogMasker(maskConfig);

        // 建立 DrainConfig
        DrainConfig drainConfig = DrainConfig.builder()
                .maxDepth(4)
                .maxChildren(100)
                .similarityThreshold(0.4)
                .maxClusters(1000)
                .build();

        // 建立 DrainEngine
        engine = new DrainEngine(drainConfig, masker);

        // 準備測試資料
        testLogMessages = createTestLogMessages();
        singleLogMessage = testLogMessages.get(0);
    }

    /**
     * 每次迭代前重置 engine 狀態。
     */
    @Setup(Level.Iteration)
    public void resetEngine() {
        engine.reset();
    }

    /**
     * 單行日誌解析效能測試。
     * <p>
     * 測試解析單行日誌的吞吐量（每秒可處理的日誌數量）。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void parseSingleLog(Blackhole blackhole) {
        blackhole.consume(engine.parse(singleLogMessage));
    }

    /**
     * 批次日誌解析效能測試（100 行）。
     * <p>
     * 測試解析 100 行日誌的吞吐量，模擬實際批次處理場景。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void parseBatch100(Blackhole blackhole) {
        for (String logMessage : testLogMessages) {
            blackhole.consume(engine.parse(logMessage));
        }
    }

    /**
     * 建立指定數量的遮罩規則。
     * <p>
     * 包含常見的遮罩模式：IP 位址、電子郵件、數字、UUID 等，
     * 並根據需要複製規則以達到指定數量。
     * </p>
     *
     * @param count 規則數量
     * @return 遮罩規則列表
     */
    private List<MaskRule> createMaskRules(int count) {
        List<MaskRule> baseRules = List.of(
                // IP 位址
                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                // 電子郵件
                new MaskRule("EMAIL", "[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                // 數字序列（6 位以上）
                new MaskRule("NUM", "\\b\\d{6,}\\b"),
                // UUID
                new MaskRule("UUID", "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"),
                // 十六進位值
                new MaskRule("HEX", "0x[0-9a-fA-F]+"),
                // 日期格式 (yyyy-MM-dd)
                new MaskRule("DATE", "\\d{4}-\\d{2}-\\d{2}"),
                // 時間格式 (HH:mm:ss)
                new MaskRule("TIME", "\\d{2}:\\d{2}:\\d{2}"),
                // 路徑
                new MaskRule("PATH", "/[\\w./\\-]+"),
                // URL
                new MaskRule("URL", "https?://[\\w./\\-?=&]+"),
                // MAC 位址
                new MaskRule("MAC", "([0-9a-fA-F]{2}:){5}[0-9a-fA-F]{2}")
        );

        List<MaskRule> rules = new ArrayList<>();
        int baseSize = baseRules.size();

        for (int i = 0; i < count; i++) {
            MaskRule baseRule = baseRules.get(i % baseSize);
            if (i < baseSize) {
                rules.add(baseRule);
            } else {
                // 為避免重複名稱，加上編號
                rules.add(new MaskRule(
                        baseRule.maskWith() + "_" + (i / baseSize),
                        baseRule.regexPattern()
                ));
            }
        }

        return rules;
    }

    /**
     * 建立測試用的日誌訊息列表。
     * <p>
     * 包含各種常見日誌格式，以模擬真實場景。
     * </p>
     *
     * @return 測試日誌訊息列表（BATCH_SIZE 筆）
     */
    private List<String> createTestLogMessages() {
        List<String> baseMessages = List.of(
                "2024-01-15 10:23:45 INFO User john@example.com logged in from 192.168.1.100",
                "2024-01-15 10:23:46 DEBUG Processing request 123456789 for user admin",
                "2024-01-15 10:23:47 WARN Connection timeout from 10.0.0.50 after 30000ms",
                "2024-01-15 10:23:48 ERROR Failed to connect to database at 192.168.1.200:5432",
                "2024-01-15 10:23:49 INFO Order 987654321 completed for customer alice@company.org",
                "2024-01-15 10:23:50 DEBUG Cache hit ratio: 0.85 for key cache-001",
                "2024-01-15 10:23:51 INFO Session 550e8400-e29b-41d4-a716-446655440000 created",
                "2024-01-15 10:23:52 WARN Memory usage at 85% threshold exceeded",
                "2024-01-15 10:23:53 ERROR Exception in thread main: NullPointerException at line 42",
                "2024-01-15 10:23:54 INFO API call to https://api.example.com/v1/users completed in 150ms",
                "2024-01-15 10:23:55 DEBUG SQL query executed in 25ms affecting 100 rows",
                "2024-01-15 10:23:56 INFO File /var/log/app/access.log rotated successfully",
                "2024-01-15 10:23:57 WARN Rate limit exceeded for IP 172.16.0.100",
                "2024-01-15 10:23:58 ERROR Authentication failed for user bob@domain.net",
                "2024-01-15 10:23:59 INFO Background job 12345 completed in 5000ms",
                "2024-01-15 10:24:00 DEBUG Received message from queue with ID 0x1a2b3c4d",
                "2024-01-15 10:24:01 INFO Server started on port 8080 with PID 54321",
                "2024-01-15 10:24:02 WARN Slow query detected: 2500ms for transaction 98765",
                "2024-01-15 10:24:03 ERROR Disk space low: only 10% remaining on /dev/sda1",
                "2024-01-15 10:24:04 INFO User session timeout after 1800 seconds of inactivity"
        );

        List<String> messages = new ArrayList<>(BATCH_SIZE);
        for (int i = 0; i < BATCH_SIZE; i++) {
            messages.add(baseMessages.get(i % baseMessages.size()));
        }
        return messages;
    }

    /**
     * 主方法，用於執行基準測試。
     * <p>
     * 可直接透過 IDE 或命令列執行此方法來啟動 JMH 測試。
     * </p>
     *
     * @param args 命令列參數（未使用）
     * @throws RunnerException 當 JMH 執行失敗時拋出
     */
    public static void main(String[] args) throws RunnerException {
        Options options = new OptionsBuilder()
                .include(DrainBenchmark.class.getSimpleName())
                .forks(1)
                .warmupIterations(3)
                .measurementIterations(5)
                .build();

        new Runner(options).run();
    }
}
