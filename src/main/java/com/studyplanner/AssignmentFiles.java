package com.studyplanner;

import java.io.*;
import java.nio.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;

/** Local extraction only: the user can inspect and edit the text before requesting AI feedback. */
public final class AssignmentFiles {
  public static final int MAX_BYTES = 5 * 1024 * 1024;

  public record Extracted(String text, String warning) {}

  private AssignmentFiles() {}

  public static Extracted extract(String filename, byte[] bytes) throws IOException {
    if (bytes.length == 0 || bytes.length > MAX_BYTES)
      throw new IllegalArgumentException("Choose a non-empty file up to 5 MB.");
    String name = filename.toLowerCase(Locale.ROOT);
    if (name.endsWith(".txt")) {
      try {
        String text =
            StandardCharsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString();
        return checked(text.replace("\uFEFF", ""), "");
      } catch (CharacterCodingException e) {
        throw new IllegalArgumentException(
            "This TXT file is not UTF-8 text. Paste its contents instead.");
      }
    }
    if (name.endsWith(".pdf")) return pdf(bytes);
    if (name.endsWith(".docx")) return docx(bytes);
    throw new IllegalArgumentException("Choose a text-based PDF, DOCX, or UTF-8 TXT file.");
  }

  private static Extracted checked(String text, String warning) {
    text = text.replace("\r\n", "\n").replace("\u0000", "").strip();
    if (text.isBlank())
      throw new IllegalArgumentException(
          "No readable text was found. Paste a text version of the file.");
    if (text.length() > 12000)
      throw new IllegalArgumentException(
          "This file has more than 12,000 characters. Upload a smaller section; nothing was cut"
              + " off.");
    return new Extracted(text, warning);
  }

  private static Extracted pdf(byte[] bytes) throws IOException {
    try (var document = Loader.loadPDF(bytes)) {
      if (document.isEncrypted() || !document.getCurrentAccessPermission().canExtractContent())
        throw new IllegalArgumentException(
            "Use a PDF that allows text extraction, or paste the text.");
      if (document.getNumberOfPages() > 10)
        throw new IllegalArgumentException("Choose up to 10 pages at a time for free-tier review.");
      var text = new StringBuilder();
      var unreadable = new ArrayList<Integer>();
      var stripper = new PDFTextStripper();
      stripper.setSortByPosition(true);
      for (int page = 1; page <= document.getNumberOfPages(); page++) {
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        String section = stripper.getText(document);
        if (section.isBlank()) unreadable.add(page);
        else text.append(section).append('\n');
        if (text.length() > 12000)
          throw new IllegalArgumentException(
              "This PDF is too long for one free-tier review. Upload a smaller section.");
      }
      if (!unreadable.isEmpty())
        throw new IllegalArgumentException(
            "No selectable text was found on PDF page(s) "
                + unreadable
                + ". Use a text-based version or paste the missing content.");
      return checked(
          text.toString(),
          "Only selectable PDF text was read. Check that questions, equations and answers are"
              + " complete; type any missing diagrams or symbols before saving.");
    } catch (org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
      throw new IllegalArgumentException(
          "This PDF needs a password. Upload an unlocked copy or paste the text.");
    } catch (IllegalArgumentException e) {
      throw e;
    } catch (IOException e) {
      throw new IllegalArgumentException(
          "This PDF could not be read. Try another file or paste its text.");
    }
  }

  private static Extracted docx(byte[] bytes) throws IOException {
    Path temporary = Files.createTempFile("assignment-text-", ".docx");
    try {
      Files.write(temporary, bytes);
      try (var zip = new ZipFile(temporary.toFile())) {
        if (zip.size() > 1000)
          throw new IllegalArgumentException(
              "This DOCX contains too many parts. Paste a text version instead.");
        var entry = zip.getEntry("word/document.xml");
        if (entry == null)
          throw new IllegalArgumentException("This file is not a readable DOCX document.");
        byte[] xml;
        try (var stream = zip.getInputStream(entry)) {
          xml = stream.readNBytes(1048577);
        }
        if (xml.length > 1048576)
          throw new IllegalArgumentException("This DOCX is too complex. Paste a smaller section.");
        var factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setAttribute("http://www.oracle.com/xml/jaxp/properties/maxElementDepth", 100);
        var builder = factory.newDocumentBuilder();
        builder.setErrorHandler(
            new org.xml.sax.helpers.DefaultHandler() {
              @Override
              public void error(org.xml.sax.SAXParseException e) throws org.xml.sax.SAXException {
                throw e;
              }

              @Override
              public void fatalError(org.xml.sax.SAXParseException e)
                  throws org.xml.sax.SAXException {
                throw e;
              }
            });
        var document = builder.parse(new ByteArrayInputStream(xml));
        if (document
                .getElementsByTagNameNS(
                    "http://schemas.openxmlformats.org/officeDocument/2006/math", "oMath")
                .getLength()
            > 0)
          throw new IllegalArgumentException(
              "This DOCX contains equations stored as objects. Paste a text or LaTeX version so the"
                  + " equations are not lost.");
        StringBuilder text = new StringBuilder();
        collect(document.getDocumentElement(), text);
        return checked(
            text.toString(),
            "Only document text was read. Review the preview and type descriptions for any images,"
                + " diagrams or missing material.");
      }
    } catch (IllegalArgumentException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalArgumentException(
          "This DOCX could not be read safely. Try another file or paste the text.");
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  private static void collect(org.w3c.dom.Node node, StringBuilder text) {
    String local = node.getLocalName();
    String ns = node.getNamespaceURI();
    boolean word = "http://schemas.openxmlformats.org/wordprocessingml/2006/main".equals(ns);
    if (word && "t".equals(local)) text.append(node.getTextContent());
    else if (word && ("tab".equals(local))) text.append('\t');
    else if (word && ("br".equals(local) || "cr".equals(local))) text.append('\n');
    else
      for (var child = node.getFirstChild(); child != null; child = child.getNextSibling())
        collect(child, text);
    if (word && ("p".equals(local) || "tr".equals(local))) text.append('\n');
  }
}
