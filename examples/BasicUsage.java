package examples;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.extract.ExtractedParameter;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.ParseResult;

import java.util.List;

/**
 * Drain4J 基本使用範例。
 * <p>
 * 此範例展示如何使用 Drain4J 進行日誌解析，包含：</p>
 * <ul>
 *   <li>建立 DrainConfig 設定</li>
 *   <li>建立 MaskConfig 遮罩規則</li>
 *   <li>使用 DrainEngine 解析日誌</li>
 *   <li>處理解析結果</li>
 * </ul>
 * 
 * <h2>執行方式</h2>
 * <pre>{@code
 * # 從專案根目錄編譯並執行
 * mvn compile exec:java -Dexec.mainClass="examples.BasicUsage"
 * }</pre>
 */
public class BasicUsage {

    public static void main(String[] args) {
        System.out.println("=== Drain4J 基本使用範例 ===\n");

        // ========================================
        // 步驟 1：建立 Drain 演算法設定
        // ========================================
        // DrainConfig 定義了日誌解析的核心參數
        DrainConfig drainConfig = DrainConfig.builder()
                // 前綴樹最大深度，較大的深度可以提高叢集精確度
                .maxDepth(4)
                // 每個節點的最大子節點數
                .maxChildren(100)
                // 相似度閾值，用於判斷日誌是否屬於同一叢集
                // 較高的值會產生更多叢集但更精確
                .similarityThreshold(0.4)
                // 最大叢集數量，0 表示無限制
                // 設定正整數會啟用 LRU 驅逐機制
                .maxClusters(1000)
                // 是否將包含數字的 token 直接參數化
                .parameterizeDirect(true)
                .build();

        // 也可以使用預設設定
        // DrainConfig defaultConfig = DrainConfig.defaults();

        System.out.println("步驟 1：Drain 設定已建立");
        System.out.println("  - maxDepth: " + drainConfig.maxDepth());
        System.out.println("  - similarityThreshold: " + drainConfig.similarityThreshold());
        System.out.println();

        // ========================================
        // 步驟 2：建立遮罩規則設定
        // ========================================
        // MaskConfig 定義了哪些敏感資料需要被遮罩處理
        MaskConfig maskConfig = MaskConfig.builder()
                // 版本號，用於追蹤遮罩規則的變更
                .version("1.0")
                // 遮罩標記的前後綴（預設為 < 和 >）
                .prefix("<")
                .suffix(">")
                // 定義遮罩規則
                .rules(List.of(
                        // IP 位址遮罩規則
                        new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                        // 電子郵件遮罩規則
                        new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}"),
                        // 數字遮罩規則（獨立的數字）
                        new MaskRule("NUM", "\\b\\d+\\b")
                ))
                .build();

        System.out.println("步驟 2：遮罩設定已建立");
        System.out.println("  - version: " + maskConfig.version());
        System.out.println("  - 規則數量: " + maskConfig.rules().size());
        System.out.println();

        // ========================================
        // 步驟 3：建立遮罩器和引擎
        // ========================================
        // LogMasker 會根據 MaskConfig 中的規則對日誌進行遮罩處理
        Masker masker = new LogMasker(maskConfig);

        // DrainEngine 是核心解析引擎
        DrainEngine engine = new DrainEngine(drainConfig, masker);

        System.out.println("步驟 3：DrainEngine 已建立");
        System.out.println("  - 初始叢集數量: " + engine.getClusterCount());
        System.out.println();

        // ========================================
        // 步驟 4：解析日誌
        // ========================================
        System.out.println("步驟 4：開始解析日誌\n");

        // 準備範例日誌
        String[] sampleLogs = {
                // 登入相關日誌
                "User john logged in from 192.168.1.100",
                "User alice logged in from 10.0.0.50",
                "User bob logged in from 172.16.0.1",
                
                // 錯誤日誌
                "Error 404: Page not found",
                "Error 500: Internal server error",
                "Error 403: Access denied",
                
                // 交易日誌
                "Transaction completed: amount=1500, user=john@example.com",
                "Transaction completed: amount=2500, user=alice@example.com",
                
                // 系統日誌
                "System started in 3500 ms",
                "System started in 4200 ms",
                
                // 再次解析相同模式，驗證叢集匹配
                "User mary logged in from 192.168.1.200"
        };

        // 逐一解析日誌
        for (String log : sampleLogs) {
            ParseResult result = engine.parse(log);
            printParseResult(log, result);
        }

        // ========================================
        // 步驟 5：檢視結果統計
        // ========================================
        System.out.println("\n=== 解析結果統計 ===");
        System.out.println("總叢集數量: " + engine.getClusterCount());
        System.out.println();

        // ========================================
        // 步驟 6：重置引擎（可選）
        // ========================================
        // 如果需要清除所有學習到的模板，可以使用 reset() 方法
        // engine.reset();
        // System.out.println("引擎已重置，叢集數量: " + engine.getClusterCount());

        System.out.println("=== 範例執行完成 ===");
    }

    /**
     * 印出解析結果的詳細資訊。
     *
     * @param originalLog 原始日誌
     * @param result      解析結果
     */
    private static void printParseResult(String originalLog, ParseResult result) {
        System.out.println("原始日誌: " + originalLog);
        System.out.println("  叢集 ID: " + result.clusterId());
        System.out.println("  模板: " + result.template());
        System.out.println("  遮罩後: " + result.maskedLine());
        System.out.println("  是否新叢集: " + (result.isNewCluster() ? "是" : "否"));
        System.out.println("  相似度: " + String.format("%.2f", result.similarity()));
        
        // 顯示萃取的參數
        List<String> params = result.parameters();
        if (!params.isEmpty()) {
            System.out.println("  參數值: " + params);
        }
        
        // 顯示萃取的完整參數資訊
        List<ExtractedParameter> extractedParams = result.extractedParameters();
        if (!extractedParams.isEmpty()) {
            System.out.println("  萃取參數:");
            for (ExtractedParameter param : extractedParams) {
                System.out.println("    - 類型: " + param.type() + 
                                   ", 原始值: " + param.originalValue() +
                                   ", 位置: " + param.position());
            }
        }
        
        System.out.println();
    }
}
