# Drain4J - Java Log Template Mining Library

## 專案概述

**Drain4J** 是一個 production-grade 的 Java Drain 演算法實作，用於線上日誌模板挖掘 (online log template mining)。

### 核心特性

- **無需預訓練**：Drain 是線上演算法，可直接處理日誌並即時建構模板樹
- **高效能**：預編譯 regex、最小化記憶體分配
- **DB 驅動的遮罩設定**：支援從資料庫載入遮罩規則，便於 LLM 輔助的 mask 生成服務
- **可持久化**：支援模板樹狀態的儲存與還原
- **版本控制**：支援 mask 設定版本化，確保模板穩定性

---

## 架構設計

### Package 結構

```
com.cht.drain4j
├── api          // 公開 API 介面
├── config       // 設定類別 (DrainConfig, MaskConfig)
├── mask         // Regex 遮罩邏輯
├── core         // Drain 演算法核心實作
├── model        // 資料模型 (Cluster, TreeNode, Template)
├── extract      // 參數萃取
├── persist      // 狀態持久化
└── internal     // 內部工具類別
```

### 核心元件

| 元件 | 職責 |
|------|------|
| `DrainParser` | 主要進入點，處理日誌解析 |
| `LogMasker` | 套用 regex 規則進行遮罩 |
| `DrainTree` / `TreeNode` | 固定深度的前綴樹結構 |
| `Cluster` | 模板叢集，包含 ID、模板字串、統計資訊 |
| `DrainConfig` | 演算法參數設定 |
| `MaskConfig` | 遮罩規則設定 |

---

## Drain 演算法簡介

### 運作流程

```
Raw Log → Masking → Tokenization → Tree Traversal → Cluster Match/Create → Result
```

1. **遮罩 (Masking)**：套用 regex 規則，將變數部分替換為標記 (如 `<IP>`, `<UUID>`)
2. **分詞 (Tokenization)**：依空白切分為 token 序列
3. **樹狀搜尋**：沿固定深度樹查找候選叢集
4. **相似度比對**：計算與候選模板的相似度
5. **更新/建立**：若相似度 ≥ 閾值則合併，否則建立新叢集

### 關鍵特性

- **線上學習**：無需預訓練階段，每筆日誌即時更新模型
- **確定性**：相同設定 + 相同輸入 = 相同結果
- **泛化機制**：不匹配的 token 位置會被泛化為 `<*>`

---

## 遮罩系統

### 設定格式 (相容 Drain3)

```json
{
  "mask_prefix": "<",
  "mask_suffix": ">",
  "masking": [
    {"regex_pattern": "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b", "mask_with": "IP"},
    {"regex_pattern": "[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}", "mask_with": "UUID"},
    {"regex_pattern": "\\b\\d+\\b", "mask_with": "NUM"}
  ]
}
```

### 規則順序

規則依序套用，先定義的先處理。建議順序：
1. 更具體的 pattern 優先 (UUID > HEX)
2. 有明確邊界的優先 (IP > NUM)

### 支援 DB 載入

```java
interface MaskConfigProvider {
    MaskConfig load();
    long version();
}
```

---

## 關鍵設計決策

### 1. 執行緒模型

採用 **Single-writer, Multi-reader** 模式：
- 單一執行緒更新樹狀結構
- 可依 (service, maskVersion) 分片，每個分片獨立 parser

### 2. 熱更新策略

```java
AtomicReference<LogMasker> currentMasker;
// 更新時：建立新 Masker → 原子性交換 → 清除快取
```

### 3. 叢集管理

- `maxClusters`：叢集數量上限
- LRU 驅逐策略：依 `lastSeen` 時間戳驅逐
- 穩定的 `clusterId` 生成：單調遞增 + maskVersion 前綴

### 4. 版本遷移

當 mask 規則變更時：
- **推薦**：重新解析歷史日誌建立新模板
- **備選**：建立舊模板到新模板的映射表
- **最小化**：雙寫新舊版本，漸進遷移

---

## 公開 API 設計

### 核心介面

```java
// 主要進入點
interface DrainParser {
    ParseResult parse(String rawLine);
    DrainState snapshot();
    void restore(DrainState state);
}

// 解析結果
record ParseResult(
    long clusterId,
    String template,
    String maskedLine,
    List<String> parameters,
    double similarity,
    String maskVersion,
    boolean isNewCluster
) {}

// 遮罩器
interface Masker {
    String mask(String raw);
}
```

### 設定類別

```java
record DrainConfig(
    int maxDepth,
    int maxChildren,
    double similarityThreshold,
    int maxClusters
) {}

record MaskConfig(
    String version,
    String prefix,
    String suffix,
    List<MaskRule> rules
) {}
```

---

## 實作里程碑

| 階段 | 內容 |
|------|------|
| **M1: Core MVP** | Tokenizer, Tree + Clustering, Masker, 基礎測試 |
| **M2: Production Controls** | maxClusters + LRU, Metrics hooks, Snapshot/Restore |
| **M3: Parameter Extraction** | 參數萃取邏輯 |
| **M4: Hot Reload** | maskVersion, 原子性交換, 快取失效 |
| **M5: Hardening** | Fuzz tests, Regex 安全檢查, JMH 效能測試 |
| **M6: Benchmarking** | 與 Drain3 效能比較、正確性驗證、比較報告 |

---

## Maven 座標

```xml
<groupId>com.cht</groupId>
<artifactId>drain4j</artifactId>
```

### 模組規劃

- `drain4j-core` - 核心函式庫
- `drain4j-config-ini` - INI 格式設定載入器 (optional)
- `drain4j-persist-json` - JSON 持久化 (optional)
- `drain4j-bench` - JMH 效能測試
- `drain4j-examples` - 範例程式

---

## 參考資料

- [Drain3 (Python)](https://github.com/logpai/Drain3) - Python 實作
- [LogPai Drain](https://github.com/logpai/logparser) - 原始論文實作
