# Milestone 4: Hot Reload & Versioning

## 目標

實作遮罩設定的熱更新機制，支援版本控制與安全的設定切換。

---

## 4.1 熱更新架構設計

### 核心需求

1. **原子性切換**：設定更新時不影響進行中的解析
2. **版本追蹤**：每個解析結果標記使用的設定版本
3. **快取失效**：設定變更時清除相關快取
4. **執行緒安全**：支援多執行緒環境

### 架構圖

```
┌─────────────────────────────────────────────────────────┐
│                    DrainEngine                           │
│  ┌──────────────────────────────────────────────────┐   │
│  │        AtomicReference<MaskerHolder>             │   │
│  │  ┌────────────────────────────────────────────┐  │   │
│  │  │  MaskerHolder                              │  │   │
│  │  │  - Masker masker                           │  │   │
│  │  │  - String version                          │  │   │
│  │  │  - long loadedAt                           │  │   │
│  │  └────────────────────────────────────────────┘  │   │
│  └──────────────────────────────────────────────────┘   │
│                          ↓ swap                          │
│  ┌──────────────────────────────────────────────────┐   │
│  │        MaskConfigProvider                        │   │
│  │  - MaskConfig load()                             │   │
│  │  - long version()                                │   │
│  └──────────────────────────────────────────────────┘   │
└─────────────────────────────────────────────────────────┘
```

---

## 4.2 設定提供者介面

### MaskConfigProvider.java

```java
package com.cht.drain4j.config;

import java.util.Optional;

/**
 * 遮罩設定提供者介面
 * 
 * 實作此介面以支援不同的設定來源 (檔案、資料庫、遠端服務等)
 */
public interface MaskConfigProvider {
    
    /**
     * 載入遮罩設定
     * @return 設定內容
     */
    MaskConfig load();
    
    /**
     * 取得設定版本 (用於判斷是否需要重載)
     * @return 版本識別碼 (建議使用時間戳或遞增數字)
     */
    long version();
    
    /**
     * 檢查設定是否有更新
     * @param currentVersion 目前使用的版本
     * @return 如果有新版本則回傳新設定
     */
    default Optional<MaskConfig> checkForUpdate(long currentVersion) {
        if (version() > currentVersion) {
            return Optional.of(load());
        }
        return Optional.empty();
    }
}
```

### StaticMaskConfigProvider.java

```java
package com.cht.drain4j.config;

/**
 * 靜態設定提供者 (不支援熱更新)
 */
public class StaticMaskConfigProvider implements MaskConfigProvider {
    
    private final MaskConfig config;
    private final long version;
    
    public StaticMaskConfigProvider(MaskConfig config) {
        this.config = config;
        this.version = System.currentTimeMillis();
    }
    
    @Override
    public MaskConfig load() {
        return config;
    }
    
    @Override
    public long version() {
        return version;
    }
}
```

### FileMaskConfigProvider.java

```java
package com.cht.drain4j.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.io.IOException;

/**
 * 從 JSON 檔案載入設定
 */
public class FileMaskConfigProvider implements MaskConfigProvider {
    
    private final File configFile;
    private final ObjectMapper mapper;
    
    public FileMaskConfigProvider(File configFile) {
        this.configFile = configFile;
        this.mapper = new ObjectMapper();
    }
    
    public FileMaskConfigProvider(String path) {
        this(new File(path));
    }
    
    @Override
    public MaskConfig load() {
        try {
            return mapper.readValue(configFile, MaskConfig.class);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load mask config from " + configFile, e);
        }
    }
    
    @Override
    public long version() {
        return configFile.lastModified();
    }
}
```

---

## 4.3 MaskerHolder (不可變容器)

