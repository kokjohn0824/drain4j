import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.ParseResult;

import java.util.Arrays;
import java.util.List;

/**
 * Drain4J 使用範例
 * <p>
 * 此範例展示如何使用 Drain4J 來解析日誌訊息、
 * 萃取模板和參數。
 * </p>
 * 
 * <h2>執行方式</h2>
 * <pre>
 * # 先建置專案
 * mvn clean package -DskipTests
 * 
 * # 執行範例
 * mvn exec:java -Dexec.mainClass="Drain4JExample"
 * </pre>
 */
public class Drain4JExample {

    public static void main(String[] args) {
        System.out.println("=".repeat(60));
        System.out.println(" Drain4J - 日誌解析範例");
        System.out.println("=".repeat(60));
        System.out.println();

        // 範例 1：基本用法（使用預設設定）
        basicExample();
        
        // 範例 2：自訂遮罩規則
        customMaskExample();
        
        // 範例 3：批次解析日誌
        batchParsingExample();
        
        // 範例 4：進階設定
        advancedConfigExample();
    }

    /**
     * 範例 1：基本用法
     * 展示如何使用預設設定快速開始解析日誌
     */
    private static void basicExample() {
        System.out.println("【範例 1】基本用法");
        System.out.println("-".repeat(40));

        // 1. 建立設定（使用預設值）
        DrainConfig config = DrainConfig.defaults();
        
        // 2. 建立遮罩器（空設定，不進行遮罩）
        Masker masker = new LogMasker(MaskConfig.empty());
        
        // 3. 建立 DrainEngine
        DrainEngine engine = new DrainEngine(config, masker);
        
        // 4. 解析日誌
        String[] logs = {
            "User john logged in successfully",
            "User mary logged in successfully",
            "User bob logged in successfully",
            "Connection timeout after 30 seconds",
            "Connection timeout after 60 seconds"
        };
        
        for (String log : logs) {
            ParseResult result = engine.parse(log);
            printResult(log, result);
        }
        
        System.out.println("\n叢集數量: " + engine.getClusterCount());
        System.out.println();
    }

    /**
     * 範例 2：自訂遮罩規則
     * 展示如何設定遮罩規則來處理敏感資料
     */
    private static void customMaskExample() {
        System.out.println("【範例 2】自訂遮罩規則");
        System.out.println("-".repeat(40));

        // 定義遮罩規則
        List<MaskRule> rules = Arrays.asList(
            // IP 位址
            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
            // 電子郵件
            new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
            // 數字序列（如 ID、連接埠等）
            new MaskRule("NUM", "\\b\\d+\\b")
        );
        
        MaskConfig maskConfig = MaskConfig.builder()
            .version("1.0")
            .rules(rules)
            .build();
        
        DrainConfig drainConfig = DrainConfig.defaults();
        Masker masker = new LogMasker(maskConfig);
        DrainEngine engine = new DrainEngine(drainConfig, masker);
        
        // 解析包含敏感資料的日誌
        String[] logs = {
            "User john@example.com logged in from 192.168.1.100",
            "User mary@test.org logged in from 10.0.0.50",
            "Connection from 172.16.0.1 on port 8080 established",
            "Connection from 192.168.1.200 on port 3306 established",
            "Request ID 12345 completed in 150 ms",
            "Request ID 67890 completed in 200 ms"
        };
        
        for (String log : logs) {
            ParseResult result = engine.parse(log);
            printResult(log, result);
        }
        
        System.out.println("\n叢集數量: " + engine.getClusterCount());
        System.out.println();
    }

