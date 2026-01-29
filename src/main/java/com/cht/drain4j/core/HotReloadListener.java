package com.cht.drain4j.core;

/**
 * 熱更新事件監聽器介面。
 * <p>
 * 實作此介面以接收遮罩設定熱更新的成功或失敗通知。
 * 可用於記錄日誌、發送告警、更新監控指標等用途。
 * </p>
 *
 * <p><strong>使用範例</strong></p>
 * <pre>{@code
 * HotReloadListener listener = new HotReloadListener() {
 *     @Override
 *     public void onReloadSuccess(String oldVersion, String newVersion) {
 *         logger.info("Mask config reloaded: {} -> {}", oldVersion, newVersion);
 *     }
 *
 *     @Override
 *     public void onReloadFailure(Exception e) {
 *         logger.error("Failed to reload mask config", e);
 *     }
 * };
 * }</pre>
 *
 * @see HotReloadableDrainEngine
 */
public interface HotReloadListener {

    /**
     * 當設定重載成功時呼叫。
     * <p>
     * 此方法在設定成功更新並原子性切換至新版本後被呼叫。
     * 實作應避免執行耗時的阻塞操作，以免影響熱更新效能。
     * </p>
     *
     * @param oldVersion 舊設定版本識別碼
     * @param newVersion 新設定版本識別碼
     */
    void onReloadSuccess(String oldVersion, String newVersion);

    /**
     * 當設定重載失敗時呼叫。
     * <p>
     * 此方法在設定載入或驗證過程中發生例外時被呼叫。
     * 失敗時引擎會繼續使用舊設定，不會影響正在進行的解析操作。
     * 實作應避免拋出例外，以免干擾熱更新機制的運作。
     * </p>
     *
     * @param e 導致重載失敗的例外
     */
    void onReloadFailure(Exception e);
}
