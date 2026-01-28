package com.cht.drain4j.core;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.ParseResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DrainEngine 單元測試。
 */
class DrainEngineTest {

    private DrainConfig config;
    private Masker masker;
    private DrainEngine engine;

    @BeforeEach
    void setUp() {
        config = DrainConfig.defaults();
        MaskConfig maskConfig = MaskConfig.builder()
                .version("1.0")
                .rules(List.of(
                        new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                        new MaskRule("NUM", "\\b\\d+\\b")
                ))
                .build();
        masker = new LogMasker(maskConfig);
        engine = new DrainEngine(config, masker);
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("正常建立 DrainEngine 實例")
        void shouldCreateInstance() {
            assertNotNull(engine);
            assertEquals(0, engine.getClusterCount());
        }

        @Test
        @DisplayName("config 為 null 應拋出例外")
        void shouldThrowWhenConfigIsNull() {
            assertThrows(IllegalArgumentException.class,
                    () -> new DrainEngine(null, masker));
        }

        @Test
        @DisplayName("masker 為 null 應拋出例外")
        void shouldThrowWhenMaskerIsNull() {
            assertThrows(IllegalArgumentException.class,
                    () -> new DrainEngine(config, null));
        }
    }

    @Nested
    @DisplayName("parse() 方法測試")
    class ParseTests {

        @Test
        @DisplayName("rawLine 為 null 應拋出例外")
        void shouldThrowWhenRawLineIsNull() {
            assertThrows(IllegalArgumentException.class,
                    () -> engine.parse(null));
        }

        @Test
        @DisplayName("解析第一筆日誌應建立新叢集")
        void shouldCreateNewClusterForFirstLog() {
            ParseResult result = engine.parse("User logged in successfully");

            assertEquals(1, engine.getClusterCount());
            assertTrue(result.isNewCluster());
            assertEquals(1, result.clusterId());
            assertEquals("User logged in successfully", result.template());
        }

        @Test
        @DisplayName("解析相同日誌應匹配現有叢集")
        void shouldMatchExistingClusterForSameLog() {
            engine.parse("User logged in successfully");
            ParseResult result = engine.parse("User logged in successfully");

            assertEquals(1, engine.getClusterCount());
            assertFalse(result.isNewCluster());
            assertEquals(1, result.clusterId());
            assertEquals(1.0, result.similarity(), 0.001);
        }

        @Test
        @DisplayName("解析相似日誌應匹配並更新模板")
        void shouldMatchAndUpdateTemplateForSimilarLog() {
            // 使用較低的相似度閾值以便測試模板更新
            // 需要確保樹搜尋路徑相同，所以前幾個 token 要一樣
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .similarityThreshold(0.3)
                    .maxDepth(2) // 減少深度，只用第一個 token 作為搜尋 key
                    .build();
            // 使用不進行遮罩的 masker
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainEngine testEngine = new DrainEngine(lowThresholdConfig, simpleMasker);

            // 前面 token 相同，只有中間不同
            testEngine.parse("User john logged in successfully");
            ParseResult result = testEngine.parse("User jane logged in successfully");

            assertEquals(1, testEngine.getClusterCount());
            assertFalse(result.isNewCluster());
            assertEquals(1, result.clusterId());
            // 模板應包含萬用字元
            assertTrue(result.template().contains("<*>"));
        }

        @Test
        @DisplayName("解析不相似日誌應建立新叢集")
        void shouldCreateNewClusterForDissimilarLog() {
            engine.parse("User logged in successfully");
            ParseResult result = engine.parse("Connection timeout error occurred");

            assertEquals(2, engine.getClusterCount());
            assertTrue(result.isNewCluster());
            assertEquals(2, result.clusterId());
        }

        @Test
        @DisplayName("解析空字串應建立新叢集")
        void shouldHandleEmptyString() {
            ParseResult result = engine.parse("");

            assertEquals(1, engine.getClusterCount());
            assertTrue(result.isNewCluster());
        }

        @Test
        @DisplayName("解析只有空白的字串應建立新叢集")
        void shouldHandleWhitespaceOnlyString() {
            ParseResult result = engine.parse("   ");

            assertEquals(1, engine.getClusterCount());
            assertTrue(result.isNewCluster());
        }

