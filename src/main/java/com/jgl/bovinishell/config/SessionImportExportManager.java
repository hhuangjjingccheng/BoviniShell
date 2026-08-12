package com.jgl.bovinishell.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.jgl.bovinishell.BoviniShellApplication;
import com.jgl.bovinishell.utils.ThemeUtils;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.jgl.bovinishell.utils.DialogUtils;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 会话导入与导出逻辑管理器。
 * 负责解析与导出标准 sessions.json 格式配置。
 */
public class SessionImportExportManager {
    private static final Logger log = LoggerFactory.getLogger(SessionImportExportManager.class);
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    /**
     * 导出会话配置入口（带选择范围弹窗）。
     *
     * @param currentFolder 当前选中的文件夹名称（作为默认导出目标）
     * @param parentStage   弹窗父级 Stage
     * @param onComplete    完成后的刷新回调
     */
    public static void exportSessions(String currentFolder, Stage parentStage, Runnable onComplete) {
        Stage owner = parentStage != null ? parentStage : BoviniShellApplication.getPrimaryStage();
        SessionContainer fullContainer = SessionManager.loadContainer();

        if (fullContainer.getFolders().isEmpty()) {
            DialogUtils.showInformation(I18nKeys.SESSION_EXPORT_NO_DATA);
            return;
        }

        String effectiveFolder = (currentFolder != null && !currentFolder.trim().isEmpty()) 
                ? currentFolder : AppConstants.DEFAULT_FOLDER;

        // 弹窗选择导出范围：1. 当前文件夹 2. 全部文件夹
        Dialog<String> selectionDialog = new Dialog<>();
        ThemeUtils.applyCurrentTheme(selectionDialog);
        selectionDialog.setTitle("导出会话配置");
        selectionDialog.setHeaderText(null);
        if (owner != null) selectionDialog.initOwner(owner);

        ButtonType confirmBtnType = new ButtonType("下一步", ButtonBar.ButtonData.OK_DONE);
        selectionDialog.getDialogPane().getButtonTypes().addAll(confirmBtnType, ButtonType.CANCEL);

        VBox content = new VBox(12);
        content.setPadding(new Insets(15));
        content.setPrefWidth(340);

        Label label = new Label("请选择导出的服务器会话范围：");
        label.setStyle("-fx-font-weight: bold;");

        ToggleGroup scopeGroup = new ToggleGroup();
        RadioButton currentFolderRadio = new RadioButton("当前文件夹 [" + effectiveFolder + "] 的所有服务器");
        currentFolderRadio.setToggleGroup(scopeGroup);
        currentFolderRadio.setSelected(true);

        RadioButton allFoldersRadio = new RadioButton("全部文件夹及所有服务器会话");
        allFoldersRadio.setToggleGroup(scopeGroup);

        content.getChildren().addAll(label, currentFolderRadio, allFoldersRadio);
        selectionDialog.getDialogPane().setContent(content);

        // 应用按钮样式
        Node okButton = selectionDialog.getDialogPane().lookupButton(confirmBtnType);
        if (okButton != null) okButton.getStyleClass().addAll("flat-btn", "flat-btn-success");
        Node cancelBtn = selectionDialog.getDialogPane().lookupButton(ButtonType.CANCEL);
        if (cancelBtn != null) cancelBtn.getStyleClass().addAll("flat-btn", "flat-btn-secondary");

        selectionDialog.setResultConverter(dialogButton -> {
            if (dialogButton == confirmBtnType) {
                return currentFolderRadio.isSelected() ? "CURRENT" : "ALL";
            }
            return null;
        });

        Optional<String> result = selectionDialog.showAndWait();
        if (!result.isPresent()) {
            return;
        }

        String scopeChoice = result.get();
        SessionContainer containerToExport = new SessionContainer();

        if ("CURRENT".equals(scopeChoice)) {
            for (SessionFolder sf : fullContainer.getFolders()) {
                if (effectiveFolder.equals(sf.getName())) {
                    containerToExport.getFolders().add(sf);
                    break;
                }
            }
            if (containerToExport.getFolders().isEmpty()) {
                containerToExport.getFolders().add(new SessionFolder(effectiveFolder, new ArrayList<>()));
            }
        } else {
            containerToExport = fullContainer;
        }

        // 弹出文件保存对话框（默认名称 sessions.json）
        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("保存导出的 JSON 会话文件");
        fileChooser.setInitialFileName("sessions.json");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON 文件 (*.json)", "*.json"));

        File targetFile = fileChooser.showSaveDialog(owner);
        if (targetFile == null) {
            return;
        }

        try (OutputStreamWriter writer = new OutputStreamWriter(new FileOutputStream(targetFile), StandardCharsets.UTF_8)) {
            gson.toJson(containerToExport, writer);

            // 统计导出数量
            int folderCount = containerToExport.getFolders().size();
            int sessionCount = containerToExport.getFolders().stream()
                    .mapToInt(f -> f.getSessions().size()).sum();

            // 完成后弹出确认框并展示保存的文件路径和名称
            DialogUtils.showInformationDirectly(
                I18nUtils.getString(I18nKeys.SESSION_EXPORT_SUCCESS_HEADER) + "\n\n" +
                String.format(I18nUtils.getString(I18nKeys.SESSION_EXPORT_SUCCESS_CONTENT),
                    targetFile.getName(),
                    targetFile.getAbsolutePath(),
                    folderCount,
                    sessionCount)
            );

            if (onComplete != null) {
                onComplete.run();
            }
        } catch (Exception e) {
            log.error("Failed to export sessions", e);
            DialogUtils.showErrorDirectly(String.format(I18nUtils.getString(I18nKeys.SESSION_EXPORT_FAILED), e.getMessage()));
        }
    }

