package com.cht.drain4j.core;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * HotReloadListener 介面的單元測試。
 */
class HotReloadListenerTest {

    @Test
    void testOnReloadSuccessCallback() {
        // Arrange
        AtomicReference<String> capturedOldVersion = new AtomicReference<>();
        AtomicReference<String> capturedNewVersion = new AtomicReference<>();
        
        HotReloadListener listener = new HotReloadListener() {
            @Override
            public void onReloadSuccess(String oldVersion, String newVersion) {
                capturedOldVersion.set(oldVersion);
                capturedNewVersion.set(newVersion);
            }
            
            @Override
            public void onReloadFailure(Exception e) {
                fail("onReloadFailure should not be called");
            }
        };
        
        // Act
        listener.onReloadSuccess("v1.0", "v2.0");
        
        // Assert
        assertEquals("v1.0", capturedOldVersion.get());
        assertEquals("v2.0", capturedNewVersion.get());
    }

    @Test
    void testOnReloadFailureCallback() {
        // Arrange
        AtomicReference<Exception> capturedException = new AtomicReference<>();
        
        HotReloadListener listener = new HotReloadListener() {
            @Override
            public void onReloadSuccess(String oldVersion, String newVersion) {
                fail("onReloadSuccess should not be called");
            }
            
            @Override
            public void onReloadFailure(Exception e) {
                capturedException.set(e);
            }
        };
        
        IOException testException = new IOException("Test error: config file not found");
        
        // Act
        listener.onReloadFailure(testException);
        
        // Assert
        assertSame(testException, capturedException.get());
        assertEquals("Test error: config file not found", capturedException.get().getMessage());
    }

    @Test
    void testListenerCanBeImplementedAsLambda() {
        // 驗證介面可以透過 lambda 實作（雖然有兩個方法，需要使用匿名類別）
        AtomicBoolean successCalled = new AtomicBoolean(false);
        AtomicBoolean failureCalled = new AtomicBoolean(false);
        
        HotReloadListener listener = new HotReloadListener() {
            @Override
            public void onReloadSuccess(String oldVersion, String newVersion) {
                successCalled.set(true);
            }
            
            @Override
            public void onReloadFailure(Exception e) {
                failureCalled.set(true);
            }
        };
        
        // 測試兩個回呼都可以正常呼叫
        listener.onReloadSuccess("old", "new");
        assertTrue(successCalled.get());
        assertFalse(failureCalled.get());
        
        listener.onReloadFailure(new RuntimeException("test"));
        assertTrue(failureCalled.get());
    }

    @Test
    void testOnReloadSuccessWithNullVersions() {
        // 測試 null 版本的處理（實作應能處理 null）
        AtomicReference<String> capturedOldVersion = new AtomicReference<>("initial");
        AtomicReference<String> capturedNewVersion = new AtomicReference<>("initial");
        
        HotReloadListener listener = new HotReloadListener() {
            @Override
            public void onReloadSuccess(String oldVersion, String newVersion) {
                capturedOldVersion.set(oldVersion);
                capturedNewVersion.set(newVersion);
            }
            
            @Override
            public void onReloadFailure(Exception e) {
                // no-op
            }
        };
        
        // Act
        listener.onReloadSuccess(null, null);
        
        // Assert
        assertNull(capturedOldVersion.get());
        assertNull(capturedNewVersion.get());
    }

    @Test
    void testOnReloadFailureWithDifferentExceptionTypes() {
        // 測試不同類型的例外
        AtomicReference<Exception> capturedException = new AtomicReference<>();
        
        HotReloadListener listener = new HotReloadListener() {
            @Override
            public void onReloadSuccess(String oldVersion, String newVersion) {
                // no-op
            }
            
            @Override
            public void onReloadFailure(Exception e) {
                capturedException.set(e);
            }
        };
        
        // 測試 RuntimeException
        RuntimeException runtimeEx = new RuntimeException("Runtime error");
        listener.onReloadFailure(runtimeEx);
        assertSame(runtimeEx, capturedException.get());
        
        // 測試 IOException
        IOException ioEx = new IOException("IO error");
        listener.onReloadFailure(ioEx);
        assertSame(ioEx, capturedException.get());
        
        // 測試帶有 cause 的例外
        Exception causedEx = new Exception("Outer", new IllegalStateException("Inner cause"));
        listener.onReloadFailure(causedEx);
        assertSame(causedEx, capturedException.get());
        assertInstanceOf(IllegalStateException.class, capturedException.get().getCause());
    }

    /**
     * 測試 NoopListener 模式 - 一個空實作的範例
     */
    @Test
    void testNoopListenerPattern() {
        // 驗證可以建立一個不執行任何操作的 listener
        HotReloadListener noopListener = new HotReloadListener() {
            @Override
            public void onReloadSuccess(String oldVersion, String newVersion) {
                // 空實作
            }
            
            @Override
            public void onReloadFailure(Exception e) {
                // 空實作
            }
        };
        
        // 這些呼叫不應拋出任何例外
        assertDoesNotThrow(() -> noopListener.onReloadSuccess("v1", "v2"));
        assertDoesNotThrow(() -> noopListener.onReloadFailure(new RuntimeException()));
    }
}
