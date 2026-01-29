package com.cht.drain4j.integration;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskConfigProvider;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.config.FileMaskConfigProvider;
import com.cht.drain4j.core.HotReloadListener;
import com.cht.drain4j.core.HotReloadableDrainEngine;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 熱更新功能整合測試。
 * <p>
 * 驗證完整的熱更新流程，包括：
 * <ul>
 *   <li>完整的熱更新流程</li>
 *   <li>設定變更後解析結果的變化</li>
 *   <li>原子性切換不影響進行中的解析</li>
 *   <li>多執行緒環境下的熱更新安全性</li>
 * </ul>
 * </p>
 */
@DisplayName("熱更新整合測試")
class HotReloadIntegrationTest {

    private DrainConfig drainConfig;

    @BeforeEach
    void setUp() {
        drainConfig = DrainConfig.builder()
                .maxDepth(4)
                .maxChildren(100)
                .similarityThreshold(0.4)
                .maxClusters(0)
                .parameterizeDirect(true)
                .build();
    }

    // ==================== 完整熱更新流程測試 ====================

    @Nested
    @DisplayName("完整熱更新流程測試")
    class FullHotReloadFlowTests {

        @TempDir
        Path tempDir;

        private File configFile;

        private void writeConfigFile(String version, List<MaskRule> rules) throws IOException {
            StringBuilder json = new StringBuilder();
            json.append("{\n");
            json.append("  \"version\": \"").append(version).append("\",\n");
            json.append("  \"prefix\": \"<\",\n");
            json.append("  \"suffix\": \">\",\n");
            json.append("  \"rules\": [\n");

            for (int i = 0; i < rules.size(); i++) {
                MaskRule rule = rules.get(i);
                json.append("    { \"maskWith\": \"").append(rule.maskWith())
                        .append("\", \"regexPattern\": \"")
                        .append(rule.regexPattern().replace("\\", "\\\\"))
                        .append("\" }");
                if (i < rules.size() - 1) {
                    json.append(",");
                }
                json.append("\n");
            }

            json.append("  ]\n");
            json.append("}");

            Files.writeString(configFile.toPath(), json.toString());
        }

