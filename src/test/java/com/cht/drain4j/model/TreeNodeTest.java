package com.cht.drain4j.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.DisplayName;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * TreeNode 單元測試
 */
class TreeNodeTest {

    private TreeNode node;

    @BeforeEach
    void setUp() {
        node = new TreeNode();
    }

    @Test
    @DisplayName("WILDCARD_KEY 常數應該是 '<*>'")
    void wildcardKeyConstantShouldBeCorrect() {
        assertEquals("<*>", TreeNode.WILDCARD_KEY);
    }

    @Test
    @DisplayName("新建立的 TreeNode 應該沒有子節點")
    void newTreeNodeShouldHaveNoChildren() {
        assertEquals(0, node.getChildCount());
        assertTrue(node.getChildren().isEmpty());
    }

    @Test
    @DisplayName("新建立的 TreeNode 應該沒有叢集")
    void newTreeNodeShouldHaveNoClusters() {
        assertEquals(0, node.getClusterCount());
        assertTrue(node.getClusters().isEmpty());
    }

    @Test
    @DisplayName("getOrCreateChild() 應該建立新子節點")
    void getOrCreateChildShouldCreateNewChild() {
        TreeNode child = node.getOrCreateChild("token1", 100);

        assertNotNull(child);
        assertEquals(1, node.getChildCount());
        assertTrue(node.hasChild("token1"));
    }

    @Test
    @DisplayName("getOrCreateChild() 對相同 key 應該回傳相同子節點")
    void getOrCreateChildShouldReturnSameChildForSameKey() {
        TreeNode child1 = node.getOrCreateChild("token1", 100);
        TreeNode child2 = node.getOrCreateChild("token1", 100);

        assertSame(child1, child2);
        assertEquals(1, node.getChildCount());
    }

    @Test
    @DisplayName("getOrCreateChild() 應該支援多個子節點")
    void getOrCreateChildShouldSupportMultipleChildren() {
        TreeNode child1 = node.getOrCreateChild("token1", 100);
        TreeNode child2 = node.getOrCreateChild("token2", 100);
        TreeNode child3 = node.getOrCreateChild("token3", 100);

        assertNotSame(child1, child2);
        assertNotSame(child2, child3);
        assertEquals(3, node.getChildCount());
    }

    @Test
    @DisplayName("getOrCreateChild() 超過 maxChildren 時應該回傳 wildcard 節點")
    void getOrCreateChildShouldReturnWildcardWhenMaxChildrenReached() {
        // maxChildren = 2，先建立兩個子節點
        TreeNode child1 = node.getOrCreateChild("token1", 2);
        TreeNode child2 = node.getOrCreateChild("token2", 2);

        // 第三個應該使用 wildcard
        TreeNode child3 = node.getOrCreateChild("token3", 2);
        TreeNode child4 = node.getOrCreateChild("token4", 2);

        // wildcard 節點應該被建立
        assertTrue(node.hasChild(TreeNode.WILDCARD_KEY));
        TreeNode wildcardChild = node.getChild(TreeNode.WILDCARD_KEY);

        // child3 和 child4 應該都是 wildcard 節點
        assertSame(wildcardChild, child3);
        assertSame(wildcardChild, child4);

        // 總共應該有 3 個子節點 (token1, token2, <*>)
        assertEquals(3, node.getChildCount());
    }

    @Test
    @DisplayName("getOrCreateChild() 已存在的 key 不受 maxChildren 限制")
    void getOrCreateChildExistingKeyShouldNotBeAffectedByMaxChildren() {
        // 先建立三個子節點
        node.getOrCreateChild("token1", 100);
        node.getOrCreateChild("token2", 100);
        node.getOrCreateChild("token3", 100);

        // 即使 maxChildren = 2，已存在的 key 應該回傳原節點
        TreeNode existingChild = node.getOrCreateChild("token2", 2);

        assertNotNull(existingChild);
        assertSame(node.getChild("token2"), existingChild);
    }

