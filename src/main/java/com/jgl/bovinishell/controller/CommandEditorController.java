package com.jgl.bovinishell.controller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import com.jgl.bovinishell.components.ExpandableSearchBox;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConfigManager;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.CheckSessionEvent;
import com.jgl.bovinishell.core.event.SendCommandEvent;
import com.jgl.bovinishell.core.event.ToggleToolWindowEvent;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.stage.Modality;
import javafx.stage.Stage;
import com.jgl.bovinishell.utils.ThemeUtils;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * 命令编辑器控制器 (Command Editor Controller)。
 * <p>
 * 该控制器负责管理底部或者侧边栏的“快捷命令编辑器”面板。
 * 核心功能包括：
 * 1. 展现支持分组（分类）的预设命令。
 * 2. 通过选项卡切换不同的命令分类，并在流式布局中列出对应命令。
 * 3. 支持对分类或命令的实时检索和过滤。
 * 4. 可配置地将生成的命令文本发送到当前选中的终端，或者群发到所有已打开的终端。
 * 5. 支持对命令与分类右键菜单的管理（增删改查）。
 */
public class CommandEditorController {
    private static final Logger log = LoggerFactory.getLogger(CommandEditorController.class);


    /** 命令分类选项卡横向滚动的容器 */
    @FXML private ScrollPane categoryScrollPane;
    
    /** 实际容纳命令分类 ToggleButton 的水平容器 */
    @FXML private HBox categoryTabContainer;
    
    /** 命令按钮列表区域的滚动容器 */
    @FXML private ScrollPane commandScrollPane;
    
    /** 实际容纳命令按钮的流式布局容器（自动换行排布） */
    @FXML private FlowPane commandFlowPane;
    
    /** 左侧卡片面板（包裹分类选项卡和命令按钮列表的背景框） */
    @FXML private VBox leftCardPanel;
    
    /** 右侧卡片面板（包裹文本域和发送按钮区域的背景框） */
    @FXML private VBox rightCardPanel;
    
    /** 左侧顶部用于放置搜索框的容器 */
    @FXML private HBox searchContainer;
    
    /** 用于展示待发送命令内容的输入编辑文本域 */
    @FXML private TextArea commandTextArea;
    
    /** 切换发送模式（左侧脚本 vs 手动输入）的开关按钮 */
    @FXML private ToggleButton sendModeToggleBtn;
    
    /** 选择发送目标的下拉菜单（当前会话 / 全部会话） */
    @FXML private MenuButton sendTargetMenuBtn;
    
    /** 选项下拉菜单 */
    @FXML private MenuButton optionsMenuBtn;
    
    // 状态记录
    private final com.jgl.bovinishell.model.CommandEditorModel model = new com.jgl.bovinishell.model.CommandEditorModel();
    private final com.jgl.bovinishell.core.CommandService commandService = new com.jgl.bovinishell.core.CommandService();
    private CommandStorageManager storageManager;
/** 本组件绑定的 FXML 根级 SplitPane 容器 */
    @FXML private SplitPane rootPane;
/**
     * 基础初始化。
     */
    public void init() {
    }

