package com.cht.drain4j.bench;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.ParseResult;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 基準測試整合測試。
 * <p>
 * 驗證完整的基準測試流程可正常運作，包含資料載入、Drain4J 執行、結果輸出。
 * </p>
 *
 * <h2>測試範圍</h2>
 * <ul>
 *   <li>BenchmarkDataLoader 載入合成資料</li>
 *   <li>BenchmarkDataLoader 載入真實資料 (若存在)</li>
 *   <li>CorrectnessValidator 驗證邏輯</li>
 *   <li>整合流程可正常執行</li>
 *   <li>異常處理 (檔案不存在等)</li>
 * </ul>
 */
@DisplayName("基準測試整合測試")
class BenchmarkIntegrationTest {

    @TempDir
    Path tempDir;

    private DrainEngine engine;
    private CorrectnessValidator validator;

    // ========== 測試常數 ==========

    private static final int TEST_TEMPLATE_COUNT = 10;
    private static final int TEST_LOG_COUNT = 1000;
    private static final long TEST_SEED = 42L;

    // ========== Setup ==========

    @BeforeEach
    void setUp() {
        // 建立 Drain4J 引擎，使用與 Drain3 相同的參數
        DrainConfig drainConfig = DrainConfig.builder()
                .maxDepth(4)
                .maxChildren(100)
                .similarityThreshold(0.4)
                .maxClusters(0)
                .parameterizeDirect(true)
                .build();

        Masker masker = createDrain3StyleMasker();
        engine = new DrainEngine(drainConfig, masker);
        validator = new CorrectnessValidator();
    }

