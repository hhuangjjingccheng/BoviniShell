package com.jgl.bovinishell.config;

import java.nio.file.Paths;

/**
 * 全局应用常量类
 * 集中管理项目中使用的所有硬编码字符串和魔法值，提升代码的可维护性。
 */
public class AppConstants {
    /** 默认的中文 (简体) 语言标识 */
    public static final String LANG_ZH_CN = "zh_CN";
    /** 默认的英文 (美国) 语言标识 */
    public static final String LANG_EN_US = "en_US";
    /** resources 目录下的 properties 文件 */
    public static final String RESOURCE_BUNDLE_NAME = "messages";
    /** 默认的文件夹名称，作为应用的根目录分类 */
    public static final String DEFAULT_FOLDER = "default";
    /** SSH 协议默认的连接端口 */
    public static final int DEFAULT_SSH_PORT = 22;
    /** 浅色主题标识 */
    public static final String THEME_LIGHT = "light";
    /** 深色主题标识 */
    public static final String THEME_DARK = "dark";
    /** 主窗口默认初始宽度 */
    public static final int DEFAULT_WINDOW_WIDTH = 1280;
    /** 主窗口默认初始高度  */
    public static final int DEFAULT_WINDOW_HEIGHT = 1020;
    /** 左侧资源管理器默认宽度  */
    public static final int DEFAULT_LEFT_PANEL_WIDTH = 160;
    /** 右侧工具面板（通知 / 同步状态）默认宽度  */
    public static final int DEFAULT_RIGHT_PANEL_WIDTH = 210;
    /** 底部工具窗口（命令编辑器）默认高度  */
    public static final int DEFAULT_BOTTOM_PANEL_HEIGHT = 350;
    /** 主工作区与悬浮卡片标准圆角弧度  */
    public static final int DEFAULT_CARD_ARC = 12;
    /** 通用控件、按钮、输入框、标签页标准圆角弧度 */
    public static final int DEFAULT_COMPONENT_ARC = 8;
    /** 微型控件、头像徽标标准圆角弧度  */
    public static final int DEFAULT_SMALL_ARC = 6;
    /** 顶部工具窗口标题栏与主终端标签页统一基准高度，确保水平分割线对齐 */
    public static final int DEFAULT_HEADER_HEIGHT = 30;
    /** 顶栏默认高度 */
    public static final int DEFAULT_TOP_BAR_HEIGHT = 42;
    /** 参考 IDEA 规范的纤细滚动条宽度 */
    public static final int DEFAULT_SCROLLBAR_WIDTH = 8;
    /** 滚动条滑块最小高度/宽度 */
    public static final int DEFAULT_SCROLLBAR_MIN_THUMB_SIZE = 24;
    /** 应用数据存放的根目录 */
    public static final String APP_DATA_DIR = determineAppDataDir();
    /** SSH 配置相关 */
    public static final String SSH_CONFIG_DIR = Paths.get(System.getProperty("user.home"), ".ssh").toString();
    /** 第三方开源许可证声明完整文本 */
    public static final String THIRD_PARTY_LICENSES = """
BoviniShell NOTICES and Third-Party Licenses

This application is built using several open-source libraries.
We are grateful to the open-source community for their
contributions.

------------------------------------------------------------
1. JavaFX (OpenJFX)
License: GPLv2 with Classpath Exception
Details: This application includes JavaFX modules. JavaFX is
released under the GNU General Public License, version 2, with
the Classpath Exception. The Classpath Exception allows the
library to be linked with independent modules without subjecting
those modules to the GPL.

------------------------------------------------------------
2. JediTerm
License: Apache License 2.0
Copyright (c) JetBrains s.r.o.

Apache License
Version 2.0, January 2004
http://www.apache.org/licenses/

------------------------------------------------------------
3. Apache SSHD
License: Apache License 2.0
Copyright (c) The Apache Software Foundation.

Apache License
Version 2.0, January 2004
http://www.apache.org/licenses/

------------------------------------------------------------
4. Bouncy Castle
License: MIT License
Copyright (c) 2000-2021 The Legion of the Bouncy Castle Inc.
(https://www.bouncycastle.org)

Permission is hereby granted, free of charge, to any person
obtaining a copy of this software and associated documentation
files (the "Software"), to deal in the Software without
restriction, including without limitation the rights to use,
copy, modify, merge, publish, distribute, sublicense, and/or
sell copies of the Software, and to permit persons to whom
the Software is furnished to do so, subject to the following
conditions:

The above copyright notice and this permission notice shall be
included in all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY
KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE
WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR
PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS
OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE,
ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR
THE USE OR OTHER DEALINGS IN THE SOFTWARE.

------------------------------------------------------------
5. Gson / Guice
License: Apache License 2.0
Copyright (c) Google Inc.

Apache License
Version 2.0, January 2004
http://www.apache.org/licenses/

------------------------------------------------------------
6. JNA (Java Native Access)
License: Apache License 2.0 / LGPL 2.1
(Distributed under Apache 2.0 license terms for BoviniShell)

------------------------------------------------------------
7. Logback
License: Eclipse Public License v1.0
Copyright (C) 1999-2022, QOS.ch. All rights reserved.

------------------------------------------------------------
8. PF4J
License: Apache License 2.0
Copyright (c) Decebal Suiu

Apache License
Version 2.0, January 2004
http://www.apache.org/licenses/
""";

    /** 构造一个新的 AppConstants 实例。 */
    private AppConstants() {
        throw new UnsupportedOperationException("This is a utility class and cannot be instantiated");
    }

    /**
     * 根据不同的操作系统，决定合适的数据存储目录。
     * <p>
     * Mac 路径: ~/Library/Application Support/BoviniShell
     * <p>
     * Windows/Linux 路径: ~/.bovinishell
     */
    private static String determineAppDataDir() {
        String os = System.getProperty("os.name", "").toLowerCase();
        String userHome = System.getProperty("user.home");
        if (os.contains("mac")) {
            return Paths.get(userHome, "Library", "Application Support", "BoviniShell").toString();
        } else {
            return Paths.get(userHome, ".bovinishell").toString();
        }
    }
}
