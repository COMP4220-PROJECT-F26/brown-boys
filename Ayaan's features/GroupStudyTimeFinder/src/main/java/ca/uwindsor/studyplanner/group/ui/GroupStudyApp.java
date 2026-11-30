package ca.uwindsor.studyplanner.group.ui;

import ca.uwindsor.studyplanner.group.model.*;
import ca.uwindsor.studyplanner.group.service.*;
import ca.uwindsor.studyplanner.group.storage.LocalStorage;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Path;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import java.util.List;
import java.util.function.Supplier;

/** Four-screen desktop UI. Scheduling, data rules and persistence live outside Swing. */
public final class GroupStudyApp extends JFrame {
    private static final Color NAVY=new Color(33,54,83), TEAL=new Color(24,145,127), LIGHT=new Color(243,246,250);
    private final LocalStorage storage=new LocalStorage();
    private PlannerData data;
    private final JLabel footer=new JLabel();
    private final JLabel finderHint=new JLabel("Choose a study group and click Find common times.");
    private final DefaultTableModel groupModel=tableModel("Group", "Course", "Members", "Planned meetings");
    private final DefaultTableModel memberModel=tableModel("Student", "Availability entries");
    private final DefaultTableModel availabilityModel=tableModel("Member", "Day", "Start", "End");
    private final DefaultTableModel finderModel=tableModel("Date", "Day", "Start", "End", "Members");
    private final DefaultTableModel sessionsModel=tableModel("Date", "Start", "End", "Group", "Topic", "Members", "Status");
    private final JTable groupsTable=new JTable(groupModel), membersTable=new JTable(memberModel),
        availabilityTable=new JTable(availabilityModel), finderTable=new JTable(finderModel), sessionsTable=new JTable(sessionsModel);
    private final JComboBox<StudyGroup> availabilityGroups=new JComboBox<>(), finderGroups=new JComboBox<>();
    private final JComboBox<Object> sessionsGroups=new JComboBox<>();
    private final JComboBox<Integer> durationCombo=new JComboBox<>(new Integer[]{30,45,60,90,120});
    private final JTextField fromField=new JTextField(11), toField=new JTextField(11);
    private final List<StudyGroup> visibleGroups=new ArrayList<>();
    private final List<String> visibleMembers=new ArrayList<>(), visibleSlots=new ArrayList<>(), visibleSessions=new ArrayList<>();
    private List<TimeOption> options=List.of();
    private final JLabel status=new JLabel(" ");
    private final JTabbedPane tabs=new JTabbedPane();

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try { new GroupStudyApp().setVisible(true); }
            catch(Exception ex) { JOptionPane.showMessageDialog(null,"Could not open Group Study Time Finder:\n"+ex.getMessage(),"Startup error",JOptionPane.ERROR_MESSAGE); }
        });
    }
    public GroupStudyApp() throws IOException {
        super("Group Study Time Finder  •  COMP 4220");
        data=storage.load(); // A bad save file is never silently reset or overwritten.
        setDefaultCloseOperation(WindowConstants.EXIT_ON_CLOSE);
        setMinimumSize(new Dimension(1080,710)); setSize(1390,850); setLocationRelativeTo(null);
        setLayout(new BorderLayout());
        add(header(),BorderLayout.NORTH);
        tabs.addTab("Study Groups", groupsPanel()); tabs.addTab("Availability", availabilityPanel());
        tabs.addTab("Find Times", finderPanel()); tabs.addTab("Sessions", sessionsPanel());
        tabs.setFont(new Font("SansSerif",Font.PLAIN,14)); add(tabs,BorderLayout.CENTER);
        JPanel bottom=new JPanel(new BorderLayout(5,5)); bottom.setBackground(LIGHT);
        bottom.setBorder(new EmptyBorder(7,15,7,15));
        footer.setFont(new Font("SansSerif",Font.BOLD,12));
        status.setFont(new Font("SansSerif",Font.PLAIN,12)); status.setForeground(NAVY);
        bottom.add(footer,BorderLayout.WEST); bottom.add(status,BorderLayout.SOUTH); add(bottom,BorderLayout.SOUTH);
        LocalDate monday=LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY));
        fromField.setText(monday.toString()); toField.setText(monday.plusDays(6).toString());
        durationCombo.setSelectedItem(60);
        refreshAll(); status.setText("Saved locally to " + storage.path());
    }
    private JPanel header() {
        JPanel panel=new JPanel(new BorderLayout()); panel.setBackground(NAVY); panel.setBorder(new EmptyBorder(19,25,19,25));
        JLabel title=new JLabel("GROUP STUDY TIME FINDER"); title.setFont(new Font("SansSerif",Font.BOLD,27)); title.setForeground(Color.WHITE);
        JLabel sub=new JLabel("Find a time that works for everyone, then save the session");
        sub.setFont(new Font("SansSerif",Font.PLAIN,14)); sub.setForeground(new Color(228,239,247));
        JPanel stack=new JPanel(new GridLayout(2,1,0,7)); stack.setOpaque(false); stack.add(title); stack.add(sub);
        panel.add(stack,BorderLayout.WEST); return panel;
    }
    private static DefaultTableModel tableModel(String... cols) {
        return new DefaultTableModel(cols,0) { @Override public boolean isCellEditable(int r,int c){return false;} };
    }
    private static void formatTable(JTable table) {
        table.setRowHeight(32); table.setFont(new Font("SansSerif",Font.PLAIN,13));
        table.getTableHeader().setFont(new Font("SansSerif",Font.BOLD,13));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true); table.setShowVerticalLines(false);
        table.setGridColor(new Color(224,229,237));
        table.setSelectionBackground(new Color(75,127,157)); table.setSelectionForeground(Color.WHITE);
    }
    private static JPanel mainPanel() { JPanel p=new JPanel(new BorderLayout(8,8)); p.setBackground(LIGHT); p.setBorder(new EmptyBorder(15,18,10,18)); return p; }
    private static JPanel toolbar() { JPanel p=new JPanel(new FlowLayout(FlowLayout.LEFT,9,5)); p.setOpaque(false); return p; }
    private static JButton button(String text, boolean primary, Runnable action) {
        JButton b=new JButton(text); b.setFocusPainted(false);
        b.setFont(new Font("SansSerif", primary?Font.BOLD:Font.PLAIN,13));
        b.setBorder(new EmptyBorder(10,14,10,14));
        if(primary){b.setForeground(Color.WHITE);b.setBackground(TEAL);b.setOpaque(true);}
        b.addActionListener(e->action.run()); return b;
    }
    private static JScrollPane scroller(JTable t) { formatTable(t); return new JScrollPane(t); }
    private static JLabel label(String s) { JLabel j=new JLabel(s); j.setFont(new Font("SansSerif",Font.PLAIN,13)); return j; }
    private JPanel groupsPanel() {
        JPanel p=mainPanel(), top=toolbar();
        top.add(button("Add group",true,this::addGroup));
        top.add(button("Edit group",false,this::editGroup));
        top.add(button("Remove group",false,this::removeGroup));
        p.add(top,BorderLayout.NORTH);
        JPanel left=new JPanel(new BorderLayout(5,5)); left.setOpaque(false);
        JLabel lt=label("Study groups"); lt.setBorder(new EmptyBorder(4,0,4,0)); left.add(lt,BorderLayout.NORTH);
        left.add(scroller(groupsTable),BorderLayout.CENTER);
        JPanel right=new JPanel(new BorderLayout(5,5)); right.setOpaque(false);
        JPanel rightTop=toolbar();rightTop.add(label("Members in the selected group"));
        rightTop.add(button("Add member",true,this::addMember));rightTop.add(button("Remove member",false,this::removeMember));
        right.add(rightTop,BorderLayout.NORTH); right.add(scroller(membersTable),BorderLayout.CENTER);
        JSplitPane split=new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,left,right);
        split.setResizeWeight(.55); split.setDividerLocation(670); split.setBorder(null); p.add(split,BorderLayout.CENTER);
        JLabel help=label("Members with the same name are shared across groups, so the finder can prevent double-booking.");
        help.setForeground(NAVY);p.add(help,BorderLayout.SOUTH);
        groupsTable.getSelectionModel().addListSelectionListener(e->{if(!e.getValueIsAdjusting())refreshMembers();});
        return p;
    }
    private JPanel availabilityPanel() {
        JPanel p=mainPanel(); JPanel top=new JPanel(new BorderLayout()); top.setOpaque(false);
        JPanel filter=toolbar(); filter.add(label("Group:")); availabilityGroups.setPreferredSize(new Dimension(340,31));filter.add(availabilityGroups);
        top.add(filter,BorderLayout.NORTH);
        JPanel action=toolbar(); action.add(button("Add availability",true,this::addAvailability));
        action.add(button("Remove selected",false,this::removeAvailability));
        action.add(label("Add multiple time windows for the same student and day."));
        top.add(action,BorderLayout.SOUTH); p.add(top,BorderLayout.NORTH);
        p.add(scroller(availabilityTable),BorderLayout.CENTER);
        JLabel help=label("Availability repeats every week. Changing availability does not automatically cancel an already booked session.");
        help.setForeground(NAVY);p.add(help,BorderLayout.SOUTH);
        availabilityGroups.addActionListener(e->refreshAvailabilityTable());
        return p;
    }
    private JPanel finderPanel() {
        JPanel p=mainPanel(); JPanel top=new JPanel(new BorderLayout(0,6));top.setOpaque(false);
        JPanel first=toolbar();first.add(label("Group:"));finderGroups.setPreferredSize(new Dimension(370,31));first.add(finderGroups);
        first.add(label("Minutes:"));first.add(durationCombo);top.add(first,BorderLayout.NORTH);
        JPanel second=toolbar();second.add(label("From (YYYY-MM-DD):"));second.add(fromField);
        second.add(label("To:")); second.add(toField);
        second.add(button("Find common times",true,this::findTimes));
        second.add(button("Schedule selected time",false,this::scheduleSelected));top.add(second,BorderLayout.CENTER);
        finderHint.setBorder(new EmptyBorder(7,7,7,7)); finderHint.setForeground(NAVY);top.add(finderHint,BorderLayout.SOUTH);
        p.add(top,BorderLayout.NORTH);p.add(scroller(finderTable),BorderLayout.CENTER);
        JLabel bottom=label("Suggestions start in the future, fit everyone's availability, and avoid already scheduled meetings.");
        bottom.setForeground(NAVY);p.add(bottom,BorderLayout.SOUTH);
        finderGroups.addActionListener(e->clearSuggestions());
        return p;
    }
    private JPanel sessionsPanel() {
        JPanel p=mainPanel(); JPanel top=new JPanel(new BorderLayout(0,5)); top.setOpaque(false);
        JPanel filters=toolbar();filters.add(label("Show meetings for:"));sessionsGroups.setPreferredSize(new Dimension(340,31));filters.add(sessionsGroups);
        filters.add(label("Cancelled sessions remain in history until you remove them."));top.add(filters,BorderLayout.NORTH);
        JPanel actions=toolbar();actions.add(button("Edit selected",true,this::editSession));
        actions.add(button("Cancel selected",false,this::cancelSession));
        actions.add(button("Delete selected...",false,this::removeSession));top.add(actions,BorderLayout.SOUTH);
        p.add(top,BorderLayout.NORTH);p.add(scroller(sessionsTable),BorderLayout.CENTER);
        JLabel bottom=label("Deleting a meeting or group requires confirmation, and a timestamped backup is created first.");
        bottom.setForeground(NAVY);p.add(bottom,BorderLayout.SOUTH);
        sessionsGroups.addActionListener(e->refreshSessionsTable());
        return p;
    }

    private interface Change { PlannerData run(); }
    private void apply(String message, boolean destructive, Change change) {
        try {
            PlannerData next=change.run(); // validation happens before any file operation
            Path backup=destructive?storage.backup():null;
            storage.save(next); data=next; refreshAll();
            status.setText(message+(backup!=null?"  •  Backup: "+backup.getFileName():""));
        } catch (IllegalArgumentException ex) { error(ex.getMessage()); }
          catch(IOException ex) { error("Could not save changes. The previous data is still available.\n"+ex.getMessage()); }
    }
    private void error(String message) {JOptionPane.showMessageDialog(this,message,"Check your input",JOptionPane.ERROR_MESSAGE);}
    private boolean confirm(String title,String message){return JOptionPane.showConfirmDialog(this,message,title,JOptionPane.YES_NO_OPTION,JOptionPane.WARNING_MESSAGE)==JOptionPane.YES_OPTION;}
    private void refreshAll() {
        refreshGroupsTable(); refreshCombos(); refreshAvailabilityTable(); refreshSessionsTable();clearSuggestions();
        long planned=data.sessions().stream().filter(s->s.status()==SessionStatus.PLANNED).count();
        footer.setText("Groups: " + data.groups().size() + "    Students: " + data.members().size()
              + "    Planned meetings: " + planned + "    Cancelled: " + (data.sessions().size()-planned));
    }
    private void refreshGroupsTable() {
        String selected=selectedGroupId();
        visibleGroups.clear();groupModel.setRowCount(0);
        for(StudyGroup g:data.groups()) {
            visibleGroups.add(g);
            long meetings=data.sessions().stream().filter(s->s.groupId().equals(g.id()) && s.status()==SessionStatus.PLANNED).count();
            groupModel.addRow(new Object[]{g.name(),g.course(),g.memberIds().size(),meetings});
        }
        int row=0;for(int i=0;i<visibleGroups.size();i++) if(visibleGroups.get(i).id().equals(selected)) row=i;
        if(!visibleGroups.isEmpty())groupsTable.setRowSelectionInterval(row,row);
        refreshMembers();
    }
    private String selectedGroupId() {
        int row=groupsTable.getSelectedRow();return row>=0 && row<visibleGroups.size()?visibleGroups.get(row).id():null;
    }
    private StudyGroup selectedGroup(){String id=selectedGroupId();return id==null?null:TimeFinderService.requireGroup(data,id);}
    private void refreshMembers() {
        visibleMembers.clear(); memberModel.setRowCount(0);StudyGroup group=selectedGroup();
        if(group==null)return;
        for(String memberId:group.memberIds()) {
            Member member=lookupMember(memberId);if(member==null)continue;
            visibleMembers.add(member.id());
            long count=data.availability().stream().filter(a->a.memberId().equals(member.id())).count();
            memberModel.addRow(new Object[]{member.name(),count});
        }
    }
    private Member lookupMember(String id){return data.members().stream().filter(m->m.id().equals(id)).findFirst().orElse(null);}
    private static String selectedComboGroupId(JComboBox<StudyGroup> combo){StudyGroup g=(StudyGroup)combo.getSelectedItem();return g==null?null:g.id();}
    private void refreshCombos() {
        String availId=selectedComboGroupId(availabilityGroups), findId=selectedComboGroupId(finderGroups);
        Object prevSession=sessionsGroups.getSelectedItem();String prevId=prevSession instanceof StudyGroup g?g.id():null;
        availabilityGroups.removeAllItems();finderGroups.removeAllItems();sessionsGroups.removeAllItems();sessionsGroups.addItem("All groups");
        for(StudyGroup g:data.groups()) {availabilityGroups.addItem(g);finderGroups.addItem(g);sessionsGroups.addItem(g);}
        setComboGroup(availabilityGroups,availId);setComboGroup(finderGroups,findId);
        if(prevId!=null)for(int i=1;i<sessionsGroups.getItemCount();i++) {
            StudyGroup g=(StudyGroup)sessionsGroups.getItemAt(i);if(g.id().equals(prevId))sessionsGroups.setSelectedIndex(i);
        }
    }
    private static void setComboGroup(JComboBox<StudyGroup> combo,String id) {
        if(id!=null)for(int i=0;i<combo.getItemCount();i++)if(combo.getItemAt(i).id().equals(id)){combo.setSelectedIndex(i);return;}
        if(combo.getItemCount()>0)combo.setSelectedIndex(0);
    }
    private void refreshAvailabilityTable() {
        visibleSlots.clear(); availabilityModel.setRowCount(0);
        StudyGroup group=(StudyGroup)availabilityGroups.getSelectedItem(); if(group==null)return;
        data.availability().stream().filter(a->group.memberIds().contains(a.memberId()))
          .sorted(Comparator.comparing(AvailabilitySlot::day).thenComparing(AvailabilitySlot::start))
          .forEach(a->{ Member m=lookupMember(a.memberId());visibleSlots.add(a.id());
              availabilityModel.addRow(new Object[]{m==null?"(unknown)":m.name(), titleDay(a.day()),a.start(),a.end()});});
    }
    private static String titleDay(DayOfWeek day){String s=day.toString().toLowerCase(Locale.ROOT);return Character.toUpperCase(s.charAt(0))+s.substring(1);}
    private void refreshSessionsTable() {
        visibleSessions.clear();sessionsModel.setRowCount(0);
        Object selected=sessionsGroups.getSelectedItem();String groupId=selected instanceof StudyGroup g?g.id():null;
        data.sessions().stream().filter(s->groupId==null || s.groupId().equals(groupId))
            .sorted(Comparator.comparing(GroupSession::date).thenComparing(GroupSession::start))
            .forEach(s->{visibleSessions.add(s.id());
                String groupName=data.groups().stream().filter(g->g.id().equals(s.groupId())).map(StudyGroup::name).findFirst().orElse("(removed)");
                sessionsModel.addRow(new Object[]{s.date(),s.start(),s.end(),groupName,s.topic(),s.memberIds().size(),s.status()});});
    }
    private void clearSuggestions(){options=List.of();finderModel.setRowCount(0);finderHint.setText("Select a group with at least two members, then find common free times.");}
    private static LocalDate parseDate(String value){try{return LocalDate.parse(value.trim());}catch(DateTimeParseException ex){throw new IllegalArgumentException("Enter the date as YYYY-MM-DD, for example 2026-12-01.");}}
    private static LocalTime parseTime(String value){try{return LocalTime.parse(value.trim(),DateTimeFormatter.ofPattern("HH:mm"));}catch(DateTimeParseException ex){throw new IllegalArgumentException("Enter time as HH:mm, for example 18:30.");}}
    private static JPanel form(Object... items) {
        JPanel panel=new JPanel(new GridLayout(items.length/2,2,10,10)); panel.setBorder(new EmptyBorder(12,10,12,10));
        for(int i=0;i<items.length;i+=2){panel.add(label(String.valueOf(items[i])));panel.add((Component)items[i+1]);}
        return panel;
    }
    private boolean showForm(String title,JPanel panel){return JOptionPane.showConfirmDialog(this,panel,title,JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE)==JOptionPane.OK_OPTION;}
    private void addGroup() {
        JTextField name=new JTextField(20), course=new JTextField(20);
        if(showForm("Add study group",form("Group name",name,"Course",course)))
            apply("Study group added.",false,()->GroupStudyService.addGroup(data,name.getText(),course.getText()));
    }
    private void editGroup() {
        StudyGroup g=selectedGroup();if(g==null){error("Choose a group first.");return;}
        JTextField name=new JTextField(g.name(),20), course=new JTextField(g.course(),20);
        if(showForm("Edit study group",form("Group name",name,"Course",course)))
            apply("Study group updated.",false,()->GroupStudyService.editGroup(data,g.id(),name.getText(),course.getText()));
    }
    private void removeGroup() {
        StudyGroup g=selectedGroup();if(g==null){error("Choose a group first.");return;}
        long count=data.sessions().stream().filter(s->s.groupId().equals(g.id())).count();
        if(confirm("Remove group?","Remove '"+g.name()+"' and its " + count + " saved meetings?\nA backup will be created. Shared students and their availability remain."))
            apply("Group removed.",true,()->GroupStudyService.removeGroup(data,g.id()));
    }
    private void addMember() {
        StudyGroup group=selectedGroup();if(group==null){error("Create or select a group first.");return;}
        JTextField name=new JTextField(20);
        if(showForm("Add student to "+group.name(),form("Student name",name)))
            apply("Student added to group.",false,()->GroupStudyService.addMember(data,group.id(),name.getText()));
    }
    private void removeMember() {
        StudyGroup group=selectedGroup();int row=membersTable.getSelectedRow();
        if(group==null || row<0 || row>=visibleMembers.size()){error("Select a student in the right-hand table.");return;}
        String memberId=visibleMembers.get(row);Member m=lookupMember(memberId);
        if(confirm("Remove student?","Remove "+m.name()+" from this group?\nPreviously booked sessions keep their original attendee list."))
            apply("Student removed from group.",true,()->GroupStudyService.removeMember(data,group.id(),memberId));
    }
    private void addAvailability() {
        StudyGroup group=(StudyGroup)availabilityGroups.getSelectedItem();if(group==null){error("Create a study group first.");return;}
        if(group.memberIds().isEmpty()){error("Add students to this group first.");return;}
        JComboBox<Member> student=new JComboBox<>();
        for(String id:group.memberIds()) {Member m=lookupMember(id);if(m!=null)student.addItem(m);}
        JComboBox<DayOfWeek> day=new JComboBox<>(DayOfWeek.values());
        JTextField start=new JTextField("17:00"),end=new JTextField("20:00");
        if(showForm("Add availability",form("Student",student,"Day of week",day,"Start (HH:mm)",start,"End (HH:mm)",end))) {
            Member m=(Member)student.getSelectedItem();DayOfWeek d=(DayOfWeek)day.getSelectedItem();
            apply("Availability saved.",false,()->GroupStudyService.addAvailability(data,m.id(),d,parseTime(start.getText()),parseTime(end.getText())));
        }
    }
    private void removeAvailability() {
        int row=availabilityTable.getSelectedRow();if(row<0 || row>=visibleSlots.size()){error("Select an availability row.");return;}
        String id=visibleSlots.get(row);
        if(confirm("Remove availability?","Remove this weekly availability window?\nExisting saved meetings will not be cancelled."))
            apply("Availability removed.",true,()->GroupStudyService.removeAvailability(data,id));
    }
    private void findTimes() {
        StudyGroup group=(StudyGroup)finderGroups.getSelectedItem();if(group==null){error("Create or choose a group first.");return;}
        try {
            LocalDate from=parseDate(fromField.getText()),to=parseDate(toField.getText());
            int duration=(Integer)durationCombo.getSelectedItem();
            options=TimeFinderService.find(data,group.id(),from,to,duration,LocalDateTime.now(),80);
            finderModel.setRowCount(0);
            for(TimeOption o:options) finderModel.addRow(new Object[]{o.date(),titleDay(o.date().getDayOfWeek()),o.start(),o.end(),o.memberCount()});
            finderHint.setText(options.isEmpty()?"No common times found. Try another day, a shorter session, or add more availability.":
                "Found "+options.size()+" possible start times (showing up to 80). Select a row to schedule it.");
            status.setText("Search completed. Nothing was changed in your saved data.");
        } catch(IllegalArgumentException ex){error(ex.getMessage());}
    }
    private void scheduleSelected() {
        StudyGroup group=(StudyGroup)finderGroups.getSelectedItem();int row=finderTable.getSelectedRow();
        if(group==null || row<0 || row>=options.size()){error("Find common times and select one row first.");return;}
        TimeOption chosen=options.get(row);JTextField topic=new JTextField("Exam review",25);
        if(showForm("Schedule " + chosen,form("Topic",topic))) {
            int minutes=(int)Duration.between(chosen.start(),chosen.end()).toMinutes();
            apply("Group session scheduled.",false,()->GroupStudyService.schedule(data,group.id(),topic.getText(),chosen.date(),chosen.start(),minutes,LocalDateTime.now()));
            tabs.setSelectedIndex(3);
        }
    }
    private GroupSession selectedSession(){int row=sessionsTable.getSelectedRow();
        if(row<0 || row>=visibleSessions.size())throw new IllegalArgumentException("Select a meeting first.");
        return GroupStudyService.requireSession(data,visibleSessions.get(row));}
    private void editSession() {
        GroupSession s;try{s=selectedSession();}catch(IllegalArgumentException ex){error(ex.getMessage());return;}
        JTextField topic=new JTextField(s.topic()),date=new JTextField(s.date().toString()),start=new JTextField(s.start().toString());
        JSpinner minutes=new JSpinner(new SpinnerNumberModel(s.minutes(),15,480,15));
        if(showForm("Edit group session",form("Topic",topic,"Date (YYYY-MM-DD)",date,"Start (HH:mm)",start,"Duration (minutes)",minutes)))
            apply("Group meeting updated.",false,()->GroupStudyService.editSession(data,s.id(),topic.getText(),parseDate(date.getText()),parseTime(start.getText()),(Integer)minutes.getValue(),LocalDateTime.now()));
    }
    private void cancelSession() {
        GroupSession s;try{s=selectedSession();}catch(IllegalArgumentException ex){error(ex.getMessage());return;}
        if(confirm("Cancel session?","Cancel the meeting on "+s.date()+" at "+s.start()+"?\nIt stays in history, but its time becomes available again."))
            apply("Meeting cancelled (kept in history).",true,()->GroupStudyService.cancelSession(data,s.id()));
    }
    private void removeSession() {
        GroupSession s;try{s=selectedSession();}catch(IllegalArgumentException ex){error(ex.getMessage());return;}
        if(confirm("Permanently remove meeting?","Delete this "+s.status()+" meeting?\nA backup of your entire plan will be created first."))
            apply("Meeting removed.",true,()->GroupStudyService.removeSession(data,s.id()));
    }
}
