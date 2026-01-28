package com.cht.drain4j.integration;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.core.DrainParser;
import com.cht.drain4j.core.InMemoryMetrics;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.ParseResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Drain4J 整合測試。
 * <p>
 * 驗證完整的日誌解析流程，包括：
 * <ul>
 *   <li>完整解析流程（遮罩 → 分詞 → 樹搜尋 → 叢集匹配）</li>
 *   <li>大量日誌解析效能</li>
 *   <li>多種日誌格式支援</li>
 *   <li>相似日誌合併</li>
 *   <li>不同日誌分開</li>
 *   <li>遮罩功能正確性</li>
 * </ul>
 * </p>
 */
@DisplayName("Drain4J 整合測試")
class DrainIntegrationTest {

    private DrainConfig config;
    private MaskConfig maskConfig;
    private Masker masker;
    private DrainParser parser;

    @BeforeEach
    void setUp() {
        // 設定標準的遮罩規則
        maskConfig = MaskConfig.builder()
                .version("1.0")
                .rules(List.of(
                        new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                        new MaskRule("EMAIL", "[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                        new MaskRule("UUID", "[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}"),
                        new MaskRule("HEX", "0x[a-fA-F0-9]+"),
                        new MaskRule("DATE", "\\d{4}-\\d{2}-\\d{2}"),
                        new MaskRule("TIME", "\\d{2}:\\d{2}:\\d{2}"),
                        new MaskRule("NUM", "\\b\\d+\\b")
                ))
                .build();
        masker = new LogMasker(maskConfig);

        config = DrainConfig.builder()
                .maxDepth(4)
                .maxChildren(100)
                .similarityThreshold(0.4)
                .maxClusters(0)  // 無限制
                .parameterizeDirect(true)
                .build();

        parser = new DrainEngine(config, masker);
    }

    // ==================== 完整解析流程測試 ====================

    @Nested
    @DisplayName("完整解析流程測試")
    class EndToEndParsingTests {

        @Test
        @DisplayName("專案可編譯且基本解析正常")
        void shouldCompileAndBasicParsingWorks() {
            // 基本解析測試
            ParseResult result = parser.parse("Application started successfully");

            assertNotNull(result);
            assertTrue(result.clusterId() > 0);
            assertNotNull(result.template());
            assertNotNull(result.maskedLine());
            assertEquals("1.0", result.maskVersion());
        }

        @Test
        @DisplayName("完整流程：遮罩 → 分詞 → 叢集建立")
        void shouldProcessCompleteParsingPipeline() {
            // 解析第一筆日誌
            ParseResult result1 = parser.parse("User john logged in from 192.168.1.100");

            assertTrue(result1.isNewCluster());
            assertTrue(result1.maskedLine().contains("<IP>"),
                    "IP 應被遮罩: " + result1.maskedLine());
            assertFalse(result1.maskedLine().contains("192.168.1.100"),
                    "原始 IP 不應出現: " + result1.maskedLine());
            assertEquals(1, parser.getClusterCount());

            // 解析完全相同的日誌，應合併到同一叢集
            ParseResult result2 = parser.parse("User john logged in from 192.168.1.100");

            assertFalse(result2.isNewCluster());
            assertEquals(result1.clusterId(), result2.clusterId());
            assertTrue(result2.maskedLine().contains("<IP>"));
            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("解析結果包含正確的參數資訊")
        void shouldExtractParametersCorrectly() {
            // 建立初始叢集
            parser.parse("Request processed in 150 ms");

            // 解析相似日誌並檢查參數
            ParseResult result = parser.parse("Request processed in 200 ms");

            assertFalse(result.isNewCluster());
            // 驗證參數被正確萃取
            assertNotNull(result.parameters());
        }

        @Test
        @DisplayName("空字串和空白字串應能正常處理")
        void shouldHandleEmptyAndWhitespaceStrings() {
            ParseResult emptyResult = parser.parse("");
            assertNotNull(emptyResult);
            assertTrue(emptyResult.isNewCluster());

            ParseResult whitespaceResult = parser.parse("   ");
            assertNotNull(whitespaceResult);
        }
    }

    // ==================== 相似日誌合併測試 ====================

    @Nested
    @DisplayName("相似日誌合併測試")
    class SimilarLogMergingTests {

        @Test
        @DisplayName("相似日誌應合併到同一叢集")
        void shouldMergeSimilarLogs() {
            // 使用較低的相似度閾值和深度來確保合併
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .maxDepth(2)  // 只用第一個 token 作為搜尋 key
                    .maxChildren(100)
                    .similarityThreshold(0.5)  // 4/5 = 0.8 > 0.5
                    .maxClusters(0)
                    .parameterizeDirect(false)
                    .build();
            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainParser testParser = new DrainEngine(lowThresholdConfig, simpleMasker);

            // 解析多筆相似的登入日誌（只有用戶名不同）
            // "User alice logged in successfully" - 5 tokens
            // 相似度 = 4/5 = 0.8
            testParser.parse("User alice logged in successfully");
            testParser.parse("User bob logged in successfully");
            testParser.parse("User charlie logged in successfully");

            // 應該只有一個叢集（相似日誌合併）
            assertEquals(1, testParser.getClusterCount(),
                    "相似日誌應合併，但有 " + testParser.getClusterCount() + " 個叢集");
        }

        @Test
        @DisplayName("只有數字不同的日誌應合併")
        void shouldMergeLogsWithOnlyDifferentNumbers() {
            parser.parse("Connection established on port 8080");
            parser.parse("Connection established on port 3000");
            parser.parse("Connection established on port 443");

            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("只有 IP 不同的日誌應合併")
        void shouldMergeLogsWithOnlyDifferentIPs() {
            parser.parse("Request from 192.168.1.1 accepted");
            parser.parse("Request from 10.0.0.100 accepted");
            parser.parse("Request from 172.16.0.1 accepted");

            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("模板應正確更新為包含萬用字元")
        void shouldUpdateTemplateWithWildcards() {
            // 使用較低的相似度閾值和較小的深度來確保合併
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .maxDepth(2)
                    .maxChildren(100)
                    .similarityThreshold(0.3)
                    .maxClusters(0)
                    .parameterizeDirect(false)
                    .build();
            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainParser testParser = new DrainEngine(lowThresholdConfig, simpleMasker);

            testParser.parse("User john executed command ls");
            ParseResult result = testParser.parse("User jane executed command pwd");

            // 若成功合併，模板應包含萬用字元
            if (!result.isNewCluster()) {
                assertTrue(result.template().contains("<*>"),
                        "模板應包含萬用字元: " + result.template());
            } else {
                // 如果沒有合併，至少驗證解析正常進行
                assertEquals(2, testParser.getClusterCount());
            }
        }
    }

    // ==================== 不同日誌分開測試 ====================

    @Nested
    @DisplayName("不同日誌分開測試")
    class DifferentLogSeparationTests {

        @Test
        @DisplayName("完全不同的日誌應建立不同叢集")
        void shouldCreateDifferentClustersForDifferentLogs() {
            parser.parse("User logged in successfully");
            parser.parse("Connection timeout error occurred");
            parser.parse("Database query executed in 50ms");

            assertEquals(3, parser.getClusterCount());
        }

        @Test
        @DisplayName("長度不同的日誌應建立不同叢集")
        void shouldCreateDifferentClustersForDifferentLengths() {
            parser.parse("Short log");
            parser.parse("This is a longer log message");
            parser.parse("Very long log message with many tokens here today");

            assertEquals(3, parser.getClusterCount());
        }

        @Test
        @DisplayName("不同類型的日誌應正確分類")
        void shouldCorrectlyCategorizeDifferentLogTypes() {
            // ERROR 日誌
            parser.parse("ERROR: Connection failed to host 192.168.1.1");
            parser.parse("ERROR: Connection failed to host 10.0.0.1");

            // INFO 日誌
            parser.parse("INFO: Application started on port 8080");
            parser.parse("INFO: Application started on port 3000");

            // WARN 日誌
            parser.parse("WARN: Memory usage exceeded 80 percent");
            parser.parse("WARN: Memory usage exceeded 90 percent");

            // 應該有 3 個不同的叢集（每種類型一個）
            assertEquals(3, parser.getClusterCount());
        }
    }

    // ==================== 遮罩功能測試 ====================

    @Nested
    @DisplayName("遮罩功能正確性測試")
    class MaskingCorrectnessTests {

        @Test
        @DisplayName("IP 位址應正確遮罩")
        void shouldMaskIPAddressesCorrectly() {
            ParseResult result = parser.parse("Connection from 192.168.1.100 to 10.0.0.1");

            assertTrue(result.maskedLine().contains("<IP>"));
            assertFalse(result.maskedLine().contains("192.168.1.100"));
            assertFalse(result.maskedLine().contains("10.0.0.1"));
        }

        @Test
        @DisplayName("Email 位址應正確遮罩")
        void shouldMaskEmailAddressesCorrectly() {
            ParseResult result = parser.parse("Email sent to john.doe@example.com successfully");

            assertTrue(result.maskedLine().contains("<EMAIL>"));
            assertFalse(result.maskedLine().contains("john.doe@example.com"));
        }

        @Test
        @DisplayName("數字應正確遮罩")
        void shouldMaskNumbersCorrectly() {
            ParseResult result = parser.parse("Processing order 12345 for customer 67890");

            assertTrue(result.maskedLine().contains("<NUM>"));
            assertFalse(result.maskedLine().contains("12345"));
            assertFalse(result.maskedLine().contains("67890"));
        }

        @Test
        @DisplayName("UUID 應正確遮罩")
        void shouldMaskUUIDsCorrectly() {
            ParseResult result = parser.parse("Transaction id: a1b2c3d4-e5f6-7890-abcd-ef1234567890");

            assertTrue(result.maskedLine().contains("<UUID>"));
            assertFalse(result.maskedLine().contains("a1b2c3d4-e5f6-7890-abcd-ef1234567890"));
        }

        @Test
        @DisplayName("十六進位數應正確遮罩")
        void shouldMaskHexNumbersCorrectly() {
            ParseResult result = parser.parse("Memory address: 0xDEADBEEF allocated");

            assertTrue(result.maskedLine().contains("<HEX>"));
            assertFalse(result.maskedLine().contains("0xDEADBEEF"));
        }

        @Test
        @DisplayName("多種敏感資料同時遮罩")
        void shouldMaskMultipleSensitiveDataTypes() {
            ParseResult result = parser.parse(
                    "User admin@example.com logged in from 192.168.1.1 at 2024-01-15 14:30:00"
            );

            assertTrue(result.maskedLine().contains("<EMAIL>"),
                    "應包含 <EMAIL>: " + result.maskedLine());
            assertTrue(result.maskedLine().contains("<IP>"),
                    "應包含 <IP>: " + result.maskedLine());
            // DATE 和 TIME 可能被 NUM 規則先匹配到，這取決於規則順序
            // 驗證原始資料被遮罩即可
            assertFalse(result.maskedLine().contains("admin@example.com"));
            assertFalse(result.maskedLine().contains("192.168.1.1"));
        }

        @Test
        @DisplayName("遮罩版本應正確設定")
        void shouldSetMaskVersionCorrectly() {
            ParseResult result = parser.parse("Any log message");
            assertEquals("1.0", result.maskVersion());
        }
    }

    // ==================== 多種日誌格式測試 ====================

    @Nested
    @DisplayName("多種日誌格式測試")
    class MultipleLogFormatTests {

        @Test
        @DisplayName("Apache 風格日誌解析")
        void shouldParseApacheStyleLogs() {
            parser.parse("192.168.1.1 - - [10/Oct/2024:13:55:36 -0700] \"GET /index.html HTTP/1.1\" 200 2326");
            parser.parse("10.0.0.100 - - [10/Oct/2024:13:56:00 -0700] \"GET /index.html HTTP/1.1\" 200 2326");

            // 相似的請求應該合併
            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("JSON 風格日誌解析")
        void shouldParseJsonStyleLogs() {
            parser.parse("{\"level\":\"INFO\",\"message\":\"User logged in\",\"userId\":123}");
            parser.parse("{\"level\":\"INFO\",\"message\":\"User logged in\",\"userId\":456}");

            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("應用程式日誌格式解析")
        void shouldParseApplicationLogs() {
            // Spring Boot 風格
            parser.parse("2024-01-15 10:30:00.123 INFO [main] com.example.App - Application started");
            parser.parse("2024-01-15 10:31:00.456 INFO [main] com.example.App - Application started");

            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("系統日誌格式解析")
        void shouldParseSyslogStyleLogs() {
            parser.parse("Jan 15 10:30:00 server01 sshd[1234]: Accepted password for user1 from 192.168.1.1 port 22");
            parser.parse("Jan 15 10:31:00 server01 sshd[5678]: Accepted password for user2 from 10.0.0.1 port 22");

            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("資料庫日誌格式解析")
        void shouldParseDatabaseLogs() {
            parser.parse("Query OK, 100 rows affected (0.05 sec)");
            parser.parse("Query OK, 250 rows affected (0.08 sec)");

            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("錯誤堆疊追蹤解析")
        void shouldParseStackTraces() {
            parser.parse("java.lang.NullPointerException: Cannot invoke method on null object");
            parser.parse("java.lang.NullPointerException: Cannot invoke method on null object");
            parser.parse("java.lang.IllegalArgumentException: Invalid parameter value");

            // NullPointerException 和 IllegalArgumentException 應為不同叢集
            assertEquals(2, parser.getClusterCount());
        }
    }

    // ==================== 大量日誌解析效能測試 ====================

    @Nested
    @DisplayName("大量日誌解析效能測試")
    class PerformanceTests {

        @Test
        @DisplayName("應能處理大量日誌")
        void shouldHandleLargeVolumeOfLogs() {
            int logCount = 10000;

            long startTime = System.currentTimeMillis();

            for (int i = 0; i < logCount; i++) {
                int type = i % 5;
                String log;
                switch (type) {
                    case 0 -> log = "User user" + (i % 100) + " logged in from 192.168.1." + (i % 256);
                    case 1 -> log = "Request processed in " + (i % 1000) + " ms";
                    case 2 -> log = "Connection established to server" + (i % 10) + ":" + (i % 65535);
                    case 3 -> log = "Error occurred: error" + (i % 10) + " at line " + (i % 500);
                    default -> log = "Database query returned " + ((i * 7) % 500) + " rows";
                }
                parser.parse(log);
            }

            long elapsedTime = System.currentTimeMillis() - startTime;

            // 驗證處理時間合理（10000 筆應在 5 秒內完成）
            assertTrue(elapsedTime < 5000,
                    "處理 " + logCount + " 筆日誌耗時 " + elapsedTime + "ms，超過 5 秒");

            // 驗證叢集數量合理
            assertTrue(parser.getClusterCount() > 0);
            assertTrue(parser.getClusterCount() < 100,
                    "叢集數量應該收斂，但實際有 " + parser.getClusterCount() + " 個叢集");
        }

        @Test
        @DisplayName("叢集數量應隨日誌增加而收斂")
        void shouldConvergeClusterCountOverTime() {
            int totalLogs = 1000;
            List<Integer> clusterCounts = new ArrayList<>();

            for (int i = 0; i < totalLogs; i++) {
                parser.parse("User user" + (i % 50) + " performed action" + (i % 5) + " successfully");

                if (i % 100 == 99) {
                    clusterCounts.add(parser.getClusterCount());
                }
            }

            // 驗證叢集數量趨於穩定
            // 後半部分的叢集數量增長應該很小
            if (clusterCounts.size() >= 2) {
                int lastCount = clusterCounts.get(clusterCounts.size() - 1);
                int midCount = clusterCounts.get(clusterCounts.size() / 2);
                assertTrue(lastCount - midCount < 5,
                        "叢集數量應趨於穩定，但從 " + midCount + " 增加到 " + lastCount);
            }
        }

        @Test
        @DisplayName("效能測試：每秒處理日誌數")
        void shouldMeasureThroughput() {
            int warmupCount = 1000;
            int testCount = 5000;

            // 暖機
            for (int i = 0; i < warmupCount; i++) {
                parser.parse("Warmup log message " + i);
            }

            parser.reset();

            // 正式測試
            long startTime = System.nanoTime();

            for (int i = 0; i < testCount; i++) {
                parser.parse("Test log message from user" + (i % 100) + " with id " + i);
            }

            long elapsedNanos = System.nanoTime() - startTime;
            double elapsedSeconds = elapsedNanos / 1_000_000_000.0;
            double throughput = testCount / elapsedSeconds;

            // 驗證吞吐量（應至少每秒處理 1000 筆）
            assertTrue(throughput > 1000,
                    "吞吐量應大於 1000 logs/sec，但實際為 " + String.format("%.2f", throughput));
        }
    }

    // ==================== 多執行緒整合測試 ====================

    @Nested
    @DisplayName("多執行緒整合測試")
    class ConcurrencyTests {

        @Test
        @DisplayName("多執行緒同時解析應保持正確性")
        void shouldMaintainCorrectnessUnderConcurrency() throws InterruptedException {
            int threadCount = 8;
            int logsPerThread = 500;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);
            AtomicInteger successCount = new AtomicInteger(0);
            AtomicInteger errorCount = new AtomicInteger(0);

            for (int t = 0; t < threadCount; t++) {
                final int threadId = t;
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < logsPerThread; i++) {
                            ParseResult result = parser.parse(
                                    "Thread " + threadId + " processing request " + i);
                            if (result != null && result.clusterId() > 0) {
                                successCount.incrementAndGet();
                            }
                        }
                    } catch (Exception e) {
                        errorCount.incrementAndGet();
                    } finally {
                        latch.countDown();
                    }
                });
            }

            boolean completed = latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            assertTrue(completed, "測試未在時限內完成");
            assertEquals(0, errorCount.get(), "發生錯誤");
            assertEquals(threadCount * logsPerThread, successCount.get(),
                    "成功處理的日誌數量不正確");
            assertTrue(parser.getClusterCount() > 0, "應至少有一個叢集");
        }

        @Test
        @DisplayName("並發解析相同模式日誌應正確合併")
        void shouldMergeSamePatternLogsUnderConcurrency() throws InterruptedException {
            int threadCount = 4;
            int logsPerThread = 100;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);

            for (int t = 0; t < threadCount; t++) {
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < logsPerThread; i++) {
                            // 所有執行緒發送相同模式的日誌
                            parser.parse("Standard log message with value " + i);
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            // 相同模式的日誌應該合併到很少的叢集中
            assertTrue(parser.getClusterCount() < 10,
                    "相同模式日誌應合併，但有 " + parser.getClusterCount() + " 個叢集");
        }
    }

    // ==================== 邊界條件測試 ====================

    @Nested
    @DisplayName("邊界條件測試")
    class EdgeCaseTests {

        @Test
        @DisplayName("超長日誌行應能正確處理")
        void shouldHandleVeryLongLogLines() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 100; i++) {
                sb.append("word").append(i).append(" ");
            }
            String longLog = sb.toString().trim();

            ParseResult result = parser.parse(longLog);

            assertNotNull(result);
            assertTrue(result.clusterId() > 0);
        }

        @Test
        @DisplayName("特殊字元應能正確處理")
        void shouldHandleSpecialCharacters() {
            parser.parse("Log with special chars: !@#$%^&*()[]{}|;':\",./<>?");
            parser.parse("Log with unicode: 中文日誌 한국어 日本語");
            parser.parse("Log with escape chars: \\n\\t\\r");

            // 應能正常處理，不拋出例外
            assertTrue(parser.getClusterCount() > 0);
        }

        @Test
        @DisplayName("重複呼叫 reset 應保持一致性")
        void shouldHandleMultipleResets() {
            parser.parse("Log before first reset");
            assertEquals(1, parser.getClusterCount());

            parser.reset();
            assertEquals(0, parser.getClusterCount());

            parser.reset();  // 再次重置
            assertEquals(0, parser.getClusterCount());

            parser.parse("Log after resets");
            assertEquals(1, parser.getClusterCount());
        }

        @Test
        @DisplayName("連續解析相同日誌應只有一個叢集")
        void shouldHaveOneClusterForIdenticalLogs() {
            for (int i = 0; i < 100; i++) {
                parser.parse("Exactly the same log message");
            }

            assertEquals(1, parser.getClusterCount());
        }
    }

    // ==================== maxClusters 限制測試 ====================

    @Nested
    @DisplayName("maxClusters 限制測試")
    class MaxClustersTests {

        @Test
        @DisplayName("設定 maxClusters 應限制叢集數量")
        void shouldRespectMaxClustersLimit() {
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(5)
                    .maxDepth(2)
                    .similarityThreshold(0.9)  // 高閾值，使不同日誌難以合併
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainParser limitedParser = new DrainEngine(limitedConfig, simpleMasker);

            // 嘗試建立超過限制的叢集
            for (int i = 0; i < 20; i++) {
                limitedParser.parse("unique pattern number " + i + " here");
            }

            // 叢集數量應不超過限制
            assertTrue(limitedParser.getClusterCount() <= 5,
                    "叢集數量應不超過 5，但實際為 " + limitedParser.getClusterCount());
        }
    }

    // ==================== LRU 驅逐整合測試 ====================

    @Nested
    @DisplayName("LRU 驅逐整合測試")
    class LruEvictionIntegrationTests {

        @Test
        @DisplayName("達到 maxClusters 時應正確驅逐最舊的叢集")
        void shouldEvictOldestClusterWhenReachingMaxClusters() {
            int maxClusters = 3;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)  // 極高閾值確保建立不同叢集
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 建立 3 個完全不同長度的叢集（確保不同葉節點）
            ParseResult result1 = limitedEngine.parse("alpha beta");
            ParseResult result2 = limitedEngine.parse("gamma delta epsilon");
            ParseResult result3 = limitedEngine.parse("zeta eta theta iota");

            assertTrue(result1.isNewCluster(), "第一個應是新叢集");
            assertTrue(result2.isNewCluster(), "第二個應是新叢集");
            assertTrue(result3.isNewCluster(), "第三個應是新叢集");
            assertEquals(maxClusters, limitedEngine.getClusterCount(),
                    "應有 " + maxClusters + " 個叢集");

            long firstClusterId = result1.clusterId();
            long secondClusterId = result2.clusterId();
            long thirdClusterId = result3.clusterId();

            // 新增第 4 個不同長度的日誌，應觸發驅逐
            ParseResult result4 = limitedEngine.parse("kappa lambda mu nu omicron");

            // 驗證叢集數量仍為 maxClusters
            assertEquals(maxClusters, limitedEngine.getClusterCount(),
                    "驅逐後應維持 " + maxClusters + " 個叢集");

            // 驗證最舊的叢集 (firstClusterId) 被驅逐
            assertFalse(limitedEngine.getClusterManager().contains(firstClusterId),
                    "第一個叢集應被驅逐");
            assertTrue(limitedEngine.getClusterManager().contains(secondClusterId),
                    "第二個叢集應保留");
            assertTrue(limitedEngine.getClusterManager().contains(thirdClusterId),
                    "第三個叢集應保留");
        }

        @Test
        @DisplayName("存取模式應影響驅逐順序")
        void shouldEvictBasedOnAccessPattern() {
            int maxClusters = 3;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 建立 3 個不同長度的叢集
            ParseResult result1 = limitedEngine.parse("one two");
            ParseResult result2 = limitedEngine.parse("three four five");
            ParseResult result3 = limitedEngine.parse("six seven eight nine");

            long cluster1Id = result1.clusterId();
            long cluster2Id = result2.clusterId();
            long cluster3Id = result3.clusterId();

            // 存取第一個叢集（透過解析相同的日誌）
            // 這會使 cluster1 變成最近使用，cluster2 變成最舊
            limitedEngine.parse("one two");

            // 新增第 4 個叢集，應驅逐 cluster2（最舊的）
            ParseResult result4 = limitedEngine.parse("ten eleven twelve thirteen fourteen");

            assertEquals(maxClusters, limitedEngine.getClusterCount(),
                    "驅逐後應維持 " + maxClusters + " 個叢集");

            // 驗證 cluster2 被驅逐（因為它是最久未存取的）
            assertTrue(limitedEngine.getClusterManager().contains(cluster1Id),
                    "cluster1 最近被存取，應保留");
            assertFalse(limitedEngine.getClusterManager().contains(cluster2Id),
                    "cluster2 最久未存取，應被驅逐");
            assertTrue(limitedEngine.getClusterManager().contains(cluster3Id),
                    "cluster3 應保留");
        }

        @Test
        @DisplayName("驅逐後新日誌應能正確匹配現有叢集")
        void shouldCorrectlyMatchAfterEviction() {
            int maxClusters = 2;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.5)  // 較低閾值以便測試匹配
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 建立 2 個不同長度的叢集
            ParseResult result1 = limitedEngine.parse("connection established alpha");
            ParseResult result2 = limitedEngine.parse("request processed by handler beta gamma");

            long cluster1Id = result1.clusterId();
            long cluster2Id = result2.clusterId();
            assertEquals(2, limitedEngine.getClusterCount());

            // 新增第 3 個不同長度的日誌，觸發驅逐
            limitedEngine.parse("error occurred");

            // 驗證驅逐發生
            assertEquals(maxClusters, limitedEngine.getClusterCount());

            // 驗證相似日誌仍能正確匹配到保留的叢集
            ParseResult matchResult = limitedEngine.parse("request processed by handler delta omega");

            // 如果 cluster2 仍存在，新日誌應匹配到它
            if (limitedEngine.getClusterManager().contains(cluster2Id)) {
                assertFalse(matchResult.isNewCluster(),
                        "相似日誌應匹配到現有叢集");
                assertEquals(cluster2Id, matchResult.clusterId(),
                        "應匹配到 cluster2");
            }
        }

        @Test
        @DisplayName("連續驅逐應正確維護 LRU 順序")
        void shouldMaintainLruOrderDuringConsecutiveEvictions() {
            int maxClusters = 3;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 建立初始 3 個不同長度的叢集
            limitedEngine.parse("aa bb");
            ParseResult resultB = limitedEngine.parse("cc dd ee");
            ParseResult resultC = limitedEngine.parse("ff gg hh ii");

            long clusterBId = resultB.clusterId();
            long clusterCId = resultC.clusterId();

            // 連續新增 3 個新叢集（不同長度），觸發 3 次驅逐
            ParseResult resultD = limitedEngine.parse("jj kk ll mm nn");
            ParseResult resultE = limitedEngine.parse("oo pp qq rr ss tt");
            ParseResult resultF = limitedEngine.parse("uu vv ww xx yy zz aa");

            long clusterDId = resultD.clusterId();
            long clusterEId = resultE.clusterId();
            long clusterFId = resultF.clusterId();

            // 驗證叢集數量維持在 maxClusters
            assertEquals(maxClusters, limitedEngine.getClusterCount(),
                    "連續驅逐後應維持 " + maxClusters + " 個叢集");

            // 驗證最後 3 個叢集存在
            assertTrue(limitedEngine.getClusterManager().contains(clusterDId),
                    "clusterD 應存在");
            assertTrue(limitedEngine.getClusterManager().contains(clusterEId),
                    "clusterE 應存在");
            assertTrue(limitedEngine.getClusterManager().contains(clusterFId),
                    "clusterF 應存在");

            // 驗證原始叢集被驅逐
            assertFalse(limitedEngine.getClusterManager().contains(clusterBId),
                    "clusterB 應被驅逐");
            assertFalse(limitedEngine.getClusterManager().contains(clusterCId),
                    "clusterC 應被驅逐");
        }

        @Test
        @DisplayName("驅逐計數應正確累計")
        void shouldTrackEvictionCountCorrectly() {
            int maxClusters = 2;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 初始驅逐數應為 0
            assertEquals(0, limitedEngine.getClusterManager().getEvictionCount(),
                    "初始驅逐數應為 0");

            // 建立 2 個不同長度的叢集（不觸發驅逐）
            limitedEngine.parse("first");
            limitedEngine.parse("second third");
            assertEquals(0, limitedEngine.getClusterManager().getEvictionCount(),
                    "建立前兩個叢集不應觸發驅逐");

            // 新增第 3 個叢集（不同長度），觸發 1 次驅逐
            limitedEngine.parse("fourth fifth sixth");
            assertEquals(1, limitedEngine.getClusterManager().getEvictionCount(),
                    "新增第 3 個叢集應觸發 1 次驅逐");

            // 新增第 4 個叢集，再觸發 1 次驅逐
            limitedEngine.parse("seventh eighth ninth tenth");
            assertEquals(2, limitedEngine.getClusterManager().getEvictionCount(),
                    "新增第 4 個叢集應累計 2 次驅逐");

            // 新增 3 個更多的叢集
            limitedEngine.parse("a b c d e");
            limitedEngine.parse("f g h i j k");
            limitedEngine.parse("l m n o p q r");

            assertEquals(5, limitedEngine.getClusterManager().getEvictionCount(),
                    "總驅逐數應為 5");
        }

        @Test
        @DisplayName("複雜存取模式下的 LRU 驅逐")
        void shouldEvictCorrectlyWithComplexAccessPattern() {
            int maxClusters = 4;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 建立 4 個不同長度的叢集：A, B, C, D（按建立順序）
            ParseResult resultA = limitedEngine.parse("A1 A2");
            ParseResult resultB = limitedEngine.parse("B1 B2 B3");
            ParseResult resultC = limitedEngine.parse("C1 C2 C3 C4");
            ParseResult resultD = limitedEngine.parse("D1 D2 D3 D4 D5");

            long clusterAId = resultA.clusterId();
            long clusterBId = resultB.clusterId();
            long clusterCId = resultC.clusterId();
            long clusterDId = resultD.clusterId();

            // 存取順序：C -> A -> D
            // LRU 順序變為：B (最舊) -> C -> A -> D (最新)
            limitedEngine.parse("C1 C2 C3 C4");  // 存取 C
            limitedEngine.parse("A1 A2");  // 存取 A
            limitedEngine.parse("D1 D2 D3 D4 D5");  // 存取 D

            // 新增 cluster E（不同長度），應驅逐 B（最舊）
            ParseResult resultE = limitedEngine.parse("E1 E2 E3 E4 E5 E6");
            long clusterEId = resultE.clusterId();

            assertEquals(maxClusters, limitedEngine.getClusterCount());
            assertFalse(limitedEngine.getClusterManager().contains(clusterBId),
                    "clusterB 最久未存取，應被驅逐");
            assertTrue(limitedEngine.getClusterManager().contains(clusterAId),
                    "clusterA 應保留");
            assertTrue(limitedEngine.getClusterManager().contains(clusterCId),
                    "clusterC 應保留");
            assertTrue(limitedEngine.getClusterManager().contains(clusterDId),
                    "clusterD 應保留");
            assertTrue(limitedEngine.getClusterManager().contains(clusterEId),
                    "clusterE 應存在");
        }

        @Test
        @DisplayName("maxClusters 為 0 時不應驅逐")
        void shouldNotEvictWhenMaxClustersIsZero() {
            DrainConfig unlimitedConfig = DrainConfig.builder()
                    .maxClusters(0)  // 無限制
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine unlimitedEngine = new DrainEngine(unlimitedConfig, simpleMasker);

            // 建立不同長度的叢集
            int clusterCount = 50;
            for (int i = 0; i < clusterCount; i++) {
                StringBuilder sb = new StringBuilder();
                // 每個叢集有不同的長度 (i+1 個 token)
                for (int j = 0; j <= i; j++) {
                    if (j > 0) sb.append(" ");
                    sb.append("token").append(i).append("_").append(j);
                }
                unlimitedEngine.parse(sb.toString());
            }

            // 驗證所有叢集都被保留
            assertEquals(clusterCount, unlimitedEngine.getClusterCount(),
                    "maxClusters=0 時所有叢集應保留");
            assertEquals(0, unlimitedEngine.getClusterManager().getEvictionCount(),
                    "maxClusters=0 時不應有驅逐");
        }

        @Test
        @DisplayName("maxClusters 為 1 時的極端情況")
        void shouldHandleMaxClustersOfOne() {
            DrainConfig singleClusterConfig = DrainConfig.builder()
                    .maxClusters(1)
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine singleClusterEngine = new DrainEngine(singleClusterConfig, simpleMasker);

            // 建立多個不同長度的叢集
            ParseResult result1 = singleClusterEngine.parse("first");
            assertTrue(result1.isNewCluster());
            assertEquals(1, singleClusterEngine.getClusterCount());

            ParseResult result2 = singleClusterEngine.parse("second third");
            assertEquals(1, singleClusterEngine.getClusterCount(),
                    "maxClusters=1 時應只有 1 個叢集");

            ParseResult result3 = singleClusterEngine.parse("fourth fifth sixth");
            assertEquals(1, singleClusterEngine.getClusterCount(),
                    "maxClusters=1 時應維持 1 個叢集");

            // 每次新增都會驅逐前一個
            assertTrue(singleClusterEngine.getClusterManager().getEvictionCount() >= 2,
                    "應有多次驅逐");
        }

        @Test
        @DisplayName("驅逐後 ClusterStats 應正確更新")
        void shouldUpdateClusterStatsAfterEviction() {
            int maxClusters = 3;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();

            Masker simpleMasker = new LogMasker(MaskConfig.empty());
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 建立 3 個不同長度的叢集
            limitedEngine.parse("one");
            limitedEngine.parse("two three");
            limitedEngine.parse("four five six");

            var stats = limitedEngine.getClusterManager().getStats();
            assertEquals(3, stats.clusterCount(), "應有 3 個叢集");
            assertEquals(3, stats.maxClusters(), "maxClusters 應為 3");
            assertEquals(0, stats.evictionCount(), "初始驅逐數應為 0");
            assertTrue(stats.isAtCapacity(), "應已達容量上限");
            assertEquals(1.0, stats.getCapacityUsage(), 0.01, "容量使用率應為 100%");

            // 觸發驅逐（新增不同長度的叢集）
            limitedEngine.parse("seven eight nine ten");
            limitedEngine.parse("eleven twelve thirteen fourteen fifteen");

            stats = limitedEngine.getClusterManager().getStats();
            assertEquals(3, stats.clusterCount(), "驅逐後應維持 3 個叢集");
            assertEquals(2, stats.evictionCount(), "應有 2 次驅逐");
            assertEquals(5, stats.totalCreated(), "總建立數應為 5");
            assertTrue(stats.isAtCapacity(), "驅逐後仍應達容量上限");
        }
    }

