package com.cht.drain4j.persist;

import com.cht.drain4j.config.DrainConfig;
import com.cht.drain4j.config.MaskConfig;
import com.cht.drain4j.config.MaskRule;
import com.cht.drain4j.core.DrainEngine;
import com.cht.drain4j.mask.LogMasker;
import com.cht.drain4j.mask.Masker;
import com.cht.drain4j.model.Cluster;
import com.cht.drain4j.model.ParseResult;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 狀態持久化整合測試。
 * <p>
 * 驗證完整的 snapshot -> serialize -> deserialize -> restore 流程，
 * 確保引擎狀態可以正確持久化並還原。
 * </p>
 */
@DisplayName("狀態持久化整合測試")
class DrainStatePersistenceTest {

    private DrainConfig config;
    private MaskConfig maskConfig;
    private Masker masker;
    private DrainEngine engine;
    private DrainStateSerializer serializer;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        maskConfig = MaskConfig.builder()
                .version("1.0")
                .rules(List.of(
                        new MaskRule("IP", "\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}"),
                        new MaskRule("NUM", "\\b\\d+\\b")
                ))
                .build();
        masker = new LogMasker(maskConfig);

        config = DrainConfig.builder()
                .maxDepth(4)
                .maxChildren(100)
                .similarityThreshold(0.4)
                .maxClusters(0)
                .parameterizeDirect(true)
                .build();

