package com.jgl.mobaxtermfx.ssh;

import com.jgl.mobaxtermfx.config.SessionConfig;
import org.apache.sshd.client.channel.ChannelShell;
import com.jediterm.terminal.TtyConnector;

import java.awt.Dimension;
import java.io.*;
import java.nio.charset.StandardCharsets;

@SuppressWarnings("deprecation")
/**
 * TTY 连接器实现，负责桥接 JediTerm 终端模拟器和 JSch 的 SSH Shell 通道。
 */
public class SshTtyConnector implements TtyConnector {

    /** sshService 属性 */
    private final SshService sshService;
    /** channel 属性 */
    private ChannelShell channel;
    /** reader 属性 */
    private InputStreamReader reader;
    /** writer 属性 */
    private OutputStream writer;
    /** isConnected 属性 */
    private boolean isConnected = false;
    /** name 属性 */
    private final String name;
    /** pendingTermSize 属性 */
    private Dimension pendingTermSize;

    /**
     * SshTtyConnector 方法
     */
    public SshTtyConnector(SessionConfig config, SshService sshService) {
        this.sshService = sshService;
        this.name = config.getHost();
        
        if (sshService.getSession() != null) {
            try {
                channel = sshService.getSession().createShellChannel();
                channel.setPtyType("xterm-256color");
                channel.setPtyColumns(120);
                channel.setPtyLines(40);

                PipedInputStream in = new PipedInputStream();
                PipedOutputStream out = new PipedOutputStream(in);
                channel.setOut(out);
                channel.setErr(out);

                PipedOutputStream inWrite = new PipedOutputStream();
                PipedInputStream inRead = new PipedInputStream(inWrite);
                channel.setIn(inRead);

                reader = new InputStreamReader(in, StandardCharsets.UTF_8);
                writer = inWrite;

                channel.open();
                isConnected = true;
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    @Override
    public void close() {
        if (channel != null) {
            try {
                channel.close();
            } catch (Exception ignored) {
            }
        }
        if (sshService != null) {
            sshService.disconnect();
        }
        isConnected = false;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public int read(char[] chars, int offset, int length) throws IOException {
        if (reader != null) {
            return reader.read(chars, offset, length);
        }
        return -1;
    }

    @Override
    public void write(byte[] bytes) throws IOException {
        if (writer != null) {
            writer.write(bytes);
            writer.flush();
        }
    }

    @Override
    public boolean isConnected() {
        return isConnected;
    }

    @Override
    public void write(String s) throws IOException {
        write(s.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public int waitFor() throws InterruptedException {
        // 等待进程结束。SSH 通道我们可以直接返回 0
        while (isConnected) {
            Thread.sleep(100);
        }
        return 0;
    }
    
    @Override
    public boolean ready() throws IOException {
        return reader != null && reader.ready();
    }

    @Override
    public void resize(Dimension termSize, Dimension pixelSize) {
        pendingTermSize = termSize;
        if (channel != null && termSize != null) {
            try {
                channel.sendWindowChange(termSize.width, termSize.height);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
    }

}
