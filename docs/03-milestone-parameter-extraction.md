# Milestone 3: Parameter Extraction

## 目標

實作參數萃取功能，從日誌中提取被遮罩或泛化的變數值。

---

## 3.1 設計選項分析

### 方案 A：遮罩過程中捕獲 (推薦)

在遮罩階段直接記錄匹配到的原始值。

**優點：**
- 效能最佳，不需要額外的 regex 執行
- 實作相對簡單

**缺點：**
- 需要處理 token 邊界對齊
- 重複的 placeholder 需要小心處理

### 方案 B：從模板建立 regex 萃取

根據模板建立萃取用的 regex，再套用到原始日誌。

**優點：**
- 較接近 Drain3 的行為
- 可以處理複雜的 token 結構

**缺點：**
- 需要維護 regex 快取
- 執行時間較長

### 採用策略

**先實作方案 A**，後續有需要再新增方案 B 作為備選。

---

## 3.2 核心類別設計

### MaskCapture.java

```java
package com.cht.drain4j.extract;

/**
 * 單一遮罩捕獲結果
 */
public record MaskCapture(
    /** 遮罩類型 (如 "IP", "UUID", "NUM") */
    String maskType,
    
    /** 原始值 */
    String originalValue,
    
    /** 在原始字串中的起始位置 */
    int startIndex,
    
    /** 在原始字串中的結束位置 */
    int endIndex
) {}
```

### MaskResult.java

```java
package com.cht.drain4j.extract;

import java.util.List;

/**
 * 遮罩結果，包含遮罩後字串與捕獲的值
 */
public record MaskResult(
    /** 遮罩後的字串 */
    String maskedLine,
    
    /** 捕獲的所有遮罩值 (依出現順序) */
    List<MaskCapture> captures
) {
    public static MaskResult empty(String line) {
        return new MaskResult(line, List.of());
    }
}
```

### 更新 Masker 介面

```java
package com.cht.drain4j.mask;

import com.cht.drain4j.extract.MaskResult;

/**
 * 日誌遮罩器介面 (增強版)
 */
public interface Masker {
    
    /**
     * 對原始日誌行套用遮罩
     * @param raw 原始日誌
     * @return 遮罩後的日誌
     */
    String mask(String raw);
    
    /**
     * 對原始日誌行套用遮罩，並捕獲原始值
     * @param raw 原始日誌
     * @return 遮罩結果，包含遮罩後字串與捕獲值
     */
    MaskResult maskWithCapture(String raw);
    
    /**
     * 取得設定版本
     */
    String getVersion();
}
```

---

## 3.3 CapturingLogMasker 實作

```java
package com.cht.drain4j.mask;

import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.extract.MaskCapture;
import com.cht.drain4j.extract.MaskResult;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 支援參數捕獲的日誌遮罩器
 */
public class CapturingLogMasker implements Masker {
    
    private final String version;
    private final String prefix;
    private final String suffix;
    private final List<CompiledRule> compiledRules;
    
    private record CompiledRule(
        Pattern pattern, 
        String maskWith,
        String replacement
    ) {}
    
    public CapturingLogMasker(MaskConfig config) {
        this.version = config.version();
        this.prefix = config.prefix();
        this.suffix = config.suffix();
        this.compiledRules = new ArrayList<>();
        
        for (MaskRule rule : config.rules()) {
            Pattern pattern = Pattern.compile(rule.regexPattern());
            String replacement = prefix + rule.maskWith() + suffix;
            compiledRules.add(new CompiledRule(pattern, rule.maskWith(), replacement));
        }
    }
    
    @Override
    public String mask(String raw) {
        if (raw == null || raw.isEmpty()) {
            return raw;
        }
        
        String result = raw;
        for (CompiledRule rule : compiledRules) {
            result = rule.pattern().matcher(result).replaceAll(rule.replacement());
        }
        return result;
    }
    
    @Override
    public MaskResult maskWithCapture(String raw) {
        if (raw == null || raw.isEmpty()) {
            return MaskResult.empty(raw);
        }
        
        List<MaskCapture> allCaptures = new ArrayList<>();
        String current = raw;
        
        // 追蹤位置偏移 (因為替換會改變字串長度)
        int offset = 0;
        
        for (CompiledRule rule : compiledRules) {
            List<CaptureWithOffset> ruleCaptures = new ArrayList<>();
            Matcher matcher = rule.pattern().matcher(current);
            
            while (matcher.find()) {
                String originalValue = matcher.group();
                // 計算在原始字串中的位置
                int originalStart = matcher.start() + offset;
                int originalEnd = matcher.end() + offset;
                
                ruleCaptures.add(new CaptureWithOffset(
                    new MaskCapture(rule.maskWith(), originalValue, originalStart, originalEnd),
                    matcher.start(),
                    matcher.end()
                ));
            }
            
            // 從後往前替換，保持位置正確
            StringBuilder sb = new StringBuilder(current);
            for (int i = ruleCaptures.size() - 1; i >= 0; i--) {
                CaptureWithOffset cap = ruleCaptures.get(i);
                sb.replace(cap.matchStart, cap.matchEnd, rule.replacement());
                allCaptures.add(cap.capture);
            }
            current = sb.toString();
            
            // 更新偏移量 (每個替換改變的長度)
            for (CaptureWithOffset cap : ruleCaptures) {
                offset += rule.replacement().length() - (cap.matchEnd - cap.matchStart);
            }
        }
        
        // 按原始位置排序
        allCaptures.sort(Comparator.comparingInt(MaskCapture::startIndex));
        
        return new MaskResult(current, allCaptures);
    }
    
    private record CaptureWithOffset(
        MaskCapture capture,
        int matchStart,
        int matchEnd
    ) {}
    
    @Override
    public String getVersion() {
        return version;
    }
}
```

