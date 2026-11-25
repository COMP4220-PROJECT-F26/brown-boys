package com.studyplanner;

import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

/** A bounded, single-file multipart reader. Filenames are never used as filesystem paths. */
public final class AssignmentUpload {
  public record File(String name, byte[] bytes) {}

  private AssignmentUpload() {}

  public static File read(HttpExchange exchange) throws IOException {
    String type = exchange.getRequestHeaders().getFirst("Content-Type");
    if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("multipart/form-data;"))
      throw new IllegalArgumentException("Choose a file using the upload button.");
    var match =
        Pattern.compile("boundary=(?:\"([^\"]+)\"|([^;\\s]+))", Pattern.CASE_INSENSITIVE)
            .matcher(type);
    if (!match.find()) throw new IllegalArgumentException("The upload boundary is missing.");
    String boundary = match.group(1) != null ? match.group(1) : match.group(2);
    if (!boundary.matches("[A-Za-z0-9'()+_,./:=?-]{1,70}"))
      throw new IllegalArgumentException("The upload boundary is invalid.");
    byte[] data = exchange.getRequestBody().readNBytes(AssignmentFiles.MAX_BYTES + 16385);
    if (data.length > AssignmentFiles.MAX_BYTES + 16384)
      throw new IllegalArgumentException("Choose a file up to 5 MB.");
    byte[] start = ("--" + boundary + "\r\n").getBytes(StandardCharsets.ISO_8859_1);
    if (!starts(data, 0, start))
      throw new IllegalArgumentException("The upload could not be read.");
    int headerEnd = index(data, "\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1), start.length);
    if (headerEnd < 0 || headerEnd - start.length > 8192)
      throw new IllegalArgumentException("The upload headers are invalid.");
    String headers =
        new String(data, start.length, headerEnd - start.length, StandardCharsets.ISO_8859_1);
    if (!Pattern.compile("(?im)^Content-Disposition:\\s*form-data;[^\\r\\n]*\\bname=\"file\"")
        .matcher(headers)
        .find()) throw new IllegalArgumentException("Choose one file at a time.");
    var filename = Pattern.compile("(?i)filename=\"([^\"\\r\\n]{1,250})\"").matcher(headers);
    if (!filename.find()) throw new IllegalArgumentException("The uploaded file has no filename.");
    byte[] end = ("\r\n--" + boundary + "--").getBytes(StandardCharsets.ISO_8859_1);
    int finish = index(data, end, headerEnd + 4);
    if (finish < 0) throw new IllegalArgumentException("Upload one file at a time.");
    if (index(
            data,
            ("\r\n--" + boundary + "\r\n").getBytes(StandardCharsets.ISO_8859_1),
            headerEnd + 4)
        >= 0) throw new IllegalArgumentException("Upload one file at a time.");
    int suffix = finish + end.length;
    if (suffix != data.length
        && !(suffix + 2 == data.length && data[suffix] == '\r' && data[suffix + 1] == '\n'))
      throw new IllegalArgumentException("Unexpected data after the uploaded file.");
    String name = filename.group(1).replace('\\', '/');
    name = name.substring(name.lastIndexOf('/') + 1);
    return new File(name, Arrays.copyOfRange(data, headerEnd + 4, finish));
  }

  private static boolean starts(byte[] data, int offset, byte[] match) {
    if (offset + match.length > data.length) return false;
    for (int i = 0; i < match.length; i++) if (data[offset + i] != match[i]) return false;
    return true;
  }

  private static int index(byte[] data, byte[] match, int start) {
    outer:
    for (int i = start; i <= data.length - match.length; i++) {
      for (int j = 0; j < match.length; j++) if (data[i + j] != match[j]) continue outer;
      return i;
    }
    return -1;
  }
}
