package com.cht.drain4j.core;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.Cluster;
import com.cht.drain4j.model.ParseResult;
import com.cht.drain4j.model.TreeNode;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Drain 演算法核心引擎實作。
 * <p>
 * 此類別實作 {@link DrainParser} 介面，提供完整的 Drain 日誌解析功能。
 * Drain 是一種高效的線上日誌解析演算法，使用固定深度的前綴樹結構
 * 來組織和匹配日誌模板。
 * </p>
 * <p>
 * 解析流程：
 * <ol>
 *   <li>遮罩處理 (Masking)：將 IP、數字等敏感/可變資料替換為萬用字元</li>
 *   <li>分詞 (Tokenization)：將日誌依空白分割為 token 列表</li>
 *   <li>樹搜尋 (Tree Search)：沿著前綴樹搜尋至葉節點</li>
 *   <li>叢集匹配 (Cluster Matching)：在葉節點的叢集列表中找出最佳匹配</li>
 *   <li>更新/建立叢集：更新現有叢集模板或建立新叢集</li>
 * </ol>
 * </p>
 * <p>
 * 此類別是執行緒安全的，所有公開方法都使用同步機制保護共享狀態。
 * </p>
 *
 * @see DrainParser
 * @see DrainConfig
 * @see Cluster
 * @see TreeNode
 */
public class DrainEngine implements DrainParser {

    /**
     * Drain 演算法設定。
     */
    private final DrainConfig config;

    /**
     * 日誌遮罩器，用於預處理日誌。
     */
    private final Masker masker;

    /**
     * 分詞器實例。
     */
    private final Tokenizer tokenizer;

    /**
     * 前綴樹的根節點。
     * key 為 token 長度，value 為對應的 TreeNode。
     */
    private final Map<Integer, TreeNode> rootNodes;

    /**
     * 叢集 ID 計數器。
     */
    private final AtomicLong clusterIdCounter;

    /**
     * 目前的叢集總數。
     */
    private int clusterCount;

    /**
     * 用於同步的鎖物件。
     */
    private final Object lock = new Object();

    /**
     * 建立 DrainEngine 實例。
     *
     * @param config Drain 演算法設定
     * @param masker 日誌遮罩器
     * @throws IllegalArgumentException 若 config 或 masker 為 null
     */
    public DrainEngine(DrainConfig config, Masker masker) {
        if (config == null) {
            throw new IllegalArgumentException("config cannot be null");
        }
        if (masker == null) {
            throw new IllegalArgumentException("masker cannot be null");
        }
        this.config = config;
        this.masker = masker;
        this.tokenizer = Tokenizer.getInstance();
        this.rootNodes = new HashMap<>();
        this.clusterIdCounter = new AtomicLong(0);
        this.clusterCount = 0;
    }

    /**
     * {@inheritDoc}
     * <p>
     * 解析流程：
     * <ol>
     *   <li>對原始日誌進行遮罩處理</li>
     *   <li>將遮罩後的日誌分詞</li>
     *   <li>在前綴樹中搜尋匹配的葉節點</li>
     *   <li>在葉節點中找出最佳匹配叢集</li>
     *   <li>若找到匹配叢集，更新模板並返回結果</li>
     *   <li>若無匹配，建立新叢集並返回結果</li>
     * </ol>
     * </p>
     */
    @Override
    public ParseResult parse(String rawLine) {
        if (rawLine == null) {
            throw new IllegalArgumentException("rawLine cannot be null");
        }

        // 步驟 1：遮罩處理
        String maskedLine = masker.mask(rawLine);
        String maskVersion = masker.getVersion();

        // 步驟 2：分詞
        List<String> tokens = tokenizer.tokenize(maskedLine);

        // 處理空 tokens 的情況
        if (tokens.isEmpty()) {
            synchronized (lock) {
                long clusterId = clusterIdCounter.incrementAndGet();
                clusterCount++;
                return ParseResult.newCluster(clusterId, "", maskedLine, maskVersion);
            }
        }

        synchronized (lock) {
            // 步驟 3：樹搜尋
            TreeNode leafNode = treeSearch(tokens);

            // 步驟 4：叢集匹配
            Cluster matchedCluster = findBestCluster(leafNode, tokens);

            if (matchedCluster != null) {
                // 步驟 5a：找到匹配叢集，更新模板
                double similarity = calculateSimilarity(matchedCluster.getTemplateTokens(), tokens);
                List<String> parameters = extractParameters(matchedCluster.getTemplateTokens(), tokens);
                matchedCluster.updateTemplate(tokens);

                return ParseResult.matchedWithParameters(
                        matchedCluster.getId(),
                        matchedCluster.getTemplateString(),
                        maskedLine,
                        parameters,
                        similarity,
                        maskVersion
                );
            } else {
                // 步驟 5b：無匹配，建立新叢集
                return createNewCluster(leafNode, tokens, maskedLine, maskVersion);
            }
        }
    }

