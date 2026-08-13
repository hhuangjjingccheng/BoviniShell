package com.jgl.bovinishell.utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.security.Provider;
import java.security.Security;
import java.util.Map;

/**
 * BouncyCastle 安全提供者初始化器。
 *
 * 解决问题：在 Fat JAR (maven-shade-plugin) 环境下，BouncyCastle 的 JAR 签名被破坏，
 * 导致 JCE (Java Cryptography Extension) 无法认证 BC Provider，抛出异常：
 *   NoSuchProviderException: JCE cannot authenticate the provider BC
 *
 * 解决方案：
 * 1. 注册 BC Provider 到 java.security.Security
 * 2. 通过反射预填充 JceSecurity.verificationResults，绕过 JCE 的签名验证
 *    （JceSecurity 验证逻辑：get(p)==null → 验证 → put(p, result)；
 *     若 result instanceof Exception → 抛 SecurityException。
 *     我们直接 put 一个非 null、非 Exception 的值即可跳过验证）
 *
 * 必须在任何 JCE 操作（SSH连接、密钥生成等）之前调用。
 */
public final class BCSecurityInitializer {

    private static final Logger log = LoggerFactory.getLogger(BCSecurityInitializer.class);
    private static volatile boolean initialized = false;

    private BCSecurityInitializer() {}

    /**
     * 初始化 BouncyCastle Provider 并绕过 JCE 签名验证。
     * 线程安全，可多次调用，只会执行一次。
     */
    public static synchronized void init() {
        if (initialized) return;
        initialized = true;

        Provider bcProvider = new org.bouncycastle.jce.provider.BouncyCastleProvider();

        // 1. 注册 BC Provider
        if (Security.getProvider("BC") == null) {
            Security.addProvider(bcProvider);
            log.info("BouncyCastle provider registered");
        }

        // 2. 反射绕过 JCE 签名验证
//        bypassJceVerification(bcProvider);
    }

    /**
     * 通过反射向 javax.crypto.JceSecurity.verificationResults 注入"已验证"标记，
     * 使 JCE 跳过对 BC Provider 的 JAR 签名检查。
     *
     * JDK 内部逻辑（简化）：
     *   Object o = verificationResults.get(provider);
     *   if (o == null) { o = doVerify(provider); verificationResults.put(provider, o); }
     *   if (o instanceof Exception) throw new SecurityException(...);
     *
     * 注入 Boolean.TRUE 后：o != null（跳过验证）且 o 不是 Exception（不抛异常）。
     */
    @SuppressWarnings("unchecked")
    private static void bypassJceVerification(Provider provider) {
        try {
            Class<?> jceSecurityClass = Class.forName("javax.crypto.JceSecurity");

            // 查找 verificationResults 字段（不同 JDK 版本可能类型不同）
            Field verificationResultsField = findField(jceSecurityClass, "verificationResults");
            if (verificationResultsField == null) {
                log.warn("JceSecurity.verificationResults field not found, JCE bypass skipped");
                return;
            }

            verificationResultsField.setAccessible(true);
            Map<Provider, Object> map = (Map<Provider, Object>) verificationResultsField.get(null);

            // 注入非 null、非 Exception 的值，使 JCE 认为该 Provider 已通过验证
            map.put(provider, Boolean.TRUE);
            log.debug("JCE verification bypass applied for provider: {}", provider.getName());

        } catch (ClassNotFoundException e) {
            log.warn("javax.crypto.JceSecurity class not found, JCE bypass skipped");
        } catch (Exception e) {
            log.warn("Failed to bypass JCE verification via reflection", e);
        }
    }

    /**
     * 在类中查找指定名称的字段，兼容字段名变更。
     */
    private static Field findField(Class<?> clazz, String fieldName) {
        // 1. 精确匹配字段名
        try {
            return clazz.getDeclaredField(fieldName);
        } catch (NoSuchFieldException e) {
            // continue
        }
        // 2. 模糊匹配（包含字段名片段的 Map 类型字段）
        for (Field f : clazz.getDeclaredFields()) {
            if (f.getName().toLowerCase().contains(fieldName.toLowerCase())
                    && (f.getType().isAssignableFrom(Map.class)
                        || f.getType().isAssignableFrom(java.util.concurrent.ConcurrentMap.class))) {
                return f;
            }
        }
        return null;
    }
}
