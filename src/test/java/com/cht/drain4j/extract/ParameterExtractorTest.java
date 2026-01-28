package com.cht.drain4j.extract;

import com.cht.drain4j.model.Cluster;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ParameterExtractor 單元測試
 */
class ParameterExtractorTest {

    private ParameterExtractor extractor;

    @BeforeEach
    void setUp() {
        extractor = new ParameterExtractor();
    }

    @Nested
    @DisplayName("輸入驗證測試")
    class ValidationTests {

        @Test
        @DisplayName("templateTokens 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenTemplateTokensIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> extractor.extract(null, List.of("token"), Collections.emptyList())
            );
            assertEquals("templateTokens cannot be null", exception.getMessage());
        }

        @Test
        @DisplayName("inputTokens 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenInputTokensIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> extractor.extract(List.of("token"), null, Collections.emptyList())
            );
            assertEquals("inputTokens cannot be null", exception.getMessage());
        }

        @Test
        @DisplayName("captures 為 null 時應該拋出 IllegalArgumentException")
        void shouldThrowWhenCapturesIsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> extractor.extract(List.of("token"), List.of("token"), null)
            );
            assertEquals("captures cannot be null", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("長度不符測試")
    class LengthMismatchTests {

        @Test
        @DisplayName("template 和 input tokens 長度不符時應該回傳空列表")
        void shouldReturnEmptyListWhenLengthsMismatch() {
            List<String> templateTokens = List.of("User", "<IP>", "logged", "in");
            List<String> inputTokens = List.of("User", "<IP>", "logged");

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, Collections.emptyList());

            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("input tokens 較長時應該回傳空列表")
        void shouldReturnEmptyListWhenInputLonger() {
            List<String> templateTokens = List.of("User", "<IP>");
            List<String> inputTokens = List.of("User", "<IP>", "extra");

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, Collections.emptyList());

            assertTrue(result.isEmpty());
        }
    }

    @Nested
    @DisplayName("有型別 placeholder 萃取測試")
    class TypedPlaceholderTests {

        @Test
        @DisplayName("正確萃取單一有型別的 placeholder 參數")
        void shouldExtractSingleTypedPlaceholder() {
            List<String> templateTokens = List.of("User", "<IP>", "logged", "in");
            List<String> inputTokens = List.of("User", "<IP>", "logged", "in");
            List<MaskCapture> captures = List.of(
                    new MaskCapture("<IP>", "192.168.1.100", 5, 18)
            );

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(1, result.size());
            ExtractedParameter param = result.get(0);
            assertEquals(1, param.position());
            assertEquals("IP", param.type());
            assertEquals("192.168.1.100", param.originalValue());
            assertEquals("<IP>", param.maskedValue());
        }

        @Test
        @DisplayName("正確萃取多個不同類型的 placeholder 參數")
        void shouldExtractMultipleDifferentTypedPlaceholders() {
            List<String> templateTokens = List.of("User", "<EMAIL>", "from", "<IP>");
            List<String> inputTokens = List.of("User", "<EMAIL>", "from", "<IP>");
            List<MaskCapture> captures = List.of(
                    new MaskCapture("<EMAIL>", "test@example.com", 5, 21),
                    new MaskCapture("<IP>", "10.0.0.1", 27, 35)
            );

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(2, result.size());

            ExtractedParameter emailParam = result.get(0);
            assertEquals(1, emailParam.position());
            assertEquals("EMAIL", emailParam.type());
            assertEquals("test@example.com", emailParam.originalValue());
            assertEquals("<EMAIL>", emailParam.maskedValue());

            ExtractedParameter ipParam = result.get(1);
            assertEquals(3, ipParam.position());
            assertEquals("IP", ipParam.type());
            assertEquals("10.0.0.1", ipParam.originalValue());
            assertEquals("<IP>", ipParam.maskedValue());
        }

        @Test
        @DisplayName("正確處理多個相同類型的 placeholder（按順序對應）")
        void shouldHandleMultipleSameTypePlaceholdersInOrder() {
            List<String> templateTokens = List.of("from", "<IP>", "to", "<IP>");
            List<String> inputTokens = List.of("from", "<IP>", "to", "<IP>");
            List<MaskCapture> captures = List.of(
                    new MaskCapture("<IP>", "192.168.1.1", 5, 16),
                    new MaskCapture("<IP>", "10.0.0.1", 20, 28)
            );

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(2, result.size());

            ExtractedParameter firstIp = result.get(0);
            assertEquals(1, firstIp.position());
            assertEquals("IP", firstIp.type());
            assertEquals("192.168.1.1", firstIp.originalValue());

            ExtractedParameter secondIp = result.get(1);
            assertEquals(3, secondIp.position());
            assertEquals("IP", secondIp.type());
            assertEquals("10.0.0.1", secondIp.originalValue());
        }
    }

    @Nested
    @DisplayName("通用萬用字元 <*> 萃取測試")
    class WildcardPlaceholderTests {

        @Test
        @DisplayName("正確萃取通用萬用字元 <*> 參數")
        void shouldExtractWildcardPlaceholder() {
            List<String> templateTokens = List.of("Error", "<*>", "occurred");
            List<String> inputTokens = List.of("Error", "NullPointerException", "occurred");
            List<MaskCapture> captures = Collections.emptyList();

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(1, result.size());
            ExtractedParameter param = result.get(0);
            assertEquals(1, param.position());
            assertEquals("*", param.type());
            assertEquals("NullPointerException", param.originalValue());
            assertEquals(Cluster.WILDCARD, param.maskedValue());
        }

        @Test
        @DisplayName("正確萃取多個通用萬用字元")
        void shouldExtractMultipleWildcards() {
            List<String> templateTokens = List.of("<*>", "logged", "in", "at", "<*>");
            List<String> inputTokens = List.of("admin", "logged", "in", "at", "10:30:00");
            List<MaskCapture> captures = Collections.emptyList();

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(2, result.size());

            ExtractedParameter first = result.get(0);
            assertEquals(0, first.position());
            assertEquals("*", first.type());
            assertEquals("admin", first.originalValue());

            ExtractedParameter second = result.get(1);
            assertEquals(4, second.position());
            assertEquals("*", second.type());
            assertEquals("10:30:00", second.originalValue());
        }
    }

    @Nested
    @DisplayName("混合參數類型測試")
    class MixedParameterTypesTests {

        @Test
        @DisplayName("正確處理混合的參數類型（有型別 + 萬用字元）")
        void shouldHandleMixedParameterTypes() {
            List<String> templateTokens = List.of("User", "<EMAIL>", "from", "<IP>", "action", "<*>");
            List<String> inputTokens = List.of("User", "<EMAIL>", "from", "<IP>", "action", "LOGIN");
            List<MaskCapture> captures = List.of(
                    new MaskCapture("<EMAIL>", "admin@corp.com", 5, 19),
                    new MaskCapture("<IP>", "192.168.1.50", 25, 37)
            );

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(3, result.size());

            // EMAIL 參數
            assertEquals(1, result.get(0).position());
            assertEquals("EMAIL", result.get(0).type());
            assertEquals("admin@corp.com", result.get(0).originalValue());
            assertEquals("<EMAIL>", result.get(0).maskedValue());

            // IP 參數
            assertEquals(3, result.get(1).position());
            assertEquals("IP", result.get(1).type());
            assertEquals("192.168.1.50", result.get(1).originalValue());
            assertEquals("<IP>", result.get(1).maskedValue());

            // 萬用字元參數
            assertEquals(5, result.get(2).position());
            assertEquals("*", result.get(2).type());
            assertEquals("LOGIN", result.get(2).originalValue());
            assertEquals("<*>", result.get(2).maskedValue());
        }
    }

    @Nested
    @DisplayName("邊界條件測試")
    class EdgeCaseTests {

        @Test
        @DisplayName("空的 tokens 列表應該回傳空列表")
        void shouldReturnEmptyListForEmptyTokens() {
            List<ExtractedParameter> result = extractor.extract(
                    Collections.emptyList(),
                    Collections.emptyList(),
                    Collections.emptyList()
            );

            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("沒有 placeholder 的模板應該回傳空列表")
        void shouldReturnEmptyListWhenNoPlaceholders() {
            List<String> templateTokens = List.of("User", "logged", "in");
            List<String> inputTokens = List.of("User", "logged", "in");

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, Collections.emptyList());

            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("有型別 placeholder 但沒有對應 capture 時，使用遮罩值作為原始值")
        void shouldUseMaskedValueWhenNoCaptureFound() {
            List<String> templateTokens = List.of("Value", "<NUM>");
            List<String> inputTokens = List.of("Value", "<NUM>");
            List<MaskCapture> captures = Collections.emptyList();

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(1, result.size());
            ExtractedParameter param = result.get(0);
            assertEquals(1, param.position());
            assertEquals("NUM", param.type());
            assertEquals("<NUM>", param.originalValue());
            assertEquals("<NUM>", param.maskedValue());
        }

        @Test
        @DisplayName("回傳的列表應該是不可變的")
        void shouldReturnImmutableList() {
            List<String> templateTokens = List.of("User", "<IP>");
            List<String> inputTokens = List.of("User", "<IP>");
            List<MaskCapture> captures = List.of(
                    new MaskCapture("<IP>", "10.0.0.1", 5, 13)
            );

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertThrows(UnsupportedOperationException.class, () -> result.add(
                    new ExtractedParameter(0, "TEST", "test", "<TEST>")
            ));
        }

        @Test
        @DisplayName("placeholder 類型區分大小寫")
        void shouldBeCaseSensitiveForPlaceholderTypes() {
            List<String> templateTokens = List.of("<IP>", "<ip>");
            List<String> inputTokens = List.of("<IP>", "<ip>");
            List<MaskCapture> captures = List.of(
                    new MaskCapture("<IP>", "192.168.1.1", 0, 11),
                    new MaskCapture("<ip>", "10.0.0.1", 12, 20)
            );

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(2, result.size());
            assertEquals("IP", result.get(0).type());
            assertEquals("192.168.1.1", result.get(0).originalValue());
            assertEquals("ip", result.get(1).type());
            assertEquals("10.0.0.1", result.get(1).originalValue());
        }

        @Test
        @DisplayName("capture 數量少於 placeholder 數量時，多餘的 placeholder 使用遮罩值")
        void shouldHandleFewerCapturesThanPlaceholders() {
            List<String> templateTokens = List.of("<IP>", "and", "<IP>", "and", "<IP>");
            List<String> inputTokens = List.of("<IP>", "and", "<IP>", "and", "<IP>");
            List<MaskCapture> captures = List.of(
                    new MaskCapture("<IP>", "192.168.1.1", 0, 11),
                    new MaskCapture("<IP>", "10.0.0.1", 16, 24)
            );

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, captures);

            assertEquals(3, result.size());

            // 第一個和第二個有對應的 capture
            assertEquals("192.168.1.1", result.get(0).originalValue());
            assertEquals("10.0.0.1", result.get(1).originalValue());

            // 第三個沒有對應的 capture，使用遮罩值
            assertEquals("<IP>", result.get(2).originalValue());
            assertEquals("<IP>", result.get(2).maskedValue());
        }
    }

    @Nested
    @DisplayName("特殊 placeholder 格式測試")
    class SpecialPlaceholderFormatTests {

        @Test
        @DisplayName("不是 placeholder 格式的 token 不應該被萃取")
        void shouldNotExtractNonPlaceholderTokens() {
            List<String> templateTokens = List.of("Error", "IP:", "value");
            List<String> inputTokens = List.of("Error", "IP:", "value");

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, Collections.emptyList());

            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("部分格式的 placeholder 不應該被萃取")
        void shouldNotExtractPartialPlaceholders() {
            List<String> templateTokens = List.of("<IP", "IP>", "<<IP>>", "IP");
            List<String> inputTokens = List.of("<IP", "IP>", "<<IP>>", "IP");

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, Collections.emptyList());

            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("空的 placeholder <> 不應該被萃取")
        void shouldNotExtractEmptyPlaceholder() {
            List<String> templateTokens = List.of("Error", "<>", "value");
            List<String> inputTokens = List.of("Error", "<>", "value");

            List<ExtractedParameter> result = extractor.extract(
                    templateTokens, inputTokens, Collections.emptyList());

            assertTrue(result.isEmpty());
        }
    }
}
