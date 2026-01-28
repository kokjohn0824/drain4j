# Milestone 1: Core MVP

## 目標

建立 Drain4J 的核心功能，包含基本的日誌解析能力。

---

## 1.1 專案初始化

### 任務

- [ ] 建立 Maven/Gradle 專案結構
- [ ] 設定 Java 17+ 編譯目標
- [ ] 新增必要依賴 (Jackson for JSON, JUnit 5 for tests)

### 專案結構

```
drain4j/
├── pom.xml (or build.gradle)
├── src/
│   ├── main/java/com/cht/drain4j/
│   │   ├── api/
│   │   ├── config/
│   │   ├── core/
│   │   ├── mask/
│   │   ├── model/
│   │   └── internal/
│   └── test/java/com/cht/drain4j/
└── docs/
```

### pom.xml 範例

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0
         http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>com.cht</groupId>
    <artifactId>drain4j</artifactId>
    <version>0.1.0-SNAPSHOT</version>
    <packaging>jar</packaging>

    <properties>
        <maven.compiler.source>17</maven.compiler.source>
        <maven.compiler.target>17</maven.compiler.target>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <jackson.version>2.15.2</jackson.version>
        <junit.version>5.10.0</junit.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>com.fasterxml.jackson.core</groupId>
            <artifactId>jackson-databind</artifactId>
            <version>${jackson.version}</version>
        </dependency>
        <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <version>${junit.version}</version>
            <scope>test</scope>
        </dependency>
    </dependencies>
</project>
```

---

## 1.2 設定類別 (config package)

### DrainConfig.java

```java
package com.cht.drain4j.config;

/**
 * Drain 演算法參數設定
 */
public record DrainConfig(
    /** 樹的最大深度 (建議值: 4) */
    int maxDepth,
    
    /** 每個節點的最大子節點數 (建議值: 100) */
    int maxChildren,
    
    /** 相似度閾值 (建議值: 0.4-0.5) */
    double similarityThreshold,
    
    /** 最大叢集數量 (0 = 無限制) */
    int maxClusters,
    
    /** 是否將數字視為萬用字元 */
    boolean parameterizeDirect
) {
    public static final int DEFAULT_MAX_DEPTH = 4;
    public static final int DEFAULT_MAX_CHILDREN = 100;
    public static final double DEFAULT_SIMILARITY_THRESHOLD = 0.4;
    public static final int DEFAULT_MAX_CLUSTERS = 0;
    
    public static DrainConfig defaults() {
        return new DrainConfig(
            DEFAULT_MAX_DEPTH,
            DEFAULT_MAX_CHILDREN,
            DEFAULT_SIMILARITY_THRESHOLD,
            DEFAULT_MAX_CLUSTERS,
            true
        );
    }
    
    public DrainConfig {
        if (maxDepth < 2) throw new IllegalArgumentException("maxDepth must be >= 2");
        if (maxChildren < 1) throw new IllegalArgumentException("maxChildren must be >= 1");
        if (similarityThreshold < 0 || similarityThreshold > 1) {
            throw new IllegalArgumentException("similarityThreshold must be between 0 and 1");
        }
    }
}
```

### MaskConfig.java

```java
package com.cht.drain4j.config;

import java.util.List;

/**
 * 遮罩規則設定
 */
public record MaskConfig(
    /** 設定版本識別碼 */
    String version,
    
    /** 遮罩標記前綴 (預設: "<") */
    String prefix,
    
    /** 遮罩標記後綴 (預設: ">") */
    String suffix,
    
    /** 有序的遮罩規則列表 */
    List<MaskRule> rules
) {
    public static final String DEFAULT_PREFIX = "<";
    public static final String DEFAULT_SUFFIX = ">";
    
    public static MaskConfig empty() {
        return new MaskConfig("default", DEFAULT_PREFIX, DEFAULT_SUFFIX, List.of());
    }
    
    public MaskConfig {
        rules = List.copyOf(rules); // defensive copy
    }
}
```

### MaskRule.java

```java
package com.cht.drain4j.config;

/**
 * 單一遮罩規則
 */
public record MaskRule(
    /** 遮罩名稱 (如 "IP", "UUID", "NUM") */
    String maskWith,
    
    /** 正規表達式 pattern */
    String regexPattern
) {
    public MaskRule {
        if (maskWith == null || maskWith.isBlank()) {
            throw new IllegalArgumentException("maskWith cannot be blank");
        }
        if (regexPattern == null || regexPattern.isBlank()) {
            throw new IllegalArgumentException("regexPattern cannot be blank");
        }
    }
}
```

---

## 1.3 資料模型 (model package)

### Cluster.java

```java
package com.cht.drain4j.model;

