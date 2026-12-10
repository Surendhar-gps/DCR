package com.brainora.brainora.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.util.Random;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

class PdfCompressionServiceTest {

    private final PdfCompressionService service = new PdfCompressionService();

    private byte[] createSamplePdfWithTextAndImage(int width, int height) throws Exception {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        Random rng = new Random(42L);
        g.setColor(new Color(245, 247, 252));
        g.fillRect(0, 0, width, height);
        for (int i = 0; i < 400; i++) {
            g.setColor(new Color(rng.nextInt(220), rng.nextInt(220), rng.nextInt(220)));
            int x = rng.nextInt(width);
            int y = rng.nextInt(height);
            int w = 40 + rng.nextInt(220);
            int h = 30 + rng.nextInt(180);
            g.fillRoundRect(x, y, w, h, 18, 18);
        }
        g.dispose();

        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            PDImageXObject pdImg = JPEGFactory.createFromImage(doc, img, 0.98f);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 16);
                cs.newLineAtOffset(50, 750);
                cs.showText("D-Office PDF Compression Test Document");
                cs.endText();
                cs.drawImage(pdImg, 50, 380, 420, 320);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private byte[] createSmallTextOnlyPdf() throws Exception {
        try (PDDocument doc = new PDDocument()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                cs.newLineAtOffset(50, 740);
                cs.showText("Small plain text PDF");
                cs.endText();
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    @Test
    void compressesLargeImagePdfWhilePreservingSearchableText() throws Exception {
        byte[] rawPdf = createSamplePdfWithTextAndImage(2400, 1800);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "lecture-notes.pdf",
                "application/pdf",
                rawPdf
        );

        PdfCompressionService.CompressedPdfResult balanced = service.compress(file, "balanced");
        PdfCompressionService.CompressedPdfResult strong = service.compress(file, "strong");

        try {
            assertFalse(balanced.alreadyOptimized(),
                    "Expected image PDF to be compressed (orig=" + balanced.originalSize()
                            + ", comp=" + balanced.compressedSize()
                            + ", imgs=" + balanced.imagesOptimized() + ")");
            assertTrue(balanced.imagesOptimized() >= 1);
            assertTrue(balanced.compressedSize() < rawPdf.length * 0.5,
                    "Balanced compressed size " + balanced.compressedSize() + " vs raw " + rawPdf.length);
            assertTrue(strong.compressedSize() <= balanced.compressedSize(),
                    "Strong preset should be at least as small as balanced");
            assertEquals("lecture-notes-compressed.pdf", balanced.suggestedFilename());

            byte[] outBytes = Files.readAllBytes(balanced.resultPath());
            try (PDDocument parsed = Loader.loadPDF(outBytes)) {
                String extracted = new PDFTextStripper().getText(parsed);
                assertTrue(extracted.contains("D-Office PDF Compression Test Document"),
                        "Searchable text must remain intact after compression");
            }
        } finally {
            PdfCompressionService.deleteQuietly(balanced.resultPath());
            PdfCompressionService.deleteQuietly(strong.resultPath());
        }
    }

    @Test
    void keepsAlreadyCompactTextPdfIntact() throws Exception {
        byte[] tiny = createSmallTextOnlyPdf();
        MockMultipartFile file = new MockMultipartFile("file", "tiny.pdf", "application/pdf", tiny);
        PdfCompressionService.CompressedPdfResult res = service.compress(file, "balanced");
        try {
            assertTrue(res.compressedSize() <= res.originalSize());
        } finally {
            PdfCompressionService.deleteQuietly(res.resultPath());
        }
    }

    @Test
    void rejectsNonPdfInput() {
        MockMultipartFile bad = new MockMultipartFile("file", "notes.pdf", "application/pdf", "not a pdf".getBytes());
        assertThrows(ResponseStatusException.class, () -> service.compress(bad, "balanced"));
    }
}
