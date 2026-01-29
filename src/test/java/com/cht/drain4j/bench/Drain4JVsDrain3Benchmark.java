package com.cht.drain4j.bench;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.ParseResult;
import org.openjdk.jmh.annotations.*;
import org.openjdk.jmh.infra.Blackhole;
import org.openjdk.jmh.profile.GCProfiler;
import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.RunnerException;
import org.openjdk.jmh.runner.options.Options;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Drain4J vs Drain3 效能比較基準測試。
 * <p>
 * 此 JMH 測試類別使用與 Drain3 (Python 版本) 相同的參數設定進行效能測試，
 * 以便進行跨語言的效能比較。支援不同資料集與規模的參數化測試。
 * </p>
 *
 * <h2>測試參數 (與 Drain3 相同)</h2>
 * <ul>
 *   <li>maxDepth = 4</li>
 *   <li>maxChildren = 100</li>
 *   <li>similarityThreshold = 0.4</li>
 * </ul>
 *
 * <h2>支援的資料集</h2>
 * <ul>
 *   <li>synthetic - 合成日誌資料 (50 個模板)</li>
 *   <li>apache - Apache Web Server 日誌</li>
 *   <li>hdfs - HDFS 分散式檔案系統日誌</li>
 * </ul>
 *
 * <h2>測試規模</h2>
 * <ul>
 *   <li>10,000 行</li>
 *   <li>100,000 行</li>
 *   <li>1,000,000 行</li>
 * </ul>
 *
 * <h2>執行方式</h2>
 * <pre>{@code
 * // 透過 main 方法執行
 * java -cp ... com.cht.drain4j.bench.Drain4JVsDrain3Benchmark
 *
 * // 或透過 Maven 執行
 * mvn test-compile exec:exec -Pbenchmark -Dbenchmark.class=Drain4JVsDrain3Benchmark
 * }</pre>
 *
 * <h2>輸出</h2>
 * <p>
 * 測試結果會以 JSON 格式輸出至 target/drain4j-benchmark-result.json
 * </p>
 *
 * @see DrainEngine
 * @see BenchmarkDataLoader
 */
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@State(Scope.Benchmark)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@Fork(1)
public class Drain4JVsDrain3Benchmark {

    // ========== Drain3 相同參數設定 ==========

    /**
     * Drain3 預設樹深度。
     */
    private static final int DRAIN3_MAX_DEPTH = 4;

    /**
     * Drain3 預設最大子節點數。
     */
    private static final int DRAIN3_MAX_CHILDREN = 100;

    /**
     * Drain3 預設相似度閾值。
     */
    private static final double DRAIN3_SIMILARITY_THRESHOLD = 0.4;

    // ========== JMH 參數 ==========

    /**
     * 測試行數參數。
     * <p>
     * 支援三種規模：10K、100K、1M 行。
     * </p>
     */
    @Param({"10000", "100000", "1000000"})
    private int lineCount;

    /**
     * 資料集類型參數。
     * <p>
     * 支援三種資料集：
     * <ul>
     *   <li>synthetic - 合成資料，總是可用</li>
     *   <li>apache - Apache 日誌，需要下載</li>
     *   <li>hdfs - HDFS 日誌，需要下載</li>
     * </ul>
     * </p>
     */
    @Param({"synthetic", "apache", "hdfs"})
    private String dataset;

    // ========== 測試狀態 ==========

    /**
     * DrainEngine 實例，使用 Drain3 相同參數設定。
     */
    private DrainEngine engine;

    /**
     * 測試用的日誌行列表。
     */
    private List<String> logLines;

    /**
     * 批次解析的大小 (1000 行)。
     */
    private static final int BATCH_SIZE = 1000;

    /**
     * 當前測試行的索引 (用於單行解析)。
     */
    private int currentLineIndex;

    /**
     * 合成資料的模板數量。
     */
    private static final int SYNTHETIC_TEMPLATE_COUNT = 50;

    // ========== 記憶體測量相關 ==========

    /**
     * 記憶體 MXBean，用於取得記憶體使用資訊。
     */
    private MemoryMXBean memoryMXBean;

    /**
     * 峰值 heap 記憶體使用量 (bytes)。
     */
    private AtomicLong peakHeapMemory;

    /**
     * 峰值 non-heap 記憶體使用量 (bytes)。
     */
    private AtomicLong peakNonHeapMemory;