import java.util.List;
import java.util.ArrayList;

/**
 * 日誌模板叢集
 */
public class Cluster {
    private final long id;
    private List<String> templateTokens;
    private long size;
    private long lastSeenEpochMillis;
    
    public Cluster(long id, List<String> templateTokens) {
        this.id = id;
        this.templateTokens = new ArrayList<>(templateTokens);
        this.size = 1;
        this.lastSeenEpochMillis = System.currentTimeMillis();
    }
    
    public long getId() { return id; }
    
    public List<String> getTemplateTokens() { 
        return List.copyOf(templateTokens); 
    }
    
    public String getTemplateString() {
        return String.join(" ", templateTokens);
    }
    
    public long getSize() { return size; }
    
    public long getLastSeenEpochMillis() { return lastSeenEpochMillis; }
    
    /**
     * 更新模板：將不匹配的位置替換為萬用字元
     */
    public void updateTemplate(List<String> tokens, String wildcard) {
        if (tokens.size() != templateTokens.size()) {
            throw new IllegalArgumentException("Token count mismatch");
        }
        for (int i = 0; i < templateTokens.size(); i++) {
            if (!templateTokens.get(i).equals(tokens.get(i))) {
                templateTokens.set(i, wildcard);
            }
        }
        size++;
        lastSeenEpochMillis = System.currentTimeMillis();
    }
    
    public void touch() {
        this.lastSeenEpochMillis = System.currentTimeMillis();
    }
}
```

### TreeNode.java

```java
package com.cht.drain4j.model;

import java.util.Map;
import java.util.HashMap;
import java.util.List;
import java.util.ArrayList;

/**
 * Drain 樹節點
 */
public class TreeNode {
    /** 特殊 key 用於數字/變數 token */
    public static final String WILDCARD_KEY = "<*>";
    
    private final Map<String, TreeNode> children;
    private final List<Cluster> clusters;
    
    public TreeNode() {
        this.children = new HashMap<>();
        this.clusters = new ArrayList<>();
    }
    
    public Map<String, TreeNode> getChildren() {
        return children;
    }
    
    public TreeNode getChild(String key) {
        return children.get(key);
    }
    
    public TreeNode getOrCreateChild(String key, int maxChildren) {
        return children.computeIfAbsent(key, k -> {
            if (children.size() >= maxChildren) {
                // 超過最大子節點數，使用 wildcard
                return children.get(WILDCARD_KEY);
            }
            return new TreeNode();
        });
    }
    
    public List<Cluster> getClusters() {
        return clusters;
    }
    
    public void addCluster(Cluster cluster) {
        clusters.add(cluster);
    }
}
```

### ParseResult.java

```java
package com.cht.drain4j.model;

import java.util.List;

/**
 * 解析結果
 */
public record ParseResult(
    /** 叢集 ID */
    long clusterId,
    
    /** 模板字串 */
    String template,
    
    /** 遮罩後的日誌行 */
    String maskedLine,
    
    /** 萃取的參數值 (optional) */
    List<String> parameters,
    
    /** 與模板的相似度 (0.0 ~ 1.0) */
    double similarity,
    
    /** 使用的 mask 設定版本 */
    String maskVersion,
    
    /** 是否為新建立的叢集 */
    boolean isNewCluster
) {
    public static ParseResult newCluster(
            long clusterId, String template, String maskedLine, String maskVersion) {
        return new ParseResult(
            clusterId, template, maskedLine, List.of(), 1.0, maskVersion, true);
    }
    
    public static ParseResult matched(
            long clusterId, String template, String maskedLine, 
            double similarity, String maskVersion) {
        return new ParseResult(
            clusterId, template, maskedLine, List.of(), similarity, maskVersion, false);
    }
}
```

---

## 1.4 遮罩器 (mask package)

### Masker.java (Interface)

```java
package com.cht.drain4j.mask;

/**
 * 日誌遮罩器介面
 */
public interface Masker {
    /**
     * 對原始日誌行套用遮罩
     * @param raw 原始日誌
     * @return 遮罩後的日誌
     */
    String mask(String raw);
    
    /**
     * 取得設定版本
     */
    String getVersion();
}
```

### LogMasker.java

```java
package com.cht.drain4j.mask;

import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;

import java.util.List;
import java.util.ArrayList;
import java.util.regex.Pattern;

/**
 * 基於正規表達式的日誌遮罩器
 */
public class LogMasker implements Masker {
    
    private final String version;
    private final String prefix;
    private final String suffix;
    private final List<CompiledRule> compiledRules;
    
    private record CompiledRule(Pattern pattern, String replacement) {}
    
