package com.cht.drain4j.core;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * InMemoryMetrics 類別的單元測試。
 */
@DisplayName("InMemoryMetrics")
class InMemoryMetricsTest {

    private InMemoryMetrics metrics;

    @BeforeEach
    void setUp() {
        metrics = new InMemoryMetrics();
    }

    @Nested
    @DisplayName("建構子")
    class ConstructorTests {

        @Test
        @DisplayName("新建實例所有計數器應為零")
        void shouldInitializeWithZeroCounters() {
            assertEquals(0, metrics.getTotalParses());
            assertEquals(0, metrics.getNewClusters());
            assertEquals(0, metrics.getMatchedClusters());
            assertEquals(0, metrics.getEvictions());
            assertEquals(0, metrics.getTotalParseTimeNanos());
            assertEquals(0, metrics.getTotalMaskTimeNanos());
            assertEquals(0, metrics.getCurrentClusterCount());
            assertEquals(0, metrics.getAverageParseTimeNanos());
        }

        @Test
        @DisplayName("應實作 DrainMetrics 介面")
        void shouldImplementDrainMetrics() {
            assertInstanceOf(DrainMetrics.class, metrics);
        }
    }

    @Nested
    @DisplayName("recordParse 方法")
    class RecordParseTests {

        @Test
        @DisplayName("記錄新叢集時應增加 newClusters 計數")
        void shouldIncrementNewClustersWhenIsNewClusterTrue() {
            metrics.recordParse(1000L, true);

            assertEquals(1, metrics.getTotalParses());
            assertEquals(1, metrics.getNewClusters());
            assertEquals(0, metrics.getMatchedClusters());
        }

        @Test
        @DisplayName("記錄匹配叢集時應增加 matchedClusters 計數")
        void shouldIncrementMatchedClustersWhenIsNewClusterFalse() {
            metrics.recordParse(1000L, false);

            assertEquals(1, metrics.getTotalParses());
            assertEquals(0, metrics.getNewClusters());
            assertEquals(1, metrics.getMatchedClusters());
        }

        @Test
        @DisplayName("應累加解析時間")
        void shouldAccumulateParseTime() {
            metrics.recordParse(100L, true);
            metrics.recordParse(200L, false);
            metrics.recordParse(300L, true);

            assertEquals(600L, metrics.getTotalParseTimeNanos());
        }

        @Test
        @DisplayName("多次記錄應正確累計")
        void shouldAccumulateMultipleRecords() {
            metrics.recordParse(100L, true);
            metrics.recordParse(200L, false);
            metrics.recordParse(300L, true);
            metrics.recordParse(400L, false);

            assertEquals(4, metrics.getTotalParses());
            assertEquals(2, metrics.getNewClusters());
            assertEquals(2, metrics.getMatchedClusters());
            assertEquals(1000L, metrics.getTotalParseTimeNanos());
        }
    }

    @Nested
    @DisplayName("recordMask 方法")
    class RecordMaskTests {

        @Test
        @DisplayName("應累加遮罩時間")
        void shouldAccumulateMaskTime() {
            metrics.recordMask(100L);
            metrics.recordMask(200L);
            metrics.recordMask(300L);

            assertEquals(600L, metrics.getTotalMaskTimeNanos());
        }

        @Test
        @DisplayName("遮罩時間不應影響其他計數器")
        void shouldNotAffectOtherCounters() {
            metrics.recordMask(1000L);

            assertEquals(0, metrics.getTotalParses());
            assertEquals(0, metrics.getNewClusters());
            assertEquals(0, metrics.getMatchedClusters());
            assertEquals(0, metrics.getEvictions());
        }
    }

    @Nested
    @DisplayName("recordEviction 方法")
    class RecordEvictionTests {

        @Test
        @DisplayName("應增加驅逐計數")
        void shouldIncrementEvictionCount() {
            metrics.recordEviction();

            assertEquals(1, metrics.getEvictions());
        }

        @Test
        @DisplayName("多次呼叫應正確累計")
        void shouldAccumulateMultipleEvictions() {
            for (int i = 0; i < 100; i++) {
                metrics.recordEviction();
            }

            assertEquals(100, metrics.getEvictions());
        }
    }

    @Nested
    @DisplayName("updateClusterCount 方法")
    class UpdateClusterCountTests {

        @Test
        @DisplayName("應設定叢集數量")
        void shouldSetClusterCount() {
            metrics.updateClusterCount(50);

            assertEquals(50, metrics.getCurrentClusterCount());
        }

