package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.exception.AppException;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.SvgUtils;
import com.jgl.bovinishell.ui.icon.SvgIconData;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Side;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import com.jgl.bovinishell.ssh.SftpFileItem;
import com.jgl.bovinishell.ssh.SftpService;
import com.jgl.bovinishell.ssh.SftpServiceImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.net.URL;
import java.nio.file.attribute.FileTime;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * SFTP 文件浏览器 UI 组件（FXML 版本）。
 *
 * 核心功能：
 * 1. 远端目录树列表展示（文件名、大小、修改时间、权限）。
 * 2. 文件夹进入与返回。
 * 3. 拖拽上传与下载功能。
 * 4. FXML 注入绑定，实现视图逻辑与控制逻辑分离。
 * 5. SVG 矢量图标渲染引擎（支持多路径、多颜色映射）。
 * 6. 完整的右键菜单操作（新建、重命名、权限、编辑等）。
 *
 * 通过 fx:root 模式加载 FXML，实现视图与控制逻辑彻底分离。
 * 外部调用方式保持不变：new SftpBrowserWidget(sshService)
 */
public class SftpBrowserWidget extends VBox {
    private static final Logger log = LoggerFactory.getLogger(SftpBrowserWidget.class);


    /**
     * 表示 sftpClient 的字段。
     */
    private SftpService sftpService;
    private SftpTransferManager transferManager = new SftpTransferManager(this);
    public SftpService getSftpService() { return sftpService; }
    /**
     * 表示 sshService 的字段。
     */
    private final SshService sshService;
    public SshService getSshService() { return sshService; }
    /**
     * 表示 currentPath 的字段。
     */
    private String currentPath = ".";
    public String getCurrentPath() { return currentPath; }
    /**
     * 表示 editCallback 的字段。
     */
    private FileEditCallback editCallback;
    

    
    // 全局国际化资源包，用于根据系统语言环境动态加载字符串资源（中/英）
    /**
     * 表示 BUNDLE 的字段。
     */

    // 串行化所有 SFTP 操作的单线程池，防止 MINA Sshd 抛出 WritePendingException
    /**
     * 表示 sftpExecutor 的字段。
     */


    // =========================================================================
    // FXML 注入控件 (这些对象将由 JavaFX 的 FXML 引擎自动注入赋值)
    // =========================================================================

    @FXML private TextField pathField;
    @FXML private Button backBtn;
    @FXML private TableView<SftpFileItem> fileTable;
    @FXML private TableColumn<SftpFileItem, SftpFileItem> nameCol;
    @FXML private TableColumn<SftpFileItem, String> sizeCol;
    @FXML private TableColumn<SftpFileItem, String> typeCol;
    @FXML private TableColumn<SftpFileItem, String> timeCol;
    @FXML private TableColumn<SftpFileItem, String> permCol;
    @FXML private TableColumn<SftpFileItem, String> ownerCol;
    @FXML private ContextMenu contextMenu;
    @FXML private MenuItem newFolderItem;
    @FXML private MenuItem newFileItem;
    @FXML private SeparatorMenuItem menuSeparator;
    @FXML private MenuItem downloadItem;
    @FXML private MenuItem editItem;
    @FXML private MenuItem renameItem;
    @FXML private MenuItem deleteItem;
    @FXML private MenuItem permissionItem;


    /**
     * 文件编辑回调接口。
     * 由于本类只负责 SFTP 逻辑，真实的文本编辑器 UI 通常由外部主窗体接管。
     */
    public interface FileEditCallback {
        void onEditRequested(String filename, String content, java.util.function.Function<String, java.util.concurrent.CompletableFuture<Void>> saveFn);
    }

    /**
     * 注册文件编辑器回调函数。
     * @param callback 回调函数实例
     */
    public void setEditCallback(FileEditCallback callback) {
        this.editCallback = callback;
    }