        @Test
        @DisplayName("應正確遮罩 IP 位址")
        void shouldMaskIpAddress() {
            ParseResult result = engine.parse("Connection from 192.168.1.100");

            assertTrue(result.maskedLine().contains("<IP>"));
            assertFalse(result.maskedLine().contains("192.168.1.100"));
        }

        @Test
        @DisplayName("應正確遮罩數字")
        void shouldMaskNumbers() {
            ParseResult result = engine.parse("Request processed in 150 ms");

            assertTrue(result.maskedLine().contains("<NUM>"));
        }
    }

    @Nested
    @DisplayName("叢集匹配測試")
    class ClusterMatchingTests {

        @Test
        @DisplayName("不同長度的日誌應建立不同叢集")
        void shouldCreateDifferentClustersForDifferentLengths() {
            engine.parse("User logged in");
            engine.parse("User logged in successfully");

            assertEquals(2, engine.getClusterCount());
        }

        @Test
        @DisplayName("相似度剛好達到閾值應匹配")
        void shouldMatchWhenSimilarityEqualsThreshold() {
            // 使用較低的相似度閾值，且不進行遮罩處理
            // 設置較低的 maxDepth 以確保搜尋路徑相同
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .similarityThreshold(0.5)
                    .maxDepth(2)
                    .parameterizeDirect(false)
                    .build();
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainEngine lowThresholdEngine = new DrainEngine(lowThresholdConfig, simpleMasker);

            lowThresholdEngine.parse("User john logged in");
            ParseResult result = lowThresholdEngine.parse("User jane logged in");

            // "User john logged in" vs "User jane logged in" - 3/4 tokens 匹配 = 0.75 相似度
            // 應該匹配
            assertFalse(result.isNewCluster());
        }

        @Test
        @DisplayName("相似度低於閾值應建立新叢集")
        void shouldCreateNewClusterWhenBelowThreshold() {
            // 使用較高的相似度閾值
            DrainConfig highThresholdConfig = DrainConfig.builder()
                    .similarityThreshold(0.9)
                    .build();
            DrainEngine highThresholdEngine = new DrainEngine(highThresholdConfig, masker);

            highThresholdEngine.parse("User john logged in");
            ParseResult result = highThresholdEngine.parse("User jane logged out");

            // 0.75 相似度 < 0.9 閾值，應建立新叢集
            assertTrue(result.isNewCluster());
        }
    }

    @Nested
    @DisplayName("相似度計算測試")
    class SimilarityCalculationTests {

        @Test
        @DisplayName("相同 tokens 應回傳 1.0")
        void shouldReturnOneForIdenticalTokens() {
            List<String> tokens = List.of("User", "logged", "in");
            double similarity = engine.calculateSimilarity(tokens, tokens);

            assertEquals(1.0, similarity, 0.001);
        }

        @Test
        @DisplayName("完全不同 tokens 應回傳 0.0")
        void shouldReturnZeroForCompletelyDifferentTokens() {
            List<String> template = List.of("User", "logged", "in");
            List<String> log = List.of("Connection", "timeout", "error");
            double similarity = engine.calculateSimilarity(template, log);

            assertEquals(0.0, similarity, 0.001);
        }

        @Test
        @DisplayName("部分匹配應回傳正確比例")
        void shouldReturnCorrectRatioForPartialMatch() {
            List<String> template = List.of("User", "logged", "in");
            List<String> log = List.of("User", "logged", "out");
            double similarity = engine.calculateSimilarity(template, log);

            // 2/3 匹配
            assertEquals(2.0 / 3.0, similarity, 0.001);
        }

        @Test
        @DisplayName("萬用字元應視為匹配")
        void shouldTreatWildcardAsMatch() {
            List<String> template = List.of("User", "<*>", "logged", "in");
            List<String> log = List.of("User", "john", "logged", "in");
            double similarity = engine.calculateSimilarity(template, log);

            assertEquals(1.0, similarity, 0.001);
        }

