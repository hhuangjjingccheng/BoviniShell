#!/usr/bin/env bash
# ==============================================================================
# BoviniShell 版本发布与自动升级测试辅助脚本
# 功能：
#   1. 本地无头全量单测 + Fat JAR 打包预检（与 .github/workflows/ci.yml 保持一致）
#   2. 可选同步更新 pom.xml 版本号并提交推送
#   3. 创建并推送 vX.Y.Z 正式标签，触发 GitHub Actions (build-release.yml) 多平台发版
#   4. 支持 --dry-run 演练、--clear-cache 清理本地更新缓存、--rollback 撤回测试标签
# ==============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
cd "${ROOT_DIR}"

REPO_SLUG="hhuangjjingccheng/BoviniShell"
ACTIONS_URL="https://github.com/${REPO_SLUG}/actions"
RELEASES_URL="https://github.com/${REPO_SLUG}/releases"

# 默认选项
APP_VERSION=""
DRY_RUN=false
SKIP_TESTS=false
NO_BUMP_POM=false
AUTO_YES=false
CLEAR_CACHE=false
ROLLBACK_MODE=false

print_usage() {
    cat <<'EOF'
用法:
  ./packing/release.sh <版本号> [选项]
  ./packing/release.sh --rollback <版本号> [选项]
  ./packing/release.sh --clear-cache

示例:
  ./packing/release.sh 1.0.1                   # 完整发布 v1.0.1（预检 -> 改 pom.xml -> 推送分支与 Tag）
  ./packing/release.sh v1.0.1 --dry-run        # 仅演练输出将要执行的步骤，不做任何实际变更
  ./packing/release.sh 1.0.1 --skip-tests      # 跳过本地单元测试，仅校验打包并发布
  ./packing/release.sh 1.0.1 --no-bump-pom     # 不修改 pom.xml，直接对当前提交打 Tag 发布
  ./packing/release.sh --rollback 1.0.1        # 撤回本地与远端 v1.0.1 标签（用于测试后清理）
  ./packing/release.sh --clear-cache           # 仅清理本机 updates 自动更新下载缓存目录

选项:
  --dry-run        演练模式：打印执行计划与命令，不修改文件、不提交、不推送
  --skip-tests     跳过无头单元测试（仍会校验 Fat JAR 打包）
  --no-bump-pom    不更新和提交 pom.xml 版本号（CI 构建时仍会自动写入 Tag 版本到 MANIFEST.MF）
  --clear-cache    清理本机自动更新缓存目录（便于重复测试下载与校验流程）
  --rollback       撤回指定版本的本地与远端 Git Tag（如已安装 gh CLI 会提示是否同步删除 Release）
  -y, --yes        跳过交互式确认提示
  -h, --help       显示本帮助信息
EOF
}

log_info() {
    echo "[INFO] $*"
}

log_warn() {
    echo "[WARN] $*" >&2
}

log_err() {
    echo "[ERROR] $*" >&2
}

confirm() {
    local prompt="$1"
    if [[ "${AUTO_YES}" == "true" ]]; then
        return 0
    fi
    local answer=""
    read -r -p "${prompt} [y/N]: " answer
    [[ "${answer}" =~ ^[Yy]([Ee][Ss])?$ ]]
}

resolve_updates_dir() {
    local os_name
    os_name="$(uname -s)"
    case "${os_name}" in
        Darwin*)
            echo "${HOME}/Library/Application Support/BoviniShell/updates"
            ;;
        MINGW*|MSYS*|CYGWIN*)
            if [[ -n "${APPDATA:-}" ]]; then
                echo "${APPDATA}/BoviniShell/updates"
            else
                echo "${HOME}/AppData/Roaming/BoviniShell/updates"
            fi
            ;;
        *)
            echo "${HOME}/.config/BoviniShell/updates"
            ;;
    esac
}

