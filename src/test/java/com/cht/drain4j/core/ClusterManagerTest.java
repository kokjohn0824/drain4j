package com.cht.drain4j.core;

import com.cht.drain4j.model.Cluster;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ClusterManager 單元測試
 */
class ClusterManagerTest {

    private ClusterManager manager;
    private TestMetrics testMetrics;

    @BeforeEach
    void setUp() {
        testMetrics = new TestMetrics();
        manager = new ClusterManager(10, testMetrics);
    }

    @Nested
    @DisplayName("建構子測試")
    class ConstructorTests {

        @Test
        @DisplayName("應該能夠建立具有 maxClusters 限制的管理器")
        void shouldCreateManagerWithMaxClusters() {
            ClusterManager cm = new ClusterManager(100, DrainMetrics.noop());
            
            assertEquals(100, cm.getMaxClusters());
            assertEquals(0, cm.size());
        }

        @Test
        @DisplayName("應該能夠建立無限制的管理器")
        void shouldCreateUnlimitedManager() {
            ClusterManager cm = new ClusterManager(0, DrainMetrics.noop());
            
            assertEquals(0, cm.getMaxClusters());
        }

        @Test
        @DisplayName("應該能夠使用預設建構子")
        void shouldCreateWithDefaultConstructor() {
            ClusterManager cm = new ClusterManager();
            
            assertEquals(ClusterManager.DEFAULT_MAX_CLUSTERS, cm.getMaxClusters());
            assertEquals(0, cm.size());
        }

