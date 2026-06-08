package com.jgl.mobaxtermfx.ssh;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.layout.Priority;
import org.apache.sshd.sftp.client.SftpClient;

import java.io.*;
import java.util.function.Consumer;
import java.util.ResourceBundle;
import java.util.List;
import java.util.ArrayList;
import javafx.scene.input.TransferMode;
import javafx.scene.input.Dragboard;
import javafx.stage.DirectoryChooser;

/**
 * SFTP 文件浏览器 UI 组件。
 * 
 * 继承自 VBox，内部包含一个简单的列表（ListView），用于展示远程服务器的文件和目录。
 * 双击目录可以进入下一级或返回上一级。
 */
public class SftpBrowserWidget extends VBox {
    private SftpClient sftpClient;
    private ListView<String> fileList;
    private TextField pathField;
    private SshService sshService;
    // 当前所处的文件路径，默认为用户主目录
    private String currentPath = ".";
    
    // UI 图标前缀
    private static final String ICON_DIR = "📁 ";
    private static final String ICON_FILE = "📄 ";
    
    // 引入国际化资源包
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle("messages");
    
    public interface FileEditCallback {
        void onEditRequested(String filename, String content, Consumer<String> saveFn);
    }
    private FileEditCallback editCallback;

    public void setEditCallback(FileEditCallback callback) {
        this.editCallback = callback;
    }
    