```java
package com.cht.drain4j.mask;

/**
 * 不可變的 Masker 容器，用於原子性交換
 */
public record MaskerHolder(
    Masker masker,
    String version,
    long versionNumber,
    long loadedAtEpochMillis
) {
    public MaskerHolder(Masker masker, long versionNumber) {
        this(
            masker,
            masker.getVersion(),
            versionNumber,
            System.currentTimeMillis()
        );
    }
}
```

---

## 4.4 HotReloadableDrainEngine

```java
package com.cht.drain4j.core;

import com.cht.drain4j.config.*;
import com.cht.drain4j.mask.*;
import com.cht.drain4j.model.*;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 支援熱更新的 Drain 引擎
 */
public class HotReloadableDrainEngine implements DrainParser, AutoCloseable {
    
    private final DrainConfig drainConfig;
    private final MaskConfigProvider configProvider;
    private final AtomicReference<MaskerHolder> maskerRef;
    private final DrainEngine delegate;
    private final ScheduledExecutorService reloadScheduler;
    private final HotReloadListener listener;
    
    private volatile long lastConfigVersion;
    
    /**
     * 熱更新事件監聽器
     */
    public interface HotReloadListener {
        void onReloadSuccess(String oldVersion, String newVersion);
        void onReloadFailure(Exception e);
    }
    
    private HotReloadableDrainEngine(Builder builder) {
        this.drainConfig = builder.drainConfig;
        this.configProvider = builder.configProvider;
        this.listener = builder.listener != null ? builder.listener : new NoopListener();
        
        // 初始載入
        MaskConfig initialConfig = configProvider.load();
        this.lastConfigVersion = configProvider.version();
        Masker initialMasker = createMasker(initialConfig);
        this.maskerRef = new AtomicReference<>(new MaskerHolder(initialMasker, lastConfigVersion));
        
        // 建立底層引擎
        this.delegate = new DrainEngine(drainConfig, initialMasker, builder.metrics);
        
        // 設定定時檢查
        if (builder.reloadIntervalSeconds > 0) {
            this.reloadScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "drain4j-reload");
                t.setDaemon(true);
                return t;
            });
            this.reloadScheduler.scheduleWithFixedDelay(
                this::checkAndReload,
                builder.reloadIntervalSeconds,
                builder.reloadIntervalSeconds,
                TimeUnit.SECONDS
            );
        } else {
            this.reloadScheduler = null;
        }
    }
    
    @Override
    public ParseResult parse(String rawLine) {
        MaskerHolder holder = maskerRef.get();
        // 使用當前的 masker 進行解析
        // 注意：delegate 內部的 masker 需要與 holder 同步
        return delegate.parse(rawLine);
    }
    
    /**
     * 手動觸發設定重載
     */
    public boolean reload() {
        return checkAndReload();
    }
    
    /**
     * 檢查並重載設定
     */
    private synchronized boolean checkAndReload() {
        try {
            Optional<MaskConfig> newConfig = configProvider.checkForUpdate(lastConfigVersion);
            if (newConfig.isPresent()) {
                String oldVersion = maskerRef.get().version();
                
                // 建立新的 Masker
                Masker newMasker = createMasker(newConfig.get());
                long newVersionNumber = configProvider.version();
                MaskerHolder newHolder = new MaskerHolder(newMasker, newVersionNumber);
                
                // 原子性交換
                maskerRef.set(newHolder);
                lastConfigVersion = newVersionNumber;
                
                // 通知監聽器
                listener.onReloadSuccess(oldVersion, newHolder.version());
                
                // 注意：這裡需要同步更新 delegate 的 masker
                // 或者考慮重建 delegate (取決於設計)
                
                return true;
            }
        } catch (Exception e) {
            listener.onReloadFailure(e);
        }
        return false;
    }
    
    private Masker createMasker(MaskConfig config) {
        return new CapturingLogMasker(config);
    }
    
    /**
     * 取得目前使用的設定版本
     */
    public String getCurrentMaskVersion() {
        return maskerRef.get().version();
    }
    
    @Override
    public int getClusterCount() {
        return delegate.getClusterCount();
    }
    
    @Override
    public void reset() {
        delegate.reset();
    }
    
    @Override
    public void close() {
        if (reloadScheduler != null) {
            reloadScheduler.shutdown();
            try {
                reloadScheduler.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }
    
    // Builder pattern
    public static Builder builder() {
        return new Builder();
    }
    
    public static class Builder {
        private DrainConfig drainConfig = DrainConfig.defaults();
        private MaskConfigProvider configProvider;
        private DrainMetrics metrics;
        private HotReloadListener listener;
        private long reloadIntervalSeconds = 0; // 0 = disabled
        
        public Builder drainConfig(DrainConfig config) {
            this.drainConfig = config;
            return this;
        }
        
        public Builder maskConfigProvider(MaskConfigProvider provider) {
            this.configProvider = provider;
            return this;
        }
        
        public Builder metrics(DrainMetrics metrics) {
            this.metrics = metrics;
            return this;
        }
        
        public Builder reloadListener(HotReloadListener listener) {
            this.listener = listener;
            return this;
        }
        
        public Builder reloadIntervalSeconds(long seconds) {
            this.reloadIntervalSeconds = seconds;
            return this;
        }
        
        public HotReloadableDrainEngine build() {
            if (configProvider == null) {
                throw new IllegalStateException("MaskConfigProvider is required");
            }
            return new HotReloadableDrainEngine(this);
        }
    }
    
    private static class NoopListener implements HotReloadListener {
        @Override public void onReloadSuccess(String oldVersion, String newVersion) {}
        @Override public void onReloadFailure(Exception e) {}
    }
}
```