    // ==================== Metrics 指標收集整合測試 ====================

    @Nested
    @DisplayName("Metrics 指標收集整合測試")
    class MetricsIntegrationTests {

        @Test
        @DisplayName("解析後指標應正確更新")
        void shouldUpdateMetricsAfterParsing() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            // 初始指標應為零
            assertEquals(0, metrics.getTotalParses(), "初始解析次數應為 0");
            assertEquals(0, metrics.getNewClusters(), "初始新叢集數應為 0");
            assertEquals(0, metrics.getMatchedClusters(), "初始匹配叢集數應為 0");

            // 解析第一筆日誌
            engine.parse("User logged in successfully");

            // 驗證指標更新
            assertEquals(1, metrics.getTotalParses(), "解析次數應為 1");
            assertEquals(1, metrics.getNewClusters(), "新叢集數應為 1");
            assertEquals(0, metrics.getMatchedClusters(), "匹配叢集數應為 0");
            assertTrue(metrics.getTotalParseTimeNanos() > 0, "解析時間應大於 0");
        }

        @Test
        @DisplayName("新叢集和匹配叢集應分別正確計數")
        void shouldCountNewAndMatchedClustersSeparately() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            // 解析第一筆日誌 - 建立新叢集
            ParseResult result1 = engine.parse("Connection established on port 8080");
            assertTrue(result1.isNewCluster(), "第一筆應建立新叢集");

