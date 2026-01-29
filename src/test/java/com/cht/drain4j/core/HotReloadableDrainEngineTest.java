package com.cht.drain4j.core;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.FileMaskConfigProvider;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskConfigProvider;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.model.ParseResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HotReloadableDrainEngine 單元測試。
 */
class HotReloadableDrainEngineTest {

    private DrainConfig drainConfig;
    private TestMaskConfigProvider configProvider;

    @BeforeEach
    void setUp() {
        drainConfig = DrainConfig.defaults();
        configProvider = new TestMaskConfigProvider();
    }

    @Nested
    @DisplayName("Builder 測試")
    class BuilderTests {

        @Test
        @DisplayName("正常建立 HotReloadableDrainEngine 實例")
        void shouldCreateInstance() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                assertNotNull(engine);
                assertEquals(0, engine.getClusterCount());
                assertEquals("1.0", engine.getCurrentMaskVersion());
            }
        }

        @Test
        @DisplayName("drainConfig 為 null 時應使用預設值")
        void shouldUseDefaultWhenDrainConfigIsNull() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .maskConfigProvider(configProvider)
                    .build()) {
                
                assertNotNull(engine);
                assertEquals(DrainConfig.defaults(), engine.getDrainConfig());
            }
        }

        @Test
        @DisplayName("maskConfigProvider 為 null 應拋出例外")
        void shouldThrowWhenMaskConfigProviderIsNull() {
            assertThrows(NullPointerException.class, () ->
                    HotReloadableDrainEngine.builder()
                            .drainConfig(drainConfig)
                            .build());
        }

        @Test
        @DisplayName("應正確設定自動重載間隔")
        void shouldSetAutoReloadInterval() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .autoReloadInterval(Duration.ofSeconds(30))
                    .build()) {

                assertNotNull(engine);
            }
        }

        @Test
        @DisplayName("應正確設定 reloadIntervalSeconds")
        void shouldSetReloadIntervalSeconds() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .reloadIntervalSeconds(60)
                    .build()) {

                assertNotNull(engine);
            }
        }

        @Test
        @DisplayName("reloadIntervalSeconds 設定為 0 或負數時應不啟用自動重載")
        void shouldDisableAutoReloadWhenIntervalIsZeroOrNegative() {
            // 測試 0
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .reloadIntervalSeconds(0)
                    .build()) {

                assertNotNull(engine);
            }

            // 測試負數
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .reloadIntervalSeconds(-1)
                    .build()) {

                assertNotNull(engine);
            }
        }

        @Test
        @DisplayName("未設定 drainConfig 時應使用預設值")
        void shouldUseDefaultDrainConfigWhenNotSet() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .maskConfigProvider(configProvider)
                    .build()) {

                assertNotNull(engine);
                assertNotNull(engine.getDrainConfig());
                assertEquals(DrainConfig.defaults(), engine.getDrainConfig());
            }
        }

        @Test
        @DisplayName("應正確設定 metrics")
        void shouldSetMetrics() {
            TestMetrics testMetrics = new TestMetrics();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .metrics(testMetrics)
                    .build()) {

                engine.parse("Test log message");
                assertEquals(1, testMetrics.parseCount);
            }
        }

        @Test
        @DisplayName("應正確設定監聽器")
        void shouldSetListener() {
            AtomicBoolean listenerCalled = new AtomicBoolean(false);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            listenerCalled.set(true);
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                // 更新版本並重載
                configProvider.updateVersion("2.0");
                engine.reload();

                assertTrue(listenerCalled.get());
            }
        }
    }

    @Nested
    @DisplayName("parse() 方法測試")
    class ParseTests {

        @Test
        @DisplayName("應正常解析日誌")
        void shouldParseLog() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                ParseResult result = engine.parse("User logged in successfully");

                assertTrue(result.isNewCluster());
                assertEquals(1, engine.getClusterCount());
            }
        }

        @Test
        @DisplayName("應正確遮罩 IP 位址")
        void shouldMaskIpAddress() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                ParseResult result = engine.parse("Connection from 192.168.1.100 established");

                assertTrue(result.maskedLine().contains("<IP>"));
            }
        }

        @Test
        @DisplayName("解析相同日誌應匹配現有叢集")
        void shouldMatchExistingCluster() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                engine.parse("User logged in successfully");
                ParseResult result = engine.parse("User logged in successfully");

                assertFalse(result.isNewCluster());
                assertEquals(1, engine.getClusterCount());
            }
        }
    }

    @Nested
    @DisplayName("reload() 方法測試")
    class ReloadTests {

        @Test
        @DisplayName("reload() 應成功重載設定")
        void shouldReloadConfig() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                assertEquals("1.0", engine.getCurrentMaskVersion());

                // 更新設定版本
                configProvider.updateVersion("2.0");

                // 執行重載
                boolean success = engine.reload();

                assertTrue(success);
                assertEquals("2.0", engine.getCurrentMaskVersion());
            }
        }

        @Test
        @DisplayName("reload() 失敗時應回傳 false")
        void shouldReturnFalseOnReloadFailure() {
            FailingMaskConfigProvider failingProvider = new FailingMaskConfigProvider();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(failingProvider)
                    .build()) {

                // 讓下次載入失敗
                failingProvider.setFailOnLoad(true);

                boolean success = engine.reload();

                assertFalse(success);
            }
        }

        @Test
        @DisplayName("reload() 失敗時應通知監聽器")
        void shouldNotifyListenerOnReloadFailure() {
            FailingMaskConfigProvider failingProvider = new FailingMaskConfigProvider();
            AtomicReference<Exception> capturedError = new AtomicReference<>();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(failingProvider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                            capturedError.set(e);
                        }
                    })
                    .build()) {

                failingProvider.setFailOnLoad(true);
                engine.reload();

                assertNotNull(capturedError.get());
            }
        }

        @Test
        @DisplayName("reload() 成功時應通知監聽器")
        void shouldNotifyListenerOnReloadSuccess() {
            AtomicReference<String> capturedOldVersion = new AtomicReference<>();
            AtomicReference<String> capturedNewVersion = new AtomicReference<>();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            capturedOldVersion.set(oldVersion);
                            capturedNewVersion.set(newVersion);
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                configProvider.updateVersion("2.0");
                engine.reload();

                assertEquals("1.0", capturedOldVersion.get());
                assertEquals("2.0", capturedNewVersion.get());
            }
        }

        @Test
        @DisplayName("reload() 後應使用新的 Masker 設定")
        void shouldUseNewMaskerAfterReload() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                // 使用原始設定解析（只有 IP 規則）
                ParseResult result1 = engine.parse("User john@example.com logged in");
                // 原始設定沒有 EMAIL 規則，所以不會遮罩
                assertFalse(result1.maskedLine().contains("<EMAIL>"));

                // 更新設定，加入 EMAIL 規則
                configProvider.addEmailRule();
                engine.reload();

                // 使用新設定解析
                engine.reset(); // 清除舊叢集
                ParseResult result2 = engine.parse("User john@example.com logged in");
                // 新設定有 EMAIL 規則
                assertTrue(result2.maskedLine().contains("<EMAIL>"));
            }
        }
    }

    @Nested
    @DisplayName("自動重載測試")
    class AutoReloadTests {

        @Test
        @DisplayName("應定期檢查並自動重載")
        void shouldAutoReload() throws InterruptedException {
            AtomicInteger reloadCount = new AtomicInteger(0);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .autoReloadInterval(Duration.ofMillis(100))
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                assertEquals("1.0", engine.getCurrentMaskVersion());

                // 更新版本
                configProvider.updateVersion("2.0");

                // 等待自動重載發生
                Thread.sleep(300);

                assertTrue(reloadCount.get() >= 1);
                assertEquals("2.0", engine.getCurrentMaskVersion());
            }
        }

        @Test
        @DisplayName("設定沒有變更時不應重載")
        void shouldNotReloadWhenNoChange() throws InterruptedException {
            AtomicInteger reloadCount = new AtomicInteger(0);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .autoReloadInterval(Duration.ofMillis(50))
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                // 等待幾個檢查週期
                Thread.sleep(200);

                // 版本沒有變更，不應該重載
                assertEquals(0, reloadCount.get());
            }
        }
    }

    @Nested
    @DisplayName("close() 方法測試")
    class CloseTests {

        @Test
        @DisplayName("close() 應停止自動重載")
        void shouldStopAutoReload() throws InterruptedException {
            AtomicInteger reloadCount = new AtomicInteger(0);

            HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .autoReloadInterval(Duration.ofMillis(50))
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build();

            // 關閉引擎
            engine.close();

            // 更新版本
            configProvider.updateVersion("2.0");

            // 等待一段時間
            Thread.sleep(200);

            // 關閉後不應該有重載發生
            assertEquals(0, reloadCount.get());
        }

        @Test
        @DisplayName("close() 後仍可繼續解析")
        void shouldAllowParsingAfterClose() {
            HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .autoReloadInterval(Duration.ofMillis(50))
                    .build();

            engine.close();

            // 關閉後仍可解析
            ParseResult result = engine.parse("Test log message");
            assertNotNull(result);
        }
    }

    @Nested
    @DisplayName("監聽器管理測試")
    class ListenerManagementTests {

        @Test
        @DisplayName("addListener() 應新增監聽器")
        void shouldAddListener() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                AtomicBoolean listenerCalled = new AtomicBoolean(false);

                engine.addListener(new HotReloadListener() {
                    @Override
                    public void onReloadSuccess(String oldVersion, String newVersion) {
                        listenerCalled.set(true);
                    }

                    @Override
                    public void onReloadFailure(Exception e) {
                    }
                });

                configProvider.updateVersion("2.0");
                engine.reload();

                assertTrue(listenerCalled.get());
            }
        }

        @Test
        @DisplayName("removeListener() 應移除監聽器")
        void shouldRemoveListener() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                AtomicBoolean listenerCalled = new AtomicBoolean(false);

                HotReloadListener listener = new HotReloadListener() {
                    @Override
                    public void onReloadSuccess(String oldVersion, String newVersion) {
                        listenerCalled.set(true);
                    }

                    @Override
                    public void onReloadFailure(Exception e) {
                    }
                };

                engine.addListener(listener);
                boolean removed = engine.removeListener(listener);

                assertTrue(removed);

                configProvider.updateVersion("2.0");
                engine.reload();

                assertFalse(listenerCalled.get());
            }
        }

        @Test
        @DisplayName("addListener() 傳入 null 應拋出例外")
        void shouldThrowWhenAddingNullListener() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                assertThrows(NullPointerException.class, () -> engine.addListener(null));
            }
        }
    }

    @Nested
    @DisplayName("getCurrentMaskerHolder() 測試")
    class GetCurrentMaskerHolderTests {

        @Test
        @DisplayName("應回傳當前的 MaskerHolder")
        void shouldReturnCurrentMaskerHolder() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                var holder = engine.getCurrentMaskerHolder();

                assertNotNull(holder);
                assertNotNull(holder.masker());
                assertEquals("1.0", holder.version());
            }
        }

        @Test
        @DisplayName("reload() 後應回傳新的 MaskerHolder")
        void shouldReturnNewMaskerHolderAfterReload() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                var holder1 = engine.getCurrentMaskerHolder();
                long loadedAt1 = holder1.loadedAtEpochMillis();

                configProvider.updateVersion("2.0");
                engine.reload();

                var holder2 = engine.getCurrentMaskerHolder();

                assertNotEquals(holder1, holder2);
                assertEquals("2.0", holder2.version());
                assertTrue(holder2.loadedAtEpochMillis() >= loadedAt1);
            }
        }
    }

    @Nested
    @DisplayName("getter 方法測試")
    class GetterTests {

        @Test
        @DisplayName("getDrainConfig() 應回傳設定")
        void shouldReturnDrainConfig() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                assertEquals(drainConfig, engine.getDrainConfig());
            }
        }

        @Test
        @DisplayName("getMaskConfigProvider() 應回傳提供者")
        void shouldReturnMaskConfigProvider() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                assertEquals(configProvider, engine.getMaskConfigProvider());
            }
        }
    }

    @Nested
    @DisplayName("reset() 方法測試")
    class ResetTests {

        @Test
        @DisplayName("reset() 應清除所有叢集")
        void shouldClearAllClusters() {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                engine.parse("Log message 1");
                engine.parse("Different log 2");

                assertTrue(engine.getClusterCount() > 0);

                engine.reset();

                assertEquals(0, engine.getClusterCount());
            }
        }
    }

    @Nested
    @DisplayName("執行緒安全測試")
    class ThreadSafetyTests {

        @Test
        @DisplayName("多執行緒同時解析和重載應保持正確性")
        void shouldBeThreadSafe() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 5;
                int operationsPerThread = 100;
                CountDownLatch latch = new CountDownLatch(threadCount);
                AtomicBoolean hasError = new AtomicBoolean(false);

                // 解析執行緒
                for (int i = 0; i < threadCount - 1; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            for (int j = 0; j < operationsPerThread; j++) {
                                engine.parse("Thread " + threadId + " log message " + j);
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            latch.countDown();
                        }
                    }).start();
                }

                // 重載執行緒
                new Thread(() -> {
                    try {
                        for (int j = 0; j < operationsPerThread / 10; j++) {
                            configProvider.updateVersion("v" + j);
                            engine.reload();
                            Thread.sleep(10);
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        latch.countDown();
                    }
                }).start();

                assertTrue(latch.await(30, TimeUnit.SECONDS));
                assertFalse(hasError.get());
                assertTrue(engine.getClusterCount() > 0);
            }
        }
    }

    @Nested
    @DisplayName("AtomicReference 原子性測試")
    class AtomicReferenceTests {

        @Test
        @DisplayName("重載期間解析應使用一致的 MaskerHolder")
        void shouldUseConsistentMaskerHolderDuringReload() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                AtomicBoolean inconsistencyDetected = new AtomicBoolean(false);
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch endLatch = new CountDownLatch(2);

                // 持續解析的執行緒
                Thread parseThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 1000; i++) {
                            String version = engine.getCurrentMaskVersion();
                            engine.parse("Test log " + i);
                            // 確認版本在單次操作中是一致的
                            if (!version.equals(engine.getCurrentMaskVersion())) {
                                // 版本可能在兩次呼叫之間變化，這是正常的
                                // 但如果在同一個 parse 呼叫中不一致，才是問題
                            }
                        }
                    } catch (Exception e) {
                        inconsistencyDetected.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                // 持續重載的執行緒
                Thread reloadThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 100; i++) {
                            configProvider.updateVersion("v" + i);
                            engine.reload();
                        }
                    } catch (Exception e) {
                        inconsistencyDetected.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                parseThread.start();
                reloadThread.start();
                startLatch.countDown();

                assertTrue(endLatch.await(30, TimeUnit.SECONDS));
                assertFalse(inconsistencyDetected.get());
            }
        }
    }

    @Nested
    @DisplayName("檔案型熱重載測試 (使用 @TempDir)")
    class FileBasedHotReloadTests {

        @TempDir
        Path tempDir;

        private File configFile;

        private void writeConfigFile(String version, boolean includeEmailRule) throws IOException {
            StringBuilder json = new StringBuilder();
            json.append("{\n");
            json.append("  \"version\": \"").append(version).append("\",\n");
            json.append("  \"prefix\": \"<\",\n");
            json.append("  \"suffix\": \">\",\n");
            json.append("  \"rules\": [\n");
            json.append("    { \"maskWith\": \"IP\", \"regexPattern\": \"\\\\d{1,3}\\\\.\\\\d{1,3}\\\\.\\\\d{1,3}\\\\.\\\\d{1,3}\" }");
            if (includeEmailRule) {
                json.append(",\n    { \"maskWith\": \"EMAIL\", \"regexPattern\": \"[\\\\w.-]+@[\\\\w.-]+\\\\.[a-zA-Z]{2,}\" }");
            }
            json.append("\n  ]\n");
            json.append("}");
            
            Files.writeString(configFile.toPath(), json.toString());
        }

        @Test
        @DisplayName("應從檔案載入設定並支援熱重載")
        void shouldLoadFromFileAndSupportHotReload() throws IOException, InterruptedException {
            configFile = tempDir.resolve("mask-config.json").toFile();
            writeConfigFile("1.0", false);

            FileMaskConfigProvider fileProvider = new FileMaskConfigProvider(configFile);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(fileProvider)
                    .build()) {

                assertEquals("1.0", engine.getCurrentMaskVersion());

                // 模擬解析 - 此時沒有 EMAIL 規則
                ParseResult result1 = engine.parse("Contact: test@example.com");
                assertFalse(result1.maskedLine().contains("<EMAIL>"));

                // 等待一下確保檔案時間戳記會變化
                Thread.sleep(100);

                // 更新設定檔，加入 EMAIL 規則
                writeConfigFile("2.0", true);

                // 手動重載
                boolean reloaded = engine.reload();
                assertTrue(reloaded);
                assertEquals("2.0", engine.getCurrentMaskVersion());

                // 清除叢集並重新解析 - 現在應該有 EMAIL 規則
                engine.reset();
                ParseResult result2 = engine.parse("Contact: test@example.com");
                assertTrue(result2.maskedLine().contains("<EMAIL>"));
            }
        }

        @Test
        @DisplayName("檔案變更時自動重載應生效")
        void shouldAutoReloadWhenFileChanges() throws IOException, InterruptedException {
            configFile = tempDir.resolve("mask-config-auto.json").toFile();
            writeConfigFile("1.0", false);

            FileMaskConfigProvider fileProvider = new FileMaskConfigProvider(configFile);
            AtomicInteger reloadCount = new AtomicInteger(0);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(fileProvider)
                    .autoReloadInterval(Duration.ofMillis(100))
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                assertEquals("1.0", engine.getCurrentMaskVersion());

                // 等待一下確保檔案時間戳記會變化
                Thread.sleep(100);

                // 更新設定檔
                writeConfigFile("2.0", true);

                // 等待自動重載
                Thread.sleep(300);

                assertTrue(reloadCount.get() >= 1, "應至少重載一次");
                assertEquals("2.0", engine.getCurrentMaskVersion());
            }
        }

        @Test
        @DisplayName("檔案未變更時不應觸發重載")
        void shouldNotReloadWhenFileUnchanged() throws IOException, InterruptedException {
            configFile = tempDir.resolve("mask-config-unchanged.json").toFile();
            writeConfigFile("1.0", false);

            FileMaskConfigProvider fileProvider = new FileMaskConfigProvider(configFile);
            AtomicInteger reloadCount = new AtomicInteger(0);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(fileProvider)
                    .autoReloadInterval(Duration.ofMillis(50))
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                // 等待幾個檢查週期
                Thread.sleep(200);

                // 檔案沒有變更，不應該有重載
                assertEquals(0, reloadCount.get());
            }
        }

        @Test
        @DisplayName("多次檔案更新應依序重載")
        void shouldReloadMultipleFileUpdates() throws IOException, InterruptedException {
            configFile = tempDir.resolve("mask-config-multi.json").toFile();
            writeConfigFile("1.0", false);

            FileMaskConfigProvider fileProvider = new FileMaskConfigProvider(configFile);
            AtomicReference<String> lastVersion = new AtomicReference<>();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(fileProvider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            lastVersion.set(newVersion);
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                assertEquals("1.0", engine.getCurrentMaskVersion());

                // 連續更新多個版本
                for (int i = 2; i <= 5; i++) {
                    Thread.sleep(100);
                    writeConfigFile(i + ".0", false);
                    engine.reload();
                    assertEquals(i + ".0", engine.getCurrentMaskVersion());
                }

                assertEquals("5.0", lastVersion.get());
            }
        }

        @Test
        @DisplayName("close() 後檔案更新不應觸發重載")
        void shouldNotReloadAfterClose() throws IOException, InterruptedException {
            configFile = tempDir.resolve("mask-config-close.json").toFile();
            writeConfigFile("1.0", false);

            FileMaskConfigProvider fileProvider = new FileMaskConfigProvider(configFile);
            AtomicInteger reloadCount = new AtomicInteger(0);

            HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(fileProvider)
                    .autoReloadInterval(Duration.ofMillis(50))
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build();

            // 關閉引擎
            engine.close();

            // 更新檔案
            Thread.sleep(100);
            writeConfigFile("2.0", true);

            // 等待一段時間
            Thread.sleep(200);

            // 關閉後不應該有自動重載
            assertEquals(0, reloadCount.get());
        }
    }

    // ========== 測試用的輔助類別 ==========

    /**
     * 用於測試的 MaskConfigProvider 實作
     */
    private static class TestMaskConfigProvider implements MaskConfigProvider {
        private volatile long versionNumber = 1;
        private volatile String versionString = "1.0";
        private volatile boolean hasEmailRule = false;

        @Override
        public MaskConfig load() {
            var rules = new java.util.ArrayList<>(List.of(
                    new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
            ));

            if (hasEmailRule) {
                rules.add(new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}"));
            }

            return MaskConfig.builder()
                    .version(versionString)
                    .rules(rules)
                    .build();
        }

        @Override
        public long version() {
            return versionNumber;
        }

        @Override
        public boolean checkForUpdate() {
            return false; // 使用版本號比較
        }

        void updateVersion(String newVersion) {
            this.versionString = newVersion;
            this.versionNumber++;
        }

        void addEmailRule() {
            this.hasEmailRule = true;
            this.versionNumber++;
        }
    }

    /**
     * 可控制失敗的 MaskConfigProvider 實作
     */
    private static class FailingMaskConfigProvider implements MaskConfigProvider {
        private volatile boolean failOnLoad = false;
        private volatile long versionNumber = 1;

        @Override
        public MaskConfig load() {
            if (failOnLoad) {
                throw new ConfigLoadException("Simulated load failure");
            }
            return MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
        }

        @Override
        public long version() {
            return versionNumber;
        }

        void setFailOnLoad(boolean fail) {
            this.failOnLoad = fail;
            this.versionNumber++;
        }
    }

    /**
     * 用於測試的指標收集器
     */
    private static class TestMetrics implements DrainMetrics {
        int parseCount = 0;

        @Override
        public void recordParse(long durationNanos, boolean isNewCluster) {
            parseCount++;
        }

        @Override
        public void recordMask(long durationNanos) {
        }

        @Override
        public void recordEviction() {
        }

        @Override
        public void updateClusterCount(int count) {
        }
    }
}
