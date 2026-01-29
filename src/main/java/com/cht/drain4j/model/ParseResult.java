package com.cht.drain4j.model;

import com.cht.drain4j.extract.ExtractedParameter;

import java.util.List;

/**
 * 解析結果 record。
 * <p>
 * 包含日誌解析後的所有相關資訊，包括叢集 ID、模板、遮罩後日誌、
 * 萃取的參數、相似度等。此 record 是 Drain 演算法解析單行日誌後
 * 返回的完整結果。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * DrainEngine engine = new DrainEngine(config, masker);
 * ParseResult result = engine.parse("User john logged in from 192.168.1.100");
 *
 * // 取得叢集資訊
 * long clusterId = result.clusterId();
 * String template = result.template(); // 例如: "User <*> logged in from <IP>"
 *
 * // 檢查是否為新叢集
 * if (result.isNewCluster()) {
 *     System.out.println("發現新的日誌模式!");
 * }
 *
 * // 取得萃取的參數
 * List<ExtractedParameter> params = result.extractedParameters();
 * }</pre>
 *
 * @param clusterId            叢集 ID，用於識別日誌所屬的叢集
 * @param template             模板字串，包含萬用字元的日誌模式
 * @param maskedLine           遮罩後的日誌行，敏感資料已被替換
 * @param parameters           萃取的參數值列表（由模板萬用字元位置對應）
 * @param extractedParameters  萃取的參數物件列表（包含完整參數資訊，如類型、位置等）
 * @param similarity           與模板的相似度（0.0 ~ 1.0），新叢集為 1.0
 * @param maskVersion          使用的 mask 設定版本，用於追蹤遮罩規則版本
 * @param isNewCluster         是否為新建立的叢集，true 表示首次出現的日誌模式
 * @see com.cht.drain4j.core.DrainEngine
 * @see com.cht.drain4j.extract.ExtractedParameter
 */
public record ParseResult(
        long clusterId,
        String template,
        String maskedLine,
        List<String> parameters,
        List<ExtractedParameter> extractedParameters,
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
        if (extractedParameters == null) {
            throw new IllegalArgumentException("extractedParameters cannot be null");
        }
        if (similarity < 0.0 || similarity > 1.0) {
            throw new IllegalArgumentException("similarity must be between 0.0 and 1.0");
        }
        if (maskVersion == null) {
            throw new IllegalArgumentException("maskVersion cannot be null");
        }
        // 防禦性複製，確保不可變性
        parameters = List.copyOf(parameters);
        extractedParameters = List.copyOf(extractedParameters);
    }

    /**
     * 取得所有萃取參數的原始值列表。
     * <p>
     * 此便利方法從 extractedParameters 中萃取所有參數的原始值，
     * 並按照參數在模板中的位置順序回傳。
     * </p>
     *
     * @return 參數原始值的不可變列表
     */
    public List<String> getParameterValues() {
        return extractedParameters.stream()
                .map(ExtractedParameter::originalValue)
                .toList();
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
                List.of(),
                1.0,
                maskVersion,
                true
        );
    }

    /**
     * 建立新叢集的解析結果（含萃取參數）。
     * <p>
     * 當日誌無法匹配任何現有叢集時，會建立新叢集，
     * 此時相似度為 1.0（與自身完全匹配），且 isNewCluster 為 true。
     * 此方法額外支援傳入萃取的參數資訊。
     * </p>
     *
     * @param clusterId            新叢集的 ID
     * @param template             初始模板（通常等於遮罩後的日誌）
     * @param maskedLine           遮罩後的日誌行
     * @param extractedParameters  萃取的參數物件列表
     * @param maskVersion          使用的 mask 設定版本
     * @return 新叢集的解析結果
     */
    public static ParseResult newCluster(
            long clusterId,
            String template,
            String maskedLine,
            List<ExtractedParameter> extractedParameters,
            String maskVersion) {
        List<String> parameterValues = extractedParameters.stream()
                .map(ExtractedParameter::originalValue)
                .toList();
        return new ParseResult(
                clusterId,
                template,
                maskedLine,
                parameterValues,
                extractedParameters,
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
                List.of(),
                similarity,
                maskVersion,
                false
        );
    }

    /**
     * 建立匹配現有叢集的解析結果（含萃取參數物件）。
     * <p>
     * 當日誌成功匹配到現有叢集且需要萃取參數時使用此方法。
     * 此方法接受 ExtractedParameter 物件列表，提供更完整的參數資訊。
     * </p>
     *
     * @param clusterId            匹配到的叢集 ID
     * @param template             叢集的模板字串
     * @param maskedLine           遮罩後的日誌行
     * @param extractedParameters  萃取的參數物件列表
     * @param similarity           與模板的相似度
     * @param maskVersion          使用的 mask 設定版本
     * @return 匹配結果（含萃取參數物件）
     */
    public static ParseResult matchedWithExtractedParameters(
            long clusterId,
            String template,
            String maskedLine,
            List<ExtractedParameter> extractedParameters,
            double similarity,
            String maskVersion) {
        List<String> parameterValues = extractedParameters.stream()
                .map(ExtractedParameter::originalValue)
                .toList();
        return new ParseResult(
                clusterId,
                template,
                maskedLine,
                parameterValues,
                extractedParameters,
                similarity,
                maskVersion,
                false
        );
    }

    /**
     * 建立匹配現有叢集的解析結果（含參數）。
     * <p>
     * 當日誌成功匹配到現有叢集且需要萃取參數時使用此方法。
     * 此為向後相容方法，extractedParameters 會設為空列表。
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
                List.of(),
                similarity,
                maskVersion,
                false
        );
    }

    /**
     * 建立匹配現有叢集的解析結果（含參數及萃取參數物件）。
     * <p>
     * 當日誌成功匹配到現有叢集且需要完整參數資訊時使用此方法。
     * 此方法同時接受字串參數列表和 ExtractedParameter 物件列表。
     * </p>
     *
     * @param clusterId            匹配到的叢集 ID
     * @param template             叢集的模板字串
     * @param maskedLine           遮罩後的日誌行
     * @param parameters           萃取的參數值列表
     * @param extractedParameters  萃取的參數物件列表
     * @param similarity           與模板的相似度
     * @param maskVersion          使用的 mask 設定版本
     * @return 匹配結果（含完整參數資訊）
     */
    public static ParseResult matchedWithParameters(
            long clusterId,
            String template,
            String maskedLine,
            List<String> parameters,
            List<ExtractedParameter> extractedParameters,
            double similarity,
            String maskVersion) {
        return new ParseResult(
                clusterId,
                template,
                maskedLine,
                parameters,
                extractedParameters,
                similarity,
                maskVersion,
                false
        );
    }
}
