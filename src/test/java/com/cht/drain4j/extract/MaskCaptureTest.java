package com.cht.drain4j.extract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link MaskCapture} 的單元測試。
 */
@DisplayName("MaskCapture")
class MaskCaptureTest {

    @Nested
    @DisplayName("建構子驗證")
    class ConstructorValidation {

        @Test
        @DisplayName("使用有效參數建立 MaskCapture")
        void shouldCreateWithValidParameters() {
            MaskCapture capture = new MaskCapture("<IP>", "192.168.1.100", 16, 29);

            assertEquals("<IP>", capture.maskType());
            assertEquals("192.168.1.100", capture.originalValue());
            assertEquals(16, capture.startIndex());
            assertEquals(29, capture.endIndex());
        }

        @Test
        @DisplayName("允許空字串作為 originalValue")
        void shouldAllowEmptyOriginalValue() {
            MaskCapture capture = new MaskCapture("<EMPTY>", "", 0, 0);

            assertEquals("<EMPTY>", capture.maskType());
            assertEquals("", capture.originalValue());
            assertEquals(0, capture.startIndex());
            assertEquals(0, capture.endIndex());
        }

        @Test
        @DisplayName("允許相同的 startIndex 和 endIndex")
        void shouldAllowSameStartAndEndIndex() {
            MaskCapture capture = new MaskCapture("<MARKER>", "", 5, 5);

            assertEquals(5, capture.startIndex());
            assertEquals(5, capture.endIndex());
            assertEquals(0, capture.length());
        }

        @Test
        @DisplayName("當 maskType 為 null 時拋出異常")
        void shouldThrowWhenMaskTypeIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskCapture(null, "value", 0, 5)
            );
            assertEquals("maskType must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("當 maskType 為空白時拋出異常")
        void shouldThrowWhenMaskTypeIsBlank() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskCapture("  ", "value", 0, 5)
            );
            assertEquals("maskType must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("當 maskType 為空字串時拋出異常")
        void shouldThrowWhenMaskTypeIsEmpty() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskCapture("", "value", 0, 5)
            );
            assertEquals("maskType must not be null or blank", exception.getMessage());
        }

        @Test
        @DisplayName("當 originalValue 為 null 時拋出異常")
        void shouldThrowWhenOriginalValueIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskCapture("<IP>", null, 0, 5)
            );
            assertEquals("originalValue must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("當 startIndex 為負數時拋出異常")
        void shouldThrowWhenStartIndexIsNegative() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskCapture("<IP>", "192.168.1.1", -1, 5)
            );
            assertEquals("startIndex must not be negative", exception.getMessage());
        }

        @Test
        @DisplayName("當 endIndex 小於 startIndex 時拋出異常")
        void shouldThrowWhenEndIndexLessThanStartIndex() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskCapture("<IP>", "192.168.1.1", 10, 5)
            );
            assertEquals("endIndex must not be less than startIndex", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("length() 方法")
    class LengthMethod {

        @Test
        @DisplayName("應正確計算長度")
        void shouldCalculateLengthCorrectly() {
            MaskCapture capture = new MaskCapture("<IP>", "192.168.1.100", 16, 29);
            assertEquals(13, capture.length());
        }

        @Test
        @DisplayName("空範圍時長度應為 0")
        void shouldReturnZeroForEmptyRange() {
            MaskCapture capture = new MaskCapture("<MARKER>", "", 5, 5);
            assertEquals(0, capture.length());
        }

        @Test
        @DisplayName("單字元時長度應為 1")
        void shouldReturnOneForSingleCharacter() {
            MaskCapture capture = new MaskCapture("<CHAR>", "X", 0, 1);
            assertEquals(1, capture.length());
        }
    }

    @Nested
    @DisplayName("Record 功能")
    class RecordFeatures {

        @Test
        @DisplayName("相同內容的 MaskCapture 應相等")
        void shouldBeEqualWhenContentsAreEqual() {
            MaskCapture capture1 = new MaskCapture("<IP>", "192.168.1.100", 16, 29);
            MaskCapture capture2 = new MaskCapture("<IP>", "192.168.1.100", 16, 29);

            assertEquals(capture1, capture2);
            assertEquals(capture1.hashCode(), capture2.hashCode());
        }

        @Test
        @DisplayName("不同內容的 MaskCapture 不應相等")
        void shouldNotBeEqualWhenContentsAreDifferent() {
            MaskCapture capture1 = new MaskCapture("<IP>", "192.168.1.100", 16, 29);
            MaskCapture capture2 = new MaskCapture("<IP>", "10.0.0.1", 16, 24);

            assertNotEquals(capture1, capture2);
        }

        @Test
        @DisplayName("toString() 應包含所有欄位")
        void toStringShouldContainAllFields() {
            MaskCapture capture = new MaskCapture("<EMAIL>", "test@example.com", 10, 26);
            String str = capture.toString();

            assertTrue(str.contains("<EMAIL>"));
            assertTrue(str.contains("test@example.com"));
            assertTrue(str.contains("10"));
            assertTrue(str.contains("26"));
        }
    }
}