    /**
     * 构造函数：初始化 SftpBrowserWidget 组件。
     * 包含预加载 SVG 图标、解析加载 FXML、建立 SFTP 连接并刷新远端列表。
     *
     * @param sshService 提供 SSH/SFTP 会话的基础服务实例
     */
    public SftpBrowserWidget(SshService sshService) {
        this.sshService = sshService;


        // 2. 加载 FXML 布局（fx:root 模式）
        try {
            URL fxmlUrl = getClass().getResource("/fxml/SftpBrowserWidget.fxml");
            FXMLLoader fxmlLoader = new FXMLLoader(fxmlUrl);
            fxmlLoader.setRoot(this);         // 根节点设置为本实例本身 (VBox)
            fxmlLoader.setController(this);   // 控制器指向本类，开启属性注入
            fxmlLoader.setResources(I18nUtils.getBundle());  // 传入国际化绑定以支持形如 text="%key" 的赋值
            fxmlLoader.load();
        } catch (IOException e) {
            throw new RuntimeException("Failed to load SftpBrowserWidget.fxml", e);
        }

        // 3. 尝试建立 SFTP 连接并加载初始目录数据
        if (sshService != null && sshService.getSession() != null) {
            try {
                sftpService = new SftpServiceImpl(sshService);
                loadDirectory(currentPath);
            } catch (Exception e) {
                fileTable.setPlaceholder(new Label(I18nUtils.getString(I18nKeys.SFTP_MSG_INIT_FAILED) + e.getMessage()));
            }
        } else {
            fileTable.setPlaceholder(new Label(I18nUtils.getString(I18nKeys.SFTP_MSG_NO_SSH)));
        }
    }

