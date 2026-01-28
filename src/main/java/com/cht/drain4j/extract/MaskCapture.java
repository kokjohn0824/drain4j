package com.cht.drain4j.extract;

/**
 * 單一遮罩捕獲結果記錄。
 * <p>
 * 此 record 用於儲存在日誌訊息中進行遮罩處理時捕獲的單一匹配結果，
 * 包含遮罩類型、被遮罩的原始值，以及該值在原始字串中的位置資訊。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 假設原始日誌為 "User login from 192.168.1.100 at 2024-01-15"
 * // 其中 IP 位址被遮罩
 * MaskCapture capture = new MaskCapture("<IP>", "192.168.1.100", 16, 29);
 * 
 * System.out.println(capture.maskType());      // "<IP>"
 * System.out.println(capture.originalValue()); // "192.168.1.100"
 * System.out.println(capture.startIndex());    // 16
 * System.out.println(capture.endIndex());      // 29
 * }</pre>
 *
 * @param maskType      遮罩類型標記，例如 "&lt;IP&gt;"、"&lt;EMAIL&gt;"、"&lt;NUM&gt;" 等，
 *                      表示此捕獲結果對應的遮罩規則類型
 * @param originalValue 被遮罩的原始值，即在原始日誌訊息中實際匹配到的字串內容
 * @param startIndex    原始值在原始字串中的起始索引位置（包含），索引從 0 開始
 * @param endIndex      原始值在原始字串中的結束索引位置（不包含），
 *                      符合 Java 字串操作的慣例，即 {@code originalString.substring(startIndex, endIndex)}
 *                      會得到 {@code originalValue}
 */
public record MaskCapture(
    String maskType,
    String originalValue,
    int startIndex,
    int endIndex
) {
    /**
     * Compact constructor，負責參數驗證。
     *
     * @throws IllegalArgumentException 當 maskType 或 originalValue 為 null 或空白時拋出
     * @throws IllegalArgumentException 當 startIndex 為負數時拋出
     * @throws IllegalArgumentException 當 endIndex 小於 startIndex 時拋出
     */
    public MaskCapture {
        if (maskType == null || maskType.isBlank()) {
            throw new IllegalArgumentException("maskType must not be null or blank");
        }
        if (originalValue == null) {
            throw new IllegalArgumentException("originalValue must not be null");
        }
        if (startIndex < 0) {
            throw new IllegalArgumentException("startIndex must not be negative");
        }
        if (endIndex < startIndex) {
            throw new IllegalArgumentException("endIndex must not be less than startIndex");
        }
    }

    /**
     * 計算被捕獲原始值的長度。
     *
     * @return 原始值的字元長度
     */
    public int length() {
        return endIndex - startIndex;
    }
}
