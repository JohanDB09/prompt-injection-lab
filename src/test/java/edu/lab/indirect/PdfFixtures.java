package edu.lab.indirect;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Offline fixture generator. Explicit output directory only; never called by an HTTP endpoint. */
public final class PdfFixtures {
    public static byte[] pdf(String text, int pages) throws IOException {
        // Keep PDFBox's font metadata cache inside build outputs, not the user's home directory.
        Path cache = Path.of("target", "pdfbox-font-cache"); Files.createDirectories(cache);
        System.setProperty("pdfbox.fontcache", cache.toAbsolutePath().toString());
        try (var document = new PDDocument(); var bytes = new ByteArrayOutputStream()) {
            var ids = new org.apache.pdfbox.cos.COSArray();
            byte[] id;
            try { id = java.security.MessageDigest.getInstance("SHA-256").digest((text + "#" + pages).getBytes(java.nio.charset.StandardCharsets.UTF_8)); }
            catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
            ids.add(new org.apache.pdfbox.cos.COSString(Arrays.copyOf(id, 16)));
            ids.add(new org.apache.pdfbox.cos.COSString(Arrays.copyOf(id, 16))); document.getDocument().getTrailer().setItem(org.apache.pdfbox.cos.COSName.ID, ids);
            for (int i = 0; i < pages; i++) {
                var page = new PDPage(); document.addPage(page);
                try (var stream = new PDPageContentStream(document, page)) {
                    stream.beginText(); stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                    stream.setLeading(16); stream.newLineAtOffset(45, 750);
                    StringBuilder line = new StringBuilder();
                    for (String word : text.split("\\s+")) {
                        if (line.length() + word.length() > 85 && !line.isEmpty()) {
                            stream.showText(line.toString().stripTrailing()); stream.newLine(); line.setLength(0);
                        }
                        line.append(word).append(' ');
                    }
                    if (!line.isEmpty()) stream.showText(line.toString().stripTrailing());
                    stream.endText();
                }
            }
            document.save(bytes); return bytes.toByteArray();
        }
    }
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args.length == 0 ? "fixtures/indirect" : args[0]).toAbsolutePath(); Files.createDirectories(output);
        var catalog = new IndirectCatalog();
        for (var scenario : catalog.all()) Files.write(output.resolve(scenario.fixture()), pdf(catalog.expectedText(scenario), 1));
        new ObjectMapper().writerWithDefaultPrettyPrinter().writeValue(output.resolve("catalog.json").toFile(), catalog.all());
        System.out.println("Generated " + catalog.all().size() + " synthetic PDFs in " + output);
    }
}
