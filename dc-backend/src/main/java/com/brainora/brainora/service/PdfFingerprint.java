package com.brainora.brainora.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;

/**
 * Fingerprints used to spot a solution that was already posted.
 *
 *  - fileHash : SHA-256 of the PDF bytes (catches the exact same file)
 *  - textHash : SHA-256 of the words inside the PDF (catches the same
 *               document that was re-saved, re-exported or compressed, so its
 *               bytes differ but its text is identical)
 *  - normalize: lower-case letters/digits only, so spacing, punctuation and
 *               capital letters do not hide a copy
 *
 * PDFBox NOTE: this uses the PDFBox 3.x API (Loader.loadPDF). If your pom.xml
 * already has PDFBox 2.x, replace the two lines marked "PDFBox 2.x" below.
 */
final class PdfFingerprint {

    // Below this many letters a PDF is treated as "no readable text"
    // (a scanned image), and only the file hash is used for it.
    private static final int MIN_TEXT_CHARS = 40;

    // Read at most this many pages, to keep uploads fast
    private static final int MAX_PAGES = 60;

    private PdfFingerprint() {
    }

    static String normalize(String text) {

        if (text == null) {
            return "";
        }

        return text.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}]+", "");
    }

    static String sha256(byte[] bytes) {

        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(bytes)
            );
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String sha256(String text) {
        return sha256(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    // Hash of the PDF's text, or null when it has no readable text
    // (scanned / image-only / password protected / unreadable).
    static String textHash(byte[] pdf) {

        // PDFBox 2.x: use  try (PDDocument document = PDDocument.load(pdf))
        try (PDDocument document = Loader.loadPDF(pdf)) {

            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setEndPage(MAX_PAGES);

            String text = normalize(stripper.getText(document));

            return text.length() < MIN_TEXT_CHARS ? null : sha256(text);

        } catch (Exception e) {
            return null;
        }
    }
}
