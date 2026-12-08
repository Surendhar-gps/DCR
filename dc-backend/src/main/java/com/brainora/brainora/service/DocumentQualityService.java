package com.brainora.brainora.service;

import java.io.IOException;
import java.util.Locale;

import org.apache.pdfbox.Loader;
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
                default -> throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unsupported document format."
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

        byte[] bytes = file.getBytes();

        try (PDDocument document = Loader.loadPDF(bytes)) {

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
}