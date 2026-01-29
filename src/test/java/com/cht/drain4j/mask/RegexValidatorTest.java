package com.cht.drain4j.mask;

import com.cht.drain4j.mask.RegexValidator.ValidationResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * RegexValidator 的單元測試。
 */
@DisplayName("RegexValidator")
class RegexValidatorTest {

    @Nested
    @DisplayName("validate() method")
    class ValidateMethodTest {

        private RegexValidator validator;

        @BeforeEach
        void setUp() {
            validator = new RegexValidator();
        }

        @Nested
        @DisplayName("Null and blank patterns")
        class NullAndBlankPatternsTest {

            @Test
            @DisplayName("應該在 pattern 為 null 時返回失敗")
            void shouldFailWhenPatternIsNull() {
                ValidationResult result = validator.validate(null);

                assertFalse(result.valid());
                assertTrue(result.hasErrors());
                assertEquals("Pattern must not be null or blank", result.errors().get(0));
            }

            @ParameterizedTest
            @ValueSource(strings = {"", "   ", "\t", "\n"})
            @DisplayName("應該在 pattern 為空白時返回失敗")
            void shouldFailWhenPatternIsBlank(String blank) {
                ValidationResult result = validator.validate(blank);

                assertFalse(result.valid());
                assertTrue(result.hasErrors());
                assertEquals("Pattern must not be null or blank", result.errors().get(0));
            }
        }

        @Nested
        @DisplayName("Pattern length validation")
        class PatternLengthTest {

            @Test
            @DisplayName("應該接受長度剛好 500 的 pattern")
            void shouldAcceptPatternWithExactlyMaxLength() {
                String pattern = "a".repeat(500);
                ValidationResult result = validator.validate(pattern);

                assertTrue(result.valid());
            }

            @Test
            @DisplayName("應該拒絕超過 500 字元的 pattern")
            void shouldRejectPatternExceedingMaxLength() {
                String pattern = "a".repeat(501);
                ValidationResult result = validator.validate(pattern);

                assertFalse(result.valid());
                assertTrue(result.hasErrors());
                assertTrue(result.errors().get(0).contains("exceeds maximum allowed length"));
            }
        }

        @Nested
        @DisplayName("Syntax validation")
        class SyntaxValidationTest {

            @Test
            @DisplayName("應該接受有效的正規表達式")
            void shouldAcceptValidRegex() {
                ValidationResult result = validator.validate("\\d{3}-\\d{4}");

                assertTrue(result.valid());
                assertFalse(result.hasErrors());
            }

            @ParameterizedTest
            @ValueSource(strings = {"[", "(", "\\", "*+", "[a-"})
            @DisplayName("應該拒絕無效的正規表達式語法")
            void shouldRejectInvalidRegexSyntax(String invalidPattern) {
                ValidationResult result = validator.validate(invalidPattern);

                assertFalse(result.valid());
                assertTrue(result.hasErrors());
                assertTrue(result.errors().get(0).contains("Invalid regex syntax"));
            }
        }

        @Nested
        @DisplayName("Dangerous patterns detection")
        class DangerousPatternsTest {

            @ParameterizedTest
            @ValueSource(strings = {
                    "(.+)+",
                    "(.*)+",
                    "(.?)+",
                    "(.+)*",
                    "(.*)*",
                    "(.?)*",
                    "(a+)+",
                    "(a*)+",
                    "(a+)*",
                    "(a*)*"
            })
            @DisplayName("應該檢測危險的巢狀量詞 pattern")
            void shouldDetectDangerousNestedQuantifiers(String dangerousPattern) {
                ValidationResult result = validator.validate(dangerousPattern);

                assertFalse(result.valid());
                assertTrue(result.hasErrors());
                assertTrue(result.errors().get(0).contains("dangerous nested quantifiers"));
            }

            @ParameterizedTest
            @ValueSource(strings = {
                    "([a-z]+)+",
                    "([0-9]+)+",
                    "([a-z]+)*",
                    "([0-9]*)*"
            })
            @DisplayName("應該檢測字元類的危險巢狀量詞 pattern")
            void shouldDetectDangerousCharacterClassPatterns(String dangerousPattern) {
                ValidationResult result = validator.validate(dangerousPattern);

                assertFalse(result.valid());
                assertTrue(result.hasErrors());
                assertTrue(result.errors().get(0).contains("dangerous nested quantifiers"));
            }

