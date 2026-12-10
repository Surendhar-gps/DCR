package com.brainora.brainora.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatusCode;

@Service
public class DocumentQualityService {

    public void validateDocument(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please select a document to upload."
            );
        }

        String filename = file.getOriginalFilename();

        if (filename == null || !filename.contains(".")) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please upload a valid document."
            );
        }

        String extension = filename.substring(
                filename.lastIndexOf('.') + 1
        ).toLowerCase(Locale.ROOT);

        try {
            switch (extension) {
                case "pdf" -> checkPdf(file);
                case "doc", "docx", "ppt", "pptx" ->
                        checkOfficeDocument(file, extension);
                case "png", "jpg", "jpeg", "webp" ->
                        checkImage(file, extension);
                case "zip" ->
                        checkZip(file);
                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unsupported file format."
                );
            }

        } catch (ResponseStatusException exception) {
            throw exception;

        } catch (Exception exception) {
            throw new ResponseStatusException(
            		HttpStatusCode.valueOf(422),
                    "The document could not be opened. Please check the file and upload it again.",
                    exception
            );
        }
    }

    private void checkPdf(MultipartFile file) throws IOException {
        Path tempPdf = Files.createTempFile("doffice-pdf-chk-", ".pdf");
        try {
            file.transferTo(tempPdf);
            try (PDDocument document = Loader.loadPDF(tempPdf.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
                if (document.getNumberOfPages() == 0) {
                    throw new ResponseStatusException(
                            HttpStatusCode.valueOf(422),
                            "This PDF has no pages."
                    );
                }

                // Image-only PDFs and handwritten notes are allowed.
                // Compressed PDFs are also allowed if PDFBox can open them.
                // Do not reject documents using a fixed sharpness threshold.
            }
        } finally {
            Files.deleteIfExists(tempPdf);
        }
    }

    private void checkOfficeDocument(
            MultipartFile file,
            String extension
    ) throws Exception {

        try (var input = file.getInputStream()) {

            switch (extension) {

                case "doc" -> {
                    try (HWPFDocument document =
                                 new HWPFDocument(input)) {

                        if (document.getRange().numParagraphs() == 0) {
                            throw new ResponseStatusException(
                            		HttpStatusCode.valueOf(422),
                                    "The Word document appears to be empty."
                            );
                        }
                    }
                }

                case "docx" -> {
                    try (XWPFDocument document =
                                 new XWPFDocument(input)) {

                        if (document.getParagraphs().isEmpty()
                                && document.getTables().isEmpty()) {
                            throw new ResponseStatusException(
                            		HttpStatusCode.valueOf(422),
                                    "The Word document appears to be empty."
                            );
                        }
                    }
                }

                case "ppt" -> {
                    try (HSLFSlideShow document =
                                 new HSLFSlideShow(input)) {

                        if (document.getSlides().isEmpty()) {
                            throw new ResponseStatusException(
                            		HttpStatusCode.valueOf(422),
                                    "The PowerPoint presentation has no slides."
                            );
                        }
                    }
                }

                case "pptx" -> {
                    try (XMLSlideShow document =
                                 new XMLSlideShow(input)) {

                        if (document.getSlides().isEmpty()) {
                            throw new ResponseStatusException(
                            		HttpStatusCode.valueOf(422),
                                    "The PowerPoint presentation has no slides."
                            );
                        }
                    }
                }

                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unsupported document format."
                );
            }
        }
    }

    private void checkImage(MultipartFile file, String extension) throws IOException {
        byte[] header;
        try (var in = file.getInputStream()) {
            header = in.readNBytes(12);
        }
        if (header.length < 12) {
            throw new ResponseStatusException(HttpStatusCode.valueOf(422), "The image file appears corrupted or empty.");
        }
        boolean valid = switch (extension) {
            case "png" -> (header[0] & 0xFF) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G';
            case "jpg", "jpeg" -> (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8 && (header[2] & 0xFF) == 0xFF;
            case "webp" -> header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'E' && header[10] == 'B' && header[11] == 'P';
            default -> false;
        };
        if (!valid) {
            throw new ResponseStatusException(HttpStatusCode.valueOf(422), "Invalid image file signature.");
        }
    }

    private void checkZip(MultipartFile file) throws IOException {
        try (var in = file.getInputStream()) {
            byte[] header = in.readNBytes(4);
            boolean valid = header.length >= 2 && header[0] == 'P' && header[1] == 'K';
            if (!valid) {
                throw new ResponseStatusException(HttpStatusCode.valueOf(422), "Invalid ZIP archive file.");
            }
        }
    }
}