clear_update_cache() {
    local updates_dir
    updates_dir="$(resolve_updates_dir)"
    if [[ ! -d "${updates_dir}" ]]; then
        log_info "本地更新缓存目录不存在，无需清理: ${updates_dir}"
        return 0
    fi

    if [[ "${DRY_RUN}" == "true" ]]; then
        log_info "[DRY-RUN] 将清理本地更新缓存目录: ${updates_dir}"
        return 0
    fi

    log_info "清理本地更新缓存目录: ${updates_dir}"
    rm -rf "${updates_dir:?}"/*
    log_info "本地更新缓存已清空。"
}

run_cmd() {
    if [[ "${DRY_RUN}" == "true" ]]; then
        echo "[DRY-RUN] $*"
    else
        echo "+ $*"
        "$@"
    fi
}

# 解析参数
while [[ $# -gt 0 ]]; do
    case "$1" in
        --dry-run)
            DRY_RUN=true
            shift
            ;;
        --skip-tests)
            SKIP_TESTS=true
            shift
            ;;
        --no-bump-pom)
            NO_BUMP_POM=true
            shift
            ;;
        --clear-cache)
            CLEAR_CACHE=true
            shift
            ;;
        --rollback)
            ROLLBACK_MODE=true
            shift
            ;;
        -y|--yes)
            AUTO_YES=true
            shift
            ;;
        -h|--help)
            print_usage
            exit 0
            ;;
        -*)
            log_err "未知选项: $1"
            print_usage
            exit 1
            ;;
        *)
            if [[ -n "${APP_VERSION}" ]]; then
                log_err "多余的位置参数: $1（版本号已指定为 ${APP_VERSION}）"
                exit 1
            fi
            APP_VERSION="$1"
            shift
            ;;
    esac
done

# 仅清理缓存模式
if [[ "${CLEAR_CACHE}" == "true" && -z "${APP_VERSION}" && "${ROLLBACK_MODE}" == "false" ]]; then
    clear_update_cache
    exit 0
fi

if [[ -z "${APP_VERSION}" ]]; then
    log_err "请指定要发布的版本号，例如: ./packing/release.sh 1.0.1"
    echo ""
    print_usage
    exit 1
fi

# 规范化版本号与 Tag 名
APP_VERSION="${APP_VERSION#v}"
APP_VERSION="${APP_VERSION#V}"
if [[ ! "${APP_VERSION}" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$ ]]; then
    log_err "版本号格式非法: '${APP_VERSION}'，请使用 SemVer 格式（例如 1.0.1）"
    exit 1
fi
TAG="v${APP_VERSION}"

# 校验 Git 环境
if ! git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    log_err "当前目录不是有效的 Git 仓库: ${ROOT_DIR}"
    exit 1
fi

# 撤回测试标签模式
if [[ "${ROLLBACK_MODE}" == "true" ]]; then
    echo "============================================================"
    echo " BoviniShell 测试发布标签撤回: ${TAG}"
    echo "============================================================"
    if ! confirm "确认删除本地与远端标签 ${TAG}？"; then
        log_info "已取消操作。"
        exit 0
    fi

    if git rev-parse -q --verify "refs/tags/${TAG}" >/dev/null; then
        run_cmd git tag -d "${TAG}"
    else
        log_info "本地不存在标签 ${TAG}，跳过本地删除。"
    fi

    REMOTE_TAG_MATCH="$(git ls-remote --tags origin "refs/tags/${TAG}")"
    if [[ -n "${REMOTE_TAG_MATCH}" ]]; then
        run_cmd git push origin ":refs/tags/${TAG}"
    else
        log_info "远端 origin 不存在标签 ${TAG}，跳过远端删除。"
    fi

    if command -v gh >/dev/null 2>&1; then
        if confirm "检测到已安装 GitHub CLI (gh)，是否同步删除 GitHub Release ${TAG}？"; then
            run_cmd gh release delete "${TAG}" --yes
        fi
    else
        log_warn "请记得前往 GitHub 网页端手动删除 Release（如已生成）: ${RELEASES_URL}/tag/${TAG}"
    fi

    if [[ "${CLEAR_CACHE}" == "true" ]]; then
        clear_update_cache
    fi
    log_info "撤回流程完成。"
    exit 0
fi

# 正式发布预检
CURRENT_BRANCH="$(git rev-parse --abbrev-ref HEAD)"
if [[ "${CURRENT_BRANCH}" == "HEAD" ]]; then
    log_err "当前处于 Detached HEAD 状态，请先切换到目标分支后再发布。"
    exit 1
fi

if [[ -n "$(git status --porcelain)" ]]; then
    if [[ "${DRY_RUN}" == "true" ]]; then
        log_warn "[DRY-RUN] Git 工作区存在未提交改动（正式发布前请先 commit 或 stash）："
        git status --short
    else
        log_err "Git 工作区存在未提交改动，请先 commit 或 stash 后再执行发版："
        git status --short
        exit 1
    fi
fi

if [[ "${APP_VERSION}" == *-* ]]; then
    log_warn "检测到版本号 '${APP_VERSION}' 包含 '-' 后缀！"
    log_warn "build-release.yml 会将其标记为 Pre-release，而客户端 /releases/latest 会忽略 Pre-release，无法触发自动升级！"
    if ! confirm "确认仍要发布预发布版本 ${TAG}？"; then
        log_info "已取消发布。"
        exit 0
    fi
fi

# 检查标签是否已存在
if git rev-parse -q --verify "refs/tags/${TAG}" >/dev/null; then
    log_err "本地已存在标签 ${TAG}。如需重发请先运行: ./packing/release.sh --rollback ${APP_VERSION}"
    exit 1
fi
if [[ "${DRY_RUN}" == "false" ]]; then
    REMOTE_TAG_MATCH="$(git ls-remote --tags origin "refs/tags/${TAG}")"
    if [[ -n "${REMOTE_TAG_MATCH}" ]]; then
        log_err "远端 origin 已存在标签 ${TAG}。如需重发请先运行: ./packing/release.sh --rollback ${APP_VERSION}"
        exit 1
    fi
fi

chmod +x ./mvnw
CURRENT_POM_VERSION="$(./mvnw help:evaluate -Dexpression=project.version -q -DforceStdout)"
REMOTE_URL="$(git remote get-url origin)"

echo "============================================================"
echo " BoviniShell 自动发版计划"
echo "============================================================"
echo " 仓库地址      : ${REMOTE_URL}"
echo " 当前分支      : ${CURRENT_BRANCH}"
echo " 当前 pom 版本 : ${CURRENT_POM_VERSION}"
echo " 目标发布版本  : ${APP_VERSION} (Tag: ${TAG})"
echo " 无头单元测试  : $([[ "${SKIP_TESTS}" == "true" ]] && echo "跳过" || echo "执行")"
echo " 更新 pom.xml  : $([[ "${NO_BUMP_POM}" == "true" ]] && echo "否（仅打 Tag，由 CI 同步）" || echo "是（提交并推送到 ${CURRENT_BRANCH}）")"
echo " 清理更新缓存  : $([[ "${CLEAR_CACHE}" == "true" ]] && echo "是" || echo "否")"
echo " 演练模式      : $([[ "${DRY_RUN}" == "true" ]] && echo "开启（无实际副作用）" || echo "关闭（将推送至远端触发 CI）")"
echo "============================================================"

if ! confirm "确认开始执行发布流程？"; then
    log_info "已取消发布。"
    exit 0
fi

# 1. 本地质量门禁预检
echo ""
if [[ "${SKIP_TESTS}" == "true" ]]; then
    log_info "[1/4] 跳过单元测试，校验 Maven Fat JAR 打包..."
    run_cmd ./mvnw clean package -DskipTests -B
else
    log_info "[1/4] 运行全量无头单元测试与 Fat JAR 打包预检（与 ci.yml 一致）..."
    run_cmd ./mvnw clean package -B -Dbovinishell.test.mode=true -Djava.awt.headless=true
fi

# 2. 同步 pom.xml 版本号并推送分支
echo ""
if [[ "${NO_BUMP_POM}" == "true" ]]; then
    log_info "[2/4] 已指定 --no-bump-pom，跳过修改 pom.xml（仅确保当前分支已同步远端）。"
    run_cmd git push origin "${CURRENT_BRANCH}"
else
    log_info "[2/4] 同步 pom.xml 版本号为 ${APP_VERSION}..."
    if [[ "${CURRENT_POM_VERSION}" != "${APP_VERSION}" ]]; then
        run_cmd ./mvnw versions:set -DnewVersion="${APP_VERSION}" -DgenerateBackupPoms=false -q
        run_cmd git add pom.xml
        run_cmd git commit -m "chore: release ${TAG}"
    else
        log_info "pom.xml 当前版本已是 ${APP_VERSION}，无需重复提交。"
    fi
    run_cmd git push origin "${CURRENT_BRANCH}"
fi

# 3. 创建并推送正式 Tag，触发 GitHub Actions build-release.yml
echo ""
log_info "[3/4] 创建并推送标签 ${TAG}，触发多平台 Build & Release 流水线..."
run_cmd git tag -a "${TAG}" -m "Release ${TAG}"
run_cmd git push origin "${TAG}"

# 4. 可选清理本地缓存
echo ""
if [[ "${CLEAR_CACHE}" == "true" ]]; then
    log_info "[4/4] 清理本机自动更新缓存目录..."
    clear_update_cache
else
    log_info "[4/4] 保留本机更新缓存（如需重测下载可执行: ./packing/release.sh --clear-cache）。"
fi

UPDATES_DIR="$(resolve_updates_dir)"
echo ""
echo "============================================================"
echo " 🎉 ${TAG} 发布触发完成！"
echo "============================================================"
echo " 1. 观察 CI 构筑进度（必须等待 macOS 节点成功上传 *-fat.jar）:"
echo "    ${ACTIONS_URL}"
echo ""
echo " 2. 核对 GitHub Release（须为 Latest 正式版、含 BoviniShell-${APP_VERSION}-fat.jar 与 SHA256）:"
echo "    ${RELEASES_URL}/tag/${TAG}"
echo ""
echo " 3. 本机自动升级测试要点:"
echo "    - 启动已安装的旧版客户端（如 /Applications/BoviniShell.app 或旧版 Fat JAR）"
echo "    - 确认 /Applications/BoviniShell.app/Contents/app/BoviniShell-fat.jar 具备当前用户写权限"
echo "    - 等待启动 6 秒静默通知，或进入「设置 -> 关于」点击「检查更新 -> 立即下载更新 -> 立即重启并更新」"
echo "    - 更新包缓存与替换脚本位于: ${UPDATES_DIR}"
echo "    - 重启后确认「设置 -> 关于」显示 Version: ${APP_VERSION} 且再次检查为最新版本"
echo ""
echo " 4. 若本次仅为测试发版，测完可一键撤回标签:"
echo "    ./packing/release.sh --rollback ${APP_VERSION} --clear-cache"
echo "============================================================"
