package ca.uwindsor.studyplanner.mockexam.ui;

import ca.uwindsor.studyplanner.mockexam.model.*;
import ca.uwindsor.studyplanner.mockexam.service.*;
import ca.uwindsor.studyplanner.mockexam.storage.LocalStorage;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.*;
import java.io.IOException;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;

/** Four-tab standalone UI. The backend is separate so the team can reuse it later. */
public final class MockExamApp extends JFrame {
    private static final Color NAVY = new Color(33, 54, 82);
    private static final Color TEAL = new Color(29, 138, 121);
    private static final Color BG = new Color(242, 245, 249);
    private static final Color INK = new Color(39, 52, 69);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final DateTimeFormatter HOUR_MINUTE = DateTimeFormatter.ofPattern("HH:mm");

    private final MockExamService service;
    private final LocalStorage storage;
    private final JTabbedPane tabs = new JTabbedPane();
    private final DefaultTableModel examModel = readOnly(new String[]{"Course", "Mock exam", "Planned date", "Start time", "Duration", "Questions", "Target"});
    private final DefaultTableModel historyModel = readOnly(new String[]{"Started", "Course / exam", "Status", "Answered", "Correct", "Score", "Time used"});
    private final JTable examTable = makeTable(examModel);
    private final JTable historyTable = makeTable(historyModel);
    private List<MockExam> examRows = new ArrayList<>();
    private List<ExamAttempt> historyRows = new ArrayList<>();
    private List<ExamAttempt> finishedRows = new ArrayList<>();
    private final JComboBox<String> resultSelector = new JComboBox<>();
    private final JLabel resultHeadline = bigLabel("No finished attempts yet", 23);
    private final JLabel resultDetails = textLabel("Finish a mock exam to review your performance.", 14);
    private final JLabel resultTarget = textLabel("", 14);
    private final JLabel timerTitle = bigLabel("No mock exam running", 23);
    private final JLabel timerClock = bigLabel("00:00:00", 57);
    private final JLabel timerStatus = textLabel("Create an exam, then select Start exam.", 14);
    private final JLabel progressLabel = textLabel("Questions answered: 0 / 0", 14);
    private final JLabel footer = textLabel("", 12);
    private final JProgressBar timeProgress = new JProgressBar(0, 1000);
    private final JSpinner answeredSpinner = new JSpinner(new SpinnerNumberModel(0, 0, 1000, 1));
    private final JButton pauseButton = button("Pause", false);
    private final JButton resumeButton = button("Resume", false);
    private final JButton finishButton = button("Finish exam", false);
    private final JButton progressButton = button("Save progress", false);
    private final JButton scoreButton = button("Record / update score", true);
    private String displayedAttemptId = null;
    private String selectedResultId = null;
    private String spinnerAttemptId = null;
    private boolean loadingResults = false;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                LocalStorage store = LocalStorage.defaultStorage();
                MockExamService service = new MockExamService(store);
                service.synchronize(Instant.now());
                new MockExamApp(service, store).setVisible(true);
            } catch (Exception error) {
                JOptionPane.showMessageDialog(null, "Unable to open the saved data:\n" + error.getMessage()
                        + "\n\nYour saved file has not been cleared.",
                        "Study Planner", JOptionPane.ERROR_MESSAGE);
            }
        });
    }

    public MockExamApp(MockExamService service, LocalStorage storage) {
        super("Timed Mock Exam Planner • COMP 4220");
        this.service = Objects.requireNonNull(service);
        this.storage = Objects.requireNonNull(storage);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1000, 690));
        setSize(1220, 810);
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());
        add(header(), BorderLayout.NORTH);
        tabs.setFont(new Font("SansSerif", Font.PLAIN, 14));
        tabs.addTab("My Exams", examsTab());
        tabs.addTab("Exam Timer", timerTab());
        tabs.addTab("Results", resultsTab());
        tabs.addTab("History", historyTab());
        tabs.setBackground(BG);
        add(tabs, BorderLayout.CENTER);
        footer.setBorder(new EmptyBorder(8, 18, 9, 18));
        footer.setForeground(new Color(85, 102, 123));
        add(footer, BorderLayout.SOUTH);
        examTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        historyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        resultSelector.addActionListener(e -> {
            if (!loadingResults) {
                int i = resultSelector.getSelectedIndex();
                selectedResultId = i < 0 || i >= finishedRows.size() ? null : finishedRows.get(i).id();
                updateResults();
            }
        });
        refreshAll();
        javax.swing.Timer ticker = new javax.swing.Timer(450, e -> updateTimerTick(e));
        ticker.start();
    }

    private static DefaultTableModel readOnly(String[] columns) {
        return new DefaultTableModel(columns, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
    }
    private static JLabel textLabel(String str, int size) {
        JLabel label = new JLabel(str);
        label.setFont(new Font("SansSerif", Font.PLAIN, size));
        label.setForeground(INK);
        return label;
    }
    private static JLabel bigLabel(String str, int size) {
        JLabel label = new JLabel(str);
        label.setFont(new Font("SansSerif", Font.BOLD, size));
        label.setForeground(NAVY);
        return label;
    }
    private static JButton button(String text, boolean primary) {
        JButton b = new JButton(text);
        b.setFont(new Font("SansSerif", Font.BOLD, 13));
        b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(9, 13, 9, 13));
        b.setBackground(primary ? TEAL : Color.WHITE);
        b.setForeground(primary ? Color.WHITE : NAVY);
        b.setOpaque(true);
        return b;
    }
    private static JTable makeTable(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(35);
        table.setFont(new Font("SansSerif", Font.PLAIN, 13));
        table.getTableHeader().setFont(new Font("SansSerif", Font.BOLD, 13));
        table.setFillsViewportHeight(true);
        table.setShowVerticalLines(false);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setSelectionBackground(new Color(48, 101, 143));
        table.setSelectionForeground(Color.WHITE);
        table.getTableHeader().setBackground(new Color(225, 231, 239));
        return table;
    }
    private JPanel header() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setBackground(NAVY);
        panel.setBorder(new EmptyBorder(22, 26, 23, 26));
        JLabel title = new JLabel("TIMED MOCK EXAM PLANNER");
        title.setFont(new Font("SansSerif", Font.BOLD, 29));
        title.setForeground(Color.WHITE);
        JLabel sub = new JLabel("Plan a practice exam, work against the clock, and keep track of your results");
        sub.setFont(new Font("SansSerif", Font.PLAIN, 15));
        sub.setForeground(new Color(229, 238, 247));
        panel.add(title, BorderLayout.NORTH);
        panel.add(sub, BorderLayout.SOUTH);
        return panel;
    }
    private static JPanel contentPanel() {
        JPanel p = new JPanel(new BorderLayout(0, 12));
        p.setBackground(BG);
        p.setBorder(new EmptyBorder(17, 20, 18, 20));
        return p;
    }
    private static JPanel toolbar() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 3));
        p.setBackground(BG);
        return p;
    }

    private JPanel examsTab() {
        JPanel content = contentPanel();
        JPanel actions = toolbar();
        JButton add = button("Add exam", true);
        JButton edit = button("Edit", false);
        JButton delete = button("Remove", false);
        JButton start = button("Start selected exam", true);
        JButton demo = button("Add 2-minute demo exam", false);
        add.addActionListener(e -> showExamDialog(null));
        edit.addActionListener(e -> {
            MockExam exam = selectedExam();
            if (exam != null) showExamDialog(exam);
        });
        delete.addActionListener(e -> removeExam());
        start.addActionListener(e -> {
            MockExam exam = selectedExam();
            if (exam != null) startExam(exam);
        });
        demo.addActionListener(e -> addDemo());
        actions.add(add); actions.add(edit); actions.add(delete); actions.add(start); actions.add(demo);
        content.add(actions, BorderLayout.NORTH);
        content.add(new JScrollPane(examTable), BorderLayout.CENTER);
        JLabel help = textLabel("Select an exam and click Start. You can retry the same exam as often as you like.", 13);
        content.add(help, BorderLayout.SOUTH);
        return content;
    }

    private MockExam selectedExam() {
        int row = examTable.getSelectedRow();
        if (row < 0 || row >= examRows.size()) {
            JOptionPane.showMessageDialog(this, "Select an exam from the table first.");
            return null;
        }
        return examRows.get(examTable.convertRowIndexToModel(row));
    }

    private void showExamDialog(MockExam previous) {
        JTextField course = new JTextField(previous == null ? "" : previous.course());
        JTextField title = new JTextField(previous == null ? "" : previous.title());
        LocalDateTime defaultDate = previous == null ? LocalDateTime.now().plusDays(2).withHour(17).withMinute(0) : previous.scheduledFor();
        JTextField date = new JTextField(defaultDate.toLocalDate().toString());
        JTextField time = new JTextField(previous == null || !previous.hasScheduledTime()
                ? "" : defaultDate.toLocalTime().format(HOUR_MINUTE));
        time.setToolTipText("Optional; leave blank to plan an exam without choosing a start time.");
        JSpinner duration = new JSpinner(new SpinnerNumberModel(previous == null ? 60 : previous.durationMinutes(), 1, 720, 1));
        JSpinner questions = new JSpinner(new SpinnerNumberModel(previous == null ? 20 : previous.questionCount(), 1, 1000, 1));
        JSpinner target = new JSpinner(new SpinnerNumberModel(previous == null ? 75 : previous.targetPercent(), 0, 100, 1));
        JPanel form = new JPanel(new GridLayout(7, 2, 12, 10));
        form.add(new JLabel("Course")); form.add(course);
        form.add(new JLabel("Exam title")); form.add(title);
        form.add(new JLabel("Planned date (YYYY-MM-DD)")); form.add(date);
        form.add(new JLabel("Start time (HH:mm, optional)")); form.add(time);
        form.add(new JLabel("Duration (minutes)")); form.add(duration);
        form.add(new JLabel("Number of questions")); form.add(questions);
        form.add(new JLabel("Target score (%)")); form.add(target);
        for (;;) {
            int choice = JOptionPane.showConfirmDialog(this, form,
                    previous == null ? "Add mock exam" : "Edit mock exam", JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) return;
            try {
                String timeText = time.getText().trim();
                boolean hasTime = !timeText.isEmpty();
                if (hasTime && !timeText.matches("\\d{2}:\\d{2}")) {
                    throw new IllegalArgumentException("Enter a start time as HH:mm (for example 17:00), or leave it blank.");
                }
                LocalTime plannedTime = hasTime ? LocalTime.parse(timeText, HOUR_MINUTE) : LocalTime.MIDNIGHT;
                LocalDateTime scheduled = LocalDateTime.of(LocalDate.parse(date.getText().trim()), plannedTime);
                if (previous == null) {
                    service.addExam(course.getText(), title.getText(), scheduled,
                            (Integer) duration.getValue(), (Integer) questions.getValue(),
                            (Integer) target.getValue(), hasTime);
                } else {
                    service.updateExam(new MockExam(previous.id(), course.getText().trim(), title.getText().trim(),
                            scheduled, (Integer) duration.getValue(), (Integer) questions.getValue(),
                            (Integer) target.getValue(), hasTime));
                }
                refreshAll();
                return;
            } catch (Exception ex) { showError(ex); }
        }
    }
    private void addDemo() {
        try {
            service.addExam("DEMO 101", "Quick timer test", LocalDateTime.now().plusDays(1).withSecond(0).withNano(0),
                    2, 5, 70);
            refreshAll();
            JOptionPane.showMessageDialog(this, "Added a 2-minute test exam with 5 questions. Select it and click Start.");
        } catch (Exception ex) { showError(ex); }
    }
    private void removeExam() {
        MockExam exam = selectedExam();
        if (exam == null) return;
        long linkedAttempts = service.snapshot().attempts().stream().filter(a -> a.examId().equals(exam.id())).count();
        String message = "Remove " + exam + "?\n" + linkedAttempts +
                " attempt(s) and their results will also be removed.\n\nA backup will be created first.";
        if (JOptionPane.showConfirmDialog(this, message, "Remove exam?",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        try {
            service.deleteExam(exam.id());
            refreshAll();
        } catch (Exception ex) { showError(ex); }
    }

    private JPanel timerTab() {
        JPanel content = contentPanel();
        JPanel centered = new JPanel();
        centered.setOpaque(false);
        centered.setLayout(new BoxLayout(centered, BoxLayout.Y_AXIS));
        timerTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        timerClock.setAlignmentX(Component.CENTER_ALIGNMENT);
        timerStatus.setAlignmentX(Component.CENTER_ALIGNMENT);
        progressLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        timerClock.setForeground(TEAL);
        centered.add(Box.createVerticalStrut(30));
        centered.add(timerTitle);
        centered.add(Box.createVerticalStrut(15));
        centered.add(timerClock);
        centered.add(Box.createVerticalStrut(9));
        centered.add(timerStatus);
        centered.add(Box.createVerticalStrut(14));
        timeProgress.setMaximumSize(new Dimension(580, 16));
        timeProgress.setPreferredSize(new Dimension(580, 16));
        timeProgress.setForeground(TEAL);
        timeProgress.setAlignmentX(Component.CENTER_ALIGNMENT);
        centered.add(timeProgress);
        centered.add(Box.createVerticalStrut(24));
        centered.add(progressLabel);
        JPanel answeredRow = toolbar();
        answeredRow.setAlignmentX(Component.CENTER_ALIGNMENT);
        answeredRow.setMaximumSize(new Dimension(550, 54));
        answeredRow.add(textLabel("Answered so far:", 14));
        answeredSpinner.setPreferredSize(new Dimension(78, 31));
        answeredRow.add(answeredSpinner);
        answeredRow.add(progressButton);
        centered.add(answeredRow);
        JPanel actions = toolbar();
        actions.setAlignmentX(Component.CENTER_ALIGNMENT);
        actions.setMaximumSize(new Dimension(620, 65));
        actions.add(pauseButton); actions.add(resumeButton); actions.add(finishButton);
        centered.add(actions);
        JPanel centerHolder = new JPanel(new GridBagLayout());
        centerHolder.setOpaque(false);
        centerHolder.add(centered);
        content.add(centerHolder, BorderLayout.CENTER);
        progressButton.addActionListener(e -> updateAnswered());
        pauseButton.addActionListener(e -> activeAction("pause"));
        resumeButton.addActionListener(e -> activeAction("resume"));
        finishButton.addActionListener(e -> activeAction("finish"));
        JLabel help = textLabel("A running exam continues counting down if you close the app. Pause first if you need to stop the clock.", 13);
        content.add(help, BorderLayout.SOUTH);
        return content;
    }

    private void startExam(MockExam exam) {
        try {
            ExamAttempt attempt = service.start(exam.id(), Instant.now());
            displayedAttemptId = attempt.id();
            refreshAll();
            tabs.setSelectedIndex(1);
        } catch (Exception ex) { showError(ex); }
    }
    private void updateAnswered() {
        Optional<ExamAttempt> maybe = service.activeAttempt();
        if (maybe.isEmpty()) return;
        try {
            service.updateAnswered(maybe.get().id(), (Integer) answeredSpinner.getValue(), Instant.now());
            refreshAll();
        } catch (Exception ex) { showError(ex); refreshAll(); }
    }
    private void activeAction(String action) {
        Optional<ExamAttempt> maybe = service.activeAttempt();
        if (maybe.isEmpty()) return;
        ExamAttempt active = maybe.get();
        try {
            switch (action) {
                case "pause" -> service.pause(active.id(), Instant.now());
                case "resume" -> service.resume(active.id(), Instant.now());
                case "finish" -> {
                    int confirm = JOptionPane.showConfirmDialog(this,
                            "Finish the exam now? You can record your score afterward.",
                            "Finish mock exam", JOptionPane.YES_NO_OPTION);
                    if (confirm != JOptionPane.YES_OPTION) return;
                    service.finish(active.id(), Instant.now());
                    selectedResultId = active.id();
                    refreshAll();
                    tabs.setSelectedIndex(2);
                    return;
                }
            }
            refreshAll();
        } catch (Exception ex) { showError(ex); refreshAll(); }
    }
    private void updateTimerTick(ActionEvent e) {
        try {
            if (service.synchronize(Instant.now())) refreshAll();
            updateTimerView();
        } catch (Exception ex) {
            ((javax.swing.Timer)e.getSource()).stop();
            JOptionPane.showMessageDialog(this, "Timer update failed: " + ex.getMessage(),
                    "Timed Mock Exam Planner", JOptionPane.ERROR_MESSAGE);
        }
    }
    private void updateTimerView() {
        Optional<ExamAttempt> active = service.activeAttempt();
        ExamAttempt attempt = active.orElseGet(() -> {
            if (displayedAttemptId != null) {
                try { return service.getAttempt(displayedAttemptId); }
                catch (IllegalArgumentException ignored) { }
            }
            List<ExamAttempt> all = service.snapshot().attempts();
            return all.isEmpty() ? null : all.get(all.size() - 1);
        });
        boolean running = active.isPresent();
        pauseButton.setEnabled(running && attempt.status() == AttemptStatus.RUNNING);
        resumeButton.setEnabled(running && attempt.status() == AttemptStatus.PAUSED);
        finishButton.setEnabled(running);
        progressButton.setEnabled(running);
        answeredSpinner.setEnabled(running);
        if (attempt == null) {
            timerTitle.setText("No mock exam running");
            timerClock.setText("00:00:00");
            timerStatus.setText("Create an exam, then select Start exam.");
            progressLabel.setText("Questions answered: 0 / 0");
            timeProgress.setValue(0);
            spinnerAttemptId = null;
            return;
        }
        MockExam exam = service.getExam(attempt.examId());
        long left = ExamTimer.remainingSeconds(exam, attempt, Instant.now());
        int used = (int)(1000L * (exam.durationMinutes()*60L - left) / (exam.durationMinutes()*60L));
        timerTitle.setText(exam.course() + " — " + exam.title());
        timerClock.setText(ExamTimer.format(left));
        timerClock.setForeground(left <= 300 && running ? new Color(187, 64, 51) : TEAL);
        timerStatus.setText(switch (attempt.status()) {
            case RUNNING -> left <= 300 ? "Running · Five minutes or less remaining" : "Running · timer continues while app is closed";
            case PAUSED -> "Paused · countdown stopped";
            case FINISHED -> "Finished · open Results to enter your score";
            case TIME_UP -> "Time is up · open Results to enter your score";
        });
        progressLabel.setText("Questions answered: " + attempt.answered() + " / " + exam.questionCount());
        timeProgress.setValue(used);
        SpinnerNumberModel model = (SpinnerNumberModel)answeredSpinner.getModel();
        if (((Number)model.getMaximum()).intValue() != exam.questionCount()) {
            model.setMaximum(exam.questionCount());
        }
        // Sync when opening a different attempt, not on each clock tick.
        // Otherwise a timer refresh can wipe out the progress someone is entering.
        if (!attempt.id().equals(spinnerAttemptId)) {
            answeredSpinner.setValue(attempt.answered());
            spinnerAttemptId = attempt.id();
        }
    }

    private JPanel resultsTab() {
        JPanel content = contentPanel();
        JPanel controls = toolbar();
        controls.add(textLabel("Attempt:", 14));
        resultSelector.setPreferredSize(new Dimension(480, 36));
        controls.add(resultSelector);
        scoreButton.addActionListener(e -> showScoreDialog(selectedResultId));
        controls.add(scoreButton);
        content.add(controls, BorderLayout.NORTH);
        JPanel cards = new JPanel(new GridLayout(3, 1, 12, 14));
        cards.setBackground(Color.WHITE);
        cards.setBorder(new EmptyBorder(50, 48, 50, 48));
        cards.add(resultHeadline);
        cards.add(resultDetails);
        cards.add(resultTarget);
        content.add(cards, BorderLayout.CENTER);
        JLabel help = textLabel("The score is based on correct answers divided by the exam's total questions.", 13);
        content.add(help, BorderLayout.SOUTH);
        return content;
    }

    private void showScoreDialog(String id) {
        if (id == null) {
            JOptionPane.showMessageDialog(this, "Finish an attempt first, then choose it in Results.");
            return;
        }
        ExamAttempt attempt = service.getAttempt(id);
        MockExam exam = service.getExam(attempt.examId());
        JSpinner answered = new JSpinner(new SpinnerNumberModel(attempt.answered(), 0, exam.questionCount(), 1));
        JSpinner correct = new JSpinner(new SpinnerNumberModel(attempt.correct() == null ? 0 : attempt.correct(), 0, exam.questionCount(), 1));
        JPanel form = new JPanel(new GridLayout(3, 2, 10, 10));
        form.add(new JLabel("Total questions")); form.add(new JLabel(String.valueOf(exam.questionCount())));
        form.add(new JLabel("Questions answered")); form.add(answered);
        form.add(new JLabel("Correct answers")); form.add(correct);
        for (;;) {
            int choice = JOptionPane.showConfirmDialog(this, form, "Record exam score",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (choice != JOptionPane.OK_OPTION) return;
            try {
                service.recordScore(attempt.id(), (Integer)answered.getValue(), (Integer)correct.getValue());
                selectedResultId = id;
                refreshAll();
                tabs.setSelectedIndex(2);
                return;
            } catch (Exception ex) { showError(ex); }
        }
    }
    private void updateResults() {
        if (selectedResultId == null) {
            resultHeadline.setText("No finished attempts yet");
            resultDetails.setText("Finish a mock exam to review your performance.");
            resultTarget.setText("");
            scoreButton.setEnabled(false);
            return;
        }
        ExamAttempt a;
        try { a = service.getAttempt(selectedResultId); }
        catch (Exception ex) { selectedResultId = null; updateResults(); return; }
        MockExam exam = service.getExam(a.examId());
        scoreButton.setEnabled(true);
        resultHeadline.setText(exam.course() + " — " + (a.hasScore() ?
                ExamTimer.scorePercent(a.correct(), exam.questionCount()) + "%" : "Score not entered"));
        resultDetails.setText(a.answered() + " of " + exam.questionCount() + " answered · " +
                (a.correct() == null ? "Correct answers pending" : a.correct() + " correct") +
                " · Time used: " + ExamTimer.format(a.savedElapsedSeconds()) +
                " · " + (a.status() == AttemptStatus.TIME_UP ? "Time expired" : "Finished"));
        resultTarget.setText("Target: " + exam.targetPercent() + "% · " +
                (a.correct() == null ? "Record your score to compare with the target" :
                        (ExamTimer.scorePercent(a.correct(), exam.questionCount()) >= exam.targetPercent() ?
                        "Target reached" : "Below target — try again")));
    }

    private JPanel historyTab() {
        JPanel content = contentPanel();
        JPanel actions = toolbar();
        JButton retry = button("Retry selected exam", true);
        JButton score = button("Record score for selected attempt", false);
        JButton deleteSelected = button("Delete selected attempt", false);
        JButton clearUnscored = button("Clear unscored", false);
        JButton clearHistory = button("Clear history...", false);
        actions.add(retry); actions.add(score);
        actions.add(deleteSelected); actions.add(clearUnscored); actions.add(clearHistory);
        retry.addActionListener(e -> {
            ExamAttempt a = selectedHistory();
            if (a != null) startExam(service.getExam(a.examId()));
        });
        score.addActionListener(e -> {
            ExamAttempt a = selectedHistory();
            if (a != null) showScoreDialog(a.id());
        });
        deleteSelected.addActionListener(e -> deleteSelectedHistory());
        clearUnscored.addActionListener(e -> clearUnscoredHistory());
        clearHistory.addActionListener(e -> clearAllFinishedHistory());
        content.add(actions, BorderLayout.NORTH);
        content.add(new JScrollPane(historyTable), BorderLayout.CENTER);
        JLabel help = textLabel("History is saved until you remove it. Cleanup makes a backup first and keeps your mock exams.", 13);
        content.add(help, BorderLayout.SOUTH);
        return content;
    }
    private ExamAttempt selectedHistory() {
        int row = historyTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select an attempt in the History table first.");
            return null;
        }
        return historyRows.get(historyTable.convertRowIndexToModel(row));
    }

    private void deleteSelectedHistory() {
        ExamAttempt selected = selectedHistory();
        if (selected == null) return;
        if (selected.status().isActive()) {
            JOptionPane.showMessageDialog(this, "An active or paused timer can't be deleted. Finish the exam first.");
            return;
        }
        MockExam exam = service.getExam(selected.examId());
        String detail = exam.course() + " — " + exam.title() + "\nStarted: " +
                DATE_TIME.withZone(ZoneId.systemDefault()).format(selected.startedAt());
        if (!confirmHistoryRemoval("Delete selected attempt?", detail +
                "\n\nThis removes one attempt and its score. Your mock exam stays saved.")) return;
        try {
            int removed = service.deleteFinishedAttempt(selected.id());
            displayedAttemptId = Objects.equals(displayedAttemptId, selected.id()) ? null : displayedAttemptId;
            selectedResultId = Objects.equals(selectedResultId, selected.id()) ? null : selectedResultId;
            refreshAll();
            JOptionPane.showMessageDialog(this, removed + " attempt deleted. A backup was created first.");
        } catch (Exception ex) { showError(ex); }
    }

    private void clearUnscoredHistory() {
        long count = service.snapshot().attempts().stream()
                .filter(a -> !a.status().isActive() && !a.hasScore()).count();
        if (count == 0) {
            JOptionPane.showMessageDialog(this, "There are no finished attempts without scores.");
            return;
        }
        if (!confirmHistoryRemoval("Clear unscored attempts?", "Remove " + count +
                " finished or timed-out attempt(s) without a score?\nMock exams and scored attempts will stay.")) return;
        try {
            int removed = service.clearUnscoredHistory();
            refreshAll();
            JOptionPane.showMessageDialog(this, removed + " unscored attempt(s) deleted. A backup was created first.");
        } catch (Exception ex) { showError(ex); }
    }

    private void clearAllFinishedHistory() {
        long count = service.snapshot().attempts().stream().filter(a -> !a.status().isActive()).count();
        if (count == 0) {
            JOptionPane.showMessageDialog(this, "There are no finished attempts to clear.");
            return;
        }
        if (!confirmHistoryRemoval("Clear exam history?", "Remove " + count +
                " finished and timed-out attempt(s), including recorded scores?\n" +
                "Your saved mock exams and any active timer will stay.")) return;
        String typed = JOptionPane.showInputDialog(this,
                "To confirm clearing the history, type DELETE HISTORY:",
                "Confirm history cleanup", JOptionPane.WARNING_MESSAGE);
        if (!"DELETE HISTORY".equals(typed)) return;
        try {
            int removed = service.clearFinishedHistory();
            selectedResultId = null;
            if (service.activeAttempt().isEmpty()) displayedAttemptId = null;
            refreshAll();
            JOptionPane.showMessageDialog(this, removed + " attempt(s) deleted. A backup was created first.");
        } catch (Exception ex) { showError(ex); }
    }

    private boolean confirmHistoryRemoval(String title, String details) {
        String prompt = details + "\n\nA timestamped backup is saved before deleting anything. Continue?";
        return JOptionPane.showConfirmDialog(this, prompt, title,
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    private void refreshAll() {
        PlannerData state = service.snapshot();
        examRows = new ArrayList<>(state.exams());
        examRows.sort(Comparator.comparing(MockExam::scheduledFor));
        examModel.setRowCount(0);
        for (MockExam e : examRows) examModel.addRow(new Object[]{
                e.course(), e.title(), e.scheduledFor().toLocalDate().toString(),
                e.hasScheduledTime() ? e.scheduledFor().toLocalTime().format(HOUR_MINUTE) : "Any time",
                e.durationMinutes() + " min", e.questionCount(), e.targetPercent() + "%"});
        historyRows = new ArrayList<>(state.attempts());
        historyRows.sort(Comparator.comparing(ExamAttempt::startedAt).reversed());
        historyModel.setRowCount(0);
        for (ExamAttempt a : historyRows) {
            MockExam e = service.getExam(a.examId());
            historyModel.addRow(new Object[]{
                    DATE_TIME.withZone(ZoneId.systemDefault()).format(a.startedAt()),
                    e.course() + " — " + e.title(), a.status().name().replace('_', ' '),
                    a.answered() + " / " + e.questionCount(),
                    a.correct() == null ? "—" : a.correct(),
                    a.hasScore() ? ExamTimer.scorePercent(a.correct(), e.questionCount()) + "%" : "—",
                    ExamTimer.format(ExamTimer.elapsedSeconds(e, a, Instant.now()))
            });
        }
        finishedRows = new ArrayList<>();
        for (ExamAttempt a : historyRows) if (!a.status().isActive()) finishedRows.add(a);
        if (selectedResultId == null && !finishedRows.isEmpty()) selectedResultId = finishedRows.get(0).id();
        if (selectedResultId != null && finishedRows.stream().noneMatch(a -> a.id().equals(selectedResultId))) {
            selectedResultId = finishedRows.isEmpty() ? null : finishedRows.get(0).id();
        }
        loadingResults = true;
        resultSelector.removeAllItems();
        int idx = -1;
        for (int i=0; i<finishedRows.size(); i++) {
            ExamAttempt a = finishedRows.get(i);
            MockExam e = service.getExam(a.examId());
            resultSelector.addItem(e.course() + " — " + e.title() + " (" +
                    DATE_TIME.withZone(ZoneId.systemDefault()).format(a.startedAt()) + ")");
            if (a.id().equals(selectedResultId)) idx = i;
        }
        resultSelector.setSelectedIndex(idx);
        loadingResults = false;
        updateResults();
        updateTimerView();
        long completed = historyRows.stream().filter(a -> !a.status().isActive()).count();
        footer.setText("Exams: " + examRows.size() + "     Attempts: " + historyRows.size() +
                "     Finished: " + completed + "     Saved locally to " + storage.path());
    }
    private void showError(Exception exception) {
        JOptionPane.showMessageDialog(this, exception.getMessage(),
                "Timed Mock Exam Planner", JOptionPane.ERROR_MESSAGE);
    }
}
