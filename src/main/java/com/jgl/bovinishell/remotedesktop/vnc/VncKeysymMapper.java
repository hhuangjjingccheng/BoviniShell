package com.jgl.bovinishell.remotedesktop.vnc;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;

/**
 * VNC / RFB 协议 X11 Keysym 键位映射与 HiDPI 等比黑边视口逆向坐标映射工具。
 */
public final class VncKeysymMapper {

    public static final int XK_BACKSPACE = 0xFF08;
    public static final int XK_TAB = 0xFF09;
    public static final int XK_RETURN = 0xFF0D;
    public static final int XK_PAUSE = 0xFF13;
    public static final int XK_SCROLL_LOCK = 0xFF14;
    public static final int XK_SYS_REQ = 0xFF15;
    public static final int XK_ESCAPE = 0xFF1B;
    public static final int XK_HOME = 0xFF50;
    public static final int XK_LEFT = 0xFF51;
    public static final int XK_UP = 0xFF52;
    public static final int XK_RIGHT = 0xFF53;
    public static final int XK_DOWN = 0xFF54;
    public static final int XK_PAGE_UP = 0xFF55;
    public static final int XK_PAGE_DOWN = 0xFF56;
    public static final int XK_END = 0xFF57;
    public static final int XK_INSERT = 0xFF63;
    public static final int XK_F1 = 0xFFBE;
    public static final int XK_SHIFT_L = 0xFFE1;
    public static final int XK_SHIFT_R = 0xFFE2;
    public static final int XK_CONTROL_L = 0xFFE3;
    public static final int XK_CONTROL_R = 0xFFE4;
    public static final int XK_CAPS_LOCK = 0xFFE5;
    public static final int XK_META_L = 0xFFE7;
    public static final int XK_ALT_L = 0xFFE9;
    public static final int XK_ALT_R = 0xFFEA;
    public static final int XK_SUPER_L = 0xFFEB;
    public static final int XK_DELETE = 0xFFFF;

    private VncKeysymMapper() {
    }

    /**
     * 将单个字符映射为 RFC 6143 §7.5.4 标准 X11 Keysym（用于锁屏/密码框逐字键入与 keyTyped 兜底）。
     */
    public static int toKeysymForChar(char ch) {
        if (ch == '\n' || ch == '\r') {
            return XK_RETURN;
        }
        if (ch == '\t') {
            return XK_TAB;
        }
        if (ch >= 0x20 && ch <= 0x7E) {
            return ch;
        }
        if (ch >= 0xA0 && ch <= 0xFF) {
            return ch;
        }
        if (ch != KeyEvent.CHAR_UNDEFINED && ch > 0xFF) {
            return 0x01000000 | ch;
        }
        return -1;
    }

    /**
     * 判断字符在标准美式 X11 键盘布局下是否需要配合 Shift 修饰键输入。
     */
    public static boolean requiresShift(char ch) {
        if (ch >= 'A' && ch <= 'Z') {
            return true;
        }
        return "~!@#$%^&*()_+{}|:\"<>?".indexOf(ch) >= 0;
    }

