package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.model.AreaType;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import com.jgl.bovinishell.ui.dialog.DialogWallpaperSupport;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.NativeFileChooser;
import com.jgl.bovinishell.utils.ThemeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.jgl.bovinishell.utils.ImageDecodeUtils;
import javax.swing.*;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.lang.ref.SoftReference;

/**
 * 壁纸图片选择器右侧「照片预览面板 (Accessory)」支持组件。
 * <p>
 * 支持能力：
 * <ul>
 *   <li>在 {@link JFileChooser} 右侧挂载内置预览面板 (Accessory)，点击选择图片文件（或键盘上下键切换选中项）时切换预览；</li>
 *   <li>展示等比高清缩略图、文件名、原始像素分辨率及文件体积；</li>
 *   <li>内置异步 IO 解码与内存 LRU 缓存，保证选中高分辨率大图时 Swing EDT 零卡顿。</li>
 * </ul>
 */
public final class ImageHoverPreviewSupport {
    private static final Logger log = LoggerFactory.getLogger(ImageHoverPreviewSupport.class);

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(
            "png", "jpg", "jpeg", "bmp", "gif", "webp"
    );

    private static final int MAX_THUMB_DIMENSION = 480;
    private static final int ACCESSORY_WIDTH = 192;

    private static volatile File lastBrowsedDirectory = null;

    /**
     * 缓存解码后的缩略图及原始图片元数据
     */
    public static final class ImagePreviewMeta {
        private final File file;
        private final BufferedImage thumbnail;
        private final int originalWidth;
        private final int originalHeight;
        private final long fileSizeBytes;

        public ImagePreviewMeta(File file, BufferedImage thumbnail, int originalWidth, int originalHeight, long fileSizeBytes) {
            this.file = file;
            this.thumbnail = thumbnail;
            this.originalWidth = originalWidth;
            this.originalHeight = originalHeight;
            this.fileSizeBytes = fileSizeBytes;
        }

        public File getFile() {
            return file;
        }

        public BufferedImage getThumbnail() {
            return thumbnail;
        }

        public int getOriginalWidth() {
            return originalWidth;
        }

        public int getOriginalHeight() {
            return originalHeight;
        }

        public long getFileSizeBytes() {
            return fileSizeBytes;
        }
    }

