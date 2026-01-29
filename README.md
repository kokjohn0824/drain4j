# Drain4J - Java 日誌解析引擎

[![JitPack](https://jitpack.io/v/kokjohn0824/drain4j.svg)](https://jitpack.io/#kokjohn0824/drain4j)
[![CI](https://github.com/kokjohn0824/drain4j/actions/workflows/ci.yml/badge.svg)](https://github.com/kokjohn0824/drain4j/actions/workflows/ci.yml)
[![Java Version](https://img.shields.io/badge/Java-17%2B-blue)](https://openjdk.org/projects/jdk/17/)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow.svg)](https://opensource.org/licenses/MIT)

Drain4J 是一個高效能的 Java 日誌解析引擎，基於 Drain 演算法實現日誌模板提取功能。Drain 是一種線上日誌解析演算法，能夠即時從非結構化的日誌訊息中自動提取結構化模板，無需預先定義規則。

## 特色功能

- **🚀 高效能解析**：使用固定深度前綴樹結構，提供 O(m) 時間複雜度的日誌解析（m 為樹深度）
- **🎭 敏感資料遮罩**：支援自定義正規表達式遮罩規則，可即時隱藏 IP、Email 等敏感資訊
- **🔄 熱更新設定**：運行時動態更新遮罩設定，無需重啟應用程式
- **🔍 參數萃取**：自動萃取日誌中的動態參數，保留原始值供後續分析
- **💾 狀態持久化**：支援引擎狀態的序列化與還原，可跨程序重用學習到的模板
- **🛡️ 正規表達式驗證**：內建 ReDoS 安全驗證器，防止惡意或效能問題的正規表達式
- **📊 指標收集**：內建解析效能指標收集介面，便於監控與除錯
- **🔧 遷移工具**：協助遮罩設定版本升級時的模板映射分析

## 目錄

- [安裝方式](#安裝方式)
- [快速開始](#快速開始)
- [核心概念](#核心概念)
- [DrainEngine 設定](#drainengine-設定)
- [遮罩設定 (Mask Configuration)](#遮罩設定-mask-configuration)
  - [MaskConfigProvider 介面](#maskconfigprovider-介面)
  - [FileMaskConfigProvider](#filemaskconfigprovider)
  - [StaticMaskConfigProvider](#staticmaskconfigprovider)
- [熱更新引擎 (Hot Reload)](#熱更新引擎-hot-reload)
  - [HotReloadableDrainEngine](#hotreloadabledrainengine)
  - [HotReloadListener](#hotreloadlistener)
- [參數萃取 (Parameter Extraction)](#參數萃取-parameter-extraction)
- [狀態持久化 (State Persistence)](#狀態持久化-state-persistence)
- [正規表達式驗證器 (RegexValidator)](#正規表達式驗證器-regexvalidator)
- [遷移工具 (MaskMigrationTool)](#遷移工具-maskmigrationtool)
- [完整範例](#完整範例)
- [API 參考](#api-參考)
- [最佳實踐](#最佳實踐)
- [效能調校](#效能調校)
- [常見問題](#常見問題)
- [授權](#授權)

---

## 安裝方式

### Maven (JitPack)

**步驟 1**：在 `pom.xml` 中加入 JitPack repository：

```xml
<repositories>
    <repository>
        <id>jitpack.io</id>
        <url>https://jitpack.io</url>
    </repository>
</repositories>
```

**步驟 2**：加入依賴：

```xml
<dependency>
    <groupId>com.github.kokjohn0824</groupId>
    <artifactId>drain4j</artifactId>
    <version>v1.0.0</version>
</dependency>
```

### Gradle (JitPack)

**步驟 1**：在 `build.gradle` 中加入 JitPack repository：

```groovy
repositories {
    mavenCentral()
    maven { url 'https://jitpack.io' }
}
```

**步驟 2**：加入依賴：

```groovy
dependencies {
    implementation 'com.github.kokjohn0824:drain4j:v1.0.0'
}
```

### 系統需求

- Java 17 或更高版本
- 無其他外部依賴（Jackson 用於 JSON 處理，已包含）

### 可用版本

| 版本 | 說明 |
|------|------|
| `v1.0.0` | 穩定版本（推薦） |
| `master-SNAPSHOT` | 最新開發版本 |

---

## 快速開始

### 基本使用

```java
import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.model.ParseResult;

import java.util.List;

public class QuickStart {
    public static void main(String[] args) {
        // 1. 建立遮罩設定
        MaskConfig maskConfig = MaskConfig.builder()
            .version("1.0")
            .rules(List.of(
                new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
                new MaskRule("NUM", "\\b\\d+\\b")
            ))
            .build();

        // 2. 建立 DrainEngine
        DrainEngine engine = new DrainEngine(
            DrainConfig.defaults(),
            new LogMasker(maskConfig)
        );

        // 3. 解析日誌
        ParseResult result = engine.parse("User login from 192.168.1.100 with session 12345");
        
        System.out.println("Template: " + result.template());
        // 輸出: Template: User login from <IP> with session <NUM>
        
        System.out.println("Cluster ID: " + result.clusterId());
        System.out.println("Is New Cluster: " + result.isNewCluster());
        
        // 4. 解析相似的日誌
        ParseResult result2 = engine.parse("User login from 10.0.0.50 with session 67890");
        System.out.println("Same Cluster: " + (result.clusterId() == result2.clusterId()));
        // 輸出: Same Cluster: true
    }
}
```

### 執行範例

專案包含完整的範例程式碼，位於 `examples/` 目錄：

```bash
# 編譯並執行範例
mvn compile exec:java -Dexec.mainClass="examples.BasicUsage"
```

---

## 核心概念

### Drain 演算法

Drain 是一種高效的線上日誌解析演算法，主要特點：

1. **前綴樹結構**：使用固定深度的前綴樹組織日誌模板
2. **相似度匹配**：基於 token 相似度判斷日誌是否屬於同一叢集
3. **模板泛化**：自動將變動部分替換為萬用字元 `<*>`

### 解析流程

```
原始日誌 → 遮罩處理 → 分詞 → 樹搜尋 → 叢集匹配 → 模板更新/建立
```

1. **遮罩處理**：將 IP、數字等敏感/可變資料替換為 placeholder（如 `<IP>`）
2. **分詞**：將日誌依空白分割為 token 列表
3. **樹搜尋**：沿著前綴樹搜尋至葉節點
4. **叢集匹配**：在葉節點的叢集列表中找出最佳匹配
5. **更新/建立叢集**：更新現有叢集模板或建立新叢集

### ParseResult

解析結果包含以下資訊：

| 欄位 | 說明 |
|------|------|
| `clusterId` | 叢集 ID，用於識別日誌模式 |
| `template` | 日誌模板，包含萬用字元 |
| `maskedLine` | 遮罩後的日誌 |
| `parameters` | 萃取的參數值列表 |
| `extractedParameters` | 完整的參數資訊（含類型、位置） |
| `similarity` | 與模板的相似度（0.0~1.0） |
| `isNewCluster` | 是否為新發現的模式 |
| `maskVersion` | 使用的遮罩設定版本 |

---

## DrainEngine 設定

### DrainConfig

`DrainConfig` 定義 Drain 演算法的核心參數：

```java
DrainConfig config = DrainConfig.builder()
    .maxDepth(4)              // 前綴樹最大深度（預設: 4）
    .maxChildren(100)         // 每節點最大子節點數（預設: 100）
    .similarityThreshold(0.4) // 相似度閾值（預設: 0.4）
    .maxClusters(1000)        // 最大叢集數，0=無限制（預設: 0）
    .parameterizeDirect(true) // 數字 token 直接參數化（預設: true）
    .build();

// 或使用預設設定
DrainConfig defaultConfig = DrainConfig.defaults();
```

### 參數說明

| 參數 | 預設值 | 說明 |
|------|--------|------|
| `maxDepth` | 4 | 前綴樹的最大深度，較大的深度可提高精確度但增加記憶體使用 |
| `maxChildren` | 100 | 每個節點的最大子節點數，超過會使用萬用字元節點 |
| `similarityThreshold` | 0.4 | 相似度閾值（0~1），較高的值產生更多叢集但更精確 |
| `maxClusters` | 0 | 最大叢集數量，0 表示無限制，設定正整數會啟用 LRU 驅逐 |
| `parameterizeDirect` | true | 是否將包含數字的 token 在樹搜尋時直接視為萬用字元 |

---

## 遮罩設定 (Mask Configuration)

### MaskConfig

`MaskConfig` 定義了遮罩規則的完整設定：

```java
MaskConfig config = MaskConfig.builder()
    .version("1.0")                        // 設定版本號
    .prefix("<")                           // 遮罩標記前綴（預設: "<"）
    .suffix(">")                           // 遮罩標記後綴（預設: ">"）
    .rules(List.of(                        // 遮罩規則列表
        new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
        new MaskRule("EMAIL", "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"),
        new MaskRule("NUM", "\\b\\d+\\b")
    ))
    .build();
```

### MaskRule

`MaskRule` 定義單一遮罩規則：

```java
// 參數: maskWith（遮罩名稱）, regexPattern（正規表達式）
new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b")
```

遮罩後的結果會以 `<maskWith>` 的格式呈現，例如 `<IP>`、`<EMAIL>`。

---

### MaskConfigProvider 介面

`MaskConfigProvider` 介面定義了遮罩設定的載入與管理機制：

```java
public interface MaskConfigProvider {
    /** 載入遮罩設定 */
    MaskConfig load();

    /** 取得目前設定的版本號 */
    long version();

    /** 檢查設定是否有更新 */
    default boolean checkForUpdate() {
        return false;
    }
}
```

你可以自訂 `MaskConfigProvider` 來支援不同的設定來源（例如資料庫、遠端 API 等）：

```java
public class DatabaseMaskConfigProvider implements MaskConfigProvider {
    private final DataSource dataSource;
    private volatile long lastVersion = 0;
    
    @Override
    public MaskConfig load() {
        // 從資料庫查詢並建構 MaskConfig
        try (Connection conn = dataSource.getConnection()) {
            List<MaskRule> rules = queryRulesFromDB(conn);
            lastVersion = System.currentTimeMillis();
            return MaskConfig.builder()
                .version(queryVersionFromDB(conn))
                .rules(rules)
                .build();
        }
    }
    
    @Override
    public long version() { return lastVersion; }
    
    @Override
    public boolean checkForUpdate() {
        return hasNewVersionInDB();
    }
}
```

---

### FileMaskConfigProvider

從 JSON 檔案載入遮罩設定，支援檔案變更偵測以實現熱更新。

#### JSON 檔案格式

```json
{
  "version": "1.0",
  "prefix": "<",
  "suffix": ">",
  "rules": [
    {
      "maskWith": "IP",
      "regexPattern": "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"
    },
    {
      "maskWith": "EMAIL",
      "regexPattern": "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"
    },
    {
      "maskWith": "NUM",
      "regexPattern": "\\b\\d+\\b"
    }
  ]
}
```

#### 使用範例

```java
// 建立檔案設定提供者
MaskConfigProvider provider = new FileMaskConfigProvider("config/mask-config.json");

// 載入設定
MaskConfig config = provider.load();
System.out.println("Loaded version: " + config.version());

// 檢查更新
if (provider.checkForUpdate()) {
    config = provider.load();  // 重新載入
}
```

---

### StaticMaskConfigProvider

提供固定的遮罩設定，不支援熱更新。適用於設定在啟動時已確定且運行期間不需變更的場景。

```java
MaskConfig config = MaskConfig.builder()
    .version("1.0")
    .rules(List.of(
        new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
        new MaskRule("NUM", "\\b\\d+\\b")
    ))
    .build();

StaticMaskConfigProvider provider = new StaticMaskConfigProvider(config);
// provider.checkForUpdate() 永遠回傳 false
```

---

## 熱更新引擎 (Hot Reload)

### HotReloadableDrainEngine

`HotReloadableDrainEngine` 擴展了標準 `DrainEngine`，增加了動態更新遮罩設定的能力：

```java
import com.cht.drain4j.core.HotReloadableDrainEngine;
import java.time.Duration;

// 建立支援熱更新的引擎
HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
    .drainConfig(DrainConfig.defaults())
    .maskConfigProvider(new FileMaskConfigProvider("config/mask-config.json"))
    .autoReloadInterval(Duration.ofMinutes(5))  // 每 5 分鐘自動檢查
    .listener(new HotReloadListener() {
        @Override
        public void onReloadSuccess(String oldVersion, String newVersion) {
            System.out.println("Config reloaded: " + oldVersion + " -> " + newVersion);
        }
        
        @Override
        public void onReloadFailure(Exception e) {
            System.err.println("Reload failed: " + e.getMessage());
        }
    })
    .build();

try {
    // 使用引擎解析日誌
    ParseResult result = engine.parse("User login from 192.168.1.100");
    
    // 手動觸發重載
    boolean success = engine.reload();
    
    // 查看當前版本
    System.out.println("Current version: " + engine.getCurrentMaskVersion());
} finally {
    // 關閉引擎（停止自動重載排程器）
    engine.close();
}
```

#### Builder 參數說明

| 方法 | 說明 | 必填 |
|------|------|------|
| `maskConfigProvider(MaskConfigProvider)` | 遮罩設定提供者 | ✓ |
| `drainConfig(DrainConfig)` | Drain 演算法設定 | 否（預設: `DrainConfig.defaults()`） |
| `autoReloadInterval(Duration)` | 自動重載間隔 | 否 |
| `metrics(DrainMetrics)` | 指標收集器 | 否 |
| `listener(HotReloadListener)` | 熱更新監聽器 | 否 |

---

### HotReloadListener

熱更新事件監聽器介面：

```java
public class MyReloadListener implements HotReloadListener {
    @Override
    public void onReloadSuccess(String oldVersion, String newVersion) {
        // 設定重載成功
        log.info("Config updated: {} -> {}", oldVersion, newVersion);
    }
    
    @Override
    public void onReloadFailure(Exception e) {
        // 設定重載失敗，引擎會繼續使用舊設定
        alertService.sendAlert("Mask config reload failed", e);
    }
}
```

---

## 參數萃取 (Parameter Extraction)

Drain4J 能夠從日誌中萃取動態參數，包括遮罩產生的 placeholder 和 Drain 演算法泛化產生的萬用字元：

```java
ParseResult result = engine.parse("User john@example.com logged in from 192.168.1.100");

// 取得參數值列表
List<String> params = result.parameters();
// ["john@example.com", "192.168.1.100"]

// 取得完整參數資訊
List<ExtractedParameter> extractedParams = result.extractedParameters();
for (ExtractedParameter param : extractedParams) {
    System.out.println("Position: " + param.position());      // 參數位置
    System.out.println("Type: " + param.type());              // 參數類型（如 IP、EMAIL）
    System.out.println("Original: " + param.originalValue()); // 原始值
    System.out.println("Masked: " + param.maskedValue());     // 遮罩後的值
}
```

### ExtractedParameter

| 欄位 | 說明 |
|------|------|
| `position` | 參數在模板中的位置索引（從 0 開始） |
| `type` | 參數類型（如 `IP`、`EMAIL`、`*` 等） |
| `originalValue` | 原始值（遮罩前的實際內容） |
| `maskedValue` | 遮罩後的值（如 `<IP>`） |

---

## 狀態持久化 (State Persistence)

Drain4J 支援將引擎學習到的模板狀態持久化，以便跨程序重用：

### 儲存狀態

```java
import com.cht.drain4j.persist.DrainState;
import com.cht.drain4j.persist.DrainStateSerializer;

DrainEngine engine = new DrainEngine(config, masker);

// 解析一些日誌後...
engine.parse("User login from 192.168.1.100");
engine.parse("Error 404: Page not found");

// 建立狀態快照
DrainState state = engine.snapshot();

// 序列化為 JSON
DrainStateSerializer serializer = new DrainStateSerializer();
String json = serializer.toJson(state);

// 或儲存到檔案
serializer.saveToFile(state, Path.of("drain-state.json"));
```

### 還原狀態

```java
// 從檔案載入
DrainState state = serializer.loadFromFile(Path.of("drain-state.json"));

// 建立新引擎並還原狀態
DrainEngine engine = new DrainEngine(config, masker);
engine.restore(state);

// 繼續使用，已學習的模板會被保留
ParseResult result = engine.parse("User login from 10.0.0.50");
// 會匹配到之前學習的模板
```

### 注意事項

- 還原狀態時，`DrainConfig` 必須與儲存時相同（會驗證 configHash）
- 狀態包含版本資訊，確保向後相容性

---

## 正規表達式驗證器 (RegexValidator)

`RegexValidator` 提供對正規表達式進行安全性驗證的功能：

### 驗證項目

- Pattern 長度檢查（不超過 500 字元）
- 正規表達式語法正確性
- 危險的 pattern 構造（可能導致 ReDoS 攻擊）
- 過於寬鬆的 pattern（如 `.*` 和 `.+`）
- 數字 pattern 是否缺少 word boundaries

### 使用範例

```java
RegexValidator validator = new RegexValidator();

// 驗證安全的 pattern
ValidationResult result = validator.validate("\\d{3}-\\d{4}");
System.out.println("Valid: " + result.valid());  // true

// 驗證危險的 pattern（可能導致 ReDoS）
ValidationResult dangerous = validator.validate("(a+)+");
System.out.println("Valid: " + dangerous.valid());  // false
System.out.println("Errors: " + dangerous.errors());

// 驗證有警告的 pattern
ValidationResult permissive = validator.validate(".*");
System.out.println("Valid: " + permissive.valid());       // true
System.out.println("Warnings: " + permissive.warnings()); // 有警告
```

### 效能測試

```java
List<String> testData = List.of(
    "User logged in from 192.168.1.1",
    "Error: connection timeout"
);

ValidationResult result = validator.validateWithPerformanceTest(
    "\\b\\d+\\b",  // pattern
    testData,       // 測試資料
    "<NUM>"         // 替換字串
);
```

---

## 遷移工具 (MaskMigrationTool)

當需要升級遮罩設定版本時，`MaskMigrationTool` 可分析舊設定與新設定之間的模板映射關係：

```java
import com.cht.drain4j.migrate.MaskMigrationTool;
import com.cht.drain4j.migrate.TemplateMappingResult;

// 舊設定
MaskConfig oldConfig = MaskConfig.builder()
    .version("1.0")
    .rules(List.of(new MaskRule("NUM", "\\d+")))
    .build();

// 新設定（加入 IP 遮罩）
MaskConfig newConfig = MaskConfig.builder()
    .version("2.0")
    .rules(List.of(
        new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
        new MaskRule("NUM", "\\d+")
    ))
    .build();

// 準備日誌樣本
List<String> logSamples = List.of(
    "User logged in from 192.168.1.100",
    "Request took 100 ms"
);

// 執行遷移分析
MaskMigrationTool tool = new MaskMigrationTool();
TemplateMappingResult result = tool.buildMapping(oldConfig, newConfig, logSamples);

// 查看結果
System.out.println("Template mappings: " + result.templateMapping());
System.out.println("Merged templates: " + result.report().mergedTemplates());
System.out.println("Split templates: " + result.report().splitTemplates());
```

---

## 完整範例

以下是一個整合所有功能的完整範例：

```java
import com.cht.drain4j.config.*;
import com.cht.drain4j.core.*;
import com.cht.drain4j.mask.*;
import com.cht.drain4j.model.*;
import com.cht.drain4j.persist.*;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

public class ComprehensiveExample {
    public static void main(String[] args) {
        // === 步驟 1：驗證正規表達式 ===
        RegexValidator validator = new RegexValidator();
        List<MaskRule> rules = List.of(
            new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
            new MaskRule("EMAIL", "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"),
            new MaskRule("NUM", "\\b\\d+\\b")
        );
        
        for (MaskRule rule : rules) {
            ValidationResult vr = validator.validate(rule.regexPattern());
            if (!vr.valid()) {
                System.err.println("Invalid pattern: " + vr.errors());
                return;
            }
        }
        
        // === 步驟 2：建立設定 ===
        MaskConfig maskConfig = MaskConfig.builder()
            .version("1.0")
            .rules(rules)
            .build();
        
        // === 步驟 3：建立熱更新引擎 ===
        HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
            .drainConfig(DrainConfig.defaults())
            .maskConfigProvider(new StaticMaskConfigProvider(maskConfig))
            .autoReloadInterval(Duration.ofMinutes(5))
            .listener(new HotReloadListener() {
                @Override
                public void onReloadSuccess(String oldVer, String newVer) {
                    System.out.println("Reloaded: " + oldVer + " -> " + newVer);
                }
                @Override
                public void onReloadFailure(Exception e) {
                    System.err.println("Reload failed: " + e.getMessage());
                }
            })
            .build();
        
        try {
            // === 步驟 4：解析日誌 ===
            List<String> logs = List.of(
                "User john@example.com logged in from 192.168.1.100",
                "User jane@example.com logged in from 10.0.0.50",
                "Request processed in 150 ms"
            );
            
            for (String log : logs) {
                ParseResult result = engine.parse(log);
                System.out.println("Log: " + log);
                System.out.println("  Template: " + result.template());
                System.out.println("  Cluster: " + result.clusterId());
                System.out.println("  New: " + result.isNewCluster());
                System.out.println();
            }
            
            // === 步驟 5：儲存狀態 ===
            DrainState state = engine.snapshot();
            DrainStateSerializer serializer = new DrainStateSerializer();
            serializer.saveToFile(state, Path.of("drain-state.json"));
            System.out.println("State saved to drain-state.json");
            
        } finally {
            engine.close();
        }
    }
}
```

---

## API 參考

### 核心類別

| 類別 | 說明 |
|------|------|
| `DrainEngine` | 核心解析引擎 |
| `DrainConfig` | Drain 演算法設定 |
| `ParseResult` | 解析結果 |
| `HotReloadableDrainEngine` | 支援熱更新的引擎 |

### 遮罩相關

| 類別 | 說明 |
|------|------|
| `MaskConfig` | 遮罩設定 |
| `MaskRule` | 遮罩規則 |
| `LogMasker` | 日誌遮罩器 |
| `MaskConfigProvider` | 設定提供者介面 |
| `FileMaskConfigProvider` | 檔案設定提供者 |
| `StaticMaskConfigProvider` | 靜態設定提供者 |

### 參數萃取

| 類別 | 說明 |
|------|------|
| `ParameterExtractor` | 參數萃取器 |
| `ExtractedParameter` | 萃取的參數 |

### 持久化

| 類別 | 說明 |
|------|------|
| `DrainState` | 引擎狀態快照 |
| `DrainStateSerializer` | 狀態序列化器 |

### 工具類別

| 類別 | 說明 |
|------|------|
| `RegexValidator` | 正規表達式驗證器 |
| `MaskMigrationTool` | 遮罩設定遷移工具 |

---

## 最佳實踐

### 1. 遮罩規則排序

遮罩規則按照列表順序執行，因此：
- 將更精確的規則放在前面（如 IP 地址）
- 將更通用的規則放在後面（如純數字）

```java
List.of(
    new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),  // 精確
    new MaskRule("NUM", "\\b\\d+\\b")  // 通用
)
```

### 2. 正規表達式安全性

- 使用 `RegexValidator` 驗證所有自訂的正規表達式
- 避免使用可能導致 ReDoS 的巢狀量詞（如 `(a+)+`）
- 為數字 pattern 加入 word boundaries（`\b`）

### 3. 熱更新設定

- 選擇適當的自動重載間隔（通常 1-5 分鐘）
- 實作 `HotReloadListener` 以監控設定變更
- 使用 `FileMaskConfigProvider` 時確保檔案權限正確

### 4. 設定版本管理

- 為每個設定指定明確的版本號
- 使用 `MaskMigrationTool` 分析設定升級的影響
- 保留舊設定備份以便回滾

### 5. 資源管理

- 使用 try-with-resources 或在 finally 區塊中呼叫 `engine.close()`
- `HotReloadableDrainEngine` 實作了 `AutoCloseable` 介面

```java
try (HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
        .maskConfigProvider(provider)
        .build()) {
    // 使用引擎
}
```

---

## 效能調校

### 調整 DrainConfig 參數

| 場景 | 建議設定 |
|------|----------|
| 高精確度 | `similarityThreshold(0.6)`, `maxDepth(5)` |
| 低記憶體 | `maxClusters(500)`, `maxChildren(50)` |
| 快速收斂 | `parameterizeDirect(true)`, `similarityThreshold(0.3)` |

### 記憶體管理

- 設定 `maxClusters` 以限制記憶體使用（啟用 LRU 驅逐）
- 定期調用 `snapshot()` 並持久化狀態，必要時重建引擎

### 執行緒安全

`DrainEngine` 和 `HotReloadableDrainEngine` 都是執行緒安全的，可安全地從多個執行緒同時呼叫 `parse()` 方法。

---

## 常見問題

### Q: 如何處理多行日誌？

A: Drain4J 設計用於處理單行日誌。對於多行日誌，建議先進行預處理，將多行合併為單行後再解析。

### Q: 相似度閾值如何選擇？

A: 建議從 0.4 開始，根據實際日誌特性調整：
- 日誌格式變化大：降低閾值（0.3~0.4）
- 需要高精確度：提高閾值（0.5~0.6）

### Q: 如何處理日誌格式變更？

A: 使用 `MaskMigrationTool` 分析影響，並考慮：
1. 更新遮罩規則版本
2. 使用遷移工具建立模板映射
3. 在適當時機重置引擎或重建狀態

### Q: 狀態還原失敗怎麼辦？

A: 確認以下事項：
1. `DrainConfig` 參數必須與儲存時相同
2. 狀態檔案未損壞
3. 版本相容（檢查 `DrainState.CURRENT_VERSION`）

---

## 授權

MIT License

Copyright (c) 2024 CHT

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
