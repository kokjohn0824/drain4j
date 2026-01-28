package com.cht.drain4j.persist;

import com.cht.drain4j.persist.DrainStateSerializer.DrainSerializationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DrainStateSerializer 的單元測試。
 */
class DrainStateSerializerTest {

    private DrainStateSerializer serializer;
    private DrainState sampleState;

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() {
        serializer = new DrainStateSerializer();
        
        List<ClusterState> clusters = List.of(
            new ClusterState(1L, Arrays.asList("User", "<*>", "logged", "in"), 100L, 1704067200000L),
            new ClusterState(2L, Arrays.asList("Error", "occurred", "at", "<*>"), 50L, 1704067300000L)
        );
        
        TreeNodeState childNode = new TreeNodeState(Map.of(), List.of(1L));
        TreeNodeState rootNode = new TreeNodeState(Map.of("User", childNode), List.of());
        
        Map<Integer, TreeNodeState> trees = Map.of(
            4, rootNode
        );
        
        sampleState = new DrainState(
            1,
            "config-hash-abc123",
            2,
            3L,
            clusters,
            trees,
            1704067400000L
        );
    }

    // === toJson() 測試 ===

    @Test
    void toJson_shouldSerializeStateToJson() {
        String json = serializer.toJson(sampleState);

        assertNotNull(json);
        assertTrue(json.contains("\"version\" : 1"));
        assertTrue(json.contains("\"configHash\" : \"config-hash-abc123\""));
        assertTrue(json.contains("\"maskVersion\" : 2"));
        assertTrue(json.contains("\"nextClusterId\" : 3"));
        assertTrue(json.contains("\"snapshotEpochMillis\" : 1704067400000"));
    }

    @Test
    void toJson_shouldProduceIndentedOutput() {
        String json = serializer.toJson(sampleState);

        // 檢查有縮排格式（包含換行和空白）
        assertTrue(json.contains("\n"));
        assertTrue(json.contains("  ")); // 縮排
    }

    @Test
    void toJson_shouldIncludeClusters() {
        String json = serializer.toJson(sampleState);

        assertTrue(json.contains("\"clusters\""));
        assertTrue(json.contains("\"templateTokens\""));
        assertTrue(json.contains("User"));
        assertTrue(json.contains("<*>"));
    }

    @Test
    void toJson_shouldIncludeTrees() {
        String json = serializer.toJson(sampleState);

        assertTrue(json.contains("\"trees\""));
        assertTrue(json.contains("\"children\""));
        assertTrue(json.contains("\"clusterIds\""));
    }

