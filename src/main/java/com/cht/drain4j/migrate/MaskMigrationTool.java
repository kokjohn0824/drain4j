package com.cht.drain4j.migrate;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.Cluster;
import com.cht.drain4j.model.ParseResult;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 遮罩設定遷移工具。
 * <p>
 * 此類別提供遮罩設定從舊版本遷移至新版本的功能，透過重新解析日誌樣本
 * 來建立舊設定與新設定之間的模板映射關係。
 * </p>
 * <p>
 * 遷移工具會：
 * <ul>
 *   <li>使用舊設定解析日誌樣本，取得舊模板和叢集 ID</li>
 *   <li>使用新設定解析相同的日誌樣本，取得新模板和叢集 ID</li>
 *   <li>建立舊模板到新模板的映射</li>
 *   <li>建立舊叢集 ID 到新叢集 ID 的映射</li>
 *   <li>偵測模板合併（多個舊模板對應到同一個新模板）</li>
 *   <li>偵測模板分裂（一個舊模板對應到多個新模板）</li>
 * </ul>
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * MaskConfig oldConfig = MaskConfig.builder()
 *     .version("1.0")
 *     .rules(List.of(new MaskRule("NUM", "\\d+")))
 *     .build();
 *
 * MaskConfig newConfig = MaskConfig.builder()
 *     .version("2.0")
 *     .rules(List.of(
 *         new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
 *         new MaskRule("NUM", "\\d+")
 *     ))
 *     .build();
 *
 * List<String> logSamples = List.of(
 *     "User logged in from 192.168.1.100",
 *     "Connection from 10.0.0.1 established",
 *     "Request took 100 ms"
 * );
 *
 * MaskMigrationTool tool = new MaskMigrationTool();
 * TemplateMappingResult result = tool.buildMapping(oldConfig, newConfig, logSamples);
 *
 * System.out.println("Template mappings: " + result.templateMapping());
 * System.out.println("Cluster ID mappings: " + result.clusterIdMapping());
 * System.out.println("Report: " + result.report());
 * }</pre>
 *
 * @see MaskConfig
 * @see TemplateMappingResult
 * @see MigrationReport
 */
public class MaskMigrationTool {

    /**
     * 用於解析的 DrainConfig，使用預設值。
     */
    private final DrainConfig drainConfig;

    /**
     * 建立 MaskMigrationTool 實例，使用預設的 DrainConfig。
     */
    public MaskMigrationTool() {
        this(DrainConfig.defaults());
    }

    /**
     * 建立 MaskMigrationTool 實例，使用指定的 DrainConfig。
     *
     * @param drainConfig Drain 演算法設定
     * @throws IllegalArgumentException 若 drainConfig 為 null
     */
    public MaskMigrationTool(DrainConfig drainConfig) {
        if (drainConfig == null) {
            throw new IllegalArgumentException("drainConfig must not be null");
        }
        this.drainConfig = drainConfig;
    }

    /**
     * 建立遮罩設定遷移的模板映射。
     * <p>
     * 此方法會使用舊設定和新設定分別解析所有日誌樣本，
     * 然後建立舊模板到新模板的映射關係。同時偵測模板合併和分裂情況。
     * </p>
     *
     * @param oldConfig  舊的遮罩設定
     * @param newConfig  新的遮罩設定
     * @param logSamples 日誌樣本列表
     * @return 包含模板映射、叢集 ID 映射和遷移報告的結果
     * @throws IllegalArgumentException 若任何參數為 null
     */
    public TemplateMappingResult buildMapping(MaskConfig oldConfig,
                                               MaskConfig newConfig,
                                               List<String> logSamples) {
        validateInputs(oldConfig, newConfig, logSamples);

        if (logSamples.isEmpty()) {
            return TemplateMappingResult.empty();
        }

        // 建立遮罩器
        Masker oldMasker = new LogMasker(oldConfig);
        Masker newMasker = new LogMasker(newConfig);

        // 建立 DrainEngine 實例
        DrainEngine oldEngine = new DrainEngine(drainConfig, oldMasker);
        DrainEngine newEngine = new DrainEngine(drainConfig, newMasker);

        // 記錄每個日誌對應的舊/新解析結果
        List<ParseResultPair> parseResultPairs = new ArrayList<>(logSamples.size());

        // 解析所有日誌樣本
        for (String logLine : logSamples) {
            ParseResult oldResult = oldEngine.parse(logLine);
            ParseResult newResult = newEngine.parse(logLine);
            parseResultPairs.add(new ParseResultPair(logLine, oldResult, newResult));
        }

        // 建立映射和分析結果
        return analyzeAndBuildMapping(oldEngine, newEngine, parseResultPairs);
    }