    /**
     * 初始 heap 記憶體使用量 (bytes)。
     */
    private long initialHeapMemory;

    /**
     * 初始 non-heap 記憶體使用量 (bytes)。
     */
    private long initialNonHeapMemory;

    // ========== Setup 方法 ==========

    /**
     * 在每個 Trial 開始前設定測試環境。
     * <p>
     * 初始化 DrainEngine、載入測試資料，並設定記憶體監控。
     * </p>
     */
    @Setup(Level.Trial)
    public void setupTrial() {
        // 初始化記憶體監控
        memoryMXBean = ManagementFactory.getMemoryMXBean();
        peakHeapMemory = new AtomicLong(0);
        peakNonHeapMemory = new AtomicLong(0);

        // 執行 GC 以取得更準確的初始記憶體基準
        System.gc();
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // 記錄初始記憶體狀態
        initialHeapMemory = memoryMXBean.getHeapMemoryUsage().getUsed();
        initialNonHeapMemory = memoryMXBean.getNonHeapMemoryUsage().getUsed();

        // 建立與 Drain3 相同參數的 DrainConfig
        DrainConfig drainConfig = DrainConfig.builder()
                .maxDepth(DRAIN3_MAX_DEPTH)
                .maxChildren(DRAIN3_MAX_CHILDREN)
                .similarityThreshold(DRAIN3_SIMILARITY_THRESHOLD)
                .maxClusters(0) // 無限制
                .parameterizeDirect(true)
                .build();

        // 建立基本的 Masker (類似 Drain3 的預設 masking)
        Masker masker = createDrain3StyleMasker();

        // 建立 DrainEngine
        engine = new DrainEngine(drainConfig, masker);

        // 載入測試資料
        logLines = loadDataset(dataset, lineCount);

        System.out.printf("[Setup] Dataset: %s, Lines: %d, Actual loaded: %d%n",
                dataset, lineCount, logLines.size());

        // 輸出初始記憶體資訊
        printMemoryInfo("Initial");
    }

    /**
     * 在每個 Iteration 開始前重置引擎狀態並記錄記憶體。
     */
    @Setup(Level.Iteration)
    public void setupIteration() {
        engine.reset();
        currentLineIndex = 0;

        // 更新峰值記憶體記錄
        updatePeakMemory();
    }

    /**
     * 在每個 Iteration 結束後記錄記憶體使用量。
     */
    @TearDown(Level.Iteration)
    public void tearDownIteration() {
        // 更新峰值記憶體
        updatePeakMemory();

        // 輸出當前記憶體狀態
        printMemoryInfo("After Iteration");
    }

    /**
     * 在 Trial 結束後輸出完整的記憶體報告。
     */
    @TearDown(Level.Trial)
    public void tearDownTrial() {
        // 最後一次更新峰值
        updatePeakMemory();

        // 輸出完整記憶體報告
        printMemoryReport();
    }

    /**
     * 在每個 Invocation 前更新行索引。
     */
    @Setup(Level.Invocation)
    public void setupInvocation() {
        // 循環使用日誌行
        currentLineIndex = (currentLineIndex + 1) % logLines.size();
    }

    // ========== Benchmark 方法 ==========

    /**
     * 單行循序解析效能測試。
     * <p>
     * 測試逐行解析日誌的吞吐量（每秒可處理的日誌行數）。
     * 此測試模擬線上即時日誌解析的場景。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void parseSequential(Blackhole blackhole) {
        String line = logLines.get(currentLineIndex);
        ParseResult result = engine.parse(line);
        blackhole.consume(result);
    }

    /**
     * 批次解析效能測試（1000 行）。
     * <p>
     * 測試批次解析 1000 行日誌的吞吐量。
     * 此測試模擬批次處理日誌檔案的場景。
     * </p>
     *
     * @param blackhole 防止 JIT 優化掉結果
     */
    @Benchmark
    public void parseBatch1000(Blackhole blackhole) {
        int startIndex = currentLineIndex;
        int size = logLines.size();

        for (int i = 0; i < BATCH_SIZE; i++) {
            int index = (startIndex + i) % size;
            String line = logLines.get(index);
            ParseResult result = engine.parse(line);
            blackhole.consume(result);
        }
    }

    // ========== 輔助方法 ==========

