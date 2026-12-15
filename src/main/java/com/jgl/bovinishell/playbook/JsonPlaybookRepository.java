package com.jgl.bovinishell.playbook;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.google.inject.name.Named;
import com.jgl.bovinishell.config.AppConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 基于 JSON 文件存储的运维剧本仓储实现。
 * <p>
 * 遵循零外部依赖原则，采用 Gson 完成本地持久化，
 * 当检测到本地剧本库为空时，自动初始化植入 3 套工业级生产巡检与排障标准剧本模板。
 */
@Singleton
public class JsonPlaybookRepository implements PlaybookRepository {
    private static final Logger log = LoggerFactory.getLogger(JsonPlaybookRepository.class);
    private static final Type PLAYBOOK_LIST_TYPE = new TypeToken<List<Playbook>>() {}.getType();

    private final File storageFile;
    private final Gson gson;
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();
    private final Map<String, Playbook> cache = new LinkedHashMap<>();

    @Inject
    public JsonPlaybookRepository(@Named("app.data.dir") String appDataDir) {
        String effectiveDir = (AppConstants.isUnitTestEnvironment() && AppConstants.APP_DATA_DIR.equals(appDataDir))
                ? new File(System.getProperty("java.io.tmpdir"), "bovinishell-test-playbooks").getAbsolutePath()
                : appDataDir;
        this.storageFile = new File(effectiveDir, AppConstants.PLAYBOOKS_FILENAME);
        this.gson = new GsonBuilder().setPrettyPrinting().create();
        loadFromDisk();
    }

    /**
     * 无参构造函数（支持沙箱单测快速初始化）
     */
    public JsonPlaybookRepository() {
        this(AppConstants.APP_DATA_DIR);
    }

    /**
     * 指定自定义存储文件路径构造
     */
    public JsonPlaybookRepository(File file) {
        this.storageFile = file;
        this.gson = new GsonBuilder().setPrettyPrinting().create();
        loadFromDisk();
    }

    @Override
    public List<Playbook> getAll() {
        rwLock.readLock().lock();
        try {
            return new ArrayList<>(cache.values());
        } finally {
            rwLock.readLock().unlock();
        }
    }

    @Override
    public Optional<Playbook> getById(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        rwLock.readLock().lock();
        try {
            return Optional.ofNullable(cache.get(id));
        } finally {
            rwLock.readLock().unlock();
        }
    }

