package com.jgl.bovinishell.ui.sync;

import com.jgl.bovinishell.sync.git.GitEnvironmentService.GitCommitRecord;

import javax.swing.table.AbstractTableModel;
import java.util.ArrayList;
import java.util.List;

/**
 * Git Log 提交历史表格数据模型，
 * 负责维护提交记录列表，并根据 parentHashes 计算拓扑泳道索引（Lane Index）。
 */
public class CommitLogTableModel extends AbstractTableModel {
    private static final String[] COLUMNS = {"Commit", "Author", "Date"};
    private List<GitCommitRecord> commits = List.of();
    private List<Integer> commitLanes = List.of();

    public void setCommits(List<GitCommitRecord> list) {
        this.commits = list != null ? new ArrayList<>(list) : List.of();
        this.commitLanes = computeGraphLanes(this.commits);
        fireTableDataChanged();
    }

    public GitCommitRecord getCommitAt(int row) {
        if (row >= 0 && row < commits.size()) {
            return commits.get(row);
        }
        return null;
    }

    public int getLaneAt(int row) {
        if (row >= 0 && row < commitLanes.size()) {
            return commitLanes.get(row);
        }
        return 0;
    }

    private static List<Integer> computeGraphLanes(List<GitCommitRecord> commits) {
        List<Integer> lanes = new ArrayList<>(commits.size());
        List<String> activeHeads = new ArrayList<>();
        for (GitCommitRecord c : commits) {
            int lane = activeHeads.indexOf(c.hash());
            if (lane < 0) {
                lane = activeHeads.indexOf(null);
                if (lane < 0) {
                    lane = activeHeads.size();
                    activeHeads.add(c.hash());
                } else {
                    activeHeads.set(lane, c.hash());
                }
            }
            lanes.add(lane);
            if (!c.parentHashes().isEmpty()) {
                activeHeads.set(lane, c.parentHashes().get(0));
                for (int p = 1; p < c.parentHashes().size(); p++) {
                    String mergeParent = c.parentHashes().get(p);
                    if (!activeHeads.contains(mergeParent)) {
                        activeHeads.add(mergeParent);
                    }
                }
            } else {
                activeHeads.set(lane, null);
            }
        }
        return lanes;
    }

    @Override
    public int getRowCount() {
        return commits.size();
    }

    @Override
    public int getColumnCount() {
        return COLUMNS.length;
    }

    @Override
    public String getColumnName(int column) {
        return COLUMNS[column];
    }

    @Override
    public Object getValueAt(int rowIndex, int columnIndex) {
        GitCommitRecord c = commits.get(rowIndex);
        return switch (columnIndex) {
            case 0 -> c;
            case 1 -> c.authorName();
            case 2 -> c.formattedDate();
            default -> "";
        };
    }
}
