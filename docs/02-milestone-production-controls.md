# Milestone 2: Production Controls

## 目標

新增生產環境所需的控制機制，包含叢集上限、LRU 驅逐、指標收集、狀態快照與還原。

---

## 2.1 叢集管理增強

### 任務

- [ ] 實作 `maxClusters` 限制
- [ ] 實作 LRU 驅逐策略
- [ ] 新增叢集統計資訊

### ClusterManager.java

```java
package com.cht.drain4j.core;

import com.cht.drain4j.model.Cluster;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 叢集管理器，負責叢集的生命週期管理
 */
public class ClusterManager {
    
    private final int maxClusters;
    private final Map<Long, Cluster> clustersById;
    private final LinkedHashMap<Long, Cluster> lruOrder; // 維護 LRU 順序
    private final AtomicLong idGenerator;
    
    public ClusterManager(int maxClusters) {
        this.maxClusters = maxClusters;
        this.clustersById = new HashMap<>();
        this.lruOrder = new LinkedHashMap<>(16, 0.75f, true); // accessOrder=true for LRU
        this.idGenerator = new AtomicLong(1);
    }
    
    /**
     * 建立新叢集
     */
    public Cluster createCluster(List<String> templateTokens) {
        // 檢查是否需要驅逐
        if (maxClusters > 0 && clustersById.size() >= maxClusters) {
            evictLRU();
        }
        
        long id = idGenerator.getAndIncrement();
        Cluster cluster = new Cluster(id, templateTokens);
        clustersById.put(id, cluster);
        lruOrder.put(id, cluster);
        return cluster;
    }
    
    /**
     * 存取叢集 (更新 LRU 順序)
     */
    public void access(Cluster cluster) {
        cluster.touch();
        lruOrder.get(cluster.getId()); // 觸發 accessOrder 更新
    }
    
    /**
     * 驅逐最久未使用的叢集
     */
    private Cluster evictLRU() {
        if (lruOrder.isEmpty()) {
            return null;
        }
        
        // LinkedHashMap 的第一個元素是最久未存取的
        Iterator<Map.Entry<Long, Cluster>> it = lruOrder.entrySet().iterator();
        if (it.hasNext()) {
            Map.Entry<Long, Cluster> oldest = it.next();
            it.remove();
            clustersById.remove(oldest.getKey());
            return oldest.getValue();
        }
        return null;
    }
    
    /**
     * 取得叢集
     */
    public Cluster getCluster(long id) {
        return clustersById.get(id);
    }
    
    /**
     * 取得所有叢集
     */
    public Collection<Cluster> getAllClusters() {
        return Collections.unmodifiableCollection(clustersById.values());
    }
    
    /**
     * 叢集數量
     */
    public int size() {
        return clustersById.size();
    }
    
    /**
     * 清空所有叢集
     */
    public void clear() {
        clustersById.clear();
        lruOrder.clear();
        idGenerator.set(1);
    }
    
    /**
     * 取得統計資訊
     */
    public ClusterStats getStats() {
        long totalLogs = clustersById.values().stream()
            .mapToLong(Cluster::getSize)
            .sum();
        
        long oldestSeen = clustersById.values().stream()
            .mapToLong(Cluster::getLastSeenEpochMillis)
            .min()
            .orElse(0);
        
        long newestSeen = clustersById.values().stream()
            .mapToLong(Cluster::getLastSeenEpochMillis)
            .max()
            .orElse(0);
        
        return new ClusterStats(
            clustersById.size(),
            totalLogs,
            oldestSeen,
            newestSeen,
            idGenerator.get() - 1 // 已發出的 ID 數量
        );
    }
    
    public record ClusterStats(
        int clusterCount,
        long totalLogsProcessed,
        long oldestClusterEpochMillis,
        long newestClusterEpochMillis,
        long totalClustersCreated
    ) {}
}
```

---

## 2.2 Metrics 指標收集

### 任務

- [ ] 定義指標介面
- [ ] 實作預設的記憶體指標收集器
- [ ] 預留 Micrometer/Prometheus 整合點

### DrainMetrics.java

```java
package com.cht.drain4j.core;

/**
 * Drain 指標介面
 */
public interface DrainMetrics {
    
    /** 記錄解析事件 */
    void recordParse(boolean isNewCluster, long durationNanos);
    
    /** 記錄遮罩事件 */
    void recordMask(long durationNanos);
    
    /** 記錄叢集驅逐 */
    void recordEviction();
    
    /** 更新叢集數量 */
    void updateClusterCount(int count);
    
    /** 無操作實作 */
    static DrainMetrics noop() {
        return NoopMetrics.INSTANCE;
    }
}

class NoopMetrics implements DrainMetrics {
    static final NoopMetrics INSTANCE = new NoopMetrics();
    
    @Override public void recordParse(boolean isNewCluster, long durationNanos) {}
    @Override public void recordMask(long durationNanos) {}
    @Override public void recordEviction() {}
    @Override public void updateClusterCount(int count) {}
}
```