    /**
     * 导入对话框与逻辑处理。
     *
     * @param parentStage 弹窗父级 Stage
     * @param onComplete  完成后的刷新回调
     */
    public static void importSessions(Stage parentStage, Runnable onComplete) {
        Stage owner = parentStage != null ? parentStage : BoviniShellApplication.getPrimaryStage();

        FileChooser fileChooser = new FileChooser();
        fileChooser.setTitle("选择要导入的 JSON 会话文件");
        fileChooser.setInitialFileName("sessions.json");
        fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("JSON 文件 (*.json)", "*.json"));

        File fileToImport = fileChooser.showOpenDialog(owner);
        if (fileToImport == null || !fileToImport.exists()) {
            return;
        }

        try (InputStreamReader reader = new InputStreamReader(new FileInputStream(fileToImport), StandardCharsets.UTF_8)) {
            JsonElement element = JsonParser.parseReader(reader);
            SessionContainer importedContainer = null;

            if (element != null && element.isJsonObject()) {
                importedContainer = gson.fromJson(element, SessionContainer.class);
            } else if (element != null && element.isJsonArray()) {
                JsonArray array = element.getAsJsonArray();
                List<SessionConfig> legacyList = new ArrayList<>();
                for (JsonElement item : array) {
                    SessionConfig config = gson.fromJson(item, SessionConfig.class);
                    if (config != null) {
                        legacyList.add(config);
                    }
                }
                importedContainer = convertLegacyListToContainer(legacyList);
            }

            if (importedContainer == null || importedContainer.getFolders().isEmpty()) {
                DialogUtils.showWarning(I18nKeys.SESSION_IMPORT_NO_DATA);
                return;
            }

            // 合并到现有的 SessionContainer
            SessionContainer currentContainer = SessionManager.loadContainer();
            Map<String, SessionFolder> folderMap = new LinkedHashMap<>();

            for (SessionFolder sf : currentContainer.getFolders()) {
                if (sf.getName() != null) {
                    folderMap.put(sf.getName(), sf);
                }
            }

            int importedSessionCount = 0;
            int newFolderCount = 0;

            for (SessionFolder importedFolder : importedContainer.getFolders()) {
                String fname = importedFolder.getName() != null ? importedFolder.getName() : AppConstants.DEFAULT_FOLDER;
                SessionFolder existingFolder = folderMap.get(fname);

                if (existingFolder == null) {
                    folderMap.put(fname, importedFolder);
                    newFolderCount++;
                    importedSessionCount += importedFolder.getSessions().size();
                } else {
                    Set<String> existingIds = new HashSet<>();
                    Set<String> existingHosts = new HashSet<>();
                    for (SessionConfig sc : existingFolder.getSessions()) {
                        if (sc.getId() != null) existingIds.add(sc.getId());
                        if (sc.getHost() != null) existingHosts.add(sc.getHost() + ":" + sc.getPort());
                    }

                    for (SessionConfig newSession : importedFolder.getSessions()) {
                        String sessionHostKey = newSession.getHost() + ":" + newSession.getPort();
                        if (!existingIds.contains(newSession.getId()) && !existingHosts.contains(sessionHostKey)) {
                            existingFolder.getSessions().add(newSession);
                            importedSessionCount++;
                        }
                    }
                }
            }

            SessionContainer mergedContainer = new SessionContainer(new ArrayList<>(folderMap.values()));
            SessionManager.saveContainer(mergedContainer);

            DialogUtils.showInformationDirectly(
                I18nUtils.getString(I18nKeys.SESSION_IMPORT_SUCCESS_HEADER) + "\n\n" +
                String.format(I18nUtils.getString(I18nKeys.SESSION_IMPORT_SUCCESS_CONTENT),
                    fileToImport.getName(),
                    newFolderCount,
                    importedSessionCount)
            );

            if (onComplete != null) {
                onComplete.run();
            }
        } catch (Exception e) {
            log.error("Failed to import sessions", e);
            DialogUtils.showErrorDirectly(String.format(I18nUtils.getString(I18nKeys.SESSION_IMPORT_FAILED), e.getMessage()));
        }
    }

    /**
     * 将遗留的旧版会话列表转换为当前版本的会话容器。
     *
     * @param legacySessions 旧版会话配置列表
     * @return 转换后的会话容器
     */
    private static SessionContainer convertLegacyListToContainer(List<SessionConfig> legacySessions) {
        Map<String, SessionFolder> map = new LinkedHashMap<>();
        for (SessionConfig config : legacySessions) {
            String folder = config.getFolderName() != null ? config.getFolderName() : AppConstants.DEFAULT_FOLDER;
            map.computeIfAbsent(folder, k -> new SessionFolder(k, new ArrayList<>()))
               .getSessions().add(config);
        }
        return new SessionContainer(new ArrayList<>(map.values()));
    }
}