    /**
     * 建立類似 Drain3 風格的 Masker。
     * <p>
     * Drain3 預設的 masking 規則包含：
     * <ul>
     *   <li>IP 位址</li>
     *   <li>數字序列</li>
     *   <li>十六進位數值</li>
     * </ul>
     * </p>
     *
     * @return Drain3 風格的 Masker
     */
    private Masker createDrain3StyleMasker() {
        List<MaskRule> rules = List.of(
                // IP 位址 (IPv4)
                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                // 十六進位數值 (0x...)
                new MaskRule("HEX", "0x[0-9a-fA-F]+"),
                // 純數字序列 (3 位以上)
                new MaskRule("NUM", "(?<!\\S)\\d{3,}(?!\\S)")
        );

        MaskConfig maskConfig = MaskConfig.builder()
                .version("1.0")
                .rules(rules)
                .prefix("<")
                .suffix(">")
                .build();

        return new LogMasker(maskConfig);
    }

    /**
     * 載入指定的資料集。
     * <p>
     * 若實際資料集不可用，會使用合成資料替代。
     * </p>
     *
     * @param datasetName 資料集名稱
     * @param maxLines    最大行數
     * @return 日誌行列表
     */
    private List<String> loadDataset(String datasetName, int maxLines) {
        try {
            switch (datasetName.toLowerCase()) {
                case "synthetic":
                    return BenchmarkDataLoader.generateSyntheticLogs(
                            SYNTHETIC_TEMPLATE_COUNT, maxLines);

                case "apache":
                    if (BenchmarkDataLoader.isDatasetAvailable(
                            BenchmarkDataLoader.Dataset.APACHE)) {
                        return BenchmarkDataLoader.loadDataset(
                                BenchmarkDataLoader.Dataset.APACHE, maxLines);
                    } else {
                        System.err.println("[WARN] Apache dataset not available, " +
                                "using synthetic data instead");
                        return generateFallbackLogs(maxLines, "apache");
                    }

                case "hdfs":
                    if (BenchmarkDataLoader.isDatasetAvailable(
                            BenchmarkDataLoader.Dataset.HDFS)) {
                        return BenchmarkDataLoader.loadDataset(
                                BenchmarkDataLoader.Dataset.HDFS, maxLines);
                    } else {
                        System.err.println("[WARN] HDFS dataset not available, " +
                                "using synthetic data instead");
                        return generateFallbackLogs(maxLines, "hdfs");
                    }

                default:
                    System.err.println("[WARN] Unknown dataset: " + datasetName +
                            ", using synthetic data");
                    return BenchmarkDataLoader.generateSyntheticLogs(
                            SYNTHETIC_TEMPLATE_COUNT, maxLines);
            }
        } catch (Exception e) {
            System.err.println("[ERROR] Failed to load dataset: " + e.getMessage());
            return BenchmarkDataLoader.generateSyntheticLogs(
                    SYNTHETIC_TEMPLATE_COUNT, maxLines);
        }
    }

    /**
     * 產生替代用的日誌資料（當實際資料集不可用時）。
     * <p>
     * 根據資料集類型產生相似風格的合成日誌。
     * </p>
     *
     * @param count       日誌行數
     * @param datasetType 資料集類型
     * @return 合成日誌行列表
     */
    private List<String> generateFallbackLogs(int count, String datasetType) {
        List<String> templates;

        switch (datasetType.toLowerCase()) {
            case "apache":
                templates = getApacheStyleTemplates();
                break;
            case "hdfs":
                templates = getHdfsStyleTemplates();
                break;
            default:
                return BenchmarkDataLoader.generateSyntheticLogs(
                        SYNTHETIC_TEMPLATE_COUNT, count);
        }

        // 使用模板產生日誌
        List<String> logs = new ArrayList<>(count);
        java.util.Random random = new java.util.Random(42L);

        for (int i = 0; i < count; i++) {
            String template = templates.get(random.nextInt(templates.size()));
            logs.add(fillTemplate(template, random));
        }

        return logs;
    }

