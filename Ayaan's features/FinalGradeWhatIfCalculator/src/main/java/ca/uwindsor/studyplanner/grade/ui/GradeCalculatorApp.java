package ca.uwindsor.studyplanner.grade.ui;

import ca.uwindsor.studyplanner.grade.model.*;
import ca.uwindsor.studyplanner.grade.service.*;
import ca.uwindsor.studyplanner.grade.storage.LocalStorage;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import java.awt.*;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

public final class GradeCalculatorApp extends JFrame {
    private static final Color NAVY = new Color(33,53,81), TEAL = new Color(20,142,124);
    private static final Color BACKGROUND = new Color(241,245,250), SUBTLE = new Color(90,110,128);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private final LocalStorage storage;
    private GradePlannerService service;
    private final Map<String,Map<String,Double>> drafts = new HashMap<>();
    private String selectedCourseId;
    private boolean updating;
    private final JTabbedPane tabs = new JTabbedPane();
    private final JLabel footer = new JLabel(" ");
    private final JTable coursesTable = table();
    private final JTable assessmentTable = table();
    private final JTable predictionTable = table();
    private final JTable scenarioTable = table();
    private final JComboBox<Course> assessmentCourse = new JComboBox<>();
    private final JComboBox<Course> predictionCourse = new JComboBox<>();
    private final JComboBox<Course> scenarioCourse = new JComboBox<>();
    private final JComboBox<AssessmentChoice> solveChoice = new JComboBox<>();
    private final JSpinner target = new JSpinner(new SpinnerNumberModel(75.0,0.0,100.0,1.0));
    private final JLabel weightLabel = new JLabel(" ");
    private final JLabel currentLabel = new JLabel(" ");
    private final JLabel projectionLabel = new JLabel(" ");
    private final JLabel requiredLabel = new JLabel(" ");
    private final JLabel predictionHint = new JLabel(" ");
    private final JLabel scenarioHint = new JLabel(" ");
    private final CourseTableModel coursesModel = new CourseTableModel();
    private final AssessmentTableModel assessmentModel = new AssessmentTableModel();
    private final PredictionTableModel predictionModel = new PredictionTableModel();
    private final ScenarioTableModel scenarioModel = new ScenarioTableModel();

    private record AssessmentChoice(String id, String label) {
        @Override public String toString() { return label; }
    }

