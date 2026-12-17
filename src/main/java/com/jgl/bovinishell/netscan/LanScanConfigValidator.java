package com.jgl.bovinishell.netscan;

import com.jgl.bovinishell.netscan.model.LanScanConfig;

import java.util.List;

/**
 * 局域网扫描参数校验器（完全对等 QuickPing 5 项参数边界规则）。
 */
public final class LanScanConfigValidator {

    /**
     * 校验错误枚举（供 UI 映射 i18n 提示及 MCP 返回英文错误说明）。
     */
    public enum ValidationError {
        INVALID_PREFIX("IP prefix must be in A.B.C format (e.g. 192.168.1)"),
        INVALID_START_HOST("Start host must be between 1 and 255"),
        INVALID_END_HOST("End host must be between 1 and 255"),
        START_GREATER_THAN_END("Start host must not be greater than end host"),
        INVALID_TIMEOUT("Timeout must be between 20 and 9999 ms"),
        INVALID_THREADS("Thread count must be between 1 and 128");

        private final String defaultMessage;

        ValidationError(String defaultMessage) {
            this.defaultMessage = defaultMessage;
        }

        public String getDefaultMessage() {
            return defaultMessage;
        }
    }

    /**
     * 校验结果不可变载体。
     *
     * @param valid  是否合法
     * @param config 合法时返回的规范化配置，失败时为 null
     * @param error  失败时的错误类型，成功时为 null
     */
    public record ValidationResult(boolean valid, LanScanConfig config, ValidationError error) {
        public static ValidationResult ok(LanScanConfig config) {
            return new ValidationResult(true, config, null);
        }

        public static ValidationResult fail(ValidationError error) {
            return new ValidationResult(false, null, error);
        }
    }

    private LanScanConfigValidator() {
    }

    /**
     * 解析并校验字符串表单输入。
     */
    public static ValidationResult validate(
            String rawPrefix,
            String rawStartHost,
            String rawEndHost,
            String rawTimeoutMs,
            String rawThreads,
            boolean resolveArp,
            boolean probeCommonPorts,
            List<Integer> portsToProbe
    ) {
        String prefix = normalizePrefix(rawPrefix);
        if (prefix == null) {
            return ValidationResult.fail(ValidationError.INVALID_PREFIX);
        }

        Integer startHost = parsePositiveInt(rawStartHost);
        if (startHost == null || startHost < LanScanConfig.MIN_HOST || startHost > LanScanConfig.MAX_HOST) {
            return ValidationResult.fail(ValidationError.INVALID_START_HOST);
        }

        Integer endHost = parsePositiveInt(rawEndHost);
        if (endHost == null || endHost < LanScanConfig.MIN_HOST || endHost > LanScanConfig.MAX_HOST) {
            return ValidationResult.fail(ValidationError.INVALID_END_HOST);
        }

        if (startHost > endHost) {
            return ValidationResult.fail(ValidationError.START_GREATER_THAN_END);
        }

        Integer timeoutMs = parsePositiveInt(rawTimeoutMs);
        if (timeoutMs == null || timeoutMs < LanScanConfig.MIN_TIMEOUT_MS || timeoutMs > LanScanConfig.MAX_TIMEOUT_MS) {
            return ValidationResult.fail(ValidationError.INVALID_TIMEOUT);
        }

        Integer threads = parsePositiveInt(rawThreads);
        if (threads == null || threads < LanScanConfig.MIN_THREADS || threads > LanScanConfig.MAX_THREADS) {
            return ValidationResult.fail(ValidationError.INVALID_THREADS);
        }

        return ValidationResult.ok(new LanScanConfig(
                prefix,
                startHost,
                endHost,
                timeoutMs,
                threads,
                resolveArp,
                probeCommonPorts,
                portsToProbe
        ));
    }

    /**
     * 直接校验已构造的配置对象。
     */
    public static ValidationResult validate(LanScanConfig config) {
        if (config == null) {
            return ValidationResult.fail(ValidationError.INVALID_PREFIX);
        }
        return validate(
                config.prefix(),
                String.valueOf(config.startHost()),
                String.valueOf(config.endHost()),
                String.valueOf(config.timeoutMs()),
                String.valueOf(config.threads()),
                config.resolveArp(),
                config.probeCommonPorts(),
                config.portsToProbe()
        );
    }

    /**
     * 规范化并校验 IPv4 前三段前缀（允许末尾冗余点号如 {@code 192.168.1.}）。
     *
     * @return 合法时返回规范化后的 {@code A.B.C}，非法返回 null
     */
    public static String normalizePrefix(String rawPrefix) {
        if (rawPrefix == null) {
            return null;
        }
        String trimmed = rawPrefix.trim();
        if (trimmed.endsWith(".")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.isEmpty() || trimmed.length() > 15) {
            return null;
        }
        String[] parts = trimmed.split("\\.", -1);
        if (parts.length != 3) {
            return null;
        }
        int[] octets = new int[3];
        for (int i = 0; i < 3; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) {
                return null;
            }
            for (int c = 0; c < part.length(); c++) {
                if (!Character.isDigit(part.charAt(c))) {
                    return null;
                }
            }
            int val = Integer.parseInt(part);
            if (val < 0 || val > 255) {
                return null;
            }
            octets[i] = val;
        }
        return octets[0] + "." + octets[1] + "." + octets[2];
    }

    /**
     * 将 IPv4 字符串解析为大端（网络字节序）32 位无符号整型字节数组。
     */
    public static byte[] parseIpv4Bytes(String ip) {
        if (ip == null) {
            return null;
        }
        String[] parts = ip.trim().split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] bytes = new byte[4];
        for (int i = 0; i < 4; i++) {
            Integer v = parsePositiveInt(parts[i]);
            if (v == null || v < 0 || v > 255) {
                return null;
            }
            bytes[i] = (byte) (v & 0xFF);
        }
        return bytes;
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || trimmed.length() > 6) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (!Character.isDigit(trimmed.charAt(i))) {
                return null;
            }
        }
        try {
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
