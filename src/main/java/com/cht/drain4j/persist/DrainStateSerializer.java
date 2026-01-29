package com.cht.drain4j.persist;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Drain 狀態的 JSON 序列化器。
 * <p>
 * 此類別使用 Jackson 實作 {@link DrainState} 的 JSON 序列化和反序列化，
 * 支援字串、檔案和串流操作。
 * </p>
 *
 * <p><strong>使用範例</strong></p>
 * <pre>{@code
 * DrainStateSerializer serializer = new DrainStateSerializer();
 * 
 * // 序列化為 JSON 字串
 * String json = serializer.toJson(state);
 * 
 * // 從 JSON 字串反序列化
 * DrainState state = serializer.fromJson(json);
 * 
 * // 儲存到檔案
 * serializer.saveToFile(state, Path.of("drain-state.json"));
 * 
 * // 從檔案載入
 * DrainState state = serializer.loadFromFile(Path.of("drain-state.json"));
 * }</pre>
 */
public class DrainStateSerializer {

    private final ObjectMapper objectMapper;

    /**
     * 建立一個新的 DrainStateSerializer 實例。
     * <p>
     * ObjectMapper 會被設定為輸出有縮排格式的 JSON。
     * </p>
     */
    public DrainStateSerializer() {
        this.objectMapper = JsonMapper.builder()
            // 輸出有縮排格式的 JSON
            .enable(SerializationFeature.INDENT_OUTPUT)
            // 忽略未知屬性以提高向前相容性
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            // 不序列化 isXxx() 方法作為屬性（避免 isCompatible() 被序列化）
            .disable(MapperFeature.AUTO_DETECT_IS_GETTERS)
            .build();
    }

    /**
     * 將 DrainState 序列化為 JSON 字串。
     *
     * @param state 要序列化的 DrainState
     * @return 序列化後的 JSON 字串
     * @throws IllegalArgumentException 若 state 為 null
     * @throws DrainSerializationException 若序列化失敗
     */
    public String toJson(DrainState state) {
        if (state == null) {
            throw new IllegalArgumentException("state cannot be null");
        }
        try {
            return objectMapper.writeValueAsString(state);
        } catch (JsonProcessingException e) {
            throw new DrainSerializationException("Failed to serialize DrainState to JSON", e);
        }
    }

    /**
     * 從 JSON 字串反序列化為 DrainState。
     *
     * @param json JSON 字串
     * @return 反序列化後的 DrainState
     * @throws IllegalArgumentException 若 json 為 null 或空白
     * @throws DrainSerializationException 若反序列化失敗
     */
    public DrainState fromJson(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("json cannot be null or blank");
        }
        try {
            return objectMapper.readValue(json, DrainState.class);
        } catch (JsonProcessingException e) {
            throw new DrainSerializationException("Failed to deserialize DrainState from JSON", e);
        }
    }

    /**
     * 將 DrainState 儲存到檔案。
     *
     * @param state 要儲存的 DrainState
     * @param path  目標檔案路徑
     * @throws IllegalArgumentException 若 state 或 path 為 null
     * @throws DrainSerializationException 若儲存失敗
     */
    public void saveToFile(DrainState state, Path path) {
        if (state == null) {
            throw new IllegalArgumentException("state cannot be null");
        }
        if (path == null) {
            throw new IllegalArgumentException("path cannot be null");
        }
        try {
            objectMapper.writeValue(path.toFile(), state);
        } catch (IOException e) {
            throw new DrainSerializationException("Failed to save DrainState to file: " + path, e);
        }
    }

    /**
     * 從檔案載入 DrainState。
     *
     * @param path 來源檔案路徑
     * @return 載入的 DrainState
     * @throws IllegalArgumentException 若 path 為 null
     * @throws DrainSerializationException 若載入失敗
     */
    public DrainState loadFromFile(Path path) {
        if (path == null) {
            throw new IllegalArgumentException("path cannot be null");
        }
        if (!Files.exists(path)) {
            throw new DrainSerializationException("File does not exist: " + path);
        }
        try {
            return objectMapper.readValue(path.toFile(), DrainState.class);
        } catch (IOException e) {
            throw new DrainSerializationException("Failed to load DrainState from file: " + path, e);
        }
    }

    /**
     * 將 DrainState 寫入輸出串流。
     *
     * @param state        要寫入的 DrainState
     * @param outputStream 目標輸出串流
     * @throws IllegalArgumentException 若 state 或 outputStream 為 null
     * @throws DrainSerializationException 若寫入失敗
     */
    public void saveTo(DrainState state, OutputStream outputStream) {
        if (state == null) {
            throw new IllegalArgumentException("state cannot be null");
        }
        if (outputStream == null) {
            throw new IllegalArgumentException("outputStream cannot be null");
        }
        try {
            objectMapper.writeValue(outputStream, state);
        } catch (IOException e) {
            throw new DrainSerializationException("Failed to write DrainState to output stream", e);
        }
    }

    /**
     * 從輸入串流載入 DrainState。
     *
     * @param inputStream 來源輸入串流
     * @return 載入的 DrainState
     * @throws IllegalArgumentException 若 inputStream 為 null
     * @throws DrainSerializationException 若載入失敗
     */
    public DrainState loadFrom(InputStream inputStream) {
        if (inputStream == null) {
            throw new IllegalArgumentException("inputStream cannot be null");
        }
        try {
            return objectMapper.readValue(inputStream, DrainState.class);
        } catch (IOException e) {
            throw new DrainSerializationException("Failed to read DrainState from input stream", e);
        }
    }

    /**
     * 序列化異常類別。
     * <p>
     * 當序列化或反序列化操作失敗時拋出此異常。
     * </p>
     */
    public static class DrainSerializationException extends RuntimeException {
        
        /**
         * 建立一個帶有訊息的序列化異常。
         *
         * @param message 異常訊息
         */
        public DrainSerializationException(String message) {
            super(message);
        }

        /**
         * 建立一個帶有訊息和原因的序列化異常。
         *
         * @param message 異常訊息
         * @param cause   異常原因
         */
        public DrainSerializationException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
