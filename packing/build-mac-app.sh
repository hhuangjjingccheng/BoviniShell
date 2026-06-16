#!/bin/bash
# 自动打包脚本 - 生成可执行的 Fat JAR 和 macOS 原生 dmg 安装包

# 切换到项目根目录，以便脚本可以在任何地方运行
cd "$(dirname "$0")/.."

echo "=== 1. 开始构建包含所有依赖的超级 JAR 包 (Fat JAR) ==="
./mvnw clean package -DskipTests

echo ""
echo "=== 2. 使用 JPackage 构建 macOS 原生 dmg 安装包 ==="
# 清理旧的打包目录
rm -rf target/dmg
mkdir -p target/dmg

# 准备 jpackage 的输入目录，避免把整个 target 文件夹打包进去
rm -rf target/jpackage-input
mkdir -p target/jpackage-input
cp target/MobaxtermFX-1.0.0-fat.jar target/jpackage-input/

# 运行 jpackage
jpackage \
  --type dmg \
  --dest target/dmg \
  --input target/jpackage-input \
  --name "MobaxtermFX" \
  --main-jar MobaxtermFX-1.0.0-fat.jar \
  --main-class com.jgl.mobaxtermfx.Launcher \
  --mac-package-name "MobaxtermFX" \
  --app-version 1.0.0 \
  --vendor "JGL"

echo ""
echo "=== 🎉 打包完成！==="
echo "1. 独立可执行 JAR 包位置: target/MobaxtermFX-1.0.0-fat.jar"
echo "   您可以直接通过命令运行它: java -jar target/MobaxtermFX-1.0.0-fat.jar"
echo ""
echo "2. Mac 原生安装包 (dmg) 位置: target/dmg/MobaxtermFX-1.0.0.dmg"
echo "   双击该 dmg 即可像普通软件一样拖拽安装到 Applications 文件夹！"
