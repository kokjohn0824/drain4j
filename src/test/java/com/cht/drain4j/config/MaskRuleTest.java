package com.cht.drain4j.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MaskRule 單元測試
 */
class MaskRuleTest {

    @Nested
    @DisplayName("建構子驗證測試")
    class ValidationTests {

        @Test
        @DisplayName("maskWith 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaskWithIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskRule(null, "\\d+")
            );
            assertEquals("maskWith must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("maskWith 為空字串時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaskWithIsEmpty() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskRule("", "\\d+")
            );
            assertEquals("maskWith must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("maskWith 為空白字串時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaskWithIsBlank() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskRule("   ", "\\d+")
            );
            assertEquals("maskWith must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("regexPattern 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenRegexPatternIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskRule("<NUM>", null)
            );
            assertEquals("regexPattern must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("regexPattern 為空字串時應該拋出 IllegalArgumentException")
        void shouldThrowWhenRegexPatternIsEmpty() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskRule("<NUM>", "")
            );
            assertEquals("regexPattern must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("regexPattern 為空白字串時應該拋出 IllegalArgumentException")
        void shouldThrowWhenRegexPatternIsBlank() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskRule("<NUM>", "   ")
            );
            assertEquals("regexPattern must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("兩個欄位都為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenBothFieldsAreNull() {
            assertThrows(
                IllegalArgumentException.class,
                () -> new MaskRule(null, null)
            );
        }
    }

    @Nested
    @DisplayName("有效參數測試")
    class ValidParametersTests {

        @Test
        @DisplayName("有效的 maskWith 和 regexPattern 應該能建立實例")
        void shouldCreateInstanceWithValidParameters() {
            MaskRule rule = new MaskRule("<IP>", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}");
            
            assertEquals("<IP>", rule.maskWith());
            assertEquals("\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}", rule.regexPattern());
        }

        @Test
        @DisplayName("應該能建立 EMAIL 遮罩規則")
        void shouldCreateEmailMaskRule() {
            MaskRule rule = new MaskRule("<EMAIL>", "[\\w._%+-]+@[\\w.-]+\\.[a-zA-Z]{2,}");
            
            assertEquals("<EMAIL>", rule.maskWith());
            assertNotNull(rule.regexPattern());
        }

        @Test
        @DisplayName("應該能建立數字遮罩規則")
        void shouldCreateNumberMaskRule() {
            MaskRule rule = new MaskRule("<NUM>", "\\d+");
            
            assertEquals("<NUM>", rule.maskWith());
            assertEquals("\\d+", rule.regexPattern());
        }
    }

    @Nested
    @DisplayName("Record 功能測試")
    class RecordFeatureTests {

        @Test
        @DisplayName("equals() 應該正確比較兩個相同規則")
        void equalsShouldWorkCorrectly() {
            MaskRule rule1 = new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+");
            MaskRule rule2 = new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+");

            assertEquals(rule1, rule2);
        }

        @Test
        @DisplayName("equals() 應該正確區分不同規則")
        void equalsShouldDistinguishDifferentRules() {
            MaskRule rule1 = new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+");
            MaskRule rule2 = new MaskRule("<NUM>", "\\d+");

            assertNotEquals(rule1, rule2);
        }

        @Test
        @DisplayName("hashCode() 應該對相同規則產生相同值")
        void hashCodeShouldBeConsistent() {
            MaskRule rule1 = new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+");
            MaskRule rule2 = new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+");

            assertEquals(rule1.hashCode(), rule2.hashCode());
        }

        @Test
        @DisplayName("toString() 應該包含所有欄位")
        void toStringShouldContainAllFields() {
            MaskRule rule = new MaskRule("<IP>", "\\d+");
            String str = rule.toString();

            assertTrue(str.contains("maskWith"));
            assertTrue(str.contains("<IP>"));
            assertTrue(str.contains("regexPattern"));
            assertTrue(str.contains("\\d+"));
        }
    }
}
