package com.zhida.framework.file;

import com.zhida.common.exception.BizException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 文件类型嗅探：只看扩展名是不够的——把任意文件改名成 .pdf 就能穿过扩展名校验，
 * 后面交给 POI/PDFBox 才炸，错误信息对用户毫无意义，还可能被用来探测解析器漏洞。
 *
 * <p>这里按文件头（magic bytes）判断真实类型：
 * <ul>
 *   <li>pdf：{@code %PDF-}</li>
 *   <li>zip 容器（docx/xlsx/pptx）：{@code PK\x03\x04}</li>
 *   <li>OLE2 复合文档（老版 doc/xls/ppt）：{@code D0 CF 11 E0 A1 B1 1A E1}</li>
 * </ul>
 * docx 还要额外确认压缩包里存在 {@code word/document.xml}，否则可能是个改名后的 xlsx。
 */
public final class FileTypeSniffer {

    public static final String PDF = "pdf";
    public static final String ZIP = "zip";
    public static final String OLE2 = "ole2";
    public static final String UNKNOWN = "unknown";

    private static final byte[] PDF_MAGIC = {'%', 'P', 'D', 'F', '-'};
    private static final byte[] ZIP_MAGIC = {'P', 'K', 0x03, 0x04};
    private static final byte[] OLE2_MAGIC = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0,
            (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1};
    private static final int HEAD_SIZE = 8;

    private FileTypeSniffer() {
    }

    /** 读取文件头（最多 8 字节）。 */
    public static byte[] readHead(InputStream in) throws IOException {
        byte[] head = new byte[HEAD_SIZE];
        int n = in.readNBytes(head, 0, HEAD_SIZE);
        if (n <= 0) {
            return new byte[0];
        }
        byte[] actual = new byte[n];
        System.arraycopy(head, 0, actual, 0, n);
        return actual;
    }

    /** 按文件头判断真实类型，返回 pdf / zip / ole2 / unknown。 */
    public static String sniff(byte[] head) {
        if (head == null || head.length == 0) {
            return UNKNOWN;
        }
        if (startsWith(head, PDF_MAGIC)) {
            return PDF;
        }
        if (startsWith(head, ZIP_MAGIC)) {
            return ZIP;
        }
        if (startsWith(head, OLE2_MAGIC)) {
            return OLE2;
        }
        return UNKNOWN;
    }

    /**
     * 校验扩展名与真实类型是否匹配，返回"按内容解析时应使用的扩展名"。
     *
     * <p>唯一的宽容：真实类型是 docx、但用户写成了 .doc —— 这类文件在现实中很常见（另存时选错格式），
     * 直接按 docx 解析比报"格式不符"更有用。反过来（.docx 里其实是老 doc）不宽容，因为 HWPF 解析不了 zip。
     *
     * @param ext     上传文件名扩展名（小写）
     * @param kind    {@link #sniff(byte[])} 的结果
     * @param docxOk  调用方对真实 zip 文件做的进一步检查结果（是否含 word/document.xml）
     */
    public static String verify(String ext, String kind, boolean docxOk) {
        boolean match = switch (ext) {
            case PDF -> PDF.equals(kind);
            case "docx" -> ZIP.equals(kind) && docxOk;
            case "doc" -> OLE2.equals(kind) || (ZIP.equals(kind) && docxOk);
            default -> false;
        };
        if (!match) {
            throw new BizException("文件内容与扩展名不符，或文件已损坏：请上传真实的 pdf/doc/docx 简历");
        }
        return "doc".equals(ext) && ZIP.equals(kind) ? "docx" : ext;
    }

    /** 在流里查找某个 ASCII 标记（用于确认 zip 内是否存在 word/document.xml），最多扫描 maxBytes。 */
    public static boolean containsAscii(InputStream in, String marker, long maxBytes) throws IOException {
        if (in == null || marker == null || marker.isEmpty() || maxBytes <= 0) {
            return false;
        }
        byte[] needle = marker.getBytes(StandardCharsets.US_ASCII);
        byte[] window = new byte[needle.length];
        long scanned = 0;
        int filled = 0;
        int b;
        while ((b = in.read()) != -1) {
            scanned++;
            if (scanned > maxBytes) {
                return false;
            }
            if (filled < needle.length) {
                window[filled++] = (byte) b;
            } else {
                System.arraycopy(window, 1, window, 0, needle.length - 1);
                window[needle.length - 1] = (byte) b;
            }
            if (filled == needle.length && startsWith(window, needle)) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
