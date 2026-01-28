package com.cht.drain4j.model;

import java.util.List;

/**
 * 解析結果 record。
 * <p>
 * 包含日誌解析後的所有相關資訊，包括叢集 ID、模板、遮罩後日誌、
 * 萃取的參數、相似度等。
 * </p>
 *
 * @param clusterId    叢集 ID
 * @param template     模板字串
 * @param maskedLine   遮罩後的日誌行
 * @param parameters   萃取的參數值列表（由模板萬用字元位置對應）
 * @param similarity   與模板的相似度（0.0 ~ 1.0）
 * @param maskVersion  使用的 mask 設定版本
 * @param isNewCluster 是否為新建立的叢集
 */
public record ParseResult(
        long clusterId,
        String template,
        String maskedLine,
        List<String> parameters,
        double similarity,
        String maskVersion,
        boolean isNewCluster
) {
    /**
     * Compact constructor 進行參數驗證和防禦性複製。
     */
    public ParseResult {
        if (template == null) {
            throw new IllegalArgumentException("template cannot be null");
        }
        if (maskedLine == null) {
            throw new IllegalArgumentException("maskedLine cannot be null");
        }
        if (parameters == null) {
            throw new IllegalArgumentException("parameters cannot be null");
        }
        if (similarity < 0.0 || similarity > 1.0) {
            throw new IllegalArgumentException("similarity must be between 0.0 and 1.0");
        }
        if (maskVersion == null) {
            throw new IllegalArgumentException("maskVersion cannot be null");
        }
        // 防禦性複製，確保不可變性
        parameters = List.copyOf(parameters);
    }

    /**
     * 建立新叢集的解析結果。
     * <p>
     * 當日誌無法匹配任何現有叢集時，會建立新叢集，
     * 此時相似度為 1.0（與自身完全匹配），且 isNewCluster 為 true。
     * </p>
     *
     * @param clusterId   新叢集的 ID
     * @param template    初始模板（通常等於遮罩後的日誌）
     * @param maskedLine  遮罩後的日誌行
     * @param maskVersion 使用的 mask 設定版本
     * @return 新叢集的解析結果
     */
    public static ParseResult newCluster(
            long clusterId,
            String template,
            String maskedLine,
            String maskVersion) {
        return new ParseResult(
                clusterId,
                template,
                maskedLine,
                List.of(),
                1.0,
                maskVersion,
                true
        );
    }

    /**
     * 建立匹配現有叢集的解析結果。
     * <p>
     * 當日誌成功匹配到現有叢集時使用此方法，
     * isNewCluster 為 false。
     * </p>
     *
     * @param clusterId   匹配到的叢集 ID
     * @param template    叢集的模板字串
     * @param maskedLine  遮罩後的日誌行
     * @param similarity  與模板的相似度
     * @param maskVersion 使用的 mask 設定版本
     * @return 匹配結果
     */
    public static ParseResult matched(
            long clusterId,
            String template,
            String maskedLine,
            double similarity,
            String maskVersion) {
        return new ParseResult(
                clusterId,
                template,
                maskedLine,
                List.of(),
                similarity,
                maskVersion,
                false
        );
    }

    /**
     * 建立匹配現有叢集的解析結果（含參數）。
     * <p>
     * 當日誌成功匹配到現有叢集且需要萃取參數時使用此方法。
     * </p>
     *
     * @param clusterId   匹配到的叢集 ID
     * @param template    叢集的模板字串
     * @param maskedLine  遮罩後的日誌行
     * @param parameters  萃取的參數值列表
     * @param similarity  與模板的相似度
     * @param maskVersion 使用的 mask 設定版本
     * @return 匹配結果（含參數）
     */
    public static ParseResult matchedWithParameters(
            long clusterId,
            String template,
            String maskedLine,
            List<String> parameters,
            double similarity,
            String maskVersion) {
        return new ParseResult(
                clusterId,
                template,
                maskedLine,
                parameters,
                similarity,
                maskVersion,
                false
        );
    }
}
