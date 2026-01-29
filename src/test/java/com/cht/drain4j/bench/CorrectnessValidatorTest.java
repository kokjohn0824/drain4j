package com.cht.drain4j.bench;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CorrectnessValidator 單元測試。
 */
@DisplayName("CorrectnessValidator 測試")
class CorrectnessValidatorTest {

    private CorrectnessValidator validator;

    @BeforeEach
    void setUp() {
        validator = new CorrectnessValidator();
    }

    // ========== Drain3 結果載入測試 ==========

    @Nested
    @DisplayName("Drain3 結果載入")
    class LoadDrain3ResultTests {

        @Test
        @DisplayName("應正確解析標準 JSON 格式")
        void shouldParseStandardJsonFormat() throws IOException {
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "User <*> logged in"},
                        {"cluster_id": 2, "size": 50, "template": "Error <*> occurred"}
                    ],
                    "log_assignments": {
                        "log1": 1,
                        "log2": 1,
                        "log3": 2
                    }
                }
                """;

            CorrectnessValidator.Drain3Result result = validator.loadDrain3ResultFromString(json);

            assertEquals(2, result.getClusterCount());
            assertEquals(150, result.getTotalLogCount());
            assertEquals(3, result.logAssignments().size());

            Set<String> templates = result.getTemplates();
            assertTrue(templates.contains("User <*> logged in"));
            assertTrue(templates.contains("Error <*> occurred"));
        }

        @Test
        @DisplayName("應正確解析使用 'id' 替代 'cluster_id' 的格式")
        void shouldParseAlternativeIdFormat() throws IOException {
            String json = """
                {
                    "clusters": [
                        {"id": 1, "size": 100, "template": "User <*> logged in"}
                    ]
                }
                """;

            CorrectnessValidator.Drain3Result result = validator.loadDrain3ResultFromString(json);

            assertEquals(1, result.getClusterCount());
            assertEquals(100, result.getTotalLogCount());
        }

        @Test
        @DisplayName("應正確解析使用 'template_mined' 替代 'template' 的格式")
        void shouldParseAlternativeTemplateFormat() throws IOException {
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 50, "template_mined": "Connection from <*>"}
                    ]
                }
                """;

            CorrectnessValidator.Drain3Result result = validator.loadDrain3ResultFromString(json);

            Set<String> templates = result.getTemplates();
            assertTrue(templates.contains("Connection from <*>"));
        }

        @Test
        @DisplayName("應正確處理空的 log_assignments")
        void shouldHandleEmptyLogAssignments() throws IOException {
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "Test"}
                    ]
                }
                """;

            CorrectnessValidator.Drain3Result result = validator.loadDrain3ResultFromString(json);

            assertTrue(result.logAssignments().isEmpty());
        }

        @Test
        @DisplayName("應正確處理空的 clusters")
        void shouldHandleEmptyClusters() throws IOException {
            String json = """
                {
                    "clusters": []
                }
                """;

            CorrectnessValidator.Drain3Result result = validator.loadDrain3ResultFromString(json);

            assertEquals(0, result.getClusterCount());
        }

        @Test
        @DisplayName("從 InputStream 載入應正常運作")
        void shouldLoadFromInputStream() throws IOException {
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "Test template"}
                    ]
                }
                """;
            ByteArrayInputStream is = new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));

            CorrectnessValidator.Drain3Result result = validator.loadDrain3Result(is);

            assertEquals(1, result.getClusterCount());
        }

        @Test
        @DisplayName("傳入 null 應拋出 IllegalArgumentException")
        void shouldThrowOnNullInput() {
            assertThrows(IllegalArgumentException.class,
                    () -> validator.loadDrain3ResultFromString(null));
        }

        @Test
        @DisplayName("傳入空白字串應拋出 IllegalArgumentException")
        void shouldThrowOnBlankInput() {
            assertThrows(IllegalArgumentException.class,
                    () -> validator.loadDrain3ResultFromString("   "));
        }
    }

    // ========== 驗證方法測試 ==========

    @Nested
    @DisplayName("驗證方法")
    class ValidateTests {

        @Test
        @DisplayName("相同模板應有完美的相似度")
        void shouldHavePerfectSimilarityForIdenticalTemplates() throws IOException {
            Set<String> drain4jTemplates = Set.of(
                    "User <*> logged in",
                    "Error <*> occurred"
            );

            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "User <*> logged in"},
                        {"cluster_id": 2, "size": 50, "template": "Error <*> occurred"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            assertEquals(2, result.drain4jClusterCount());
            assertEquals(2, result.drain3ClusterCount());
            assertEquals(0.0, result.clusterCountDifferenceRatio(), 0.001);
            assertEquals(1.0, result.overallSimilarity(), 0.001);
            assertEquals(1.0, result.setJaccardSimilarity(), 0.001);
            assertTrue(result.isWithinDefaultTolerance());
        }

        @Test
        @DisplayName("叢集數量差異應正確計算")
        void shouldCalculateClusterCountDifferenceCorrectly() throws IOException {
            Set<String> drain4jTemplates = Set.of(
                    "Template 1",
                    "Template 2",
                    "Template 3"
            );

            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "Template 1"},
                        {"cluster_id": 2, "size": 50, "template": "Template 2"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            assertEquals(3, result.drain4jClusterCount());
            assertEquals(2, result.drain3ClusterCount());
            // 差異 = |3-2|/max(3,2) = 1/3 ≈ 0.333
            assertEquals(1.0 / 3.0, result.clusterCountDifferenceRatio(), 0.001);
        }

        @Test
        @DisplayName("部分相似的模板應有中等相似度")
        void shouldHaveMediumSimilarityForPartiallySimilarTemplates() throws IOException {
            Set<String> drain4jTemplates = Set.of(
                    "User <*> logged in from <*>",
                    "Connection established from <*>"
            );

            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "User <*> logged in"},
                        {"cluster_id": 2, "size": 50, "template": "Connection from <*>"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            // 相似度應在 0 到 1 之間
            assertTrue(result.overallSimilarity() > 0);
            assertTrue(result.overallSimilarity() < 1);
        }

        @Test
        @DisplayName("傳入 null 參數應拋出 IllegalArgumentException")
        void shouldThrowOnNullParameters() throws IOException {
            Set<String> templates = Set.of("Test");
            String json = """
                {"clusters": [{"cluster_id": 1, "size": 1, "template": "Test"}]}
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            assertThrows(IllegalArgumentException.class,
                    () -> validator.validate(null, drain3Result));
            assertThrows(IllegalArgumentException.class,
                    () -> validator.validate(templates, null));
        }
    }

    // ========== 叢集數量差異計算測試 ==========

    @Nested
    @DisplayName("叢集數量差異計算")
    class ClusterCountDifferenceTests {

        @Test
        @DisplayName("相同數量應返回 0")
        void shouldReturnZeroForSameCount() {
            assertEquals(0.0, validator.calculateClusterCountDifferenceRatio(10, 10), 0.001);
            assertEquals(0.0, validator.calculateClusterCountDifferenceRatio(100, 100), 0.001);
        }

        @Test
        @DisplayName("兩者都為 0 應返回 0")
        void shouldReturnZeroForBothZero() {
            assertEquals(0.0, validator.calculateClusterCountDifferenceRatio(0, 0), 0.001);
        }

        @Test
        @DisplayName("應正確計算差異比率")
        void shouldCalculateCorrectRatio() {
            // |100 - 95| / 100 = 0.05
            assertEquals(0.05, validator.calculateClusterCountDifferenceRatio(100, 95), 0.001);

            // |100 - 90| / 100 = 0.10
            assertEquals(0.10, validator.calculateClusterCountDifferenceRatio(100, 90), 0.001);

            // |10 - 5| / 10 = 0.50
            assertEquals(0.50, validator.calculateClusterCountDifferenceRatio(10, 5), 0.001);
        }

        @Test
        @DisplayName("參數順序不應影響結果")
        void shouldBeSymmetric() {
            assertEquals(
                    validator.calculateClusterCountDifferenceRatio(100, 95),
                    validator.calculateClusterCountDifferenceRatio(95, 100),
                    0.001
            );
        }
    }

    // ========== 叢集分配一致性測試 ==========

    @Nested
    @DisplayName("叢集分配一致性計算")
    class AssignmentConsistencyTests {

        @Test
        @DisplayName("相同分配應返回 1.0")
        void shouldReturnOneForIdenticalAssignments() {
            Map<String, Integer> assignments1 = Map.of(
                    "log1", 1,
                    "log2", 1,
                    "log3", 2
            );
            Map<String, Integer> assignments2 = Map.of(
                    "log1", 1,
                    "log2", 1,
                    "log3", 2
            );

            double consistency = validator.calculateAssignmentConsistency(assignments1, assignments2);

            assertEquals(1.0, consistency, 0.001);
        }

        @Test
        @DisplayName("ID 不同但分組相同應有高一致性")
        void shouldHaveHighConsistencyForDifferentIdsWithSameGrouping() {
            // Drain4J 使用 ID 1, 2；Drain3 使用 ID 10, 20，但分組相同
            Map<String, Integer> assignments1 = Map.of(
                    "log1", 1,
                    "log2", 1,
                    "log3", 2
            );
            Map<String, Integer> assignments2 = Map.of(
                    "log1", 10,
                    "log2", 10,
                    "log3", 20
            );

            double consistency = validator.calculateAssignmentConsistency(assignments1, assignments2);

            assertEquals(1.0, consistency, 0.001);
        }

        @Test
        @DisplayName("完全不同的分組應有低一致性")
        void shouldHaveLowConsistencyForDifferentGroupings() {
            Map<String, Integer> assignments1 = Map.of(
                    "log1", 1,
                    "log2", 1,
                    "log3", 1
            );
            Map<String, Integer> assignments2 = Map.of(
                    "log1", 1,
                    "log2", 2,
                    "log3", 3
            );

            double consistency = validator.calculateAssignmentConsistency(assignments1, assignments2);

            // 只有 log1 的映射 (1 -> 1) 會匹配
            assertTrue(consistency < 1.0);
        }

        @Test
        @DisplayName("空分配應返回 1.0")
        void shouldReturnOneForEmptyAssignments() {
            double consistency = validator.calculateAssignmentConsistency(
                    Collections.emptyMap(), Collections.emptyMap());

            assertEquals(1.0, consistency, 0.001);
        }

        @Test
        @DisplayName("null 分配應返回 0.0")
        void shouldReturnZeroForNullAssignments() {
            assertEquals(0.0, validator.calculateAssignmentConsistency(null, Map.of("log1", 1)), 0.001);
            assertEquals(0.0, validator.calculateAssignmentConsistency(Map.of("log1", 1), null), 0.001);
        }

        @Test
        @DisplayName("無共同日誌應返回 0.0")
        void shouldReturnZeroForNoCommonLogs() {
            Map<String, Integer> assignments1 = Map.of("log1", 1, "log2", 2);
            Map<String, Integer> assignments2 = Map.of("log3", 1, "log4", 2);

            double consistency = validator.calculateAssignmentConsistency(assignments1, assignments2);

            assertEquals(0.0, consistency, 0.001);
        }
    }

    // ========== 包含分配的驗證測試 ==========

    @Nested
    @DisplayName("包含分配的驗證")
    class ValidateWithAssignmentsTests {

        @Test
        @DisplayName("應正確計算分配一致性")
        void shouldCalculateAssignmentConsistency() throws IOException {
            Set<String> drain4jTemplates = Set.of("Template A", "Template B");
            Map<String, Integer> drain4jAssignments = Map.of(
                    "log1", 1,
                    "log2", 1,
                    "log3", 2
            );

            String json = """
                {
                    "clusters": [
                        {"cluster_id": 10, "size": 2, "template": "Template A"},
                        {"cluster_id": 20, "size": 1, "template": "Template B"}
                    ],
                    "log_assignments": {
                        "log1": 10,
                        "log2": 10,
                        "log3": 20
                    }
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResultWithAssignment result =
                    validator.validateWithAssignments(drain4jTemplates, drain4jAssignments, drain3Result);

            assertEquals(2, result.drain4jClusterCount());
            assertEquals(2, result.drain3ClusterCount());
            assertEquals(1.0, result.assignmentConsistency(), 0.001);
        }
    }

    // ========== 容許範圍檢查測試 ==========

    @Nested
    @DisplayName("容許範圍檢查")
    class ToleranceTests {

        @Test
        @DisplayName("應正確判斷是否在容許範圍內")
        void shouldCheckToleranceCorrectly() throws IOException {
            Set<String> drain4jTemplates = Set.of("User <*> logged in");
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "User <*> logged in"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            assertTrue(validator.isWithinTolerance(result, 0.05, 0.8));
            assertTrue(validator.isWithinDefaultTolerance(result));
        }

        @Test
        @DisplayName("超出叢集差異容許值應返回 false")
        void shouldReturnFalseWhenExceedingClusterTolerance() throws IOException {
            Set<String> drain4jTemplates = Set.of("A", "B", "C", "D");
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "A"}
                    ]
                }
                """;
            CorrectnessValidator.Drain3Result drain3Result = validator.loadDrain3ResultFromString(json);

            CorrectnessValidator.ValidationResult result = validator.validate(drain4jTemplates, drain3Result);

            // 差異為 75%，超過預設的 5%
            assertFalse(validator.isWithinDefaultTolerance(result));
        }
    }

    // ========== 報告產生測試 ==========

    @Nested
    @DisplayName("報告產生")
    class ReportTests {

        @Test
        @DisplayName("應產生格式化的報告")
        void shouldGenerateFormattedReport() throws IOException {
            Set<String> drain4jTemplates = Set.of("User <*> logged in");
            String json = """
                {
                    "clusters": [
                        {"cluster_id": 1, "size": 100, "template": "User <*> logged in"}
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
        }
    }

    // ========== 資料類別測試 ==========

    @Nested
    @DisplayName("資料類別")
    class DataClassTests {

        @Test
        @DisplayName("Drain3Cluster toString 應包含所有欄位")
        void drain3ClusterToStringShouldContainAllFields() {
            CorrectnessValidator.Drain3Cluster cluster =
                    new CorrectnessValidator.Drain3Cluster(1, 100, "Test template");

            String str = cluster.toString();

            assertTrue(str.contains("1"));
            assertTrue(str.contains("100"));
            assertTrue(str.contains("Test template"));
        }

        @Test
        @DisplayName("Drain3Result toString 應包含摘要資訊")
        void drain3ResultToStringShouldContainSummary() {
            List<CorrectnessValidator.Drain3Cluster> clusters = List.of(
                    new CorrectnessValidator.Drain3Cluster(1, 100, "Template 1"),
                    new CorrectnessValidator.Drain3Cluster(2, 50, "Template 2")
            );
            CorrectnessValidator.Drain3Result result =
                    new CorrectnessValidator.Drain3Result(clusters, Map.of("log1", 1));

            String str = result.toString();

            assertTrue(str.contains("2"));  // clusters count
            assertTrue(str.contains("150")); // total logs
        }

        @Test
        @DisplayName("ValidationResult isClusterCountWithinTolerance 應正確判斷")
        void validationResultShouldCheckClusterTolerance() {
            CorrectnessValidator.ValidationResult result = new CorrectnessValidator.ValidationResult(
                    100, 95, 0.05, 0.9, 0.85, 0.88, 0.7, 1.0, 0.9, 0.8,
                    Collections.emptyList()
            );

            assertTrue(result.isClusterCountWithinTolerance(0.05));
            assertTrue(result.isClusterCountWithinTolerance(0.10));
            assertFalse(result.isClusterCountWithinTolerance(0.04));
        }

        @Test
        @DisplayName("ValidationResultWithAssignment 應正確委派方法")
        void validationResultWithAssignmentShouldDelegateMethods() {
            CorrectnessValidator.ValidationResult baseResult = new CorrectnessValidator.ValidationResult(
                    100, 95, 0.05, 0.9, 0.85, 0.88, 0.7, 1.0, 0.9, 0.8,
                    Collections.emptyList()
            );
            CorrectnessValidator.ValidationResultWithAssignment result =
                    new CorrectnessValidator.ValidationResultWithAssignment(baseResult, 0.95);

            assertEquals(100, result.drain4jClusterCount());
            assertEquals(95, result.drain3ClusterCount());
            assertEquals(0.05, result.clusterCountDifferenceRatio(), 0.001);
            assertEquals(0.9, result.overallSimilarity(), 0.001);
            assertEquals(0.95, result.assignmentConsistency(), 0.001);
        }
    }
}