    /**
     * 构造函数，初始化 UI 并加载初始目录。
     * 
     * @param sshService 已经连接好的 SSH 服务实例
     */
    public SftpBrowserWidget(SshService sshService) {
        this.sshService = sshService;

        // 设置基础样式，区分区域
        this.getStyleClass().add("sftp-browser-container");
        
        // 标题栏
        Label header = new Label(BUNDLE.getString("sftp.header.title"));
        header.getStyleClass().add("sftp-header-label");
        
        // 文件列表视图
        fileList = new ListView<>();
        // 让文件列表填满 VBox 的剩余高度
        VBox.setVgrow(fileList, Priority.ALWAYS);
        
        // 支持拖拽上传
        fileList.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });

        fileList.setOnDragDropped(event -> {
            Dragboard db = event.getDragboard();
            boolean success = false;
            if (db.hasFiles()) {
                success = true;
                for (File file : db.getFiles()) {
                    uploadFile(file);
                }
            }
            event.setDropCompleted(success);
            event.consume();
        });
        
        // 右键菜单
        ContextMenu contextMenu = new ContextMenu();
        MenuItem downloadItem = new MenuItem(BUNDLE.getString("sftp.menu.download"));
        downloadItem.setOnAction(e -> {
            String selected = fileList.getSelectionModel().getSelectedItem();
            if (selected != null && selected.startsWith(ICON_FILE)) {
                String filename = selected.substring(ICON_FILE.length());
                DirectoryChooser chooser = new DirectoryChooser();
                chooser.setTitle(BUNDLE.getString("sftp.dialog.save_dir"));
                File dir = chooser.showDialog(this.getScene().getWindow());
                if (dir != null) {
                    downloadFile(filename, dir);
                }
            }
        });
        MenuItem editItem = new MenuItem(BUNDLE.getString("sftp.menu.edit"));
        editItem.setOnAction(e -> {
            String selected = fileList.getSelectionModel().getSelectedItem();
            if (selected != null && selected.startsWith(ICON_FILE)) {
                String filename = selected.substring(ICON_FILE.length());
                requestEdit(filename);
            }
        });
        contextMenu.getItems().addAll(downloadItem, editItem);
        fileList.setContextMenu(contextMenu);
        
        // 全路径显示与复制框及返回按钮
        HBox pathBox = new HBox(5);
        
        Button backBtn = new Button("⬆");
        backBtn.setTooltip(new Tooltip("返回上级目录"));
        backBtn.setOnAction(e -> {
            try {
                loadDirectory(currentPath + "/..");
            } catch (Exception ignored) {}
        });

        pathField = new TextField();
        pathField.setEditable(false);
        HBox.setHgrow(pathField, Priority.ALWAYS);
        pathField.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && pathField.getText() != null && !pathField.getText().isEmpty()) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent content = new ClipboardContent();
                content.putString(pathField.getText());
                clipboard.setContent(content);
                System.out.println("Copied to clipboard: " + pathField.getText());
            }
        });

        pathBox.getChildren().addAll(backBtn, pathField);

        // 监听列表选中项，动态更新路径框的内容
        fileList.getSelectionModel().selectedItemProperty().addListener((obs, oldVal, newVal) -> {
            if (newVal != null) {
                String separator = currentPath.endsWith("/") ? "" : "/";
                if (newVal.startsWith(ICON_DIR)) {
                    pathField.setText(currentPath + separator + newVal.substring(ICON_DIR.length()));
                } else if (newVal.startsWith(ICON_FILE)) {
                    pathField.setText(currentPath + separator + newVal.substring(ICON_FILE.length()));
                } else {
                    pathField.setText(currentPath);
                }
            } else {
                pathField.setText(currentPath);
            }
        });

        this.getChildren().addAll(header, pathBox, fileList);

        // 如果 SSH 连接正常，则尝试初始化 SFTP 并加载当前目录
        if (sshService.getSession() != null) {
            try {
                sftpClient = sshService.createSftpClient();
                loadDirectory(currentPath);
            } catch (Exception e) {
                fileList.getItems().add(BUNDLE.getString("sftp.msg.init_failed") + e.getMessage());
            }
        } else {
            fileList.getItems().add(BUNDLE.getString("sftp.msg.no_ssh"));
        }
        
        // 监听鼠标双击事件，实现目录切换功能
        fileList.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                String selected = fileList.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    if (selected.startsWith(ICON_DIR)) {
                        // 进入选中的目录
                        String dirName = selected.substring(ICON_DIR.length());
                        loadDirectory(currentPath + "/" + dirName);
                    } else if (selected.startsWith(ICON_FILE)) {
                        // 双击普通文件默认打开在线编辑
                        String filename = selected.substring(ICON_FILE.length());
                        requestEdit(filename);
                    }
                }
            }
        });
    }

    private void uploadFile(File localFile) {
        if (sftpClient == null) return;
        String remotePath = currentPath + "/" + localFile.getName();
        new Thread(() -> {
            try (InputStream in = new FileInputStream(localFile);
                 OutputStream out = sftpClient.write(remotePath)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                Platform.runLater(() -> loadDirectory(currentPath)); // 刷新目录
            } catch (Exception e) {
                Platform.runLater(() -> fileList.getItems().add(BUNDLE.getString("sftp.msg.upload_failed") + e.getMessage()));
            }
        }).start();
    }

    private void downloadFile(String filename, File localDir) {
        if (sftpClient == null) return;
        String remotePath = currentPath + "/" + filename;
        File localFile = new File(localDir, filename);
        new Thread(() -> {
            try (InputStream in = sftpClient.read(remotePath);
                 OutputStream out = new FileOutputStream(localFile)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                Platform.runLater(() -> System.out.println(BUNDLE.getString("sftp.msg.download_success") + localFile.getAbsolutePath()));
            } catch (Exception e) {
                Platform.runLater(() -> fileList.getItems().add(BUNDLE.getString("sftp.msg.download_failed") + e.getMessage()));
            }
        }).start();
    }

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
                String content = new String(buffer.toByteArray(), "UTF-8");
                
                Platform.runLater(() -> {
                    if (editCallback != null) {
                        editCallback.onEditRequested(filename, content, newContent -> {
                            saveFile(remotePath, newContent);
                        });
                    }
                });
            } catch (Exception e) {
                Platform.runLater(() -> fileList.getItems().add(BUNDLE.getString("sftp.msg.read_failed") + e.getMessage()));
            }
        }).start();
    }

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
     * 加载指定路径下的文件和目录列表。
     * 为防止网络请求阻塞界面导致卡顿，将读取操作放在了子线程中执行。
     * 
     * @param path 要加载的远程绝对或相对路径
     */
    private void loadDirectory(String path) {
        if (sftpClient == null) return;
        
        // 在子线程中执行网络 IO 操作
        new Thread(() -> {
            try {
                // 获取该路径下的所有文件/目录条目
                Iterable<SftpClient.DirEntry> entries = sftpClient.readDir(path);
                
                // 将可能包含 .. 的路径转换为标准的绝对路径，方便我们跟踪当前位置
                currentPath = sftpClient.canonicalPath(path); 
                
                // 数据获取完毕后，切换回 JavaFX 的主线程来更新 UI
                Platform.runLater(() -> {
                    // 清空之前的列表内容
                    fileList.getItems().clear();
                    // 同步更新顶部的路径框
                    pathField.setText(currentPath);
                    
                    // 过滤掉当前目录(.)和上级目录(..)，并将元素转为 List 以便排序
                    List<SftpClient.DirEntry> entryList = new ArrayList<>();
                    for (SftpClient.DirEntry entry : entries) {
                        String name = entry.getFilename();
                        if (!name.equals(".") && !name.equals("..")) {
                            entryList.add(entry);
                        }
                    }
                    
                    // 排序逻辑：先按是否为文件夹排序（文件夹在上方），然后按文件名忽略大小写字母顺序排序
                    entryList.sort((e1, e2) -> {
                        boolean isDir1 = e1.getAttributes().isDirectory();
                        boolean isDir2 = e2.getAttributes().isDirectory();
                        if (isDir1 && !isDir2) return -1;
                        if (!isDir1 && isDir2) return 1;
                        return e1.getFilename().compareToIgnoreCase(e2.getFilename());
                    });
                    
                    // 遍历排序好的条目并添加到 UI 列表
                    for (SftpClient.DirEntry entry : entryList) {
                        if (entry.getAttributes().isDirectory()) {
                            fileList.getItems().add(ICON_DIR + entry.getFilename());
                        } else {
                            fileList.getItems().add(ICON_FILE + entry.getFilename());
                        }
                    }
                });
            } catch (IOException e) {
                Platform.runLater(() -> {
                    fileList.getItems().add(BUNDLE.getString("sftp.msg.load_dir_failed") + e.getMessage());
                });
            }
        }).start();
    }
}
