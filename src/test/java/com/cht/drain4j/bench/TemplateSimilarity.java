package com.cht.drain4j.bench;

import java.util.*;

/**
 * 模板相似度計算工具類別。
 * <p>
 * 提供多種演算法來計算 Drain4J 與 Drain3 模板輸出的相似度，
 * 支援 Jaccard 相似度（基於 token）與 Levenshtein 編輯距離兩種方式。
 * </p>
 * 
 * <h2>主要功能</h2>
 * <ul>
 *   <li>Jaccard 相似度：計算兩個 token 集合的交集與聯集比值</li>
 *   <li>Levenshtein 編輯距離：計算將一個字串轉換為另一個字串所需的最少編輯操作數</li>
 *   <li>模板集合相似度：比較兩組模板的整體相似程度</li>
 *   <li>萬用字元處理：正確處理模板中的萬用字元（如 &lt;*&gt;）</li>
 * </ul>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // Jaccard 相似度計算
 * double similarity = TemplateSimilarity.jaccardSimilarity(
 *     "User <*> logged in from <*>",
 *     "User <*> logged in from <*>"
 * );
 * 
 * // Levenshtein 編輯距離
 * int distance = TemplateSimilarity.levenshteinDistance("hello", "hallo");
 * 
 * // 模板集合相似度
 * Set<String> templates1 = Set.of("User <*> login", "Error in <*>");
 * Set<String> templates2 = Set.of("User <*> login", "Error at <*>");
 * double collectionSimilarity = TemplateSimilarity.templateCollectionSimilarity(templates1, templates2);
 * }</pre>
 *
 * @see com.cht.drain4j.model.Cluster
 */
public final class TemplateSimilarity {

    /**
     * 預設的萬用字元，與 Drain4J 的 Cluster.WILDCARD 一致。
     */
    public static final String WILDCARD = "<*>";

    /**
     * Drain3 使用的萬用字元。
     */
    public static final String DRAIN3_WILDCARD = "<*>";

    /**
     * 萬用字元列表，用於識別不同實作中的萬用字元。
     */
    private static final Set<String> WILDCARDS = Set.of("<*>", "*", "<NUM>", "<IP>", "<HEX>");

    /**
     * 私有建構子，防止實例化工具類別。
     */
    private TemplateSimilarity() {
        throw new UnsupportedOperationException("Utility class cannot be instantiated");
    }

    // ========== Jaccard 相似度 ==========

