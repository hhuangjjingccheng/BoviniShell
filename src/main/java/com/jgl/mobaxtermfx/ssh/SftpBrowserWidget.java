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
 * 通过 fx:root 模式加载 FXML，实现视图与控制逻辑彻底分离。
 * 外部调用方式保持不变：new SftpBrowserWidget(sshService)
 */
public class SftpBrowserWidget extends VBox {

    private SftpClient sftpClient;
    private String currentPath = ".";
    private FileEditCallback editCallback;
    
    private final SvgIconData folderIconData;
    private final SvgIconData fileIconData;
    private final SvgIconData jarIconData;
    private static final ResourceBundle BUNDLE = ResourceBundle.getBundle(AppConstants.RESOURCE_BUNDLE_NAME);

    // =========================================================================
    // FXML 注入控件
    // =========================================================================

    @FXML private TextField pathField;
    @FXML private Button backBtn;
    @FXML private TableView<SftpClient.DirEntry> fileTable;
    @FXML private TableColumn<SftpClient.DirEntry, SftpClient.DirEntry> nameCol;
    @FXML private TableColumn<SftpClient.DirEntry, String> sizeCol;
    @FXML private TableColumn<SftpClient.DirEntry, String> timeCol;
    @FXML private TableColumn<SftpClient.DirEntry, String> permCol;
    @FXML private MenuItem downloadItem;
    @FXML private MenuItem editItem;

    public interface FileEditCallback {
        void onEditRequested(String filename, String content, Consumer<String> saveFn);
    }

    public void setEditCallback(FileEditCallback callback) {
        this.editCallback = callback;
    }

