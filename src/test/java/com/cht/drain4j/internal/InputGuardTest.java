package com.cht.drain4j.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * InputGuard 單元測試。
 */
@DisplayName("InputGuard 測試")
class InputGuardTest {

    private InputGuard guard;

    @BeforeEach
    void setUp() {
        guard = new InputGuard();
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("預設建構子應使用預設值")
        void defaultConstructor_shouldUseDefaultValues() {
            InputGuard defaultGuard = new InputGuard();
            
            assertEquals(InputGuard.DEFAULT_MAX_LINE_LENGTH, defaultGuard.getMaxLineLength());
            assertEquals(InputGuard.DEFAULT_MAX_TOKEN_COUNT, defaultGuard.getMaxTokenCount());
        }

        @Test
        @DisplayName("預設最大行長度應為 1MB")
        void defaultMaxLineLength_shouldBe1MB() {
            assertEquals(1024 * 1024, InputGuard.DEFAULT_MAX_LINE_LENGTH);
        }

        @Test
        @DisplayName("預設最大 token 數量應為 10000")
        void defaultMaxTokenCount_shouldBe10000() {
            assertEquals(10000, InputGuard.DEFAULT_MAX_TOKEN_COUNT);
        }

        @Test
        @DisplayName("自訂建構子應使用指定值")
        void customConstructor_shouldUseSpecifiedValues() {
            InputGuard customGuard = new InputGuard(500, 100);
            
            assertEquals(500, customGuard.getMaxLineLength());
            assertEquals(100, customGuard.getMaxTokenCount());
        }

        @Test
        @DisplayName("maxLineLength 為 0 應拋出 IllegalArgumentException")
        void constructor_withZeroMaxLineLength_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new InputGuard(0, 100)
            );
            assertTrue(exception.getMessage().contains("maxLineLength"));
        }

        @Test
        @DisplayName("maxLineLength 為負數應拋出 IllegalArgumentException")
        void constructor_withNegativeMaxLineLength_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new InputGuard(-1, 100)
            );
            assertTrue(exception.getMessage().contains("maxLineLength"));
        }

        @Test
        @DisplayName("maxTokenCount 為 0 應拋出 IllegalArgumentException")
        void constructor_withZeroMaxTokenCount_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new InputGuard(100, 0)
            );
            assertTrue(exception.getMessage().contains("maxTokenCount"));
        }

        @Test
        @DisplayName("maxTokenCount 為負數應拋出 IllegalArgumentException")
        void constructor_withNegativeMaxTokenCount_shouldThrowException() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new InputGuard(100, -1)
            );
            assertTrue(exception.getMessage().contains("maxTokenCount"));
        }
    }

    @Nested
    @DisplayName("sanitize() 方法測試")
    class SanitizeTests {

        @Test
        @DisplayName("null 輸入應回傳空字串")
        void sanitize_withNull_shouldReturnEmptyString() {
            String result = guard.sanitize(null);
            assertEquals("", result);
        }

        @Test
        @DisplayName("空字串應回傳空字串")
        void sanitize_withEmptyString_shouldReturnEmptyString() {
            String result = guard.sanitize("");
            assertEquals("", result);
        }

        @Test
        @DisplayName("正常字串應原樣回傳")
        void sanitize_withNormalString_shouldReturnSameString() {
            String input = "This is a normal log message";
            String result = guard.sanitize(input);
            assertEquals(input, result);
        }

        @Test
        @DisplayName("應移除單一 null byte")
        void sanitize_withSingleNullByte_shouldRemoveIt() {
            String input = "Hello\0World";
            String result = guard.sanitize(input);
            assertEquals("HelloWorld", result);
        }

        @Test
        @DisplayName("應移除多個 null bytes")
        void sanitize_withMultipleNullBytes_shouldRemoveAll() {
            String input = "\0Hello\0World\0";
            String result = guard.sanitize(input);
            assertEquals("HelloWorld", result);
        }

        @Test
        @DisplayName("應移除連續的 null bytes")
        void sanitize_withConsecutiveNullBytes_shouldRemoveAll() {
            String input = "Hello\0\0\0World";
            String result = guard.sanitize(input);
            assertEquals("HelloWorld", result);
        }

        @Test
        @DisplayName("只有 null bytes 的字串應回傳空字串")
        void sanitize_withOnlyNullBytes_shouldReturnEmptyString() {
            String input = "\0\0\0";
            String result = guard.sanitize(input);
            assertEquals("", result);
        }

        @Test
        @DisplayName("應截斷過長的行")
        void sanitize_withOverlyLongLine_shouldTruncate() {
            InputGuard smallGuard = new InputGuard(10, 100);
            String input = "This is a very long line";
            String result = smallGuard.sanitize(input);
            
            assertEquals(10, result.length());
            assertEquals("This is a ", result);
        }

        @Test
        @DisplayName("剛好達到長度限制的行不應被截斷")
        void sanitize_withExactLengthLine_shouldNotTruncate() {
            InputGuard smallGuard = new InputGuard(10, 100);
            String input = "1234567890";
            String result = smallGuard.sanitize(input);
            
            assertEquals(10, result.length());
            assertEquals(input, result);
        }

        @Test
        @DisplayName("應先移除 null bytes 再截斷")
        void sanitize_shouldRemoveNullBytesThenTruncate() {
            InputGuard smallGuard = new InputGuard(10, 100);
            String input = "12\u00003456\u000078901234";
            String result = smallGuard.sanitize(input);
            
            // 移除 null bytes 後為 "1234567890123"，然後截斷到 10 個字元
            assertEquals(10, result.length());
            assertEquals("1234567890", result);
        }

        @Test
        @DisplayName("應保留其他特殊字元")
        void sanitize_shouldPreserveOtherSpecialCharacters() {
            String input = "Line with\ttab and\nnewline";
            String result = guard.sanitize(input);
            assertEquals(input, result);
        }

        @Test
        @DisplayName("應保留 Unicode 字元")
        void sanitize_shouldPreserveUnicodeCharacters() {
            String input = "日誌訊息 with émoji 🚀";
            String result = guard.sanitize(input);
            assertEquals(input, result);
        }
    }

    @Nested
    @DisplayName("isTokenCountValid() 方法測試")
    class IsTokenCountValidTests {

        @Test
        @DisplayName("null 列表應視為有效")
        void isTokenCountValid_withNullList_shouldReturnTrue() {
            assertTrue(guard.isTokenCountValid((List<String>) null));
        }

        @Test
        @DisplayName("空列表應視為有效")
        void isTokenCountValid_withEmptyList_shouldReturnTrue() {
            assertTrue(guard.isTokenCountValid(Collections.emptyList()));
        }

        @Test
        @DisplayName("token 數量在限制內應視為有效")
        void isTokenCountValid_withValidCount_shouldReturnTrue() {
            List<String> tokens = List.of("token1", "token2", "token3");
            assertTrue(guard.isTokenCountValid(tokens));
        }

        @Test
        @DisplayName("token 數量剛好等於限制應視為有效")
        void isTokenCountValid_withExactLimit_shouldReturnTrue() {
            InputGuard smallGuard = new InputGuard(100, 3);
            List<String> tokens = List.of("token1", "token2", "token3");
            assertTrue(smallGuard.isTokenCountValid(tokens));
        }

        @Test
        @DisplayName("token 數量超過限制應視為無效")
        void isTokenCountValid_withExceedingCount_shouldReturnFalse() {
            InputGuard smallGuard = new InputGuard(100, 2);
            List<String> tokens = List.of("token1", "token2", "token3");
            assertFalse(smallGuard.isTokenCountValid(tokens));
        }

        @Test
        @DisplayName("使用 int 參數：0 應視為有效")
        void isTokenCountValid_withZeroInt_shouldReturnTrue() {
            assertTrue(guard.isTokenCountValid(0));
        }

        @Test
        @DisplayName("使用 int 參數：正數在限制內應視為有效")
        void isTokenCountValid_withValidInt_shouldReturnTrue() {
            assertTrue(guard.isTokenCountValid(100));
        }

        @Test
        @DisplayName("使用 int 參數：剛好等於限制應視為有效")
        void isTokenCountValid_withExactLimitInt_shouldReturnTrue() {
            InputGuard smallGuard = new InputGuard(100, 50);
            assertTrue(smallGuard.isTokenCountValid(50));
        }

        @Test
        @DisplayName("使用 int 參數：超過限制應視為無效")
        void isTokenCountValid_withExceedingInt_shouldReturnFalse() {
            InputGuard smallGuard = new InputGuard(100, 50);
            assertFalse(smallGuard.isTokenCountValid(51));
        }

        @Test
        @DisplayName("使用 int 參數：負數應視為無效")
        void isTokenCountValid_withNegativeInt_shouldReturnFalse() {
            assertFalse(guard.isTokenCountValid(-1));
        }
    }

    @Nested
    @DisplayName("isLineLengthValid() 方法測試")
    class IsLineLengthValidTests {

        @Test
        @DisplayName("null 輸入應視為有效")
        void isLineLengthValid_withNull_shouldReturnTrue() {
            assertTrue(guard.isLineLengthValid(null));
        }

        @Test
        @DisplayName("空字串應視為有效")
        void isLineLengthValid_withEmptyString_shouldReturnTrue() {
            assertTrue(guard.isLineLengthValid(""));
        }

        @Test
        @DisplayName("長度在限制內應視為有效")
        void isLineLengthValid_withValidLength_shouldReturnTrue() {
            assertTrue(guard.isLineLengthValid("short string"));
        }

        @Test
        @DisplayName("長度剛好等於限制應視為有效")
        void isLineLengthValid_withExactLength_shouldReturnTrue() {
            InputGuard smallGuard = new InputGuard(5, 100);
            assertTrue(smallGuard.isLineLengthValid("12345"));
        }

        @Test
        @DisplayName("長度超過限制應視為無效")
        void isLineLengthValid_withExceedingLength_shouldReturnFalse() {
            InputGuard smallGuard = new InputGuard(5, 100);
            assertFalse(smallGuard.isLineLengthValid("123456"));
        }
    }

    @Nested
    @DisplayName("toString() 方法測試")
    class ToStringTests {

        @Test
        @DisplayName("toString 應包含配置資訊")
        void toString_shouldContainConfigInfo() {
            InputGuard customGuard = new InputGuard(500, 100);
            String result = customGuard.toString();
            
            assertTrue(result.contains("InputGuard"));
            assertTrue(result.contains("500"));
            assertTrue(result.contains("100"));
        }
    }

    @Nested
    @DisplayName("整合情境測試")
    class IntegrationScenarioTests {

        @Test
        @DisplayName("大型日誌行處理")
        void scenario_largeLongLine() {
            // 建立一個超過預設限制的大字串
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < InputGuard.DEFAULT_MAX_LINE_LENGTH + 1000; i++) {
                sb.append('a');
            }
            String largeInput = sb.toString();
            
            String result = guard.sanitize(largeInput);
            
            assertEquals(InputGuard.DEFAULT_MAX_LINE_LENGTH, result.length());
        }

        @Test
        @DisplayName("混合惡意輸入處理")
        void scenario_mixedMaliciousInput() {
            InputGuard smallGuard = new InputGuard(20, 10);
            
            // 包含 null bytes 和過長的字串
            String input = "Hello\0World\0This is a very long malicious string";
            String result = smallGuard.sanitize(input);
            
            // 應該移除 null bytes 並截斷
            assertFalse(result.contains("\0"));
            assertEquals(20, result.length());
            assertEquals("HelloWorldThis is a ", result);
        }

        @Test
        @DisplayName("大量 token 驗證")
        void scenario_largeTokenList() {
            InputGuard smallGuard = new InputGuard(1000, 100);
            
            List<String> tokens = new ArrayList<>();
            for (int i = 0; i < 101; i++) {
                tokens.add("token" + i);
            }
            
            assertFalse(smallGuard.isTokenCountValid(tokens));
            
            // 移除一個後應該有效
            tokens.remove(tokens.size() - 1);
            assertTrue(smallGuard.isTokenCountValid(tokens));
        }
    }
}
