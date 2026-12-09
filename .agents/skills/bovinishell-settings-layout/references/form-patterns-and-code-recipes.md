# 设置中心表单代码配方与对齐验收红线

本文档提供在 `ui/dialog/settings/` 中编写新设置面板的标准 Java 代码模板，以及 `SettingsFormAlignmentVisualTest` 与 `SettingsDialogResizeTest` 校验的精确几何红线。

---

## 1. 标准 `SettingsSection` 骨架模板

新设置页面统一采用 **2 列 `GridBagLayout` + 底部 `Box.createGlue()` 吸收多余高度**（或外包 `BorderLayout.NORTH`），外层 `EmptyBorder(12, 16, 16, 16)` 且所有容器保持透明（`setOpaque(false)`）：

```java
public class ExampleSettingsPanel extends JPanel implements SettingsSection {
    public static final String CARD_KEY = "card_example";
    private static final float LABEL_FONT_SIZE = 12.5f;
    private static final int STANDARD_LABEL_WIDTH = 130;
    private static final int STANDARD_FIELD_WIDTH = 320;

    public ExampleSettingsPanel() {
        setLayout(new BorderLayout());
        setOpaque(false);
        add(createComponent(), BorderLayout.CENTER);
    }

    @Override
    public String getCardKey() {
        return CARD_KEY;
    }

    @Override
    public JComponent createComponent() {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.anchor = GridBagConstraints.WEST;

        // 1. 分组标题分隔线（跨 2 列，水平撑满）
        gbc.gridx = 0;
        gbc.gridy = 0;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 0, 8, 0); // 非首组使用 Insets(18, 0, 8, 0)
        form.add(new TitledSeparator("分组标题"), gbc);

        // 2. 标准表单行（第 0 列 130px 标签 + 第 1 列 320px 控件）
        gbc.gridy = 1;
        gbc.gridwidth = 1;
        gbc.fill = GridBagConstraints.NONE;
        gbc.weightx = 0;
        gbc.insets = new Insets(6, 0, 6, 12);
        form.add(createFormLabel("选项名称:"), gbc);

        gbc.gridx = 1;
        DropdownSelectButton<String> selector = new DropdownSelectButton<>(new String[]{"Option A", "Option B"});
        selector.setPreferredSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selector.setMinimumSize(new Dimension(STANDARD_FIELD_WIDTH, 30));
        selector.setPopupDirection(DropdownSelectButton.PopupDirection.DOWN);
        form.add(selector, gbc);

        // 3. 底部弹性胶水：吸收多余垂直高度，避免表单被 GridBagLayout 垂直居中
        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        form.add(Box.createGlue(), gbc);

        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setOpaque(false);
        wrapper.setBorder(new EmptyBorder(12, 16, 16, 16));
        wrapper.add(form, BorderLayout.CENTER);
        return wrapper;
    }

    private JLabel createFormLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FontUtils.getUIFont(Font.PLAIN, LABEL_FONT_SIZE));
        label.setPreferredSize(new Dimension(STANDARD_LABEL_WIDTH, 30));
        label.setMinimumSize(new Dimension(STANDARD_LABEL_WIDTH, 30));
        return label;
    }
}
```

---

## 2. 高频复合控件标准配方

### 2.1 带单位或自定义内联输入的下拉框 (`320 × 30px`)
参考 `TerminalConnectionSettingsPanel` 的「连接超时 / 空闲超时」行：
- **纯后缀单位**：`dropdown.setTrailingUnit("秒")` 或 `dropdown.setTrailingUnitExtractor(...)`。
- **选中「自定义」时展开尾部数字框**：使用 `BorderLayout(8, 0)` 容器锁定 `320 × 30px`；`DropdownSelectButton` 放 `CENTER`，`customBox`（`72 × 30px` `JTextField` + 单位 `JLabel`）放 `EAST`，非自定义时 `customBox.setVisible(false)`，整体右边缘永远锁定在 `320px`。