### InMemoryMetrics.java

```java
package com.cht.drain4j.core;

import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * 記憶體內的指標收集實作
 */
public class InMemoryMetrics implements DrainMetrics {
    
    private final LongAdder totalParses = new LongAdder();
    private final LongAdder newClusters = new LongAdder();
    private final LongAdder matchedClusters = new LongAdder();
    private final LongAdder evictions = new LongAdder();
    private final LongAdder totalParseTimeNanos = new LongAdder();
    private final LongAdder totalMaskTimeNanos = new LongAdder();
    private final AtomicLong currentClusterCount = new AtomicLong(0);
    
    @Override
    public void recordParse(boolean isNewCluster, long durationNanos) {
        totalParses.increment();
        if (isNewCluster) {
            newClusters.increment();
        } else {
            matchedClusters.increment();
        }
        totalParseTimeNanos.add(durationNanos);
    }
    
    @Override
    public void recordMask(long durationNanos) {
        totalMaskTimeNanos.add(durationNanos);
    }
    
    @Override
    public void recordEviction() {
        evictions.increment();
    }
    
    @Override
    public void updateClusterCount(int count) {
        currentClusterCount.set(count);
    }
    
    // Getters for reporting
    public long getTotalParses() { return totalParses.sum(); }
    public long getNewClusters() { return newClusters.sum(); }
    public long getMatchedClusters() { return matchedClusters.sum(); }
    public long getEvictions() { return evictions.sum(); }
    public long getAverageParseTimeNanos() {
        long total = totalParses.sum();
        return total > 0 ? totalParseTimeNanos.sum() / total : 0;
    }
    public long getCurrentClusterCount() { return currentClusterCount.get(); }
    
    public MetricsSnapshot snapshot() {
        return new MetricsSnapshot(
            totalParses.sum(),
            newClusters.sum(),
            matchedClusters.sum(),
            evictions.sum(),
            getAverageParseTimeNanos(),
            currentClusterCount.get()
        );
    }
    
    public record MetricsSnapshot(
        long totalParses,
        long newClusters,
        long matchedClusters,
        long evictions,
        long avgParseTimeNanos,
        long currentClusterCount
    ) {}
}
```

---

## 2.3 狀態快照與還原

### 任務

- [ ] 定義可序列化的狀態模型
- [ ] 實作 JSON 序列化/反序列化
- [ ] 確保狀態一致性

### DrainState.java

```java
package com.cht.drain4j.persist;

import java.util.List;
import java.util.Map;

/**
 * Drain 引擎的完整狀態 (用於持久化)
 */
public record DrainState(
    /** 狀態版本 (用於相容性檢查) */
    int version,
    
    /** Drain 設定的 hash (用於驗證設定相容) */
    String configHash,
    
    /** Mask 設定版本 */
    String maskVersion,
    
    /** 下一個叢集 ID */
    long nextClusterId,
    
    /** 所有叢集 */
    List<ClusterState> clusters,
    
    /** 樹狀結構 (by token length) */
    Map<Integer, TreeNodeState> trees,
    
    /** 快照時間戳 */
    long snapshotEpochMillis
) {
    public static final int CURRENT_VERSION = 1;
}
```

### ClusterState.java

```java
package com.cht.drain4j.persist;

import java.util.List;

/**
 * 叢集的可序列化狀態
 */
public record ClusterState(
    long id,
    List<String> templateTokens,
    long size,
    long lastSeenEpochMillis
) {}
```

### TreeNodeState.java

```java
package com.cht.drain4j.persist;

import java.util.Map;
import java.util.List;

/**
 * 樹節點的可序列化狀態
 */
public record TreeNodeState(
    Map<String, TreeNodeState> children,
    List<Long> clusterIds // 指向叢集的 ID 參考
) {}
```

### DrainStateSerializer.java

