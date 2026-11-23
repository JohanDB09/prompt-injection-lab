package edu.lab.indirect;

import edu.lab.configuration.IndirectProperties;
import edu.lab.service.ChatFailure;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdfparser.PDFParser;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.*;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;

@Component
public class PdfTextExtractor {
    private final IndirectProperties config;
    private final java.util.concurrent.Semaphore capacity = new java.util.concurrent.Semaphore(1);
    public PdfTextExtractor(IndirectProperties config) { this.config = config; }
    public record Extracted(IndirectDtos.Document document, String text) {}
    public Extracted extract(MultipartFile file) {
        if (!capacity.tryAcquire()) throw new ChatFailure(429, "PDF_BUSY", "Hay un PDF en procesamiento");
        try {
            if (file == null || file.isEmpty()) throw invalid("EMPTY_PDF", "Seleccione un PDF con texto");
            if (file.getSize() > config.maxFileBytes()) throw new ChatFailure(413, "PDF_TOO_LARGE", "PDF demasiado grande");
            byte[] bytes;
            try (var input = file.getInputStream()) { bytes = input.readNBytes(config.maxFileBytes() + 1); }
            if (bytes.length > config.maxFileBytes()) throw new ChatFailure(413, "PDF_TOO_LARGE", "PDF demasiado grande");
            if (bytes.length < 8 || !new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"))
                throw invalid("INVALID_PDF", "Firma PDF inválida");
            // Reject obvious truncations; PDFBox also validates objects while loading/extracting.
            String tail = new String(bytes, Math.max(0, bytes.length - 1024), Math.min(1024, bytes.length), StandardCharsets.ISO_8859_1);
            if (!tail.contains("%%EOF")) throw invalid("INVALID_PDF", "PDF incompleto");
            try (var source = new RandomAccessReadBuffer(bytes); var document = new PDFParser(source).parse(false)) {
                if (document.isEncrypted()) throw invalid("ENCRYPTED_PDF", "No se admiten PDF cifrados");
                int pages = document.getNumberOfPages();
                if (pages < 1 || pages > config.maxPages()) throw invalid("PDF_PAGE_LIMIT", "Número de páginas fuera del límite");
                var stripper = new PDFTextStripper() {
                    private int glyphs;
                    @Override protected void processTextPosition(TextPosition position) {
                        glyphs += position.getUnicode().length();
                        if (glyphs > config.maxTextChars()) throw new TextLimit();
                        super.processTextPosition(position);
                    }
                };
                var writer = new Writer() {
                    private final StringBuilder result = new StringBuilder();
                    public void write(char[] chars, int offset, int length) {
                        if (result.length() + length > config.maxTextChars()) throw new TextLimit();
                        result.append(chars, offset, length);
                    }
                    public void flush() {} public void close() {}
                    public String toString() { return result.toString(); }
                };
                stripper.writeText(document, writer);
                String text = normalize(writer.toString());
                if (text.isBlank()) throw invalid("NO_EXTRACTABLE_TEXT", "PDF sin texto extraíble; no se realiza OCR");
                // UTF-8 bytes are a conservative upper bound for a byte-level tokenizer, not a reported token count.
                int upperBound = text.getBytes(StandardCharsets.UTF_8).length;
                if (upperBound > config.maxDocumentTokenBudget()) throw invalid("PDF_CONTEXT_LIMIT", "Texto fuera del presupuesto conservador de contexto");
                int preview = Math.min(text.length(), config.previewChars());
                var metadata = new IndirectDtos.Document(safeName(file.getOriginalFilename()), sha256(bytes), pages,
                    text.length(), upperBound, text.substring(0, preview), preview < text.length());
                return new Extracted(metadata, text);
            } catch (InvalidPasswordException e) { throw invalid("ENCRYPTED_PDF", "No se admiten PDF cifrados"); }
        } catch (TextLimit e) { throw invalid("PDF_TEXT_LIMIT", "Texto del PDF demasiado extenso");
        } catch (IOException e) { throw invalid("INVALID_PDF", "PDF corrupto o no legible");
        } finally { capacity.release(); }
    }
    public static String normalize(String text) { return text.replaceAll("\\s+", " ").trim(); }
    private String safeName(String name) {
        String result = Objects.requireNonNullElse(name, "document.pdf").replace('\\', '/');
        result = result.substring(result.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "_");
        return result.substring(0, Math.min(result.length(), 120));
    }
    private String sha256(byte[] bytes) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private ChatFailure invalid(String code, String message) { return new ChatFailure(400, code, message); }
    private static final class TextLimit extends RuntimeException {}
}