    /**
     * FXML 节点绑定完毕后的自动初始化回调方法。
     * 负责挂载事件、加载默认数据、执行图形样式的修饰。
     */
    @FXML
    public void initialize() {
        // 为左右卡片面板应用圆角裁剪。
        // JavaFX 的 -fx-background-radius 仅能圆角化节点自身的背景绘制；
        // 它并不会裁剪子节点。因此使用 Rectangle 裁剪是唯一可靠的方法。
        applyRoundedClip(leftCardPanel, 16);
        applyRoundedClip(rightCardPanel, 16);
        
        // 初始化发送目标下拉选项：当前会话 / 文件夹会话 / 全部会话
        List<String> targets = java.util.Arrays.asList(
            I18nUtils.getString(I18nKeys.CMDEDITOR_CURRENT_SESSION),
            I18nUtils.getString(I18nKeys.CMDEDITOR_FOLDER_SESSIONS),
            I18nUtils.getString(I18nKeys.CMDEDITOR_ALL_SESSIONS)
        );
        model.setCurrentSendTarget(targets.get(0));
        com.jgl.bovinishell.utils.MenuUtils.setupSelectableMenu(sendTargetMenuBtn, targets, model.getCurrentSendTarget(), selected -> {
            model.setCurrentSendTarget(selected);
        });

        // 初始化选项菜单
        setupOptionsMenu();
        
        // 初始化搜索框栏
        new CommandSearchHelper(this, model, categoryTabContainer, categoryScrollPane).setupSearchContainer(searchContainer);

        // 监听文本域里的组合键：当按下快捷键 Enter 时执行发送
        commandTextArea.addEventFilter(KeyEvent.KEY_PRESSED, event -> {
            if (event.getCode() == KeyCode.ENTER && event.isShortcutDown()) {
                handleSendAction();
                event.consume();
            }
        });

        // 鼠标滚轮水平滚动（利用了 deltaY 翻译成水平 Hvalue，实现鼠标滚轮左右滑动）
        categoryScrollPane.setOnScroll(event -> {
            if (event.getDeltaY() != 0) {
                double delta = event.getDeltaY() * 3;
                double contentWidth = categoryTabContainer.getBoundsInLocal().getWidth();
                double viewportWidth = categoryScrollPane.getViewportBounds().getWidth();
                if (contentWidth > viewportWidth) {
                    double hvalue = categoryScrollPane.getHvalue() - delta / (contentWidth - viewportWidth);
                    categoryScrollPane.setHvalue(Math.max(0, Math.min(1, hvalue)));
                }
                event.consume();
            }
        });

        // 初始化切换按钮图标
        javafx.scene.Node switchLeftIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/switch-left-rounded.svg"), AppConstants.COLOR_ICON_NORMAL, 18);
        javafx.scene.Node switchRightIcon = SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/switch-right-rounded.svg"), AppConstants.COLOR_ICON_NORMAL, 18);
        sendModeToggleBtn.setGraphic(switchLeftIcon);
        
        sendModeToggleBtn.setOnAction(e -> {
            model.setManualMode(sendModeToggleBtn.isSelected());
            sendModeToggleBtn.setGraphic(model.isManualMode() ? switchRightIcon : switchLeftIcon);
            
            if (!model.isManualMode() && model.getCurrentCommand() != null) {
                commandTextArea.setText(model.getCurrentCommand().getCommandText());
            } else if (model.isManualMode()) {
                commandTextArea.clear();
            }
        });

        // 监听命令编辑框实时更新当前命令对象的内存模型
        commandTextArea.textProperty().addListener((obs, oldVal, newVal) -> {
            if (!model.isManualMode() && model.getCurrentCommand() != null && newVal != null) {
                model.getCurrentCommand().setCommandText(newVal);
            }
        });

        // 加载持久化配置
        model.setCategories(commandService.loadCategories());
        storageManager = new CommandStorageManager(model, commandService, this::refreshTabs, this::refreshCommands);


        if (!model.getCategories().isEmpty()) {
            model.setCurrentCategory(model.getCategories().get(0));
        }

        refreshTabs();
        setupContextMenu();
    }

    /**
     * 执行 saveCategories 相关的操作逻辑。*/
    
    
    /**
     * 无参刷新分类选项卡：全量重新渲染。
     */
    public void refreshTabs() {
        refreshTabs(null);
    }

