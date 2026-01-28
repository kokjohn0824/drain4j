package com.cht.drain4j.mask;

import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.extract.MaskCapture;
import com.cht.drain4j.extract.MaskResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.PatternSyntaxException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * LogMasker 的單元測試。
 */
@DisplayName("LogMasker 測試")
class LogMaskerTest {

    private MaskConfig config;
    private LogMasker masker;

    @BeforeEach
    void setUp() {
        config = MaskConfig.builder()
            .version("1.0.0")
            .rules(List.of(
                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
            ))
            .build();
        masker = new LogMasker(config);
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("當 config 為 null 時應拋出 IllegalArgumentException")
        void shouldThrowExceptionWhenConfigIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new LogMasker(null)
            );
            assertEquals("config must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("應成功建立具有有效設定的 LogMasker")
        void shouldCreateLogMaskerWithValidConfig() {
            LogMasker logMasker = new LogMasker(config);
            
            assertNotNull(logMasker);
            assertEquals(config, logMasker.getConfig());
        }

        @Test
        @DisplayName("當正規表達式無效時應拋出 PatternSyntaxException")
        void shouldThrowExceptionWhenRegexIsInvalid() {
            MaskConfig invalidConfig = MaskConfig.builder()
                .version("1.0")
                .rules(List.of(new MaskRule("INVALID", "[invalid regex")))
                .build();

            assertThrows(
                PatternSyntaxException.class,
                () -> new LogMasker(invalidConfig)
            );
        }

        @Test
        @DisplayName("應成功建立具有空規則列表的 LogMasker")
        void shouldCreateLogMaskerWithEmptyRules() {
            MaskConfig emptyConfig = MaskConfig.empty();
            LogMasker logMasker = new LogMasker(emptyConfig);
            
            assertNotNull(logMasker);
        }
    }

    @Nested
    @DisplayName("mask() 方法測試")
    class MaskMethodTests {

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
            
            assertEquals("", result);
        }

        @Test
        @DisplayName("應正確遮罩 IP 位址")
        void shouldMaskIpAddress() {
            String result = masker.mask("User login from 192.168.1.100");
            
            assertEquals("User login from <IP>", result);
        }

        @Test
        @DisplayName("應正確遮罩電子郵件")
        void shouldMaskEmail() {
            String result = masker.mask("Contact: john.doe@example.com");
            
            assertEquals("Contact: <EMAIL>", result);
        }

        @Test
        @DisplayName("應正確遮罩多個相同類型的敏感資料")
        void shouldMaskMultipleSameTypeData() {
            String result = masker.mask("IPs: 192.168.1.1 and 10.0.0.1");
            
            assertEquals("IPs: <IP> and <IP>", result);
        }

        @Test
        @DisplayName("應正確遮罩多種不同類型的敏感資料")
        void shouldMaskMultipleDifferentTypeData() {
            String result = masker.mask("User john@example.com from 192.168.1.1");
            
            assertEquals("User <EMAIL> from <IP>", result);
        }

        @Test
        @DisplayName("當無需遮罩時應回傳原始字串")
        void shouldReturnOriginalWhenNoMaskNeeded() {
            String input = "No sensitive data here";
            String result = masker.mask(input);
            
            assertEquals(input, result);
        }

