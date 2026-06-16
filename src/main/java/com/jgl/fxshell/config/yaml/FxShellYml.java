package com.jgl.fxshell.config.yaml;

/**
 * 对应 application.yml 中 fxshell 节点的配置实体类。
 */
public class FxShellYml {
    private SvgYml svg = new SvgYml();

    public SvgYml getSvg() {
        return svg;
    }

    public void setSvg(SvgYml svg) {
        this.svg = svg;
    }
}
