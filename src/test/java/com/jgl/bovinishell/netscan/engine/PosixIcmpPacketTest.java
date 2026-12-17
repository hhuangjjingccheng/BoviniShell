package com.jgl.bovinishell.netscan.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 底层 ICMP 报文校验和、macOS/Linux 回包兼容解析与 Windows IPAddr 字节序单元测试。
 */
class PosixIcmpPacketTest {

    @Test
    @DisplayName("1. 验证 RFC 792 ICMP Echo Request 报文构造与校验和自检")
    void testIcmpEchoRequestAndChecksum() {
        byte[] packet = PosixIcmpJnaBridge.buildEchoRequestPacket(0x1234, 42);
        assertEquals(40, packet.length);
        assertEquals(8, packet[0] & 0xFF); // Echo Request
        assertEquals(0, packet[1] & 0xFF); // Code 0
        // 含校验和的完整报文再次计算校验和应为 0
        assertEquals(0, PosixIcmpJnaBridge.computeIcmpChecksum(packet, packet.length));
    }

    @Test
    @DisplayName("2. 验证 Linux（无 IPv4 头）与 macOS（含 20B IPv4 头）ICMP Echo Reply 匹配解析")
    void testEchoReplyMatchingLinuxAndMac() {
        byte[] linuxReply = PosixIcmpJnaBridge.buildEchoRequestPacket(0x1234, 99);
        linuxReply[0] = 0; // Echo Reply
        assertTrue(PosixIcmpJnaBridge.isMatchingEchoReply(linuxReply, linuxReply.length, 99));
        assertFalse(PosixIcmpJnaBridge.isMatchingEchoReply(linuxReply, linuxReply.length, 100));

        // 模拟 macOS SOCK_DGRAM IPPROTO_ICMP 返回带 20B IPv4 头部的响应
        byte[] macReply = new byte[20 + linuxReply.length];
        macReply[0] = 0x45; // IPv4, IHL = 5 (20 bytes)
        System.arraycopy(linuxReply, 0, macReply, 20, linuxReply.length);
        assertTrue(PosixIcmpJnaBridge.isMatchingEchoReply(macReply, macReply.length, 99));
        assertFalse(PosixIcmpJnaBridge.isMatchingEchoReply(macReply, macReply.length, 7));
    }

    @Test
    @DisplayName("3. 验证 Windows IPAddr 字节序转换与系统 ping 输出 RTT 正则解析")
    void testWinIpAddrAndProcessFallbackRttParsing() {
        int addr = WindowsIcmpJnaBridge.ipv4BytesToWinIpAddr(new byte[]{(byte) 192, (byte) 168, 1, 10});
        assertEquals(192, addr & 0xFF);
        assertEquals(168, (addr >>> 8) & 0xFF);
        assertEquals(1, (addr >>> 16) & 0xFF);
        assertEquals(10, (addr >>> 24) & 0xFF);

        assertEquals(3, ProcessPingFallbackEngine.parseRttMs("64 bytes from 192.168.1.1: icmp_seq=0 ttl=64 time=2.741 ms", 99));
        assertEquals(1, ProcessPingFallbackEngine.parseRttMs("来自 192.168.1.1 的回复: 字节=32 时间<1ms TTL=64", 99));
        assertEquals(15, ProcessPingFallbackEngine.parseRttMs("Reply from 10.0.0.1: bytes=32 time=15ms TTL=64", 99));
    }
}