        @Test
        @DisplayName("應覆蓋先前的值")
        void shouldOverwritePreviousValue() {
            metrics.updateClusterCount(50);
            metrics.updateClusterCount(100);
            metrics.updateClusterCount(25);

            assertEquals(25, metrics.getCurrentClusterCount());
        }

        @Test
        @DisplayName("應支援設定為零")
        void shouldSupportZero() {
            metrics.updateClusterCount(100);
            metrics.updateClusterCount(0);

            assertEquals(0, metrics.getCurrentClusterCount());
        }
    }

    @Nested
    @DisplayName("getAverageParseTimeNanos 方法")
    class GetAverageParseTimeNanosTests {

        @Test
        @DisplayName("無解析記錄時應回傳零")
        void shouldReturnZeroWhenNoParses() {
            assertEquals(0, metrics.getAverageParseTimeNanos());
        }

        @Test
        @DisplayName("應正確計算平均值")
        void shouldCalculateAverageCorrectly() {
            metrics.recordParse(100L, true);
            metrics.recordParse(200L, false);
            metrics.recordParse(300L, true);

            // (100 + 200 + 300) / 3 = 200
            assertEquals(200L, metrics.getAverageParseTimeNanos());
        }

        @Test
        @DisplayName("單次解析時平均值應等於該次時間")
        void shouldReturnSingleValueForSingleParse() {
            metrics.recordParse(500L, true);

            assertEquals(500L, metrics.getAverageParseTimeNanos());
        }

        @Test
        @DisplayName("應處理整數除法截斷")
        void shouldHandleIntegerDivisionTruncation() {
            metrics.recordParse(100L, true);
            metrics.recordParse(100L, false);
            metrics.recordParse(100L, true);

            // 300 / 3 = 100 (精確)
            assertEquals(100L, metrics.getAverageParseTimeNanos());

            metrics.recordParse(1L, false);
            // 301 / 4 = 75 (截斷)
            assertEquals(75L, metrics.getAverageParseTimeNanos());
        }
    }

    @Nested
    @DisplayName("snapshot 方法")
    class SnapshotTests {

        @Test
        @DisplayName("應回傳非 null 快照")
        void shouldReturnNonNullSnapshot() {
            assertNotNull(metrics.snapshot());
        }

        @Test
        @DisplayName("快照應包含所有指標值")
        void shouldContainAllMetricValues() {
            metrics.recordParse(100L, true);
            metrics.recordParse(200L, false);
            metrics.recordParse(300L, true);
            metrics.recordEviction();
            metrics.recordEviction();
            metrics.updateClusterCount(42);

            InMemoryMetrics.MetricsSnapshot snapshot = metrics.snapshot();

            assertEquals(3, snapshot.totalParses());
            assertEquals(2, snapshot.newClusters());
            assertEquals(1, snapshot.matchedClusters());
            assertEquals(2, snapshot.evictions());
            assertEquals(200L, snapshot.avgParseTimeNanos()); // (100+200+300)/3
            assertEquals(42, snapshot.currentClusterCount());
        }

        @Test
        @DisplayName("空指標快照應全為零")
        void shouldReturnZerosForEmptyMetrics() {
            InMemoryMetrics.MetricsSnapshot snapshot = metrics.snapshot();

            assertEquals(0, snapshot.totalParses());
            assertEquals(0, snapshot.newClusters());
            assertEquals(0, snapshot.matchedClusters());
            assertEquals(0, snapshot.evictions());
            assertEquals(0, snapshot.avgParseTimeNanos());
            assertEquals(0, snapshot.currentClusterCount());
        }

        @Test
        @DisplayName("快照應為不可變的")
        void shouldBeImmutable() {
            metrics.recordParse(100L, true);
            InMemoryMetrics.MetricsSnapshot snapshot = metrics.snapshot();

            // 修改指標後，快照應保持不變
            metrics.recordParse(200L, false);

            assertEquals(1, snapshot.totalParses());
            assertEquals(1, snapshot.newClusters());
            assertEquals(0, snapshot.matchedClusters());
        }
    }

    @Nested
    @DisplayName("執行緒安全性")
    class ThreadSafetyTests {

        @Test
        @DisplayName("多執行緒並發記錄應正確累計")
        void shouldHandleConcurrentRecords() throws InterruptedException {
            int threadCount = 10;
            int recordsPerThread = 1000;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);