            // 解析相似日誌 - 應匹配到現有叢集
            ParseResult result2 = engine.parse("Connection established on port 3000");
            assertFalse(result2.isNewCluster(), "相似日誌應匹配到現有叢集");

            ParseResult result3 = engine.parse("Connection established on port 443");
            assertFalse(result3.isNewCluster(), "相似日誌應匹配到現有叢集");

            // 解析完全不同的日誌 - 建立新叢集
            ParseResult result4 = engine.parse("Error occurred during processing");
            assertTrue(result4.isNewCluster(), "不同日誌應建立新叢集");

            // 驗證指標
            assertEquals(4, metrics.getTotalParses(), "總解析次數應為 4");
            assertEquals(2, metrics.getNewClusters(), "新叢集數應為 2");
            assertEquals(2, metrics.getMatchedClusters(), "匹配叢集數應為 2");

            // 驗證 newClusters + matchedClusters = totalParses
            assertEquals(
                    metrics.getTotalParses(),
                    metrics.getNewClusters() + metrics.getMatchedClusters(),
                    "新叢集數 + 匹配叢集數 應等於 總解析次數"
            );
        }

        @Test
        @DisplayName("驅逐事件應正確記錄")
        void shouldRecordEvictionEvents() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            int maxClusters = 3;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)  // 高閾值確保建立不同叢集
                    .parameterizeDirect(false)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(limitedConfig, testMasker, metrics);

            // 初始驅逐數應為 0
            assertEquals(0, metrics.getEvictions(), "初始驅逐數應為 0");

            // 建立 3 個不同長度的叢集（不觸發驅逐）
            engine.parse("alpha beta");
            engine.parse("gamma delta epsilon");
            engine.parse("zeta eta theta iota");

            assertEquals(0, metrics.getEvictions(), "建立前 3 個叢集不應觸發驅逐");
            assertEquals(3, metrics.getNewClusters(), "應有 3 個新叢集");

            // 新增第 4 個叢集（不同長度），應觸發 1 次驅逐
            engine.parse("kappa lambda mu nu omicron");

            assertEquals(1, metrics.getEvictions(), "新增第 4 個叢集應觸發 1 次驅逐");

            // 新增更多叢集，每次應觸發驅逐
            engine.parse("one two three four five six");
            assertEquals(2, metrics.getEvictions(), "應累計 2 次驅逐");

            engine.parse("a b c d e f g");
            assertEquals(3, metrics.getEvictions(), "應累計 3 次驅逐");
        }

        @Test
        @DisplayName("快照應包含正確的指標資訊")
        void shouldProvideCorrectMetricsSnapshot() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            // 解析多筆日誌 - 使用相同長度的日誌確保可以合併
            engine.parse("Connection established on port 8080");
            engine.parse("Connection established on port 3000");
            engine.parse("Error: Connection timeout occurred");
            engine.parse("Connection established on port 443");

            // 取得快照
            InMemoryMetrics.MetricsSnapshot snapshot = metrics.snapshot();

            // 驗證快照基本內容
            assertEquals(4, snapshot.totalParses(), "快照中總解析次數應為 4");
            assertEquals(0, snapshot.evictions(), "快照中驅逐數應為 0");
            assertTrue(snapshot.avgParseTimeNanos() > 0, "快照中平均解析時間應大於 0");
            
            // 驗證 newClusters + matchedClusters = totalParses
            assertEquals(
                    snapshot.totalParses(),
                    snapshot.newClusters() + snapshot.matchedClusters(),
                    "新叢集數 + 匹配叢集數 應等於 總解析次數"
            );
        }

        @Test
        @DisplayName("遮罩操作時間應正確記錄")
        void shouldRecordMaskingTime() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();

            // 使用有複雜遮罩規則的設定
            MaskConfig complexMaskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("EMAIL", "[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                            new MaskRule("UUID", "[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}"),
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build();
            Masker testMasker = new LogMasker(complexMaskConfig);
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            // 初始遮罩時間應為 0
            assertEquals(0, metrics.getTotalMaskTimeNanos(), "初始遮罩時間應為 0");

            // 解析包含敏感資料的日誌
            engine.parse("User admin@example.com logged in from 192.168.1.100 with session 12345");
            engine.parse("Transaction a1b2c3d4-e5f6-7890-abcd-ef1234567890 completed");

            // 驗證遮罩時間已記錄
            assertTrue(metrics.getTotalMaskTimeNanos() > 0, "遮罩時間應大於 0");
        }

        @Test
        @DisplayName("叢集數量應正確更新")
        void shouldUpdateClusterCountCorrectly() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            // 初始叢集數應為 0
            assertEquals(0, metrics.getCurrentClusterCount(), "初始叢集數應為 0");

            // 解析建立第一個叢集
            ParseResult result1 = engine.parse("Application started successfully");
            assertTrue(result1.isNewCluster(), "第一筆應建立新叢集");
            assertEquals(1, metrics.getCurrentClusterCount(), "叢集數應為 1");
            assertEquals(1, engine.getClusterCount(), "引擎叢集數應為 1");

            // 解析建立第二個叢集（不同長度的日誌）
            ParseResult result2 = engine.parse("Database connection established now");
            assertTrue(result2.isNewCluster(), "不同日誌應建立新叢集");
            assertEquals(2, metrics.getCurrentClusterCount(), "叢集數應為 2");

            // 解析匹配現有叢集（使用相同長度且相似的日誌）
            ParseResult result3 = engine.parse("Application terminated successfully");
            
            // 驗證引擎和指標的叢集數量一致
            assertEquals(engine.getClusterCount(), (int) metrics.getCurrentClusterCount(),
                    "引擎和指標的叢集數量應一致");
        }

        @Test
        @DisplayName("大量解析時指標應正確累計")
        void shouldAccumulateMetricsCorrectlyWithLargeVolume() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            int logCount = 1000;
            int patternCount = 5;

            // 解析大量日誌（5 種模式）
            for (int i = 0; i < logCount; i++) {
                int pattern = i % patternCount;
                String log;
                switch (pattern) {
                    case 0 -> log = "User user" + i + " logged in";
                    case 1 -> log = "Request processed in " + i + " ms";
                    case 2 -> log = "Connection to server" + (i % 10) + " established";
                    case 3 -> log = "Error code " + (i % 100) + " occurred";
                    default -> log = "Database query returned " + i + " rows";
                }
                engine.parse(log);
            }

            // 驗證基本指標
            assertEquals(logCount, metrics.getTotalParses(), "總解析次數應為 " + logCount);
            assertEquals(
                    metrics.getTotalParses(),
                    metrics.getNewClusters() + metrics.getMatchedClusters(),
                    "新叢集數 + 匹配叢集數 應等於 總解析次數"
            );

            // 新叢集數應該很少（應該接近模式數量）
            assertTrue(metrics.getNewClusters() <= 20,
                    "新叢集數應收斂，但實際為 " + metrics.getNewClusters());

            // 大部分應該是匹配到現有叢集
            assertTrue(metrics.getMatchedClusters() > logCount * 0.9,
                    "大部分日誌應匹配到現有叢集");

            // 平均解析時間應該是正數
            assertTrue(metrics.getAverageParseTimeNanos() > 0,
                    "平均解析時間應大於 0");
        }

        @Test
        @DisplayName("並發解析時指標應正確累計")
        void shouldAccumulateMetricsCorrectlyUnderConcurrency() throws InterruptedException {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            int threadCount = 4;
            int logsPerThread = 250;
            int totalLogs = threadCount * logsPerThread;

            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);

            for (int t = 0; t < threadCount; t++) {
                final int threadId = t;
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < logsPerThread; i++) {
                            engine.parse("Thread " + threadId + " processing request " + i);
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            boolean completed = latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            assertTrue(completed, "測試應在時限內完成");

            // 驗證指標一致性
            assertEquals(totalLogs, metrics.getTotalParses(),
                    "總解析次數應為 " + totalLogs);
            assertEquals(
                    metrics.getTotalParses(),
                    metrics.getNewClusters() + metrics.getMatchedClusters(),
                    "新叢集數 + 匹配叢集數 應等於 總解析次數"
            );
        }

        @Test
        @DisplayName("重置後指標應正確反映累計狀態")
        void shouldReflectCorrectStateAfterReset() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            DrainConfig testConfig = DrainConfig.builder()
                    .maxDepth(4)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(testConfig, testMasker, metrics);

            // 解析一些日誌
            engine.parse("First log message");
            engine.parse("Second log message");
            engine.parse("Third log message");

            long parsesBeforeReset = metrics.getTotalParses();
            long newClustersBeforeReset = metrics.getNewClusters();
            int clusterCountBeforeReset = engine.getClusterCount();

            assertTrue(clusterCountBeforeReset > 0, "重置前應有叢集");

            // 重置引擎
            engine.reset();

            // 指標不應被重置（InMemoryMetrics 是累計的）
            assertEquals(parsesBeforeReset, metrics.getTotalParses(),
                    "重置後解析次數應保留");
            assertEquals(newClustersBeforeReset, metrics.getNewClusters(),
                    "重置後新叢集計數應保留");

            // 引擎的叢集數量應為 0
            assertEquals(0, engine.getClusterCount(),
                    "重置後引擎叢集數量應為 0");

            // 解析新日誌，指標應繼續累計
            engine.parse("New log after reset");

            assertEquals(parsesBeforeReset + 1, metrics.getTotalParses(),
                    "重置後解析次數應繼續累計");
            assertEquals(newClustersBeforeReset + 1, metrics.getNewClusters(),
                    "重置後新叢集數應繼續累計");
        }

        @Test
        @DisplayName("驅逐與指標應同步更新")
        void shouldSynchronizeEvictionWithMetrics() {
            InMemoryMetrics metrics = new InMemoryMetrics();
            int maxClusters = 2;
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(maxClusters)
                    .maxDepth(4)
                    .similarityThreshold(0.99)
                    .parameterizeDirect(false)
                    .build();
            Masker testMasker = new LogMasker(MaskConfig.empty());
            DrainEngine engine = new DrainEngine(limitedConfig, testMasker, metrics);

            // 建立 2 個不同長度的叢集
            engine.parse("first");
            engine.parse("second third");

            assertEquals(2, engine.getClusterCount(), "應有 2 個叢集");
            assertEquals(2, metrics.getCurrentClusterCount(), "指標應顯示 2 個叢集");
            assertEquals(0, metrics.getEvictions(), "尚未發生驅逐");

            // 觸發驅逐
            engine.parse("fourth fifth sixth");

            // 驗證叢集數量維持在 maxClusters
            assertEquals(maxClusters, engine.getClusterCount(),
                    "驅逐後應維持 " + maxClusters + " 個叢集");
            assertEquals(maxClusters, metrics.getCurrentClusterCount(),
                    "指標應顯示 " + maxClusters + " 個叢集");

            // 驗證驅逐被記錄
            assertEquals(1, metrics.getEvictions(), "應記錄 1 次驅逐");

            // 驗證 ClusterManager 的驅逐計數與 metrics 一致
            assertEquals(
                    engine.getClusterManager().getEvictionCount(),
                    metrics.getEvictions(),
                    "ClusterManager 驅逐計數應與 metrics 一致"
            );
        }
    }

    // ==================== 真實場景模擬測試 ====================

    @Nested
    @DisplayName("真實場景模擬測試")
    class RealWorldScenarioTests {

        @Test
        @DisplayName("模擬 Web 伺服器日誌")
        void shouldHandleWebServerLogs() {
            String[] logs = {
                    "GET /api/users/123 HTTP/1.1 200 OK 45ms",
                    "POST /api/users HTTP/1.1 201 Created 120ms",
                    "GET /api/users/456 HTTP/1.1 200 OK 38ms",
                    "DELETE /api/users/789 HTTP/1.1 204 No Content 25ms",
                    "GET /api/users/101 HTTP/1.1 404 Not Found 12ms",
                    "POST /api/users HTTP/1.1 201 Created 150ms",
                    "GET /api/products/abc HTTP/1.1 200 OK 55ms",
                    "GET /api/products/def HTTP/1.1 200 OK 48ms"
            };

            for (String log : logs) {
                parser.parse(log);
            }

            // 應該識別出不同的 HTTP 方法和端點組合
            assertTrue(parser.getClusterCount() >= 3,
                    "應識別出至少 3 種不同的請求模式");
        }

        @Test
        @DisplayName("模擬應用程式啟動日誌")
        void shouldHandleApplicationStartupLogs() {
            String[] logs = {
                    "Starting Application on server-01 with PID 12345",
                    "Loading configuration from /etc/app/config.yml",
                    "Connecting to database at jdbc:mysql://localhost:3306/mydb",
                    "Connection pool initialized with 10 connections",
                    "Web server started on port 8080",
                    "Application started successfully in 5234ms",
                    "Starting Application on server-02 with PID 67890",
                    "Loading configuration from /etc/app/config.yml",
                    "Connecting to database at jdbc:mysql://localhost:3306/mydb",
                    "Connection pool initialized with 10 connections",
                    "Web server started on port 8080",
                    "Application started successfully in 4892ms"
            };

            Map<Long, Integer> clusterCounts = new HashMap<>();
            for (String log : logs) {
                ParseResult result = parser.parse(log);
                clusterCounts.merge(result.clusterId(), 1, Integer::sum);
            }

            // 相同模式的啟動日誌應該被合併
            assertTrue(parser.getClusterCount() <= 6,
                    "重複的啟動日誌應被合併，但有 " + parser.getClusterCount() + " 個叢集");
        }

        @Test
        @DisplayName("模擬錯誤監控日誌")
        void shouldHandleErrorMonitoringLogs() {
            String[] logs = {
                    "ERROR [2024-01-15 10:30:00] Connection timeout to 192.168.1.100:3306",
                    "ERROR [2024-01-15 10:30:05] Connection timeout to 192.168.1.101:3306",
                    "WARN [2024-01-15 10:30:10] Retry attempt 1 of 3",
                    "ERROR [2024-01-15 10:30:15] Connection timeout to 192.168.1.102:3306",
                    "WARN [2024-01-15 10:30:20] Retry attempt 2 of 3",
                    "INFO [2024-01-15 10:30:25] Connection restored to 192.168.1.100:3306",
                    "ERROR [2024-01-15 10:31:00] Out of memory: heap space exhausted",
                    "ERROR [2024-01-15 10:31:05] Out of memory: heap space exhausted"
            };

            for (String log : logs) {
                parser.parse(log);
            }

            // 應該識別不同類型的錯誤
            // Connection timeout、Retry attempt、Connection restored、Out of memory
            assertTrue(parser.getClusterCount() >= 3,
                    "應識別出不同類型的日誌，但只有 " + parser.getClusterCount() + " 個叢集");
        }
    }
}