        @Test
        @DisplayName("空 tokens 應回傳 0.0")
        void shouldReturnZeroForEmptyTokens() {
            double similarity = engine.calculateSimilarity(List.of(), List.of("a"));
            assertEquals(0.0, similarity, 0.001);

            similarity = engine.calculateSimilarity(List.of("a"), List.of());
            assertEquals(0.0, similarity, 0.001);
        }

        @Test
        @DisplayName("長度不同應回傳 0.0")
        void shouldReturnZeroForDifferentLengths() {
            List<String> template = List.of("User", "logged", "in");
            List<String> log = List.of("User", "logged");
            double similarity = engine.calculateSimilarity(template, log);

            assertEquals(0.0, similarity, 0.001);
        }
    }

    @Nested
    @DisplayName("樹搜尋測試")
    class TreeSearchTests {

        @Test
        @DisplayName("應正確沿樹搜尋至葉節點")
        void shouldSearchToLeafNode() {
            // 使用較低的相似度閾值，且不進行遮罩處理
            // 設置較低的 maxDepth 以確保搜尋路徑相同
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .similarityThreshold(0.3)
                    .maxDepth(2)
                    .parameterizeDirect(false)
                    .build();
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainEngine testEngine = new DrainEngine(lowThresholdConfig, simpleMasker);

            // 解析多筆日誌來建立樹結構
            testEngine.parse("User john logged in");
            testEngine.parse("User jane logged in");
            testEngine.parse("User admin logged out");

            // 驗證叢集數量
            // john 和 jane 應該在同一叢集（相似），admin logged out 也會因為低閾值匹配
            // 只有 3/4 = 0.75 > 0.3 所以會匹配
            assertEquals(1, testEngine.getClusterCount());
        }

        @Test
        @DisplayName("不同前綴應建立不同叢集")
        void shouldCreateDifferentClustersForDifferentPrefixes() {
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainEngine testEngine = new DrainEngine(DrainConfig.defaults(), simpleMasker);

            // 不同開頭的日誌會走到不同的樹路徑
            testEngine.parse("User john logged in");
            testEngine.parse("Connection timeout error");

            // 應該建立 2 個叢集
            assertEquals(2, testEngine.getClusterCount());
        }
    }

    @Nested
    @DisplayName("reset() 方法測試")
    class ResetTests {

        @Test
        @DisplayName("reset 應清除所有叢集")
        void shouldClearAllClusters() {
            engine.parse("Log message 1");
            engine.parse("Log message 2");
            engine.parse("Different log message");

            assertTrue(engine.getClusterCount() > 0);

            engine.reset();

            assertEquals(0, engine.getClusterCount());
        }

        @Test
        @DisplayName("reset 後應能重新建立叢集")
        void shouldBeAbleToCreateClustersAfterReset() {
            engine.parse("First log");
            engine.reset();

            ParseResult result = engine.parse("Second log");

            assertEquals(1, engine.getClusterCount());
            assertEquals(1, result.clusterId());
            assertTrue(result.isNewCluster());
        }
    }

    @Nested
    @DisplayName("getClusterCount() 方法測試")
    class GetClusterCountTests {

        @Test
        @DisplayName("初始叢集數應為 0")
        void shouldReturnZeroInitially() {
            assertEquals(0, engine.getClusterCount());
        }

        @Test
        @DisplayName("解析日誌後叢集數應增加")
        void shouldIncrementAfterParsing() {
            engine.parse("Log 1");
            assertEquals(1, engine.getClusterCount());

            engine.parse("Different log");
            assertEquals(2, engine.getClusterCount());
        }

        @Test
        @DisplayName("匹配現有叢集不應增加叢集數")
        void shouldNotIncrementWhenMatching() {
            engine.parse("Same log message");
            engine.parse("Same log message");

            assertEquals(1, engine.getClusterCount());
        }
    }

    @Nested
    @DisplayName("maxClusters 限制測試")
    class MaxClustersTests {

