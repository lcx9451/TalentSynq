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
import org.springframework.stereotype.Component;

import java.io.InputStream;

/**
 * 简历文本抽取器（独立组件，打破上传服务与异步解析器的依赖环路）：
 * pdf → PDFBox 按页累积抽取；docx → POI XWPFWordExtractor；doc → POI HWPF WordExtractor。
 */
@Component
@RequiredArgsConstructor
public class ResumeTextExtractor {

    private final StorageService storageService;

    /** 从存储读取原件并按扩展名抽取全文文本。 */
    public String extractText(String objectKey, String ext) throws Exception {
        try (InputStream in = storageService.get(objectKey)) {
            return switch (ext) {
                case "pdf" -> extractPdf(in);
                case "docx" -> extractDocx(in);
                case "doc" -> extractDoc(in);
                default -> throw new BizException("不支持的文件类型: " + ext);
            };
        }
    }

    /** PDF：PDFBox 按页累积抽取（strip）。 */
    private String extractPdf(InputStream in) throws Exception {
        try (PDDocument doc = PDDocument.load(in)) {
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
}