    /**
     * 取得 Apache 風格的日誌模板。
     *
     * @return Apache 日誌模板列表
     */
    private List<String> getApacheStyleTemplates() {
        return List.of(
                "{IP} - - [{DATE}:{TIME} {TZ}] \"GET {PATH} HTTP/1.1\" 200 {SIZE}",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"POST {PATH} HTTP/1.1\" 200 {SIZE}",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"GET {PATH} HTTP/1.1\" 404 {SIZE}",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"GET {PATH} HTTP/1.1\" 500 {SIZE}",
                "{IP} - {USER} [{DATE}:{TIME} {TZ}] \"GET {PATH} HTTP/1.1\" 200 {SIZE}",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"HEAD {PATH} HTTP/1.1\" 200 {SIZE}",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"OPTIONS {PATH} HTTP/1.1\" 200 {SIZE}",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"PUT {PATH} HTTP/1.1\" 201 {SIZE}",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"DELETE {PATH} HTTP/1.1\" 204 0",
                "{IP} - - [{DATE}:{TIME} {TZ}] \"GET {PATH} HTTP/1.1\" 301 {SIZE}"
        );
    }

    /**
     * 取得 HDFS 風格的日誌模板。
     *
     * @return HDFS 日誌模板列表
     */
    private List<String> getHdfsStyleTemplates() {
        return List.of(
                "{DATE} {TIME} INFO dfs.DataNode$DataXceiver: Receiving block blk_{BLKID} src: /{IP}:{PORT} dest: /{IP}:{PORT}",
                "{DATE} {TIME} INFO dfs.DataNode$DataXceiver: Received block blk_{BLKID} src: /{IP}:{PORT} dest: /{IP}:{PORT} of size {SIZE}",
                "{DATE} {TIME} INFO dfs.FSNamesystem: BLOCK* NameSystem.addStoredBlock: blockMap updated: {IP}:{PORT} is added to blk_{BLKID} size {SIZE}",
                "{DATE} {TIME} INFO dfs.FSNamesystem: BLOCK* NameSystem.allocateBlock: /user/{USER}/file{NUM}. blk_{BLKID}",
                "{DATE} {TIME} INFO dfs.DataNode$PacketResponder: PacketResponder {NUM} for block blk_{BLKID} terminating",
                "{DATE} {TIME} INFO dfs.DataNode$DataXceiver: writeBlock blk_{BLKID} received exception java.io.IOException: Connection reset by peer",
                "{DATE} {TIME} WARN dfs.FSNamesystem: BLOCK* NameSystem.addStoredBlock: Redundant addStoredBlock request received for blk_{BLKID} on {IP}:{PORT} size {SIZE}",
                "{DATE} {TIME} INFO dfs.FSNamesystem: BLOCK* ask {IP}:{PORT} to replicate blk_{BLKID} to datanode(s) {IP}:{PORT}",
                "{DATE} {TIME} INFO dfs.DataNode$DataXceiver: Receiving block blk_{BLKID} src: /{IP}:{PORT} dest: /{IP}:{PORT}",
                "{DATE} {TIME} INFO dfs.FSNamesystem: BLOCK* NameSystem.delete: blk_{BLKID} is added to invalidSet of {IP}:{PORT}"
        );
    }

    /**
     * 填充模板中的佔位符。
     *
     * @param template 模板字串
     * @param random   隨機數產生器
     * @return 填充後的日誌字串
     */
    private String fillTemplate(String template, java.util.Random random) {
        return template
                .replace("{IP}", String.format("%d.%d.%d.%d",
                        random.nextInt(256), random.nextInt(256),
                        random.nextInt(256), random.nextInt(256)))
                .replace("{DATE}", String.format("%04d-%02d-%02d",
                        2024, random.nextInt(12) + 1, random.nextInt(28) + 1))
                .replace("{TIME}", String.format("%02d:%02d:%02d",
                        random.nextInt(24), random.nextInt(60), random.nextInt(60)))
                .replace("{TZ}", "+0800")
                .replace("{PATH}", "/api/v1/" + PATHS[random.nextInt(PATHS.length)])
                .replace("{SIZE}", String.valueOf(random.nextInt(100000)))
                .replace("{USER}", "user" + random.nextInt(1000))
                .replace("{PORT}", String.valueOf(50000 + random.nextInt(10000)))
                .replace("{BLKID}", String.valueOf(Math.abs(random.nextLong())))
                .replace("{NUM}", String.valueOf(random.nextInt(10000)));
    }

    /**
     * 常用的 API 路徑。
     */
    private static final String[] PATHS = {
            "users", "orders", "products", "auth", "health",
            "metrics", "config", "logs", "status", "data"
    };

