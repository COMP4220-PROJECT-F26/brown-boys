package ca.uwindsor.studyplanner.rescue.ui;

import ca.uwindsor.studyplanner.rescue.DemoData;
import ca.uwindsor.studyplanner.rescue.model.*;
import ca.uwindsor.studyplanner.rescue.service.*;
import ca.uwindsor.studyplanner.rescue.storage.LocalStorage;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.*;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/** A standalone Swing frontend. Can later be embedded as a panel in the team's main application. */
public final class RescueApp extends JFrame {
    private static final Color NAVY = new Color(35, 54, 82);
    private static final Color GREEN = new Color(39, 116, 95);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private PlannerState state;
    private final GoalModel goalModel = new GoalModel();
    private final SessionModel sessionModel = new SessionModel();
    private final WeeklyAvailabilityModel availabilityModel = new WeeklyAvailabilityModel();
    private final JTable goals = new JTable(goalModel);
    private final JTable sessions = new JTable(sessionModel);
    private final JTable availability = new JTable(availabilityModel);
    private final JLabel summary = new JLabel();
    private final JLabel status = new JLabel("Ready");
    private final JTextField weekField = new JTextField(LocalDate.now().with(DayOfWeek.MONDAY).toString(), 11);
    private final JComboBox<Integer> blockSize = new JComboBox<>(new Integer[]{15, 20, 30, 45, 60, 90, 120});
    private final JTabbedPane tabs = new JTabbedPane();
    private final JComboBox<CourseFilterChoice> courseFilter = new JComboBox<>();
    private final JComboBox<SessionFilters.Status> statusFilter =
            new JComboBox<>(SessionFilters.Status.values());
    private final JComboBox<SessionFilters.DateRange> dateFilter =
            new JComboBox<>(SessionFilters.DateRange.values());
    private final JTextField sessionSearch = new JTextField(12);
    private final JLabel visibleCount = new JLabel("Showing all sessions");
    private TableRowSorter<SessionModel> sessionSorter;
    private boolean updatingFilters;


