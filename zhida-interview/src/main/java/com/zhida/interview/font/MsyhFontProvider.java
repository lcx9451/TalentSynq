package com.zhida.interview.font;

import lombok.extern.slf4j.Slf4j;
import org.apache.fontbox.ttf.TrueTypeCollection;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 中文字体提供器：优先使用 Windows 微软雅黑 C:\\Windows\\Fonts\\msyh.ttc，
 * 其次兼容 macOS / Linux 常见中文字体，供 openhtmltopdf 导出 PDF 使用。
 */
@Slf4j
public final class MsyhFontProvider {

    /** 候选字体文件：与 CSS font-family "Microsoft YaHei" 对应的物理字体。 */
    private static final List<String> CANDIDATES = List.of(
            // 单字体 ttf 优先（完整字形表，嵌入子集可靠）；ttc 提取作为兜底
            "C:/Windows/Fonts/simhei.ttf",
            "C:/Windows/Fonts/msyh.ttf",
            "C:/Windows/Fonts/simkai.ttf",
            "C:/Windows/Fonts/msyh.ttc",
            "C:/Windows/Fonts/simsun.ttc",
            "/System/Library/Fonts/PingFang.ttc",
            "/usr/share/fonts/truetype/wqy/wqy-microhei.ttc",
            "/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc",
            "/usr/share/fonts/wqy-microhei/wqy-microhei.ttc");

    private MsyhFontProvider() {
    }

    /**
     * 返回可用的字体文件，找不到返回 null。
     * 若为 .ttc 集合则提取第一个字体到临时 .ttf 文件（TrueTypeCollection.close 后句柄仍可用），
     * openhtmltopdf 1.0.10 的 useFont(File, family) 对 .ttc 无法直接解析出字形。
     */
    public static File fontFile() {
        for (String path : CANDIDATES) {
            Path p = Path.of(path);
            if (!Files.isReadable(p)) {
                continue;
            }
            String lower = p.getFileName().toString().toLowerCase();
            if (lower.endsWith(".ttf") || lower.endsWith(".otf")) {
                return p.toFile();
            }
            if (lower.endsWith(".ttc")) {
                File ttf = extractFirstFont(p.toFile());
                if (ttf != null) {
                    return ttf;
                }
            }
        }
        log.warn("未找到可用的中文字体文件，PDF 中文可能无法渲染");
        return null;
    }

    private static File extractFirstFont(File ttc) {
        try (TrueTypeCollection collection = new TrueTypeCollection(ttc)) {
            final File[] out = new File[1];
            collection.processAllFonts(font -> {
                if (out[0] == null) {
                    Path tmp = Files.createTempFile("zhida-font-", ".ttf");
                    try (var is = font.getOriginalData(); var os = Files.newOutputStream(tmp)) {
                        is.transferTo(os);
                    } catch (Exception e) {
                        throw new RuntimeException("提取字体失败", e);
                    }
                    out[0] = tmp.toFile();
                }
            });
            if (out[0] != null) {
                log.info("已从 {} 提取字体: {}", ttc.getAbsolutePath(), out[0].getAbsolutePath());
            }
            return out[0];
        } catch (Exception e) {
            log.warn("解析字体集合 {} 失败: {}", ttc.getAbsolutePath(), e.getMessage());
            return null;
        }
    }
}