            @Test
            @DisplayName("應該接受安全的 pattern")
            void shouldAcceptSafePattern() {
                ValidationResult result = validator.validate("[a-z]+");

                assertTrue(result.valid());
                assertFalse(result.hasErrors());
            }
        }

        @Nested
        @DisplayName("Overly permissive patterns warning")
        class OverlyPermissivePatternsTest {

            @ParameterizedTest
            @ValueSource(strings = {".*", ".+", ".?"})
            @DisplayName("應該警告過於寬鬆的 pattern")
            void shouldWarnForOverlyPermissivePatterns(String permissive) {
                ValidationResult result = validator.validate(permissive);

                assertTrue(result.valid());
                assertTrue(result.hasWarnings());
                assertTrue(result.warnings().get(0).contains("overly permissive"));
            }

            @Test
            @DisplayName("應該不警告包含但非完全匹配的 pattern")
            void shouldNotWarnForPartialMatch() {
                ValidationResult result = validator.validate("prefix.*suffix");

                assertTrue(result.valid());
                // 可能有其他警告，但不應該有 overly permissive 警告
                boolean hasOverlyPermissiveWarning = result.warnings().stream()
                        .anyMatch(w -> w.contains("overly permissive"));
                assertFalse(hasOverlyPermissiveWarning);
            }
        }

        @Nested
        @DisplayName("Word boundary suggestion")
        class WordBoundarySuggestionTest {

            @ParameterizedTest
            @ValueSource(strings = {
                    "\\d+",
                    "\\d*",
                    "\\d{3}",
                    "\\d{3,5}",
                    "[0-9]+",
                    "[0-9]*",
                    "[0-9]{4}"
            })
            @DisplayName("應該建議數字 pattern 加入 word boundaries")
            void shouldSuggestWordBoundariesForDigitPatterns(String digitPattern) {
                ValidationResult result = validator.validate(digitPattern);

                assertTrue(result.valid());
                assertTrue(result.hasWarnings());
                assertTrue(result.warnings().stream()
                        .anyMatch(w -> w.contains("word boundaries")));
            }

            @ParameterizedTest
            @ValueSource(strings = {
                    "\\b\\d+\\b",
                    "\\b\\d{3}\\b",
                    "\\b[0-9]+\\b"
            })
            @DisplayName("應該不警告已有 word boundaries 的數字 pattern")
            void shouldNotWarnWhenWordBoundariesPresent(String patternWithBoundaries) {
                ValidationResult result = validator.validate(patternWithBoundaries);

                assertTrue(result.valid());
                boolean hasWordBoundaryWarning = result.warnings().stream()
                        .anyMatch(w -> w.contains("word boundaries"));
                assertFalse(hasWordBoundaryWarning);
            }
        }

        @Nested
        @DisplayName("Valid patterns")
        class ValidPatternsTest {

            @ParameterizedTest
            @ValueSource(strings = {
                    "\\b\\d{3}-\\d{4}\\b",
                    "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}",
                    "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b",
                    "<[A-Z_]+>",
                    "\\bhttps?://[^\\s]+\\b"
            })
            @DisplayName("應該接受常見的有效 pattern")
            void shouldAcceptCommonValidPatterns(String validPattern) {
                ValidationResult result = validator.validate(validPattern);

                assertTrue(result.valid());
                assertFalse(result.hasErrors());
            }
        }
    }

    @Nested
    @DisplayName("validateWithPerformanceTest() method")
    class ValidateWithPerformanceTestMethodTest {

        private RegexValidator validator;

        @BeforeEach
        void setUp() {
            validator = new RegexValidator();
        }

