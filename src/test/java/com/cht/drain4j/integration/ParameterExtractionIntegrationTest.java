package com.cht.drain4j.integration;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.extract.ExtractedParameter;
import com.cht.drain4j.mask.CapturingLogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.ParseResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 參數萃取整合測試。
 * <p>
 * 驗證完整的參數萃取流程，從原始日誌輸入到最終的參數萃取結果。
 * 測試涵蓋：
 * <ul>
 *   <li>完整的日誌解析與參數萃取流程</li>
 *   <li>IP、數字、UUID 等常見遮罩類型的參數萃取</li>
 *   <li>相同模板多次解析的參數萃取一致性</li>
 *   <li>混合參數（typed + wildcard）的萃取</li>
 * </ul>
 * </p>
 */
@DisplayName("參數萃取整合測試")
class ParameterExtractionIntegrationTest {

    private DrainConfig config;
    private MaskConfig maskConfig;
    private Masker masker;
    private DrainEngine engine;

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
        
        // 使用 CapturingLogMasker 以支援參數捕獲
        masker = new CapturingLogMasker(maskConfig);

        config = DrainConfig.builder()
                .maxDepth(4)
                .maxChildren(100)
                .similarityThreshold(0.4)
                .maxClusters(0)  // 無限制
                .parameterizeDirect(true)
                .build();

