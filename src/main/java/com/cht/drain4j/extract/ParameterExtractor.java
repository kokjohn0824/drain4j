package com.cht.drain4j.extract;

import com.cht.drain4j.model.Cluster;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 參數萃取器，從模板 tokens、輸入 tokens 和 MaskCapture 列表中萃取參數。
 * <p>
 * 此類別負責將日誌訊息中的動態部分（參數）萃取出來。它能處理兩種類型的 placeholder：
 * <ul>
 *   <li>有型別的 placeholder（如 {@code <IP>}、{@code <NUM>}、{@code <EMAIL>}）：
 *       這些是由遮罩規則產生的，可以從 MaskCapture 中取得原始值</li>
 *   <li>通用萬用字元 {@code <*>}：這是 Drain 演算法在模板泛化過程中產生的，
 *       表示該位置可以是任何值</li>
 * </ul>
 * </p>
 * <p>
 * 此類別是執行緒安全的，因為所有內部狀態在建構時即已初始化且不可變，
 * 且所有方法都是純函數，不會修改任何狀態。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * ParameterExtractor extractor = new ParameterExtractor();
 *
 * // 假設模板為 "User <IP> logged in"
 * // 輸入為 "User 192.168.1.100 logged in"
 * List<String> templateTokens = List.of("User", "<IP>", "logged", "in");
 * List<String> inputTokens = List.of("User", "<IP>", "logged", "in");
 * List<MaskCapture> captures = List.of(
 *     new MaskCapture("<IP>", "192.168.1.100", 5, 18)
 * );
 *
 * List<ExtractedParameter> params = extractor.extract(templateTokens, inputTokens, captures);
 * // 結果: [ExtractedParameter(position=1, type="IP", originalValue="192.168.1.100", maskedValue="<IP>")]
 * }</pre>
 *
 * @see ExtractedParameter
 * @see MaskCapture
 * @see Cluster#WILDCARD
 */
public class ParameterExtractor {

    /**
     * 用於解析 placeholder 類型的正規表達式。
     * 匹配 {@code <TYPE>} 格式的字串，其中 TYPE 可以是任何非 {@code >} 的字元。
     */
    private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile("^<([^>]+)>$");

    /**
     * 通用萬用字元的類型名稱。
     */
    private static final String WILDCARD_TYPE = "*";

    /**
     * 建立 ParameterExtractor 實例。
     */
    public ParameterExtractor() {
        // 無需初始化
    }

    /**
     * 從模板 tokens、輸入 tokens 和 MaskCapture 列表中萃取參數。
     * <p>
     * 此方法會比較模板 tokens 和輸入 tokens，找出所有 placeholder 位置，
     * 並從 MaskCapture 列表中取得對應的原始值。
     * </p>
     * <p>
     * 處理邏輯：
     * <ol>
     *   <li>檢查模板和輸入 tokens 長度是否相符，若不符則回傳空列表</li>
     *   <li>建立 MaskCapture 的索引，按類型分組以支援多個相同類型的 placeholder</li>
     *   <li>遍歷模板 tokens，找出所有 placeholder</li>
     *   <li>對於有型別的 placeholder，從 MaskCapture 中取得原始值</li>
     *   <li>對於通用萬用字元 {@code <*>}，直接從輸入 tokens 取得值</li>
     * </ol>
     * </p>
     *
     * @param templateTokens 模板 tokens 列表（可能包含 placeholder）
     * @param inputTokens    輸入 tokens 列表（遮罩後的 tokens）
     * @param captures       遮罩捕獲列表，包含每個遮罩的原始值
     * @return 萃取出的參數列表，按位置順序排列；若長度不符或無參數則回傳空列表
     * @throws IllegalArgumentException 當任一參數為 null 時拋出
     */
    public List<ExtractedParameter> extract(
            List<String> templateTokens,
            List<String> inputTokens,
            List<MaskCapture> captures) {

        validateInputs(templateTokens, inputTokens, captures);

        // 長度不符時回傳空列表
        if (templateTokens.size() != inputTokens.size()) {
            return Collections.emptyList();
        }

        // 建立 MaskCapture 索引，按類型分組
        Map<String, List<MaskCapture>> capturesByType = buildCaptureIndex(captures);

        // 追蹤每個類型已使用的 capture 索引
        Map<String, Integer> typeUsageIndex = new HashMap<>();

        List<ExtractedParameter> result = new ArrayList<>();

        for (int i = 0; i < templateTokens.size(); i++) {
            String templateToken = templateTokens.get(i);
            String inputToken = inputTokens.get(i);

            // 檢查是否為 placeholder
            String placeholderType = extractPlaceholderType(templateToken);
            if (placeholderType == null) {
                // 不是 placeholder，跳過
                continue;
            }

            ExtractedParameter param;
            if (WILDCARD_TYPE.equals(placeholderType)) {
                // 通用萬用字元 <*>：直接從輸入 tokens 取得值
                param = createWildcardParameter(i, inputToken);
            } else {
                // 有型別的 placeholder：從 MaskCapture 取得原始值
                param = createTypedParameter(i, placeholderType, templateToken,
                        capturesByType, typeUsageIndex);
            }

            if (param != null) {
                result.add(param);
            }
        }

        return Collections.unmodifiableList(result);
    }

