package com.zhida.resume.service;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.zhida.common.exception.BizException;
import com.zhida.resume.dto.ResumeDtos.BaseInfo;
import com.zhida.resume.dto.ResumeDtos.EducationItem;
import com.zhida.resume.dto.ResumeDtos.ProjectItem;
import com.zhida.resume.dto.ResumeDtos.SkillVO;
import com.zhida.resume.dto.ResumeDtos.WorkItem;
import com.zhida.resume.service.ResumeAssembler.StructuredView;
import lombok.extern.slf4j.Slf4j;
import org.apache.fontbox.ttf.TrueTypeCollection;
import org.apache.fontbox.ttf.TrueTypeFont;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 简历 PDF 导出：openhtmltopdf 渲染，内嵌中文字体。
 * 字体加载顺序：
 * 1. classpath 字体文件（fonts/resume.ttf 等，打包可移植）；
 * 2. Windows 单字体文件 msyh.ttf / simhei.ttf（useFont(File, family)）；
 * 3. Windows 集合字体 msyh.ttc —— TrueTypeCollection 按 index 提取子字体
 *    （PDFBox 加载 ttc 必须指定 index，msyh.ttc index 0 = 微软雅黑常规）。
 */
@Slf4j
@Component
public class ResumePdfExporter {

    /** ttc 集合内各字面的索引按平台不同：Windows 雅黑常规体 = 0，Noto CJK 的简体中文 = 2。 */

    private static final String HTML_TEMPLATE = """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="utf-8"/>
            <style>
              @page { size: A4; margin: 42px 46px; }
              * { box-sizing: border-box; }
              * { font-weight: normal; font-style: normal; }
body { font-family: 'ResumeFont', sans-serif; font-size: 11pt; color: #2b2b2b; line-height: 1.5; }
              .name { font-size: 22pt; font-weight: 700; letter-spacing: 1px; }
              .intent { margin-top: 4px; color: #555; font-size: 10.5pt; }
              .contact { margin-top: 6px; color: #444; font-size: 10pt; }
              .section { margin-top: 16px; border-bottom: 2px solid #2f5b8f; padding-bottom: 2px; }
              .section-title { font-size: 13pt; font-weight: 700; color: #2f5b8f; }
              .entry { margin-top: 8px; }
              .entry-head { display: table; width: 100%; }
              .entry-title { display: table-cell; font-weight: 700; font-size: 11.5pt; }
              .entry-date { display: table-cell; text-align: right; color: #666; font-size: 9.5pt; }
              .entry-sub { color: #444; font-size: 10.5pt; margin-top: 1px; }
              .highlights { margin-top: 3px; white-space: pre-wrap; }
              .skills span { display: inline-block; border: 1px solid #bbb; border-radius: 3px;
                             padding: 1px 7px; margin: 2px 4px 2px 0; font-size: 10pt; background: #f5f7fa; }
              .summary { margin-top: 6px; white-space: pre-wrap; }
            </style>
            </head>
            <body>
              <div class="name">__NAME__</div>
              <div class="intent">求职意向：__INTENT__</div>
              <div class="contact">电话：__PHONE__&#160;&#160;|&#160;&#160;邮箱：__EMAIL__</div>
              __BODY__
            </body>
            </html>
            """;

    private static final String SECTION =
            "<div class=\"section\"><span class=\"section-title\">__TITLE__</span></div>__BODY__";

    private static final String ENTRY = """
            <div class="entry">
              <div class="entry-head">
                <span class="entry-title">__TITLE__</span>
                <span class="entry-date">__START__ ~ __END__</span>
              </div>
              <div class="entry-sub">__SUB__</div>
              <div class="highlights">__HIGHLIGHTS__</div>
            </div>
            """;

