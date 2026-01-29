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

import static org.junit.jupiter.api.Assertions.*;

/**
 * CapturingLogMasker 的單元測試。
 */
@DisplayName("CapturingLogMasker 測試")
class CapturingLogMaskerTest {

    private MaskConfig config;
    private CapturingLogMasker masker;

    @BeforeEach
    void setUp() {
        config = MaskConfig.builder()
                .version("1.0")
                .rules(List.of(
                        new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                        new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                        new MaskRule("NUM", "\\d+")
                ))
                .build();
        masker = new CapturingLogMasker(config);
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("當 config 為 null 時應拋出 IllegalArgumentException")
        void shouldThrowExceptionWhenConfigIsNull() {
            assertThrows(IllegalArgumentException.class, () -> new CapturingLogMasker(null));
        }

        @Test
        @DisplayName("應成功建立實例")
        void shouldCreateInstanceSuccessfully() {
            assertNotNull(masker);
            assertEquals(config, masker.getConfig());
        }
    }

    @Nested
    @DisplayName("mask() 方法測試")
    class MaskMethodTests {

        @Test
        @DisplayName("當輸入為 null 時應回傳 null")
        void shouldReturnNullForNullInput() {
            assertNull(masker.mask(null));
        }

        @Test
        @DisplayName("當輸入為空字串時應回傳空字串")
        void shouldReturnEmptyStringForEmptyInput() {
            assertEquals("", masker.mask(""));
        }

        @Test
        @DisplayName("應正確遮罩 IP 位址")
        void shouldMaskIPAddress() {
            String result = masker.mask("Connection from 192.168.1.100");
            assertEquals("Connection from <IP>", result);
        }

        @Test
        @DisplayName("應正確遮罩電子郵件")
        void shouldMaskEmail() {
            String result = masker.mask("User john@example.com logged in");
            assertEquals("User <EMAIL> logged in", result);
        }

        @Test
        @DisplayName("應正確遮罩多個不同類型")
        void shouldMaskMultipleTypes() {
            String result = masker.mask("User john@example.com logged in from 192.168.1.100");
            assertEquals("User <EMAIL> logged in from <IP>", result);
        }

        @Test
        @DisplayName("應正確遮罩同類型多次出現")
        void shouldMaskSameTypeMultipleTimes() {
            String result = masker.mask("Source 192.168.1.1 to 10.0.0.1");
            assertEquals("Source <IP> to <IP>", result);
        }

        @Test
        @DisplayName("當無需遮罩時應回傳原始字串")
        void shouldReturnOriginalWhenNoMaskNeeded() {
            String input = "No sensitive data here";
            assertEquals(input, masker.mask(input));
        }
    }

    @Nested
    @DisplayName("maskWithCapture() 方法測試")
    class MaskWithCaptureMethodTests {

