package com.jgl.bovinishell.sync;

import com.jgl.bovinishell.config.CloudSyncConfig;
import com.jgl.bovinishell.config.KeyConfig;
import com.jgl.bovinishell.config.PortForwardRule;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.infrastructure.storage.JsonFileDataStorageService;
import com.jgl.bovinishell.model.CommandCategory;
import com.jgl.bovinishell.model.CommandItem;
import com.jgl.bovinishell.repository.CommandRepository;
import com.jgl.bovinishell.repository.HistoryRepository;
import com.jgl.bovinishell.repository.KeyRepository;
import com.jgl.bovinishell.repository.ProjectRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.repository.impl.JsonCommandRepository;
import com.jgl.bovinishell.repository.impl.JsonHistoryRepository;
import com.jgl.bovinishell.repository.impl.JsonKeyRepository;
import com.jgl.bovinishell.repository.impl.JsonProjectRepository;
import com.jgl.bovinishell.repository.impl.JsonSessionRepository;
import com.jgl.bovinishell.service.ConfigImportExportService;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportResult;
import com.jgl.bovinishell.service.ConfigImportExportService.ImportStrategy;
import com.jgl.bovinishell.service.impl.ConfigImportExportServiceImpl;
import com.jgl.bovinishell.sync.model.SyncPlainSnapshot;
import com.jgl.bovinishell.sync.snapshot.SyncSnapshotAssembler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 跨平台 SSH 私钥打包、异机自动落盘（0600 权限）、路径重映射与规范化摘要一致性测试。
 */
public class SyncSnapshotKeyRemapTest {

    @TempDir
    Path tempRoot;

