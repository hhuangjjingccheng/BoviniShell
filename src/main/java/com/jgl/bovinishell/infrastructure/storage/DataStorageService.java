package com.jgl.bovinishell.infrastructure.storage;

import com.google.gson.reflect.TypeToken;

import java.util.function.Supplier;

/**
 * 通用底层数据持久化存储服务接口。
 * <p>
 * 隔离具体的文件系统 IO、序列化协议及异常处理，为领域仓储层提供统一的数据存储抽象。
 */
public interface DataStorageService {

    /**
     * 加载泛型集合或复杂对象（如 List&lt;T&gt;）。
     *
     * @param fileName     文件名 (如 "sessions.json")
     * @param templatePath Classpath 中的模版资源路径 (若文件不存在时拷贝初始化，可为 null)
     * @param typeToken    Gson TypeToken
     * @param defaultVal   默认值提供函数
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    <T> T loadData(String fileName, String templatePath, TypeToken<T> typeToken, Supplier<T> defaultVal);

    /**
     * 加载单体普通对象实体。
     *
     * @param fileName     文件名 (如 "app_config.json")
     * @param templatePath Classpath 中的模版资源路径
     * @param clazz        实体类 Class
     * @param defaultVal   默认值提供函数
     * @param <T>          返回类型
     * @return 解析后的对象
     */
    <T> T loadData(String fileName, String templatePath, Class<T> clazz, Supplier<T> defaultVal);

    /**
     * 将数据持久化保存到目标存储中。
     *
     * @param fileName 文件名
     * @param data     数据对象
     */
    void saveData(String fileName, Object data);
}