        @Test
        @DisplayName("當輸入為 null 時應回傳空的 MaskResult")
        void shouldReturnEmptyResultForNullInput() {
            MaskResult result = masker.maskWithCapture(null);
            assertNotNull(result);
            assertEquals("", result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("當輸入為空字串時應回傳空的 MaskResult")
        void shouldReturnEmptyResultForEmptyInput() {
            MaskResult result = masker.maskWithCapture("");
            assertNotNull(result);
            assertEquals("", result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("應正確捕獲單一 IP 位址")
        void shouldCaptureSingleIPAddress() {
            String input = "Connection from 192.168.1.100";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("Connection from <IP>", result.maskedLine());
            assertEquals(1, result.captureCount());

            MaskCapture capture = result.captures().get(0);
            assertEquals("<IP>", capture.maskType());
            assertEquals("192.168.1.100", capture.originalValue());
            assertEquals(16, capture.startIndex());
            assertEquals(29, capture.endIndex());
            
            // 驗證位置正確性
            assertEquals("192.168.1.100", input.substring(capture.startIndex(), capture.endIndex()));
        }

        @Test
        @DisplayName("應正確捕獲單一電子郵件")
        void shouldCaptureSingleEmail() {
            String input = "User john@example.com logged in";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("User <EMAIL> logged in", result.maskedLine());
            assertEquals(1, result.captureCount());

            MaskCapture capture = result.captures().get(0);
            assertEquals("<EMAIL>", capture.maskType());
            assertEquals("john@example.com", capture.originalValue());
            assertEquals(5, capture.startIndex());
            assertEquals(21, capture.endIndex());
            
            // 驗證位置正確性
            assertEquals("john@example.com", input.substring(capture.startIndex(), capture.endIndex()));
        }

        @Test
        @DisplayName("應正確處理多個不同類型的遮罩並計算偏移")
        void shouldHandleMultipleTypesWithOffsetCalculation() {
            String input = "User john@example.com logged in from 192.168.1.100";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("User <EMAIL> logged in from <IP>", result.maskedLine());
            assertEquals(2, result.captureCount());

            // 驗證捕獲按原始位置排序
            MaskCapture emailCapture = result.captures().get(0);
            MaskCapture ipCapture = result.captures().get(1);

            // Email 應該在前面
            assertEquals("<EMAIL>", emailCapture.maskType());
            assertEquals("john@example.com", emailCapture.originalValue());
            assertEquals(5, emailCapture.startIndex());
            assertEquals(21, emailCapture.endIndex());

            // IP 應該在後面，位置對應原始字串
            assertEquals("<IP>", ipCapture.maskType());
            assertEquals("192.168.1.100", ipCapture.originalValue());
            assertEquals(37, ipCapture.startIndex());
            assertEquals(50, ipCapture.endIndex());

            // 驗證位置正確性
            assertEquals("john@example.com", input.substring(emailCapture.startIndex(), emailCapture.endIndex()));
            assertEquals("192.168.1.100", input.substring(ipCapture.startIndex(), ipCapture.endIndex()));
        }

        @Test
        @DisplayName("應正確處理同一類型多次出現")
        void shouldHandleSameTypeMultipleTimes() {
            String input = "Source 192.168.1.1 to 10.0.0.1";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("Source <IP> to <IP>", result.maskedLine());
            assertEquals(2, result.captureCount());

            MaskCapture first = result.captures().get(0);
            MaskCapture second = result.captures().get(1);

            assertEquals("<IP>", first.maskType());
            assertEquals("192.168.1.1", first.originalValue());
            assertEquals(7, first.startIndex());
            assertEquals(18, first.endIndex());

            assertEquals("<IP>", second.maskType());
            assertEquals("10.0.0.1", second.originalValue());
            assertEquals(22, second.startIndex());
            assertEquals(30, second.endIndex());

            // 驗證位置正確性
            assertEquals("192.168.1.1", input.substring(first.startIndex(), first.endIndex()));
            assertEquals("10.0.0.1", input.substring(second.startIndex(), second.endIndex()));
        }

        @Test
        @DisplayName("應正確處理規則順序和重疊匹配")
        void shouldHandleRuleOrderAndOverlapping() {
            // IP 規則會先匹配，所以 IP 中的數字不會被 NUM 規則再次匹配
            String input = "Port 8080 on 192.168.1.1";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("Port <NUM> on <IP>", result.maskedLine());

            // 應該有 2 個捕獲：一個 NUM (8080) 和一個 IP
            assertEquals(2, result.captureCount());

            // 按位置排序後，8080 在前
            MaskCapture numCapture = result.captures().get(0);
            MaskCapture ipCapture = result.captures().get(1);

            assertEquals("<NUM>", numCapture.maskType());
            assertEquals("8080", numCapture.originalValue());

            assertEquals("<IP>", ipCapture.maskType());
            assertEquals("192.168.1.1", ipCapture.originalValue());
        }

        @Test
        @DisplayName("當無需遮罩時應回傳空捕獲列表")
        void shouldReturnEmptyCapturesWhenNoMaskNeeded() {
            String input = "No sensitive data here";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals(input, result.maskedLine());
            assertFalse(result.hasCaptures());
            assertEquals(0, result.captureCount());
        }

        @Test
        @DisplayName("捕獲結果應按原始位置排序")
        void capturesShouldBeSortedByOriginalPosition() {
            String input = "Email: john@test.com, IP: 10.0.0.1, Number: 12345";
            MaskResult result = masker.maskWithCapture(input);

            List<MaskCapture> captures = result.captures();
            assertEquals(3, captures.size());

            // 驗證按位置排序
            for (int i = 0; i < captures.size() - 1; i++) {
                assertTrue(captures.get(i).startIndex() < captures.get(i + 1).startIndex(),
                        "Captures should be sorted by startIndex");
            }
        }
    }

    @Nested
    @DisplayName("getVersion() 方法測試")
    class GetVersionMethodTests {

        @Test
        @DisplayName("應回傳正確的版本")
        void shouldReturnCorrectVersion() {
            assertEquals("1.0", masker.getVersion());
        }
    }

    @Nested
    @DisplayName("getConfig() 方法測試")
    class GetConfigMethodTests {

        @Test
        @DisplayName("應回傳設定")
        void shouldReturnConfig() {
            assertEquals(config, masker.getConfig());
        }
    }

    @Nested
    @DisplayName("邊界情況測試")
    class EdgeCaseTests {

        @Test
        @DisplayName("使用空規則列表時應回傳原始字串")
        void shouldReturnOriginalWithEmptyRules() {
            MaskConfig emptyConfig = MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of())
                    .build();
            CapturingLogMasker emptyMasker = new CapturingLogMasker(emptyConfig);

            String input = "Test 192.168.1.1 data";
            assertEquals(input, emptyMasker.mask(input));

            MaskResult result = emptyMasker.maskWithCapture(input);
            assertEquals(input, result.maskedLine());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("應正確處理字串開頭的匹配")
        void shouldHandleMatchAtStart() {
            String input = "192.168.1.1 is the server";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("<IP> is the server", result.maskedLine());
            assertEquals(1, result.captureCount());

            MaskCapture capture = result.captures().get(0);
            assertEquals(0, capture.startIndex());
            assertEquals("192.168.1.1", input.substring(capture.startIndex(), capture.endIndex()));
        }

        @Test
        @DisplayName("應正確處理字串結尾的匹配")
        void shouldHandleMatchAtEnd() {
            String input = "Server is 192.168.1.1";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("Server is <IP>", result.maskedLine());
            assertEquals(1, result.captureCount());

            MaskCapture capture = result.captures().get(0);
            assertEquals(input.length(), capture.endIndex());
            assertEquals("192.168.1.1", input.substring(capture.startIndex(), capture.endIndex()));
        }

        @Test
        @DisplayName("應正確處理連續匹配")
        void shouldHandleConsecutiveMatches() {
            String input = "IPs: 192.168.1.1 10.0.0.1";
            MaskResult result = masker.maskWithCapture(input);

            assertEquals("IPs: <IP> <IP>", result.maskedLine());
            assertEquals(2, result.captureCount());
        }

        @Test
        @DisplayName("應正確處理自訂前後綴")
        void shouldHandleCustomPrefixSuffix() {
            MaskConfig customConfig = MaskConfig.builder()
                    .version("1.0")
                    .prefix("{{")
                    .suffix("}}")
                    .rules(List.of(new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")))
                    .build();
            CapturingLogMasker customMasker = new CapturingLogMasker(customConfig);

            String input = "IP: 192.168.1.1";
            MaskResult result = customMasker.maskWithCapture(input);

            assertEquals("IP: {{IP}}", result.maskedLine());
            assertEquals("{{IP}}", result.captures().get(0).maskType());
        }

        @Test
        @DisplayName("應正確處理複雜的多規則偏移計算")
        void shouldHandleComplexOffsetCalculation() {
            // 這個測試驗證當替換長度與原始長度不同時的偏移計算
            String input = "a@b.co 1.1.1.1 x@y.zz 2.2.2.2";
            MaskResult result = masker.maskWithCapture(input);

            // 所有捕獲的位置都應該對應原始字串
            for (MaskCapture capture : result.captures()) {
                String extracted = input.substring(capture.startIndex(), capture.endIndex());
                assertEquals(capture.originalValue(), extracted,
                        "Capture position should match original string");
            }
        }
    }

    @Nested
    @DisplayName("執行緒安全測試")
    class ThreadSafetyTests {

        @Test
        @DisplayName("應能在多執行緒環境中正確運作")
        void shouldWorkInMultiThreadedEnvironment() throws InterruptedException {
            final int threadCount = 10;
            final int iterationsPerThread = 100;
            Thread[] threads = new Thread[threadCount];
            boolean[] errors = new boolean[1];

            for (int i = 0; i < threadCount; i++) {
                threads[i] = new Thread(() -> {
                    for (int j = 0; j < iterationsPerThread; j++) {
                        try {
                            String input = "User test" + j + "@example.com from 192.168.1." + j;
                            MaskResult result = masker.maskWithCapture(input);
                            
                            // 基本驗證
                            assertNotNull(result);
                            assertTrue(result.hasCaptures());
                        } catch (Exception e) {
                            errors[0] = true;
                        }
                    }
                });
            }

            for (Thread thread : threads) {
                thread.start();
            }

            for (Thread thread : threads) {
                thread.join();
            }

            assertFalse(errors[0], "Should not have any errors in multi-threaded execution");
        }

        @Test
        @DisplayName("ThreadLocal StringBuilder 應能在多執行緒環境中重用")
        void threadLocalStringBuilderShouldBeReusedInMultiThreadedEnvironment() throws InterruptedException {
            final int threadCount = 5;
            final int iterationsPerThread = 1000;
            Thread[] threads = new Thread[threadCount];
            boolean[] errors = new boolean[1];

            for (int i = 0; i < threadCount; i++) {
                threads[i] = new Thread(() -> {
                    for (int j = 0; j < iterationsPerThread; j++) {
                        try {
                            // 使用不同長度的輸入來測試 StringBuilder 重用
                            String input = "User test" + j + "@example.com from 192.168.1." + (j % 256)
                                    + " with port " + (8000 + j);
                            MaskResult result = masker.maskWithCapture(input);
                            
                            // 驗證結果正確性
                            assertNotNull(result);
                            assertTrue(result.hasCaptures());
                            assertTrue(result.captureCount() >= 2, "Should have at least 2 captures");
                        } catch (Exception e) {
                            errors[0] = true;
                        }
                    }
                });
            }

            for (Thread thread : threads) {
                thread.start();
            }

            for (Thread thread : threads) {
                thread.join();
            }

            assertFalse(errors[0], "StringBuilder reuse should work correctly in multi-threaded environment");
        }
    }

    @Nested
    @DisplayName("效能測試")
    class PerformanceTests {

        @Test
        @DisplayName("大量遮罩操作應能高效執行")
        void shouldPerformEfficientlyWithManyMaskOperations() {
            final int iterations = 10000;
            String input = "User john@example.com logged in from 192.168.1.100 with session 123456";

            // 預熱
            for (int i = 0; i < 100; i++) {
                masker.maskWithCapture(input);
            }

            long startTime = System.nanoTime();
            for (int i = 0; i < iterations; i++) {
                MaskResult result = masker.maskWithCapture(input);
                assertNotNull(result);
            }
            long endTime = System.nanoTime();

            double totalTimeMs = (endTime - startTime) / 1_000_000.0;
            double avgTimeUs = (endTime - startTime) / (iterations * 1000.0);

            // 效能驗證：平均每次操作應在合理時間內完成（< 100 微秒）
            assertTrue(avgTimeUs < 100, 
                    String.format("Average operation time %.2f µs should be less than 100 µs", avgTimeUs));

            System.out.printf("效能測試結果: %d 次操作總共耗時 %.2f ms，平均每次 %.2f µs%n", 
                    iterations, totalTimeMs, avgTimeUs);
        }

        @Test
        @DisplayName("StringBuilder 重用應減少記憶體分配壓力")
        void stringBuilderReuseShouldReduceMemoryPressure() {
            final int iterations = 5000;
            String[] inputs = {
                "Short log: 192.168.1.1",
                "Medium log message with email john@example.com and IP 10.0.0.1",
                "Longer log message containing multiple sensitive data: email admin@test.org, " +
                    "IP address 172.16.0.100, and some numbers 12345 for testing purposes"
            };

            // 預熱
            for (int i = 0; i < 50; i++) {
                for (String input : inputs) {
                    masker.maskWithCapture(input);
                }
            }

            // 進行大量操作
            long startTime = System.nanoTime();
            for (int i = 0; i < iterations; i++) {
                for (String input : inputs) {
                    MaskResult result = masker.maskWithCapture(input);
                    assertNotNull(result);
                    assertTrue(result.hasCaptures());
                }
            }
            long endTime = System.nanoTime();

            double totalTimeMs = (endTime - startTime) / 1_000_000.0;
            int totalOperations = iterations * inputs.length;
            double avgTimeUs = (endTime - startTime) / (totalOperations * 1000.0);

            System.out.printf("StringBuilder 重用測試: %d 次操作總共耗時 %.2f ms，平均每次 %.2f µs%n", 
                    totalOperations, totalTimeMs, avgTimeUs);

            // 確保效能在可接受範圍內
            assertTrue(avgTimeUs < 150, 
                    String.format("Average operation time %.2f µs should be less than 150 µs", avgTimeUs));
        }
    }
}
