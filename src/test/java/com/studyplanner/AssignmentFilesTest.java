package com.studyplanner;

import static org.junit.Assert.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.*;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.*;
import org.junit.*;

public class AssignmentFilesTest {
  static byte[] docx(String xml) throws Exception {
    var out = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry("word/document.xml"));
      zip.write(xml.getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
    }
    return out.toByteArray();
  }

  static String document(String body) {
    return "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
               + " xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\"><w:body>"
        + body
        + "</w:body></w:document>";
  }

  static byte[] pdf(boolean text, int pages) throws Exception {
    try (var d = new PDDocument();
        var out = new ByteArrayOutputStream()) {
      for (int i = 0; i < pages; i++) {
        var p = new PDPage();
        d.addPage(p);
        if (text)
          try (var stream = new PDPageContentStream(d, p)) {
            stream.beginText();
            stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            stream.newLineAtOffset(50, 700);
            stream.showText("Q1: Find 2 + 2.");
            stream.endText();
          }
      }
      d.save(out);
      return out.toByteArray();
    }
  }

  @Test
  public void utf8TextPreservesQuestionsAndNormalizesLineEndings() throws Exception {
    assertEquals(
        "Q1: α\nAnswer: 4",
        AssignmentFiles.extract(
                "notes.TXT", "\uFEFFQ1: α\r\nAnswer: 4".getBytes(StandardCharsets.UTF_8))
            .text());
  }

  @Test
  public void unsupportedEmptyBadEncodingAndOversizeAreRejected() {
    assertThrows(
        IllegalArgumentException.class, () -> AssignmentFiles.extract("a.png", new byte[] {1}));
    assertThrows(
        IllegalArgumentException.class, () -> AssignmentFiles.extract("a.txt", new byte[0]));
    assertThrows(
        IllegalArgumentException.class,
        () -> AssignmentFiles.extract("a.txt", new byte[] {(byte) 0xff}));
    assertThrows(
        IllegalArgumentException.class,
        () -> AssignmentFiles.extract("a.txt", new byte[AssignmentFiles.MAX_BYTES + 1]));
    assertThrows(
        IllegalArgumentException.class,
        () -> AssignmentFiles.extract("a.txt", "x".repeat(12001).getBytes()));
  }

  @Test
  public void selectablePdfTextHasPreviewWarning() throws Exception {
    var r = AssignmentFiles.extract("a.pdf", pdf(true, 1));
    assertTrue(r.text().contains("Find 2 + 2"));
    assertTrue(r.warning().contains("equations"));
  }

  @Test
  public void scanOrTooManyPagesOrBrokenPdfAreRejected() throws Exception {
    assertThrows(
        IllegalArgumentException.class, () -> AssignmentFiles.extract("a.pdf", pdf(false, 1)));
    assertThrows(
        IllegalArgumentException.class, () -> AssignmentFiles.extract("a.pdf", pdf(true, 11)));
    assertThrows(
        IllegalArgumentException.class,
        () -> AssignmentFiles.extract("a.pdf", "broken".getBytes()));
  }

  @Test
  public void mixedPdfWithUnreadablePageIsNotSilentlyTruncated() throws Exception {
    try (var d = org.apache.pdfbox.Loader.loadPDF(pdf(true, 1));
        var out = new ByteArrayOutputStream()) {
      d.addPage(new PDPage());
      d.save(out);
      assertThrows(
          IllegalArgumentException.class,
          () -> AssignmentFiles.extract("a.pdf", out.toByteArray()));
    }
  }

  @Test
  public void docxParagraphsAndTablesAreExtracted() throws Exception {
    var r =
        AssignmentFiles.extract(
            "a.docx",
            docx(
                document(
                    "<w:p><w:r><w:t>Question one</w:t></w:r></w:p><w:p><w:r><w:t>Answer"
                        + " four</w:t></w:r></w:p>")));
    assertEquals("Question one\nAnswer four", r.text());
    assertTrue(r.warning().contains("images"));
  }

  @Test
  public void equationObjectsAreExplicitlyRejected() throws Exception {
    assertThrows(
        IllegalArgumentException.class,
        () ->
            AssignmentFiles.extract(
                "a.docx", docx(document("<m:oMath><m:r>equation</m:r></m:oMath>"))));
  }

  @Test
  public void externalEntitiesAndInvalidDocxAreRejected() throws Exception {
    String xml =
        "<!DOCTYPE x [<!ENTITY secret SYSTEM 'file:///etc/passwd'>]>"
            + document("<w:p><w:r><w:t>&secret;</w:t></w:r></w:p>");
    assertThrows(
        IllegalArgumentException.class, () -> AssignmentFiles.extract("a.docx", docx(xml)));
    assertThrows(
        IllegalArgumentException.class,
        () -> AssignmentFiles.extract("a.docx", "not zip".getBytes()));
  }
}
