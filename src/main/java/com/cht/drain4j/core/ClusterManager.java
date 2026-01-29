package com.cht.drain4j.core;

import com.cht.drain4j.model.Cluster;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 叢集管理器，負責 Drain 演算法中叢集的生命週期管理。
 * <p>
 * 此類別提供叢集的建立、存取、驅逐等功能，並支援 maxClusters 限制
 * 和 LRU（Least Recently Used）驅逐策略。當叢集數量達到上限時，
 * 會自動驅逐最久未使用的叢集。
 * </p>
 * <p>
 * 使用 {@link LinkedHashMap} 搭配存取順序模式實作 LRU 機制，
 * 確保高效的叢集管理。所有公開方法都是執行緒安全的。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 建立最多 1000 個叢集的管理器
 * ClusterManager manager = new ClusterManager(1000, DrainMetrics.noop());
 *
 * // 建立新叢集
 * Cluster cluster = manager.createCluster(Arrays.asList("User", "logged", "in"));
 *
 * // 存取叢集（更新 LRU 順序）
 * manager.access(cluster.getId());
 *
 * // 取得統計資訊
 * ClusterManager.ClusterStats stats = manager.getStats();
 * }</pre>
 *
 * @see Cluster
 * @see DrainMetrics
 */
public final class ClusterManager {

    /**
     * 預設的最大叢集數量（0 表示無限制）。
     */
    public static final int DEFAULT_MAX_CLUSTERS = 0;

    /**
     * 最大叢集數量限制。0 表示無限制。
     */
    private final int maxClusters;

    /**
     * 指標收集器。
     */
    private final DrainMetrics metrics;

    /**
     * 用於產生叢集 ID 的計數器。
     */
    private final AtomicLong idGenerator;

    /**
     * 叢集儲存，使用 LinkedHashMap 實作 LRU 存取順序。
     */
    private final LinkedHashMap<Long, Cluster> clusters;

    /**
     * 累計驅逐數量。
     */
    private long evictionCount;

    /**
     * 讀寫鎖，用於執行緒安全。
     */
    private final ReadWriteLock lock;

    /**
     * 建立一個新的 ClusterManager 實例。
     *
     * @param maxClusters 最大叢集數量，0 表示無限制
     * @param metrics     指標收集器，不可為 null
     * @throws IllegalArgumentException 若 maxClusters &lt; 0 或 metrics 為 null
     */
    public ClusterManager(int maxClusters, DrainMetrics metrics) {
        if (maxClusters < 0) {
            throw new IllegalArgumentException("maxClusters must be >= 0");
        }
        if (metrics == null) {
            throw new IllegalArgumentException("metrics cannot be null");
        }

        this.maxClusters = maxClusters;
        this.metrics = metrics;
        this.idGenerator = new AtomicLong(0);
        this.evictionCount = 0;
        this.lock = new ReentrantReadWriteLock();

        // 使用 accessOrder=true 建立 LinkedHashMap，實作 LRU 機制
        // 初始容量 16，負載因子 0.75，存取順序模式
        this.clusters = new LinkedHashMap<>(16, 0.75f, true);
    }

    /**
     * 建立一個使用預設設定的 ClusterManager 實例。
     * <p>
     * 預設無叢集數量限制，使用空指標收集器。
     * </p>
     */
    public ClusterManager() {
        this(DEFAULT_MAX_CLUSTERS, DrainMetrics.noop());
    }

