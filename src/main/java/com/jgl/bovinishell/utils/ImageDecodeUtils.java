package com.jgl.bovinishell.utils;

import com.jgl.bovinishell.ui.AreaWallpaperRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Iterator;
import java.util.concurrent.Semaphore;

/**
 * 防 OOM 的安全图像子采样解码工具类。
 * <p>
 * 解决高分辨率（4K/8K/50MP+）壁纸与预览图在低堆内存（如 {@code -Xmx512m}）环境下直接调用
 * {@link ImageIO#read(File)} 导致瞬时分配数百 MB 原始像素缓冲区从而触发 {@link OutOfMemoryError} 的问题：
 * <ol>
 *   <li>先仅解析图片文件头获取原始宽高（几乎零像素内存占用）；</li>
 *   <li>结合目标最大边长 {@code maxDimension} 与单次解码像素上限（{@link #MAX_DECODE_PIXELS}）计算安全子采样步长；</li>
 *   <li>通过 {@link ImageReadParam#setSourceSubsampling(int, int, int, int)} 在底层解码器阶段直接跳过冗余像素；</li>
 *   <li>通过全局信号量限制并发重型解码数量，杜绝多区域/多预览同时解码产生瞬时内存洪峰；</li>
 *   <li>缩放后立即 {@link BufferedImage#flush()} 释放临时缓冲，并在极端内存紧张时兜底回收二级渲染缓存。</li>
 * </ol>
 */
public final class ImageDecodeUtils {
    private static final Logger log = LoggerFactory.getLogger(ImageDecodeUtils.class);

    /**
     * 单次底层解码允许的最大像素数（800 万像素，ARGB 约 32MB），防止超大分辨率原图瞬间击穿 JVM 堆内存。
     */
    public static final long MAX_DECODE_PIXELS = 8_000_000L;

    /**
     * 设置对话框壁纸预览卡片推荐最大边长（640px 足以覆盖 2x Retina 缩略图清晰度，单张内存仅约 1MB）。
     */
    public static final int PREVIEW_MAX_DIMENSION = 640;

    /**
     * 全局并发解码节流信号量：同一时刻最多允许 2 个后台线程进行重型图像解码，避免 7 区域并发解码引发堆内存峰值叠加。
     */
    private static final Semaphore DECODE_PERMITS = new Semaphore(2, true);

    /**
     * 安全解码结果，同时保留目标缩放图像与文件头探测出的真实原始分辨率。
     */
    public record DecodedImageResult(BufferedImage image, int originalWidth, int originalHeight) {
    }

    private ImageDecodeUtils() {
    }

    /**
     * 计算安全的底层子采样步长。
     *
     * @param origW        原图宽度
     * @param origH        原图高度
     * @param maxDimension 目标最大边长（<= 0 表示仅按像素总量上限限制）
     * @return 子采样步长（>= 1）
     */
    public static int computeSafeSubsampling(int origW, int origH, int maxDimension) {
        if (origW <= 0 || origH <= 0) {
            return 1;
        }
        int longEdge = Math.max(origW, origH);
        // 保留 2x 超采样余量以保证后续双线性缩图的抗锯齿清晰度
        int subByDim = (maxDimension > 0 && longEdge > maxDimension * 2)
                ? Math.max(1, longEdge / (maxDimension * 2))
                : 1;
        long totalPixels = (long) origW * (long) origH;
        int subByPixels = (totalPixels > MAX_DECODE_PIXELS)
                ? Math.max(1, (int) Math.ceil(Math.sqrt((double) totalPixels / MAX_DECODE_PIXELS)))
                : 1;
        return Math.max(subByDim, subByPixels);
    }

    /**
     * 安全子采样并缩放到不超过 {@code maxDimension} 的图像（不抛 OOM）。
     *
     * @param file         图片文件
     * @param maxDimension 最大边长限制（像素）
     * @return 解码并缩放后的图像；若文件不可读、格式不支持或内存不足则返回 {@code null}
     */
    public static BufferedImage decodeDownsampled(File file, int maxDimension) {
        DecodedImageResult res = decodeWithOriginalSize(file, maxDimension);
        return res != null ? res.image() : null;
    }

    /**
     * 安全子采样解码图像，并返回缩放后的图像及原图真实尺寸。
     *
     * @param file         图片文件
     * @param maxDimension 最大边长限制（像素）
     * @return 解码结果，失败返回 {@code null}
     */
    public static DecodedImageResult decodeWithOriginalSize(File file, int maxDimension) {
        if (file == null || !file.exists() || !file.isFile() || !file.canRead()) {
            return null;
        }
        boolean acquired = false;
        try {
            DECODE_PERMITS.acquire();
            acquired = true;
            return doDecodeInternal(file, maxDimension);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return null;
        } catch (OutOfMemoryError oom) {
            log.warn("图像解码触发堆内存不足，已主动回收壁纸二级渲染缓存并降级跳过: {}", file.getAbsolutePath());
            try {
                AreaWallpaperRenderer.clearL2Cache();
            } catch (Throwable ignored) {
            }
            return null;
        } catch (Exception e) {
            log.debug("安全解码图片失败 [{}]: {}", file.getAbsolutePath(), e.getMessage());
            return null;
        } finally {
            if (acquired) {
                DECODE_PERMITS.release();
            }
        }
    }

    private static DecodedImageResult doDecodeInternal(File file, int maxDimension) throws IOException {
        try (ImageInputStream iis = ImageIO.createImageInputStream(file)) {
            if (iis == null) {
                return null;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(iis);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, true, true);
                int origW = reader.getWidth(0);
                int origH = reader.getHeight(0);
                if (origW <= 0 || origH <= 0) {
                    return null;
                }

                ImageReadParam param = reader.getDefaultReadParam();
                int sub = computeSafeSubsampling(origW, origH, maxDimension);
                if (sub > 1) {
                    param.setSourceSubsampling(sub, sub, 0, 0);
                }

                BufferedImage decoded = reader.read(0, param);
                if (decoded == null || decoded.getWidth() <= 0 || decoded.getHeight() <= 0) {
                    return null;
                }

                BufferedImage scaled = scaleDownIfNeeded(decoded, maxDimension);
                if (scaled != decoded) {
                    decoded.flush();
                }
                return new DecodedImageResult(scaled, origW, origH);
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * 若图像任一边超出 {@code maxDimension}，按等比例高质量缩放到目标尺寸并转为标准 ARGB 格式。
     */
    public static BufferedImage scaleDownIfNeeded(BufferedImage src, int maxDimension) {
        if (src == null || maxDimension <= 0) {
            return src;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        int longEdge = Math.max(w, h);
        if (longEdge <= maxDimension) {
            return src;
        }
        double scale = (double) maxDimension / longEdge;
        int dstW = Math.max(1, (int) Math.round(w * scale));
        int dstH = Math.max(1, (int) Math.round(h * scale));
        BufferedImage dst = new BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g2 = dst.createGraphics();
        try {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.drawImage(src, 0, 0, dstW, dstH, null);
        } finally {
            g2.dispose();
        }
        return dst;
    }
}