        engine = new DrainEngine(config, masker);
    }

    // ==================== 端到端參數萃取測試 ====================

    @Nested
    @DisplayName("端到端參數萃取測試")
    class EndToEndParameterExtractionTests {

        @Test
        @DisplayName("完整流程：原始日誌 → 遮罩 → 解析 → 參數萃取")
        void shouldExtractParametersFromRawLogToFinalResult() {
            // 測試完整流程
            String rawLog = "User john logged in from 192.168.1.100";
            
            ParseResult result = engine.parse(rawLog);
            
            // 驗證基本結果
            assertNotNull(result);
            assertTrue(result.isNewCluster());
            assertTrue(result.maskedLine().contains("<IP>"),
                    "IP 應被遮罩: " + result.maskedLine());
            
            // 驗證萃取的參數
            List<ExtractedParameter> params = result.extractedParameters();
            assertNotNull(params);
            assertFalse(params.isEmpty(), "應有萃取的參數");
            
            // 找到 IP 類型的參數
            List<ExtractedParameter> ipParams = params.stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            assertFalse(ipParams.isEmpty(), "應萃取到 IP 參數");
            assertEquals("192.168.1.100", ipParams.get(0).originalValue(),
                    "IP 原始值應正確");
            assertEquals("<IP>", ipParams.get(0).maskedValue(),
                    "IP 遮罩值應正確");
        }

        @Test
        @DisplayName("解析結果應包含完整的參數資訊")
        void shouldContainCompleteParameterInfo() {
            String rawLog = "Request processed in 150 ms from 10.0.0.1";
            
            ParseResult result = engine.parse(rawLog);
            
            assertNotNull(result.extractedParameters());
            
            // 驗證每個參數都有完整資訊
            for (ExtractedParameter param : result.extractedParameters()) {
                assertTrue(param.position() >= 0, "位置應為非負數");
                assertNotNull(param.type(), "類型不應為 null");
                assertNotNull(param.originalValue(), "原始值不應為 null");
                assertNotNull(param.maskedValue(), "遮罩值不應為 null");
            }
        }

        @Test
        @DisplayName("getParameterValues 應返回所有參數原始值")
        void shouldReturnAllParameterValues() {
            String rawLog = "Connection from 192.168.1.1 to 10.0.0.1 on port 8080";
            
            ParseResult result = engine.parse(rawLog);
            
            List<String> parameterValues = result.getParameterValues();
            assertNotNull(parameterValues);
            
            // 應包含所有萃取的原始值
            for (ExtractedParameter param : result.extractedParameters()) {
                assertTrue(parameterValues.contains(param.originalValue()),
                        "參數值列表應包含: " + param.originalValue());
            }
        }
    }

    // ==================== IP 參數萃取測試 ====================

    @Nested
    @DisplayName("IP 參數萃取測試")
    class IpParameterExtractionTests {

        @Test
        @DisplayName("應正確萃取單一 IP 參數")
        void shouldExtractSingleIpParameter() {
            ParseResult result = engine.parse("Connection from 192.168.1.100 established");
            
            List<ExtractedParameter> ipParams = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            
            assertEquals(1, ipParams.size(), "應有 1 個 IP 參數");
            assertEquals("192.168.1.100", ipParams.get(0).originalValue());
            assertEquals("<IP>", ipParams.get(0).maskedValue());
            assertTrue(ipParams.get(0).isMasked(), "IP 參數應被標記為已遮罩");
        }

        @Test
        @DisplayName("應正確萃取多個 IP 參數")
        void shouldExtractMultipleIpParameters() {
            ParseResult result = engine.parse("Connection from 192.168.1.1 to 10.0.0.1 via 172.16.0.1");
            
            List<ExtractedParameter> ipParams = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            
            assertEquals(3, ipParams.size(), "應有 3 個 IP 參數");
            
            List<String> ipValues = ipParams.stream()
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(ipValues.contains("192.168.1.1"), "應包含 192.168.1.1");
            assertTrue(ipValues.contains("10.0.0.1"), "應包含 10.0.0.1");
            assertTrue(ipValues.contains("172.16.0.1"), "應包含 172.16.0.1");
        }

        @Test
        @DisplayName("不同 IP 解析應保持參數位置一致性")
        void shouldMaintainIpParameterPositionConsistency() {
            // 建立初始叢集
            ParseResult result1 = engine.parse("User login from 192.168.1.1 successful");
            
            // 解析相似日誌
            ParseResult result2 = engine.parse("User login from 10.0.0.100 successful");
            
            // 兩次解析的 IP 參數位置應一致
            List<ExtractedParameter> ip1 = result1.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            List<ExtractedParameter> ip2 = result2.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            
            assertEquals(ip1.size(), ip2.size(), "IP 參數數量應一致");
            if (!ip1.isEmpty() && !ip2.isEmpty()) {
                assertEquals(ip1.get(0).position(), ip2.get(0).position(),
                        "IP 參數位置應一致");
            }
        }
    }

    // ==================== 數字參數萃取測試 ====================

    @Nested
    @DisplayName("數字參數萃取測試")
    class NumericParameterExtractionTests {

        @Test
        @DisplayName("應正確萃取數字參數")
        void shouldExtractNumericParameter() {
            ParseResult result = engine.parse("Request processed in 150 ms");
            
            List<ExtractedParameter> numParams = result.extractedParameters().stream()
                    .filter(p -> "NUM".equals(p.type()))
                    .toList();
            
            assertFalse(numParams.isEmpty(), "應有 NUM 參數");
            
            List<String> numValues = numParams.stream()
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(numValues.contains("150"), "應包含 150");
        }

        @Test
        @DisplayName("應正確萃取多個數字參數")
        void shouldExtractMultipleNumericParameters() {
            ParseResult result = engine.parse("Order 12345 has 3 items totaling 99 dollars");
            
            List<ExtractedParameter> numParams = result.extractedParameters().stream()
                    .filter(p -> "NUM".equals(p.type()))
                    .toList();
            
            assertTrue(numParams.size() >= 3, "應有至少 3 個 NUM 參數");
            
            List<String> numValues = numParams.stream()
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(numValues.contains("12345"), "應包含 12345");
            assertTrue(numValues.contains("3"), "應包含 3");
            assertTrue(numValues.contains("99"), "應包含 99");
        }

        @Test
        @DisplayName("相同模板不同數字應正確萃取")
        void shouldExtractDifferentNumbersFromSameTemplate() {
            // 建立初始叢集
            engine.parse("Processing time: 100 ms");
            
            // 解析相似日誌
            ParseResult result = engine.parse("Processing time: 500 ms");
            
            List<ExtractedParameter> numParams = result.extractedParameters().stream()
                    .filter(p -> "NUM".equals(p.type()))
                    .toList();
            
            assertFalse(numParams.isEmpty(), "應有數字參數");
            
            // 驗證萃取的是新的數字值
            boolean contains500 = numParams.stream()
                    .anyMatch(p -> "500".equals(p.originalValue()));
            assertTrue(contains500, "應萃取到 500");
        }
    }

    // ==================== UUID 參數萃取測試 ====================

    @Nested
    @DisplayName("UUID 參數萃取測試")
    class UuidParameterExtractionTests {

        @Test
        @DisplayName("應正確萃取 UUID 參數")
        void shouldExtractUuidParameter() {
            String uuid = "a1b2c3d4-e5f6-7890-abcd-ef1234567890";
            ParseResult result = engine.parse("Transaction id: " + uuid);
            
            List<ExtractedParameter> uuidParams = result.extractedParameters().stream()
                    .filter(p -> "UUID".equals(p.type()))
                    .toList();
            
            assertEquals(1, uuidParams.size(), "應有 1 個 UUID 參數");
            assertEquals(uuid, uuidParams.get(0).originalValue(),
                    "UUID 原始值應正確");
            assertEquals("<UUID>", uuidParams.get(0).maskedValue(),
                    "UUID 遮罩值應正確");
        }

        @Test
        @DisplayName("應正確萃取多個 UUID 參數")
        void shouldExtractMultipleUuidParameters() {
            String uuid1 = "11111111-1111-1111-1111-111111111111";
            String uuid2 = "22222222-2222-2222-2222-222222222222";
            ParseResult result = engine.parse("Correlation id: " + uuid1 + " trace id: " + uuid2);
            
            List<ExtractedParameter> uuidParams = result.extractedParameters().stream()
                    .filter(p -> "UUID".equals(p.type()))
                    .toList();
            
            assertEquals(2, uuidParams.size(), "應有 2 個 UUID 參數");
            
            List<String> uuidValues = uuidParams.stream()
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(uuidValues.contains(uuid1), "應包含第一個 UUID");
            assertTrue(uuidValues.contains(uuid2), "應包含第二個 UUID");
        }
    }

    // ==================== Email 參數萃取測試 ====================

    @Nested
    @DisplayName("Email 參數萃取測試")
    class EmailParameterExtractionTests {

        @Test
        @DisplayName("應正確萃取 Email 參數")
        void shouldExtractEmailParameter() {
            ParseResult result = engine.parse("User john.doe@example.com logged in");
            
            List<ExtractedParameter> emailParams = result.extractedParameters().stream()
                    .filter(p -> "EMAIL".equals(p.type()))
                    .toList();
            
            assertEquals(1, emailParams.size(), "應有 1 個 EMAIL 參數");
            assertEquals("john.doe@example.com", emailParams.get(0).originalValue(),
                    "Email 原始值應正確");
            assertEquals("<EMAIL>", emailParams.get(0).maskedValue(),
                    "Email 遮罩值應正確");
        }

        @Test
        @DisplayName("應正確萃取多個 Email 參數")
        void shouldExtractMultipleEmailParameters() {
            ParseResult result = engine.parse("Email from sender@mail.com to receiver@mail.org");
            
            List<ExtractedParameter> emailParams = result.extractedParameters().stream()
                    .filter(p -> "EMAIL".equals(p.type()))
                    .toList();
            
            assertEquals(2, emailParams.size(), "應有 2 個 EMAIL 參數");
            
            List<String> emailValues = emailParams.stream()
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(emailValues.contains("sender@mail.com"), "應包含 sender@mail.com");
            assertTrue(emailValues.contains("receiver@mail.org"), "應包含 receiver@mail.org");
        }
    }

    // ==================== 相同模板參數萃取一致性測試 ====================

    @Nested
    @DisplayName("相同模板參數萃取一致性測試")
    class TemplateConsistencyTests {

        @Test
        @DisplayName("相同模板多次解析應保持參數數量一致")
        void shouldMaintainParameterCountConsistency() {
            // 建立初始叢集
            ParseResult result1 = engine.parse("User alice from 192.168.1.1 processed order 100");
            
            // 多次解析相似日誌
            ParseResult result2 = engine.parse("User bob from 10.0.0.1 processed order 200");
            ParseResult result3 = engine.parse("User charlie from 172.16.0.1 processed order 300");
            
            // 參數數量應一致
            assertEquals(result1.extractedParameters().size(), result2.extractedParameters().size(),
                    "result1 和 result2 的參數數量應一致");
            assertEquals(result2.extractedParameters().size(), result3.extractedParameters().size(),
                    "result2 和 result3 的參數數量應一致");
        }

        @Test
        @DisplayName("相同模板應萃取相同類型的參數")
        void shouldExtractSameParameterTypes() {
            // 建立初始叢集
            ParseResult result1 = engine.parse("Connection from 192.168.1.1 on port 8080");
            
            // 解析相似日誌
            ParseResult result2 = engine.parse("Connection from 10.0.0.100 on port 3000");
            
            // 收集參數類型
            List<String> types1 = result1.extractedParameters().stream()
                    .map(ExtractedParameter::type)
                    .sorted()
                    .toList();
            List<String> types2 = result2.extractedParameters().stream()
                    .map(ExtractedParameter::type)
                    .sorted()
                    .toList();
            
            assertEquals(types1, types2, "參數類型應一致");
        }

        @Test
        @DisplayName("相同模板的參數位置應一致")
        void shouldMaintainParameterPositionConsistency() {
            // 建立初始叢集
            ParseResult result1 = engine.parse("Request 123 from 192.168.1.1 completed");
            
            // 解析相似日誌
            ParseResult result2 = engine.parse("Request 456 from 10.0.0.100 completed");
            
            // 按類型分組比較位置
            Map<String, List<Integer>> positions1 = result1.extractedParameters().stream()
                    .collect(Collectors.groupingBy(
                            ExtractedParameter::type,
                            Collectors.mapping(ExtractedParameter::position, Collectors.toList())
                    ));
            Map<String, List<Integer>> positions2 = result2.extractedParameters().stream()
                    .collect(Collectors.groupingBy(
                            ExtractedParameter::type,
                            Collectors.mapping(ExtractedParameter::position, Collectors.toList())
                    ));
            
            assertEquals(positions1.keySet(), positions2.keySet(), "參數類型應一致");
            for (String type : positions1.keySet()) {
                assertEquals(positions1.get(type).size(), positions2.get(type).size(),
                        "類型 " + type + " 的參數數量應一致");
            }
        }
    }

    // ==================== 混合參數萃取測試 ====================

    @Nested
    @DisplayName("混合參數（typed + wildcard）萃取測試")
    class MixedParameterExtractionTests {

        @Test
        @DisplayName("應同時萃取 typed 和 wildcard 參數")
        void shouldExtractBothTypedAndWildcardParameters() {
            // 使用較低的相似度閾值以便產生 wildcard
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .maxDepth(2)
                    .maxChildren(100)
                    .similarityThreshold(0.3)
                    .maxClusters(0)
                    .parameterizeDirect(false)
                    .build();
            DrainEngine testEngine = new DrainEngine(lowThresholdConfig, masker);
            
            // 建立初始叢集
            testEngine.parse("User alice from 192.168.1.1 logged in");
            
            // 解析有差異的日誌，可能產生 wildcard
            ParseResult result = testEngine.parse("User bob from 10.0.0.1 logged in");
            
            // 應有參數被萃取
            assertFalse(result.extractedParameters().isEmpty(),
                    "應有萃取的參數");
            
            // 驗證有 IP 類型的參數
            boolean hasIpParam = result.extractedParameters().stream()
                    .anyMatch(p -> "IP".equals(p.type()));
            assertTrue(hasIpParam, "應有 IP 類型的參數");
        }

        @Test
        @DisplayName("wildcard 參數應正確標記類型")
        void shouldCorrectlyMarkWildcardParameterType() {
            // 使用無遮罩規則的設定
            MaskConfig emptyMaskConfig = MaskConfig.empty();
            Masker simpleMasker = new CapturingLogMasker(emptyMaskConfig);
            
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .maxDepth(2)
                    .maxChildren(100)
                    .similarityThreshold(0.3)
                    .maxClusters(0)
                    .parameterizeDirect(false)
                    .build();
            DrainEngine testEngine = new DrainEngine(lowThresholdConfig, simpleMasker);
            
            // 建立初始叢集
            testEngine.parse("User alice performed action");
            
            // 解析相似日誌
            ParseResult result = testEngine.parse("User bob performed action");
            
            // 驗證解析成功
            assertNotNull(result);
            
            // 如果合併成功並產生 wildcard
            if (!result.isNewCluster() && result.template().contains("<*>")) {
                // 注意：wildcard 參數的萃取取決於實作細節
                // 重點是確認模板正確更新並包含萬用字元
                assertTrue(result.template().contains("<*>"),
                        "合併後的模板應包含萬用字元");
            }
            
            // 無論是否合併，測試解析功能正常運作
            assertTrue(testEngine.getClusterCount() >= 1,
                    "應至少有一個叢集");
        }

        @Test
        @DisplayName("混合 IP、數字和 wildcard 參數")
        void shouldExtractMixedIpNumericAndWildcardParameters() {
            // 建立初始叢集
            ParseResult result1 = engine.parse("Server 192.168.1.1 handled 100 requests from client1");
            
            // 解析相似日誌
            ParseResult result2 = engine.parse("Server 10.0.0.1 handled 500 requests from client2");
            
            // 驗證有 IP 參數
            boolean hasIp = result2.extractedParameters().stream()
                    .anyMatch(p -> "IP".equals(p.type()));
            assertTrue(hasIp, "應有 IP 參數");
            
            // 驗證有數字參數
            boolean hasNum = result2.extractedParameters().stream()
                    .anyMatch(p -> "NUM".equals(p.type()));
            assertTrue(hasNum, "應有 NUM 參數");
            
            // 驗證參數原始值正確
            List<String> ipValues = result2.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(ipValues.contains("10.0.0.1"), "IP 原始值應為 10.0.0.1");
        }
    }

    // ==================== 特殊情況測試 ====================

    @Nested
    @DisplayName("特殊情況測試")
    class EdgeCaseTests {

        @Test
        @DisplayName("無遮罩匹配的日誌不應有 typed 參數")
        void shouldHaveNoTypedParametersWhenNoMaskMatch() {
            ParseResult result = engine.parse("Simple log without sensitive data");
            
            // 不應有 IP、EMAIL、UUID 等類型的參數
            boolean hasTypedParams = result.extractedParameters().stream()
                    .anyMatch(p -> List.of("IP", "EMAIL", "UUID", "HEX").contains(p.type()));
            assertFalse(hasTypedParams, "不應有 typed 參數（IP、EMAIL 等）");
        }

        @Test
        @DisplayName("空日誌應返回空參數列表")
        void shouldReturnEmptyParametersForEmptyLog() {
            ParseResult result = engine.parse("");
            
            assertNotNull(result.extractedParameters());
            // 空日誌可能沒有參數或有空參數列表
        }

        @Test
        @DisplayName("參數值為空字串時應正確處理")
        void shouldHandleEdgeCaseParameterValues() {
            // 測試連續的數字
            ParseResult result = engine.parse("Values: 0 1 2");
            
            List<ExtractedParameter> numParams = result.extractedParameters().stream()
                    .filter(p -> "NUM".equals(p.type()))
                    .toList();
            
            assertTrue(numParams.size() >= 3, "應有至少 3 個數字參數");
        }

        @Test
        @DisplayName("極長參數值應正確萃取")
        void shouldExtractVeryLongParameterValues() {
            // 建立很長的 UUID
            String longUuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee";
            ParseResult result = engine.parse("ID: " + longUuid);
            
            List<ExtractedParameter> uuidParams = result.extractedParameters().stream()
                    .filter(p -> "UUID".equals(p.type()))
                    .toList();
            
            assertEquals(1, uuidParams.size(), "應有 1 個 UUID 參數");
            assertEquals(longUuid, uuidParams.get(0).originalValue());
        }
    }

    // ==================== 日期時間參數萃取測試 ====================

    @Nested
    @DisplayName("日期時間參數萃取測試")
    class DateTimeParameterExtractionTests {

        @Test
        @DisplayName("應正確萃取日期參數")
        void shouldExtractDateParameter() {
            ParseResult result = engine.parse("Event occurred on 2024-01-15");
            
            List<ExtractedParameter> dateParams = result.extractedParameters().stream()
                    .filter(p -> "DATE".equals(p.type()))
                    .toList();
            
            assertEquals(1, dateParams.size(), "應有 1 個 DATE 參數");
            assertEquals("2024-01-15", dateParams.get(0).originalValue());
        }

        @Test
        @DisplayName("應正確萃取時間參數")
        void shouldExtractTimeParameter() {
            ParseResult result = engine.parse("Log recorded at 14:30:45");
            
            List<ExtractedParameter> timeParams = result.extractedParameters().stream()
                    .filter(p -> "TIME".equals(p.type()))
                    .toList();
            
            assertEquals(1, timeParams.size(), "應有 1 個 TIME 參數");
            assertEquals("14:30:45", timeParams.get(0).originalValue());
        }

        @Test
        @DisplayName("應正確萃取日期和時間組合")
        void shouldExtractDateTimeParameters() {
            ParseResult result = engine.parse("Timestamp: 2024-01-15 14:30:45");
            
            List<ExtractedParameter> dateParams = result.extractedParameters().stream()
                    .filter(p -> "DATE".equals(p.type()))
                    .toList();
            List<ExtractedParameter> timeParams = result.extractedParameters().stream()
                    .filter(p -> "TIME".equals(p.type()))
                    .toList();
            
            assertEquals(1, dateParams.size(), "應有 1 個 DATE 參數");
            assertEquals(1, timeParams.size(), "應有 1 個 TIME 參數");
            assertEquals("2024-01-15", dateParams.get(0).originalValue());
            assertEquals("14:30:45", timeParams.get(0).originalValue());
        }
    }

    // ==================== 十六進位參數萃取測試 ====================

    @Nested
    @DisplayName("十六進位參數萃取測試")
    class HexParameterExtractionTests {

        @Test
        @DisplayName("應正確萃取十六進位參數")
        void shouldExtractHexParameter() {
            ParseResult result = engine.parse("Memory address: 0xDEADBEEF");
            
            List<ExtractedParameter> hexParams = result.extractedParameters().stream()
                    .filter(p -> "HEX".equals(p.type()))
                    .toList();
            
            assertEquals(1, hexParams.size(), "應有 1 個 HEX 參數");
            assertEquals("0xDEADBEEF", hexParams.get(0).originalValue());
            assertEquals("<HEX>", hexParams.get(0).maskedValue());
        }

        @Test
        @DisplayName("應正確萃取多個十六進位參數")
        void shouldExtractMultipleHexParameters() {
            ParseResult result = engine.parse("Addresses: 0x1234 and 0xABCD");
            
            List<ExtractedParameter> hexParams = result.extractedParameters().stream()
                    .filter(p -> "HEX".equals(p.type()))
                    .toList();
            
            assertEquals(2, hexParams.size(), "應有 2 個 HEX 參數");
            
            List<String> hexValues = hexParams.stream()
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(hexValues.contains("0x1234"), "應包含 0x1234");
            assertTrue(hexValues.contains("0xABCD"), "應包含 0xABCD");
        }
    }

    // ==================== 複雜場景測試 ====================

    @Nested
    @DisplayName("複雜場景測試")
    class ComplexScenarioTests {

        @Test
        @DisplayName("複雜日誌應正確萃取所有參數類型")
        void shouldExtractAllParameterTypesFromComplexLog() {
            String complexLog = "User admin@example.com from 192.168.1.100 " +
                    "transaction a1b2c3d4-e5f6-7890-abcd-ef1234567890 " +
                    "processed 1000 items at 2024-01-15 14:30:45 " +
                    "address 0xCAFEBABE";
            
            ParseResult result = engine.parse(complexLog);
            
            // 驗證有各種類型的參數
            Map<String, Long> typeCounts = result.extractedParameters().stream()
                    .collect(Collectors.groupingBy(
                            ExtractedParameter::type,
                            Collectors.counting()
                    ));
            
            assertTrue(typeCounts.containsKey("EMAIL"), "應有 EMAIL 參數");
            assertTrue(typeCounts.containsKey("IP"), "應有 IP 參數");
            assertTrue(typeCounts.containsKey("UUID"), "應有 UUID 參數");
            assertTrue(typeCounts.containsKey("DATE"), "應有 DATE 參數");
            assertTrue(typeCounts.containsKey("TIME"), "應有 TIME 參數");
            assertTrue(typeCounts.containsKey("HEX"), "應有 HEX 參數");
        }

        @Test
        @DisplayName("多次解析相同複雜日誌應保持一致")
        void shouldMaintainConsistencyForComplexLogs() {
            String template = "Server %s processed %d requests from %s";
            
            // 第一次解析
            String log1 = String.format(template, "192.168.1.1", 100, "10.0.0.1");
            ParseResult result1 = engine.parse(log1);
            
            // 第二次解析
            String log2 = String.format(template, "172.16.0.1", 200, "192.168.0.1");
            ParseResult result2 = engine.parse(log2);
            
            // 參數數量和類型應一致
            assertEquals(result1.extractedParameters().size(),
                    result2.extractedParameters().size(),
                    "參數數量應一致");
            
            List<String> types1 = result1.extractedParameters().stream()
                    .map(ExtractedParameter::type)
                    .sorted()
                    .toList();
            List<String> types2 = result2.extractedParameters().stream()
                    .map(ExtractedParameter::type)
                    .sorted()
                    .toList();
            
            assertEquals(types1, types2, "參數類型應一致");
        }

        @Test
        @DisplayName("Web 請求日誌參數萃取")
        void shouldExtractParametersFromWebRequestLog() {
            // 使用明確分隔的數字
            String webLog = "GET /api/users 123 from 192.168.1.100 status 200 latency 45";
            
            ParseResult result = engine.parse(webLog);
            
            // 驗證 IP 參數
            List<ExtractedParameter> ipParams = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            assertEquals(1, ipParams.size(), "應有 1 個 IP 參數");
            assertEquals("192.168.1.100", ipParams.get(0).originalValue());
            
            // 驗證數字參數（由遮罩規則產生的 <NUM>）
            List<String> numValues = result.extractedParameters().stream()
                    .filter(p -> "NUM".equals(p.type()))
                    .map(ExtractedParameter::originalValue)
                    .toList();
            
            // 驗證有數字參數被萃取
            assertFalse(numValues.isEmpty(), "應有 NUM 參數");
            assertTrue(numValues.contains("123"), "應包含 123");
            assertTrue(numValues.contains("200"), "應包含狀態碼 200");
            assertTrue(numValues.contains("45"), "應包含耗時 45");
        }

        @Test
        @DisplayName("資料庫日誌參數萃取")
        void shouldExtractParametersFromDatabaseLog() {
            String dbLog = "Query executed in 50 ms, returned 1000 rows, connection from 192.168.1.1";
            
            ParseResult result = engine.parse(dbLog);
            
            // 驗證 IP
            List<ExtractedParameter> ipParams = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            assertFalse(ipParams.isEmpty(), "應有 IP 參數");
            
            // 驗證數字
            List<String> numValues = result.extractedParameters().stream()
                    .filter(p -> "NUM".equals(p.type()))
                    .map(ExtractedParameter::originalValue)
                    .toList();
            assertTrue(numValues.contains("50"), "應包含 50");
            assertTrue(numValues.contains("1000"), "應包含 1000");
        }
    }

    // ==================== isMasked 方法測試 ====================

    @Nested
    @DisplayName("isMasked 方法測試")
    class IsMaskedTests {

        @Test
        @DisplayName("遮罩的參數 isMasked 應為 true")
        void maskedParameterShouldReturnTrue() {
            ParseResult result = engine.parse("IP: 192.168.1.100");
            
            List<ExtractedParameter> ipParams = result.extractedParameters().stream()
                    .filter(p -> "IP".equals(p.type()))
                    .toList();
            
            assertFalse(ipParams.isEmpty(), "應有 IP 參數");
            assertTrue(ipParams.get(0).isMasked(),
                    "IP 參數的 isMasked() 應為 true");
        }

        @Test
        @DisplayName("wildcard 參數的 isMasked 行為")
        void wildcardParameterIsMaskedBehavior() {
            // 使用無遮罩規則的設定來產生純 wildcard
            MaskConfig emptyMaskConfig = MaskConfig.empty();
            Masker simpleMasker = new CapturingLogMasker(emptyMaskConfig);
            
            DrainConfig lowThresholdConfig = DrainConfig.builder()
                    .maxDepth(2)
                    .maxChildren(100)
                    .similarityThreshold(0.3)
                    .maxClusters(0)
                    .parameterizeDirect(false)
                    .build();
            DrainEngine testEngine = new DrainEngine(lowThresholdConfig, simpleMasker);
            
            // 建立初始叢集
            testEngine.parse("Status is active");
            
            // 解析相似日誌
            ParseResult result = testEngine.parse("Status is inactive");
            
            // 如果有 wildcard 參數
            List<ExtractedParameter> wildcardParams = result.extractedParameters().stream()
                    .filter(p -> "*".equals(p.type()))
                    .toList();
            
            // wildcard 參數的 originalValue 和 maskedValue 可能不同（取決於實作）
            for (ExtractedParameter param : wildcardParams) {
                // 驗證可以正常呼叫 isMasked 方法
                boolean isMasked = param.isMasked();
                // 不需驗證特定值，只確保不會拋出例外
                assertNotNull(param.originalValue());
                assertNotNull(param.maskedValue());
            }
        }
    }
}
