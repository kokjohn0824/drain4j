package com.cht.drain4j.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tokenizer 的單元測試。
 */
@DisplayName("Tokenizer 分詞器測試")
class TokenizerTest {

    private Tokenizer tokenizer;

    @BeforeEach
    void setUp() {
        tokenizer = new Tokenizer();
    }

    @Nested
    @DisplayName("tokenize() 方法")
    class TokenizeMethod {

        @Test
        @DisplayName("應正確分割一般日誌訊息")
        void shouldTokenizeNormalLogMessage() {
            String logMessage = "INFO User logged in successfully";
            List<String> tokens = tokenizer.tokenize(logMessage);

            assertEquals(5, tokens.size());
            assertEquals("INFO", tokens.get(0));
            assertEquals("User", tokens.get(1));
            assertEquals("logged", tokens.get(2));
            assertEquals("in", tokens.get(3));
            assertEquals("successfully", tokens.get(4));
        }

        @Test
        @DisplayName("當輸入為 null 時應回傳空列表")
        void shouldReturnEmptyListForNullInput() {
            List<String> tokens = tokenizer.tokenize(null);

            assertNotNull(tokens);
            assertTrue(tokens.isEmpty());
        }

        @Test
        @DisplayName("當輸入為空字串時應回傳空列表")
        void shouldReturnEmptyListForEmptyString() {
            List<String> tokens = tokenizer.tokenize("");

            assertNotNull(tokens);
            assertTrue(tokens.isEmpty());
        }

        @Test
        @DisplayName("當輸入僅含空白字元時應回傳空列表")
        void shouldReturnEmptyListForWhitespaceOnlyString() {
            List<String> tokens = tokenizer.tokenize("   \t\n  ");

            assertNotNull(tokens);
            assertTrue(tokens.isEmpty());
        }

        @Test
        @DisplayName("應正確處理多個連續空白字元")
        void shouldHandleMultipleConsecutiveWhitespaces() {
            String logMessage = "ERROR   Connection    failed";
            List<String> tokens = tokenizer.tokenize(logMessage);

            assertEquals(3, tokens.size());
            assertEquals("ERROR", tokens.get(0));
            assertEquals("Connection", tokens.get(1));
            assertEquals("failed", tokens.get(2));
        }

        @Test
        @DisplayName("應正確處理前導和尾隨空白")
        void shouldTrimLeadingAndTrailingWhitespace() {
            String logMessage = "  WARN Memory usage high  ";
            List<String> tokens = tokenizer.tokenize(logMessage);

            assertEquals(4, tokens.size());
            assertEquals("WARN", tokens.get(0));
            assertEquals("Memory", tokens.get(1));
            assertEquals("usage", tokens.get(2));
            assertEquals("high", tokens.get(3));
        }

        @Test
        @DisplayName("應正確處理各種空白字元（tab、換行等）")
        void shouldHandleVariousWhitespaceCharacters() {
            String logMessage = "DEBUG\tRequest\nprocessed";
            List<String> tokens = tokenizer.tokenize(logMessage);

            assertEquals(3, tokens.size());
            assertEquals("DEBUG", tokens.get(0));
            assertEquals("Request", tokens.get(1));
            assertEquals("processed", tokens.get(2));
        }

        @Test
        @DisplayName("當輸入只有單一 token 時應正確處理")
        void shouldHandleSingleToken() {
            String logMessage = "ERROR";
            List<String> tokens = tokenizer.tokenize(logMessage);

            assertEquals(1, tokens.size());
            assertEquals("ERROR", tokens.get(0));
        }

        @Test
        @DisplayName("回傳的列表應為不可變")
        void shouldReturnUnmodifiableList() {
            String logMessage = "INFO Test message";
            List<String> tokens = tokenizer.tokenize(logMessage);

            assertThrows(UnsupportedOperationException.class, () -> {
                tokens.add("new token");
            });
        }

        @Test
        @DisplayName("應正確處理含有特殊字元的日誌")
        void shouldHandleSpecialCharacters() {
            String logMessage = "INFO user@example.com connected from 192.168.1.1";
            List<String> tokens = tokenizer.tokenize(logMessage);

            assertEquals(5, tokens.size());
            assertEquals("INFO", tokens.get(0));
            assertEquals("user@example.com", tokens.get(1));
            assertEquals("connected", tokens.get(2));
            assertEquals("from", tokens.get(3));
            assertEquals("192.168.1.1", tokens.get(4));
        }
    }

    @Nested
    @DisplayName("countTokens() 方法")
    class CountTokensMethod {

        @Test
        @DisplayName("應正確計算 token 數量")
        void shouldCountTokensCorrectly() {
            assertEquals(4, tokenizer.countTokens("INFO User logged in"));
            assertEquals(1, tokenizer.countTokens("ERROR"));
            assertEquals(0, tokenizer.countTokens(""));
            assertEquals(0, tokenizer.countTokens(null));
            assertEquals(0, tokenizer.countTokens("   "));
        }
    }

    @Nested
    @DisplayName("getInstance() 方法")
    class GetInstanceMethod {

        @Test
        @DisplayName("應回傳相同的實例")
        void shouldReturnSameInstance() {
            Tokenizer instance1 = Tokenizer.getInstance();
            Tokenizer instance2 = Tokenizer.getInstance();

            assertSame(instance1, instance2);
        }

        @Test
        @DisplayName("共用實例應正常運作")
        void sharedInstanceShouldWork() {
            Tokenizer sharedInstance = Tokenizer.getInstance();
            List<String> tokens = sharedInstance.tokenize("INFO Test");

            assertEquals(2, tokens.size());
        }
    }
}
