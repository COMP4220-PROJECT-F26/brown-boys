package com.studyplanner;

import java.io.*;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.*;

public final class MistakeView {
  private MistakeView() {}

  public static String render(
      MistakeStore store,
      boolean configured,
      long id,
      int step,
      String error,
      Map<String, List<String>> fields)
      throws IOException, SQLException {
    var assignment = id == 0 ? null : store.find(id).orElse(null);
    if (id != 0 && assignment == null) {
      id = 0;
      if (error.isEmpty())
        error = "That assignment could not be found. Start a new one or choose a saved assignment.";
      step = 1;
    }
    var documents = store.documents().bindings(id);
    var savedDocuments = new LinkedHashMap<>(documents);
    if (!error.isEmpty())
      for (String role : List.of("instructions", "rubric", "answers")) {
        if (fields.containsKey(role + "Document")) {
          String token = MistakePage.one(fields, role + "Document", "");
          documents.remove(role);
          if (!token.isEmpty())
            try {
              store.documents().find(token).ifPresent(doc -> documents.put(role, doc));
            } catch (IllegalArgumentException ignored) {
            }
        }
      }
    boolean locked = assignment != null && "GRADING".equals(assignment.status());
    String title = assignment == null ? "" : assignment.title();
    String instructions = assignment == null ? "" : assignment.instructions();
    String rubric = assignment == null ? "" : assignment.rubric();
    String answers = assignment == null ? "" : assignment.answers();
    String marks =
        assignment == null || assignment.maxMarks() == null
            ? ""
            : assignment.maxMarks().toPlainString();
    String savedTitle = title,
        savedInstructions = instructions,
        savedRubric = rubric,
        savedAnswers = answers,
        savedMarks = marks;
    if (!error.isEmpty() && "saveInstructions".equals(MistakePage.one(fields, "action", ""))) {
      title = MistakePage.one(fields, "title", title);
      instructions = MistakePage.one(fields, "instructions", instructions);
      rubric = MistakePage.one(fields, "rubric", rubric);
      marks = MistakePage.one(fields, "maxMarks", marks);
    }
    if (!error.isEmpty() && "saveAnswers".equals(MistakePage.one(fields, "action", "")))
      answers = MistakePage.one(fields, "answers", answers);
    var content = new StringBuilder();
    String selectedId = id == 0 ? "" : Long.toString(id);
    content.append(
        "<div class=\"assignment-picker\"><label>Working on<select id=\"assignment-picker\"><option"
            + " value=\"\">New assignment</option>");
    for (var a : store.assignments())
      content
          .append("<option value=\"")
          .append(a.id())
          .append("\"")
          .append(a.id() == id ? " selected" : "")
          .append(">")
          .append(e(a.title()))
          .append(" · ")
          .append(a.status().toLowerCase(Locale.ROOT))
          .append("</option>");
    content.append(
        "</select></label><a class=\"text-link\" href=\"/mistakes\">Start a new"
            + " assignment</a></div>");
    content.append(
        """
        <section class="mistake-step" data-mstep="1">
            <header class="step-heading"><p class="eyebrow">STEP 1 OF 4</p><h2 tabindex="-1">What was the assignment?</h2>
                <p>Add the instructions. A rubric or answer key makes the suggested grading more useful.</p></header>
        """);
    if (step == 1 && !error.isEmpty()) content.append(error(error));
    content
        .append(
            "<form action=\"/mistakes\" method=\"post\" class=\"panel mistake-draft\""
                + " data-server-error=\"")
        .append(step == 1 && !error.isEmpty())
        .append(
            "\"><input type=\"hidden\" name=\"action\" value=\"saveInstructions\"><input"
                + " type=\"hidden\" name=\"id\" value=\"")
        .append(selectedId)
        .append("\"><fieldset ")
        .append(locked ? "disabled" : "")
        .append(">");
    content
        .append("<label>Assignment name<input name=\"title\" maxlength=\"120\" data-saved-value=\"")
        .append(e(savedTitle))
        .append("\" value=\"")
        .append(e(title))
        .append("\" placeholder=\"e.g. Calculus assignment 3\" required></label>");
    content.append(
        upload(
            "instructions",
            "Assignment instructions",
            instructions,
            savedInstructions,
            "Paste every question and requirement you want checked.",
            true,
            documents.get("instructions"),
            savedDocuments.get("instructions")));
    content.append(
        upload(
            "rubric",
            "Rubric or answer key (optional)",
            rubric,
            savedRubric,
            "Include the marking criteria and point values if you have them.",
            false,
            documents.get("rubric"),
            savedDocuments.get("rubric")));
    content
        .append(
            "<label class=\"marks-field\">Total marks (optional)<input type=\"number\""
                + " name=\"maxMarks\" min=\"0.01\" max=\"10000\" step=\"0.01\" data-saved-value=\"")
        .append(e(savedMarks))
        .append("\" value=\"")
        .append(e(marks))
        .append(
            "\" placeholder=\"e.g. 50\"><small>Use the stated total. Leave blank if it is not"
                + " given.</small></label><button>Save instructions &amp; continue"
                + " →</button></fieldset></form>");
    content.append(footer(0, 2, "Next: answers"));
    content.append("</section>");

    content.append(
        "<section class=\"mistake-step\" data-mstep=\"2\"><header class=\"step-heading\"><p"
            + " class=\"eyebrow\">STEP 2 OF 4</p><h2 tabindex=\"-1\">Add your answers.</h2><p>Use"
            + " the same question numbers as the instructions. Review uploaded text before saving"
            + " it.</p></header>");
    if (step == 2 && !error.isEmpty()) content.append(error(error));
    if (assignment == null)
      content.append("<p class=\"notice\">Save the instructions in step 1 first.</p>");
    content
        .append(
            "<form action=\"/mistakes\" method=\"post\" class=\"panel mistake-draft\""
                + " data-server-error=\"")
        .append(step == 2 && !error.isEmpty())
        .append(
            "\"><input type=\"hidden\" name=\"action\" value=\"saveAnswers\"><input type=\"hidden\""
                + " name=\"id\" value=\"")
        .append(selectedId)
        .append("\"><fieldset ")
        .append(locked || assignment == null ? "disabled" : "")
        .append(">");
    content.append(
        upload(
            "answers",
            "Your answers",
            answers,
            savedAnswers,
            "Include your working, explanations, or code. No uploaded code will be executed.",
            true,
            documents.get("answers"),
            savedDocuments.get("answers")));
    content
        .append("<button>Save answers &amp; continue →</button></fieldset></form>")
        .append(footer(1, 3, "Next: check my work"))
        .append("</section>");

    content.append(
        "<section class=\"mistake-step\" data-mstep=\"3\"><header class=\"step-heading\"><p"
            + " class=\"eyebrow\">STEP 3 OF 4</p><h2 tabindex=\"-1\">Review your"
            + " feedback.</h2><p>Start with suggested mistakes. Check the explanation, then choose"
            + " what you want to practise.</p></header>");
    if (step == 3 && !error.isEmpty()) content.append(error(error));
    if (assignment == null || assignment.answers().isBlank())
      content.append(
          "<p class=\"notice\">Save your instructions and answers before asking for feedback.</p>");
    else {
      if (!configured)
        content.append(
            "<p class=\"notice\">AI checking is not connected on this computer yet. The person"
                + " running the app needs to configure Gemini. Your drafts can still be"
                + " saved.</p>");
      if (locked)
        content
            .append("<div class=\"panel grading-pending\" role=\"status\" data-grading-id=\"")
            .append(id)
            .append(
                "\"><span class=\"grading-dot\" aria-hidden=\"true\"></span><h3>Checking your"
                    + " work…</h3><p>Your answers are saved. You can leave this step and return"
                    + " while the check finishes.</p><p class=\"muted\""
                    + " id=\"grading-connection\"></p></div>");
      if (locked)
        content
            .append(
                "<form action=\"/mistakes\" method=\"post\"><input type=\"hidden\" name=\"action\""
                    + " value=\"cancelGrade\"><input type=\"hidden\" name=\"id\" value=\"")
            .append(id)
            .append("\"><button class=\"secondary\">Cancel this check</button></form>");
      else {
        if (!assignment.error().isEmpty()) content.append(error(assignment.error()));
        boolean hasFeedback =
            "REVIEW".equals(assignment.status()) && !assignment.feedback().isBlank();
        if (hasFeedback)
          content.append(
              "<details class=\"recheck-settings\"><summary>Check again or change review"
                  + " settings</summary><p>Your current feedback is below. Rechecking uses the AI"
                  + " service again; saved practice attempts stay in your queue.</p>");
        content
            .append(
                "<form action=\"/mistakes\" method=\"post\" class=\"panel grade-action\"><input"
                    + " type=\"hidden\" name=\"action\" value=\"grade\"><input type=\"hidden\""
                    + " name=\"id\" value=\"")
            .append(id)
            .append("\"><h3>")
            .append(e(title))
            .append(
                "</h3><p>Your text and complete attached PDFs will be sent to Google Gemini for AI"
                    + " feedback. Questions are reviewed independently before comparison with your"
                    + " answers. This can take several minutes on the first check. Google may use"
                    + " free-tier submissions to improve its products.</p>")
            .append(
                "<label>Question/subpart IDs<input name=\"expectedQuestions\" required"
                    + " placeholder=\"Q1a, Q1b, Q2\" value=\"")
            .append(e(MistakePage.one(fields, "expectedQuestions", store.reviewSetting(id, "ids"))))
            .append(
                "\"><small>Copy every question/subpart ID from your assignment, separated by"
                    + " commas. The review must cover this exact list.</small></label>")
            .append(
                "<label>Marks per subpart (optional)<input name=\"questionMarks\""
                    + " placeholder=\"Q1a=2, Q1b=3, Q2=5\" value=\"")
            .append(e(MistakePage.one(fields, "questionMarks", store.reviewSetting(id, "marks"))))
            .append(
                "\"><small>Use the stated marks for every listed subpart. Leave blank for feedback"
                    + " without a score. An answer key alone does not define"
                    + " marks.</small></label><button ")
            .append(configured ? "" : "disabled")
            .append(">")
            .append(
                "REVIEW".equals(assignment.status())
                    ? "Check saved answers again"
                    : "Check my work with Gemini")
            .append("</button>");
        if ("REVIEW".equals(assignment.status()) || "FAILED".equals(assignment.status())) {
          content
              .append("<button class=\"secondary\" name=\"reread\" value=\"yes\" ")
              .append(configured ? "" : "disabled")
              .append(
                  ">Read questions again &amp; recheck</button><p class=\"window-help\">The usual"
                      + " check reuses the saved question review. Choose the second button if the"
                      + " questions were read incorrectly; it takes an extra AI request.</p>");
        }
        content.append("</form>");
        if (hasFeedback) content.append("</details>");
        if ("REVIEW".equals(assignment.status()) && !assignment.feedback().isBlank()) {
          try {
            appendReview(
                content,
                assignment,
                AssignmentReview.parse(assignment.feedback(), assignment),
                fields);
          } catch (IllegalArgumentException invalid) {
            content.append(
                error(
                    "The saved feedback could not be read. Your answers are safe; check them"
                        + " again."));
          }
        }
      }
    }
    if (assignment != null && !documents.isEmpty()) {
      content.append(
          "<div class=\"panel pdf-reading\"><h3>Your source documents</h3><p>Complete PDFs are used"
              + " for review. Open the page links beside each result to check the original. Visual"
              + " readings and AI judgments can still be wrong.</p></div>");
    }
    content.append(footer(2, 4, "Next: practise mistakes")).append("</section>");

    content.append(
        "<section class=\"mistake-step\" data-mstep=\"4\"><header class=\"step-heading\"><p"
            + " class=\"eyebrow\">STEP 4 OF 4</p><h2 tabindex=\"-1\">Turn mistakes into"
            + " practice.</h2><p>Untried items and items needing practice come first. A later"
            + " unsuccessful retry brings an item back to the front group.</p><ol"
            + " class=\"practice-guide\"><li>Open the original question and try it again in your"
            + " own words.</li><li>Compare your working with the explanation.</li><li>Save your"
            + " self-check below. These buttons do not ask the AI to grade"
            + " you.</li></ol></header>");
    if (step == 4 && !error.isEmpty()) content.append(error(error));
    var mistakes = store.mistakes();
    if (mistakes.isEmpty())
      content.append(
          "<div class=\"panel\"><h3>Your practice queue is empty.</h3><p>After checking an"
              + " assignment, select the feedback items you agree with and save them"
              + " here.</p><button type=\"button\" data-mgo=\"3\">Back to feedback</button></div>");
    for (var mistake : mistakes) {
      content
          .append(
              "<article class=\"panel practice-item\"><div class=\"feedback-heading\"><span"
                  + " class=\"feedback-topic\">")
          .append(e(mistake.topic()))
          .append("</span><span class=\"status-badge\">")
          .append(
              switch (mistake.latestResult()) {
                case "CORRECT" -> "Last self-check: got it";
                case "NEEDS_PRACTICE" -> "Needs more practice";
                default -> "Not tried yet";
              })
          .append("</span></div><h3>")
          .append(e(mistake.question()))
          .append("</h3><p class=\"muted\">")
          .append(e(mistake.assignmentTitle()))
          .append(" · ")
          .append(mistake.attempts())
          .append(" retry attempt(s) · ")
          .append(e(mistake.reason()))
          .append("</p><details><summary>Review the explanation</summary><p>")
          .append(e(mistake.explanation()))
          .append("</p><p><strong>Try this:</strong> ")
          .append(e(mistake.improvement()))
          .append("</p></details>");
      try {
        var sources = AssignmentReview.JSON.readTree(mistake.pdfSources());
        if (sources.isObject() && !sources.isEmpty()) {
          content.append("<details><summary>Original PDF pages for this practice item</summary>");
          var fieldsIterator = sources.properties().iterator();
          while (fieldsIterator.hasNext()) {
            var entry = fieldsIterator.next();
            String token = entry.getValue().path("token").asText();
            var source = store.documents().find(token);
            if (source.isPresent())
              content
                  .append("<h4>")
                  .append(e(entry.getKey()))
                  .append("</h4>")
                  .append(
                      documentImages(source.get())
                          .replace(
                              "<button type=\"button\" class=\"quiet\" data-remove-document>Remove"
                                  + " PDF</button>",
                              ""));
          }
          content.append("</details>");
        }
      } catch (IllegalArgumentException ignored) {
      }
      var attempts = store.retries(mistake.id());
      if (!attempts.isEmpty()) {
        content.append("<details><summary>Previous attempts (" + attempts.size() + ")</summary>");
        for (var attempt : attempts) {
          String when =
              java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.ENGLISH)
                  .format(attempt.attempted().atZone(java.time.ZoneId.systemDefault()));
          content
              .append("<p><strong>")
              .append(e(when))
              .append(" · ")
              .append(
                  attempt.result().equals("CORRECT")
                      ? "Self-check: got it"
                      : "Self-check: needs practice")
              .append("</strong></p><blockquote>")
              .append(e(attempt.answer()))
              .append("</blockquote>");
        }
        content.append("</details>");
      }
      content
          .append(
              "<form action=\"/mistakes\" method=\"post\" class=\"practice-form\""
                  + " data-server-error=\"")
          .append(
              step == 4
                  && !error.isEmpty()
                  && Long.toString(mistake.id()).equals(MistakePage.one(fields, "mistakeId", "")))
          .append(
              "\"><input type=\"hidden\" name=\"action\" value=\"retry\"><input type=\"hidden\""
                  + " name=\"id\" value=\"")
          .append(selectedId)
          .append("\"><input type=\"hidden\" name=\"mistakeId\" value=\"")
          .append(mistake.id())
          .append(
              "\"><label>Your new attempt<textarea name=\"retryAnswer\" data-saved-value=\"\""
                  + " rows=\"4\" maxlength=\"12000\" required>")
          .append(
              step == 4
                      && Long.toString(mistake.id())
                          .equals(MistakePage.one(fields, "mistakeId", ""))
                  ? e(MistakePage.one(fields, "retryAnswer", ""))
                  : "")
          .append(
              "</textarea></label><p class=\"window-help\">Compare with the explanation, then"
                  + " record your own assessment. These retry buttons do not call the AI.</p><div"
                  + " class=\"inline-actions\"><button name=\"result\" value=\"CORRECT\">I got it"
                  + " this time</button><button class=\"secondary\" name=\"result\""
                  + " value=\"NEEDS_PRACTICE\">Still needs"
                  + " practice</button></div></form></article>");
    }
    content.append(footer(3, 0, "")).append("</section>");
    return resource("mistakes.html")
        .replace("<!--STYLES-->", resource("guided.css") + "\n" + resource("mistakes.css"))
        .replace("<!--CONTENT-->", content.toString())
        .replace("<!--ID-->", selectedId)
        .replace("<!--STEP-->", Integer.toString(step))
        .replace("<!--ERROR-->", Boolean.toString(!error.isEmpty()))
        .replace(
            "<!--INSTRUCTION_LENGTH-->", Integer.toString(instructions.length() + rubric.length()))
        .replace("<!--ANSWER_LENGTH-->", Integer.toString(answers.length()))
        .replace("<!--SCRIPT-->", resource("mistakes.js"));
  }

  private static String upload(
      String name,
      String label,
      String value,
      String savedValue,
      String help,
      boolean required,
      VisionDocuments.Document document,
      VisionDocuments.Document savedDocument) {
    return "<div class=\"assignment-field\" data-document-role=\""
        + name
        + "\"><label>"
        + label
        + "<textarea name=\""
        + name
        + "\" data-saved-value=\""
        + e(savedValue)
        + "\" id=\"text-"
        + name
        + "\" rows=\""
        + (name.equals("answers") ? 12 : 7)
        + "\" maxlength=\"12000\" "
        + (required && document == null ? "required" : "")
        + ">"
        + e(value)
        + "</textarea><small>"
        + help
        + "</small></label>"
        + documentPreview(name, document, savedDocument)
        + "<label class=\"upload-control\">Or upload PDF, DOCX or TXT<input"
        + " type=\"file\" accept=\".pdf,.docx,.txt\" data-import=\""
        + name
        + "\"></label><p class=\"import-note\" id=\"import-note-"
        + name
        + "\" role=\"status\"></p></div>";
  }

  private static String documentPreview(
      String role, VisionDocuments.Document doc, VisionDocuments.Document saved) {
    String token = doc == null ? "" : doc.token();
    return "<input type=\"hidden\" data-document-token name=\""
        + role
        + "Document\" value=\""
        + token
        + "\" data-saved-value=\""
        + (saved == null ? "" : saved.token())
        + "\">"
        + "<template data-saved-document>"
        + documentImages(saved)
        + "</template><div class=\"pdf-preview\" data-pdf-preview "
        + (doc == null ? "hidden" : "")
        + ">"
        + documentImages(doc)
        + "</div>";
  }

  private static String documentImages(VisionDocuments.Document doc) {
    if (doc == null) return "";
    var html = new StringBuilder();
    html.append("<p><strong>")
        .append(e(doc.name()))
        .append(" · ")
        .append(doc.pages())
        .append(
            " page(s)</strong></p><p class=\"window-help\">All pages are included. Open a"
                + " page to zoom in.</p><div class=\"pdf-pages\">");
    for (int page = 1; page <= doc.pages(); page++) {
      String url = "/mistakes/page?document=" + doc.token() + "&amp;page=" + page;
      html.append("<a href=\"")
          .append(url)
          .append("\" target=\"_blank\" rel=\"noopener\"><img src=\"")
          .append(url)
          .append("\" loading=\"lazy\" alt=\"PDF page ")
          .append(page)
          .append("\"><span>Page ")
          .append(page)
          .append("</span></a>");
    }
    return html.append(
            "</div><button type=\"button\" class=\"quiet\" data-remove-document>Remove"
                + " PDF</button>")
        .toString();
  }

  private static void appendReview(
      StringBuilder html,
      MistakeStore.Assignment a,
      AssignmentReview review,
      Map<String, List<String>> fields) {
    html.append("<section class=\"panel review-result\"><h3>Your suggested feedback</h3>");
    if (review.hasScore()) {
      String percent =
          review
              .earned()
              .multiply(new java.math.BigDecimal("100"))
              .divide(review.possible(), 1, RoundingMode.HALF_UP)
              .stripTrailingZeros()
              .toPlainString();
      html.append("<p class=\"suggested-score\">")
          .append(review.earned().stripTrailingZeros().toPlainString())
          .append(" / ")
          .append(review.possible().stripTrailingZeros().toPlainString())
          .append(" <span>(")
          .append(percent)
          .append("%)</span></p>");
    } else html.append("<p class=\"notice\">").append(e(review.scoreNote())).append("</p>");
    html.append("<p>Reviewed <strong>")
        .append(review.items().size())
        .append(
            "</strong> question parts. AI feedback is a study suggestion, not an instructor"
                + " grade.</p>")
        .append("<div class=\"review-overview\" aria-label=\"Feedback overview\">");
    var groups = List.of("mistakes", "uncertain", "reading", "correct");
    for (String group : groups) {
      long count = review.items().stream().filter(item -> item.group().equals(group)).count();
      html.append("<a href=\"#feedback-")
          .append(group)
          .append("\"><strong>")
          .append(count)
          .append("</strong><span>")
          .append(groupTitle(group))
          .append("</span></a>");
    }
    html.append(
        "</div><p><strong>Choose only the items you want to practise.</strong> Nothing is selected"
            + " automatically. Open the source evidence if a reading looks wrong.</p></section>");
    html.append(
            "<form action=\"/mistakes\" method=\"post\" id=\"save-feedback\" data-server-error=\"")
        .append("saveMistakes".equals(MistakePage.one(fields, "action", "")))
        .append(
            "\"><input type=\"hidden\" name=\"action\" value=\"saveMistakes\"><input"
                + " type=\"hidden\" name=\"id\" value=\"")
        .append(a.id())
        .append("\"><input type=\"hidden\" name=\"reviewKey\" value=\"")
        .append(MistakeStore.reviewKey(a.feedback()))
        .append("\">");
    for (String group : groups) {
      long count = review.items().stream().filter(item -> item.group().equals(group)).count();
      html.append("<details class=\"feedback-group\" id=\"feedback-")
          .append(group)
          .append("\" ")
          .append(
              group.equals("mistakes") || group.equals("uncertain") || !fields.isEmpty()
                  ? "open"
                  : "")
          .append("><summary>")
          .append(groupTitle(group))
          .append(" (")
          .append(count)
          .append(")</summary><p class=\"group-help\">")
          .append(groupHelp(group))
          .append("</p>");
      if (count == 0) html.append("<p>No items in this group.</p>");
      for (int i = 0; i < review.items().size(); i++) {
        var item = review.items().get(i);
        if (!item.group().equals(group)) continue;
        boolean editing = fields.containsKey("question_" + i);
        html.append(
                "<article class=\"panel feedback-item\"><div class=\"feedback-heading\"><span"
                    + " class=\"feedback-topic\">")
            .append(e(item.topic()))
            .append("</span><span class=\"status-badge ")
            .append(item.status())
            .append("\">")
            .append(e(itemLabel(item)))
            .append("</span></div><h3>")
            .append(e(item.question()))
            .append("</h3>");
        if (item.earned() != null)
          html.append("<p class=\"item-marks\">")
              .append(item.earned().stripTrailingZeros().toPlainString())
              .append(" / ")
              .append(item.possible().stripTrailingZeros().toPlainString())
              .append(" suggested marks</p>");
        html.append("<p class=\"feedback-explanation\">")
            .append(e(item.explanation()))
            .append("</p>");
        if (!item.improvement().isBlank())
          html.append("<p><strong>Next step:</strong> ")
              .append(e(item.improvement()))
              .append("</p>");
        if (item.readingCheck())
          html.append(
              "<p class=\"reading-hint\">Check the original page: a formula, diagram or excerpt"
                  + " could not be verified automatically. This is separate from the AI’s answer"
                  + " judgment.</p>");
        html.append(
            "<details class=\"feedback-evidence\"><summary>View source evidence &amp; checking"
                + " details</summary>");
        if (!item.verification().isEmpty())
          html.append("<p class=\"verification-note\" role=\"note\">")
              .append(e(item.verification()))
              .append("</p>");
        if (!item.sources().isEmpty()) {
          html.append(
              "<div class=\"evidence-links\"><strong>Check the source evidence</strong><ul>");
          for (var source : item.sources()) {
            html.append("<li>");
            if (source.page() > 0)
              html.append("<a target=\"_blank\" rel=\"noopener\" href=\"/mistakes/page?document=")
                  .append(e(source.token()))
                  .append("&amp;page=")
                  .append(source.page())
                  .append("\">")
                  .append(e(source.role()))
                  .append(" PDF · page ")
                  .append(source.page())
                  .append("</a>");
            else html.append(e(source.role())).append(" · typed text");
            html.append(
                    source.textMatched()
                        ? " — excerpt matched local text"
                        : " — visual or unverified excerpt")
                .append("<blockquote>")
                .append(e(source.excerpt()))
                .append("</blockquote></li>");
          }
          html.append("</ul></div>");
        }
        if (!item.answerExcerpt().isEmpty())
          html.append("<p class=\"quote-label\">From your answer</p><blockquote>")
              .append(e(item.answerExcerpt()))
              .append("</blockquote>");
        if (!item.requirementExcerpt().isEmpty())
          html.append("<p class=\"quote-label\">Relevant requirement</p><blockquote>")
              .append(e(item.requirementExcerpt()))
              .append("</blockquote>");
        html.append("</details>")
            .append(
                "<div class=\"feedback-choice\"><label><input type=\"checkbox\" name=\"item\""
                    + " value=\"")
            .append(i)
            .append("\" ")
            .append(
                fields.getOrDefault("item", List.of()).contains(Integer.toString(i))
                    ? "checked"
                    : "")
            .append(
                "> Save this for practice</label><button type=\"button\" class=\"quiet\""
                    + " data-edit-feedback>Edit practice item</button></div><fieldset"
                    + " data-feedback-fields ")
            .append(editing ? "" : "hidden disabled")
            .append(">");
        feedbackField(
            html, fields, i, "question", "Practice question", item.question(), 300, false);
        feedbackField(html, fields, i, "topic", "Topic", item.topic(), 150, false);
        feedbackField(html, fields, i, "reason", "Mistake reason", item.reason(), 150, false);
        feedbackField(
            html, fields, i, "explanation", "Explanation", item.explanation(), 4000, true);
        feedbackField(
            html, fields, i, "improvement", "How to improve", item.improvement(), 4000, true);
        html.append(
            "<button type=\"button\" class=\"quiet\" data-cancel-feedback>Cancel changes to this"
                + " item</button></fieldset></article>");
      }
      html.append("</details>");
    }
    html.append(
        "<div class=\"practice-save-bar\"><span data-selected-count role=\"status\""
            + " aria-live=\"polite\">Choose items to practise</span><button>Save selected practice"
            + " items →</button><button type=\"button\" class=\"secondary\" data-mgo=\"4\">Go to"
            + " practice queue</button></div></form>");
  }

  private static String groupTitle(String group) {
    return switch (group) {
      case "mistakes" -> "Suggested mistakes";
      case "reading" -> "Check PDF reading";
      case "correct" -> "Looks correct";
      default -> "Check this answer";
    };
  }

  private static String groupHelp(String group) {
    return switch (group) {
      case "mistakes" ->
          "The AI suggests a correction or missing step. Confirm it against your original before"
              + " saving it for practice.";
      case "reading" ->
          "The AI thinks these answers are correct, but their source readings need checking. These"
              + " are not counted as suggested mistakes.";
      case "correct" ->
          "The AI did not identify a mistake in these answers. This is not a guarantee that every"
              + " step is correct.";
      default ->
          "The review could not reach a clear result, or an older result did not retain the"
              + " original AI verdict. Read the explanation before deciding. A new check separates"
              + " PDF reading checks from suggested mistakes.";
    };
  }

  private static String itemLabel(AssignmentReview.Item item) {
    return switch (item.group()) {
      case "mistakes" ->
          item.proposedStatus().equals("partly_correct")
              ? "AI suggests a missing step"
              : "AI suggests a correction";
      case "reading" -> "AI: looks correct · check reading";
      case "correct" -> "AI: looks correct";
      default -> "Answer needs a check";
    };
  }

  private static void feedbackField(
      StringBuilder html,
      Map<String, List<String>> fields,
      int index,
      String key,
      String label,
      String original,
      int limit,
      boolean multiline) {
    String name = key + "_" + index;
    String value = MistakePage.one(fields, name, original);
    html.append("<label>").append(label);
    if (multiline)
      html.append("<textarea rows=\"3\" data-original-value=\"")
          .append(e(original))
          .append("\" name=\"")
          .append(name)
          .append("\" maxlength=\"")
          .append(limit)
          .append("\" required>")
          .append(e(value))
          .append("</textarea>");
    else
      html.append("<input data-original-value=\"")
          .append(e(original))
          .append("\" name=\"")
          .append(name)
          .append("\" value=\"")
          .append(e(value))
          .append("\" maxlength=\"")
          .append(limit)
          .append("\" required>");
    html.append("</label>");
  }

  private static String footer(int previous, int next, String text) {
    return "<footer class=\"step-footer\">"
        + (previous > 0
            ? "<button type=\"button\" class=\"secondary\" data-mgo=\""
                + previous
                + "\">← Back</button>"
            : "<span class=\"muted\">Your saved work stays on this computer.</span>")
        + (next > 0
            ? "<button type=\"button\" data-mnext=\"" + next + "\">" + text + " →</button>"
            : "")
        + "</footer>";
  }

  private static String resource(String name) throws IOException {
    try (var in = MistakeView.class.getResourceAsStream("/static/" + name)) {
      if (in == null) throw new IOException("Missing interface resource.");
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  private static String error(String text) {
    return "<p class=\"error\" role=\"alert\">" + e(text) + "</p>";
  }

  private static String e(String text) {
    return ExamDashboard.escape(text == null ? "" : text);
  }
}