---

## 3.4 參數萃取器

### ParameterExtractor.java

```java
package com.cht.drain4j.extract;

import java.util.*;

/**
 * 參數萃取器：從模板與遮罩結果中萃取參數
 */
public class ParameterExtractor {
    
    public static final String WILDCARD = "<*>";
    
    /**
     * 萃取參數
     * 
     * @param templateTokens 模板 token 列表
     * @param inputTokens 輸入日誌的 token 列表 (遮罩後)
     * @param captures 遮罩過程中捕獲的值
     * @return 參數列表
     */
    public List<ExtractedParameter> extract(
            List<String> templateTokens,
            List<String> inputTokens,
            List<MaskCapture> captures) {
        
        if (templateTokens.size() != inputTokens.size()) {
            return List.of();
        }
        
        List<ExtractedParameter> parameters = new ArrayList<>();
        Map<String, Queue<MaskCapture>> capturesByType = groupCapturesByType(captures);
        
        for (int i = 0; i < templateTokens.size(); i++) {
            String templateToken = templateTokens.get(i);
            String inputToken = inputTokens.get(i);
            
            if (templateToken.equals(WILDCARD)) {
                // 通用萬用字元 - 直接使用輸入值
                parameters.add(new ExtractedParameter(
                    i, WILDCARD, inputToken, inputToken
                ));
            } else if (isTypedPlaceholder(templateToken)) {
                // 有型別的 placeholder (如 <IP>, <NUM>)
                String type = extractType(templateToken);
                Queue<MaskCapture> typeCaptures = capturesByType.get(type);
                
                if (typeCaptures != null && !typeCaptures.isEmpty()) {
                    MaskCapture capture = typeCaptures.poll();
                    parameters.add(new ExtractedParameter(
                        i, type, capture.originalValue(), inputToken
                    ));
                } else {
                    // 沒有對應的捕獲，使用輸入值
                    parameters.add(new ExtractedParameter(
                        i, type, inputToken, inputToken
                    ));
                }
            }
            // 非 placeholder 位置不萃取
        }
        
        return parameters;
    }
    
    private Map<String, Queue<MaskCapture>> groupCapturesByType(List<MaskCapture> captures) {
        Map<String, Queue<MaskCapture>> map = new HashMap<>();
        for (MaskCapture capture : captures) {
            map.computeIfAbsent(capture.maskType(), k -> new LinkedList<>())
               .add(capture);
        }
        return map;
    }
    
    private boolean isTypedPlaceholder(String token) {
        return token.startsWith("<") && token.endsWith(">") && !token.equals(WILDCARD);
    }
    
    private String extractType(String placeholder) {
        // "<IP>" -> "IP"
        return placeholder.substring(1, placeholder.length() - 1);
    }
}
```

### ExtractedParameter.java

```java
package com.cht.drain4j.extract;

/**
 * 萃取的參數
 */
public record ExtractedParameter(
    /** 在模板中的位置 (token index) */
    int position,
    
    /** 參數類型 (如 "IP", "NUM", "*") */
    String type,
    
    /** 原始值 (遮罩前) */
    String originalValue,
    
    /** 遮罩後的值 */
    String maskedValue
) {}
```

---

## 3.5 更新 ParseResult

```java
package com.cht.drain4j.model;

import com.cht.drain4j.extract.ExtractedParameter;
import java.util.List;

/**
 * 解析結果 (增強版)
 */
public record ParseResult(
    /** 叢集 ID */
    long clusterId,
    
    /** 模板字串 */
    String template,
    
    /** 遮罩後的日誌行 */
    String maskedLine,
    
    /** 萃取的參數 */
    List<ExtractedParameter> parameters,
    
    /** 與模板的相似度 (0.0 ~ 1.0) */
    double similarity,
    
    /** 使用的 mask 設定版本 */
    String maskVersion,
    
    /** 是否為新建立的叢集 */
    boolean isNewCluster
) {
    // Factory methods...
    
    /**
     * 取得參數的原始值列表 (簡化存取)
     */
    public List<String> getParameterValues() {
        return parameters.stream()
            .map(ExtractedParameter::originalValue)
            .toList();
    }
}
```

---

## 3.6 整合到 DrainEngine

### DrainEngine 更新片段

