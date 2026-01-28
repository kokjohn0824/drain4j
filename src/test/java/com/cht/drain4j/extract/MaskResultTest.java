package com.cht.drain4j.extract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("MaskResult 測試")
class MaskResultTest {

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("應正確建立包含遮罩結果的 MaskResult")
        void shouldCreateMaskResultWithCaptures() {
            List<MaskCapture> captures = List.of(
                new MaskCapture("<IP>", "192.168.1.100", 16, 29)
            );
            
            MaskResult result = new MaskResult("User login from <IP>", captures);
            
            assertEquals("User login from <IP>", result.maskedLine());
            assertEquals(1, result.captures().size());
            assertEquals("<IP>", result.captures().get(0).maskType());
        }

        @Test
        @DisplayName("應正確建立空捕獲列表的 MaskResult")
        void shouldCreateMaskResultWithEmptyCaptures() {
            MaskResult result = new MaskResult("No mask needed", List.of());
            
            assertEquals("No mask needed", result.maskedLine());
            assertTrue(result.captures().isEmpty());
        }

        @Test
        @DisplayName("當 maskedLine 為 null 時應拋出 IllegalArgumentException")
        void shouldThrowExceptionWhenMaskedLineIsNull() {
            List<MaskCapture> captures = List.of();
            
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskResult(null, captures)
            );
            
            assertEquals("maskedLine must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("當 captures 為 null 時應拋出 IllegalArgumentException")
        void shouldThrowExceptionWhenCapturesIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new MaskResult("test", null)
            );
            
            assertEquals("captures must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("captures 列表應為不可變")
        void capturesListShouldBeImmutable() {
            List<MaskCapture> mutableList = new ArrayList<>();
            mutableList.add(new MaskCapture("<IP>", "192.168.1.100", 0, 13));
            
            MaskResult result = new MaskResult("masked", mutableList);
            
            // 修改原始列表不應影響 MaskResult 中的列表
            mutableList.add(new MaskCapture("<NUM>", "123", 0, 3));
            assertEquals(1, result.captures().size());
            
            // 嘗試修改返回的列表應拋出異常
            assertThrows(UnsupportedOperationException.class, () -> 
                result.captures().add(new MaskCapture("<NUM>", "456", 0, 3))
            );
        }
    }

    @Nested
    @DisplayName("empty() 工廠方法測試")
    class EmptyFactoryMethodTests {

        @Test
        @DisplayName("應建立包含原始字串且無捕獲的 MaskResult")
        void shouldCreateEmptyMaskResult() {
            MaskResult result = MaskResult.empty("original line");
            
            assertEquals("original line", result.maskedLine());
            assertTrue(result.captures().isEmpty());
            assertFalse(result.hasCaptures());
        }

        @Test
        @DisplayName("當 line 為 null 時應拋出 IllegalArgumentException")
        void shouldThrowExceptionWhenLineIsNull() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> MaskResult.empty(null)
            );
            
            assertEquals("maskedLine must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("應接受空字串")
        void shouldAcceptEmptyString() {
            MaskResult result = MaskResult.empty("");
            
            assertEquals("", result.maskedLine());
            assertTrue(result.captures().isEmpty());
        }
    }

    @Nested
    @DisplayName("hasCaptures() 方法測試")
    class HasCapturesTests {

        @Test
        @DisplayName("當有捕獲結果時應返回 true")
        void shouldReturnTrueWhenHasCaptures() {
            List<MaskCapture> captures = List.of(
                new MaskCapture("<IP>", "192.168.1.100", 0, 13)
            );
            MaskResult result = new MaskResult("masked", captures);
            
            assertTrue(result.hasCaptures());
        }

        @Test
        @DisplayName("當無捕獲結果時應返回 false")
        void shouldReturnFalseWhenNoCaptures() {
            MaskResult result = new MaskResult("no captures", List.of());
            
            assertFalse(result.hasCaptures());
        }
    }

    @Nested
    @DisplayName("captureCount() 方法測試")
    class CaptureCountTests {

        @Test
        @DisplayName("應返回正確的捕獲數量")
        void shouldReturnCorrectCaptureCount() {
            List<MaskCapture> captures = List.of(
                new MaskCapture("<IP>", "192.168.1.100", 0, 13),
                new MaskCapture("<DATE>", "2024-01-15", 14, 24),
                new MaskCapture("<NUM>", "123", 25, 28)
            );
            MaskResult result = new MaskResult("masked line", captures);
            
            assertEquals(3, result.captureCount());
        }

        @Test
        @DisplayName("當無捕獲時應返回 0")
        void shouldReturnZeroWhenNoCaptures() {
            MaskResult result = MaskResult.empty("test");
            
            assertEquals(0, result.captureCount());
        }
    }
}
