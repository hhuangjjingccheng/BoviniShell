package com.jgl.fxshell.controller;

import com.jgl.fxshell.model.CommandItem;
import com.jgl.fxshell.utils.I18nUtils;
import javafx.fxml.FXML;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import com.jgl.fxshell.config.I18nKeys;
import javafx.stage.Stage;

/**
 * 添加命令对话框的控制器类 (Add Command Dialog Controller)。
 * 对应add-command-dialog.fxml
 * <p>
 * 负责处理用户添加或编辑自定义快捷命令时的弹窗交互逻辑，
 * 包含命令名称、命令内容的输入，以及附加换行符选项的设置，
 * 此外还提供了快捷插入占位符参数（<参数1> 到 <参数5>）的功能。
 */
public class AddCommandDialogController {

    /** 绑定的命令名称输入框 */
    @FXML private TextField nameField;
    
    /** 绑定的命令内容多行文本域 */
    @FXML private TextArea commandArea;
    
    /** 绑定的追加换行符复选框选项 */
    @FXML private CheckBox appendCrCheck;

    /** 标识用户是否点击了“确定”按钮以提交数据 */
    private boolean isOkClicked = false;
    
    /** 最终生成的命令数据模型实例 */
    private CommandItem commandItem;
    
    /** 当前对话框所在的 Stage 对象，用于控制窗口关闭 */
    private Stage dialogStage;

    /**
     * 设置当前对话框的 Stage 对象。
     * @param dialogStage 要控制的对话框 Stage
     */
    public void setDialogStage(Stage dialogStage) {
        this.dialogStage = dialogStage;
    }

    /**
     * 判断用户是否通过点击“确定”提交了表单。
     * @return 如果点击了“确定”返回 true，点击“取消”或直接关闭窗口返回 false
     */
    public boolean isOkClicked() {
        return isOkClicked;
    }

    /**
     * 获取用户在对话框中输入的最终命令对象数据。
     * @return 封装好的 CommandItem 对象
     */
    public CommandItem getCommandItem() {
        return commandItem;
    }

    /**
     * 编辑模式下，初始化已有的命令数据到对话框中。
     * @param item 要编辑的命令对象
     */
    public void initData(CommandItem item) {
        if (item != null) {
            nameField.setText(item.getName());
            commandArea.setText(item.getCommandText());
            appendCrCheck.setSelected(item.isAppendCr());
        }
    }

    /** 
     * 在文本框光标处插入参数 1 占位符 
     */
    @FXML
    private void insertParam1() { insertParam(I18nUtils.getString(I18nKeys.CMD_DIALOG_PARAM1_VAL)); }

    /** 
     * 在文本框光标处插入参数 2 占位符 
     */
    @FXML
    private void insertParam2() { insertParam(I18nUtils.getString(I18nKeys.CMD_DIALOG_PARAM2_VAL)); }

    /** 
     * 在文本框光标处插入参数 3 占位符 
     */
    @FXML
    private void insertParam3() { insertParam(I18nUtils.getString(I18nKeys.CMD_DIALOG_PARAM3_VAL)); }

    /** 
     * 在文本框光标处插入参数 4 占位符 
     */
    @FXML
    private void insertParam4() { insertParam(I18nUtils.getString(I18nKeys.CMD_DIALOG_PARAM4_VAL)); }

    /** 
     * 在文本框光标处插入参数 5 占位符 
     */
    @FXML
    private void insertParam5() { insertParam(I18nUtils.getString(I18nKeys.CMD_DIALOG_PARAM5_VAL)); }

    /**
     * 在命令输入文本域的当前光标位置处插入指定的字符串参数。
     * 插入完成后会重新请求焦点，确保用户可以继续顺畅输入。
     * 
     * @param param 需要插入的字符串内容
     */
    private void insertParam(String param) {
        int caretPosition = commandArea.getCaretPosition();
        commandArea.insertText(caretPosition, param);
        commandArea.requestFocus();
    }

    /**
     * 处理用户点击“确定/保存”按钮的事件。
     * 会进行基本校验，若校验通过则生成 CommandItem 实例，标记为成功并关闭对话框。
     */
    @FXML
    private void handleOk() {
        // 如果命令名称为空或全是空格，则直接返回，拒绝提交
        if (nameField.getText() == null || nameField.getText().trim().isEmpty()) {
            return; // 可以在这里显示错误消息
        }
        
        // 构造命令对象
        commandItem = new CommandItem(
            nameField.getText().trim(),
            commandArea.getText() != null ? commandArea.getText() : "",
            appendCrCheck.isSelected()
        );
        
        isOkClicked = true;
        dialogStage.close();
    }

    /**
     * 处理用户点击“取消”按钮的事件。
     * 取消操作不保存任何数据，直接关闭对话框。
     */
    @FXML
    private void handleCancel() {
        dialogStage.close();
    }
}