    /**
     * 完全重建：清空并重新创建所有的选项卡按钮。
     * 仅在非实时搜索模式下调用，以避免中断输入法（IME）的组合输入。
     * @param searchQuery 用于对选项卡进行排序的搜索词，可为 null
     */
    public void refreshTabs(String searchQuery) {
        categoryTabContainer.getChildren().clear();
        ToggleGroup tabToggleGroup = new ToggleGroup();

        // 当存在搜索词时，将匹配的分类名排到前面
        List<CommandCategory> displayOrder = new ArrayList<>(model.getCategories());
        if (searchQuery != null && !searchQuery.isEmpty()) {
            String query = searchQuery.toLowerCase();
            displayOrder.sort((a, b) -> {
                boolean aMatch = a.getName().toLowerCase().contains(query);
                boolean bMatch = b.getName().toLowerCase().contains(query);
                if (aMatch && !bMatch) return -1;
                if (!aMatch && bMatch) return 1;
                return 0;
            });
        }

        for (CommandCategory cat : displayOrder) {
            ToggleButton btn = new ToggleButton(cat.getName());
            btn.setGraphic(SvgUtils.createSvgIconNode(
                    SvgUtils.parseSvg("/icon/folder.svg"), AppConstants.COLOR_ICON_NORMAL));
            btn.setUserData(cat);
            btn.setToggleGroup(tabToggleGroup);
            btn.getStyleClass().add("cmd-editor-btn");
            btn.setMinWidth(Region.USE_PREF_SIZE);

            if (searchQuery != null && !searchQuery.isEmpty()) {
                boolean matches = cat.getName().toLowerCase().contains(searchQuery.toLowerCase());
                btn.setOpacity(matches ? 1.0 : 0.4); // 不匹配的变灰
            }

            // 若是当前选中的类别则立刻设置为激活状态并加载该类别下的按钮
            boolean isSelected = (cat == model.getCurrentCategory());
            if (isSelected) {
                btn.setSelected(true);
                refreshCommands();
            }

            btn.setOnAction(e -> {
                if (!btn.isSelected()) {
                    btn.setSelected(true);
                } else {
                    model.setCurrentCategory(cat);
                    refreshCommands();
                }
            });

            categoryTabContainer.getChildren().add(btn);
        }
    }

    /**
     * 根据搜索查询条件对选项卡按钮进行过滤和重新排序。
     *
     * <p>该方法仅由防抖回调调用（用户停止输入后 300 毫秒执行），因此执行时输入法的组合已始终完成
     * —— 这意味着使用 {@code setAll()} 和重新排序是安全的，并且不会中断输入法状态。
     *
     * <ul>
     *   <li>空查询：以完全不透明的状态恢复原始分类顺序。</li>
     *   <li>非空查询：匹配到的文件夹移至最前方并保持完全不透明；未匹配的文件夹随之其后并设为 40% 不透明度。</li>
     * </ul>
     * @param searchQuery 搜索关键词
     */
    
