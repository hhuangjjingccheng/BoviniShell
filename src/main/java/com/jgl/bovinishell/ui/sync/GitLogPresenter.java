package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.core.event.LocalDataSavedEvent;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitChangeStatus;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitExecResult;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.sync.git.GitTaskContext;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog;
import com.jgl.bovinishell.ui.dialog.GitDiffDialog.DiffFileItem;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Git Log MVP 架构中的业务呈现者（Presenter），
 * 负责统筹异步 Git CLI 进程调用、分支合并重置、提交对比、多条件过滤及与视图层的交互契约。
 */
public class GitLogPresenter {
    private static final Logger log = LoggerFactory.getLogger(GitLogPresenter.class);

    private final GitLogView view;
    private GitBranchInfo currentBranchInfo = new GitBranchInfo("main", List.of("main"), List.of(), List.of());
    private volatile CompletableFuture<Void> lastAsyncTask = CompletableFuture.completedFuture(null);

    public GitLogPresenter(GitLogView view) {
        this.view = view;
    }

    /**
     * 等待最近一次派发的异步 Git 刷新或控制台指令任务完成（用于确定性测试同步与防临时目录锁占用）。
     */
    void awaitPendingTasks(long timeout, TimeUnit unit) {
        CompletableFuture<Void> task = this.lastAsyncTask;
        if (task != null) {
            try {
                task.get(timeout, unit);
            } catch (Exception e) {
                log.debug("等待 GitLogPresenter 异步任务完成异常: {}", e.getMessage());
            }
        }
    }

    private CompletableFuture<Void> trackTask(CompletableFuture<Void> future) {
        this.lastAsyncTask = future;
        return AppExecutors.trackAsyncIoWrite(future);
    }

    public GitBranchInfo getCurrentBranchInfo() {
        return currentBranchInfo;
    }

    public void setCurrentBranchInfo(GitBranchInfo info) {
        this.currentBranchInfo = info;
    }

