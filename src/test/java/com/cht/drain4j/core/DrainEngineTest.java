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

        @Test
        @DisplayName("應使用 maskWithCapture 萃取遮罩參數的原始值")
        void shouldExtractOriginalValuesFromMaskCapture() {
            // 使用 CapturingLogMasker 以支援 maskWithCapture
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.builder()
                    .similarityThreshold(0.5)
                    .maxDepth(3)
                    .build();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            // 第一次解析建立叢集
            ParseResult result1 = testEngine.parse("Connection from 192.168.1.100 established");
            assertTrue(result1.isNewCluster());
            assertTrue(result1.maskedLine().contains("<IP>"));
            // 新叢集應該萃取出 IP 參數
            assertFalse(result1.extractedParameters().isEmpty());
            assertEquals("192.168.1.100", result1.extractedParameters().get(0).originalValue());
            assertEquals("IP", result1.extractedParameters().get(0).type());

            // 第二次解析應該匹配現有叢集並萃取參數
            ParseResult result2 = testEngine.parse("Connection from 10.0.0.1 established");
            assertFalse(result2.isNewCluster());
            assertTrue(result2.maskedLine().contains("<IP>"));
            // 應該萃取出新的 IP 原始值
            assertFalse(result2.extractedParameters().isEmpty());
            assertEquals("10.0.0.1", result2.extractedParameters().get(0).originalValue());
        }

        @Test
        @DisplayName("extractedParameters 應包含完整的參數資訊")
        void extractedParametersShouldContainCompleteInfo() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.builder()
                    .similarityThreshold(0.5)
                    .maxDepth(3)
                    .build();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Request from 192.168.1.1 took 150 ms");
            
            // 應該萃取出 IP 和 NUM 兩個參數
            assertTrue(result.extractedParameters().size() >= 2);
            
            // 驗證萃取的參數包含正確的類型和原始值
            var ipParam = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .findFirst();
            assertTrue(ipParam.isPresent());
            assertEquals("192.168.1.1", ipParam.get().originalValue());
            
            var numParam = result.extractedParameters().stream()
                    .filter(p -> "NUM".equals(p.type()))
                    .findFirst();
            assertTrue(numParam.isPresent());
            assertEquals("150", numParam.get().originalValue());
        }

        @Test
        @DisplayName("getParameterValues 應回傳所有參數的原始值")
        void getParameterValuesShouldReturnOriginalValues() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Connection from 192.168.1.100 successful");
            
            // getParameterValues 應回傳原始值列表
            List<String> paramValues = result.getParameterValues();
            assertTrue(paramValues.contains("192.168.1.100"));
        }

        @Test
        @DisplayName("無參數的日誌應回傳空參數列表")
        void shouldReturnEmptyParametersForNoParameterLog() {
            // 使用不進行任何遮罩的 masker
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainConfig testConfig = DrainConfig.builder()
                    .similarityThreshold(0.5)
                    .maxDepth(3)
                    .parameterizeDirect(false)
                    .build();
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            // 解析不包含任何參數的日誌
            ParseResult result = testEngine.parse("Application started successfully");

            assertTrue(result.isNewCluster());
            // 無參數時，extractedParameters 應為空
            assertTrue(result.extractedParameters().isEmpty());
            assertTrue(result.parameters().isEmpty());
            assertTrue(result.getParameterValues().isEmpty());
        }

        @Test
        @DisplayName("相同日誌重複解析不應產生參數")
        void shouldNotExtractParametersForIdenticalLogs() {
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            // 解析相同的日誌兩次
            testEngine.parse("Server shutdown complete");
            ParseResult result = testEngine.parse("Server shutdown complete");

            assertFalse(result.isNewCluster());
            assertEquals(1.0, result.similarity(), 0.001);
            // 完全相同的日誌不應該產生萬用字元參數
            assertTrue(result.parameters().isEmpty());
        }

        @Test
        @DisplayName("應正確萃取多個 IP 位址參數")
        void shouldExtractMultipleIpParameters() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Connection from 192.168.1.1 to 10.0.0.1 established");

            // 應該萃取出兩個 IP 參數
            long ipCount = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .count();
            assertEquals(2, ipCount);

            // 驗證兩個 IP 都被正確萃取
            List<String> ipValues = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .map(p -> p.originalValue())
                    .toList();
            assertTrue(ipValues.contains("192.168.1.1"));
            assertTrue(ipValues.contains("10.0.0.1"));
        }

        @Test
        @DisplayName("應正確萃取 EMAIL 類型參數")
        void shouldExtractEmailParameter() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("User john.doe@example.com logged in");

            assertTrue(result.maskedLine().contains("<EMAIL>"));
            assertFalse(result.extractedParameters().isEmpty());

            var emailParam = result.extractedParameters().stream()
                    .filter(p -> "EMAIL".equals(p.type()))
                    .findFirst();
            assertTrue(emailParam.isPresent());
            assertEquals("john.doe@example.com", emailParam.get().originalValue());
        }

        @Test
        @DisplayName("應正確萃取混合類型參數")
        void shouldExtractMixedTypeParameters() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("User admin@company.com from 192.168.1.1 made 5 requests");

            // 應該包含 EMAIL、IP 和 NUM 三種類型的參數
            assertTrue(result.extractedParameters().stream().anyMatch(p -> "EMAIL".equals(p.type())));
            assertTrue(result.extractedParameters().stream().anyMatch(p -> "IP".equals(p.type())));
            assertTrue(result.extractedParameters().stream().anyMatch(p -> "NUM".equals(p.type())));

            // 驗證各參數的原始值
            assertEquals("admin@company.com", 
                    result.extractedParameters().stream()
                            .filter(p -> "EMAIL".equals(p.type()))
                            .findFirst().get().originalValue());
            assertEquals("192.168.1.1", 
                    result.extractedParameters().stream()
                            .filter(p -> "IP".equals(p.type()))
                            .findFirst().get().originalValue());
            assertEquals("5", 
                    result.extractedParameters().stream()
                            .filter(p -> "NUM".equals(p.type()))
                            .findFirst().get().originalValue());
        }

        @Test
        @DisplayName("ExtractedParameter 應包含正確的 position 資訊")
        void extractedParameterShouldContainCorrectPosition() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Connection from 192.168.1.100 established");

            assertFalse(result.extractedParameters().isEmpty());
            var ipParam = result.extractedParameters().get(0);
            
            // position 應為非負數
            assertTrue(ipParam.position() >= 0);
            // maskedValue 應為 <IP>
            assertEquals("<IP>", ipParam.maskedValue());
        }

        @Test
        @DisplayName("ExtractedParameter 的 isMasked 方法應正確判斷")
        void extractedParameterIsMaskedShouldWork() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Server 192.168.1.1 is online");

            assertFalse(result.extractedParameters().isEmpty());
            var ipParam = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .findFirst()
                    .orElseThrow();

            // 由於 originalValue 與 maskedValue 不同，isMasked 應為 true
            assertTrue(ipParam.isMasked());
        }

        @Test
        @DisplayName("匹配現有叢集時應正確萃取模板萬用字元位置的參數")
        void shouldExtractWildcardPositionParametersOnMatch() {
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .similarityThreshold(0.4)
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

            // 建立第一個叢集
            testEngine.parse("User alice logged in at morning");
            // 解析相似日誌，應該匹配並建立萬用字元
            ParseResult result = testEngine.parse("User bob logged in at evening");

            assertFalse(result.isNewCluster());
            // 模板應該包含萬用字元
            assertTrue(result.template().contains("<*>"));
            // parameters 應該包含不同的部分
            assertFalse(result.parameters().isEmpty());
        }

        @Test
        @DisplayName("參數萃取應正確處理 UUID 類型")
        void shouldExtractUuidParameter() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("UUID", "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Request 550e8400-e29b-41d4-a716-446655440000 processed");

            assertTrue(result.maskedLine().contains("<UUID>"));
            assertFalse(result.extractedParameters().isEmpty());

            var uuidParam = result.extractedParameters().stream()
                    .filter(p -> "UUID".equals(p.type()))
                    .findFirst();
            assertTrue(uuidParam.isPresent());
            assertEquals("550e8400-e29b-41d4-a716-446655440000", uuidParam.get().originalValue());
        }

        @Test
        @DisplayName("參數萃取應正確處理 HEX 類型")
        void shouldExtractHexParameter() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("HEX", "0x[0-9a-fA-F]+")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Memory address 0xDEADBEEF accessed");

            assertTrue(result.maskedLine().contains("<HEX>"));
            assertFalse(result.extractedParameters().isEmpty());

            var hexParam = result.extractedParameters().stream()
                    .filter(p -> "HEX".equals(p.type()))
                    .findFirst();
            assertTrue(hexParam.isPresent());
            assertEquals("0xDEADBEEF", hexParam.get().originalValue());
        }

        @Test
        @DisplayName("參數萃取應正確處理 PATH 類型")
        void shouldExtractPathParameter() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("PATH", "/[\\w/.-]+")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Loading file /var/log/application.log");

            assertTrue(result.maskedLine().contains("<PATH>"));
            assertFalse(result.extractedParameters().isEmpty());

            var pathParam = result.extractedParameters().stream()
                    .filter(p -> "PATH".equals(p.type()))
                    .findFirst();
            assertTrue(pathParam.isPresent());
            assertEquals("/var/log/application.log", pathParam.get().originalValue());
        }

        @Test
        @DisplayName("parse 結果的 parameters 和 extractedParameters 應一致")
        void parseResultParametersShouldBeConsistent() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Host 192.168.1.1 received 100 packets");

            // getParameterValues() 應回傳與 extractedParameters 相同的原始值
            List<String> paramValues = result.getParameterValues();
            List<String> extractedValues = result.extractedParameters().stream()
                    .map(p -> p.originalValue())
                    .toList();

            assertEquals(extractedValues, paramValues);
        }

        @Test
        @DisplayName("空字串日誌的參數萃取應正常運作")
        void shouldHandleEmptyStringParameterExtraction() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("");

            assertTrue(result.isNewCluster());
            assertTrue(result.extractedParameters().isEmpty());
            assertTrue(result.parameters().isEmpty());
        }

        @Test
        @DisplayName("只有參數的日誌應正確萃取")
        void shouldExtractParametersFromParameterOnlyLog() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("12345");

            assertTrue(result.maskedLine().contains("<NUM>"));
            assertFalse(result.extractedParameters().isEmpty());
            assertEquals("12345", result.extractedParameters().get(0).originalValue());
        }

        @Test
        @DisplayName("日誌開頭的參數應正確萃取")
        void shouldExtractParameterAtBeginning() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("192.168.1.1 connected to server");

            assertTrue(result.maskedLine().startsWith("<IP>"));
            assertEquals("192.168.1.1", result.extractedParameters().get(0).originalValue());
        }

        @Test
        @DisplayName("日誌結尾的參數應正確萃取")
        void shouldExtractParameterAtEnd() {
            MaskConfig maskConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build();
            com.cht.drain4j.mask.CapturingLogMasker capturingMasker = 
                    new com.cht.drain4j.mask.CapturingLogMasker(maskConfig);
            
            DrainConfig testConfig = DrainConfig.defaults();
            DrainEngine testEngine = new DrainEngine(testConfig, capturingMasker);

            ParseResult result = testEngine.parse("Error code 500");

            assertTrue(result.maskedLine().endsWith("<NUM>"));
            
            var numParam = result.extractedParameters().stream()
                    .filter(p -> "500".equals(p.originalValue()))
                    .findFirst();
            assertTrue(numParam.isPresent());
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

        @Test
        @DisplayName("getClusterManager 應回傳叢集管理器")
        void shouldReturnClusterManager() {
            assertNotNull(engine.getClusterManager());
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

    @Nested
    @DisplayName("ClusterManager 整合測試")
    class ClusterManagerIntegrationTests {

        @Test
        @DisplayName("parse() 應正確呼叫 clusterManager.access() 更新 LRU")
        void parseShouldUpdateLruOrder() {
            // 使用簡單的 masker
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(3)
                    .maxDepth(2)
                    .similarityThreshold(0.9)
                    .parameterizeDirect(false)
                    .build();
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker);

            // 建立 3 個不同的叢集
            limitedEngine.parse("aaa bbb ccc");
            limitedEngine.parse("ddd eee fff");
            limitedEngine.parse("ggg hhh iii");

            assertEquals(3, limitedEngine.getClusterCount());

            // 存取第一個叢集（更新 LRU 順序）
            limitedEngine.parse("aaa bbb ccc");

            // 再建立一個新叢集，應該驅逐第二個叢集（ddd eee fff），而非第一個
            limitedEngine.parse("jjj kkk lll");

            // 仍然是 3 個叢集
            assertEquals(3, limitedEngine.getClusterCount());

            // 驗證第一個叢集仍然存在
            ParseResult result = limitedEngine.parse("aaa bbb ccc");
            assertFalse(result.isNewCluster(), "第一個叢集應該保留（最近被存取）");
        }

        @Test
        @DisplayName("ClusterManager 應正確管理叢集數量")
        void clusterManagerShouldManageClusterCount() {
            assertNotNull(engine.getClusterManager());
            assertEquals(0, engine.getClusterManager().size());

            engine.parse("First log message");
            assertEquals(1, engine.getClusterManager().size());
            assertEquals(engine.getClusterCount(), engine.getClusterManager().size());

            engine.parse("Second different log");
            assertEquals(2, engine.getClusterManager().size());
            assertEquals(engine.getClusterCount(), engine.getClusterManager().size());
        }

        @Test
        @DisplayName("reset() 應清空 ClusterManager")
        void resetShouldClearClusterManager() {
            engine.parse("Log message 1");
            engine.parse("Log message 2");

            assertTrue(engine.getClusterManager().size() > 0);

            engine.reset();

            assertEquals(0, engine.getClusterManager().size());
        }

        @Test
        @DisplayName("使用 metrics 建構子應正確建立 DrainEngine")
        void shouldCreateEngineWithMetrics() {
            TestMetrics testMetrics = new TestMetrics();
            DrainEngine engineWithMetrics = new DrainEngine(config, masker, testMetrics);

            engineWithMetrics.parse("Test log message");

            // 驗證 metrics 被正確呼叫
            assertEquals(1, testMetrics.lastClusterCount);
        }

        @Test
        @DisplayName("metrics 為 null 應拋出例外")
        void shouldThrowWhenMetricsIsNull() {
            assertThrows(IllegalArgumentException.class,
                    () -> new DrainEngine(config, masker, null));
        }
    }

    @Nested
    @DisplayName("DrainMetrics 整合測試")
    class MetricsIntegrationTests {

        @Test
        @DisplayName("parse() 應記錄 recordParse 指標")
        void parseShouldRecordParseMetrics() {
            TestMetrics testMetrics = new TestMetrics();
            DrainEngine engineWithMetrics = new DrainEngine(config, masker, testMetrics);

            engineWithMetrics.parse("Test log message");

            assertEquals(1, testMetrics.parseCount);
            assertTrue(testMetrics.lastParseDurationNanos > 0);
            assertTrue(testMetrics.lastParseIsNewCluster);
        }

        @Test
        @DisplayName("parse() 匹配現有叢集時 isNewCluster 應為 false")
        void parseShouldRecordFalseWhenMatchingExisting() {
            TestMetrics testMetrics = new TestMetrics();
            DrainEngine engineWithMetrics = new DrainEngine(config, masker, testMetrics);

            engineWithMetrics.parse("Test log message");
            assertTrue(testMetrics.lastParseIsNewCluster);

            engineWithMetrics.parse("Test log message");
            assertEquals(2, testMetrics.parseCount);
            assertFalse(testMetrics.lastParseIsNewCluster);
        }

        @Test
        @DisplayName("parse() 應記錄 recordMask 指標")
        void parseShouldRecordMaskMetrics() {
            TestMetrics testMetrics = new TestMetrics();
            DrainEngine engineWithMetrics = new DrainEngine(config, masker, testMetrics);

            engineWithMetrics.parse("Test log message");

            assertEquals(1, testMetrics.maskCount);
            assertTrue(testMetrics.lastMaskDurationNanos > 0);
        }

        @Test
        @DisplayName("多次 parse() 應累計 recordMask 和 recordParse 指標")
        void multipleParseShouldAccumulateMetrics() {
            TestMetrics testMetrics = new TestMetrics();
            DrainEngine engineWithMetrics = new DrainEngine(config, masker, testMetrics);

            engineWithMetrics.parse("First log message");
            engineWithMetrics.parse("Second log message");
            engineWithMetrics.parse("Third log message");

            assertEquals(3, testMetrics.parseCount);
            assertEquals(3, testMetrics.maskCount);
        }

        @Test
        @DisplayName("叢集驅逐時應記錄 recordEviction 指標")
        void evictionShouldRecordEvictionMetrics() {
            TestMetrics testMetrics = new TestMetrics();
            Masker simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            DrainConfig limitedConfig = DrainConfig.builder()
                    .maxClusters(2)
                    .maxDepth(2)
                    .similarityThreshold(0.9)
                    .parameterizeDirect(false)
                    .build();
            DrainEngine limitedEngine = new DrainEngine(limitedConfig, simpleMasker, testMetrics);

            // 建立 3 個不同的叢集，觸發驅逐
            limitedEngine.parse("aaa bbb ccc");
            limitedEngine.parse("ddd eee fff");
            limitedEngine.parse("ggg hhh iii");

            // 應該有驅逐發生
            assertEquals(1, testMetrics.evictionCount);
        }

        @Test
        @DisplayName("建立新叢集時應更新 updateClusterCount 指標")
        void newClusterShouldUpdateClusterCount() {
            TestMetrics testMetrics = new TestMetrics();
            DrainEngine engineWithMetrics = new DrainEngine(config, masker, testMetrics);

            engineWithMetrics.parse("First log message");
            assertEquals(1, testMetrics.lastClusterCount);

            engineWithMetrics.parse("Different log message");
            assertEquals(2, testMetrics.lastClusterCount);
        }

        @Test
        @DisplayName("使用 noop metrics 不應拋出例外")
        void noopMetricsShouldNotThrow() {
            DrainEngine engineWithNoop = new DrainEngine(config, masker, DrainMetrics.noop());

            assertDoesNotThrow(() -> {
                engineWithNoop.parse("Test log message 1");
                engineWithNoop.parse("Test log message 2");
                engineWithNoop.parse("Different log");
            });
        }
    }

    @Nested
    @DisplayName("snapshot/restore 測試")
    class SnapshotRestoreTests {

        private Masker simpleMasker;
        private DrainConfig testConfig;

        @BeforeEach
        void setUpSnapshotTests() {
            simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            testConfig = DrainConfig.builder()
                    .maxDepth(3)
                    .maxChildren(50)
                    .similarityThreshold(0.4)
                    .maxClusters(100)
                    .parameterizeDirect(true)
                    .build();
        }

        @Test
        @DisplayName("snapshot() 應回傳完整的 DrainState")
        void snapshotShouldReturnCompleteDrainState() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            testEngine.parse("User john logged in");
            testEngine.parse("User jane logged in");
            testEngine.parse("Connection timeout error");

            var state = testEngine.snapshot();

            assertNotNull(state);
            assertEquals(1, state.version());
            assertNotNull(state.configHash());
            assertFalse(state.configHash().isEmpty());
            assertTrue(state.snapshotEpochMillis() > 0);
            assertFalse(state.clusters().isEmpty());
        }

        @Test
        @DisplayName("computeConfigHash() 應回傳一致的雜湊值")
        void computeConfigHashShouldReturnConsistentHash() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            String hash1 = testEngine.computeConfigHash();
            String hash2 = testEngine.computeConfigHash();

            assertEquals(hash1, hash2);
            assertNotNull(hash1);
            assertFalse(hash1.isEmpty());
            // SHA-256 應該產生 64 字元的 hex 字串
            assertEquals(64, hash1.length());
        }

        @Test
        @DisplayName("不同設定應產生不同的 configHash")
        void differentConfigShouldProduceDifferentHash() {
            DrainConfig config1 = DrainConfig.builder()
                    .maxDepth(3)
                    .similarityThreshold(0.4)
                    .build();
            DrainConfig config2 = DrainConfig.builder()
                    .maxDepth(4)
                    .similarityThreshold(0.5)
                    .build();

            DrainEngine engine1 = new DrainEngine(config1, simpleMasker);
            DrainEngine engine2 = new DrainEngine(config2, simpleMasker);

            assertNotEquals(engine1.computeConfigHash(), engine2.computeConfigHash());
        }

        @Test
        @DisplayName("restore() 應正確還原引擎狀態")
        void restoreShouldCorrectlyRestoreEngineState() {
            DrainEngine originalEngine = new DrainEngine(testConfig, simpleMasker);

            // 建立一些叢集
            originalEngine.parse("User john logged in");
            originalEngine.parse("User jane logged in");
            originalEngine.parse("Connection timeout error");

            int originalClusterCount = originalEngine.getClusterCount();
            var state = originalEngine.snapshot();

            // 建立新引擎並還原
            DrainEngine restoredEngine = new DrainEngine(testConfig, simpleMasker);
            restoredEngine.restore(state);

            // 驗證叢集數量相同
            assertEquals(originalClusterCount, restoredEngine.getClusterCount());
        }

        @Test
        @DisplayName("還原後的引擎行為應與原引擎一致")
        void restoredEngineShouldBehaveConsistently() {
            DrainEngine originalEngine = new DrainEngine(testConfig, simpleMasker);

            originalEngine.parse("User john logged in");
            originalEngine.parse("User jane logged in");

            var state = originalEngine.snapshot();

            // 建立新引擎並還原
            DrainEngine restoredEngine = new DrainEngine(testConfig, simpleMasker);
            restoredEngine.restore(state);

            // 解析相同的日誌，應該匹配到現有叢集
            ParseResult originalResult = originalEngine.parse("User admin logged in");
            ParseResult restoredResult = restoredEngine.parse("User admin logged in");

            // 兩個引擎應該有相同的行為
            assertEquals(originalResult.isNewCluster(), restoredResult.isNewCluster());
            assertEquals(originalResult.clusterId(), restoredResult.clusterId());
        }

        @Test
        @DisplayName("restore() 時 state 為 null 應拋出例外")
        void restoreShouldThrowWhenStateIsNull() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            assertThrows(IllegalArgumentException.class,
                    () -> testEngine.restore(null));
        }

        @Test
        @DisplayName("restore() 時 configHash 不匹配應拋出例外")
        void restoreShouldThrowWhenConfigHashMismatch() {
            DrainConfig differentConfig = DrainConfig.builder()
                    .maxDepth(5) // 不同的設定
                    .maxChildren(200)
                    .similarityThreshold(0.6)
                    .build();

            DrainEngine originalEngine = new DrainEngine(testConfig, simpleMasker);
            originalEngine.parse("Test log");
            var state = originalEngine.snapshot();

            DrainEngine differentEngine = new DrainEngine(differentConfig, simpleMasker);

            IllegalStateException exception = assertThrows(IllegalStateException.class,
                    () -> differentEngine.restore(state));
            assertTrue(exception.getMessage().contains("Config hash mismatch"));
        }

        @Test
        @DisplayName("snapshot() 應包含正確的叢集資訊")
        void snapshotShouldContainCorrectClusterInfo() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            testEngine.parse("User logged in successfully");
            testEngine.parse("User logged in successfully"); // 同一叢集
            testEngine.parse("Connection error occurred");   // 不同叢集

            var state = testEngine.snapshot();

            assertEquals(2, state.clusters().size());

            // 驗證叢集資訊
            var cluster1 = state.clusters().stream()
                    .filter(c -> c.id() == 1)
                    .findFirst()
                    .orElseThrow();
            assertEquals(2, cluster1.size()); // 兩筆日誌匹配
            assertFalse(cluster1.templateTokens().isEmpty());
        }

        @Test
        @DisplayName("snapshot() 應包含正確的樹結構")
        void snapshotShouldContainCorrectTreeStructure() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            testEngine.parse("User logged in");
            testEngine.parse("Error occurred now");

            var state = testEngine.snapshot();

            // 應該有樹結構（根據 token 長度分組）
            assertFalse(state.trees().isEmpty());
        }

        @Test
        @DisplayName("restore() 應清除現有狀態後再還原")
        void restoreShouldClearExistingStateBeforeRestoring() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            // 先解析一些日誌
            testEngine.parse("First log message");
            testEngine.parse("Second log message");
            assertEquals(2, testEngine.getClusterCount());

            // 建立只有一個叢集的狀態
            DrainEngine anotherEngine = new DrainEngine(testConfig, simpleMasker);
            anotherEngine.parse("Only one cluster");
            var state = anotherEngine.snapshot();

            // 還原到第一個引擎
            testEngine.restore(state);

            // 應該只有一個叢集
            assertEquals(1, testEngine.getClusterCount());
        }

        @Test
        @DisplayName("連續 snapshot 和 restore 應保持一致")
        void consecutiveSnapshotRestoreShouldBeConsistent() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            testEngine.parse("Log message one two three");
            testEngine.parse("Log message four five six");

            // 第一次快照
            var state1 = testEngine.snapshot();

            // 還原
            DrainEngine restored1 = new DrainEngine(testConfig, simpleMasker);
            restored1.restore(state1);

            // 第二次快照
            var state2 = restored1.snapshot();

            // 驗證兩次快照的內容應相同（除了時間戳）
            assertEquals(state1.version(), state2.version());
            assertEquals(state1.configHash(), state2.configHash());
            assertEquals(state1.clusters().size(), state2.clusters().size());
            assertEquals(state1.trees().size(), state2.trees().size());
        }

        @Test
        @DisplayName("空引擎的 snapshot 應正常工作")
        void emptyEngineSnapshotShouldWork() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            var state = testEngine.snapshot();

            assertNotNull(state);
            assertTrue(state.clusters().isEmpty());
            assertTrue(state.trees().isEmpty());
            assertEquals(1, state.nextClusterId());
        }

        @Test
        @DisplayName("還原空狀態應正常工作")
        void restoreEmptyStateShouldWork() {
            DrainEngine testEngine = new DrainEngine(testConfig, simpleMasker);

            // 先建立一些叢集
            testEngine.parse("Some log message");
            assertEquals(1, testEngine.getClusterCount());

            // 取得空引擎的狀態
            DrainEngine emptyEngine = new DrainEngine(testConfig, simpleMasker);
            var emptyState = emptyEngine.snapshot();

            // 還原空狀態
            testEngine.restore(emptyState);

            assertEquals(0, testEngine.getClusterCount());
        }
    }

    /**
     * 用於測試的指標收集器
     */
    private static class TestMetrics implements DrainMetrics {
        int parseCount = 0;
        long lastParseDurationNanos = 0;
        boolean lastParseIsNewCluster = false;

        int maskCount = 0;
        long lastMaskDurationNanos = 0;

        int evictionCount = 0;
        int lastClusterCount = 0;

        @Override
        public void recordParse(long durationNanos, boolean isNewCluster) {
            parseCount++;
            lastParseDurationNanos = durationNanos;
            lastParseIsNewCluster = isNewCluster;
        }

        @Override
        public void recordMask(long durationNanos) {
            maskCount++;
            lastMaskDurationNanos = durationNanos;
        }

        @Override
        public void recordEviction() {
            evictionCount++;
        }

        @Override
        public void updateClusterCount(int count) {
            lastClusterCount = count;
        }
    }

    @Nested
    @DisplayName("InputGuard 整合測試")
    class InputGuardIntegrationTests {

        private Masker simpleMasker;
        private DrainEngine testEngine;

        @BeforeEach
        void setUpInputGuardTests() {
            simpleMasker = new Masker() {
                @Override
                public String mask(String raw) { return raw; }
                @Override
                public String getVersion() { return "1.0"; }
            };
            testEngine = new DrainEngine(DrainConfig.defaults(), simpleMasker);
        }

        @Test
        @DisplayName("應移除 null bytes")
        void shouldRemoveNullBytes() {
            // 包含 null byte 的日誌
            String logWithNull = "User\0 logged\0 in";
            ParseResult result = testEngine.parse(logWithNull);

            // null bytes 應該被移除，模板不應包含 null bytes
            assertFalse(result.template().contains("\0"));
            assertEquals("User logged in", result.template());
        }

        @Test
        @DisplayName("應截斷過長的行")
        void shouldTruncateLongLines() {
            // 建立一個超長的日誌（超過 1MB）
            StringBuilder longLog = new StringBuilder();
            for (int i = 0; i < 1100000; i++) {
                longLog.append('A');
            }
            String veryLongLine = longLog.toString();

            // 應該不拋出例外，並且正確處理
            ParseResult result = testEngine.parse(veryLongLine);

            // maskedLine 應該被截斷
            assertTrue(result.maskedLine().length() <= 1024 * 1024);
            assertTrue(result.isNewCluster());
        }

        @Test
        @DisplayName("正常輸入不應受影響")
        void normalInputShouldNotBeAffected() {
            String normalLog = "User john logged in successfully";
            ParseResult result = testEngine.parse(normalLog);

            assertEquals("User john logged in successfully", result.template());
            assertTrue(result.isNewCluster());
        }

        @Test
        @DisplayName("空字串應正常處理")
        void emptyStringShouldBeHandled() {
            ParseResult result = testEngine.parse("");

            assertTrue(result.isNewCluster());
            assertEquals("", result.template());
        }

        @Test
        @DisplayName("只有 null bytes 的字串應變為空字串")
        void nullBytesOnlyStringShouldBecomeEmpty() {
            String nullBytesOnly = "\0\0\0";
            ParseResult result = testEngine.parse(nullBytesOnly);

            assertTrue(result.isNewCluster());
            assertEquals("", result.template());
        }

        @Test
        @DisplayName("混合 null bytes 和正常字元應正確處理")
        void mixedNullBytesAndNormalCharsShouldBeHandled() {
            String mixed = "Log\0 message\0 with\0 nulls";
            ParseResult result = testEngine.parse(mixed);

            assertFalse(result.template().contains("\0"));
            assertEquals("Log message with nulls", result.template());
        }

        @Test
        @DisplayName("日誌開頭的 null byte 應被移除")
        void nullByteAtStartShouldBeRemoved() {
            String logWithNullAtStart = "\0Starting application";
            ParseResult result = testEngine.parse(logWithNullAtStart);

            assertEquals("Starting application", result.template());
        }

        @Test
        @DisplayName("日誌結尾的 null byte 應被移除")
        void nullByteAtEndShouldBeRemoved() {
            String logWithNullAtEnd = "Application stopped\0";
            ParseResult result = testEngine.parse(logWithNullAtEnd);

            assertEquals("Application stopped", result.template());
        }

        @Test
        @DisplayName("截斷後的日誌仍應正確解析")
        void truncatedLogShouldStillParsCorrectly() {
            // 建立一個剛好超過限制的日誌
            StringBuilder longLog = new StringBuilder("Log ");
            for (int i = 0; i < 1024 * 1024; i++) {
                longLog.append('X');
            }
            String veryLongLine = longLog.toString();

            ParseResult result1 = testEngine.parse(veryLongLine);
            ParseResult result2 = testEngine.parse(veryLongLine);

            // 兩次解析應該匹配到同一叢集
            assertEquals(result1.clusterId(), result2.clusterId());
            assertFalse(result2.isNewCluster());
        }
    }
}
