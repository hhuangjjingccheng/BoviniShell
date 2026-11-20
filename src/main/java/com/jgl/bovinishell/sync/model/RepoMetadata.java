package com.jgl.bovinishell.sync.model;

/**
 * Git 远程仓库元信息模型（包含所属者、仓库名称、默认分支等）。
 */
public record RepoMetadata(
        String owner,
        String repo,
        String defaultBranch,
        String htmlUrl,
        boolean isPrivate,
        String description
) {
    public RepoMetadata(String owner, String repo, String defaultBranch) {
        this(owner, repo, defaultBranch, "", false, "");
    }
}
