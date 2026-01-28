package com.cht.drain4j.persist;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * DrainState 的單元測試。
 */
class DrainStateTest {

    @Test
    void shouldHaveCurrentVersionSetToOne() {
        assertEquals(1, DrainState.CURRENT_VERSION);
    }

    @Test
    void shouldCreateDrainStateWithValidParameters() {
        List<ClusterState> clusters = List.of(
            new ClusterState(1L, Arrays.asList("User", "login"), 10L, 1704067200000L)
        );
        Map<Integer, TreeNodeState> trees = Map.of(
            2, new TreeNodeState(Map.of(), List.of(1L))
        );
        
        DrainState state = new DrainState(
            1,
            "abc123",
            1,
            2L,
            clusters,
            trees,
            1704067200000L
        );

        assertEquals(1, state.version());
        assertEquals("abc123", state.configHash());
        assertEquals(1, state.maskVersion());
        assertEquals(2L, state.nextClusterId());
        assertEquals(1, state.clusters().size());
        assertEquals(1, state.trees().size());
        assertEquals(1704067200000L, state.snapshotEpochMillis());
    }

    @Test
    void shouldReturnTrueWhenVersionIsCompatible() {
        DrainState state = new DrainState(
            DrainState.CURRENT_VERSION,
            "hash",
            1,
            1L,
            List.of(),
            Map.of(),
            0L
        );
        
        assertTrue(state.isCompatible());
    }

    @Test
    void shouldReturnFalseWhenVersionIsIncompatible() {
        DrainState state = new DrainState(
            DrainState.CURRENT_VERSION + 1,
            "hash",
            1,
            1L,
            List.of(),
            Map.of(),
            0L
        );
        
        assertFalse(state.isCompatible());
    }

    @Test
    void shouldCreateDefensiveCopyOfClusters() {
        List<ClusterState> clusters = new java.util.ArrayList<>();
        clusters.add(new ClusterState(1L, List.of("test"), 1L, 0L));
        
        DrainState state = new DrainState(1, "hash", 1, 2L, clusters, Map.of(), 0L);

        // 修改原始列表不應影響狀態
        clusters.add(new ClusterState(2L, List.of("test2"), 1L, 0L));
        assertEquals(1, state.clusters().size());
    }

    @Test
    void shouldCreateDefensiveCopyOfTrees() {
        Map<Integer, TreeNodeState> trees = new HashMap<>();
        trees.put(2, new TreeNodeState(Map.of(), List.of(1L)));
        
        DrainState state = new DrainState(1, "hash", 1, 2L, List.of(), trees, 0L);

        // 修改原始 map 不應影響狀態
        trees.put(3, new TreeNodeState(Map.of(), List.of()));
        assertEquals(1, state.trees().size());
    }

    @Test
    void shouldReturnImmutableClusters() {
        DrainState state = new DrainState(1, "hash", 1, 1L, List.of(), Map.of(), 0L);

        assertThrows(UnsupportedOperationException.class, () -> {
            state.clusters().add(new ClusterState(1L, List.of("test"), 1L, 0L));
        });
    }

    @Test
    void shouldReturnImmutableTrees() {
        DrainState state = new DrainState(1, "hash", 1, 1L, List.of(), Map.of(), 0L);

        assertThrows(UnsupportedOperationException.class, () -> {
            state.trees().put(1, new TreeNodeState(Map.of(), List.of()));
        });
    }

    @Test
    void shouldThrowExceptionWhenVersionIsLessThanOne() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new DrainState(0, "hash", 1, 1L, List.of(), Map.of(), 0L)
        );
        assertEquals("version must be >= 1", exception.getMessage());
    }

    @Test
    void shouldThrowExceptionWhenConfigHashIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new DrainState(1, null, 1, 1L, List.of(), Map.of(), 0L)
        );
        assertEquals("configHash cannot be null", exception.getMessage());
    }

    @Test
    void shouldThrowExceptionWhenClustersIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new DrainState(1, "hash", 1, 1L, null, Map.of(), 0L)
        );
        assertEquals("clusters cannot be null", exception.getMessage());
    }

    @Test
    void shouldThrowExceptionWhenTreesIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new DrainState(1, "hash", 1, 1L, List.of(), null, 0L)
        );
        assertEquals("trees cannot be null", exception.getMessage());
    }

    @Test
    void shouldThrowExceptionWhenSnapshotEpochMillisIsNegative() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new DrainState(1, "hash", 1, 1L, List.of(), Map.of(), -1L)
        );
        assertEquals("snapshotEpochMillis must be >= 0", exception.getMessage());
    }

    @Test
    void shouldAllowZeroSnapshotEpochMillis() {
        DrainState state = new DrainState(1, "hash", 1, 1L, List.of(), Map.of(), 0L);
        assertEquals(0L, state.snapshotEpochMillis());
    }

    @Test
    void shouldImplementEqualsAndHashCodeCorrectly() {
        DrainState state1 = new DrainState(1, "hash", 1, 1L, List.of(), Map.of(), 0L);
        DrainState state2 = new DrainState(1, "hash", 1, 1L, List.of(), Map.of(), 0L);
        DrainState state3 = new DrainState(1, "different", 1, 1L, List.of(), Map.of(), 0L);

        assertEquals(state1, state2);
        assertEquals(state1.hashCode(), state2.hashCode());
        assertNotEquals(state1, state3);
    }

    @Test
    void shouldImplementToStringCorrectly() {
        DrainState state = new DrainState(1, "hash123", 2, 5L, List.of(), Map.of(), 1000L);
        
        String toString = state.toString();
        assertTrue(toString.contains("DrainState"));
        assertTrue(toString.contains("version=1"));
        assertTrue(toString.contains("configHash=hash123"));
    }
}
