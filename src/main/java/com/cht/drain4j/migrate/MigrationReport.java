package com.cht.drain4j.migrate;

import java.util.List;

/**
 * 遷移報告 record。
 * <p>
 * 此 record 用於描述遮罩設定遷移後的結果統計資訊，
 * 包含模板數量變化、合併/分裂情況以及警告訊息。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * List<String> warnings = List.of(
 *     "Templates merged: [1, 2] -> 1",
 *     "Template split: 3 -> [4, 5]"
 * );
 * MigrationReport report = new MigrationReport(10, 8, 2, 1, warnings);
 * 
 * System.out.println(report.totalOldTemplates());  // 10
 * System.out.println(report.totalNewTemplates());  // 8
 * System.out.println(report.mergedTemplates());    // 2
 * System.out.println(report.splitTemplates());     // 1
 * System.out.println(report.hasWarnings());        // true
 * }</pre>
 *
 * @param totalOldTemplates 舊設定的模板總數
 * @param totalNewTemplates 新設定的模板總數
 * @param mergedTemplates   被合併的模板數量（多個舊模板合併為一個新模板）
 * @param splitTemplates    被分裂的模板數量（一個舊模板分裂為多個新模板）
 * @param warnings          遷移過程中產生的警告訊息列表
 */
public record MigrationReport(
        int totalOldTemplates,
        int totalNewTemplates,
        int mergedTemplates,
        int splitTemplates,
        List<String> warnings
) {
    /**
     * Compact constructor，負責參數驗證並確保 warnings 列表不可變。
     *
     * @throws IllegalArgumentException 當 totalOldTemplates 為負數時拋出
     * @throws IllegalArgumentException 當 totalNewTemplates 為負數時拋出
     * @throws IllegalArgumentException 當 mergedTemplates 為負數時拋出
     * @throws IllegalArgumentException 當 splitTemplates 為負數時拋出
     * @throws IllegalArgumentException 當 warnings 為 null 時拋出
     */
    public MigrationReport {
        if (totalOldTemplates < 0) {
            throw new IllegalArgumentException("totalOldTemplates must not be negative");
        }
        if (totalNewTemplates < 0) {
            throw new IllegalArgumentException("totalNewTemplates must not be negative");
        }
        if (mergedTemplates < 0) {
            throw new IllegalArgumentException("mergedTemplates must not be negative");
        }
        if (splitTemplates < 0) {
            throw new IllegalArgumentException("splitTemplates must not be negative");
        }
        if (warnings == null) {
            throw new IllegalArgumentException("warnings must not be null");
        }
        // 確保 warnings 列表不可變
        warnings = List.copyOf(warnings);
    }

    /**
     * 建立一個空的遷移報告。
     * <p>
     * 此工廠方法用於表示沒有任何模板變化的情況。
     * </p>
     *
     * @return 空的遷移報告
     */
    public static MigrationReport empty() {
        return new MigrationReport(0, 0, 0, 0, List.of());
    }

    /**
     * 檢查是否有任何警告訊息。
     *
     * @return 如果有至少一個警告則回傳 true，否則回傳 false
     */
    public boolean hasWarnings() {
        return !warnings.isEmpty();
    }

    /**
     * 取得警告訊息的數量。
     *
     * @return 警告訊息的數量
     */
    public int warningCount() {
        return warnings.size();
    }

    /**
     * 檢查遷移是否導致模板數量減少（可能有合併發生）。
     *
     * @return 如果新模板數量少於舊模板數量則回傳 true
     */
    public boolean hasTemplateReduction() {
        return totalNewTemplates < totalOldTemplates;
    }

    /**
     * 檢查遷移是否導致模板數量增加（可能有分裂發生）。
     *
     * @return 如果新模板數量多於舊模板數量則回傳 true
     */
    public boolean hasTemplateExpansion() {
        return totalNewTemplates > totalOldTemplates;
    }

    /**
     * 計算模板數量的變化量。
     * <p>
     * 正值表示模板增加，負值表示模板減少，零表示沒有變化。
     * </p>
     *
     * @return 模板數量變化量（新模板數 - 舊模板數）
     */
    public int templateCountDelta() {
        return totalNewTemplates - totalOldTemplates;
    }
}