    /**
     * 全量异步刷新本地分支树、提交历史表格、过滤器与底层控制台。
     * <p>
     * 仅读取本地 Git 仓库快照与引用，不主动发起远端 {@code git fetch}（{@code Updating branches...}）；
     * 远端分支拉取交由用户显式触发 Fetch / Update / Pull 操作时执行。
     */
    public void refreshAllAsync() {
        trackTask(CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            File repoDir = resolveRepoDir(cfg);
            String gitPath = gitService != null ? gitService.detectGitExecutable(cfg.getGitExecutablePath()) : "";

            // 守卫：未配置或未启用云端同步时，绝不初始化 Git 仓库与抓取历史，并安全清理误触创建的空仓库
            if (cfg == null || !cfg.isConfigured()) {
                log.debug("云端同步未启用或未配置，跳过 Git 仓库初始化与历史刷新");
                if (gitService != null) {
                    gitService.cleanupUnconfiguredEmptyRepo(gitPath, repoDir, cfg);
                }
                SwingUtilities.invokeLater(() -> {
                    this.currentBranchInfo = new GitBranchInfo("", List.of(), List.of(), List.of());
                    view.updateBranchTree(this.currentBranchInfo, "");
                    view.updateFilterDropdownOptions(this.currentBranchInfo, List.of());
                    view.updateCommitTable(List.of());
                });
                return;
            }

            if (gitPath.isBlank()) {
                log.debug("Git 可执行文件路径未配置或未找到，跳过全量刷新");
                return;
            }
            String effectiveRemote = cfg.getEffectiveGitRemoteUrl();
            String targetBranch = cfg.getRepoBranch().isBlank() ? AppConstants.DEFAULT_CLOUD_SYNC_BRANCH : cfg.getRepoBranch();
            gitService.ensureRepository(gitPath, repoDir, effectiveRemote, targetBranch);

            GitBranchInfo branchInfo = gitService.getBranchesAndTags(gitPath, repoDir);
            List<GitCommitRecord> commits = queryFilteredCommits(gitService, gitPath, repoDir);

            SwingUtilities.invokeLater(() -> {
                this.currentBranchInfo = branchInfo;
                view.updateBranchTree(branchInfo, view.getBranchSearchKeyword());
                view.updateFilterDropdownOptions(branchInfo, commits);
                view.updateCommitTable(commits);
                view.refreshConsoleText();
                view.selectFirstCommitRowIfAvailable();
            });
        }, AppExecutors.virtualExecutor()));
    }

    public void fetchRemoteBranchesAsync(String gitPath, File repoDir, GitEnvironmentService gitService) {
        GitTaskContext taskContext = new GitTaskContext();
        EventBusManager.post(GitTaskProgressEvent.start("Updating branches...", taskContext::cancel));
        CompletableFuture.runAsync(() -> {
            try {
                GitExecResult fetchRes = gitService.fetch(gitPath, repoDir, taskContext::registerProcess);
                if (taskContext.isCancelled()) {
                    return;
                }
                if (fetchRes.isSuccess()) {
                    GitBranchInfo updated = gitService.getBranchesAndTags(gitPath, repoDir);
                    boolean headHasCommits = !gitService.getLastCommitSha(gitPath, repoDir, null).isBlank();
                    if (!headHasCommits && !updated.remoteBranches().isEmpty()) {
                        CloudSyncConfig cfg = loadSyncConfig();
                        String targetBranch = cfg.getRepoBranch().isBlank() ? "main" : cfg.getRepoBranch().trim();
                        String remoteRef = "origin/" + targetBranch;
                        if (!updated.remoteBranches().contains(remoteRef) && !updated.remoteBranches().isEmpty()) {
                            remoteRef = updated.remoteBranches().get(0);
                        }
                        gitService.alignUnbornBranchToRemote(gitPath, repoDir, targetBranch, remoteRef);
                        syncWorkingTreeToLocalRepoSafely(repoDir);
                        updated = gitService.getBranchesAndTags(gitPath, repoDir);
                    }

                    if (!updated.remoteBranches().isEmpty()) {
                        List<GitCommitRecord> updatedCommits = queryFilteredCommits(gitService, gitPath, repoDir);
                        GitBranchInfo finalInfo = updated;
                        SwingUtilities.invokeLater(() -> {
                            this.currentBranchInfo = finalInfo;
                            view.updateBranchTree(finalInfo, view.getBranchSearchKeyword());
                            view.updateFilterDropdownOptions(finalInfo, updatedCommits);
                            view.updateCommitTable(updatedCommits);
                            view.selectFirstCommitRowIfAvailable();
                        });
                    }
                }
            } finally {
                EventBusManager.post(GitTaskProgressEvent.finish());
            }
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 根据当前选择的过滤器异步重新拉取提交历史
     */
    public void reloadCommitsAsync() {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) return;
            File repoDir = resolveRepoDir(cfg);
            List<GitCommitRecord> commits = queryFilteredCommits(gitService, gitPath, repoDir);
            SwingUtilities.invokeLater(() -> {
                view.updateCommitTable(commits);
                if (!commits.isEmpty()) {
                    view.selectFirstCommitRowIfAvailable();
                } else {
                    view.updateCommitDetails(null, List.of());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public List<GitCommitRecord> queryFilteredCommits(GitEnvironmentService gitService, String gitPath, File repoDir) {
        String since = switch (view.getSelectedDateFilter()) {
            case "Today" -> "midnight";
            case "7 Days" -> "7 days ago";
            case "30 Days" -> "30 days ago";
            default -> "";
        };
        String search = view.getSearchKeyword() != null ? view.getSearchKeyword().trim() : "";
        List<GitCommitRecord> raw = gitService.getCommitLog(
                gitPath, repoDir, view.getSelectedBranchFilter(), "", view.getSelectedUserFilter(), since, 250);
        if (search.isEmpty()) {
            return raw;
        }
        String lower = search.toLowerCase();
        List<GitCommitRecord> filtered = new ArrayList<>();
        for (GitCommitRecord c : raw) {
            if (c.subject().toLowerCase().contains(lower)
                    || c.hash().toLowerCase().startsWith(lower)
                    || c.shortHash().toLowerCase().startsWith(lower)
                    || c.authorName().toLowerCase().contains(lower)) {
                filtered.add(c);
            }
        }
        return filtered;
    }

    /**
     * 异步加载指定 Commit 的详情与变更文件清单
     */
    public void loadSelectedCommitDetails(GitCommitRecord commit) {
        if (commit == null) {
            view.updateCommitDetails(null, List.of());
            return;
        }

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) return;
            File repoDir = resolveRepoDir(cfg);
            List<GitFileChange> files = gitService.getCommitChangedFiles(gitPath, repoDir, commit.hash());
            SwingUtilities.invokeLater(() -> view.updateCommitDetails(commit, files));
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 打开双栏 Diff 对比器展示选中提交的指定变更文件
     */
    public void openDiffForSelectedCommitFile(GitCommitRecord commit, List<GitFileChange> fileChanges, int selectedFileIdx) {
        if (commit == null || fileChanges == null || fileChanges.isEmpty()) {
            return;
        }
        int validFileIdx = Math.max(0, selectedFileIdx);
        Window owner = view.getOwnerWindow();

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            String parentRev = commit.parentHashes().isEmpty() ? "" : commit.parentHashes().get(0);

            List<DiffFileItem> diffItems = new ArrayList<>(fileChanges.size());
            for (GitFileChange fc : fileChanges) {
                String before = parentRev.isEmpty()
                        ? ""
                        : gitService.getFileContentAtRevision(gitPath, repoDir, parentRev, fc.path());
                String after = fc.status() == GitChangeStatus.DELETED
                        ? ""
                        : gitService.getFileContentAtRevision(gitPath, repoDir, commit.hash(), fc.path());
                String leftTitle = parentRev.isEmpty() ? "Empty (Initial Commit)" : ("Parent " + parentRev.substring(0, Math.min(7, parentRev.length())));
                String rightTitle = "Commit " + commit.shortHash() + " (" + commit.subject() + ")";
                diffItems.add(new DiffFileItem(fc.path(), leftTitle, before, rightTitle, after));
            }

            SwingUtilities.invokeLater(() -> {
                if (owner != null && owner.isShowing()) {
                    GitDiffDialog.showDiff(owner, diffItems, validFileIdx);
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 执行远程同步操作（Fetch / Pull / Push）
     */
    public void runGitRemoteAction(String actionName, boolean isFetch, boolean isPull, boolean isPush) {
        Window owner = view.getOwnerWindow();
        String taskTitle = isPull ? "Updating branches..." : (isFetch ? "Fetching remote..." : "Pushing commits...");
        GitTaskContext taskContext = new GitTaskContext();
        EventBusManager.post(GitTaskProgressEvent.start(taskTitle, taskContext::cancel));

        CompletableFuture.runAsync(() -> {
            try {
                GitEnvironmentService gitService = getGitService();
                CloudSyncConfig cfg = loadSyncConfig();
                if (cfg == null || !cfg.isConfigured()) {
                    SwingUtilities.invokeLater(() -> view.showError("Cloud sync is not configured"));
                    return;
                }
                String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
                if (gitPath.isBlank()) {
                    SwingUtilities.invokeLater(() -> view.showError("Git executable not found"));
                    return;
                }
                File repoDir = resolveRepoDir(cfg);
                String effectiveRemote = cfg.getEffectiveGitRemoteUrl();
                gitService.ensureRepository(gitPath, repoDir, effectiveRemote, cfg.getRepoBranch());
                String branch = currentBranchInfo.currentBranch();
                GitExecResult res;
                if (isFetch) {
                    res = gitService.fetch(gitPath, repoDir, taskContext::registerProcess);
                } else if (isPull) {
                    res = gitService.pullRebase(gitPath, repoDir, branch, taskContext::registerProcess);
                    gitService.resolveVaultFileConflictIfNeeded(gitPath, repoDir);
                    if (res.isSuccess()) {
                        gitService.execGit(gitPath, repoDir, List.of("checkout", "HEAD", "--", "."), 5);
                        SyncSnapshotAssembler assembler = getAssemblerSafely();
                        if (assembler != null) {
                            assembler.applyWorkingTreeFilesToRepositories(repoDir, List.of(
                                    "sessions.json", "command_management.json", "key_management.json",
                                    "project_management.json", "history.json", "playbooks.json"
                            ));
                        }
                    } else if (gitService.isRebaseInProgress(repoDir)) {
                        gitService.abortRebase(gitPath, repoDir);
                    }
                } else {
                    res = gitService.push(gitPath, repoDir, branch, taskContext::registerProcess);
                }

                SwingUtilities.invokeLater(() -> {
                    if (taskContext.isCancelled()) {
                        if (gitService.isRebaseInProgress(repoDir)) {
                            gitService.abortRebase(gitPath, repoDir);
                        }
                        view.showToast("Git " + actionName + " cancelled");
                        refreshAllAsync();
                    } else if (res.isSuccess()) {
                        if (isPull) {
                            view.notifyMainWindowDataRefresh();
                        }
                        String okMsg = "Git " + actionName + " succeeded";
                        view.showSuccess(okMsg);
                        String notifyTitle = isPull ? "Git 拉取成功" : (isFetch ? "Git 抓取成功" : "Git 推送成功");
                        CloudSyncNotificationHelper.postSuccess(notifyTitle,
                                branch != null && !branch.isBlank() ? "分支 " + branch + " · " + okMsg : okMsg);
                        refreshAllAsync();
                    } else {
                        String errMsg = "Git " + actionName + " failed: " + res.getMergedOutput();
                        view.showError(errMsg);
                        String notifyTitle = isPull ? "Git 拉取失败" : (isFetch ? "Git 抓取失败" : "Git 推送失败");
                        CloudSyncNotificationHelper.postError(notifyTitle, res.getMergedOutput());
                    }
                });
            } finally {
                EventBusManager.post(GitTaskProgressEvent.finish());
            }
        }, AppExecutors.virtualExecutor());
    }

    public void promptNewBranch() {
        Window owner = view.getOwnerWindow();
        String name = JOptionPane.showInputDialog(owner, "New branch name:", "Create New Branch", JOptionPane.PLAIN_MESSAGE);
        if (name != null && !name.isBlank()) {
            checkoutBranchAsync(name.trim(), true);
        }
    }

    public void checkoutBranchAsync(String branchName, boolean createNew) {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.checkoutBranch(gitPath, repoDir, branchName, createNew);
            if (res.isSuccess()) {
                syncWorkingTreeToLocalRepoSafely(repoDir);
            }
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    view.showSuccess("Switched to branch " + branchName);
                    refreshAllAsync();
                } else {
                    view.showError(res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void syncWorkingTreeToLocalRepoSafely(File repoDir) {
        GitEnvironmentService gitService = getGitService();
        CloudSyncConfig cfg = loadSyncConfig();
        String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
        if (!gitPath.isBlank() && !gitService.getLastCommitSha(gitPath, repoDir, null).isBlank()) {
            gitService.execGit(gitPath, repoDir, List.of("checkout", "HEAD", "--", "."), 5);
        }
        SyncSnapshotAssembler assembler = getAssemblerSafely();
        if (assembler != null) {
            assembler.applyWorkingTreeFilesToRepositories(repoDir, List.of(
                    "sessions.json", "command_management.json", "key_management.json",
                    "project_management.json", "history.json", "playbooks.json"
            ));
        }
        if (SwingUtilities.isEventDispatchThread()) {
            view.notifyMainWindowDataRefresh();
        } else {
            SwingUtilities.invokeLater(view::notifyMainWindowDataRefresh);
        }
        EventBusManager.post(new LocalDataSavedEvent("GitSync"));
    }

    public void openDiffWithWorkingTree(String ref) {
        if (ref == null || ref.isBlank()) return;
        Window owner = view.getOwnerWindow();
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                SwingUtilities.invokeLater(() -> view.showError("Git executable not found"));
                return;
            }
            File repoDir = resolveRepoDir(cfg);
            List<String> changedFiles = gitService.getDiffFileList(gitPath, repoDir, ref, null);
            if (changedFiles.isEmpty()) {
                SwingUtilities.invokeLater(() -> view.showToast("No differences between '" + ref + "' and Working Tree"));
                return;
            }

            List<DiffFileItem> diffItems = new ArrayList<>();
            for (String file : changedFiles) {
                String before = gitService.getFileContentAtRevision(gitPath, repoDir, ref, file);
                String after = gitService.getWorkingTreeFileContent(repoDir, file);
                String leftTitle = ref + " (" + (ref.length() > 7 ? ref.substring(0, 7) : ref) + ")";
                String rightTitle = "Working Tree";
                diffItems.add(new DiffFileItem(file, leftTitle, before, rightTitle, after));
            }

            SwingUtilities.invokeLater(() -> GitDiffDialog.showDiff(owner, diffItems, 0));
        }, AppExecutors.virtualExecutor());
    }

    public void openCompareWithBranch(String targetRef, String currentBranch) {
        if (targetRef == null || currentBranch == null) return;
        Window owner = view.getOwnerWindow();
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                SwingUtilities.invokeLater(() -> view.showError("Git executable not found"));
                return;
            }
            File repoDir = resolveRepoDir(cfg);
            List<String> changedFiles = gitService.getDiffFileList(gitPath, repoDir, currentBranch, targetRef);
            if (changedFiles.isEmpty()) {
                SwingUtilities.invokeLater(() -> view.showToast("Branches '" + currentBranch + "' and '" + targetRef + "' are identical"));
                return;
            }

            List<DiffFileItem> diffItems = new ArrayList<>();
            for (String file : changedFiles) {
                String leftContent = gitService.getFileContentAtRevision(gitPath, repoDir, currentBranch, file);
                String rightContent = gitService.getFileContentAtRevision(gitPath, repoDir, targetRef, file);
                diffItems.add(new DiffFileItem(file, currentBranch, leftContent, targetRef, rightContent));
            }

            SwingUtilities.invokeLater(() -> GitDiffDialog.showDiff(owner, diffItems, 0));
        }, AppExecutors.virtualExecutor());
    }

    public void promptNewBranchFrom(String baseRef) {
        Window owner = view.getOwnerWindow();
        String title = "New Branch from '" + baseRef + "'";
        String name = JOptionPane.showInputDialog(owner, "Enter new branch name:", title, JOptionPane.PLAIN_MESSAGE);
        if (name == null || name.isBlank()) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res;
            if (!gitService.hasAnyCommits(gitPath, repoDir)) {
                res = gitService.checkoutBranch(gitPath, repoDir, name.trim(), true);
            } else {
                res = gitService.execGit(gitPath, repoDir, List.of("checkout", "-b", name.trim(), baseRef.trim()), 10);
            }
            if (res.isSuccess()) {
                syncWorkingTreeToLocalRepoSafely(repoDir);
            }
            GitExecResult finalRes = res;
            SwingUtilities.invokeLater(() -> {
                if (finalRes.isSuccess()) {
                    view.showSuccess("Created and switched to branch " + name.trim());
                    refreshAllAsync();
                } else {
                    view.showError("Failed to create branch: " + finalRes.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void checkoutAndRebaseOnto(String branchToCheckout, String ontoBranch) {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult coRes;
            if (branchToCheckout.contains("/")) {
                String localName = branchToCheckout.substring(branchToCheckout.indexOf('/') + 1);
                coRes = gitService.execGit(gitPath, repoDir, List.of("checkout", "-B", localName, branchToCheckout), 10);
            } else {
                coRes = gitService.checkoutBranch(gitPath, repoDir, branchToCheckout, false);
            }
            if (!coRes.isSuccess()) {
                SwingUtilities.invokeLater(() -> view.showError("Checkout failed: " + coRes.getMergedOutput()));
                return;
            }
            GitExecResult rbRes = gitService.rebase(gitPath, repoDir, ontoBranch);
            if (rbRes.isSuccess()) {
                syncWorkingTreeToLocalRepoSafely(repoDir);
            }
            SwingUtilities.invokeLater(() -> {
                if (rbRes.isSuccess()) {
                    view.showToast("Checked out and rebased onto " + ontoBranch);
                    refreshAllAsync();
                } else {
                    view.showError("Rebase failed:\n" + rbRes.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void checkoutRemoteBranch(String fullRemoteBranch) {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            String localName = fullRemoteBranch.contains("/")
                    ? fullRemoteBranch.substring(fullRemoteBranch.indexOf('/') + 1)
                    : fullRemoteBranch;
            boolean localExists = gitService.hasLocalBranchRef(gitPath, repoDir, localName);
            GitExecResult res;
            if (localExists) {
                res = gitService.checkoutBranch(gitPath, repoDir, localName, false);
            } else {
                res = gitService.alignUnbornBranchToRemote(gitPath, repoDir, localName, fullRemoteBranch);
                if (!res.isSuccess()) {
                    res = gitService.execGit(gitPath, repoDir, List.of("checkout", "-f", "-b", localName, fullRemoteBranch), 10);
                }
            }
            if (res.isSuccess()) {
                syncWorkingTreeToLocalRepoSafely(repoDir);
            }
            GitExecResult finalRes = res;
            SwingUtilities.invokeLater(() -> {
                if (finalRes.isSuccess()) {
                    view.showSuccess("Switched to branch " + localName);
                    refreshAllAsync();
                } else {
                    view.showError(finalRes.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    /**
     * 在 Git Console 控制台中异步执行任意用户输入的 Git CLI 命令，并实时捕获输出更新视图。
     */
    public void executeConsoleCommand(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) return;
        String trimmed = rawCommand.trim();
        if (trimmed.startsWith("git ")) {
            trimmed = trimmed.substring(4).trim();
        }
        if (trimmed.isEmpty()) return;

        List<String> args = parseCommandLineArgs(trimmed);
        if (args.isEmpty()) return;

        trackTask(CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            if (gitPath.isBlank()) {
                GitEnvironmentService.recordExplicitCommandLog(args, -1, "Git executable not found or not configured", 0);
                SwingUtilities.invokeLater(() -> {
                    view.refreshConsoleText();
                    view.showError("Git executable not found");
                });
                return;
            }
            File repoDir = resolveRepoDir(cfg);
            gitService.execConsoleGit(gitPath, repoDir, args, 30);

            SwingUtilities.invokeLater(() -> {
                view.refreshConsoleText();
                String first = args.get(0).toLowerCase();
                if (first.equals("checkout") || first.equals("switch") || first.equals("branch")
                        || first.equals("commit") || first.equals("pull") || first.equals("fetch")
                        || first.equals("merge") || first.equals("rebase") || first.equals("reset")
                        || first.equals("tag") || first.equals("restore")) {
                    refreshAllAsync();
                }
            });
        }, AppExecutors.virtualExecutor()));
    }

    /**
     * 解析命令行参数字符串，支持双引号/单引号包裹空格参数及反斜杠转义。
     */
    public static List<String> parseCommandLineArgs(String commandLine) {
        if (commandLine == null || commandLine.isBlank()) {
            return List.of();
        }
        List<String> tokens = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inDoubleQuote = false;
        boolean inSingleQuote = false;
        boolean escaped = false;

        for (int i = 0; i < commandLine.length(); i++) {
            char c = commandLine.charAt(i);
            if (escaped) {
                cur.append(c);
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
            } else if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
            } else if (Character.isWhitespace(c) && !inDoubleQuote && !inSingleQuote) {
                if (!cur.isEmpty()) {
                    tokens.add(cur.toString());
                    cur.setLength(0);
                }
            } else {
                cur.append(c);
            }
        }
        if (!cur.isEmpty()) {
            tokens.add(cur.toString());
        }
        return tokens;
    }

    public void promptMergeIntoCurrent(String targetRef) {
        Window owner = view.getOwnerWindow();
        String currentBranch = currentBranchInfo.currentBranch();
        int opt = JOptionPane.showConfirmDialog(owner,
                "Merge '" + targetRef + "' into current branch '" + currentBranch + "'?",
                "Merge",
                JOptionPane.YES_NO_OPTION);
        if (opt != JOptionPane.YES_OPTION) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.merge(gitPath, repoDir, targetRef);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    view.showToast("Merged '" + targetRef + "' into '" + currentBranch + "'");
                    refreshAllAsync();
                } else {
                    view.showError("Merge failed:\n" + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void promptRebaseCurrentOnto(String targetRef) {
        Window owner = view.getOwnerWindow();
        String currentBranch = currentBranchInfo.currentBranch();
        int opt = JOptionPane.showConfirmDialog(owner,
                "Rebase current branch '" + currentBranch + "' onto '" + targetRef + "'?",
                "Rebase",
                JOptionPane.YES_NO_OPTION);
        if (opt != JOptionPane.YES_OPTION) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.rebase(gitPath, repoDir, targetRef);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    view.showToast("Rebased '" + currentBranch + "' onto '" + targetRef + "'");
                    refreshAllAsync();
                } else {
                    view.showError("Rebase failed:\n" + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void pullIntoCurrent(String remote, String branch, boolean rebase) {
        Window owner = view.getOwnerWindow();
        String currentBranch = currentBranchInfo.currentBranch();
        String taskTitle = "Updating branches...";
        GitTaskContext taskContext = new GitTaskContext();
        EventBusManager.post(GitTaskProgressEvent.start(taskTitle, taskContext::cancel));

        CompletableFuture.runAsync(() -> {
            try {
                GitEnvironmentService gitService = getGitService();
                CloudSyncConfig cfg = loadSyncConfig();
                if (cfg == null || !cfg.isConfigured()) {
                    SwingUtilities.invokeLater(() -> view.showError("Cloud sync is not configured"));
                    return;
                }
                String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
                File repoDir = resolveRepoDir(cfg);
                GitExecResult res = gitService.pullBranch(gitPath, repoDir, remote, branch, rebase, taskContext::registerProcess);
                SwingUtilities.invokeLater(() -> {
                    if (taskContext.isCancelled()) {
                        if (gitService.isRebaseInProgress(repoDir)) {
                            gitService.abortRebase(gitPath, repoDir);
                        }
                        view.showToast("Pull cancelled");
                        refreshAllAsync();
                    } else if (res.isSuccess()) {
                        syncWorkingTreeToLocalRepoSafely(repoDir);
                        String okMsg = "Pulled " + remote + "/" + branch + " into " + currentBranch + (rebase ? " (Rebase)" : " (Merge)");
                        view.showToast(okMsg);
                        CloudSyncNotificationHelper.postSuccess("Git 拉取成功", okMsg);
                        refreshAllAsync();
                    } else {
                        view.showError("Pull failed:\n" + res.getMergedOutput());
                        CloudSyncNotificationHelper.postError("Git 拉取失败", res.getMergedOutput());
                    }
                });
            } finally {
                EventBusManager.post(GitTaskProgressEvent.finish());
            }
        }, AppExecutors.virtualExecutor());
    }

    public void promptNewWorktree(String ref) {
        Window owner = view.getOwnerWindow();
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("New Worktree from '" + ref + "'");
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(owner) == JFileChooser.APPROVE_OPTION) {
            File selectedDir = chooser.getSelectedFile();
            if (selectedDir != null) {
                CompletableFuture.runAsync(() -> {
                    GitEnvironmentService gitService = getGitService();
                    CloudSyncConfig cfg = loadSyncConfig();
                    String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
                    File repoDir = resolveRepoDir(cfg);
                    GitExecResult res = gitService.addWorktree(gitPath, repoDir, selectedDir.getAbsolutePath(), ref);
                    SwingUtilities.invokeLater(() -> {
                        if (res.isSuccess()) {
                            view.showToast("Worktree created at " + selectedDir.getName());
                            refreshAllAsync();
                        } else {
                            view.showError("Failed to create worktree: " + res.getMergedOutput());
                        }
                    });
                }, AppExecutors.virtualExecutor());
            }
        }
    }

    public void promptRenameBranch(String oldName) {
        Window owner = view.getOwnerWindow();
        String newName = JOptionPane.showInputDialog(owner, "Rename branch '" + oldName + "' to:", oldName);
        if (newName == null || newName.isBlank() || newName.trim().equals(oldName)) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.renameBranch(gitPath, repoDir, oldName, newName.trim());
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    view.showToast("Renamed branch to '" + newName.trim() + "'");
                    refreshAllAsync();
                } else {
                    view.showError("Failed to rename: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void promptDelete(String name, boolean isRemote, String remoteName, boolean isTag) {
        Window owner = view.getOwnerWindow();
        String targetDesc = isTag ? ("tag '" + name + "'") : (isRemote ? ("remote branch '" + remoteName + "/" + name + "'") : ("branch '" + name + "'"));
        int opt = JOptionPane.showConfirmDialog(owner,
                "Are you sure you want to delete " + targetDesc + "?",
                "Delete " + (isTag ? "Tag" : "Branch"),
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE);
        if (opt != JOptionPane.YES_OPTION) {
            return;
        }

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res;
            if (isTag) {
                res = gitService.deleteTag(gitPath, repoDir, name);
            } else if (isRemote) {
                res = gitService.deleteRemoteBranch(gitPath, repoDir, remoteName, name);
            } else {
                res = gitService.deleteBranch(gitPath, repoDir, name, false);
                if (!res.isSuccess() && res.getMergedOutput().contains("not fully merged")) {
                    int forceOpt = JOptionPane.showConfirmDialog(owner,
                            "Branch '" + name + "' is not fully merged. Force delete (-D)?",
                            "Force Delete",
                            JOptionPane.YES_NO_OPTION,
                            JOptionPane.WARNING_MESSAGE);
                    if (forceOpt == JOptionPane.YES_OPTION) {
                        res = gitService.deleteBranch(gitPath, repoDir, name, true);
                    }
                }
            }

            GitExecResult finalRes = res;
            SwingUtilities.invokeLater(() -> {
                if (finalRes.isSuccess()) {
                    view.showToast("Deleted " + targetDesc);
                    refreshAllAsync();
                } else {
                    view.showError("Failed to delete: " + finalRes.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void pushTagToOrigin(String tagName) {
        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.pushTag(gitPath, repoDir, "origin", tagName);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    view.showToast("Pushed tag '" + tagName + "' to origin");
                } else {
                    view.showError("Failed to push tag: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void promptResetCurrentBranch(String targetSha) {
        Window owner = view.getOwnerWindow();
        String[] options = {"Mixed (Keep local changes)", "Soft (Keep staged changes)", "Hard (Discard all changes)"};
        int choice = JOptionPane.showOptionDialog(owner,
                "Reset current branch to revision " + (targetSha.length() > 7 ? targetSha.substring(0, 7) : targetSha) + "?",
                "Reset Current Branch",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE,
                null,
                options,
                options[0]);
        if (choice < 0 || choice > 2) return;
        String mode = switch (choice) {
            case 1 -> "soft";
            case 2 -> "hard";
            default -> "mixed";
        };

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.reset(gitPath, repoDir, mode, targetSha);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    view.showToast("Reset current branch (" + mode + ") to " + (targetSha.length() > 7 ? targetSha.substring(0, 7) : targetSha));
                    refreshAllAsync();
                } else {
                    view.showError("Reset failed: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void promptRevertCommit(String targetSha) {
        Window owner = view.getOwnerWindow();
        String shortSha = targetSha.length() > 7 ? targetSha.substring(0, 7) : targetSha;
        int opt = JOptionPane.showConfirmDialog(owner,
                "Revert commit " + shortSha + "?",
                "Revert Commit",
                JOptionPane.YES_NO_OPTION);
        if (opt != JOptionPane.YES_OPTION) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.revert(gitPath, repoDir, targetSha);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    syncWorkingTreeToLocalRepoSafely(repoDir);
                    view.showToast("Reverted commit " + shortSha);
                    refreshAllAsync();
                } else {
                    view.showError("Revert failed:\n" + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void promptCreateTag(String targetSha) {
        Window owner = view.getOwnerWindow();
        String tagName = JOptionPane.showInputDialog(owner, "Enter tag name:", "New Tag", JOptionPane.PLAIN_MESSAGE);
        if (tagName == null || tagName.isBlank()) return;

        CompletableFuture.runAsync(() -> {
            GitEnvironmentService gitService = getGitService();
            CloudSyncConfig cfg = loadSyncConfig();
            String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
            File repoDir = resolveRepoDir(cfg);
            GitExecResult res = gitService.createTag(gitPath, repoDir, tagName.trim(), targetSha);
            SwingUtilities.invokeLater(() -> {
                if (res.isSuccess()) {
                    view.showToast("Created tag '" + tagName.trim() + "'");
                    refreshAllAsync();
                } else {
                    view.showError("Failed to create tag: " + res.getMergedOutput());
                }
            });
        }, AppExecutors.virtualExecutor());
    }

    public void copyToClipboard(String text, String successMsg) {
        if (text == null || text.isBlank()) return;
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        view.showToast(successMsg);
    }

    public static GitEnvironmentService getGitService() {
        try {
            return AppContext.getService(GitEnvironmentService.class);
        } catch (Throwable t) {
            return new GitEnvironmentService();
        }
    }

    public static SyncSnapshotAssembler getAssemblerSafely() {
        try {
            return AppContext.getService(SyncSnapshotAssembler.class);
        } catch (Throwable t) {
            return null;
        }
    }

    public static CloudSyncConfig loadSyncConfig() {
        try {
            ConfigRepository repo = AppContext.getService(ConfigRepository.class);
            AppConfig appCfg = repo != null ? repo.loadConfig() : null;
            return (appCfg != null && appCfg.getCloudSync() != null) ? appCfg.getCloudSync() : new CloudSyncConfig();
        } catch (Throwable t) {
            return new CloudSyncConfig();
        }
    }

    public static File resolveRepoDir(CloudSyncConfig cfg) {
        String custom = cfg != null ? cfg.getGitLocalRepoDir() : "";
        String path = (custom != null && !custom.isBlank()) ? custom : AppConstants.DEFAULT_GIT_LOCAL_REPO_DIR;
        if (AppConstants.isUnitTestEnvironment() && AppConstants.APP_DATA_DIR.equals(path)) {
            return new File(System.getProperty("java.io.tmpdir"), "bovinishell-test-appdata");
        }
        return new File(path);
    }
}
