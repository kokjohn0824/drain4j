package com.cht.drain4j.extract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ExtractedParameter 單元測試
 */
class ExtractedParameterTest {

    @Nested
    @DisplayName("建構子驗證測試")
    class ValidationTests {

        @Test
        @DisplayName("position 為負數時應該拋出 IllegalArgumentException")
        void shouldThrowWhenPositionIsNegative() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ExtractedParameter(-1, "IP", "192.168.1.1", "<IP>")
            );
            assertEquals("position must be non-negative", exception.getMessage());
        }

        @Test
        @DisplayName("type 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenTypeIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ExtractedParameter(0, null, "192.168.1.1", "<IP>")
            );
            assertEquals("type cannot be null", exception.getMessage());
        }

        @Test
        @DisplayName("originalValue 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenOriginalValueIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ExtractedParameter(0, "IP", null, "<IP>")
            );
            assertEquals("originalValue cannot be null", exception.getMessage());
        }

        @Test
        @DisplayName("maskedValue 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenMaskedValueIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new ExtractedParameter(0, "IP", "192.168.1.1", null)
            );
            assertEquals("maskedValue cannot be null", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("有效參數測試")
    class ValidParametersTests {

        @Test
        @DisplayName("有效的參數應該能建立實例")
        void shouldCreateInstanceWithValidParameters() {
            ExtractedParameter param = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");

            assertEquals(0, param.position());
            assertEquals("IP", param.type());
            assertEquals("192.168.1.1", param.originalValue());
            assertEquals("<IP>", param.maskedValue());
        }

        @Test
        @DisplayName("position 為 0 應該能建立實例")
        void shouldAllowPositionZero() {
            ExtractedParameter param = new ExtractedParameter(0, "NUM", "123", "<NUM>");
            assertEquals(0, param.position());
        }

        @Test
        @DisplayName("position 為正數應該能建立實例")
        void shouldAllowPositivePosition() {
            ExtractedParameter param = new ExtractedParameter(5, "EMAIL", "test@example.com", "<EMAIL>");
            assertEquals(5, param.position());
        }

        @Test
        @DisplayName("空字串的 type 應該能建立實例")
        void shouldAllowEmptyType() {
            ExtractedParameter param = new ExtractedParameter(0, "", "value", "masked");
            assertEquals("", param.type());
        }

        @Test
        @DisplayName("空字串的 originalValue 應該能建立實例")
        void shouldAllowEmptyOriginalValue() {
            ExtractedParameter param = new ExtractedParameter(0, "TYPE", "", "<TYPE>");
            assertEquals("", param.originalValue());
        }
    }

    @Nested
    @DisplayName("工廠方法測試")
    class FactoryMethodTests {

        @Test
        @DisplayName("of() 方法應該正確建立實例並自動生成 maskedValue")
        void shouldCreateInstanceWithOfMethod() {
            ExtractedParameter param = ExtractedParameter.of(2, "IP", "10.0.0.1");

            assertEquals(2, param.position());
            assertEquals("IP", param.type());
            assertEquals("10.0.0.1", param.originalValue());
            assertEquals("<IP>", param.maskedValue());
        }

        @Test
        @DisplayName("of() 方法應該正確處理不同的類型")
        void shouldHandleDifferentTypesWithOfMethod() {
            ExtractedParameter emailParam = ExtractedParameter.of(0, "EMAIL", "user@example.com");
            ExtractedParameter numParam = ExtractedParameter.of(1, "NUM", "12345");

            assertEquals("<EMAIL>", emailParam.maskedValue());
            assertEquals("<NUM>", numParam.maskedValue());
        }
    }

    @Nested
    @DisplayName("isMasked() 方法測試")
    class IsMaskedTests {

        @Test
        @DisplayName("當 originalValue 與 maskedValue 不同時應該回傳 true")
        void shouldReturnTrueWhenMasked() {
            ExtractedParameter param = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");
            assertTrue(param.isMasked());
        }

        @Test
        @DisplayName("當 originalValue 與 maskedValue 相同時應該回傳 false")
        void shouldReturnFalseWhenNotMasked() {
            ExtractedParameter param = new ExtractedParameter(0, "LITERAL", "ERROR", "ERROR");
            assertFalse(param.isMasked());
        }
    }

    @Nested
    @DisplayName("Record 功能測試")
    class RecordFeatureTests {

        @Test
        @DisplayName("equals() 應該正確比較兩個相同的參數")
        void equalsShouldWorkCorrectly() {
            ExtractedParameter param1 = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");
            ExtractedParameter param2 = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");

            assertEquals(param1, param2);
        }

        @Test
        @DisplayName("equals() 應該正確區分不同的參數")
        void equalsShouldDistinguishDifferentParameters() {
            ExtractedParameter param1 = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");
            ExtractedParameter param2 = new ExtractedParameter(0, "IP", "10.0.0.1", "<IP>");

            assertNotEquals(param1, param2);
        }

        @Test
        @DisplayName("hashCode() 應該對相同參數產生相同值")
        void hashCodeShouldBeConsistent() {
            ExtractedParameter param1 = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");
            ExtractedParameter param2 = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");

            assertEquals(param1.hashCode(), param2.hashCode());
        }

        @Test
        @DisplayName("toString() 應該包含所有欄位")
        void toStringShouldContainAllFields() {
            ExtractedParameter param = new ExtractedParameter(0, "IP", "192.168.1.1", "<IP>");
            String str = param.toString();

            assertTrue(str.contains("position"));
            assertTrue(str.contains("0"));
            assertTrue(str.contains("type"));
            assertTrue(str.contains("IP"));
            assertTrue(str.contains("originalValue"));
            assertTrue(str.contains("192.168.1.1"));
            assertTrue(str.contains("maskedValue"));
            assertTrue(str.contains("<IP>"));
        }
    }
}