    @Test
    @DisplayName("模拟设备 A 到异构设备 B：验证 SSH 私钥自动落盘、0600 权限、路径重映射及跨平台 SHA-256 严格一致")
    void testCrossMachinePrivateKeyMaterializationAndRemap() throws Exception {
        Path machineADir = tempRoot.resolve("machineA-mac");
        Path machineBDir = tempRoot.resolve("machineB-win");
        Path externalSshDir = tempRoot.resolve("external-ssh-keys");
        Files.createDirectories(machineADir);
        Files.createDirectories(machineBDir);
        Files.createDirectories(externalSshDir);

        // 1. 在模拟设备 A 上创建真实的 SSH 私钥与公钥文件
        Path origPrivKey = externalSshDir.resolve("id_ed25519_prod");
        Path origPubKey = externalSshDir.resolve("id_ed25519_prod.pub");
        String privContent = "-----BEGIN OPENSSH PRIVATE KEY-----\nb3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAA=\n-----END OPENSSH PRIVATE KEY-----\n";
        String pubContent = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAITestKey user@mac\n";
        Files.writeString(origPrivKey, privContent, StandardCharsets.UTF_8);
        Files.writeString(origPubKey, pubContent, StandardCharsets.UTF_8);

        WorkspaceEnv envA = createIsolatedWorkspace(machineADir);
        envA.projectRepo.saveAll(List.of("default", "prod-cluster"));
        envA.keyRepo.saveAll(List.of(new KeyConfig("prod-ed25519", origPrivKey.toString())));

        SessionConfig jumpHost = new SessionConfig();
        jumpHost.setId("sess-jump-01");
        jumpHost.setName("Bastion-Jump");
        jumpHost.setHost("203.0.113.10");
        jumpHost.setPort(22);
        jumpHost.setUsername("ops");
        jumpHost.setPrivateKeyPath(origPrivKey.toString());

        SessionConfig appNode = new SessionConfig();
        appNode.setId("sess-app-01");
        appNode.setName("App-Server-01");
        appNode.setHost("10.10.1.25");
        appNode.setPort(22);
        appNode.setUsername("ubuntu");
        appNode.setPassword("App#Pass2026");
        appNode.setPrivateKeyPath(origPrivKey.toString());
        appNode.setJumpSessionId("sess-jump-01");
        appNode.setPortForwardRules(List.of(
                new PortForwardRule("MySQL-Local", PortForwardRule.ForwardType.LOCAL, "127.0.0.1", 13306, "127.0.0.1", 3306, true)
        ));
        envA.sessionRepo.saveAll(List.of(jumpHost, appNode));

        envA.commandRepo.saveAll(List.of(
                new CommandCategory("运维巡检", List.of(new CommandItem("查看负载", "uptime && free -m", true)))
        ));

        CloudSyncConfig syncCfg = new CloudSyncConfig();
        syncCfg.setEnabled(true);
        syncCfg.setIncludePrivateKeyFiles(true);

        // 2. 在设备 A 上打包快照并记录跨平台规范化摘要
        SyncPlainSnapshot snapshotA = envA.assembler.buildLocalSnapshot(syncCfg);
        String shaOnMachineA = snapshotA.getCanonicalSha256();
        String serializedJson = envA.assembler.toJson(snapshotA);
        assertEquals(1, snapshotA.getKeyBlobs().size(), "相同指纹私钥被多个会话引用时应去重仅打包 1 份");

        // 3. 删除外部原始私钥文件，模拟另一台完全不存在该路径的异构设备 B
        Files.delete(origPrivKey);
        Files.delete(origPubKey);
        assertFalse(Files.exists(origPrivKey));

        WorkspaceEnv envB = createIsolatedWorkspace(machineBDir);
        SyncPlainSnapshot parsedOnB = envB.assembler.fromJsonAndVerify(serializedJson, shaOnMachineA);
        ImportResult applyRes = envB.assembler.applyRemoteSnapshot(parsedOnB, ImportStrategy.OVERWRITE, true);
        assertTrue(applyRes.isSuccess(), "异机快照恢复应当成功");

        // 4. 验证设备 B 上私钥与公钥已自动落地至受管目录 synced-keys 且路径完成重映射
        List<KeyConfig> keysOnB = envB.keyRepo.findAll();
        assertEquals(1, keysOnB.size());
        String remappedPath = keysOnB.get(0).getPath();
        assertNotEquals(origPrivKey.toString(), remappedPath, "原路径不存在时必须自动重映射到受管密钥目录");
        assertTrue(remappedPath.contains("synced-keys"));

        Path materializedPriv = Path.of(remappedPath);
        Path materializedPub = Path.of(remappedPath + ".pub");
        assertTrue(Files.isRegularFile(materializedPriv), "受管私钥文件必须已落盘");
        assertTrue(Files.isRegularFile(materializedPub), "伴生 .pub 公钥文件必须同步落盘");
        assertEquals(privContent, Files.readString(materializedPriv, StandardCharsets.UTF_8));
        assertEquals(pubContent, Files.readString(materializedPub, StandardCharsets.UTF_8));

        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Set<PosixFilePermission> perms = Files.getPosixFilePermissions(materializedPriv);
            assertEquals(
                    Set.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
                    perms,
                    "POSIX 系统下恢复的私钥权限必须严格为 0600 (rw-------)"
            );
        }

        // 5. 验证会话配置、密码、跳板机、端口转发及重映射后的私钥路径完整保留
        List<SessionConfig> sessionsOnB = envB.sessionRepo.findAll();
        assertEquals(2, sessionsOnB.size());
        SessionConfig syncedApp = sessionsOnB.stream()
                .filter(s -> "sess-app-01".equals(s.getId()))
                .findFirst()
                .orElseThrow();
        assertEquals("App#Pass2026", syncedApp.getPassword());
        assertEquals("sess-jump-01", syncedApp.getJumpSessionId());
        assertEquals(1, syncedApp.getPortForwardRules().size());
        assertEquals(remappedPath, syncedApp.getPrivateKeyPath(), "会话引用的私钥路径也应同步重映射");

