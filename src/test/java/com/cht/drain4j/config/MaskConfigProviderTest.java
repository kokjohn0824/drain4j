package com.cht.drain4j.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MaskConfigProvider 介面單元測試
 */
class MaskConfigProviderTest {

    @Nested
    @DisplayName("介面方法測試")
    class InterfaceMethodTests {

        @Test
        @DisplayName("實作類別應該能正確實作 load() 方法")
        void shouldImplementLoadMethod() {
            MaskConfigProvider provider = new TestMaskConfigProvider();
            
            MaskConfig config = provider.load();
            
            assertNotNull(config);
            assertEquals("1.0", config.version());
        }

        @Test
        @DisplayName("實作類別應該能正確實作 version() 方法")
        void shouldImplementVersionMethod() {
            MaskConfigProvider provider = new TestMaskConfigProvider();
            
            long version = provider.version();
            
            assertEquals(12345L, version);
        }

        @Test
        @DisplayName("checkForUpdate() 預設應該回傳 false")
        void checkForUpdateShouldReturnFalseByDefault() {
            MaskConfigProvider provider = new TestMaskConfigProvider();
            
            boolean hasUpdate = provider.checkForUpdate();
            
            assertFalse(hasUpdate);
        }

        @Test
        @DisplayName("實作類別可以覆寫 checkForUpdate() 回傳 true")
        void shouldBeAbleToOverrideCheckForUpdate() {
            MaskConfigProvider provider = new UpdatableMaskConfigProvider();
            
            boolean hasUpdate = provider.checkForUpdate();
            
            assertTrue(hasUpdate);
        }
    }

    @Nested
    @DisplayName("ConfigLoadException 測試")
    class ConfigLoadExceptionTests {

        @Test
        @DisplayName("ConfigLoadException 應該是 RuntimeException")
        void shouldBeRuntimeException() {
            MaskConfigProvider.ConfigLoadException exception = 
                new MaskConfigProvider.ConfigLoadException("test error");
            
            assertInstanceOf(RuntimeException.class, exception);
        }

        @Test
        @DisplayName("應該能建立只有訊息的例外")
        void shouldCreateExceptionWithMessage() {
            String message = "Failed to load config";
            
            MaskConfigProvider.ConfigLoadException exception = 
                new MaskConfigProvider.ConfigLoadException(message);
            
            assertEquals(message, exception.getMessage());
            assertNull(exception.getCause());
        }

        @Test
        @DisplayName("應該能建立包含原因的例外")
        void shouldCreateExceptionWithCause() {
            String message = "Failed to load config";
            Throwable cause = new RuntimeException("Root cause");
            
            MaskConfigProvider.ConfigLoadException exception = 
                new MaskConfigProvider.ConfigLoadException(message, cause);
            
            assertEquals(message, exception.getMessage());
            assertEquals(cause, exception.getCause());
        }

        @Test
        @DisplayName("load() 方法應該能拋出 ConfigLoadException")
        void loadShouldThrowConfigLoadException() {
            MaskConfigProvider provider = new FailingMaskConfigProvider();
            
            MaskConfigProvider.ConfigLoadException exception = assertThrows(
                MaskConfigProvider.ConfigLoadException.class,
                provider::load
            );
            
            assertEquals("Config file not found", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("多實作測試")
    class MultipleImplementationTests {

        @Test
        @DisplayName("不同實作應該能回傳不同的設定")
        void differentProvidersShouldReturnDifferentConfigs() {
            MaskConfigProvider provider1 = new TestMaskConfigProvider();
            MaskConfigProvider provider2 = new AnotherMaskConfigProvider();
            
            MaskConfig config1 = provider1.load();
            MaskConfig config2 = provider2.load();
            
            assertEquals("1.0", config1.version());
            assertEquals("2.0", config2.version());
        }

        @Test
        @DisplayName("不同實作應該能回傳不同的版本號")
        void differentProvidersShouldReturnDifferentVersions() {
            MaskConfigProvider provider1 = new TestMaskConfigProvider();
            MaskConfigProvider provider2 = new AnotherMaskConfigProvider();
            
            long version1 = provider1.version();
            long version2 = provider2.version();
            
            assertEquals(12345L, version1);
            assertEquals(67890L, version2);
        }
    }

    // ========== 測試用的實作類別 ==========

    /**
     * 基本的測試實作
     */
    private static class TestMaskConfigProvider implements MaskConfigProvider {
        @Override
        public MaskConfig load() {
            return MaskConfig.builder()
                .version("1.0")
                .rules(List.of(new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+")))
                .build();
        }

        @Override
        public long version() {
            return 12345L;
        }
    }

    /**
     * 支援更新檢查的實作
     */
    private static class UpdatableMaskConfigProvider implements MaskConfigProvider {
        @Override
        public MaskConfig load() {
            return MaskConfig.empty();
        }

        @Override
        public long version() {
            return 1L;
        }

        @Override
        public boolean checkForUpdate() {
            return true;
        }
    }

    /**
     * 會拋出例外的實作
     */
    private static class FailingMaskConfigProvider implements MaskConfigProvider {
        @Override
        public MaskConfig load() {
            throw new ConfigLoadException("Config file not found");
        }

        @Override
        public long version() {
            return 0L;
        }
    }

    /**
     * 另一個測試實作
     */
    private static class AnotherMaskConfigProvider implements MaskConfigProvider {
        @Override
        public MaskConfig load() {
            return MaskConfig.builder()
                .version("2.0")
                .prefix("[")
                .suffix("]")
                .rules(List.of())
                .build();
        }

        @Override
        public long version() {
            return 67890L;
        }
    }
}
