package com.jgl.bovinishell.ssh;

/**
 * SFTP 批量删除进度监听器接口 (BatchDeleteListener)
 */
@FunctionalInterface
public interface BatchDeleteListener {

    /**
     * 删除进度回调
     *
     * @param current     当前已处理条目序号 (从 1 开始)
     * @param total       待处理总数
     * @param currentItem 当前正在处理的路径/条目
     */
    void onProgress(int current, int total, String currentItem);

    /**
     * 检查当前任务是否已被用户请求取消
     *
     * @return true 表示已取消，执行器将提前退出批处理
     */
    default boolean isCancelled() {
        return false;
    }
}
