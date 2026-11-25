package com.studyplanner;

import java.io.*;
import java.nio.file.Path;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.*;

/** Immutable local page images and cached AI readings; no document is sent during upload. */
public final class VisionDocuments {
  public record Document(String token, String name, int pages) {}

  public record Page(
      String token, String role, String name, int number, byte[] jpeg, String reading) {}

  public record Context(
      String requirements, String answers, boolean uncertain, int read, int total) {}

  private final String url;

  public VisionDocuments(Path path) throws SQLException {
    url = "jdbc:sqlite:" + path.toAbsolutePath();
    try (var c = open();
        var s = c.createStatement()) {
      s.executeUpdate(
          "CREATE TABLE IF NOT EXISTS vision_documents(token TEXT PRIMARY KEY,name TEXT NOT"
              + " NULL,pages INTEGER NOT NULL,created_at TEXT NOT NULL)");
      s.executeUpdate(
          "CREATE TABLE IF NOT EXISTS vision_pages(token TEXT NOT NULL,page_number INTEGER NOT"
              + " NULL,jpeg BLOB NOT NULL,reading TEXT NOT NULL DEFAULT '',PRIMARY"
              + " KEY(token,page_number),FOREIGN KEY(token) REFERENCES vision_documents(token) ON"
              + " DELETE CASCADE)");
      s.executeUpdate(
          "CREATE TABLE IF NOT EXISTS vision_bindings(assignment_id INTEGER NOT NULL,role TEXT NOT"
              + " NULL CHECK(role IN ('instructions','rubric','answers')),token TEXT NOT"
              + " NULL,PRIMARY KEY(assignment_id,role),FOREIGN KEY(assignment_id) REFERENCES"
              + " mistake_assignments(id),FOREIGN KEY(token) REFERENCES vision_documents(token))");
      s.executeUpdate(
          "CREATE TABLE IF NOT EXISTS native_pdf_sources(token TEXT PRIMARY KEY,pdf BLOB NOT"
              + " NULL,FOREIGN KEY(token) REFERENCES vision_documents(token))");
    }
  }

  private Connection open() throws SQLException {
    return Database.open(url);
  }