    private static final Map<String, SoftReference<ImagePreviewMeta>> THUMB_CACHE = Collections.synchronizedMap(
            new LinkedHashMap<>(24, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, SoftReference<ImagePreviewMeta>> eldest) {
                    if (size() > 32) {
                        SoftReference<ImagePreviewMeta> ref = eldest.getValue();
                        ImagePreviewMeta old = ref != null ? ref.get() : null;
                        if (old != null && old.getThumbnail() != null) {
                            old.getThumbnail().flush();
                        }
                        return true;
                    }
                    return false;
                }
            }
    );

    private ImageHoverPreviewSupport() {
    }

    /**
     * 使用当前操作系统原生的文件管理器选择壁纸图片，并记住最近浏览目录。
     *
     * @param parent      父级窗口/组件
     * @param currentPath 当前已配置的壁纸路径（可为空）
     * @return 选中的图片文件
     */
    public static Optional<File> chooseWallpaperFile(Component parent, String currentPath) {
        File initialDir = resolveInitialDirectory(currentPath);
        Optional<File> selected = NativeFileChooser.openFile(
                parent,
                I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_CHOOSER_TITLE),
                initialDir,
                NativeFileChooser.FileFilter.of(
                        "图片文件 (*.png, *.jpg, *.jpeg, *.bmp, *.gif, *.webp)",
                        "png", "jpg", "jpeg", "bmp", "gif", "webp"
                )
        );
        selected.ifPresent(file -> {
            File dir = file.getParentFile();
            if (dir != null && dir.isDirectory()) {
                lastBrowsedDirectory = dir;
            }
        });
        return selected;
    }

    /**
     * 创建带右侧照片预览面板（点击选择切换）的壁纸文件选择器。
     *
     * @param currentPath 当前已配置的壁纸路径（可为空）
     * @return 增强后的 JFileChooser 实例
     */
    public static JFileChooser createWallpaperFileChooser(String currentPath) {
        File initialDir = resolveInitialDirectory(currentPath);

        JFileChooser chooser = new JFileChooser(initialDir) {
            @Override
            protected JDialog createDialog(Component parent) throws HeadlessException {
                JDialog dialog = super.createDialog(parent);
                // 在 pack 阶段提前挂载弹框背景壁纸画布并完成 validate，避免在 WINDOW_OPENED 时动态卸载导致列表空白或点击失效
                DialogWallpaperSupport.install(dialog);
                dialog.validate();
                return dialog;
            }
        };
        chooser.setDialogTitle(I18nUtils.getString(I18nKeys.SETTINGS_WALLPAPER_CHOOSER_TITLE));
        chooser.setFileSelectionMode(JFileChooser.FILES_ONLY);
        chooser.setAcceptAllFileFilterUsed(true);
        chooser.setFileFilter(new FileNameExtensionFilter(
                "图片文件 (*.png, *.jpg, *.jpeg, *.bmp, *.gif, *.webp)",
                "png", "jpg", "jpeg", "bmp", "gif", "webp"
        ));

        chooser.addActionListener(e -> {
            if (JFileChooser.APPROVE_SELECTION.equals(e.getActionCommand())) {
                File sel = chooser.getSelectedFile();
                if (sel != null && sel.getParentFile() != null && sel.getParentFile().isDirectory()) {
                    lastBrowsedDirectory = sel.getParentFile();
                } else if (chooser.getCurrentDirectory() != null && chooser.getCurrentDirectory().isDirectory()) {
                    lastBrowsedDirectory = chooser.getCurrentDirectory();
                }
            }
        });

        installFileChooserPreviewAccessory(chooser);

        if (currentPath != null && !currentPath.isBlank()) {
            File curFile = new File(currentPath.trim());
            if (isImageFile(curFile)) {
                chooser.setSelectedFile(curFile);
                if (chooser.getAccessory() instanceof PreviewCanvasPanel canvas) {
                    loadAndDisplayPreview(curFile, canvas);
                }
            }
        }
        return chooser;
    }

    /**
     * 智能解析壁纸文件选择器的初始打开目录：
     * 优先使用当前输入框路径所在目录 → 最近浏览目录 → 其他区域已配置的壁纸目录（如 Downloads） → 系统图片/下载目录。
     */
    static File resolveInitialDirectory(String currentPath) {
        File dir = extractValidDirectory(currentPath);
        if (dir != null) {
            return dir;
        }
        if (lastBrowsedDirectory != null && lastBrowsedDirectory.isDirectory()) {
            return lastBrowsedDirectory;
        }
        try {
            ConfigRepository configRepo = AppContext.getService(ConfigRepository.class);
            AppConfig config = configRepo != null ? configRepo.loadConfig() : null;
            if (config != null) {
                String[] candidates = {
                        config.getDialogBackgroundImagePath(),
                        config.getPopupMenuBackgroundImagePath(),
                        config.getFloatingPopoverBackgroundImagePath(),
                        config.getTerminalBackgroundImagePath(),
                        config.getExplorerBackgroundImagePath(),
                        config.getSystemInfoBackgroundImagePath(),
                        config.getSftpBackgroundImagePath()
                };
                for (String candidate : candidates) {
                    File candidateDir = extractValidDirectory(candidate);
                    if (candidateDir != null) {
                        return candidateDir;
                    }
                }
            }
        } catch (Exception e) {
            log.trace("解析壁纸默认选择目录异常: {}", e.getMessage());
        }
        String userHome = System.getProperty("user.home");
        if (userHome != null && !userHome.isBlank()) {
            File downloads = new File(userHome, "Downloads");
            if (downloads.isDirectory()) {
                return downloads;
            }
            File pictures = new File(userHome, "Pictures");
            if (pictures.isDirectory()) {
                return pictures;
            }
        }
        return null;
    }

    private static File extractValidDirectory(String path) {
        if (path == null || path.isBlank()) {
            return null;
        }
        File f = new File(path.trim());
        File dir = f.isDirectory() ? f : f.getParentFile();
        if (dir != null && dir.exists() && dir.isDirectory()) {
            return dir;
        }
        return null;
    }

    /**
     * 为 JFileChooser 挂载右侧 Accessory 预览面板，点击选择文件时切换预览。
     */
    public static void installFileChooserPreviewAccessory(JFileChooser chooser) {
        if (chooser == null) return;

        PreviewCanvasPanel accessoryCanvas = new PreviewCanvasPanel();
        accessoryCanvas.setPreferredSize(new Dimension(ACCESSORY_WIDTH, 220));
        accessoryCanvas.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
        chooser.setAccessory(accessoryCanvas);

        chooser.addPropertyChangeListener(evt -> {
            String prop = evt.getPropertyName();
            if (JFileChooser.SELECTED_FILE_CHANGED_PROPERTY.equals(prop)) {
                File sel = (File) evt.getNewValue();
                if (sel == null) {
                    sel = chooser.getSelectedFile();
                }
                if (isImageFile(sel)) {
                    loadAndDisplayPreview(sel, accessoryCanvas);
                } else {
                    accessoryCanvas.clearPreview();
                }
            } else if (JFileChooser.SELECTED_FILES_CHANGED_PROPERTY.equals(prop)) {
                File sel = chooser.getSelectedFile();
                if (isImageFile(sel)) {
                    loadAndDisplayPreview(sel, accessoryCanvas);
                }
            } else if (JFileChooser.DIRECTORY_CHANGED_PROPERTY.equals(prop)) {
                File newDir = (evt.getNewValue() instanceof File f) ? f : chooser.getCurrentDirectory();
                if (newDir != null && newDir.isDirectory()) {
                    lastBrowsedDirectory = newDir;
                }
                accessoryCanvas.clearPreview();
            }
        });

        bindInternalFileListSelection(chooser, chooser, accessoryCanvas);
    }

    private static void bindInternalFileListSelection(Container container, JFileChooser chooser, PreviewCanvasPanel accessoryCanvas) {
        if (container == null) return;
        for (Component child : container.getComponents()) {
            if (child instanceof JList<?> list) {
                list.addListSelectionListener(e -> {
                    if (!e.getValueIsAdjusting()) {
                        Object val = list.getSelectedValue();
                        if (val instanceof File f) {
                            if (isImageFile(f)) {
                                loadAndDisplayPreview(f, accessoryCanvas);
                            } else {
                                accessoryCanvas.clearPreview();
                            }
                        }
                    }
                });
            } else if (child instanceof JTable table) {
                table.getSelectionModel().addListSelectionListener(e -> {
                    if (!e.getValueIsAdjusting()) {
                        File sel = chooser.getSelectedFile();
                        if (isImageFile(sel)) {
                            loadAndDisplayPreview(sel, accessoryCanvas);
                        }
                    }
                });
            }
            if (child instanceof Container sub) {
                bindInternalFileListSelection(sub, chooser, accessoryCanvas);
            }
        }
    }

    public static boolean isImageFile(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            return false;
        }
        String name = file.getName();
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return false;
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return IMAGE_EXTENSIONS.contains(ext);
    }

    private static String buildCacheKey(File file) {
        return file.getAbsolutePath() + "@" + file.lastModified() + "#" + file.length();
    }

    private static void loadAndDisplayPreview(File file, PreviewCanvasPanel accessoryCanvas) {
        if (file == null || accessoryCanvas == null) return;
        String key = buildCacheKey(file);
        SoftReference<ImagePreviewMeta> ref = THUMB_CACHE.get(key);
        ImagePreviewMeta cached = ref != null ? ref.get() : null;
        if (cached != null) {
            accessoryCanvas.showPreview(cached);
            return;
        }

        accessoryCanvas.showLoading(file);

        AppExecutors.io().execute(() -> {
            ImagePreviewMeta meta = decodeThumbnailMeta(file);
            if (meta != null) {
                THUMB_CACHE.put(key, new SoftReference<>(meta));
            }
            SwingUtilities.invokeLater(() -> {
                if (meta != null && file.equals(accessoryCanvas.getTargetFile())) {
                    accessoryCanvas.showPreview(meta);
                }
            });
        });
    }

    public static ImagePreviewMeta decodeThumbnailMeta(File file) {
        if (!isImageFile(file)) return null;
        try {
            ImageDecodeUtils.DecodedImageResult decoded =
                    ImageDecodeUtils.decodeWithOriginalSize(file, MAX_THUMB_DIMENSION);
            if (decoded == null || decoded.image() == null) {
                return null;
            }
            return new ImagePreviewMeta(
                    file, decoded.image(), decoded.originalWidth(), decoded.originalHeight(), file.length());
        } catch (Throwable e) {
            return null;
        }
    }

    private static String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format(Locale.ROOT, "%.1f KB", bytes / 1024.0);
        } else {
            return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024.0));
        }
    }

    /**
     * JFileChooser 右侧 Accessory 高清照片预览面板
     */
    public static final class PreviewCanvasPanel extends JPanel {
        private File targetFile;
        private ImagePreviewMeta currentMeta;
        private boolean loading;

        public PreviewCanvasPanel() {
            setOpaque(false);
        }

        public File getTargetFile() {
            return targetFile;
        }

        public ImagePreviewMeta getCurrentMeta() {
            return currentMeta;
        }

        public void showLoading(File file) {
            this.targetFile = file;
            this.currentMeta = null;
            this.loading = true;
            repaint();
        }

        public void showPreview(ImagePreviewMeta meta) {
            this.targetFile = meta != null ? meta.getFile() : null;
            this.currentMeta = meta;
            this.loading = false;
            repaint();
        }

        public void clearPreview() {
            this.targetFile = null;
            this.currentMeta = null;
            this.loading = false;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

                Insets ins = getInsets();
                int x = ins.left;
                int y = ins.top;
                int w = getWidth() - ins.left - ins.right;
                int h = getHeight() - ins.top - ins.bottom;
                if (w <= 10 || h <= 10) return;

                boolean isDark = ThemeUtils.getEffectiveTheme() == null
                        || ThemeUtils.getEffectiveTheme().toLowerCase(Locale.ROOT).contains("dark");
                boolean isEn = I18nUtils.getCurrentLocale() != null
                        && "en".equalsIgnoreCase(I18nUtils.getCurrentLocale().getLanguage());

                boolean hasWp = AreaWallpaperRenderer.forArea(AreaType.DIALOG).hasWallpaper();
                Color cardBg = hasWp
                        ? ThemeUtils.getGlassCardBackground()
                        : (isDark ? new Color(26, 28, 32, 248) : new Color(252, 253, 255, 248));
                Color borderColor = hasWp
                        ? ThemeUtils.getGlassBorderColor()
                        : (isDark ? new Color(68, 74, 86) : new Color(204, 210, 222));

                g2.setColor(cardBg);
                g2.fillRoundRect(x, y, w, h, 10, 10);

                // 顶部标题条
                int headerH = 22;
                g2.setColor(hasWp
                        ? ThemeUtils.getGlassCardHeaderBackground()
                        : (isDark ? new Color(36, 39, 45) : new Color(238, 242, 248)));
                g2.fillRoundRect(x + 1, y + 1, w - 2, headerH, 9, 9);
                g2.fillRect(x + 1, y + 12, w - 2, headerH - 11);

                g2.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
                g2.setColor(isDark ? new Color(210, 216, 228) : new Color(45, 52, 64));
                String headerText = isEn ? "Photo Preview" : "照片预览";
                g2.drawString(headerText, x + 8, y + 15);

                int footerH = 38;
                int imgBoxX = x + 6;
                int imgBoxY = y + headerH + 6;
                int imgBoxW = w - 12;
                int imgBoxH = h - headerH - footerH - 10;

                // 图片画布背景（壁纸开启时采用微透水晶画布底，消除纯黑块）
                g2.setColor(hasWp
                        ? (isDark ? new Color(12, 14, 18, 80) : new Color(255, 255, 255, 110))
                        : (isDark ? new Color(18, 19, 22) : new Color(242, 244, 248)));
                g2.fillRoundRect(imgBoxX, imgBoxY, imgBoxW, imgBoxH, 6, 6);

                if (currentMeta != null && currentMeta.getThumbnail() != null) {
                    BufferedImage thumb = currentMeta.getThumbnail();
                    int tw = thumb.getWidth();
                    int th = thumb.getHeight();
                    if (tw > 0 && th > 0 && imgBoxW > 4 && imgBoxH > 4) {
                        double scale = Math.min((double) (imgBoxW - 4) / tw, (double) (imgBoxH - 4) / th);
                        int drawW = Math.max(1, (int) Math.round(tw * scale));
                        int drawH = Math.max(1, (int) Math.round(th * scale));
                        int drawX = imgBoxX + (imgBoxW - drawW) / 2;
                        int drawY = imgBoxY + (imgBoxH - drawH) / 2;

                        Shape oldClip = g2.getClip();
                        g2.clip(new RoundRectangle2D.Float(imgBoxX + 1, imgBoxY + 1, imgBoxW - 2, imgBoxH - 2, 6, 6));
                        g2.drawImage(thumb, drawX, drawY, drawW, drawH, null);
                        g2.setClip(oldClip);
                    }

                    // 底部文件名 + 分辨率 + 大小信息
                    int metaY = imgBoxY + imgBoxH + 14;
                    g2.setFont(FontUtils.getUIFont(Font.BOLD, 10.5f));
                    g2.setColor(isDark ? new Color(230, 234, 242) : new Color(30, 35, 45));
                    String fileName = ellipsize(currentMeta.getFile().getName(), g2.getFontMetrics(), w - 16);
                    g2.drawString(fileName, x + 8, metaY);

                    g2.setFont(FontUtils.getUIFont(Font.PLAIN, 10f));
                    g2.setColor(isDark ? new Color(110, 175, 255) : new Color(37, 99, 235));
                    String info = currentMeta.getOriginalWidth() + " × " + currentMeta.getOriginalHeight()
                            + " px  ·  " + formatFileSize(currentMeta.getFileSizeBytes());
                    g2.drawString(info, x + 8, metaY + 15);
                } else if (loading) {
                    g2.setFont(FontUtils.getUIFont(Font.PLAIN, 11f));
                    g2.setColor(isDark ? new Color(160, 168, 180) : new Color(100, 110, 125));
                    String msg = isEn ? "Loading preview..." : "正在加载预览...";
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(msg, imgBoxX + (imgBoxW - fm.stringWidth(msg)) / 2, imgBoxY + imgBoxH / 2 + 4);
                } else {
                    g2.setFont(FontUtils.getUIFont(Font.PLAIN, 10.5f));
                    g2.setColor(isDark ? new Color(130, 138, 150) : new Color(120, 128, 140));
                    String line1 = isEn ? "Select an image file" : "点击选择图片文件";
                    String line2 = isEn ? "to preview photo" : "即可查看预览大图";
                    FontMetrics fm = g2.getFontMetrics();
                    g2.drawString(line1, imgBoxX + (imgBoxW - fm.stringWidth(line1)) / 2, imgBoxY + imgBoxH / 2 - 4);
                    g2.drawString(line2, imgBoxX + (imgBoxW - fm.stringWidth(line2)) / 2, imgBoxY + imgBoxH / 2 + 14);
                }

                // 外框描边
                g2.setColor(borderColor);
                g2.drawRoundRect(x, y, w - 1, h - 1, 10, 10);
            } finally {
                g2.dispose();
            }
        }

        private static String ellipsize(String text, FontMetrics fm, int maxWidth) {
            if (text == null || fm.stringWidth(text) <= maxWidth) {
                return text != null ? text : "";
            }
            String ellipsis = "...";
            int len = text.length();
            while (len > 4 && fm.stringWidth(text.substring(0, len) + ellipsis) > maxWidth) {
                len--;
            }
            return text.substring(0, len) + ellipsis;
        }
    }
}