    public SftpBrowserWidget(SshService sshService) {
        // 预加载并解析所有 SVG 资源
        this.folderIconData = parseSvg("/icon/folder.svg");
        this.fileIconData = parseSvg("/icon/file.svg");
        this.jarIconData = parseSvg("/icon/jar.svg");

        // 加载 FXML 布局（fx:root 模式）
        try {
            URL fxmlUrl = getClass().getResource("/fxml/SftpBrowserWidget.fxml");
            FXMLLoader fxmlLoader = new FXMLLoader(fxmlUrl);
            fxmlLoader.setRoot(this);
            fxmlLoader.setController(this);
            fxmlLoader.setResources(BUNDLE);
            fxmlLoader.load();
        } catch (IOException e) {
            throw new RuntimeException("Failed to load SftpBrowserWidget.fxml", e);
        }

        // 尝试建立连接并加载数据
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
     * FXML 加载完毕后由 JavaFX 框架自动调用，用来初始化渲染逻辑与交互事件。
     */
    @FXML
    private void initialize() {
        // 1. 初始化列渲染逻辑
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
                    
                    // 根据文件扩展名选择图标与默认颜色
                    SvgIconData iconData;
                    String defaultColor;
                    if (isDir) {
                        iconData = folderIconData;
                        defaultColor = "#EAC54F";
                    } else if (item.getFilename().toLowerCase().endsWith(".jar")) {
                        iconData = jarIconData;
                        defaultColor = "#909090"; // jar.svg 自带颜色，这里作为 fallback
                    } else {
                        iconData = fileIconData;
                        defaultColor = "#909090";
                    }
                    
                    setGraphic(createSvgIconNode(iconData, defaultColor));
                }
            }
        });

        sizeCol.setCellValueFactory(cd -> {
            SftpClient.DirEntry item = cd.getValue();
            if (item.getAttributes().isDirectory()) return new SimpleStringProperty("");
            return new SimpleStringProperty(formatSize(item.getAttributes().getSize()));
        });

        timeCol.setCellValueFactory(cd -> {
            FileTime time = cd.getValue().getAttributes().getModifyTime();
            if (time == null) return new SimpleStringProperty("");
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
            return new SimpleStringProperty(sdf.format(new Date(time.toMillis())));
        });

        permCol.setCellValueFactory(cd -> {
            int perms = cd.getValue().getAttributes().getPermissions();
            return new SimpleStringProperty(formatPermissions(perms, cd.getValue().getAttributes().isDirectory()));
        });

        // 2. 绑定按钮与输入框事件
        backBtn.setOnAction(e -> {
            try { loadDirectory(currentPath + "/.."); } catch (Exception ignored) {}
        });

        pathField.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2 && pathField.getText() != null && !pathField.getText().isEmpty()) {
                Clipboard clipboard = Clipboard.getSystemClipboard();
                ClipboardContent content = new ClipboardContent();
                content.putString(pathField.getText());
                clipboard.setContent(content);
                System.out.println("Copied to clipboard: " + pathField.getText());
            }
        });

        // 3. 绑定拖拽事件
        fileTable.setOnDragOver(event -> {
            if (event.getDragboard().hasFiles()) {
                event.acceptTransferModes(TransferMode.COPY);
            }
            event.consume();
        });

        fileTable.setOnDragDropped(event -> {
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

        // 4. 绑定右键菜单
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

        editItem.setOnAction(e -> {
            SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
            if (selected != null && !selected.getAttributes().isDirectory()) {
                requestEdit(selected.getFilename());
            }
        });

        // 5. 绑定表格核心事件
        fileTable.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                SftpClient.DirEntry selected = fileTable.getSelectionModel().getSelectedItem();
                if (selected != null) {
                    if (selected.getAttributes().isDirectory()) {
                        loadDirectory(currentPath + "/" + selected.getFilename());
                    } else {
                        requestEdit(selected.getFilename());
                    }
                }
            }
        });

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
    // =========================================================================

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
                Platform.runLater(() -> loadDirectory(currentPath)); 
            } catch (Exception e) {
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.upload_failed") + e.getMessage()));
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
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.download_failed") + e.getMessage()));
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
                Platform.runLater(() -> System.err.println(BUNDLE.getString("sftp.msg.read_failed") + e.getMessage()));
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

    private void loadDirectory(String path) {
        if (sftpClient == null) return;

        new Thread(() -> {
            try {
                Iterable<SftpClient.DirEntry> entries = sftpClient.readDir(path);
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

    // =========================================================================
    // 工具辅助方法
    // =========================================================================

    private static class SvgPathData {
        String d;
        String fill;
        SvgPathData(String d, String fill) { this.d = d; this.fill = fill; }
    }
    
    private static class SvgIconData {
        List<SvgPathData> paths = new ArrayList<>();
        double viewBoxWidth = 24.0;
        double viewBoxHeight = 24.0;
    }

    /**
     * 高级 SVG 解析器：支持多路径提取、支持解析原生填充色、支持动态 viewBox 识别。
     */
    private SvgIconData parseSvg(String resourcePath) {
        SvgIconData data = new SvgIconData();
        try (InputStream in = getClass().getResourceAsStream(resourcePath)) {
            if (in == null) return data;
            String content = new String(in.readAllBytes(), "UTF-8");
            
            String viewBox = extractAttribute(content, "viewBox=\"");
            if (viewBox != null) {
                String[] parts = viewBox.split(" ");
                if (parts.length >= 4) {
                    data.viewBoxWidth = Double.parseDouble(parts[2]);
                    data.viewBoxHeight = Double.parseDouble(parts[3]);
                }
            }
            
            int idx = 0;
            while ((idx = content.indexOf("<path", idx)) != -1) {
                int endIdx = content.indexOf(">", idx);
                if (endIdx == -1) break;
                String pathStr = content.substring(idx, endIdx);
                
                String d = extractAttribute(pathStr, "d=\"");
                String fill = extractAttribute(pathStr, "fill=\"");
                if (d != null) {
                    data.paths.add(new SvgPathData(d, fill));
                }
                idx = endIdx;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return data;
    }
    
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
     * 将解析好的 SVG 路径数据组装成可渲染的 JavaFX 节点 (Node)。
     * 自动处理内部多颜色映射与 viewBox 等比缩放适配。
     */
    private javafx.scene.Node createSvgIconNode(SvgIconData data, String defaultFillColor) {
        javafx.scene.Group group = new javafx.scene.Group();
        for (SvgPathData pathData : data.paths) {
            SVGPath p = new SVGPath();
            p.setContent(pathData.d);
            // 优先使用 SVG 自身定义的颜色，否则使用传入的默认颜色
            if (pathData.fill != null && !pathData.fill.isEmpty() && !pathData.fill.equals("currentColor")) {
                p.setFill(javafx.scene.paint.Color.web(pathData.fill));
            } else {
                p.setFill(javafx.scene.paint.Color.web(defaultFillColor));
            }
            group.getChildren().add(p);
        }
        
        // 精准缩放以贴合 16x16 的表格单元格尺寸
        double scaleX = 16.0 / data.viewBoxWidth;
        double scaleY = 16.0 / data.viewBoxHeight;
        group.getTransforms().add(new javafx.scene.transform.Scale(scaleX, scaleY));
        
        // 外部包裹一个占位固定的 Pane，防止表格行高被撑开
        javafx.scene.layout.Pane wrapper = new javafx.scene.layout.Pane(group);
        wrapper.setMinSize(16, 16);
        wrapper.setMaxSize(16, 16);
        wrapper.setPrefSize(16, 16);
        return wrapper;
    }

    private String formatSize(long size) {
        if (size < 1024) return size + " B";
        int z = (63 - Long.numberOfLeadingZeros(size)) / 10;
        return String.format("%.1f %sB", (double)size / (1L << (z * 10)), " KMGTPE".charAt(z));
    }

    private String formatPermissions(int perms, boolean isDir) {
        StringBuilder sb = new StringBuilder();
        sb.append(isDir ? 'd' : '-');
        sb.append((perms & 0400) != 0 ? 'r' : '-');
        sb.append((perms & 0200) != 0 ? 'w' : '-');
        sb.append((perms & 0100) != 0 ? 'x' : '-');
        sb.append((perms & 0040) != 0 ? 'r' : '-');
        sb.append((perms & 0020) != 0 ? 'w' : '-');
        sb.append((perms & 0010) != 0 ? 'x' : '-');
        sb.append((perms & 0004) != 0 ? 'r' : '-');
        sb.append((perms & 0002) != 0 ? 'w' : '-');
        sb.append((perms & 0001) != 0 ? 'x' : '-');
        return sb.toString();
    }
}
