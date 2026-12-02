package com.jgl.bovinishell.remotedesktop.vnc;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * RFB 3.8 标准 16 字节像素格式描述 (PIXEL_FORMAT)。
 * <p>
 * 支持 24-bit TrueColor (32bpp RGB888)、16-bit 高速色彩 (RGB565) 与 8-bit 极低带宽色彩 (BGR233)，
 * 并提供零对象分配的内联像素到 {@code BufferedImage.TYPE_INT_ARGB_PRE} 转换。
 */
public record VncPixelFormat(
        int bitsPerPixel,
        int depth,
        boolean bigEndian,
        boolean trueColor,
        int redMax,
        int greenMax,
        int blueMax,
        int redShift,
        int greenShift,
        int blueShift
) {

    /**
     * 32-bpp / 24-bit TrueColor (小端序 0x00RRGGBB)，直接对齐 Java {@code TYPE_INT_ARGB_PRE}。
     */
    public static VncPixelFormat rgb888() {
        return new VncPixelFormat(32, 24, false, true, 255, 255, 255, 16, 8, 0);
    }

    /**
     * 16-bpp RGB565 中等带宽模式。
     */
    public static VncPixelFormat rgb565() {
        return new VncPixelFormat(16, 16, false, true, 31, 63, 31, 11, 5, 0);
    }

    /**
     * 8-bpp BGR233 极低带宽跨公网模式。
     */
    public static VncPixelFormat bgr233() {
        return new VncPixelFormat(8, 8, false, true, 7, 7, 3, 0, 3, 6);
    }

    /**
     * 根据会话配置的色彩位深 (8 / 16 / 24) 返回对应的标准客户端像素格式。
     */
    public static VncPixelFormat forColorDepth(int colorDepth) {
        if (colorDepth <= 8) {
            return bgr233();
        }
        if (colorDepth <= 16) {
            return rgb565();
        }
        return rgb888();
    }

    public static VncPixelFormat readFrom(DataInputStream in) throws IOException {
        int bpp = in.readUnsignedByte();
        int depth = in.readUnsignedByte();
        boolean bigEndian = in.readUnsignedByte() != 0;
        boolean trueColor = in.readUnsignedByte() != 0;
        int rMax = in.readUnsignedShort();
        int gMax = in.readUnsignedShort();
        int bMax = in.readUnsignedShort();
        int rShift = in.readUnsignedByte();
        int gShift = in.readUnsignedByte();
        int bShift = in.readUnsignedByte();
        in.skipBytes(3); // 3 bytes padding
        return new VncPixelFormat(bpp, depth, bigEndian, trueColor, rMax, gMax, bMax, rShift, gShift, bShift);
    }

    public void writeTo(DataOutputStream out) throws IOException {
        out.writeByte(bitsPerPixel);
        out.writeByte(depth);
        out.writeByte(bigEndian ? 1 : 0);
        out.writeByte(trueColor ? 1 : 0);
        out.writeShort(redMax);
        out.writeShort(greenMax);
        out.writeShort(blueMax);
        out.writeByte(redShift);
        out.writeByte(greenShift);
        out.writeByte(blueShift);
        out.writeByte(0);
        out.writeByte(0);
        out.writeByte(0);
    }

    public int bytesPerPixel() {
        return Math.max(1, (bitsPerPixel + 7) / 8);
    }

    /**
     * RFC 6143 §7.7.6 ZRLE 紧凑像素 (CPIXEL) 字节宽度：
     * 当 TrueColor、32bpp、depth <= 24 且 RGB 完美装入低 24 位或高 24 位时使用 3 字节紧凑表示。
     */
    public int bytesPerCpixel() {
        if (trueColor && bitsPerPixel == 32 && depth <= 24) {
            boolean fitsLow24 = maxChannelBitIndex() < 24;
            boolean fitsHigh24 = minChannelShift() >= 8;
            if (fitsLow24 || fitsHigh24) {
                return 3;
            }
        }
        return bytesPerPixel();
    }

    public boolean isCpixelShiftedHigh24() {
        return bytesPerCpixel() == 3 && !(maxChannelBitIndex() < 24) && minChannelShift() >= 8;
    }

    private int minChannelShift() {
        return Math.min(redShift, Math.min(greenShift, blueShift));
    }

    private int maxChannelBitIndex() {
        int rTop = redShift + bitsNeeded(redMax);
        int gTop = greenShift + bitsNeeded(greenMax);
        int bTop = blueShift + bitsNeeded(blueMax);
        return Math.max(rTop, Math.max(gTop, bTop)) - 1;
    }

    private static int bitsNeeded(int maxVal) {
        if (maxVal <= 0) {
            return 0;
        }
        return 32 - Integer.numberOfLeadingZeros(maxVal);
    }

    /**
     * 从字节数组中解码单个原始像素并转换为 {@code 0xFFRRGGBB} (TYPE_INT_ARGB_PRE, alpha=0xFF)。
     */
    public int decodePixel(byte[] buf, int offset) {
        int raw = readRawValue(buf, offset, bytesPerPixel());
        return toArgbPre(raw);
    }

    /**
     * 从 ZRLE CPIXEL 字节数组中解码单个紧凑像素并转换为 {@code 0xFFRRGGBB}。
     */
    public int decodeCpixel(byte[] buf, int offset) {
        int cpBytes = bytesPerCpixel();
        if (cpBytes == 3) {
            int raw24;
            if (bigEndian) {
                raw24 = ((buf[offset] & 0xFF) << 16)
                        | ((buf[offset + 1] & 0xFF) << 8)
                        | (buf[offset + 2] & 0xFF);
            } else {
                raw24 = (buf[offset] & 0xFF)
                        | ((buf[offset + 1] & 0xFF) << 8)
                        | ((buf[offset + 2] & 0xFF) << 16);
            }
            if (isCpixelShiftedHigh24()) {
                raw24 <<= 8;
            }
            return toArgbPre(raw24);
        }
        return decodePixel(buf, offset);
    }

    public int readRawValue(byte[] buf, int offset, int bppBytes) {
        return switch (bppBytes) {
            case 1 -> buf[offset] & 0xFF;
            case 2 -> bigEndian
                    ? (((buf[offset] & 0xFF) << 8) | (buf[offset + 1] & 0xFF))
                    : ((buf[offset] & 0xFF) | ((buf[offset + 1] & 0xFF) << 8));
            default -> bigEndian
                    ? (((buf[offset] & 0xFF) << 24)
                    | ((buf[offset + 1] & 0xFF) << 16)
                    | ((buf[offset + 2] & 0xFF) << 8)
                    | (buf[offset + 3] & 0xFF))
                    : ((buf[offset] & 0xFF)
                    | ((buf[offset + 1] & 0xFF) << 8)
                    | ((buf[offset + 2] & 0xFF) << 16)
                    | ((buf[offset + 3] & 0xFF) << 24));
        };
    }

    public int toArgbPre(int rawPixel) {
        if (bitsPerPixel == 32 && redMax == 255 && greenMax == 255 && blueMax == 255
                && redShift == 16 && greenShift == 8 && blueShift == 0) {
            return 0xFF000000 | (rawPixel & 0x00FFFFFF);
        }
        int r = scaleChannel((rawPixel >>> redShift) & redMax, redMax);
        int g = scaleChannel((rawPixel >>> greenShift) & greenMax, greenMax);
        int b = scaleChannel((rawPixel >>> blueShift) & blueMax, blueMax);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int scaleChannel(int value, int max) {
        if (max <= 0) {
            return 0;
        }
        if (max == 255) {
            return value & 0xFF;
        }
        return (value * 255 + (max / 2)) / max;
    }
}