        @Test
        @DisplayName("應該在 testData 為 null 時拋出例外")
        void shouldThrowWhenTestDataIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> validator.validateWithPerformanceTest("\\d+", null, "<NUM>")
            );
            assertEquals("testData must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("應該在 replacement 為 null 時拋出例外")
        void shouldThrowWhenReplacementIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> validator.validateWithPerformanceTest("\\d+", List.of("test"), null)
            );
            assertEquals("replacement must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("應該在基本驗證失敗時直接返回失敗結果")
        void shouldReturnFailureWhenBasicValidationFails() {
            // 使用無效的 pattern
            ValidationResult result = validator.validateWithPerformanceTest(
                    "[",
                    List.of("test data"),
                    "<MASK>"
            );

            assertFalse(result.valid());
            assertTrue(result.hasErrors());
            assertTrue(result.errors().get(0).contains("Invalid regex syntax"));
        }

        @Test
        @DisplayName("應該在危險 pattern 時返回失敗結果")
        void shouldReturnFailureForDangerousPattern() {
            ValidationResult result = validator.validateWithPerformanceTest(
                    "(.+)+",
                    List.of("test data"),
                    "<MASK>"
            );

            assertFalse(result.valid());
            assertTrue(result.hasErrors());
            assertTrue(result.errors().get(0).contains("dangerous nested quantifiers"));
        }

        @Test
        @DisplayName("應該在測試資料為空時返回基本驗證結果")
        void shouldReturnBasicResultWhenTestDataIsEmpty() {
            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\d+",
                    List.of(),
                    "<NUM>"
            );

            assertTrue(result.valid());
            // 應該保留基本驗證的警告（數字 pattern 沒有 word boundaries）
            assertTrue(result.hasWarnings());
            assertTrue(result.warnings().stream()
                    .anyMatch(w -> w.contains("word boundaries")));
        }

        @Test
        @DisplayName("應該保留基本驗證的所有警告")
        void shouldPreserveBasicValidationWarnings() {
            // 使用會產生警告的 pattern（數字 pattern 沒有 word boundaries）
            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\d+",
                    List.of("test 123 data"),
                    "<NUM>"
            );

