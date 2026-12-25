package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.core.EventBusManager;
import com.jgl.bovinishell.core.event.GitTaskProgressEvent;
import com.jgl.bovinishell.core.event.OpenLocalFileEvent;
import com.jgl.bovinishell.sync.git.GitEnvironmentService;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitExecResult;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitFileChange;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.I18nUtils;
import com.jgl.bovinishell.utils.ToastUtils;

import javax.swing.Icon;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreePath;
import java.awt.Component;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.File;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Git Log 上下文菜单构建助手，
 * 负责组装分支树、提交记录表格及变更文件列表的高保真右键弹出菜单。
 */
public final class GitLogContextMenuHelper {

    private GitLogContextMenuHelper() {
    }

    public static void showBranchTreeContextMenu(Component invoker, int x, int y, TreePath path,
                                                 GitBranchInfo currentBranchInfo, GitLogPresenter presenter) {
        if (invoker == null || !invoker.isShowing() || path == null) return;
        DefaultMutableTreeNode node = (DefaultMutableTreeNode) path.getLastPathComponent();
        if (node == null) return;
        String raw = String.valueOf(node.getUserObject());

        if (isLocalBranchNode(path)) {
            String branch = extractCleanBranchName(raw);
            String currentBranch = currentBranchInfo.currentBranch();
            boolean isCurrent = branch.equals(currentBranch);
            showLocalBranchMenu(invoker, x, y, branch, isCurrent, presenter);
        } else if (isRemoteBranchNode(path)) {
            String branch = extractCleanBranchName(raw);
            String remoteName = getRemoteNameFromPath(path);
            showRemoteBranchMenu(invoker, x, y, remoteName, branch, currentBranchInfo, presenter);
        } else if (isTagNode(path)) {
            showTagMenu(invoker, x, y, raw, currentBranchInfo, presenter);
        } else if (isHeadNode(path)) {
            String currentBranch = currentBranchInfo.currentBranch();
            showLocalBranchMenu(invoker, x, y, currentBranch.isBlank() ? "HEAD" : currentBranch, true, presenter);
        } else if (path.getPathCount() == 3 && "Remote".equals(String.valueOf(((DefaultMutableTreeNode) path.getPathComponent(1)).getUserObject()))) {
            JPopupMenu menu = new JPopupMenu();
            menu.add(createMenuItem("Fetch", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> presenter.runGitRemoteAction("Fetch", true, false, false)));
            CloudSyncConfig cfg = GitLogPresenter.loadSyncConfig();
            if (!cfg.getEffectiveGitRemoteUrl().isBlank()) {
                menu.add(createMenuItem("Remote URL: " + cfg.getEffectiveGitRemoteUrl(), AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), null));
            }
            menu.show(invoker, x, y);
        }
    }

    public static void showLocalBranchMenu(Component invoker, int x, int y, String branch, boolean isCurrent,
                                           GitLogPresenter presenter) {
        JPopupMenu menu = new JPopupMenu();
        String currentBranch = presenter.getCurrentBranchInfo().currentBranch();

        if (isCurrent) {
            menu.add(createMenuItem("New Branch from '" + branch + "'...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewBranchFrom(branch)));
            menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> presenter.openDiffWithWorkingTree(branch)));
            menu.add(createMenuItem("New Worktree from '" + branch + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewWorktree(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("Update", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> presenter.runGitRemoteAction("Pull", false, true, false)));
            menu.add(createMenuItem("Push...", AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_K, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.SHIFT_DOWN_MASK),
                    () -> presenter.runGitRemoteAction("Push", false, false, true)));

            CloudSyncConfig cfg = GitLogPresenter.loadSyncConfig();
            String effectiveRemote = "origin";
            JMenu trackedMenu = new JMenu("Tracked Branch '" + effectiveRemote + "/" + branch + "'");
            trackedMenu.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
            trackedMenu.setIcon(AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL));
            JMenuItem retrackItem = createMenuItem("Set Upstream to '" + effectiveRemote + "/" + branch + "'", null, () -> {
                CompletableFuture.runAsync(() -> {
                    GitEnvironmentService gitService = GitLogPresenter.getGitService();
                    String gitPath = gitService.detectGitExecutable(cfg.getGitExecutablePath());
                    File repoDir = GitLogPresenter.resolveRepoDir(cfg);
                    gitService.execGit(gitPath, repoDir, List.of("branch", "--set-upstream-to=" + effectiveRemote + "/" + branch, branch), 5);
                    SwingUtilities.invokeLater(() -> ToastUtils.showToast(invoker, "Upstream set to " + effectiveRemote + "/" + branch));
                }, AppExecutors.virtualExecutor());
            });
            trackedMenu.add(retrackItem);
            menu.add(trackedMenu);

            menu.addSeparator();
            menu.add(createMenuItem("Rename...", AppIcons.EDIT.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0),
                    () -> presenter.promptRenameBranch(branch)));
        } else {
            menu.add(createMenuItem("Checkout", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> presenter.checkoutBranchAsync(branch, false)));
            menu.add(createMenuItem("New Branch from '" + branch + "'...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewBranchFrom(branch)));
            menu.add(createMenuItem("Checkout and Rebase onto '" + currentBranch + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> presenter.checkoutAndRebaseOnto(branch, currentBranch)));
            menu.addSeparator();
            menu.add(createMenuItem("Compare with '" + currentBranch + "'", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> presenter.openCompareWithBranch(branch, currentBranch)));
            menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> presenter.openDiffWithWorkingTree(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("Rebase '" + currentBranch + "' onto '" + branch + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> presenter.promptRebaseCurrentOnto(branch)));
            menu.add(createMenuItem("Merge '" + branch + "' into '" + currentBranch + "'", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> presenter.promptMergeIntoCurrent(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("New Worktree from '" + branch + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewWorktree(branch)));
            menu.addSeparator();
            menu.add(createMenuItem("Push...", AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_K, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx() | InputEvent.SHIFT_DOWN_MASK),
                    () -> {
                        CompletableFuture.runAsync(() -> {
                            GitEnvironmentService gitService = GitLogPresenter.getGitService();
                            CloudSyncConfig c = GitLogPresenter.loadSyncConfig();
                            String gp = gitService.detectGitExecutable(c.getGitExecutablePath());
                            File rd = GitLogPresenter.resolveRepoDir(c);
                            EventBusManager.post(GitTaskProgressEvent.start("Pushing...", null));
                            GitExecResult pushRes;
                            try {
                                pushRes = gitService.push(gp, rd, branch);
                            } finally {
                                EventBusManager.post(GitTaskProgressEvent.finish());
                            }
                            SwingUtilities.invokeLater(() -> {
                                if (pushRes.isSuccess()) {
                                    String okMsg = I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_TOAST_BRANCH_PUSHED, branch);
                                    ToastUtils.showSuccess(invoker, okMsg);
                                    CloudSyncNotificationHelper.postSuccess(
                                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_NOTIFY_PUSH_SUCCESS), okMsg);
                                    presenter.refreshAllAsync();
                                } else {
                                    String errDetail = pushRes.getMergedOutput();
                                    ToastUtils.showError(invoker,
                                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_UI_TOAST_PUSH_FAILED, errDetail));
                                    CloudSyncNotificationHelper.postError(
                                            I18nUtils.getString(I18nKeys.CLOUD_SYNC_NOTIFY_PUSH_FAILED), errDetail);
                                }
                            });
                        }, AppExecutors.virtualExecutor());
                    }));
            menu.addSeparator();
            menu.add(createMenuItem("Rename...", AppIcons.EDIT.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0),
                    () -> presenter.promptRenameBranch(branch)));
            menu.add(createMenuItem("Delete", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL),
                    KeyStroke.getKeyStroke(KeyEvent.VK_BACK_SPACE, 0),
                    () -> presenter.promptDelete(branch, false, "", false)));
        }

        menu.show(invoker, x, y);
    }

    public static void showRemoteBranchMenu(Component invoker, int x, int y, String remoteName, String branchName,
                                            GitBranchInfo currentBranchInfo, GitLogPresenter presenter) {
        JPopupMenu menu = new JPopupMenu();
        String fullRemote = remoteName + "/" + branchName;
        String currentBranch = currentBranchInfo.currentBranch();

        menu.add(createMenuItem("Checkout", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> presenter.checkoutRemoteBranch(fullRemote)));
        menu.add(createMenuItem("New Branch from '" + fullRemote + "'...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewBranchFrom(fullRemote)));
        menu.add(createMenuItem("Checkout and Rebase onto '" + currentBranch + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> presenter.checkoutAndRebaseOnto(fullRemote, currentBranch)));
        menu.addSeparator();
        menu.add(createMenuItem("Compare with '" + currentBranch + "'", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> presenter.openCompareWithBranch(fullRemote, currentBranch)));
        menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> presenter.openDiffWithWorkingTree(fullRemote)));
        menu.addSeparator();
        menu.add(createMenuItem("Rebase '" + currentBranch + "' onto '" + fullRemote + "'", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> presenter.promptRebaseCurrentOnto(fullRemote)));
        menu.add(createMenuItem("Merge '" + fullRemote + "' into '" + currentBranch + "'", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> presenter.promptMergeIntoCurrent(fullRemote)));
        menu.addSeparator();
        menu.add(createMenuItem("New Worktree from '" + fullRemote + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewWorktree(fullRemote)));
        menu.addSeparator();
        menu.add(createMenuItem("Pull into '" + currentBranch + "' Using Rebase", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> presenter.pullIntoCurrent(remoteName, branchName, true)));
        menu.add(createMenuItem("Pull into '" + currentBranch + "' Using Merge", AppIcons.DOWNLOAD.get(AppIcons.SIZE_SMALL), () -> presenter.pullIntoCurrent(remoteName, branchName, false)));
        menu.addSeparator();
        menu.add(createMenuItem("Delete", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL), () -> presenter.promptDelete(branchName, true, remoteName, false)));

        menu.show(invoker, x, y);
    }

    public static void showTagMenu(Component invoker, int x, int y, String tagName,
                                   GitBranchInfo currentBranchInfo, GitLogPresenter presenter) {
        JPopupMenu menu = new JPopupMenu();
        String currentBranch = currentBranchInfo.currentBranch();

        menu.add(createMenuItem("Checkout", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> presenter.checkoutBranchAsync(tagName, false)));
        menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> presenter.openDiffWithWorkingTree(tagName)));
        menu.add(createMenuItem("Merge '" + tagName + "' into '" + currentBranch + "'", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> presenter.promptMergeIntoCurrent(tagName)));
        menu.add(createMenuItem("New Worktree from '" + tagName + "'...", AppIcons.FOLDER.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewWorktree(tagName)));
        menu.add(createMenuItem("Push to origin", AppIcons.UPLOAD.get(AppIcons.SIZE_SMALL), () -> presenter.pushTagToOrigin(tagName)));
        menu.add(createMenuItem("Delete", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL), () -> presenter.promptDelete(tagName, false, "", true)));

        menu.show(invoker, x, y);
    }

    public static void showCommitTableContextMenu(Component invoker, int x, int y, GitCommitRecord commit,
                                                   GitLogPresenter presenter) {
        if (invoker == null || !invoker.isShowing() || commit == null) return;
        JPopupMenu menu = new JPopupMenu();
        String shortHash = commit.shortHash();
        String fullHash = commit.hash();

        menu.add(createMenuItem("Checkout Revision '" + shortHash + "'", AppIcons.SWITCH_RIGHT.get(AppIcons.SIZE_SMALL), () -> presenter.checkoutBranchAsync(fullHash, false)));
        menu.add(createMenuItem("New Branch from Here...", AppIcons.CLOUD_SYNC.get(AppIcons.SIZE_SMALL), () -> presenter.promptNewBranchFrom(fullHash)));
        menu.add(createMenuItem("New Tag...", AppIcons.EDIT.get(AppIcons.SIZE_SMALL), () -> presenter.promptCreateTag(fullHash)));
        menu.addSeparator();
        menu.add(createMenuItem("Show Diff with Working Tree", AppIcons.EYE.get(AppIcons.SIZE_SMALL), () -> presenter.openDiffWithWorkingTree(fullHash)));
        menu.addSeparator();
        menu.add(createMenuItem("Reset Current Branch to Here...", AppIcons.SWITCH_LEFT.get(AppIcons.SIZE_SMALL), () -> presenter.promptResetCurrentBranch(fullHash)));
        menu.add(createMenuItem("Revert Commit", AppIcons.CLOSE_ROUNDED.get(AppIcons.SIZE_SMALL), () -> presenter.promptRevertCommit(fullHash)));
        menu.addSeparator();
        menu.add(createMenuItem("Copy Revision Number", AppIcons.FILE.get(AppIcons.SIZE_SMALL), () -> presenter.copyToClipboard(fullHash, "Copied revision number " + shortHash)));
        menu.add(createMenuItem("Copy Commit Message", AppIcons.FILE.get(AppIcons.SIZE_SMALL), () -> presenter.copyToClipboard(commit.subject() + (commit.body() != null && !commit.body().isBlank() ? ("\n\n" + commit.body()) : ""), "Copied commit message")));

        menu.show(invoker, x, y);
    }

    public static void showCommitFilesContextMenu(Component invoker, int x, int y, GitFileChange change,
                                                  Runnable onShowDiff, GitLogPresenter presenter) {
        if (invoker == null || !invoker.isShowing() || change == null) return;
        JPopupMenu menu = new JPopupMenu();
        menu.add(createMenuItem("Show Diff", AppIcons.EYE.get(AppIcons.SIZE_SMALL),
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
                onShowDiff));
        menu.add(createMenuItem("Open in Editor", AppIcons.EDIT.get(AppIcons.SIZE_SMALL), () -> {
            File repoDir = GitLogPresenter.resolveRepoDir(GitLogPresenter.loadSyncConfig());
            File workingFile = new File(repoDir, change.relativePath());
            if (workingFile.exists()) {
                EventBusManager.post(new OpenLocalFileEvent(workingFile));
            } else {
                ToastUtils.showToast(invoker, "File does not exist in working tree");
            }
        }));
        menu.addSeparator();
        menu.add(createMenuItem("Copy File Path", AppIcons.FILE.get(AppIcons.SIZE_SMALL), () -> presenter.copyToClipboard(change.relativePath(), "Copied file path: " + change.relativePath())));

        menu.show(invoker, x, y);
    }

    public static JMenuItem createMenuItem(String text, Icon icon, Runnable action) {
        JMenuItem item = new JMenuItem(text, icon);
        item.setFont(FontUtils.getUIFont(Font.PLAIN, 12f));
        if (action != null) {
            item.addActionListener(e -> action.run());
        }
        return item;
    }

    public static JMenuItem createMenuItem(String text, Icon icon, KeyStroke accelerator, Runnable action) {
        JMenuItem item = createMenuItem(text, icon, action);
        if (accelerator != null) {
            item.setAccelerator(accelerator);
        }
        return item;
    }

    public static boolean isLocalBranchNode(TreePath path) {
        if (path == null || path.getPathCount() != 3) return false;
        Object groupNode = path.getPathComponent(1);
        return groupNode instanceof DefaultMutableTreeNode dmt && "Local".equals(String.valueOf(dmt.getUserObject()));
    }

    public static boolean isTagNode(TreePath path) {
        if (path == null || path.getPathCount() != 3) return false;
        Object groupNode = path.getPathComponent(1);
        return groupNode instanceof DefaultMutableTreeNode dmt && "Tags".equals(String.valueOf(dmt.getUserObject()));
    }

    public static boolean isHeadNode(TreePath path) {
        if (path == null || path.getPathCount() < 2) return false;
        Object node = path.getPathComponent(1);
        return node instanceof DefaultMutableTreeNode dmt && String.valueOf(dmt.getUserObject()).startsWith("HEAD");
    }

    public static boolean isRemoteBranchNode(TreePath path) {
        if (path == null || path.getPathCount() < 4) return false;
        Object groupNode = path.getPathComponent(1);
        return groupNode instanceof DefaultMutableTreeNode dmt && "Remote".equals(String.valueOf(dmt.getUserObject()));
    }

    public static String getRemoteNameFromPath(TreePath path) {
        if (path == null || path.getPathCount() < 4) return "origin";
        Object node = path.getPathComponent(2);
        return node instanceof DefaultMutableTreeNode dmt ? String.valueOf(dmt.getUserObject()) : "origin";
    }

    public static String extractCleanBranchName(String raw) {
        if (raw == null) return "";
        return raw.startsWith("★ ") ? raw.substring(2).trim() : raw.trim();
    }
}
