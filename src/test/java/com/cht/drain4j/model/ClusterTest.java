package com.cht.drain4j.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Cluster 單元測試
 */
class ClusterTest {

    @Test
    @DisplayName("應該能夠建立 Cluster 實例")
    void shouldCreateClusterWithIdAndTokens() {
        List<String> tokens = Arrays.asList("User", "logged", "in", "from", "192.168.1.1");
        
        Cluster cluster = new Cluster(1L, tokens);
        
        assertEquals(1L, cluster.getId());
        assertEquals(tokens, cluster.getTemplateTokens());
        assertEquals(1L, cluster.getSize());
        assertTrue(cluster.getLastSeenEpochMillis() > 0);
    }

    @Test
    @DisplayName("應該能夠使用完整參數建立 Cluster")
    void shouldCreateClusterWithAllParameters() {
        List<String> tokens = Arrays.asList("Connection", "established");
        long size = 100L;
        long timestamp = 1700000000000L;
        
        Cluster cluster = new Cluster(2L, tokens, size, timestamp);
        
        assertEquals(2L, cluster.getId());
        assertEquals(tokens, cluster.getTemplateTokens());
        assertEquals(size, cluster.getSize());
        assertEquals(timestamp, cluster.getLastSeenEpochMillis());
    }

    @Test
    @DisplayName("getTemplateString() 應該回傳空格連接的模板字串")
    void getTemplateStringShouldReturnSpaceJoinedString() {
        List<String> tokens = Arrays.asList("User", "logged", "in", "from", "<*>");
        Cluster cluster = new Cluster(1L, tokens);
        
        String templateString = cluster.getTemplateString();
        
        assertEquals("User logged in from <*>", templateString);
    }

    @Test
    @DisplayName("getTemplateString() 對空 tokens 應該回傳空字串")
    void getTemplateStringShouldReturnEmptyStringForEmptyTokens() {
        Cluster cluster = new Cluster(1L, List.of());
        
        assertEquals("", cluster.getTemplateString());
    }

    @Test
    @DisplayName("updateTemplate() 應該將不匹配位置替換為萬用字元")
    void updateTemplateShouldReplaceNonMatchingWithWildcard() {
        List<String> tokens = Arrays.asList("User", "alice", "logged", "in");
        Cluster cluster = new Cluster(1L, tokens);
        
        List<String> newTokens = Arrays.asList("User", "bob", "logged", "in");
        cluster.updateTemplate(newTokens);
        
        List<String> expected = Arrays.asList("User", "<*>", "logged", "in");
        assertEquals(expected, cluster.getTemplateTokens());
    }

    @Test
    @DisplayName("updateTemplate() 應該增加 size")
    void updateTemplateShouldIncrementSize() {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test", "message"));
        assertEquals(1L, cluster.getSize());
        
        cluster.updateTemplate(Arrays.asList("Test", "message"));
        
        assertEquals(2L, cluster.getSize());
    }

    @Test
    @DisplayName("updateTemplate() 應該更新 lastSeenEpochMillis")
    void updateTemplateShouldUpdateLastSeenTime() throws InterruptedException {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test"), 1, 1000L);
        assertEquals(1000L, cluster.getLastSeenEpochMillis());
        
        cluster.updateTemplate(Arrays.asList("Test"));
        
        assertTrue(cluster.getLastSeenEpochMillis() > 1000L);
    }

    @Test
    @DisplayName("updateTemplate() 不應該改變已經是萬用字元的位置")
    void updateTemplateShouldNotChangeExistingWildcards() {
        List<String> tokens = Arrays.asList("User", "<*>", "logged", "in");
        Cluster cluster = new Cluster(1L, tokens);
        
        List<String> newTokens = Arrays.asList("User", "charlie", "logged", "in");
        cluster.updateTemplate(newTokens);
        
        List<String> expected = Arrays.asList("User", "<*>", "logged", "in");
        assertEquals(expected, cluster.getTemplateTokens());
    }