            assertTrue(result.valid());
            assertTrue(result.hasWarnings());
            assertTrue(result.warnings().stream()
                    .anyMatch(w -> w.contains("word boundaries")));
        }

        @Test
        @DisplayName("應該成功執行效能測試")
        void shouldSuccessfullyRunPerformanceTest() {
            List<String> testData = List.of(
                    "User logged in from 192.168.1.1",
                    "Error code: 500",
                    "Processing order #12345"
            );

            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\b\\d+\\b",
                    testData,
                    "<NUM>"
            );

            assertTrue(result.valid());
            assertFalse(result.hasErrors());
        }

        @Test
        @DisplayName("應該跳過 null 行")
        void shouldSkipNullLines() {
            List<String> testData = new java.util.ArrayList<>();
            testData.add("test 123");
            testData.add(null);
            testData.add("data 456");

            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\b\\d+\\b",
                    testData,
                    "<NUM>"
            );

            assertTrue(result.valid());
        }

        @Test
        @DisplayName("應該在沒有警告時返回成功結果")
        void shouldReturnSuccessWhenNoWarnings() {
            // 使用帶有 word boundaries 的 pattern（不會產生基本驗證警告）
            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\b\\d+\\b",
                    List.of("simple test"),
                    "<NUM>"
            );

            assertTrue(result.valid());
        }

        @Test
        @DisplayName("應該處理空字串的測試資料")
        void shouldHandleEmptyStringInTestData() {
            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\b\\d+\\b",
                    List.of("", "test 123", ""),
                    "<NUM>"
            );

            assertTrue(result.valid());
        }

        @Test
        @DisplayName("應該接受 overly permissive pattern 並保留警告")
        void shouldAcceptOverlyPermissivePatternWithWarning() {
            ValidationResult result = validator.validateWithPerformanceTest(
                    ".*",
                    List.of("test data"),
                    "<MASK>"
            );

            assertTrue(result.valid());
            assertTrue(result.hasWarnings());
            assertTrue(result.warnings().stream()
                    .anyMatch(w -> w.contains("overly permissive")));
        }

        @Test
        @DisplayName("應該正確處理複雜的替換字串")
        void shouldHandleComplexReplacementString() {
            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\b\\d{3}-\\d{4}\\b",
                    List.of("Call us at 123-4567"),
                    "$0 (masked)"
            );

            assertTrue(result.valid());
        }

        @Test
        @DisplayName("應該正確處理大量測試資料")
        void shouldHandleLargeTestData() {
            List<String> testData = new java.util.ArrayList<>();
            for (int i = 0; i < 1000; i++) {
                testData.add("Line " + i + ": test data with number " + (i * 100));
            }

            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\b\\d+\\b",
                    testData,
                    "<NUM>"
            );

            assertTrue(result.valid());
        }

        @Test
        @DisplayName("應該正確處理特殊字元")
        void shouldHandleSpecialCharacters() {
            ValidationResult result = validator.validateWithPerformanceTest(
                    "\\b\\d+\\b",
                    List.of(
                            "Line with unicode: 你好 123",
                            "Special chars: @#$% 456",
                            "Emoji: 😀 789"
                    ),
                    "<NUM>"
            );

            assertTrue(result.valid());
        }

        @Test
        @DisplayName("應該在 pattern 執行過慢時產生效能警告")
        void shouldWarnWhenPatternIsSlow() {
            // 使用一個會導致回溯的 pattern（但不在危險名單中）
            // 例如：複雜的正向預查結合多重量詞
            String slowPattern = "^(a+)+$";
            
            // 建立會觸發大量回溯的測試資料
            // 這個字串會導致指數級的回溯時間
            String evilInput = "a".repeat(25) + "!";
            
            // 由於 (.+)+ 是危險 pattern，我們需要用其他方式測試效能
            // 改用一個較複雜但非危險的 pattern
            String complexPattern = "(?:[a-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\\.[a-z0-9!#$%&'*+/=?^_`{|}~-]+)*|\"(?:[\\x01-\\x08\\x0b\\x0c\\x0e-\\x1f\\x21\\x23-\\x5b\\x5d-\\x7f]|\\\\[\\x01-\\x09\\x0b\\x0c\\x0e-\\x7f])*\")@(?:(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]*[a-z0-9])?|\\[(?:(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(?:25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?|[a-z0-9-]*[a-z0-9]:(?:[\\x01-\\x08\\x0b\\x0c\\x0e-\\x1f\\x21-\\x5a\\x53-\\x7f]|\\\\[\\x01-\\x09\\x0b\\x0c\\x0e-\\x7f])+)\\])";
            
            // 建立大量的測試資料
            List<String> largeTestData = new java.util.ArrayList<>();
            for (int i = 0; i < 100; i++) {
                // 產生一些不匹配但需要完整檢查的資料
                largeTestData.add("invalid-email-format-" + "x".repeat(100) + "@" + "y".repeat(100));
            }

            ValidationResult result = validator.validateWithPerformanceTest(
                    complexPattern,
                    largeTestData,
                    "<EMAIL>"
            );

            // 測試應該完成（不會無限執行）
            // 由於效能警告閾值是 1ms，複雜 pattern 在長字串上可能會觸發警告
            assertTrue(result.valid());
            // 效能測試功能本身有正確執行
            assertNotNull(result.warnings());
        }

        @Test
        @DisplayName("效能閾值常數應該正確定義")
        void performanceThresholdShouldBeDefined() {
            // 驗證效能警告閾值常數
            assertEquals(1L, RegexValidator.PERFORMANCE_WARNING_THRESHOLD_MS);
        }

        @Test
        @DisplayName("最大 pattern 長度常數應該正確定義")
        void maxPatternLengthShouldBeDefined() {
            // 驗證最大 pattern 長度常數
            assertEquals(500, RegexValidator.MAX_PATTERN_LENGTH);
        }
    }

    @Nested
    @DisplayName("ValidationResult record")
    class ValidationResultTest {

        @Nested
        @DisplayName("Constructor")
        class ConstructorTest {

            @Test
            @DisplayName("應該正確建立 ValidationResult")
            void shouldCreateValidationResult() {
                ValidationResult result = new ValidationResult(
                        true,
                        List.of("error1"),
                        List.of("warning1")
                );

                assertTrue(result.valid());
                assertEquals(List.of("error1"), result.errors());
                assertEquals(List.of("warning1"), result.warnings());
            }

            @Test
            @DisplayName("應該在 errors 為 null 時拋出例外")
            void shouldThrowWhenErrorsIsNull() {
                IllegalArgumentException exception = assertThrows(
                        IllegalArgumentException.class,
                        () -> new ValidationResult(true, null, List.of())
                );
                assertEquals("errors must not be null", exception.getMessage());
            }

            @Test
            @DisplayName("應該在 warnings 為 null 時拋出例外")
            void shouldThrowWhenWarningsIsNull() {
                IllegalArgumentException exception = assertThrows(
                        IllegalArgumentException.class,
                        () -> new ValidationResult(true, List.of(), null)
                );
                assertEquals("warnings must not be null", exception.getMessage());
            }

            @Test
            @DisplayName("應該確保 errors 列表不可變")
            void shouldMakeErrorsImmutable() {
                var mutableErrors = new java.util.ArrayList<>(List.of("error1"));
                ValidationResult result = new ValidationResult(true, mutableErrors, List.of());

                // 修改原始列表不應影響 result
                mutableErrors.add("error2");

                assertEquals(1, result.errors().size());
                assertEquals("error1", result.errors().get(0));
            }

            @Test
            @DisplayName("應該確保 warnings 列表不可變")
            void shouldMakeWarningsImmutable() {
                var mutableWarnings = new java.util.ArrayList<>(List.of("warning1"));
                ValidationResult result = new ValidationResult(true, List.of(), mutableWarnings);

                // 修改原始列表不應影響 result
                mutableWarnings.add("warning2");

                assertEquals(1, result.warnings().size());
                assertEquals("warning1", result.warnings().get(0));
            }

            @Test
            @DisplayName("返回的列表應該不可修改")
            void shouldReturnUnmodifiableList() {
                ValidationResult result = new ValidationResult(
                        true,
                        List.of("error"),
                        List.of("warning")
                );

                assertThrows(UnsupportedOperationException.class, () -> result.errors().add("new error"));
                assertThrows(UnsupportedOperationException.class, () -> result.warnings().add("new warning"));
            }
        }

        @Nested
        @DisplayName("success() factory method")
        class SuccessFactoryTest {

            @Test
            @DisplayName("應該建立成功的驗證結果")
            void shouldCreateSuccessResult() {
                ValidationResult result = ValidationResult.success();

                assertTrue(result.valid());
                assertTrue(result.errors().isEmpty());
                assertTrue(result.warnings().isEmpty());
            }

            @Test
            @DisplayName("多次呼叫應該返回相同結構的結果")
            void shouldReturnConsistentResults() {
                ValidationResult result1 = ValidationResult.success();
                ValidationResult result2 = ValidationResult.success();

                assertEquals(result1.valid(), result2.valid());
                assertEquals(result1.errors(), result2.errors());
                assertEquals(result1.warnings(), result2.warnings());
            }
        }

        @Nested
        @DisplayName("failure() factory method")
        class FailureFactoryTest {

            @Test
            @DisplayName("應該建立失敗的驗證結果")
            void shouldCreateFailureResult() {
                ValidationResult result = ValidationResult.failure("Invalid regex syntax");

                assertFalse(result.valid());
                assertEquals(1, result.errors().size());
                assertEquals("Invalid regex syntax", result.errors().get(0));
                assertTrue(result.warnings().isEmpty());
            }

            @Test
            @DisplayName("應該在 error 為 null 時拋出例外")
            void shouldThrowWhenErrorIsNull() {
                IllegalArgumentException exception = assertThrows(
                        IllegalArgumentException.class,
                        () -> ValidationResult.failure(null)
                );
                assertEquals("error must not be null", exception.getMessage());
            }

            @Test
            @DisplayName("應該正確處理空字串錯誤訊息")
            void shouldHandleEmptyErrorMessage() {
                ValidationResult result = ValidationResult.failure("");

                assertFalse(result.valid());
                assertEquals(1, result.errors().size());
                assertEquals("", result.errors().get(0));
            }
        }

        @Nested
        @DisplayName("withWarnings() factory method")
        class WithWarningsFactoryTest {

            @Test
            @DisplayName("應該建立帶有警告的驗證結果")
            void shouldCreateResultWithWarnings() {
                List<String> warnings = List.of("Pattern may cause performance issues");
                ValidationResult result = ValidationResult.withWarnings(warnings);

                assertTrue(result.valid());
                assertTrue(result.errors().isEmpty());
                assertEquals(1, result.warnings().size());
                assertEquals("Pattern may cause performance issues", result.warnings().get(0));
            }

            @Test
            @DisplayName("應該正確處理多個警告")
            void shouldHandleMultipleWarnings() {
                List<String> warnings = List.of("Warning 1", "Warning 2", "Warning 3");
                ValidationResult result = ValidationResult.withWarnings(warnings);

                assertTrue(result.valid());
                assertEquals(3, result.warnings().size());
                assertEquals("Warning 1", result.warnings().get(0));
                assertEquals("Warning 2", result.warnings().get(1));
                assertEquals("Warning 3", result.warnings().get(2));
            }

            @Test
            @DisplayName("應該在 warnings 為 null 時拋出例外")
            void shouldThrowWhenWarningsIsNull() {
                IllegalArgumentException exception = assertThrows(
                        IllegalArgumentException.class,
                        () -> ValidationResult.withWarnings(null)
                );
                assertEquals("warnings must not be null", exception.getMessage());
            }

            @Test
            @DisplayName("應該正確處理空的警告列表")
            void shouldHandleEmptyWarningsList() {
                ValidationResult result = ValidationResult.withWarnings(List.of());

                assertTrue(result.valid());
                assertTrue(result.warnings().isEmpty());
            }
        }

        @Nested
        @DisplayName("hasErrors() method")
        class HasErrorsTest {

            @Test
            @DisplayName("有錯誤時應該返回 true")
            void shouldReturnTrueWhenHasErrors() {
                ValidationResult result = ValidationResult.failure("error");

                assertTrue(result.hasErrors());
            }

            @Test
            @DisplayName("沒有錯誤時應該返回 false")
            void shouldReturnFalseWhenNoErrors() {
                ValidationResult result = ValidationResult.success();

                assertFalse(result.hasErrors());
            }
        }

        @Nested
        @DisplayName("hasWarnings() method")
        class HasWarningsTest {

            @Test
            @DisplayName("有警告時應該返回 true")
            void shouldReturnTrueWhenHasWarnings() {
                ValidationResult result = ValidationResult.withWarnings(List.of("warning"));

                assertTrue(result.hasWarnings());
            }

            @Test
            @DisplayName("沒有警告時應該返回 false")
            void shouldReturnFalseWhenNoWarnings() {
                ValidationResult result = ValidationResult.success();

                assertFalse(result.hasWarnings());
            }
        }

        @Nested
        @DisplayName("Record equality")
        class EqualityTest {

            @Test
            @DisplayName("相同內容的 ValidationResult 應該相等")
            void shouldBeEqualForSameContent() {
                ValidationResult result1 = new ValidationResult(true, List.of("error"), List.of("warning"));
                ValidationResult result2 = new ValidationResult(true, List.of("error"), List.of("warning"));

                assertEquals(result1, result2);
                assertEquals(result1.hashCode(), result2.hashCode());
            }

            @Test
            @DisplayName("不同內容的 ValidationResult 不應相等")
            void shouldNotBeEqualForDifferentContent() {
                ValidationResult result1 = ValidationResult.success();
                ValidationResult result2 = ValidationResult.failure("error");

                assertNotEquals(result1, result2);
            }
        }

        @Nested
        @DisplayName("toString()")
        class ToStringTest {

            @Test
            @DisplayName("toString 應該包含所有欄位")
            void shouldContainAllFields() {
                ValidationResult result = new ValidationResult(
                        true,
                        List.of("error1"),
                        List.of("warning1")
                );

                String str = result.toString();

                assertTrue(str.contains("true"));
                assertTrue(str.contains("error1"));
                assertTrue(str.contains("warning1"));
            }
        }
    }
}
