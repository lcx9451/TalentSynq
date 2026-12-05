package com.zhida.resume.service;

import com.zhida.common.exception.BizException;
import com.zhida.framework.storage.StorageService;
import lombok.RequiredArgsConstructor;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.springframework.stereotype.Component;

import java.io.InputStream;

/**
 * 简历文本抽取器（独立组件，打破上传服务与异步解析器的依赖环路）：
 * pdf → PDFBox 按页累积抽取；docx → POI XWPFWordExtractor；doc → POI HWPF WordExtractor。
 */
@Component
@RequiredArgsConstructor
public class ResumeTextExtractor {

    /** 简历不该这么长；超过 30 页的 PDF 直接拒绝，避免一次上传吃掉几秒 CPU 和几十 MB 堆。 */
    private static final int MAX_PDF_PAGES = 30;

    /** 抽取文本上限（字符）：再长对 LLM 也没意义，只会烧 token。 */
    private static final int MAX_TEXT_CHARS = 200_000;

    static {
        // zip 炸弹防护：docx 是一个 zip，恶意包可以把 1KB 解成几 GB。
        // 压缩比低于 1%（即解压后膨胀 100 倍以上）即视为异常，POI 会直接抛异常而不是把内存吃光。
        ZipSecureFile.setMinInflateRatio(0.01d);
        // 单个条目解压上限 64MB、文本累计上限 10M 字符（POI 默认值在同量级，这里显式声明，避免依赖默认值变化）
        ZipSecureFile.setMaxEntrySize(64L * 1024 * 1024);
        ZipSecureFile.setMaxTextSize(10_000_000);
    }

    private final StorageService storageService;

    /** 从存储读取原件并按扩展名抽取全文文本。 */
    public String extractText(String objectKey, String ext) throws Exception {
        try (InputStream in = storageService.get(objectKey)) {
            String text = switch (ext) {
                case "pdf" -> extractPdf(in);
                case "docx" -> extractDocx(in);
                case "doc" -> extractDoc(in);
                default -> throw new BizException("不支持的文件类型: " + ext);
            };
            return truncate(text);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            // POI 的 zip 炸弹异常是几十行英文，直接抛给用户既看不懂又等于把内部细节输出到前端
            String message = String.valueOf(e.getMessage());
            if (message.contains("Zip bomb")) {
                throw new BizException("文档结构异常（疑似压缩炸弹），已拒绝解析");
            }
            throw e;
        }
    }

    /** PDF：PDFBox 按页累积抽取（strip）。 */
    private String extractPdf(InputStream in) throws Exception {
        try (PDDocument doc = PDDocument.load(in)) {
            if (doc.isEncrypted()) {
                throw new BizException("PDF 已加密，无法解析，请上传未加密的版本");
            }
            if (doc.getNumberOfPages() > MAX_PDF_PAGES) {
                throw new BizException("简历页数超过 " + MAX_PDF_PAGES + " 页，请上传精简版");
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setStartPage(1);
            stripper.setEndPage(doc.getNumberOfPages());
            stripper.setSortByPosition(true);
            return stripper.getText(doc);
        }
    }

    /** docx：POI XWPFWordExtractor。 */
    private String extractDocx(InputStream in) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(in);
             XWPFWordExtractor extractor = new XWPFWordExtractor(doc)) {
            return extractor.getText();
        }
    }

    /** doc（老版二进制格式）：POI scratchpad HWPFDocument + WordExtractor。 */
    private String extractDoc(InputStream in) throws Exception {
        try (HWPFDocument doc = new HWPFDocument(in);
             WordExtractor extractor = new WordExtractor(doc)) {
            return extractor.getText();
        }
    }

    /** 超长文本截断：防止一份 20MB 的 PDF 提取出几百万字符直接塞进提示词。 */
    private String truncate(String text) {
        if (text == null) {
            return "";
        }
        return text.length() > MAX_TEXT_CHARS ? text.substring(0, MAX_TEXT_CHARS) : text;
    }
}
