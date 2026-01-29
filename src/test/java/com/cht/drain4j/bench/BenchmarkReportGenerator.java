package com.cht.drain4j.bench;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 效能比較報告產生器。
 * <p>
 * 讀取 Drain4J JMH 結果與 Drain3 benchmark 結果，產生 Markdown 格式的效能比較報告。
 * 報告內容包含：
 * <ul>
 *   <li>測試環境資訊</li>
 *   <li>效能比較表格（吞吐量、延遲、記憶體使用量）</li>
 *   <li>叢集比較表格</li>
 *   <li>改善比例計算</li>
 *   <li>自動化結論</li>
 * </ul>
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * BenchmarkReportGenerator generator = new BenchmarkReportGenerator();
 *
 * // 載入 JMH 結果
 * generator.loadJmhResults(Paths.get("target/drain4j-benchmark-result.json"));
 *
 * // 載入 Drain3 結果
 * generator.loadDrain3Results(Paths.get("benchmark/drain3-result.json"));
 *
 * // 產生報告
 * String report = generator.generateReport();
 *
 * // 儲存報告
 * generator.saveReport(Paths.get("benchmark-report.md"));
 * }</pre>
 *
 * @see Drain4JVsDrain3Benchmark
 * @see CorrectnessValidator
 */
public final class BenchmarkReportGenerator {

    // ========== 常數 ==========

    /**
     * 預設報告標題。
     */
    public static final String DEFAULT_TITLE = "Drain4J vs Drain3 效能比較報告";

    /**
     * 報告版本。
     */
    public static final String REPORT_VERSION = "1.0";

    /**
     * 日期時間格式。
     */
    private static final DateTimeFormatter DATE_TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    // ========== 欄位 ==========

    /**
     * JSON 解析器。
     */
    private final ObjectMapper objectMapper;

    /**
     * JMH 測試結果。
     */
    private List<JmhResult> jmhResults;

    /**
     * Drain3 測試結果。
     */
    private Drain3BenchmarkResult drain3Result;

    /**
     * 正確性驗證結果（選擇性）。
     */
    private CorrectnessValidator.ValidationResult validationResult;

    /**
     * 測試環境資訊。
     */
    private EnvironmentInfo environmentInfo;

    /**
     * 報告標題。
     */
    private String reportTitle;

    // ========== 建構子 ==========

    /**
     * 建立一個新的 BenchmarkReportGenerator 實例。
     */
    public BenchmarkReportGenerator() {
        this.objectMapper = new ObjectMapper();
        this.jmhResults = new ArrayList<>();
        this.reportTitle = DEFAULT_TITLE;
        this.environmentInfo = EnvironmentInfo.detect();
    }

    // ========== JMH 結果載入 ==========

    /**
     * 載入 JMH JSON 結果檔案。
     * <p>
     * JMH 輸出格式為 JSON 陣列，每個元素包含一個 benchmark 的結果。
     * </p>
     *
     * @param jsonPath JMH 結果 JSON 檔案路徑
     * @return this（用於鏈式呼叫）
     * @throws IOException 若檔案讀取或解析失敗
     * @throws IllegalArgumentException 若 jsonPath 為 null
     */
    public BenchmarkReportGenerator loadJmhResults(Path jsonPath) throws IOException {
        validateNotNull(jsonPath, "jsonPath");

        try (InputStream is = Files.newInputStream(jsonPath)) {
            return loadJmhResults(is);
        }
    }

    /**
     * 從 InputStream 載入 JMH 結果。
     *
     * @param inputStream 輸入串流
     * @return this（用於鏈式呼叫）
     * @throws IOException 若讀取或解析失敗
     * @throws IllegalArgumentException 若 inputStream 為 null
     */
    public BenchmarkReportGenerator loadJmhResults(InputStream inputStream) throws IOException {
        validateNotNull(inputStream, "inputStream");

        JsonNode rootNode = objectMapper.readTree(inputStream);
        this.jmhResults = parseJmhResults(rootNode);
        return this;
    }

    /**
     * 從 JSON 字串載入 JMH 結果。
     *
     * @param jsonContent JSON 字串
     * @return this（用於鏈式呼叫）
     * @throws IOException 若解析失敗
     * @throws IllegalArgumentException 若 jsonContent 為 null 或空白
     */
    public BenchmarkReportGenerator loadJmhResultsFromString(String jsonContent) throws IOException {
        validateNotNull(jsonContent, "jsonContent");
        if (jsonContent.isBlank()) {
            throw new IllegalArgumentException("jsonContent cannot be blank");
        }

        JsonNode rootNode = objectMapper.readTree(jsonContent);
        this.jmhResults = parseJmhResults(rootNode);
        return this;
    }

    /**
     * 解析 JMH JSON 結構。
     */
    private List<JmhResult> parseJmhResults(JsonNode rootNode) {
        List<JmhResult> results = new ArrayList<>();

        if (rootNode.isArray()) {
            for (JsonNode benchmarkNode : rootNode) {
                JmhResult result = parseJmhBenchmark(benchmarkNode);
                if (result != null) {
                    results.add(result);
                }
            }
        }

        return results;
    }