        @Test
        @DisplayName("完整熱更新流程：從建立引擎到設定更新到重載")
        void shouldExecuteFullHotReloadFlow() throws IOException, InterruptedException {
            configFile = tempDir.resolve("full-flow-config.json").toFile();

            // 步驟 1: 建立初始設定（只有 IP 規則）
            List<MaskRule> initialRules = List.of(
                    new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
            );
            writeConfigFile("1.0", initialRules);

            FileMaskConfigProvider provider = new FileMaskConfigProvider(configFile);
            AtomicReference<String> lastOldVersion = new AtomicReference<>();
            AtomicReference<String> lastNewVersion = new AtomicReference<>();
            AtomicInteger reloadCount = new AtomicInteger(0);

            // 步驟 2: 建立引擎並註冊監聽器
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            lastOldVersion.set(oldVersion);
                            lastNewVersion.set(newVersion);
                            reloadCount.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                            fail("重載不應失敗: " + e.getMessage());
                        }
                    })
                    .build()) {

                // 步驟 3: 驗證初始狀態
                assertEquals("1.0", engine.getCurrentMaskVersion(), "初始版本應為 1.0");

                // 步驟 4: 使用初始設定解析（IP 會被遮罩，Email 不會）
                ParseResult result1 = engine.parse("User john@example.com from 192.168.1.100");
                assertTrue(result1.maskedLine().contains("<IP>"), "IP 應被遮罩");
                assertFalse(result1.maskedLine().contains("<EMAIL>"), "初始設定無 EMAIL 規則");
                assertTrue(result1.maskedLine().contains("john@example.com"), "Email 應保持原樣");

                // 步驟 5: 更新設定檔（加入 EMAIL 規則）
                Thread.sleep(100); // 確保檔案時間戳記變化
                List<MaskRule> updatedRules = List.of(
                        new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                        new MaskRule("EMAIL", "[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
                );
                writeConfigFile("2.0", updatedRules);

                // 步驟 6: 執行熱更新
                boolean reloaded = engine.reload();
                assertTrue(reloaded, "重載應成功");

                // 步驟 7: 驗證重載結果
                assertEquals("2.0", engine.getCurrentMaskVersion(), "版本應更新為 2.0");
                assertEquals("1.0", lastOldVersion.get(), "舊版本應為 1.0");
                assertEquals("2.0", lastNewVersion.get(), "新版本應為 2.0");
                assertEquals(1, reloadCount.get(), "應觸發 1 次重載");

                // 步驟 8: 使用新設定解析（IP 和 Email 都會被遮罩）
                engine.reset(); // 清除舊叢集以確保使用新的 masker
                ParseResult result2 = engine.parse("User jane@company.org from 10.0.0.1");
                assertTrue(result2.maskedLine().contains("<IP>"), "IP 應被遮罩");
                assertTrue(result2.maskedLine().contains("<EMAIL>"), "新設定應遮罩 EMAIL");
                assertFalse(result2.maskedLine().contains("jane@company.org"), "Email 應被遮罩");
            }
        }

        @Test
        @DisplayName("多次連續熱更新應正確執行")
        void shouldHandleMultipleConsecutiveReloads() throws IOException, InterruptedException {
            configFile = tempDir.resolve("consecutive-reload-config.json").toFile();

            List<MaskRule> initialRules = List.of(
                    new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
            );
            writeConfigFile("1.0", initialRules);

            FileMaskConfigProvider provider = new FileMaskConfigProvider(configFile);
            AtomicInteger reloadCount = new AtomicInteger(0);
            List<String> versionHistory = new ArrayList<>();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                            versionHistory.add(oldVersion + " -> " + newVersion);
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                assertEquals("1.0", engine.getCurrentMaskVersion());

                // 連續執行 5 次熱更新
                for (int i = 2; i <= 6; i++) {
                    Thread.sleep(50);
                    String newVersion = i + ".0";
                    writeConfigFile(newVersion, initialRules);
                    boolean success = engine.reload();
                    assertTrue(success, "第 " + i + " 次重載應成功");
                    assertEquals(newVersion, engine.getCurrentMaskVersion());
                }

                assertEquals(5, reloadCount.get(), "應觸發 5 次重載");
                assertEquals("6.0", engine.getCurrentMaskVersion());

                // 驗證版本歷史
                assertEquals(5, versionHistory.size());
                assertEquals("1.0 -> 2.0", versionHistory.get(0));
                assertEquals("5.0 -> 6.0", versionHistory.get(4));
            }
        }

        @Test
        @DisplayName("自動重載偵測到變更時應執行重載")
        void shouldAutoReloadWhenChangeDetected() throws IOException, InterruptedException {
            configFile = tempDir.resolve("auto-reload-config.json").toFile();

            List<MaskRule> initialRules = List.of(
                    new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
            );
            writeConfigFile("1.0", initialRules);

            FileMaskConfigProvider provider = new FileMaskConfigProvider(configFile);
            CountDownLatch reloadLatch = new CountDownLatch(1);
            AtomicReference<String> capturedNewVersion = new AtomicReference<>();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .autoReloadInterval(Duration.ofMillis(100))
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            capturedNewVersion.set(newVersion);
                            reloadLatch.countDown();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                assertEquals("1.0", engine.getCurrentMaskVersion());

                // 更新設定檔
                Thread.sleep(50);
                writeConfigFile("2.0", initialRules);

                // 等待自動重載
                boolean reloaded = reloadLatch.await(2, TimeUnit.SECONDS);
                assertTrue(reloaded, "應觸發自動重載");
                assertEquals("2.0", capturedNewVersion.get());
                assertEquals("2.0", engine.getCurrentMaskVersion());
            }
        }
    }

    // ==================== 設定變更後解析結果變化測試 ====================

    @Nested
    @DisplayName("設定變更後解析結果變化測試")
    class ConfigChangeParsingResultTests {

        @Test
        @DisplayName("新增遮罩規則後應能遮罩新類型的敏感資料")
        void shouldMaskNewSensitiveDataAfterAddingRule() {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            // 初始設定只有 IP 規則
            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                // 初始解析
                ParseResult result1 = engine.parse("Credit card: 4111-1111-1111-1111 from 192.168.1.1");
                assertTrue(result1.maskedLine().contains("<IP>"));
                assertTrue(result1.maskedLine().contains("4111-1111-1111-1111"),
                        "信用卡號不應被遮罩（無規則）");

                // 新增信用卡號規則
                provider.setConfig(MaskConfig.builder()
                        .version("2.0")
                        .rules(List.of(
                                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                                new MaskRule("CARD", "\\d{4}-\\d{4}-\\d{4}-\\d{4}")
                        ))
                        .build());

                engine.reload();
                engine.reset();

                // 重載後解析
                ParseResult result2 = engine.parse("Credit card: 4111-1111-1111-1111 from 10.0.0.1");
                assertTrue(result2.maskedLine().contains("<IP>"));
                assertTrue(result2.maskedLine().contains("<CARD>"),
                        "信用卡號應被遮罩（有規則）: " + result2.maskedLine());
                assertFalse(result2.maskedLine().contains("4111-1111-1111-1111"));
            }
        }

        @Test
        @DisplayName("移除遮罩規則後敏感資料應不再被遮罩")
        void shouldNotMaskAfterRemovingRule() {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            // 初始設定有 IP 和 EMAIL 規則
            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("EMAIL", "[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                // 初始解析
                ParseResult result1 = engine.parse("Contact: admin@test.com from 192.168.1.1");
                assertTrue(result1.maskedLine().contains("<IP>"));
                assertTrue(result1.maskedLine().contains("<EMAIL>"));

                // 移除 EMAIL 規則
                provider.setConfig(MaskConfig.builder()
                        .version("2.0")
                        .rules(List.of(
                                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                        ))
                        .build());

                engine.reload();
                engine.reset();

                // 重載後解析
                ParseResult result2 = engine.parse("Contact: user@domain.com from 10.0.0.1");
                assertTrue(result2.maskedLine().contains("<IP>"));
                assertFalse(result2.maskedLine().contains("<EMAIL>"),
                        "移除規則後不應遮罩 EMAIL");
                assertTrue(result2.maskedLine().contains("user@domain.com"));
            }
        }

        @Test
        @DisplayName("修改遮罩標記名稱後應使用新名稱")
        void shouldUseNewMaskNameAfterModification() {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            // 初始設定使用 IP 作為遮罩名稱
            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                ParseResult result1 = engine.parse("Source: 192.168.1.100");
                assertTrue(result1.maskedLine().contains("<IP>"));

                // 修改為使用 IPv4 作為遮罩名稱
                provider.setConfig(MaskConfig.builder()
                        .version("2.0")
                        .rules(List.of(
                                new MaskRule("IPv4", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                        ))
                        .build());

                engine.reload();
                engine.reset();

                ParseResult result2 = engine.parse("Target: 10.0.0.1");
                assertFalse(result2.maskedLine().contains("<IP>"),
                        "舊的遮罩名稱不應出現");
                assertTrue(result2.maskedLine().contains("<IPv4>"),
                        "應使用新的遮罩名稱: " + result2.maskedLine());
            }
        }

        @Test
        @DisplayName("修改正規表達式後應匹配新模式")
        void shouldMatchNewPatternAfterModification() {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            // 初始設定只匹配 4 位數字
            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("NUM", "\\b\\d{4}\\b")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                ParseResult result1 = engine.parse("Code: 1234, ID: 123456");
                assertTrue(result1.maskedLine().contains("<NUM>"));
                assertTrue(result1.maskedLine().contains("123456"),
                        "6 位數字不應被遮罩（只匹配 4 位）");

                // 修改為匹配任意長度數字
                provider.setConfig(MaskConfig.builder()
                        .version("2.0")
                        .rules(List.of(
                                new MaskRule("NUM", "\\b\\d+\\b")
                        ))
                        .build());

                engine.reload();
                engine.reset();

                ParseResult result2 = engine.parse("Code: 5678, ID: 987654");
                assertTrue(result2.maskedLine().contains("<NUM>"));
                assertFalse(result2.maskedLine().contains("987654"),
                        "6 位數字應被遮罩（匹配任意長度）");
            }
        }
    }

    // ==================== 原子性切換測試 ====================

    @Nested
    @DisplayName("原子性切換測試")
    class AtomicSwitchTests {

        @Test
        @DisplayName("重載期間進行中的解析應使用一致的設定")
        void shouldUseConsistentConfigDuringReload() throws InterruptedException {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            // 使用不同的遮罩名稱，以便區分版本
            provider.setConfig(MaskConfig.builder()
                    .version("v1")
                    .rules(List.of(
                            new MaskRule("IP_V1", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                AtomicBoolean inconsistencyDetected = new AtomicBoolean(false);
                AtomicInteger parseCount = new AtomicInteger(0);
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch endLatch = new CountDownLatch(2);

                // 解析執行緒
                Thread parseThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 500; i++) {
                            ParseResult result = engine.parse("Test from 192.168.1." + (i % 256));

                            // 檢查解析結果的一致性：
                            // 遮罩後的結果應該包含目前版本的遮罩標記
                            String maskedLine = result.maskedLine();
                            String maskVersion = result.maskVersion();

                            // 根據版本檢查是否使用正確的遮罩標記
                            if (maskVersion.equals("v1") && !maskedLine.contains("<IP_V1>")) {
                                inconsistencyDetected.set(true);
                            } else if (maskVersion.equals("v2") && !maskedLine.contains("<IP_V2>")) {
                                inconsistencyDetected.set(true);
                            }

                            parseCount.incrementAndGet();
                        }
                    } catch (Exception e) {
                        inconsistencyDetected.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                // 重載執行緒
                Thread reloadThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 50; i++) {
                            String version = (i % 2 == 0) ? "v1" : "v2";
                            String maskName = (i % 2 == 0) ? "IP_V1" : "IP_V2";
                            provider.setConfig(MaskConfig.builder()
                                    .version(version)
                                    .rules(List.of(
                                            new MaskRule(maskName, "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                                    ))
                                    .build());
                            engine.reload();
                            Thread.sleep(5);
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

                boolean completed = endLatch.await(30, TimeUnit.SECONDS);
                assertTrue(completed, "測試應在時限內完成");
                assertFalse(inconsistencyDetected.get(),
                        "不應偵測到設定不一致");
                assertTrue(parseCount.get() > 0, "應有解析執行");
            }
        }

        @Test
        @DisplayName("原子切換應保證 MaskerHolder 內部版本與 masker 的對應關係")
        void shouldMaintainVersionMaskerCorrespondence() throws InterruptedException {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                AtomicBoolean mismatchDetected = new AtomicBoolean(false);
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch endLatch = new CountDownLatch(2);

                // 持續檢查 MaskerHolder 內部的一致性
                // MaskerHolder 是不可變的，所以取得後其內部狀態永遠一致
                Thread checkThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 1000; i++) {
                            // 取得當前的 MaskerHolder（不可變）
                            var holder = engine.getCurrentMaskerHolder();

                            // MaskerHolder 內部的 version 和 masker.getVersion() 應該一致
                            String holderVersion = holder.version();
                            String maskerVersion = holder.masker().getVersion();

                            if (!holderVersion.equals(maskerVersion)) {
                                mismatchDetected.set(true);
                                break;
                            }

                            // 驗證 masker 不為 null
                            if (holder.masker() == null) {
                                mismatchDetected.set(true);
                                break;
                            }
                        }
                    } catch (Exception e) {
                        mismatchDetected.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                // 重載執行緒
                Thread reloadThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 2; i <= 100; i++) {
                            provider.setConfig(MaskConfig.builder()
                                    .version(i + ".0")
                                    .rules(List.of(
                                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                                    ))
                                    .build());
                            engine.reload();
                        }
                    } catch (Exception e) {
                        mismatchDetected.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                checkThread.start();
                reloadThread.start();
                startLatch.countDown();

                boolean completed = endLatch.await(30, TimeUnit.SECONDS);
                assertTrue(completed, "測試應在時限內完成");
                assertFalse(mismatchDetected.get(),
                        "MaskerHolder 內部應保持一致");
            }
        }
    }

    // ==================== 多執行緒環境下的熱更新安全性測試 ====================

    @Nested
    @DisplayName("多執行緒熱更新安全性測試")
    class MultiThreadedSafetyTests {

        @Test
        @DisplayName("多執行緒同時解析和重載不應拋出例外")
        void shouldNotThrowExceptionWithConcurrentParseAndReload() throws InterruptedException {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                            new MaskRule("EMAIL", "[\\w.+-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                int threadCount = 8;
                int operationsPerThread = 200;
                AtomicBoolean hasError = new AtomicBoolean(false);
                AtomicReference<Throwable> capturedError = new AtomicReference<>();
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch endLatch = new CountDownLatch(threadCount);

                ExecutorService executor = Executors.newFixedThreadPool(threadCount);

                // 建立混合的解析和重載執行緒
                for (int t = 0; t < threadCount; t++) {
                    final int threadId = t;
                    executor.submit(() -> {
                        try {
                            startLatch.await();
                            for (int i = 0; i < operationsPerThread; i++) {
                                if (threadId % 4 == 0 && i % 10 == 0) {
                                    // 重載執行緒
                                    provider.setConfig(MaskConfig.builder()
                                            .version("v" + threadId + "_" + i)
                                            .rules(List.of(
                                                    new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                                            ))
                                            .build());
                                    engine.reload();
                                } else {
                                    // 解析執行緒
                                    engine.parse("Thread " + threadId + " message " + i + " from 192.168." + (threadId % 256) + "." + (i % 256));
                                }
                            }
                        } catch (Throwable e) {
                            hasError.set(true);
                            capturedError.set(e);
                        } finally {
                            endLatch.countDown();
                        }
                    });
                }

                startLatch.countDown();
                boolean completed = endLatch.await(60, TimeUnit.SECONDS);
                executor.shutdown();

                assertTrue(completed, "測試應在時限內完成");
                if (hasError.get()) {
                    fail("不應發生錯誤: " + capturedError.get());
                }
            }
        }

        @Test
        @DisplayName("高並發重載應序列化執行且不遺失更新")
        void shouldSerializeHighConcurrencyReloads() throws InterruptedException {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build());

            AtomicInteger reloadCount = new AtomicInteger(0);
            AtomicInteger maxVersionSeen = new AtomicInteger(0);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            reloadCount.incrementAndGet();
                            try {
                                int ver = Integer.parseInt(newVersion);
                                maxVersionSeen.updateAndGet(current -> Math.max(current, ver));
                            } catch (NumberFormatException ignored) {
                            }
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                int threadCount = 10;
                int reloadsPerThread = 10;
                CyclicBarrier barrier = new CyclicBarrier(threadCount);
                CountDownLatch endLatch = new CountDownLatch(threadCount);
                AtomicInteger versionCounter = new AtomicInteger(0);

                ExecutorService executor = Executors.newFixedThreadPool(threadCount);

                for (int t = 0; t < threadCount; t++) {
                    executor.submit(() -> {
                        try {
                            barrier.await(); // 確保所有執行緒同時開始
                            for (int i = 0; i < reloadsPerThread; i++) {
                                int version = versionCounter.incrementAndGet();
                                provider.setConfig(MaskConfig.builder()
                                        .version(String.valueOf(version))
                                        .rules(List.of(
                                                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                                        ))
                                        .build());
                                engine.reload();
                            }
                        } catch (Exception e) {
                            // 忽略
                        } finally {
                            endLatch.countDown();
                        }
                    });
                }

                boolean completed = endLatch.await(30, TimeUnit.SECONDS);
                executor.shutdown();

                assertTrue(completed, "測試應在時限內完成");

                // 所有重載請求都應該被處理
                int expectedReloads = threadCount * reloadsPerThread;
                assertEquals(expectedReloads, reloadCount.get(),
                        "所有重載請求都應被處理");

                // 最後看到的版本應該是最高的
                assertEquals(expectedReloads, maxVersionSeen.get(),
                        "應看到所有版本");
            }
        }

        @Test
        @DisplayName("重載期間新增/移除監聽器應安全執行")
        void shouldSafelyModifyListenersDuringReload() throws InterruptedException {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                AtomicBoolean hasError = new AtomicBoolean(false);
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch endLatch = new CountDownLatch(3);

                // 重載執行緒
                Thread reloadThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 100; i++) {
                            provider.setConfig(MaskConfig.builder()
                                    .version("v" + i)
                                    .rules(List.of(
                                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                                    ))
                                    .build());
                            engine.reload();
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                // 新增監聽器執行緒
                Thread addListenerThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 100; i++) {
                            HotReloadListener listener = new HotReloadListener() {
                                @Override
                                public void onReloadSuccess(String oldVersion, String newVersion) {
                                }

                                @Override
                                public void onReloadFailure(Exception e) {
                                }
                            };
                            engine.addListener(listener);
                            // 有時候也移除
                            if (i % 3 == 0) {
                                engine.removeListener(listener);
                            }
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                // 解析執行緒
                Thread parseThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 200; i++) {
                            engine.parse("Log message " + i + " from 192.168.1." + (i % 256));
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                });

                reloadThread.start();
                addListenerThread.start();
                parseThread.start();
                startLatch.countDown();

                boolean completed = endLatch.await(30, TimeUnit.SECONDS);

                assertTrue(completed, "測試應在時限內完成");
                assertFalse(hasError.get(), "不應發生錯誤");
            }
        }

        @Test
        @DisplayName("長時間運行的解析不應被重載中斷")
        void shouldNotInterruptLongRunningParse() throws InterruptedException {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                AtomicInteger parseSuccessCount = new AtomicInteger(0);
                AtomicInteger parseFailCount = new AtomicInteger(0);
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch endLatch = new CountDownLatch(2);

                // 解析執行緒（每次解析後短暫休眠模擬較長的處理）
                Thread parseThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 100; i++) {
                            try {
                                ParseResult result = engine.parse("Log " + i + " from 192.168.1." + (i % 256));
                                if (result != null && result.clusterId() > 0) {
                                    parseSuccessCount.incrementAndGet();
                                } else {
                                    parseFailCount.incrementAndGet();
                                }
                                Thread.sleep(10); // 模擬處理時間
                            } catch (Exception e) {
                                parseFailCount.incrementAndGet();
                            }
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });

                // 頻繁重載執行緒
                Thread reloadThread = new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 50; i++) {
                            provider.setConfig(MaskConfig.builder()
                                    .version("v" + i)
                                    .rules(List.of(
                                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                                    ))
                                    .build());
                            engine.reload();
                            Thread.sleep(5);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        endLatch.countDown();
                    }
                });

                parseThread.start();
                reloadThread.start();
                startLatch.countDown();

                boolean completed = endLatch.await(30, TimeUnit.SECONDS);

                assertTrue(completed, "測試應在時限內完成");
                assertEquals(100, parseSuccessCount.get(), "所有解析都應成功");
                assertEquals(0, parseFailCount.get(), "不應有解析失敗");
            }
        }

        @Test
        @DisplayName("多執行緒環境下應保持叢集狀態一致性")
        void shouldMaintainClusterConsistencyUnderConcurrency() throws InterruptedException {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of(
                            new MaskRule("NUM", "\\b\\d+\\b")
                    ))
                    .build());

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .build()) {

                int threadCount = 4;
                int parsePerThread = 100;
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch endLatch = new CountDownLatch(threadCount + 1);
                AtomicBoolean hasError = new AtomicBoolean(false);

                // 解析執行緒（解析相同模式的日誌）
                for (int t = 0; t < threadCount; t++) {
                    new Thread(() -> {
                        try {
                            startLatch.await();
                            for (int i = 0; i < parsePerThread; i++) {
                                engine.parse("Processing request " + i + " completed");
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            endLatch.countDown();
                        }
                    }).start();
                }

                // 重載執行緒
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 20; i++) {
                            provider.setConfig(MaskConfig.builder()
                                    .version("v" + i)
                                    .rules(List.of(
                                            new MaskRule("NUM", "\\b\\d+\\b")
                                    ))
                                    .build());
                            engine.reload();
                            Thread.sleep(10);
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        endLatch.countDown();
                    }
                }).start();

                startLatch.countDown();
                boolean completed = endLatch.await(30, TimeUnit.SECONDS);

                assertTrue(completed, "測試應在時限內完成");
                assertFalse(hasError.get(), "不應發生錯誤");

                // 叢集數量應該很少（相同模式的日誌應合併）
                assertTrue(engine.getClusterCount() <= 10,
                        "相同模式的日誌應合併到少量叢集，但實際有 " + engine.getClusterCount() + " 個叢集");
            }
        }
    }

    // ==================== 監聽器通知測試 ====================

    @Nested
    @DisplayName("監聽器通知測試")
    class ListenerNotificationTests {

        @Test
        @DisplayName("成功重載時應通知所有監聽器")
        void shouldNotifyAllListenersOnSuccess() {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of())
                    .build());

            AtomicInteger listener1Count = new AtomicInteger(0);
            AtomicInteger listener2Count = new AtomicInteger(0);
            AtomicInteger listener3Count = new AtomicInteger(0);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            listener1Count.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            listener2Count.incrementAndGet();
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                // 動態新增第三個監聽器
                engine.addListener(new HotReloadListener() {
                    @Override
                    public void onReloadSuccess(String oldVersion, String newVersion) {
                        listener3Count.incrementAndGet();
                    }

                    @Override
                    public void onReloadFailure(Exception e) {
                    }
                });

                // 執行重載
                provider.setConfig(MaskConfig.builder()
                        .version("2.0")
                        .rules(List.of())
                        .build());
                engine.reload();

                assertEquals(1, listener1Count.get());
                assertEquals(1, listener2Count.get());
                assertEquals(1, listener3Count.get());
            }
        }

        @Test
        @DisplayName("重載失敗時應通知所有監聽器")
        void shouldNotifyAllListenersOnFailure() {
            FailingMaskConfigProvider provider = new FailingMaskConfigProvider();

            AtomicInteger failureCount = new AtomicInteger(0);
            AtomicReference<Exception> capturedError = new AtomicReference<>();

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                            failureCount.incrementAndGet();
                            capturedError.set(e);
                        }
                    })
                    .build()) {

                // 讓下次載入失敗
                provider.setFailOnLoad(true);
                boolean success = engine.reload();

                assertFalse(success, "重載應失敗");
                assertEquals(1, failureCount.get(), "應通知監聽器失敗");
                assertNotNull(capturedError.get(), "應傳遞錯誤物件");
            }
        }

        @Test
        @DisplayName("監聽器拋出例外不應影響其他監聯器或引擎運作")
        void shouldContinueWhenListenerThrowsException() {
            VersionedMaskConfigProvider provider = new VersionedMaskConfigProvider();

            provider.setConfig(MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of())
                    .build());

            AtomicBoolean listener2Called = new AtomicBoolean(false);

            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(provider)
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            throw new RuntimeException("故意拋出的例外");
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            listener2Called.set(true);
                        }

                        @Override
                        public void onReloadFailure(Exception e) {
                        }
                    })
                    .build()) {

                provider.setConfig(MaskConfig.builder()
                        .version("2.0")
                        .rules(List.of())
                        .build());
                boolean success = engine.reload();

                assertTrue(success, "重載應成功");
                assertTrue(listener2Called.get(), "第二個監聽器應被呼叫");
                assertEquals("2.0", engine.getCurrentMaskVersion());
            }
        }
    }

    // ==================== 輔助類別 ====================

    /**
     * 可版本化的遮罩設定提供者（用於測試）
     */
    private static class VersionedMaskConfigProvider implements MaskConfigProvider {
        private volatile MaskConfig config;
        private volatile long versionNumber = 0;

        public void setConfig(MaskConfig config) {
            this.config = config;
            this.versionNumber++;
        }

        @Override
        public MaskConfig load() {
            return config;
        }

        @Override
        public long version() {
            return versionNumber;
        }

        @Override
        public boolean checkForUpdate() {
            return false;
        }
    }

    /**
     * 可控制失敗的遮罩設定提供者（用於測試）
     */
    private static class FailingMaskConfigProvider implements MaskConfigProvider {
        private volatile boolean failOnLoad = false;
        private volatile long versionNumber = 1;

        @Override
        public MaskConfig load() {
            if (failOnLoad) {
                throw new ConfigLoadException("模擬載入失敗");
            }
            return MaskConfig.builder()
                    .version("1.0")
                    .rules(List.of())
                    .build();
        }

        @Override
        public long version() {
            return versionNumber;
        }

        public void setFailOnLoad(boolean fail) {
            this.failOnLoad = fail;
            this.versionNumber++;
        }
    }
}