    /**
     * 根据当前所选中的类别（model.getCurrentCategory()），重新生成该类别下的所有命令按钮。
     */
    private void refreshCommands() {
        commandFlowPane.getChildren().clear();
        ToggleGroup commandToggleGroup = new ToggleGroup();
        if (model.getCurrentCategory() == null) return;
        
        for (CommandItem cmd : model.getCurrentCategory().getCommands()) {
            ToggleButton cmdBtn = new ToggleButton(cmd.getName());
            Node shellIcon = SvgUtils.createSvgIconNode(
                    SvgUtils.parseSvg("/icon/file-type-shell.svg"));
            cmdBtn.setGraphic(shellIcon);
            cmdBtn.setGraphicTextGap(5);
            cmdBtn.setToggleGroup(commandToggleGroup);
            cmdBtn.getStyleClass().add("cmd-editor-btn");
            cmdBtn.setMinWidth(Region.USE_PREF_SIZE);
            
            if (cmd == model.getCurrentCommand()) {
                cmdBtn.setSelected(true);
            }
            
            // 点击某一具体命令后：将其文本回显至文本域中供编辑，并同步回车配置选项
            cmdBtn.setOnAction(e -> {
                if (!cmdBtn.isSelected()) {
                    cmdBtn.setSelected(true);
                }
                model.setCurrentCommand(cmd);
                
                // 自动切换为脚本模式（如果有的话）
                if (model.isManualMode()) {
                    sendModeToggleBtn.setSelected(false);
                    model.setManualMode(false);
                    try {
                        sendModeToggleBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/switch-left-rounded.svg"), AppConstants.COLOR_ICON_NORMAL, 18));
                    } catch (Exception ex) {
                        log.warn("Failed to load icon", ex);
                    }
                }
                
                commandTextArea.setText(cmd.getCommandText());
                model.setAddCR(cmd.isAppendCr());
                setupOptionsMenu(); // 更新菜单中的勾选状态
            });
            
            // 双击执行当前脚本（发送到当前激活的终端）
            cmdBtn.setOnMouseClicked(event -> {
                if (event.getButton() == javafx.scene.input.MouseButton.PRIMARY && event.getClickCount() == 2) {
                    String command = cmd.getCommandText();
                    if (command == null || command.isEmpty()) return;
                    
                    if (!checkHasTargetSession()) {
                        return;
                    }
                    
                    if (cmd.isAppendCr() && !command.endsWith("\r")) {
                        command += "\r";
                    }
                    
                    sendToActiveTerminal(command);
                    event.consume();
                }
            });
            // 添加右键菜单：编辑、重命名、删除
            ContextMenu cmdContextMenu = new ContextMenu();
            MenuItem editItem = new MenuItem(I18nUtils.getString(I18nKeys.EXPLORER_MENU_EDIT));
            MenuItem renameItem = new MenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME));
            MenuItem deleteItem = new MenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_DELETE));
            
            editItem.setOnAction(e -> {
                try {
                    FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/add-command-dialog.fxml"));
                    loader.setResources(I18nUtils.getBundle());
                    javafx.scene.layout.VBox page = loader.load();
                    
                    Stage dialogStage = new Stage();
                    dialogStage.setTitle(I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME)); // 可以复用这个Title或者写死，其实重命名也不完全对，就叫编辑吧
                    dialogStage.setTitle("编辑命令");
                    dialogStage.initModality(Modality.WINDOW_MODAL);
                    Scene scene = new Scene(page);
                    ThemeUtils.applyCurrentTheme(scene);
                    if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                        boolean isDark = com.jgl.bovinishell.config.AppConstants.THEME_DARK.equalsIgnoreCase(ThemeUtils.getEffectiveTheme());
                        com.jgl.bovinishell.ui.MacThemeHelper.setAppearance(isDark);
                    }
                    dialogStage.setScene(scene);
                    
                    AddCommandDialogController controller = loader.getController();
                    controller.setDialogStage(dialogStage);
                    controller.initData(cmd);
                    
                    dialogStage.showAndWait();
                    
                    if (controller.isOkClicked()) {
                        CommandItem updatedItem = controller.getCommandItem();
                        storageManager.updateCommand(cmd, updatedItem);
                    }
                } catch (IOException ex) {
                    log.error("Exception occurred: ", ex);
                }
            });
            
            renameItem.setOnAction(e -> {
                javafx.scene.control.TextInputDialog dialog = new javafx.scene.control.TextInputDialog(cmd.getName());
                dialog.setTitle(I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME));
                dialog.setHeaderText("请输入新的命令名称");
                ThemeUtils.applyCurrentTheme(dialog.getDialogPane().getScene());
                dialog.showAndWait().ifPresent(name -> {
                    CommandItem updated = new CommandItem(name, cmd.getCommandText(), cmd.isAppendCr());
                    storageManager.updateCommand(cmd, updated);
                });
            });
            
            deleteItem.setOnAction(e -> {
                if (model.getCurrentCommand() == cmd) {
                    model.setCurrentCommand(null);
                    commandTextArea.clear();
                }
                storageManager.deleteCommand(cmd);
            });
            
            cmdContextMenu.getItems().addAll(editItem, renameItem, new SeparatorMenuItem(), deleteItem);
            cmdBtn.setContextMenu(cmdContextMenu);

            commandFlowPane.getChildren().add(cmdBtn);
        }
    }
    
    /**
     * 构建包含对分类和命令进行“新建”、“重命名”、“删除”操作的右键全局上下文菜单。
     */
    private void setupContextMenu() {
        ContextMenu contextMenu = new ContextMenu();
        MenuItem newFolderItem = new MenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_NEW_FOLDER));
        MenuItem renameItem = new MenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME));
        MenuItem deleteItem = new MenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_DELETE));
        MenuItem addCommandItem = new MenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_ADD_COMMAND));
        
        // 处理“新建分类/文件夹”事件
        newFolderItem.setOnAction(e -> {
            TextInputDialog dialog = new TextInputDialog(I18nUtils.getString(I18nKeys.CMDEDITOR_NEW_CATEGORY));
            ThemeUtils.applyCurrentTheme(dialog);
            dialog.setTitle(I18nUtils.getString(I18nKeys.CMDEDITOR_NEW_FOLDER_TITLE));
            dialog.setHeaderText(I18nUtils.getString(I18nKeys.CMDEDITOR_PROMPT_FOLDER_NAME));
            Optional<String> result = dialog.showAndWait();
            result.ifPresent(name -> {
                storageManager.addCategory(name);
            });
        });
        
        // 处理“重命名当前分类”事件
        renameItem.setOnAction(e -> {
            if (model.getCurrentCategory() != null) {
                TextInputDialog dialog = new TextInputDialog(model.getCurrentCategory().getName());
                ThemeUtils.applyCurrentTheme(dialog);
                dialog.setTitle(I18nUtils.getString(I18nKeys.CMDEDITOR_RENAME));
                dialog.setHeaderText(I18nUtils.getString(I18nKeys.CMDEDITOR_PROMPT_NEW_FOLDER_NAME));
                Optional<String> result = dialog.showAndWait();
                result.ifPresent(name -> {
                    storageManager.renameCategory(name);
                });
            }
        });
        
        // 处理“删除当前分类”事件
        deleteItem.setOnAction(e -> {
            storageManager.deleteCurrentCategory();
        });
        
        // 处理“添加新命令”弹窗事件
        addCommandItem.setOnAction(e -> openAddCommandDialog());
        
        contextMenu.getItems().addAll(newFolderItem, renameItem, deleteItem, new SeparatorMenuItem(), addCommandItem);
        
        // 将上下文菜单附加到整个左侧栏
        categoryScrollPane.setContextMenu(contextMenu);
        commandScrollPane.setContextMenu(contextMenu);
    }
    
    /**
     * 调出并打开添加新命令项的专属窗口对话框 (AddCommandDialogController)。
     */
    private void openAddCommandDialog() {
        if (model.getCurrentCategory() == null) return;
        
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/add-command-dialog.fxml"));
            loader.setResources(I18nUtils.getBundle());
            VBox page = loader.load();
            
            Stage dialogStage = new Stage();
            dialogStage.setTitle(I18nUtils.getString(I18nKeys.CMDEDITOR_ADD_COMMAND_TITLE));
            dialogStage.initModality(Modality.WINDOW_MODAL);
            Scene scene = new Scene(page);
            ThemeUtils.applyCurrentTheme(scene);
            if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
                boolean isDark = com.jgl.bovinishell.config.AppConstants.THEME_DARK.equalsIgnoreCase(ThemeUtils.getEffectiveTheme());
                com.jgl.bovinishell.ui.MacThemeHelper.setAppearance(isDark);
            }
            dialogStage.setScene(scene);
            
            AddCommandDialogController controller = loader.getController();
            controller.setDialogStage(dialogStage);
            
            dialogStage.showAndWait();
            
            // 如果用户最终通过弹窗点击了确认保存
            if (controller.isOkClicked()) {
                CommandItem newItem = controller.getCommandItem();
                storageManager.addCommand(newItem);
            }
        } catch (IOException e) {
            log.error("Exception occurred: ", e);
        }
    }

    /**
     * 动态构建选项菜单
     */
    private void setupOptionsMenu() {
        optionsMenuBtn.getItems().clear();
        
        javafx.scene.control.MenuItem shortcutItem = com.jgl.bovinishell.utils.MenuUtils.createCustomMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_SEND_SHORTCUT), null, null);
        shortcutItem.setDisable(true);
        shortcutItem.getStyleClass().add("idea-menu-first-item");
        optionsMenuBtn.getItems().add(shortcutItem);
        
        optionsMenuBtn.getItems().add(new javafx.scene.control.SeparatorMenuItem());

        javafx.scene.control.MenuItem clearItem = com.jgl.bovinishell.utils.MenuUtils.createCustomMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_CLEAR_AFTER_SEND) + (model.isClearAfterSend() ? " (√)" : ""), null, () -> {
            model.setClearAfterSend(!model.isClearAfterSend());
            setupOptionsMenu(); // 重新渲染刷新勾选状态
        });
        optionsMenuBtn.getItems().add(clearItem);

        javafx.scene.control.MenuItem crItem = com.jgl.bovinishell.utils.MenuUtils.createCustomMenuItem(I18nUtils.getString(I18nKeys.CMDEDITOR_ADD_CR) + (model.isAddCR() ? " (√)" : ""), null, () -> {
            model.setAddCR(!model.isAddCR());
            if (model.getCurrentCommand() != null) {
                CommandItem updated = new CommandItem(model.getCurrentCommand().getName(), model.getCurrentCommand().getCommandText(), model.isAddCR());
                storageManager.updateCommand(model.getCurrentCommand(), updated);
            }
            setupOptionsMenu(); // 重新渲染刷新勾选状态
        });
        crItem.getStyleClass().add("idea-menu-last-item");
        optionsMenuBtn.getItems().add(crItem);
    }

    private boolean checkHasTargetSession() {
        SendCommandEvent.Target target;
        String sendTarget = model.getCurrentSendTarget();
        if (I18nUtils.getString(I18nKeys.CMDEDITOR_CURRENT_SESSION).equals(sendTarget)) {
            target = SendCommandEvent.Target.CURRENT_SESSION;
        } else if (I18nUtils.getString(I18nKeys.CMDEDITOR_FOLDER_SESSIONS).equals(sendTarget)) {
            target = SendCommandEvent.Target.FOLDER_SESSIONS;
        } else {
            target = SendCommandEvent.Target.ALL_SESSIONS;
        }
        CheckSessionEvent event = new CheckSessionEvent(target);
        EventBusManager.post(event);
        if (!event.isHasSession()) {
            Alert alert = new Alert(Alert.AlertType.WARNING);
            ThemeUtils.applyCurrentTheme(alert);
            alert.setTitle(I18nUtils.getString(I18nKeys.CMDEDITOR_NO_TARGET_SESSION));
            alert.setHeaderText(null);
            alert.setContentText(I18nUtils.getString(I18nKeys.CMDEDITOR_NO_TARGET_SESSION));
            alert.showAndWait();
            return false;
        }
        return true;
    }



    /**
     * 将命令编辑框中的内容持久化保存到左侧所选中的脚本对象中。
     */
    @FXML
    private void handleSaveToFileAction() {
        if (model.getCurrentCommand() != null) {
            // 在手动输入模式下，文本不会自动同步到内存对象，因此在点击保存时需要主动写入
            if (model.isManualMode()) {
                CommandItem updated = new CommandItem(model.getCurrentCommand().getName(), commandTextArea.getText(), model.getCurrentCommand().isAppendCr());
                storageManager.updateCommand(model.getCurrentCommand(), updated);
            } else {
                storageManager.save();
            }
        } else {
            // 若当前未选中任何脚本，调出新增弹窗
            openAddCommandDialog();
        }
    }

    /**
     * 将编辑框里的当前命令发送至选定目标终端中执行。
     */
    @FXML
    private void handleSendAction() {
        String command = commandTextArea.getText();
        if (command.isEmpty()) return;
        
        if (!checkHasTargetSession()) {
            return;
        }
        
        // 若勾选了附加换行，且字符串尚未以后置回车结尾，则追加回车
        if (model.isAddCR() && !command.endsWith("\r")) {
            command += "\r";
        }
        
        // 根据用户的选择，分派到对应的派发器去运行
        String sendTarget = model.getCurrentSendTarget();
        if (I18nUtils.getString(I18nKeys.CMDEDITOR_CURRENT_SESSION).equals(sendTarget)) {
            sendToActiveTerminal(command);
        } else if (I18nUtils.getString(I18nKeys.CMDEDITOR_FOLDER_SESSIONS).equals(sendTarget)) {
            sendToFolderTerminals(command);
        } else if (I18nUtils.getString(I18nKeys.CMDEDITOR_ALL_SESSIONS).equals(sendTarget)) {
            sendToAllTerminals(command);
        }
        
        // 自动清理（仅在手动输入模式下生效，避免清空已保存的脚本内容）
        if (model.isManualMode() && model.isClearAfterSend()) {
            commandTextArea.clear();
        }
    }

    /**
     * 仅向当前激活（处于 TabPane 前台）的终端控制台发送命令串。
     * @param command 要发送执行的命令
     */
    private void sendToActiveTerminal(String command) {
        EventBusManager.post(
            new SendCommandEvent(command, SendCommandEvent.Target.CURRENT_SESSION)
        );
    }

    /**
     * 向当前激活文件夹下的所有终端发送命令。
     * @param command 广播执行的命令
     */
    private void sendToFolderTerminals(String command) {
        EventBusManager.post(
            new SendCommandEvent(command, SendCommandEvent.Target.FOLDER_SESSIONS)
        );
    }

    /**
     * 对应用中所有目前正打开着的终端节点，发起并广播一模一样的命令。
     * @param command 广播执行的命令
     */
    private void sendToAllTerminals(String command) {
        EventBusManager.post(
            new SendCommandEvent(command, SendCommandEvent.Target.ALL_SESSIONS)
        );
    }

    /**
     * 为区域 (Region) 节点应用圆角矩形裁剪，使得其子节点在四个角落能够被正确裁剪。
     * arcSize 参数使用的是 JavaFX 的计量单位（arcWidth/arcHeight），因此设置为 16 即表示 8 像素的视觉圆角半径。
     * @param node 被执行裁剪修改的区域组件
     * @param arcSize 裁剪半径直径，16 对应 8px 圆角
     */
    private void applyRoundedClip(Region node, double arcSize) {
        Rectangle clip = new Rectangle();
        clip.setX(1);
        clip.setY(1);
        clip.setArcWidth(Math.max(0, arcSize - 2));
        clip.setArcHeight(Math.max(0, arcSize - 2));
        clip.widthProperty().bind(node.widthProperty().subtract(2));
        clip.heightProperty().bind(node.heightProperty().subtract(2));
        node.setClip(clip);
    }

    /**
     * 用户点击右上角的最小化箭头时触发的操作。
     */
    @FXML
    private void minimizeCommandEditor() {
        setCommandEditorVisible(false);
    }

    /**
     * 控制这个命令编辑器自身的总体可见性或折叠。
     * @param visible 布尔值：是否展示
     */
    public void setCommandEditorVisible(boolean visible) {
        // 如果想要隐藏，只需发送 ToggleToolWindowEvent
        if (!visible) {
            EventBusManager.post(new ToggleToolWindowEvent("CommandEditor"));
        }
    }

    /**
     * 查询判断本组件目前在界面上是否正处于可见挂载状态。
     * @return 存在于视图树中且已加载完则为 true，否则为 false
     */
    public boolean isCommandEditorVisible() {
        return rootPane != null && rootPane.getParent() != null;
    }

    /**
     * 暴露根级 SplitPane 给外部进行编排。
     */
    public SplitPane getRootPane() {
        return rootPane;
    }
}
