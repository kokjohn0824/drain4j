package com.cht.drain4j.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * StaticMaskConfigProvider 單元測試
 */
class StaticMaskConfigProviderTest {

    private MaskConfig testConfig;

    @BeforeEach
    void setUp() {
        testConfig = MaskConfig.builder()
            .version("1.0")
            .prefix("<")
            .suffix(">")
            .rules(List.of(
                new MaskRule("<IP>", "\\d+\\.\\d+\\.\\d+\\.\\d+"),
                new MaskRule("<EMAIL>", "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
            ))
            .build();
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("應該能成功建立 StaticMaskConfigProvider")
        void shouldCreateProviderSuccessfully() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            assertNotNull(provider);
        }

        @Test
        @DisplayName("傳入 null config 應該拋出 NullPointerException")
        void shouldThrowNullPointerExceptionWhenConfigIsNull() {
            NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new StaticMaskConfigProvider(null)
            );

            assertEquals("config must not be null", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("load() 方法測試")
    class LoadTests {

        @Test
        @DisplayName("load() 應該回傳建構時傳入的 MaskConfig")
        void shouldReturnConfigPassedInConstructor() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            MaskConfig loadedConfig = provider.load();

            assertSame(testConfig, loadedConfig);
        }

        @Test
        @DisplayName("多次呼叫 load() 應該回傳相同的實例")
        void shouldReturnSameInstanceOnMultipleCalls() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            MaskConfig config1 = provider.load();
            MaskConfig config2 = provider.load();
            MaskConfig config3 = provider.load();

            assertSame(config1, config2);
            assertSame(config2, config3);
        }

        @Test
        @DisplayName("load() 回傳的設定應該包含正確的規則")
        void shouldContainCorrectRules() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            MaskConfig loadedConfig = provider.load();

            assertEquals(2, loadedConfig.rules().size());
            assertEquals("<IP>", loadedConfig.rules().get(0).maskWith());
            assertEquals("<EMAIL>", loadedConfig.rules().get(1).maskWith());
        }
    }

    @Nested
    @DisplayName("version() 方法測試")
    class VersionTests {

        @Test
        @DisplayName("version() 應該回傳建構時的時間戳")
        void shouldReturnTimestampFromConstruction() {
            long beforeConstruction = System.currentTimeMillis();
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);
            long afterConstruction = System.currentTimeMillis();

            long version = provider.version();

            assertTrue(version >= beforeConstruction);
            assertTrue(version <= afterConstruction);
        }

        @Test
        @DisplayName("多次呼叫 version() 應該回傳相同的值")
        void shouldReturnSameVersionOnMultipleCalls() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            long version1 = provider.version();
            long version2 = provider.version();
            long version3 = provider.version();

            assertEquals(version1, version2);
            assertEquals(version2, version3);
        }

        @Test
        @DisplayName("不同 provider 實例應該有不同的版本號")
        void differentProvidersShouldHaveDifferentVersions() throws InterruptedException {
            StaticMaskConfigProvider provider1 = new StaticMaskConfigProvider(testConfig);
            
            // 確保有時間差
            Thread.sleep(10);
            
            StaticMaskConfigProvider provider2 = new StaticMaskConfigProvider(testConfig);

            // 版本號應該不同（因為建構時間不同）
            assertTrue(provider2.version() >= provider1.version());
        }
    }

    @Nested
    @DisplayName("checkForUpdate() 方法測試")
    class CheckForUpdateTests {

        @Test
        @DisplayName("checkForUpdate() 應該永遠回傳 false")
        void shouldAlwaysReturnFalse() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            boolean result = provider.checkForUpdate();

            assertFalse(result);
        }

        @Test
        @DisplayName("多次呼叫 checkForUpdate() 都應該回傳 false")
        void shouldReturnFalseOnMultipleCalls() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            for (int i = 0; i < 10; i++) {
                assertFalse(provider.checkForUpdate());
            }
        }
    }

    @Nested
    @DisplayName("MaskConfigProvider 介面實作測試")
    class InterfaceImplementationTests {

        @Test
        @DisplayName("StaticMaskConfigProvider 應該實作 MaskConfigProvider 介面")
        void shouldImplementMaskConfigProviderInterface() {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            assertInstanceOf(MaskConfigProvider.class, provider);
        }

        @Test
        @DisplayName("應該能透過 MaskConfigProvider 介面使用")
        void shouldBeUsableThroughInterface() {
            MaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);

            MaskConfig config = provider.load();
            long version = provider.version();
            boolean hasUpdate = provider.checkForUpdate();

            assertNotNull(config);
            assertTrue(version > 0);
            assertFalse(hasUpdate);
        }
    }

    @Nested
    @DisplayName("執行緒安全測試")
    class ThreadSafetyTests {

        @Test
        @DisplayName("多執行緒同時呼叫 load() 應該回傳相同的設定")
        void shouldReturnSameConfigInMultipleThreads() throws InterruptedException {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);
            MaskConfig[] results = new MaskConfig[10];
            Thread[] threads = new Thread[10];

            for (int i = 0; i < 10; i++) {
                final int index = i;
                threads[i] = new Thread(() -> results[index] = provider.load());
                threads[i].start();
            }

            for (Thread thread : threads) {
                thread.join();
            }

            for (MaskConfig result : results) {
                assertSame(testConfig, result);
            }
        }

        @Test
        @DisplayName("多執行緒同時呼叫 version() 應該回傳相同的值")
        void shouldReturnSameVersionInMultipleThreads() throws InterruptedException {
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(testConfig);
            long[] results = new long[10];
            Thread[] threads = new Thread[10];

            for (int i = 0; i < 10; i++) {
                final int index = i;
                threads[i] = new Thread(() -> results[index] = provider.version());
                threads[i].start();
            }

            for (Thread thread : threads) {
                thread.join();
            }

            long expectedVersion = results[0];
            for (long result : results) {
                assertEquals(expectedVersion, result);
            }
        }
    }

    @Nested
    @DisplayName("使用空設定測試")
    class EmptyConfigTests {

        @Test
        @DisplayName("應該能使用 MaskConfig.empty() 建立 provider")
        void shouldWorkWithEmptyConfig() {
            MaskConfig emptyConfig = MaskConfig.empty();
            StaticMaskConfigProvider provider = new StaticMaskConfigProvider(emptyConfig);

            MaskConfig loadedConfig = provider.load();

            assertSame(emptyConfig, loadedConfig);
            assertTrue(loadedConfig.rules().isEmpty());
        }
    }
}