        @Test
        @DisplayName("當 maxClusters < 0 時應該拋出例外")
        void shouldThrowExceptionWhenMaxClustersNegative() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new ClusterManager(-1, DrainMetrics.noop())
            );
            assertEquals("maxClusters must be >= 0", exception.getMessage());
        }

        @Test
        @DisplayName("當 metrics 為 null 時應該拋出例外")
        void shouldThrowExceptionWhenMetricsNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new ClusterManager(10, null)
            );
            assertEquals("metrics cannot be null", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("createCluster 測試")
    class CreateClusterTests {

        @Test
        @DisplayName("應該能夠建立新叢集")
        void shouldCreateNewCluster() {
            List<String> tokens = Arrays.asList("User", "logged", "in");
            
            Cluster cluster = manager.createCluster(tokens);
            
            assertNotNull(cluster);
            assertEquals(1L, cluster.getId());
            assertEquals(tokens, cluster.getTemplateTokens());
            assertEquals(1, manager.size());
        }

        @Test
        @DisplayName("應該為每個叢集分配唯一 ID")
        void shouldAssignUniqueIds() {
            Cluster c1 = manager.createCluster(Arrays.asList("First"));
            Cluster c2 = manager.createCluster(Arrays.asList("Second"));
            Cluster c3 = manager.createCluster(Arrays.asList("Third"));
            
            assertEquals(1L, c1.getId());
            assertEquals(2L, c2.getId());
            assertEquals(3L, c3.getId());
        }

        @Test
        @DisplayName("當 templateTokens 為 null 時應該拋出例外")
        void shouldThrowExceptionWhenTokensNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> manager.createCluster(null)
            );
            assertEquals("templateTokens cannot be null", exception.getMessage());
        }

        @Test
        @DisplayName("應該更新叢集數量指標")
        void shouldUpdateClusterCountMetrics() {
            manager.createCluster(Arrays.asList("Test"));
            manager.createCluster(Arrays.asList("Test2"));
            
            assertEquals(2, testMetrics.lastClusterCount);
        }
    }

    @Nested
    @DisplayName("LRU 驅逐策略測試")
    class LruEvictionTests {

        @Test
        @DisplayName("達到上限時應該驅逐最久未使用的叢集")
        void shouldEvictOldestWhenAtCapacity() {
            ClusterManager cm = new ClusterManager(3, testMetrics);
            
            Cluster c1 = cm.createCluster(Arrays.asList("First"));
            Cluster c2 = cm.createCluster(Arrays.asList("Second"));
            Cluster c3 = cm.createCluster(Arrays.asList("Third"));
            
            // 第四個叢集應該觸發驅逐
            Cluster c4 = cm.createCluster(Arrays.asList("Fourth"));
            
            assertEquals(3, cm.size());
            assertFalse(cm.contains(c1.getId()), "第一個叢集應被驅逐");
            assertTrue(cm.contains(c2.getId()));
            assertTrue(cm.contains(c3.getId()));
            assertTrue(cm.contains(c4.getId()));
        }

        @Test
        @DisplayName("access() 應該更新 LRU 順序")
        void accessShouldUpdateLruOrder() {
            ClusterManager cm = new ClusterManager(3, testMetrics);
            
            Cluster c1 = cm.createCluster(Arrays.asList("First"));
            Cluster c2 = cm.createCluster(Arrays.asList("Second"));
            Cluster c3 = cm.createCluster(Arrays.asList("Third"));
            
            // 存取 c1，使其變成最近使用
            cm.access(c1.getId());
            
            // 建立新叢集，應該驅逐 c2（最久未使用）
            cm.createCluster(Arrays.asList("Fourth"));
            
            assertTrue(cm.contains(c1.getId()), "c1 應該保留（最近被存取）");
            assertFalse(cm.contains(c2.getId()), "c2 應該被驅逐");
            assertTrue(cm.contains(c3.getId()));
        }

        @Test
        @DisplayName("應該記錄驅逐事件")
        void shouldRecordEvictionMetrics() {
            ClusterManager cm = new ClusterManager(2, testMetrics);
            
            cm.createCluster(Arrays.asList("First"));
            cm.createCluster(Arrays.asList("Second"));
            cm.createCluster(Arrays.asList("Third"));
            
            assertEquals(1, testMetrics.evictionCount);
            assertEquals(1, cm.getEvictionCount());
        }

        @Test
        @DisplayName("無限制時不應驅逐")
        void shouldNotEvictWhenUnlimited() {
            ClusterManager cm = new ClusterManager(0, testMetrics);
            
            for (int i = 0; i < 100; i++) {
                cm.createCluster(Arrays.asList("Cluster" + i));
            }
            
            assertEquals(100, cm.size());
            assertEquals(0, cm.getEvictionCount());
        }
    }

    @Nested
    @DisplayName("getCluster 和 access 測試")
    class GetAndAccessTests {

        @Test
        @DisplayName("getCluster 應該回傳存在的叢集")
        void getClusterShouldReturnExistingCluster() {
            Cluster created = manager.createCluster(Arrays.asList("Test"));
            
            Optional<Cluster> retrieved = manager.getCluster(created.getId());
            
            assertTrue(retrieved.isPresent());
            assertEquals(created, retrieved.get());
        }

        @Test
        @DisplayName("getCluster 對不存在的 ID 應回傳空 Optional")
        void getClusterShouldReturnEmptyForNonexistent() {
            Optional<Cluster> result = manager.getCluster(999L);
            
            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("access 應該回傳存在的叢集")
        void accessShouldReturnExistingCluster() {
            Cluster created = manager.createCluster(Arrays.asList("Test"));
            
            Optional<Cluster> accessed = manager.access(created.getId());
            
            assertTrue(accessed.isPresent());
            assertEquals(created, accessed.get());
        }

        @Test
        @DisplayName("access 對不存在的 ID 應回傳空 Optional")
        void accessShouldReturnEmptyForNonexistent() {
            Optional<Cluster> result = manager.access(999L);
            
            assertTrue(result.isEmpty());
        }
    }

    @Nested
    @DisplayName("其他操作測試")
    class OtherOperationsTests {

        @Test
        @DisplayName("getAllClusters 應該回傳所有叢集")
        void getAllClustersShouldReturnAllClusters() {
            manager.createCluster(Arrays.asList("First"));
            manager.createCluster(Arrays.asList("Second"));
            manager.createCluster(Arrays.asList("Third"));
            
            List<Cluster> all = manager.getAllClusters();
            
            assertEquals(3, all.size());
        }

        @Test
        @DisplayName("contains 應該正確判斷叢集是否存在")
        void containsShouldWorkCorrectly() {
            Cluster cluster = manager.createCluster(Arrays.asList("Test"));
            
            assertTrue(manager.contains(cluster.getId()));
            assertFalse(manager.contains(999L));
        }

        @Test
        @DisplayName("remove 應該移除指定叢集")
        void removeShouldRemoveCluster() {
            Cluster cluster = manager.createCluster(Arrays.asList("Test"));
            
            Optional<Cluster> removed = manager.remove(cluster.getId());
            
            assertTrue(removed.isPresent());
            assertEquals(cluster, removed.get());
            assertEquals(0, manager.size());
            assertFalse(manager.contains(cluster.getId()));
        }

        @Test
        @DisplayName("remove 對不存在的 ID 應回傳空 Optional")
        void removeShouldReturnEmptyForNonexistent() {
            Optional<Cluster> result = manager.remove(999L);
            
            assertTrue(result.isEmpty());
        }

        @Test
        @DisplayName("clear 應該移除所有叢集")
        void clearShouldRemoveAllClusters() {
            manager.createCluster(Arrays.asList("First"));
            manager.createCluster(Arrays.asList("Second"));
            
            manager.clear();
            
            assertEquals(0, manager.size());
            assertEquals(0, testMetrics.lastClusterCount);
        }
    }

    @Nested
    @DisplayName("getStats 測試")
    class GetStatsTests {

        @Test
        @DisplayName("應該回傳正確的統計資訊")
        void shouldReturnCorrectStats() {
            manager.createCluster(Arrays.asList("First"));
            manager.createCluster(Arrays.asList("Second"));
            
            ClusterManager.ClusterStats stats = manager.getStats();
            
            assertEquals(2, stats.clusterCount());
            assertEquals(10, stats.maxClusters());
            assertEquals(0, stats.evictionCount());
            assertEquals(2, stats.totalCreated());
        }

        @Test
        @DisplayName("isAtCapacity 應該正確判斷是否達到上限")
        void isAtCapacityShouldWorkCorrectly() {
            ClusterManager cm = new ClusterManager(2, testMetrics);
            
            assertFalse(cm.getStats().isAtCapacity());
            
            cm.createCluster(Arrays.asList("First"));
            assertFalse(cm.getStats().isAtCapacity());
            
            cm.createCluster(Arrays.asList("Second"));
            assertTrue(cm.getStats().isAtCapacity());
        }

        @Test
        @DisplayName("無限制時 isAtCapacity 應該回傳 false")
        void isAtCapacityShouldReturnFalseWhenUnlimited() {
            ClusterManager cm = new ClusterManager(0, testMetrics);
            
            for (int i = 0; i < 10; i++) {
                cm.createCluster(Arrays.asList("Cluster" + i));
            }
            
            assertFalse(cm.getStats().isAtCapacity());
        }

        @Test
        @DisplayName("getCapacityUsage 應該回傳正確的使用率")
        void getCapacityUsageShouldReturnCorrectValue() {
            ClusterManager cm = new ClusterManager(10, testMetrics);
            
            cm.createCluster(Arrays.asList("First"));
            cm.createCluster(Arrays.asList("Second"));
            cm.createCluster(Arrays.asList("Third"));
            
            assertEquals(0.3, cm.getStats().getCapacityUsage(), 0.001);
        }

        @Test
        @DisplayName("無限制時 getCapacityUsage 應該回傳 0.0")
        void getCapacityUsageShouldReturnZeroWhenUnlimited() {
            ClusterManager cm = new ClusterManager(0, testMetrics);
            
            cm.createCluster(Arrays.asList("First"));
            
            assertEquals(0.0, cm.getStats().getCapacityUsage(), 0.001);
        }

        @Test
        @DisplayName("ClusterStats.toString 應該包含所有欄位")
        void clusterStatsToStringShouldContainAllFields() {
            manager.createCluster(Arrays.asList("Test"));
            
            String statsString = manager.getStats().toString();
            
            assertTrue(statsString.contains("clusterCount=1"));
            assertTrue(statsString.contains("maxClusters=10"));
            assertTrue(statsString.contains("evictionCount=0"));
            assertTrue(statsString.contains("totalCreated=1"));
            assertTrue(statsString.contains("capacityUsage="));
        }
    }

    @Nested
    @DisplayName("importClusters 測試")
    class ImportClustersTests {

        @Test
        @DisplayName("應該能夠匯入叢集")
        void shouldImportClusters() {
            Cluster c1 = new Cluster(100L, Arrays.asList("First"));
            Cluster c2 = new Cluster(200L, Arrays.asList("Second"));
            
            manager.importClusters(Arrays.asList(c1, c2));
            
            assertEquals(2, manager.size());
            assertTrue(manager.contains(100L));
            assertTrue(manager.contains(200L));
        }

        @Test
        @DisplayName("匯入後應該更新 ID 產生器")
        void shouldUpdateIdGeneratorAfterImport() {
            Cluster imported = new Cluster(100L, Arrays.asList("Imported"));
            manager.importClusters(Arrays.asList(imported));
            
            Cluster newCluster = manager.createCluster(Arrays.asList("New"));
            
            assertTrue(newCluster.getId() > 100L);
        }

        @Test
        @DisplayName("當 clustersToImport 為 null 時應該拋出例外")
        void shouldThrowExceptionWhenImportNull() {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> manager.importClusters(null)
            );
            assertEquals("clustersToImport cannot be null", exception.getMessage());
        }
    }

    @Nested
    @DisplayName("執行緒安全測試")
    class ThreadSafetyTests {

        @Test
        @DisplayName("並發建立叢集應該是執行緒安全的")
        void concurrentCreateShouldBeThreadSafe() throws InterruptedException {
            ClusterManager cm = new ClusterManager(0, DrainMetrics.noop());
            int threadCount = 10;
            int clustersPerThread = 100;
            CountDownLatch latch = new CountDownLatch(threadCount);
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);

            for (int t = 0; t < threadCount; t++) {
                executor.submit(() -> {
                    try {
                        for (int i = 0; i < clustersPerThread; i++) {
                            cm.createCluster(Arrays.asList("Test", String.valueOf(i)));
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            assertEquals(threadCount * clustersPerThread, cm.size());
        }

        @Test
        @DisplayName("並發存取應該是執行緒安全的")
        void concurrentAccessShouldBeThreadSafe() throws InterruptedException {
            ClusterManager cm = new ClusterManager(100, DrainMetrics.noop());
            
            // 先建立一些叢集
            for (int i = 0; i < 50; i++) {
                cm.createCluster(Arrays.asList("Cluster" + i));
            }

            int threadCount = 10;
            CountDownLatch latch = new CountDownLatch(threadCount);
            AtomicInteger successCount = new AtomicInteger(0);
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);

            for (int t = 0; t < threadCount; t++) {
                executor.submit(() -> {
                    try {
                        for (int i = 1; i <= 50; i++) {
                            if (cm.access(i).isPresent()) {
                                successCount.incrementAndGet();
                            }
                        }
                    } finally {
                        latch.countDown();
                    }
                });
            }

            latch.await(30, TimeUnit.SECONDS);
            executor.shutdown();

            assertEquals(threadCount * 50, successCount.get());
        }
    }

    /**
     * 用於測試的指標收集器
     */
    private static class TestMetrics implements DrainMetrics {
        int evictionCount = 0;
        int lastClusterCount = 0;

        @Override
        public void recordParse(long durationNanos, boolean isNewCluster) {
        }

        @Override
        public void recordMask(long durationNanos) {
        }

        @Override
        public void recordEviction() {
            evictionCount++;
        }

        @Override
        public void updateClusterCount(int count) {
            lastClusterCount = count;
        }
    }
}
