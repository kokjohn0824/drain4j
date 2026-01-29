package com.cht.drain4j.config;

/**
 * Drain 演算法參數設定。
 * <p>
 * 此 record 封裝了 Drain 日誌解析演算法所需的所有設定參數，
 * 包含樹深度、子節點數、相似度閾值等核心參數。
 * </p>
 *
 * <h2>參數說明</h2>
 * <ul>
 *   <li>{@code maxDepth} - 前綴樹的最大深度，影響搜尋效能和記憶體使用</li>
 *   <li>{@code maxChildren} - 每個節點的最大子節點數，超過會使用萬用字元</li>
 *   <li>{@code similarityThreshold} - 相似度閾值，用於判斷日誌是否屬於同一叢集</li>
 *   <li>{@code maxClusters} - 最大叢集數量限制，使用 LRU 策略驅逐</li>
 *   <li>{@code parameterizeDirect} - 是否將包含數字的 token 直接參數化</li>
 * </ul>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 使用預設設定
 * DrainConfig config = DrainConfig.defaults();
 *
 * // 使用 Builder 自訂設定
 * DrainConfig customConfig = DrainConfig.builder()
 *     .maxDepth(5)
 *     .similarityThreshold(0.5)
 *     .maxClusters(1000)
 *     .build();
 * }</pre>
 *
 * @param maxDepth            樹的最大深度，必須 &gt;= 2（建議值：4）
 * @param maxChildren         每個節點的最大子節點數，必須 &gt;= 1（建議值：100）
 * @param similarityThreshold 相似度閾值，必須在 0 到 1 之間（建議值：0.4-0.5）
 * @param maxClusters         最大叢集數量，0 表示無限制
 * @param parameterizeDirect  是否將數字等變數直接參數化為萬用字元
 * @see com.cht.drain4j.core.DrainEngine
 */
public record DrainConfig(
    int maxDepth,
    int maxChildren,
    double similarityThreshold,
    int maxClusters,
    boolean parameterizeDirect
) {
    /**
     * 預設樹深度。
     * <p>
     * 建議值為 4，較大的深度可以提高叢集精確度但會增加記憶體使用。
     * </p>
     */
    public static final int DEFAULT_MAX_DEPTH = 4;

    /**
     * 預設最大子節點數。
     * <p>
     * 建議值為 100，限制每個節點的子節點數量以控制記憶體使用。
     * 當子節點數達到此限制時，新的 token 會使用萬用字元節點。
     * </p>
     */
    public static final int DEFAULT_MAX_CHILDREN = 100;

    /**
     * 預設相似度閾值。
     * <p>
     * 建議值為 0.4，較高的閾值會產生更多叢集但更精確，
     * 較低的閾值會合併更多相似日誌到同一叢集。
     * </p>
     */
    public static final double DEFAULT_SIMILARITY_THRESHOLD = 0.4;

    /**
     * 預設最大叢集數。
     * <p>
     * 預設值為 0，表示不限制叢集數量。設定正整數會啟用 LRU 驅逐機制。
     * </p>
     */
    public static final int DEFAULT_MAX_CLUSTERS = 0;

    /**
     * 預設是否直接參數化包含數字的 token。
     * <p>
     * 預設為 true，會將包含數字的 token 在樹搜尋時直接視為萬用字元，
     * 有助於減少叢集數量並提高模板品質。
     * </p>
     */
    public static final boolean DEFAULT_PARAMETERIZE_DIRECT = true;

    /**
     * Compact constructor，負責參數驗證
     *
     * @throws IllegalArgumentException 當參數不符合規範時拋出
     */
    public DrainConfig {
        if (maxDepth < 2) {
            throw new IllegalArgumentException("maxDepth must be >= 2");
        }
        if (maxChildren < 1) {
            throw new IllegalArgumentException("maxChildren must be >= 1");
        }
        if (similarityThreshold < 0 || similarityThreshold > 1) {
            throw new IllegalArgumentException("similarityThreshold must be between 0 and 1");
        }
        if (maxClusters < 0) {
            throw new IllegalArgumentException("maxClusters must be >= 0");
        }
    }

    /**
     * 建立具有預設值的設定實例
     *
     * @return 使用預設值的 DrainConfig 實例
     */
    public static DrainConfig defaults() {
        return new DrainConfig(
            DEFAULT_MAX_DEPTH,
            DEFAULT_MAX_CHILDREN,
            DEFAULT_SIMILARITY_THRESHOLD,
            DEFAULT_MAX_CLUSTERS,
            DEFAULT_PARAMETERIZE_DIRECT
        );
    }

    /**
     * 建立 Builder 以便於自訂設定
     *
     * @return 新的 Builder 實例
     */
    public static Builder builder() {
        return new Builder();
    }

    /**
     * DrainConfig 的 Builder 類別，提供流暢的 API 來建立設定。
     */
    public static class Builder {
        private int maxDepth = DEFAULT_MAX_DEPTH;
        private int maxChildren = DEFAULT_MAX_CHILDREN;
        private double similarityThreshold = DEFAULT_SIMILARITY_THRESHOLD;
        private int maxClusters = DEFAULT_MAX_CLUSTERS;
        private boolean parameterizeDirect = DEFAULT_PARAMETERIZE_DIRECT;

        /**
         * 建立一個新的 Builder 實例，使用預設值初始化所有參數。
         */
        public Builder() {
            // 使用預設值
        }

        /**
         * 設定樹的最大深度。
         *
         * @param maxDepth 樹的最大深度（必須 &gt;= 2）
         * @return this builder
         */
        public Builder maxDepth(int maxDepth) {
            this.maxDepth = maxDepth;
            return this;
        }

        /**
         * 設定每個節點的最大子節點數。
         *
         * @param maxChildren 最大子節點數（必須 &gt;= 1）
         * @return this builder
         */
        public Builder maxChildren(int maxChildren) {
            this.maxChildren = maxChildren;
            return this;
        }

        /**
         * 設定相似度閾值
         *
         * @param similarityThreshold 相似度閾值 (必須在 0 到 1 之間)
         * @return this builder
         */
        public Builder similarityThreshold(double similarityThreshold) {
            this.similarityThreshold = similarityThreshold;
            return this;
        }

        /**
         * 設定最大叢集數量
         *
         * @param maxClusters 最大叢集數量 (0 = 無限制)
         * @return this builder
         */
        public Builder maxClusters(int maxClusters) {
            this.maxClusters = maxClusters;
            return this;
        }

        /**
         * 設定是否直接參數化數字等變數
         *
         * @param parameterizeDirect 是否直接參數化
         * @return this builder
         */
        public Builder parameterizeDirect(boolean parameterizeDirect) {
            this.parameterizeDirect = parameterizeDirect;
            return this;
        }

        /**
         * 建立 DrainConfig 實例
         *
         * @return 新的 DrainConfig 實例
         * @throws IllegalArgumentException 當參數不符合規範時拋出
         */
        public DrainConfig build() {
            return new DrainConfig(
                maxDepth,
                maxChildren,
                similarityThreshold,
                maxClusters,
                parameterizeDirect
            );
        }
    }
}
