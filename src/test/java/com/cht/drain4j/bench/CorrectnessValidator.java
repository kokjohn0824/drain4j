package com.cht.drain4j.bench;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 正確性驗證器，用於比較 Drain4J 與 Drain3 的輸出結果。
 * <p>
 * 提供全面的驗證功能，包括：
 * <ul>
 *   <li>載入 Drain3 輸出的 JSON 結果</li>
 *   <li>計算叢集數量差異</li>
 *   <li>模板相似度計算（使用 Jaccard 或編輯距離）</li>
 *   <li>叢集分配一致性計算</li>
 * </ul>
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 載入 Drain3 結果
 * CorrectnessValidator validator = new CorrectnessValidator();
 * Drain3Result drain3Result = validator.loadDrain3Result(Paths.get("drain3_output.json"));
 *
 * // 執行驗證
 * ValidationResult result = validator.validate(drain4jClusters, drain3Result);
 *
 * // 檢查結果
 * if (result.isWithinTolerance(0.05)) {
 *     System.out.println("驗證通過！");
 * }
 * }</pre>
 *
 * @see ValidationResult
 * @see Drain3Result
 * @see TemplateSimilarity
 */
public final class CorrectnessValidator {

    /**
     * 預設的叢集數量差異容許值（5%）。
     */
    public static final double DEFAULT_CLUSTER_COUNT_TOLERANCE = 0.05;

    /**
     * 預設的模板相似度閾值（0.8）。
     */
    public static final double DEFAULT_SIMILARITY_THRESHOLD = 0.8;

    /**
     * JSON 解析器。
     */
    private final ObjectMapper objectMapper;

    /**
     * 建立一個新的 CorrectnessValidator 實例。
     */
    public CorrectnessValidator() {
        this.objectMapper = new ObjectMapper();
    }

    // ========== Drain3 結果載入 ==========

    /**
     * 從 JSON 檔案載入 Drain3 輸出結果。
     * <p>
     * 支援以下 Drain3 JSON 格式：
     * <pre>{@code
     * {
     *   "clusters": [
     *     {
     *       "cluster_id": 1,
     *       "size": 100,
     *       "template": "User <*> logged in from <*>"
     *     },
     *     ...
     *   ],
     *   "log_assignments": {
     *     "log_line_1": 1,
     *     "log_line_2": 2,
     *     ...
     *   }
     * }
     * }</pre>
     * </p>
     *
     * @param jsonPath JSON 檔案路徑
     * @return Drain3 結果
     * @throws IOException 若檔案讀取或解析失敗
     * @throws IllegalArgumentException 若 jsonPath 為 null
     */
    public Drain3Result loadDrain3Result(Path jsonPath) throws IOException {
        validateNotNull(jsonPath, "jsonPath");

        try (InputStream is = Files.newInputStream(jsonPath)) {
            return loadDrain3Result(is);
        }
    }

    /**
     * 從 InputStream 載入 Drain3 輸出結果。
     *
     * @param inputStream 輸入串流
     * @return Drain3 結果
     * @throws IOException 若讀取或解析失敗
     * @throws IllegalArgumentException 若 inputStream 為 null
     */
    public Drain3Result loadDrain3Result(InputStream inputStream) throws IOException {
        validateNotNull(inputStream, "inputStream");

        JsonNode root = objectMapper.readTree(inputStream);
        return parseDrain3Result(root);
    }

    /**
     * 從 JSON 字串載入 Drain3 輸出結果。
     *
     * @param jsonContent JSON 字串
     * @return Drain3 結果
     * @throws IOException 若解析失敗
     * @throws IllegalArgumentException 若 jsonContent 為 null 或空白
     */
    public Drain3Result loadDrain3ResultFromString(String jsonContent) throws IOException {
        validateNotNull(jsonContent, "jsonContent");
        if (jsonContent.isBlank()) {
            throw new IllegalArgumentException("jsonContent cannot be blank");
        }

        JsonNode root = objectMapper.readTree(jsonContent);
        return parseDrain3Result(root);
    }