```java
package com.cht.drain4j.persist;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.*;

/**
 * Drain 狀態的 JSON 序列化器
 */
public class DrainStateSerializer {
    
    private final ObjectMapper mapper;
    
    public DrainStateSerializer() {
        this.mapper = new ObjectMapper();
        this.mapper.enable(SerializationFeature.INDENT_OUTPUT);
    }
    
    /**
     * 序列化為 JSON 字串
     */
    public String toJson(DrainState state) throws IOException {
        return mapper.writeValueAsString(state);
    }
    
    /**
     * 從 JSON 字串反序列化
     */
    public DrainState fromJson(String json) throws IOException {
        return mapper.readValue(json, DrainState.class);
    }
    
    /**
     * 序列化到檔案
     */
    public void saveToFile(DrainState state, File file) throws IOException {
        mapper.writeValue(file, state);
    }
    
    /**
     * 從檔案載入
     */
    public DrainState loadFromFile(File file) throws IOException {
        return mapper.readValue(file, DrainState.class);
    }
    
    /**
     * 序列化到輸出串流
     */
    public void saveTo(DrainState state, OutputStream out) throws IOException {
        mapper.writeValue(out, state);
    }
    
    /**
     * 從輸入串流載入
     */
    public DrainState loadFrom(InputStream in) throws IOException {
        return mapper.readValue(in, DrainState.class);
    }
}
```

---

## 2.4 DrainEngine 增強

### 任務

- [ ] 整合 ClusterManager
- [ ] 整合 Metrics
- [ ] 實作 snapshot/restore

### DrainEngine 更新片段

```java
// 新增欄位
private final ClusterManager clusterManager;
private final DrainMetrics metrics;

// 新增建構子參數
public DrainEngine(DrainConfig config, Masker masker, DrainMetrics metrics) {
    // ...
    this.clusterManager = new ClusterManager(config.maxClusters());
    this.metrics = metrics != null ? metrics : DrainMetrics.noop();
}

// 新增方法
public DrainState snapshot() {
    List<ClusterState> clusterStates = clusterManager.getAllClusters().stream()
        .map(c -> new ClusterState(
            c.getId(),
            c.getTemplateTokens(),
            c.getSize(),
            c.getLastSeenEpochMillis()
        ))
        .toList();
    
    // 序列化樹狀結構...
    Map<Integer, TreeNodeState> trees = serializeTrees();
    
    return new DrainState(
        DrainState.CURRENT_VERSION,
        computeConfigHash(),
        masker.getVersion(),
        clusterIdGenerator.get(),
        clusterStates,
        trees,
        System.currentTimeMillis()
    );
}

public void restore(DrainState state) {
    // 驗證相容性
    if (!computeConfigHash().equals(state.configHash())) {
        throw new IllegalArgumentException("Config mismatch: cannot restore state");
    }
    
    // 還原叢集...
    // 還原樹狀結構...
}
```

---

## 2.5 單元測試

### ClusterManagerTest.java

```java
@Test
void testLRUEviction() {
    ClusterManager manager = new ClusterManager(3);
    
    manager.createCluster(List.of("a", "b"));
    manager.createCluster(List.of("c", "d"));
    manager.createCluster(List.of("e", "f"));
    
    assertEquals(3, manager.size());
    
    // 第四個應觸發驅逐
    manager.createCluster(List.of("g", "h"));
    assertEquals(3, manager.size());
    
    // 最早的叢集應被驅逐
    assertNull(manager.getCluster(1));
}

@Test
void testAccessUpdateLRU() {
    ClusterManager manager = new ClusterManager(2);
    
    Cluster c1 = manager.createCluster(List.of("a", "b"));
    Cluster c2 = manager.createCluster(List.of("c", "d"));
    
    // 存取 c1，使其變成最近使用
    manager.access(c1);
    
    // 新增第三個，應驅逐 c2
    manager.createCluster(List.of("e", "f"));
    
    assertNotNull(manager.getCluster(c1.getId()));
    assertNull(manager.getCluster(c2.getId()));
}
```

### DrainStatePersistenceTest.java

```java
@Test
void testSnapshotAndRestore() throws IOException {
    DrainEngine engine = createEngine();
    
    engine.parse("User 123 logged in");
    engine.parse("User 456 logged in");
    engine.parse("Error in module X");
    
    DrainState state = engine.snapshot();
    
    // 序列化/反序列化
    DrainStateSerializer serializer = new DrainStateSerializer();
    String json = serializer.toJson(state);
    DrainState restored = serializer.fromJson(json);
    
    // 驗證
    assertEquals(state.clusters().size(), restored.clusters().size());
    assertEquals(state.nextClusterId(), restored.nextClusterId());
}
```

---

## 驗收標準

- [ ] maxClusters 正確限制叢集數量
- [ ] LRU 驅逐策略正常運作
- [ ] Metrics 正確記錄各項指標
- [ ] 狀態可以成功序列化為 JSON
- [ ] 從 JSON 還原後行為一致
- [ ] 所有測試通過