            for (int t = 0; t < threadCount; t++) {
                final int threadId = t;
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < recordsPerThread; i++) {
                            metrics.recordParse(100L, threadId % 2 == 0);
                            metrics.recordMask(50L);
                            if (i % 100 == 0) {
                                metrics.recordEviction();
                            }
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(10, TimeUnit.SECONDS);
            executor.shutdown();

            int expectedTotalParses = threadCount * recordsPerThread;
            int expectedNewClusters = (threadCount / 2) * recordsPerThread; // 偶數執行緒
            int expectedMatchedClusters = (threadCount - threadCount / 2) * recordsPerThread; // 奇數執行緒
            int expectedEvictions = threadCount * (recordsPerThread / 100);

            assertEquals(expectedTotalParses, metrics.getTotalParses());
            assertEquals(expectedNewClusters, metrics.getNewClusters());
            assertEquals(expectedMatchedClusters, metrics.getMatchedClusters());
            assertEquals(expectedEvictions, metrics.getEvictions());
            assertEquals(expectedTotalParses * 100L, metrics.getTotalParseTimeNanos());
            assertEquals(expectedTotalParses * 50L, metrics.getTotalMaskTimeNanos());
        }

        @Test
        @DisplayName("並發更新叢集數量應正確")
        void shouldHandleConcurrentClusterCountUpdates() throws InterruptedException {
            int threadCount = 10;
            int updatesPerThread = 100;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);

            for (int t = 0; t < threadCount; t++) {
                final int finalValue = t;
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < updatesPerThread; i++) {
                            metrics.updateClusterCount(finalValue * 100 + i);
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(10, TimeUnit.SECONDS);
            executor.shutdown();

            // 叢集數量應為最後一次更新的值（具體值不確定，但應在有效範圍內）
            long finalCount = metrics.getCurrentClusterCount();
            assertTrue(finalCount >= 0 && finalCount < threadCount * 100 + updatesPerThread,
                    "Cluster count should be within valid range: " + finalCount);
        }
    }

    @Nested
    @DisplayName("Getter 方法")
    class GetterTests {

        @Test
        @DisplayName("所有 getter 方法應在初始狀態回傳零")
        void allGettersShouldReturnZeroInitially() {
            assertEquals(0, metrics.getTotalParses());
            assertEquals(0, metrics.getNewClusters());
            assertEquals(0, metrics.getMatchedClusters());
            assertEquals(0, metrics.getEvictions());
            assertEquals(0, metrics.getTotalParseTimeNanos());
            assertEquals(0, metrics.getTotalMaskTimeNanos());
            assertEquals(0, metrics.getCurrentClusterCount());
            assertEquals(0, metrics.getAverageParseTimeNanos());
        }

        @Test
        @DisplayName("getter 方法應回傳正確的累計值")
        void gettersShouldReturnCorrectAccumulatedValues() {
            // 執行各種操作
            metrics.recordParse(100L, true);
            metrics.recordParse(200L, true);
            metrics.recordParse(300L, false);
            metrics.recordMask(50L);
            metrics.recordMask(150L);
            metrics.recordEviction();
            metrics.updateClusterCount(99);

            assertEquals(3, metrics.getTotalParses());
            assertEquals(2, metrics.getNewClusters());
            assertEquals(1, metrics.getMatchedClusters());
            assertEquals(1, metrics.getEvictions());
            assertEquals(600L, metrics.getTotalParseTimeNanos());
            assertEquals(200L, metrics.getTotalMaskTimeNanos());
            assertEquals(99, metrics.getCurrentClusterCount());
            assertEquals(200L, metrics.getAverageParseTimeNanos()); // 600 / 3
        }
    }

    @Nested
    @DisplayName("MetricsSnapshot record")
    class MetricsSnapshotTests {

        @Test
        @DisplayName("record 應提供所有 accessor 方法")
        void shouldProvideAllAccessors() {
            InMemoryMetrics.MetricsSnapshot snapshot = new InMemoryMetrics.MetricsSnapshot(
                    10, 5, 5, 2, 100L, 50
            );

            assertEquals(10, snapshot.totalParses());
            assertEquals(5, snapshot.newClusters());
            assertEquals(5, snapshot.matchedClusters());
            assertEquals(2, snapshot.evictions());
            assertEquals(100L, snapshot.avgParseTimeNanos());
            assertEquals(50, snapshot.currentClusterCount());
        }

        @Test
        @DisplayName("相同值的 record 應相等")
        void recordsWithSameValuesShouldBeEqual() {
            InMemoryMetrics.MetricsSnapshot snapshot1 = new InMemoryMetrics.MetricsSnapshot(
                    10, 5, 5, 2, 100L, 50
            );
            InMemoryMetrics.MetricsSnapshot snapshot2 = new InMemoryMetrics.MetricsSnapshot(
                    10, 5, 5, 2, 100L, 50
            );

            assertEquals(snapshot1, snapshot2);
            assertEquals(snapshot1.hashCode(), snapshot2.hashCode());
        }

