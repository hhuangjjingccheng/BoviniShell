package com.jgl.bovinishell.ui.components;

import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.netscan.model.HostScanSnapshot;
import com.jgl.bovinishell.netscan.model.HostScanState;
import com.jgl.bovinishell.netscan.model.LanScanConfig;
import com.jgl.bovinishell.utils.FontUtils;
import com.jgl.bovinishell.utils.ThemeUtils;

import javax.swing.JComponent;
import javax.swing.Scrollable;
import javax.swing.SwingUtilities;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * 双缓冲高 DPI 自绘 IP 扫描结果矩阵组件 (IpMatrixCanvas)。
 * <p>
 * 内部采用原生扁平数组存储 1–255 槽位状态，80ms 批量刷新期间零临时对象分配，
 * 支持亮/暗色热切换、仅看在线筛选、已纳管会话角标、开放端口微点指示以及悬浮/点击/右键交互。
 */
public class IpMatrixCanvas extends JComponent implements Scrollable {
    private static final int TILE_MIN_WIDTH = 54;
    private static final int TILE_HEIGHT = 44;
    private static final int TILE_GAP = 5;
    private static final int PADDING = 8;
    private static final int TILE_ARC = 6;

    private String prefix = LanScanConfig.DEFAULT_PREFIX;
    private int startHost = LanScanConfig.DEFAULT_START_HOST;
    private int hostCount = LanScanConfig.DEFAULT_END_HOST;
    private HostScanState[] states = new HostScanState[hostCount];
    private int[] rtts = new int[hostCount];
    private String[] macs = new String[hostCount];
    @SuppressWarnings("unchecked")
    private List<Integer>[] openPorts = new List[hostCount];
    private SessionConfig[] managedSessions = new SessionConfig[hostCount];

    private boolean onlyOnline;
    private int hoveredSlotIndex = -1;
    private int selectedSlotIndex = -1;
    private int[] visibleSlotIndices = new int[0];
    private int cachedCols = 16;
    private int cachedTileWidth = TILE_MIN_WIDTH;

    private Consumer<HostScanSnapshot> onHoverChanged;
    private Consumer<HostScanSnapshot> onSelectionChanged;
    private Consumer<HostScanSnapshot> onDoubleClickHost;
    private BiConsumer<HostScanSnapshot, Point> onContextMenuRequested;

    public IpMatrixCanvas() {
        setOpaque(false);
        setDoubleBuffered(true);
        resetRange(LanScanConfig.DEFAULT_PREFIX, LanScanConfig.DEFAULT_START_HOST, LanScanConfig.DEFAULT_END_HOST, Map.of());
        initMouseListeners();
    }