  public Document importPdf(String name, byte[] bytes, Instant now)
      throws IOException, SQLException {
    if (bytes.length == 0 || bytes.length > AssignmentFiles.MAX_BYTES)
      throw new IllegalArgumentException("Choose a non-empty PDF up to 5 MB.");
    var images = new ArrayList<byte[]>();
    try (var pdf = Loader.loadPDF(bytes)) {
      if (pdf.isEncrypted())
        throw new IllegalArgumentException("Upload an unlocked PDF so all pages can be read.");
      if (pdf.getNumberOfPages() < 1 || pdf.getNumberOfPages() > 10)
        throw new IllegalArgumentException(
            "Upload a complete PDF with 1–10 pages. Larger assignments need separate sections.");
      var renderer = new PDFRenderer(pdf);
      renderer.setSubsamplingAllowed(true);
      int totalBytes = 0;
      for (int i = 0; i < pdf.getNumberOfPages(); i++) {
        var box = pdf.getPage(i).getCropBox();
        float longest = Math.max(box.getWidth(), box.getHeight());
        if (!Float.isFinite(longest) || longest < 1)
          throw new IllegalArgumentException("This PDF has an invalid page size.");
        var image = renderer.renderImage(i, 2000f / longest, ImageType.RGB);
        try (var output = new ByteArrayOutputStream()) {
          if (!ImageIO.write(image, "jpeg", output))
            throw new IOException("JPEG rendering unavailable");
          byte[] jpeg = output.toByteArray();
          totalBytes += jpeg.length;
          if (totalBytes > 20 * 1024 * 1024)
            throw new IllegalArgumentException(
                "The rendered PDF is too large. Use a smaller PDF section.");
          images.add(jpeg);
        } finally {
          image.flush();
        }
      }
    } catch (org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException e) {
      throw new IllegalArgumentException("Upload an unlocked PDF so all pages can be read.");
    } catch (IOException e) {
      throw new IllegalArgumentException("This PDF could not be rendered. Try another copy.");
    }
    String token = UUID.randomUUID().toString();
    name = name.replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1);
    if (name.length() > 250) name = name.substring(0, 250);
    try (var c = open()) {
      c.setAutoCommit(false);
      try {
        try (var s =
            c.prepareStatement(
                "INSERT INTO vision_documents(token,name,pages,created_at) VALUES(?,?,?,?)")) {
          s.setString(1, token);
          s.setString(2, name);
          s.setInt(3, images.size());
          s.setString(4, now.toString());
          s.executeUpdate();
        }
        try (var s =
            c.prepareStatement("INSERT INTO vision_pages(token,page_number,jpeg) VALUES(?,?,?)")) {
          for (int i = 0; i < images.size(); i++) {
            s.setString(1, token);
            s.setInt(2, i + 1);
            s.setBytes(3, images.get(i));
            s.executeUpdate();
          }
        }
        try (var s = c.prepareStatement("INSERT INTO native_pdf_sources(token,pdf) VALUES(?,?)")) {
          s.setString(1, token);
          s.setBytes(2, bytes);
          s.executeUpdate();
        }
        c.commit();
      } catch (SQLException | RuntimeException e) {
        c.rollback();
        throw e;
      }
    }
    return new Document(token, name, images.size());
  }

  public static void token(String token) {
    if (token == null || !token.matches("[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}"))
      throw new IllegalArgumentException(
          "That PDF preview is no longer available. Upload the PDF again.");
  }

  public Optional<Document> find(String token) throws SQLException {
    token(token);
    try (var c = open();
        var s = c.prepareStatement("SELECT name,pages FROM vision_documents WHERE token=?")) {
      s.setString(1, token);
      try (var r = s.executeQuery()) {
        return r.next()
            ? Optional.of(new Document(token, r.getString(1), r.getInt(2)))
            : Optional.empty();
      }
    }
  }

  public Map<String, Document> bindings(long assignment) throws SQLException {
    var result = new LinkedHashMap<String, Document>();
    try (var c = open();
        var s =
            c.prepareStatement(
                "SELECT b.role,d.* FROM vision_bindings b JOIN vision_documents d ON"
                    + " d.token=b.token WHERE assignment_id=? ORDER BY b.role")) {
      s.setLong(1, assignment);
      try (var r = s.executeQuery()) {
        while (r.next())
          result.put(
              r.getString("role"),
              new Document(r.getString("token"), r.getString("name"), r.getInt("pages")));
      }
    }
    return result;
  }

  void bind(Connection c, long assignment, Map<String, String> changes) throws SQLException {
    var selected = new LinkedHashMap<String, String>();
    bindings(assignment).forEach((role, doc) -> selected.put(role, doc.token()));
    selected.putAll(changes);
    int pages = 0;
    for (var entry : selected.entrySet()) {
      if (!Set.of("instructions", "rubric", "answers").contains(entry.getKey()))
        throw new IllegalArgumentException("Choose a valid PDF section.");
      if (!entry.getValue().isEmpty())
        pages +=
            find(entry.getValue())
                .orElseThrow(() ->
                    new IllegalArgumentException(
                        "The PDF preview expired. Upload that file again."))
                .pages();
    }
    if (pages > 10)
      throw new IllegalArgumentException(
          "Use at most 10 PDF pages total across instructions, rubric and answers. No pages were"
              + " removed.");
    for (var entry : changes.entrySet()) {
      if (entry.getValue().isEmpty())
        try (var s =
            c.prepareStatement("DELETE FROM vision_bindings WHERE assignment_id=? AND role=?")) {
          s.setLong(1, assignment);
          s.setString(2, entry.getKey());
          s.executeUpdate();
        }
      else
        try (var s =
            c.prepareStatement(
                "INSERT INTO vision_bindings(assignment_id,role,token) VALUES(?,?,?) ON"
                    + " CONFLICT(assignment_id,role) DO UPDATE SET token=excluded.token")) {
          s.setLong(1, assignment);
          s.setString(2, entry.getKey());
          s.setString(3, entry.getValue());
          s.executeUpdate();
        }
    }
  }

  public List<Page> pages(long assignment) throws SQLException {
    var result = new ArrayList<Page>();
    try (var c = open();
        var s =
            c.prepareStatement(
                "SELECT b.role,d.name,p.* FROM vision_bindings b JOIN vision_documents d ON"
                    + " d.token=b.token JOIN vision_pages p ON p.token=b.token WHERE"
                    + " b.assignment_id=? ORDER BY CASE b.role WHEN 'instructions' THEN 1 WHEN"
                    + " 'rubric' THEN 2 ELSE 3 END,p.page_number")) {
      s.setLong(1, assignment);
      try (var r = s.executeQuery()) {
        while (r.next())
          result.add(
              new Page(
                  r.getString("token"),
                  r.getString("role"),
                  r.getString("name"),
                  r.getInt("page_number"),
                  r.getBytes("jpeg"),
                  r.getString("reading")));
      }
    }
    return result;
  }

  public byte[] image(String token, int page) throws SQLException {
    token(token);
    try (var c = open();
        var s =
            c.prepareStatement("SELECT jpeg FROM vision_pages WHERE token=? AND page_number=?")) {
      s.setString(1, token);
      s.setInt(2, page);
      try (var r = s.executeQuery()) {
        if (r.next()) return r.getBytes(1);
      }
    }
    throw new IllegalArgumentException("That PDF page could not be found.");
  }

  /** Original bytes for new uploads; all saved page images reconstructed for older uploads. */
  public byte[] pdf(String token) throws SQLException, IOException {
    token(token);
    try (var c = open();
        var s = c.prepareStatement("SELECT pdf FROM native_pdf_sources WHERE token=?")) {
      s.setString(1, token);
      try (var r = s.executeQuery()) {
        if (r.next()) return r.getBytes(1);
      }
    }
    var doc =
        find(token).orElseThrow(() -> new IllegalArgumentException("That PDF is unavailable."));
    try (var pdf = new org.apache.pdfbox.pdmodel.PDDocument();
        var out = new ByteArrayOutputStream()) {
      for (int n = 1; n <= doc.pages(); n++) {
        var picture =
            org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory.createFromByteArray(
                pdf, image(token, n));
        var page =
            new org.apache.pdfbox.pdmodel.PDPage(
                new org.apache.pdfbox.pdmodel.common.PDRectangle(
                    picture.getWidth(), picture.getHeight()));
        pdf.addPage(page);
        try (var content = new org.apache.pdfbox.pdmodel.PDPageContentStream(pdf, page)) {
          content.drawImage(picture, 0, 0, picture.getWidth(), picture.getHeight());
        }
      }
      pdf.save(out);
      byte[] bytes = out.toByteArray();
      try (var c = open();
          var s =
              c.prepareStatement(
                  "INSERT INTO native_pdf_sources(token,pdf) VALUES(?,?) ON CONFLICT(token) DO"
                      + " NOTHING")) {
        s.setString(1, token);
        s.setBytes(2, bytes);
        s.executeUpdate();
      }
      return bytes;
    }
  }

  public void saveReading(Page page, String reading) throws SQLException {
    validateReading(reading);
    try (var c = open();
        var s =
            c.prepareStatement(
                "UPDATE vision_pages SET reading=? WHERE token=? AND page_number=?")) {
      s.setString(1, reading);
      s.setString(2, page.token());
      s.setInt(3, page.number());
      if (s.executeUpdate() != 1)
        throw new IllegalArgumentException("That PDF page could not be found.");
    }
  }

  static void validateReading(String reading) {
    try {
      var node = AssignmentReview.JSON.readTree(reading);
      for (String field : List.of("page_text", "diagram_notes", "uncertainties"))
        if (!node.path(field).isTextual() || node.path(field).asText().length() > 16000)
          throw new IllegalArgumentException(
              "The page reading was incomplete. Try reading this PDF again.");
      if (node.path("page_text").asText().isBlank()
          && node.path("diagram_notes").asText().isBlank())
        throw new IllegalArgumentException(
            "No readable content was found on a PDF page. Upload a clearer copy.");
    } catch (IllegalArgumentException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalArgumentException("The AI page reading could not be read. Try again.");
    }
  }

  public Context context(long assignment) throws SQLException {
    StringBuilder requirements = new StringBuilder(), answers = new StringBuilder();
    boolean uncertain = false;
    int read = 0, total = 0;
    // Metadata and readings only: polling and HTML rendering do not load image blobs.
    try (var c = open();
        var s =
            c.prepareStatement(
                "SELECT b.role,p.page_number,p.reading FROM vision_bindings b JOIN vision_pages p"
                    + " ON b.token=p.token WHERE b.assignment_id=? ORDER BY"
                    + " b.role,p.page_number")) {
      s.setLong(1, assignment);
      try (var r = s.executeQuery()) {
        while (r.next()) {
          total++;
          String reading = r.getString("reading");
          if (reading.isBlank()) continue;
          read++;
          try {
            var node = AssignmentReview.JSON.readTree(reading);
            StringBuilder target = "answers".equals(r.getString("role")) ? answers : requirements;
            target
                .append("\n[AI visual reading: ")
                .append(r.getString("role"))
                .append(" PDF, page ")
                .append(r.getInt("page_number"))
                .append("]\n")
                .append(node.path("page_text").asText())
                .append("\nDiagram observations: ")
                .append(node.path("diagram_notes").asText())
                .append('\n');
            if (!node.path("uncertainties").asText().isBlank()) {
              uncertain = true;
              target
                  .append("Uncertain details: ")
                  .append(node.path("uncertainties").asText())
                  .append('\n');
            }
          } catch (Exception e) {
            throw new SQLException("Saved PDF reading could not be loaded.");
          }
        }
      }
    }
    return new Context(
        requirements.toString(), answers.toString(), uncertain || read < total, read, total);
  }
}
