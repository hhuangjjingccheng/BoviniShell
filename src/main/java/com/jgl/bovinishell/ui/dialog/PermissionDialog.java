package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.utils.I18nUtils;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Window;

/**
 * 文件或目录权限设置对话框。
 * 用于展示和修改目标文件或目录的读、写、执行权限。
 */
public class PermissionDialog extends Dialog<PermissionDialog.PermissionResult> {

    /**
     * 权限设置结果实体类。
     * 封装了最终选定的权限值及递归应用的相关选项。
     */
    public static class PermissionResult {
        public final int permissions;
        public final boolean recursive;
        public final int targetFlag; // 0=所有, 1=仅文件, 2=仅目录

        /**
         * 构造权限结果对象。
         *
         * @param permissions 最终确定的权限整型值
         * @param recursive 是否递归应用到子文件/子目录
         * @param targetFlag 递归应用目标标识（0=所有, 1=仅文件, 2=仅目录）
         */
        public PermissionResult(int permissions, boolean recursive, int targetFlag) {
            this.permissions = permissions;
            this.recursive = recursive;
            this.targetFlag = targetFlag;
        }
    }

    private final CheckBox ownerRead;
    private final CheckBox ownerWrite;
    private final CheckBox ownerExecute;

    private final CheckBox groupRead;
    private final CheckBox groupWrite;
    private final CheckBox groupExecute;

    private final CheckBox otherRead;
    private final CheckBox otherWrite;
    private final CheckBox otherExecute;

    private final CheckBox recursiveCheck;
    private final RadioButton applyAllRadio;
    private final RadioButton applyFileRadio;
    private final RadioButton applyDirRadio;

    /**
     * 构造权限对话框实例。
     *
     * @param owner 所属父窗口
     * @param filename 目标文件名或目录名
     * @param currentPerms 当前的权限值
     * @param isDirectory 目标是否为目录
     */
    public PermissionDialog(Window owner, String filename, int currentPerms, boolean isDirectory) {
        if (owner != null) {
            initOwner(owner);
        }
        setTitle(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_TITLE));
        setHeaderText(null);

        ButtonType confirmButtonType = new ButtonType(I18nUtils.getString(I18nKeys.CMD_DIALOG_OK), ButtonBar.ButtonData.OK_DONE);
        ButtonType cancelButtonType = new ButtonType(I18nUtils.getString(I18nKeys.CMD_DIALOG_CANCEL), ButtonBar.ButtonData.CANCEL_CLOSE);
        getDialogPane().getButtonTypes().addAll(confirmButtonType, cancelButtonType);

        VBox content = new VBox(10);
        content.setPadding(new Insets(10, 20, 10, 20));

        Label nameLabel = new Label(filename);
        nameLabel.getStyleClass().add("permission-dialog-name");
        content.getChildren().add(nameLabel);

        // 辅助方法，用于创建复选框组
        ownerRead = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_READ));
        ownerWrite = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_WRITE));
        ownerExecute = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_EXECUTE));
        content.getChildren().add(createPermGroup(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_OWNER), ownerRead, ownerWrite, ownerExecute));

        groupRead = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_READ));
        groupWrite = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_WRITE));
        groupExecute = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_EXECUTE));
        content.getChildren().add(createPermGroup(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_GROUP), groupRead, groupWrite, groupExecute));

        otherRead = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_READ));
        otherWrite = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_WRITE));
        otherExecute = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_EXECUTE));
        content.getChildren().add(createPermGroup(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_OTHER), otherRead, otherWrite, otherExecute));

        // 递归应用部分
        VBox recursiveBox = new VBox(10);
        recursiveBox.getStyleClass().add("permission-dialog-recursive");

        recursiveCheck = new CheckBox(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_RECURSIVE));

        applyAllRadio = new RadioButton(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_APPLY_ALL));
        applyFileRadio = new RadioButton(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_APPLY_FILE));
        applyDirRadio = new RadioButton(I18nUtils.getString(I18nKeys.SFTP_DIALOG_PERM_APPLY_DIR));

        ToggleGroup radioGroup = new ToggleGroup();
        applyAllRadio.setToggleGroup(radioGroup);
        applyFileRadio.setToggleGroup(radioGroup);
        applyDirRadio.setToggleGroup(radioGroup);
        applyAllRadio.setSelected(true);

        VBox radioBox = new VBox(8, applyAllRadio, applyFileRadio, applyDirRadio);
        radioBox.setPadding(new Insets(0, 0, 0, 25));

        // 绑定禁用属性
        radioBox.disableProperty().bind(recursiveCheck.selectedProperty().not());

        recursiveBox.getChildren().addAll(recursiveCheck, radioBox);

        if (!isDirectory) {
            recursiveBox.setDisable(true);
        }

        content.getChildren().add(recursiveBox);

        getDialogPane().setContent(content);

        // 初始化复选框状态
        initializeCheckboxes(currentPerms);

        setResultConverter(dialogButton -> {
            if (dialogButton == confirmButtonType) {
                int finalPerm = calculatePermissions();
                int target = 0;
                if (applyFileRadio.isSelected()) target = 1;
                else if (applyDirRadio.isSelected()) target = 2;
                return new PermissionResult(finalPerm, recursiveCheck.isSelected(), target);
            }
            return null;
        });

        Platform.runLater(() -> {
            if (getDialogPane().getScene() != null && getDialogPane().getScene().getWindow() != null) {
                getDialogPane().getScene().getWindow().sizeToScene();
            }
        });
    }

    private TitledPane createPermGroup(String title, CheckBox r, CheckBox w, CheckBox x) {
        HBox box = new HBox(15, r, w, x);
        box.setPadding(new Insets(8, 10, 8, 10));
        TitledPane pane = new TitledPane(title, box);
        pane.setCollapsible(false);
        pane.getStyleClass().add("permission-dialog-pane");
        return pane;
    }

    private void initializeCheckboxes(int perms) {
        // 拥有者：位 6,7,8 (0400, 0200, 0100)
        ownerRead.setSelected((perms & 0400) != 0);
        ownerWrite.setSelected((perms & 0200) != 0);
        ownerExecute.setSelected((perms & 0100) != 0);

        // 用户组：位 3,4,5 (0040, 0020, 0010)
        groupRead.setSelected((perms & 0040) != 0);
        groupWrite.setSelected((perms & 0020) != 0);
        groupExecute.setSelected((perms & 0010) != 0);

        // 其他人：位 0,1,2 (0004, 0002, 0001)
        otherRead.setSelected((perms & 0004) != 0);
        otherWrite.setSelected((perms & 0002) != 0);
        otherExecute.setSelected((perms & 0001) != 0);
    }

    private int calculatePermissions() {
        int perms = 0;
        if (ownerRead.isSelected()) perms |= 0400;
        if (ownerWrite.isSelected()) perms |= 0200;
        if (ownerExecute.isSelected()) perms |= 0100;

        if (groupRead.isSelected()) perms |= 0040;
        if (groupWrite.isSelected()) perms |= 0020;
        if (groupExecute.isSelected()) perms |= 0010;

        if (otherRead.isSelected()) perms |= 0004;
        if (otherWrite.isSelected()) perms |= 0002;
        if (otherExecute.isSelected()) perms |= 0001;
        return perms;
    }
}