    /**
     * 驗證輸入參數。
     *
     * @param oldConfig  舊設定
     * @param newConfig  新設定
     * @param logSamples 日誌樣本
     * @throws IllegalArgumentException 若任何參數為 null
     */
    private void validateInputs(MaskConfig oldConfig,
                                MaskConfig newConfig,
                                List<String> logSamples) {
        if (oldConfig == null) {
            throw new IllegalArgumentException("oldConfig must not be null");
        }
        if (newConfig == null) {
            throw new IllegalArgumentException("newConfig must not be null");
        }
        if (logSamples == null) {
            throw new IllegalArgumentException("logSamples must not be null");
        }
    }

    /**
     * 分析解析結果並建立映射。
     *
     * @param oldEngine        舊引擎
     * @param newEngine        新引擎
     * @param parseResultPairs 解析結果配對列表
     * @return 模板映射結果
     */
    private TemplateMappingResult analyzeAndBuildMapping(
            DrainEngine oldEngine,
            DrainEngine newEngine,
            List<ParseResultPair> parseResultPairs) {

        // 建立舊叢集 ID 到新叢集 ID 的映射 (一對多，用於偵測分裂)
        Map<Long, Set<Long>> oldToNewClusterIds = new HashMap<>();

        // 建立新叢集 ID 到舊叢集 ID 的映射 (一對多，用於偵測合併)
        Map<Long, Set<Long>> newToOldClusterIds = new HashMap<>();

        // 建立舊模板到新模板的映射 (一對多，用於偵測分裂)
        Map<String, Set<String>> oldToNewTemplates = new HashMap<>();

        // 建立新模板到舊模板的映射 (一對多，用於偵測合併)
        Map<String, Set<Long>> newTemplateToOldClusterIds = new HashMap<>();

        // 處理每個解析結果配對
        for (ParseResultPair pair : parseResultPairs) {
            long oldClusterId = pair.oldResult().clusterId();
            long newClusterId = pair.newResult().clusterId();
            String oldTemplate = pair.oldResult().template();
            String newTemplate = pair.newResult().template();

            // 更新叢集 ID 映射
            oldToNewClusterIds
                    .computeIfAbsent(oldClusterId, k -> new HashSet<>())
                    .add(newClusterId);

            newToOldClusterIds
                    .computeIfAbsent(newClusterId, k -> new HashSet<>())
                    .add(oldClusterId);

            // 更新模板映射
            oldToNewTemplates
                    .computeIfAbsent(oldTemplate, k -> new HashSet<>())
                    .add(newTemplate);

            newTemplateToOldClusterIds
                    .computeIfAbsent(newTemplate, k -> new HashSet<>())
                    .add(oldClusterId);
        }

        // 建立最終的模板映射（舊模板 -> 新模板，取第一個映射）
        Map<String, String> templateMapping = new HashMap<>();
        for (Map.Entry<String, Set<String>> entry : oldToNewTemplates.entrySet()) {
            // 如果有多個新模板，選擇第一個（分裂情況）
            templateMapping.put(entry.getKey(), entry.getValue().iterator().next());
        }

        // 建立最終的叢集 ID 映射
        Map<Long, Long> clusterIdMapping = new HashMap<>();
        for (Map.Entry<Long, Set<Long>> entry : oldToNewClusterIds.entrySet()) {
            // 如果有多個新叢集 ID，選擇第一個
            clusterIdMapping.put(entry.getKey(), entry.getValue().iterator().next());
        }

        // 偵測合併和分裂，產生警告
        List<String> warnings = new ArrayList<>();
        int mergedTemplates = detectMerges(newToOldClusterIds, oldEngine, warnings);
        int splitTemplates = detectSplits(oldToNewClusterIds, oldToNewTemplates, oldEngine, warnings);

        // 取得模板總數
        int totalOldTemplates = oldEngine.getClusterCount();
        int totalNewTemplates = newEngine.getClusterCount();

        // 建立遷移報告
        MigrationReport report = new MigrationReport(
                totalOldTemplates,
                totalNewTemplates,
                mergedTemplates,
                splitTemplates,
                warnings
        );

        return new TemplateMappingResult(templateMapping, clusterIdMapping, report);
    }