    /**
     * 解析單一 JMH benchmark 結果。
     */
    private JmhResult parseJmhBenchmark(JsonNode node) {
        String benchmark = getTextValue(node, "benchmark", "");
        String mode = getTextValue(node, "mode", "");
        int forks = getIntValue(node, "forks", 0);
        int warmupIterations = getIntValue(node, "warmupIterations", 0);
        int measurementIterations = getIntValue(node, "measurementIterations", 0);

        // 解析參數
        Map<String, String> params = new LinkedHashMap<>();
        JsonNode paramsNode = node.get("params");
        if (paramsNode != null && paramsNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = paramsNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                params.put(entry.getKey(), entry.getValue().asText());
            }
        }

        // 解析主要結果
        JsonNode primaryMetric = node.get("primaryMetric");
        double score = 0.0;
        double scoreError = 0.0;
        String scoreUnit = "";

        if (primaryMetric != null) {
            score = getDoubleValue(primaryMetric, "score", 0.0);
            scoreError = getDoubleValue(primaryMetric, "scoreError", 0.0);
            scoreUnit = getTextValue(primaryMetric, "scoreUnit", "");
        }

        return new JmhResult(
                benchmark,
                mode,
                forks,
                warmupIterations,
                measurementIterations,
                params,
                score,
                scoreError,
                scoreUnit
        );
    }

    // ========== Drain3 結果載入 ==========

    /**
     * 載入 Drain3 benchmark 結果 JSON 檔案。
     * <p>
     * 格式為 benchmark_drain3.py 的輸出格式。
     * </p>
     *
     * @param jsonPath Drain3 結果 JSON 檔案路徑
     * @return this（用於鏈式呼叫）
     * @throws IOException 若檔案讀取或解析失敗
     * @throws IllegalArgumentException 若 jsonPath 為 null
     */
    public BenchmarkReportGenerator loadDrain3Results(Path jsonPath) throws IOException {
        validateNotNull(jsonPath, "jsonPath");

        try (InputStream is = Files.newInputStream(jsonPath)) {
            return loadDrain3Results(is);
        }
    }

    /**
     * 從 InputStream 載入 Drain3 結果。
     *
     * @param inputStream 輸入串流
     * @return this（用於鏈式呼叫）
     * @throws IOException 若讀取或解析失敗
     * @throws IllegalArgumentException 若 inputStream 為 null
     */
    public BenchmarkReportGenerator loadDrain3Results(InputStream inputStream) throws IOException {
        validateNotNull(inputStream, "inputStream");

        JsonNode rootNode = objectMapper.readTree(inputStream);
        this.drain3Result = parseDrain3Result(rootNode);
        return this;
    }

    /**
     * 從 JSON 字串載入 Drain3 結果。
     *
     * @param jsonContent JSON 字串
     * @return this（用於鏈式呼叫）
     * @throws IOException 若解析失敗
     * @throws IllegalArgumentException 若 jsonContent 為 null 或空白
     */
    public BenchmarkReportGenerator loadDrain3ResultsFromString(String jsonContent) throws IOException {
        validateNotNull(jsonContent, "jsonContent");
        if (jsonContent.isBlank()) {
            throw new IllegalArgumentException("jsonContent cannot be blank");
        }

        JsonNode rootNode = objectMapper.readTree(jsonContent);
        this.drain3Result = parseDrain3Result(rootNode);
        return this;
    }

    /**
     * 解析 Drain3 benchmark 結果。
     */
    private Drain3BenchmarkResult parseDrain3Result(JsonNode node) {
        String implementation = getTextValue(node, "implementation", "Drain3");
        String version = getTextValue(node, "version", "unknown");
        String dataset = getTextValue(node, "dataset", "unknown");
        String inputFile = getTextValue(node, "input_file", "");
        int totalLines = getIntValue(node, "total_lines", 0);
        int warmupLines = getIntValue(node, "warmup_lines", 0);
        double totalTimeMs = getDoubleValue(node, "total_time_ms", 0.0);
        double throughput = getDoubleValue(node, "throughput_lines_per_sec", 0.0);
        double avgTimeUs = getDoubleValue(node, "avg_time_per_line_us", 0.0);
        int clusterCount = getIntValue(node, "cluster_count", 0);
        double memoryPeakMb = getDoubleValue(node, "memory_peak_mb", 0.0);
        double memoryCurrentMb = getDoubleValue(node, "memory_current_mb", 0.0);
        String timestamp = getTextValue(node, "timestamp", "");

        // 解析參數
        Map<String, Object> parameters = new LinkedHashMap<>();
        JsonNode paramsNode = node.get("parameters");
        if (paramsNode != null && paramsNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = paramsNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                JsonNode valueNode = entry.getValue();
                if (valueNode.isInt()) {
                    parameters.put(entry.getKey(), valueNode.asInt());
                } else if (valueNode.isDouble()) {
                    parameters.put(entry.getKey(), valueNode.asDouble());
                } else {
                    parameters.put(entry.getKey(), valueNode.asText());
                }
            }
        }

        return new Drain3BenchmarkResult(
                implementation,
                version,
                dataset,
                inputFile,
                totalLines,
                warmupLines,
                totalTimeMs,
                throughput,
                avgTimeUs,
                clusterCount,
                memoryPeakMb,
                memoryCurrentMb,
                parameters,
                timestamp
        );
    }

    // ========== 設定方法 ==========

    /**
     * 設定報告標題。
     *
     * @param title 報告標題
     * @return this（用於鏈式呼叫）
     */
    public BenchmarkReportGenerator setReportTitle(String title) {
        this.reportTitle = title != null ? title : DEFAULT_TITLE;
        return this;
    }

    /**
     * 設定環境資訊。
     *
     * @param environmentInfo 環境資訊
     * @return this（用於鏈式呼叫）
     */
    public BenchmarkReportGenerator setEnvironmentInfo(EnvironmentInfo environmentInfo) {
        this.environmentInfo = environmentInfo;
        return this;
    }

    /**
     * 設定正確性驗證結果。
     *
     * @param validationResult 驗證結果
     * @return this（用於鏈式呼叫）
     */
    public BenchmarkReportGenerator setValidationResult(
            CorrectnessValidator.ValidationResult validationResult) {
        this.validationResult = validationResult;
        return this;
    }

    // ========== 報告產生 ==========

    /**
     * 產生 Markdown 格式的效能比較報告。
     *
     * @return Markdown 格式的報告內容
     */
    public String generateReport() {
        StringBuilder sb = new StringBuilder();

        // 標題
        sb.append("# ").append(reportTitle).append("\n\n");

        // 報告產生資訊
        sb.append("> 報告產生時間：").append(LocalDateTime.now().format(DATE_TIME_FORMATTER));
        sb.append(" | 版本：").append(REPORT_VERSION).append("\n\n");

        // 目錄
        sb.append("## 目錄\n\n");
        sb.append("1. [測試環境](#測試環境)\n");
        sb.append("2. [測試參數](#測試參數)\n");
        sb.append("3. [效能比較](#效能比較)\n");
        sb.append("   - [吞吐量比較](#吞吐量比較)\n");
        sb.append("   - [延遲比較](#延遲比較)\n");
        sb.append("   - [記憶體使用量](#記憶體使用量)\n");
        sb.append("4. [叢集比較](#叢集比較)\n");
        sb.append("5. [結論](#結論)\n\n");

        // 1. 測試環境
        generateEnvironmentSection(sb);

        // 2. 測試參數
        generateParametersSection(sb);

        // 3. 效能比較
        generatePerformanceSection(sb);

        // 4. 叢集比較
        generateClusterSection(sb);

        // 5. 結論
        generateConclusionSection(sb);

        return sb.toString();
    }

    /**
     * 產生測試環境章節。
     */
    private void generateEnvironmentSection(StringBuilder sb) {
        sb.append("## 測試環境\n\n");

        if (environmentInfo != null) {
            sb.append("| 項目 | 值 |\n");
            sb.append("|------|----|\n");
            sb.append("| 作業系統 | ").append(environmentInfo.osName())
                    .append(" ").append(environmentInfo.osVersion()).append(" |\n");
            sb.append("| 架構 | ").append(environmentInfo.osArch()).append(" |\n");
            sb.append("| Java 版本 | ").append(environmentInfo.javaVersion()).append(" |\n");
            sb.append("| Java VM | ").append(environmentInfo.javaVmName()).append(" |\n");
            sb.append("| CPU 核心數 | ").append(environmentInfo.availableProcessors()).append(" |\n");
            sb.append("| 最大記憶體 | ").append(formatMemory(environmentInfo.maxMemory())).append(" |\n");
            sb.append("\n");
        }

        // Drain3 版本資訊
        if (drain3Result != null) {
            sb.append("**Drain3 版本：** ").append(drain3Result.version()).append("\n\n");
        }

        // Drain4J 版本（從 pom.xml 或其他地方）
        sb.append("**Drain4J 版本：** 1.0.0-SNAPSHOT\n\n");
    }

    /**
     * 產生測試參數章節。
     */
    private void generateParametersSection(StringBuilder sb) {
        sb.append("## 測試參數\n\n");

        sb.append("### Drain 演算法參數\n\n");
        sb.append("| 參數 | Drain4J | Drain3 | 說明 |\n");
        sb.append("|------|---------|--------|------|\n");
        sb.append("| maxDepth / depth | 4 | ");
        sb.append(drain3Result != null ? drain3Result.parameters().getOrDefault("depth", "4") : "4");
        sb.append(" | 解析樹最大深度 |\n");
        sb.append("| similarityThreshold / sim_th | 0.4 | ");
        sb.append(drain3Result != null ? drain3Result.parameters().getOrDefault("sim_th", "0.4") : "0.4");
        sb.append(" | 相似度閾值 |\n");
        sb.append("| maxChildren / max_children | 100 | ");
        sb.append(drain3Result != null ? drain3Result.parameters().getOrDefault("max_children", "100") : "100");
        sb.append(" | 最大子節點數 |\n");
        sb.append("\n");

        // JMH 測試配置
        if (!jmhResults.isEmpty()) {
            JmhResult firstResult = jmhResults.get(0);
            sb.append("### JMH 測試配置\n\n");
            sb.append("| 項目 | 值 |\n");
            sb.append("|------|----|\n");
            sb.append("| Forks | ").append(firstResult.forks()).append(" |\n");
            sb.append("| Warmup 迭代 | ").append(firstResult.warmupIterations()).append(" |\n");
            sb.append("| Measurement 迭代 | ").append(firstResult.measurementIterations()).append(" |\n");
            sb.append("| 測試模式 | ").append(firstResult.mode()).append(" |\n");
            sb.append("\n");
        }

        // 資料集資訊
        if (drain3Result != null) {
            sb.append("### 資料集\n\n");
            sb.append("| 項目 | 值 |\n");
            sb.append("|------|----|\n");
            sb.append("| 資料集名稱 | ").append(drain3Result.dataset()).append(" |\n");
            sb.append("| 總行數 | ").append(formatNumber(drain3Result.totalLines())).append(" |\n");
            sb.append("| Warmup 行數 | ").append(formatNumber(drain3Result.warmupLines())).append(" |\n");
            sb.append("\n");
        }
    }

    /**
     * 產生效能比較章節。
     */
    private void generatePerformanceSection(StringBuilder sb) {
        sb.append("## 效能比較\n\n");

        // 吞吐量比較
        generateThroughputSection(sb);

        // 延遲比較
        generateLatencySection(sb);

        // 記憶體使用量
        generateMemorySection(sb);
    }

    /**
     * 產生吞吐量比較章節。
     */
    private void generateThroughputSection(StringBuilder sb) {
        sb.append("### 吞吐量比較\n\n");

        if (jmhResults.isEmpty()) {
            sb.append("*尚未載入 JMH 結果*\n\n");
            return;
        }

        // 找出 throughput 測試結果
        List<JmhResult> throughputResults = jmhResults.stream()
                .filter(r -> r.mode().equalsIgnoreCase("thrpt"))
                .collect(Collectors.toList());

        if (throughputResults.isEmpty()) {
            sb.append("*找不到吞吐量測試結果*\n\n");
            return;
        }

        sb.append("| 資料集 | 規模 | Drain4J (ops/s) | Drain3 (lines/s) | 改善比例 |\n");
        sb.append("|--------|------|-----------------|------------------|----------|\n");

        // 按資料集和規模分組
        Map<String, Map<Integer, JmhResult>> groupedResults = new LinkedHashMap<>();
        for (JmhResult result : throughputResults) {
            String dataset = result.params().getOrDefault("dataset", "unknown");
            int lineCount = Integer.parseInt(result.params().getOrDefault("lineCount", "0"));

            groupedResults.computeIfAbsent(dataset, k -> new LinkedHashMap<>())
                    .put(lineCount, result);
        }

        // 輸出表格
        double drain3Throughput = drain3Result != null ? drain3Result.throughput() : 0.0;

        for (Map.Entry<String, Map<Integer, JmhResult>> datasetEntry : groupedResults.entrySet()) {
            String dataset = datasetEntry.getKey();
            for (Map.Entry<Integer, JmhResult> lineEntry : datasetEntry.getValue().entrySet()) {
                int lineCount = lineEntry.getKey();
                JmhResult result = lineEntry.getValue();

                // 判斷是否為 batch 測試（每次操作處理 1000 行）
                boolean isBatch = result.benchmark().contains("Batch1000");
                double drain4jThroughput = result.score();
                if (isBatch) {
                    drain4jThroughput *= 1000; // 換算為每秒行數
                }

                String improvement = calculateImprovementString(drain4jThroughput, drain3Throughput);

                sb.append("| ").append(dataset)
                        .append(" | ").append(formatNumber(lineCount))
                        .append(" | ").append(formatNumber((long) drain4jThroughput))
                        .append(" | ").append(formatNumber((long) drain3Throughput))
                        .append(" | ").append(improvement)
                        .append(" |\n");
            }
        }

        sb.append("\n");

        // 吞吐量圖表說明
        sb.append("> **說明：** 吞吐量數值越高表示效能越好。改善比例為正數表示 Drain4J 效能優於 Drain3。\n\n");
    }

    /**
     * 產生延遲比較章節。
     */
    private void generateLatencySection(StringBuilder sb) {
        sb.append("### 延遲比較\n\n");

        if (drain3Result == null) {
            sb.append("*尚未載入 Drain3 結果*\n\n");
            return;
        }

        // 計算 Drain4J 的平均延遲（從 throughput 反推）
        List<JmhResult> throughputResults = jmhResults.stream()
                .filter(r -> r.mode().equalsIgnoreCase("thrpt"))
                .collect(Collectors.toList());

        if (throughputResults.isEmpty()) {
            sb.append("*找不到延遲測試結果*\n\n");
            return;
        }

        sb.append("| 資料集 | 規模 | Drain4J (μs/line) | Drain3 (μs/line) | 改善比例 |\n");
        sb.append("|--------|------|-------------------|------------------|----------|\n");

        double drain3LatencyUs = drain3Result.avgTimeUs();

        // 按資料集和規模分組
        Map<String, Map<Integer, JmhResult>> groupedResults = new LinkedHashMap<>();
        for (JmhResult result : throughputResults) {
            String dataset = result.params().getOrDefault("dataset", "unknown");
            int lineCount = Integer.parseInt(result.params().getOrDefault("lineCount", "0"));

            groupedResults.computeIfAbsent(dataset, k -> new LinkedHashMap<>())
                    .put(lineCount, result);
        }

        for (Map.Entry<String, Map<Integer, JmhResult>> datasetEntry : groupedResults.entrySet()) {
            String dataset = datasetEntry.getKey();
            for (Map.Entry<Integer, JmhResult> lineEntry : datasetEntry.getValue().entrySet()) {
                int lineCount = lineEntry.getKey();
                JmhResult result = lineEntry.getValue();

                // 計算延遲（μs/line）
                boolean isBatch = result.benchmark().contains("Batch1000");
                double drain4jThroughput = result.score();
                if (isBatch) {
                    drain4jThroughput *= 1000;
                }
                double drain4jLatencyUs = drain4jThroughput > 0 ? 1_000_000.0 / drain4jThroughput : 0.0;

                // 延遲改善比例（越低越好，所以用 Drain3/Drain4J）
                String improvement = calculateLatencyImprovementString(drain4jLatencyUs, drain3LatencyUs);

                sb.append("| ").append(dataset)
                        .append(" | ").append(formatNumber(lineCount))
                        .append(" | ").append(String.format("%.2f", drain4jLatencyUs))
                        .append(" | ").append(String.format("%.2f", drain3LatencyUs))
                        .append(" | ").append(improvement)
                        .append(" |\n");
            }
        }

        sb.append("\n");

        sb.append("> **說明：** 延遲數值越低表示效能越好。改善比例為正數表示 Drain4J 延遲低於 Drain3。\n\n");
    }

    /**
     * 產生記憶體使用量章節。
     */
    private void generateMemorySection(StringBuilder sb) {
        sb.append("### 記憶體使用量\n\n");

        if (drain3Result == null) {
            sb.append("*尚未載入 Drain3 結果*\n\n");
            return;
        }

        sb.append("| 實作 | 當前記憶體 (MB) | 峰值記憶體 (MB) |\n");
        sb.append("|------|-----------------|----------------|\n");
        sb.append("| Drain3 | ")
                .append(String.format("%.2f", drain3Result.memoryCurrentMb()))
                .append(" | ")
                .append(String.format("%.2f", drain3Result.memoryPeakMb()))
                .append(" |\n");
        sb.append("| Drain4J | *需執行記憶體 benchmark* | *需執行記憶體 benchmark* |\n");
        sb.append("\n");

        sb.append("> **注意：** Drain4J 的記憶體使用量需要透過 JVM 工具（如 JProfiler、VisualVM）或專門的記憶體 benchmark 測量。\n\n");
    }

    /**
     * 產生叢集比較章節。
     */
    private void generateClusterSection(StringBuilder sb) {
        sb.append("## 叢集比較\n\n");

        if (validationResult != null) {
            sb.append("| 指標 | Drain4J | Drain3 | 差異 |\n");
            sb.append("|------|---------|--------|------|\n");
            sb.append("| 叢集數量 | ")
                    .append(validationResult.drain4jClusterCount())
                    .append(" | ")
                    .append(validationResult.drain3ClusterCount())
                    .append(" | ")
                    .append(String.format("%.2f%%",
                            validationResult.clusterCountDifferenceRatio() * 100))
                    .append(" |\n");
            sb.append("\n");

            sb.append("### 模板相似度\n\n");
            sb.append("| 指標 | 值 |\n");
            sb.append("|------|----|\n");
            sb.append("| 整體相似度 | ")
                    .append(String.format("%.4f", validationResult.overallSimilarity()))
                    .append(" |\n");
            sb.append("| 集合 Jaccard 相似度 | ")
                    .append(String.format("%.4f", validationResult.setJaccardSimilarity()))
                    .append(" |\n");
            sb.append("| 平均匹配相似度 | ")
                    .append(String.format("%.4f", validationResult.avgMatchSimilarity()))
                    .append(" |\n");
            sb.append("| 高相似度匹配比率 (≥80%) | ")
                    .append(String.format("%.2f%%", validationResult.highSimilarityRatio() * 100))
                    .append(" |\n");
            sb.append("| 精確匹配比率 | ")
                    .append(String.format("%.2f%%", validationResult.exactMatchRatio() * 100))
                    .append(" |\n");
            sb.append("\n");
        } else if (drain3Result != null) {
            sb.append("| 指標 | Drain3 |\n");
            sb.append("|------|--------|\n");
            sb.append("| 叢集數量 | ")
                    .append(drain3Result.clusterCount())
                    .append(" |\n");
            sb.append("\n");
            sb.append("> **注意：** 需執行正確性驗證以比較 Drain4J 與 Drain3 的叢集輸出。\n\n");
        } else {
            sb.append("*尚未載入任何結果*\n\n");
        }
    }

    /**
     * 產生結論章節。
     */
    private void generateConclusionSection(StringBuilder sb) {
        sb.append("## 結論\n\n");

        List<String> conclusions = generateConclusions();

        if (conclusions.isEmpty()) {
            sb.append("*需要更多測試數據才能產生結論*\n\n");
            return;
        }

        for (int i = 0; i < conclusions.size(); i++) {
            sb.append(i + 1).append(". ").append(conclusions.get(i)).append("\n");
        }
        sb.append("\n");

        // 建議
        sb.append("### 建議\n\n");
        sb.append(generateRecommendations());
    }

    /**
     * 產生自動化結論。
     */
    private List<String> generateConclusions() {
        List<String> conclusions = new ArrayList<>();

        // 吞吐量結論
        if (!jmhResults.isEmpty() && drain3Result != null) {
            double drain3Throughput = drain3Result.throughput();

            // 找出最佳 Drain4J 結果
            OptionalDouble maxThroughput = jmhResults.stream()
                    .filter(r -> r.mode().equalsIgnoreCase("thrpt"))
                    .mapToDouble(r -> {
                        double score = r.score();
                        if (r.benchmark().contains("Batch1000")) {
                            score *= 1000;
                        }
                        return score;
                    })
                    .max();

            if (maxThroughput.isPresent()) {
                double ratio = maxThroughput.getAsDouble() / drain3Throughput;
                if (ratio > 1.0) {
                    conclusions.add(String.format(
                            "**效能優勢：** Drain4J 的最佳吞吐量約為 Drain3 的 **%.1fx**，展現顯著的效能優勢。",
                            ratio));
                } else if (ratio < 1.0) {
                    conclusions.add(String.format(
                            "**效能比較：** Drain4J 的吞吐量約為 Drain3 的 **%.1f%%**。",
                            ratio * 100));
                } else {
                    conclusions.add("**效能相當：** Drain4J 與 Drain3 的吞吐量大致相當。");
                }
            }
        }

        // 正確性結論
        if (validationResult != null) {
            if (validationResult.isWithinDefaultTolerance()) {
                conclusions.add("**正確性驗證：** Drain4J 的輸出與 Drain3 高度一致，" +
                        String.format("整體相似度達 %.2f%%。", validationResult.overallSimilarity() * 100));
            } else {
                conclusions.add(String.format(
                        "**正確性差異：** Drain4J 與 Drain3 的輸出存在差異，整體相似度為 %.2f%%，" +
                                "叢集數量差異為 %.2f%%。",
                        validationResult.overallSimilarity() * 100,
                        validationResult.clusterCountDifferenceRatio() * 100));
            }
        }

        // JVM 優勢
        if (!jmhResults.isEmpty()) {
            conclusions.add("**JVM 優勢：** 作為 Java 實作，Drain4J 可直接整合至 Java/JVM 生態系統，" +
                    "無需 Python 互操作開銷。");
        }

        // 記憶體結論
        if (drain3Result != null && drain3Result.memoryPeakMb() > 0) {
            conclusions.add(String.format(
                    "**記憶體使用：** Drain3 處理測試資料的峰值記憶體約為 %.2f MB。",
                    drain3Result.memoryPeakMb()));
        }

        return conclusions;
    }

    /**
     * 產生建議。
     */
    private String generateRecommendations() {
        StringBuilder sb = new StringBuilder();

        if (!jmhResults.isEmpty() && drain3Result != null) {
            // 找出平均改善比例
            double drain3Throughput = drain3Result.throughput();
            double avgRatio = jmhResults.stream()
                    .filter(r -> r.mode().equalsIgnoreCase("thrpt"))
                    .mapToDouble(r -> {
                        double score = r.score();
                        if (r.benchmark().contains("Batch1000")) {
                            score *= 1000;
                        }
                        return score / drain3Throughput;
                    })
                    .average()
                    .orElse(1.0);

            if (avgRatio > 2.0) {
                sb.append("- **建議使用 Drain4J：** 在效能敏感的應用中，Drain4J 提供顯著的效能優勢。\n");
            }
        }

        sb.append("- **大規模日誌處理：** 對於需要處理大量日誌的場景，建議使用批次處理模式以獲得最佳吞吐量。\n");
        sb.append("- **記憶體考量：** 在記憶體受限的環境中，建議監控並調整 JVM 堆記憶體設定。\n");
        sb.append("- **持續監控：** 建議定期執行 benchmark 以追蹤效能變化。\n");

        return sb.toString();
    }

    /**
     * 儲存報告至檔案。
     *
     * @param outputPath 輸出檔案路徑
     * @throws IOException 若寫入失敗
     * @throws IllegalArgumentException 若 outputPath 為 null
     */
    public void saveReport(Path outputPath) throws IOException {
        validateNotNull(outputPath, "outputPath");

        String report = generateReport();

        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            writer.write(report);
        }
    }

    /**
     * 儲存報告至輸出串流。
     *
     * @param outputStream 輸出串流
     * @throws IOException 若寫入失敗
     * @throws IllegalArgumentException 若 outputStream 為 null
     */
    public void saveReport(OutputStream outputStream) throws IOException {
        validateNotNull(outputStream, "outputStream");

        String report = generateReport();

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(outputStream, StandardCharsets.UTF_8))) {
            writer.write(report);
        }
    }

    // ========== 輔助方法 ==========

    /**
     * 計算改善比例字串（吞吐量，越高越好）。
     */
    private String calculateImprovementString(double drain4jValue, double drain3Value) {
        if (drain3Value <= 0) {
            return "N/A";
        }
        double ratio = (drain4jValue - drain3Value) / drain3Value * 100;
        if (ratio > 0) {
            return String.format("+%.1f%%", ratio);
        } else if (ratio < 0) {
            return String.format("%.1f%%", ratio);
        } else {
            return "0%";
        }
    }

    /**
     * 計算延遲改善比例字串（越低越好）。
     */
    private String calculateLatencyImprovementString(double drain4jLatency, double drain3Latency) {
        if (drain4jLatency <= 0) {
            return "N/A";
        }
        double ratio = (drain3Latency - drain4jLatency) / drain3Latency * 100;
        if (ratio > 0) {
            return String.format("+%.1f%%", ratio);
        } else if (ratio < 0) {
            return String.format("%.1f%%", ratio);
        } else {
            return "0%";
        }
    }

    /**
     * 格式化數字（帶千分位）。
     */
    private String formatNumber(long number) {
        return String.format("%,d", number);
    }

    /**
     * 格式化記憶體大小。
     */
    private String formatMemory(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.2f KB", bytes / 1024.0);
        } else if (bytes < 1024L * 1024 * 1024) {
            return String.format("%.2f MB", bytes / (1024.0 * 1024));
        } else {
            return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
        }
    }

    /**
     * 取得 JSON 節點的文字值。
     */
    private String getTextValue(JsonNode node, String fieldName, String defaultValue) {
        JsonNode fieldNode = node.get(fieldName);
        return fieldNode != null ? fieldNode.asText(defaultValue) : defaultValue;
    }

    /**
     * 取得 JSON 節點的整數值。
     */
    private int getIntValue(JsonNode node, String fieldName, int defaultValue) {
        JsonNode fieldNode = node.get(fieldName);
        return fieldNode != null ? fieldNode.asInt(defaultValue) : defaultValue;
    }

    /**
     * 取得 JSON 節點的浮點數值。
     */
    private double getDoubleValue(JsonNode node, String fieldName, double defaultValue) {
        JsonNode fieldNode = node.get(fieldName);
        return fieldNode != null ? fieldNode.asDouble(defaultValue) : defaultValue;
    }

    /**
     * 驗證參數非 null。
     */
    private static void validateNotNull(Object obj, String name) {
        if (obj == null) {
            throw new IllegalArgumentException(name + " cannot be null");
        }
    }

    // ========== Getter 方法 ==========

    /**
     * 取得 JMH 測試結果。
     *
     * @return JMH 測試結果列表（不可修改）
     */
    public List<JmhResult> getJmhResults() {
        return Collections.unmodifiableList(jmhResults);
    }

    /**
     * 取得 Drain3 測試結果。
     *
     * @return Drain3 測試結果，若未載入則為 null
     */
    public Drain3BenchmarkResult getDrain3Result() {
        return drain3Result;
    }

    /**
     * 取得正確性驗證結果。
     *
     * @return 驗證結果，若未設定則為 null
     */
    public CorrectnessValidator.ValidationResult getValidationResult() {
        return validationResult;
    }

    /**
     * 取得環境資訊。
     *
     * @return 環境資訊
     */
    public EnvironmentInfo getEnvironmentInfo() {
        return environmentInfo;
    }

    // ========== 內部資料類別 ==========

    /**
     * JMH 測試結果。
     *
     * @param benchmark benchmark 全名
     * @param mode 測試模式（thrpt, avgt, sample, ss）
     * @param forks fork 數量
     * @param warmupIterations warmup 迭代數
     * @param measurementIterations measurement 迭代數
     * @param params 測試參數
     * @param score 主要分數
     * @param scoreError 分數誤差
     * @param scoreUnit 分數單位
     */
    public record JmhResult(
            String benchmark,
            String mode,
            int forks,
            int warmupIterations,
            int measurementIterations,
            Map<String, String> params,
            double score,
            double scoreError,
            String scoreUnit
    ) {
        /**
         * 取得 benchmark 短名稱。
         *
         * @return 短名稱
         */
        public String getShortName() {
            int lastDot = benchmark.lastIndexOf('.');
            return lastDot >= 0 ? benchmark.substring(lastDot + 1) : benchmark;
        }

        @Override
        public String toString() {
            return String.format("JmhResult{%s, mode=%s, score=%.2f %s}",
                    getShortName(), mode, score, scoreUnit);
        }
    }

    /**
     * Drain3 benchmark 結果。
     *
     * @param implementation 實作名稱
     * @param version 版本
     * @param dataset 資料集名稱
     * @param inputFile 輸入檔案路徑
     * @param totalLines 總行數
     * @param warmupLines warmup 行數
     * @param totalTimeMs 總時間（毫秒）
     * @param throughput 吞吐量（lines/sec）
     * @param avgTimeUs 平均時間（μs/line）
     * @param clusterCount 叢集數量
     * @param memoryPeakMb 峰值記憶體（MB）
     * @param memoryCurrentMb 當前記憶體（MB）
     * @param parameters 演算法參數
     * @param timestamp 時間戳記
     */
    public record Drain3BenchmarkResult(
            String implementation,
            String version,
            String dataset,
            String inputFile,
            int totalLines,
            int warmupLines,
            double totalTimeMs,
            double throughput,
            double avgTimeUs,
            int clusterCount,
            double memoryPeakMb,
            double memoryCurrentMb,
            Map<String, Object> parameters,
            String timestamp
    ) {
        @Override
        public String toString() {
            return String.format(
                    "Drain3BenchmarkResult{version=%s, dataset=%s, lines=%d, throughput=%.0f lines/s}",
                    version, dataset, totalLines, throughput);
        }
    }

    /**
     * 測試環境資訊。
     *
     * @param osName 作業系統名稱
     * @param osVersion 作業系統版本
     * @param osArch 作業系統架構
     * @param javaVersion Java 版本
     * @param javaVmName Java VM 名稱
     * @param availableProcessors 可用處理器數量
     * @param maxMemory 最大記憶體
     */
    public record EnvironmentInfo(
            String osName,
            String osVersion,
            String osArch,
            String javaVersion,
            String javaVmName,
            int availableProcessors,
            long maxMemory
    ) {
        /**
         * 偵測當前環境資訊。
         *
         * @return 環境資訊
         */
        public static EnvironmentInfo detect() {
            return new EnvironmentInfo(
                    System.getProperty("os.name", "Unknown"),
                    System.getProperty("os.version", "Unknown"),
                    System.getProperty("os.arch", "Unknown"),
                    System.getProperty("java.version", "Unknown"),
                    System.getProperty("java.vm.name", "Unknown"),
                    Runtime.getRuntime().availableProcessors(),
                    Runtime.getRuntime().maxMemory()
            );
        }

        @Override
        public String toString() {
            return String.format("EnvironmentInfo{%s %s, Java %s, %d cores}",
                    osName, osVersion, javaVersion, availableProcessors);
        }
    }

    // ========== Main 方法（用於命令列執行）==========

    /**
     * 命令列入口點。
     * <p>
     * 使用方式：
     * <pre>
     * java BenchmarkReportGenerator --jmh jmh-result.json --drain3 drain3-result.json --output report.md
     * </pre>
     * </p>
     *
     * @param args 命令列參數
     */
    public static void main(String[] args) {
        if (args.length < 2) {
            printUsage();
            System.exit(1);
        }

        String jmhPath = null;
        String drain3Path = null;
        String outputPath = "benchmark-report.md";
        String title = DEFAULT_TITLE;

        // 解析參數
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--jmh", "-j" -> {
                    if (i + 1 < args.length) {
                        jmhPath = args[++i];
                    }
                }
                case "--drain3", "-d" -> {
                    if (i + 1 < args.length) {
                        drain3Path = args[++i];
                    }
                }
                case "--output", "-o" -> {
                    if (i + 1 < args.length) {
                        outputPath = args[++i];
                    }
                }
                case "--title", "-t" -> {
                    if (i + 1 < args.length) {
                        title = args[++i];
                    }
                }
                case "--help", "-h" -> {
                    printUsage();
                    System.exit(0);
                }
            }
        }

        try {
            BenchmarkReportGenerator generator = new BenchmarkReportGenerator()
                    .setReportTitle(title);

            if (jmhPath != null) {
                System.out.println("載入 JMH 結果: " + jmhPath);
                generator.loadJmhResults(Path.of(jmhPath));
            }

            if (drain3Path != null) {
                System.out.println("載入 Drain3 結果: " + drain3Path);
                generator.loadDrain3Results(Path.of(drain3Path));
            }

            System.out.println("產生報告...");
            generator.saveReport(Path.of(outputPath));

            System.out.println("報告已儲存至: " + outputPath);

        } catch (IOException e) {
            System.err.println("錯誤: " + e.getMessage());
            System.exit(1);
        }
    }

    /**
     * 列印使用說明。
     */
    private static void printUsage() {
        System.out.println("Usage: BenchmarkReportGenerator [options]");
        System.out.println();
        System.out.println("Options:");
        System.out.println("  --jmh, -j <path>      JMH 結果 JSON 檔案路徑");
        System.out.println("  --drain3, -d <path>   Drain3 結果 JSON 檔案路徑");
        System.out.println("  --output, -o <path>   輸出報告檔案路徑 (預設: benchmark-report.md)");
        System.out.println("  --title, -t <title>   報告標題");
        System.out.println("  --help, -h            顯示此說明");
        System.out.println();
        System.out.println("Example:");
        System.out.println("  java BenchmarkReportGenerator \\");
        System.out.println("    --jmh target/drain4j-benchmark-result.json \\");
        System.out.println("    --drain3 benchmark/drain3-result.json \\");
        System.out.println("    --output benchmark-report.md");
    }
}