    /**
     * 将 Swing / AWT {@link KeyEvent} 转换为 RFC 6143 §7.5.4 标准 X11 Keysym。
     *
     * @return 对应的 X11 Keysym，无法映射时返回 {@code -1}
     */
    public static int toX11Keysym(KeyEvent event) {
        if (event == null) {
            return -1;
        }
        int keyCode = event.getKeyCode();
        switch (keyCode) {
            case KeyEvent.VK_BACK_SPACE -> {
                return XK_BACKSPACE;
            }
            case KeyEvent.VK_TAB -> {
                return XK_TAB;
            }
            case KeyEvent.VK_ENTER -> {
                return XK_RETURN;
            }
            case KeyEvent.VK_ESCAPE -> {
                return XK_ESCAPE;
            }
            case KeyEvent.VK_DELETE -> {
                return XK_DELETE;
            }
            case KeyEvent.VK_INSERT -> {
                return XK_INSERT;
            }
            case KeyEvent.VK_HOME -> {
                return XK_HOME;
            }
            case KeyEvent.VK_END -> {
                return XK_END;
            }
            case KeyEvent.VK_PAGE_UP -> {
                return XK_PAGE_UP;
            }
            case KeyEvent.VK_PAGE_DOWN -> {
                return XK_PAGE_DOWN;
            }
            case KeyEvent.VK_LEFT -> {
                return XK_LEFT;
            }
            case KeyEvent.VK_UP -> {
                return XK_UP;
            }
            case KeyEvent.VK_RIGHT -> {
                return XK_RIGHT;
            }
            case KeyEvent.VK_DOWN -> {
                return XK_DOWN;
            }
            case KeyEvent.VK_PAUSE -> {
                return XK_PAUSE;
            }
            case KeyEvent.VK_SCROLL_LOCK -> {
                return XK_SCROLL_LOCK;
            }
            case KeyEvent.VK_PRINTSCREEN -> {
                return XK_SYS_REQ;
            }
            case KeyEvent.VK_CAPS_LOCK -> {
                return XK_CAPS_LOCK;
            }
            case KeyEvent.VK_SHIFT -> {
                return event.getKeyLocation() == KeyEvent.KEY_LOCATION_RIGHT ? XK_SHIFT_R : XK_SHIFT_L;
            }
            case KeyEvent.VK_CONTROL -> {
                return event.getKeyLocation() == KeyEvent.KEY_LOCATION_RIGHT ? XK_CONTROL_R : XK_CONTROL_L;
            }
            case KeyEvent.VK_ALT -> {
                return event.getKeyLocation() == KeyEvent.KEY_LOCATION_RIGHT ? XK_ALT_R : XK_ALT_L;
            }
            case KeyEvent.VK_META -> {
                return XK_META_L;
            }
            case KeyEvent.VK_WINDOWS -> {
                return XK_SUPER_L;
            }
            default -> {
                if (keyCode >= KeyEvent.VK_F1 && keyCode <= KeyEvent.VK_F12) {
                    return XK_F1 + (keyCode - KeyEvent.VK_F1);
                }
            }
        }

        char ch = event.getKeyChar();
        if (ch >= 0x20 && ch <= 0x7E) {
            return ch;
        }
        if (ch >= 0xA0 && ch <= 0xFF) {
            return ch;
        }
        if (ch != KeyEvent.CHAR_UNDEFINED && ch > 0xFF) {
            return 0x01000000 | ch;
        }
        // Ctrl+字母组合键时 keyChar 可能为 0x01..0x1A，按未按下 Ctrl 的 ASCII 键符发送配合 XK_CONTROL_L
        if (keyCode >= KeyEvent.VK_A && keyCode <= KeyEvent.VK_Z) {
            return event.isShiftDown() ? keyCode : (keyCode + 32);
        }
        if (keyCode >= KeyEvent.VK_0 && keyCode <= KeyEvent.VK_9) {
            return keyCode;
        }
        return -1;
    }

    /**
     * 计算远端帧缓冲在本地画布内的渲染视口矩形（支持等比缩放留黑边 Fit 模式与 1:1 居中原生模式）。
     */
    public static Rectangle computeViewportRect(
            int canvasWidth,
            int canvasHeight,
            int fbWidth,
            int fbHeight,
            boolean scaleFit
    ) {
        if (canvasWidth <= 0 || canvasHeight <= 0 || fbWidth <= 0 || fbHeight <= 0) {
            return new Rectangle(0, 0, Math.max(1, fbWidth), Math.max(1, fbHeight));
        }
        if (!scaleFit) {
            int x = Math.max(0, (canvasWidth - fbWidth) / 2);
            int y = Math.max(0, (canvasHeight - fbHeight) / 2);
            return new Rectangle(x, y, fbWidth, fbHeight);
        }
        double scale = Math.min((double) canvasWidth / fbWidth, (double) canvasHeight / fbHeight);
        int drawW = Math.max(1, (int) Math.round(fbWidth * scale));
        int drawH = Math.max(1, (int) Math.round(fbHeight * scale));
        int offsetX = (canvasWidth - drawW) / 2;
        int offsetY = (canvasHeight - drawH) / 2;
        return new Rectangle(offsetX, offsetY, drawW, drawH);
    }

    /**
     * 将本地 Swing 画布逻辑像素坐标逆向映射为远端桌面帧缓冲像素坐标，自动裁剪黑边越界坐标。
     */
    public static Point mapCanvasToRemotePoint(
            int canvasX,
            int canvasY,
            Rectangle viewport,
            int fbWidth,
            int fbHeight
    ) {
        if (viewport == null || viewport.width <= 0 || viewport.height <= 0 || fbWidth <= 0 || fbHeight <= 0) {
            return new Point(0, 0);
        }
        double normX = (double) (canvasX - viewport.x) / viewport.width;
        double normY = (double) (canvasY - viewport.y) / viewport.height;
        int rx = Math.clamp((int) Math.floor(normX * fbWidth), 0, fbWidth - 1);
        int ry = Math.clamp((int) Math.floor(normY * fbHeight), 0, fbHeight - 1);
        return new Point(rx, ry);
    }
}
