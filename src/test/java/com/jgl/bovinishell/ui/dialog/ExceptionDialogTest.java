package com.jgl.bovinishell.ui.dialog;

import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingConstants;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 全局异常弹窗 (ExceptionDialog) 标题栏对齐、通栏上下分割线及主题刷新单元测试。
 */
public class ExceptionDialogTest {

    @Test
    @DisplayName("验证 ExceptionDialog 采用标准 DialogTitleBarPanel 与通栏上下分割线且无外层缩进偏移")
    void testTitleBarAndFullWidthSeparators() {
        if (GraphicsEnvironment.isHeadless()) {
            return;
        }

        ServerException ex = new ServerException(
                ErrorCode.SERVER_SSH_AUTH_FAILED,
                "SSH 连接建立失败: SSH 认证失败，请检查凭据。"
        );
        ExceptionDialog dialog = new ExceptionDialog(null, ex);
        try {
            dialog.validate();
            dialog.doLayout();
            Container contentPane = dialog.getContentPane();
            contentPane.doLayout();

            // 1. contentPane 不得自带外层 EmptyBorder，避免把顶栏与底栏分割线挤入内缩边距
            if (contentPane instanceof JComponent jc && jc.getBorder() != null) {
                Insets insets = jc.getBorder().getBorderInsets(jc);
                assertEquals(new Insets(0, 0, 0, 0), insets,
                        "contentPane 外层不应存在导致标题下沉或分割线断边的边距");
            }
            assertTrue(contentPane.getLayout() instanceof BorderLayout);
            BorderLayout bl = (BorderLayout) contentPane.getLayout();
            assertEquals(0, bl.getHgap(), "contentPane BorderLayout 水平间距应为 0");
            assertEquals(0, bl.getVgap(), "contentPane BorderLayout 垂直间距应为 0");

            // 2. 顶部标准标题栏：仅存在 1 个，贴顶全宽、34px 高度、垂直居中且标题同步
            List<DialogTitleBarPanel> titleBars = findComponents(contentPane, DialogTitleBarPanel.class);
            assertEquals(1, titleBars.size(), "应仅挂载一个标准 DialogTitleBarPanel");

            DialogTitleBarPanel titleBar = dialog.getTitleBarPanel();
            assertNotNull(titleBar);
            assertEquals(titleBar, bl.getLayoutComponent(BorderLayout.NORTH));
            assertEquals(0, titleBar.getX(), "标题栏应左贴边铺满，保证顶部分割线通栏显示");
            assertEquals(0, titleBar.getY(), "标题栏应紧贴窗口顶部 y=0，保证标题与红绿灯垂直居中对齐");
            assertEquals(contentPane.getWidth(), titleBar.getWidth(), "标题栏及顶部分割线宽度应与窗口内容区一致");
            assertEquals(DialogTitleBarPanel.DEFAULT_HEIGHT, titleBar.getHeight(), "标题栏高度应为标准 34px");
            assertEquals("BoviniShell - " + ex.getCategory().getDisplayName(), titleBar.getTitleLabel().getText());
            assertEquals(SwingConstants.CENTER, titleBar.getTitleLabel().getVerticalAlignment());
            assertTrue(titleBar.getBorder() instanceof CompoundBorder, "标题栏应包含通栏底部分割线与内边距");

            // 3. 底部操作栏：贴底全宽并包含 1px 顶部分割线
            JPanel bottomBar = dialog.getBottomBar();
            assertNotNull(bottomBar);
            assertEquals(bottomBar, bl.getLayoutComponent(BorderLayout.SOUTH));
            assertEquals(0, bottomBar.getX(), "底栏应左贴边铺满，保证底部分割线通栏显示");
            assertEquals(contentPane.getWidth(), bottomBar.getWidth(), "底栏及底部分割线宽度应与窗口内容区一致");
            assertTrue(bottomBar.getBorder() instanceof CompoundBorder, "底栏应使用 CompoundBorder 包裹 1px 顶部分割线");
            Border outerBottomBorder = ((CompoundBorder) bottomBar.getBorder()).getOutsideBorder();
            Insets sepInsets = outerBottomBorder.getBorderInsets(bottomBar);
            assertEquals(new Insets(1, 0, 0, 0), sepInsets, "底栏外层边框应为 1px 通栏顶部分割线");

            // 4. 校验动态更新标题同步至标题栏
            dialog.setTitle("BoviniShell - Custom Error");
            assertEquals("BoviniShell - Custom Error", titleBar.getTitleLabel().getText());

            // 5. 校验只读文本区与滚动面板透明通透（兼容壁纸毛玻璃）
            List<JScrollPane> scrollPanes = findComponents(contentPane, JScrollPane.class);
            assertFalse(scrollPanes.isEmpty());
            for (JScrollPane sp : scrollPanes) {
                assertFalse(sp.isOpaque());
                assertFalse(sp.getViewport().isOpaque());
            }
            List<JTextArea> textAreas = findComponents(contentPane, JTextArea.class);
            assertFalse(textAreas.isEmpty());
            for (JTextArea ta : textAreas) {
                assertFalse(ta.isOpaque());
            }

            // 6. 校验实时主题刷新接口安全可执行
            dialog.refreshTheme();
        } finally {
            dialog.dispose();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends Component> List<T> findComponents(Container container, Class<T> clazz) {
        List<T> result = new ArrayList<>();
        if (container == null) {
            return result;
        }
        for (Component c : container.getComponents()) {
            if (clazz.isInstance(c)) {
                result.add((T) c);
            }
            if (c instanceof Container child) {
                result.addAll(findComponents(child, clazz));
            }
        }
        return result;
    }
}