    @Test
    @DisplayName("updateTemplate() 應該處理多個不匹配位置")
    void updateTemplateShouldHandleMultipleNonMatchingPositions() {
        List<String> tokens = Arrays.asList("Connection", "from", "192.168.1.1", "port", "8080");
        Cluster cluster = new Cluster(1L, tokens);
        
        List<String> newTokens = Arrays.asList("Connection", "from", "10.0.0.1", "port", "9090");
        cluster.updateTemplate(newTokens);
        
        List<String> expected = Arrays.asList("Connection", "from", "<*>", "port", "<*>");
        assertEquals(expected, cluster.getTemplateTokens());
    }

    @Test
    @DisplayName("touch() 應該更新 lastSeenEpochMillis")
    void touchShouldUpdateLastSeenTime() {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test"), 1, 1000L);
        assertEquals(1000L, cluster.getLastSeenEpochMillis());
        
        cluster.touch();
        
        assertTrue(cluster.getLastSeenEpochMillis() > 1000L);
    }

    @Test
    @DisplayName("touch() 不應該改變 size")
    void touchShouldNotChangeSize() {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test"), 5, 1000L);
        
        cluster.touch();
        
        assertEquals(5L, cluster.getSize());
    }

    @Test
    @DisplayName("當 templateTokens 為 null 時應該拋出例外")
    void shouldThrowExceptionWhenTemplateTokensIsNull() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new Cluster(1L, null)
        );
        assertEquals("templateTokens cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("當 size < 1 時應該拋出例外")
    void shouldThrowExceptionWhenSizeLessThanOne() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> new Cluster(1L, Arrays.asList("Test"), 0, 1000L)
        );
        assertEquals("size must be >= 1", exception.getMessage());
    }

    @Test
    @DisplayName("當 updateTemplate 傳入 null 時應該拋出例外")
    void shouldThrowExceptionWhenUpdateTemplateWithNull() {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test"));
        
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> cluster.updateTemplate(null)
        );
        assertEquals("newTokens cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("getTemplateTokens() 應該回傳不可變列表")
    void getTemplateTokensShouldReturnImmutableList() {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test", "message"));
        
        List<String> tokens = cluster.getTemplateTokens();
        
        assertThrows(UnsupportedOperationException.class, () -> tokens.add("new"));
    }

    @Test
    @DisplayName("修改原始列表不應該影響 Cluster")
    void modifyingOriginalListShouldNotAffectCluster() {
        List<String> originalTokens = new java.util.ArrayList<>(Arrays.asList("Test", "message"));
        Cluster cluster = new Cluster(1L, originalTokens);
        
        originalTokens.set(0, "Modified");
        
        assertEquals("Test", cluster.getTemplateTokens().get(0));
    }

    @Test
    @DisplayName("equals 應該基於 id 比較")
    void equalsShouldBeBasedOnId() {
        Cluster cluster1 = new Cluster(1L, Arrays.asList("Test"));
        Cluster cluster2 = new Cluster(1L, Arrays.asList("Different"));
        Cluster cluster3 = new Cluster(2L, Arrays.asList("Test"));
        
        assertEquals(cluster1, cluster2);
        assertNotEquals(cluster1, cluster3);
    }

    @Test
    @DisplayName("hashCode 應該基於 id")
    void hashCodeShouldBeBasedOnId() {
        Cluster cluster1 = new Cluster(1L, Arrays.asList("Test"));
        Cluster cluster2 = new Cluster(1L, Arrays.asList("Different"));
        
        assertEquals(cluster1.hashCode(), cluster2.hashCode());
    }

    @Test
    @DisplayName("toString 應該包含所有重要欄位")
    void toStringShouldContainAllImportantFields() {
        List<String> tokens = Arrays.asList("User", "logged", "in");
        Cluster cluster = new Cluster(1L, tokens, 10, 1700000000000L);
        
        String str = cluster.toString();
        
        assertTrue(str.contains("id=1"));
        assertTrue(str.contains("template='User logged in'"));
        assertTrue(str.contains("size=10"));
        assertTrue(str.contains("lastSeenEpochMillis=1700000000000"));
    }

    @Test
    @DisplayName("WILDCARD 常數應該是 <*>")
    void wildcardConstantShouldBeCorrect() {
        assertEquals("<*>", Cluster.WILDCARD);
    }
}