    /**
     * 解析 Drain3 JSON 結構。
     */
    private Drain3Result parseDrain3Result(JsonNode root) {
        List<Drain3Cluster> clusters = new ArrayList<>();
        Map<String, Integer> logAssignments = new HashMap<>();

        // 解析 clusters
        JsonNode clustersNode = root.get("clusters");
        if (clustersNode != null && clustersNode.isArray()) {
            for (JsonNode clusterNode : clustersNode) {
                int clusterId = clusterNode.has("cluster_id") 
                    ? clusterNode.get("cluster_id").asInt()
                    : clusterNode.get("id").asInt();
                long size = clusterNode.has("size") 
                    ? clusterNode.get("size").asLong()
                    : 1L;
                String template = clusterNode.has("template")
                    ? clusterNode.get("template").asText()
                    : clusterNode.get("template_mined").asText("");

                clusters.add(new Drain3Cluster(clusterId, size, template));
            }
        }

        // 解析 log_assignments（如果存在）
        JsonNode assignmentsNode = root.get("log_assignments");
        if (assignmentsNode != null && assignmentsNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = assignmentsNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                logAssignments.put(entry.getKey(), entry.getValue().asInt());
            }
        }

        return new Drain3Result(clusters, logAssignments);
    }

    // ========== 驗證方法 ==========

    /**
     * 執行完整驗證，比較 Drain4J 叢集與 Drain3 結果。
     *
     * @param drain4jTemplates Drain4J 產生的模板集合
     * @param drain3Result Drain3 輸出結果
     * @return 驗證結果
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public ValidationResult validate(Set<String> drain4jTemplates, Drain3Result drain3Result) {
        validateNotNull(drain4jTemplates, "drain4jTemplates");
        validateNotNull(drain3Result, "drain3Result");

        // 提取 Drain3 模板
        Set<String> drain3Templates = drain3Result.clusters().stream()
                .map(Drain3Cluster::template)
                .collect(Collectors.toSet());

        // 計算各項指標
        int drain4jClusterCount = drain4jTemplates.size();
        int drain3ClusterCount = drain3Templates.size();
        double clusterCountDifferenceRatio = calculateClusterCountDifferenceRatio(
                drain4jClusterCount, drain3ClusterCount);

        // 計算模板相似度
        TemplateSimilarity.CollectionComparisonStats similarityStats =
                TemplateSimilarity.compareCollections(drain4jTemplates, drain3Templates);

        // 找出最佳匹配
        List<TemplateSimilarity.TemplateMatch> matches =
                TemplateSimilarity.findBestMatches(drain4jTemplates, drain3Templates);

        // 計算高相似度匹配數量
        long highSimilarityMatches = matches.stream()
                .filter(m -> m.similarity() >= DEFAULT_SIMILARITY_THRESHOLD)
                .count();
        double highSimilarityRatio = drain4jClusterCount == 0 ? 0.0 :
                (double) highSimilarityMatches / drain4jClusterCount;

        // 計算精確匹配數量
        long exactMatches = matches.stream()
                .filter(m -> m.similarity() >= 0.9999)
                .count();
        double exactMatchRatio = drain4jClusterCount == 0 ? 0.0 :
                (double) exactMatches / drain4jClusterCount;

        return new ValidationResult(
                drain4jClusterCount,
                drain3ClusterCount,
                clusterCountDifferenceRatio,
                similarityStats.overallSimilarity(),
                similarityStats.setJaccardSimilarity(),
                similarityStats.avgMatchSimilarity(),
                similarityStats.minMatchSimilarity(),
                similarityStats.maxMatchSimilarity(),
                highSimilarityRatio,
                exactMatchRatio,
                matches
        );
    }

    /**
     * 驗證 Drain4J 叢集與 Drain3 結果，使用叢集 ID 對應表計算分配一致性。
     *
     * @param drain4jTemplates Drain4J 產生的模板集合
     * @param drain4jAssignments Drain4J 的日誌分配（日誌行 -&gt; 叢集 ID）
     * @param drain3Result Drain3 輸出結果
     * @return 驗證結果
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public ValidationResultWithAssignment validateWithAssignments(
            Set<String> drain4jTemplates,
            Map<String, Integer> drain4jAssignments,
            Drain3Result drain3Result) {

        validateNotNull(drain4jTemplates, "drain4jTemplates");
        validateNotNull(drain4jAssignments, "drain4jAssignments");
        validateNotNull(drain3Result, "drain3Result");

        // 先計算基本驗證結果
        ValidationResult baseResult = validate(drain4jTemplates, drain3Result);

        // 計算叢集分配一致性
        double assignmentConsistency = calculateAssignmentConsistency(
                drain4jAssignments, drain3Result.logAssignments());

        return new ValidationResultWithAssignment(baseResult, assignmentConsistency);
    }

    // ========== 指標計算方法 ==========

    /**
     * 計算叢集數量差異比率。
     * <p>
     * 公式：|count1 - count2| / max(count1, count2)
     * </p>
     *
     * @param count1 第一個叢集數量
     * @param count2 第二個叢集數量
     * @return 差異比率，範圍 [0.0, 1.0]
     */
    public double calculateClusterCountDifferenceRatio(int count1, int count2) {
        if (count1 == 0 && count2 == 0) {
            return 0.0;
        }
        int max = Math.max(count1, count2);
        int diff = Math.abs(count1 - count2);
        return (double) diff / max;
    }

    /**
     * 計算叢集分配一致性。
     * <p>
     * 比較兩個實作對相同日誌行的叢集分配。
     * 使用模板匹配來對應不同的叢集 ID。
     * </p>
     *
     * @param assignments1 第一個實作的分配
     * @param assignments2 第二個實作的分配
     * @return 一致性比率，範圍 [0.0, 1.0]
     */
    public double calculateAssignmentConsistency(
            Map<String, Integer> assignments1,
            Map<String, Integer> assignments2) {

        if (assignments1 == null || assignments2 == null) {
            return 0.0;
        }
        if (assignments1.isEmpty() && assignments2.isEmpty()) {
            return 1.0;
        }
        if (assignments1.isEmpty() || assignments2.isEmpty()) {
            return 0.0;
        }

        // 找出共同的日誌行
        Set<String> commonLogs = new HashSet<>(assignments1.keySet());
        commonLogs.retainAll(assignments2.keySet());

        if (commonLogs.isEmpty()) {
            return 0.0;
        }

        // 建立叢集 ID 對應表
        // 基於 assignments1 的叢集 ID -> assignments2 的叢集 ID 的多數映射
        Map<Integer, Map<Integer, Integer>> clusterMapping = new HashMap<>();
        for (String log : commonLogs) {
            int id1 = assignments1.get(log);
            int id2 = assignments2.get(log);
            clusterMapping
                    .computeIfAbsent(id1, k -> new HashMap<>())
                    .merge(id2, 1, Integer::sum);
        }

        // 為每個 assignments1 的叢集找出最常對應的 assignments2 叢集
        Map<Integer, Integer> bestMapping = new HashMap<>();
        for (Map.Entry<Integer, Map<Integer, Integer>> entry : clusterMapping.entrySet()) {
            int id1 = entry.getKey();
            int bestId2 = entry.getValue().entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .orElse(-1);
            bestMapping.put(id1, bestId2);
        }

        // 計算一致性
        int consistent = 0;
        for (String log : commonLogs) {
            int id1 = assignments1.get(log);
            int id2 = assignments2.get(log);
            if (bestMapping.get(id1).equals(id2)) {
                consistent++;
            }
        }

        return (double) consistent / commonLogs.size();
    }

    /**
     * 計算加權的叢集分配一致性，考慮叢集大小。
     *
     * @param assignments1 第一個實作的分配
     * @param assignments2 第二個實作的分配
     * @param clusterSizes1 第一個實作的叢集大小
     * @return 加權一致性比率
     */
    public double calculateWeightedAssignmentConsistency(
            Map<String, Integer> assignments1,
            Map<String, Integer> assignments2,
            Map<Integer, Long> clusterSizes1) {

        if (assignments1 == null || assignments2 == null) {
            return 0.0;
        }

        Set<String> commonLogs = new HashSet<>(assignments1.keySet());
        commonLogs.retainAll(assignments2.keySet());

        if (commonLogs.isEmpty()) {
            return 0.0;
        }

        // 建立叢集 ID 對應表（與 calculateAssignmentConsistency 相同）
        Map<Integer, Map<Integer, Integer>> clusterMapping = new HashMap<>();
        for (String log : commonLogs) {
            int id1 = assignments1.get(log);
            int id2 = assignments2.get(log);
            clusterMapping
                    .computeIfAbsent(id1, k -> new HashMap<>())
                    .merge(id2, 1, Integer::sum);
        }

        Map<Integer, Integer> bestMapping = new HashMap<>();
        for (Map.Entry<Integer, Map<Integer, Integer>> entry : clusterMapping.entrySet()) {
            int bestId2 = entry.getValue().entrySet().stream()
                    .max(Map.Entry.comparingByValue())
                    .map(Map.Entry::getKey)
                    .orElse(-1);
            bestMapping.put(entry.getKey(), bestId2);
        }

        // 計算加權一致性
        double weightedConsistent = 0;
        double totalWeight = 0;

        for (String log : commonLogs) {
            int id1 = assignments1.get(log);
            int id2 = assignments2.get(log);
            double weight = clusterSizes1 != null
                    ? clusterSizes1.getOrDefault(id1, 1L)
                    : 1.0;

            totalWeight += weight;
            if (bestMapping.getOrDefault(id1, -1).equals(id2)) {
                weightedConsistent += weight;
            }
        }

        return totalWeight == 0 ? 0.0 : weightedConsistent / totalWeight;
    }

    // ========== 輔助方法 ==========

    /**
     * 檢查驗證結果是否在容許範圍內。
     *
     * @param result 驗證結果
     * @param clusterCountTolerance 叢集數量差異容許值
     * @param minSimilarity 最小相似度要求
     * @return 若在容許範圍內則返回 true
     */
    public boolean isWithinTolerance(
            ValidationResult result,
            double clusterCountTolerance,
            double minSimilarity) {

        return result.clusterCountDifferenceRatio() <= clusterCountTolerance
                && result.overallSimilarity() >= minSimilarity;
    }

    /**
     * 使用預設閾值檢查驗證結果是否在容許範圍內。
     *
     * @param result 驗證結果
     * @return 若在容許範圍內則返回 true
     */
    public boolean isWithinDefaultTolerance(ValidationResult result) {
        return isWithinTolerance(result, DEFAULT_CLUSTER_COUNT_TOLERANCE, DEFAULT_SIMILARITY_THRESHOLD);
    }

    /**
     * 產生驗證報告字串。
     *
     * @param result 驗證結果
     * @return 格式化的報告字串
     */
    public String generateReport(ValidationResult result) {
        StringBuilder sb = new StringBuilder();
        sb.append("=== 正確性驗證報告 ===\n\n");

        sb.append("【叢集數量】\n");
        sb.append(String.format("  Drain4J 叢集數: %d\n", result.drain4jClusterCount()));
        sb.append(String.format("  Drain3 叢集數: %d\n", result.drain3ClusterCount()));
        sb.append(String.format("  差異比率: %.2f%% %s\n",
                result.clusterCountDifferenceRatio() * 100,
                result.clusterCountDifferenceRatio() <= DEFAULT_CLUSTER_COUNT_TOLERANCE ? "✓" : "✗"));

        sb.append("\n【模板相似度】\n");
        sb.append(String.format("  整體相似度: %.4f\n", result.overallSimilarity()));
        sb.append(String.format("  集合 Jaccard 相似度: %.4f\n", result.setJaccardSimilarity()));
        sb.append(String.format("  平均匹配相似度: %.4f\n", result.avgMatchSimilarity()));
        sb.append(String.format("  最小匹配相似度: %.4f\n", result.minMatchSimilarity()));
        sb.append(String.format("  最大匹配相似度: %.4f\n", result.maxMatchSimilarity()));

        sb.append("\n【匹配統計】\n");
        sb.append(String.format("  高相似度匹配比率 (≥%.0f%%): %.2f%%\n",
                DEFAULT_SIMILARITY_THRESHOLD * 100, result.highSimilarityRatio() * 100));
        sb.append(String.format("  精確匹配比率: %.2f%%\n", result.exactMatchRatio() * 100));

        sb.append("\n【驗證結論】\n");
        boolean passed = isWithinDefaultTolerance(result);
        sb.append(String.format("  狀態: %s\n", passed ? "通過 ✓" : "未通過 ✗"));

        return sb.toString();
    }

    /**
     * 驗證參數非 null。
     */
    private static void validateNotNull(Object obj, String name) {
        if (obj == null) {
            throw new IllegalArgumentException(name + " cannot be null");
        }
    }

    // ========== 資料類別 ==========

    /**
     * Drain3 叢集資訊。
     *
     * @param clusterId 叢集 ID
     * @param size 叢集大小（日誌數量）
     * @param template 模板字串
     */
    public record Drain3Cluster(int clusterId, long size, String template) {
        @Override
        public String toString() {
            return String.format("Drain3Cluster{id=%d, size=%d, template='%s'}",
                    clusterId, size, template);
        }
    }

    /**
     * Drain3 輸出結果。
     *
     * @param clusters 叢集列表
     * @param logAssignments 日誌行到叢集 ID 的對應（可為空）
     */
    public record Drain3Result(
            List<Drain3Cluster> clusters,
            Map<String, Integer> logAssignments
    ) {
        /**
         * 取得叢集數量。
         *
         * @return 叢集數量
         */
        public int getClusterCount() {
            return clusters.size();
        }

        /**
         * 取得所有模板的集合。
         *
         * @return 模板集合
         */
        public Set<String> getTemplates() {
            return clusters.stream()
                    .map(Drain3Cluster::template)
                    .collect(Collectors.toSet());
        }

        /**
         * 取得總日誌數量。
         *
         * @return 總日誌數量
         */
        public long getTotalLogCount() {
            return clusters.stream()
                    .mapToLong(Drain3Cluster::size)
                    .sum();
        }

        @Override
        public String toString() {
            return String.format("Drain3Result{clusters=%d, assignments=%d, totalLogs=%d}",
                    clusters.size(), logAssignments.size(), getTotalLogCount());
        }
    }

    /**
     * 驗證結果。
     *
     * @param drain4jClusterCount Drain4J 叢集數量
     * @param drain3ClusterCount Drain3 叢集數量
     * @param clusterCountDifferenceRatio 叢集數量差異比率
     * @param overallSimilarity 整體模板相似度
     * @param setJaccardSimilarity 集合 Jaccard 相似度
     * @param avgMatchSimilarity 平均匹配相似度
     * @param minMatchSimilarity 最小匹配相似度
     * @param maxMatchSimilarity 最大匹配相似度
     * @param highSimilarityRatio 高相似度匹配比率
     * @param exactMatchRatio 精確匹配比率
     * @param matches 模板匹配列表
     */
    public record ValidationResult(
            int drain4jClusterCount,
            int drain3ClusterCount,
            double clusterCountDifferenceRatio,
            double overallSimilarity,
            double setJaccardSimilarity,
            double avgMatchSimilarity,
            double minMatchSimilarity,
            double maxMatchSimilarity,
            double highSimilarityRatio,
            double exactMatchRatio,
            List<TemplateSimilarity.TemplateMatch> matches
    ) {
        /**
         * 檢查叢集數量差異是否在指定容許範圍內。
         *
         * @param tolerance 容許值（例如 0.05 表示 5%）
         * @return 若在容許範圍內則返回 true
         */
        public boolean isClusterCountWithinTolerance(double tolerance) {
            return clusterCountDifferenceRatio <= tolerance;
        }

        /**
         * 檢查是否在預設容許範圍內。
         *
         * @return 若叢集數量差異 &lt;= 5% 且整體相似度 &gt;= 0.8 則返回 true
         */
        public boolean isWithinDefaultTolerance() {
            return clusterCountDifferenceRatio <= DEFAULT_CLUSTER_COUNT_TOLERANCE
                    && overallSimilarity >= DEFAULT_SIMILARITY_THRESHOLD;
        }

        @Override
        public String toString() {
            return String.format(
                    "ValidationResult{d4j=%d, d3=%d, diff=%.2f%%, overall=%.4f, " +
                            "jaccard=%.4f, avgMatch=%.4f, highSim=%.2f%%, exact=%.2f%%}",
                    drain4jClusterCount, drain3ClusterCount,
                    clusterCountDifferenceRatio * 100, overallSimilarity,
                    setJaccardSimilarity, avgMatchSimilarity,
                    highSimilarityRatio * 100, exactMatchRatio * 100
            );
        }
    }

    /**
     * 包含叢集分配一致性的驗證結果。
     *
     * @param baseResult 基本驗證結果
     * @param assignmentConsistency 叢集分配一致性
     */
    public record ValidationResultWithAssignment(
            ValidationResult baseResult,
            double assignmentConsistency
    ) {
        /**
         * 取得 Drain4J 叢集數量。
         *
         * @return 叢集數量
         */
        public int drain4jClusterCount() {
            return baseResult.drain4jClusterCount();
        }

        /**
         * 取得 Drain3 叢集數量。
         *
         * @return 叢集數量
         */
        public int drain3ClusterCount() {
            return baseResult.drain3ClusterCount();
        }

        /**
         * 取得叢集數量差異比率。
         *
         * @return 差異比率
         */
        public double clusterCountDifferenceRatio() {
            return baseResult.clusterCountDifferenceRatio();
        }

        /**
         * 取得整體相似度。
         *
         * @return 整體相似度
         */
        public double overallSimilarity() {
            return baseResult.overallSimilarity();
        }

        /**
         * 檢查是否在預設容許範圍內（包含分配一致性）。
         *
         * @param minAssignmentConsistency 最小分配一致性要求
         * @return 若通過所有檢查則返回 true
         */
        public boolean isWithinTolerance(double minAssignmentConsistency) {
            return baseResult.isWithinDefaultTolerance()
                    && assignmentConsistency >= minAssignmentConsistency;
        }

        @Override
        public String toString() {
            return String.format(
                    "ValidationResultWithAssignment{%s, assignmentConsistency=%.4f}",
                    baseResult, assignmentConsistency
            );
        }
    }
}
