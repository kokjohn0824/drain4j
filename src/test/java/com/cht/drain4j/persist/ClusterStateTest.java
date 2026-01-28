package com.cht.drain4j.persist;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ClusterState 的單元測試。
 */
class ClusterStateTest {

    @Test
    void shouldCreateClusterStateWithValidParameters() {
        List<String> tokens = Arrays.asList("User", "<*>", "logged", "in");
        ClusterState state = new ClusterState(1L, tokens, 100L, 1704067200000L);

        assertEquals(1L, state.id());
        assertEquals(tokens, state.templateTokens());
        assertEquals(100L, state.size());
        assertEquals(1704067200000L, state.lastSeenEpochMillis());
    }

    @Test
    void shouldCreateDefensiveCopyOfTemplateTokens() {
        List<String> tokens = new ArrayList<>(Arrays.asList("Error", "occurred"));
        ClusterState state = new ClusterState(1L, tokens, 1L, 1704067200000L);

        // 修改原始列表不應影響狀態
        tokens.add("extra");
        assertEquals(2, state.templateTokens().size());
    }

    @Test
    void shouldReturnImmutableTemplateTokens() {
        List<String> tokens = Arrays.asList("Test", "message");
        ClusterState state = new ClusterState(1L, tokens, 1L, 1704067200000L);

        assertThrows(UnsupportedOperationException.class, () -> {
            state.templateTokens().add("extra");
        });
    }

    @Test
    void shouldThrowExceptionWhenTemplateTokensIsNull() {
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new ClusterState(1L, null, 1L, 1704067200000L)
        );
        assertEquals("templateTokens cannot be null", exception.getMessage());
    }

    @Test
    void shouldThrowExceptionWhenSizeIsLessThanOne() {
        List<String> tokens = Arrays.asList("Test");
        
        IllegalArgumentException exception = assertThrows(
            IllegalArgumentException.class,
            () -> new ClusterState(1L, tokens, 0L, 1704067200000L)
        );
        assertEquals("size must be >= 1", exception.getMessage());
    }

    @Test
    void shouldAllowEmptyTemplateTokens() {
        ClusterState state = new ClusterState(1L, List.of(), 1L, 1704067200000L);
        assertTrue(state.templateTokens().isEmpty());
    }

    @Test
    void shouldImplementEqualsAndHashCodeCorrectly() {
        List<String> tokens = Arrays.asList("User", "login");
        ClusterState state1 = new ClusterState(1L, tokens, 10L, 1704067200000L);
        ClusterState state2 = new ClusterState(1L, tokens, 10L, 1704067200000L);
        ClusterState state3 = new ClusterState(2L, tokens, 10L, 1704067200000L);

        assertEquals(state1, state2);
        assertEquals(state1.hashCode(), state2.hashCode());
        assertNotEquals(state1, state3);
    }

    @Test
    void shouldImplementToStringCorrectly() {
        List<String> tokens = Arrays.asList("Test");
        ClusterState state = new ClusterState(1L, tokens, 5L, 1704067200000L);
        
        String toString = state.toString();
        assertTrue(toString.contains("ClusterState"));
        assertTrue(toString.contains("id=1"));
        assertTrue(toString.contains("size=5"));
    }
}
