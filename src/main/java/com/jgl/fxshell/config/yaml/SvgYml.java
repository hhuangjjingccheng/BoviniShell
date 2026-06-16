package com.jgl.fxshell.config.yaml;

/**
 * 对应 application.yml 中 svg 节点的配置实体类。
 */
public class SvgYml {
    private String color = "#7a7a7a";
    private int size = 22;

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public int getSize() {
        return size;
    }

    public void setSize(int size) {
        this.size = size;
    }
}
