package com.jgl.fxshell.config.yaml;

/**
 * 对应 application.yml 根节点的配置实体类。
 */
public class ApplicationYml {
    private FxShellYml fxshell = new FxShellYml();

    public FxShellYml getFxshell() {
        return fxshell;
    }

    public void setFxshell(FxShellYml fxshell) {
        this.fxshell = fxshell;
    }
}
