package com.jgl.mobaxtermfx.ssh;

import com.jgl.mobaxtermfx.config.AppConstants;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.stage.DirectoryChooser;
import org.apache.sshd.sftp.client.SftpClient;

import java.io.*;
import java.net.URL;
import java.nio.file.attribute.FileTime;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.ResourceBundle;
import java.util.function.Consumer;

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

    private SftpClient sftpClient;
    private String currentPath = ".";
    private FileEditCallback editCallback;
    
    // 缓存解析后的 SVG 图标数据，避免列表渲染时发生重复的耗时 IO 操纵
    private final SvgIconData folderIconData;
    private final SvgIconData fileIconData;
    private final SvgIconData jarIconData;
    private final SvgIconData yamlIconData;
    
    // 全局国际化资源包，用于根据系统语言环境动态加载字符串资源（中/英）
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);

    // =========================================================================
    // FXML 注入控件 (这些对象将由 JavaFX 的 FXML 引擎自动注入赋值)
    // =========================================================================

    @FXML private TextField pathField;
    @FXML private Button backBtn;
    @FXML private TableView<SftpClient.DirEntry> fileTable;
    @FXML private TableColumn<SftpClient.DirEntry, SftpClient.DirEntry> nameCol;
    @FXML private TableColumn<SftpClient.DirEntry, String> sizeCol;
    @FXML private TableColumn<SftpClient.DirEntry, String> timeCol;
    @FXML private TableColumn<SftpClient.DirEntry, String> permCol;
    @FXML private ContextMenu contextMenu;
    @FXML private MenuItem newFolderItem;
    @FXML private MenuItem newFileItem;
    @FXML private SeparatorMenuItem menuSeparator;
    @FXML private MenuItem downloadItem;
    @FXML private MenuItem editItem;
    @FXML private MenuItem renameItem;
    @FXML private MenuItem permissionItem;

    /**
     * 文件编辑回调接口。
     * 由于本类只负责 SFTP 逻辑，真实的文本编辑器 UI 通常由外部主窗体接管。
     */
    public interface FileEditCallback {
        void onEditRequested(String filename, String content, Consumer<String> saveFn);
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
        // 1. 预加载并解析所有 SVG 资源
        this.folderIconData = parseSvg("/icon/folder.svg");
        this.fileIconData = parseSvg("/icon/file.svg");
        this.jarIconData = parseSvg("/icon/jar.svg");
        this.yamlIconData = parseSvg("/icon/yaml.svg");

        // 2. 加载 FXML 布局（fx:root 模式）
        try {
            URL fxmlUrl = getClass().getResource("/fxml/SftpBrowserWidget.fxml");
            FXMLLoader fxmlLoader = new FXMLLoader(fxmlUrl);
            fxmlLoader.setRoot(this);         // 根节点设置为本实例本身 (VBox)
            fxmlLoader.setController(this);   // 控制器指向本类，开启属性注入
            fxmlLoader.setResources(BUNDLE);  // 传入国际化绑定以支持形如 text="%key" 的赋值
            fxmlLoader.load();
        } catch (IOException e) {
            throw new RuntimeException("Failed to load SftpBrowserWidget.fxml", e);
        }

        // 3. 尝试建立 SFTP 连接并加载初始目录数据
        if (sshService != null && sshService.getSession() != null) {
            try {
                sftpClient = sshService.createSftpClient();
                loadDirectory(currentPath);
            } catch (Exception e) {
                fileTable.setPlaceholder(new Label(BUNDLE.getString("sftp.msg.init_failed") + e.getMessage()));
            }
        } else {
            fileTable.setPlaceholder(new Label(BUNDLE.getString("sftp.msg.no_ssh")));
        }
    }

    /**
     * initialize() 方法会在 FXML 加载并完成 @FXML 注入后由 JavaFX 框架自动调用。
     * 本方法主要负责初始化渲染格式逻辑与各类事件侦听绑定。
     */
    @FXML
    private void initialize() {
        // ======================= 1. 初始化列表列渲染逻辑 =======================
        
        // 文件名列绑定完整的 DirEntry 对象，依靠 CellFactory 进行自定义单元格渲染（包含图标和文本）
        nameCol.setCellValueFactory(cd -> new SimpleObjectProperty<>(cd.getValue()));
        nameCol.setCellFactory(col -> new TableCell<>() {
            @Override
            protected void updateItem(SftpClient.DirEntry item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    setGraphic(null);
                } else {
                    setText(item.getFilename());
                    boolean isDir = item.getAttributes().isDirectory();
                    
                    // 根据文件扩展名或类型选择对应的图标与回退颜色
                    SvgIconData iconData;
                    String defaultColor;
                    if (isDir) {
                        iconData = folderIconData;
                        defaultColor = "#EAC54F"; // 经典文件夹黄色
                    } else if (item.getFilename().toLowerCase().endsWith(".jar")) {
                        iconData = jarIconData;
                        defaultColor = "#909090"; // jar.svg 自带多色彩，这里仅用作底线保障
                    } else if (item.getFilename().toLowerCase().endsWith(".yaml") || item.getFilename().toLowerCase().endsWith(".yml")) {
                        iconData = yamlIconData;
                        defaultColor = "#FF4753"; // yaml 文件专属粉红底色 (R:255, G:71, B:83)
                    } else {
                        iconData = fileIconData;
                        defaultColor = "#909090"; // 普通文件灰色
                    }
                    
                    // 利用 SVG 绘制工厂构建 Node 赋值给 Graphic 节点
                    setGraphic(createSvgIconNode(iconData, defaultColor));
                }
            }
        });

        // 格式化文件大小：自动转换为合理的单位(KB, MB, GB...)
        sizeCol.setCellValueFactory(cd -> {
            SftpClient.DirEntry item = cd.getValue();
            if (item.getAttributes().isDirectory()) return new SimpleStringProperty("");
            return new SimpleStringProperty(formatSize(item.getAttributes().getSize()));
        });

        // 格式化修改时间：转化为易读的 yyyy-MM-dd HH:mm:ss
        timeCol.setCellValueFactory(cd -> {
            FileTime time = cd.getValue().getAttributes().getModifyTime();
            if (time == null) return new SimpleStringProperty("");
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            return new SimpleStringProperty(sdf.format(new Date(time.toMillis())));
        });

        // 格式化权限为 Linux 标准格式字符串，如 rwxr-xr-x 或 drwxr-xr-x
        permCol.setCellValueFactory(cd -> {
            int perms = cd.getValue().getAttributes().getPermissions();
            return new SimpleStringProperty(formatPermissions(perms, cd.getValue().getAttributes().isDirectory()));
        });

        // 拦截并取消表格空白处的右键选中状态，防止右键菜单误操作旧有选中的行
        fileTable.setRowFactory(tv -> {
            TableRow<SftpClient.DirEntry> row = new TableRow<>();
            row.setOnMouseClicked(event -> {
                // 如果右击的是空行，则清除当前的行焦点
                if (event.getButton() == javafx.scene.input.MouseButton.SECONDARY && row.isEmpty()) {
                    fileTable.getSelectionModel().clearSelection();
                }
            });
            return row;
        });

        // ======================= 2. 绑定核心按钮与输入框事件 =======================
        
        // 返回上级目录 (直接利用 SFTP ".." 路径解析能力进行跳转)
        backBtn.setOnAction(e -> {
            try { loadDirectory(currentPath + "/.."); } catch (Exception ignored) {}
        });

        // 双击路径输入框快速拷贝远端绝对路径到系统剪贴板
        pathField.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && pathField.getText() != null && !pathField.getText().isEmpty()) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent content = new ClipboardContent();
                content.putString(pathField.getText());
                clipboard.setContent(content);
                System.out.println("Copied to clipboard: " + pathField.getText());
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
                // 遍历拖入的每一个本地文件并进行上传处理
                for (File file : db.getFiles()) {
                    uploadFile(file);
                }
            }
            event.setDropCompleted(success);
            event.consume();
        });

        // ======================= 4. 绑定右键菜单事件 =======================
        
        // 动态控制右键菜单项的可见性：根据是否选中了具体的行、选中行是否是文件夹来进行动态过滤
        contextMenu.setOnShowing(e -> {
            SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
            boolean hasSelection = selected != null;
            
            // 空白处右键：仅展示纯功能性选项
            newFolderItem.setVisible(!hasSelection);
            newFileItem.setVisible(!hasSelection);
            
            // 实体文件/文件夹右键：展示具有针对性的操作项
            downloadItem.setVisible(hasSelection && !selected.getAttributes().isDirectory());
            editItem.setVisible(hasSelection && !selected.getAttributes().isDirectory());
            renameItem.setVisible(hasSelection);
            permissionItem.setVisible(hasSelection);
            
            menuSeparator.setVisible(hasSelection);
        });

        // 新建文件夹操作
        newFolderItem.setOnAction(e -> {
            TextInputDialog dialog = new TextInputDialog();
            dialog.setTitle(BUNDLE.getString("sftp.menu.new_folder"));
            dialog.setHeaderText(null);
            dialog.setContentText(BUNDLE.getString("sftp.dialog.new_folder"));
            dialog.showAndWait().ifPresent(this::createFolder);
        });

        // 新建文件操作
        newFileItem.setOnAction(e -> {
            TextInputDialog dialog = new TextInputDialog();
            dialog.setTitle(BUNDLE.getString("sftp.menu.new_file"));
            dialog.setHeaderText(null);
            dialog.setContentText(BUNDLE.getString("sftp.dialog.new_file"));
            dialog.showAndWait().ifPresent(this::createFile);
        });

        // 下载文件操作
        downloadItem.setOnAction(e -> {
            SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null && !selected.getAttributes().isDirectory()) {
                DirectoryChooser chooser = new DirectoryChooser();
                chooser.setTitle(BUNDLE.getString("sftp.dialog.save_dir"));
                File dir = chooser.showDialog(this.getScene().getWindow());
                if (dir != null) {
                    downloadFile(selected.getFilename(), dir);
                }
            }
        });

        // 编辑文件操作（调起上层注册的 Callback）
        editItem.setOnAction(e -> {
            SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null && !selected.getAttributes().isDirectory()) {
                requestEdit(selected.getFilename());
            }
        });

        // 重命名操作
        renameItem.setOnAction(e -> {
            SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                // 回显当前的文件名以方便局部修改
                TextInputDialog dialog = new TextInputDialog(selected.getFilename());
                dialog.setTitle(BUNDLE.getString("sftp.menu.rename"));
                dialog.setHeaderText(null);
                dialog.setContentText(BUNDLE.getString("sftp.dialog.rename"));
                dialog.showAndWait().ifPresent(newName -> renameFile(selected.getFilename(), newName));
            }
        });

        // 修改权限操作
        permissionItem.setOnAction(e -> {
            SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null) {
                // 仅提取后三位八进制核心权限码（例如 0755，过滤掉上层的模式码）
                int perms = selected.getAttributes().getPermissions() & 0777;
                String octal = Integer.toOctalString(perms);
                TextInputDialog dialog = new TextInputDialog(octal);
                dialog.setTitle(BUNDLE.getString("sftp.menu.permission"));
                dialog.setHeaderText(null);
                dialog.setContentText(BUNDLE.getString("sftp.dialog.permission"));
                dialog.showAndWait().ifPresent(newPermsStr -> changePermissions(selected.getFilename(), newPermsStr));
            }
        });

        // ======================= 5. 绑定表格主核心交互事件 =======================
        
        fileTable.setOnMouseClicked(event -> {
            // 处理鼠标双击操作：根据选中目标是文件还是目录进行分发
            if (event.getClickCount() == 2) {
                SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    if (selected.getAttributes().isDirectory()) {
                        // 进入下一级目录
                        loadDirectory(currentPath + "/" + selected.getFilename());
                    } else {
                        // 试图读取文件编辑
                        requestEdit(selected.getFilename());
                    }
                }
            }
        });

        // 表格行选择变化时同步路径框的内容（给路径追加被选中的文件名）
        fileTable.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                String separator = currentPath.endsWith("/") ? "" : "/";
                pathField.setText(currentPath + separator + newVal.getFilename());
            } else {
                pathField.setText(currentPath);
            }
        });
    }

    // =========================================================================
    // 核心业务与网络 IO 方法
    // 【重要安全提示】：涉及远端网络 I/O 的操作一律采用新建 Thread 后台运行，
    // 以防止阻塞 JavaFX 的 UI 渲染主线程。操作完成后如需修改 UI，必须包装在 Platform.runLater 中。
    // =========================================================================

    /**
     * 上传本地文件到远端当前目录。
     * @param localFile 要上传的本地实体文件对象
     */
    private void uploadFile(File localFile) {
        if (sftpClient == null) return;
        String remotePath = currentPath + "/" + localFile.getName();
        new Thread(() -> {
            try (InputStream in = new FileInputStream(localFile);
                 OutputStream out = sftpClient.write(remotePath)) {
                byte[] buffer = new byte[8192]; // 8K 缓冲区上传提速
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                Platform.runLater(() -> loadDirectory(currentPath)); 
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.upload_failed") + e.getMessage()));
            }
        }).start();
    }

    /**
     * 从远端当前目录下下载文件到本地目录。
     * @param filename 远端源文件名
     * @param localDir 保存的本地目标文件夹
     */
    private void downloadFile(String filename, File localDir) {
        if (sftpClient == null) return;
        String remotePath = currentPath + "/" + filename;
        File localFile = new File(localDir, filename);
        new Thread(() -> {
            try (InputStream in = sftpClient.read(remotePath);
                 OutputStream out = new FileOutputStream(localFile)) {
                byte[] buffer = new byte[8192]; // 8K 缓冲下载
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                Platform.runLater(() -> System.out.println(BUNDLE.getString("sftp.msg.download_success") + localFile.getAbsolutePath()));
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.download_failed") + e.getMessage()));
            }
        }).start();
    }

    /**
     * 请求读取远端文本文件内容到内存中，并触发系统外部的编辑器回调。
     * 编辑结束后依靠闭包里的 saveFn 再将内容刷回远端。
     * @param filename 需读取的远端文件名
     */
    private void requestEdit(String filename) {
        if (sftpClient == null) return;
        String remotePath = currentPath + "/" + filename;
        new Thread(() -> {
            try (InputStream in = sftpClient.read(remotePath)) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                int nRead;
                byte[] data = new byte[8192];
                while ((nRead = in.read(data, 0, data.length)) != -1) {
                    buffer.write(data, 0, nRead);
                }
                buffer.flush();
                // 暂时强制使用 UTF-8 进行文件文本解析
                String content = new String(buffer.toByteArray(), "UTF-8");

                Platform.runLater(() -> {
                    if (editCallback != null) {
                        editCallback.onEditRequested(filename, content, newContent -> {
                            saveFile(remotePath, newContent);
                        });
                    }
                });
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.read_failed") + e.getMessage()));
            }
        }).start();
    }

    /**
     * 保存修改后的纯文本内容到指定的远端文件。
     * @param remotePath 远端文件完整目标路径
     * @param content 修改后需要保存的内容字符串
     */
    private void saveFile(String remotePath, String content) {
        new Thread(() -> {
            try (OutputStream out = sftpClient.write(remotePath)) {
                out.write(content.getBytes("UTF-8"));
                out.flush();
                Platform.runLater(() -> System.out.println(BUNDLE.getString("sftp.msg.save_success") + remotePath));
            } catch (Exception e) {
                e.printStackTrace();
            }
        }).start();
    }

    /**
     * 读取指定远端目录的内容列表，并重置刷新表格数据。
     * 数据清洗：自动过滤当前目录 "." 和父目录 ".." 。
     * 排序规则：文件夹靠上，文件靠下，按 A-Z 忽略字母大小写排序。
     * 
     * @param path 要加载的远端目录相对/绝对路径
     */
    private void loadDirectory(String path) {
        if (sftpClient == null) return;

        new Thread(() -> {
            try {
                Iterable<SftpClient.DirEntry> entries = sftpClient.readDir(path);
                // 使用 sftpClient 计算出对应的规范化绝对路径，用于处理 "/.." 等回退操作
                currentPath = sftpClient.canonicalPath(path);

                Platform.runLater(() -> {
                    fileTable.getItems().clear();
                    pathField.setText(currentPath);

                    List<SftpClient.DirEntry> entryList = new ArrayList<>();
                    for (SftpClient.DirEntry entry : entries) {
                        String name = entry.getFilename();
                        if (!name.equals(".") && !name.equals("..")) {
                            entryList.add(entry);
                        }
                    }

                    // 实施业务排序规则
                    entryList.sort((e1, e2) -> {
                        boolean isDir1 = e1.getAttributes().isDirectory();
                        boolean isDir2 = e2.getAttributes().isDirectory();
                        if (isDir1 && !isDir2) return -1;
                        if (!isDir1 && isDir2) return 1;
                        return e1.getFilename().compareToIgnoreCase(e2.getFilename());
                    });

                    fileTable.getItems().addAll(entryList);
                });
            } catch (IOException e) {
                Platform.runLater(() -> {
                    fileTable.setPlaceholder(new Label(BUNDLE.getString("sftp.msg.load_dir_failed") + e.getMessage()));
                });
            }
        }).start();
    }

    /**
     * 远端创建新文件夹。
     * @param folderName 文件夹名称
     */
    private void createFolder(String folderName) {
        if (sftpClient == null) return;
        new Thread(() -> {
            try {
                String targetPath = currentPath + "/" + folderName;
                sftpClient.mkdir(targetPath);
                Platform.runLater(() -> {
                    System.out.println(BUNDLE.getString("sftp.msg.op_success"));
                    loadDirectory(currentPath);
                });
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.op_failed") + e.getMessage()));
            }
        }).start();
    }

    /**
     * 远端创建新的空白文件。
     * @param fileName 新文件名称
     */
    private void createFile(String fileName) {
        if (sftpClient == null) return;
        new Thread(() -> {
            try {
                String targetPath = currentPath + "/" + fileName;
                // 利用 sftpClient.write 获取一个空流立刻关闭即可创建出零字节的空白文件
                sftpClient.write(targetPath).close();
                Platform.runLater(() -> {
                    System.out.println(BUNDLE.getString("sftp.msg.op_success"));
                    loadDirectory(currentPath);
                });
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.op_failed") + e.getMessage()));
            }
        }).start();
    }

    /**
     * 对远端文件或文件夹重命名。
     * @param oldName 原始短名称
     * @param newName 新鲜出炉的短名称
     */
    private void renameFile(String oldName, String newName) {
        if (sftpClient == null) return;
        new Thread(() -> {
            try {
                sftpClient.rename(currentPath + "/" + oldName, currentPath + "/" + newName);
                Platform.runLater(() -> {
                    System.out.println(BUNDLE.getString("sftp.msg.op_success"));
                    loadDirectory(currentPath);
                });
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.op_failed") + e.getMessage()));
            }
        }).start();
    }

    /**
     * 更改远端文件的安全属性与执行权限。
     * @param fileName 目标文件名
     * @param octalPerms 用户输入的有效八进制权限字符串 (例如 "0755" 或 "644")
     */
    private void changePermissions(String fileName, String octalPerms) {
        if (sftpClient == null) return;
        new Thread(() -> {
            try {
                // 以 8 进制进行字符串解析转换
                int perms = Integer.parseInt(octalPerms, 8);
                SftpClient.Attributes attrs = new SftpClient.Attributes();
                attrs.setPermissions(perms);
                // 发送 setStat 指令覆盖权限
                sftpClient.setStat(currentPath + "/" + fileName, attrs);
                Platform.runLater(() -> {
                    System.out.println(BUNDLE.getString("sftp.msg.op_success"));
                    loadDirectory(currentPath);
                });
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.op_failed") + e.getMessage()));
            }
        }).start();
    }

    // =========================================================================
    // 工具辅助方法区
    // =========================================================================

    /**
     * 内部承载 SVG 每个独立 <path> 路径内容和颜色的实体类
     */
    private static class SvgPathData {
        String d;     // SVG 的路径绘制指令，例如：M 10 10 L 20 20 Z
        String fill;  // SVG 声明的颜色填充代码，例如：#EAC54F
        String stroke; // SVG 边框颜色
        String strokeWidth; // SVG 边框宽度
        SvgPathData(String d, String fill, String stroke, String strokeWidth) { 
            this.d = d; 
            this.fill = fill; 
            this.stroke = stroke;
            this.strokeWidth = strokeWidth;
        }
    }
    
    /**
     * 完整 SVG 图标信息封装实体类，包含视窗宽高与内部可能拥有的一到多组路径集。
     */
    private static class SvgIconData {
        List<SvgPathData> paths = new ArrayList<>();
        double viewBoxWidth = 24.0;
        double viewBoxHeight = 24.0;
    }

    /**
     * 高级 SVG 文本解析器引擎：
     * 不借助庞大的第三方类库，支持多路径指令提取、支持识别原生色彩、支持动态 viewBox 探测。
     * 解析完成后通过内存进行数据结构缓存，从而彻底防止列表滚动时发生灾难性的 IO 读取降低性能。
     * 
     * @param resourcePath resources 目录下的相对 SVG 文件路径
     * @return 提取并封装好的 SVG 结构化数据组
     */
    private SvgIconData parseSvg(String resourcePath) {
        SvgIconData data = new SvgIconData();
        try (InputStream in = getClass().getResourceAsStream(resourcePath)) {
            if (in == null) return data;
            String content = new String(in.readAllBytes(), "UTF-8");
            
            // 提取 viewBox 大小参数，保障我们在之后绘制为固定 16x16 时能做到动态等比例缩放补偿。
            String viewBox = extractAttribute(content, "viewBox=\"");
            if (viewBox != null) {
                String[] parts = viewBox.split(" ");
                if (parts.length >= 4) {
                    data.viewBoxWidth = Double.parseDouble(parts[2]);
                    data.viewBoxHeight = Double.parseDouble(parts[3]);
                }
            }
            
            // 循环遍历提取出文件内含有的全部的 <path> 标签内容片段
            int idx = 0;
            while ((idx = content.indexOf("<path", idx)) != -1) {
                int endIdx = content.indexOf(">", idx);
                if (endIdx == -1) break;
                String pathStr = content.substring(idx, endIdx);
                
                // 剥离抽取绘制参数 d 以及色彩等参数
                String d = extractAttribute(pathStr, "d=\"");
                String fill = extractAttribute(pathStr, "fill=\"");
                String stroke = extractAttribute(pathStr, "stroke=\"");
                String strokeWidth = extractAttribute(pathStr, "stroke-width=\"");
                if (d != null) {
                    data.paths.add(new SvgPathData(d, fill, stroke, strokeWidth));
                }
                idx = endIdx;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return data;
    }
    
    /**
     * 工具方法：从截断的 XML 标签串中精确提取指定的属性值
     */
    private String extractAttribute(String element, String attrPrefix) {
        int start = element.indexOf(attrPrefix);
        if (start != -1) {
            int end = element.indexOf("\"", start + attrPrefix.length());
            if (end != -1) {
                return element.substring(start + attrPrefix.length(), end);
            }
        }
        return null;
    }

    /**
     * JavaFX 渲染引擎转换节点核心。
     * 把解析好的数据（包含路径与颜色）实例化为可供 Scene 调用的 JavaFX 图形节点 (Node)。
     * 智能处理了多路径重合图层绘制、内置颜色接管、与动态矩阵 viewBox 映射缩放。
     * 
     * @param data SVG 内存驻留的数据对象
     * @param defaultFillColor 如果 SVG 未提供颜色，默认要进行回退染色的颜色码
     * @return 构建并缩放后，可供 TableCell 的 setGraphic(Node) 接收展现的最终面板
     */
    private javafx.scene.Node createSvgIconNode(SvgIconData data, String defaultColor) {
        javafx.scene.Group group = new javafx.scene.Group();
        for (SvgPathData pathData : data.paths) {
            SVGPath p = new SVGPath();
            p.setContent(pathData.d);
            
            // 颜色填充策略：解析 fill="none" 以及原生色彩优先级
            if ("none".equals(pathData.fill)) {
                p.setFill(null);
            } else if (pathData.fill != null && !pathData.fill.isEmpty() && !pathData.fill.equals("currentColor")) {
                try {
                    p.setFill(javafx.scene.paint.Color.web(pathData.fill));
                } catch (Exception ignored) {
                    p.setFill(javafx.scene.paint.Color.web(defaultColor));
                }
            } else {
                p.setFill(javafx.scene.paint.Color.web(defaultColor));
            }
            
            // 描边策略：支持线框风格的 SVG (如 yaml.svg 的 stroke="currentColor")
            if (pathData.stroke != null && !pathData.stroke.isEmpty()) {
                if ("currentColor".equals(pathData.stroke)) {
                    p.setStroke(javafx.scene.paint.Color.web(defaultColor));
                } else if (!"none".equals(pathData.stroke)) {
                    try {
                        p.setStroke(javafx.scene.paint.Color.web(pathData.stroke));
                    } catch (Exception ignored) {}
                }
                if (pathData.strokeWidth != null) {
                    try {
                        p.setStrokeWidth(Double.parseDouble(pathData.strokeWidth));
                    } catch (Exception ignored) {}
                }
            }

            group.getChildren().add(p);
        }
        
        // 关键算法：由于 SVG 画布默认大小各有不同（如 24*24、16*16），为了在表格中保持极度整齐划一，
        // 我们利用视窗宽高进行 X/Y 轴的倍数压缩缩放，精准贴合 16x16 的显示效果要求。
        double scaleX = 16.0 / data.viewBoxWidth;
        double scaleY = 16.0 / data.viewBoxHeight;
        group.getTransforms().add(new javafx.scene.transform.Scale(scaleX, scaleY));
        
        // 由于 Group 经过 Transform 处理后仍可能有包围盒异常问题，
        // 在最外部包裹一个固定为 16x16 的骨架 Pane 锁定其大小，彻底防止表格产生奇怪的行高撑开形变。
        javafx.scene.layout.Pane wrapper = new javafx.scene.layout.Pane(group);
        wrapper.setMinSize(16, 16);
        wrapper.setMaxSize(16, 16);
        wrapper.setPrefSize(16, 16);
        return wrapper;
    }

    /**
     * 将计算机偏底层的长整型字节数 (B)，转换为用户易于理解的文件大小单位组合格式（包含小数点格式化）。
     * (B -> KB -> MB -> GB -> TB)
     */
    private String formatSize(long size) {
        if (size < 1024) return size + " B";
        // 巧妙利用前导零数目计算 1024 的几次幂层级下标
        int z = (63 - Long.numberOfLeadingZeros(size)) / 10;
        return String.format("%.1f %sB", (double)size / (1L << (z * 10)), " KMGTPE".charAt(z));
    }

    /**
     * 通过位运算解构法，将远端主机的整型 UNIX 文件访问权限值，
     * 还原拼接为极其直观的 Linux 常规权限表现格式，例如：rwxr-xr-x 或 drwxr-xr-x。
     * 
     * @param perms SSH 传回的底层权限十进制映射整数
     * @param isDir 供位段拼接判断，是否将其第一位标记为 d 代表文件夹
     * @return 还原后的九位长度经典权限字符串
     */
    private String formatPermissions(int perms, boolean isDir) {
        StringBuilder sb = new StringBuilder();
        sb.append(isDir ? 'd' : '-');
        sb.append((perms & 0400) != 0 ? 'r' : '-'); // Owner Read
        sb.append((perms & 0200) != 0 ? 'w' : '-'); // Owner Write
        sb.append((perms & 0100) != 0 ? 'x' : '-'); // Owner eXecute
        sb.append((perms & 0040) != 0 ? 'r' : '-'); // Group Read
        sb.append((perms & 0020) != 0 ? 'w' : '-'); // Group Write
        sb.append((perms & 0010) != 0 ? 'x' : '-'); // Group eXecute
        sb.append((perms & 0004) != 0 ? 'r' : '-'); // Others Read
        sb.append((perms & 0002) != 0 ? 'w' : '-'); // Others Write
        sb.append((perms & 0001) != 0 ? 'x' : '-'); // Others eXecute
        return sb.toString();
    }
}