        @Test
        @DisplayName("當規則列表為空時應回傳原始字串")
        void shouldReturnOriginalWhenNoRules() {
            LogMasker emptyMasker = new LogMasker(MaskConfig.empty());
            String input = "192.168.1.1 john@example.com";
            
            String result = emptyMasker.mask(input);
            
            assertEquals(input, result);
        }
    }

    @Nested
    @DisplayName("規則順序測試")
    class RuleOrderTests {

        @Test
        @DisplayName("應依序套用規則")
        void shouldApplyRulesInOrder() {
            // 建立會互相影響的規則來測試順序
            MaskConfig orderedConfig = MaskConfig.builder()
                .version("1.0")
                .rules(List.of(
                    new MaskRule("NUM", "\\d+"),
                    new MaskRule("WORD", "\\w+")
                ))
                .build();
            LogMasker orderedMasker = new LogMasker(orderedConfig);
            
            // 第一個規則先將數字替換，第二個規則再處理剩餘的單字
            String result = orderedMasker.mask("abc 123");
            
            // 123 先被替換成 <NUM>，然後 abc 被替換成 <WORD>
            // <NUM> 中的 NUM 也會被 \w+ 匹配
            assertEquals("<WORD> <<WORD>>", result);
        }
    }

    @Nested
    @DisplayName("自訂前後綴測試")
    class CustomPrefixSuffixTests {

        @Test
        @DisplayName("應使用自訂前綴")
        void shouldUseCustomPrefix() {
            MaskConfig customConfig = MaskConfig.builder()
                .version("1.0")
                .prefix("{{")
                .suffix("}}")
                .rules(List.of(new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")))
                .build();
            LogMasker customMasker = new LogMasker(customConfig);
            
            String result = customMasker.mask("IP: 192.168.1.1");
            
            assertEquals("IP: {{IP}}", result);
        }

        @Test
        @DisplayName("應使用空前後綴")
        void shouldUseEmptyPrefixSuffix() {
            MaskConfig customConfig = MaskConfig.builder()
                .version("1.0")
                .prefix("")
                .suffix("")
                .rules(List.of(new MaskRule("MASKED", "\\d+")))
                .build();
            LogMasker customMasker = new LogMasker(customConfig);
            
            String result = customMasker.mask("Count: 123");
            
            assertEquals("Count: MASKED", result);
        }
    }

    @Nested
    @DisplayName("getVersion() 方法測試")
    class GetVersionTests {

        @Test
        @DisplayName("應回傳設定的版本")
        void shouldReturnConfigVersion() {
            String version = masker.getVersion();
            
            assertEquals("1.0.0", version);
        }

        @Test
        @DisplayName("多次呼叫應回傳相同版本")
        void shouldReturnConsistentVersion() {
            String version1 = masker.getVersion();
            String version2 = masker.getVersion();
            
            assertEquals(version1, version2);
        }
    }

    @Nested
    @DisplayName("getConfig() 方法測試")
    class GetConfigTests {

        @Test
        @DisplayName("應回傳建構時傳入的設定")
        void shouldReturnOriginalConfig() {
            MaskConfig returnedConfig = masker.getConfig();
            
            assertSame(config, returnedConfig);
        }
    }

    @Nested
    @DisplayName("執行緒安全測試")
    class ThreadSafetyTests {

        @Test
        @DisplayName("多執行緒同時呼叫 mask() 應產生正確結果")
        void shouldBeThreadSafe() throws InterruptedException {
            int threadCount = 10;
            Thread[] threads = new Thread[threadCount];
            boolean[] results = new boolean[threadCount];

            for (int i = 0; i < threadCount; i++) {
                final int index = i;
                threads[i] = new Thread(() -> {
                    String input = "User test" + index + "@example.com from 192.168.1." + index;
                    String expected = "User <EMAIL> from <IP>";
                    String actual = masker.mask(input);
                    results[index] = expected.equals(actual);
                });
            }

            for (Thread thread : threads) {
                thread.start();
            }

            for (Thread thread : threads) {
                thread.join();
            }

            for (int i = 0; i < threadCount; i++) {
                assertTrue(results[i], "Thread " + i + " failed");
            }
        }
    }

    @Nested
    @DisplayName("Masker 介面實作測試")
    class MaskerInterfaceTests {

        @Test
        @DisplayName("LogMasker 應實作 Masker 介面")
        void shouldImplementMaskerInterface() {
            assertTrue(masker instanceof Masker);
        }
    }

    @Nested
    @DisplayName("maskWithCapture() 方法測試")
    class MaskWithCaptureMethodTests {

        @Test
        @DisplayName("當輸入為 null 時應回傳包含空字串的 MaskResult")
        void shouldReturnEmptyResultForNullInput() {
            MaskResult result = masker.maskWithCapture(null);

            assertNotNull(result);
            assertEquals("", result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("當輸入為空字串時應回傳空 MaskResult")
        void shouldReturnEmptyResultForEmptyInput() {
            MaskResult result = masker.maskWithCapture("");

            assertNotNull(result);
            assertEquals("", result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("應正確遮罩並捕獲 IP 位址")
        void shouldMaskAndCaptureIpAddress() {
            MaskResult result = masker.maskWithCapture("User login from 192.168.1.100");

            assertNotNull(result);
            assertEquals("User login from <IP>", result.maskedLine());
            assertTrue(result.hasCaptures());
            assertEquals(1, result.captureCount());

            MaskCapture capture = result.captures().get(0);
            assertEquals("<IP>", capture.maskType());
            assertEquals("192.168.1.100", capture.originalValue());
        }

        @Test
        @DisplayName("應正確遮罩並捕獲電子郵件")
        void shouldMaskAndCaptureEmail() {
            MaskResult result = masker.maskWithCapture("Contact: john.doe@example.com");

            assertNotNull(result);
            assertEquals("Contact: <EMAIL>", result.maskedLine());
            assertTrue(result.hasCaptures());
            assertEquals(1, result.captureCount());

            MaskCapture capture = result.captures().get(0);
            assertEquals("<EMAIL>", capture.maskType());
            assertEquals("john.doe@example.com", capture.originalValue());
        }

        @Test
        @DisplayName("應正確遮罩並捕獲多個相同類型的敏感資料")
        void shouldMaskAndCaptureMultipleSameTypeData() {
            MaskResult result = masker.maskWithCapture("IPs: 192.168.1.1 and 10.0.0.1");

            assertNotNull(result);
            assertEquals("IPs: <IP> and <IP>", result.maskedLine());
            assertTrue(result.hasCaptures());
            assertEquals(2, result.captureCount());

            assertEquals("192.168.1.1", result.captures().get(0).originalValue());
            assertEquals("10.0.0.1", result.captures().get(1).originalValue());
        }

        @Test
        @DisplayName("應正確遮罩並捕獲多種不同類型的敏感資料")
        void shouldMaskAndCaptureMultipleDifferentTypeData() {
            MaskResult result = masker.maskWithCapture("User john@example.com from 192.168.1.1");

            assertNotNull(result);
            assertEquals("User <EMAIL> from <IP>", result.maskedLine());
            assertTrue(result.hasCaptures());
            assertEquals(2, result.captureCount());
        }

        @Test
        @DisplayName("當無需遮罩時應回傳原始字串且無捕獲")
        void shouldReturnOriginalWhenNoMaskNeeded() {
            String input = "No sensitive data here";
            MaskResult result = masker.maskWithCapture(input);

            assertNotNull(result);
            assertEquals(input, result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("當規則列表為空時應回傳原始字串且無捕獲")
        void shouldReturnOriginalWhenNoRules() {
            LogMasker emptyMasker = new LogMasker(MaskConfig.empty());
            String input = "192.168.1.1 john@example.com";

            MaskResult result = emptyMasker.maskWithCapture(input);

            assertNotNull(result);
            assertEquals(input, result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("maskWithCapture() 的遮罩結果應與 mask() 一致")
        void maskWithCaptureShouldProduceSameMaskedLineAsMask() {
            String input = "User john@example.com logged in from 192.168.1.100";

            String maskResult = masker.mask(input);
            MaskResult captureResult = masker.maskWithCapture(input);

            assertEquals(maskResult, captureResult.maskedLine());
        }
    }
}
