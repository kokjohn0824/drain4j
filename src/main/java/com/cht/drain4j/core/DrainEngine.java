package com.cht.drain4j.core;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.extract.ExtractedParameter;
import com.cht.drain4j.extract.MaskCapture;
import com.cht.drain4j.extract.MaskResult;
import com.cht.drain4j.extract.ParameterExtractor;
import com.cht.drain4j.internal.InputGuard;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.Cluster;
import com.cht.drain4j.model.ParseResult;
import com.cht.drain4j.model.TreeNode;
import com.cht.drain4j.persist.ClusterState;
import com.cht.drain4j.persist.DrainState;
import com.cht.drain4j.persist.TreeNodeState;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Drain 演算法核心引擎實作。
 * <p>
 * 此類別實作 {@link DrainParser} 介面，提供完整的 Drain 日誌解析功能。
 * Drain 是一種高效的線上日誌解析演算法，使用固定深度的前綴樹結構
 * 來組織和匹配日誌模板。
 * </p>
 *
 * <h2>解析流程</h2>
 * <ol>
 *   <li>遮罩處理 (Masking)：將 IP、數字等敏感/可變資料替換為萬用字元</li>
 *   <li>分詞 (Tokenization)：將日誌依空白分割為 token 列表</li>
 *   <li>樹搜尋 (Tree Search)：沿著前綴樹搜尋至葉節點</li>
 *   <li>叢集匹配 (Cluster Matching)：在葉節點的叢集列表中找出最佳匹配</li>
 *   <li>更新/建立叢集：更新現有叢集模板或建立新叢集</li>
 * </ol>
 *
 * <p>
 * 此類別是執行緒安全的，所有公開方法都使用同步機制保護共享狀態。
 * </p>
 *
 * @see DrainParser
 * @see DrainConfig
 * @see Cluster
 * @see TreeNode
 * @see ClusterManager
 */
public class DrainEngine implements DrainParser {

    /**
     * 預編譯的版本分隔符號 Pattern，用於解析版本字串。
     * 避免在 parseMaskVersion 方法中重複編譯。
     */
    private static final Pattern VERSION_SEPARATOR_PATTERN = Pattern.compile("\\.");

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
     * 叢集管理器，負責叢集的生命週期管理和 LRU 驅逐。
     */
    private ClusterManager clusterManager;

    /**
     * 指標收集器。
     */
    private final DrainMetrics metrics;

    /**
     * 參數萃取器，用於從模板和日誌中萃取參數。
     */
    private final ParameterExtractor parameterExtractor;