    /**
     * 沿前綴樹搜尋至葉節點。
     * <p>
     * 搜尋路徑：
     * <ol>
     *   <li>首先根據 token 長度找到對應的根節點</li>
     *   <li>沿著 token 序列向下搜尋，深度受 maxDepth 限制</li>
     *   <li>若找不到精確匹配的子節點，嘗試使用萬用字元節點</li>
     *   <li>若仍找不到，則建立新節點</li>
     * </ol>
     * </p>
     *
     * @param tokens 日誌 tokens 列表
     * @return 葉節點
     */
    TreeNode treeSearch(List<String> tokens) {
        int tokenCount = tokens.size();

        // 根據 token 長度取得或建立根節點
        TreeNode lengthNode = rootNodes.computeIfAbsent(tokenCount, k -> new TreeNode());

        // 沿著 token 序列向下搜尋
        TreeNode currentNode = lengthNode;
        int depth = Math.min(config.maxDepth() - 1, tokenCount);

        for (int i = 0; i < depth; i++) {
            String token = tokens.get(i);
            String key = getSearchKey(token);

            // 取得或建立子節點
            currentNode = currentNode.getOrCreateChild(key, config.maxChildren());
        }

        return currentNode;
    }

    /**
     * 決定搜尋 key。
     * <p>
     * 若 parameterizeDirect 為 true 且 token 包含數字，
     * 則使用萬用字元作為 key。
     * </p>
     *
     * @param token 原始 token
     * @return 搜尋 key
     */
    private String getSearchKey(String token) {
        if (config.parameterizeDirect() && containsDigit(token)) {
            return TreeNode.WILDCARD_KEY;
        }
        return token;
    }

