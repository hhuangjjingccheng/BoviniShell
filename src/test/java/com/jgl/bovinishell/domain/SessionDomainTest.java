package com.jgl.bovinishell.domain;

import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.google.inject.name.Names;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.core.AppContext;
import com.jgl.bovinishell.infrastructure.storage.DataStorageService;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.model.domain.tree.FolderNode;
import com.jgl.bovinishell.model.domain.tree.SessionLeafNode;
import com.jgl.bovinishell.model.domain.tree.SessionNode;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.repository.impl.JsonConfigRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.SessionHierarchyService;
import com.jgl.bovinishell.service.impl.SessionHierarchyServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 阶段三架构演进单元测试：
 * 验证领域模型充血化 (Rich Domain Model)、组合模式会话树 (Composite Pattern) 与会话层级领域服务。
 */
class SessionDomainTest {

    @TempDir
    static Path tempDir;

    private Injector testInjector;
    private SessionHierarchyService hierarchyService;
    private SessionRepository sessionRepository;
    private ConfigRepository configRepository;

    @BeforeEach
    void setUp() {
        String testDataDir = tempDir.toAbsolutePath().toString();
        testInjector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bindConstant().annotatedWith(Names.named("app.data.dir")).to(testDataDir);
                bind(DataStorageService.class).to(JsonFileDataStorageService.class).asEagerSingleton();
                bind(ConfigRepository.class).to(JsonConfigRepository.class).asEagerSingleton();
                bind(ProjectRepository.class).to(JsonProjectRepository.class).asEagerSingleton();
                bind(SessionRepository.class).to(JsonSessionRepository.class).asEagerSingleton();
                bind(SessionHierarchyService.class).to(SessionHierarchyServiceImpl.class).asEagerSingleton();
            }
        });
        AppContext.setInjectorForTesting(testInjector);
        this.hierarchyService = testInjector.getInstance(SessionHierarchyService.class);
        this.sessionRepository = testInjector.getInstance(SessionRepository.class);
        this.configRepository = testInjector.getInstance(ConfigRepository.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        AppContext.shutdown();
        Thread.sleep(50);
    }

    // =========================================================================
    // 1. SessionConfig 充血模型行为测试
    // =========================================================================

    @Test
    void testSessionValidation() {
        // 合法 SSH 会话
        SessionConfig validSsh = new SessionConfig();
        validSsh.setName("Prod Web 01");
        validSsh.setHost("192.168.1.10");
        validSsh.setPort(22);
        validSsh.setUsername("deploy");
        ValidationResult res1 = validSsh.validate();
        assertTrue(res1.isValid(), "Valid SSH config should pass validation");
        assertNull(res1.getFirstError());

        // 非法 SSH 会话：host 为空
        SessionConfig emptyHostSsh = new SessionConfig();
        emptyHostSsh.setProtocol("SSH");
        emptyHostSsh.setHost("");
        emptyHostSsh.setPort(22);
        ValidationResult res2 = emptyHostSsh.validate();
        assertFalse(res2.isValid(), "SSH config with empty host must fail validation");
        assertTrue(res2.getErrors().stream().anyMatch(e -> e.contains("Host")));

        // 非法 SSH 会话：port 越界
        SessionConfig invalidPortSsh = new SessionConfig();
        invalidPortSsh.setHost("10.0.0.1");
        invalidPortSsh.setPort(70000);
        ValidationResult res3 = invalidPortSsh.validate();
        assertFalse(res3.isValid(), "SSH config with port > 65535 must fail validation");

        // 本地终端：无 host 时校验应通过
        SessionConfig localSession = new SessionConfig();
        localSession.setName("My Local Shell");
        ValidationResult res4 = localSession.validate();
        assertTrue(res4.isValid(), "Local terminal should pass validation without host");
    }

    @Test
    void testProtocolDetectionAndDisplayNames() {
        SessionConfig localConfig = new SessionConfig();
        assertTrue(localConfig.isLocal());
        assertFalse(localConfig.isSsh());
        assertEquals("Local Terminal", localConfig.getDisplayName());
        assertEquals("Local Terminal [LOCAL]", localConfig.getMaskedSummary());

        SessionConfig sshConfig = new SessionConfig();
        sshConfig.setHost("172.16.0.5");
        sshConfig.setPort(2222);
        sshConfig.setUsername("ubuntu");
        assertTrue(sshConfig.isSsh());
        assertFalse(sshConfig.isLocal());
        assertEquals("172.16.0.5", sshConfig.getDisplayName(), "Should fallback to host when name is null");
        assertEquals("ubuntu@172.16.0.5:2222 [SSH]", sshConfig.getMaskedSummary());

        sshConfig.setName("Bastion Host");
        assertEquals("Bastion Host", sshConfig.getDisplayName());
    }

    @Test
    void testDeepCopyAndCloning() {
        SessionConfig original = new SessionConfig();
        original.setName("Master Node");
        original.setHost("10.0.0.10");
        original.setPort(22);
        original.setUsername("admin");
        original.setPassword("secret123");
        original.setFolderName("Kubernetes");
        original.setProtocol("SSH");

        // 1. 测试精确深拷贝（相同 ID）
        SessionConfig copy = original.copy();
        assertEquals(original.getId(), copy.getId());
        assertEquals(original.getName(), copy.getName());
        assertEquals(original.getHost(), copy.getHost());
        assertEquals(original.getPassword(), copy.getPassword());
        assertEquals(original.getFolderName(), copy.getFolderName());
        assertEquals(original.getProtocol(), copy.getProtocol());

        // 修改 copy 不应影响 original
        copy.setName("Modified Copy");
        assertEquals("Master Node", original.getName());

        // 2. 测试派生克隆（生成新 ID）
        SessionConfig clone = original.cloneWithNewName("Worker Node 01");
        assertNotEquals(original.getId(), clone.getId(), "Clone must generate a new distinct UUID");
        assertEquals("Worker Node 01", clone.getName());
        assertEquals(original.getHost(), clone.getHost());
        assertEquals(original.getPassword(), clone.getPassword());
        assertEquals(original.getFolderName(), clone.getFolderName());
    }

    @Test
    void testApplyFrom() {
        SessionConfig target = new SessionConfig();
        String originalId = target.getId();

        SessionConfig source = new SessionConfig();
        source.setName("Updated Server");
        source.setHost("192.168.10.1");
        source.setPort(2200);
        source.setUsername("root");

        target.applyFrom(source);
        assertEquals(originalId, target.getId(), "applyFrom must preserve target's original ID");
        assertEquals("Updated Server", target.getName());
        assertEquals("192.168.10.1", target.getHost());
        assertEquals(2200, target.getPort());
        assertEquals("root", target.getUsername());
    }

    // =========================================================================
    // 2. 组合模式 (Composite Pattern) 会话树节点测试
    // =========================================================================

    @Test
    void testCompositeTreeHierarchy() {
        FolderNode root = new FolderNode("root", "Root");
        FolderNode prodFolder = new FolderNode("prod", "Production");
        FolderNode devFolder = new FolderNode("dev", "Development");

        root.addChild(prodFolder);
        root.addChild(devFolder);

        SessionConfig s1 = new SessionConfig();
        s1.setName("Web-01");
        SessionConfig s2 = new SessionConfig();
        s2.setName("Web-02");
        SessionConfig s3 = new SessionConfig();
        s3.setName("Dev-Local");

        SessionLeafNode leaf1 = new SessionLeafNode(s1);
        SessionLeafNode leaf2 = new SessionLeafNode(s2);
        SessionLeafNode leaf3 = new SessionLeafNode(s3);

        prodFolder.addChild(leaf1);
        prodFolder.addChild(leaf2);
        devFolder.addChild(leaf3);

        // 验证组合契约
        assertTrue(root.isFolder());
        assertFalse(leaf1.isFolder());
        assertTrue(leaf1.isLeaf());

        // 验证层级父子关联与自动分类更新
        assertEquals(prodFolder, leaf1.getParent());
        assertEquals("Production", s1.getFolderName(), "Adding leaf to folder should sync config folderName");
        assertEquals("/Root/Production/Web-01", leaf1.getPath());
        assertEquals("/Root/Development/Dev-Local", leaf3.getPath());

        // 验证递归查找与聚合会话数
        assertEquals(2, prodFolder.getDirectSessionCount());
        assertEquals(1, devFolder.getDirectSessionCount());
        List<SessionConfig> allRootSessions = root.getAllSessions();
        assertEquals(3, allRootSessions.size());
        assertTrue(allRootSessions.contains(s1));
        assertTrue(allRootSessions.contains(s2));
        assertTrue(allRootSessions.contains(s3));

        // 验证根据 ID 递归查找
        Optional<SessionNode> foundLeaf = root.findChildById(s1.getId());
        assertTrue(foundLeaf.isPresent());
        assertEquals("Web-01", foundLeaf.get().getName());

        // 验证移除子节点
        prodFolder.removeChild(leaf1);
        assertEquals(1, prodFolder.getDirectSessionCount());
        assertNull(leaf1.getParent());
    }

    // =========================================================================
    // 3. SessionHierarchyService 领域服务与级联测试
    // =========================================================================

    @Test
    void testSessionHierarchyServiceOperations() {
        // 1. 初始化分类与会话
        hierarchyService.addFolder("Database");
        hierarchyService.addFolder("Redis");

        List<String> folders = hierarchyService.getFolderNames();
        assertTrue(folders.contains("Database"));
        assertTrue(folders.contains("Redis"));

        SessionConfig db1 = new SessionConfig();
        db1.setName("MySQL Primary");
        db1.setHost("192.168.1.50");
        db1.setFolderName("Database");
        sessionRepository.save(db1);

        SessionConfig db2 = new SessionConfig();
        db2.setName("MySQL Replica");
        db2.setHost("192.168.1.51");
        db2.setFolderName("Database");
        sessionRepository.save(db2);

        // 2. 构建树形对象模型并验证
        FolderNode rootTree = hierarchyService.buildRootTree();
        Optional<SessionNode> dbFolderOpt = rootTree.findChildByName("Database");
        assertTrue(dbFolderOpt.isPresent());
        FolderNode dbFolder = (FolderNode) dbFolderOpt.get();
        assertEquals(2, dbFolder.getDirectSessionCount());

        // 3. 重命名分类并验证级联落盘
        hierarchyService.renameFolder("Database", "Database-Cluster");
        List<String> updatedFolders = hierarchyService.getFolderNames();
        assertTrue(updatedFolders.contains("Database-Cluster"));
        assertFalse(updatedFolders.contains("Database"));

        // 验证底层 sessionRepository 中的每个会话其 folderName 已被同步更新
        Optional<SessionConfig> updatedDb1 = sessionRepository.findById(db1.getId());
        assertTrue(updatedDb1.isPresent());
        assertEquals("Database-Cluster", updatedDb1.get().getFolderName());

        // 4. 一键复制会话并验证持久化
        SessionConfig duplicated = hierarchyService.duplicateSession(db1.getId(), "MySQL Clone");
        assertNotNull(duplicated);
        assertNotEquals(db1.getId(), duplicated.getId());
        assertEquals("MySQL Clone", duplicated.getName());
        assertEquals("Database-Cluster", duplicated.getFolderName());
        assertTrue(sessionRepository.findById(duplicated.getId()).isPresent());

        // 5. 跨分类移动会话
        hierarchyService.moveSession(duplicated.getId(), "Redis");
        assertEquals("Redis", sessionRepository.findById(duplicated.getId()).get().getFolderName());

        // 6. 删除分类并平滑迁移至默认分类
        hierarchyService.deleteFolder("Database-Cluster", AppConstants.DEFAULT_FOLDER);
        assertFalse(hierarchyService.getFolderNames().contains("Database-Cluster"));
        assertEquals(AppConstants.DEFAULT_FOLDER, sessionRepository.findById(db1.getId()).get().getFolderName());
        assertEquals(AppConstants.DEFAULT_FOLDER, sessionRepository.findById(db2.getId()).get().getFolderName());
    }
}
