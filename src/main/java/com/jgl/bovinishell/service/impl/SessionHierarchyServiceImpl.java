package com.jgl.bovinishell.service.impl;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.AppConfig;
import com.jgl.bovinishell.config.AppConstants;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.model.domain.ValidationResult;
import com.jgl.bovinishell.model.domain.tree.FolderNode;
import com.jgl.bovinishell.model.domain.tree.SessionLeafNode;
import com.jgl.bovinishell.repository.ConfigRepository;
import com.jgl.bovinishell.repository.SessionRepository;
import com.jgl.bovinishell.service.SessionHierarchyService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 会话层级与分组领域服务默认实现。
 */
@Singleton
public class SessionHierarchyServiceImpl implements SessionHierarchyService {
    private static final Logger log = LoggerFactory.getLogger(SessionHierarchyServiceImpl.class);

    private final SessionRepository sessionRepository;
    private final ConfigRepository configRepository;

    @Inject
    public SessionHierarchyServiceImpl(SessionRepository sessionRepository, ConfigRepository configRepository) {
        this.sessionRepository = sessionRepository;
        this.configRepository = configRepository;
    }

    @Override
    public FolderNode buildRootTree() {
        FolderNode root = new FolderNode("root", "Root");
        List<String> folders = getFolderNames();
        Map<String, FolderNode> folderMap = new LinkedHashMap<>();

        // 预建所有顶层分类节点
        for (String folderName : folders) {
            FolderNode node = new FolderNode(folderName, folderName);
            folderMap.put(folderName, node);
            root.addChild(node);
        }

        // 确保默认分类存在
        if (!folderMap.containsKey(AppConstants.DEFAULT_FOLDER)) {
            FolderNode defaultNode = new FolderNode(AppConstants.DEFAULT_FOLDER, AppConstants.DEFAULT_FOLDER);
            folderMap.put(AppConstants.DEFAULT_FOLDER, defaultNode);
            root.addChild(defaultNode);
        }

        List<SessionConfig> sessions = sessionRepository.findAll();
        for (SessionConfig session : sessions) {
            String folderName = session.getFolderName();
            if (folderName == null || folderName.isBlank() || !folderMap.containsKey(folderName)) {
                folderName = AppConstants.DEFAULT_FOLDER;
                session.setFolderName(folderName);
            }
            FolderNode targetFolder = folderMap.get(folderName);
            targetFolder.addChild(new SessionLeafNode(session));
        }

        return root;
    }

    @Override
    public List<String> getFolderNames() {
        AppConfig config = configRepository.loadConfig();
        List<String> folders = config.getFolders();
        if (folders == null || folders.isEmpty()) {
            folders = new ArrayList<>();
            folders.add(AppConstants.DEFAULT_FOLDER);
        }
        return new ArrayList<>(folders);
    }

    @Override
    public void addFolder(String folderName) {
        if (folderName == null || folderName.trim().isEmpty()) {
            return;
        }
        String clean = folderName.trim();
        AppConfig config = configRepository.loadConfig();
        List<String> folders = config.getFolders();
        if (folders == null) {
            folders = new ArrayList<>();
            config.setFolders(folders);
        }
        if (!folders.contains(clean)) {
            folders.add(clean);
            configRepository.saveConfig(config);
            log.info("Added new session category: {}", clean);
        }
    }

    @Override
    public void renameFolder(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.trim().isEmpty() || newName.trim().isEmpty()) {
            return;
        }
        String cleanNew = newName.trim();
        AppConfig config = configRepository.loadConfig();
        List<String> folders = config.getFolders();
        if (folders != null) {
            int idx = folders.indexOf(oldName);
            if (idx >= 0) {
                folders.set(idx, cleanNew);
                configRepository.saveConfig(config);
            }
        }

        // 级联更新所有子会话的 folderName
        List<SessionConfig> sessions = sessionRepository.findAll();
        boolean changed = false;
        for (SessionConfig session : sessions) {
            if (oldName.equals(session.getFolderName())) {
                session.setFolderName(cleanNew);
                changed = true;
            }
        }
        if (changed) {
            sessionRepository.saveAll(sessions);
            log.info("Renamed folder from [{}] to [{}], cascaded to sessions", oldName, cleanNew);
        }
    }

    @Override
    public void deleteFolder(String folderName, String fallbackFolder) {
        if (folderName == null || folderName.trim().isEmpty()) {
            return;
        }
        String targetFallback = (fallbackFolder != null && !fallbackFolder.isBlank())
                ? fallbackFolder.trim()
                : AppConstants.DEFAULT_FOLDER;

        AppConfig config = configRepository.loadConfig();
        List<String> folders = config.getFolders();
        if (folders != null) {
            folders.remove(folderName);
            if (!folders.contains(targetFallback)) {
                folders.add(targetFallback);
            }
            configRepository.saveConfig(config);
        }

        // 级联平滑迁移所有属于该分类的会话
        List<SessionConfig> sessions = sessionRepository.findAll();
        boolean changed = false;
        for (SessionConfig session : sessions) {
            if (folderName.equals(session.getFolderName())) {
                session.setFolderName(targetFallback);
                changed = true;
            }
        }
        if (changed) {
            sessionRepository.saveAll(sessions);
            log.info("Deleted folder [{}], migrated sessions to [{}]", folderName, targetFallback);
        }
    }

    @Override
    public SessionConfig duplicateSession(String sessionId, String newName) {
        Optional<SessionConfig> found = sessionRepository.findById(sessionId);
        if (found.isEmpty()) {
            throw new IllegalArgumentException("Session not found: " + sessionId);
        }
        SessionConfig original = found.get();
        String targetName = (newName != null && !newName.isBlank())
                ? newName.trim()
                : original.getDisplayName() + "_Copy";
        SessionConfig cloned = original.cloneWithNewName(targetName);
        sessionRepository.save(cloned);
        log.info("Duplicated session [{}] as [{}]", original.getId(), cloned.getId());
        return cloned;
    }

    @Override
    public void moveSession(String sessionId, String targetFolder) {
        Optional<SessionConfig> found = sessionRepository.findById(sessionId);
        if (found.isEmpty()) {
            throw new IllegalArgumentException("Session not found: " + sessionId);
        }
        SessionConfig session = found.get();
        String folder = (targetFolder != null && !targetFolder.isBlank()) ? targetFolder.trim() : AppConstants.DEFAULT_FOLDER;
        session.setFolderName(folder);
        sessionRepository.save(session);
        log.info("Moved session [{}] to folder [{}]", sessionId, folder);
    }

    @Override
    public ValidationResult validateSession(SessionConfig session) {
        if (session == null) {
            return ValidationResult.error("Session configuration cannot be null");
        }
        return session.validate();
    }
}
