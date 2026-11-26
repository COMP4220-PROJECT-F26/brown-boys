package com.studyplanner;

import java.math.BigDecimal;
import java.util.*;

/** User-confirmed coverage and point allocations; never inferred from an AI response. */
final class ReviewRequirements {
  static List<String> ids(String input) {
    if (input == null || input.isBlank()) return List.of();
    if (input.length() > 5000) throw new IllegalArgumentException("The question list is too long.");
    var values = new LinkedHashSet<String>();
    for (String part : input.split("[,;\\r\\n]+")) {
      String id = part.strip();
      if (!id.matches("[A-Za-z0-9][A-Za-z0-9._()* -]{0,59}"))
        throw new IllegalArgumentException(
            "Separate question IDs with commas, for example Q1a, Q1b, Q2. List each subpart"
                + " separately.");
      if (!values.add(id))
        throw new IllegalArgumentException("The question list repeats " + id + ".");
    }
    if (values.size() > 100)
      throw new IllegalArgumentException("List at most 100 question subparts.");
    return List.copyOf(values);
  }

  static Map<String, BigDecimal> marks(String input, List<String> ids) {
    var result = new LinkedHashMap<String, BigDecimal>();
    if (input == null || input.isBlank()) return result;
    if (input.length() > 5000) throw new IllegalArgumentException("The marks list is too long.");
    for (String entry : input.split("[,;\\r\\n]+")) {
      String[] pair = entry.split("=", -1);
      try {
        if (pair.length != 2 || !ids.contains(pair[0].strip()))
          throw new IllegalArgumentException();
        var value = new BigDecimal(pair[1].strip());
        if (value.signum() <= 0
            || value.compareTo(new BigDecimal("10000")) > 0
            || value.scale() > 4) throw new IllegalArgumentException();
        if (result.put(pair[0].strip(), value) != null) throw new IllegalArgumentException();
      } catch (IllegalArgumentException error) {
        throw new IllegalArgumentException(
            "Use listed question IDs and positive marks, for example Q1a=2, Q1b=3. Do not repeat an"
                + " ID.");
      }
    }
    if (result.size() != ids.size())
      throw new IllegalArgumentException(
          "Enter marks for every listed subpart, or leave the entire marks field blank for feedback"
              + " without a score.");
    return Collections.unmodifiableMap(result);
  }

  static void coverage(
      List<String> expected, List<com.fasterxml.jackson.databind.JsonNode> actual) {
    if (expected.isEmpty())
      throw new IllegalArgumentException(
          "Enter every question/subpart ID in the review form before checking your work.");
    var found = new LinkedHashSet<String>();
    for (var item : actual) found.add(item.path("question").asText());
    if (actual.size() != expected.size() || !found.equals(new LinkedHashSet<>(expected)))
      throw new IllegalArgumentException(
          "The AI question list does not match your confirmed IDs. No review or score was accepted."
              + " Check the list, then choose Read questions again & recheck.");
  }
}