    public GradeCalculatorApp(LocalStorage storage, PlannerData initial) {
        super("Final Grade What-If Calculator • COMP 4220");
        this.storage = storage;
        this.service = new GradePlannerService(initial);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1000,690));
        setSize(1350,850);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(header(),BorderLayout.NORTH);
        tabs.setFont(new Font("SansSerif",Font.PLAIN,14));
        tabs.addTab("My Courses", coursesTab());
        tabs.addTab("Grade Breakdown", breakdownTab());
        tabs.addTab("What-If Calculator", calculatorTab());
        tabs.addTab("Saved Scenarios", scenariosTab());
        add(tabs,BorderLayout.CENTER);
        footer.setFont(new Font("SansSerif",Font.PLAIN,12));
        footer.setForeground(NAVY);
        footer.setBorder(BorderFactory.createEmptyBorder(10,18,10,18));
        footer.setOpaque(true);footer.setBackground(BACKGROUND);
        add(footer,BorderLayout.SOUTH);
        coursesTable.setModel(coursesModel);
        assessmentTable.setModel(assessmentModel);
        predictionTable.setModel(predictionModel);
        scenarioTable.setModel(scenarioModel);
        coursesTable.getSelectionModel().addListSelectionListener(e -> {
            if(!e.getValueIsAdjusting() && !updating) {
                Course c = selectedCourseInList();
                if(c!=null) {selectedCourseId=c.id();selectInCombos();refreshDetails();}
            }
        });
        assessmentCourse.addActionListener(e->onCourseChanged(assessmentCourse));
        predictionCourse.addActionListener(e->onCourseChanged(predictionCourse));
        scenarioCourse.addActionListener(e->onCourseChanged(scenarioCourse));
        solveChoice.addActionListener(e -> {if(!updating)refreshProjection();});
        target.addChangeListener(e -> {if(!updating) refreshProjection();});
        refreshAll();
    }
    private JPanel header() {
        JPanel panel = new JPanel(new BorderLayout(0,6));
        panel.setBackground(NAVY);
        panel.setBorder(BorderFactory.createEmptyBorder(24,30,24,20));
        JLabel name = new JLabel("FINAL GRADE WHAT-IF CALCULATOR");
        name.setFont(new Font("SansSerif",Font.BOLD,29));name.setForeground(Color.WHITE);
        JLabel sub = new JLabel("Track your course grades and see what you need on upcoming assessments");
        sub.setFont(new Font("SansSerif",Font.PLAIN,15));sub.setForeground(Color.WHITE);
        panel.add(name,BorderLayout.NORTH); panel.add(sub,BorderLayout.CENTER);
        return panel;
    }
    private JPanel panelBase() {
        JPanel p = new JPanel(new BorderLayout(0,13));
        p.setBackground(BACKGROUND);p.setBorder(BorderFactory.createEmptyBorder(18,18,18,18));return p;
    }
    private JTable table() {
        JTable t = new JTable(); t.setRowHeight(34);t.setFont(new Font("SansSerif",Font.PLAIN,13));
        t.getTableHeader().setFont(new Font("SansSerif",Font.BOLD,13));
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);t.setGridColor(new Color(224,231,237));
        t.setSelectionBackground(new Color(49,112,152));t.setSelectionForeground(Color.WHITE);
        t.setFillsViewportHeight(true);t.setAutoCreateRowSorter(false);
        return t;
    }
    private JButton button(String label,boolean primary,Runnable action) {
        JButton b = new JButton(label);
        b.setFont(new Font("SansSerif",Font.BOLD,13));b.setFocusPainted(false);
        if(primary) {b.setBackground(TEAL);b.setForeground(Color.WHITE);b.setOpaque(true);b.setBorderPainted(false);}
        b.setMargin(new Insets(11,15,11,15));b.addActionListener(e->action.run());return b;
    }
    private JPanel toolbar(Component... components) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT,10,6));
        p.setOpaque(false);
        for(Component c:components)p.add(c);
        return p;
    }
    private JPanel coursesTab() {
        JPanel p=panelBase();
        p.add(toolbar(button("Add course",true,this::addCourse),button("Edit name",false,this::editCourse),
            button("Remove course",false,this::removeCourse)),BorderLayout.NORTH);
        p.add(new JScrollPane(coursesTable),BorderLayout.CENTER);
        JLabel note=new JLabel("Choose a course here or from the other tabs. Removing one also removes its assessments and saved scenarios.");
        note.setForeground(SUBTLE);p.add(note,BorderLayout.SOUTH);return p;
    }
    private JPanel breakdownTab() {
        JPanel p=panelBase();
        JPanel north=new JPanel(new BorderLayout());north.setOpaque(false);
        north.add(toolbar(new JLabel("Course:"),assessmentCourse),BorderLayout.NORTH);
        north.add(toolbar(button("Add assessment",true,()->editAssessment(null)),
            button("Edit assessment",false,()->editAssessment(selectedAssessment())),
            button("Remove assessment",false,this::removeAssessment)),BorderLayout.CENTER);
        p.add(north,BorderLayout.NORTH);
        p.add(new JScrollPane(assessmentTable),BorderLayout.CENTER);
        weightLabel.setFont(new Font("SansSerif",Font.BOLD,14));weightLabel.setForeground(NAVY);
        JLabel note=new JLabel("Leave Actual grade blank until the work is graded. A real zero must be entered as 0.");
        note.setForeground(SUBTLE);
        JPanel south = new JPanel(new GridLayout(2,1,4,4));south.setOpaque(false);south.add(weightLabel);south.add(note);
        p.add(south,BorderLayout.SOUTH);return p;
    }
    private JPanel calculatorTab() {
        JPanel p=panelBase();
        JPanel top=new JPanel(new BorderLayout());top.setOpaque(false);
        top.add(toolbar(new JLabel("Course:"),predictionCourse,
            button("Clear what-if entries",false,this::clearDraft),
            button("Save scenario",true,this::saveScenario)),BorderLayout.NORTH);
        predictionHint.setForeground(SUBTLE);
        predictionHint.setText("Enter grades only in the What-if column for assessments you haven't received a mark for.");
        top.add(predictionHint,BorderLayout.SOUTH);
        p.add(top,BorderLayout.NORTH);
        p.add(new JScrollPane(predictionTable),BorderLayout.CENTER);
        JPanel bottom = new JPanel(new GridLayout(0,1,5,5));bottom.setOpaque(false);
        currentLabel.setFont(new Font("SansSerif",Font.BOLD,15));currentLabel.setForeground(NAVY);
        projectionLabel.setFont(new Font("SansSerif",Font.BOLD,17));projectionLabel.setForeground(TEAL);
        requiredLabel.setFont(new Font("SansSerif",Font.PLAIN,14));requiredLabel.setForeground(NAVY);
        bottom.add(currentLabel);bottom.add(projectionLabel);
        bottom.add(toolbar(new JLabel("Target final grade (%):"),target,
            new JLabel("Solve for:"),solveChoice));
        bottom.add(requiredLabel);
        JLabel explain = new JLabel("To calculate a required score, enter predictions for every other ungraded assessment first.");
        explain.setForeground(SUBTLE);bottom.add(explain);
        p.add(bottom,BorderLayout.SOUTH);return p;
    }
    private JPanel scenariosTab() {
        JPanel p=panelBase();
        JPanel top = new JPanel(new BorderLayout());top.setOpaque(false);
        top.add(toolbar(new JLabel("Course:"),scenarioCourse,
            button("Load into What-If",true,this::loadScenario),
            button("Delete scenario",false,this::removeScenario)),BorderLayout.NORTH);
        scenarioHint.setForeground(SUBTLE);
        scenarioHint.setText("Saved scenarios store predictions, not actual grades. Loading one won't change recorded marks.");
        top.add(scenarioHint,BorderLayout.SOUTH);
        p.add(top,BorderLayout.NORTH);
        p.add(new JScrollPane(scenarioTable),BorderLayout.CENTER);
        JLabel note = new JLabel("To create a scenario, fill in predictions in the What-If Calculator tab and choose Save scenario.");
        note.setForeground(SUBTLE);p.add(note,BorderLayout.SOUTH);return p;
    }
    private void onCourseChanged(JComboBox<Course> box) {
        if(updating) return;
        Course course=(Course)box.getSelectedItem();
        selectedCourseId=course==null?null:course.id();
        refreshAll();
    }
    private Course chosen() {
        for(Course c:service.data().courses())if(c.id().equals(selectedCourseId))return c;
        return null;
    }
    private Course selectedCourseInList() {
        int row=coursesTable.getSelectedRow();
        return row>=0 && row<service.data().courses().size()? service.data().courses().get(row):null;
    }
    private Assessment selectedAssessment() {
        int row=assessmentTable.getSelectedRow();
        List<Assessment> assessments=chosenAssessments();return row>=0 && row<assessments.size()?assessments.get(row):null;
    }
    private GradeScenario selectedScenario() {
        int row=scenarioTable.getSelectedRow();
        List<GradeScenario> scenarios=chosenScenarios();return row>=0 && row<scenarios.size()?scenarios.get(row):null;
    }
    private List<Assessment> chosenAssessments(){return selectedCourseId==null?List.of():service.assessmentsFor(selectedCourseId);}
    private List<GradeScenario> chosenScenarios(){return selectedCourseId==null?List.of():service.scenariosFor(selectedCourseId);}
    private Map<String,Double> currentDraft() {
        return selectedCourseId==null?new LinkedHashMap<>():drafts.computeIfAbsent(selectedCourseId,k->new LinkedHashMap<>());
    }
    private void selectInCombos() {
        for(JComboBox<Course> cb:List.of(assessmentCourse,predictionCourse,scenarioCourse)) {
            for(int i=0;i<cb.getItemCount();i++)if(cb.getItemAt(i).id().equals(selectedCourseId)) {cb.setSelectedIndex(i);break;}
        }
    }
    private void refreshAll() {
        updating = true;
        if(chosen()==null)selectedCourseId=service.data().courses().isEmpty()?null:service.data().courses().get(0).id();
        for(JComboBox<Course> cb:List.of(assessmentCourse,predictionCourse,scenarioCourse)) {
            cb.removeAllItems();for(Course c:service.data().courses())cb.addItem(c);
        }
        selectInCombos();
        coursesModel.fireTableDataChanged();
        if(selectedCourseId!=null) {
            for(int i=0;i<service.data().courses().size();i++)
                if(service.data().courses().get(i).id().equals(selectedCourseId))coursesTable.setRowSelectionInterval(i,i);
        }
        updating = false;
        refreshDetails();
    }
    private void refreshDetails() {
        updating = true;
        assessmentModel.fireTableDataChanged();predictionModel.fireTableDataChanged();scenarioModel.fireTableDataChanged();
        String previous = solveChoice.getSelectedItem() instanceof AssessmentChoice c ? c.id() : null;
        solveChoice.removeAllItems();
        for(Assessment a:chosenAssessments())if(!a.graded())solveChoice.addItem(new AssessmentChoice(a.id(),a.name()));
        if(previous!=null) for(int i=0;i<solveChoice.getItemCount();i++)
            if(solveChoice.getItemAt(i).id().equals(previous)){solveChoice.setSelectedIndex(i);break;}
        var current=GradeCalculator.current(chosenAssessments());
        weightLabel.setText(String.format(Locale.US,"Weights: %.1f%% / 100%%  |  Graded: %.1f%%  |  Earned so far: %.2f course points%s",
            current.totalWeight(),current.gradedWeight(),current.weightedPoints(),
            current.completeWeights()?"":"   — Complete the weights before calculating a final grade"));
        footer.setText("Courses: "+service.data().courses().size()+"    Assessments: "+service.data().assessments().size()+
            "    Saved scenarios: "+service.data().scenarios().size()+"    |    Data file: "+storage.file());
        updating=false;
        refreshProjection();
    }
    private void refreshProjection() {
        List<Assessment> a=chosenAssessments();
        var p=GradeCalculator.project(a,currentDraft());
        String current = p.current().averageOnGradedWork()==null ? "No graded work yet" :
            String.format(Locale.US,"%.2f%% average on graded work",p.current().averageOnGradedWork());
        currentLabel.setText("Current: "+current+String.format(Locale.US,"   |   Earned: %.2f course points",p.current().weightedPoints()));
        if(!p.current().completeWeights()) {
            projectionLabel.setText(String.format(Locale.US,"Grading weights total %.1f%%; complete the scheme to get a final-grade prediction.",p.current().totalWeight()));
        } else if(p.finalGrade()!=null) {
            projectionLabel.setText(String.format(Locale.US,"Predicted final grade: %.2f%%",p.finalGrade()));
        } else {
            projectionLabel.setText(String.format(Locale.US,"Possible final-grade range: %.2f%%–%.2f%%  (%.1f%% weight still unknown)",
                p.minimumPossible(),p.maximumPossible(),p.unknownWeight()));
        }
        AssessmentChoice choice=(AssessmentChoice)solveChoice.getSelectedItem();
        if(choice==null){requiredLabel.setText("Required grade: select an ungraded assessment to solve for.");return;}
        var req=GradeCalculator.required(a,currentDraft(),choice.id(),((Number)target.getValue()).doubleValue());
        switch(req.status()) {
            case INCOMPLETE_WEIGHTS -> requiredLabel.setText("Required grade: finish entering all assessment weights (total must equal 100%).");
            case OTHER_GRADES_MISSING -> requiredLabel.setText("Required grade: enter what-if marks for the other ungraded assessments first.");
            case NOT_AVAILABLE -> requiredLabel.setText("Required grade: choose an ungraded assessment.");
            case ZERO_WEIGHT -> requiredLabel.setText("Required grade: this assessment has zero weight.");
            case ALREADY_MET -> requiredLabel.setText("Target already secured with the other entered marks (0% needed on this assessment).");
            case IMPOSSIBLE -> requiredLabel.setText(String.format(Locale.US,"Target is not possible: %.2f%% would be required on %s.",req.requiredPercent(),choice.label()));
            case POSSIBLE -> requiredLabel.setText(String.format(Locale.US,"To finish with %.1f%%, you need %.2f%% on %s (assuming the other predictions).",
                ((Number)target.getValue()).doubleValue(),req.requiredPercent(),choice.label()));
        }
    }
    private void applyChange(boolean destructive,Consumer<GradePlannerService> mutation) {
        PlannerData copy=new PlannerData();
        copy.courses().addAll(service.data().courses());copy.assessments().addAll(service.data().assessments());copy.scenarios().addAll(service.data().scenarios());
        try {
            GradePlannerService next=new GradePlannerService(copy);
            mutation.accept(next);
            if(destructive)storage.backup();
            storage.save(copy);
            service=next;
            refreshAll();
        } catch(Exception e) {error(e.getMessage());}
    }
    private void addCourse() {
        String name=JOptionPane.showInputDialog(this,"Course name (example: ELEC 2141):","Add course",JOptionPane.PLAIN_MESSAGE);
        if(name==null)return;
        applyChange(false,s->{Course c=s.addCourse(name);selectedCourseId=c.id();});
    }
    private void editCourse() {
        Course course=chosen();if(course==null){error("Select a course first.");return;}
        String name=JOptionPane.showInputDialog(this,"Course name:",course.name());
        if(name!=null)applyChange(false,s->s.renameCourse(course.id(),name));
    }
    private boolean confirm(String text) {return JOptionPane.showConfirmDialog(this,text,"Please confirm",JOptionPane.YES_NO_OPTION,JOptionPane.WARNING_MESSAGE)==JOptionPane.YES_OPTION;}
    private void removeCourse() {
        Course course=chosen();if(course==null){error("Select a course first.");return;}
        if(confirm("Remove "+course.name()+" and ALL its assessments and saved scenarios?\nA backup will be created first.")) {
            applyChange(true,s->s.deleteCourse(course.id()));drafts.remove(course.id());
        }
    }
    private void editAssessment(Assessment existing) {
        Course course=chosen();if(course==null){error("Add or choose a course first.");return;}
        JTextField name=new JTextField(existing==null?"":existing.name(),22);
        JComboBox<String> category=new JComboBox<>(new String[]{"Assignments","Quizzes","Labs","Midterm","Final Exam","Other"});
        category.setEditable(true);
        if(existing!=null)category.setSelectedItem(existing.category());
        JSpinner weight=new JSpinner(new SpinnerNumberModel(existing==null?10.0:existing.weight(),0.0,100.0,1.0));
        JTextField actual=new JTextField(existing==null||existing.actualGrade()==null?"":simple(existing.actualGrade()),12);
        JPanel form=form(new String[]{"Assessment name","Category","Weight (%)","Actual grade (%) — blank if ungraded"},
            new JComponent[]{name,category,weight,actual});
        int answer=JOptionPane.showConfirmDialog(this,form,existing==null?"Add assessment":"Edit assessment",JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE);
        if(answer!=JOptionPane.OK_OPTION)return;
        try {
            Double grade=actual.getText().trim().isEmpty()?null:Double.parseDouble(actual.getText().trim());
            String cat=String.valueOf(category.getSelectedItem());
            if(existing==null)applyChange(false,s->s.addAssessment(course.id(),name.getText(),cat,((Number)weight.getValue()).doubleValue(),grade));
            else applyChange(false,s->s.updateAssessment(existing.id(),name.getText(),cat,((Number)weight.getValue()).doubleValue(),grade));
        } catch(NumberFormatException e){error("Actual grade must be a number from 0 to 100, or left blank.");}
    }
    private void removeAssessment() {
        Assessment a=selectedAssessment();if(a==null){error("Select an assessment in the Grade Breakdown table first.");return;}
        if(confirm("Remove "+a.name()+"? Its entries in saved scenarios will also be removed.\nA backup will be created."))
            applyChange(true,s->s.deleteAssessment(a.id()));
    }
    private void clearDraft() {
        if(selectedCourseId==null)return;
        if(confirm("Clear the hypothetical scores for this course?\nActual grades and saved scenarios will not change.")) {
            currentDraft().clear();predictionModel.fireTableDataChanged();refreshProjection();
        }
    }
    private void saveScenario() {
        if(!stopPredictionEditing())return;
        Course course=chosen();if(course==null){error("Choose a course first.");return;}
        if(currentDraft().isEmpty()){error("Enter at least one what-if grade before saving a scenario.");return;}
        String name=JOptionPane.showInputDialog(this,"Give this scenario a name (example: Expected result):","Save scenario",JOptionPane.PLAIN_MESSAGE);
        if(name==null)return;
        Map<String,Double> snapshot=new LinkedHashMap<>(currentDraft());double targetGrade=((Number)target.getValue()).doubleValue();
        applyChange(false,s->s.saveScenario(course.id(),name,targetGrade,snapshot));
        tabs.setSelectedIndex(3);
    }
    private boolean stopPredictionEditing() {
        if(predictionTable.isEditing())return predictionTable.getCellEditor().stopCellEditing();
        return true;
    }
    private void loadScenario() {
        GradeScenario s=selectedScenario();if(s==null){error("Select a saved scenario first.");return;}
        selectedCourseId=s.courseId();
        drafts.put(selectedCourseId,new LinkedHashMap<>(s.predictions()));
        updating=true;target.setValue(s.targetGrade());updating=false;
        refreshAll();tabs.setSelectedIndex(2);
    }
    private void removeScenario() {
        GradeScenario s=selectedScenario();if(s==null){error("Select a scenario first.");return;}
        if(confirm("Delete scenario '"+s.name()+"'? This won't remove your recorded marks.\nA backup will be created first."))
            applyChange(true,service->service.deleteScenario(s.id()));
    }
    private static String simple(double val) {return val==Math.rint(val)?String.format(Locale.US,"%.0f",val):String.format(Locale.US,"%.2f",val);}
    private static JPanel form(String[] labels,JComponent[] controls) {
        JPanel p=new JPanel(new GridLayout(labels.length,2,10,12));p.setBorder(BorderFactory.createEmptyBorder(12,8,12,8));
        for(int i=0;i<labels.length;i++){p.add(new JLabel(labels[i]));p.add(controls[i]);}return p;
    }
    private void error(String message){JOptionPane.showMessageDialog(this,message,"Final Grade Calculator",JOptionPane.ERROR_MESSAGE);}
    private abstract class BaseTableModel extends AbstractTableModel {
        @Override public boolean isCellEditable(int row,int col){return false;}
    }
    private class CourseTableModel extends BaseTableModel {
        private final String[] cols={"Course","Assessments","Weights entered","Saved scenarios"};
        public String getColumnName(int c){return cols[c];}
        public int getColumnCount(){return cols.length;}
        public int getRowCount(){return service.data().courses().size();}
        public Object getValueAt(int r,int c){
            Course course=service.data().courses().get(r);
            List<Assessment> a=service.assessmentsFor(course.id());
            return switch(c){case 0->course.name();case 1->a.size();case 2->String.format(Locale.US,"%.1f%%",GradeCalculator.current(a).totalWeight());
                default->service.scenariosFor(course.id()).size();};
        }
    }
    private class AssessmentTableModel extends BaseTableModel {
        private final String[] cols={"Assessment","Category","Weight","Actual grade","Status"};
        public String getColumnName(int c){return cols[c];}
        public int getColumnCount(){return cols.length;}
        public int getRowCount(){return chosenAssessments().size();}
        public Object getValueAt(int r,int c){Assessment a=chosenAssessments().get(r);
            return switch(c){case 0->a.name();case 1->a.category();case 2->simple(a.weight())+"%";
                case 3->a.graded()?simple(a.actualGrade())+"%":"—";default->a.graded()?"Graded":"Ungraded";};}
    }
    private class PredictionTableModel extends BaseTableModel {
        private final String[] cols={"Assessment","Weight","Actual grade","What-if grade (%)"};
        public String getColumnName(int c){return cols[c];}
        public int getColumnCount(){return cols.length;}
        public int getRowCount(){return chosenAssessments().size();}
        public boolean isCellEditable(int r,int c){return c==3 && !chosenAssessments().get(r).graded();}
        public Object getValueAt(int r,int c){Assessment a=chosenAssessments().get(r);
            return switch(c){case 0->a.name();case 1->simple(a.weight())+"%";
                case 2->a.graded()?simple(a.actualGrade())+"%":"Ungraded";
                default -> a.graded()?"—":currentDraft().containsKey(a.id())?simple(currentDraft().get(a.id())):"";};}
        @Override public void setValueAt(Object value,int r,int c){
            if(c!=3 || r<0 || r>=chosenAssessments().size())return;
            Assessment a=chosenAssessments().get(r);if(a.graded())return;
            String raw=String.valueOf(value).trim();
            if(raw.isEmpty()){currentDraft().remove(a.id());fireTableCellUpdated(r,c);refreshProjection();return;}
            try {double score=Double.parseDouble(raw);Assessment.validatePercent(score,"What-if grade");
                currentDraft().put(a.id(),score);fireTableCellUpdated(r,c);refreshProjection();
            } catch(IllegalArgumentException e) {error("Enter a number from 0 to 100, or leave the cell empty.\n"+e.getMessage());fireTableCellUpdated(r,c);}
        }
    }
    private class ScenarioTableModel extends BaseTableModel {
        private final String[] cols={"Scenario","Saved on","Target","What-if values","Predicted final"};
        public String getColumnName(int c){return cols[c];}
        public int getColumnCount(){return cols.length;}
        public int getRowCount(){return chosenScenarios().size();}
        public Object getValueAt(int r,int c){GradeScenario s=chosenScenarios().get(r);
            var projection=GradeCalculator.project(service.assessmentsFor(s.courseId()),s.predictions());
            return switch(c){case 0->s.name();case 1->TIME_FORMAT.format(s.createdAt());case 2->simple(s.targetGrade())+"%";
                case 3->s.predictions().size();default->projection.finalGrade()==null?"Incomplete":String.format(Locale.US,"%.2f%%",projection.finalGrade());};}
    }
    public static void main(String[] args) {
        try {UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());}
        catch(Exception ignored){}
        SwingUtilities.invokeLater(()->{
            LocalStorage storage=new LocalStorage();
            try {GradeCalculatorApp app=new GradeCalculatorApp(storage,storage.load());app.setVisible(true);}
            catch(IOException e) {
                JOptionPane.showMessageDialog(null,"Your saved file could not be loaded.\nNothing was changed.\n\n"+e.getMessage()+
                    "\n\nCheck the file or restore a backup before trying again.","Cannot load saved grades",JOptionPane.ERROR_MESSAGE);
            }
        });
    }
}
