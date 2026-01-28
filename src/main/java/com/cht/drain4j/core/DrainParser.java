package com.cht.drain4j.core;

import com.cht.drain4j.model.ParseResult;

/**
 * Drain 日誌解析器介面。
 * <p>
 * 此介面定義了 Drain 演算法解析器的核心操作，包括解析日誌行、
 * 查詢叢集數量以及重置解析器狀態。實作此介面的類別應提供
 * 完整的 Drain 演算法功能。
 * </p>
 * <p>
 * Drain 是一種高效的線上日誌解析演算法，能夠自動從原始日誌中
 * 萃取日誌模板（log templates）並將相似的日誌分組到叢集中。
 * </p>
 *
 * <h2>使用範例</h2>
 * <pre>{@code
 * DrainParser parser = new DrainEngine(config);
 *
 * // 解析日誌行
 * ParseResult result = parser.parse("User john logged in from 192.168.1.100");
 *
 * // 查詢叢集數量
 * int count = parser.getClusterCount();
 *
 * // 重置解析器
 * parser.reset();
 * }</pre>
 *
 * @see ParseResult
 * @see com.cht.drain4j.model.Cluster
 */
public interface DrainParser {

    /**
     * 解析單行原始日誌。
     * <p>
     * 此方法會：
     * <ul>
     *   <li>對原始日誌進行遮罩處理（如 IP、數字等）</li>
     *   <li>將日誌分詞為 token 列表</li>
     *   <li>在前綴樹中搜尋匹配的叢集</li>
     *   <li>若找到匹配叢集，更新模板並返回匹配結果</li>
     *   <li>若無匹配，建立新叢集並返回新叢集結果</li>
     * </ul>
     * </p>
     * <p>
     * 此方法應為執行緒安全，可同時被多個執行緒呼叫。
     * </p>
     *
     * @param rawLine 原始日誌行，不得為 {@code null}
     * @return 解析結果，包含叢集 ID、模板、參數等資訊，永不為 {@code null}
     * @throws IllegalArgumentException 若 rawLine 為 {@code null}
     */
    ParseResult parse(String rawLine);

    /**
     * 取得目前的叢集數量。
     * <p>
     * 返回解析器目前維護的日誌叢集總數。每當解析到無法匹配
     * 現有叢集的新日誌模式時，叢集數量會增加。
     * </p>
     *
     * @return 目前的叢集數量，永不為負數
     */
    int getClusterCount();

    /**
     * 重置解析器狀態。
     * <p>
     * 此方法會清除所有已學習的叢集和內部狀態，
     * 使解析器恢復到初始狀態。重置後，{@link #getClusterCount()}
     * 將返回 0。
     * </p>
     * <p>
     * 此操作在以下情況下可能有用：
     * <ul>
     *   <li>需要重新開始日誌分析</li>
     *   <li>日誌格式發生重大變化</li>
     *   <li>記憶體清理</li>
     *   <li>測試目的</li>
     * </ul>
     * </p>
     */
    void reset();
}
