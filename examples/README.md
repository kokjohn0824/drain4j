# Drain4J 使用範例

本目錄包含 Drain4J 的使用範例，展示如何使用此函式庫進行日誌解析。

## 快速開始

### 1. 建置專案

```bash
# 在專案根目錄執行
mvn clean package -DskipTests
```

### 2. 執行範例

```bash
# 使用 Maven 執行範例
mvn exec:java -Dexec.mainClass="Drain4JExample"
```

## 範例說明

### Drain4JExample.java

主要範例檔案，包含以下四個使用情境：

1. **基本用法** - 使用預設設定快速開始
2. **自訂遮罩規則** - 設定 IP、Email 等敏感資料遮罩
3. **批次解析日誌** - 處理大量日誌並分析模板
4. **進階設定** - 自訂 Drain 演算法參數

## 在你的專案中使用 Drain4J

### Maven 依賴

將 Drain4J JAR 安裝到本地 Maven 倉庫：

```bash
mvn install -DskipTests
```

然後在你的 `pom.xml` 中加入：

```xml
<dependency>
    <groupId>com.cht</groupId>
    <artifactId>drain4j</artifactId>
    <version>1.0.0-SNAPSHOT</version>
</dependency>
```

### 基本使用方式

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
        // 1. 建立遮罩規則
        MaskConfig maskConfig = MaskConfig.builder()
            .version("1.0")
            .rules(List.of(
                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                new MaskRule("NUM", "\\b\\d+\\b")
            ))
            .build();

        // 2. 建立 Drain 設定
        DrainConfig drainConfig = DrainConfig.builder()
            .similarityThreshold(0.4)
            .maxClusters(1000)
            .build();

        // 3. 建立引擎
        DrainEngine engine = new DrainEngine(drainConfig, new LogMasker(maskConfig));

        // 4. 解析日誌
        ParseResult result = engine.parse("User login from 192.168.1.100 at port 8080");
        
        System.out.println("模板: " + result.template());
        System.out.println("叢集 ID: " + result.clusterId());
        System.out.println("參數: " + result.parameters());
    }
}
```

### 預期輸出

```
模板: User login from <IP> at port <NUM>
叢集 ID: 1
參數: [192.168.1.100, 8080]
```

## 核心 API

### DrainConfig

Drain 演算法設定參數：

| 參數 | 預設值 | 說明 |
|------|--------|------|
| `maxDepth` | 4 | 前綴樹最大深度 |
| `maxChildren` | 100 | 每個節點最大子節點數 |
| `similarityThreshold` | 0.4 | 相似度閾值 (0.0-1.0) |
| `maxClusters` | 0 | 最大叢集數 (0=無限) |
| `parameterizeDirect` | true | 是否自動將數字參數化 |

### MaskConfig

遮罩規則設定：

| 參數 | 預設值 | 說明 |
|------|--------|------|
| `version` | "1.0" | 設定版本號 |
| `prefix` | "<" | 遮罩標記前綴 |
| `suffix` | ">" | 遮罩標記後綴 |
| `rules` | [] | 遮罩規則列表 |

### ParseResult

解析結果包含：

| 欄位 | 說明 |
|------|------|
| `clusterId` | 叢集識別碼 |
| `template` | 日誌模板 |
| `maskedLine` | 遮罩後的日誌 |
| `parameters` | 萃取的參數列表 |
| `similarity` | 與模板的相似度 |
| `isNewCluster` | 是否為新叢集 |

## 常用遮罩規則

```java
// IP 位址
new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}")

// IPv6 位址
new MaskRule("IPv6", "([0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}")

// Email
new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}")

// URL
new MaskRule("URL", "https?://[\\w./%-]+")

// 時間戳 (ISO 8601)
new MaskRule("TIMESTAMP", "\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}")

// UUID
new MaskRule("UUID", "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

// 數字
new MaskRule("NUM", "\\b\\d+\\b")

// 十六進位值
new MaskRule("HEX", "0x[0-9a-fA-F]+")
```

## 效能建議

1. **重複使用 DrainEngine 實例** - 不要為每個日誌建立新的引擎
2. **設定 maxClusters** - 避免記憶體無限增長
3. **調整 similarityThreshold** - 較高值產生更多叢集，較低值合併更多日誌
4. **使用適當的 maxDepth** - 較大值提高精確度但增加記憶體使用