    public LogMasker(MaskConfig config) {
        this.version = config.version();
        this.prefix = config.prefix();
        this.suffix = config.suffix();
        this.compiledRules = new ArrayList<>();
        
        for (MaskRule rule : config.rules()) {
            Pattern pattern = Pattern.compile(rule.regexPattern());
            String replacement = prefix + rule.maskWith() + suffix;
            compiledRules.add(new CompiledRule(pattern, replacement));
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
    public String getVersion() {
        return version;
    }
}
```

---

## 1.5 核心演算法 (core package)

### Tokenizer.java

```java
package com.cht.drain4j.core;

import java.util.Arrays;
import java.util.List;

/**
 * 日誌分詞器
 */
public class Tokenizer {
    
    private static final String WHITESPACE_REGEX = "\\s+";
    
    /**
     * 依空白切分日誌為 token 列表
     */
    public List<String> tokenize(String line) {
        if (line == null || line.isBlank()) {
            return List.of();
        }
        return Arrays.asList(line.trim().split(WHITESPACE_REGEX));
    }
}
```

### DrainParser.java (Interface)

```java
package com.cht.drain4j.core;

import com.cht.drain4j.model.ParseResult;

/**
 * Drain 解析器介面
 */
public interface DrainParser {
    
    /**
     * 解析單行日誌
     * @param rawLine 原始日誌行
     * @return 解析結果
     */
    ParseResult parse(String rawLine);
    
    /**
     * 取得目前叢集數量
     */
    int getClusterCount();
    
    /**
     * 重置解析器狀態
     */
    void reset();
}
```

### DrainEngine.java

```java
package com.cht.drain4j.core;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.*;

import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Drain 演算法核心實作
 */
public class DrainEngine implements DrainParser {
    
    public static final String WILDCARD = "<*>";
    
    private final DrainConfig config;
    private final Masker masker;
    private final Tokenizer tokenizer;
    
    // 樹狀結構: token長度 -> root node
    private final Map<Integer, TreeNode> lengthRoots;
    private final AtomicLong clusterIdGenerator;
    private int clusterCount;
    
    public DrainEngine(DrainConfig config, Masker masker) {
        this.config = config;
        this.masker = masker;
        this.tokenizer = new Tokenizer();
        this.lengthRoots = new HashMap<>();
        this.clusterIdGenerator = new AtomicLong(1);
        this.clusterCount = 0;
    }
    
    @Override
    public ParseResult parse(String rawLine) {
        // 1. 遮罩
        String maskedLine = masker.mask(rawLine);
        
        // 2. 分詞
        List<String> tokens = tokenizer.tokenize(maskedLine);
        if (tokens.isEmpty()) {
            return ParseResult.newCluster(0, "", maskedLine, masker.getVersion());
        }
        
        // 3. 取得對應長度的根節點
        TreeNode root = lengthRoots.computeIfAbsent(tokens.size(), k -> new TreeNode());
        
        // 4. 樹狀搜尋
        TreeNode leaf = treeSearch(root, tokens);
        
        // 5. 尋找最佳匹配叢集
        Cluster bestCluster = findBestCluster(leaf.getClusters(), tokens);
        
        if (bestCluster != null) {
            // 更新現有叢集
            bestCluster.updateTemplate(tokens, WILDCARD);
            double similarity = calculateSimilarity(tokens, bestCluster.getTemplateTokens());
            return ParseResult.matched(
                bestCluster.getId(),
                bestCluster.getTemplateString(),
                maskedLine,
                similarity,
                masker.getVersion()
            );
        } else {
            // 建立新叢集
            long newId = clusterIdGenerator.getAndIncrement();
            Cluster newCluster = new Cluster(newId, tokens);
            leaf.addCluster(newCluster);
            clusterCount++;
            
            return ParseResult.newCluster(
                newId,
                newCluster.getTemplateString(),
                maskedLine,
                masker.getVersion()
            );
        }
    }
    
    /**
     * 沿樹搜尋至葉節點
     */
    private TreeNode treeSearch(TreeNode root, List<String> tokens) {
        TreeNode current = root;
        int depth = Math.min(config.maxDepth() - 1, tokens.size());
        
        for (int i = 0; i < depth; i++) {
            String token = tokens.get(i);
            String key = getNodeKey(token);
            
            TreeNode child = current.getChild(key);
            if (child == null) {
                // 嘗試 wildcard 節點
                child = current.getChild(TreeNode.WILDCARD_KEY);
            }
            if (child == null) {
                // 建立新節點
                child = current.getOrCreateChild(key, config.maxChildren());
            }
            current = child;
        }
        return current;
    }
    
    /**
     * 決定 token 在樹中的 key
     */
    private String getNodeKey(String token) {
        if (config.parameterizeDirect() && isVariable(token)) {
            return TreeNode.WILDCARD_KEY;
        }
        return token;
    }
    
    /**
     * 判斷 token 是否為變數 (數字等)
     */
    private boolean isVariable(String token) {
        // 簡單判斷：全數字或包含 mask 標記
        return token.matches("\\d+") || 
               (token.startsWith("<") && token.endsWith(">"));
    }
    
    /**
     * 在候選叢集中尋找最佳匹配
     */
    private Cluster findBestCluster(List<Cluster> clusters, List<String> tokens) {
        Cluster bestMatch = null;
        double bestSimilarity = config.similarityThreshold();
        
        for (Cluster cluster : clusters) {
            List<String> templateTokens = cluster.getTemplateTokens();
            if (templateTokens.size() != tokens.size()) {
                continue;
            }
            
            double similarity = calculateSimilarity(tokens, templateTokens);
            if (similarity >= bestSimilarity) {
                bestSimilarity = similarity;
                bestMatch = cluster;
            }
        }
        return bestMatch;
    }
    
    /**
     * 計算相似度：匹配 token 數 / 總 token 數
     */
    private double calculateSimilarity(List<String> tokens, List<String> templateTokens) {
        if (tokens.size() != templateTokens.size()) {
            return 0.0;
        }
        
        int matchCount = 0;
        for (int i = 0; i < tokens.size(); i++) {
            String token = tokens.get(i);
            String templateToken = templateTokens.get(i);
            
            if (templateToken.equals(WILDCARD)) {
                // wildcard 總是匹配
                matchCount++;
            } else if (token.equals(templateToken)) {
                matchCount++;
            }
        }
        return (double) matchCount / tokens.size();
    }
    
    @Override
    public int getClusterCount() {
        return clusterCount;
    }
    
    @Override
    public void reset() {
        lengthRoots.clear();
        clusterIdGenerator.set(1);
        clusterCount = 0;
    }
}
```

---

## 1.6 單元測試

### DrainEngineTest.java

```java
package com.cht.drain4j.core;

import com.cht.drain4j.config.*;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.model.ParseResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DrainEngineTest {
    
    private DrainEngine engine;
    
    @BeforeEach
    void setUp() {
        DrainConfig drainConfig = DrainConfig.defaults();
        MaskConfig maskConfig = new MaskConfig(
            "v1",
            "<", ">",
            List.of(
                new MaskRule("IP", "\\b\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\b"),
                new MaskRule("NUM", "\\b\\d+\\b")
            )
        );
        LogMasker masker = new LogMasker(maskConfig);
        engine = new DrainEngine(drainConfig, masker);
    }
    
    @Test
    void testFirstLogCreatesNewCluster() {
        ParseResult result = engine.parse("Connection from 192.168.1.1 on port 8080");
        
        assertTrue(result.isNewCluster());
        assertEquals(1, result.clusterId());
        assertEquals(1, engine.getClusterCount());
    }
    
    @Test
    void testSimilarLogsMatchSameCluster() {
        engine.parse("Connection from 192.168.1.1 on port 8080");
        ParseResult result = engine.parse("Connection from 10.0.0.1 on port 443");
        
        assertFalse(result.isNewCluster());
        assertEquals(1, result.clusterId());
        assertEquals(1, engine.getClusterCount());
    }
    
    @Test
    void testDifferentLogsCreateDifferentClusters() {
        engine.parse("Connection from 192.168.1.1 on port 8080");
        ParseResult result = engine.parse("User login failed for admin");
        
        assertTrue(result.isNewCluster());
        assertEquals(2, result.clusterId());
        assertEquals(2, engine.getClusterCount());
    }
    
    @Test
    void testIdempotence() {
        String log = "Connection from 192.168.1.1 on port 8080";
        
        ParseResult r1 = engine.parse(log);
        ParseResult r2 = engine.parse(log);
        
        assertEquals(r1.clusterId(), r2.clusterId());
        assertEquals(1, engine.getClusterCount());
    }
    
    @Test
    void testTemplateGeneralization() {
        engine.parse("User 123 logged in from 192.168.1.1");
        ParseResult result = engine.parse("User 456 logged in from 10.0.0.2");
        
        // 模板應該被泛化
        assertTrue(result.template().contains("<NUM>") || result.template().contains("<*>"));
    }
}
```

---

## 驗收標準

- [ ] 專案可以成功編譯
- [ ] 基本日誌解析功能正常運作
- [ ] 相似日誌正確合併到同一叢集
- [ ] 不同日誌建立不同叢集
- [ ] 遮罩規則正確套用
- [ ] 所有單元測試通過
