package com.jgl.bovinishell.service;

import com.jgl.bovinishell.config.I18nKeys;

import java.io.File;
import java.util.Collections;
import java.util.Map;
import java.util.Set;

/**
 * 核心配置导入与导出服务接口。
 * <p>
 * 支持对以下 5 个核心配置文件的全量/自定义导入导出：
 * 1. command_management.json（自定义命令与分类脚本）
 * 2. history.json（终端命令执行历史）
 * 3. key_management.json（SSH 密钥凭据配置）
 * 4. project_management.json（工程项目与分组结构）
 * 5. sessions.json（SSH 主机会话连接）
 */
public interface ConfigImportExportService {

    /**
     * 配置文件类型定义
     */
    enum ConfigFileType {
        COMMANDS("command_management.json", I18nKeys.IMPORT_EXPORT_TYPE_COMMANDS, I18nKeys.IMPORT_EXPORT_TYPE_COMMANDS_DESC),
        HISTORY("history.json", I18nKeys.IMPORT_EXPORT_TYPE_HISTORY, I18nKeys.IMPORT_EXPORT_TYPE_HISTORY_DESC),
        KEYS("key_management.json", I18nKeys.IMPORT_EXPORT_TYPE_KEYS, I18nKeys.IMPORT_EXPORT_TYPE_KEYS_DESC),
        PROJECTS("project_management.json", I18nKeys.IMPORT_EXPORT_TYPE_PROJECTS, I18nKeys.IMPORT_EXPORT_TYPE_PROJECTS_DESC),
        SESSIONS("sessions.json", I18nKeys.IMPORT_EXPORT_TYPE_SESSIONS, I18nKeys.IMPORT_EXPORT_TYPE_SESSIONS_DESC);

        private final String fileName;
        private final String nameKey;
        private final String descKey;

        ConfigFileType(String fileName, String nameKey, String descKey) {
            this.fileName = fileName;
            this.nameKey = nameKey;
            this.descKey = descKey;
        }

        public String getFileName() {
            return fileName;
        }

        public String getNameKey() {
            return nameKey;
        }

        public String getDescKey() {
            return descKey;
        }

        public static ConfigFileType fromFileName(String fileName) {
            if (fileName == null || fileName.isBlank()) return null;
            String clean = fileName.trim().toLowerCase();
            for (ConfigFileType type : values()) {
                if (type.getFileName().equalsIgnoreCase(clean) || clean.endsWith("/" + type.getFileName().toLowerCase()) || clean.endsWith("\\" + type.getFileName().toLowerCase())) {
                    return type;
                }
            }
            return null;
        }
    }

    /**
     * 导入处理策略
     */
    enum ImportStrategy {
        /**
         * 覆盖替换：清空原仓储现有数据，全量替换为导入数据
         */
        OVERWRITE,
        /**
         * 增量合并：保留现有数据，主键或名称去重合并
         */
        MERGE
    }

    /**
     * 导出结果封装
     */
    class ExportResult {
        private final boolean success;
        private final String targetPath;
        private final int exportedFilesCount;
        private final Map<ConfigFileType, Integer> recordCounts;
        private final String errorMessage;

        public ExportResult(boolean success, String targetPath, int exportedFilesCount,
                            Map<ConfigFileType, Integer> recordCounts, String errorMessage) {
            this.success = success;
            this.targetPath = targetPath;
            this.exportedFilesCount = exportedFilesCount;
            this.recordCounts = recordCounts != null ? Collections.unmodifiableMap(recordCounts) : Collections.emptyMap();
            this.errorMessage = errorMessage;
        }

        public static ExportResult ok(String targetPath, int count, Map<ConfigFileType, Integer> counts) {
            return new ExportResult(true, targetPath, count, counts, null);
        }

        public static ExportResult fail(String errorMessage) {
            return new ExportResult(false, null, 0, null, errorMessage);
        }

        public boolean isSuccess() {
            return success;
        }

        public String getTargetPath() {
            return targetPath;
        }

        public int getExportedFilesCount() {
            return exportedFilesCount;
        }

        public Map<ConfigFileType, Integer> getRecordCounts() {
            return recordCounts;
        }

        public String getErrorMessage() {
            return errorMessage;
        }
    }

    /**
     * 导入结果封装
     */
    class ImportResult {
        private final boolean success;
        private final int importedFilesCount;
        private final Map<ConfigFileType, Integer> recordCounts;
        private final String summaryMessage;
        private final String errorMessage;

        public ImportResult(boolean success, int importedFilesCount,
                            Map<ConfigFileType, Integer> recordCounts,
                            String summaryMessage, String errorMessage) {
            this.success = success;
            this.importedFilesCount = importedFilesCount;
            this.recordCounts = recordCounts != null ? Collections.unmodifiableMap(recordCounts) : Collections.emptyMap();
            this.summaryMessage = summaryMessage;
            this.errorMessage = errorMessage;
        }

        public static ImportResult ok(int count, Map<ConfigFileType, Integer> counts, String summary) {
            return new ImportResult(true, count, counts, summary, null);
        }

        public static ImportResult fail(String errorMessage) {
            return new ImportResult(false, 0, null, null, errorMessage);
        }

        public boolean isSuccess() {
            return success;
        }

        public int getImportedFilesCount() {
            return importedFilesCount;
        }

        public Map<ConfigFileType, Integer> getRecordCounts() {
            return recordCounts;
        }

        public String getSummaryMessage() {
            return summaryMessage;
        }

        public String getErrorMessage() {
            return errorMessage;
        }
    }

    /**
     * 将指定的配置项打包导出为 ZIP 归档文件（内含 manifest.json 元数据）。
     *
     * @param targetZipFile 目标 ZIP 文件
     * @param types         待导出的配置类型集合
     * @return 导出结果
     */
    ExportResult exportToZip(File targetZipFile, Set<ConfigFileType> types);

    /**
     * 导出单个配置文件为独立 JSON。
     *
     * @param type       配置类型
     * @param targetFile 目标 JSON 文件
     * @return 导出结果
     */
    ExportResult exportSingle(ConfigFileType type, File targetFile);

    /**
     * 从 ZIP 归档文件中解压、校验并导入配置。
     *
     * @param zipFile  待导入的 ZIP 文件
     * @param strategy 导入策略 (OVERWRITE / MERGE)
     * @return 导入结果
     */
    ImportResult importFromZip(File zipFile, ImportStrategy strategy);

    /**
     * 导入单个 JSON 文件到指定类型的配置中。
     *
     * @param type     配置类型（若为 null 则自动探测）
     * @param jsonFile JSON 配置文件
     * @param strategy 导入策略
     * @return 导入结果
     */
    ImportResult importSingle(ConfigFileType type, File jsonFile, ImportStrategy strategy);

    /**
     * 自动探测指定 JSON 文件的配置类型。
     *
     * @param jsonFile 待检测文件
     * @return 匹配的类型，无法识别返回 null
     */
    ConfigFileType detectConfigFileType(File jsonFile);

    /**
     * 预检 ZIP 归档包内容（返回各配置文件的记录条数，供弹窗确认展示）。
     *
     * @param zipFile ZIP 文件
     * @return 各配置类型及其记录数
     */
    Map<ConfigFileType, Integer> inspectZip(File zipFile);

    /**
     * 预检单个 JSON 文件记录条数。
     *
     * @param type     配置类型
     * @param jsonFile JSON 文件
     * @return 记录数
     */
    int inspectSingleJson(ConfigFileType type, File jsonFile);
}
