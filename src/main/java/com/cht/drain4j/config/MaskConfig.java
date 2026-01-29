package com.cht.drain4j.config;

import java.util.List;

/**
 * 遮罩規則設定。
 * <p>
 * 此 record 定義了遮罩規則的完整設定，
 * 包含版本資訊、前綴/後綴符號及遮罩規則列表。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * MaskConfig config = MaskConfig.builder()
 *     .version("1.0")
 *     .prefix("<")
 *     .suffix(">")
 *     .rules(List.of(
 *         new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
 *         new MaskRule("EMAIL", "[\\w.-]+@[\\w.-]+\\.[a-zA-Z]{2,}")
 *     ))
 *     .build();
 * }</pre>
 *
 * @param version 設定版本號，不可為 null 或空白
 * @param prefix  遮罩標記的前綴符號（預設為 "&lt;"），不可為 null
 * @param suffix  遮罩標記的後綴符號（預設為 "&gt;"），不可為 null
 * @param rules   遮罩規則列表，不可為 null（可為空列表）
 * @see MaskRule
 * @see com.cht.drain4j.mask.LogMasker
 * @see com.cht.drain4j.mask.CapturingLogMasker
 */
public record MaskConfig(
    String version,
    String prefix,
    String suffix,
    List<MaskRule> rules
) {
    /**
     * 預設前綴符號。
     * <p>
     * 預設值為 "&lt;"，用於遮罩標記的開頭，例如 "&lt;IP&gt;"。
     * </p>
     */
    public static final String DEFAULT_PREFIX = "<";

    /**
     * 預設後綴符號。
     * <p>
     * 預設值為 "&gt;"，用於遮罩標記的結尾，例如 "&lt;IP&gt;"。
     * </p>
     */
    public static final String DEFAULT_SUFFIX = ">";

    /**
     * Compact constructor，負責參數驗證與防禦性複製
     *
     * @throws IllegalArgumentException 當 version 為 null 或空白時拋出
     * @throws IllegalArgumentException 當 prefix 或 suffix 為 null 時拋出
     * @throws IllegalArgumentException 當 rules 為 null 時拋出
     */
    public MaskConfig {
        if (version == null || version.isBlank()) {
            throw new IllegalArgumentException("version must not be null or blank");
        }
        if (prefix == null) {
            throw new IllegalArgumentException("prefix must not be null");
        }
        if (suffix == null) {
            throw new IllegalArgumentException("suffix must not be null");
        }
        if (rules == null) {
            throw new IllegalArgumentException("rules must not be null");
        }
        // 防禦性複製，確保不可變性
        rules = List.copyOf(rules);
    }

    /**
     * 建立空的遮罩設定
     * <p>
     * 使用預設的前綴/後綴符號和空的規則列表。
     * </p>
     *
     * @return 空的 MaskConfig 實例
     */
    public static MaskConfig empty() {
        return new MaskConfig(
            "1.0",
            DEFAULT_PREFIX,
            DEFAULT_SUFFIX,
            List.of()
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
     * MaskConfig 的 Builder 類別，提供流暢的 API 來建立設定。
     */
    public static class Builder {
        private String version = "1.0";
        private String prefix = DEFAULT_PREFIX;
        private String suffix = DEFAULT_SUFFIX;
        private List<MaskRule> rules = List.of();

        /**
         * 建立一個新的 Builder 實例，使用預設值初始化所有參數。
         */
        public Builder() {
            // 使用預設值
        }

        /**
         * 設定版本號。
         *
         * @param version 版本號
         * @return this builder
         */
        public Builder version(String version) {
            this.version = version;
            return this;
        }

        /**
         * 設定前綴符號
         *
         * @param prefix 前綴符號
         * @return this builder
         */
        public Builder prefix(String prefix) {
            this.prefix = prefix;
            return this;
        }

        /**
         * 設定後綴符號
         *
         * @param suffix 後綴符號
         * @return this builder
         */
        public Builder suffix(String suffix) {
            this.suffix = suffix;
            return this;
        }

        /**
         * 設定遮罩規則列表
         *
         * @param rules 遮罩規則列表
         * @return this builder
         */
        public Builder rules(List<MaskRule> rules) {
            this.rules = rules;
            return this;
        }

        /**
         * 建立 MaskConfig 實例
         *
         * @return 新的 MaskConfig 實例
         * @throws IllegalArgumentException 當參數不符合規範時拋出
         */
        public MaskConfig build() {
            return new MaskConfig(version, prefix, suffix, rules);
        }
    }
}
