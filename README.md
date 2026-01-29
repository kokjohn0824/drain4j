# Drain4J - Java 日誌解析引擎

Drain4J 是一個高效能的 Java 日誌解析引擎，基於 Drain 演算法實現日誌模板提取功能。此函式庫支援敏感資料遮罩、熱更新設定，以及遷移工具等進階功能。

## 目錄

- [快速開始](#快速開始)
- [核心功能](#核心功能)
- [遮罩設定 (Mask Configuration)](#遮罩設定-mask-configuration)
  - [MaskConfigProvider 介面](#maskconfigprovider-介面)
  - [FileMaskConfigProvider](#filemaskconfigprovider)
  - [StaticMaskConfigProvider](#staticmaskconfigprovider)
- [熱更新引擎 (Hot Reload)](#熱更新引擎-hot-reload)
  - [HotReloadableDrainEngine](#hotreloadabledrainengine)
  - [HotReloadListener](#hotreloadlistener)
- [正規表達式驗證器 (RegexValidator)](#正規表達式驗證器-regexvalidator)
- [遷移工具 (MaskMigrationTool)](#遷移工具-maskmigrationtool)
- [完整範例](#完整範例)
- [最佳實踐](#最佳實踐)

## 快速開始

### Maven 依賴

```xml
<dependency>
    <groupId>com.cht</groupId>
    <artifactId>drain4j</artifactId>
    <version>1.0.0</version>
</dependency>
```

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
        System.out.println("Cluster ID: " + result.clusterId());
    }
}
```

## 核心功能

- **日誌模板提取**：基於 Drain 演算法自動識別日誌模板
- **敏感資料遮罩**：支援自定義正規表達式遮罩規則
- **熱更新設定**：運行時動態更新遮罩設定，無需重啟應用
- **設定驗證**：內建正規表達式安全驗證器
- **遷移工具**：協助遮罩設定版本升級時的模板映射分析

---

## 遮罩設定 (Mask Configuration)

### MaskConfig

`MaskConfig` 定義了遮罩規則的完整設定：

```java
MaskConfig config = MaskConfig.builder()
    .version("1.0")                        // 設定版本號
    .prefix("<")                           // 遮罩標記前綴 (預設: "<")
    .suffix(">")                           // 遮罩標記後綴 (預設: ">")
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
// 參數: maskWith (遮罩名稱), regexPattern (正規表達式)
new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b")
```

遮罩後的結果會以 `<maskWith>` 的格式呈現，例如 `<IP>`、`<EMAIL>`。

---

### MaskConfigProvider 介面

`MaskConfigProvider` 介面定義了遮罩設定的載入與管理機制，支援多種設定來源：

```java
public interface MaskConfigProvider {
    /**
     * 載入遮罩設定
     */
    MaskConfig load();

    /**
     * 取得目前設定的版本號
     */
    long version();

    /**
     * 檢查設定是否有更新
     */
    default boolean checkForUpdate() {
        return false;
    }
}
```

#### 實作方式

你可以自訂 `MaskConfigProvider` 來支援不同的設定來源：

```java
// 範例：從資料庫載入設定
public class DatabaseMaskConfigProvider implements MaskConfigProvider {
    
    private final DataSource dataSource;
    private volatile long lastVersion = 0;
    
    public DatabaseMaskConfigProvider(DataSource dataSource) {
        this.dataSource = dataSource;
    }
    
    @Override
    public MaskConfig load() {
        // 從資料庫查詢設定
        try (Connection conn = dataSource.getConnection()) {
            // 查詢並建構 MaskConfig
            List<MaskRule> rules = queryRulesFromDB(conn);
            String version = queryVersionFromDB(conn);
            lastVersion = System.currentTimeMillis();
            
            return MaskConfig.builder()
                .version(version)
                .rules(rules)
                .build();
        } catch (SQLException e) {
            throw new MaskConfigProvider.ConfigLoadException("Failed to load from DB", e);
        }
    }
    
    @Override
    public long version() {
        return lastVersion;
    }
    
    @Override
    public boolean checkForUpdate() {
        // 檢查資料庫中是否有更新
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
import com.cht.drain4j.config.FileMaskConfigProvider;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskConfigProvider;

import java.io.File;

public class FileMaskConfigExample {
    public static void main(String[] args) {
        // 方式一：使用檔案路徑字串
        MaskConfigProvider provider = new FileMaskConfigProvider("config/mask-config.json");
        
        // 方式二：使用 File 物件
        MaskConfigProvider provider2 = new FileMaskConfigProvider(new File("config/mask-config.json"));
        
        // 載入設定
        MaskConfig config = provider.load();
        System.out.println("Loaded config version: " + config.version());
        System.out.println("Rules count: " + config.rules().size());
        
        // 定期檢查更新
        if (provider.checkForUpdate()) {
            System.out.println("Config file has been modified, reloading...");
            config = provider.load();
        }
    }
}
```

---

### StaticMaskConfigProvider

提供固定的遮罩設定，不支援熱更新。適用於設定在啟動時已確定且運行期間不需變更的場景。

```java
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.config.StaticMaskConfigProvider;

import java.util.List;

public class StaticMaskConfigExample {
    public static void main(String[] args) {
        // 建立固定的遮罩設定
        MaskConfig config = MaskConfig.builder()
            .version("1.0")
            .rules(List.of(
                new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
                new MaskRule("NUM", "\\b\\d+\\b")
            ))
            .build();
        
        // 建立靜態設定提供者
        StaticMaskConfigProvider provider = new StaticMaskConfigProvider(config);
        
        // checkForUpdate() 永遠回傳 false
        System.out.println("Has update: " + provider.checkForUpdate()); // false
    }
}
```

---

## 熱更新引擎 (Hot Reload)

### HotReloadableDrainEngine

`HotReloadableDrainEngine` 擴展了標準 `DrainEngine` 的功能，增加了動態更新遮罩設定的能力。透過 `AtomicReference` 實現無鎖的原子性交換，確保在更新過程中不會影響正在進行的解析操作。

#### 主要功能

- 支援手動觸發重載 (`reload()`)
- 支援自動定期檢查更新 (透過 `autoReloadInterval`)
- 使用 `AtomicReference` 進行無鎖的原子性切換
- 支援 `HotReloadListener` 監聽重載事件
- 執行緒安全，所有公開方法都可以安全地從多個執行緒同時呼叫

#### 使用範例

```java
import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.FileMaskConfigProvider;
import com.cht.drain4j.config.MaskConfigProvider;
import com.cht.drain4j.core.HotReloadableDrainEngine;
import com.cht.drain4j.core.HotReloadListener;
import com.cht.drain4j.model.ParseResult;

import java.time.Duration;
import java.util.logging.Logger;

public class HotReloadExample {
    private static final Logger logger = Logger.getLogger(HotReloadExample.class.getName());
    
    public static void main(String[] args) {
        // 1. 建立設定提供者
        MaskConfigProvider provider = new FileMaskConfigProvider("config/mask-config.json");
        
        // 2. 建立支援熱更新的引擎
        HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
            .drainConfig(DrainConfig.defaults())
            .maskConfigProvider(provider)
            .autoReloadInterval(Duration.ofMinutes(5))  // 每 5 分鐘自動檢查更新
            .listener(new HotReloadListener() {
                @Override
                public void onReloadSuccess(String oldVersion, String newVersion) {
                    logger.info("Config reloaded: " + oldVersion + " -> " + newVersion);
                }
                
                @Override
                public void onReloadFailure(Exception e) {
                    logger.severe("Reload failed: " + e.getMessage());
                }
            })
            .build();
        
        try {
            // 3. 使用引擎解析日誌
            ParseResult result = engine.parse("User login from 192.168.1.100");
            System.out.println("Template: " + result.template());
            
            // 4. 手動觸發重載（當設定變更時）
            boolean success = engine.reload();
            System.out.println("Manual reload success: " + success);
            
            // 5. 查看當前遮罩設定版本
            System.out.println("Current mask version: " + engine.getCurrentMaskVersion());
            
        } finally {
            // 6. 關閉引擎（停止自動重載排程器）
            engine.close();
        }
    }
}
```

#### Builder 參數說明

| 方法 | 說明 | 必填 |
|------|------|------|
| `maskConfigProvider(MaskConfigProvider)` | 遮罩設定提供者 | ✓ |
| `drainConfig(DrainConfig)` | Drain 演算法設定 | 否 (預設: `DrainConfig.defaults()`) |
| `autoReloadInterval(Duration)` | 自動重載間隔 | 否 |
| `reloadIntervalSeconds(long)` | 自動重載間隔（秒） | 否 |
| `metrics(DrainMetrics)` | 指標收集器 | 否 |
| `listener(HotReloadListener)` | 熱更新監聽器 | 否 |

---

### HotReloadListener

熱更新事件監聽器介面，用於接收遮罩設定熱更新的成功或失敗通知。

```java
import com.cht.drain4j.core.HotReloadListener;

public class MyReloadListener implements HotReloadListener {
    
    @Override
    public void onReloadSuccess(String oldVersion, String newVersion) {
        // 設定重載成功時呼叫
        System.out.println("Mask config reloaded: " + oldVersion + " -> " + newVersion);
        
        // 可用於：
        // - 記錄日誌
        // - 發送告警通知
        // - 更新監控指標
    }
    
    @Override
    public void onReloadFailure(Exception e) {
        // 設定重載失敗時呼叫
        // 注意：失敗時引擎會繼續使用舊設定
        System.err.println("Failed to reload mask config: " + e.getMessage());
        
        // 可用於：
        // - 發送錯誤告警
        // - 觸發降級策略
    }
}
```

---

## 正規表達式驗證器 (RegexValidator)

`RegexValidator` 提供對正規表達式進行安全性驗證的功能，可以檢測可能導致效能問題的危險 pattern。

### 驗證項目

- Pattern 長度檢查（不超過 500 字元）
- 正規表達式語法正確性
- 危險的 pattern 構造（可能導致 ReDoS 攻擊）
- 過於寬鬆的 pattern（如 `.*` 和 `.+`）
- 數字 pattern 是否缺少 word boundaries

### 基本使用

```java
import com.cht.drain4j.mask.RegexValidator;
import com.cht.drain4j.mask.RegexValidator.ValidationResult;

public class RegexValidatorExample {
    public static void main(String[] args) {
        RegexValidator validator = new RegexValidator();
        
        // 1. 驗證有效的 pattern
        ValidationResult result = validator.validate("\\d{3}-\\d{4}");
        System.out.println("Valid: " + result.valid());  // true
        
        // 2. 驗證危險的 pattern（可能導致 ReDoS）
        ValidationResult dangerous = validator.validate("(a+)+");
        System.out.println("Valid: " + dangerous.valid());  // false
        System.out.println("Errors: " + dangerous.errors());
        // ["Pattern contains dangerous nested quantifiers that may cause ReDoS: '(a+)+'"]
        
        // 3. 驗證過於寬鬆的 pattern（會產生警告但仍有效）
        ValidationResult permissive = validator.validate(".*");
        System.out.println("Valid: " + permissive.valid());  // true
        System.out.println("Has warnings: " + permissive.hasWarnings());  // true
        System.out.println("Warnings: " + permissive.warnings());
        // ["Pattern '.*' is overly permissive and may match unintended content..."]
        
        // 4. 檢查數字 pattern 的 word boundaries
        ValidationResult digitPattern = validator.validate("\\d+");
        System.out.println("Warnings: " + digitPattern.warnings());
        // ["Pattern contains digit matching without word boundaries (\\b)..."]
    }
}
```

### 效能測試

使用 `validateWithPerformanceTest` 方法可以對測試資料執行實際的效能測試：

```java
import com.cht.drain4j.mask.RegexValidator;
import com.cht.drain4j.mask.RegexValidator.ValidationResult;

import java.util.List;

public class PerformanceTestExample {
    public static void main(String[] args) {
        RegexValidator validator = new RegexValidator();
        
        // 準備測試資料
        List<String> testData = List.of(
            "User logged in from 192.168.1.1",
            "Error: connection timeout after 30s",
            "Processing order #12345",
            "Email sent to user@example.com"
        );
        
        // 驗證 pattern 並測試效能
        ValidationResult result = validator.validateWithPerformanceTest(
            "\\b\\d+\\b",    // pattern
            testData,        // 測試資料
            "<NUM>"          // 替換字串
        );
        
        if (result.valid()) {
            System.out.println("Pattern is safe to use");
            if (result.hasWarnings()) {
                System.out.println("Warnings: " + result.warnings());
            }
        } else {
            System.out.println("Pattern validation failed!");
            System.out.println("Errors: " + result.errors());
        }
    }
}
```

### ValidationResult API

```java
// 靜態工廠方法
ValidationResult.success()                    // 建立成功結果
ValidationResult.failure(String error)        // 建立失敗結果
ValidationResult.withWarnings(List<String>)   // 建立帶警告的結果

// 實例方法
result.valid()        // boolean: 是否驗證通過
result.errors()       // List<String>: 錯誤訊息列表
result.warnings()     // List<String>: 警告訊息列表
result.hasErrors()    // boolean: 是否有錯誤
result.hasWarnings()  // boolean: 是否有警告
```

---

## 遷移工具 (MaskMigrationTool)

`MaskMigrationTool` 提供遮罩設定從舊版本遷移至新版本的功能，透過重新解析日誌樣本來建立舊設定與新設定之間的模板映射關係。

### 主要功能

- 使用舊設定解析日誌樣本，取得舊模板和叢集 ID
- 使用新設定解析相同的日誌樣本，取得新模板和叢集 ID
- 建立舊模板到新模板的映射
- 建立舊叢集 ID 到新叢集 ID 的映射
- 偵測模板合併（多個舊模板對應到同一個新模板）
- 偵測模板分裂（一個舊模板對應到多個新模板）

### 使用範例

```java
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.migrate.MaskMigrationTool;
import com.cht.drain4j.migrate.MigrationReport;
import com.cht.drain4j.migrate.TemplateMappingResult;

import java.util.List;

public class MigrationExample {
    public static void main(String[] args) {
        // 1. 定義舊的遮罩設定
        MaskConfig oldConfig = MaskConfig.builder()
            .version("1.0")
            .rules(List.of(
                new MaskRule("NUM", "\\d+")  // 簡單的數字遮罩
            ))
            .build();
        
        // 2. 定義新的遮罩設定（加入更精確的 IP 遮罩）
        MaskConfig newConfig = MaskConfig.builder()
            .version("2.0")
            .rules(List.of(
                new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
                new MaskRule("NUM", "\\d+")
            ))
            .build();
        
        // 3. 準備日誌樣本
        List<String> logSamples = List.of(
            "User logged in from 192.168.1.100",
            "Connection from 10.0.0.1 established",
            "Request took 100 ms",
            "Processing order 12345",
            "User logged in from 172.16.0.50"
        );
        
        // 4. 執行遷移分析
        MaskMigrationTool tool = new MaskMigrationTool();
        TemplateMappingResult result = tool.buildMapping(oldConfig, newConfig, logSamples);
        
        // 5. 查看結果
        System.out.println("=== Template Mappings ===");
        result.templateMapping().forEach((oldTemplate, newTemplate) -> {
            System.out.println(oldTemplate + " -> " + newTemplate);
        });
        
        System.out.println("\n=== Cluster ID Mappings ===");
        result.clusterIdMapping().forEach((oldId, newId) -> {
            System.out.println(oldId + " -> " + newId);
        });
        
        // 6. 查看遷移報告
        MigrationReport report = result.report();
        System.out.println("\n=== Migration Report ===");
        System.out.println("Total old templates: " + report.totalOldTemplates());
        System.out.println("Total new templates: " + report.totalNewTemplates());
        System.out.println("Merged templates: " + report.mergedTemplates());
        System.out.println("Split templates: " + report.splitTemplates());
        System.out.println("Template count delta: " + report.templateCountDelta());
        
        // 7. 檢查警告
        if (report.hasWarnings()) {
            System.out.println("\n=== Warnings ===");
            report.warnings().forEach(System.out::println);
        }
    }
}
```

### MigrationReport API

```java
// 基本統計
report.totalOldTemplates()   // int: 舊設定的模板總數
report.totalNewTemplates()   // int: 新設定的模板總數
report.mergedTemplates()     // int: 被合併的模板數量
report.splitTemplates()      // int: 被分裂的模板數量

// 輔助方法
report.templateCountDelta()     // int: 模板數量變化量（新 - 舊）
report.hasTemplateReduction()   // boolean: 模板數量是否減少
report.hasTemplateExpansion()   // boolean: 模板數量是否增加

// 警告相關
report.warnings()       // List<String>: 警告訊息列表
report.hasWarnings()    // boolean: 是否有警告
report.warningCount()   // int: 警告數量
```

### TemplateMappingResult API

```java
// 映射查詢
result.templateMapping()           // Map<String, String>: 模板映射
result.clusterIdMapping()          // Map<Long, Long>: 叢集 ID 映射
result.getNewTemplate(oldTemplate) // String: 根據舊模板取得新模板
result.getNewClusterId(oldId)      // Long: 根據舊 ID 取得新 ID

// 輔助方法
result.hasTemplateMappings()       // boolean: 是否有模板映射
result.hasClusterIdMappings()      // boolean: 是否有 ID 映射
result.templateMappingCount()      // int: 模板映射數量
result.clusterIdMappingCount()     // int: ID 映射數量

// 報告
result.report()                    // MigrationReport: 遷移報告
```

---

## 完整範例

以下是一個整合所有功能的完整範例：

```java
import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.FileMaskConfigProvider;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskConfigProvider;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.HotReloadableDrainEngine;
import com.cht.drain4j.core.HotReloadListener;
import com.cht.drain4j.mask.RegexValidator;
import com.cht.drain4j.mask.RegexValidator.ValidationResult;
import com.cht.drain4j.migrate.MaskMigrationTool;
import com.cht.drain4j.migrate.TemplateMappingResult;
import com.cht.drain4j.model.ParseResult;

import java.time.Duration;
import java.util.List;
import java.util.logging.Logger;

public class ComprehensiveExample {
    private static final Logger logger = Logger.getLogger(ComprehensiveExample.class.getName());
    
    public static void main(String[] args) {
        // === Step 1: 驗證正規表達式安全性 ===
        RegexValidator validator = new RegexValidator();
        List<MaskRule> rules = List.of(
            new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
            new MaskRule("EMAIL", "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"),
            new MaskRule("NUM", "\\b\\d+\\b")
        );
        
        System.out.println("=== Validating Regex Patterns ===");
        for (MaskRule rule : rules) {
            ValidationResult result = validator.validate(rule.regexPattern());
            if (!result.valid()) {
                System.err.println("Invalid pattern for " + rule.maskWith() + ": " + result.errors());
                return;
            }
            if (result.hasWarnings()) {
                System.out.println("Warnings for " + rule.maskWith() + ": " + result.warnings());
            } else {
                System.out.println("Pattern for " + rule.maskWith() + " is valid");
            }
        }
        
        // === Step 2: 建立設定提供者 ===
        // 方式 A: 使用檔案設定
        // MaskConfigProvider provider = new FileMaskConfigProvider("config/mask-config.json");
        
        // 方式 B: 使用靜態設定
        MaskConfig staticConfig = MaskConfig.builder()
            .version("1.0")
            .rules(rules)
            .build();
        
        // === Step 3: 建立熱更新引擎 ===
        System.out.println("\n=== Creating Hot Reloadable Engine ===");
        HotReloadableDrainEngine engine = HotReloadableDrainEngine.builder()
            .drainConfig(DrainConfig.defaults())
            .maskConfigProvider(new com.cht.drain4j.config.StaticMaskConfigProvider(staticConfig))
            .autoReloadInterval(Duration.ofMinutes(5))
            .listener(new HotReloadListener() {
                @Override
                public void onReloadSuccess(String oldVersion, String newVersion) {
                    logger.info("Config reloaded: " + oldVersion + " -> " + newVersion);
                }
                
                @Override
                public void onReloadFailure(Exception e) {
                    logger.severe("Reload failed: " + e.getMessage());
                }
            })
            .build();
        
        try {
            // === Step 4: 解析日誌 ===
            System.out.println("\n=== Parsing Logs ===");
            List<String> logs = List.of(
                "User john@example.com logged in from 192.168.1.100",
                "User jane@example.com logged in from 10.0.0.50",
                "Request processed in 150 ms",
                "Error: connection timeout after 30 seconds"
            );
            
            for (String log : logs) {
                ParseResult result = engine.parse(log);
                System.out.println("Original: " + log);
                System.out.println("Template: " + result.template());
                System.out.println("Cluster ID: " + result.clusterId());
                System.out.println();
            }
            
            // === Step 5: 遷移分析（如果需要升級設定） ===
            System.out.println("=== Migration Analysis ===");
            MaskConfig newConfig = MaskConfig.builder()
                .version("2.0")
                .rules(List.of(
                    new MaskRule("IPV4", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
                    new MaskRule("EMAIL", "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Z|a-z]{2,}\\b"),
                    new MaskRule("DURATION", "\\b\\d+\\s*(ms|seconds?|minutes?)\\b"),
                    new MaskRule("NUM", "\\b\\d+\\b")
                ))
                .build();
            
            MaskMigrationTool migrationTool = new MaskMigrationTool();
            TemplateMappingResult migrationResult = migrationTool.buildMapping(
                staticConfig, newConfig, logs
            );
            
            System.out.println("Template count change: " + migrationResult.report().templateCountDelta());
            if (migrationResult.report().hasWarnings()) {
                System.out.println("Migration warnings:");
                migrationResult.report().warnings().forEach(w -> System.out.println("  - " + w));
            }
            
        } finally {
            // === Step 6: 關閉引擎 ===
            engine.close();
            System.out.println("\nEngine closed.");
        }
    }
}
```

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

## 授權

MIT License