    /**
     * 檢查字串是否包含數字。
     *
     * @param str 要檢查的字串
     * @return 若包含數字則回傳 true
     */
    private boolean containsDigit(String str) {
        for (int i = 0; i < str.length(); i++) {
            if (Character.isDigit(str.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /**
     * 在葉節點的叢集列表中找出最佳匹配叢集。
     * <p>
     * 遍歷所有叢集，計算相似度，找出相似度最高且超過閾值的叢集。
     * </p>
     *
     * @param leafNode 葉節點
     * @param tokens   日誌 tokens
     * @return 最佳匹配叢集，若無符合條件的叢集則回傳 null
     */
    Cluster findBestCluster(TreeNode leafNode, List<String> tokens) {
        List<Cluster> clusters = leafNode.getClusters();

        if (clusters.isEmpty()) {
            return null;
        }

        Cluster bestCluster = null;
        double bestSimilarity = 0.0;

        for (Cluster cluster : clusters) {
            List<String> templateTokens = cluster.getTemplateTokens();

            // 長度不同則跳過
            if (templateTokens.size() != tokens.size()) {
                continue;
            }

            double similarity = calculateSimilarity(templateTokens, tokens);

            if (similarity >= config.similarityThreshold() && similarity > bestSimilarity) {
                bestSimilarity = similarity;
                bestCluster = cluster;
            }
        }

        return bestCluster;
    }

    /**
     * 計算 tokens 之間的相似度。
     * <p>
     * 相似度計算方式：匹配的 token 數量 / 總 token 數量。
     * 萬用字元視為匹配。
     * </p>
     *
     * @param templateTokens 模板 tokens
     * @param logTokens      日誌 tokens
     * @return 相似度，範圍 0.0 ~ 1.0
     */
    double calculateSimilarity(List<String> templateTokens, List<String> logTokens) {
        if (templateTokens.isEmpty() || logTokens.isEmpty()) {
            return 0.0;
        }

        if (templateTokens.size() != logTokens.size()) {
            return 0.0;
        }

        int matchCount = 0;
        int totalCount = templateTokens.size();

        for (int i = 0; i < totalCount; i++) {
            String templateToken = templateTokens.get(i);
            String logToken = logTokens.get(i);

            // 萬用字元視為匹配
            if (Cluster.WILDCARD.equals(templateToken)) {
                matchCount++;
            } else if (templateToken.equals(logToken)) {
                matchCount++;
            }
        }

        return (double) matchCount / totalCount;
    }

    /**
     * 從模板和日誌 tokens 中萃取參數。
     * <p>
     * 參數為模板中萬用字元位置對應的日誌 token 值。
     * </p>
     *
     * @param templateTokens 模板 tokens
     * @param logTokens      日誌 tokens
     * @return 參數列表
     */
    private List<String> extractParameters(List<String> templateTokens, List<String> logTokens) {
        List<String> parameters = new ArrayList<>();

        int minLength = Math.min(templateTokens.size(), logTokens.size());
        for (int i = 0; i < minLength; i++) {
            String templateToken = templateTokens.get(i);
            String logToken = logTokens.get(i);

            if (Cluster.WILDCARD.equals(templateToken)) {
                parameters.add(logToken);
            } else if (!templateToken.equals(logToken)) {
                // 若不匹配（即將被替換為萬用字元的位置），也加入參數
                parameters.add(logToken);
            }
        }

        return parameters;
    }

    /**
     * 建立新叢集並加入到葉節點。
     *
     * @param leafNode    葉節點
     * @param tokens      日誌 tokens
     * @param maskedLine  遮罩後的日誌
     * @param maskVersion mask 設定版本
     * @return 新叢集的解析結果
     */
    private ParseResult createNewCluster(TreeNode leafNode, List<String> tokens,
                                         String maskedLine, String maskVersion) {
        // 檢查是否已達到最大叢集數
        if (config.maxClusters() > 0 && clusterCount >= config.maxClusters()) {
            // 已達到最大叢集數，嘗試找一個最接近的叢集
            Cluster closestCluster = findClosestCluster(leafNode, tokens);
            if (closestCluster != null) {
                double similarity = calculateSimilarity(closestCluster.getTemplateTokens(), tokens);
                List<String> parameters = extractParameters(closestCluster.getTemplateTokens(), tokens);
                closestCluster.updateTemplate(tokens);

                return ParseResult.matchedWithParameters(
                        closestCluster.getId(),
                        closestCluster.getTemplateString(),
                        maskedLine,
                        parameters,
                        similarity,
                        maskVersion
                );
            }
        }

        // 建立新叢集
        long clusterId = clusterIdCounter.incrementAndGet();
        Cluster newCluster = new Cluster(clusterId, tokens);
        leafNode.addCluster(newCluster);
        clusterCount++;

        return ParseResult.newCluster(
                clusterId,
                newCluster.getTemplateString(),
                maskedLine,
                maskVersion
        );
    }

    /**
     * 在葉節點中找出最接近的叢集（不受相似度閾值限制）。
     *
     * @param leafNode 葉節點
     * @param tokens   日誌 tokens
     * @return 最接近的叢集，若無叢集則回傳 null
     */
    private Cluster findClosestCluster(TreeNode leafNode, List<String> tokens) {
        List<Cluster> clusters = leafNode.getClusters();

        if (clusters.isEmpty()) {
            return null;
        }

        Cluster closestCluster = null;
        double bestSimilarity = -1.0;

        for (Cluster cluster : clusters) {
            List<String> templateTokens = cluster.getTemplateTokens();

            if (templateTokens.size() != tokens.size()) {
                continue;
            }

            double similarity = calculateSimilarity(templateTokens, tokens);

            if (similarity > bestSimilarity) {
                bestSimilarity = similarity;
                closestCluster = cluster;
            }
        }

        return closestCluster;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int getClusterCount() {
        synchronized (lock) {
            return clusterCount;
        }
    }

    /**
     * {@inheritDoc}
     * <p>
     * 重置操作包括：
     * <ul>
     *   <li>清空所有根節點</li>
     *   <li>重置叢集計數為 0</li>
     *   <li>重置叢集 ID 計數器為 0</li>
     * </ul>
     * </p>
     */
    @Override
    public void reset() {
        synchronized (lock) {
            rootNodes.clear();
            clusterCount = 0;
            clusterIdCounter.set(0);
        }
    }

    /**
     * 取得設定。
     *
     * @return Drain 演算法設定
     */
    public DrainConfig getConfig() {
        return config;
    }

    /**
     * 取得遮罩器。
     *
     * @return 日誌遮罩器
     */
    public Masker getMasker() {
        return masker;
    }
}
