package com.jgl.bovinishell.ai;

import java.util.Objects;

/**
 * 终端异常错误特征实时匹配结果数据模型。
 * <p>
 * 封装被拦截错误所属类别、摘要标题、命中日志上下文片段、离线专业根因分析以及推荐的快捷修复命令行。
 */
public class TerminalErrorMatch {
    private final String category;
    private final String title;
    private final String matchedSnippet;
    private final String rootCauseZh;
    private final String rootCauseEn;
    private final String suggestedCommand;
    private final long detectedTimestamp;

    /**
     * 构建终端错误命中实例。
     *
     * @param category         错误分类标识
     * @param title            错误摘要标题
     * @param matchedSnippet   命中错误日志上下文文本
     * @param rootCauseZh      中文深度归因剖析
     * @param rootCauseEn      英文深度归因剖析
     * @param suggestedCommand 推荐快捷修复命令
     */
    public TerminalErrorMatch(String category, String title, String matchedSnippet,
                              String rootCauseZh, String rootCauseEn, String suggestedCommand) {
        this.category = Objects.requireNonNull(category, "category 不能为空");
        this.title = Objects.requireNonNull(title, "title 不能为空");
        this.matchedSnippet = matchedSnippet != null ? matchedSnippet.trim() : "";
        this.rootCauseZh = rootCauseZh != null ? rootCauseZh : "";
        this.rootCauseEn = rootCauseEn != null ? rootCauseEn : "";
        this.suggestedCommand = suggestedCommand != null ? suggestedCommand.trim() : "";
        this.detectedTimestamp = System.currentTimeMillis();
    }

    /**
     * 获取错误分类标识。
     *
     * @return 错误类别
     */
    public String getCategory() {
        return category;
    }

    /**
     * 获取错误中文标题。
     *
     * @return 标题
     */
    public String getTitle() {
        return title;
    }

    /**
     * 获取命中的日志行或上下文文本。
     *
     * @return 日志行内容
     */
    public String getMatchedSnippet() {
        return matchedSnippet;
    }

    /**
     * 获取中文根因解释。
     *
     * @return 中文根因分析
     */
    public String getRootCauseZh() {
        return rootCauseZh;
    }

    /**
     * 获取英文根因解释。
     *
     * @return 英文根因分析
     */
    public String getRootCauseEn() {
        return rootCauseEn;
    }

    /**
     * 获取推荐执行的修复命令行。
     *
     * @return 修复命令
     */
    public String getSuggestedCommand() {
        return suggestedCommand;
    }

    /**
     * 获取发生拦截检测的时间戳（毫秒）。
     *
     * @return 命中时间戳
     */
    public long getDetectedTimestamp() {
        return detectedTimestamp;
    }

    @Override
    public String toString() {
        return "TerminalErrorMatch{" +
                "category='" + category + '\'' +
                ", title='" + title + '\'' +
                ", snippet='" + matchedSnippet + '\'' +
                ", suggestedCommand='" + suggestedCommand + '\'' +
                '}';
    }
}