    @Test
    void toJson_shouldThrowExceptionWhenStateIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.toJson(null)
        );
        assertEquals("state cannot be null", exception.getMessage());
    }

    // === fromJson() 測試 ===

    @Test
    void fromJson_shouldDeserializeJsonToState() {
        String json = serializer.toJson(sampleState);

        DrainState result = serializer.fromJson(json);

        assertEquals(sampleState.version(), result.version());
        assertEquals(sampleState.configHash(), result.configHash());
        assertEquals(sampleState.maskVersion(), result.maskVersion());
        assertEquals(sampleState.nextClusterId(), result.nextClusterId());
        assertEquals(sampleState.snapshotEpochMillis(), result.snapshotEpochMillis());
        assertEquals(sampleState.clusters().size(), result.clusters().size());
    }

    @Test
    void fromJson_shouldPreserveClusterData() {
        String json = serializer.toJson(sampleState);

        DrainState result = serializer.fromJson(json);

        ClusterState originalCluster = sampleState.clusters().get(0);
        ClusterState resultCluster = result.clusters().get(0);
        
        assertEquals(originalCluster.id(), resultCluster.id());
        assertEquals(originalCluster.templateTokens(), resultCluster.templateTokens());
        assertEquals(originalCluster.size(), resultCluster.size());
        assertEquals(originalCluster.lastSeenEpochMillis(), resultCluster.lastSeenEpochMillis());
    }

    @Test
    void fromJson_shouldThrowExceptionWhenJsonIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.fromJson(null)
        );
        assertEquals("json cannot be null or blank", exception.getMessage());
    }

    @Test
    void fromJson_shouldThrowExceptionWhenJsonIsBlank() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.fromJson("   ")
        );
        assertEquals("json cannot be null or blank", exception.getMessage());
    }

    @Test
    void fromJson_shouldThrowExceptionWhenJsonIsEmpty() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.fromJson("")
        );
        assertEquals("json cannot be null or blank", exception.getMessage());
    }

    @Test
    void fromJson_shouldThrowExceptionWhenJsonIsInvalid() {
        assertThrows(
            DrainSerializationException.class,
            () -> serializer.fromJson("invalid json")
        );
    }

    // === saveToFile() 和 loadFromFile() 測試 ===

    @Test
    void saveToFile_shouldWriteStateToFile() throws IOException {
        Path file = tempDir.resolve("drain-state.json");

        serializer.saveToFile(sampleState, file);

        assertTrue(Files.exists(file));
        String content = Files.readString(file);
        assertTrue(content.contains("\"version\" : 1"));
        assertTrue(content.contains("\"configHash\" : \"config-hash-abc123\""));
    }

    @Test
    void loadFromFile_shouldReadStateFromFile() {
        Path file = tempDir.resolve("drain-state.json");
        serializer.saveToFile(sampleState, file);

        DrainState result = serializer.loadFromFile(file);

        assertEquals(sampleState.version(), result.version());
        assertEquals(sampleState.configHash(), result.configHash());
        assertEquals(sampleState.clusters().size(), result.clusters().size());
    }

    @Test
    void saveToFile_shouldThrowExceptionWhenStateIsNull() {
        Path file = tempDir.resolve("drain-state.json");

        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.saveToFile(null, file)
        );
        assertEquals("state cannot be null", exception.getMessage());
    }

    @Test
    void saveToFile_shouldThrowExceptionWhenPathIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.saveToFile(sampleState, null)
        );
        assertEquals("path cannot be null", exception.getMessage());
    }

    @Test
    void loadFromFile_shouldThrowExceptionWhenPathIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.loadFromFile(null)
        );
        assertEquals("path cannot be null", exception.getMessage());
    }

    @Test
    void loadFromFile_shouldThrowExceptionWhenFileDoesNotExist() {
        Path nonExistentFile = tempDir.resolve("non-existent.json");

        DrainSerializationException exception = assertThrows(
            DrainSerializationException.class,
            () -> serializer.loadFromFile(nonExistentFile)
        );
        assertTrue(exception.getMessage().contains("File does not exist"));
    }

    @Test
    void loadFromFile_shouldThrowExceptionWhenFileIsInvalid() throws IOException {
        Path invalidFile = tempDir.resolve("invalid.json");
        Files.writeString(invalidFile, "not valid json");

        assertThrows(
            DrainSerializationException.class,
            () -> serializer.loadFromFile(invalidFile)
        );
    }

    // === saveTo() 和 loadFrom() 測試 ===

    @Test
    void saveTo_shouldWriteStateToOutputStream() {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        serializer.saveTo(sampleState, outputStream);

        String content = outputStream.toString(StandardCharsets.UTF_8);
        assertTrue(content.contains("\"version\" : 1"));
        assertTrue(content.contains("\"configHash\" : \"config-hash-abc123\""));
    }

    @Test
    void loadFrom_shouldReadStateFromInputStream() {
        String json = serializer.toJson(sampleState);
        InputStream inputStream = new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8));

        DrainState result = serializer.loadFrom(inputStream);

        assertEquals(sampleState.version(), result.version());
        assertEquals(sampleState.configHash(), result.configHash());
        assertEquals(sampleState.clusters().size(), result.clusters().size());
    }

    @Test
    void saveTo_shouldThrowExceptionWhenStateIsNull() {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.saveTo(null, outputStream)
        );
        assertEquals("state cannot be null", exception.getMessage());
    }

    @Test
    void saveTo_shouldThrowExceptionWhenOutputStreamIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.saveTo(sampleState, null)
        );
        assertEquals("outputStream cannot be null", exception.getMessage());
    }

    @Test
    void loadFrom_shouldThrowExceptionWhenInputStreamIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> serializer.loadFrom(null)
        );
        assertEquals("inputStream cannot be null", exception.getMessage());
    }

    @Test
    void loadFrom_shouldThrowExceptionWhenInputStreamIsInvalid() {
        InputStream invalidStream = new ByteArrayInputStream("invalid json".getBytes(StandardCharsets.UTF_8));

        assertThrows(
            DrainSerializationException.class,
            () -> serializer.loadFrom(invalidStream)
        );
    }

    // === 往返測試（Round-trip） ===

    @Test
    void roundTrip_jsonStringShouldPreserveState() {
        String json = serializer.toJson(sampleState);
        DrainState result = serializer.fromJson(json);

        assertEquals(sampleState, result);
    }

    @Test
    void roundTrip_fileShouldPreserveState() {
        Path file = tempDir.resolve("roundtrip.json");
        
        serializer.saveToFile(sampleState, file);
        DrainState result = serializer.loadFromFile(file);

        assertEquals(sampleState, result);
    }

    @Test
    void roundTrip_streamShouldPreserveState() {
        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        serializer.saveTo(sampleState, outputStream);
        
        ByteArrayInputStream inputStream = new ByteArrayInputStream(outputStream.toByteArray());
        DrainState result = serializer.loadFrom(inputStream);

        assertEquals(sampleState, result);
    }

    // === 邊界情況測試 ===

    @Test
    void shouldHandleEmptyClustersAndTrees() {
        DrainState emptyState = new DrainState(1, "hash", 0, 1L, List.of(), Map.of(), 0L);

        String json = serializer.toJson(emptyState);
        DrainState result = serializer.fromJson(json);

        assertEquals(emptyState, result);
        assertTrue(result.clusters().isEmpty());
        assertTrue(result.trees().isEmpty());
    }

    @Test
    void shouldHandleSpecialCharactersInTemplateTokens() {
        List<ClusterState> clusters = List.of(
            new ClusterState(1L, Arrays.asList("message:", "\"quoted\"", "path/to/file"), 1L, 0L)
        );
        DrainState stateWithSpecialChars = new DrainState(1, "hash", 0, 2L, clusters, Map.of(), 0L);

        String json = serializer.toJson(stateWithSpecialChars);
        DrainState result = serializer.fromJson(json);

        assertEquals(stateWithSpecialChars.clusters().get(0).templateTokens(),
                     result.clusters().get(0).templateTokens());
    }

    @Test
    void shouldHandleNestedTreeNodes() {
        TreeNodeState level3 = new TreeNodeState(Map.of(), List.of(1L));
        TreeNodeState level2 = new TreeNodeState(Map.of("level3", level3), List.of());
        TreeNodeState level1 = new TreeNodeState(Map.of("level2", level2), List.of());
        
        List<ClusterState> clusters = List.of(
            new ClusterState(1L, List.of("test"), 1L, 0L)
        );
        DrainState nestedState = new DrainState(1, "hash", 0, 2L, clusters, Map.of(3, level1), 0L);

        String json = serializer.toJson(nestedState);
        DrainState result = serializer.fromJson(json);

        assertEquals(nestedState, result);
    }
}
