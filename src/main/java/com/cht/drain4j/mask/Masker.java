package com.cht.drain4j.mask;

/**
 * 日誌遮罩器介面，定義對敏感資料進行遮罩處理的標準契約。
 * <p>
 * 遮罩器用於在日誌解析前對敏感資訊（如 IP 位址、電子郵件、
 * 信用卡號碼等）進行遮罩處理，以保護隱私並提升日誌模板的品質。
 * </p>
 * <p>
 * 實作此介面的類別應該是執行緒安全的，以便在多執行緒環境中使用。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * Masker masker = new DefaultMasker();
 * String masked = masker.mask("User login from 192.168.1.100");
 * // 結果可能是: "User login from <IP>"
 * }</pre>
 *
 * @see com.cht.drain4j.core.Tokenizer
 */
public interface Masker {

    /**
     * 對原始日誌訊息進行遮罩處理。
     * <p>
     * 此方法會識別日誌訊息中的敏感資料模式（如 IP 位址、電子郵件等），
     * 並將其替換為對應的遮罩標記。
     * </p>
     *
     * @param raw 原始的日誌訊息，可以為 {@code null}
     * @return 遮罩處理後的日誌訊息；若輸入為 {@code null}，則回傳 {@code null}
     */
    String mask(String raw);

    /**
     * 取得此遮罩器的版本資訊。
     * <p>
     * 版本資訊可用於追蹤遮罩規則的變更，確保日誌解析結果的一致性。
     * 當遮罩規則更新時，版本號應該相應變更。
     * </p>
     *
     * @return 遮罩器的版本字串，永不為 {@code null}
     */
    String getVersion();
}