    /**
     * 輸入防護器，用於驗證和清理輸入。
     */
    private final InputGuard inputGuard;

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
        this(config, masker, DrainMetrics.noop());
    }

    /**
     * 建立 DrainEngine 實例。
     *
     * @param config  Drain 演算法設定
     * @param masker  日誌遮罩器
     * @param metrics 指標收集器
     * @throws IllegalArgumentException 若 config、masker 或 metrics 為 null
     */
    public DrainEngine(DrainConfig config, Masker masker, DrainMetrics metrics) {
        if (config == null) {
            throw new IllegalArgumentException("config cannot be null");
        }
        if (masker == null) {
            throw new IllegalArgumentException("masker cannot be null");
        }
        if (metrics == null) {
            throw new IllegalArgumentException("metrics cannot be null");
        }
        this.config = config;
        this.masker = masker;
        this.metrics = metrics;
        this.tokenizer = Tokenizer.getInstance();
        this.rootNodes = new HashMap<>();
        this.clusterManager = new ClusterManager(config.maxClusters(), metrics);
        this.parameterExtractor = new ParameterExtractor();
        this.inputGuard = new InputGuard();
    }

    /**
     * {@inheritDoc}
     *
     * <p>解析流程：</p>
     * <ol>
     *   <li>對原始日誌進行遮罩處理</li>
     *   <li>將遮罩後的日誌分詞</li>
     *   <li>在前綴樹中搜尋匹配的葉節點</li>
     *   <li>在葉節點中找出最佳匹配叢集</li>
     *   <li>若找到匹配叢集，更新模板並返回結果</li>
     *   <li>若無匹配，建立新叢集並返回結果</li>
     * </ol>
     */
    @Override
    public ParseResult parse(String rawLine) {
        if (rawLine == null) {
            throw new IllegalArgumentException("rawLine cannot be null");
        }

        long parseStartTime = System.nanoTime();
        boolean isNewCluster = false;

        try {
            // 步驟 0：輸入驗證與清理（截斷過長的行、移除 null bytes）
            String sanitizedLine = inputGuard.sanitize(rawLine);

            // 步驟 1：遮罩處理並捕獲原始值（記錄遮罩指標）
            long maskStartTime = System.nanoTime();
            MaskResult maskResult = masker.maskWithCapture(sanitizedLine);
            String maskedLine = maskResult.maskedLine();
            List<MaskCapture> captures = maskResult.captures();
            String maskVersion = masker.getVersion();
            metrics.recordMask(System.nanoTime() - maskStartTime);

            // 步驟 2：分詞
            List<String> tokens = tokenizer.tokenize(maskedLine);

            // 處理空 tokens 的情況
            if (tokens.isEmpty()) {
                synchronized (lock) {
                    Cluster emptyCluster = clusterManager.createCluster(tokens);
                    isNewCluster = true;
                    // 對於空 tokens，萃取參數
                    List<ExtractedParameter> extractedParams = parameterExtractor.extract(
                            tokens, tokens, captures);
                    return ParseResult.newCluster(emptyCluster.getId(), "", maskedLine,
                            extractedParams, maskVersion);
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
                    
                    // 使用 ParameterExtractor 萃取完整參數資訊
                    List<ExtractedParameter> extractedParams = parameterExtractor.extract(
                            matchedCluster.getTemplateTokens(), tokens, captures);
                    
                    matchedCluster.updateTemplate(tokens);

                    // 更新 LRU 順序
                    clusterManager.access(matchedCluster.getId());

                    isNewCluster = false;
                    return ParseResult.matchedWithParameters(
                            matchedCluster.getId(),
                            matchedCluster.getTemplateString(),
                            maskedLine,
                            parameters,
                            extractedParams,
                            similarity,
                            maskVersion
                    );
                } else {
                    // 步驟 5b：無匹配，建立新叢集
                    ParseResult result = createNewCluster(leafNode, tokens, maskedLine, captures, maskVersion);
                    isNewCluster = result.isNewCluster();
                    return result;
                }
            }
        } finally {
            // 記錄解析指標
            metrics.recordParse(System.nanoTime() - parseStartTime, isNewCluster);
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
     * <p>
     * 當叢集數量達到 maxClusters 限制時，ClusterManager 會自動使用 LRU 策略
     * 驅逐最久未使用的叢集。此方法會嘗試在同一葉節點找到最接近的叢集進行匹配，
     * 若找不到則建立新叢集。
     * </p>
     *
     * @param leafNode    葉節點
     * @param tokens      日誌 tokens
     * @param maskedLine  遮罩後的日誌
     * @param captures    遮罩捕獲列表
     * @param maskVersion mask 設定版本
     * @return 新叢集的解析結果
     */
    private ParseResult createNewCluster(TreeNode leafNode, List<String> tokens,
                                         String maskedLine, List<MaskCapture> captures,
                                         String maskVersion) {
        // 檢查是否已達到最大叢集數
        if (config.maxClusters() > 0 && clusterManager.size() >= config.maxClusters()) {
            // 已達到最大叢集數，嘗試找一個最接近的叢集
            Cluster closestCluster = findClosestCluster(leafNode, tokens);
            if (closestCluster != null) {
                double similarity = calculateSimilarity(closestCluster.getTemplateTokens(), tokens);
                List<String> parameters = extractParameters(closestCluster.getTemplateTokens(), tokens);
                
                // 使用 ParameterExtractor 萃取完整參數資訊
                List<ExtractedParameter> extractedParams = parameterExtractor.extract(
                        closestCluster.getTemplateTokens(), tokens, captures);
                
                closestCluster.updateTemplate(tokens);

                // 更新 LRU 順序
                clusterManager.access(closestCluster.getId());

                return ParseResult.matchedWithParameters(
                        closestCluster.getId(),
                        closestCluster.getTemplateString(),
                        maskedLine,
                        parameters,
                        extractedParams,
                        similarity,
                        maskVersion
                );
            }
        }

        // 建立新叢集（ClusterManager 會自動處理 LRU 驅逐）
        Cluster newCluster = clusterManager.createCluster(tokens);
        leafNode.addCluster(newCluster);

        // 對於新叢集，也需要萃取參數（主要是遮罩產生的 placeholder）
        List<ExtractedParameter> extractedParams = parameterExtractor.extract(
                tokens, tokens, captures);

        return ParseResult.newCluster(
                newCluster.getId(),
                newCluster.getTemplateString(),
                maskedLine,
                extractedParams,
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
        return clusterManager.size();
    }

    /**
     * {@inheritDoc}
     *
     * <p>重置操作包括：</p>
     * <ul>
     *   <li>清空所有根節點</li>
     *   <li>重新建立 ClusterManager（ID 計數器歸零）</li>
     * </ul>
     */
    @Override
    public void reset() {
        synchronized (lock) {
            rootNodes.clear();
            clusterManager = new ClusterManager(config.maxClusters(), metrics);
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

    /**
     * 取得叢集管理器。
     *
     * @return 叢集管理器
     */
    public ClusterManager getClusterManager() {
        return clusterManager;
    }

    /**
     * 建立當前引擎狀態的快照。
     *
     * <p>此方法會捕捉引擎的完整狀態，包含：</p>
     * <ul>
     *   <li>版本資訊和設定雜湊</li>
     *   <li>所有叢集的狀態</li>
     *   <li>前綴樹結構</li>
     *   <li>叢集 ID 計數器</li>
     * </ul>
     * <p>快照可用於持久化儲存或狀態還原。</p>
     *
     * @return 包含完整引擎狀態的 DrainState 物件
     */
    public DrainState snapshot() {
        synchronized (lock) {
            // 取得所有叢集狀態
            List<ClusterState> clusterStates = clusterManager.getAllClusters().stream()
                    .map(cluster -> new ClusterState(
                            cluster.getId(),
                            cluster.getTemplateTokens(),
                            cluster.getSize(),
                            cluster.getLastSeenEpochMillis()
                    ))
                    .collect(Collectors.toList());

            // 建立樹結構狀態
            Map<Integer, TreeNodeState> treeStates = new HashMap<>();
            for (Map.Entry<Integer, TreeNode> entry : rootNodes.entrySet()) {
                treeStates.put(entry.getKey(), convertTreeNodeToState(entry.getValue()));
            }

            // 取得下一個可用的叢集 ID
            long nextClusterId = clusterManager.getStats().totalCreated() + 1;

            // 取得 mask 版本
            int maskVersion = parseMaskVersion(masker.getVersion());

            return new DrainState(
                    DrainState.CURRENT_VERSION,
                    computeConfigHash(),
                    maskVersion,
                    nextClusterId,
                    clusterStates,
                    treeStates,
                    System.currentTimeMillis()
            );
        }
    }

    /**
     * 從 DrainState 還原引擎狀態。
     *
     * <p>此方法會驗證狀態的相容性（版本和設定雜湊），並完整還原：</p>
     * <ul>
     *   <li>所有叢集</li>
     *   <li>前綴樹結構</li>
     *   <li>叢集 ID 計數器</li>
     * </ul>
     * <p>還原後的引擎行為應與原引擎一致。</p>
     *
     * @param state 要還原的狀態快照
     * @throws IllegalArgumentException 若 state 為 null
     * @throws IllegalStateException    若版本不相容或 configHash 不匹配
     */
    public void restore(DrainState state) {
        if (state == null) {
            throw new IllegalArgumentException("state cannot be null");
        }

        // 驗證版本相容性
        if (!state.isCompatible()) {
            throw new IllegalStateException(
                    "Incompatible state version: expected " + DrainState.CURRENT_VERSION +
                            ", but got " + state.version()
            );
        }

        // 驗證 configHash 相容性
        String currentConfigHash = computeConfigHash();
        if (!currentConfigHash.equals(state.configHash())) {
            throw new IllegalStateException(
                    "Config hash mismatch: expected " + currentConfigHash +
                            ", but got " + state.configHash() +
                            ". The engine configuration must match the saved state."
            );
        }

        synchronized (lock) {
            // 清除現有狀態
            rootNodes.clear();
            clusterManager = new ClusterManager(config.maxClusters(), metrics);

            // 建立叢集 ID 到叢集的映射，以便重建樹結構時引用
            Map<Long, Cluster> clusterMap = new HashMap<>();

            // 還原所有叢集
            List<Cluster> clustersToImport = new ArrayList<>();
            for (ClusterState clusterState : state.clusters()) {
                Cluster cluster = new Cluster(
                        clusterState.id(),
                        clusterState.templateTokens(),
                        clusterState.size(),
                        clusterState.lastSeenEpochMillis()
                );
                clustersToImport.add(cluster);
                clusterMap.put(cluster.getId(), cluster);
            }
            clusterManager.importClusters(clustersToImport);

            // 還原樹結構
            for (Map.Entry<Integer, TreeNodeState> entry : state.trees().entrySet()) {
                TreeNode treeNode = convertStateToTreeNode(entry.getValue(), clusterMap);
                rootNodes.put(entry.getKey(), treeNode);
            }
        }
    }

    /**
     * 計算設定的雜湊值。
     * <p>
     * 此方法使用 SHA-256 對 DrainConfig 的所有設定參數計算雜湊值，
     * 用於驗證還原狀態時設定的一致性。
     * </p>
     *
     * @return 設定的 SHA-256 雜湊值（16 進位字串）
     */
    public String computeConfigHash() {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String configString = String.format(
                    "maxDepth=%d;maxChildren=%d;similarityThreshold=%.6f;maxClusters=%d;parameterizeDirect=%b",
                    config.maxDepth(),
                    config.maxChildren(),
                    config.similarityThreshold(),
                    config.maxClusters(),
                    config.parameterizeDirect()
            );
            byte[] hash = digest.digest(configString.getBytes(StandardCharsets.UTF_8));
            return bytesToHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 應該總是可用的
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }

    /**
     * 將 TreeNode 轉換為 TreeNodeState。
     *
     * @param node 要轉換的 TreeNode
     * @return 對應的 TreeNodeState
     */
    private TreeNodeState convertTreeNodeToState(TreeNode node) {
        // 遞迴轉換子節點
        Map<String, TreeNodeState> childrenStates = new HashMap<>();
        for (Map.Entry<String, TreeNode> entry : node.getChildren().entrySet()) {
            childrenStates.put(entry.getKey(), convertTreeNodeToState(entry.getValue()));
        }

        // 取得叢集 ID 列表
        List<Long> clusterIds = node.getClusters().stream()
                .map(Cluster::getId)
                .collect(Collectors.toList());

        return new TreeNodeState(childrenStates, clusterIds);
    }

    /**
     * 將 TreeNodeState 轉換為 TreeNode。
     *
     * @param state      要轉換的 TreeNodeState
     * @param clusterMap 叢集 ID 到叢集的映射
     * @return 對應的 TreeNode
     */
    private TreeNode convertStateToTreeNode(TreeNodeState state, Map<Long, Cluster> clusterMap) {
        TreeNode node = new TreeNode();

        // 遞迴還原子節點
        for (Map.Entry<String, TreeNodeState> entry : state.children().entrySet()) {
            TreeNode childNode = convertStateToTreeNode(entry.getValue(), clusterMap);
            // 使用反射或直接存取來設定子節點
            node.getOrCreateChild(entry.getKey(), Integer.MAX_VALUE);
        }

        // 因為 getOrCreateChild 會建立新的空節點，我們需要用不同的方式處理
        // 重新建立節點結構
        TreeNode resultNode = new TreeNode();

        // 遞迴還原子節點 - 使用遞迴方式建立完整子樹
        for (Map.Entry<String, TreeNodeState> entry : state.children().entrySet()) {
            TreeNode childNode = convertStateToTreeNode(entry.getValue(), clusterMap);
            // 需要將子節點正確地加入到結果節點
            addChildToNode(resultNode, entry.getKey(), childNode);
        }

        // 還原叢集引用
        for (Long clusterId : state.clusterIds()) {
            Cluster cluster = clusterMap.get(clusterId);
            if (cluster != null) {
                resultNode.addCluster(cluster);
            }
        }

        return resultNode;
    }

    /**
     * 將子節點加入到父節點（透過建立並替換）。
     * <p>
     * 由於 TreeNode 沒有直接設定子節點的方法，此方法使用 getOrCreateChild
     * 並透過遞迴方式建立正確的樹結構。
     * </p>
     *
     * @param parent    父節點
     * @param key       子節點的 key
     * @param childNode 要加入的子節點
     */
    private void addChildToNode(TreeNode parent, String key, TreeNode childNode) {
        // 首先建立佔位子節點
        TreeNode placeholder = parent.getOrCreateChild(key, Integer.MAX_VALUE);

        // 由於 TreeNode 不支援直接設定子節點，我們需要遞迴地將子節點的內容複製過來
        // 複製叢集
        for (Cluster cluster : childNode.getClusters()) {
            placeholder.addCluster(cluster);
        }

        // 遞迴複製子節點的子節點
        for (Map.Entry<String, TreeNode> entry : childNode.getChildren().entrySet()) {
            addChildToNode(placeholder, entry.getKey(), entry.getValue());
        }
    }

    /**
     * 將位元組陣列轉換為 16 進位字串。
     *
     * @param bytes 位元組陣列
     * @return 16 進位字串
     */
    private static String bytesToHex(byte[] bytes) {
        StringBuilder hexString = new StringBuilder();
        for (byte b : bytes) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) {
                hexString.append('0');
            }
            hexString.append(hex);
        }
        return hexString.toString();
    }

    /**
     * 解析 mask 版本字串為整數。
     * <p>
     * 嘗試從版本字串中萃取主版本號。若無法解析，則回傳 0。
     * 使用預編譯的 {@link #VERSION_SEPARATOR_PATTERN} 來分割字串，
     * 避免每次呼叫都重新編譯正規表達式。
     * </p>
     *
     * @param versionString 版本字串
     * @return 版本號整數
     */
    private int parseMaskVersion(String versionString) {
        if (versionString == null || versionString.isEmpty()) {
            return 0;
        }
        try {
            // 嘗試解析第一個數字部分，使用預編譯的 Pattern
            String[] parts = VERSION_SEPARATOR_PATTERN.split(versionString);
            return Integer.parseInt(parts[0]);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