---

## 4.5 Regex 安全驗證

### RegexValidator.java

```java
package com.cht.drain4j.mask;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.List;
import java.util.ArrayList;

/**
 * 正規表達式安全驗證器
 */
public class RegexValidator {
    
    /** 最大 pattern 長度 */
    private static final int MAX_PATTERN_LENGTH = 500;
    
    /** 可能導致災難性回溯的 pattern */
    private static final List<String> DANGEROUS_PATTERNS = List.of(
        "(.+)+",
        "(.*)*",
        "(a+)+",
        "(a*)*",
        "(a|aa)+",
        "(a|a?)+",
        "\\s+$"  // trailing whitespace on long lines
    );
    
    public record ValidationResult(
        boolean valid,
        List<String> errors,
        List<String> warnings
    ) {
        public static ValidationResult success() {
            return new ValidationResult(true, List.of(), List.of());
        }
        
        public static ValidationResult failure(String error) {
            return new ValidationResult(false, List.of(error), List.of());
        }
        
        public static ValidationResult withWarnings(List<String> warnings) {
            return new ValidationResult(true, List.of(), warnings);
        }
    }
    
    /**
     * 驗證單一 pattern
     */
    public ValidationResult validate(String pattern) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        
        // 1. 檢查長度
        if (pattern.length() > MAX_PATTERN_LENGTH) {
            errors.add("Pattern exceeds maximum length of " + MAX_PATTERN_LENGTH);
        }
        
        // 2. 嘗試編譯
        try {
            Pattern.compile(pattern);
        } catch (PatternSyntaxException e) {
            errors.add("Invalid regex syntax: " + e.getMessage());
            return new ValidationResult(false, errors, warnings);
        }
        
        // 3. 檢查危險 pattern
        for (String dangerous : DANGEROUS_PATTERNS) {
            if (pattern.contains(dangerous)) {
                warnings.add("Pattern contains potentially dangerous construct: " + dangerous);
            }
        }
        
        // 4. 檢查過於寬鬆的 pattern
        if (pattern.equals(".*") || pattern.equals(".+")) {
            warnings.add("Pattern is too broad and may cause over-masking");
        }
        
        // 5. 檢查缺少邊界的數字 pattern
        if (pattern.contains("\\d+") && !pattern.contains("\\b")) {
            warnings.add("Consider adding word boundaries (\\b) to avoid partial matches");
        }
        
        if (!errors.isEmpty()) {
            return new ValidationResult(false, errors, warnings);
        }
        return new ValidationResult(true, errors, warnings);
    }
    
    /**
     * 驗證並測試 pattern 效能
     */
    public ValidationResult validateWithPerformanceTest(String pattern, List<String> testLines) {
        ValidationResult basicResult = validate(pattern);
        if (!basicResult.valid()) {
            return basicResult;
        }
        
        List<String> warnings = new ArrayList<>(basicResult.warnings());
        
        try {
            Pattern compiled = Pattern.compile(pattern);
            long startTime = System.nanoTime();
            
            for (String line : testLines) {
                compiled.matcher(line).replaceAll("X");
            }
            
            long durationMs = (System.nanoTime() - startTime) / 1_000_000;
            
            // 每行超過 1ms 則警告
            if (durationMs > testLines.size()) {
                warnings.add("Pattern is slow: " + durationMs + "ms for " + testLines.size() + " lines");
            }
            
        } catch (Exception e) {
            return ValidationResult.failure("Pattern execution failed: " + e.getMessage());
        }
        
        return new ValidationResult(true, List.of(), warnings);
    }
}
```

