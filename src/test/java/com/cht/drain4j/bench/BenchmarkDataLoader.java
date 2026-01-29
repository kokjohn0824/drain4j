package com.cht.drain4j.bench;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.GZIPInputStream;

/**
 * 基準測試資料載入器。
 * <p>
 * 提供載入標準日誌資料集（LogHub）以及產生合成測試資料的功能。
 * 支援 HDFS、Hadoop、Spark、BGL、Apache 等常見日誌資料集，
 * 並支援 gzip 壓縮格式。
 * </p>
 *
 * <h2>主要功能</h2>
 * <ul>
 *   <li>載入本地日誌檔案 (.log)</li>
 *   <li>載入 gzip 壓縮檔案 (.log.gz)</li>
 *   <li>支援限制最大讀取行數</li>
 *   <li>產生合成測試日誌</li>
 *   <li>固定種子確保可重現性</li>
 * </ul>
 *
 * <h2>支援的資料集</h2>
 * <ul>
 *   <li>HDFS - 分散式檔案系統日誌 (約 11M 行)</li>
 *   <li>Hadoop - MapReduce 日誌 (約 394K 行)</li>
 *   <li>Spark - Apache Spark 日誌 (約 33M 行)</li>
 *   <li>BGL - Blue Gene/L 超級電腦日誌 (約 4.7M 行)</li>
 *   <li>Apache - Web 伺服器日誌 (約 2K 行)</li>
 * </ul>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 載入本地日誌檔案
 * List<String> logs = BenchmarkDataLoader.loadLogFile(Paths.get("access.log"));
 *
 * // 載入壓縮檔案，限制最大行數
 * List<String> logs = BenchmarkDataLoader.loadLogFile(
 *     Paths.get("access.log.gz"), 10000);
 *
 * // 載入 LogHub 資料集
 * List<String> hdfsLogs = BenchmarkDataLoader.loadDataset(Dataset.HDFS, 100000);
 *
 * // 產生合成日誌
 * List<String> syntheticLogs = BenchmarkDataLoader.generateSyntheticLogs(50, 10000);
 * }</pre>
 *
 * @see Dataset
 */
public final class BenchmarkDataLoader {

    /**
     * 預設的 benchmark 資料目錄名稱。
     */
    public static final String DEFAULT_DATA_DIR = "benchmark-data";

    /**
     * 合成日誌產生器的預設隨機種子，確保可重現性。
     */
    public static final long DEFAULT_SEED = 42L;

    /**
     * 預設的最大讀取行數（無限制）。
     */
    public static final int NO_LIMIT = -1;

    /**
     * 私有建構子，防止實例化工具類別。
     */
    private BenchmarkDataLoader() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    // ========== 資料集列舉 ==========

    /**
     * 支援的 LogHub 資料集類型。
     */
    public enum Dataset {
        /**
         * HDFS 分散式檔案系統日誌。
         */
        HDFS("HDFS_1", "HDFS.log", 11_175_629),

        /**
         * Hadoop MapReduce 日誌。
         */
        HADOOP("Hadoop", "Hadoop.log", 394_308),

        /**
         * Apache Spark 日誌。
         */
        SPARK("Spark", "Spark.log", 33_236_604),

        /**
         * Blue Gene/L 超級電腦日誌。
         */
        BGL("BGL", "BGL.log", 4_747_963),

        /**
         * Apache Web 伺服器日誌。
         */
        APACHE("Apache", "Apache.log", 2_000);

        private final String directoryName;
        private final String fileName;
        private final int expectedLines;

        Dataset(String directoryName, String fileName, int expectedLines) {
            this.directoryName = directoryName;
            this.fileName = fileName;
            this.expectedLines = expectedLines;
        }

        /**
         * 取得資料集目錄名稱。
         *
         * @return 目錄名稱
         */
        public String getDirectoryName() {
            return directoryName;
        }

        /**
         * 取得日誌檔案名稱。
         *
         * @return 檔案名稱
         */
        public String getFileName() {
            return fileName;
        }