    // ========== 記憶體測量輔助方法 ==========

    /**
     * 更新峰值記憶體記錄。
     * <p>
     * 使用 CAS 操作確保線程安全地更新峰值。
     * </p>
     */
    private void updatePeakMemory() {
        if (memoryMXBean == null) {
            return;
        }

        long currentHeap = memoryMXBean.getHeapMemoryUsage().getUsed();
        long currentNonHeap = memoryMXBean.getNonHeapMemoryUsage().getUsed();

        // CAS 更新峰值 heap 記憶體
        long prevPeakHeap;
        do {
            prevPeakHeap = peakHeapMemory.get();
            if (currentHeap <= prevPeakHeap) {
                break;
            }
        } while (!peakHeapMemory.compareAndSet(prevPeakHeap, currentHeap));

        // CAS 更新峰值 non-heap 記憶體
        long prevPeakNonHeap;
        do {
            prevPeakNonHeap = peakNonHeapMemory.get();
            if (currentNonHeap <= prevPeakNonHeap) {
                break;
            }
        } while (!peakNonHeapMemory.compareAndSet(prevPeakNonHeap, currentNonHeap));
    }

    /**
     * 輸出記憶體資訊。
     *
     * @param phase 測試階段名稱
     */
    private void printMemoryInfo(String phase) {
        if (memoryMXBean == null) {
            return;
        }

        MemoryUsage heapUsage = memoryMXBean.getHeapMemoryUsage();
        MemoryUsage nonHeapUsage = memoryMXBean.getNonHeapMemoryUsage();

        System.out.printf("[Memory - %s] Heap: %s (used) / %s (committed) / %s (max)%n",
                phase,
                formatBytes(heapUsage.getUsed()),
                formatBytes(heapUsage.getCommitted()),
                formatBytes(heapUsage.getMax()));

        System.out.printf("[Memory - %s] Non-Heap: %s (used) / %s (committed)%n",
                phase,
                formatBytes(nonHeapUsage.getUsed()),
                formatBytes(nonHeapUsage.getCommitted()));
    }

    /**
     * 輸出完整的記憶體報告。
     */
    private void printMemoryReport() {
        if (memoryMXBean == null) {
            return;
        }

        MemoryUsage heapUsage = memoryMXBean.getHeapMemoryUsage();
        MemoryUsage nonHeapUsage = memoryMXBean.getNonHeapMemoryUsage();

        System.out.println();
        System.out.println("=" .repeat(60));
        System.out.printf("Memory Report - Dataset: %s, Lines: %d%n", dataset, lineCount);
        System.out.println("=" .repeat(60));

        // Heap 記憶體
        System.out.println("Heap Memory:");
        System.out.printf("  Initial Used:     %s%n", formatBytes(initialHeapMemory));
        System.out.printf("  Final Used:       %s%n", formatBytes(heapUsage.getUsed()));
        System.out.printf("  Peak Used:        %s%n", formatBytes(peakHeapMemory.get()));
        System.out.printf("  Committed:        %s%n", formatBytes(heapUsage.getCommitted()));
        System.out.printf("  Max:              %s%n", formatBytes(heapUsage.getMax()));
        System.out.printf("  Delta (Final-Init): %s%n",
                formatBytes(heapUsage.getUsed() - initialHeapMemory));

        // Non-Heap 記憶體
        System.out.println();
        System.out.println("Non-Heap Memory:");
        System.out.printf("  Initial Used:     %s%n", formatBytes(initialNonHeapMemory));
        System.out.printf("  Final Used:       %s%n", formatBytes(nonHeapUsage.getUsed()));
        System.out.printf("  Peak Used:        %s%n", formatBytes(peakNonHeapMemory.get()));
        System.out.printf("  Committed:        %s%n", formatBytes(nonHeapUsage.getCommitted()));
        System.out.printf("  Delta (Final-Init): %s%n",
                formatBytes(nonHeapUsage.getUsed() - initialNonHeapMemory));

        // 記憶體池詳細資訊
        System.out.println();
        System.out.println("Memory Pool Details:");
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            MemoryUsage usage = pool.getUsage();
            MemoryUsage peakUsage = pool.getPeakUsage();
            if (usage != null && peakUsage != null) {
                System.out.printf("  %s: %s (used) / %s (peak)%n",
                        pool.getName(),
                        formatBytes(usage.getUsed()),
                        formatBytes(peakUsage.getUsed()));
            }
        }

