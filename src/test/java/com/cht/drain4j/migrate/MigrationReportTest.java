package com.cht.drain4j.migrate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MigrationReport 的單元測試。
 */
@DisplayName("MigrationReport")
class MigrationReportTest {

    @Nested
    @DisplayName("建構子驗證")
    class ConstructorValidation {

        @Test
        @DisplayName("應接受有效的參數")
        void shouldAcceptValidParameters() {
            List<String> warnings = List.of("warning1", "warning2");
            MigrationReport report = new MigrationReport(10, 8, 2, 1, warnings);

            assertEquals(10, report.totalOldTemplates());
            assertEquals(8, report.totalNewTemplates());
            assertEquals(2, report.mergedTemplates());
            assertEquals(1, report.splitTemplates());
            assertEquals(2, report.warnings().size());
        }

        @Test
        @DisplayName("應接受空的警告列表")
        void shouldAcceptEmptyWarnings() {
            MigrationReport report = new MigrationReport(5, 5, 0, 0, List.of());

            assertTrue(report.warnings().isEmpty());
        }

        @Test
        @DisplayName("應接受零值參數")
        void shouldAcceptZeroValues() {
            MigrationReport report = new MigrationReport(0, 0, 0, 0, List.of());

            assertEquals(0, report.totalOldTemplates());
            assertEquals(0, report.totalNewTemplates());
            assertEquals(0, report.mergedTemplates());
            assertEquals(0, report.splitTemplates());
        }