    private void initMouseListeners() {
        MouseAdapter adapter = new MouseAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                int slot = hitTestSlot(e.getX(), e.getY());
                if (slot != hoveredSlotIndex) {
                    hoveredSlotIndex = slot;
                    setCursor(slot >= 0 ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
                    repaint();
                    if (onHoverChanged != null) {
                        onHoverChanged.accept(slot >= 0 ? snapshotAt(slot) : null);
                    }
                }
            }

            @Override
            public void mouseExited(MouseEvent e) {
                if (hoveredSlotIndex != -1) {
                    hoveredSlotIndex = -1;
                    setCursor(Cursor.getDefaultCursor());
                    repaint();
                    if (onHoverChanged != null) {
                        onHoverChanged.accept(selectedSlotIndex >= 0 ? snapshotAt(selectedSlotIndex) : null);
                    }
                }
            }

            @Override
            public void mousePressed(MouseEvent e) {
                int slot = hitTestSlot(e.getX(), e.getY());
                if (slot >= 0) {
                    selectedSlotIndex = slot;
                    repaint();
                    HostScanSnapshot snap = snapshotAt(slot);
                    if (onSelectionChanged != null) {
                        onSelectionChanged.accept(snap);
                    }
                    if (e.isPopupTrigger() && onContextMenuRequested != null) {
                        onContextMenuRequested.accept(snap, e.getPoint());
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (e.isPopupTrigger()) {
                    int slot = hitTestSlot(e.getX(), e.getY());
                    if (slot >= 0 && onContextMenuRequested != null) {
                        selectedSlotIndex = slot;
                        repaint();
                        onContextMenuRequested.accept(snapshotAt(slot), e.getPoint());
                    }
                }
            }

            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e) && e.getClickCount() == 2) {
                    int slot = hitTestSlot(e.getX(), e.getY());
                    if (slot >= 0 && onDoubleClickHost != null) {
                        onDoubleClickHost.accept(snapshotAt(slot));
                    }
                }
            }
        };
        addMouseListener(adapter);
        addMouseMotionListener(adapter);
    }

    public void setOnHoverChanged(Consumer<HostScanSnapshot> listener) {
        this.onHoverChanged = listener;
    }

    public void setOnSelectionChanged(Consumer<HostScanSnapshot> listener) {
        this.onSelectionChanged = listener;
    }

    public void setOnDoubleClickHost(Consumer<HostScanSnapshot> listener) {
        this.onDoubleClickHost = listener;
    }

    public void setOnContextMenuRequested(BiConsumer<HostScanSnapshot, Point> listener) {
        this.onContextMenuRequested = listener;
    }

    /**
     * 重置扫描网格范围并清空各槽位状态。
     */
    @SuppressWarnings("unchecked")
    public void resetRange(String prefix, int startHost, int endHost, Map<String, SessionConfig> managedIndex) {
        this.prefix = prefix != null ? prefix : LanScanConfig.DEFAULT_PREFIX;
        this.startHost = Math.clamp(startHost, LanScanConfig.MIN_HOST, LanScanConfig.MAX_HOST);
        int safeEnd = Math.clamp(endHost, this.startHost, LanScanConfig.MAX_HOST);
        this.hostCount = safeEnd - this.startHost + 1;

        this.states = new HostScanState[hostCount];
        this.rtts = new int[hostCount];
        this.macs = new String[hostCount];
        this.openPorts = new List[hostCount];
        this.managedSessions = new SessionConfig[hostCount];

        Arrays.fill(states, HostScanState.PENDING);
        Arrays.fill(rtts, -1);
        Arrays.fill(macs, "");
        Arrays.fill(openPorts, List.of());

        applyManagedIndex(managedIndex);
        this.hoveredSlotIndex = -1;
        this.selectedSlotIndex = -1;
        rebuildVisibleSlots();
        revalidate();
        repaint();
    }

    /**
     * 刷新已保存会话的纳管高亮映射（无需重置当前扫描结果）。
     */
    public void applyManagedIndex(Map<String, SessionConfig> managedIndex) {
        for (int i = 0; i < hostCount; i++) {
            String ip = ipAt(i);
            managedSessions[i] = managedIndex != null ? managedIndex.get(ip) : null;
        }
        repaint();
    }

    /**
     * 更新单个槽位状态（由 80ms 节流批处理循环调用，不单独触发 repaint）。
     */
    public void updateSlot(int index, HostScanState state, int rttMs, String mac, List<Integer> ports) {
        if (index < 0 || index >= hostCount) {
            return;
        }
        if (state != null) {
            states[index] = state;
        }
        if (rttMs >= 0) {
            rtts[index] = rttMs;
        } else if (state == HostScanState.OFFLINE || state == HostScanState.PENDING) {
            rtts[index] = -1;
        }
        if (mac != null && !mac.isBlank()) {
            macs[index] = mac;
        }
        if (ports != null && !ports.isEmpty()) {
            openPorts[index] = List.copyOf(ports);
        }
    }

    /**
     * 单独更新某主机的开放端口集合（供右键手动端口快扫回填）。
     */
    public void updateHostPorts(String ip, List<Integer> ports) {
        int idx = findIndexByIp(ip);
        if (idx >= 0) {
            openPorts[idx] = ports == null ? List.of() : List.copyOf(ports);
            repaint();
            if (selectedSlotIndex == idx && onSelectionChanged != null) {
                onSelectionChanged.accept(snapshotAt(idx));
            }
        }
    }

    /**
     * 切换是否仅展示在线主机。
     */
    public void setOnlyOnline(boolean onlyOnline) {
        if (this.onlyOnline != onlyOnline) {
            this.onlyOnline = onlyOnline;
            rebuildVisibleSlots();
            revalidate();
            repaint();
        }
    }

    public boolean isOnlyOnline() {
        return onlyOnline;
    }

    /**
     * 批量事件消费结束后调用：在仅看在线模式下重算可见槽位并执行单次重绘。
     */
    public void commitBatchRepaint() {
        if (onlyOnline) {
            rebuildVisibleSlots();
            revalidate();
        }
        repaint();
    }

    public int getHostCount() {
        return hostCount;
    }

    public int getOnlineCount() {
        int c = 0;
        for (HostScanState s : states) {
            if (s == HostScanState.ONLINE) {
                c++;
            }
        }
        return c;
    }

    public int getOfflineCount() {
        int c = 0;
        for (HostScanState s : states) {
            if (s == HostScanState.OFFLINE) {
                c++;
            }
        }
        return c;
    }

    public int getPendingCount() {
        int c = 0;
        for (HostScanState s : states) {
            if (s == HostScanState.PENDING || s == HostScanState.SCANNING) {
                c++;
            }
        }
        return c;
    }

    public int getManagedOnlineCount() {
        int c = 0;
        for (int i = 0; i < hostCount; i++) {
            if (states[i] == HostScanState.ONLINE && managedSessions[i] != null) {
                c++;
            }
        }
        return c;
    }

    public double getAverageOnlineRttMs() {
        long sum = 0;
        int count = 0;
        for (int i = 0; i < hostCount; i++) {
            if (states[i] == HostScanState.ONLINE && rtts[i] >= 0) {
                sum += rtts[i];
                count++;
            }
        }
        return count > 0 ? (double) sum / count : 0.0;
    }

    public SessionConfig getManagedSessionForIp(String ip) {
        int idx = findIndexByIp(ip);
        return idx >= 0 ? managedSessions[idx] : null;
    }

    public List<HostScanSnapshot> exportSnapshots(boolean onlyOnlineFilter) {
        List<HostScanSnapshot> list = new ArrayList<>(hostCount);
        for (int i = 0; i < hostCount; i++) {
            if (onlyOnlineFilter && states[i] != HostScanState.ONLINE) {
                continue;
            }
            list.add(snapshotAt(i));
        }
        return list;
    }

    public HostScanSnapshot snapshotAt(int index) {
        if (index < 0 || index >= hostCount) {
            return null;
        }
        SessionConfig managed = managedSessions[index];
        return new HostScanSnapshot(
                ipAt(index),
                startHost + index,
                states[index],
                rtts[index],
                macs[index],
                openPorts[index],
                managed != null && managed.getId() != null ? managed.getId() : "",
                managed != null && managed.getName() != null ? managed.getName() : ""
        );
    }

    private int findIndexByIp(String ip) {
        if (ip == null) {
            return -1;
        }
        for (int i = 0; i < hostCount; i++) {
            if (ip.equals(ipAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private String ipAt(int index) {
        return prefix + "." + (startHost + index);
    }

    private void rebuildVisibleSlots() {
        if (!onlyOnline) {
            visibleSlotIndices = new int[hostCount];
            for (int i = 0; i < hostCount; i++) {
                visibleSlotIndices[i] = i;
            }
            return;
        }
        int count = 0;
        for (HostScanState s : states) {
            if (s == HostScanState.ONLINE) {
                count++;
            }
        }
        visibleSlotIndices = new int[count];
        int ptr = 0;
        for (int i = 0; i < hostCount; i++) {
            if (states[i] == HostScanState.ONLINE) {
                visibleSlotIndices[ptr++] = i;
            }
        }
    }

    private void updateGridGeometry(int availableWidth) {
        int innerW = Math.max(TILE_MIN_WIDTH, availableWidth - PADDING * 2);
        int cols = Math.max(1, (innerW + TILE_GAP) / (TILE_MIN_WIDTH + TILE_GAP));
        cols = Math.min(cols, 16);
        int tileW = (innerW - (cols - 1) * TILE_GAP) / cols;
        this.cachedCols = cols;
        this.cachedTileWidth = Math.max(TILE_MIN_WIDTH, tileW);
    }

    private int hitTestSlot(int x, int y) {
        if (visibleSlotIndices.length == 0) {
            return -1;
        }
        updateGridGeometry(Math.max(getWidth(), 400));
        int relX = x - PADDING;
        int relY = y - PADDING;
        if (relX < 0 || relY < 0) {
            return -1;
        }
        int strideX = cachedTileWidth + TILE_GAP;
        int strideY = TILE_HEIGHT + TILE_GAP;
        int col = relX / strideX;
        int row = relY / strideY;
        if (col < 0 || col >= cachedCols) {
            return -1;
        }
        if ((relX % strideX) > cachedTileWidth || (relY % strideY) > TILE_HEIGHT) {
            return -1;
        }
        int visualIndex = row * cachedCols + col;
        if (visualIndex < 0 || visualIndex >= visibleSlotIndices.length) {
            return -1;
        }
        return visibleSlotIndices[visualIndex];
    }

    @Override
    public Dimension getPreferredSize() {
        int width = getParent() != null && getParent().getWidth() > 0 ? getParent().getWidth() : 860;
        updateGridGeometry(width);
        int count = visibleSlotIndices.length;
        int rows = count == 0 ? 1 : (count + cachedCols - 1) / cachedCols;
        int height = PADDING * 2 + rows * TILE_HEIGHT + Math.max(0, rows - 1) * TILE_GAP;
        return new Dimension(width, Math.max(height, 180));
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);

            boolean dark = ThemeUtils.isDark();
            updateGridGeometry(Math.max(getWidth(), 400));

            Font hostFont = FontUtils.getTerminalFont(Font.BOLD, 12f);
            Font rttFont = FontUtils.getTerminalFont(Font.PLAIN, 10f);
            FontMetrics hostFm = g2.getFontMetrics(hostFont);
            FontMetrics rttFm = g2.getFontMetrics(rttFont);

            Color onlineBg = dark ? new Color(0x13, 0x35, 0x26, 225) : new Color(0xE6, 0xF7, 0xED, 235);
            Color onlineBorder = dark ? new Color(0x30, 0xD1, 0x58, 170) : new Color(0x28, 0xC8, 0x40, 190);
            Color onlineFg = dark ? new Color(0xE8, 0xFF, 0xF1) : new Color(0x0E, 0x62, 0x35);
            Color onlineRttFg = dark ? new Color(0x6E, 0xE7, 0xB7) : new Color(0x15, 0x80, 0x3D);

            Color scanningBg = dark ? new Color(0x16, 0x2A, 0x45, 220) : new Color(0xE0, 0xEE, 0xFF, 235);
            Color scanningBorder = dark ? new Color(0x38, 0xBD, 0xF8, 210) : new Color(0x35, 0x74, 0xF0, 200);
            Color scanningFg = dark ? new Color(0x93, 0xC5, 0xFD) : new Color(0x1D, 0x4E, 0xD8);

            Color offlineBg = dark ? new Color(0x25, 0x28, 0x2E, 170) : new Color(0xF1, 0xF3, 0xF6, 210);
            Color offlineBorder = dark ? new Color(0x3A, 0x3D, 0x45, 130) : new Color(0xDC, 0xE0, 0xE6, 180);
            Color offlineFg = dark ? new Color(0x6E, 0x76, 0x81) : new Color(0x9C, 0xA3, 0xAF);

            Color pendingBg = dark ? new Color(0x1E, 0x21, 0x27, 150) : new Color(0xF8, 0xFA, 0xFC, 210);
            Color pendingBorder = dark ? new Color(0x33, 0x37, 0x40, 120) : new Color(0xE2, 0xE8, 0xF0, 180);
            Color pendingFg = dark ? new Color(0x8B, 0x94, 0x9E) : new Color(0x64, 0x74, 0x8B);

            Color hoverRing = new Color(0x35, 0x74, 0xF0);
            Color managedDot = dark ? new Color(0x60, 0xA5, 0xFA) : new Color(0x25, 0x63, 0xEB);
            Color portDot = ThemeUtils.getPingColor();

            Rectangle clip = g2.getClipBounds();
            int strideX = cachedTileWidth + TILE_GAP;
            int strideY = TILE_HEIGHT + TILE_GAP;

            for (int v = 0; v < visibleSlotIndices.length; v++) {
                int slot = visibleSlotIndices[v];
                int col = v % cachedCols;
                int row = v / cachedCols;
                int x = PADDING + col * strideX;
                int y = PADDING + row * strideY;

                if (clip != null && !clip.intersects(x, y, cachedTileWidth, TILE_HEIGHT)) {
                    continue;
                }

                HostScanState st = states[slot];
                Color bg;
                Color border;
                Color fg;
                String subText;
                Color subFg;

                switch (st) {
                    case ONLINE -> {
                        bg = onlineBg;
                        border = onlineBorder;
                        fg = onlineFg;
                        int rtt = rtts[slot];
                        subText = rtt <= 0 ? "<1ms" : (rtt + "ms");
                        subFg = onlineRttFg;
                    }
                    case SCANNING -> {
                        bg = scanningBg;
                        border = scanningBorder;
                        fg = scanningFg;
                        subText = "...";
                        subFg = scanningFg;
                    }
                    case OFFLINE -> {
                        bg = offlineBg;
                        border = offlineBorder;
                        fg = offlineFg;
                        subText = "-";
                        subFg = offlineFg;
                    }
                    default -> {
                        bg = pendingBg;
                        border = pendingBorder;
                        fg = pendingFg;
                        subText = "";
                        subFg = pendingFg;
                    }
                }

                RoundRectangle2D.Double rect = new RoundRectangle2D.Double(x, y, cachedTileWidth, TILE_HEIGHT, TILE_ARC, TILE_ARC);
                g2.setColor(bg);
                g2.fill(rect);

                boolean highlighted = (slot == hoveredSlotIndex || slot == selectedSlotIndex);
                g2.setColor(highlighted ? hoverRing : border);
                g2.setStroke(new BasicStroke(highlighted ? 1.6f : 1.0f));
                g2.draw(rect);

                // 右上角：已纳管会话指示圆点
                if (managedSessions[slot] != null) {
                    g2.setColor(managedDot);
                    g2.fillOval(x + cachedTileWidth - 9, y + 4, 5, 5);
                }

                // 左上角：检测到开放运维端口指示微点
                if (openPorts[slot] != null && !openPorts[slot].isEmpty()) {
                    g2.setColor(portDot);
                    g2.fillOval(x + 4, y + 4, 5, 5);
                }

                String hostLabel = "." + (startHost + slot);
                g2.setFont(hostFont);
                g2.setColor(fg);
                int hx = x + (cachedTileWidth - hostFm.stringWidth(hostLabel)) / 2;
                int hy = subText.isEmpty()
                        ? y + (TILE_HEIGHT + hostFm.getAscent() - hostFm.getDescent()) / 2
                        : y + 18;
                g2.drawString(hostLabel, hx, hy);

                if (!subText.isEmpty()) {
                    g2.setFont(rttFont);
                    g2.setColor(subFg);
                    int sx = x + (cachedTileWidth - rttFm.stringWidth(subText)) / 2;
                    g2.drawString(subText, sx, y + 34);
                }
            }
        } finally {
            g2.dispose();
        }
    }

    @Override
    public Dimension getPreferredScrollableViewportSize() {
        return getPreferredSize();
    }

    @Override
    public int getScrollableUnitIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 24;
    }

    @Override
    public int getScrollableBlockIncrement(Rectangle visibleRect, int orientation, int direction) {
        return 96;
    }

    @Override
    public boolean getScrollableTracksViewportWidth() {
        return true;
    }

    @Override
    public boolean getScrollableTracksViewportHeight() {
        return false;
    }
}
