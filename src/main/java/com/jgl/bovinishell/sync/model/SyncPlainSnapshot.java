package com.jgl.bovinishell.sync.model;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;

/**
 * 端到端加密信封内部的明文业务快照结构（序列化后经 GZIP 压缩与 AES-256-GCM 加密）。
 * <p>
 * 包含各核心模块的 JSON 配置文本，以及用于跨平台（macOS / Windows / Linux）
 * 自动落盘与路径重映射的 SSH 私钥文件载荷列表。
 */
public class SyncPlainSnapshot {
    private static final Logger log = LoggerFactory.getLogger(SyncPlainSnapshot.class);
    private int schemaVersion = SyncVaultEnvelope.CURRENT_SCHEMA_VERSION;
    private String exportedAt;
    private String deviceName;
    private String canonicalSha256;
    private Map<String, String> configFiles = new LinkedHashMap<>();
    private List<SyncedKeyBlob> keyBlobs = new ArrayList<>();
    private Map<String, String> pathToKeyIdMap = new LinkedHashMap<>();
    private Map<String, String> runbookFiles = new LinkedHashMap<>();

    /**
     * 构造空的同步明文快照实例。
     */
    public SyncPlainSnapshot() {
    }

    /**
     * 随快照内嵌打包的 SSH 密钥文件载荷实体。
     */
    public static class SyncedKeyBlob {
        private String keyId;
        private String aliasName;
        private String originalFileName;
        private String originalPath;
        private String privateKeyBase64;
        private String publicKeyBase64;

        /**
         * 构造空的密钥文件载荷实例。
         */
        public SyncedKeyBlob() {
        }

        /**
         * 构造完整密钥文件载荷实例。
         *
         * @param keyId            私钥字节内容的 SHA-256 唯一指纹
         * @param aliasName        密钥管理中的别名（可为空）
         * @param originalFileName 原始私钥文件名
         * @param originalPath     来源设备上的原始绝对路径
         * @param privateKeyBase64 私钥原始字节的 Base64 编码
         * @param publicKeyBase64  同名 .pub 公钥字节的 Base64 编码（可选）
         */
        public SyncedKeyBlob(String keyId, String aliasName, String originalFileName,
                             String originalPath, String privateKeyBase64, String publicKeyBase64) {
            this.keyId = keyId;
            this.aliasName = aliasName;
            this.originalFileName = originalFileName;
            this.originalPath = originalPath;
            this.privateKeyBase64 = privateKeyBase64;
            this.publicKeyBase64 = publicKeyBase64;
        }

        public String getKeyId() {
            return keyId;
        }

        public void setKeyId(String keyId) {
            this.keyId = keyId;
        }

        public String getAliasName() {
            return aliasName;
        }

        public void setAliasName(String aliasName) {
            this.aliasName = aliasName;
        }

        public String getOriginalFileName() {
            return originalFileName;
        }

        public void setOriginalFileName(String originalFileName) {
            this.originalFileName = originalFileName;
        }

        public String getOriginalPath() {
            return originalPath;
        }

        public void setOriginalPath(String originalPath) {
            this.originalPath = originalPath;
        }

        public String getPrivateKeyBase64() {
            return privateKeyBase64;
        }

        public void setPrivateKeyBase64(String privateKeyBase64) {
            this.privateKeyBase64 = privateKeyBase64;
        }

        public String getPublicKeyBase64() {
            return publicKeyBase64;
        }

        public void setPublicKeyBase64(String publicKeyBase64) {
            this.publicKeyBase64 = publicKeyBase64;
        }
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public String getExportedAt() {
        return exportedAt;
    }

    public void setExportedAt(String exportedAt) {
        this.exportedAt = exportedAt;
    }

    public String getDeviceName() {
        return deviceName;
    }

    public void setDeviceName(String deviceName) {
        this.deviceName = deviceName;
    }

    public String getCanonicalSha256() {
        return canonicalSha256;
    }

    public void setCanonicalSha256(String canonicalSha256) {
        this.canonicalSha256 = canonicalSha256;
    }

    public Map<String, String> getConfigFiles() {
        if (configFiles == null) {
            configFiles = new LinkedHashMap<>();
        }
        return configFiles;
    }

    public void setConfigFiles(Map<String, String> configFiles) {
        this.configFiles = configFiles != null ? configFiles : new LinkedHashMap<>();
    }

    public List<SyncedKeyBlob> getKeyBlobs() {
        if (keyBlobs == null) {
            keyBlobs = new ArrayList<>();
        }
        return keyBlobs;
    }

    public void setKeyBlobs(List<SyncedKeyBlob> keyBlobs) {
        this.keyBlobs = keyBlobs != null ? keyBlobs : new ArrayList<>();
    }

    public Map<String, String> getPathToKeyIdMap() {
        if (pathToKeyIdMap == null) {
            pathToKeyIdMap = new LinkedHashMap<>();
        }
        return pathToKeyIdMap;
    }

    public void setPathToKeyIdMap(Map<String, String> pathToKeyIdMap) {
        this.pathToKeyIdMap = pathToKeyIdMap != null ? pathToKeyIdMap : new LinkedHashMap<>();
    }

    public Map<String, String> getRunbookFiles() {
        if (runbookFiles == null) {
            runbookFiles = new LinkedHashMap<>();
        }
        return runbookFiles;
    }

    public void setRunbookFiles(Map<String, String> runbookFiles) {
        this.runbookFiles = runbookFiles != null ? runbookFiles : new LinkedHashMap<>();
    }

    /**
     * 汇总当前快照中各类配置实体的数量，供 UI 变更预览与同步指标统计。
     *
     * @return 实体类型与计数映射字典
     */
    public Map<String, Integer> summarize() {
        Map<String, Integer> result = new LinkedHashMap<>();
        int sessions = countJsonArray(configFiles.get("session_management.json"));
        int projects = countJsonArray(configFiles.get("project_management.json"));
        int keys = countJsonArray(configFiles.get("key_management.json"));
        int commands = countJsonArray(configFiles.get("commands.json"));
        int history = countJsonArray(configFiles.get("history.json"));

        result.put("sessions", sessions);
        result.put("projects", projects);
        result.put("keys", keys);
        result.put("commands", commands);
        result.put("history", history);
        result.put("key_files", keyBlobs != null ? keyBlobs.size() : 0);
        result.put("runbooks", runbookFiles != null ? runbookFiles.size() : 0);
        return result;
    }

    private static int countJsonArray(String json) {
        if (json == null || json.isBlank()) return 0;
        try {
            JsonElement el = JsonParser.parseString(json);
            if (el.isJsonArray()) {
                return el.getAsJsonArray().size();
            }
            if (el.isJsonObject()) {
                return el.getAsJsonObject().size();
            }
        } catch (Exception e) {
            log.trace("解析 JSON 元素计数异常: {}", e.getMessage());
        }
        return 0;
    }
}
