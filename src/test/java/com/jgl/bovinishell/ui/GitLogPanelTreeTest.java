package com.jgl.bovinishell.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitBranchInfo;
import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;
import com.jgl.bovinishell.ui.sync.GitLogPanel;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.DefaultTreeModel;
import javax.swing.tree.TreePath;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class GitLogPanelTreeTest {

    @Test
    void testTreeModelAllowsChildrenForTags() {
        DefaultMutableTreeNode root = new DefaultMutableTreeNode("Root", true);
        DefaultMutableTreeNode headNode = new DefaultMutableTreeNode("HEAD (Current Branch)", false);
        DefaultMutableTreeNode localGroup = new DefaultMutableTreeNode("Local", true);
        localGroup.add(new DefaultMutableTreeNode("main", false));
        DefaultMutableTreeNode remoteGroup = new DefaultMutableTreeNode("Remote", true);
        DefaultMutableTreeNode originNode = new DefaultMutableTreeNode("origin", true);
        originNode.add(new DefaultMutableTreeNode("main", false));
        remoteGroup.add(originNode);
        DefaultMutableTreeNode tagGroup = new DefaultMutableTreeNode("Tags", true);

        root.add(headNode);
        root.add(localGroup);
        root.add(remoteGroup);
        root.add(tagGroup);

        DefaultTreeModel model = new DefaultTreeModel(root, true);

        assertTrue(model.isLeaf(headNode), "HEAD should be a leaf");
        assertFalse(model.isLeaf(localGroup), "Local should not be a leaf");
        assertFalse(model.isLeaf(remoteGroup), "Remote should not be a leaf");
        assertFalse(model.isLeaf(tagGroup), "Tags should NOT be a leaf so it shows expand control at the same level as Local/Remote");

        JTree tree = new JTree(model);
        tree.setRootVisible(false);
        tree.setShowsRootHandles(true);

        TreePath tagPath = new TreePath(new Object[]{root, tagGroup});
        assertDoesNotThrow(() -> tree.expandPath(tagPath));
        assertDoesNotThrow(() -> tree.collapsePath(tagPath));
    }

    @Test
    void testGitLogPanelTreeAndCommitTableHeader() throws Exception {
        FlatDarkLaf.setup();
        GitLogPanel panel = new GitLogPanel();

        Field tableField = GitLogPanel.class.getDeclaredField("commitTable");
        tableField.setAccessible(true);
        JTable table = (JTable) tableField.get(panel);

        assertNotNull(table, "commitTable should be initialized");
        assertNull(table.getTableHeader(), "Commit table header must be deleted/null as requested");

        Field treeModelField = GitLogPanel.class.getDeclaredField("branchTreeModel");
        treeModelField.setAccessible(true);
        DefaultTreeModel treeModel = (DefaultTreeModel) treeModelField.get(panel);

        Field rootNodeField = GitLogPanel.class.getDeclaredField("branchRootNode");
        rootNodeField.setAccessible(true);
        DefaultMutableTreeNode rootNode = (DefaultMutableTreeNode) rootNodeField.get(panel);

        GitBranchInfo branchInfo = new GitBranchInfo(
                "main",
                List.of("main"),
                List.of("origin/main"),
                List.of()
        );

        Method rebuildMethod = GitLogPanel.class.getDeclaredMethod("rebuildBranchTree", GitBranchInfo.class, String.class);
        rebuildMethod.setAccessible(true);
        rebuildMethod.invoke(panel, branchInfo, "");

        assertEquals(4, rootNode.getChildCount(), "Root should have HEAD, Local, Remote, Tags");

        DefaultMutableTreeNode headNode = (DefaultMutableTreeNode) rootNode.getChildAt(0);
        DefaultMutableTreeNode localNode = (DefaultMutableTreeNode) rootNode.getChildAt(1);
        DefaultMutableTreeNode remoteNode = (DefaultMutableTreeNode) rootNode.getChildAt(2);
        DefaultMutableTreeNode tagNode = (DefaultMutableTreeNode) rootNode.getChildAt(3);

        assertEquals("HEAD (Current Branch)", headNode.getUserObject());
        assertEquals("Local", localNode.getUserObject());
        assertEquals("Remote", remoteNode.getUserObject());
        assertEquals("Tags", tagNode.getUserObject());

        assertTrue(treeModel.isLeaf(headNode));
        assertFalse(treeModel.isLeaf(localNode), "Local is non-leaf branch");
        assertFalse(treeModel.isLeaf(remoteNode), "Remote is non-leaf branch");
        assertFalse(treeModel.isLeaf(tagNode), "Tags is non-leaf branch at the same level as Local/Remote");

        // Set mock commit data
        Field tableModelField = GitLogPanel.class.getDeclaredField("commitTableModel");
        tableModelField.setAccessible(true);
        Object tableModel = tableModelField.get(panel);
        Method setCommitsMethod = tableModel.getClass().getDeclaredMethod("setCommits", List.class);
        setCommitsMethod.setAccessible(true);
        GitCommitRecord dummy = new GitCommitRecord(
                "55dbaf9c092af7082286f07318eb8620de2054e2",
                "55dbaf9",
                List.of(),
                "hhuangjjingccheng",
                "hhuangjjingccheng@163.com",
                "Today 15:37",
                "2026-11-11 15:37:40 +0800",
                "修改配置",
                "",
                List.of("main", "origin/main")
        );
        setCommitsMethod.invoke(tableModel, List.of(dummy));

        if (!GraphicsEnvironment.isHeadless()) {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    JFrame frame = new JFrame();
                    frame.setContentPane(panel);
                    frame.setSize(1000, 300);
                    frame.addNotify();
                    frame.validate();

                    BufferedImage bi = new BufferedImage(1000, 300, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g2 = bi.createGraphics();
                    panel.paint(g2);
                    g2.dispose();
                    frame.dispose();

                    File out = new File("target/test-snapshots/gitlog_panel_verified.png");
                    out.getParentFile().mkdirs();
                    ImageIO.write(bi, "png", out);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            });
        }
    }
}