### 2.2 文件路径 + 浏览 / 清除双按钮复合行 (`320 × 30px`)
参考 `SettingsDialog.createAreaWallpapersPanel()`：
```java
JPanel row = new JPanel(new BorderLayout(6, 0));
row.setOpaque(false);
row.setPreferredSize(new Dimension(320, 30));
row.setMinimumSize(new Dimension(320, 30));
row.setMaximumSize(new Dimension(320, 30));

JTextField pathField = new JTextField();
pathField.setPreferredSize(new Dimension(180, 30));
pathField.setMinimumSize(new Dimension(100, 30));
pathField.putClientProperty(FlatClientProperties.STYLE, "arc: 6; margin: 2,6,2,6;");
pathField.setFont(FontUtils.getUIFont(Font.PLAIN, 12.5f));

// 右侧双按钮等宽容器：64 + 6 + 64 = 134px；高度严格 30px 与左侧输入框平齐
JPanel btns = new JPanel(new GridLayout(1, 2, 6, 0));
btns.setOpaque(false);
btns.setPreferredSize(new Dimension(134, 30));
btns.setMinimumSize(new Dimension(134, 30));
btns.setMaximumSize(new Dimension(134, 30));
// 每个按钮: 64x30, font 12pt, style "arc: 6; margin: 2,6,2,6;", focusable=false

row.add(pathField, BorderLayout.CENTER);
row.add(btns, BorderLayout.EAST);
```

### 2.3 满宽居中百分比滑块 (`320 × 30px`)
```java
JSlider slider = new JSlider(0, 100, 100);
slider.setUI(new AlignedSliderUI(true)); // 消除两侧 thumb 缩进，正中绘制百分比文字
slider.setOpaque(false);
slider.setPreferredSize(new Dimension(320, 30));
slider.setMinimumSize(new Dimension(320, 30));
slider.setMaximumSize(new Dimension(320, 30));
```

### 2.4 拾色器 + Hex + R/G/B 微调框颜色行 (`320 × 26px`)
- 行容器：`BorderLayout(8, 0)`，锁定 `320 × 26px`（`preferred` / `minimum` / `maximum` 均设为 `320 × 26`）。
- 左侧 `WEST`：`26 × 26px` 自绘圆角色块按钮（4px 圆角 + 内白高光 `#FFFFFF2D` + 外暗边 `#00000050`）+ `6px` 间距 + `64 × 26px` 居中粗体 `12pt` `#RRGGBB` 标签。
- 右侧 `CENTER`/`EAST`：3 个 `createRgbSpinner`（`0~255`、`font = 11.5pt`、居中文本、FlatLaf 样式 `"buttonStyle: standard; buttonSeparatorWidth: 1; arc: 6;"`），**高度必须严格等于色块的 `26px`**，最后一个 B Spinner 的右边缘精确贴合 `320px` 右对齐基线。

### 2.5 辅助说明文字 (`11.5pt`)
- 置于关联控件下一行（上方 `insets.top = 0` 或 `2`），字号 `11.5pt Plain`，颜色 `UIManager.getColor("Label.disabledForeground")`。

---

## 3. 自动化对齐与缩放红线清单

以下断言由 `SettingsFormAlignmentVisualTest` 与 `SettingsDialogResizeTest` 持续守护，任何布局重构均不得破坏：

| 检查项 | 断言规则 |
| :--- | :--- |
| **左边缘绝对对齐** | 同一表单内所有下拉框、输入框、滑块、`colorBtn`、复合行容器的窗口绝对 X 坐标必须完全相等（`0px` 误差） |
| **右边缘绝对对齐** | 所有 `320px` 标准控件、路径行最右 `clearBtn`、`AlignedSliderUI` 滑块、RGB 行最右 `blueSpinner` 的 `x + width` 必须与下拉框 `x + 320` 完全一致 |
| **同行高度绝对一致** | 路径行输入框与「浏览/清除」按钮必须同为 `30px`；RGB 行色块与 R/G/B 三个 `JSpinner` 必须同为 `26px` |
| **最小窗口尺寸不溢出** | 在 `760 × 480` 最小尺寸下：左侧 `220px` + 右侧有效宽度 `540px`（减去左右内边距 `32px` 与滚条约 `10px` 剩 `~498px`），`130px 标签 + 12px 间距 + 320px 控件 = 462px <= 498px`，确保**永不出现横向滚动条或右边缘裁切** |
| **FlatLaf 点号样式语法** | 所有 `FlatClientProperties.STYLE` 字符串严格使用点号语法（如 `default.borderWidth: 1;`），严禁驼峰命名 |
