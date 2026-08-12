package com.jgl.bovinishell.ssh;

import com.jgl.bovinishell.ui.icon.SvgIconData;
import com.jgl.bovinishell.utils.SvgUtils;
import javafx.scene.Node;

import java.text.SimpleDateFormat;
import java.util.Date;

/**
 * 提取自 SftpBrowserWidget，专门负责 SFTP 文件列表项的格式化渲染逻辑（大小、日期、权限、图标）。
 * 遵循单一职责原则。
 */
public class SftpFileFormatter {

    private static final SimpleDateFormat SDF = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
    
    // 全局静态常量 SVG 资源（可懒加载或由 SftpBrowserWidget 传入，这里统一解析以避免重复）
    private static final SvgIconData FOLDER_ICON = SvgUtils.parseSvg("/icon/folder.svg");
    private static final SvgIconData FILE_ICON = SvgUtils.parseSvg("/icon/file.svg");
    private static final SvgIconData JAR_ICON = SvgUtils.parseSvg("/icon/jar.svg");
    private static final SvgIconData YAML_ICON = SvgUtils.parseSvg("/icon/yaml.svg");

    /**
     * 根据文件扩展名或类型选择对应的图标与回退颜色，返回渲染后的 JavaFX Node。
     * @param item 文件对象
     * @return 渲染完毕的图标节点
     */
    public static Node getIconForFile(SftpFileItem item) {
        boolean isDir = item.isDirectory();
        SvgIconData iconData;
        String defaultColor;
        
        if (isDir) {
            iconData = FOLDER_ICON;
            defaultColor = "#EAC54F"; // 经典文件夹黄色
        } else if (item.getFilename().toLowerCase().endsWith(".jar")) {
            iconData = JAR_ICON;
            defaultColor = "#909090"; 
        } else if (item.getFilename().toLowerCase().endsWith(".yaml") || item.getFilename().toLowerCase().endsWith(".yml")) {
            iconData = YAML_ICON;
            defaultColor = "#FF0000"; // yaml专属粉红底色
        } else {
            iconData = FILE_ICON;
            defaultColor = "#909090"; // 普通文件灰色
        }
        
        return SvgUtils.createSvgIconNode(iconData, defaultColor);
    }

    /**
     * 格式化文件大小为易读格式 (B, KB, MB, GB 等)。
     * @param size 文件的字节大小
     * @return 格式化后的文件大小字符串
     */
    public static String formatSize(long size) {
        if (size <= 0) return "0 B";
        final String[] units = new String[] { "B", "KB", "MB", "GB", "TB", "PB", "EB" };
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        // 防止数组越界
        if (digitGroups >= units.length) digitGroups = units.length - 1;
        return String.format("%.1f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    /**
     * 格式化时间戳。
     * @param timeMillis 修改时间的时间戳（毫秒）
     * @return 格式化后的时间字符串
     */
    public static String formatModifiedTime(long timeMillis) {
        return SDF.format(new Date(timeMillis));
    }

    /**
     * 解析 UNIX 权限数字位，输出类似于 "drwxr-xr-x" 的格式。
     * @param perms 权限数字（如 0755）
     * @param isDir 是否为目录
     * @return 格式化后的 UNIX 权限字符串
     */
    public static String formatPermissions(int perms, boolean isDir) {
        StringBuilder sb = new StringBuilder();
        sb.append(isDir ? 'd' : '-');
        
        // Owner
        sb.append((perms & 0400) != 0 ? 'r' : '-');
        sb.append((perms & 0200) != 0 ? 'w' : '-');
        sb.append((perms & 0100) != 0 ? 'x' : '-');
        
        // Group
        sb.append((perms & 0040) != 0 ? 'r' : '-');
        sb.append((perms & 0020) != 0 ? 'w' : '-');
        sb.append((perms & 0010) != 0 ? 'x' : '-');
        
        // Others
        sb.append((perms & 0004) != 0 ? 'r' : '-');
        sb.append((perms & 0002) != 0 ? 'w' : '-');
        sb.append((perms & 0001) != 0 ? 'x' : '-');
        
        return sb.toString();
    }
}
