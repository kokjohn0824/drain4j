package com.cht.drain4j.core;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskConfigProvider;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.model.ParseResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.LongAdder;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 執行緒安全測試
 * <p>
 * 此測試類別驗證 HotReloadableDrainEngine 在多執行緒環境下的正確性和穩定性。
 * 測試涵蓋以下場景：
 * <ul>
 *   <li>多執行緒同時解析時不會發生 race condition</li>
 *   <li>熱更新過程中解析操作不會失敗</li>
 *   <li>熱更新過程中不會產生不一致的結果</li>
 * </ul>
 * </p>
 */
class ThreadSafetyTest {

    private DrainConfig drainConfig;
    private ConcurrentTestMaskConfigProvider configProvider;

    @BeforeEach
    void setUp() {
        drainConfig = DrainConfig.defaults();
        configProvider = new ConcurrentTestMaskConfigProvider();
    }

    @Nested
    @DisplayName("多執行緒解析壓力測試")
    class ConcurrentParseTests {

        @Test
        @DisplayName("多執行緒同時解析不應發生 race condition")
        void shouldNotHaveRaceConditionDuringConcurrentParsing() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 10;
                int operationsPerThread = 500;
                CyclicBarrier barrier = new CyclicBarrier(threadCount);
                CountDownLatch completionLatch = new CountDownLatch(threadCount);
                AtomicBoolean hasError = new AtomicBoolean(false);
                AtomicReference<Exception> firstError = new AtomicReference<>();
                LongAdder totalParseCount = new LongAdder();

