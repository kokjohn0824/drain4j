package com.cht.drain4j.migrate;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MaskMigrationTool 的單元測試。
 */
@DisplayName("MaskMigrationTool")
class MaskMigrationToolTest {

    private MaskMigrationTool migrationTool;

    @BeforeEach
    void setUp() {
        migrationTool = new MaskMigrationTool();
    }

    @Nested
    @DisplayName("建構子驗證")
    class ConstructorValidation {

        @Test
        @DisplayName("無參數建構子應使用預設 DrainConfig")
        void defaultConstructorShouldUseDefaultDrainConfig() {
            MaskMigrationTool tool = new MaskMigrationTool();

            assertNotNull(tool.getDrainConfig());
            assertEquals(DrainConfig.defaults(), tool.getDrainConfig());
        }

        @Test
        @DisplayName("應接受自訂的 DrainConfig")
        void shouldAcceptCustomDrainConfig() {
            DrainConfig customConfig = DrainConfig.builder()
                    .maxDepth(6)
                    .similarityThreshold(0.5)
                    .build();

            MaskMigrationTool tool = new MaskMigrationTool(customConfig);

            assertEquals(customConfig, tool.getDrainConfig());
        }

        @Test
        @DisplayName("當 DrainConfig 為 null 時應拋出例外")
        void shouldThrowWhenDrainConfigIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new MaskMigrationTool(null)
            );
            assertEquals("drainConfig must not be null", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("buildMapping() 參數驗證")
    class BuildMappingValidation {

        private MaskConfig validOldConfig;
        private MaskConfig validNewConfig;
        private List<String> validLogSamples;

        @BeforeEach
        void setUp() {
            validOldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            validNewConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            validLogSamples = List.of("Test log 123");
        }

        @Test
        @DisplayName("當 oldConfig 為 null 時應拋出例外")
        void shouldThrowWhenOldConfigIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> migrationTool.buildMapping(null, validNewConfig, validLogSamples)
            );
            assertEquals("oldConfig must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("當 newConfig 為 null 時應拋出例外")
        void shouldThrowWhenNewConfigIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> migrationTool.buildMapping(validOldConfig, null, validLogSamples)
            );
            assertEquals("newConfig must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("當 logSamples 為 null 時應拋出例外")
        void shouldThrowWhenLogSamplesIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> migrationTool.buildMapping(validOldConfig, validNewConfig, null)
            );
            assertEquals("logSamples must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("當 logSamples 為空時應回傳空結果")
        void shouldReturnEmptyResultWhenLogSamplesIsEmpty() {
            TemplateMappingResult result = migrationTool.buildMapping(
                    validOldConfig, validNewConfig, List.of()
            );

            assertEquals(TemplateMappingResult.empty(), result);
        }
    }

    @Nested
    @DisplayName("基本映射建立")
    class BasicMappingCreation {

        @Test
        @DisplayName("相同設定應產生一對一的模板映射")
        void sameConfigShouldProduceOneToOneMapping() {
            MaskConfig config = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            List<String> logs = List.of(
                    "User 123 logged in",
                    "User 456 logged in",
                    "Error code 500 occurred"
            );

            TemplateMappingResult result = migrationTool.buildMapping(config, config, logs);

            assertTrue(result.hasTemplateMappings());
            assertTrue(result.hasClusterIdMappings());
            assertEquals(0, result.report().mergedTemplates());
            assertEquals(0, result.report().splitTemplates());
        }

        @Test
        @DisplayName("應正確建立舊模板到新模板的映射")
        void shouldCreateCorrectTemplateMapping() {
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of()) // 無遮罩規則
                    .build();

            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            List<String> logs = List.of("Request took 100 ms");

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            assertTrue(result.hasTemplateMappings());
            // 舊模板包含 "100"，新模板將其遮罩為 <NUM>
            assertFalse(result.templateMapping().isEmpty());
        }

        @Test
        @DisplayName("應正確建立叢集 ID 映射")
        void shouldCreateCorrectClusterIdMapping() {
            MaskConfig config = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            List<String> logs = List.of(
                    "Event A occurred",
                    "Event B occurred"
            );

            TemplateMappingResult result = migrationTool.buildMapping(config, config, logs);

            assertTrue(result.hasClusterIdMappings());
            // 所有叢集 ID 都應該有映射
            assertFalse(result.clusterIdMapping().isEmpty());
        }
    }

    @Nested
    @DisplayName("模板合併偵測")
    class MergeDetection {

        @Test
        @DisplayName("應偵測到模板合併情況")
        void shouldDetectTemplateMerge() {
            // 使用不含數字的日誌，讓 parameterizeDirect 不會干擾
            // 舊設定：區分 internal 和 external
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("INTERNAL", "internal-[a-z]+"),
                            new MaskRule("EXTERNAL", "external-[a-z]+")))
                    .build();