    /**
     * 建立類似 Drain3 風格的 Masker。
     */
    private Masker createDrain3StyleMasker() {
        List<MaskRule> rules = List.of(
                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                new MaskRule("HEX", "0x[0-9a-fA-F]+"),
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

    // ========== BenchmarkDataLoader 合成資料測試 ==========

    @Nested
    @DisplayName("BenchmarkDataLoader 合成資料載入")
    class SyntheticDataLoadingTests {

        @Test
        @DisplayName("應正確產生合成日誌")
        void shouldGenerateSyntheticLogs() {
            List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(
                    TEST_TEMPLATE_COUNT, TEST_LOG_COUNT, TEST_SEED);

            assertNotNull(logs);
            assertEquals(TEST_LOG_COUNT, logs.size());
            assertTrue(logs.stream().noneMatch(String::isEmpty));
        }

        @Test
        @DisplayName("合成日誌應能被 Drain4J 解析")
        void syntheticLogsShouldBeParsedByDrain4J() {
            List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(
                    TEST_TEMPLATE_COUNT, TEST_LOG_COUNT, TEST_SEED);

            // 解析所有日誌
            List<ParseResult> results = new ArrayList<>();
            for (String log : logs) {
                ParseResult result = engine.parse(log);
                assertNotNull(result);
                results.add(result);
            }

            // 驗證結果
            assertEquals(TEST_LOG_COUNT, results.size());

            // 叢集數量應該合理（不會超過模板數量太多）
            int clusterCount = engine.getClusterCount();
            assertTrue(clusterCount > 0, "至少應產生一個叢集");
            // 考慮到日誌變異，叢集數量可能略多於模板數量
            assertTrue(clusterCount <= TEST_TEMPLATE_COUNT * 3,
                    "叢集數量應在合理範圍內: " + clusterCount);
        }

        @Test
        @DisplayName("相同種子應產生可重現的結果")
        void sameSeedShouldProduceReproducibleResults() {
            List<String> logs1 = BenchmarkDataLoader.generateSyntheticLogs(
                    TEST_TEMPLATE_COUNT, TEST_LOG_COUNT, TEST_SEED);
            List<String> logs2 = BenchmarkDataLoader.generateSyntheticLogs(
                    TEST_TEMPLATE_COUNT, TEST_LOG_COUNT, TEST_SEED);

            assertEquals(logs1, logs2);
        }

        @Test
        @DisplayName("使用 Zipf 分布產生合成日誌應能被解析")
        void zipfDistributedLogsShouldBeParsed() {
            List<String> logs = BenchmarkDataLoader.generateSyntheticLogsWithZipf(
                    TEST_TEMPLATE_COUNT, TEST_LOG_COUNT, 1.0, TEST_SEED);

            int successCount = 0;
            for (String log : logs) {
                ParseResult result = engine.parse(log);
                if (result != null && !result.template().isEmpty()) {
                    successCount++;
                }
            }

            // 大多數日誌應該成功解析
            assertTrue(successCount >= TEST_LOG_COUNT * 0.9,
                    "至少 90% 的日誌應成功解析");
        }

        @Test
        @DisplayName("使用加權產生合成日誌應能被解析")
        void weightedLogsShouldBeParsed() {
            double[] weights = new double[TEST_TEMPLATE_COUNT];
            for (int i = 0; i < TEST_TEMPLATE_COUNT; i++) {
                weights[i] = i + 1; // 遞增權重
            }

            List<String> logs = BenchmarkDataLoader.generateSyntheticLogsWithWeights(
                    TEST_TEMPLATE_COUNT, TEST_LOG_COUNT, weights, TEST_SEED);

            assertEquals(TEST_LOG_COUNT, logs.size());

            // 驗證可解析
            for (String log : logs) {
                ParseResult result = engine.parse(log);
                assertNotNull(result);
            }
        }
    }

    // ========== BenchmarkDataLoader 真實資料測試 ==========

    @Nested
    @DisplayName("BenchmarkDataLoader 真實資料載入")
    class RealDataLoadingTests {

        @Test
        @DisplayName("應正確列出可用資料集")
        void shouldListAvailableDatasets() {
            List<BenchmarkDataLoader.Dataset> available = BenchmarkDataLoader.getAvailableDatasets();
            assertNotNull(available);
            // 結果可能為空（如果沒有下載資料集）
        }

        @Test
        @DisplayName("應正確取得資料集資訊")
        void shouldGetDatasetInfo() {
            for (BenchmarkDataLoader.Dataset dataset : BenchmarkDataLoader.Dataset.values()) {
                BenchmarkDataLoader.DatasetInfo info = BenchmarkDataLoader.getDatasetInfo(dataset);

                assertNotNull(info);
                assertEquals(dataset, info.dataset());
                assertTrue(info.expectedLines() > 0);
            }
        }

        @Test
        @DisplayName("若資料集可用則應能載入")
        void shouldLoadDatasetIfAvailable() throws IOException {
            for (BenchmarkDataLoader.Dataset dataset : BenchmarkDataLoader.Dataset.values()) {
                if (BenchmarkDataLoader.isDatasetAvailable(dataset)) {
                    // 載入前 100 行測試
                    List<String> logs = BenchmarkDataLoader.loadDataset(dataset, 100);

                    assertNotNull(logs);
                    assertFalse(logs.isEmpty());
                    assertTrue(logs.size() <= 100);

                    // 驗證可被 Drain4J 解析
                    for (String log : logs) {
                        ParseResult result = engine.parse(log);
                        assertNotNull(result);
                    }
                }
            }
        }

        @Test
        @DisplayName("載入不存在的資料集應拋出例外")
        void shouldThrowExceptionForNonExistentDataset() {
            // 假設 SPARK 資料集通常不會被下載（太大）
            BenchmarkDataLoader.Dataset testDataset = null;
            for (BenchmarkDataLoader.Dataset dataset : BenchmarkDataLoader.Dataset.values()) {
                if (!BenchmarkDataLoader.isDatasetAvailable(dataset)) {
                    testDataset = dataset;
                    break;
                }
            }

            if (testDataset != null) {
                BenchmarkDataLoader.Dataset finalTestDataset = testDataset;
                assertThrows(FileNotFoundException.class,
                        () -> BenchmarkDataLoader.loadDataset(finalTestDataset));
            }
        }

        @Test
        @DisplayName("應能從自訂目錄載入資料集")
        void shouldLoadDatasetFromCustomDirectory() throws IOException {
            // 建立模擬的資料集目錄結構
            Path baseDir = tempDir.resolve("benchmark-data");
            Path datasetDir = baseDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getDirectoryName());
            Files.createDirectories(datasetDir);

            // 建立測試檔案
            Path logFile = datasetDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getFileName());
            List<String> testLines = List.of(
                    "192.168.1.1 - - [01/Jan/2024:00:00:00 +0800] \"GET /index.html HTTP/1.1\" 200 1234",
                    "10.0.0.1 - - [01/Jan/2024:00:00:01 +0800] \"POST /api/login HTTP/1.1\" 200 567"
            );
            Files.write(logFile, testLines);

            // 載入資料集
            List<String> logs = BenchmarkDataLoader.loadDataset(
                    BenchmarkDataLoader.Dataset.APACHE, baseDir, BenchmarkDataLoader.NO_LIMIT);

            assertEquals(2, logs.size());
            assertEquals(testLines, logs);
        }

        @Test
        @DisplayName("應優先載入 gzip 壓縮檔案")
        void shouldPreferGzipFile() throws IOException {
            // 建立模擬的資料集目錄結構
            Path baseDir = tempDir.resolve("benchmark-data");
            Path datasetDir = baseDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getDirectoryName());
            Files.createDirectories(datasetDir);

            // 建立 gzip 壓縮檔案
            Path gzFile = datasetDir.resolve(BenchmarkDataLoader.Dataset.APACHE.getFileName() + ".gz");
            String testContent = "Compressed log line from gzip";
            try (OutputStream fos = Files.newOutputStream(gzFile);
                 GZIPOutputStream gzos = new GZIPOutputStream(fos);
                 OutputStreamWriter writer = new OutputStreamWriter(gzos, StandardCharsets.UTF_8)) {
                writer.write(testContent + "\n");
            }

            // 載入資料集
            List<String> logs = BenchmarkDataLoader.loadDataset(
                    BenchmarkDataLoader.Dataset.APACHE, baseDir, BenchmarkDataLoader.NO_LIMIT);

            assertEquals(1, logs.size());
            assertEquals(testContent, logs.get(0));
        }
    }

    // ========== CorrectnessValidator 驗證邏輯測試 ==========

    @Nested
    @DisplayName("CorrectnessValidator 驗證邏輯")
    class CorrectnessValidatorTests {

        @Test
        @DisplayName("應正確驗證相同模板集合")
        void shouldValidateIdenticalTemplateSets() throws IOException {
            Set<String> drain4jTemplates = Set.of(
                    "User <*> logged in from <*>",
                    "Error <*> occurred in module <*>",
                    "Request processed in <*> ms"
            );

            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "User <*> logged in from <*>"},
                        {"cluster_id": 2, "size": 50, "template": "Error <*> occurred in module <*>"},
                        {"cluster_id": 3, "size": 200, "template": "Request processed in <*> ms"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            assertEquals(3, result.drain4jClusterCount());
            assertEquals(3, result.drain3ClusterCount());
            assertEquals(0.0, result.clusterCountDifferenceRatio(), 0.001);
            assertEquals(1.0, result.overallSimilarity(), 0.001);
            assertTrue(result.isWithinDefaultTolerance());
        }

        @Test
        @DisplayName("應正確計算部分匹配的相似度")
        void shouldCalculatePartialMatchSimilarity() throws IOException {
            Set<String> drain4jTemplates = Set.of(
                    "User <*> logged in",
                    "Connection from <*> established"
            );

            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "User <*> logged in successfully"},
                        {"cluster_id": 2, "size": 50, "template": "Connection from <*>"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            // 相似度應在 0 到 1 之間（部分匹配）
            assertTrue(result.overallSimilarity() > 0);
            assertTrue(result.overallSimilarity() < 1);
        }

        @Test
        @DisplayName("應正確產生驗證報告")
        void shouldGenerateValidationReport() throws IOException {
            Set<String> drain4jTemplates = Set.of("Test template <*>");
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "Test template <*>"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);
            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            String report = validator.generateReport(result);

            assertNotNull(report);
            assertTrue(report.contains("正確性驗證報告"));
            assertTrue(report.contains("叢集數量"));
            assertTrue(report.contains("模板相似度"));
            assertTrue(report.contains("驗證結論"));
            assertTrue(report.contains("通過") || report.contains("未通過"));
        }

        @Test
        @DisplayName("應正確處理空模板集合")
        void shouldHandleEmptyTemplateSets() throws IOException {
            Set<String> emptyTemplates = Collections.emptySet();
            String json = """
                {
                    "clusters": []
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(emptyTemplates, drain3Result);

            assertEquals(0, result.drain4jClusterCount());
            assertEquals(0, result.drain3ClusterCount());
        }
    }

    // ========== 完整整合流程測試 ==========

    @Nested
    @DisplayName("完整整合流程")
    class FullIntegrationTests {

        @Test
        @DisplayName("完整的基準測試流程應正常執行")
        void fullBenchmarkFlowShouldWork() throws IOException {
            // 步驟 1：載入合成資料
            List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(
                    TEST_TEMPLATE_COUNT, TEST_LOG_COUNT, TEST_SEED);
            assertEquals(TEST_LOG_COUNT, logs.size());

            // 步驟 2：使用 Drain4J 解析
            Set<String> drain4jTemplates = new HashSet<>();
            Map<String, Integer> drain4jAssignments = new HashMap<>();

            for (int i = 0; i < logs.size(); i++) {
                String log = logs.get(i);
                ParseResult result = engine.parse(log);

                assertNotNull(result);
                drain4jTemplates.add(result.template());
                drain4jAssignments.put("log_" + i, (int) result.clusterId());
            }

            // 步驟 3：建立模擬的 Drain3 結果（使用 Drain4J 的結果作為基準）
            StringBuilder jsonBuilder = new StringBuilder();
            jsonBuilder.append("{\"clusters\": [");

            int clusterIndex = 0;
            for (String template : drain4jTemplates) {
                if (clusterIndex > 0) {
                    jsonBuilder.append(",");
                }
                jsonBuilder.append(String.format(
                        "{\"cluster_id\": %d, \"size\": 1, \"template\": \"%s\"}",
                        clusterIndex + 1,
                        template.replace("\"", "\\\"")
                ));
                clusterIndex++;
            }
            jsonBuilder.append("]}");

            CorrectnessValidator.Drain3Result drain3Result =
                    validator.loadDrain3ResultFromString(jsonBuilder.toString());

            // 步驟 4：執行驗證
            CorrectnessValidator.ValidationResult validationResult =
                    validator.validate(drain4jTemplates, drain3Result);

            // 步驟 5：檢查結果
            assertNotNull(validationResult);
            assertEquals(drain4jTemplates.size(), validationResult.drain4jClusterCount());

            // 由於使用相同的模板，相似度應該很高
            assertTrue(validationResult.overallSimilarity() >= 0.9,
                    "使用相同來源的模板，相似度應該很高");
        }

        @Test
        @DisplayName("大量資料的整合測試")
        void largeScaleIntegrationTest() {
            int largeLogCount = 10000;
            int templateCount = 50;

            // 載入大量合成資料
            List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(
                    templateCount, largeLogCount, TEST_SEED);
            assertEquals(largeLogCount, logs.size());

            // 計時解析
            long startTime = System.currentTimeMillis();
            Set<String> templates = new HashSet<>();

            for (String log : logs) {
                ParseResult result = engine.parse(log);
                templates.add(result.template());
            }

            long elapsedTime = System.currentTimeMillis() - startTime;

            // 驗證結果
            assertTrue(templates.size() > 0);
            assertTrue(templates.size() <= templateCount * 3);

            // 效能檢查：10000 行應該在合理時間內完成（例如 10 秒）
            assertTrue(elapsedTime < 10000,
                    "解析 " + largeLogCount + " 行應在 10 秒內完成，實際花費: " + elapsedTime + "ms");
        }

        @Test
        @DisplayName("多次重置後應正常運作")
        void shouldWorkAfterMultipleResets() {
            for (int round = 0; round < 3; round++) {
                // 重置引擎
                engine.reset();
                assertEquals(0, engine.getClusterCount());

                // 產生並解析日誌
                List<String> logs = BenchmarkDataLoader.generateSyntheticLogs(5, 100, TEST_SEED + round);

                for (String log : logs) {
                    ParseResult result = engine.parse(log);
                    assertNotNull(result);
                }

                assertTrue(engine.getClusterCount() > 0);
            }
        }
    }

    // ========== 異常處理測試 ==========

    @Nested
    @DisplayName("異常處理")
    class ExceptionHandlingTests {

        @Test
        @DisplayName("載入不存在的檔案應拋出 FileNotFoundException")
        void shouldThrowFileNotFoundExceptionForMissingFile() {
            Path nonExistentFile = tempDir.resolve("nonexistent.log");

            assertThrows(FileNotFoundException.class,
                    () -> BenchmarkDataLoader.loadLogFile(nonExistentFile));
        }

        @Test
        @DisplayName("無效的 JSON 應拋出例外")
        void shouldThrowExceptionForInvalidJson() {
            String invalidJson = "{ invalid json }";

            assertThrows(IOException.class,
                    () -> validator.loadDrain3ResultFromString(invalidJson));
        }

        @Test
        @DisplayName("null 輸入應拋出 IllegalArgumentException")
        void shouldThrowIllegalArgumentExceptionForNullInput() {
            // BenchmarkDataLoader
            assertThrows(IllegalArgumentException.class,
                    () -> BenchmarkDataLoader.loadLogFile(null));

            // CorrectnessValidator
            assertThrows(IllegalArgumentException.class,
                    () -> validator.loadDrain3ResultFromString(null));

            // DrainEngine
            assertThrows(IllegalArgumentException.class,
                    () -> engine.parse(null));
        }

        @Test
        @DisplayName("空白字串 JSON 應拋出 IllegalArgumentException")
        void shouldThrowExceptionForBlankJsonString() {
            assertThrows(IllegalArgumentException.class,
                    () -> validator.loadDrain3ResultFromString("   "));
        }

        @Test
        @DisplayName("無效的合成日誌參數應拋出例外")
        void shouldThrowExceptionForInvalidSyntheticLogParams() {
            assertThrows(IllegalArgumentException.class,
                    () -> BenchmarkDataLoader.generateSyntheticLogs(0, 100));

            assertThrows(IllegalArgumentException.class,
                    () -> BenchmarkDataLoader.generateSyntheticLogs(10, -1));

            assertThrows(IllegalArgumentException.class,
                    () -> BenchmarkDataLoader.generateSyntheticLogs(-1, 100));
        }
    }

    // ========== TemplateSimilarity 整合測試 ==========

    @Nested
    @DisplayName("TemplateSimilarity 整合測試")
    class TemplateSimilarityIntegrationTests {

        @Test
        @DisplayName("相同模板的 Jaccard 相似度應為 1.0")
        void identicalTemplatesShouldHaveSimilarityOne() {
            String template = "User <*> logged in from <*>";
            double similarity = TemplateSimilarity.jaccardSimilarity(template, template);

            assertEquals(1.0, similarity, 0.001);
        }

        @Test
        @DisplayName("模板集合比較應正常運作")
        void templateCollectionComparisonShouldWork() {
            Set<String> templates1 = Set.of(
                    "User <*> logged in",
                    "Error <*> occurred"
            );
            Set<String> templates2 = Set.of(
                    "User <*> logged in",
                    "Error <*> happened"
            );

            TemplateSimilarity.CollectionComparisonStats stats =
                    TemplateSimilarity.compareCollections(templates1, templates2);

            assertNotNull(stats);
            assertEquals(2, stats.size1());
            assertEquals(2, stats.size2());
            assertTrue(stats.overallSimilarity() > 0);
            assertTrue(stats.overallSimilarity() <= 1);
        }

        @Test
        @DisplayName("應正確找到最佳匹配")
        void shouldFindBestMatches() {
            Set<String> templates1 = Set.of(
                    "User <*> logged in",
                    "Connection established"
            );
            Set<String> templates2 = Set.of(
                    "User <*> logged in successfully",
                    "Connection opened"
            );

            List<TemplateSimilarity.TemplateMatch> matches =
                    TemplateSimilarity.findBestMatches(templates1, templates2);

            assertNotNull(matches);
            assertEquals(2, matches.size());

            // 匹配應該按相似度降序排列
            for (int i = 0; i < matches.size() - 1; i++) {
                assertTrue(matches.get(i).similarity() >= matches.get(i + 1).similarity());
            }
        }

        @Test
        @DisplayName("萬用字元應正確處理")
        void wildcardsShouldBeHandledCorrectly() {
            // 不同的萬用字元格式應被正規化
            assertTrue(TemplateSimilarity.isWildcard("<*>"));
            assertTrue(TemplateSimilarity.isWildcard("<NUM>"));
            assertTrue(TemplateSimilarity.isWildcard("<IP>"));

            String normalized = TemplateSimilarity.normalizeWildcard("<NUM>");
            assertEquals("<*>", normalized);
        }
    }

    // ========== 端到端流程測試 ==========

    @Nested
    @DisplayName("端到端流程測試")
    class EndToEndTests {

        @Test
        @DisplayName("從檔案載入到驗證的完整流程")
        void completeFlowFromFileToValidation() throws IOException {
            // 建立臨時日誌檔案
            Path logFile = tempDir.resolve("test.log");
            List<String> testLogs = List.of(
                    "2024-01-01 10:00:00.123 INFO User user001 logged in from 192.168.1.100",
                    "2024-01-01 10:00:01.456 INFO User user002 logged in from 10.0.0.50",
                    "2024-01-01 10:00:02.789 ERROR Connection timeout for server db-01.internal",
                    "2024-01-01 10:00:03.012 ERROR Connection timeout for server cache-02.internal",
                    "2024-01-01 10:00:04.345 INFO User user003 logged in from 172.16.0.25"
            );
            Files.write(logFile, testLogs);

            // 載入日誌
            List<String> loadedLogs = BenchmarkDataLoader.loadLogFile(logFile);
            assertEquals(testLogs.size(), loadedLogs.size());

            // 使用 Drain4J 解析
            Set<String> templates = new HashSet<>();
            for (String log : loadedLogs) {
                ParseResult result = engine.parse(log);
                templates.add(result.template());
            }

            // 應該產生大約 2-3 個模板（登入和連線超時）
            assertTrue(templates.size() >= 1 && templates.size() <= 5,
                    "模板數量應在合理範圍: " + templates.size());

            // 建立模擬的 Drain3 結果
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 3, "template": "User <*> logged in from <*>"},
                        {"cluster_id": 2, "size": 2, "template": "Connection timeout for server <*>"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            // 驗證
            CorrectnessValidator.ValidationResult result = validator.validate(templates, drain3Result);
            assertNotNull(result);

            // 產生報告
            String report = validator.generateReport(result);
            assertNotNull(report);
            assertFalse(report.isEmpty());
        }

        @Test
        @DisplayName("壓縮檔案的完整流程")
        void completeFlowWithCompressedFile() throws IOException {
            // 建立 gzip 壓縮檔案
            Path gzFile = tempDir.resolve("test.log.gz");
            List<String> testLogs = BenchmarkDataLoader.generateSyntheticLogs(5, 50, TEST_SEED);

            try (OutputStream fos = Files.newOutputStream(gzFile);
                 GZIPOutputStream gzos = new GZIPOutputStream(fos);
                 OutputStreamWriter writer = new OutputStreamWriter(gzos, StandardCharsets.UTF_8)) {
                for (String log : testLogs) {
                    writer.write(log + "\n");
                }
            }

            // 載入壓縮檔案
            List<String> loadedLogs = BenchmarkDataLoader.loadLogFile(gzFile);
            assertEquals(testLogs.size(), loadedLogs.size());

            // 驗證可解析
            for (String log : loadedLogs) {
                ParseResult result = engine.parse(log);
                assertNotNull(result);
            }
        }

        @Test
        @DisplayName("限制行數的載入流程")
        void flowWithLineLimitation() throws IOException {
            // 建立較大的日誌檔案
            Path logFile = tempDir.resolve("large.log");
            List<String> allLogs = BenchmarkDataLoader.generateSyntheticLogs(10, 1000, TEST_SEED);
            Files.write(logFile, allLogs);

            // 只載入前 100 行
            List<String> limitedLogs = BenchmarkDataLoader.loadLogFile(logFile, 100);
            assertEquals(100, limitedLogs.size());

            // 驗證前 100 行與原始資料一致
            for (int i = 0; i < 100; i++) {
                assertEquals(allLogs.get(i), limitedLogs.get(i));
            }
        }
    }
}
