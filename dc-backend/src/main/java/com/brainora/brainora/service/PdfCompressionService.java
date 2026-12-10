package com.brainora.brainora.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PdfCompressionService {

    private static final Logger log = LoggerFactory.getLogger(PdfCompressionService.class);

    public static final long MAX_PDF_INPUT_BYTES = 50L * 1024 * 1024;

    public record CompressedPdfResult(
            Path resultPath,
            long originalSize,
            long compressedSize,
            int savedPercent,
            int imagesOptimized,
            boolean alreadyOptimized,
            String suggestedFilename
    ) {
    }

    public CompressedPdfResult compress(MultipartFile file, String preset) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Please select a PDF file.");
        }
        String originalName = file.getOriginalFilename() == null ? "document.pdf" : file.getOriginalFilename().trim();
        if (!originalName.toLowerCase().endsWith(".pdf")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only PDF files can be compressed.");
        }
        if (file.getSize() > MAX_PDF_INPUT_BYTES) {
            throw new ResponseStatusException(
                    HttpStatus.PAYLOAD_TOO_LARGE,
                    "PDF exceeds the 50 MB compression limit."
            );
        }

        int maxDimension;
        float jpegQuality;
        String normalizedPreset = preset == null ? "balanced" : preset.trim().toLowerCase();
        switch (normalizedPreset) {
            case "light" -> {
                maxDimension = 1800;
                jpegQuality = 0.84f;
            }
            case "strong" -> {
                maxDimension = 900;
                jpegQuality = 0.45f;
            }
            default -> {
                maxDimension = 1280;
                jpegQuality = 0.65f;
            }
        }

        Path tempIn = null;
        Path tempOut = null;
        boolean handoffResult = false;

        try {
            tempIn = Files.createTempFile("doffice-pdf-in-", ".pdf");
            file.transferTo(tempIn);

            long origLen = Files.size(tempIn);
            byte[] header;
            try (InputStream in = Files.newInputStream(tempIn)) {
                header = in.readNBytes(5);
            }
            if (header.length < 5
                    || header[0] != '%'
                    || header[1] != 'P'
                    || header[2] != 'D'
                    || header[3] != 'F') {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid PDF file.");
            }

            tempOut = Files.createTempFile("doffice-pdf-out-", ".pdf");
            AtomicInteger imagesOptimized = new AtomicInteger(0);

            try (PDDocument document = Loader.loadPDF(tempIn.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
                if (document.isEncrypted()) {
                    throw new ResponseStatusException(
                            HttpStatus.BAD_REQUEST,
                            "Password-protected PDFs cannot be compressed."
                    );
                }

                Set<COSBase> visited = Collections.newSetFromMap(new IdentityHashMap<>());
                for (PDPage page : document.getPages()) {
                    page.getCOSObject().removeItem(COSName.THUMB);
                    compressResources(document, page.getResources(), maxDimension, jpegQuality, visited, imagesOptimized);
                }

                document.save(tempOut.toFile());
            }

            long compressedLen = Files.size(tempOut);
            boolean alreadyOptimized = compressedLen >= origLen;
            Path chosenPath;
            long finalLen;
            if (alreadyOptimized) {
                chosenPath = tempIn;
                finalLen = origLen;
                deleteQuietly(tempOut);
            } else {
                chosenPath = tempOut;
                finalLen = compressedLen;
                deleteQuietly(tempIn);
            }

            int savedPercent = origLen > 0 && !alreadyOptimized
                    ? (int) Math.max(0, Math.round(((origLen - finalLen) * 100.0) / origLen))
                    : 0;

            String outName = buildCompressedFilename(originalName);
            handoffResult = true;
            return new CompressedPdfResult(
                    chosenPath,
                    origLen,
                    finalLen,
                    savedPercent,
                    imagesOptimized.get(),
                    alreadyOptimized,
                    outName
            );
        } catch (ResponseStatusException rse) {
            throw rse;
        } catch (Exception ex) {
            log.warn("PDF compression failed for {}: {}", originalName, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Unable to compress this PDF file. Please check that it is valid and unencrypted."
            );
        } finally {
            if (!handoffResult) {
                deleteQuietly(tempIn);
                deleteQuietly(tempOut);
            }
        }
    }

    public static void deleteQuietly(Path path) {
        if (path == null) return;
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Best-effort temp cleanup
        }
    }

    private void compressResources(
            PDDocument document,
            PDResources resources,
            int maxDimension,
            float jpegQuality,
            Set<COSBase> visited,
            AtomicInteger imagesOptimized
    ) {
        if (resources == null) return;
        for (COSName name : resources.getXObjectNames()) {
            try {
                PDXObject xObject = resources.getXObject(name);
                if (xObject == null || !visited.add(xObject.getCOSObject())) {
                    continue;
                }
                if (xObject instanceof PDFormXObject form) {
                    compressResources(document, form.getResources(), maxDimension, jpegQuality, visited, imagesOptimized);
                } else if (xObject instanceof PDImageXObject image) {
                    if (shouldSkipImage(image)) {
                        continue;
                    }
                    long existingStreamBytes = image.getCOSObject().getLength();
                    if (existingStreamBytes > 0 && existingStreamBytes < 8192) {
                        continue;
                    }

                    BufferedImage decoded = image.getImage();
                    if (decoded == null) {
                        continue;
                    }
                    BufferedImage prepared = null;
                    try {
                        prepared = prepareOpaqueScaledImage(decoded, maxDimension);
                        PDImageXObject replacement = JPEGFactory.createFromImage(document, prepared, jpegQuality);
                        long nextStreamBytes = replacement.getCOSObject().getLength();
                        if (nextStreamBytes > 0 && (existingStreamBytes <= 0 || nextStreamBytes < existingStreamBytes)) {
                            resources.put(name, replacement);
                            imagesOptimized.incrementAndGet();
                        }
                    } finally {
                        decoded.flush();
                        if (prepared != null && prepared != decoded) {
                            prepared.flush();
                        }
                    }
                }
            } catch (Exception ex) {
                log.debug("Skipping PDF XObject {}: {}", name.getName(), ex.getMessage());
            }
        }
    }

    private static boolean shouldSkipImage(PDImageXObject image) {
        try {
            if (image.isStencil()) return true;
            if (image.getWidth() <= 64 && image.getHeight() <= 64) return true;
            if (image.getSoftMask() != null || image.getMask() != null) return true;
        } catch (Exception ignored) {
            return true;
        }
        return false;
    }

    private static BufferedImage prepareOpaqueScaledImage(BufferedImage source, int maxDimension) {
        int srcW = Math.max(1, source.getWidth());
        int srcH = Math.max(1, source.getHeight());
        int maxSide = Math.max(srcW, srcH);

        int dstW = srcW;
        int dstH = srcH;
        if (maxSide > maxDimension) {
            double scale = (double) maxDimension / maxSide;
            dstW = Math.max(1, (int) Math.round(srcW * scale));
            dstH = Math.max(1, (int) Math.round(srcH * scale));
        }

        if (dstW == srcW && dstH == srcH && source.getType() == BufferedImage.TYPE_INT_RGB) {
            return source;
        }

        BufferedImage out = new BufferedImage(dstW, dstH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, dstW, dstH);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, dstW, dstH, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static String buildCompressedFilename(String originalName) {
        String clean = originalName.replaceAll("[\\\\/]+", "");
        if (clean.toLowerCase().endsWith("-compressed.pdf")) {
            return clean;
        }
        if (clean.toLowerCase().endsWith(".pdf")) {
            return clean.substring(0, clean.length() - 4) + "-compressed.pdf";
        }
        return clean + "-compressed.pdf";
    }
}
