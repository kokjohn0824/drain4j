# Drain4J 實作計畫文件

本目錄包含 Drain4J 專案的詳細實作計畫。

## 文件目錄

| 文件 | 說明 |
|------|------|
| [01-milestone-core-mvp.md](./01-milestone-core-mvp.md) | 核心 MVP 實作 |
| [02-milestone-production-controls.md](./02-milestone-production-controls.md) | 生產環境控制機制 |
| [03-milestone-parameter-extraction.md](./03-milestone-parameter-extraction.md) | 參數萃取功能 |
| [04-milestone-hot-reload.md](./04-milestone-hot-reload.md) | 熱更新與版本控制 |
| [05-milestone-hardening.md](./05-milestone-hardening.md) | 強化與效能優化 |
| [06-milestone-benchmarking-drain3.md](./06-milestone-benchmarking-drain3.md) | 與 Drain3 效能比較 |

## 實作順序

```
M1: Core MVP
    ↓
M2: Production Controls
    ↓
M3: Parameter Extraction
    ↓
M4: Hot Reload
    ↓
M5: Hardening
    ↓
M6: Benchmarking with Drain3
```

## 各階段概述

### Milestone 1: Core MVP

建立 Drain4J 的基礎功能：
- 專案結構與依賴設定
- 設定類別 (`DrainConfig`, `MaskConfig`)
- 資料模型 (`Cluster`, `TreeNode`, `ParseResult`)
- 遮罩器 (`LogMasker`)
- 核心演算法 (`DrainEngine`)
- 基礎單元測試

### Milestone 2: Production Controls

新增生產環境所需的控制機制：
- 叢集數量限制 (`maxClusters`)
- LRU 驅逐策略
- `ClusterManager` 管理叢集生命週期
- 指標收集 (`DrainMetrics`)
- 狀態快照與還原 (`DrainState`)

### Milestone 3: Parameter Extraction

實作參數萃取功能：
- 遮罩過程中捕獲原始值 (`MaskCapture`)
- `CapturingLogMasker` 增強版遮罩器
- `ParameterExtractor` 參數萃取器
- 增強的 `ParseResult` 包含萃取參數

### Milestone 4: Hot Reload & Versioning

實作設定熱更新機制：
- `MaskConfigProvider` 設定提供者介面
- `HotReloadableDrainEngine` 支援熱更新
- Regex 安全驗證器
- 設定遷移工具 (`MaskMigrationTool`)

### Milestone 5: Hardening

強化穩定性、安全性與效能：
- Fuzz 測試
- 輸入驗證與防護 (`InputGuard`)
- JMH 效能基準測試
- 記憶體效率優化
- 文件與範例程式
- CI/CD 整合

### Milestone 6: Benchmarking with Drain3

與原始 Python 實作 Drain3 進行效能比較：
- 標準資料集準備 (LogHub)
- Python Drain3 效能測試腳本
- Drain4J JMH 比較測試
- 正確性驗證 (叢集一致性)
- 比較報告產生器
- 預期目標：吞吐量 >5x 於 Drain3

## 快速開始

完成 M1 後，即可使用基本功能：

```java
// 設定
MaskConfig maskConfig = new MaskConfig("v1", "<", ">", List.of(
    new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
    new MaskRule("NUM", "\\b\\d+\\b")
));

DrainConfig drainConfig = DrainConfig.defaults();
DrainEngine engine = new DrainEngine(drainConfig, new LogMasker(maskConfig), null);

// 解析日誌
ParseResult result = engine.parse("Connection from 192.168.1.1 port 8080");

System.out.println("Cluster ID: " + result.clusterId());
System.out.println("Template: " + result.template());
```

## 設計原則

1. **簡單優先**：從最小可行方案開始，逐步增加功能
2. **測試驅動**：每個功能都有對應的測試
3. **向後相容**：API 變更時考慮既有使用者
4. **效能意識**：關鍵路徑避免不必要的記憶體分配
5. **安全第一**：驗證所有外部輸入，防範 regex DoS
