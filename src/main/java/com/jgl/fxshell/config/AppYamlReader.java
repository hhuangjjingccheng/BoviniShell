package com.jgl.fxshell.config;

import com.jgl.fxshell.config.yaml.ApplicationYml;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.Constructor;
import org.yaml.snakeyaml.LoaderOptions;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;

/**
 * 应用程序全局 application.yml 配置读取类
 * 采用 SnakeYAML 将 yml 文件直接映射为强类型的 Java 对象。
 */
public class AppYamlReader {

    private static final Logger log = LoggerFactory.getLogger(AppYamlReader.class);
    private static ApplicationYml config;

    static {
        try (InputStream is = AppYamlReader.class.getClassLoader().getResourceAsStream("application.yml")) {
            if (is != null) {
                LoaderOptions options = new LoaderOptions();
                Yaml yaml = new Yaml(new Constructor(ApplicationYml.class, options));
                config = yaml.load(is);
            } else {
                log.warn("Warning: application.yml not found in resources. Using default configuration.");
                config = new ApplicationYml(); // 降级为全部默认值
            }
        } catch (Exception e) {
            log.warn("Failed to load application.yml", e);
            config = new ApplicationYml();
        }
    }

    /**
     * 获取完整的应用配置对象（包含所有的强类型属性）
     * @return 映射好的配置实例
     */
    public static ApplicationYml getConfig() {
        return config;
    }

    /**
     * 获取全局配置中定义的 SVG 颜色
     * @return 颜色十六进制字符串，如果未配置则返回默认值 #7a7a7a
     */
    public static String getSvgColor() {
        if (config != null && config.getFxshell() != null && config.getFxshell().getSvg() != null) {
            return config.getFxshell().getSvg().getColor();
        }
        return "#7a7a7a";
    }

    /**
     * 获取全局配置中定义的 SVG 尺寸
     * @return 尺寸数值，如果未配置则返回默认值 22
     */
    public static int getSvgSize() {
        if (config != null && config.getFxshell() != null && config.getFxshell().getSvg() != null) {
            return config.getFxshell().getSvg().getSize();
        }
        return 22;
    }
}