        @Test
        @DisplayName("當 totalOldTemplates 為負數時應拋出例外")
        void shouldThrowWhenTotalOldTemplatesIsNegative() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new MigrationReport(-1, 5, 0, 0, List.of())
            );
            assertEquals("totalOldTemplates must not be negative", exception.getMessage());
        }

        @Test
        @DisplayName("當 totalNewTemplates 為負數時應拋出例外")
        void shouldThrowWhenTotalNewTemplatesIsNegative() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new MigrationReport(5, -1, 0, 0, List.of())
            );
            assertEquals("totalNewTemplates must not be negative", exception.getMessage());
        }

        @Test
        @DisplayName("當 mergedTemplates 為負數時應拋出例外")
        void shouldThrowWhenMergedTemplatesIsNegative() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new MigrationReport(5, 5, -1, 0, List.of())
            );
            assertEquals("mergedTemplates must not be negative", exception.getMessage());
        }

        @Test
        @DisplayName("當 splitTemplates 為負數時應拋出例外")
        void shouldThrowWhenSplitTemplatesIsNegative() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new MigrationReport(5, 5, 0, -1, List.of())
            );
            assertEquals("splitTemplates must not be negative", exception.getMessage());
        }

        @Test
        @DisplayName("當 warnings 為 null 時應拋出例外")
        void shouldThrowWhenWarningsIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new MigrationReport(5, 5, 0, 0, null)
            );
            assertEquals("warnings must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("應建立不可變的 warnings 列表")
        void shouldCreateImmutableWarningsList() {
            List<String> mutableWarnings = new ArrayList<>(List.of("warning1"));
            MigrationReport report = new MigrationReport(5, 5, 0, 0, mutableWarnings);

            // 修改原始列表不應影響 report
            mutableWarnings.add("warning2");
            assertEquals(1, report.warnings().size());

            // 嘗試修改 report 的 warnings 應該拋出例外
            assertThrows(UnsupportedOperationException.class, () -> report.warnings().add("warning3"));
        }
    }

    @Nested
    @DisplayName("工廠方法")
    class FactoryMethods {

        @Test
        @DisplayName("empty() 應建立空的報告")
        void emptyShouldCreateEmptyReport() {
            MigrationReport report = MigrationReport.empty();

            assertEquals(0, report.totalOldTemplates());
            assertEquals(0, report.totalNewTemplates());
            assertEquals(0, report.mergedTemplates());
            assertEquals(0, report.splitTemplates());
            assertTrue(report.warnings().isEmpty());
        }
    }

    @Nested
    @DisplayName("便利方法")
    class ConvenienceMethods {

        @Test
        @DisplayName("hasWarnings() 有警告時應回傳 true")
        void hasWarningsShouldReturnTrueWhenWarningsExist() {
            MigrationReport report = new MigrationReport(5, 5, 0, 0, List.of("warning"));

            assertTrue(report.hasWarnings());
        }

        @Test
        @DisplayName("hasWarnings() 無警告時應回傳 false")
        void hasWarningsShouldReturnFalseWhenNoWarnings() {
            MigrationReport report = new MigrationReport(5, 5, 0, 0, List.of());

            assertFalse(report.hasWarnings());
        }

        @Test
        @DisplayName("warningCount() 應回傳正確的警告數量")
        void warningCountShouldReturnCorrectCount() {
            MigrationReport report = new MigrationReport(5, 5, 0, 0, List.of("w1", "w2", "w3"));

            assertEquals(3, report.warningCount());
        }

        @Test
        @DisplayName("hasTemplateReduction() 模板減少時應回傳 true")
        void hasTemplateReductionShouldReturnTrueWhenReduced() {
            MigrationReport report = new MigrationReport(10, 8, 2, 0, List.of());

            assertTrue(report.hasTemplateReduction());
        }

        @Test
        @DisplayName("hasTemplateReduction() 模板未減少時應回傳 false")
        void hasTemplateReductionShouldReturnFalseWhenNotReduced() {
            MigrationReport report = new MigrationReport(8, 10, 0, 2, List.of());

            assertFalse(report.hasTemplateReduction());
        }

        @Test
        @DisplayName("hasTemplateExpansion() 模板增加時應回傳 true")
        void hasTemplateExpansionShouldReturnTrueWhenExpanded() {
            MigrationReport report = new MigrationReport(8, 10, 0, 2, List.of());

            assertTrue(report.hasTemplateExpansion());
        }

        @Test
        @DisplayName("hasTemplateExpansion() 模板未增加時應回傳 false")
        void hasTemplateExpansionShouldReturnFalseWhenNotExpanded() {
            MigrationReport report = new MigrationReport(10, 8, 2, 0, List.of());

            assertFalse(report.hasTemplateExpansion());
        }

        @Test
        @DisplayName("templateCountDelta() 應回傳正確的變化量")
        void templateCountDeltaShouldReturnCorrectDelta() {
            MigrationReport reduced = new MigrationReport(10, 8, 2, 0, List.of());
            MigrationReport expanded = new MigrationReport(8, 12, 0, 4, List.of());
            MigrationReport unchanged = new MigrationReport(10, 10, 0, 0, List.of());

            assertEquals(-2, reduced.templateCountDelta());
            assertEquals(4, expanded.templateCountDelta());
            assertEquals(0, unchanged.templateCountDelta());
        }
    }

    @Nested
    @DisplayName("Record 功能")
    class RecordFeatures {

        @Test
        @DisplayName("相同內容的報告應相等")
        void reportsWithSameContentShouldBeEqual() {
            MigrationReport report1 = new MigrationReport(10, 8, 2, 1, List.of("warning"));
            MigrationReport report2 = new MigrationReport(10, 8, 2, 1, List.of("warning"));

            assertEquals(report1, report2);
            assertEquals(report1.hashCode(), report2.hashCode());
        }

        @Test
        @DisplayName("不同內容的報告不應相等")
        void reportsWithDifferentContentShouldNotBeEqual() {
            MigrationReport report1 = new MigrationReport(10, 8, 2, 1, List.of("warning"));
            MigrationReport report2 = new MigrationReport(10, 9, 2, 1, List.of("warning"));

            assertNotEquals(report1, report2);
        }

        @Test
        @DisplayName("toString() 應包含所有欄位")
        void toStringShouldContainAllFields() {
            MigrationReport report = new MigrationReport(10, 8, 2, 1, List.of("warning"));
            String str = report.toString();

            assertTrue(str.contains("10"));
            assertTrue(str.contains("8"));
            assertTrue(str.contains("2"));
            assertTrue(str.contains("1"));
            assertTrue(str.contains("warning"));
        }
    }
}