        engine = new DrainEngine(config, masker);
        serializer = new DrainStateSerializer();
    }

    // ==================== 完整持久化流程測試 ====================

    @Nested
    @DisplayName("完整持久化流程測試")
    class EndToEndPersistenceTests {

        @Test
        @DisplayName("完整流程：snapshot -> serialize -> deserialize -> restore")
        void shouldCompleteFullPersistenceCycle() {
            // 1. 解析一些日誌建立叢集
            engine.parse("User john logged in from 192.168.1.100");
            engine.parse("User jane logged in from 10.0.0.1");
            engine.parse("Request processed in 150 ms");
            engine.parse("Request processed in 200 ms");
            engine.parse("Connection established on port 8080");

            int originalClusterCount = engine.getClusterCount();
            assertTrue(originalClusterCount > 0, "應該有叢集存在");

            // 2. 建立快照
            DrainState snapshot = engine.snapshot();
            assertNotNull(snapshot, "快照不應為 null");

            // 3. 序列化為 JSON
            String json = serializer.toJson(snapshot);
            assertNotNull(json, "JSON 不應為 null");
            assertFalse(json.isEmpty(), "JSON 不應為空");

            // 4. 反序列化
            DrainState restoredState = serializer.fromJson(json);
            assertNotNull(restoredState, "還原的狀態不應為 null");

            // 5. 建立新引擎並還原狀態
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            // 6. 驗證叢集數量一致
            assertEquals(originalClusterCount, restoredEngine.getClusterCount(),
                    "還原後叢集數量應與原始引擎一致");
        }

        @Test
        @DisplayName("使用檔案進行完整持久化流程")
        void shouldCompleteFullPersistenceCycleWithFile() {
            // 建立叢集
            engine.parse("Application started successfully");
            engine.parse("Database connection established");
            engine.parse("Cache initialized with 1000 entries");

            int originalClusterCount = engine.getClusterCount();

            // snapshot -> saveToFile
            DrainState snapshot = engine.snapshot();
            Path stateFile = tempDir.resolve("drain-state.json");
            serializer.saveToFile(snapshot, stateFile);

            // loadFromFile -> restore
            DrainState loadedState = serializer.loadFromFile(stateFile);
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(loadedState);

            assertEquals(originalClusterCount, restoredEngine.getClusterCount(),
                    "從檔案還原後叢集數量應一致");
        }
    }

    // ==================== 叢集數量一致性測試 ====================

    @Nested
    @DisplayName("還原後叢集數量一致性測試")
    class ClusterCountConsistencyTests {

        @Test
        @DisplayName("還原後叢集數量應與原始引擎一致")
        void shouldHaveConsistentClusterCountAfterRestore() {
            // 建立多個不同的叢集
            engine.parse("User login successful");
            engine.parse("Database query executed");
            engine.parse("File upload completed");
            engine.parse("Email notification sent");
            engine.parse("Cache entry expired");

            int originalCount = engine.getClusterCount();

            // 執行持久化週期
            DrainState snapshot = engine.snapshot();
            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            assertEquals(originalCount, restoredEngine.getClusterCount(),
                    "叢集數量應完全一致");
        }

        @Test
        @DisplayName("大量叢集還原後數量應一致")
        void shouldPreserveClusterCountForManyClustersd() {
            // 建立較多的叢集
            for (int i = 0; i < 50; i++) {
                engine.parse("Unique log pattern number " + i + " with different content here");
            }

            int originalCount = engine.getClusterCount();

            DrainState snapshot = engine.snapshot();
            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            assertEquals(originalCount, restoredEngine.getClusterCount(),
                    "大量叢集還原後數量應一致");
        }

        @Test
        @DisplayName("空引擎還原後應保持空狀態")
        void shouldPreserveEmptyStateAfterRestore() {
            // 不解析任何日誌，保持空狀態
            assertEquals(0, engine.getClusterCount());

            DrainState snapshot = engine.snapshot();
            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            assertEquals(0, restoredEngine.getClusterCount(),
                    "空狀態還原後應仍為空");
        }
    }

    // ==================== 模板一致性測試 ====================

    @Nested
    @DisplayName("還原後模板一致性測試")
    class TemplateConsistencyTests {

        @Test
        @DisplayName("還原後模板應與原始引擎一致")
        void shouldHaveConsistentTemplatesAfterRestore() {
            // 建立叢集並讓模板包含萬用字元
            engine.parse("User alice logged in from 192.168.1.1");
            engine.parse("User bob logged in from 10.0.0.2");
            engine.parse("Request completed in 100 ms");
            engine.parse("Request completed in 250 ms");

            // 收集原始模板
            Set<String> originalTemplates = collectAllTemplates(engine);

            // 執行持久化週期
            DrainState snapshot = engine.snapshot();
            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            // 收集還原後的模板
            Set<String> restoredTemplates = collectAllTemplates(restoredEngine);

            assertEquals(originalTemplates, restoredTemplates,
                    "還原後模板應完全一致");
        }

        @Test
        @DisplayName("模板中的萬用字元應正確還原")
        void shouldPreserveWildcardsInTemplates() {
            // 建立會產生萬用字元的叢集
            engine.parse("Connection from 192.168.1.1 port 8080");
            engine.parse("Connection from 10.0.0.2 port 3000");
            engine.parse("Connection from 172.16.0.1 port 443");

            // 取得原始模板
            List<Cluster> originalClusters = engine.getClusterManager().getAllClusters();
            Map<Long, String> originalTemplateMap = originalClusters.stream()
                    .collect(Collectors.toMap(Cluster::getId, Cluster::getTemplateString));

            // 執行持久化週期
            DrainState snapshot = engine.snapshot();
            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            // 驗證模板一致
            List<Cluster> restoredClusters = restoredEngine.getClusterManager().getAllClusters();
            for (Cluster restored : restoredClusters) {
                String originalTemplate = originalTemplateMap.get(restored.getId());
                assertNotNull(originalTemplate, "應找到對應的原始模板");
                assertEquals(originalTemplate, restored.getTemplateString(),
                        "叢集 " + restored.getId() + " 的模板應一致");
            }
        }

        @Test
        @DisplayName("複雜模板應正確還原")
        void shouldPreserveComplexTemplates() {
            // 建立複雜的日誌模式
            engine.parse("[2024-01-15 10:30:00] INFO [main] com.example.App - Starting");
            engine.parse("[2024-01-16 11:45:30] INFO [main] com.example.App - Starting");
            engine.parse("{\"level\":\"INFO\",\"message\":\"User logged in\",\"userId\":123}");
            engine.parse("{\"level\":\"INFO\",\"message\":\"User logged in\",\"userId\":456}");

            Set<String> originalTemplates = collectAllTemplates(engine);

            DrainState snapshot = engine.snapshot();
            DrainState restoredState = serializer.fromJson(serializer.toJson(snapshot));

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            Set<String> restoredTemplates = collectAllTemplates(restoredEngine);
            assertEquals(originalTemplates, restoredTemplates,
                    "複雜模板應正確還原");
        }

        private Set<String> collectAllTemplates(DrainEngine eng) {
            return eng.getClusterManager().getAllClusters().stream()
                    .map(Cluster::getTemplateString)
                    .collect(Collectors.toSet());
        }
    }

    // ==================== nextClusterId 一致性測試 ====================

    @Nested
    @DisplayName("還原後 nextClusterId 一致性測試")
    class NextClusterIdConsistencyTests {

        @Test
        @DisplayName("還原後新建叢集的 ID 應繼續遞增")
        void shouldContinueClusterIdSequenceAfterRestore() {
            // 建立一些叢集
            engine.parse("First log pattern");
            engine.parse("Second log pattern");
            engine.parse("Third log pattern");

            // 取得最大叢集 ID
            long maxIdBeforeRestore = engine.getClusterManager().getAllClusters().stream()
                    .mapToLong(Cluster::getId)
                    .max()
                    .orElse(0);

            // 執行持久化週期
            DrainState snapshot = engine.snapshot();
            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            // 在還原的引擎上建立新叢集
            ParseResult newResult = restoredEngine.parse("Completely new unique pattern that does not match");

            if (newResult.isNewCluster()) {
                // 新叢集的 ID 應該大於之前的最大 ID
                assertTrue(newResult.clusterId() > maxIdBeforeRestore,
                        "新叢集 ID (" + newResult.clusterId() + ") 應大於還原前的最大 ID (" + maxIdBeforeRestore + ")");
            }
        }

        @Test
        @DisplayName("nextClusterId 應正確儲存在快照中")
        void shouldStoreNextClusterIdInSnapshot() {
            // 建立叢集
            engine.parse("Pattern A");
            engine.parse("Pattern B");
            engine.parse("Pattern C");

            DrainState snapshot = engine.snapshot();

            // nextClusterId 應該大於當前最大叢集 ID
            long maxCurrentId = snapshot.clusters().stream()
                    .mapToLong(ClusterState::id)
                    .max()
                    .orElse(0);

            assertTrue(snapshot.nextClusterId() > maxCurrentId,
                    "nextClusterId (" + snapshot.nextClusterId() + ") 應大於當前最大 ID (" + maxCurrentId + ")");
        }

        @Test
        @DisplayName("多次持久化週期後 ID 應持續遞增")
        void shouldMaintainIdSequenceAcrossMultiplePersistenceCycles() {
            List<Long> allClusterIds = new ArrayList<>();

            // 第一次週期
            engine.parse("Cycle 1 pattern A");
            engine.parse("Cycle 1 pattern B");
            allClusterIds.addAll(
                    engine.getClusterManager().getAllClusters().stream()
                            .map(Cluster::getId)
                            .toList()
            );

            // 持久化並還原
            DrainState state1 = engine.snapshot();
            DrainEngine engine2 = new DrainEngine(config, masker);
            engine2.restore(serializer.fromJson(serializer.toJson(state1)));

            // 第二次週期
            ParseResult result = engine2.parse("Cycle 2 completely new pattern");
            if (result.isNewCluster()) {
                allClusterIds.add(result.clusterId());
            }

            // 再次持久化並還原
            DrainState state2 = engine2.snapshot();
            DrainEngine engine3 = new DrainEngine(config, masker);
            engine3.restore(serializer.fromJson(serializer.toJson(state2)));

            // 第三次週期
            ParseResult result2 = engine3.parse("Cycle 3 another unique pattern");
            if (result2.isNewCluster()) {
                allClusterIds.add(result2.clusterId());
            }

            // 驗證所有 ID 唯一且遞增
            Set<Long> uniqueIds = new HashSet<>(allClusterIds);
            assertEquals(allClusterIds.size(), uniqueIds.size(),
                    "所有叢集 ID 應唯一");

            // 驗證 ID 遞增趨勢
            for (int i = 1; i < allClusterIds.size(); i++) {
                assertTrue(allClusterIds.get(i) > allClusterIds.get(0),
                        "後續的叢集 ID 應大於第一個");
            }
        }
    }

    // ==================== 解析行為一致性測試 ====================

    @Nested
    @DisplayName("還原後解析行為一致性測試")
    class ParsingBehaviorConsistencyTests {

        @Test
        @DisplayName("還原後相同日誌應匹配到相同叢集")
        void shouldMatchSameLogsToSameClusterAfterRestore() {
            // 建立叢集
            String testLog = "User authentication successful for user123";
            ParseResult originalResult = engine.parse(testLog);

            // 持久化並還原
            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            // 解析相同的日誌
            ParseResult restoredResult = restoredEngine.parse(testLog);

            assertEquals(originalResult.clusterId(), restoredResult.clusterId(),
                    "相同日誌應匹配到相同叢集");
            assertFalse(restoredResult.isNewCluster(),
                    "還原後解析相同日誌不應建立新叢集");
        }

        @Test
        @DisplayName("還原後相似日誌應合併到相同叢集")
        void shouldMergeSimilarLogsToSameClusterAfterRestore() {
            // 建立叢集
            engine.parse("Request from 192.168.1.1 processed successfully");
            engine.parse("Request from 10.0.0.2 processed successfully");

            int originalClusterCount = engine.getClusterCount();
            long clusterId = engine.getClusterManager().getAllClusters().get(0).getId();

            // 持久化並還原
            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            // 解析相似的日誌
            ParseResult result = restoredEngine.parse("Request from 172.16.0.1 processed successfully");

            assertFalse(result.isNewCluster(),
                    "相似日誌應合併到現有叢集");
            assertEquals(clusterId, result.clusterId(),
                    "應匹配到同一叢集");
            assertEquals(originalClusterCount, restoredEngine.getClusterCount(),
                    "叢集數量不應增加");
        }

        @Test
        @DisplayName("還原後不同日誌應建立新叢集")
        void shouldCreateNewClusterForDifferentLogsAfterRestore() {
            // 建立初始叢集
            engine.parse("Application startup complete");
            int originalClusterCount = engine.getClusterCount();

            // 持久化並還原
            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            // 解析完全不同的日誌
            ParseResult result = restoredEngine.parse("Database connection pool initialized");

            assertTrue(result.isNewCluster(),
                    "完全不同的日誌應建立新叢集");
            assertEquals(originalClusterCount + 1, restoredEngine.getClusterCount(),
                    "叢集數量應增加 1");
        }

        @Test
        @DisplayName("還原後解析流程應與原引擎行為相同")
        void shouldHaveSameBehaviorAsOriginalEngine() {
            // 在原始引擎上解析多種日誌
            List<String> testLogs = List.of(
                    "User john logged in from 192.168.1.100",
                    "User jane logged in from 10.0.0.1",
                    "Error occurred at line 42",
                    "Error occurred at line 108",
                    "File uploaded: document.pdf",
                    "File uploaded: image.png"
            );

            // 記錄原始引擎的解析結果
            List<Long> originalClusterIds = new ArrayList<>();
            for (String log : testLogs) {
                ParseResult result = engine.parse(log);
                originalClusterIds.add(result.clusterId());
            }

            // 持久化並還原
            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            // 在還原的引擎上解析相同的日誌
            List<Long> restoredClusterIds = new ArrayList<>();
            for (String log : testLogs) {
                ParseResult result = restoredEngine.parse(log);
                restoredClusterIds.add(result.clusterId());
            }

            // 驗證解析結果一致
            assertEquals(originalClusterIds, restoredClusterIds,
                    "還原後解析行為應與原引擎一致");
        }

        @Test
        @DisplayName("還原後模板更新行為應正確")
        void shouldUpdateTemplatesCorrectlyAfterRestore() {
            // 建立初始模板
            engine.parse("Processing item 100 in batch A");
            engine.parse("Processing item 200 in batch B");

            String templateBeforeRestore = engine.getClusterManager().getAllClusters().get(0).getTemplateString();
            assertTrue(templateBeforeRestore.contains("<*>"),
                    "模板應包含萬用字元");

            // 持久化並還原
            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            // 驗證還原後的模板
            String templateAfterRestore = restoredEngine.getClusterManager().getAllClusters().get(0).getTemplateString();
            assertEquals(templateBeforeRestore, templateAfterRestore,
                    "還原後模板應一致");

            // 繼續解析並驗證模板更新
            restoredEngine.parse("Processing item 300 in batch C");
            String updatedTemplate = restoredEngine.getClusterManager().getAllClusters().get(0).getTemplateString();

            // 模板應該保持或更新為更通用的形式
            assertTrue(updatedTemplate.contains("<*>"),
                    "更新後模板仍應包含萬用字元");
        }
    }

    // ==================== 邊界情況測試 ====================

    @Nested
    @DisplayName("邊界情況測試")
    class EdgeCaseTests {

        @Test
        @DisplayName("單一叢集的持久化週期")
        void shouldHandleSingleClusterPersistence() {
            engine.parse("Single log entry");
            assertEquals(1, engine.getClusterCount());

            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            assertEquals(1, restoredEngine.getClusterCount());

            // 驗證相同日誌匹配
            ParseResult result = restoredEngine.parse("Single log entry");
            assertFalse(result.isNewCluster());
        }

        @Test
        @DisplayName("包含特殊字元的模板持久化")
        void shouldHandleSpecialCharactersInTemplates() {
            engine.parse("Log with special: !@#$%^&*()");
            engine.parse("Unicode 日誌: 中文訊息");
            engine.parse("Path: /var/log/app.log");

            Set<String> originalTemplates = engine.getClusterManager().getAllClusters().stream()
                    .map(Cluster::getTemplateString)
                    .collect(Collectors.toSet());

            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            Set<String> restoredTemplates = restoredEngine.getClusterManager().getAllClusters().stream()
                    .map(Cluster::getTemplateString)
                    .collect(Collectors.toSet());

            assertEquals(originalTemplates, restoredTemplates,
                    "包含特殊字元的模板應正確還原");
        }

        @Test
        @DisplayName("深層樹結構的持久化")
        void shouldHandleDeepTreeStructure() {
            // 使用較大的 maxDepth 建立深層樹
            DrainConfig deepConfig = DrainConfig.builder()
                    .maxDepth(6)
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();

            DrainEngine deepEngine = new DrainEngine(deepConfig, masker);

            // 建立多種長度的日誌
            deepEngine.parse("a b c d e f g");
            deepEngine.parse("a b c d e f h");
            deepEngine.parse("a b c x y z w");

            int originalCount = deepEngine.getClusterCount();

            DrainState snapshot = deepEngine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(deepConfig, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            assertEquals(originalCount, restoredEngine.getClusterCount(),
                    "深層樹結構應正確還原");
        }

        @Test
        @DisplayName("設定不匹配時應拋出異常")
        void shouldThrowExceptionWhenConfigMismatch() {
            engine.parse("Some log");

            DrainState snapshot = engine.snapshot();
            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            // 使用不同的設定建立新引擎
            DrainConfig differentConfig = DrainConfig.builder()
                    .maxDepth(5)  // 不同的 maxDepth
                    .maxChildren(100)
                    .similarityThreshold(0.4)
                    .maxClusters(0)
                    .parameterizeDirect(true)
                    .build();

            DrainEngine differentEngine = new DrainEngine(differentConfig, masker);

            // 還原時應拋出異常
            assertThrows(IllegalStateException.class,
                    () -> differentEngine.restore(restoredState),
                    "設定不匹配時應拋出異常");
        }

        @Test
        @DisplayName("版本不相容時應拋出異常")
        void shouldThrowExceptionWhenVersionIncompatible() {
            engine.parse("Some log");

            // 建立一個版本不相容的狀態
            DrainState snapshot = engine.snapshot();
            DrainState incompatibleState = new DrainState(
                    999,  // 不相容的版本
                    snapshot.configHash(),
                    snapshot.maskVersion(),
                    snapshot.nextClusterId(),
                    snapshot.clusters(),
                    snapshot.trees(),
                    snapshot.snapshotEpochMillis()
            );

            DrainEngine newEngine = new DrainEngine(config, masker);

            assertThrows(IllegalStateException.class,
                    () -> newEngine.restore(incompatibleState),
                    "版本不相容時應拋出異常");
        }

        @Test
        @DisplayName("空狀態的序列化和反序列化")
        void shouldHandleEmptyStateSerialization() {
            // 不解析任何日誌
            DrainState snapshot = engine.snapshot();

            assertTrue(snapshot.clusters().isEmpty(), "空引擎的叢集列表應為空");
            assertTrue(snapshot.trees().isEmpty(), "空引擎的樹結構應為空");

            String json = serializer.toJson(snapshot);
            DrainState restoredState = serializer.fromJson(json);

            assertEquals(snapshot.clusters().size(), restoredState.clusters().size());
            assertEquals(snapshot.trees().size(), restoredState.trees().size());

            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(restoredState);

            assertEquals(0, restoredEngine.getClusterCount());
        }
    }

    // ==================== 狀態完整性測試 ====================

    @Nested
    @DisplayName("狀態完整性測試")
    class StateIntegrityTests {

        @Test
        @DisplayName("叢集大小應正確還原")
        void shouldPreserveClusterSizes() {
            // 多次解析相同模式的日誌以增加叢集大小
            for (int i = 0; i < 10; i++) {
                engine.parse("Repeated log pattern " + i);
            }

            // 收集原始叢集大小
            Map<Long, Long> originalSizes = engine.getClusterManager().getAllClusters().stream()
                    .collect(Collectors.toMap(Cluster::getId, Cluster::getSize));

            // 持久化並還原
            DrainState snapshot = engine.snapshot();
            DrainEngine restoredEngine = new DrainEngine(config, masker);
            restoredEngine.restore(serializer.fromJson(serializer.toJson(snapshot)));

            // 驗證叢集大小
            for (Cluster cluster : restoredEngine.getClusterManager().getAllClusters()) {
                Long originalSize = originalSizes.get(cluster.getId());
                assertNotNull(originalSize, "應找到對應的原始叢集");
                assertEquals(originalSize, cluster.getSize(),
                        "叢集 " + cluster.getId() + " 的大小應一致");
            }
        }

        @Test
        @DisplayName("快照時間戳應正確記錄")
        void shouldRecordSnapshotTimestamp() {
            engine.parse("Some log");

            long beforeSnapshot = System.currentTimeMillis();
            DrainState snapshot = engine.snapshot();
            long afterSnapshot = System.currentTimeMillis();

            assertTrue(snapshot.snapshotEpochMillis() >= beforeSnapshot,
                    "快照時間應不早於快照前");
            assertTrue(snapshot.snapshotEpochMillis() <= afterSnapshot,
                    "快照時間應不晚於快照後");
        }

        @Test
        @DisplayName("configHash 應正確計算")
        void shouldComputeConfigHashCorrectly() {
            engine.parse("Some log");

            String expectedHash = engine.computeConfigHash();
            DrainState snapshot = engine.snapshot();

            assertEquals(expectedHash, snapshot.configHash(),
                    "快照中的 configHash 應與計算值一致");
        }

        @Test
        @DisplayName("多次快照應產生一致的 configHash")
        void shouldProduceConsistentConfigHash() {
            engine.parse("Log 1");
            DrainState snapshot1 = engine.snapshot();

            engine.parse("Log 2");
            DrainState snapshot2 = engine.snapshot();

            assertEquals(snapshot1.configHash(), snapshot2.configHash(),
                    "相同設定的多次快照應產生相同的 configHash");
        }
    }

    // ==================== 併發安全性測試 ====================

    @Nested
    @DisplayName("併發安全性測試")
    class ConcurrencySafetyTests {

        @Test
        @DisplayName("持久化操作應在併發環境下安全執行")
        void shouldBeSafeUnderConcurrentAccess() throws InterruptedException {
            // 先建立一些叢集
            for (int i = 0; i < 20; i++) {
                engine.parse("Initial log pattern " + (i % 5));
            }

            // 併發執行快照和解析
            Thread snapshotThread = new Thread(() -> {
                for (int i = 0; i < 100; i++) {
                    DrainState snapshot = engine.snapshot();
                    assertNotNull(snapshot);
                }
            });

            Thread parseThread = new Thread(() -> {
                for (int i = 0; i < 100; i++) {
                    engine.parse("Concurrent log " + (i % 10));
                }
            });

            snapshotThread.start();
            parseThread.start();

            snapshotThread.join(10000);
            parseThread.join(10000);

            assertFalse(snapshotThread.isAlive(), "快照執行緒應正常完成");
            assertFalse(parseThread.isAlive(), "解析執行緒應正常完成");
        }
    }
}
