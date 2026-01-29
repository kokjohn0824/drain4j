package com.cht.drain4j.mask;

import com.cht.drain4j.extract.MaskResult;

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
     * 對原始日誌訊息進行遮罩處理，並同時捕獲原始值。
     * <p>
     * 此方法與 {@link #mask(String)} 類似，會識別日誌訊息中的敏感資料模式
     * （如 IP 位址、電子郵件等）並將其替換為對應的遮罩標記。不同之處在於
     * 此方法會回傳 {@link MaskResult}，其中包含遮罩後的字串以及所有被遮罩部分的
     * 原始值（透過 {@link com.cht.drain4j.extract.MaskCapture} 列表）。
     * </p>
     *
     * <p>此方法適用於需要同時進行遮罩處理並提取原始值的場景，例如：</p>
     * <ul>
     *   <li>需要記錄哪些敏感資料被遮罩</li>
     *   <li>需要在後續處理中使用原始值</li>
     *   <li>需要進行遮罩結果的驗證或稽核</li>
     * </ul>
     *
     * <p><strong>使用範例</strong></p>
     * <pre>{@code
     * Masker masker = new DefaultMasker();
     * MaskResult result = masker.maskWithCapture("User login from 192.168.1.100");
     * // result.maskedLine() 可能是: "User login from <IP>"
     * // result.captures() 包含捕獲的原始值 "192.168.1.100"
     * }</pre>
     *
     * @param raw 原始的日誌訊息，可以為 {@code null}
     * @return 遮罩處理結果，包含遮罩後的字串和所有捕獲的原始值；
     *         若輸入為 {@code null}，行為由實作類別決定
     * @see MaskResult
     * @see com.cht.drain4j.extract.MaskCapture
     */
    default MaskResult maskWithCapture(String raw) {
        // 預設實作：只進行遮罩處理，不捕獲原始值
        String masked = mask(raw);
        return masked == null 
                ? new MaskResult("", java.util.List.of()) 
                : MaskResult.empty(masked);
    }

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