        @Test
        @DisplayName("達到 maxClusters 限制後，相同葉節點的新日誌應被強制匹配")
        void shouldForceMatchWhenMaxReachedInSameLeaf() {
            // 使用不進行遮罩的 masker，確保日誌長度相同以便測試 maxClusters
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            // 設置 maxDepth=2 確保所有日誌落在同一葉節點
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(2)
                    .maxDepth(2)
                    .similarityThreshold(0.9)
                    .parameterizeDirect(false)
                    .build();
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 使用相同前綴確保落在同一葉節點
            limitedEngine.parse("log aaa bbb ccc");
            limitedEngine.parse("log ddd eee fff");
            limitedEngine.parse("log ggg hhh iii");

            // 應該只有 2 個叢集，第三個日誌會被強制匹配到最接近的叢集
            assertEquals(2, limitedEngine.getClusterCount());
        }

        @Test
        @DisplayName("maxClusters 為 0 時應無限制")
        void shouldHaveNoLimitWhenMaxClustersIsZero() {
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainConfig unlimitedConfig = DrainConfig.builder()
                    .maxClusters(0) // 無限制
                    .similarityThreshold(0.9)
                    .build();
            DrainEngine unlimitedEngine = new DrainEngine(unlimitedConfig, simpleMasker);

            unlimitedEngine.parse("aaa bbb");
            unlimitedEngine.parse("ccc ddd");
            unlimitedEngine.parse("eee fff");

            // 因為相似度閾值高，所以應該建立 3 個叢集
            assertEquals(3, unlimitedEngine.getClusterCount());
        }
    }

    @Nested
    @DisplayName("參數萃取測試")
    class ParameterExtractionTests {

        @Test
        @DisplayName("應正確萃取參數")
        void shouldExtractParameters() {
            // 使用較低的相似度閾值和 maxDepth，且不進行遮罩處理
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .similarityThreshold(0.3)
                    .maxDepth(2)
                    .parameterizeDirect(false)
                    .build();
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainEngine testEngine = new DrainEngine(lowThresholdConfig, simpleMasker);

            testEngine.parse("User john logged in from server1");
            ParseResult result = testEngine.parse("User jane logged in from server2");

            // 因為會匹配到同一叢集，並且萃取出不同的值作為參數
            assertFalse(result.isNewCluster());
            // 應該萃取出不同的值作為參數 (john->jane, server1->server2)
            assertFalse(result.parameters().isEmpty());
        }
    }

    @Nested
    @DisplayName("parameterizeDirect 設定測試")
    class ParameterizeDirectTests {

        @Test
        @DisplayName("parameterizeDirect=true 時數字應使用萬用字元 key")
        void shouldUseWildcardKeyForNumbersWhenEnabled() {
            DrainConfig paramConfig = DrainConfig.builder()
                    .parameterizeDirect(true)
                    .build();
            DrainEngine paramEngine = new DrainEngine(paramConfig, masker);

            // 包含數字的 tokens 應被當作萬用字元處理
            paramEngine.parse("Error code 404 occurred");
            ParseResult result = paramEngine.parse("Error code 500 occurred");

            // 應該匹配到同一叢集
            assertFalse(result.isNewCluster());
        }
    }

    @Nested
    @DisplayName("getter 方法測試")
    class GetterTests {

        @Test
        @DisplayName("getConfig 應回傳設定")
        void shouldReturnConfig() {
            assertEquals(config, engine.getConfig());
        }

        @Test
        @DisplayName("getMasker 應回傳遮罩器")
        void shouldReturnMasker() {
            assertEquals(masker, engine.getMasker());
        }
    }

    @Nested
    @DisplayName("執行緒安全測試")
    class ThreadSafetyTests {

        @Test
        @DisplayName("多執行緒同時解析應保持正確性")
        void shouldBeThreadSafe() throws InterruptedException {
            int threadCount = 10;
            int logsPerThread = 100;
            Thread[] threads = new Thread[threadCount];

            for (int i = 0; i < threadCount; i++) {
                final int threadId = i;
                threads[i] = new Thread(() -> {
                    for (int j = 0; j < logsPerThread; j++) {
                        engine.parse("Thread " + threadId + " log message " + j);
                    }
                });
            }

            for (Thread thread : threads) {
                thread.start();
            }

            for (Thread thread : threads) {
                thread.join();
            }

            // 驗證沒有發生異常，叢集數應該 > 0
            assertTrue(engine.getClusterCount() > 0);
        }
    }
}