        /**
         * 取得預期的日誌行數。
         *
         * @return 預期行數
         */
        public int getExpectedLines() {
            return expectedLines;
        }
    }

    // ========== 檔案載入方法 ==========

    /**
     * 載入日誌檔案的所有行。
     * <p>
     * 自動偵測 gzip 壓縮格式（根據 .gz 副檔名）。
     * </p>
     *
     * @param filePath 日誌檔案路徑
     * @return 日誌行列表
     * @throws IOException 若檔案讀取失敗
     * @throws IllegalArgumentException 若 filePath 為 null
     */
    public static List<String> loadLogFile(Path filePath) throws IOException {
        return loadLogFile(filePath, NO_LIMIT);
    }

    /**
     * 載入日誌檔案，可限制最大行數。
     * <p>
     * 自動偵測 gzip 壓縮格式（根據 .gz 副檔名）。
     * </p>
     *
     * @param filePath 日誌檔案路徑
     * @param maxLines 最大讀取行數，傳入 {@link #NO_LIMIT} 表示無限制
     * @return 日誌行列表
     * @throws IOException 若檔案讀取失敗
     * @throws IllegalArgumentException 若 filePath 為 null 或 maxLines 為無效值
     */
    public static List<String> loadLogFile(Path filePath, int maxLines) throws IOException {
        validateNotNull(filePath, "filePath");
        validateMaxLines(maxLines);

        if (!Files.exists(filePath)) {
            throw new FileNotFoundException("File not found: " + filePath);
        }

        boolean isGzipped = filePath.toString().toLowerCase().endsWith(".gz");

        try (InputStream inputStream = Files.newInputStream(filePath);
             InputStream decompressedStream = isGzipped
                     ? new GZIPInputStream(inputStream)
                     : inputStream;
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(decompressedStream, StandardCharsets.UTF_8))) {

            return readLines(reader, maxLines);
        }
    }

    /**
     * 從 InputStream 載入日誌行。
     * <p>
     * 適用於從 classpath 資源或其他輸入來源載入。
     * </p>
     *
     * @param inputStream 輸入串流
     * @param maxLines 最大讀取行數
     * @return 日誌行列表
     * @throws IOException 若讀取失敗
     * @throws IllegalArgumentException 若 inputStream 為 null
     */
    public static List<String> loadFromInputStream(InputStream inputStream, int maxLines) throws IOException {
        validateNotNull(inputStream, "inputStream");
        validateMaxLines(maxLines);

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(inputStream, StandardCharsets.UTF_8))) {
            return readLines(reader, maxLines);
        }
    }

    /**
     * 從 gzip 壓縮的 InputStream 載入日誌行。
     *
     * @param inputStream gzip 壓縮的輸入串流
     * @param maxLines 最大讀取行數
     * @return 日誌行列表
     * @throws IOException 若讀取或解壓縮失敗
     * @throws IllegalArgumentException 若 inputStream 為 null
     */
    public static List<String> loadFromGzipInputStream(InputStream inputStream, int maxLines) throws IOException {
        validateNotNull(inputStream, "inputStream");
        validateMaxLines(maxLines);

        try (GZIPInputStream gzipStream = new GZIPInputStream(inputStream);
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(gzipStream, StandardCharsets.UTF_8))) {
            return readLines(reader, maxLines);
        }
    }

    // ========== LogHub 資料集載入 ==========

    /**
     * 載入 LogHub 資料集。
     * <p>
     * 資料集應位於專案根目錄下的 benchmark-data 目錄中。
     * 使用 {@code benchmark/download_datasets.sh} 腳本下載資料集。
     * </p>
     *
     * @param dataset 資料集類型
     * @return 日誌行列表
     * @throws IOException 若載入失敗或資料集不存在
     * @throws IllegalArgumentException 若 dataset 為 null
     */
    public static List<String> loadDataset(Dataset dataset) throws IOException {
        return loadDataset(dataset, NO_LIMIT);
    }

    /**
     * 載入 LogHub 資料集，可限制最大行數。
     *
     * @param dataset 資料集類型
     * @param maxLines 最大讀取行數
     * @return 日誌行列表
     * @throws IOException 若載入失敗或資料集不存在
     * @throws IllegalArgumentException 若 dataset 為 null 或 maxLines 為無效值
     */
    public static List<String> loadDataset(Dataset dataset, int maxLines) throws IOException {
        validateNotNull(dataset, "dataset");
        validateMaxLines(maxLines);

        Path datasetPath = resolveDatasetPath(dataset);
        return loadLogFile(datasetPath, maxLines);
    }

    /**
     * 載入 LogHub 資料集，從指定的基礎目錄。
     *
     * @param dataset 資料集類型
     * @param baseDir benchmark 資料的基礎目錄
     * @param maxLines 最大讀取行數
     * @return 日誌行列表
     * @throws IOException 若載入失敗或資料集不存在
     */
    public static List<String> loadDataset(Dataset dataset, Path baseDir, int maxLines) throws IOException {
        validateNotNull(dataset, "dataset");
        validateNotNull(baseDir, "baseDir");
        validateMaxLines(maxLines);

        Path datasetPath = baseDir.resolve(dataset.getDirectoryName()).resolve(dataset.getFileName());

        // 嘗試載入 .gz 壓縮版本
        Path gzPath = baseDir.resolve(dataset.getDirectoryName())
                .resolve(dataset.getFileName() + ".gz");
        if (Files.exists(gzPath)) {
            return loadLogFile(gzPath, maxLines);
        }

        return loadLogFile(datasetPath, maxLines);
    }

    /**
     * 檢查指定的資料集是否可用。
     *
     * @param dataset 資料集類型
     * @return 若資料集存在則返回 true
     */
    public static boolean isDatasetAvailable(Dataset dataset) {
        if (dataset == null) {
            return false;
        }
        try {
            Path path = resolveDatasetPath(dataset);
            return Files.exists(path);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 取得所有可用的資料集。
     *
     * @return 可用資料集列表
     */
    public static List<Dataset> getAvailableDatasets() {
        return Arrays.stream(Dataset.values())
                .filter(BenchmarkDataLoader::isDatasetAvailable)
                .collect(Collectors.toList());
    }

    // ========== 合成日誌產生 ==========

    /**
     * 產生合成日誌資料。
     * <p>
     * 使用預設隨機種子 ({@link #DEFAULT_SEED}) 確保可重現性。
     * </p>
     *
     * @param templateCount 模板數量
     * @param totalLines 總行數
     * @return 合成日誌行列表
     * @throws IllegalArgumentException 若參數為非正數
     */
    public static List<String> generateSyntheticLogs(int templateCount, int totalLines) {
        return generateSyntheticLogs(templateCount, totalLines, DEFAULT_SEED);
    }

    /**
     * 產生合成日誌資料，使用指定的隨機種子。
     *
     * @param templateCount 模板數量
     * @param totalLines 總行數
     * @param seed 隨機種子
     * @return 合成日誌行列表
     * @throws IllegalArgumentException 若 templateCount 或 totalLines 為非正數
     */
    public static List<String> generateSyntheticLogs(int templateCount, int totalLines, long seed) {
        if (templateCount <= 0) {
            throw new IllegalArgumentException("templateCount must be positive: " + templateCount);
        }
        if (totalLines <= 0) {
            throw new IllegalArgumentException("totalLines must be positive: " + totalLines);
        }

        Random random = new Random(seed);
        List<LogTemplate> templates = generateTemplates(templateCount, random);
        List<String> logs = new ArrayList<>(totalLines);

        for (int i = 0; i < totalLines; i++) {
            LogTemplate template = templates.get(random.nextInt(templates.size()));
            logs.add(template.generateLog(random));
        }

        return logs;
    }

    /**
     * 產生合成日誌資料，可自訂模板權重（出現頻率）。
     * <p>
     * 權重決定每個模板被選中的機率。例如，權重 [1, 2, 1] 表示
     * 第二個模板被選中的機率是其他模板的兩倍。
     * </p>
     *
     * @param templateCount 模板數量
     * @param totalLines 總行數
     * @param weights 每個模板的權重，長度必須等於 templateCount
     * @param seed 隨機種子
     * @return 合成日誌行列表
     * @throws IllegalArgumentException 若參數無效
     */
    public static List<String> generateSyntheticLogsWithWeights(
            int templateCount, int totalLines, double[] weights, long seed) {

        if (templateCount <= 0) {
            throw new IllegalArgumentException("templateCount must be positive");
        }
        if (totalLines <= 0) {
            throw new IllegalArgumentException("totalLines must be positive");
        }
        if (weights == null || weights.length != templateCount) {
            throw new IllegalArgumentException(
                    "weights length must equal templateCount: " + templateCount);
        }

        // 計算累積機率分布
        double totalWeight = 0;
        for (double w : weights) {
            if (w < 0) {
                throw new IllegalArgumentException("weights must be non-negative");
            }
            totalWeight += w;
        }
        if (totalWeight <= 0) {
            throw new IllegalArgumentException("total weight must be positive");
        }

        double[] cumulativeProbabilities = new double[templateCount];
        double cumulative = 0;
        for (int i = 0; i < templateCount; i++) {
            cumulative += weights[i] / totalWeight;
            cumulativeProbabilities[i] = cumulative;
        }

        Random random = new Random(seed);
        List<LogTemplate> templates = generateTemplates(templateCount, random);
        List<String> logs = new ArrayList<>(totalLines);

        for (int i = 0; i < totalLines; i++) {
            // 使用權重選擇模板
            double r = random.nextDouble();
            int templateIndex = 0;
            for (int j = 0; j < templateCount; j++) {
                if (r <= cumulativeProbabilities[j]) {
                    templateIndex = j;
                    break;
                }
            }
            logs.add(templates.get(templateIndex).generateLog(random));
        }

        return logs;
    }

    /**
     * 使用 Zipf 分布產生合成日誌。
     * <p>
     * Zipf 分布常用於模擬真實日誌場景，其中少數模板產生大量日誌。
     * </p>
     *
     * @param templateCount 模板數量
     * @param totalLines 總行數
     * @param zipfExponent Zipf 指數（通常在 1.0 左右）
     * @param seed 隨機種子
     * @return 合成日誌行列表
     */
    public static List<String> generateSyntheticLogsWithZipf(
            int templateCount, int totalLines, double zipfExponent, long seed) {

        if (zipfExponent < 0) {
            throw new IllegalArgumentException("zipfExponent must be non-negative");
        }

        double[] weights = new double[templateCount];
        for (int i = 0; i < templateCount; i++) {
            weights[i] = 1.0 / Math.pow(i + 1, zipfExponent);
        }

        return generateSyntheticLogsWithWeights(templateCount, totalLines, weights, seed);
    }

    // ========== 統計與資訊 ==========

    /**
     * 取得資料集資訊。
     *
     * @param dataset 資料集類型
     * @return 資料集資訊
     */
    public static DatasetInfo getDatasetInfo(Dataset dataset) {
        validateNotNull(dataset, "dataset");

        Path path = null;
        boolean available = false;
        long fileSize = 0;

        try {
            path = resolveDatasetPath(dataset);
            available = Files.exists(path);
            if (available) {
                fileSize = Files.size(path);
            }
        } catch (Exception e) {
            // 忽略錯誤，返回不可用狀態
        }

        return new DatasetInfo(
                dataset,
                path,
                available,
                fileSize,
                dataset.getExpectedLines()
        );
    }

    /**
     * 計算日誌檔案的行數。
     *
     * @param filePath 檔案路徑
     * @return 行數
     * @throws IOException 若讀取失敗
     */
    public static long countLines(Path filePath) throws IOException {
        validateNotNull(filePath, "filePath");

        boolean isGzipped = filePath.toString().toLowerCase().endsWith(".gz");

        try (InputStream inputStream = Files.newInputStream(filePath);
             InputStream decompressedStream = isGzipped
                     ? new GZIPInputStream(inputStream)
                     : inputStream;
             BufferedReader reader = new BufferedReader(
                     new InputStreamReader(decompressedStream, StandardCharsets.UTF_8))) {

            return reader.lines().count();
        }
    }

    // ========== 輔助方法 ==========

    /**
     * 從 BufferedReader 讀取行。
     */
    private static List<String> readLines(BufferedReader reader, int maxLines) throws IOException {
        if (maxLines == NO_LIMIT) {
            return reader.lines().collect(Collectors.toList());
        }

        List<String> lines = new ArrayList<>(Math.min(maxLines, 10000));
        String line;
        int count = 0;
        while ((line = reader.readLine()) != null && count < maxLines) {
            lines.add(line);
            count++;
        }
        return lines;
    }

    /**
     * 解析資料集路徑。
     */
    private static Path resolveDatasetPath(Dataset dataset) {
        // 嘗試從專案根目錄找到 benchmark-data
        Path currentDir = Paths.get("").toAbsolutePath();
        Path dataDir = currentDir.resolve(DEFAULT_DATA_DIR);

        // 嘗試 .log 和 .log.gz
        Path logPath = dataDir.resolve(dataset.getDirectoryName()).resolve(dataset.getFileName());
        if (Files.exists(logPath)) {
            return logPath;
        }

        Path gzPath = dataDir.resolve(dataset.getDirectoryName())
                .resolve(dataset.getFileName() + ".gz");
        if (Files.exists(gzPath)) {
            return gzPath;
        }

        // 返回預設路徑（可能不存在）
        return logPath;
    }

    /**
     * 產生日誌模板。
     */
    private static List<LogTemplate> generateTemplates(int count, Random random) {
        List<LogTemplate> templates = new ArrayList<>(count);

        // 預定義的模板樣式
        String[][] templatePatterns = {
            // 使用者相關
            {"User {} logged in from {}", "USER", "IP"},
            {"User {} logged out", "USER"},
            {"Authentication failed for user {}", "USER"},
            {"Password changed for user {}", "USER"},
            {"User {} created session {}", "USER", "SESSION"},

            // 系統相關
            {"Server started on port {}", "PORT"},
            {"Server stopped gracefully", null},
            {"Memory usage: {}%", "PERCENT"},
            {"CPU usage: {}%", "PERCENT"},
            {"Disk space: {} MB free", "SIZE"},

            // 網路相關
            {"Connection established from {}", "IP"},
            {"Connection closed from {}", "IP"},
            {"Request received from {} for {}", "IP", "PATH"},
            {"Response sent to {} in {} ms", "IP", "LATENCY"},
            {"Timeout occurred for connection {}", "CONN_ID"},

            // 資料庫相關
            {"Query executed in {} ms", "LATENCY"},
            {"Transaction {} committed", "TX_ID"},
            {"Transaction {} rolled back", "TX_ID"},
            {"Database connection pool: {} active, {} idle", "COUNT", "COUNT"},
            {"Slow query detected: {} ms", "LATENCY"},

            // 錯誤與警告
            {"Error processing request {}: {}", "REQ_ID", "ERROR_MSG"},
            {"Warning: {} threshold exceeded", "METRIC"},
            {"Exception in thread {}: {}", "THREAD", "EXCEPTION"},
            {"Failed to connect to {}", "HOST"},
            {"Retry attempt {} for operation {}", "COUNT", "OPERATION"},

            // 應用程式相關
            {"Job {} started", "JOB_ID"},
            {"Job {} completed in {} seconds", "JOB_ID", "DURATION"},
            {"Task {} assigned to worker {}", "TASK_ID", "WORKER"},
            {"Message {} published to topic {}", "MSG_ID", "TOPIC"},
            {"Event {} processed successfully", "EVENT_ID"},

            // 檔案相關
            {"File {} created", "FILEPATH"},
            {"File {} deleted", "FILEPATH"},
            {"Reading {} bytes from {}", "SIZE", "FILEPATH"},
            {"Writing {} bytes to {}", "SIZE", "FILEPATH"},
            {"File {} rotated", "FILEPATH"},

            // 快取相關
            {"Cache hit for key {}", "CACHE_KEY"},
            {"Cache miss for key {}", "CACHE_KEY"},
            {"Cache {} entries evicted", "COUNT"},
            {"Cache size: {} entries", "COUNT"},

            // 安全相關
            {"Access denied for {} to {}", "USER", "RESOURCE"},
            {"Security alert: {} attempts from {}", "COUNT", "IP"},
            {"Certificate {} expires in {} days", "CERT_ID", "COUNT"}
        };

        // 使用模板樣式建立 LogTemplate 實例
        for (int i = 0; i < count; i++) {
            int patternIndex = i % templatePatterns.length;
            String[] pattern = templatePatterns[patternIndex];
            String template = pattern[0];

            // 計算參數類型
            List<String> paramTypes = new ArrayList<>();
            for (int j = 1; j < pattern.length; j++) {
                if (pattern[j] != null) {
                    paramTypes.add(pattern[j]);
                }
            }

            // 為避免重複，加上編號後綴
            if (i >= templatePatterns.length) {
                template = "[" + (i / templatePatterns.length) + "] " + template;
            }

            templates.add(new LogTemplate(template, paramTypes));
        }

        return templates;
    }

    /**
     * 驗證參數非 null。
     */
    private static void validateNotNull(Object obj, String name) {
        if (obj == null) {
            throw new IllegalArgumentException(name + " cannot be null");
        }
    }

    /**
     * 驗證 maxLines 參數。
     */
    private static void validateMaxLines(int maxLines) {
        if (maxLines != NO_LIMIT && maxLines <= 0) {
            throw new IllegalArgumentException(
                    "maxLines must be positive or NO_LIMIT (-1): " + maxLines);
        }
    }

    // ========== 內部類別 ==========

    /**
     * 日誌模板，用於產生合成日誌。
     */
    private static class LogTemplate {
        private final String template;
        private final List<String> paramTypes;
        private static final String[] LOG_LEVELS = {"DEBUG", "INFO", "WARN", "ERROR"};

        LogTemplate(String template, List<String> paramTypes) {
            this.template = template;
            this.paramTypes = paramTypes;
        }

        /**
         * 產生一條日誌。
         */
        String generateLog(Random random) {
            StringBuilder sb = new StringBuilder();

            // 時間戳記
            sb.append(String.format("2024-%02d-%02d %02d:%02d:%02d.%03d ",
                    random.nextInt(12) + 1,
                    random.nextInt(28) + 1,
                    random.nextInt(24),
                    random.nextInt(60),
                    random.nextInt(60),
                    random.nextInt(1000)));

            // 日誌等級
            sb.append(LOG_LEVELS[random.nextInt(LOG_LEVELS.length)]).append(" ");

            // 替換模板中的佔位符
            String logContent = template;
            for (String paramType : paramTypes) {
                String value = generateValue(paramType, random);
                logContent = logContent.replaceFirst("\\{\\}", value);
            }
            sb.append(logContent);

            return sb.toString();
        }

        /**
         * 根據參數類型產生值。
         */
        private String generateValue(String type, Random random) {
            return switch (type) {
                case "USER" -> "user" + random.nextInt(1000);
                case "IP" -> String.format("%d.%d.%d.%d",
                        random.nextInt(256), random.nextInt(256),
                        random.nextInt(256), random.nextInt(256));
                case "PORT" -> String.valueOf(1024 + random.nextInt(64511));
                case "PERCENT" -> String.valueOf(random.nextInt(101));
                case "SIZE" -> String.valueOf(random.nextInt(10000));
                case "LATENCY" -> String.valueOf(random.nextInt(5000));
                case "COUNT" -> String.valueOf(random.nextInt(100));
                case "DURATION" -> String.valueOf(random.nextInt(3600));
                case "SESSION", "TX_ID", "REQ_ID", "JOB_ID", "TASK_ID",
                     "MSG_ID", "EVENT_ID", "CERT_ID", "CONN_ID" ->
                        String.format("%08x", random.nextInt());
                case "FILEPATH" -> "/var/log/app/" + random.nextInt(100) + ".log";
                case "PATH" -> "/api/v1/" + PATHS[random.nextInt(PATHS.length)];
                case "HOST" -> HOSTS[random.nextInt(HOSTS.length)];
                case "THREAD" -> "thread-" + random.nextInt(50);
                case "EXCEPTION" -> EXCEPTIONS[random.nextInt(EXCEPTIONS.length)];
                case "ERROR_MSG" -> ERROR_MESSAGES[random.nextInt(ERROR_MESSAGES.length)];
                case "METRIC" -> METRICS[random.nextInt(METRICS.length)];
                case "WORKER" -> "worker-" + random.nextInt(10);
                case "TOPIC" -> TOPICS[random.nextInt(TOPICS.length)];
                case "CACHE_KEY" -> "cache:" + random.nextInt(10000);
                case "RESOURCE" -> RESOURCES[random.nextInt(RESOURCES.length)];
                case "OPERATION" -> OPERATIONS[random.nextInt(OPERATIONS.length)];
                default -> String.valueOf(random.nextInt(10000));
            };
        }

        // 預定義的值陣列
        private static final String[] PATHS = {
            "users", "orders", "products", "auth", "health", "metrics", "config"
        };
        private static final String[] HOSTS = {
            "db-master.internal", "cache-01.internal", "api.example.com",
            "queue.internal", "storage.internal"
        };
        private static final String[] EXCEPTIONS = {
            "NullPointerException", "IOException", "TimeoutException",
            "IllegalStateException", "OutOfMemoryError"
        };
        private static final String[] ERROR_MESSAGES = {
            "Connection refused", "Timeout exceeded", "Invalid input",
            "Resource not found", "Permission denied"
        };
        private static final String[] METRICS = {
            "memory", "cpu", "disk", "connections", "queue_size"
        };
        private static final String[] TOPICS = {
            "events", "notifications", "logs", "metrics", "alerts"
        };
        private static final String[] RESOURCES = {
            "/admin", "/config", "/secrets", "/users", "/logs"
        };
        private static final String[] OPERATIONS = {
            "database_write", "file_upload", "email_send", "api_call", "cache_refresh"
        };
    }

    /**
     * 資料集資訊。
     *
     * @param dataset 資料集類型
     * @param path 檔案路徑
     * @param available 是否可用
     * @param fileSizeBytes 檔案大小（位元組）
     * @param expectedLines 預期行數
     */
    public record DatasetInfo(
        Dataset dataset,
        Path path,
        boolean available,
        long fileSizeBytes,
        int expectedLines
    ) {
        /**
         * 取得人類可讀的檔案大小。
         *
         * @return 格式化的檔案大小字串
         */
        public String getHumanReadableSize() {
            if (fileSizeBytes < 1024) {
                return fileSizeBytes + " B";
            } else if (fileSizeBytes < 1024 * 1024) {
                return String.format("%.2f KB", fileSizeBytes / 1024.0);
            } else if (fileSizeBytes < 1024 * 1024 * 1024) {
                return String.format("%.2f MB", fileSizeBytes / (1024.0 * 1024));
            } else {
                return String.format("%.2f GB", fileSizeBytes / (1024.0 * 1024 * 1024));
            }
        }

        @Override
        public String toString() {
            return String.format("DatasetInfo{dataset=%s, available=%s, size=%s, expectedLines=%d, path=%s}",
                    dataset, available, getHumanReadableSize(), expectedLines, path);
        }
    }
}