```java
// 新增欄位
private final ParameterExtractor parameterExtractor;

// 建構子
public DrainEngine(DrainConfig config, Masker masker, DrainMetrics metrics) {
    // ...
    this.parameterExtractor = new ParameterExtractor();
}

// 更新 parse 方法
@Override
public ParseResult parse(String rawLine) {
    // 1. 遮罩 (含捕獲)
    MaskResult maskResult = masker.maskWithCapture(rawLine);
    String maskedLine = maskResult.maskedLine();
    
    // 2. 分詞
    List<String> tokens = tokenizer.tokenize(maskedLine);
    if (tokens.isEmpty()) {
        return ParseResult.newCluster(0, "", maskedLine, masker.getVersion());
    }
    
    // 3. 樹狀搜尋 + 叢集匹配
    // ... (同之前)
    
    // 4. 萃取參數
    List<ExtractedParameter> parameters = parameterExtractor.extract(
        cluster.getTemplateTokens(),
        tokens,
        maskResult.captures()
    );
    
    // 5. 建立結果
    return new ParseResult(
        cluster.getId(),
        cluster.getTemplateString(),
        maskedLine,
        parameters,
        similarity,
        masker.getVersion(),
        isNewCluster
    );
}
```

---

## 3.7 單元測試

### ParameterExtractorTest.java

```java
package com.cht.drain4j.extract;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ParameterExtractorTest {
    
    private final ParameterExtractor extractor = new ParameterExtractor();
    
    @Test
    void testExtractTypedParameters() {
        List<String> template = List.of("Connection", "from", "<IP>", "port", "<NUM>");
        List<String> input = List.of("Connection", "from", "<IP>", "port", "<NUM>");
        List<MaskCapture> captures = List.of(
            new MaskCapture("IP", "192.168.1.1", 16, 27),
            new MaskCapture("NUM", "8080", 33, 37)
        );
        
        List<ExtractedParameter> params = extractor.extract(template, input, captures);
        
        assertEquals(2, params.size());
        assertEquals("192.168.1.1", params.get(0).originalValue());
        assertEquals("IP", params.get(0).type());
        assertEquals("8080", params.get(1).originalValue());
        assertEquals("NUM", params.get(1).type());
    }
    
    @Test
    void testExtractWildcardParameters() {
        List<String> template = List.of("User", "<*>", "logged", "in");
        List<String> input = List.of("User", "admin", "logged", "in");
        
        List<ExtractedParameter> params = extractor.extract(template, input, List.of());
        
        assertEquals(1, params.size());
        assertEquals("admin", params.get(0).originalValue());
        assertEquals("<*>", params.get(0).type());
    }
    
    @Test
    void testMixedParameters() {
        List<String> template = List.of("<*>", "connected", "from", "<IP>");
        List<String> input = List.of("server1", "connected", "from", "<IP>");
        List<MaskCapture> captures = List.of(
            new MaskCapture("IP", "10.0.0.1", 25, 33)
        );
        
        List<ExtractedParameter> params = extractor.extract(template, input, captures);
        
        assertEquals(2, params.size());
        assertEquals("server1", params.get(0).originalValue());
        assertEquals("10.0.0.1", params.get(1).originalValue());
    }
}
```

### CapturingLogMaskerTest.java

```java
package com.cht.drain4j.mask;

import com.cht.drain4j.config.*;
import com.cht.drain4j.extract.MaskResult;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CapturingLogMaskerTest {
    
    @Test
    void testMaskWithCapture() {
        MaskConfig config = new MaskConfig(
            "v1", "<", ">",
            List.of(
                new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
                new MaskRule("NUM", "\\b\\d+\\b")
            )
        );
        CapturingLogMasker masker = new CapturingLogMasker(config);
        
        MaskResult result = masker.maskWithCapture("Connection from 192.168.1.1 port 8080");
        
        assertEquals("Connection from <IP> port <NUM>", result.maskedLine());
        assertEquals(2, result.captures().size());
        assertEquals("192.168.1.1", result.captures().get(0).originalValue());
        assertEquals("IP", result.captures().get(0).maskType());
        assertEquals("8080", result.captures().get(1).originalValue());
        assertEquals("NUM", result.captures().get(1).maskType());
    }
    
    @Test
    void testMultipleSameType() {
        MaskConfig config = new MaskConfig(
            "v1", "<", ">",
            List.of(new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"))
        );
        CapturingLogMasker masker = new CapturingLogMasker(config);
        
        MaskResult result = masker.maskWithCapture("Forward from 192.168.1.1 to 10.0.0.1");
        
        assertEquals(2, result.captures().size());
        assertEquals("192.168.1.1", result.captures().get(0).originalValue());
        assertEquals("10.0.0.1", result.captures().get(1).originalValue());
    }
}
```

---

## 驗收標準

- [ ] 遮罩過程中正確捕獲原始值
- [ ] 參數萃取器正確處理有型別的 placeholder
- [ ] 參數萃取器正確處理通用萬用字元
- [ ] 多個相同類型的 placeholder 正確對應
- [ ] ParseResult 包含完整的參數資訊
- [ ] 所有測試通過
