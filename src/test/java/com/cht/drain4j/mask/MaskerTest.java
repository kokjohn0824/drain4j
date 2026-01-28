package com.cht.drain4j.mask;

import com.cht.drain4j.extract.MaskResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Masker 介面的單元測試。
 * <p>
 * 由於 Masker 是介面，此測試類別使用簡單的測試實作來驗證介面契約。
 * </p>
 */
@DisplayName("Masker 介面測試")
class MaskerTest {

    /**
     * 用於測試的簡單 Masker 實作。
     */
    private static class TestMasker implements Masker {
        
        private static final String VERSION = "1.0.0-test";

        @Override
        public String mask(String raw) {
            if (raw == null) {
                return null;
            }
            // 簡單的測試實作：將所有數字替換為 <NUM>
            return raw.replaceAll("\\d+", "<NUM>");
        }

        @Override
        public String getVersion() {
            return VERSION;
        }
    }

    private Masker masker;

    @BeforeEach
    void setUp() {
        masker = new TestMasker();
    }

    @Nested
    @DisplayName("mask() 方法")
    class MaskMethod {

        @Test
        @DisplayName("應能正常遮罩字串")
        void shouldMaskString() {
            String result = masker.mask("User 12345 logged in");
            
            assertNotNull(result);
            assertEquals("User <NUM> logged in", result);
        }

        @Test
        @DisplayName("當輸入為 null 時應回傳 null")
        void shouldReturnNullForNullInput() {
            String result = masker.mask(null);
            
            assertNull(result);
        }

        @Test
        @DisplayName("當輸入為空字串時應回傳空字串")
        void shouldReturnEmptyStringForEmptyInput() {
            String result = masker.mask("");
            
            assertNotNull(result);
            assertEquals("", result);
        }

        @Test
        @DisplayName("當輸入無需遮罩時應回傳原始字串")
        void shouldReturnOriginalWhenNoMaskNeeded() {
            String input = "No numbers here";
            String result = masker.mask(input);
            
            assertEquals(input, result);
        }

        @Test
        @DisplayName("應能處理多個需遮罩的部分")
        void shouldHandleMultipleMasks() {
            String result = masker.mask("IP 192.168.1.100 port 8080");
            
            assertNotNull(result);
            assertEquals("IP <NUM>.<NUM>.<NUM>.<NUM> port <NUM>", result);
        }
    }

    @Nested
    @DisplayName("getVersion() 方法")
    class GetVersionMethod {

        @Test
        @DisplayName("應回傳非 null 的版本字串")
        void shouldReturnNonNullVersion() {
            String version = masker.getVersion();
            
            assertNotNull(version);
        }

        @Test
        @DisplayName("應回傳正確的版本字串")
        void shouldReturnCorrectVersion() {
            String version = masker.getVersion();
            
            assertEquals("1.0.0-test", version);
        }

        @Test
        @DisplayName("多次呼叫應回傳相同的版本")
        void shouldReturnConsistentVersion() {
            String version1 = masker.getVersion();
            String version2 = masker.getVersion();
            
            assertEquals(version1, version2);
        }
    }

    @Nested
    @DisplayName("介面契約測試")
    class InterfaceContractTests {

        @Test
        @DisplayName("Masker 應為介面")
        void maskerShouldBeInterface() {
            assertTrue(Masker.class.isInterface());
        }

        @Test
        @DisplayName("mask 方法應存在於介面中")
        void maskMethodShouldExist() throws NoSuchMethodException {
            assertNotNull(Masker.class.getMethod("mask", String.class));
        }

        @Test
        @DisplayName("getVersion 方法應存在於介面中")
        void getVersionMethodShouldExist() throws NoSuchMethodException {
            assertNotNull(Masker.class.getMethod("getVersion"));
        }

        @Test
        @DisplayName("maskWithCapture 方法應存在於介面中")
        void maskWithCaptureMethodShouldExist() throws NoSuchMethodException {
            assertNotNull(Masker.class.getMethod("maskWithCapture", String.class));
        }
    }

    @Nested
    @DisplayName("maskWithCapture() 方法 - 預設實作")
    class MaskWithCaptureDefaultMethod {

        @Test
        @DisplayName("預設實作應回傳 MaskResult")
        void defaultImplementationShouldReturnMaskResult() {
            MaskResult result = masker.maskWithCapture("User 12345 logged in");
            
            assertNotNull(result);
            assertNotNull(result.maskedLine());
        }

        @Test
        @DisplayName("預設實作應進行遮罩處理")
        void defaultImplementationShouldMask() {
            MaskResult result = masker.maskWithCapture("User 12345 logged in");
            
            assertEquals("User <NUM> logged in", result.maskedLine());
        }

        @Test
        @DisplayName("預設實作對空字串應回傳空 captures")
        void defaultImplementationShouldReturnEmptyCapturesForEmptyString() {
            MaskResult result = masker.maskWithCapture("");
            
            assertNotNull(result);
            assertEquals("", result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("預設實作對 null 應回傳空 MaskResult")
        void defaultImplementationShouldReturnEmptyResultForNull() {
            MaskResult result = masker.maskWithCapture(null);
            
            assertNotNull(result);
            assertEquals("", result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("預設實作不應捕獲原始值")
        void defaultImplementationShouldNotCaptureOriginalValues() {
            MaskResult result = masker.maskWithCapture("User 12345 logged in");
            
            // 預設實作使用 MaskResult.empty()，因此不會有 captures
            assertFalse(result.hasCaptures());
        }
    }
}