    @Override
    public void save(Playbook playbook) {
        if (playbook == null) {
            return;
        }
        rwLock.writeLock().lock();
        try {
            playbook.setUpdatedAt(System.currentTimeMillis());
            cache.put(playbook.getId(), playbook);
            flushToDisk();
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    @Override
    public boolean delete(String id) {
        if (id == null || id.isBlank()) {
            return false;
        }
        rwLock.writeLock().lock();
        try {
            Playbook removed = cache.remove(id);
            if (removed != null) {
                flushToDisk();
                return true;
            }
            return false;
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    @Override
    public void reload() {
        loadFromDisk();
    }

    private void loadFromDisk() {
        rwLock.writeLock().lock();
        try {
            cache.clear();
            if (storageFile.exists() && storageFile.length() > 0) {
                try (Reader reader = new FileReader(storageFile, StandardCharsets.UTF_8)) {
                    List<Playbook> list = gson.fromJson(reader, PLAYBOOK_LIST_TYPE);
                    if (list != null) {
                        for (Playbook pb : list) {
                            if (pb != null && pb.getId() != null) {
                                cache.put(pb.getId(), pb);
                            }
                        }
                    }
                } catch (Exception e) {
                    log.error("加载剧本文件异常，将自动重置并植入初始模板: {}", storageFile.getAbsolutePath(), e);
                }
            }

            // 如果本地无剧本，初始化植入 3 套工业标准剧本
            if (cache.isEmpty()) {
                seedInitialPlaybooks();
                flushToDisk();
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    private void flushToDisk() {
        File parent = storageFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        File tmpFile = new File(parent, storageFile.getName() + ".tmp");
        try {
            try (Writer writer = new FileWriter(tmpFile, StandardCharsets.UTF_8)) {
                gson.toJson(new ArrayList<>(cache.values()), writer);
                writer.flush();
            }
            try {
                Files.move(tmpFile.toPath(), storageFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception moveEx) {
                Files.move(tmpFile.toPath(), storageFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            log.error("保存剧本文件异常: {}", storageFile.getAbsolutePath(), e);
        } finally {
            if (tmpFile.exists()) {
                tmpFile.delete();
            }
        }
    }

    private void seedInitialPlaybooks() {
        // 1. Linux 服务器基准健康巡检
        Playbook pb1 = new Playbook("Linux 服务器基准健康巡检", "全面检查主机负载、CPU、内存、磁盘 Inode 与网络侦听端口");
        pb1.getVariables().put("TOP_PROC_COUNT", "10");
        pb1.getSteps().add(new PlaybookStep("检查系统运行时间与平均负载", "uptime", "", "load average"));
        pb1.getSteps().add(new PlaybookStep("CPU 物理拓扑与架构状态", "lscpu | head -n 15 || top -bn1 | head -n 5", "", ""));
        pb1.getSteps().add(new PlaybookStep("内存使用率与物理交换分区", "free -h", "", "Mem:"));
        pb1.getSteps().add(new PlaybookStep("磁盘分区与 Inode 索引节点余量", "df -hT && df -i", "", "(dev|root|simfs)"));
        pb1.getSteps().add(new PlaybookStep("高内存消耗前 ${TOP_PROC_COUNT} 进程排查", "ps aux --sort=-%mem | head -n ${TOP_PROC_COUNT}", "", "USER"));
        pb1.getSteps().add(new PlaybookStep("当前处于 LISTEN 状态的网络端口", "ss -tulpn 2>/dev/null || netstat -tlpn 2>/dev/null", "", "LISTEN"));
        cache.put(pb1.getId(), pb1);

        // 2. Nginx 紧急配置校验与热重载
        Playbook pb2 = new Playbook("Nginx 紧急配置校验与热重载", "执行配置文件语法检查、无损平滑重新加载并验证 80/443 服务端口");
        pb2.getVariables().put("HTTP_PORT", "80");
        pb2.getSteps().add(new PlaybookStep("检查 Nginx 语法正确性", "nginx -t", "which nginx", "(syntax is ok|test is successful)"));
        pb2.getSteps().add(new PlaybookStep("向主进程发送平滑重载信号", "nginx -s reload || systemctl reload nginx", "", ""));
        pb2.getSteps().add(new PlaybookStep("验证 HTTP 端口 ${HTTP_PORT} 活跃监听", "ss -tulpn | grep :${HTTP_PORT} || curl -I -s http://127.0.0.1:${HTTP_PORT} | head -n 3", "", ""));
        cache.put(pb2.getId(), pb2);

        // 3. Docker 容器存储修剪与健康体检
        Playbook pb3 = new Playbook("Docker 容器存储修剪与健康体检", "分析 Docker 数据空间占用、安全修剪已停止容器与无用虚悬镜像");
        pb3.getSteps().add(new PlaybookStep("检查 Docker Daemon 守护进程状态", "docker info --format '{{.ServerVersion}}'", "which docker", "\\d+\\.\\d+"));
        pb3.getSteps().add(new PlaybookStep("统计容器与镜像磁盘空间占用", "docker system df", "", "TYPE"));
        pb3.getSteps().add(new PlaybookStep("安全清理已退出的孤立容器", "docker container prune -f", "", "(Total reclaimed space|Deleted Containers)"));
        pb3.getSteps().add(new PlaybookStep("修剪悬空无标签镜像", "docker image prune -f", "", "(Total reclaimed space|Deleted Images)"));
        pb3.getSteps().add(new PlaybookStep("列出当前全部运行中容器健康状态", "docker ps --format 'table {{.Names}}\\t{{.Status}}\\t{{.Ports}}'", "", "NAMES"));
        cache.put(pb3.getId(), pb3);
    }
}