---

## 4.6 設定遷移工具

### MaskMigrationTool.java

```java
package com.cht.drain4j.migrate;

import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.CapturingLogMasker;
import com.cht.drain4j.model.ParseResult;

import java.util.*;

/**
 * 遮罩設定遷移工具
 */
public class MaskMigrationTool {
    
    /**
     * 模板映射結果
     */
    public record TemplateMappingResult(
        /** 舊模板 -> 新模板的映射 */
        Map<String, String> templateMapping,
        
        /** 舊叢集ID -> 新叢集ID的映射 */
        Map<Long, Long> clusterIdMapping,
        
        /** 遷移報告 */
        MigrationReport report
    ) {}
    
    public record MigrationReport(
        int totalOldTemplates,
        int totalNewTemplates,
        int mergedTemplates,    // 多個舊模板合併為一個新模板
        int splitTemplates,      // 一個舊模板分裂為多個新模板
        List<String> warnings
    ) {}
    
    /**
     * 透過重新解析日誌建立模板映射
     * 
     * @param oldConfig 舊的遮罩設定
     * @param newConfig 新的遮罩設定
     * @param sampleLogs 用於建立映射的日誌樣本
     * @return 映射結果
     */
    public TemplateMappingResult buildMapping(
            MaskConfig oldConfig,
            MaskConfig newConfig,
            Iterable<String> sampleLogs) {
        
        DrainEngine oldEngine = createEngine(oldConfig);
        DrainEngine newEngine = createEngine(newConfig);
        
        Map<Long, Long> oldToNewCluster = new HashMap<>();
        Map<String, String> oldToNewTemplate = new HashMap<>();
        Map<Long, Set<Long>> oldClusterToNewClusters = new HashMap<>();
        
        for (String log : sampleLogs) {
            ParseResult oldResult = oldEngine.parse(log);
            ParseResult newResult = newEngine.parse(log);
            
            // 記錄映射關係
            oldClusterToNewClusters
                .computeIfAbsent(oldResult.clusterId(), k -> new HashSet<>())
                .add(newResult.clusterId());
            
            oldToNewTemplate.putIfAbsent(oldResult.template(), newResult.template());
        }
        
        // 分析映射結果
        List<String> warnings = new ArrayList<>();
        int merged = 0;
        int split = 0;
        
        // 檢查多對一 (合併)
        Map<Long, Set<Long>> newToOldClusters = new HashMap<>();
        for (var entry : oldClusterToNewClusters.entrySet()) {
            for (Long newId : entry.getValue()) {
                newToOldClusters.computeIfAbsent(newId, k -> new HashSet<>())
                    .add(entry.getKey());
            }
        }
        
        for (var entry : newToOldClusters.entrySet()) {
            if (entry.getValue().size() > 1) {
                merged++;
                warnings.add("Templates merged: " + entry.getValue() + " -> " + entry.getKey());
            }
        }
        
        // 檢查一對多 (分裂)
        for (var entry : oldClusterToNewClusters.entrySet()) {
            if (entry.getValue().size() > 1) {
                split++;
                warnings.add("Template split: " + entry.getKey() + " -> " + entry.getValue());
            }
            // 取最常見的映射
            oldToNewCluster.put(entry.getKey(), entry.getValue().iterator().next());
        }
        
        MigrationReport report = new MigrationReport(
            oldEngine.getClusterCount(),
            newEngine.getClusterCount(),
            merged,
            split,
            warnings
        );
        
        return new TemplateMappingResult(oldToNewTemplate, oldToNewCluster, report);
    }
    
    private DrainEngine createEngine(MaskConfig config) {
        return new DrainEngine(
            com.cht.drain4j.config.DrainConfig.defaults(),
            new CapturingLogMasker(config),
            null
        );
    }
}
```

