package com.cht.drain4j.config;

/**
 * Drain 演算法參數設定
 * <p>
 * 此 record 封裝了 Drain 日誌解析演算法所需的所有設定參數，
 * 包含樹深度、子節點數、相似度閾值等核心參數。
 * </p>
 *
 * @param maxDepth            樹的最大深度 (建議值: 4)
 * @param maxChildren         每個節點的最大子節點數 (建議值: 100)
 * @param similarityThreshold 相似度閾值，用於判斷日誌是否屬於同一叢集 (建議值: 0.4-0.5)
 * @param maxClusters         最大叢集數量 (0 = 無限制)
 * @param parameterizeDirect  是否將數字等變數直接參數化為萬用字元
 */
public record DrainConfig(
    int maxDepth,
    int maxChildren,
    double similarityThreshold,
    int maxClusters,
    boolean parameterizeDirect
) {
    /** 預設樹深度 */
    public static final int DEFAULT_MAX_DEPTH = 4;
    
    /** 預設最大子節點數 */
    public static final int DEFAULT_MAX_CHILDREN = 100;
    
    /** 預設相似度閾值 */
    public static final double DEFAULT_SIMILARITY_THRESHOLD = 0.4;
    
    /** 預設最大叢集數 (0 表示無限制) */
    public static final int DEFAULT_MAX_CLUSTERS = 0;
    
    /** 預設是否直接參數化 */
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
     * DrainConfig 的 Builder 類別，提供流暢的 API 來建立設定
     */
    public static class Builder {
        private int maxDepth = DEFAULT_MAX_DEPTH;
        private int maxChildren = DEFAULT_MAX_CHILDREN;
        private double similarityThreshold = DEFAULT_SIMILARITY_THRESHOLD;
        private int maxClusters = DEFAULT_MAX_CLUSTERS;
        private boolean parameterizeDirect = DEFAULT_PARAMETERIZE_DIRECT;

        /**
         * 設定樹的最大深度
         *
         * @param maxDepth 樹的最大深度 (必須 >= 2)
         * @return this builder
         */
        public Builder maxDepth(int maxDepth) {
            this.maxDepth = maxDepth;
            return this;
        }

        /**
         * 設定每個節點的最大子節點數
         *
         * @param maxChildren 最大子節點數 (必須 >= 1)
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