        @Test
        @DisplayName("不同值的 record 應不相等")
        void recordsWithDifferentValuesShouldNotBeEqual() {
            InMemoryMetrics.MetricsSnapshot snapshot1 = new InMemoryMetrics.MetricsSnapshot(
                    10, 5, 5, 2, 100L, 50
            );
            InMemoryMetrics.MetricsSnapshot snapshot2 = new InMemoryMetrics.MetricsSnapshot(
                    10, 5, 5, 2, 100L, 51
            );

            assertNotEquals(snapshot1, snapshot2);
        }

        @Test
        @DisplayName("toString 應包含所有欄位")
        void toStringShouldContainAllFields() {
            InMemoryMetrics.MetricsSnapshot snapshot = new InMemoryMetrics.MetricsSnapshot(
                    10, 5, 5, 2, 100L, 50
            );

            String str = snapshot.toString();
            assertTrue(str.contains("totalParses"));
            assertTrue(str.contains("newClusters"));
            assertTrue(str.contains("matchedClusters"));
            assertTrue(str.contains("evictions"));
            assertTrue(str.contains("avgParseTimeNanos"));
            assertTrue(str.contains("currentClusterCount"));
        }
    }

    @Nested
    @DisplayName("NoopMetrics")
    class NoopMetricsTests {

        @Test
        @DisplayName("noop() 應回傳非 null 實例")
        void noopShouldReturnNonNullInstance() {
            DrainMetrics noopMetrics = DrainMetrics.noop();
            assertNotNull(noopMetrics);
        }

        @Test
        @DisplayName("noop() 應回傳相同的單例實例")
        void noopShouldReturnSameInstance() {
            DrainMetrics noop1 = DrainMetrics.noop();
            DrainMetrics noop2 = DrainMetrics.noop();
            assertSame(noop1, noop2);
        }

        @Test
        @DisplayName("recordParse 不應拋出異常")
        void recordParseShouldNotThrow() {
            DrainMetrics noopMetrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> noopMetrics.recordParse(1000L, true));
            assertDoesNotThrow(() -> noopMetrics.recordParse(0L, false));
            assertDoesNotThrow(() -> noopMetrics.recordParse(Long.MAX_VALUE, true));
        }

        @Test
        @DisplayName("recordMask 不應拋出異常")
        void recordMaskShouldNotThrow() {
            DrainMetrics noopMetrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> noopMetrics.recordMask(1000L));
            assertDoesNotThrow(() -> noopMetrics.recordMask(0L));
            assertDoesNotThrow(() -> noopMetrics.recordMask(Long.MAX_VALUE));
        }

        @Test
        @DisplayName("recordEviction 不應拋出異常")
        void recordEvictionShouldNotThrow() {
            DrainMetrics noopMetrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> noopMetrics.recordEviction());
            // 多次呼叫也不應拋出異常
            for (int i = 0; i < 100; i++) {
                assertDoesNotThrow(() -> noopMetrics.recordEviction());
            }
        }

        @Test
        @DisplayName("updateClusterCount 不應拋出異常")
        void updateClusterCountShouldNotThrow() {
            DrainMetrics noopMetrics = DrainMetrics.noop();
            assertDoesNotThrow(() -> noopMetrics.updateClusterCount(0));
            assertDoesNotThrow(() -> noopMetrics.updateClusterCount(100));
            assertDoesNotThrow(() -> noopMetrics.updateClusterCount(Integer.MAX_VALUE));
        }

        @Test
        @DisplayName("所有操作在多執行緒環境下不應拋出異常")
        void shouldBeThreadSafe() throws InterruptedException {
            DrainMetrics noopMetrics = DrainMetrics.noop();
            int threadCount = 10;
            int operationsPerThread = 1000;
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            CountDownLatch latch = new CountDownLatch(threadCount);

            for (int t = 0; t < threadCount; t++) {
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < operationsPerThread; i++) {
                            noopMetrics.recordParse(100L, i % 2 == 0);
                            noopMetrics.recordMask(50L);
                            noopMetrics.recordEviction();
                            noopMetrics.updateClusterCount(i);
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            boolean completed = latch.await(10, TimeUnit.SECONDS);
            executor.shutdown();

            assertTrue(completed, "所有執行緒應在時間內完成");
        }
    }
}
