package com.cht.drain4j.extract;

/**
 * 萃取的參數記錄類別。
 * <p>
 * 此 record 表示從日誌中萃取出的單一參數，包含參數在模板中的位置、
 * 參數類型、原始值以及遮罩後的值。
 * </p>
 *
 * @param position     參數在模板中的位置索引（從 0 開始）
 * @param type         參數的類型標識（例如：IP、EMAIL、NUMBER 等）
 * @param originalValue 參數的原始值（遮罩前的實際內容）
 * @param maskedValue  參數遮罩後的值（例如：&lt;IP&gt;、&lt;EMAIL&gt; 等）
 */
public record ExtractedParameter(
        int position,
        String type,
        String originalValue,
        String maskedValue
) {
    /**
     * Compact constructor，負責參數驗證。
     *
     * @throws IllegalArgumentException 當 position 為負數，或必要欄位為 null 時拋出
     */
    public ExtractedParameter {
        if (position < 0) {
            throw new IllegalArgumentException("position must be non-negative");
        }
        if (type == null) {
            throw new IllegalArgumentException("type cannot be null");
        }
        if (originalValue == null) {
            throw new IllegalArgumentException("originalValue cannot be null");
        }
        if (maskedValue == null) {
            throw new IllegalArgumentException("maskedValue cannot be null");
        }
    }

    /**
     * 建立具有相同類型和遮罩值的萃取參數。
     * <p>
     * 當參數類型與遮罩值相同時（例如類型為 "IP"，遮罩值為 "&lt;IP&gt;"），
     * 可使用此便利方法。
     * </p>
     *
     * @param position      參數在模板中的位置索引
     * @param type          參數的類型標識
     * @param originalValue 參數的原始值
     * @return 新的 ExtractedParameter 實例
     */
    public static ExtractedParameter of(int position, String type, String originalValue) {
        return new ExtractedParameter(position, type, originalValue, "<" + type + ">");
    }

    /**
     * 判斷此參數是否已被遮罩。
     * <p>
     * 當原始值與遮罩值不同時，表示參數已被遮罩處理。
     * </p>
     *
     * @return 若參數已被遮罩則回傳 true，否則回傳 false
     */
    public boolean isMasked() {
        return !originalValue.equals(maskedValue);
    }
}
