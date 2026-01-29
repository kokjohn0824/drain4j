package com.cht.drain4j.internal;

import java.util.List;

/**
 * 輸入防護類別，提供輸入驗證與清理功能。
 * <p>
 * 此類別用於在日誌解析前對輸入進行安全性檢查與清理，
 * 防止惡意或異常的輸入造成系統問題。
 * </p>
 *
 * <h2>主要功能</h2>
 * <ul>
 *   <li>限制最大行長度（預設 1MB）</li>
 *   <li>限制最大 token 數量（預設 10000）</li>
 *   <li>移除 null bytes 等危險字元</li>
 *   <li>截斷過長的行</li>
 * </ul>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 使用預設配置
 * InputGuard guard = new InputGuard();
 *
 * // 清理輸入
 * String sanitized = guard.sanitize("log message with \0 null byte");
 *
 * // 檢查 token 數量是否有效
 * List<String> tokens = List.of("token1", "token2", "token3");
 * boolean valid = guard.isTokenCountValid(tokens);
 *
 * // 使用自訂配置
 * InputGuard customGuard = new InputGuard(512 * 1024, 5000); // 512KB, 5000 tokens
 * }</pre>
 *
 * <p>此類別為不可變且執行緒安全。</p>
 */
public final class InputGuard {

    /**
     * 預設最大行長度：1MB (1,048,576 bytes)。
     */
    public static final int DEFAULT_MAX_LINE_LENGTH = 1024 * 1024;

    /**
     * 預設最大 token 數量：10000。
     */
    public static final int DEFAULT_MAX_TOKEN_COUNT = 10000;

    /**
     * Null byte 字元，用於清理輸入。
     */
    private static final char NULL_BYTE = '\0';

    /**
     * 最大行長度限制（以 bytes 計算）。
     */
    private final int maxLineLength;

    /**
     * 最大 token 數量限制。
     */
    private final int maxTokenCount;

    /**
     * 使用預設配置建立 InputGuard 實例。
     *
     * <p>預設配置：</p>
     * <ul>
     *   <li>最大行長度：1MB ({@value #DEFAULT_MAX_LINE_LENGTH} bytes)</li>
     *   <li>最大 token 數量：{@value #DEFAULT_MAX_TOKEN_COUNT}</li>
     * </ul>
     */
    public InputGuard() {
        this(DEFAULT_MAX_LINE_LENGTH, DEFAULT_MAX_TOKEN_COUNT);
    }

    /**
     * 使用自訂配置建立 InputGuard 實例。
     *
     * @param maxLineLength 最大行長度（以 bytes 計算），必須大於 0
     * @param maxTokenCount 最大 token 數量，必須大於 0
     * @throws IllegalArgumentException 當 maxLineLength 小於或等於 0 時拋出
     * @throws IllegalArgumentException 當 maxTokenCount 小於或等於 0 時拋出
     */
    public InputGuard(int maxLineLength, int maxTokenCount) {
        if (maxLineLength <= 0) {
            throw new IllegalArgumentException("maxLineLength must be positive, got: " + maxLineLength);
        }
        if (maxTokenCount <= 0) {
            throw new IllegalArgumentException("maxTokenCount must be positive, got: " + maxTokenCount);
        }
        this.maxLineLength = maxLineLength;
        this.maxTokenCount = maxTokenCount;
    }

    /**
     * 清理輸入字串。
     *
     * <p>此方法會執行以下操作：</p>
     * <ol>
     *   <li>若輸入為 {@code null}，回傳空字串</li>
     *   <li>移除所有 null bytes（\0）</li>
     *   <li>若字串長度超過最大行長度限制，截斷至限制長度</li>
     * </ol>
     *
     * @param input 要清理的輸入字串
     * @return 清理後的字串，永不為 {@code null}
     */
    public String sanitize(String input) {
        // 處理 null 輸入
        if (input == null) {
            return "";
        }

        // 移除 null bytes
        String sanitized = removeNullBytes(input);

        // 截斷過長的行
        if (sanitized.length() > maxLineLength) {
            sanitized = sanitized.substring(0, maxLineLength);
        }

        return sanitized;
    }

    /**
     * 檢查 token 數量是否在有效範圍內。
     * <p>
     * 此方法用於檢查 token 列表的大小是否不超過最大 token 數量限制。
     * </p>
     *
     * @param tokens 要檢查的 token 列表
     * @return 若 token 數量在有效範圍內（小於或等於最大限制）則回傳 {@code true}，
     *         若 tokens 為 {@code null} 則視為有效（0 個 token），回傳 {@code true}
     */
    public boolean isTokenCountValid(List<String> tokens) {
        if (tokens == null) {
            return true;
        }
        return tokens.size() <= maxTokenCount;
    }

    /**
     * 檢查 token 數量是否在有效範圍內。
     * <p>
     * 此方法為便利方法，直接接受 token 數量作為參數。
     * </p>
     *
     * @param tokenCount 要檢查的 token 數量
     * @return 若 token 數量在有效範圍內（大於或等於 0 且小於或等於最大限制）則回傳 {@code true}
     */
    public boolean isTokenCountValid(int tokenCount) {
        return tokenCount >= 0 && tokenCount <= maxTokenCount;
    }

    /**
     * 取得目前設定的最大行長度。
     *
     * @return 最大行長度（以 bytes 計算）
     */
    public int getMaxLineLength() {
        return maxLineLength;
    }

    /**
     * 取得目前設定的最大 token 數量。
     *
     * @return 最大 token 數量
     */
    public int getMaxTokenCount() {
        return maxTokenCount;
    }

    /**
     * 檢查輸入字串長度是否在有效範圍內。
     * <p>
     * 此方法可用於在清理前快速檢查輸入是否過長。
     * </p>
     *
     * @param input 要檢查的輸入字串
     * @return 若字串長度在有效範圍內則回傳 {@code true}，
     *         若 input 為 {@code null} 則視為有效，回傳 {@code true}
     */
    public boolean isLineLengthValid(String input) {
        if (input == null) {
            return true;
        }
        return input.length() <= maxLineLength;
    }

    /**
     * 從字串中移除所有 null bytes。
     *
     * @param input 輸入字串（不為 null）
     * @return 移除 null bytes 後的字串
     */
    private String removeNullBytes(String input) {
        // 快速路徑：若字串中沒有 null byte，直接回傳原字串
        if (input.indexOf(NULL_BYTE) == -1) {
            return input;
        }

        // 使用 StringBuilder 重建字串，排除 null bytes
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c != NULL_BYTE) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Override
    public String toString() {
        return String.format("InputGuard{maxLineLength=%d, maxTokenCount=%d}",
                maxLineLength, maxTokenCount);
    }
}