    /**
     * 偵測模板合併情況。
     * <p>
     * 當多個舊叢集 ID 對應到同一個新叢集 ID 時，表示發生了模板合併。
     * </p>
     *
     * @param newToOldClusterIds 新叢集 ID 到舊叢集 ID 的映射
     * @param oldEngine          舊引擎（用於取得模板字串）
     * @param warnings           警告列表（用於添加警告）
     * @return 合併的模板數量
     */
    private int detectMerges(Map<Long, Set<Long>> newToOldClusterIds,
                             DrainEngine oldEngine,
                             List<String> warnings) {
        int mergedCount = 0;

        for (Map.Entry<Long, Set<Long>> entry : newToOldClusterIds.entrySet()) {
            Set<Long> oldClusterIds = entry.getValue();
            if (oldClusterIds.size() > 1) {
                // 發生合併：多個舊模板合併為一個新模板
                mergedCount += oldClusterIds.size() - 1; // 計算被合併的數量

                // 取得舊模板字串用於警告訊息
                List<String> oldTemplates = getTemplatesFromClusterIds(oldClusterIds, oldEngine);

                warnings.add(String.format(
                        "Templates merged: [%s] -> cluster %d",
                        String.join(", ", oldTemplates),
                        entry.getKey()
                ));
            }
        }

        return mergedCount;
    }

    /**
     * 偵測模板分裂情況。
     * <p>
     * 當一個舊叢集 ID 對應到多個新叢集 ID 時，表示發生了模板分裂。
     * </p>
     *
     * @param oldToNewClusterIds 舊叢集 ID 到新叢集 ID 的映射
     * @param oldToNewTemplates  舊模板到新模板的映射
     * @param oldEngine          舊引擎（用於取得模板字串）
     * @param warnings           警告列表（用於添加警告）
     * @return 分裂的模板數量
     */
    private int detectSplits(Map<Long, Set<Long>> oldToNewClusterIds,
                             Map<String, Set<String>> oldToNewTemplates,
                             DrainEngine oldEngine,
                             List<String> warnings) {
        int splitCount = 0;

        for (Map.Entry<Long, Set<Long>> entry : oldToNewClusterIds.entrySet()) {
            Set<Long> newClusterIds = entry.getValue();
            if (newClusterIds.size() > 1) {
                // 發生分裂：一個舊模板分裂為多個新模板
                splitCount++;

                // 取得舊模板字串
                String oldTemplate = getTemplateFromClusterId(entry.getKey(), oldEngine);

                warnings.add(String.format(
                        "Template split: [%s] -> %d new clusters %s",
                        oldTemplate != null ? oldTemplate : "cluster " + entry.getKey(),
                        newClusterIds.size(),
                        newClusterIds
                ));
            }
        }

        return splitCount;
    }

    /**
     * 根據叢集 ID 列表取得模板字串列表。
     *
     * @param clusterIds 叢集 ID 集合
     * @param engine     DrainEngine 實例
     * @return 模板字串列表
     */
    private List<String> getTemplatesFromClusterIds(Collection<Long> clusterIds, DrainEngine engine) {
        List<String> templates = new ArrayList<>();

        for (Cluster cluster : engine.getClusterManager().getAllClusters()) {
            if (clusterIds.contains(cluster.getId())) {
                templates.add(cluster.getTemplateString());
            }
        }

        return templates;
    }

    /**
     * 根據叢集 ID 取得模板字串。
     *
     * @param clusterId 叢集 ID
     * @param engine    DrainEngine 實例
     * @return 模板字串，若找不到則回傳 null
     */
    private String getTemplateFromClusterId(Long clusterId, DrainEngine engine) {
        for (Cluster cluster : engine.getClusterManager().getAllClusters()) {
            if (cluster.getId() == clusterId) {
                return cluster.getTemplateString();
            }
        }
        return null;
    }

    /**
     * 取得使用的 DrainConfig。
     *
     * @return DrainConfig 設定
     */
    public DrainConfig getDrainConfig() {
        return drainConfig;
    }

    /**
     * 解析結果配對記錄，用於關聯同一日誌在舊/新設定下的解析結果。
     *
     * @param logLine   原始日誌行
     * @param oldResult 使用舊設定的解析結果
     * @param newResult 使用新設定的解析結果
     */
    private record ParseResultPair(
            String logLine,
            ParseResult oldResult,
            ParseResult newResult
    ) {
    }
}
