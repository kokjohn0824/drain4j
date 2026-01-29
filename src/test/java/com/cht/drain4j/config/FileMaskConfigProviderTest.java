package com.cht.drain4j.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * FileMaskConfigProvider 單元測試
 */
class FileMaskConfigProviderTest {

    @TempDir
    Path tempDir;

    private File validConfigFile;
    private String validJson;

    @BeforeEach
    void setUp() throws IOException {
        validJson = """
            {
              "version": "1.0",
              "prefix": "<",
              "suffix": ">",
              "rules": [
                {
                  "maskWith": "<IP>",
                  "regexPattern": "\\\\d+\\\\.\\\\d+\\\\.\\\\d+\\\\.\\\\d+"
                },
                {
                  "maskWith": "<EMAIL>",
                  "regexPattern": "[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\\\.[a-zA-Z]{2,}"
                }
              ]
            }
            """;
        validConfigFile = tempDir.resolve("mask-config.json").toFile();
        Files.writeString(validConfigFile.toPath(), validJson);
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("使用 File 建構應該成功")
        void shouldCreateProviderWithFile() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            assertNotNull(provider);
            assertEquals(validConfigFile, provider.getConfigFile());
        }

        @Test
        @DisplayName("使用 String path 建構應該成功")
        void shouldCreateProviderWithStringPath() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile.getAbsolutePath());

            assertNotNull(provider);
            assertEquals(validConfigFile.getAbsolutePath(), provider.getConfigFile().getAbsolutePath());
        }

        @Test
        @DisplayName("傳入 null File 應該拋出 NullPointerException")
        void shouldThrowNullPointerExceptionWhenFileIsNull() {
            NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new FileMaskConfigProvider((File) null)
            );

            assertEquals("configFile must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("傳入 null path 應該拋出 NullPointerException")
        void shouldThrowNullPointerExceptionWhenPathIsNull() {
            NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new FileMaskConfigProvider((String) null)
            );

            assertEquals("path must not be null", exception.getMessage());
        }

        @Test
        @DisplayName("傳入空白 path 應該拋出 IllegalArgumentException")
        void shouldThrowIllegalArgumentExceptionWhenPathIsBlank() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new FileMaskConfigProvider("   ")
            );

            assertEquals("path must not be blank", exception.getMessage());
        }

        @Test
        @DisplayName("傳入空字串 path 應該拋出 IllegalArgumentException")
        void shouldThrowIllegalArgumentExceptionWhenPathIsEmpty() {
            IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new FileMaskConfigProvider("")
            );

            assertEquals("path must not be blank", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("load() 方法測試")
    class LoadTests {

        @Test
        @DisplayName("load() 應該正確解析 JSON 檔案")
        void shouldLoadConfigFromJsonFile() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            MaskConfig config = provider.load();

            assertNotNull(config);
            assertEquals("1.0", config.version());
            assertEquals("<", config.prefix());
            assertEquals(">", config.suffix());
            assertEquals(2, config.rules().size());
        }

        @Test
        @DisplayName("load() 應該正確解析規則")
        void shouldLoadRulesCorrectly() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            MaskConfig config = provider.load();

            assertEquals("<IP>", config.rules().get(0).maskWith());
            assertEquals("\\d+\\.\\d+\\.\\d+\\.\\d+", config.rules().get(0).regexPattern());
            assertEquals("<EMAIL>", config.rules().get(1).maskWith());
        }

        @Test
        @DisplayName("檔案不存在時應該拋出 ConfigLoadException")
        void shouldThrowConfigLoadExceptionWhenFileNotExists() {
            File nonExistentFile = new File(tempDir.toFile(), "non-existent.json");
            FileMaskConfigProvider provider = new FileMaskConfigProvider(nonExistentFile);

            MaskConfigProvider.ConfigLoadException exception = assertThrows(
                MaskConfigProvider.ConfigLoadException.class,
                provider::load
            );

            assertTrue(exception.getMessage().contains("does not exist"));
        }

        @Test
        @DisplayName("JSON 格式錯誤時應該拋出 ConfigLoadException")
        void shouldThrowConfigLoadExceptionWhenJsonIsInvalid() throws IOException {
            File invalidJsonFile = tempDir.resolve("invalid.json").toFile();
            Files.writeString(invalidJsonFile.toPath(), "{ invalid json }");
            FileMaskConfigProvider provider = new FileMaskConfigProvider(invalidJsonFile);

            MaskConfigProvider.ConfigLoadException exception = assertThrows(
                MaskConfigProvider.ConfigLoadException.class,
                provider::load
            );

            assertTrue(exception.getMessage().contains("Failed to load config"));
            assertNotNull(exception.getCause());
        }

        @Test
        @DisplayName("多次 load() 應該都能成功讀取")
        void shouldLoadMultipleTimes() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            MaskConfig config1 = provider.load();
            MaskConfig config2 = provider.load();
            MaskConfig config3 = provider.load();

            // 每次都是新的實例（因為是重新解析）
            assertEquals(config1.version(), config2.version());
            assertEquals(config2.version(), config3.version());
        }

        @Test
        @DisplayName("load() 後應該更新 lastLoadedVersion")
        void shouldUpdateLastLoadedVersionAfterLoad() throws InterruptedException {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            // 初始狀態應該顯示有更新
            assertTrue(provider.checkForUpdate());

            // load 後應該不再顯示有更新
            provider.load();
            assertFalse(provider.checkForUpdate());
        }
    }

    @Nested
    @DisplayName("version() 方法測試")
    class VersionTests {

        @Test
        @DisplayName("version() 應該回傳檔案的 lastModified")
        void shouldReturnFileLastModified() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            long version = provider.version();

            assertEquals(validConfigFile.lastModified(), version);
        }

        @Test
        @DisplayName("檔案不存在時 version() 應該回傳 0")
        void shouldReturnZeroWhenFileNotExists() {
            File nonExistentFile = new File(tempDir.toFile(), "non-existent.json");
            FileMaskConfigProvider provider = new FileMaskConfigProvider(nonExistentFile);

            long version = provider.version();

            assertEquals(0, version);
        }

        @Test
        @DisplayName("檔案修改後 version() 應該改變")
        void shouldChangeWhenFileModified() throws IOException, InterruptedException {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            long versionBefore = provider.version();

            // 等待一小段時間以確保時間戳不同
            Thread.sleep(100);

            // 修改檔案
            Files.writeString(validConfigFile.toPath(), validJson.replace("1.0", "2.0"));

            long versionAfter = provider.version();

            assertTrue(versionAfter > versionBefore);
        }
    }

    @Nested
    @DisplayName("checkForUpdate() 方法測試")
    class CheckForUpdateTests {

        @Test
        @DisplayName("初始狀態（未載入）應該回傳 true")
        void shouldReturnTrueWhenNotLoaded() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            // 尚未載入，lastLoadedVersion 為 0
            assertTrue(provider.checkForUpdate());
        }

        @Test
        @DisplayName("load() 後未修改應該回傳 false")
        void shouldReturnFalseAfterLoadWithoutModification() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);
            provider.load();

            boolean hasUpdate = provider.checkForUpdate();

            assertFalse(hasUpdate);
        }

        @Test
        @DisplayName("檔案修改後應該回傳 true")
        void shouldReturnTrueWhenFileModified() throws IOException, InterruptedException {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);
            provider.load();

            // 等待一小段時間以確保時間戳不同
            Thread.sleep(100);

            // 修改檔案
            Files.writeString(validConfigFile.toPath(), validJson.replace("1.0", "2.0"));

            assertTrue(provider.checkForUpdate());
        }

        @Test
        @DisplayName("檔案不存在時應該回傳 false")
        void shouldReturnFalseWhenFileNotExists() {
            File nonExistentFile = new File(tempDir.toFile(), "non-existent.json");
            FileMaskConfigProvider provider = new FileMaskConfigProvider(nonExistentFile);

            assertFalse(provider.checkForUpdate());
        }

        @Test
        @DisplayName("reload 後 checkForUpdate 應該回傳 false")
        void shouldReturnFalseAfterReload() throws IOException, InterruptedException {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);
            provider.load();

            // 修改檔案
            Thread.sleep(100);
            Files.writeString(validConfigFile.toPath(), validJson.replace("1.0", "2.0"));

            // 確認有更新
            assertTrue(provider.checkForUpdate());

            // 重新載入
            provider.load();

            // 應該沒有更新了
            assertFalse(provider.checkForUpdate());
        }
    }

    @Nested
    @DisplayName("MaskConfigProvider 介面實作測試")
    class InterfaceImplementationTests {

        @Test
        @DisplayName("FileMaskConfigProvider 應該實作 MaskConfigProvider 介面")
        void shouldImplementMaskConfigProviderInterface() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            assertInstanceOf(MaskConfigProvider.class, provider);
        }

        @Test
        @DisplayName("應該能透過 MaskConfigProvider 介面使用")
        void shouldBeUsableThroughInterface() {
            MaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            MaskConfig config = provider.load();
            long version = provider.version();
            boolean hasUpdate = provider.checkForUpdate();

            assertNotNull(config);
            assertTrue(version > 0);
            assertFalse(hasUpdate);
        }
    }

    @Nested
    @DisplayName("getConfigFile() 方法測試")
    class GetConfigFileTests {

        @Test
        @DisplayName("getConfigFile() 應該回傳建構時的檔案")
        void shouldReturnConfigFile() {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            File configFile = provider.getConfigFile();

            assertEquals(validConfigFile, configFile);
        }
    }

    @Nested
    @DisplayName("空規則設定測試")
    class EmptyRulesTests {

        @Test
        @DisplayName("應該能載入空規則的設定")
        void shouldLoadConfigWithEmptyRules() throws IOException {
            String emptyRulesJson = """
                {
                  "version": "1.0",
                  "prefix": "<",
                  "suffix": ">",
                  "rules": []
                }
                """;
            File emptyRulesFile = tempDir.resolve("empty-rules.json").toFile();
            Files.writeString(emptyRulesFile.toPath(), emptyRulesJson);

            FileMaskConfigProvider provider = new FileMaskConfigProvider(emptyRulesFile);
            MaskConfig config = provider.load();

            assertNotNull(config);
            assertTrue(config.rules().isEmpty());
        }
    }

    @Nested
    @DisplayName("熱更新場景測試")
    class HotReloadScenarioTests {

        @Test
        @DisplayName("完整的熱更新流程應該正常運作")
        void shouldSupportFullHotReloadWorkflow() throws IOException, InterruptedException {
            FileMaskConfigProvider provider = new FileMaskConfigProvider(validConfigFile);

            // 1. 初始載入
            MaskConfig config1 = provider.load();
            assertEquals("1.0", config1.version());
            assertFalse(provider.checkForUpdate());

            // 2. 修改檔案
            Thread.sleep(100);
            String updatedJson = validJson.replace("1.0", "2.0");
            Files.writeString(validConfigFile.toPath(), updatedJson);

            // 3. 偵測到更新
            assertTrue(provider.checkForUpdate());

            // 4. 重新載入
            MaskConfig config2 = provider.load();
            assertEquals("2.0", config2.version());
            assertFalse(provider.checkForUpdate());
        }
    }
}