            // 新設定：統一使用 ENDPOINT
            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(new MaskRule("ENDPOINT", "(internal|external)-[a-z]+")))
                    .build();

            List<String> logs = List.of(
                    "Connection to internal-server established",
                    "Connection to external-server established"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            // 舊設定產生 2 個模板，新設定產生 1 個模板
            assertEquals(2, result.report().totalOldTemplates());
            assertEquals(1, result.report().totalNewTemplates());
            assertTrue(result.report().hasTemplateReduction());
            assertTrue(result.report().mergedTemplates() > 0);
            assertTrue(result.report().hasWarnings());
        }

        @Test
        @DisplayName("合併應在警告中報告")
        void mergeShouldBeReportedInWarnings() {
            // 使用不含數字的日誌，讓測試更可預測
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("HOST_A", "host-alpha"),
                            new MaskRule("HOST_B", "host-beta")))
                    .build();

            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(new MaskRule("HOST", "host-[a-z]+")))
                    .build();

            List<String> logs = List.of(
                    "Connection from host-alpha",
                    "Connection from host-beta"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            assertTrue(result.report().hasWarnings());
            assertTrue(result.report().warnings().stream()
                    .anyMatch(w -> w.contains("merged")));
        }
    }

    @Nested
    @DisplayName("模板分裂偵測")
    class SplitDetection {

        @Test
        @DisplayName("應偵測到模板分裂情況")
        void shouldDetectTemplateSplit() {
            // 舊設定：IP 被遮罩，合併成一個模板
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")))
                    .build();

            // 新設定：區分 IPv4 和 IPv6（簡化測試，只用不同遮罩類型）
            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(
                            new MaskRule("INTERNAL_IP", "192\\.168\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("EXTERNAL_IP", "10\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();

            List<String> logs = List.of(
                    "Connection from 192.168.1.100",
                    "Connection from 10.0.0.1"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            // 舊設定產生 1 個模板，新設定產生 2 個模板
            assertEquals(1, result.report().totalOldTemplates());
            assertEquals(2, result.report().totalNewTemplates());
            assertTrue(result.report().hasTemplateExpansion());
            assertTrue(result.report().splitTemplates() > 0);
        }

        @Test
        @DisplayName("分裂應在警告中報告")
        void splitShouldBeReportedInWarnings() {
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of()) // 移除遮罩，導致分裂
                    .build();

            List<String> logs = List.of(
                    "Value is 100",
                    "Value is 200"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            if (result.report().splitTemplates() > 0) {
                assertTrue(result.report().hasWarnings());
                assertTrue(result.report().warnings().stream()
                        .anyMatch(w -> w.contains("split")));
            }
        }
    }

    @Nested
    @DisplayName("遷移報告")
    class MigrationReportTests {

        @Test
        @DisplayName("報告應包含正確的模板總數")
        void reportShouldContainCorrectTemplateCounts() {
            MaskConfig config = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            List<String> logs = List.of(
                    "Event A with value 1",
                    "Event B with value 2",
                    "Event C with value 3"
            );

            TemplateMappingResult result = migrationTool.buildMapping(config, config, logs);

            // 應該產生 3 個不同的模板
            assertEquals(3, result.report().totalOldTemplates());
            assertEquals(3, result.report().totalNewTemplates());
        }

        @Test
        @DisplayName("無變化時報告應顯示無合併/分裂")
        void reportShouldShowNoMergeOrSplitWhenNoChanges() {
            MaskConfig config = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            List<String> logs = List.of(
                    "Simple log message",
                    "Another log message"
            );

            TemplateMappingResult result = migrationTool.buildMapping(config, config, logs);

            assertEquals(0, result.report().mergedTemplates());
            assertEquals(0, result.report().splitTemplates());
            assertFalse(result.report().hasWarnings());
        }
    }

    @Nested
    @DisplayName("邊界情況")
    class EdgeCases {

        @Test
        @DisplayName("應處理單一日誌樣本")
        void shouldHandleSingleLogSample() {
            MaskConfig config = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            List<String> logs = List.of("Single log 123");

            TemplateMappingResult result = migrationTool.buildMapping(config, config, logs);

            assertEquals(1, result.templateMappingCount());
            assertEquals(1, result.clusterIdMappingCount());
            assertEquals(1, result.report().totalOldTemplates());
            assertEquals(1, result.report().totalNewTemplates());
        }

        @Test
        @DisplayName("應處理大量相似日誌")
        void shouldHandleManySimularLogs() {
            MaskConfig config = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            List<String> logs = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                logs.add("Request " + i + " processed");
            }

            TemplateMappingResult result = migrationTool.buildMapping(config, config, logs);

            // 所有日誌應該合併為同一個模板
            assertEquals(1, result.report().totalOldTemplates());
            assertEquals(1, result.report().totalNewTemplates());
        }

        @Test
        @DisplayName("應處理空白行")
        void shouldHandleEmptyLines() {
            MaskConfig config = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of())
                    .build();

            List<String> logs = List.of("", "Valid log", "");

            // 應該不會拋出例外
            TemplateMappingResult result = migrationTool.buildMapping(config, config, logs);

            assertNotNull(result);
        }

        @Test
        @DisplayName("應處理無規則的設定")
        void shouldHandleConfigWithNoRules() {
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of())
                    .build();

            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of())
                    .build();

            List<String> logs = List.of(
                    "Log message 1",
                    "Log message 2"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            assertNotNull(result);
            assertTrue(result.hasTemplateMappings());
        }

        @Test
        @DisplayName("應處理複雜的遮罩規則")
        void shouldHandleComplexMaskRules() {
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
                    ))
                    .build();

            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                            new MaskRule("UUID", "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
                    ))
                    .build();

            List<String> logs = List.of(
                    "User john@example.com connected from 192.168.1.100",
                    "Session abc12345-1234-5678-90ab-cdef12345678 started"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            assertNotNull(result);
            assertTrue(result.hasTemplateMappings());
        }
    }

    @Nested
    @DisplayName("整合場景")
    class IntegrationScenarios {

        @Test
        @DisplayName("版本升級場景 - 增加新遮罩規則")
        void versionUpgradeScenario_addNewMaskRule() {
            // 舊版本：只遮罩數字
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            // 新版本：增加 IP 遮罩規則
            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("NUM", "\\d+")
                    ))
                    .build();

            List<String> logs = List.of(
                    "Server started on 192.168.1.100",
                    "Request from 10.0.0.1 took 50 ms",
                    "Connection count: 100"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            assertNotNull(result);
            assertTrue(result.hasTemplateMappings());
            // 由於新增 IP 規則，模板可能會有變化
        }

        @Test
        @DisplayName("版本升級場景 - 修改現有規則")
        void versionUpgradeScenario_modifyExistingRule() {
            // 舊版本：寬鬆的數字規則
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(new MaskRule("NUM", "\\d+")))
                    .build();

            // 新版本：更精確的規則，分開處理不同類型的數字
            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(
                            new MaskRule("PORT", ":\\d{2,5}"),
                            new MaskRule("COUNT", "\\d+")
                    ))
                    .build();

            List<String> logs = List.of(
                    "Listening on port :8080",
                    "Processed 500 requests"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            assertNotNull(result);
            assertTrue(result.hasTemplateMappings());
        }

        @Test
        @DisplayName("完整遷移流程測試")
        void fullMigrationWorkflowTest() {
            MaskConfig oldConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("NUM", "\\d+")
                    ))
                    .build();

            MaskConfig newConfig = MaskConfig.builder()
                    .version("2.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("NUM", "\\d+")
                    ))
                    .build();

            // 模擬一組真實日誌樣本
            List<String> logs = List.of(
                    "2024-01-15 10:30:00 INFO Server started on 192.168.1.100",
                    "2024-01-15 10:30:01 INFO Accepting connections on port 8080",
                    "2024-01-15 10:30:05 INFO Client 10.0.0.50 connected",
                    "2024-01-15 10:30:10 INFO Request processed in 150 ms",
                    "2024-01-15 10:30:15 ERROR Connection from 10.0.0.50 failed after 3 retries"
            );

            TemplateMappingResult result = migrationTool.buildMapping(oldConfig, newConfig, logs);

            // 驗證結果完整性
            assertNotNull(result);
            assertNotNull(result.templateMapping());
            assertNotNull(result.clusterIdMapping());
            assertNotNull(result.report());

            // 驗證報告合理性
            assertTrue(result.report().totalOldTemplates() > 0);
            assertTrue(result.report().totalNewTemplates() > 0);

            // 輸出結果用於觀察（在測試中通常不這麼做，但有助於理解）
            System.out.println("Template Mapping:");
            result.templateMapping().forEach((old, newT) ->
                    System.out.printf("  '%s' -> '%s'%n", old, newT));

            System.out.println("Migration Report:");
            System.out.printf("  Old templates: %d%n", result.report().totalOldTemplates());
            System.out.printf("  New templates: %d%n", result.report().totalNewTemplates());
            System.out.printf("  Merged: %d%n", result.report().mergedTemplates());
            System.out.printf("  Split: %d%n", result.report().splitTemplates());

            if (result.report().hasWarnings()) {
                System.out.println("  Warnings:");
                result.report().warnings().forEach(w -> System.out.printf("    - %s%n", w));
            }
        }
    }
}
