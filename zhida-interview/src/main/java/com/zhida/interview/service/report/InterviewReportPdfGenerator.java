package com.zhida.interview.service.report;

import com.openhtmltopdf.pdfboxout.PdfRendererBuilder;
import com.zhida.interview.font.MsyhFontProvider;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.OutputStream;
import java.util.List;

/** 面试报告 HTML → PDF 渲染器（openhtmltopdf，中文字体优先微软雅黑）。 */
@Component
public class InterviewReportPdfGenerator {

    private static final String FONT_FAMILY = "Microsoft YaHei";

    /** 将报告渲染为 PDF 写入输出流。 */
    public void render(String candidateName, String positionName,
                       com.zhida.interview.dto.InterviewDtos.ReportVO report,
                       OutputStream out) throws Exception {
        File font = MsyhFontProvider.fontFile();
        String html = buildHtml(candidateName, positionName, report);
        PdfRendererBuilder builder = new PdfRendererBuilder();
        if (font != null) {
            builder.useFont(font, FONT_FAMILY);
        }
        builder.withHtmlContent(html, null);
        builder.toStream(out);
        builder.run();
    }

    private String buildHtml(String candidateName, String positionName,
                             com.zhida.interview.dto.InterviewDtos.ReportVO report) {
        StringBuilder dims = new StringBuilder();
        List<com.zhida.interview.dto.InterviewDtos.Dimension> dimensions = report.dimensions();
        if (dimensions != null && !dimensions.isEmpty()) {
            dims.append("<table><thead><tr><th>维度</th><th>得分</th><th>点评</th></tr></thead><tbody>");
            for (var d : dimensions) {
                dims.append("<tr><td>").append(esc(d.name()))
                        .append("</td><td>").append(d.score() == null ? "-" : d.score())
                        .append("</td><td>").append(esc(d.comment())).append("</td></tr>");
            }
            dims.append("</tbody></table>");
        }
        String score = report.totalScore() == null ? "-" : String.valueOf(report.totalScore());
        return """
                <!DOCTYPE html>
                <html><head><meta charset="utf-8"/><style>
                  @page { size: A4; margin: 28pt; }
                  /* 注册字体仅常规字重，禁用 bold/italic 变体请求，避免中文粗体回退内置字体导致 PDFBox NPE */
* { font-weight: normal; font-style: normal; }
body { font-family: 'Microsoft YaHei', sans-serif; font-size: 11pt; color: #222; }
                  h1 { font-size: 18pt; text-align: center; margin-bottom: 4pt; }
                  .sub { text-align: center; color: #666; font-size: 10pt; margin-bottom: 16pt; }
                  h2 { font-size: 13pt; border-left: 4pt solid #2f6fed; padding-left: 6pt; margin-top: 14pt; }
                  table { width: 100%%; border-collapse: collapse; margin-top: 6pt; }
                  th, td { border: 0.5pt solid #999; padding: 5pt 6pt; font-size: 10pt; text-align: left; }
                  th { background: #eef2fb; }
                  .score { font-size: 30pt; color: #2f6fed; text-align: center; margin: 8pt 0; }
                </style></head><body>
                <h1>模拟面试评估报告</h1>
                <div class="sub">候选人：%s　|　面试方向：%s　|　总分：%s</div>
                <h2>维度评分</h2>
                %s
                <h2>优势</h2><p>%s</p>
                <h2>不足</h2><p>%s</p>
                <h2>提升建议</h2><p>%s</p>
                </body></html>
                """.formatted(esc(candidateName), esc(positionName), score,
                dims, esc(report.strengths()), esc(report.weaknesses()), esc(report.suggestions()));
    }

    private String esc(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
