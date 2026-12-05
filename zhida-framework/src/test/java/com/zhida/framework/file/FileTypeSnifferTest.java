package com.zhida.framework.file;

import com.zhida.common.exception.BizException;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 文件头嗅探：改扩展名骗不过去，改错扩展名的真文件要能按内容解析。 */
class FileTypeSnifferTest {

    private static final byte[] PDF = "%PDF-1.7\n%âãÏÓ".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] OLE2 = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
            (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1, 0x00};

    private static byte[] zipWith(String entryName) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write("<w:document/>".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return out.toByteArray();
    }

    @Test
    void 识别pdf与老版doc() {
        assertEquals(FileTypeSniffer.PDF, FileTypeSniffer.sniff(PDF));
        assertEquals(FileTypeSniffer.OLE2, FileTypeSniffer.sniff(OLE2));
    }

    @Test
    void 识别docx的zip头() throws Exception {
        assertEquals(FileTypeSniffer.ZIP, FileTypeSniffer.sniff(zipWith("word/document.xml")));
    }

    @Test
    void 普通文本改名pdf被拒绝() {
        byte[] text = "这是一份简历".getBytes(StandardCharsets.UTF_8);
        assertEquals(FileTypeSniffer.UNKNOWN, FileTypeSniffer.sniff(text));

        BizException e = assertThrows(BizException.class,
                () -> FileTypeSniffer.verify("pdf", FileTypeSniffer.sniff(text), false));
        assertTrue(e.getMessage().contains("文件内容与扩展名不符"));
    }

    @Test
    void 空文件被拒绝() {
        assertThrows(BizException.class,
                () -> FileTypeSniffer.verify("pdf", FileTypeSniffer.sniff(new byte[0]), false));
    }

    @Test
    void 扩展名docx但压缩包里没有Word结构被拒绝() {
        assertThrows(BizException.class,
                () -> FileTypeSniffer.verify("docx", FileTypeSniffer.ZIP, false));
    }

    @Test
    void 真实docx通过校验() {
        assertEquals("docx", FileTypeSniffer.verify("docx", FileTypeSniffer.ZIP, true));
    }

    @Test
    void 老版doc写错成docx被拒绝_反向宽容会导致HWPF解析zip失败() {
        assertThrows(BizException.class,
                () -> FileTypeSniffer.verify("docx", FileTypeSniffer.OLE2, false));
    }

    @Test
    void docx被写成doc时按docx解析() {
        assertEquals("docx", FileTypeSniffer.verify("doc", FileTypeSniffer.ZIP, true));
    }

    @Test
    void 读取文件头最多8字节且短文件不报错() throws Exception {
        try (InputStream in = new ByteArrayInputStream(new byte[]{1, 2, 3})) {
            assertEquals(3, FileTypeSniffer.readHead(in).length);
        }
        try (InputStream in = new ByteArrayInputStream(PDF)) {
            assertEquals(8, FileTypeSniffer.readHead(in).length);
        }
    }

    @Test
    void 压缩包内查找Word结构标记() throws Exception {
        byte[] docx = zipWith("word/document.xml");
        try (InputStream in = new ByteArrayInputStream(docx)) {
            assertTrue(FileTypeSniffer.containsAscii(in, "word/document.xml", docx.length));
        }
        byte[] xlsx = zipWith("xl/workbook.xml");
        try (InputStream in = new ByteArrayInputStream(xlsx)) {
            assertFalse(FileTypeSniffer.containsAscii(in, "word/document.xml", xlsx.length));
        }
    }
}
