package com.cht.drain4j.extract;

import java.util.List;

/**
 * 遮罩處理結果記錄。
 * <p>
 * 此 record 用於封裝對日誌訊息進行遮罩處理後的完整結果，
 * 包含遮罩後的字串以及所有捕獲的 {@link MaskCapture} 列表。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * // 假設原始日誌為 "User login from 192.168.1.100 at 2024-01-15"
 * // 經過遮罩處理後
 * List<MaskCapture> captures = List.of(
 *     new MaskCapture("<IP>", "192.168.1.100", 16, 29),
 *     new MaskCapture("<DATE>", "2024-01-15", 33, 43)
 * );
 * MaskResult result = new MaskResult("User login from <IP> at <DATE>", captures);
 * 
 * System.out.println(result.maskedLine());  // "User login from <IP> at <DATE>"
 * System.out.println(result.captures());    // [MaskCapture[...], MaskCapture[...]]
 * System.out.println(result.hasCaptures()); // true
 * }</pre>
 *
 * @param maskedLine 遮罩處理後的字串，其中匹配的部分已被對應的遮罩標記取代
 * @param captures   所有捕獲的 {@link MaskCapture} 列表，記錄每個被遮罩部分的詳細資訊，
 *                   若沒有任何匹配則為空列表
 */
public record MaskResult(
    String maskedLine,
    List<MaskCapture> captures
) {
    /**
     * Compact constructor，負責參數驗證並確保 captures 列表不可變。
     *
     * @throws IllegalArgumentException 當 maskedLine 為 null 時拋出
     * @throws IllegalArgumentException 當 captures 為 null 時拋出
     */
    public MaskResult {
        if (maskedLine == null) {
            throw new IllegalArgumentException("maskedLine must not be null");
        }
        if (captures == null) {
            throw new IllegalArgumentException("captures must not be null");
        }
        // 確保 captures 列表不可變
        captures = List.copyOf(captures);
    }

    /**
     * 建立一個空的遮罩結果。
     * <p>
     * 此工廠方法用於表示沒有進行任何遮罩處理的情況，
     * 例如當輸入字串不包含任何需要遮罩的內容時。
     * </p>
     *
     * @param line 原始字串（未經遮罩處理）
     * @return 包含原始字串且沒有任何捕獲的 MaskResult
     * @throws IllegalArgumentException 當 line 為 null 時拋出
     */
    public static MaskResult empty(String line) {
        return new MaskResult(line, List.of());
    }

    /**
     * 檢查是否有任何捕獲結果。
     *
     * @return 如果有至少一個捕獲結果則返回 true，否則返回 false
     */
    public boolean hasCaptures() {
        return !captures.isEmpty();
    }

    /**
     * 取得捕獲結果的數量。
     *
     * @return 捕獲結果的數量
     */
    public int captureCount() {
        return captures.size();
    }
}
