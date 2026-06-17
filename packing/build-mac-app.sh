#!/bin/bash
# 自动打包脚本 - 生成可执行的 Fat JAR 和 macOS 原生 dmg 安装包

# 切换到项目根目录，以便脚本可以在任何地方运行
cd "$(dirname "$0")/.." || exit 1

echo "=== 1. 开始构建包含所有依赖的超级 JAR 包 (Fat JAR) ==="
./mvnw clean package -DskipTests

echo ""
echo "=== 2. 使用 JPackage 构建 macOS 原生 pkg 安装包 ==="
# 清理旧的打包目录
rm -rf target/pkg
mkdir -p target/pkg

# 准备 jpackage 的输入目录，避免把整个 target 文件夹打包进去
rm -rf target/jpackage-input
mkdir -p target/jpackage-input
cp target/FXShell-1.0.0-fat.jar target/jpackage-input/

# 运行 jpackage
jpackage \
  --type pkg \
  --dest target/pkg \
  --input target/jpackage-input \
  --icon src/main/resources/icon/app/fxshell.icns \
  --name "FXShell" \
  --main-jar FXShell-1.0.0-fat.jar \
  --main-class com.jgl.fxshell.Launcher \
  --mac-package-name "FXShell" \
  --app-version 1.0.0 \
  --vendor "JGL"

echo ""
echo "=== 🎉 打包完成！==="
echo "1. 独立可执行 JAR 包位置: target/FXShell-1.0.0-fat.jar"
echo "   您可以直接通过命令运行它: java -jar target/FXShell-1.0.0-fat.jar"
echo ""
echo "2. Mac 原生安装包 (pkg) 位置: target/pkg/FXShell-1.0.0.pkg"
echo "   双击该 pkg 即可按照安装引导程序将其安装到系统中！"
