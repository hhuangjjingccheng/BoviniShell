package com.jgl.bovinishell.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("TerminalConfig 选区属性扩展与委托持久化测试")
class TerminalConfigSelectionTest {

    @Test
    @DisplayName("测试默认属性与合法范围约束")
    void testDefaultsAndValidation() {
        TerminalConfig config = new TerminalConfig();
        assertEquals("AUTO", config.getSelectionMode());
        assertEquals("#2555A0", config.getSelectionColor());
        assertEquals(0.65f, config.getSelectionOpacity(), 0.001f);
        assertEquals("", config.getSelectionForegroundColor());

        // 验证透明度范围约束 [0.05f, 1.0f]
        config.setSelectionOpacity(0.01f);
        assertEquals(0.65f, config.getSelectionOpacity(), 0.001f); // 越界回退默认

        config.setSelectionOpacity(1.5f);
        assertEquals(0.65f, config.getSelectionOpacity(), 0.001f); // 越界回退默认

        config.setSelectionOpacity(0.42f);
        assertEquals(0.42f, config.getSelectionOpacity(), 0.001f); // 合法范围

        // 验证空串保护
        config.setSelectionMode(null);
        assertEquals("AUTO", config.getSelectionMode());

        config.setSelectionColor("");
        assertEquals("#2555A0", config.getSelectionColor());
    }

    @Test
    @DisplayName("测试 equals 与 hashCode 比较")
    void testEqualsAndHashCode() {
        TerminalConfig c1 = new TerminalConfig();
        c1.setSelectionMode("CUSTOM");
        c1.setSelectionColor("#3574F0");
        c1.setSelectionOpacity(0.45f);
        c1.setSelectionForegroundColor("#FFFFFF");

        TerminalConfig c2 = new TerminalConfig();
        c2.setSelectionMode("CUSTOM");
        c2.setSelectionColor("#3574F0");
        c2.setSelectionOpacity(0.45f);
        c2.setSelectionForegroundColor("#FFFFFF");

        assertEquals(c1, c2);
        assertEquals(c1.hashCode(), c2.hashCode());
        assertTrue(c1.toString().contains("selectionMode='CUSTOM'"));
    }

    @Test
    @DisplayName("测试 AppConfig 委托属性与持久化存取")
    void testAppConfigDelegation() {
        AppConfig appConfig = com.jgl.bovinishell.core.AppContext.getService(com.jgl.bovinishell.repository.ConfigRepository.class).loadConfig();
        appConfig.setTerminalSelectionMode("IDEA_BLUE");
        appConfig.setTerminalSelectionColor("#123456");
        appConfig.setTerminalSelectionOpacity(0.75f);
        appConfig.setTerminalSelectionForegroundColor("#FEFEFE");

        assertEquals("IDEA_BLUE", appConfig.getTerminalSelectionMode());
        assertEquals("#123456", appConfig.getTerminalSelectionColor());
        assertEquals(0.75f, appConfig.getTerminalSelectionOpacity(), 0.001f);
        assertEquals("#FEFEFE", appConfig.getTerminalSelectionForegroundColor());
    }
}
