package com.jgl.bovinishell.connection.impl;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.jgl.bovinishell.config.I18nKeys;
import com.jgl.bovinishell.config.SessionConfig;
import com.jgl.bovinishell.connection.ConnectionProvider;
import com.jgl.bovinishell.connection.TerminalConnection;
import com.jgl.bovinishell.core.AppExecutors;
import com.jgl.bovinishell.exception.ErrorCode;
import com.jgl.bovinishell.exception.ServerException;
import com.jgl.bovinishell.serial.SerialLineConfig;
import com.jgl.bovinishell.serial.SerialPortChannel;
import com.jgl.bovinishell.serial.SerialPortDiscoveryService;
import com.jgl.bovinishell.utils.I18nUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.CompletableFuture;

/**
 * Serial / COM 硬件串口与网络交换机 Console 连接策略提供者 (SerialConnectionProvider)。
 */
@Singleton
public class SerialConnectionProvider implements ConnectionProvider {
    private static final Logger log = LoggerFactory.getLogger(SerialConnectionProvider.class);

    private final SerialPortDiscoveryService discoveryService;

    @Inject
    public SerialConnectionProvider(SerialPortDiscoveryService discoveryService) {
        this.discoveryService = discoveryService != null ? discoveryService : new SerialPortDiscoveryService();
    }

    public SerialConnectionProvider() {
        this(new SerialPortDiscoveryService());
    }

    @Override
    public String getProtocol() {
        return SessionConfig.PROTOCOL_SERIAL;
    }

    @Override
    public int getPriority() {
        return 60; // 高于容器 (50) 与默认 SSH (10)
    }

    @Override
    public boolean supports(SessionConfig config) {
        return config != null && config.isSerial();
    }

    @Override
    public CompletableFuture<TerminalConnection> openConnection(SessionConfig config) {
        CompletableFuture<TerminalConnection> future = new CompletableFuture<>();
        AppExecutors.connection().execute(() -> {
            try {
                SerialLineConfig lineCfg = SerialLineConfig.fromSessionConfig(config);
                if (lineCfg.portName().isEmpty()) {
                    throw new ServerException(ErrorCode.SERVER_SERIAL_CONNECT_FAILED,
                            I18nUtils.getString(I18nKeys.SERIAL_ERR_PORT_EMPTY));
                }
                log.info("Opening serial port [{}] ({} {}, flow={}, lineDelay={}ms)...",
                        lineCfg.portName(), lineCfg.baudRate(), lineCfg.framingSummary(),
                        lineCfg.flowControl(), lineCfg.interLineDelayMs());

                SerialPortChannel channel = discoveryService.openChannel(lineCfg);
                SerialConnection conn = new SerialConnection(config, channel, lineCfg);
                future.complete(conn);
            } catch (SecurityException se) {
                log.warn("Serial port permission denied for [{}]: {}", config.getSerialPortName(), se.getMessage());
                future.completeExceptionally(new ServerException(
                        ErrorCode.SERVER_SERIAL_PERMISSION_DENIED,
                        I18nUtils.getString(I18nKeys.ERROR_SERVER_SERIAL_PERMISSION) + " [" + config.getSerialPortName() + "]",
                        se
                ));
            } catch (ServerException se) {
                future.completeExceptionally(se);
            } catch (Throwable t) {
                log.error("Failed to open serial connection [{}]: {}", config.getSerialPortName(), t.getMessage());
                future.completeExceptionally(new ServerException(
                        ErrorCode.SERVER_SERIAL_CONNECT_FAILED,
                        I18nUtils.getString(I18nKeys.ERROR_SERVER_SERIAL_CONNECT) + ": " + t.getMessage(),
                        t
                ));
            }
        });
        return future;
    }
}