    /**
     * initialize() 方法会在 FXML 加载并完成 @FXML 注入后由 JavaFX 框架自动调用。
     * 本方法主要负责初始化渲染格式逻辑与各类事件侦听绑定。
     */
    @FXML
    private void initialize() {
        // ======================= 1. 初始化列表列渲染逻辑 =======================

        // 约束列宽策略：恢复为不受限（UNCONSTRAINED），允许横向滚动显示其他列
        fileTable.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        fileTable.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

        // 依然将名称列与表格视口宽度绑定，使其默认（初始不滚动时）恰好撑满整个表格宽度
        // 减去 2px 边框误差，使得标题分隔线完全靠右，隐藏其余列的边缘
        nameCol.prefWidthProperty().bind(fileTable.widthProperty().subtract(2));

        // 文件名列绑定完整的 DirEntry 对象，依靠 CellFactory 进行自定义单元格渲染（包含图标和文本）
        nameCol.setCellValueFactory(cd -> new SimpleObjectProperty<>(cd.getValue()));
        nameCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(SftpFileItem item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                    setTooltip(null);
                } else {
                    setText(item.getFilename());
                    boolean isDir = item.isDirectory();
                    // 利用 SftpFileFormatter 获取构建好的 Icon Node 赋值给 Graphic 节点
                    setGraphic(SftpFileFormatter.getIconForFile(item));
                    
                    // 动态悬浮提示：仅当文件名被截断时，展示 Tooltip
                    setOnMouseEntered(e -> {
                        Text textNode = new Text(item.getFilename());
                        // 文字大致宽度加上图标(约20px)和内边距(约10px)的补偿值 30px
                        if (textNode.getLayoutBounds().getWidth() + 30 > nameCol.getWidth()) {
                            Tooltip tip = new Tooltip(item.getFilename());
                            tip.setShowDelay(Duration.millis(300));
                            tip.setHideDelay(Duration.millis(200));
                            setTooltip(tip);
                        } else {
                            setTooltip(null);
                        }
                    });
                }
            }
        });

        // 格式化文件类型
        typeCol.setCellValueFactory(cd -> {
            boolean isDir = cd.getValue().isDirectory();
            return new SimpleStringProperty(isDir ? I18nUtils.getString(I18nKeys.SFTP_TYPE_FOLDER) : I18nUtils.getString(I18nKeys.SFTP_TYPE_FILE));
        });

        // 格式化文件大小：自动转换为合理的单位(KB, MB, GB...)
        sizeCol.setCellValueFactory(cd -> {
            SftpFileItem item = cd.getValue();
            if (item.isDirectory()) return new SimpleStringProperty("");
            return new SimpleStringProperty(SftpFileFormatter.formatSize(item.getSize()));
        });

        // 格式化修改时间：转化为易读的 yyyy-MM-dd HH:mm:ss
        timeCol.setCellValueFactory(cd -> {
            Long time = cd.getValue().getModifyTimeMillis();
            if (time == null || time == 0) return new SimpleStringProperty("");
            return new SimpleStringProperty(SftpFileFormatter.formatModifiedTime(time));
        });

        // 格式化权限为 Linux 标准格式字符串，如 rwxr-xr-x 或 drwxr-xr-x
        permCol.setCellValueFactory(cd -> {
            int perms = cd.getValue().getPermissions();
            return new SimpleStringProperty(SftpFileFormatter.formatPermissions(perms, cd.getValue().isDirectory()));
        });

        // 格式化用户/用户组
        ownerCol.setCellValueFactory(cd -> {
            SftpFileItem item = cd.getValue();
            String user = item.getOwner();
            String group = item.getGroup();
            return new SimpleStringProperty((user != null ? user : "-") + " / " + (group != null ? group : "-"));
        });

        // 拦截并取消表格空白处的右键选中状态，防止右键菜单误操作旧有选中的行
        fileTable.setRowFactory(tv -> {
            TableRow<SftpFileItem> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                if (row.isEmpty()) {
                    // 如果右击的是空行，则清除当前的行焦点
                    if (event.getButton() == MouseButton.SECONDARY) {
                        fileTable.getSelectionModel().clearSelection();
                    }
                    return;
                }
                
                // 处理鼠标双击操作：根据选中目标是文件还是目录进行分发
                if (event.getButton() == MouseButton.PRIMARY && event.getClickCount() == 2) {
                    SftpFileItem selected = row.getItem();
                    if (selected != null) {
                        if (selected.isDirectory()) {
                            // 进入下一级目录
                            String separator = currentPath.endsWith("/") ? "" : "/";
                            loadDirectory(currentPath + separator + selected.getFilename());
                        } else {
                            // 试图读取文件编辑
                            requestEdit(selected);
                        }
                    }
                }
            });
            return row;
        });

        // ======================= 2. 绑定核心按钮与输入框事件 =======================
        
        backBtn.setGraphic(SvgUtils.createSvgIconNode(SvgUtils.parseSvg("/icon/arrow-up.svg"), com.jgl.bovinishell.config.AppConstants.COLOR_ICON_DARK, 18));
        
        pathField.setOnAction(e -> {
            String newPath = pathField.getText();
            if (newPath != null && !newPath.trim().isEmpty()) {
                loadDirectory(newPath.trim());
            }
        });

        // 支持触控板或鼠标滚轮在路径框中横向滑动（通过移动光标实现原生滑动效果）
        pathField.setOnScroll(e -> {
            double delta = e.getDeltaX();
            // 兼容某些鼠标垂直滚轮的横向滚动习惯
            if (Math.abs(e.getDeltaY()) > Math.abs(delta)) {
                delta = e.getDeltaY();
            }
            if (delta == 0) return;

            int currentPos = pathField.getCaretPosition();
            int step = Math.max(1, (int) Math.abs(delta / 10));
            int newPos;
            
            // delta > 0 表示向左滑（内容向右移动，意味着查看左侧内容），光标左移
            if (delta > 0) {
                newPos = Math.max(0, currentPos - step);
            } else {
                newPos = Math.min(pathField.getText() == null ? 0 : pathField.getText().length(), currentPos + step);
            }
            
            if (newPos != currentPos) {
                pathField.positionCaret(newPos);
                e.consume();
            }
        });
        // backBtn 样式由 icon-button CSS 和 FXML 尺寸约束维护
        
        // 返回上级目录 (纯本地字符串计算上级目录，避免部分 SFTP 服务端不支持 "/.." 解析)
        backBtn.setOnAction(e -> {
            try {
                String parentPath = "/";
                if (currentPath != null) {
                    String temp = currentPath;
                    // 处理部分服务端返回的绝对路径自带末尾斜杠的问题
                    while (temp.endsWith("/") && temp.length() > 1) {
                        temp = temp.substring(0, temp.length() - 1);
                    }
                    if (!temp.equals("/")) {
                        int lastSlash = temp.lastIndexOf('/');
                        if (lastSlash > 0) {
                            parentPath = temp.substring(0, lastSlash);
                        } else if (lastSlash == 0) {
                            parentPath = "/";
                        }
                    }
                }
                loadDirectory(parentPath);
            } catch (Exception ignored) {}
        });

        // 双击路径输入框快速拷贝远端绝对路径到系统剪贴板
        pathField.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && pathField.getText() != null && !pathField.getText().isEmpty()) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent content = new ClipboardContent();
                content.putString(pathField.getText());
                clipboard.setContent(content);
                log.info("Copied to clipboard: " + pathField.getText());
            }
        });

        // ======================= 3. 绑定拖拽事件（外部拖入文件上传） =======================
        
        // 侦听拖入区域
        fileTable.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });

        // 侦听放下文件
        fileTable.setOnDragDropped(event -> {
            Dragboard db = event.getDragboard();
            boolean success = false;
            if (db.hasFiles()) {
                success = true;
                transferManager.handleUpload(db.getFiles());
            }
            event.setDropCompleted(success);
            event.consume();
        });

        // ======================= 4. 绑定右键菜单事件 =======================
        new SftpContextMenuHandler(this).bindContextMenuEvents(
                contextMenu, fileTable,
                newFolderItem, newFileItem, menuSeparator,
                downloadItem, editItem, renameItem,
                deleteItem, permissionItem
        );

        // ======================= 5. 绑定表格主核心交互事件 =======================
        
        // 原有的双击事件已转移到 setRowFactory 中，以便更精确地只响应有效数据行的点击操作

        // 表格行选择变化时同步路径框的内容（给路径追加被选中的文件名）
        fileTable.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                String separator = currentPath.endsWith("/") ? "" : "/";
                String newText = currentPath + separator + newVal.getFilename();
                pathField.setText(newText);
                pathField.positionCaret(newText.length());
                com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.SftpPathChangeEvent(newText, SftpBrowserWidget.this));
            } else {
                pathField.setText(currentPath);
                if (currentPath != null) {
                    pathField.positionCaret(currentPath.length());
                    com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.SftpPathChangeEvent(currentPath, SftpBrowserWidget.this));
                }
            }
        });

    }




    /**
     * 上传本地文件到远端当前目录。
     * @param localFile 要上传的本地实体文件对象
     */


    /**
     * 请求读取远端文本文件内容到内存中，并触发系统外部的编辑器回调。
     * 编辑结束后依靠闭包里的 saveFn 再将内容刷回远端。
     * @param filename 需读取的远端文件名
     */
    public void requestEdit(SftpFileItem selected) {
        if (sftpService == null) return;
        String filename = selected.getFilename();
        String remotePath = currentPath + "/" + filename;
        
        sftpService.readTextFile(remotePath).thenAccept(txt -> {
            Platform.runLater(() -> {
                if (editCallback != null) {
                    editCallback.onEditRequested(filename, txt, newContent -> {
                        return sftpService.writeTextFile(remotePath, newContent).thenRun(() -> {
                            Platform.runLater(() -> {
                                log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_SAVE_SUCCESS) + remotePath);
                                com.jgl.bovinishell.config.NotificationManager.addInfo("Save Success", "Saved: " + filename);
                                refresh();
                            });
                        });
                    });
                }
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> {
                log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_READ_FAILED) + e.getMessage());
                com.jgl.bovinishell.config.NotificationManager.addError("Edit Error", e.getMessage());
            });
            return null;
        });
    }

    /**
     * 保存修改后的纯文本内容到指定的远端文件。
     * @param remotePath 远端文件完整目标路径
     * @param content 修改后需要保存的内容字符串
     */


    /**
     * 读取指定远端目录的内容列表，并重置刷新表格数据。
     * 数据清洗：自动过滤当前目录 "." 和父目录 ".." 。
     * 排序规则：文件夹靠上，文件靠下，按 A-Z 忽略字母大小写排序。
     * 
     * @param path 要加载的远端目录相对/绝对路径
     */
    public void loadDirectory(String path) {
        if (sftpService == null) return;
        pathField.setText(path);
        fileTable.getItems().clear();
        fileTable.setPlaceholder(new Label("Loading..."));
        
        sftpService.canonicalPath(path).thenCompose(canonical -> {
            currentPath = canonical;
            Platform.runLater(() -> {
                pathField.setText(currentPath);
                com.jgl.bovinishell.core.EventBusManager.post(new com.jgl.bovinishell.core.event.SftpPathChangeEvent(currentPath, SftpBrowserWidget.this));
            });
            return sftpService.listDir(currentPath);
        }).thenAccept(items -> {
            List<SftpFileItem> dirs = new ArrayList<>();
            List<SftpFileItem> files = new ArrayList<>();
            for (SftpFileItem item : items) {
                if (".".equals(item.getFilename()) || "..".equals(item.getFilename())) {
                    if ("..".equals(item.getFilename()) && !currentPath.equals("/")) {
                        dirs.add(0, item);
                    }
                    continue;
                }
                if (item.isDirectory()) {
                    dirs.add(item);
                } else {
                    files.add(item);
                }
            }
            dirs.sort((a, b) -> a.getFilename().compareToIgnoreCase(b.getFilename()));
            files.sort((a, b) -> a.getFilename().compareToIgnoreCase(b.getFilename()));
            
            Platform.runLater(() -> {
                fileTable.getItems().addAll(dirs);
                fileTable.getItems().addAll(files);
                fileTable.setPlaceholder(new Label("Empty Directory"));
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> {
                fileTable.setPlaceholder(new Label(I18nUtils.getString(I18nKeys.SFTP_MSG_LOAD_DIR_FAILED) + e.getMessage()));
                log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_LOAD_DIR_FAILED) + e.getMessage());
            });
            return null;
        });
    }

    /**
     * 远端创建新文件夹。
     * @param folderName 文件夹名称
     */
    public void createFolder(String folderName) {
        if (sftpService == null) return;
        String targetPath = currentPath + "/" + folderName;
        sftpService.mkdir(targetPath).thenRun(() -> {
            Platform.runLater(() -> {
                log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                loadDirectory(currentPath);
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
            return null;
        });
    }

    /**
     * 递归删除远端文件夹。
     * @param remotePath 目标路径
     * @throws Exception 若删除失败
     */


    /**
     * 远端创建新的空白文件。
     * @param fileName 新文件名称
     */
    public void createFile(String fileName) {
        if (sftpService == null) return;
        String targetPath = currentPath + "/" + fileName;
        sftpService.writeTextFile(targetPath, "").thenRun(() -> {
            Platform.runLater(() -> {
                log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                loadDirectory(currentPath);
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
            return null;
        });
    }

    /**
     * 对远端文件或文件夹重命名。
     * @param oldName 原始短名称
     * @param newName 新鲜出炉的短名称
     */
    public void renameFile(String oldName, String newName) {
        if (sftpService == null) return;
        sftpService.rename(currentPath + "/" + oldName, currentPath + "/" + newName).thenRun(() -> {
            Platform.runLater(() -> {
                log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                loadDirectory(currentPath);
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
            return null;
        });
    }

    /**
     * 内部修改远端文件权限的方法
     */
    public void changePermissions(String fileName, com.jgl.bovinishell.ui.dialog.PermissionDialog.PermissionResult result, boolean isDirectory) {
        if (sftpService == null) return;
        String fullPath = currentPath.endsWith("/") ? currentPath + fileName : currentPath + "/" + fileName;
        
        sftpService.chmod(fullPath, result.permissions, result.recursive && isDirectory, result.targetFlag).thenRun(() -> {
            Platform.runLater(() -> {
                log.info(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_SUCCESS));
                loadDirectory(currentPath);
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> log.error(I18nUtils.getString(I18nKeys.SFTP_MSG_OP_FAILED) + e.getMessage()));
            return null;
        });
    }



    // =========================================================================
    // 工具辅助方法区
    // =========================================================================

    /**
     * 内部承载 SVG 每个独立 <path> 路径内容和颜色的实体类
     */




    // =========================================================================
    // 顶栏按钮交互逻辑
    // =========================================================================

    /**
     * 刷新当前所在的远程目录内容。
     */
    public void refresh() {
        if (sftpService != null) {
            loadDirectory(currentPath);
        }
    }

    /**
     * 执行 uploadAction 相关的操作逻辑。*/
    public void uploadAction(Node anchor) {
        ContextMenu menu = new ContextMenu();
        
        MenuItem fileItem = new MenuItem(I18nUtils.getString(I18nKeys.SFTP_UPLOAD_FILE));
        fileItem.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            List<File> files = fc.showOpenMultipleDialog(this.getScene().getWindow());
            if (files != null) {
                transferManager.handleUpload(files);
            }
        });
        
        MenuItem dirItem = new MenuItem(I18nUtils.getString(I18nKeys.SFTP_UPLOAD_FOLDER));
        dirItem.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            File dir = dc.showDialog(this.getScene().getWindow());
            if (dir != null) {
                transferManager.handleUpload(java.util.Collections.singletonList(dir));
            }
        });
        
        menu.getItems().addAll(fileItem, dirItem);
        menu.show(anchor, Side.BOTTOM, 0, 0);
    }
    
    /**
     * 执行 uploadFolderSync 相关的操作逻辑。*/

    

    
    /**
     * 将当前表格中选中的远程文件/文件夹下载至本地操作系统的桌面路径。
     */
    public void downloadSelectedToDesktop() {
        if (sftpService == null) return;
        List<SftpFileItem> selectedItems = new ArrayList<>(fileTable.getSelectionModel().getSelectedItems());
        File desktopDir = new File(System.getProperty("user.home"), "Desktop");
        File downloadDir = new File(desktopDir, "FXDownload");
        if (!downloadDir.exists()) downloadDir.mkdirs();

        if (selectedItems.isEmpty()) {
            if (currentPath == null || currentPath.isEmpty() || currentPath.equals("/")) return; 
            javafx.scene.control.Alert alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.CONFIRMATION);
            alert.setTitle(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.SFTP_MSG_DOWNLOAD_CURRENT_DIR_TITLE));
            alert.setHeaderText(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.SFTP_MSG_DOWNLOAD_CURRENT_DIR_HEADER));
            alert.setContentText(java.text.MessageFormat.format(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.SFTP_MSG_DOWNLOAD_CURRENT_DIR_CONTENT), currentPath));
            java.util.Optional<javafx.scene.control.ButtonType> result = alert.showAndWait();
            if (!result.isPresent() || result.get() != javafx.scene.control.ButtonType.OK) return;
            
            SftpFileItem currentDirItem = new SftpFileItem();
            currentDirItem.setFilename(currentPath.substring(currentPath.lastIndexOf('/') + 1));
            currentDirItem.setDirectory(true);
            
            String remoteBaseDir = currentPath.substring(0, currentPath.lastIndexOf('/'));
            if (remoteBaseDir.isEmpty()) remoteBaseDir = "/";
            
            com.jgl.bovinishell.core.progress.ProgressManager progressManager = com.jgl.bovinishell.core.progress.ProgressManager.getInstance();
            com.jgl.bovinishell.core.progress.ProgressTask task = new com.jgl.bovinishell.core.progress.ProgressTask("Downloading " + currentDirItem.getFilename(), 0);
            progressManager.registerTask(task);
            
            sftpService.downloadFiles(java.util.Collections.singletonList(currentDirItem), remoteBaseDir, downloadDir, task).thenRun(() -> {
                Platform.runLater(() -> {
                    task.complete();
                    log.info(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.SFTP_MSG_DOWNLOAD_SUCCESS_PREFIX) + downloadDir.getAbsolutePath());
                });
            }).exceptionally(e -> {
                Platform.runLater(() -> {
                    task.fail();
                    log.error("Download Failed: " + e.getMessage());
                });
                return null;
            });
            return;
        }

        com.jgl.bovinishell.core.progress.ProgressManager progressManager = com.jgl.bovinishell.core.progress.ProgressManager.getInstance();
        long totalSize = selectedItems.stream().mapToLong(SftpFileItem::getSize).sum();
        com.jgl.bovinishell.core.progress.ProgressTask task = new com.jgl.bovinishell.core.progress.ProgressTask("Downloading...", totalSize);
        progressManager.registerTask(task);

        sftpService.downloadFiles(selectedItems, currentPath, downloadDir, task).thenRun(() -> {
            Platform.runLater(() -> {
                task.complete();
                log.info(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.SFTP_MSG_DOWNLOAD_SUCCESS_PREFIX) + downloadDir.getAbsolutePath());
            });
        }).exceptionally(e -> {
            Platform.runLater(() -> {
                task.fail();
                log.error(com.jgl.bovinishell.utils.I18nUtils.getString(com.jgl.bovinishell.config.I18nKeys.SFTP_MSG_DOWNLOAD_FAIL_PREFIX) + e.getMessage());
            });
            return null;
        });
    }

    /**
     * 执行 downloadFolderSync 相关的操作逻辑。*/

    
    /**
     * 执行 downloadFileSync 相关的操作逻辑。*/


    /**
     * 关闭 SFTP 浏览器资源，强制停止后台异步线程池。
     * 防止出现内存泄漏与幽灵线程导致应用假死。
     */
    public void shutdown() {
        // Nothing to do
    }
}