    /**
     * 建立新叢集並加入管理。
     * <p>
     * 若已達到 maxClusters 限制，會先驅逐最久未使用的叢集。
     * </p>
     *
     * @param templateTokens 叢集的初始模板 tokens
     * @return 新建立的叢集
     * @throws IllegalArgumentException 若 templateTokens 為 null
     */
    public Cluster createCluster(List<String> templateTokens) {
        if (templateTokens == null) {
            throw new IllegalArgumentException("templateTokens cannot be null");
        }

        lock.writeLock().lock();
        try {
            // 檢查是否需要驅逐
            if (maxClusters > 0 && clusters.size() >= maxClusters) {
                evictOldest();
            }

            // 建立新叢集
            long id = idGenerator.incrementAndGet();
            Cluster cluster = new Cluster(id, templateTokens);
            clusters.put(id, cluster);

            // 更新指標
            metrics.updateClusterCount(clusters.size());

            return cluster;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 根據 ID 取得叢集。
     * <p>
     * 此方法不會更新 LRU 順序。若需要更新 LRU 順序，請使用 {@link #access(long)}。
     * </p>
     *
     * @param id 叢集 ID
     * @return 包含叢集的 Optional，若不存在則為空
     */
    public Optional<Cluster> getCluster(long id) {
        lock.readLock().lock();
        try {
            return Optional.ofNullable(clusters.get(id));
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 存取叢集並更新其 LRU 順序。
     * <p>
     * 此方法會將指定的叢集移至 LRU 順序的末端（最近使用），
     * 使其成為最不可能被驅逐的叢集。
     * </p>
     *
     * @param id 叢集 ID
     * @return 包含叢集的 Optional，若不存在則為空
     */
    public Optional<Cluster> access(long id) {
        lock.writeLock().lock();
        try {
            // get() 操作會自動更新 LinkedHashMap 的存取順序
            Cluster cluster = clusters.get(id);
            return Optional.ofNullable(cluster);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 取得所有叢集的不可變副本。
     *
     * @return 所有叢集的列表
     */
    public List<Cluster> getAllClusters() {
        lock.readLock().lock();
        try {
            return new ArrayList<>(clusters.values());
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 取得目前的叢集數量。
     *
     * @return 叢集數量
     */
    public int size() {
        lock.readLock().lock();
        try {
            return clusters.size();
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 檢查是否包含指定 ID 的叢集。
     *
     * @param id 叢集 ID
     * @return 若包含則為 true
     */
    public boolean contains(long id) {
        lock.readLock().lock();
        try {
            return clusters.containsKey(id);
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 移除指定 ID 的叢集。
     *
     * @param id 叢集 ID
     * @return 包含被移除叢集的 Optional，若不存在則為空
     */
    public Optional<Cluster> remove(long id) {
        lock.writeLock().lock();
        try {
            Cluster removed = clusters.remove(id);
            if (removed != null) {
                metrics.updateClusterCount(clusters.size());
            }
            return Optional.ofNullable(removed);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 清除所有叢集。
     */
    public void clear() {
        lock.writeLock().lock();
        try {
            clusters.clear();
            metrics.updateClusterCount(0);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 取得最大叢集數量限制。
     *
     * @return 最大叢集數量，0 表示無限制
     */
    public int getMaxClusters() {
        return maxClusters;
    }

    /**
     * 取得累計驅逐數量。
     *
     * @return 驅逐數量
     */
    public long getEvictionCount() {
        lock.readLock().lock();
        try {
            return evictionCount;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 取得叢集管理器的統計資訊。
     *
     * @return 統計資訊記錄
     */
    public ClusterStats getStats() {
        lock.readLock().lock();
        try {
            return new ClusterStats(
                    clusters.size(),
                    maxClusters,
                    evictionCount,
                    idGenerator.get()
            );
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * 匯入叢集集合（用於還原狀態）。
     * <p>
     * 此方法會將提供的叢集加入管理器，並更新 ID 產生器
     * 以避免 ID 衝突。
     * </p>
     *
     * @param clustersToImport 要匯入的叢集集合
     * @throws IllegalArgumentException 若 clustersToImport 為 null
     */
    public void importClusters(Collection<Cluster> clustersToImport) {
        if (clustersToImport == null) {
            throw new IllegalArgumentException("clustersToImport cannot be null");
        }

        lock.writeLock().lock();
        try {
            long maxId = idGenerator.get();
            for (Cluster cluster : clustersToImport) {
                clusters.put(cluster.getId(), cluster);
                if (cluster.getId() > maxId) {
                    maxId = cluster.getId();
                }
            }
            idGenerator.set(maxId);
            metrics.updateClusterCount(clusters.size());
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 驅逐最久未使用的叢集（LRU 機制）。
     * <p>
     * 此方法假設已取得寫入鎖。
     * </p>
     */
    private void evictOldest() {
        if (clusters.isEmpty()) {
            return;
        }

        // LinkedHashMap 以存取順序排列，第一個元素是最久未使用的
        Map.Entry<Long, Cluster> oldest = clusters.entrySet().iterator().next();
        clusters.remove(oldest.getKey());
        evictionCount++;
        metrics.recordEviction();
    }

    /**
     * 叢集管理器的統計資訊。
     *
     * @param clusterCount   目前叢集數量
     * @param maxClusters    最大叢集數量限制
     * @param evictionCount  累計驅逐數量
     * @param totalCreated   總共建立的叢集數量
     */
    public record ClusterStats(
            int clusterCount,
            int maxClusters,
            long evictionCount,
            long totalCreated
    ) {
        /**
         * 檢查是否已達到最大叢集數量限制。
         *
         * @return 若已達上限則為 true
         */
        public boolean isAtCapacity() {
            return maxClusters > 0 && clusterCount >= maxClusters;
        }

        /**
         * 取得容量使用率。
         *
         * @return 容量使用率（0.0 到 1.0），若無限制則回傳 0.0
         */
        public double getCapacityUsage() {
            if (maxClusters <= 0) {
                return 0.0;
            }
            return (double) clusterCount / maxClusters;
        }

        @Override
        public String toString() {
            return "ClusterStats{" +
                    "clusterCount=" + clusterCount +
                    ", maxClusters=" + maxClusters +
                    ", evictionCount=" + evictionCount +
                    ", totalCreated=" + totalCreated +
                    ", capacityUsage=" + String.format("%.2f%%", getCapacityUsage() * 100) +
                    '}';
        }
    }
}