    /** 渲染整份简历为 PDF 字节流。 */
    public byte[] export(StructuredView view) {
        String html = renderHtml(view);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfRendererBuilder builder = new PdfRendererBuilder();
            builder.useFastMode();
            loadFont(builder);
            builder.withHtmlContent(html, null);
            builder.toStream(out);
            builder.run();
            return out.toByteArray();
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("PDF 导出失败: " + e.getMessage());
        }
    }

    /** 结构化视图 → 排版 HTML。 */
    public String renderHtml(StructuredView view) {
        BaseInfo base = view.baseInfo() == null ? BaseInfo.empty() : view.baseInfo();
        StringBuilder body = new StringBuilder();

        if (notBlank(view.summary())) {
            body.append(SECTION
                    .replace("__TITLE__", "个人优势")
                    .replace("__BODY__", "<div class=\"summary\">" + escape(view.summary()) + "</div>"));
        }
        if (!view.educations().isEmpty()) {
            StringBuilder entries = new StringBuilder();
            for (EducationItem e : view.educations()) {
                entries.append(ENTRY
                        .replace("__TITLE__", escape(safe(e.school())))
                        .replace("__START__", safe(e.startDate()))
                        .replace("__END__", safe(e.endDate()))
                        .replace("__SUB__", escape(safe(e.major())
                                + (notBlank(e.degree()) ? " · " + e.degree() : "")))
                        .replace("__HIGHLIGHTS__", ""));
            }
            body.append(SECTION.replace("__TITLE__", "教育经历").replace("__BODY__", entries.toString()));
        }
        if (!view.works().isEmpty()) {
            StringBuilder entries = new StringBuilder();
            for (WorkItem w : view.works()) {
                entries.append(ENTRY
                        .replace("__TITLE__", escape(safe(w.company())))
                        .replace("__START__", safe(w.startDate()))
                        .replace("__END__", safe(w.endDate()))
                        .replace("__SUB__", escape(safe(w.title())))
                        .replace("__HIGHLIGHTS__", escape(safe(w.highlights()))));
            }
            body.append(SECTION.replace("__TITLE__", "工作经历").replace("__BODY__", entries.toString()));
        }
        if (!view.projects().isEmpty()) {
            StringBuilder entries = new StringBuilder();
            for (ProjectItem p : view.projects()) {
                entries.append(ENTRY
                        .replace("__TITLE__", escape(safe(p.name())))
                        .replace("__START__", safe(p.startDate()))
                        .replace("__END__", safe(p.endDate()))
                        .replace("__SUB__", escape("角色：" + safe(p.role())))
                        .replace("__HIGHLIGHTS__", escape(safe(p.highlights()))));
            }
            body.append(SECTION.replace("__TITLE__", "项目经历").replace("__BODY__", entries.toString()));
        }
        if (!view.skills().isEmpty()) {
            StringBuilder spans = new StringBuilder("<div class=\"skills\">");
            for (SkillVO s : view.skills()) {
                spans.append("<span>").append(escape(safe(s.name())
                        + (notBlank(s.level()) ? " · " + s.level() : ""))).append("</span>");
            }
            spans.append("</div>");
            body.append(SECTION.replace("__TITLE__", "专业技能").replace("__BODY__", spans.toString()));
        }

        return HTML_TEMPLATE
                .replace("__NAME__", escape(orDash(base.name())))
                .replace("__INTENT__", escape(orDash(base.intendedPosition())))
                .replace("__PHONE__", escape(orDash(base.phone())))
                .replace("__EMAIL__", escape(orDash(base.email())))
                .replace("__BODY__", body.toString());
    }

    // ==================== 字体加载 ====================

    /**
     * 按优先级加载中文字体：classpath → Windows 单字体文件 → Windows ttc（按 index 提取）。
     * 返回是否加载成功；全部失败时交给 openhtmltopdf fallback（中文可能显示为方块）。
     */
    private boolean loadFont(PdfRendererBuilder builder) throws Exception {
        // 1) classpath 字体（打包可移植）
        for (String path : new String[]{"fonts/resume.ttf", "fonts/resume.otf", "fonts/simhei.ttf"}) {
            ClassPathResource resource = new ClassPathResource(path);
            if (resource.exists()) {
                try (InputStream in = resource.getInputStream()) {
                    byte[] data = in.readAllBytes();
                    builder.useFont(() -> new ByteArrayInputStream(data), "ResumeFont");
                    log.info("PDF 导出使用 classpath 字体: {}", path);
                    return true;
                }
            }
        }
        // 2) Windows 单字体文件（ttf/otf 可直接 useFont(File, family)）
        for (String path : new String[]{"C:/Windows/Fonts/msyh.ttf", "C:/Windows/Fonts/simhei.ttf"}) {
            File fontFile = new File(path);
            if (fontFile.exists() && fontFile.isFile()) {
                builder.useFont(fontFile, "ResumeFont");
                log.info("PDF 导出使用系统字体: {}", path);
                return true;
            }
        }
        // 3) 系统 ttc 集合字体：按索引取子字体后内嵌
        //    Windows 雅黑/宋体 index0；Noto CJK 的 ttc 里 SC 通常在第 3 个字面（index=2）；文泉驿仅 1 个
        for (String[] candidate : new String[][]{
                {"C:/Windows/Fonts/msyh.ttc", "0"},
                {"C:/Windows/Fonts/simsun.ttc", "0"},
                {"/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc", "2"},
                {"/usr/share/fonts/truetype/wqy/wqy-microhei.ttc", "0"}}) {
            String path = candidate[0];
            int index = Integer.parseInt(candidate[1]);
            File fontFile = new File(path);
            if (fontFile.exists() && fontFile.isFile()) {
                byte[] data = extractTtcSubFont(fontFile, index);
                if (data != null && data.length > 0) {
                    builder.useFont(() -> new ByteArrayInputStream(data), "ResumeFont");
                    log.info("PDF 导出使用系统 ttc 字体: {} (index={})", path, index);
                    return true;
                }
            }
        }
        log.warn("未找到可用中文字体（classpath 与 C:/Windows/Fonts 均无），PDF 中文可能显示异常");
        return false;
    }

    /** 从 ttc 集合中按索引提取子字体的原始字节（TrueTypeCollection 遍历计数定位 index）。 */
    private byte[] extractTtcSubFont(File ttcFile, int fontIndex) throws Exception {
        try (TrueTypeCollection collection = new TrueTypeCollection(ttcFile)) {
            List<TrueTypeFont> fonts = new ArrayList<>();
            collection.processAllFonts(fonts::add);
            if (fonts.isEmpty()) {
                return null;
            }
            TrueTypeFont font = fonts.get(Math.min(Math.max(fontIndex, 0), fonts.size() - 1));
            try (InputStream in = font.getOriginalData()) {
                return in.readAllBytes();
            }
        } catch (Exception e) {
            log.warn("提取 ttc 子字体失败 {}: {}", ttcFile.getName(), e.getMessage());
            return null;
        }
    }

    // ==================== 工具 ====================

    private static String escape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String orDash(String s) {
        return s == null || s.isBlank() ? "—" : s;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