    /**
     * 計算兩個模板的 Jaccard 相似度（基於 token）。
     * <p>
     * Jaccard 相似度定義為兩個集合的交集大小除以聯集大小：
     * {@code J(A, B) = |A ∩ B| / |A ∪ B|}
     * </p>
     * <p>
     * 此方法會將模板以空白分割為 tokens，然後計算 token 集合的 Jaccard 相似度。
     * 萬用字元會被特殊處理：兩個萬用字元被視為相等。
     * </p>
     *
     * @param template1 第一個模板字串
     * @param template2 第二個模板字串
     * @return Jaccard 相似度，範圍 [0.0, 1.0]，1.0 表示完全相同
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static double jaccardSimilarity(String template1, String template2) {
        validateNotNull(template1, "template1");
        validateNotNull(template2, "template2");

        if (template1.isEmpty() && template2.isEmpty()) {
            return 1.0;
        }
        if (template1.isEmpty() || template2.isEmpty()) {
            return 0.0;
        }

        List<String> tokens1 = tokenize(template1);
        List<String> tokens2 = tokenize(template2);

        return jaccardSimilarity(tokens1, tokens2);
    }

    /**
     * 計算兩個 token 列表的 Jaccard 相似度。
     * <p>
     * 使用多重集（multiset）語意，考慮 token 出現的頻率。
     * </p>
     *
     * @param tokens1 第一個 token 列表
     * @param tokens2 第二個 token 列表
     * @return Jaccard 相似度，範圍 [0.0, 1.0]
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static double jaccardSimilarity(List<String> tokens1, List<String> tokens2) {
        validateNotNull(tokens1, "tokens1");
        validateNotNull(tokens2, "tokens2");

        if (tokens1.isEmpty() && tokens2.isEmpty()) {
            return 1.0;
        }
        if (tokens1.isEmpty() || tokens2.isEmpty()) {
            return 0.0;
        }

        // 正規化 tokens（處理萬用字元）
        List<String> normalized1 = normalizeTokens(tokens1);
        List<String> normalized2 = normalizeTokens(tokens2);

        // 計算多重集的交集和聯集大小
        Map<String, Integer> freq1 = frequencyMap(normalized1);
        Map<String, Integer> freq2 = frequencyMap(normalized2);

        int intersectionSize = 0;
        int unionSize = 0;

        Set<String> allTokens = new HashSet<>();
        allTokens.addAll(freq1.keySet());
        allTokens.addAll(freq2.keySet());

        for (String token : allTokens) {
            int count1 = freq1.getOrDefault(token, 0);
            int count2 = freq2.getOrDefault(token, 0);
            intersectionSize += Math.min(count1, count2);
            unionSize += Math.max(count1, count2);
        }

        return unionSize == 0 ? 1.0 : (double) intersectionSize / unionSize;
    }

    /**
     * 計算兩個模板的加權 Jaccard 相似度，考慮 token 位置。
     * <p>
     * 此方法比較同一位置的 tokens，適用於長度相同的模板。
     * 對於長度不同的模板，較短的部分將使用空字串進行比較。
     * </p>
     *
     * @param template1 第一個模板字串
     * @param template2 第二個模板字串
     * @return 加權 Jaccard 相似度，範圍 [0.0, 1.0]
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static double positionalJaccardSimilarity(String template1, String template2) {
        validateNotNull(template1, "template1");
        validateNotNull(template2, "template2");

        if (template1.isEmpty() && template2.isEmpty()) {
            return 1.0;
        }
        if (template1.isEmpty() || template2.isEmpty()) {
            return 0.0;
        }

        List<String> tokens1 = normalizeTokens(tokenize(template1));
        List<String> tokens2 = normalizeTokens(tokenize(template2));

        int maxLen = Math.max(tokens1.size(), tokens2.size());
        int matches = 0;

        for (int i = 0; i < maxLen; i++) {
            String t1 = i < tokens1.size() ? tokens1.get(i) : "";
            String t2 = i < tokens2.size() ? tokens2.get(i) : "";

            if (tokensMatch(t1, t2)) {
                matches++;
            }
        }

        return (double) matches / maxLen;
    }

    // ========== Levenshtein 編輯距離 ==========

    /**
     * 計算兩個字串的 Levenshtein 編輯距離。
     * <p>
     * Levenshtein 距離是將一個字串轉換為另一個字串所需的最少單字元編輯操作數
     * （插入、刪除或替換）。
     * </p>
     *
     * @param s1 第一個字串
     * @param s2 第二個字串
     * @return 編輯距離，非負整數
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static int levenshteinDistance(String s1, String s2) {
        validateNotNull(s1, "s1");
        validateNotNull(s2, "s2");

        int len1 = s1.length();
        int len2 = s2.length();

        // 邊界情況
        if (len1 == 0) return len2;
        if (len2 == 0) return len1;
        if (s1.equals(s2)) return 0;

        // 使用滾動陣列優化空間複雜度 O(min(m,n))
        if (len1 > len2) {
            // 確保 s2 是較短的字串以節省空間
            String temp = s1;
            s1 = s2;
            s2 = temp;
            int tempLen = len1;
            len1 = len2;
            len2 = tempLen;
        }

        int[] prevRow = new int[len1 + 1];
        int[] currRow = new int[len1 + 1];

        // 初始化第一行
        for (int i = 0; i <= len1; i++) {
            prevRow[i] = i;
        }

        // 動態規劃填表
        for (int j = 1; j <= len2; j++) {
            currRow[0] = j;

            for (int i = 1; i <= len1; i++) {
                int cost = s1.charAt(i - 1) == s2.charAt(j - 1) ? 0 : 1;

                currRow[i] = Math.min(
                    Math.min(
                        currRow[i - 1] + 1,      // 插入
                        prevRow[i] + 1           // 刪除
                    ),
                    prevRow[i - 1] + cost        // 替換
                );
            }

            // 交換行
            int[] temp = prevRow;
            prevRow = currRow;
            currRow = temp;
        }

        return prevRow[len1];
    }

    /**
     * 計算兩個模板的 Levenshtein 編輯距離（基於 token）。
     * <p>
     * 此方法將模板分割為 tokens，然後計算 token 序列之間的編輯距離。
     * 萬用字元會被正規化處理。
     * </p>
     *
     * @param template1 第一個模板字串
     * @param template2 第二個模板字串
     * @return 以 token 為單位的編輯距離
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static int tokenLevenshteinDistance(String template1, String template2) {
        validateNotNull(template1, "template1");
        validateNotNull(template2, "template2");

        List<String> tokens1 = normalizeTokens(tokenize(template1));
        List<String> tokens2 = normalizeTokens(tokenize(template2));

        return tokenLevenshteinDistance(tokens1, tokens2);
    }

    /**
     * 計算兩個 token 列表的 Levenshtein 編輯距離。
     *
     * @param tokens1 第一個 token 列表
     * @param tokens2 第二個 token 列表
     * @return 編輯距離
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static int tokenLevenshteinDistance(List<String> tokens1, List<String> tokens2) {
        validateNotNull(tokens1, "tokens1");
        validateNotNull(tokens2, "tokens2");

        int len1 = tokens1.size();
        int len2 = tokens2.size();

        if (len1 == 0) return len2;
        if (len2 == 0) return len1;

        // 使用滾動陣列
        int[] prevRow = new int[len1 + 1];
        int[] currRow = new int[len1 + 1];

        for (int i = 0; i <= len1; i++) {
            prevRow[i] = i;
        }

        for (int j = 1; j <= len2; j++) {
            currRow[0] = j;

            for (int i = 1; i <= len1; i++) {
                int cost = tokensMatch(tokens1.get(i - 1), tokens2.get(j - 1)) ? 0 : 1;

                currRow[i] = Math.min(
                    Math.min(
                        currRow[i - 1] + 1,
                        prevRow[i] + 1
                    ),
                    prevRow[i - 1] + cost
                );
            }

            int[] temp = prevRow;
            prevRow = currRow;
            currRow = temp;
        }

        return prevRow[len1];
    }

    /**
     * 計算正規化的 Levenshtein 相似度。
     * <p>
     * 將編輯距離正規化為 [0.0, 1.0] 範圍的相似度值：
     * {@code similarity = 1 - (distance / max(len1, len2))}
     * </p>
     *
     * @param s1 第一個字串
     * @param s2 第二個字串
     * @return 正規化相似度，範圍 [0.0, 1.0]，1.0 表示完全相同
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static double normalizedLevenshteinSimilarity(String s1, String s2) {
        validateNotNull(s1, "s1");
        validateNotNull(s2, "s2");

        if (s1.isEmpty() && s2.isEmpty()) {
            return 1.0;
        }

        int distance = levenshteinDistance(s1, s2);
        int maxLen = Math.max(s1.length(), s2.length());

        return 1.0 - ((double) distance / maxLen);
    }

    /**
     * 計算正規化的 token Levenshtein 相似度。
     *
     * @param template1 第一個模板字串
     * @param template2 第二個模板字串
     * @return 正規化相似度，範圍 [0.0, 1.0]
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static double normalizedTokenLevenshteinSimilarity(String template1, String template2) {
        validateNotNull(template1, "template1");
        validateNotNull(template2, "template2");

        List<String> tokens1 = normalizeTokens(tokenize(template1));
        List<String> tokens2 = normalizeTokens(tokenize(template2));

        if (tokens1.isEmpty() && tokens2.isEmpty()) {
            return 1.0;
        }

        int distance = tokenLevenshteinDistance(tokens1, tokens2);
        int maxLen = Math.max(tokens1.size(), tokens2.size());

        return 1.0 - ((double) distance / maxLen);
    }

    // ========== 模板集合相似度 ==========

    /**
     * 計算兩個模板集合的整體相似度。
     * <p>
     * 使用最佳匹配策略：對於集合 A 中的每個模板，找出集合 B 中最相似的模板，
     * 然後計算所有最佳匹配的平均相似度。
     * </p>
     *
     * @param templates1 第一個模板集合
     * @param templates2 第二個模板集合
     * @return 整體相似度，範圍 [0.0, 1.0]
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static double templateCollectionSimilarity(Set<String> templates1, Set<String> templates2) {
        validateNotNull(templates1, "templates1");
        validateNotNull(templates2, "templates2");

        if (templates1.isEmpty() && templates2.isEmpty()) {
            return 1.0;
        }
        if (templates1.isEmpty() || templates2.isEmpty()) {
            return 0.0;
        }

        // 雙向計算最佳匹配
        double sum1to2 = computeBestMatchSum(templates1, templates2);
        double sum2to1 = computeBestMatchSum(templates2, templates1);

        // 取平均
        int totalCount = templates1.size() + templates2.size();
        return (sum1to2 + sum2to1) / totalCount;
    }

    /**
     * 計算模板集合的 Jaccard 集合相似度。
     * <p>
     * 基於精確匹配計算兩個模板集合的 Jaccard 係數。
     * 此方法對萬用字元進行正規化處理後再比較。
     * </p>
     *
     * @param templates1 第一個模板集合
     * @param templates2 第二個模板集合
     * @return Jaccard 集合相似度，範圍 [0.0, 1.0]
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static double templateSetJaccardSimilarity(Set<String> templates1, Set<String> templates2) {
        validateNotNull(templates1, "templates1");
        validateNotNull(templates2, "templates2");

        if (templates1.isEmpty() && templates2.isEmpty()) {
            return 1.0;
        }
        if (templates1.isEmpty() || templates2.isEmpty()) {
            return 0.0;
        }

        // 正規化模板
        Set<String> normalized1 = normalizeTemplateSet(templates1);
        Set<String> normalized2 = normalizeTemplateSet(templates2);

        // 計算交集大小
        Set<String> intersection = new HashSet<>(normalized1);
        intersection.retainAll(normalized2);

        // 計算聯集大小
        Set<String> union = new HashSet<>(normalized1);
        union.addAll(normalized2);

        return (double) intersection.size() / union.size();
    }

    /**
     * 找出兩個模板集合之間的最佳匹配對。
     * <p>
     * 使用貪婪演算法為每個模板找出最相似的配對。
     * </p>
     *
     * @param templates1 第一個模板集合
     * @param templates2 第二個模板集合
     * @return 匹配結果列表，每個元素包含兩個匹配的模板及其相似度
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static List<TemplateMatch> findBestMatches(Set<String> templates1, Set<String> templates2) {
        validateNotNull(templates1, "templates1");
        validateNotNull(templates2, "templates2");

        List<TemplateMatch> matches = new ArrayList<>();

        for (String t1 : templates1) {
            String bestMatch = null;
            double bestSimilarity = -1;

            for (String t2 : templates2) {
                double similarity = jaccardSimilarity(t1, t2);
                if (similarity > bestSimilarity) {
                    bestSimilarity = similarity;
                    bestMatch = t2;
                }
            }

            if (bestMatch != null) {
                matches.add(new TemplateMatch(t1, bestMatch, bestSimilarity));
            }
        }

        // 按相似度降序排序
        matches.sort((a, b) -> Double.compare(b.similarity(), a.similarity()));

        return matches;
    }

    /**
     * 計算模板集合比較的統計資訊。
     *
     * @param templates1 第一個模板集合
     * @param templates2 第二個模板集合
     * @return 統計資訊
     * @throws IllegalArgumentException 若任一參數為 null
     */
    public static CollectionComparisonStats compareCollections(
            Set<String> templates1, Set<String> templates2) {
        validateNotNull(templates1, "templates1");
        validateNotNull(templates2, "templates2");

        double overallSimilarity = templateCollectionSimilarity(templates1, templates2);
        double setJaccard = templateSetJaccardSimilarity(templates1, templates2);
        List<TemplateMatch> matches = findBestMatches(templates1, templates2);

        // 計算統計數據
        double sumSimilarity = 0;
        double minSimilarity = 1.0;
        double maxSimilarity = 0.0;
        int perfectMatches = 0;

        for (TemplateMatch match : matches) {
            sumSimilarity += match.similarity();
            minSimilarity = Math.min(minSimilarity, match.similarity());
            maxSimilarity = Math.max(maxSimilarity, match.similarity());
            if (match.similarity() >= 0.9999) {
                perfectMatches++;
            }
        }

        double avgSimilarity = matches.isEmpty() ? 0.0 : sumSimilarity / matches.size();

        return new CollectionComparisonStats(
            templates1.size(),
            templates2.size(),
            overallSimilarity,
            setJaccard,
            avgSimilarity,
            minSimilarity,
            maxSimilarity,
            perfectMatches,
            matches
        );
    }

