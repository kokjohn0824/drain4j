package com.cht.drain4j.core;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 日誌分詞器，負責將日誌訊息依空白字元切分為 token 列表。
 * <p>
 * 此類別為不可變且執行緒安全。
 * </p>
 */
public final class Tokenizer {

    /**
     * 用於分割空白字元的正規表達式模式。
     * 匹配一個或多個連續的空白字元（空格、tab、換行等）。
     */
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");

    /**
     * 預設的 Tokenizer 實例，可供共用。
     */
    private static final Tokenizer INSTANCE = new Tokenizer();

    /**
     * 建立一個新的 Tokenizer 實例。
     */
    public Tokenizer() {
        // 預設建構子
    }

    /**
     * 取得共用的 Tokenizer 實例。
     *
     * @return 共用的 Tokenizer 實例
     */
    public static Tokenizer getInstance() {
        return INSTANCE;
    }

    /**
     * 將輸入字串依空白字元分割為 token 列表。
     * <p>
     * 處理規則：
     * <ul>
     *   <li>若輸入為 {@code null}，回傳空列表</li>
     *   <li>若輸入為空白字串或僅含空白字元，回傳空列表</li>
     *   <li>連續的空白字元會被視為單一分隔符</li>
     *   <li>前導和尾隨的空白字元會被忽略</li>
     * </ul>
     * </p>
     *
     * @param logMessage 要分詞的日誌訊息
     * @return 不可變的 token 列表，永不為 {@code null}
     */
    public List<String> tokenize(String logMessage) {
        // 處理 null 輸入
        if (logMessage == null) {
            return Collections.emptyList();
        }

        // 移除前導和尾隨空白
        String trimmed = logMessage.trim();

        // 處理空白字串
        if (trimmed.isEmpty()) {
            return Collections.emptyList();
        }

        // 依空白字元分割並回傳不可變列表
        String[] tokens = WHITESPACE_PATTERN.split(trimmed);
        return Collections.unmodifiableList(Arrays.asList(tokens));
    }

    /**
     * 計算輸入字串的 token 數量。
     * <p>
     * 此方法等同於 {@code tokenize(logMessage).size()}，
     * 但在只需要計數時可能更有效率。
     * </p>
     *
     * @param logMessage 要計算 token 數量的日誌訊息
     * @return token 數量，若輸入為 {@code null} 或空白則回傳 0
     */
    public int countTokens(String logMessage) {
        if (logMessage == null) {
            return 0;
        }

        String trimmed = logMessage.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }

        return WHITESPACE_PATTERN.split(trimmed).length;
    }
}