    public RescueApp() {
        super("Study Plan Rescue • COMP 4220");
        try { state = LocalStorage.load(LocalStorage.DEFAULT_FILE); }
        catch (IOException e) {
            state = new PlannerState();
            SwingUtilities.invokeLater(() -> error("Your saved file could not be loaded. New empty workspace opened.\n" + e.getMessage()));
        }
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1000, 620));
        setSize(1120, 730);
        setLocationRelativeTo(null);
        setContentPane(buildLayout());
        blockSize.setSelectedItem(state.chunkMinutes);
        refresh();
    }

    private Container buildLayout() {
        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(new Color(245, 247, 250));
        JPanel header = new JPanel(new BorderLayout(4, 8));
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(16, 22, 16, 22));
        JLabel title = new JLabel("STUDY PLAN RESCUE");
        title.setFont(new Font("SansSerif", Font.BOLD, 25));
        title.setForeground(Color.WHITE);
        JLabel subtitle = new JLabel("Recover missed study time without losing your completed work");
        subtitle.setFont(new Font("SansSerif", Font.PLAIN, 13));
        subtitle.setForeground(new Color(224, 234, 244));
        JPanel titles = new JPanel(new GridLayout(2, 1, 0, 3));
        titles.setOpaque(false);
        titles.add(title); titles.add(subtitle);
        header.add(titles, BorderLayout.WEST);
        root.add(header, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(16, 20, 12, 20));
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 9, 5));
        controls.setOpaque(false);
        controls.add(new JLabel("Week of (Monday):"));
        controls.add(weekField);
        controls.add(new JLabel("Session size:"));
        controls.add(blockSize);
        controls.add(new JLabel("minutes"));
        JButton rescueButton = primaryButton("Rescue entire week");
        rescueButton.addActionListener(e -> performRescue());
        controls.add(rescueButton);
        JButton exampleButton = new JButton("Load example");
        exampleButton.addActionListener(e -> loadExample());
        controls.add(exampleButton);
        center.add(controls, BorderLayout.NORTH);

        configureTable(goals);
        configureTable(sessions);
        configureTable(availability);
        goals.setAutoCreateRowSorter(true);
        sessionSorter = new TableRowSorter<>(sessionModel);
        sessions.setRowSorter(sessionSorter);
        tabs.addTab("Study goals", tabPanel(goals, new String[][]{
                {"Add study goal", "addGoal"}, {"Remove goal", "removeGoal"}}));
        tabs.addTab("Study sessions", tabPanel(sessions, new String[][]{
                {"Add planned session", "addSession"}, {"Mark missed", "missed"},
                {"Simulate missed (demo)", "simulateMissed"},
                {"Rescue selected session", "rescueSelected"},
                {"Mark completed", "completed"}, {"Remove planned", "removeSession"}}));
        tabs.addTab("Weekly availability", tabPanel(availability, new String[][]{
                {"Save availability", "save"}}));
        center.add(tabs, BorderLayout.CENTER);

        JPanel stats = new JPanel(new BorderLayout(0, 7));
        stats.setOpaque(false);
        summary.setFont(new Font("SansSerif", Font.BOLD, 13));
        stats.add(summary, BorderLayout.NORTH);
        status.setForeground(new Color(83, 96, 114));
        stats.add(status, BorderLayout.SOUTH);
        center.add(stats, BorderLayout.SOUTH);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private JPanel tabPanel(JTable table, String[][] buttons) {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBorder(new EmptyBorder(14, 0, 0, 0));
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        toolbar.setOpaque(false);
        for (String[] pair : buttons) {
            JButton b = new JButton(pair[0]);
            b.addActionListener(e -> {
                switch (pair[1]) {
                    case "addGoal" -> addGoal();
                    case "removeGoal" -> removeGoal();
                    case "addSession" -> addSession();
                    case "missed" -> updateSelected(SessionStatus.MISSED);
                    case "simulateMissed" -> simulateSelectedMissed();
                    case "rescueSelected" -> performSelectedRescue();
                    case "completed" -> updateSelected(SessionStatus.COMPLETED);
                    case "removeSession" -> removeSession();
                    case "cleanup" -> cleanupSessions();
                    case "save" -> save();
                }
            });
            toolbar.add(b);
        }
        if (table == sessions) {
            JPanel top = new JPanel(new BorderLayout(0, 8));
            top.setOpaque(false);
            top.add(buildSessionFilters(), BorderLayout.NORTH);
            top.add(toolbar, BorderLayout.SOUTH);
            panel.add(top, BorderLayout.NORTH);
        } else {
            panel.add(toolbar, BorderLayout.NORTH);
        }
        JScrollPane scroll = new JScrollPane(table);
        scroll.getViewport().setBackground(Color.WHITE);
        panel.add(scroll, BorderLayout.CENTER);
        if (table == availability) {
            JLabel helper = new JLabel("Edit start/end as HH:mm. Available windows repeat weekly; rescue only uses future slots before an exam.");
            helper.setBorder(new EmptyBorder(5, 6, 6, 6));
            panel.add(helper, BorderLayout.SOUTH);
        } else if (table == sessions) {
            JLabel helper = new JLabel("Choose a MISSED / SIMULATED MISSED row for 'Rescue selected session'. 'Rescue entire week' rebuilds all unfinished plans.");
            helper.setBorder(new EmptyBorder(5, 6, 6, 6));
            panel.add(helper, BorderLayout.SOUTH);
        }
        return panel;
    }

    /** Table-only filters: never change PlannerState or the local save file. */
    private JPanel buildSessionFilters() {
        JPanel filters = new JPanel(new GridLayout(2, 1, 0, 2));
        filters.setOpaque(false);
        JPanel selectors = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        selectors.setOpaque(false);
        selectors.add(new JLabel("Show:"));
        courseFilter.setPrototypeDisplayValue(new CourseFilterChoice("", "Course: COMP 4220 — long topic"));
        selectors.add(courseFilter);
        selectors.add(statusFilter);
        selectors.add(dateFilter);
        selectors.add(visibleCount);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        actions.setOpaque(false);
        actions.add(new JLabel("Search:"));
        actions.add(sessionSearch);
        JButton clear = new JButton("Reset filters");
        clear.addActionListener(e -> {
            courseFilter.setSelectedIndex(0);
            statusFilter.setSelectedItem(SessionFilters.Status.ALL);
            dateFilter.setSelectedItem(SessionFilters.DateRange.ALL);
            sessionSearch.setText("");
            applySessionFilters();
        });
        actions.add(clear);
        JButton cleanup = new JButton("Cleanup sessions...");
        cleanup.addActionListener(e -> cleanupSessions());
        actions.add(cleanup);
        filters.add(selectors);
        filters.add(actions);
        courseFilter.addActionListener(e -> applySessionFilters());
        statusFilter.addActionListener(e -> applySessionFilters());
        dateFilter.addActionListener(e -> applySessionFilters());
        sessionSearch.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { applySessionFilters(); }
            public void removeUpdate(DocumentEvent e) { applySessionFilters(); }
            public void changedUpdate(DocumentEvent e) { applySessionFilters(); }
        });
        return filters;
    }

    private void refreshFilterCourses() {
        String id = "";
        CourseFilterChoice selected = (CourseFilterChoice) courseFilter.getSelectedItem();
        if (selected != null) id = selected.id();
        updatingFilters = true;
        courseFilter.removeAllItems();
        courseFilter.addItem(new CourseFilterChoice("", "All courses"));
        for (WorkItem item : state.work) {
            courseFilter.addItem(new CourseFilterChoice(item.id(), item.course() + " — " + item.topic()));
        }
        int match = 0;
        for (int i = 0; i < courseFilter.getItemCount(); i++) {
            if (courseFilter.getItemAt(i).id().equals(id)) { match = i; break; }
        }
        courseFilter.setSelectedIndex(match);
        updatingFilters = false;
    }

    private void applySessionFilters() {
        if (updatingFilters || state == null || sessionSorter == null) return;
        CourseFilterChoice course = (CourseFilterChoice) courseFilter.getSelectedItem();
        SessionFilters.Status st = (SessionFilters.Status) statusFilter.getSelectedItem();
        SessionFilters.DateRange dates = (SessionFilters.DateRange) dateFilter.getSelectedItem();
        String courseId = course == null ? "" : course.id();
        if (st == null) st = SessionFilters.Status.ALL;
        if (dates == null) dates = SessionFilters.DateRange.ALL;
        final SessionFilters.Status selectedStatus = st;
        final SessionFilters.DateRange selectedDate = dates;
        String search = sessionSearch.getText();
        LocalDateTime now = LocalDateTime.now();
        sessionSorter.setRowFilter(new RowFilter<>() {
            @Override public boolean include(Entry<? extends SessionModel, ? extends Integer> entry) {
                int modelRow = entry.getIdentifier();
                if (modelRow < 0 || modelRow >= state.sessions.size()) return false;
                StudySession session = state.sessions.get(modelRow);
                return SessionFilters.matches(session, state.findWork(session.workId()),
                        courseId, selectedStatus, selectedDate, search, now);
            }
        });
        visibleCount.setText("Showing " + sessions.getRowCount() + " / " + state.sessions.size());
    }

    /** Preview and confirm any deletion; save a restorable snapshot before changing the live data. */
    private void cleanupSessions() {
        JComboBox<SessionCleanup.Scope> choices = new JComboBox<>(SessionCleanup.Scope.values());
        choices.setSelectedItem(SessionCleanup.Scope.SIMULATED);
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBorder(new EmptyBorder(8, 8, 8, 8));
        content.add(new JLabel("Choose which sessions to remove:"), BorderLayout.NORTH);
        content.add(choices, BorderLayout.CENTER);
        JLabel note = new JLabel("<html>Nothing is deleted until you confirm.<br>"
                + "An automatic backup is created first. Goals and availability are kept.</html>");
        content.add(note, BorderLayout.SOUTH);
        if (JOptionPane.showConfirmDialog(this, content, "Cleanup study sessions",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        SessionCleanup.Scope scope = (SessionCleanup.Scope) choices.getSelectedItem();
        if (scope == null) return;
        Set<String> visibleIds = new LinkedHashSet<>();
        for (int row = 0; row < sessions.getRowCount(); row++) {
            int modelRow = sessions.convertRowIndexToModel(row);
            visibleIds.add(state.sessions.get(modelRow).id());
        }
        Set<String> candidates = SessionCleanup.preview(state.sessions, scope, visibleIds, LocalDateTime.now());
        if (candidates.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No sessions match this cleanup selection. Nothing changed.",
                    "Nothing to clean", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        long completed = state.sessions.stream().filter(s -> candidates.contains(s.id())
                && s.status() == SessionStatus.COMPLETED).count();
        long planned = state.sessions.stream().filter(s -> candidates.contains(s.id())
                && s.status() == SessionStatus.PLANNED).count();
        long missed = candidates.size() - planned - completed;
        boolean all = candidates.size() == state.sessions.size();
        String preview = "This will remove " + candidates.size() + " session(s):\n"
                + "  " + planned + " planned, " + completed + " completed, " + missed + " missed.\n\n"
                + "No study goals or weekly availability will be deleted.\n"
                + "A timestamped backup will be saved before any changes.\n\n"
                + "Proceed with this cleanup?";
        if (JOptionPane.showConfirmDialog(this, preview, "Review cleanup before deleting",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        // Completed history or all-session deletion requires an additional typed confirmation.
        if (all || completed > 0) {
            String phrase = all ? "DELETE ALL" : "DELETE";
            String entered = JOptionPane.showInputDialog(this,
                    "This cleanup includes " + (all ? "ALL " : "COMPLETED ")
                    + "sessions. Type " + phrase + " to confirm:",
                    "Final confirmation", JOptionPane.WARNING_MESSAGE);
            if (!phrase.equals(entered)) {
                status.setText("Cleanup cancelled: confirmation did not match. No data changed.");
                return;
            }
        }
        try {
            Path backup = createBackup();
            PlannerState updated = copyState();
            updated.sessions.clear();
            updated.sessions.addAll(SessionCleanup.afterRemoval(state.sessions, candidates));
            // Write the changed state first, then swap the in-memory reference only on success.
            LocalStorage.save(LocalStorage.DEFAULT_FILE, updated);
            state = updated;
            refresh();
            status.setText("Removed " + candidates.size() + " session(s). Backup: " + backup);
            JOptionPane.showMessageDialog(this,
                    "Removed " + candidates.size() + " session(s).\n\nRestore backup, if needed:\n" + backup,
                    "Cleanup complete", JOptionPane.INFORMATION_MESSAGE);
        } catch (IOException ex) {
            error("Cleanup was not completed. Existing study data remains unchanged.\n" + ex.getMessage());
        }
    }

    private PlannerState copyState() {
        PlannerState copy = new PlannerState();
        copy.work.addAll(state.work);
        copy.sessions.addAll(state.sessions);
        copy.availability.clear();
        copy.availability.putAll(state.availability);
        copy.chunkMinutes = state.chunkMinutes;
        return copy;
    }

    private Path createBackup() throws IOException {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS"));
        Path backup = LocalStorage.DEFAULT_FILE.resolveSibling("backups")
                .resolve("planner-data-before-cleanup-" + timestamp + "-" + UUID.randomUUID() + ".tsv");
        LocalStorage.save(backup, copyState());
        return backup;
    }

    private record CourseFilterChoice(String id, String label) {
        @Override public String toString() { return label; }
    }

    private void configureTable(JTable table) {
        table.setRowHeight(29);
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));
        table.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 12));
        table.getTableHeader().setBackground(new Color(228, 235, 241));
    }

    private JButton primaryButton(String label) {
        JButton b = new JButton(label);
        b.setBackground(GREEN);
        b.setForeground(Color.WHITE);
        b.setOpaque(true);
        b.setFocusPainted(false);
        b.setFont(new Font("SansSerif", Font.BOLD, 13));
        return b;
    }

    private void addGoal() {
        JTextField course = new JTextField(18);
        JTextField topic = new JTextField(18);
        JTextField exam = new JTextField(LocalDate.now().plusDays(10).format(DATE), 18);
        JTextField total = new JTextField("120", 18);
        JComboBox<Integer> confidence = new JComboBox<>(new Integer[]{1, 2, 3, 4, 5});
        confidence.setSelectedItem(3);
        JPanel fields = form(new String[]{"Course", "Topic", "Exam date (YYYY-MM-DD)",
                "Total study minutes", "Confidence (1 = need help)"},
                course, topic, exam, total, confidence);
        if (JOptionPane.showConfirmDialog(this, fields, "Add a study goal",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        try {
            LocalDate examDate = LocalDate.parse(exam.getText().trim());
            if (!examDate.isAfter(LocalDate.now())) throw new IllegalArgumentException("Exam date must be in the future.");
            WorkItem goal = WorkItem.create(course.getText(), topic.getText(), examDate,
                    Integer.parseInt(total.getText().trim()), (Integer) confidence.getSelectedItem());
            state.work.add(goal);
            save();
            tabs.setSelectedIndex(0);
        } catch (Exception ex) { error(ex.getMessage()); }
    }

    private void removeGoal() {
        int index = selectedModelRow(goals);
        if (index < 0) return;
        WorkItem w = state.work.get(index);
        if (JOptionPane.showConfirmDialog(this, "Remove '" + w.topic() + "' and all its study sessions?",
                "Confirm removal", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        state.work.remove(index);
        state.sessions.removeIf(s -> s.workId().equals(w.id()));
        save();
    }

    private void addSession() {
        if (state.work.isEmpty()) { error("Add a study goal first."); return; }
        JComboBox<GoalChoice> goal = new JComboBox<>();
        for (WorkItem w : state.work) goal.addItem(new GoalChoice(w));
        JTextField date = new JTextField(LocalDate.now().plusDays(1).toString(), 16);
        JTextField time = new JTextField("17:00", 16);
        JTextField minutes = new JTextField("30", 16);
        JPanel fields = form(new String[]{"Study goal", "Date (YYYY-MM-DD)", "Start (HH:mm)", "Minutes"},
                goal, date, time, minutes);
        if (JOptionPane.showConfirmDialog(this, fields, "Add planned study session",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        try {
            WorkItem selected = ((GoalChoice) Objects.requireNonNull(goal.getSelectedItem())).goal();
            LocalDate day = LocalDate.parse(date.getText().trim());
            if (!day.isBefore(selected.examDate())) throw new IllegalArgumentException("Session must be before the exam date.");
            StudySession newSession = StudySession.planned(selected.id(),
                    LocalDateTime.of(day, LocalTime.parse(time.getText().trim())),
                    Integer.parseInt(minutes.getText().trim()));
            if (newSession.startsAt().isBefore(LocalDateTime.now())) throw new IllegalArgumentException("Use a future session time.");
            for (StudySession other : state.sessions) {
                if ((other.status() == SessionStatus.PLANNED || other.status() == SessionStatus.COMPLETED)
                        && newSession.overlaps(other)) {
                    throw new IllegalArgumentException("That time overlaps another planned or completed session.");
                }
            }
            int booked = state.completedMinutes(selected.id())
                    + state.sessions.stream().filter(s -> s.workId().equals(selected.id())
                    && s.status() == SessionStatus.PLANNED).mapToInt(StudySession::minutes).sum();
            if (booked + newSession.minutes() > selected.targetMinutes()) {
                throw new IllegalArgumentException("This would schedule more than the goal's total minutes.");
            }
            state.sessions.add(newSession);
            save(); tabs.setSelectedIndex(1);
        } catch (Exception ex) { error(ex.getMessage()); }
    }

    private void updateSelected(SessionStatus next) {
        int index = selectedModelRow(sessions);
        if (index < 0) return;
        StudySession before = state.sessions.get(index);
        if (before.status() == next) { status.setText("No change: this session is already " + next + "."); return; }
        try {
            if (next == SessionStatus.COMPLETED) {
                WorkItem w = state.findWork(before.workId());
                if (w != null && state.completedMinutes(w.id()) + before.minutes() > w.targetMinutes()) {
                    throw new IllegalArgumentException("Completing this would exceed the goal's total minutes.");
                }
            }
            StudySession updated = next == SessionStatus.MISSED
                    ? SessionTransitions.markMissed(before, LocalDateTime.now())
                    : before.withStatus(next);
            state.sessions.set(index, updated);
            save();
            status.setText(next == SessionStatus.MISSED
                    ? "Missed session recorded after its end time. Rescue will only use later free slots."
                    : "Completed session saved. Rescue will preserve it.");
        } catch (Exception ex) { error(ex.getMessage()); }
    }

    /** Explicitly mark a future (or past) planned session as missed for demonstrations. */
    private void simulateSelectedMissed() {
        int index = selectedModelRow(sessions);
        if (index < 0) return;
        StudySession before = state.sessions.get(index);
        try {
            StudySession simulated = SessionTransitions.simulateMissed(before);
            int answer = JOptionPane.showConfirmDialog(this,
                    "Mark this session as SIMULATED MISSED?\n\n"
                    + "This is demonstration data, not a real missed session. "
                    + "It will remain clearly labeled in the saved schedule.\n"
                    + "Rescue will not place replacement study time before "
                    + before.endsAt().format(DATE_TIME) + ".",
                    "Demo: simulate missed session", JOptionPane.YES_NO_OPTION,
                    JOptionPane.QUESTION_MESSAGE);
            if (answer != JOptionPane.YES_OPTION) return;
            state.sessions.set(index, simulated);
            save();
            status.setText("Demo missed session recorded. Click Rescue this week; "
                    + "replacements will start after the original session ends.");
        } catch (Exception ex) { error(ex.getMessage()); }
    }

    private void removeSession() {
        int index = selectedModelRow(sessions);
        if (index < 0) return;
        StudySession session = state.sessions.get(index);
        if (session.status() == SessionStatus.COMPLETED) { error("Completed history cannot be removed here."); return; }
        if (JOptionPane.showConfirmDialog(this, "Remove this " + session.status().name().toLowerCase()
                + " session?", "Confirm", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        state.sessions.remove(index);
        save();
    }

    /** Reschedule one missed block, keeping all unrelated plans exactly as they are. */
    private void performSelectedRescue() {
        int index = selectedModelRow(sessions);
        if (index < 0) return;
        StudySession selected = state.sessions.get(index);
        if (!selected.status().isMissed()) {
            error("Select a MISSED or SIMULATED MISSED row, not a planned or completed session.");
            return;
        }
        try {
            if (availability.isEditing()) availability.getCellEditor().stopCellEditing();
            LocalDate monday = LocalDate.parse(weekField.getText().trim());
            state.chunkMinutes = (Integer) Objects.requireNonNull(blockSize.getSelectedItem());
            RescueResult result = RescueEngine.rescueSelected(state.work, state.sessions,
                    state.availability, monday, LocalDateTime.now(), state.chunkMinutes, selected.id());
            state.sessions.clear();
            state.sessions.addAll(result.sessions());
            save();
            tabs.setSelectedIndex(1);
            // Retain selection of the missed source row after sorting/refresh.
            for (int r = 0; r < state.sessions.size(); r++) {
                if (state.sessions.get(r).id().equals(selected.id())) {
                    int view = sessions.convertRowIndexToView(r);
                    if (view >= 0) sessions.setRowSelectionInterval(view, view);
                    break;
                }
            }
            WorkItem goal = state.findWork(selected.workId());
            String title = goal == null ? "Selected session" : goal.course() + " — " + goal.topic();
            String message = "Selected rescue: " + title + ". Scheduled " + result.scheduledMinutes()
                    + " min; " + result.totalRemainingMinutes() + " min could not fit. "
                    + "Other plans unchanged.";
            status.setText(message);
            if (result.totalRemainingMinutes() > 0) {
                JOptionPane.showMessageDialog(this,
                        message + "\n\nTry adding availability AFTER the missed session or choose a later week."
                        + "\nExisting sessions were kept intact.",
                        "Selected rescue — remaining work", JOptionPane.WARNING_MESSAGE);
            } else {
                JOptionPane.showMessageDialog(this,
                        message + "\nRepeated clicks won't create duplicate sessions.",
                        "Selected rescue complete", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception ex) { error(ex.getMessage()); }
    }

    private void performRescue() {
        try {
            if (availability.isEditing()) availability.getCellEditor().stopCellEditing();
            LocalDate monday = LocalDate.parse(weekField.getText().trim());
            state.chunkMinutes = (Integer) Objects.requireNonNull(blockSize.getSelectedItem());
            RescueResult result = RescueEngine.rescue(state.work, state.sessions, state.availability,
                    monday, LocalDateTime.now(), state.chunkMinutes);
            state.sessions.clear();
            state.sessions.addAll(result.sessions());
            save();
            tabs.setSelectedIndex(1);
            String message = "Scheduled " + result.scheduledMinutes() + " min; " +
                    result.totalRemainingMinutes() + " min could not fit this week. " +
                    "Replaced " + result.discardedPlannedSessions() + " unfinished planned sessions.";
            status.setText(message);
            if (result.totalRemainingMinutes() > 0) {
                StringBuilder details = new StringBuilder("Some study time could not be scheduled before the exam / within availability:\n\n");
                for (WorkItem w : state.work) {
                    int left = result.remainingMinutes().getOrDefault(w.id(), 0);
                    if (left > 0) details.append("• ").append(w.course()).append(" – ")
                            .append(w.topic()).append(": ").append(left).append(" minutes\n");
                }
                details.append("\nReplacements cannot use the missed session's original time. "
                        + "Try expanding availability after the missed block ends, "
                        + "or reducing planned work.");
                JOptionPane.showMessageDialog(this, details.toString(), "Unscheduled study time",
                        JOptionPane.WARNING_MESSAGE);
            } else {
                JOptionPane.showMessageDialog(this, "Your remaining study sessions have been rescheduled.\n"
                        + "Completed, missed, and simulated-missed history was preserved.", "Rescue complete",
                        JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception ex) { error(ex.getMessage()); }
    }

    private void loadExample() {
        if ((!state.work.isEmpty() || !state.sessions.isEmpty()) && JOptionPane.showConfirmDialog(this,
                "This replaces the current goals and sessions with demo data. Continue?",
                "Replace data?", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        state = DemoData.create(LocalDate.now());
        blockSize.setSelectedItem(state.chunkMinutes);
        weekField.setText(LocalDate.now().with(DayOfWeek.MONDAY).toString());
        save();
        status.setText("Demo loaded. Select a missed session and click Rescue selected session, or Rescue entire week.");
    }

    private void save() {
        try {
            LocalStorage.save(LocalStorage.DEFAULT_FILE, state);
            refresh();
            status.setText("Saved locally to " + LocalStorage.DEFAULT_FILE);
        } catch (IOException e) { error("Could not save study plan: " + e.getMessage()); }
    }

    private void refresh() {
        goalModel.fireTableDataChanged();
        sessionModel.fireTableDataChanged();
        availabilityModel.fireTableDataChanged();
        refreshFilterCourses();
        applySessionFilters();
        int goalsCount = state.work.size();
        int completed = state.sessions.stream().filter(s -> s.status() == SessionStatus.COMPLETED)
                .mapToInt(StudySession::minutes).sum();
        int planned = state.sessions.stream().filter(s -> s.status() == SessionStatus.PLANNED)
                .mapToInt(StudySession::minutes).sum();
        int target = state.work.stream().mapToInt(WorkItem::targetMinutes).sum();
        summary.setText("Goals: " + goalsCount + "     Total: " + target + " min     Completed: " +
                completed + " min     Currently planned: " + planned + " min     Not yet scheduled: " +
                Math.max(0, target - completed - planned) + " min");
    }

    private int selectedModelRow(JTable table) {
        int row = table.getSelectedRow();
        if (row < 0) { error("Select a row first."); return -1; }
        return table.convertRowIndexToModel(row);
    }

    private JPanel form(String[] labels, JComponent... fields) {
        JPanel form = new JPanel(new GridLayout(labels.length, 2, 10, 12));
        form.setBorder(new EmptyBorder(10, 8, 10, 8));
        for (int i = 0; i < labels.length; i++) {
            form.add(new JLabel(labels[i]));
            form.add(fields[i]);
        }
        return form;
    }

    private void error(String message) {
        JOptionPane.showMessageDialog(this, message, "Study Plan Rescue", JOptionPane.ERROR_MESSAGE);
    }

    private record GoalChoice(WorkItem goal) {
        @Override public String toString() { return goal.course() + " – " + goal.topic(); }
    }

    private final class GoalModel extends AbstractTableModel {
        private final String[] cols = {"Course", "Topic", "Exam", "Goal (min)", "Done", "Planned", "Unscheduled", "Confidence"};
        public int getRowCount() { return state.work.size(); }
        public int getColumnCount() { return cols.length; }
        public String getColumnName(int col) { return cols[col]; }
        public Object getValueAt(int row, int col) {
            WorkItem w = state.work.get(row);
            int done = state.completedMinutes(w.id());
            int planned = state.sessions.stream().filter(s -> s.workId().equals(w.id())
                    && s.status() == SessionStatus.PLANNED).mapToInt(StudySession::minutes).sum();
            return switch (col) {
                case 0 -> w.course(); case 1 -> w.topic(); case 2 -> w.examDate().toString();
                case 3 -> w.targetMinutes(); case 4 -> done; case 5 -> planned;
                case 6 -> Math.max(0, w.targetMinutes() - done - planned);
                default -> w.confidence();
            };
        }
    }

    private final class SessionModel extends AbstractTableModel {
        private final String[] cols = {"Date", "Start", "Course", "Topic", "Minutes", "Status", "Type"};
        public int getRowCount() { return state.sessions.size(); }
        public int getColumnCount() { return cols.length; }
        public String getColumnName(int col) { return cols[col]; }
        public Object getValueAt(int row, int col) {
            StudySession s = state.sessions.get(row);
            WorkItem w = state.findWork(s.workId());
            return switch (col) {
                case 0 -> s.startsAt().toLocalDate().toString();
                case 1 -> s.startsAt().toLocalTime().toString();
                case 2 -> w == null ? "(unknown)" : w.course();
                case 3 -> w == null ? "(unknown)" : w.topic();
                case 4 -> s.minutes(); case 5 -> s.status().name().replace('_', ' ');
                default -> s.rescueGenerated() ? "Rescued" : "Original";
            };
        }
    }

    private final class WeeklyAvailabilityModel extends AbstractTableModel {
        private final String[] cols = {"Day", "Available", "Start (HH:mm)", "End (HH:mm)"};
        public int getRowCount() { return 7; }
        public int getColumnCount() { return cols.length; }
        public String getColumnName(int c) { return cols[c]; }
        public Class<?> getColumnClass(int column) { return column == 1 ? Boolean.class : String.class; }
        public boolean isCellEditable(int row, int col) { return col > 0; }
        public Object getValueAt(int row, int col) {
            DayOfWeek day = DayOfWeek.of(row + 1);
            Availability w = state.availability.get(day);
            return switch (col) {
                case 0 -> day.name().charAt(0) + day.name().substring(1).toLowerCase();
                case 1 -> w.enabled(); case 2 -> w.start().toString(); default -> w.end().toString();
            };
        }
        public void setValueAt(Object value, int row, int col) {
            DayOfWeek day = DayOfWeek.of(row + 1);
            Availability before = state.availability.get(day);
            try {
                Availability updated = switch (col) {
                    case 1 -> new Availability(day, before.start(), before.end(), (Boolean) value);
                    case 2 -> new Availability(day, LocalTime.parse(value.toString().trim()), before.end(), before.enabled());
                    case 3 -> new Availability(day, before.start(), LocalTime.parse(value.toString().trim()), before.enabled());
                    default -> before;
                };
                state.availability.put(day, updated);
                fireTableRowsUpdated(row, row);
                save();
            } catch (RuntimeException ex) { error("Invalid study time. Use 24-hour HH:mm and make end later than start."); fireTableRowsUpdated(row, row); }
        }
    }

    public static void main(String[] args) {
        try { UIManager.setLookAndFeel("javax.swing.plaf.nimbus.NimbusLookAndFeel"); }
        catch (Exception ignored) { /* default Swing look and feel is fine */ }
        SwingUtilities.invokeLater(() -> new RescueApp().setVisible(true));
    }
}
