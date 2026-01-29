package com.cht.drain4j.migrate;

import java.util.Map;

/**
 * 模板映射結果 record。
 * <p>
 * 此 record 用於封裝遮罩設定遷移後的模板映射關係，
 * 包含舊模板到新模板的映射、舊叢集 ID 到新叢集 ID 的映射，
 * 以及遷移報告。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * Map<String, String> templateMapping = Map.of(
 *     "User <*> logged in from <*>", "User <*> logged in from <IP>"
 * );
 * Map<Long, Long> clusterIdMapping = Map.of(1L, 2L, 3L, 4L);
 * MigrationReport report = new MigrationReport(10, 8, 2, 0, List.of());
 * 
 * TemplateMappingResult result = new TemplateMappingResult(
 *     templateMapping, clusterIdMapping, report
 * );
 * 
 * System.out.println(result.templateMapping());    // {User <*> logged in from <*>=...}
 * System.out.println(result.clusterIdMapping());   // {1=2, 3=4}
 * System.out.println(result.report());             // MigrationReport[...]
 * }</pre>
 *
 * @param templateMapping   舊模板到新模板的映射，key 為舊模板字串，value 為新模板字串
 * @param clusterIdMapping  舊叢集 ID 到新叢集 ID 的映射
 * @param report            遷移報告，包含統計資訊和警告
 */
public record TemplateMappingResult(
        Map<String, String> templateMapping,
        Map<Long, Long> clusterIdMapping,
        MigrationReport report
) {
    /**
     * Compact constructor，負責參數驗證並確保映射不可變。
     *
     * @throws IllegalArgumentException 當 templateMapping 為 null 時拋出
     * @throws IllegalArgumentException 當 clusterIdMapping 為 null 時拋出
     * @throws IllegalArgumentException 當 report 為 null 時拋出
     */
    public TemplateMappingResult {
        if (templateMapping == null) {
            throw new IllegalArgumentException("templateMapping must not be null");
        }
        if (clusterIdMapping == null) {
            throw new IllegalArgumentException("clusterIdMapping must not be null");
        }
        if (report == null) {
            throw new IllegalArgumentException("report must not be null");
        }
        // 確保映射不可變
        templateMapping = Map.copyOf(templateMapping);
        clusterIdMapping = Map.copyOf(clusterIdMapping);
    }

    /**
     * 建立一個空的模板映射結果。
     * <p>
     * 此工廠方法用於表示沒有任何映射的情況。
     * </p>
     *
     * @return 空的模板映射結果
     */
    public static TemplateMappingResult empty() {
        return new TemplateMappingResult(
                Map.of(),
                Map.of(),
                MigrationReport.empty()
        );
    }

    /**
     * 檢查是否有任何模板映射。
     *
     * @return 如果有至少一個模板映射則回傳 true，否則回傳 false
     */
    public boolean hasTemplateMappings() {
        return !templateMapping.isEmpty();
    }

    /**
     * 檢查是否有任何叢集 ID 映射。
     *
     * @return 如果有至少一個叢集 ID 映射則回傳 true，否則回傳 false
     */
    public boolean hasClusterIdMappings() {
        return !clusterIdMapping.isEmpty();
    }

    /**
     * 取得模板映射的數量。
     *
     * @return 模板映射的數量
     */
    public int templateMappingCount() {
        return templateMapping.size();
    }

    /**
     * 取得叢集 ID 映射的數量。
     *
     * @return 叢集 ID 映射的數量
     */
    public int clusterIdMappingCount() {
        return clusterIdMapping.size();
    }

    /**
     * 根據舊模板查詢對應的新模板。
     *
     * @param oldTemplate 舊模板字串
     * @return 對應的新模板字串，若無映射則回傳 null
     */
    public String getNewTemplate(String oldTemplate) {
        return templateMapping.get(oldTemplate);
    }

    /**
     * 根據舊叢集 ID 查詢對應的新叢集 ID。
     *
     * @param oldClusterId 舊叢集 ID
     * @return 對應的新叢集 ID，若無映射則回傳 null
     */
    public Long getNewClusterId(Long oldClusterId) {
        return clusterIdMapping.get(oldClusterId);
    }
}
