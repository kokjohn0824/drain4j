package com.cht.drain4j.migrate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TemplateMappingResult 的單元測試。
 */
@DisplayName("TemplateMappingResult")
class TemplateMappingResultTest {

    @Nested
    @DisplayName("建構子驗證")
    class ConstructorValidation {

        @Test
        @DisplayName("應接受有效的參數")
        void shouldAcceptValidParameters() {
            Map<String, String> templateMapping = Map.of("old1", "new1", "old2", "new2");
            Map<Long, Long> clusterIdMapping = Map.of(1L, 10L, 2L, 20L);
            MigrationReport report = new MigrationReport(2, 2, 0, 0, List.of());

            TemplateMappingResult result = new TemplateMappingResult(
                    templateMapping, clusterIdMapping, report
            );

            assertEquals(2, result.templateMapping().size());
            assertEquals(2, result.clusterIdMapping().size());
            assertNotNull(result.report());
        }

        @Test
        @DisplayName("應接受空的映射")
        void shouldAcceptEmptyMappings() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of(), Map.of(), MigrationReport.empty()
            );

            assertTrue(result.templateMapping().isEmpty());
            assertTrue(result.clusterIdMapping().isEmpty());
        }

        @Test
        @DisplayName("當 templateMapping 為 null 時應拋出例外")
        void shouldThrowWhenTemplateMappingIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new TemplateMappingResult(null, Map.of(), MigrationReport.empty())
            );
            assertEquals("templateMapping must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("當 clusterIdMapping 為 null 時應拋出例外")
        void shouldThrowWhenClusterIdMappingIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new TemplateMappingResult(Map.of(), null, MigrationReport.empty())
            );
            assertEquals("clusterIdMapping must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("當 report 為 null 時應拋出例外")
        void shouldThrowWhenReportIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new TemplateMappingResult(Map.of(), Map.of(), null)
            );
            assertEquals("report must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("應建立不可變的 templateMapping")
        void shouldCreateImmutableTemplateMapping() {
            Map<String, String> mutableMap = new HashMap<>(Map.of("old1", "new1"));
            TemplateMappingResult result = new TemplateMappingResult(
                    mutableMap, Map.of(), MigrationReport.empty()
            );

            // 修改原始 Map 不應影響 result
            mutableMap.put("old2", "new2");
            assertEquals(1, result.templateMapping().size());

            // 嘗試修改 result 的 Map 應該拋出例外
            assertThrows(UnsupportedOperationException.class,
                    () -> result.templateMapping().put("old3", "new3"));
        }

        @Test
        @DisplayName("應建立不可變的 clusterIdMapping")
        void shouldCreateImmutableClusterIdMapping() {
            Map<Long, Long> mutableMap = new HashMap<>(Map.of(1L, 10L));
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of(), mutableMap, MigrationReport.empty()
            );

            // 修改原始 Map 不應影響 result
            mutableMap.put(2L, 20L);
            assertEquals(1, result.clusterIdMapping().size());

            // 嘗試修改 result 的 Map 應該拋出例外
            assertThrows(UnsupportedOperationException.class,
                    () -> result.clusterIdMapping().put(3L, 30L));
        }
    }

    @Nested
    @DisplayName("工廠方法")
    class FactoryMethods {

        @Test
        @DisplayName("empty() 應建立空的結果")
        void emptyShouldCreateEmptyResult() {
            TemplateMappingResult result = TemplateMappingResult.empty();

            assertTrue(result.templateMapping().isEmpty());
            assertTrue(result.clusterIdMapping().isEmpty());
            assertEquals(MigrationReport.empty(), result.report());
        }
    }

    @Nested
    @DisplayName("便利方法")
    class ConvenienceMethods {

        @Test
        @DisplayName("hasTemplateMappings() 有映射時應回傳 true")
        void hasTemplateMappingsShouldReturnTrueWhenMappingsExist() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of("old", "new"), Map.of(), MigrationReport.empty()
            );

            assertTrue(result.hasTemplateMappings());
        }

        @Test
        @DisplayName("hasTemplateMappings() 無映射時應回傳 false")
        void hasTemplateMappingsShouldReturnFalseWhenNoMappings() {
            TemplateMappingResult result = TemplateMappingResult.empty();

            assertFalse(result.hasTemplateMappings());
        }

        @Test
        @DisplayName("hasClusterIdMappings() 有映射時應回傳 true")
        void hasClusterIdMappingsShouldReturnTrueWhenMappingsExist() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of(), Map.of(1L, 10L), MigrationReport.empty()
            );

            assertTrue(result.hasClusterIdMappings());
        }

        @Test
        @DisplayName("hasClusterIdMappings() 無映射時應回傳 false")
        void hasClusterIdMappingsShouldReturnFalseWhenNoMappings() {
            TemplateMappingResult result = TemplateMappingResult.empty();

            assertFalse(result.hasClusterIdMappings());
        }

        @Test
        @DisplayName("templateMappingCount() 應回傳正確的數量")
        void templateMappingCountShouldReturnCorrectCount() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of("old1", "new1", "old2", "new2", "old3", "new3"),
                    Map.of(),
                    MigrationReport.empty()
            );

            assertEquals(3, result.templateMappingCount());
        }

        @Test
        @DisplayName("clusterIdMappingCount() 應回傳正確的數量")
        void clusterIdMappingCountShouldReturnCorrectCount() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of(),
                    Map.of(1L, 10L, 2L, 20L),
                    MigrationReport.empty()
            );

            assertEquals(2, result.clusterIdMappingCount());
        }

        @Test
        @DisplayName("getNewTemplate() 應回傳對應的新模板")
        void getNewTemplateShouldReturnMappedTemplate() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of("User <*> logged in", "User <*> logged in from <IP>"),
                    Map.of(),
                    MigrationReport.empty()
            );

            assertEquals("User <*> logged in from <IP>", result.getNewTemplate("User <*> logged in"));
        }

        @Test
        @DisplayName("getNewTemplate() 無映射時應回傳 null")
        void getNewTemplateShouldReturnNullWhenNotFound() {
            TemplateMappingResult result = TemplateMappingResult.empty();

            assertNull(result.getNewTemplate("nonexistent"));
        }

        @Test
        @DisplayName("getNewClusterId() 應回傳對應的新叢集 ID")
        void getNewClusterIdShouldReturnMappedId() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of(),
                    Map.of(1L, 100L, 2L, 200L),
                    MigrationReport.empty()
            );

            assertEquals(100L, result.getNewClusterId(1L));
            assertEquals(200L, result.getNewClusterId(2L));
        }

        @Test
        @DisplayName("getNewClusterId() 無映射時應回傳 null")
        void getNewClusterIdShouldReturnNullWhenNotFound() {
            TemplateMappingResult result = TemplateMappingResult.empty();

            assertNull(result.getNewClusterId(999L));
        }
    }

    @Nested
    @DisplayName("Record 功能")
    class RecordFeatures {

        @Test
        @DisplayName("相同內容的結果應相等")
        void resultsWithSameContentShouldBeEqual() {
            MigrationReport report = new MigrationReport(2, 2, 0, 0, List.of());
            TemplateMappingResult result1 = new TemplateMappingResult(
                    Map.of("old", "new"), Map.of(1L, 10L), report
            );
            TemplateMappingResult result2 = new TemplateMappingResult(
                    Map.of("old", "new"), Map.of(1L, 10L), report
            );

            assertEquals(result1, result2);
            assertEquals(result1.hashCode(), result2.hashCode());
        }

        @Test
        @DisplayName("不同內容的結果不應相等")
        void resultsWithDifferentContentShouldNotBeEqual() {
            MigrationReport report = MigrationReport.empty();
            TemplateMappingResult result1 = new TemplateMappingResult(
                    Map.of("old1", "new1"), Map.of(), report
            );
            TemplateMappingResult result2 = new TemplateMappingResult(
                    Map.of("old2", "new2"), Map.of(), report
            );

            assertNotEquals(result1, result2);
        }

        @Test
        @DisplayName("toString() 應包含所有欄位")
        void toStringShouldContainAllFields() {
            TemplateMappingResult result = new TemplateMappingResult(
                    Map.of("oldTemplate", "newTemplate"),
                    Map.of(1L, 10L),
                    new MigrationReport(5, 5, 0, 0, List.of())
            );
            String str = result.toString();

            assertTrue(str.contains("oldTemplate"));
            assertTrue(str.contains("newTemplate"));
            assertTrue(str.contains("1"));
            assertTrue(str.contains("10"));
        }
    }

    @Nested
    @DisplayName("整合場景")
    class IntegrationScenarios {

        @Test
        @DisplayName("應正確表示合併模板的遷移結果")
        void shouldCorrectlyRepresentMergedMigration() {
            // 模擬：2 個舊模板合併為 1 個新模板
            Map<String, String> templateMapping = Map.of(
                    "Error in module <*>", "Error in <*>",
                    "Error in service <*>", "Error in <*>"
            );
            Map<Long, Long> clusterIdMapping = Map.of(1L, 100L, 2L, 100L);
            MigrationReport report = new MigrationReport(2, 1, 1, 0,
                    List.of("Templates merged: [1, 2] -> 100"));

            TemplateMappingResult result = new TemplateMappingResult(
                    templateMapping, clusterIdMapping, report
            );

            assertTrue(result.report().hasTemplateReduction());
            assertEquals(1, result.report().mergedTemplates());
            assertEquals(-1, result.report().templateCountDelta());
            assertTrue(result.report().hasWarnings());
        }

        @Test
        @DisplayName("應正確表示分裂模板的遷移結果")
        void shouldCorrectlyRepresentSplitMigration() {
            // 模擬：1 個舊模板分裂為 2 個新模板
            Map<String, String> templateMapping = Map.of(
                    "Request from <*>", "Request from <IP>"
            );
            Map<Long, Long> clusterIdMapping = Map.of(1L, 100L);
            MigrationReport report = new MigrationReport(1, 2, 0, 1,
                    List.of("Template split: 1 -> [100, 101]"));

            TemplateMappingResult result = new TemplateMappingResult(
                    templateMapping, clusterIdMapping, report
            );

            assertTrue(result.report().hasTemplateExpansion());
            assertEquals(1, result.report().splitTemplates());
            assertEquals(1, result.report().templateCountDelta());
            assertTrue(result.report().hasWarnings());
        }
    }
}