    @Test
    @DisplayName("getOrCreateChild() 當 key 為 null 時應該拋出例外")
    void getOrCreateChildShouldThrowExceptionWhenKeyIsNull() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> node.getOrCreateChild(null, 100)
        );
        assertEquals("key cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("getOrCreateChild() 當 maxChildren < 1 時應該拋出例外")
    void getOrCreateChildShouldThrowExceptionWhenMaxChildrenLessThanOne() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> node.getOrCreateChild("token", 0)
        );
        assertEquals("maxChildren must be >= 1", exception.getMessage());
    }

    @Test
    @DisplayName("getChild() 應該回傳指定 key 的子節點")
    void getChildShouldReturnChildForKey() {
        TreeNode child = node.getOrCreateChild("token1", 100);

        assertSame(child, node.getChild("token1"));
    }

    @Test
    @DisplayName("getChild() 不存在的 key 應該回傳 null")
    void getChildShouldReturnNullForNonExistentKey() {
        assertNull(node.getChild("nonexistent"));
    }

    @Test
    @DisplayName("hasChild() 應該正確判斷子節點是否存在")
    void hasChildShouldCorrectlyCheckExistence() {
        node.getOrCreateChild("token1", 100);

        assertTrue(node.hasChild("token1"));
        assertFalse(node.hasChild("token2"));
    }

    @Test
    @DisplayName("addCluster() 應該新增叢集")
    void addClusterShouldAddCluster() {
        Cluster cluster = new Cluster(1L, Arrays.asList("User", "logged", "in"));

        node.addCluster(cluster);

        assertEquals(1, node.getClusterCount());
        assertTrue(node.getClusters().contains(cluster));
    }

    @Test
    @DisplayName("addCluster() 應該支援多個叢集")
    void addClusterShouldSupportMultipleClusters() {
        Cluster cluster1 = new Cluster(1L, Arrays.asList("User", "logged", "in"));
        Cluster cluster2 = new Cluster(2L, Arrays.asList("Connection", "established"));

        node.addCluster(cluster1);
        node.addCluster(cluster2);

        assertEquals(2, node.getClusterCount());
        List<Cluster> clusters = node.getClusters();
        assertTrue(clusters.contains(cluster1));
        assertTrue(clusters.contains(cluster2));
    }

    @Test
    @DisplayName("addCluster() 當 cluster 為 null 時應該拋出例外")
    void addClusterShouldThrowExceptionWhenClusterIsNull() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> node.addCluster(null)
        );
        assertEquals("cluster cannot be null", exception.getMessage());
    }

    @Test
    @DisplayName("removeCluster() 應該移除叢集並回傳 true")
    void removeClusterShouldRemoveClusterAndReturnTrue() {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test"));
        node.addCluster(cluster);

        boolean removed = node.removeCluster(cluster);

        assertTrue(removed);
        assertEquals(0, node.getClusterCount());
    }

    @Test
    @DisplayName("removeCluster() 不存在的叢集應該回傳 false")
    void removeClusterShouldReturnFalseForNonExistentCluster() {
        Cluster cluster = new Cluster(1L, Arrays.asList("Test"));

        boolean removed = node.removeCluster(cluster);

        assertFalse(removed);
    }

    @Test
    @DisplayName("clear() 應該清除所有子節點和叢集")
    void clearShouldRemoveAllChildrenAndClusters() {
        node.getOrCreateChild("token1", 100);
        node.getOrCreateChild("token2", 100);
        node.addCluster(new Cluster(1L, Arrays.asList("Test")));

        node.clear();

        assertEquals(0, node.getChildCount());
        assertEquals(0, node.getClusterCount());
    }

    @Test
    @DisplayName("getChildren() 應該回傳不可變視圖")
    void getChildrenShouldReturnImmutableView() {
        node.getOrCreateChild("token1", 100);

        Map<String, TreeNode> children = node.getChildren();

        assertThrows(UnsupportedOperationException.class, 
                () -> children.put("newKey", new TreeNode()));
    }

    @Test
    @DisplayName("getClusters() 應該回傳不可變視圖")
    void getClustersShouldReturnImmutableView() {
        node.addCluster(new Cluster(1L, Arrays.asList("Test")));

        List<Cluster> clusters = node.getClusters();

        assertThrows(UnsupportedOperationException.class,
                () -> clusters.add(new Cluster(2L, Arrays.asList("New"))));
    }

    @Test
    @DisplayName("toString() 應該包含子節點和叢集數量")
    void toStringShouldContainChildAndClusterCount() {
        node.getOrCreateChild("token1", 100);
        node.getOrCreateChild("token2", 100);
        node.addCluster(new Cluster(1L, Arrays.asList("Test")));

        String str = node.toString();

        assertTrue(str.contains("childCount=2"));
        assertTrue(str.contains("clusterCount=1"));
    }

    @Test
    @DisplayName("maxChildren = 1 時應該正確處理")
    void shouldHandleMaxChildrenEqualsOne() {
        TreeNode child1 = node.getOrCreateChild("token1", 1);
        TreeNode child2 = node.getOrCreateChild("token2", 1);

        // 第一個是正常節點，第二個應該是 wildcard
        assertSame(child1, node.getChild("token1"));
        assertTrue(node.hasChild(TreeNode.WILDCARD_KEY));
        assertSame(child2, node.getChild(TreeNode.WILDCARD_KEY));

        // 總共 2 個子節點 (token1, <*>)
        assertEquals(2, node.getChildCount());
    }

    @Test
    @DisplayName("多層樹結構應該正確運作")
    void multiLevelTreeStructureShouldWork() {
        // 建立多層結構
        TreeNode level1 = node.getOrCreateChild("level1", 100);
        TreeNode level2 = level1.getOrCreateChild("level2", 100);
        TreeNode level3 = level2.getOrCreateChild("level3", 100);

        // 在葉節點加入叢集
        Cluster cluster = new Cluster(1L, Arrays.asList("level1", "level2", "level3"));
        level3.addCluster(cluster);

        // 驗證結構
        assertEquals(1, node.getChildCount());
        assertEquals(1, level1.getChildCount());
        assertEquals(1, level2.getChildCount());
        assertEquals(0, level3.getChildCount());
        assertEquals(1, level3.getClusterCount());

        // 驗證可以遍歷
        TreeNode found = node.getChild("level1")
                            .getChild("level2")
                            .getChild("level3");
        assertSame(level3, found);
        assertEquals(cluster, found.getClusters().get(0));
    }
}