    /**
     * 範例 3：批次解析日誌
     * 展示如何處理大量日誌並分析模板
     */
    private static void batchParsingExample() {
        System.out.println("【範例 3】批次解析日誌");
        System.out.println("-".repeat(40));

        // 建立引擎
        DrainConfig config = DrainConfig.builder()
            .similarityThreshold(0.5)
            .build();
            
        List<MaskRule> rules = List.of(
            new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
            new MaskRule("NUM", "\\b\\d+\\b")
        );
        
        MaskConfig maskConfig = MaskConfig.builder()
            .version("1.0")
            .rules(rules)
            .build();
            
        Masker masker = new LogMasker(maskConfig);
        DrainEngine engine = new DrainEngine(config, masker);
        
        // 模擬批次日誌資料
        String[] logPatterns = {
            "INFO Server started on port %d",
            "DEBUG Processing request from %s",
            "WARN Connection timeout from %s after %d ms",
            "ERROR Failed to connect to database at %s:%d",
            "INFO User %s logged in from %s"
        };
        
        // 產生模擬日誌
        int totalLogs = 0;
        int newClusters = 0;
        
        for (int i = 0; i < 100; i++) {
            String log = switch (i % 5) {
                case 0 -> String.format(logPatterns[0], 8080 + (i % 3));
                case 1 -> String.format(logPatterns[1], "192.168.1." + (i % 256));
                case 2 -> String.format(logPatterns[2], "10.0.0." + (i % 256), 1000 + i);
                case 3 -> String.format(logPatterns[3], "db-server", 3306 + (i % 10));
                default -> String.format(logPatterns[4], "user" + i, "172.16.0." + (i % 256));
            };
            
            ParseResult result = engine.parse(log);
            totalLogs++;
            if (result.isNewCluster()) {
                newClusters++;
            }
        }
        
        System.out.println("處理日誌數量: " + totalLogs);
        System.out.println("新建叢集數量: " + newClusters);
        System.out.println("最終叢集數量: " + engine.getClusterCount());
        System.out.println();
    }

    /**
     * 範例 4：進階設定
     * 展示如何調整 Drain 演算法參數
     */
    private static void advancedConfigExample() {
        System.out.println("【範例 4】進階設定");
        System.out.println("-".repeat(40));

        // 自訂 Drain 設定
        DrainConfig config = DrainConfig.builder()
            .maxDepth(5)                    // 增加樹深度，提高精確度
            .maxChildren(50)                // 限制每個節點的子節點數
            .similarityThreshold(0.4)       // 調整相似度閾值
            .maxClusters(1000)              // 設定最大叢集數（啟用 LRU）
            .parameterizeDirect(true)       // 自動將數字參數化
            .build();
        
        // 自訂遮罩設定（使用自訂前後綴）
        MaskConfig maskConfig = MaskConfig.builder()
            .version("2.0")
            .prefix("{{")
            .suffix("}}")
            .rules(List.of(
                new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                new MaskRule("TIMESTAMP", "\\d{4}-\\d{2}-\\d{2}[T ]\\d{2}:\\d{2}:\\d{2}"),
                new MaskRule("UUID", "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
            ))
            .build();
        
        Masker masker = new LogMasker(maskConfig);
        DrainEngine engine = new DrainEngine(config, masker);
        
        // 顯示設定資訊
        System.out.println("Drain 設定:");
        System.out.println("  - 樹深度: " + config.maxDepth());
        System.out.println("  - 最大子節點: " + config.maxChildren());
        System.out.println("  - 相似度閾值: " + config.similarityThreshold());
        System.out.println("  - 最大叢集數: " + config.maxClusters());
        System.out.println("  - 自動參數化數字: " + config.parameterizeDirect());
        System.out.println();
        
        // 解析帶有時間戳和 UUID 的日誌
        String[] logs = {
            "2024-01-15T10:30:00 Request a1b2c3d4-e5f6-7890-abcd-ef1234567890 started",
            "2024-01-15T10:30:01 Request f0e9d8c7-b6a5-4321-9876-543210fedcba started",
            "2024-01-15T10:30:02 Connection from 192.168.1.100 established",
            "2024-01-15T10:30:03 Connection from 10.0.0.50 established"
        };
        
        for (String log : logs) {
            ParseResult result = engine.parse(log);
            System.out.println("原始日誌: " + log);
            System.out.println("遮罩結果: " + result.maskedLine());
            System.out.println("模板:     " + result.template());
            System.out.println("叢集 ID:  " + result.clusterId());
            System.out.println("新叢集:   " + result.isNewCluster());
            System.out.println();
        }
        
        System.out.println("最終叢集數量: " + engine.getClusterCount());
    }

    /**
     * 輔助方法：列印解析結果
     */
    private static void printResult(String original, ParseResult result) {
        System.out.println("原始:   " + original);
        System.out.println("模板:   " + result.template());
        System.out.println("叢集ID: " + result.clusterId() + 
                          (result.isNewCluster() ? " (新)" : " (已存在)"));
        if (!result.parameters().isEmpty()) {
            System.out.println("參數:   " + result.parameters());
        }
        System.out.println();
    }
}
