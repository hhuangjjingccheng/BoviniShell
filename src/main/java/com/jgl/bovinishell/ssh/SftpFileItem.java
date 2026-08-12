package com.jgl.bovinishell.ssh;

import org.apache.sshd.sftp.client.SftpClient;

/**
 * SFTP 文件系统条目的数据模型 (DTO)。
 * 用于解耦底层 SftpClient 的原生数据结构，防止 UI 层和网络传输层强耦合。
 */
public class SftpFileItem {
    private String filename;
    private String longFilename;
    private boolean directory;
    private long size;
    private Long modifyTimeMillis;
    private int permissions;
    private String owner;
    private String group;
    private SftpClient.Attributes rawAttributes;

    public SftpFileItem() {
    }

    /**
     * 将底层的 SftpClient.DirEntry 对象转换为当前类的实例。
     * @param entry 底层的目录实体对象
     * @return 转换后的 SftpFileItem 对象
     */
    public static SftpFileItem from(SftpClient.DirEntry entry) {
        SftpFileItem item = new SftpFileItem();
        item.setFilename(entry.getFilename());
        item.setLongFilename(entry.getLongFilename());
        SftpClient.Attributes attrs = entry.getAttributes();
        item.setRawAttributes(attrs);
        if (attrs != null) {
            item.setDirectory(attrs.isDirectory());
            item.setSize(attrs.getSize());
            if (attrs.getModifyTime() != null) {
                item.setModifyTimeMillis(attrs.getModifyTime().toMillis());
            }
            item.setPermissions(attrs.getPermissions());
            item.setOwner(attrs.getOwner());
            item.setGroup(attrs.getGroup());
            
            // 针对 SFTP v3 协议的回退逻辑：从长文件名中解析拥有者和所属组
            if ((item.getOwner() == null || item.getOwner().isEmpty()) && item.getLongFilename() != null) {
                String[] parts = item.getLongFilename().split("\\s+");
                if (parts.length > 4) {
                    item.setOwner(parts[2]);
                    item.setGroup(parts[3]);
                }
            }
        }
        return item;
    }

    /**
     * 获取文件名。
     * @return 文件名
     */
    public String getFilename() { return filename; }

    /**
     * 设置文件名。
     * @param filename 文件名
     */
    public void setFilename(String filename) { this.filename = filename; }

    /**
     * 获取带有详细信息的长文件名。
     * @return 长文件名
     */
    public String getLongFilename() { return longFilename; }

    /**
     * 设置长文件名。
     * @param longFilename 长文件名
     */
    public void setLongFilename(String longFilename) { this.longFilename = longFilename; }

    /**
     * 判断是否为目录。
     * @return 如果是目录返回 true，否则返回 false
     */
    public boolean isDirectory() { return directory; }

    /**
     * 设置是否为目录。
     * @param directory 是否为目录
     */
    public void setDirectory(boolean directory) { this.directory = directory; }

    /**
     * 获取文件大小。
     * @return 文件大小（字节）
     */
    public long getSize() { return size; }

    /**
     * 设置文件大小。
     * @param size 文件大小
     */
    public void setSize(long size) { this.size = size; }

    /**
     * 获取文件的最后修改时间（毫秒）。
     * @return 最后修改时间
     */
    public Long getModifyTimeMillis() { return modifyTimeMillis; }

    /**
     * 设置文件的最后修改时间（毫秒）。
     * @param modifyTimeMillis 最后修改时间
     */
    public void setModifyTimeMillis(Long modifyTimeMillis) { this.modifyTimeMillis = modifyTimeMillis; }

    /**
     * 获取文件权限位。
     * @return 文件权限位数字
     */
    public int getPermissions() { return permissions; }

    /**
     * 设置文件权限位。
     * @param permissions 文件权限位数字
     */
    public void setPermissions(int permissions) { this.permissions = permissions; }

    /**
     * 获取文件的拥有者。
     * @return 拥有者名称
     */
    public String getOwner() { return owner; }

    /**
     * 设置文件的拥有者。
     * @param owner 拥有者名称
     */
    public void setOwner(String owner) { this.owner = owner; }

    /**
     * 获取文件的所属组。
     * @return 所属组名称
     */
    public String getGroup() { return group; }

    /**
     * 设置文件的所属组。
     * @param group 所属组名称
     */
    public void setGroup(String group) { this.group = group; }
    
    /**
     * 获取底层的原始属性对象。
     * @return 原始属性对象
     */
    public SftpClient.Attributes getRawAttributes() { return rawAttributes; }

    /**
     * 设置底层的原始属性对象。
     * @param rawAttributes 原始属性对象
     */
    public void setRawAttributes(SftpClient.Attributes rawAttributes) { this.rawAttributes = rawAttributes; }
}