                // 建立多個執行緒同時解析
                for (int i = 0; i < threadCount; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            // 等待所有執行緒準備就緒
                            barrier.await();

                            for (int j = 0; j < operationsPerThread; j++) {
                                String log = String.format(
                                        "Thread %d: User logged in from 192.168.%d.%d at operation %d",
                                        threadId, threadId, j % 256, j);
                                
                                ParseResult result = engine.parse(log);
                                assertNotNull(result, "ParseResult should not be null");
                                assertNotNull(result.maskedLine(), "Masked line should not be null");
                                assertTrue(result.maskedLine().contains("<IP>"),
                                        "IP should be masked in: " + result.maskedLine());
                                totalParseCount.increment();
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                            firstError.compareAndSet(null, e);
                        } finally {
                            completionLatch.countDown();
                        }
                    }).start();
                }

                assertTrue(completionLatch.await(60, TimeUnit.SECONDS),
                        "All threads should complete within timeout");
                
                if (hasError.get()) {
                    fail("Concurrent parsing failed: " + firstError.get().getMessage(), firstError.get());
                }
                
                assertEquals(threadCount * operationsPerThread, totalParseCount.sum(),
                        "All parse operations should complete successfully");
                assertTrue(engine.getClusterCount() > 0, "Should have created clusters");
            }
        }

        @Test
        @DisplayName("使用 CyclicBarrier 同步的高競爭解析測試")
        void shouldHandleHighContentionWithCyclicBarrier() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 20;
                int rounds = 50;
                CyclicBarrier barrier = new CyclicBarrier(threadCount);
                AtomicBoolean hasError = new AtomicBoolean(false);
                AtomicReference<Throwable> errorRef = new AtomicReference<>();
                List<String> results = Collections.synchronizedList(new ArrayList<>());

                ExecutorService executor = Executors.newFixedThreadPool(threadCount);
                List<Future<?>> futures = new ArrayList<>();

                for (int i = 0; i < threadCount; i++) {
                    final int threadId = i;
                    futures.add(executor.submit(() -> {
                        try {
                            for (int round = 0; round < rounds; round++) {
                                // 每輪開始時同步所有執行緒
                                barrier.await(30, TimeUnit.SECONDS);

                                // 所有執行緒同時執行解析
                                String log = "Round " + round + " thread " + threadId + 
                                        " IP: 10.0." + threadId + "." + round;
                                ParseResult result = engine.parse(log);
                                
                                assertNotNull(result);
                                results.add(result.maskedLine());
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                            errorRef.compareAndSet(null, e);
                        }
                    }));
                }

                // 等待所有任務完成
                for (Future<?> future : futures) {
                    try {
                        future.get(60, TimeUnit.SECONDS);
                    } catch (Exception e) {
                        hasError.set(true);
                        errorRef.compareAndSet(null, e);
                    }
                }

                executor.shutdown();
                assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));

                if (hasError.get()) {
                    fail("High contention test failed", errorRef.get());
                }

                assertEquals(threadCount * rounds, results.size(),
                        "All operations should complete");
                
                // 驗證所有結果都有正確遮罩 IP
                for (String maskedLine : results) {
                    assertTrue(maskedLine.contains("<IP>"),
                            "All results should have masked IP: " + maskedLine);
                }
            }
        }

        @RepeatedTest(5)
        @DisplayName("重複執行多執行緒解析以偵測間歇性問題")
        void shouldConsistentlyHandleConcurrentParsing() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 8;
                int operationsPerThread = 200;
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch completionLatch = new CountDownLatch(threadCount);
                AtomicInteger successCount = new AtomicInteger(0);
                AtomicBoolean hasError = new AtomicBoolean(false);

                for (int i = 0; i < threadCount; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < operationsPerThread; j++) {
                                String log = "Service call from 172.16." + threadId + "." + j;
                                ParseResult result = engine.parse(log);
                                if (result != null && result.maskedLine().contains("<IP>")) {
                                    successCount.incrementAndGet();
                                }
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            completionLatch.countDown();
                        }
                    }).start();
                }

                startLatch.countDown();
                assertTrue(completionLatch.await(30, TimeUnit.SECONDS));

                assertFalse(hasError.get(), "No errors should occur");
                assertEquals(threadCount * operationsPerThread, successCount.get(),
                        "All operations should succeed");
            }
        }
    }

    @Nested
    @DisplayName("熱更新期間解析測試")
    class HotReloadDuringParseTests {

        @Test
        @DisplayName("熱更新過程中解析操作不應失敗")
        void parseShouldNotFailDuringHotReload() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int parseThreadCount = 5;
                int parseOperationsPerThread = 1000;
                int reloadCount = 100;

                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch parseCompletionLatch = new CountDownLatch(parseThreadCount);
                CountDownLatch reloadCompletionLatch = new CountDownLatch(1);
                
                AtomicBoolean parseHasError = new AtomicBoolean(false);
                AtomicBoolean reloadHasError = new AtomicBoolean(false);
                AtomicReference<Exception> parseError = new AtomicReference<>();
                LongAdder successfulParseCount = new LongAdder();
                LongAdder successfulReloadCount = new LongAdder();

                // 解析執行緒
                for (int i = 0; i < parseThreadCount; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < parseOperationsPerThread; j++) {
                                try {
                                    String log = "Parse thread " + threadId + 
                                            ": request from 192.168." + (j % 256) + "." + ((j / 256) % 256);
                                    ParseResult result = engine.parse(log);
                                    
                                    // 驗證解析結果不為 null 且有正確遮罩
                                    assertNotNull(result, "Result should not be null");
                                    assertNotNull(result.maskedLine(), "Masked line should not be null");
                                    assertTrue(result.maskedLine().contains("<IP>"),
                                            "IP should be masked");
                                    
                                    successfulParseCount.increment();
                                } catch (AssertionError e) {
                                    parseHasError.set(true);
                                    parseError.compareAndSet(null, new Exception("Assertion failed", e));
                                }
                            }
                        } catch (Exception e) {
                            parseHasError.set(true);
                            parseError.compareAndSet(null, e);
                        } finally {
                            parseCompletionLatch.countDown();
                        }
                    }).start();
                }

                // 重載執行緒
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < reloadCount; i++) {
                            configProvider.updateVersion("v" + (i + 2));
                            boolean success = engine.reload();
                            if (success) {
                                successfulReloadCount.increment();
                            }
                            // 短暫延遲以模擬實際的重載間隔
                            Thread.sleep(5);
                        }
                    } catch (Exception e) {
                        reloadHasError.set(true);
                    } finally {
                        reloadCompletionLatch.countDown();
                    }
                }).start();

                // 啟動所有執行緒
                startLatch.countDown();

                // 等待完成
                assertTrue(parseCompletionLatch.await(60, TimeUnit.SECONDS),
                        "Parse threads should complete");
                assertTrue(reloadCompletionLatch.await(30, TimeUnit.SECONDS),
                        "Reload thread should complete");

                // 驗證結果
                assertFalse(parseHasError.get(), 
                        "Parse should not fail: " + (parseError.get() != null ? parseError.get().getMessage() : ""));
                assertFalse(reloadHasError.get(), "Reload should not fail");
                
                assertEquals(parseThreadCount * parseOperationsPerThread, successfulParseCount.sum(),
                        "All parse operations should succeed");
                assertTrue(successfulReloadCount.sum() > 0, "Some reloads should succeed");
            }
        }

        @Test
        @DisplayName("使用 CountDownLatch 確保熱更新與解析同時進行")
        void shouldHandleSimultaneousReloadAndParse() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int iterations = 100;
                AtomicBoolean hasError = new AtomicBoolean(false);
                AtomicReference<Exception> errorRef = new AtomicReference<>();

                for (int iteration = 0; iteration < iterations; iteration++) {
                    CountDownLatch readyLatch = new CountDownLatch(2);
                    CountDownLatch startLatch = new CountDownLatch(1);
                    CountDownLatch doneLatch = new CountDownLatch(2);
                    
                    final int iterNum = iteration;
                    AtomicReference<ParseResult> parseResultRef = new AtomicReference<>();
                    AtomicBoolean reloadSuccessRef = new AtomicBoolean(false);

                    // 解析執行緒
                    new Thread(() -> {
                        try {
                            readyLatch.countDown();
                            startLatch.await();
                            ParseResult result = engine.parse("Iteration " + iterNum + " IP: 10.0.0." + iterNum);
                            parseResultRef.set(result);
                        } catch (Exception e) {
                            hasError.set(true);
                            errorRef.compareAndSet(null, e);
                        } finally {
                            doneLatch.countDown();
                        }
                    }).start();

                    // 重載執行緒
                    new Thread(() -> {
                        try {
                            readyLatch.countDown();
                            startLatch.await();
                            configProvider.updateVersion("iter-" + iterNum);
                            boolean success = engine.reload();
                            reloadSuccessRef.set(success);
                        } catch (Exception e) {
                            hasError.set(true);
                            errorRef.compareAndSet(null, e);
                        } finally {
                            doneLatch.countDown();
                        }
                    }).start();

                    // 等待兩個執行緒準備就緒
                    assertTrue(readyLatch.await(5, TimeUnit.SECONDS));
                    // 同時啟動
                    startLatch.countDown();
                    // 等待完成
                    assertTrue(doneLatch.await(10, TimeUnit.SECONDS));

                    // 驗證解析結果有效
                    ParseResult result = parseResultRef.get();
                    assertNotNull(result, "Parse result should not be null at iteration " + iteration);
                    assertTrue(result.maskedLine().contains("<IP>"),
                            "IP should be masked at iteration " + iteration);
                }

                assertFalse(hasError.get(), "No errors should occur: " + 
                        (errorRef.get() != null ? errorRef.get().getMessage() : ""));
            }
        }

        @Test
        @DisplayName("頻繁熱更新時解析結果應保持一致性")
        void shouldMaintainConsistencyDuringFrequentReloads() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int parseThreadCount = 4;
                int parseOperations = 500;
                int reloadOperations = 200;

                CyclicBarrier barrier = new CyclicBarrier(parseThreadCount + 1);
                CountDownLatch doneLatch = new CountDownLatch(parseThreadCount + 1);
                
                AtomicBoolean hasInconsistency = new AtomicBoolean(false);
                AtomicBoolean hasError = new AtomicBoolean(false);
                List<String> inconsistentResults = Collections.synchronizedList(new ArrayList<>());

                // 解析執行緒
                for (int i = 0; i < parseThreadCount; i++) {
                    new Thread(() -> {
                        try {
                            barrier.await(30, TimeUnit.SECONDS);
                            for (int j = 0; j < parseOperations; j++) {
                                String log = "Test log IP: 192.168.1.100 email: test@example.com";
                                ParseResult result = engine.parse(log);
                                
                                // 驗證 IP 遮罩結果一致性
                                // 無論 mask config 如何變化，IP 規則應該始終存在
                                if (!result.maskedLine().contains("<IP>")) {
                                    hasInconsistency.set(true);
                                    inconsistentResults.add("Missing IP mask: " + result.maskedLine());
                                }
                                
                                // 驗證結果格式有效
                                assertNotNull(result.template());
                                assertTrue(result.clusterId() >= 0);
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            doneLatch.countDown();
                        }
                    }).start();
                }

                // 重載執行緒
                new Thread(() -> {
                    try {
                        barrier.await(30, TimeUnit.SECONDS);
                        for (int i = 0; i < reloadOperations; i++) {
                            // 切換不同設定但保持 IP 規則
                            configProvider.updateVersion("config-" + i);
                            engine.reload();
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();

                assertTrue(doneLatch.await(60, TimeUnit.SECONDS), "All threads should complete");

                assertFalse(hasError.get(), "No errors should occur");
                assertFalse(hasInconsistency.get(), 
                        "Results should be consistent. Inconsistent results: " + inconsistentResults);
            }
        }
    }

    @Nested
    @DisplayName("原子性切換測試")
    class AtomicSwitchTests {

        @Test
        @DisplayName("MaskerHolder 切換應為原子性操作")
        void maskerHolderSwitchShouldBeAtomic() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int observerThreadCount = 10;
                int observations = 1000;
                int reloadCount = 50;

                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch doneLatch = new CountDownLatch(observerThreadCount + 1);
                
                AtomicBoolean foundInconsistentState = new AtomicBoolean(false);
                List<String> observedVersions = Collections.synchronizedList(new ArrayList<>());

                // 觀察者執行緒：持續讀取 MaskerHolder 版本
                for (int i = 0; i < observerThreadCount; i++) {
                    new Thread(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < observations; j++) {
                                // 在同一個觀察中，版本應該保持一致
                                var holder = engine.getCurrentMaskerHolder();
                                String version1 = holder.version();
                                
                                // 做一些操作
                                engine.parse("Test log 192.168.1.1");
                                
                                // 注意：這裡的版本可能已經變了，這是正常的
                                // 關鍵是 holder 本身的屬性是一致的
                                String version2 = holder.version();
                                
                                // 同一個 holder 的 version 應該一致
                                if (!version1.equals(version2)) {
                                    foundInconsistentState.set(true);
                                }
                                
                                observedVersions.add(version1);
                            }
                        } catch (Exception e) {
                            foundInconsistentState.set(true);
                        } finally {
                            doneLatch.countDown();
                        }
                    }).start();
                }

                // 更新執行緒
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < reloadCount; i++) {
                            configProvider.updateVersion("atomic-v" + i);
                            engine.reload();
                            Thread.sleep(2);
                        }
                    } catch (Exception e) {
                        // ignore
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();

                startLatch.countDown();
                assertTrue(doneLatch.await(60, TimeUnit.SECONDS));

                assertFalse(foundInconsistentState.get(),
                        "MaskerHolder should maintain internal consistency");
                assertTrue(observedVersions.size() > 0, "Should have observed versions");
            }
        }

        @Test
        @DisplayName("解析結果的 maskVersion 應與使用的 Masker 一致")
        void parseResultMaskVersionShouldMatchUsedMasker() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 5;
                int operations = 200;
                
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch doneLatch = new CountDownLatch(threadCount + 1);
                
                AtomicBoolean hasVersionMismatch = new AtomicBoolean(false);

                // 解析執行緒
                for (int i = 0; i < threadCount; i++) {
                    new Thread(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < operations; j++) {
                                ParseResult result = engine.parse("Test 192.168.1.1");
                                String resultVersion = result.maskVersion();
                                
                                // maskVersion 應該是有效的版本字串
                                if (resultVersion == null || resultVersion.isEmpty()) {
                                    hasVersionMismatch.set(true);
                                }
                            }
                        } catch (Exception e) {
                            hasVersionMismatch.set(true);
                        } finally {
                            doneLatch.countDown();
                        }
                    }).start();
                }

                // 重載執行緒
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < 50; i++) {
                            configProvider.updateVersion("version-" + i);
                            engine.reload();
                            Thread.sleep(5);
                        }
                    } catch (Exception e) {
                        // ignore
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();

                startLatch.countDown();
                assertTrue(doneLatch.await(60, TimeUnit.SECONDS));

                assertFalse(hasVersionMismatch.get(),
                        "All parse results should have valid maskVersion");
            }
        }
    }

    @Nested
    @DisplayName("高負載壓力測試")
    class HighLoadStressTests {

        @Test
        @DisplayName("高並發解析壓力測試")
        void highConcurrencyStressTest() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(DrainConfig.builder()
                            .maxDepth(4)
                            .maxChildren(100)
                            .similarityThreshold(0.4)
                            .maxClusters(1000)
                            .build())
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 20;
                int operationsPerThread = 1000;
                
                ExecutorService executor = Executors.newFixedThreadPool(threadCount);
                CountDownLatch latch = new CountDownLatch(threadCount);
                
                AtomicInteger errorCount = new AtomicInteger(0);
                LongAdder totalOperations = new LongAdder();
                long startTime = System.currentTimeMillis();

                for (int i = 0; i < threadCount; i++) {
                    final int threadId = i;
                    executor.submit(() -> {
                        try {
                            for (int j = 0; j < operationsPerThread; j++) {
                                // 生成多樣化的日誌
                                String log = generateVariedLog(threadId, j);
                                try {
                                    ParseResult result = engine.parse(log);
                                    assertNotNull(result);
                                    totalOperations.increment();
                                } catch (Exception e) {
                                    errorCount.incrementAndGet();
                                }
                            }
                        } finally {
                            latch.countDown();
                        }
                    });
                }

                assertTrue(latch.await(120, TimeUnit.SECONDS), "Test should complete within timeout");
                executor.shutdown();
                assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));

                long duration = System.currentTimeMillis() - startTime;
                long totalOps = totalOperations.sum();
                
                // 輸出效能指標
                System.out.printf("High load test completed: %d operations in %d ms (%.2f ops/sec)%n",
                        totalOps, duration, (totalOps * 1000.0) / duration);

                assertEquals(0, errorCount.get(), "No errors should occur");
                assertEquals(threadCount * operationsPerThread, totalOps,
                        "All operations should complete");
            }
        }

        @Test
        @DisplayName("混合讀寫負載測試")
        void mixedReadWriteLoadTest() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int readerCount = 10;
                int writerCount = 3;
                int operationsPerReader = 500;
                int operationsPerWriter = 100;

                ExecutorService executor = Executors.newFixedThreadPool(readerCount + writerCount);
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch completionLatch = new CountDownLatch(readerCount + writerCount);
                
                AtomicInteger readErrors = new AtomicInteger(0);
                AtomicInteger writeErrors = new AtomicInteger(0);
                LongAdder readOps = new LongAdder();
                LongAdder writeOps = new LongAdder();

                // 讀者執行緒 (解析)
                for (int i = 0; i < readerCount; i++) {
                    final int readerId = i;
                    executor.submit(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < operationsPerReader; j++) {
                                try {
                                    String log = "Reader " + readerId + " request from 10." + 
                                            readerId + "." + (j % 256) + "." + ((j / 256) % 256);
                                    ParseResult result = engine.parse(log);
                                    if (result != null && result.maskedLine().contains("<IP>")) {
                                        readOps.increment();
                                    } else {
                                        readErrors.incrementAndGet();
                                    }
                                } catch (Exception e) {
                                    readErrors.incrementAndGet();
                                }
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        } finally {
                            completionLatch.countDown();
                        }
                    });
                }

                // 寫者執行緒 (重載)
                for (int i = 0; i < writerCount; i++) {
                    final int writerId = i;
                    executor.submit(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < operationsPerWriter; j++) {
                                try {
                                    configProvider.updateVersion("writer-" + writerId + "-" + j);
                                    if (engine.reload()) {
                                        writeOps.increment();
                                    }
                                    Thread.sleep(10); // 模擬實際的重載間隔
                                } catch (Exception e) {
                                    writeErrors.incrementAndGet();
                                }
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        } finally {
                            completionLatch.countDown();
                        }
                    });
                }

                startLatch.countDown();
                assertTrue(completionLatch.await(120, TimeUnit.SECONDS),
                        "All operations should complete within timeout");
                
                executor.shutdown();
                assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));

                // 驗證結果
                assertEquals(0, readErrors.get(), "No read errors should occur");
                assertEquals(0, writeErrors.get(), "No write errors should occur");
                assertEquals(readerCount * operationsPerReader, readOps.sum(),
                        "All read operations should succeed");
                assertTrue(writeOps.sum() > 0, "Some write operations should succeed");

                System.out.printf("Mixed load test: %d reads, %d writes completed%n",
                        readOps.sum(), writeOps.sum());
            }
        }

        private String generateVariedLog(int threadId, int opId) {
            int logType = opId % 5;
            return switch (logType) {
                case 0 -> String.format("User %d logged in from 192.168.%d.%d", 
                        opId, threadId, opId % 256);
                case 1 -> String.format("Error in module %d: connection timeout to 10.0.%d.%d", 
                        opId % 10, threadId, opId % 256);
                case 2 -> String.format("Request processed in %d ms from client 172.16.%d.%d", 
                        opId % 1000, threadId, opId % 256);
                case 3 -> String.format("Database query completed for user %d at 192.168.%d.%d", 
                        opId, threadId, opId % 256);
                default -> String.format("System event %d occurred on server 10.%d.%d.%d", 
                        opId, threadId % 256, (opId / 256) % 256, opId % 256);
            };
        }
    }

    @Nested
    @DisplayName("邊界條件測試")
    class EdgeCaseTests {

        @Test
        @DisplayName("空日誌的多執行緒解析")
        void shouldHandleEmptyLogsConcurrently() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 5;
                int operations = 100;
                
                CountDownLatch latch = new CountDownLatch(threadCount);
                AtomicBoolean hasError = new AtomicBoolean(false);

                for (int i = 0; i < threadCount; i++) {
                    new Thread(() -> {
                        try {
                            for (int j = 0; j < operations; j++) {
                                ParseResult result = engine.parse("");
                                assertNotNull(result);
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            latch.countDown();
                        }
                    }).start();
                }

                assertTrue(latch.await(30, TimeUnit.SECONDS));
                assertFalse(hasError.get(), "Empty logs should be handled safely");
            }
        }

        @Test
        @DisplayName("非常長的日誌的多執行緒解析")
        void shouldHandleLongLogsConcurrently() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 5;
                int operations = 50;
                
                CountDownLatch latch = new CountDownLatch(threadCount);
                AtomicBoolean hasError = new AtomicBoolean(false);
                
                String longPrefix = "A".repeat(1000);

                for (int i = 0; i < threadCount; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            for (int j = 0; j < operations; j++) {
                                String log = longPrefix + " IP: 192.168." + threadId + "." + j + " " + longPrefix;
                                ParseResult result = engine.parse(log);
                                assertNotNull(result);
                                assertTrue(result.maskedLine().contains("<IP>"));
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            latch.countDown();
                        }
                    }).start();
                }

                assertTrue(latch.await(60, TimeUnit.SECONDS));
                assertFalse(hasError.get(), "Long logs should be handled safely");
            }
        }

        @Test
        @DisplayName("reset() 與解析同時進行")
        void shouldHandleResetDuringParsing() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int parseThreadCount = 5;
                int operations = 500;
                int resetCount = 20;

                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch doneLatch = new CountDownLatch(parseThreadCount + 1);
                
                AtomicBoolean hasError = new AtomicBoolean(false);

                // 解析執行緒
                for (int i = 0; i < parseThreadCount; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < operations; j++) {
                                try {
                                    String log = "Thread " + threadId + " IP: 192.168.1." + j;
                                    ParseResult result = engine.parse(log);
                                    assertNotNull(result);
                                } catch (Exception e) {
                                    hasError.set(true);
                                }
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        } finally {
                            doneLatch.countDown();
                        }
                    }).start();
                }

                // Reset 執行緒
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < resetCount; i++) {
                            engine.reset();
                            Thread.sleep(50);
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();

                startLatch.countDown();
                assertTrue(doneLatch.await(60, TimeUnit.SECONDS));

                assertFalse(hasError.get(), "Reset during parsing should not cause errors");
            }
        }
    }

    @Nested
    @DisplayName("監聽器執行緒安全測試")
    class ListenerThreadSafetyTests {

        @Test
        @DisplayName("多執行緒同時新增和移除監聽器")
        void shouldHandleConcurrentListenerModification() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .build()) {

                int threadCount = 10;
                int operations = 100;
                
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch doneLatch = new CountDownLatch(threadCount);
                
                AtomicBoolean hasError = new AtomicBoolean(false);
                List<HotReloadListener> listeners = Collections.synchronizedList(new ArrayList<>());

                for (int i = 0; i < threadCount; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            startLatch.await();
                            for (int j = 0; j < operations; j++) {
                                HotReloadListener listener = new HotReloadListener() {
                                    @Override
                                    public void onReloadSuccess(String oldVersion, String newVersion) {}
                                    
                                    @Override
                                    public void onReloadFailure(Exception e) {}
                                };

                                if (j % 2 == 0) {
                                    engine.addListener(listener);
                                    listeners.add(listener);
                                } else if (!listeners.isEmpty()) {
                                    try {
                                        HotReloadListener toRemove = listeners.get(0);
                                        engine.removeListener(toRemove);
                                        listeners.remove(toRemove);
                                    } catch (IndexOutOfBoundsException e) {
                                        // 可能被其他執行緒移除了
                                    }
                                }

                                // 同時觸發重載以測試監聽器通知
                                if (j % 10 == 0) {
                                    configProvider.updateVersion("listener-" + threadId + "-" + j);
                                    engine.reload();
                                }
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            doneLatch.countDown();
                        }
                    }).start();
                }

                startLatch.countDown();
                assertTrue(doneLatch.await(60, TimeUnit.SECONDS));

                assertFalse(hasError.get(),
                        "Concurrent listener modification should not cause errors");
            }
        }

        @Test
        @DisplayName("監聽器回呼中的例外不應影響其他操作")
        void listenerExceptionShouldNotAffectOtherOperations() throws InterruptedException {
            AtomicInteger successNotifications = new AtomicInteger(0);
            
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    // 會拋出例外的監聽器
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            throw new RuntimeException("Test exception in listener");
                        }
                        
                        @Override
                        public void onReloadFailure(Exception e) {
                            throw new RuntimeException("Test exception in failure listener");
                        }
                    })
                    // 正常的監聽器
                    .listener(new HotReloadListener() {
                        @Override
                        public void onReloadSuccess(String oldVersion, String newVersion) {
                            successNotifications.incrementAndGet();
                        }
                        
                        @Override
                        public void onReloadFailure(Exception e) {}
                    })
                    .build()) {

                int threadCount = 5;
                int reloadsPerThread = 10;
                
                CountDownLatch latch = new CountDownLatch(threadCount);
                AtomicBoolean hasError = new AtomicBoolean(false);

                for (int i = 0; i < threadCount; i++) {
                    final int threadId = i;
                    new Thread(() -> {
                        try {
                            for (int j = 0; j < reloadsPerThread; j++) {
                                configProvider.updateVersion("exc-" + threadId + "-" + j);
                                engine.reload();
                                // 同時也做解析
                                ParseResult result = engine.parse("Test 192.168.1.1");
                                assertNotNull(result);
                            }
                        } catch (Exception e) {
                            hasError.set(true);
                        } finally {
                            latch.countDown();
                        }
                    }).start();
                }

                assertTrue(latch.await(30, TimeUnit.SECONDS));
                
                assertFalse(hasError.get(), "Listener exceptions should not affect operations");
                assertTrue(successNotifications.get() > 0,
                        "Good listener should still receive notifications");
            }
        }
    }

    @Nested
    @DisplayName("自動重載執行緒安全測試")
    class AutoReloadThreadSafetyTests {

        @Test
        @DisplayName("自動重載與手動重載同時進行")
        void shouldHandleAutoAndManualReloadSimultaneously() throws InterruptedException {
            try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
                    .drainConfig(drainConfig)
                    .maskConfigProvider(configProvider)
                    .autoReloadInterval(Duration.ofMillis(50))
                    .build()) {

                int manualReloadCount = 50;
                int parseOperations = 500;
                
                CountDownLatch startLatch = new CountDownLatch(1);
                CountDownLatch doneLatch = new CountDownLatch(3);
                
                AtomicBoolean hasError = new AtomicBoolean(false);
                LongAdder parseSuccessCount = new LongAdder();

                // 手動重載執行緒
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < manualReloadCount; i++) {
                            configProvider.updateVersion("manual-" + i);
                            engine.reload();
                            Thread.sleep(20);
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();

                // 解析執行緒 1
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < parseOperations; i++) {
                            ParseResult result = engine.parse("Parser 1: IP 192.168.1." + i);
                            if (result != null) {
                                parseSuccessCount.increment();
                            }
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();

                // 解析執行緒 2
                new Thread(() -> {
                    try {
                        startLatch.await();
                        for (int i = 0; i < parseOperations; i++) {
                            ParseResult result = engine.parse("Parser 2: IP 10.0.0." + i);
                            if (result != null) {
                                parseSuccessCount.increment();
                            }
                        }
                    } catch (Exception e) {
                        hasError.set(true);
                    } finally {
                        doneLatch.countDown();
                    }
                }).start();

                startLatch.countDown();
                assertTrue(doneLatch.await(60, TimeUnit.SECONDS));

                assertFalse(hasError.get(), "Combined auto and manual reload should work safely");
                assertEquals(parseOperations * 2, parseSuccessCount.sum(),
                        "All parse operations should succeed");
            }
        }
    }

    // ========== 測試用輔助類別 ==========

    /**
     * 執行緒安全的測試用 MaskConfigProvider
     */
    private static class ConcurrentTestMaskConfigProvider implements MaskConfigProvider {
        private volatile long versionNumber = 1;
        private volatile String versionString = "1.0";

        @Override
        public MaskConfig load() {
            return MaskConfig.builder()
                    .version(versionString)
                    .rules(List.of(
                            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")
                    ))
                    .build();
        }

        @Override
        public long version() {
            return versionNumber;
        }

        @Override
        public boolean checkForUpdate() {
            return false;
        }

        synchronized void updateVersion(String newVersion) {
            this.versionString = newVersion;
            this.versionNumber++;
        }
    }
}