    // ========== 萬用字元處理 ==========

    /**
     * 檢查給定的 token 是否為萬用字元。
     *
     * @param token 要檢查的 token
     * @return 若為萬用字元則返回 true
     */
    public static boolean isWildcard(String token) {
        if (token == null) {
            return false;
        }
        return WILDCARDS.contains(token) || token.startsWith("<") && token.endsWith(">");
    }

    /**
     * 正規化萬用字元為統一格式。
     * <p>
     * 將各種萬用字元格式統一為 "&lt;*&gt;"。
     * </p>
     *
     * @param token 原始 token
     * @return 正規化後的 token
     */
    public static String normalizeWildcard(String token) {
        if (token == null) {
            return null;
        }
        return isWildcard(token) ? WILDCARD : token;
    }

    /**
     * 正規化模板字串中的所有萬用字元。
     *
     * @param template 原始模板
     * @return 正規化後的模板
     */
    public static String normalizeTemplate(String template) {
        if (template == null) {
            return null;
        }

        List<String> tokens = tokenize(template);
        List<String> normalized = normalizeTokens(tokens);
        return String.join(" ", normalized);
    }

    // ========== 輔助方法 ==========

    /**
     * 將模板字串分割為 token 列表。
     *
     * @param template 模板字串
     * @return token 列表
     */
    private static List<String> tokenize(String template) {
        if (template == null || template.isEmpty()) {
            return Collections.emptyList();
        }
        String[] parts = template.split("\\s+");
        List<String> tokens = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (!part.isEmpty()) {
                tokens.add(part);
            }
        }
        return tokens;
    }

    /**
     * 正規化 token 列表中的萬用字元。
     */
    private static List<String> normalizeTokens(List<String> tokens) {
        List<String> normalized = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            normalized.add(normalizeWildcard(token));
        }
        return normalized;
    }

    /**
     * 正規化模板集合。
     */
    private static Set<String> normalizeTemplateSet(Set<String> templates) {
        Set<String> normalized = new HashSet<>();
        for (String template : templates) {
            normalized.add(normalizeTemplate(template));
        }
        return normalized;
    }

    /**
     * 計算 token 列表的頻率映射。
     */
    private static Map<String, Integer> frequencyMap(List<String> tokens) {
        Map<String, Integer> freq = new HashMap<>();
        for (String token : tokens) {
            freq.merge(token, 1, Integer::sum);
        }
        return freq;
    }

    /**
     * 檢查兩個 token 是否匹配（考慮萬用字元）。
     */
    private static boolean tokensMatch(String t1, String t2) {
        // 如果都是萬用字元，視為匹配
        if (isWildcard(t1) && isWildcard(t2)) {
            return true;
        }
        // 一般比較
        return t1.equals(t2);
    }

    /**
     * 計算從 source 到 target 的最佳匹配相似度總和。
     */
    private static double computeBestMatchSum(Set<String> source, Set<String> target) {
        double sum = 0;
        for (String s : source) {
            double bestSimilarity = 0;
            for (String t : target) {
                double similarity = jaccardSimilarity(s, t);
                if (similarity > bestSimilarity) {
                    bestSimilarity = similarity;
                }
            }
            sum += bestSimilarity;
        }
        return sum;
    }

    /**
     * 驗證參數非 null。
     */
    private static void validateNotNull(Object obj, String name) {
        if (obj == null) {
            throw new IllegalArgumentException(name + " cannot be null");
        }
    }

    // ========== 內部資料類別 ==========

    /**
     * 模板匹配結果。
     *
     * @param template1 第一個模板
     * @param template2 第二個模板（最佳匹配）
     * @param similarity 相似度
     */
    public record TemplateMatch(String template1, String template2, double similarity) {
        @Override
        public String toString() {
            return String.format("TemplateMatch{similarity=%.4f, '%s' <-> '%s'}",
                similarity, template1, template2);
        }
    }

    /**
     * 模板集合比較統計資訊。
     *
     * @param size1 第一個集合大小
     * @param size2 第二個集合大小
     * @param overallSimilarity 整體相似度
     * @param setJaccardSimilarity 集合 Jaccard 相似度
     * @param avgMatchSimilarity 平均匹配相似度
     * @param minMatchSimilarity 最小匹配相似度
     * @param maxMatchSimilarity 最大匹配相似度
     * @param perfectMatchCount 完美匹配數量
     * @param matches 匹配列表
     */
    public record CollectionComparisonStats(
        int size1,
        int size2,
        double overallSimilarity,
        double setJaccardSimilarity,
        double avgMatchSimilarity,
        double minMatchSimilarity,
        double maxMatchSimilarity,
        int perfectMatchCount,
        List<TemplateMatch> matches
    ) {
        @Override
        public String toString() {
            return String.format(
                "CollectionComparisonStats{size1=%d, size2=%d, overall=%.4f, setJaccard=%.4f, " +
                "avgMatch=%.4f, minMatch=%.4f, maxMatch=%.4f, perfectMatches=%d}",
                size1, size2, overallSimilarity, setJaccardSimilarity,
                avgMatchSimilarity, minMatchSimilarity, maxMatchSimilarity, perfectMatchCount
            );
        }
    }
}
