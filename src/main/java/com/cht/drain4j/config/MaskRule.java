package com.cht.drain4j.config;

/**
 * 單一遮罩規則設定
 * <p>
 * 此 record 定義了用於遮罩敏感資料的規則，
 * 包含遮罩名稱和對應的正規表達式模式。
 * </p>
 *
 * @param maskWith     遮罩名稱，用於取代匹配的內容 (例如: "&lt;IP&gt;", "&lt;EMAIL&gt;")
 * @param regexPattern 用於匹配需要遮罩內容的正規表達式
 */
public record MaskRule(
    String maskWith,
    String regexPattern
) {
    /**
     * Compact constructor，負責參數驗證
     *
     * @throws IllegalArgumentException 當 maskWith 或 regexPattern 為 null 或空白時拋出
     */
    public MaskRule {
        if (maskWith == null || maskWith.isBlank()) {
            throw new IllegalArgumentException("maskWith must not be null or blank");
        }
        if (regexPattern == null || regexPattern.isBlank()) {
            throw new IllegalArgumentException("regexPattern must not be null or blank");
        }
    }
}