        // 6. 核心架构断言：路径被重映射后，设备 B 重新计算的 canonicalSha256 必须与设备 A 完全相等（杜绝伪冲突）
        SyncPlainSnapshot snapshotRebuiltOnB = envB.assembler.buildLocalSnapshot(syncCfg);
        assertEquals(shaOnMachineA, snapshotRebuiltOnB.getCanonicalSha256(),
                "跨设备路径重映射后，规范化内容指纹必须保持 100% 一致以避免产生伪冲突");
    }

    @Test
    @DisplayName("原生 Git 模块化同步验证：快捷指令等保持原 JSON，主机密码与私钥密文存储，且具备重入稳定性与异机恢复能力")
    void testModularWorkingTreeSyncAndSensitiveFieldEncryption() throws Exception {
        Path machineADir = tempRoot.resolve("modularA-mac");
        Path machineBDir = tempRoot.resolve("modularB-linux");
        Path gitRepoDir = tempRoot.resolve("remote-git-vault");
        Path externalSshDir = tempRoot.resolve("external-keys-modular");
        Files.createDirectories(machineADir);
        Files.createDirectories(machineBDir);
        Files.createDirectories(gitRepoDir);
        Files.createDirectories(externalSshDir);

        Path privKeyFile = externalSshDir.resolve("id_rsa_corp");
        String rawKeyContent = "-----BEGIN RSA PRIVATE KEY-----\nMIIEowIBAAKCAQEA0...\n-----END RSA PRIVATE KEY-----\n";
        Files.writeString(privKeyFile, rawKeyContent, StandardCharsets.UTF_8);

        WorkspaceEnv envA = createIsolatedWorkspace(machineADir);
        envA.keyRepo.saveAll(List.of(new KeyConfig("corp-key", privKeyFile.toString())));
        SessionConfig session = new SessionConfig();
        session.setId("corp-host-01");
        session.setName("Corp-Bastion");
        session.setHost("192.168.1.100");
        session.setUsername("admin");
        session.setPassword("SuperSecret123!");
        session.setPrivateKeyPath(privKeyFile.toString());
        envA.sessionRepo.saveAll(List.of(session));

        envA.commandRepo.saveAll(List.of(
                new CommandCategory("Docker", List.of(new CommandItem("清理镜像", "docker system prune -af", true)))
        ));

        CloudSyncConfig syncCfg = new CloudSyncConfig();
        syncCfg.setEnabled(true);
        syncCfg.setIncludePrivateKeyFiles(true);

        // 1. 同步工作区：生成各模块独立 JSON 文件
        envA.assembler.syncWorkingTreeFromRepositories(gitRepoDir.toFile(), syncCfg);

        // 2. 校验快捷指令文件 command_management.json 为纯正明文 JSON
        Path cmdFile = gitRepoDir.resolve("command_management.json");
        assertTrue(Files.isRegularFile(cmdFile), "快捷指令文件必须存在于 Git 仓库中");
        String cmdJson = Files.readString(cmdFile, StandardCharsets.UTF_8);
        assertTrue(cmdJson.contains("docker system prune -af"), "快捷指令必须以原 JSON 格式直接保存");

        // 3. 校验主机会话 sessions.json 中的密码、主机 IP、端口、用户名均已安全加密为 ENC(...)
        Path sessFile = gitRepoDir.resolve("sessions.json");
        assertTrue(Files.isRegularFile(sessFile), "会话文件必须存在于 Git 仓库中");
        String sessJson = Files.readString(sessFile, StandardCharsets.UTF_8);
        assertFalse(sessJson.contains("SuperSecret123!"), "远程 Git 仓库中绝对不能包含明文密码");
        assertFalse(sessJson.contains("192.168.1.100"), "远程 Git 仓库中绝对不能包含明文主机 IP");
        assertFalse(sessJson.contains("\"admin\""), "远程 Git 仓库中绝对不能包含明文用户名");
        assertTrue(sessJson.contains("\"password\": \"ENC("), "主机会话密码必须加密为 ENC(...) 格式");
        assertTrue(sessJson.contains("\"host\": \"ENC("), "主机会话主机 IP 必须加密为 ENC(...) 格式");
        assertTrue(sessJson.contains("\"port\": \"ENC("), "主机会话端口必须加密为 ENC(...) 格式");
        assertTrue(sessJson.contains("\"username\": \"ENC("), "主机会话用户名必须加密为 ENC(...) 格式");
        assertTrue(sessJson.contains("Corp-Bastion"), "会话名称等非敏感元数据保持可读");

        // 4. 校验密钥配置 key_management.json 中的私钥载荷已加密为 ENC(...)
        Path keyFile = gitRepoDir.resolve("key_management.json");
        assertTrue(Files.isRegularFile(keyFile), "密钥配置文件必须存在于 Git 仓库中");
        String keyJson = Files.readString(keyFile, StandardCharsets.UTF_8);
        assertFalse(keyJson.contains(rawKeyContent), "远程 Git 仓库中绝对不能包含明文私钥内容");
        assertTrue(keyJson.contains("\"encryptedPrivateKey\": \"ENC("), "私钥载荷必须加密为 ENC(...) 格式");

        // 5. 密文稳定性校验：连续多次触发同步，文件内容必须字节级保持一致（避免 AES-GCM 随机 IV 引发 Git 伪变更）
        envA.assembler.syncWorkingTreeFromRepositories(gitRepoDir.toFile(), syncCfg);
        assertEquals(sessJson, Files.readString(sessFile, StandardCharsets.UTF_8), "会话文件重入同步必须复用稳定密文，避免 Git 伪变更");
        assertEquals(keyJson, Files.readString(keyFile, StandardCharsets.UTF_8), "密钥文件重入同步必须复用稳定密文，避免 Git 伪变更");

        // 6. 异机应用校验：删除原始私钥文件以模拟异机构建，在环境 B 中恢复，私钥自动解密落盘至 synced-keys 且会话密码自动解密
        Files.delete(privKeyFile);
        assertFalse(Files.exists(privKeyFile));

        WorkspaceEnv envB = createIsolatedWorkspace(machineBDir);
        envB.assembler.applyWorkingTreeFilesToRepositories(gitRepoDir.toFile(),
                List.of("command_management.json", "sessions.json", "key_management.json"));

        List<KeyConfig> keysOnB = envB.keyRepo.findAll();
        assertEquals(1, keysOnB.size());
        KeyConfig restoredKey = keysOnB.get(0);
        assertTrue(restoredKey.getPath().contains("synced-keys"), "恢复的私钥路径应落盘于受管 synced-keys 目录");
        assertEquals(rawKeyContent, Files.readString(Path.of(restoredKey.getPath()), StandardCharsets.UTF_8), "落盘的私钥内容必须与原始明文完全一致");

        List<SessionConfig> sessionsOnB = envB.sessionRepo.findAll();
        assertEquals(1, sessionsOnB.size());
        SessionConfig restoredSess = sessionsOnB.get(0);
        assertEquals("SuperSecret123!", restoredSess.getPassword(), "环境 B 中恢复的会话在内存中必须成功解密为原始明文密码");
        assertEquals("192.168.1.100", restoredSess.getHost(), "环境 B 中恢复的会话在内存中必须成功解密为原始主机 IP");
        assertEquals(22, restoredSess.getPort(), "环境 B 中恢复的会话在内存中必须成功解密为原始端口");
        assertEquals("admin", restoredSess.getUsername(), "环境 B 中恢复的会话在内存中必须成功解密为原始用户名");
    }

    @Test
    @DisplayName("验证 Git 历史凭据自愈：当最新提交因 .master.key 重置导致密码置空或 Tag mismatch 时，自动从 Git 历史提交恢复真实密码")
    void testHealSessionPasswordsAndKeysFromGitHistoryAfterMasterKeyReset() throws Exception {
        com.jgl.bovinishell.sync.git.GitEnvironmentService gitService = new com.jgl.bovinishell.sync.git.GitEnvironmentService();
        String gitPath = gitService.detectGitExecutable("");
        if (gitPath.isBlank()) {
            return;
        }

        Path gitRepoDir = tempRoot.resolve("git-heal-repo");
        Path localAppDir = tempRoot.resolve("local-heal-app");
        gitService.ensureRepository(gitPath, gitRepoDir.toFile(), "", "main");

        // 1. Commit #1: 含有可跨机解密的真实会话密码
        String encHost = com.jgl.bovinishell.utils.PasswordCrypto.encryptWithLegacyKey("192.168.20.230");
        String encPort = com.jgl.bovinishell.utils.PasswordCrypto.encryptWithLegacyKey("2222");
        String encUser = com.jgl.bovinishell.utils.PasswordCrypto.encryptWithLegacyKey("ubuntu");
        String encPwd = com.jgl.bovinishell.utils.PasswordCrypto.encryptWithLegacyKey("RealVpsPassword#2026");

        String validCommitJson = """
                [
                  {
                    "id": "6718f078-4b71-440c-bc69-566c1e178698",
                    "name": "192.168.20.230",
                    "host": "%s",
                    "port": "%s",
                    "username": "%s",
                    "password": "%s",
                    "folderName": "测试"
                  }
                ]
                """.formatted(encHost, encPort, encUser, encPwd);
        Files.writeString(gitRepoDir.resolve("sessions.json"), validCommitJson, StandardCharsets.UTF_8);
        gitService.commitAllWorkingTreeChanges(gitPath, gitRepoDir.toFile(), "commit 1: valid portable credentials", "Tester", "test@bovini.local");

        // 2. Commit #2: 模拟因旧本机随机 .master.key 丢失后导入失败被置空 password: "" 的损坏提交
        String corruptedCommitJson = """
                [
                  {
                    "id": "6718f078-4b71-440c-bc69-566c1e178698",
                    "name": "192.168.20.230",
                    "host": "192.168.20.230",
                    "port": 22,
                    "username": "root",
                    "password": "",
                    "folderName": "测试"
                  }
                ]
                """;
        Files.writeString(gitRepoDir.resolve("sessions.json"), corruptedCommitJson, StandardCharsets.UTF_8);
        gitService.commitAllWorkingTreeChanges(gitPath, gitRepoDir.toFile(), "commit 2: wiped password", "Tester", "test@bovini.local");

        // 3. 在全新的本地环境导入并触发自愈
        WorkspaceEnv env = createIsolatedWorkspace(localAppDir);
        env.assembler.applyWorkingTreeFilesToRepositories(gitRepoDir.toFile(), List.of("sessions.json"));

        List<SessionConfig> healed = env.sessionRepo.findAll();
        assertEquals(1, healed.size());
        assertEquals("RealVpsPassword#2026", healed.get(0).getPassword(), "自愈引擎必须从 Git 历史提交中找回真实的会话密码");
        assertEquals("ubuntu", healed.get(0).getUsername(), "自愈引擎必须从 Git 历史提交中找回真实的用户名");
        assertEquals(2222, healed.get(0).getPort(), "自愈引擎必须从 Git 历史提交中找回真实的端口");

        // 验证本地磁盘 sessions.json 中的 password 已重新落盘为 ENC(...) 密文，绝非空字符串
        String diskJson = Files.readString(localAppDir.resolve("sessions.json"), StandardCharsets.UTF_8);
        assertTrue(diskJson.contains("\"password\": \"ENC("), "自愈后本地 sessions.json 必须包含 ENC(...) 密文密码");
    }

    private record WorkspaceEnv(
            ProjectRepository projectRepo,
            KeyRepository keyRepo,
            SessionRepository sessionRepo,
            CommandRepository commandRepo,
            HistoryRepository historyRepo,
            ConfigImportExportService importExportService,
            SyncSnapshotAssembler assembler
    ) {
    }

    private static WorkspaceEnv createIsolatedWorkspace(Path dataDir) {
        String base = dataDir.toAbsolutePath().toString();
        JsonFileDataStorageService storage = new JsonFileDataStorageService(base);
        JsonCommandRepository cmdRepo = new JsonCommandRepository(storage, base);
        JsonHistoryRepository histRepo = new JsonHistoryRepository(storage, base);
        JsonKeyRepository keyRepo = new JsonKeyRepository(storage, base);
        JsonProjectRepository projRepo = new JsonProjectRepository(storage, base);
        JsonSessionRepository sessRepo = new JsonSessionRepository(storage, base);
        ConfigImportExportService impExp = new ConfigImportExportServiceImpl(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, storage, base);
        SyncSnapshotAssembler assembler = new SyncSnapshotAssembler(
                cmdRepo, histRepo, keyRepo, projRepo, sessRepo, impExp, base);
        return new WorkspaceEnv(projRepo, keyRepo, sessRepo, cmdRepo, histRepo, impExp, assembler);
    }
}