        System.out.println("=" .repeat(60));
        System.out.println();
    }

    /**
     * 取得當前記憶體快照。
     * <p>
     * 提供程式化方式取得記憶體指標，可用於與 Drain3 比較。
     * </p>
     *
     * @return 記憶體快照物件
     */
    public MemorySnapshot getMemorySnapshot() {
        if (memoryMXBean == null) {
            memoryMXBean = ManagementFactory.getMemoryMXBean();
        }

        MemoryUsage heapUsage = memoryMXBean.getHeapMemoryUsage();
        MemoryUsage nonHeapUsage = memoryMXBean.getNonHeapMemoryUsage();

        return new MemorySnapshot(
                heapUsage.getUsed(),
                heapUsage.getCommitted(),
                heapUsage.getMax(),
                nonHeapUsage.getUsed(),
                nonHeapUsage.getCommitted(),
                peakHeapMemory != null ? peakHeapMemory.get() : heapUsage.getUsed(),
                peakNonHeapMemory != null ? peakNonHeapMemory.get() : nonHeapUsage.getUsed()
        );
    }

    /**
     * 格式化 bytes 為人類可讀格式。
     *
     * @param bytes 位元組數
     * @return 格式化後的字串
     */
    private static String formatBytes(long bytes) {
        if (bytes < 0) {
            return "N/A";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.2f KB", bytes / 1024.0);
        }
        if (bytes < 1024 * 1024 * 1024) {
            return String.format("%.2f MB", bytes / (1024.0 * 1024));
        }
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    /**
     * 記憶體快照資料類別。
     * <p>
     * 用於記錄某一時刻的記憶體使用狀態，方便與 Drain3 進行比較。
     * </p>
     */
    public static class MemorySnapshot {
        private final long heapUsed;
        private final long heapCommitted;
        private final long heapMax;
        private final long nonHeapUsed;
        private final long nonHeapCommitted;
        private final long peakHeapUsed;
        private final long peakNonHeapUsed;

        /**
         * 建立記憶體快照。
         *
         * @param heapUsed         heap 使用量
         * @param heapCommitted    heap 已提交量
         * @param heapMax          heap 最大值
         * @param nonHeapUsed      non-heap 使用量
         * @param nonHeapCommitted non-heap 已提交量
         * @param peakHeapUsed     峰值 heap 使用量
         * @param peakNonHeapUsed  峰值 non-heap 使用量
         */
        public MemorySnapshot(long heapUsed, long heapCommitted, long heapMax,
                              long nonHeapUsed, long nonHeapCommitted,
                              long peakHeapUsed, long peakNonHeapUsed) {
            this.heapUsed = heapUsed;
            this.heapCommitted = heapCommitted;
            this.heapMax = heapMax;
            this.nonHeapUsed = nonHeapUsed;
            this.nonHeapCommitted = nonHeapCommitted;
            this.peakHeapUsed = peakHeapUsed;
            this.peakNonHeapUsed = peakNonHeapUsed;
        }

        public long getHeapUsed() { return heapUsed; }
        public long getHeapCommitted() { return heapCommitted; }
        public long getHeapMax() { return heapMax; }
        public long getNonHeapUsed() { return nonHeapUsed; }
        public long getNonHeapCommitted() { return nonHeapCommitted; }
        public long getPeakHeapUsed() { return peakHeapUsed; }
        public long getPeakNonHeapUsed() { return peakNonHeapUsed; }
        public long getTotalUsed() { return heapUsed + nonHeapUsed; }
        public long getTotalPeakUsed() { return peakHeapUsed + peakNonHeapUsed; }

        /**
         * 取得人類可讀的記憶體使用摘要。
         *
         * @return 記憶體使用摘要字串
         */
        public String getSummary() {
            return String.format(
                    "Heap: %s (peak: %s), Non-Heap: %s (peak: %s), Total: %s (peak: %s)",
                    formatBytes(heapUsed), formatBytes(peakHeapUsed),
                    formatBytes(nonHeapUsed), formatBytes(peakNonHeapUsed),
                    formatBytes(getTotalUsed()), formatBytes(getTotalPeakUsed())
            );
        }

        @Override
        public String toString() {
            return "MemorySnapshot{" +
                    "heapUsed=" + formatBytes(heapUsed) +
                    ", heapCommitted=" + formatBytes(heapCommitted) +
                    ", heapMax=" + formatBytes(heapMax) +
                    ", nonHeapUsed=" + formatBytes(nonHeapUsed) +
                    ", nonHeapCommitted=" + formatBytes(nonHeapCommitted) +
                    ", peakHeapUsed=" + formatBytes(peakHeapUsed) +
                    ", peakNonHeapUsed=" + formatBytes(peakNonHeapUsed) +
                    '}';
        }
    }

    // ========== Main 方法 ==========

    /**
     * 主方法，用於執行基準測試。
     * <p>
     * 執行所有 benchmark 方法並將結果輸出為 JSON 格式。
     * 包含 GC profiler 以獲得詳細的記憶體分配和 GC 指標。
     * </p>
     *
     * @param args 命令列參數（未使用）
     * @throws RunnerException 當 JMH 執行失敗時拋出
     */
    public static void main(String[] args) throws RunnerException {
        String resultFile = "target/drain4j-benchmark-result.json";

        // 輸出 JVM 記憶體設定
        printJvmMemorySettings();

        Options options = new OptionsBuilder()
                .include(Drain4JVsDrain3Benchmark.class.getSimpleName())
                // JMH 設定: warmup=3 iterations, measurement=5 iterations
                .warmupIterations(3)
                .measurementIterations(5)
                .forks(1)
                // 加入 GC Profiler 以測量記憶體分配和 GC 行為
                .addProfiler(GCProfiler.class)
                // 輸出 JSON 格式結果
                .resultFormat(ResultFormatType.JSON)
                .result(resultFile)
                .build();

        System.out.println("=".repeat(60));
        System.out.println("Drain4J vs Drain3 Benchmark (with Memory Profiling)");
        System.out.println("=".repeat(60));
        System.out.println("Parameters (same as Drain3):");
        System.out.printf("  - maxDepth: %d%n", DRAIN3_MAX_DEPTH);
        System.out.printf("  - maxChildren: %d%n", DRAIN3_MAX_CHILDREN);
        System.out.printf("  - similarityThreshold: %.2f%n", DRAIN3_SIMILARITY_THRESHOLD);
        System.out.println("-".repeat(60));
        System.out.println("Memory Profiling Enabled:");
        System.out.println("  - GC Profiler: allocation rate, GC count, GC time");
        System.out.println("  - Custom Memory Tracking: heap, non-heap, peak usage");
        System.out.println("-".repeat(60));
        System.out.println("Result will be saved to: " + resultFile);
        System.out.println("=".repeat(60));
        System.out.println();

        new Runner(options).run();

        System.out.println();
        System.out.println("=".repeat(60));
        System.out.println("Benchmark completed. Results saved to: " + resultFile);
        System.out.println("Memory metrics are included in the JSON output.");
        System.out.println("=".repeat(60));
    }

    /**
     * 輸出 JVM 記憶體相關設定。
     */
    private static void printJvmMemorySettings() {
        Runtime runtime = Runtime.getRuntime();
        MemoryMXBean memoryMXBean = ManagementFactory.getMemoryMXBean();

        System.out.println();
        System.out.println("=".repeat(60));
        System.out.println("JVM Memory Configuration");
        System.out.println("=".repeat(60));
        System.out.printf("  Available Processors: %d%n", runtime.availableProcessors());
        System.out.printf("  Max Memory (-Xmx):    %s%n", formatBytes(runtime.maxMemory()));
        System.out.printf("  Total Memory:         %s%n", formatBytes(runtime.totalMemory()));
        System.out.printf("  Free Memory:          %s%n", formatBytes(runtime.freeMemory()));
        System.out.println();

        // 記憶體池資訊
        System.out.println("Memory Pools at Startup:");
        for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
            MemoryUsage usage = pool.getUsage();
            if (usage != null) {
                System.out.printf("  %s [%s]: %s / %s%n",
                        pool.getName(),
                        pool.getType(),
                        formatBytes(usage.getUsed()),
                        formatBytes(usage.getMax()));
            }
        }
        System.out.println("=".repeat(60));
        System.out.println();
    }
}