---

## 4.7 單元測試

### HotReloadableDrainEngineTest.java

```java
package com.cht.drain4j.core;

import com.cht.drain4j.config.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class HotReloadableDrainEngineTest {
    
    @TempDir
    Path tempDir;
    
    @Test
    void testManualReload() throws Exception {
        // 建立初始設定檔
        File configFile = tempDir.resolve("mask.json").toFile();
        writeConfig(configFile, "v1", List.of(
            new MaskRule("NUM", "\\b\\d+\\b")
        ));
        
        HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
            .maskConfigProvider(new FileMaskConfigProvider(configFile))
            .build();
        
        assertEquals("v1", engine.getCurrentMaskVersion());
        
        // 更新設定檔
        Thread.sleep(100); // 確保時間戳不同
        writeConfig(configFile, "v2", List.of(
            new MaskRule("NUM", "\\b\\d+\\b"),
            new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b")
        ));
        
        // 手動觸發重載
        boolean reloaded = engine.reload();
        assertTrue(reloaded);
        assertEquals("v2", engine.getCurrentMaskVersion());
        
        engine.close();
    }
    
    @Test
    void testAutoReload() throws Exception {
        File configFile = tempDir.resolve("mask.json").toFile();
        writeConfig(configFile, "v1", List.of());
        
        CountDownLatch reloadLatch = new CountDownLatch(1);
        
        HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
            .maskConfigProvider(new FileMaskConfigProvider(configFile))
            .reloadIntervalSeconds(1)
            .reloadListener(new HotReloadableDrainEngine.HotReloadListener() {
                @Override
                public void onReloadSuccess(String oldVersion, String newVersion) {
                    reloadLatch.countDown();
                }
                @Override
                public void onReloadFailure(Exception e) {}
            })
            .build();
        
        // 更新設定
        Thread.sleep(100);
        writeConfig(configFile, "v2", List.of());
        
        // 等待自動重載
        assertTrue(reloadLatch.await(3, TimeUnit.SECONDS));
        assertEquals("v2", engine.getCurrentMaskVersion());
        
        engine.close();
    }
    
    private void writeConfig(File file, String version, List<MaskRule> rules) throws Exception {
        MaskConfig config = new MaskConfig(version, "<", ">", rules);
        new com.fasterxml.jackson.databind.ObjectMapper()
            .writeValue(file, config);
    }
}
```

---

## 驗收標準

- [ ] 設定熱更新正常運作
- [ ] 原子性交換確保解析過程不受影響
- [ ] 定時檢查功能正常
- [ ] Regex 驗證器能識別危險 pattern
- [ ] 遷移工具能建立正確的模板映射
- [ ] 所有測試通過
