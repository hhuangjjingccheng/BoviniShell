package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.config.AppIcons;
import com.jgl.bovinishell.ui.AvatarIcon;
import com.jgl.bovinishell.ui.syntax.ShellLexer;
import com.jgl.bovinishell.ui.syntax.ShellSyntaxTheme;
import com.jgl.bovinishell.ui.syntax.ShellToken;
import com.jgl.bovinishell.ui.syntax.ShellTokenType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Shell 语法高亮词法器、代码格式化器与通用工具类全覆盖测试")
public class ShellSyntaxAndFormatterTest {

    @Test
    @DisplayName("验证 ShellLexer 对注释、关键字、内置命令、字符串、变量、数字与操作符的精准分词")
    void testShellLexerTokenization() {
        String script = """
                #!/bin/bash
                # deploy script
                function deploy_app() {
                    local port=8080
                    echo "Starting on ${port} and $HOME"
                    if [ "$port" -gt 1024 ]; then
                        docker ps | grep 'app'
                    fi
                }
                """;
        List<ShellToken> tokens = ShellLexer.tokenize(script);
        assertFalse(tokens.isEmpty());
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == ShellTokenType.COMMENT), "应识别 Shebang 与注释");
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == ShellTokenType.KEYWORD), "应识别 function/if/then/fi/local 等关键字");
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == ShellTokenType.BUILTIN), "应识别 echo/docker/grep 等内置与常用命令");
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == ShellTokenType.STRING), "应识别单双引号字符串");
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == ShellTokenType.VARIABLE), "应识别 ${port} 与 $HOME 变量");
        assertTrue(tokens.stream().anyMatch(t -> t.getType() == ShellTokenType.NUMBER), "应识别数字字面量");

        assertTrue(ShellLexer.tokenize("").isEmpty());
        assertTrue(ShellLexer.tokenize(null).isEmpty());
    }

    @Test
    @DisplayName("验证 ShellSyntaxTheme 在深色与浅色模式下均为全部 TokenType 提供有效颜色")
    void testShellSyntaxThemeColors() {
        for (ShellTokenType type : ShellTokenType.values()) {
            assertNotNull(ShellSyntaxTheme.getColor(type, true), "Dark 主题下应定义颜色: " + type);
            assertNotNull(ShellSyntaxTheme.getColor(type, false), "Light 主题下应定义颜色: " + type);
        }
        assertNull(ShellSyntaxTheme.getColor(null, true));
    }

    @Test
    @DisplayName("验证 ShellCodeFormatter 内置格式化引擎对条件分支、循环、case 与 heredoc 的规范缩进")
    void testShellCodeFormatterInternalEngine() {
        String messy = """
                if [ -f /tmp/a ]; then
                echo "exists"
                for i in 1 2 3; do
                echo $i
                done
                fi
                """;
        String formatted = ShellCodeFormatter.formatWithInternalEngine(messy);
        assertNotNull(formatted);
        assertTrue(formatted.contains("    echo \"exists\""), "if 内部语句应缩进 4 空格");
        assertTrue(formatted.contains("        echo $i"), "嵌套 for 循环内部应缩进 8 空格");
    }

    @Test
    @DisplayName("验证 ShellCodeFormatter 内置引擎对单行复合 Shell 命令的安全多行展开与缩进")
    void testShellCodeFormatterExpandsDenseSingleLineCommand() {
        String dense = "[ \"$(id -u)\" -eq 0 ] && SUDO=\"\" || SUDO=\"sudo -n\"; i=0; while true; do OUT=$($SUDO dpkg --configure -a 2>&1) && break; case \"$OUT\" in *lock*) i=$((i+1)); echo \"wait\"; sleep 5 ;; *) echo \"$OUT\"; exit 1 ;; esac; done && echo \"done\"";
        String formatted = ShellCodeFormatter.formatWithInternalEngine(dense);
        assertNotNull(formatted);
        long lineCount = formatted.lines().count();
        assertTrue(lineCount >= 8, "密集单行复合命令应被展开为清晰的多行结构，当前行数: " + lineCount);
        assertTrue(formatted.contains("while true; do"), "while 循环头应保持完整规范");
        assertTrue(formatted.contains("    case \"$OUT\" in"), "while 内部 case 语句应缩进 4 空格");
        assertTrue(formatted.contains("        *lock*)"), "case 分支模式应缩进 8 空格");
        assertTrue(formatted.contains("esac"), "case 结束符应正确闭合");
        assertTrue(formatted.contains("done &&"), "循环结束后逻辑衔接应保持完整");
    }

    @Test
    @DisplayName("验证 JavaEnvUtils 版本号解析与当前 JVM 环境探测")
    void testJavaEnvUtilsParsingAndCurrentJvm() {
        assertEquals(21, JavaEnvUtils.parseMajorVersion("21.0.10"));
        assertEquals(17, JavaEnvUtils.parseMajorVersion("17.0.8+7"));
        assertEquals(8, JavaEnvUtils.parseMajorVersion("1.8.0_392"));
        assertEquals(0, JavaEnvUtils.parseMajorVersion(""));
        assertEquals(0, JavaEnvUtils.parseMajorVersion(null));

        JavaEnvUtils.JavaEnvInfo current = JavaEnvUtils.getCurrentJvmInfo();
        assertNotNull(current);
        assertTrue(current.getMajorVersion() >= 21, "当前运行环境应为 Java 21+");
        assertTrue(current.isValid());
    }

    @Test
    @DisplayName("验证 MergedResourceBundle 代理查询与缺失键异常契约")
    void testMergedResourceBundle() {
        ResourceBundle base = new ListResourceBundle() {
            @Override
            protected Object[][] getContents() {
                return new Object[][]{{"k1", "v1"}, {"k2", "v2"}};
            }
        };
        MergedResourceBundle merged = new MergedResourceBundle(base);
        assertEquals("v1", merged.getString("k1"));
        assertTrue(merged.containsKey("k2"));
        assertThrows(MissingResourceException.class, () -> merged.getString("missing_key"));
    }

    @Test
    @DisplayName("验证 RotatedIcon 与 AvatarIcon 离屏绘制与尺寸计算")
    void testRotatedIconAndAvatarIconRendering() {
        AvatarIcon avatar = new AvatarIcon("HY", new Color(0x35, 0x74, 0xF0), 20);
        avatar.warmup();
        assertEquals(20, avatar.getIconWidth());
        assertEquals(20, avatar.getIconHeight());

        RotatedIcon rotated90 = new RotatedIcon(IconUtils.getIcon(AppIcons.FOLDER, 16, 12), 90);
        assertEquals(12, rotated90.getIconWidth(), "旋转 90 度后宽高应互换");
        assertEquals(16, rotated90.getIconHeight());

        RotatedIcon fixed = new RotatedIcon(avatar, 45, 24);
        assertEquals(24, fixed.getIconWidth());
        assertEquals(24, fixed.getIconHeight());

        BufferedImage canvas = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = canvas.createGraphics();
        try {
            assertDoesNotThrow(() -> {
                avatar.paintIcon(null, g2, 2, 2);
                rotated90.paintIcon(null, g2, 4, 4);
                fixed.paintIcon(null, g2, 4, 4);
            });
        } finally {
            g2.dispose();
            canvas.flush();
        }
    }
}