    /**
     * 驗證輸入參數。
     *
     * @param templateTokens 模板 tokens
     * @param inputTokens    輸入 tokens
     * @param captures       遮罩捕獲列表
     * @throws IllegalArgumentException 當任一參數為 null 時拋出
     */
    private void validateInputs(List<String> templateTokens,
                                List<String> inputTokens,
                                List<MaskCapture> captures) {
        if (templateTokens == null) {
            throw new IllegalArgumentException("templateTokens cannot be null");
        }
        if (inputTokens == null) {
            throw new IllegalArgumentException("inputTokens cannot be null");
        }
        if (captures == null) {
            throw new IllegalArgumentException("captures cannot be null");
        }
    }

    /**
     * 建立 MaskCapture 的索引，按類型分組。
     * <p>
     * 此方法將 captures 按照 maskType 分組，以便後續可以按順序取得相同類型的 capture。
     * </p>
     *
     * @param captures 遮罩捕獲列表
     * @return 按類型分組的 capture 映射
     */
    private Map<String, List<MaskCapture>> buildCaptureIndex(List<MaskCapture> captures) {
        Map<String, List<MaskCapture>> index = new HashMap<>();
        for (MaskCapture capture : captures) {
            index.computeIfAbsent(capture.maskType(), k -> new ArrayList<>()).add(capture);
        }
        return index;
    }

    /**
     * 從 token 中萃取 placeholder 類型。
     *
     * @param token 要檢查的 token
     * @return placeholder 類型（不含角括號），若不是 placeholder 則回傳 null
     */
    private String extractPlaceholderType(String token) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        Matcher matcher = PLACEHOLDER_PATTERN.matcher(token);
        if (matcher.matches()) {
            return matcher.group(1);
        }
        return null;
    }

    /**
     * 建立通用萬用字元參數。
     *
     * @param position   參數位置
     * @param inputToken 輸入 token（原始值）
     * @return 萃取的參數
     */
    private ExtractedParameter createWildcardParameter(int position, String inputToken) {
        return new ExtractedParameter(
                position,
                WILDCARD_TYPE,
                inputToken,
                Cluster.WILDCARD
        );
    }

    /**
     * 建立有型別的參數。
     *
     * @param position        參數位置
     * @param type            placeholder 類型
     * @param maskedValue     遮罩後的值（即 placeholder 字串）
     * @param capturesByType  按類型分組的 capture 映射
     * @param typeUsageIndex  各類型已使用的 capture 索引
     * @return 萃取的參數，若找不到對應的 capture 則回傳 null
     */
    private ExtractedParameter createTypedParameter(
            int position,
            String type,
            String maskedValue,
            Map<String, List<MaskCapture>> capturesByType,
            Map<String, Integer> typeUsageIndex) {

        List<MaskCapture> capturesForType = capturesByType.get(maskedValue);
        if (capturesForType == null || capturesForType.isEmpty()) {
            // 沒有對應的 capture，使用遮罩值作為原始值
            return new ExtractedParameter(position, type, maskedValue, maskedValue);
        }

        // 取得此類型下一個可用的 capture
        int usageIndex = typeUsageIndex.getOrDefault(maskedValue, 0);
        if (usageIndex >= capturesForType.size()) {
            // 已用完所有此類型的 capture，使用遮罩值作為原始值
            return new ExtractedParameter(position, type, maskedValue, maskedValue);
        }

        MaskCapture capture = capturesForType.get(usageIndex);
        typeUsageIndex.put(maskedValue, usageIndex + 1);

        return new ExtractedParameter(
                position,
                type,
                capture.originalValue(),
                maskedValue
        );
    }
}
