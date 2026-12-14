package com.studyplanner;

public final class AppShell {
  private AppShell() {}

  static final String[][] TOOLS = {
    {"/home", "Overview", "home"},
    {"/", "Exam study plan", "exams"},
    {"/workload", "Assignment workload", "workload"},
    {"/schedule", "Course timetable", "schedule"},
    {"/rescue", "Study Plan Rescue", "rescue"},
    {"/mistakes", "Mistake Tracker", "mistakes"},
    {"/mock-exams", "Timed Mock Exam Planner", "mock"},
    {"/grades", "Final Grade What-If", "grades"},
    {"/groups", "Group Study Time Finder", "groups"}
  };

  public static String wrap(String html, String active) {
    if (html.contains("data-unified-shell")) return html;
    var nav =
        new StringBuilder(
            "<aside class=\"app-sidebar\" data-unified-shell><a class=\"suite-brand\""
                + " href=\"/home\">Study Planner</a><p class=\"suite-caption\">One place for your"
                + " study work</p><nav aria-label=\"Main navigation\">");
    for (var t : TOOLS)
      nav.append("<a href=\"")
          .append(t[0])
          .append("\"")
          .append(t[2].equals(active) ? " aria-current=\"page\"" : "")
          .append(">")
          .append(t[1])
          .append("</a>");
    nav.append("</nav><p class=\"suite-local\">Saved on this computer</p></aside>");
    html = html.replace("</head>", "<link rel=\"stylesheet\" href=\"/assets/app.css\"></head>");
    html =
        html.replaceFirst("<body", "<body class=\"unified-app\" data-feature=\"" + active + "\"");
    int i = html.indexOf('>', html.indexOf("<body")) + 1;
    return html.substring(0, i)
        + nav
        + html.substring(i)
            .replace("</body>", "<script src=\"/assets/app.js\" defer></script></body>");
  }

  public static String page(String title, String active) {
    return wrap(
        "<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\"><meta name=\"viewport\""
            + " content=\"width=device-width,initial-scale=1\"><title>"
            + ExamDashboard.escape(title)
            + " · Study Planner</title></head><body><main class=\"suite-main\"><div class=\"page-intro\"><p"
            + " class=\"eyebrow\">STUDY TOOLS</p><h1>"
            + ExamDashboard.escape(title)
            + "</h1></div><div id=\"suite-notice\" role=\"status\" tabindex=\"-1\" hidden></div><div"
            + " id=\"suite-app\" aria-busy=\"true\"><p>Loading your saved"
            + " work…</p></div><noscript>Enable JavaScript to use this"
            + " tool.</noscript></main><script src=\"/assets/suite.js\""
            + " defer></script></body></html>",
        active);
  }
}
