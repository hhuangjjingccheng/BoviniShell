package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;

import java.awt.Window;
import java.util.List;

/**
 * Git Log MVP 架构中的视图层接口契约，
 * 定义 Presenter 异步拉取并计算完 Git 数据后更新界面的全部回调方法。
 */
public interface GitLogView {
    /**
     * 获取宿主顶层窗口实例（用于弹出对话框、Diff 窗口与 Toast 提示）
     */
    Window getOwnerWindow();

    /**
     * 获取提交日志搜索框输入的过滤文本
     */
    String getSearchKeyword();

    /**
     * 获取分支搜索框输入的过滤文本
     */
    String getBranchSearchKeyword();

    /**
     * 获取当前选中的分支过滤器（如 "All" 或具体分支名）
     */
    String getSelectedBranchFilter();

    /**
     * 获取当前选中的提交作者过滤器（如 "All" 或具体作者名）
     */
    String getSelectedUserFilter();

    /**
     * 获取当前选中的时间范围过滤器（如 "All"、"Today"、"7 Days"、"30 Days"）
     */
    String getSelectedDateFilter();

    /**
     * 重建并刷新左侧分支树视图
     */
    void updateBranchTree(GitBranchInfo info, String filterText);

    /**
     * 更新中栏提交历史表格数据
     */
    void updateCommitTable(List<GitCommitRecord> commits);

    /**
     * 更新顶部过滤器下拉选项（分支列表与作者列表）
     */
    void updateFilterDropdownOptions(GitBranchInfo branchInfo, List<GitCommitRecord> commits);

    /**
     * 更新右栏选中提交的详情说明与变更文件列表
     */
    void updateCommitDetails(GitCommitRecord commit, List<GitFileChange> files);

    /**
     * 选中首行提交记录（若列表非空）
     */
    void selectFirstCommitRowIfAvailable();

    /**
     * 弹出轻量普通消息提示
     */
    void showToast(String message);

    /**
     * 弹出操作成功提示
     */
    void showSuccess(String message);

    /**
     * 弹出错误警告提示
     */
    void showError(String message);

    /**
     * 刷新底部 Console 视图中的 Git 命令行执行历史
     */
    void refreshConsoleText();

    /**
     * 通知主窗口重新加载最新会话或配置数据
     */
    void notifyMainWindowDataRefresh();
}
