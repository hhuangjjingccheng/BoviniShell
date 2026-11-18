package com.jgl.bovinishell.ui.dialog.settings;

import com.jgl.bovinishell.model.AreaType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;
import java.util.regex.Pattern;

/**
 * 主题壁纸套图智能解析与导入引擎 (ThemePackageImporter)
 * <p>
 * 严格按照标准规范（以「赛博朋克2077」为标准）：
 * 必须完整包含 7 张图片，且命名符合：
 * • 主体名称-主体-左.{ext}  (会话列表)
 * • 主体名称-主体-中.{ext}  (终端工作区)
 * • 主体名称-主体-右.{ext}  (状态通知)
 * • 主体名称-主体-下.{ext}  (SFTP与命令)
 * • 主体名称-弹框-窗.{ext}  (独立对话框)
 * • 主体名称-弹框-菜.{ext}  (右键与菜单)
 * • 主体名称-弹框-浮.{ext}  (悬浮卡片)
 */
public class ThemePackageImporter {

    private static final Logger log = LoggerFactory.getLogger(ThemePackageImporter.class);

    public static final Set<String> SUPPORTED_EXTENSIONS = Set.of(
            "jpg", "jpeg", "png", "bmp", "webp", "gif"
    );

    // 标准规范匹配正则：支持 前缀[-_空格]主体[-_空格]方位 / 前缀[-_空格]弹框[-_空格]类型
    private static final Pattern P_MAIN_LEFT = Pattern.compile("(?:^|[-_\\s])主体[-_\\s]*左$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_MAIN_CENTER = Pattern.compile("(?:^|[-_\\s])主体[-_\\s]*中$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_MAIN_RIGHT = Pattern.compile("(?:^|[-_\\s])主体[-_\\s]*右$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_MAIN_BOTTOM = Pattern.compile("(?:^|[-_\\s])主体[-_\\s]*下$", Pattern.CASE_INSENSITIVE);

    private static final Pattern P_DIALOG_WINDOW = Pattern.compile("(?:^|[-_\\s])(?:弹框|弹窗)[-_\\s]*窗$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_DIALOG_MENU = Pattern.compile("(?:^|[-_\\s])(?:弹框|弹窗)[-_\\s]*菜$", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_DIALOG_FLOATING = Pattern.compile("(?:^|[-_\\s])(?:弹框|弹窗)[-_\\s]*浮$", Pattern.CASE_INSENSITIVE);

    // 宽松备选匹配正则（仅当标准匹配未命中时作为兜底参考）
    private static final Pattern P_FUZZY_MAIN_LEFT = Pattern.compile("主体[-_\\s]*左", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FUZZY_MAIN_CENTER = Pattern.compile("主体[-_\\s]*中", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FUZZY_MAIN_RIGHT = Pattern.compile("主体[-_\\s]*右", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FUZZY_MAIN_BOTTOM = Pattern.compile("主体[-_\\s]*下", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FUZZY_DIALOG_WINDOW = Pattern.compile("(?:弹框|弹窗)[-_\\s]*窗", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FUZZY_DIALOG_MENU = Pattern.compile("(?:弹框|弹窗)[-_\\s]*菜", Pattern.CASE_INSENSITIVE);
    private static final Pattern P_FUZZY_DIALOG_FLOATING = Pattern.compile("(?:弹框|弹窗)[-_\\s]*浮", Pattern.CASE_INSENSITIVE);

    /**
     * 7 大必须具备的区域类型列表
     */
    public static final AreaType[] ALL_SEVEN_AREAS = {
            AreaType.EXPLORER,
            AreaType.TERMINAL,
            AreaType.SYSTEM_INFO,
            AreaType.SFTP,
            AreaType.DIALOG,
            AreaType.POPUP_MENU,
            AreaType.FLOATING_POPOVER
    };

    /**
     * 识别单个文件名所对应的区域类型。
     *
     * @param fileName 文件名（带扩展名）
     * @return 匹配的 AreaType，若不符合标准则返回 null
     */
    public static AreaType matchAreaType(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return null;
        }

        // 移除扩展名
        String baseName = fileName.trim();
        int dotIdx = baseName.lastIndexOf('.');
        if (dotIdx > 0) {
            baseName = baseName.substring(0, dotIdx).trim();
        }

        // 1. 标准命名匹配（以赛博朋克2077为准：主题名称-主体-左/中/右/下，主题名称-弹框-窗/菜/浮）
        if (P_MAIN_LEFT.matcher(baseName).find()) return AreaType.EXPLORER;
        if (P_MAIN_CENTER.matcher(baseName).find()) return AreaType.TERMINAL;
        if (P_MAIN_RIGHT.matcher(baseName).find()) return AreaType.SYSTEM_INFO;
        if (P_MAIN_BOTTOM.matcher(baseName).find()) return AreaType.SFTP;

        if (P_DIALOG_WINDOW.matcher(baseName).find()) return AreaType.DIALOG;
        if (P_DIALOG_MENU.matcher(baseName).find()) return AreaType.POPUP_MENU;
        if (P_DIALOG_FLOATING.matcher(baseName).find()) return AreaType.FLOATING_POPOVER;

        // 2. 兜底容错匹配（针对中间带有附加字符的场景）
        if (P_FUZZY_MAIN_LEFT.matcher(baseName).find()) return AreaType.EXPLORER;
        if (P_FUZZY_MAIN_CENTER.matcher(baseName).find()) return AreaType.TERMINAL;
        if (P_FUZZY_MAIN_RIGHT.matcher(baseName).find()) return AreaType.SYSTEM_INFO;
        if (P_FUZZY_MAIN_BOTTOM.matcher(baseName).find()) return AreaType.SFTP;

        if (P_FUZZY_DIALOG_WINDOW.matcher(baseName).find()) return AreaType.DIALOG;
        if (P_FUZZY_DIALOG_MENU.matcher(baseName).find()) return AreaType.POPUP_MENU;
        if (P_FUZZY_DIALOG_FLOATING.matcher(baseName).find()) return AreaType.FLOATING_POPOVER;

        return null;
    }

    /**
     * 校验文件是否为支持的有效图片格式
     */
    public static boolean isSupportedImageFile(File file) {
        if (file == null || !file.isFile() || file.isHidden()) {
            return false;
        }
        String name = file.getName();
        if (name.startsWith(".")) {
            return false;
        }
        int dotIdx = name.lastIndexOf('.');
        if (dotIdx < 0 || dotIdx == name.length() - 1) {
            return false;
        }
        String ext = name.substring(dotIdx + 1).toLowerCase();
        return SUPPORTED_EXTENSIONS.contains(ext);
    }

    /**
     * 解析给定文件夹并校验其是否满足完整 7 张主题壁纸规范。
     *
     * @param directory 目标文件夹
     * @return 匹配结果对象
     */
    public static ThemePackageMatchResult parseDirectory(File directory) {
        if (directory == null || !directory.exists() || !directory.isDirectory()) {
            log.warn("主题包目录无效或不存在: {}", directory);
            return new ThemePackageMatchResult(directory, Collections.emptyMap(), Collections.emptyList(), 0);
        }

        File[] files = directory.listFiles();
        if (files == null || files.length == 0) {
            log.info("主题包目录为空: {}", directory.getAbsolutePath());
            return new ThemePackageMatchResult(directory, Collections.emptyMap(), Collections.emptyList(), 0);
        }

        Arrays.sort(files, Comparator.comparing(File::getName));

        Map<AreaType, File> matchedMap = new EnumMap<>(AreaType.class);
        List<File> unmatchedImages = new ArrayList<>();
        int totalImageFiles = 0;

        for (File file : files) {
            if (!isSupportedImageFile(file)) {
                continue;
            }
            totalImageFiles++;
            AreaType matchedArea = matchAreaType(file.getName());
            if (matchedArea != null) {
                if (!matchedMap.containsKey(matchedArea)) {
                    matchedMap.put(matchedArea, file);
                } else {
                    unmatchedImages.add(file);
                }
            } else {
                unmatchedImages.add(file);
            }
        }

        return new ThemePackageMatchResult(directory, matchedMap, unmatchedImages, totalImageFiles);
    }

    /**
     * 主题包匹配与校验结果。
     */
    public static class ThemePackageMatchResult {
        private final File directory;
        private final Map<AreaType, File> matchedFiles;
        private final List<File> unmatchedImages;
        private final List<AreaType> missingAreas;
        private final int totalImageFiles;

        public ThemePackageMatchResult(File directory, Map<AreaType, File> matchedFiles, List<File> unmatchedImages, int totalImageFiles) {
            this.directory = directory;
            this.matchedFiles = Collections.unmodifiableMap(new EnumMap<>(matchedFiles));
            this.unmatchedImages = Collections.unmodifiableList(new ArrayList<>(unmatchedImages));
            this.totalImageFiles = totalImageFiles;

            List<AreaType> missing = new ArrayList<>();
            for (AreaType area : ALL_SEVEN_AREAS) {
                if (!this.matchedFiles.containsKey(area)) {
                    missing.add(area);
                }
            }
            this.missingAreas = Collections.unmodifiableList(missing);
        }

        public File getDirectory() {
            return directory;
        }

        public Map<AreaType, File> getMatchedFiles() {
            return matchedFiles;
        }

        public List<File> getUnmatchedImages() {
            return unmatchedImages;
        }

        public List<AreaType> getMissingAreas() {
            return missingAreas;
        }

        public int getTotalImageFiles() {
            return totalImageFiles;
        }

        public int getMatchCount() {
            return matchedFiles.size();
        }

        public boolean hasMatches() {
            return !matchedFiles.isEmpty();
        }

        public String buildSummaryMessage() {
            return isStrictValid() ? buildSuccessMessage() : buildValidationFailureMessage();
        }

        /**
         * 严格校验：必须满足有 7 张图片且 7 个区域全部精准匹配
         */
        public boolean isStrictValid() {
            return matchedFiles.size() == 7 && missingAreas.isEmpty();
        }

        public boolean isComplete() {
            return isStrictValid();
        }

        /**
         * 获取区域的人类友好展示标签。
         */
        public static String getAreaDisplayName(AreaType area) {
            if (area == null) return "";
            return switch (area) {
                case EXPLORER -> "主体-左 (会话列表)";
                case TERMINAL -> "主体-中 (终端工作区)";
                case SYSTEM_INFO -> "主体-右 (状态通知)";
                case SFTP -> "主体-下 (SFTP与命令)";
                case DIALOG -> "弹框-窗 (独立对话框)";
                case POPUP_MENU -> "弹框-菜 (右键与菜单)";
                case FLOATING_POPOVER -> "弹框-浮 (悬浮卡片)";
            };
        }

        /**
         * 获取推荐的规范文件名示例。
         */
        public static String getStandardNamingPattern(AreaType area) {
            if (area == null) return "";
            return switch (area) {
                case EXPLORER -> "主题名称-主体-左.jpg";
                case TERMINAL -> "主题名称-主体-中.jpg";
                case SYSTEM_INFO -> "主题名称-主体-右.jpg";
                case SFTP -> "主题名称-主体-下.jpg";
                case DIALOG -> "主题名称-弹框-窗.jpg";
                case POPUP_MENU -> "主题名称-弹框-菜.jpg";
                case FLOATING_POPOVER -> "主题名称-弹框-浮.jpg";
            };
        }

        /**
         * 生成校验失败时的详细诊断提示信息。
         */
        public String buildValidationFailureMessage() {
            StringBuilder sb = new StringBuilder();
            String dirName = directory != null ? directory.getName() : "主题包";
            sb.append("【主题包校验未通过】\n\n");
            sb.append("所选文件夹「").append(dirName).append("」必须完整包含 7 张符合标准命名的壁纸图片！\n");
            sb.append("（标准参考示例：赛博朋克2077-主体-左.jpg、赛博朋克2077-弹框-窗.jpg）\n\n");

            sb.append("检测结果：当前已识别 ").append(matchedFiles.size()).append("/7 张图片。\n\n");

            if (!missingAreas.isEmpty()) {
                sb.append("缺失或未识别的图片（共 ").append(missingAreas.size()).append(" 项）：\n");
                for (AreaType area : missingAreas) {
                    sb.append("  ❌ 缺失：").append(getAreaDisplayName(area))
                            .append("  ➜ 需命名为: ").append(getStandardNamingPattern(area)).append("\n");
                }
                sb.append("\n");
            }

            if (!matchedFiles.isEmpty()) {
                sb.append("已成功识别的图片（共 ").append(matchedFiles.size()).append(" 项）：\n");
                for (AreaType area : ALL_SEVEN_AREAS) {
                    File f = matchedFiles.get(area);
                    if (f != null) {
                        sb.append("  ✔ ").append(getAreaDisplayName(area)).append(" ➔ ").append(f.getName()).append("\n");
                    }
                }
            }

            if (!unmatchedImages.isEmpty()) {
                sb.append("\n文件夹内未被识别的图片文件（请检查命名规范）：\n");
                for (File f : unmatchedImages) {
                    sb.append("  ⚪ ").append(f.getName()).append("\n");
                }
            }

            return sb.toString();
        }

        /**
         * 生成成功应用时的摘要信息。
         */
        public String buildSuccessMessage() {
            StringBuilder sb = new StringBuilder();
            String dirName = directory != null ? directory.getName() : "主题包";
            sb.append("已成功解析主题包「").append(dirName).append("」并一键应用至全部 7 个区域（7/7）：\n\n");

            for (AreaType area : ALL_SEVEN_AREAS) {
                File f = matchedFiles.get(area);
                if (f != null) {
                    sb.append("  ✔ ").append(getAreaDisplayName(area)).append(" ➔ ").append(f.getName()).append("\n");
                }
            }

            return sb.toString();
        }
    }
}
