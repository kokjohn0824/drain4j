package com.cht.drain4j.persist;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TreeNodeState 的單元測試。
 */
class TreeNodeStateTest {

    @Test
    void shouldCreateTreeNodeStateWithValidParameters() {
        Map<String, TreeNodeState> children = Map.of();
        List<Long> clusterIds = Arrays.asList(1L, 2L, 3L);
        
        TreeNodeState state = new TreeNodeState(children, clusterIds);

        assertTrue(state.children().isEmpty());
        assertEquals(clusterIds, state.clusterIds());
    }

    @Test
    void shouldCreateTreeNodeStateWithNestedChildren() {
        TreeNodeState leafNode = new TreeNodeState(Map.of(), List.of(1L));
        Map<String, TreeNodeState> children = Map.of("User", leafNode);
        
        TreeNodeState state = new TreeNodeState(children, List.of());

        assertEquals(1, state.children().size());
        assertNotNull(state.children().get("User"));
        assertEquals(List.of(1L), state.children().get("User").clusterIds());
    }

    @Test
    void shouldCreateDefensiveCopyOfChildren() {
        TreeNodeState leafNode = new TreeNodeState(Map.of(), List.of(1L));
        Map<String, TreeNodeState> children = new HashMap<>();
        children.put("key", leafNode);
        
        TreeNodeState state = new TreeNodeState(children, List.of());

        // 修改原始 map 不應影響狀態
        children.put("extra", new TreeNodeState(Map.of(), List.of()));
        assertEquals(1, state.children().size());
    }

    @Test
    void shouldCreateDefensiveCopyOfClusterIds() {
        List<Long> clusterIds = new ArrayList<>(Arrays.asList(1L, 2L));
        TreeNodeState state = new TreeNodeState(Map.of(), clusterIds);

        // 修改原始列表不應影響狀態
        clusterIds.add(3L);
        assertEquals(2, state.clusterIds().size());
    }

    @Test
    void shouldReturnImmutableChildren() {
        TreeNodeState state = new TreeNodeState(Map.of(), List.of());

        assertThrows(UnsupportedOperationException.class, () -> {
            state.children().put("key", new TreeNodeState(Map.of(), List.of()));
        });
    }

    @Test
    void shouldReturnImmutableClusterIds() {
        TreeNodeState state = new TreeNodeState(Map.of(), List.of(1L));

        assertThrows(UnsupportedOperationException.class, () -> {
            state.clusterIds().add(2L);
        });
    }

    @Test
    void shouldThrowExceptionWhenChildrenIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new TreeNodeState(null, List.of())
        );
        assertEquals("children cannot be null", exception.getMessage());
    }

    @Test
    void shouldThrowExceptionWhenClusterIdsIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new TreeNodeState(Map.of(), null)
        );
        assertEquals("clusterIds cannot be null", exception.getMessage());
    }

    @Test
    void shouldImplementEqualsAndHashCodeCorrectly() {
        TreeNodeState state1 = new TreeNodeState(Map.of(), List.of(1L, 2L));
        TreeNodeState state2 = new TreeNodeState(Map.of(), List.of(1L, 2L));
        TreeNodeState state3 = new TreeNodeState(Map.of(), List.of(3L));

        assertEquals(state1, state2);
        assertEquals(state1.hashCode(), state2.hashCode());
        assertNotEquals(state1, state3);
    }

    @Test
    void shouldImplementToStringCorrectly() {
        TreeNodeState state = new TreeNodeState(Map.of(), List.of(1L));
        
        String toString = state.toString();
        assertTrue(toString.contains("TreeNodeState"));
        assertTrue(toString.contains("clusterIds"));
    }
}
