package com.jgl.bovinishell.ssh;

import org.apache.sshd.sftp.client.SftpClient;

import java.io.Serializable;

/**
 * SFTP 文件系统条目的数据模型 (DTO)。
 * <p>
 * 用于解耦底层 SftpClient 的原生数据结构，防止 UI 层和网络传输层强耦合。
 */

public class SftpFileItem implements Serializable {
    private static final long serialVersionUID = 1L;

    private String filename;
    private String longFilename;
    private boolean directory;
    private long size;
    private Long modifyTimeMillis;
    private int permissions;
    private String owner;
    private String group;
    private transient SftpClient.Attributes rawAttributes;

    public SftpFileItem() {
    }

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
            // SFTP v3 fallback for owner/group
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

    public String getFilename() {
        return filename;
    }

    public void setFilename(String filename) {
        this.filename = filename;
    }

    public String getLongFilename() {
        return longFilename;
    }

    public void setLongFilename(String longFilename) {
        this.longFilename = longFilename;
    }

    public boolean isDirectory() {
        return directory;
    }

    public void setDirectory(boolean directory) {
        this.directory = directory;
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }

    public Long getModifyTimeMillis() {
        return modifyTimeMillis;
    }

    public void setModifyTimeMillis(Long modifyTimeMillis) {
        this.modifyTimeMillis = modifyTimeMillis;
    }

    public int getPermissions() {
        return permissions;
    }

    public void setPermissions(int permissions) {
        this.permissions = permissions;
    }

    public String getOwner() {
        return owner;
    }

    public void setOwner(String owner) {
        this.owner = owner;
    }

    public String getGroup() {
        return group;
    }

    public void setGroup(String group) {
        this.group = group;
    }

    public SftpClient.Attributes getRawAttributes() {
        return rawAttributes;
    }

    public void setRawAttributes(SftpClient.Attributes rawAttributes) {
        this.rawAttributes = rawAttributes;
    }
}
