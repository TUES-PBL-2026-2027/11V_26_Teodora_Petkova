package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.*;
import classshift.repository.ProposalRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcProposalRepository implements ProposalRepository {
    // One row per change, also used to read notifications and their proposals in one query.
    static final String PROPOSAL_ROWS = """
            p.id AS proposal_id, p.creation_date, p.status AS proposal_status,
            ch.position, ch.original_date, ch.priority, ch.change_type,
            ch.destination_date, ch.destination_start_period,
            dr.id AS dest_room, dr.name AS dest_room_name,
            dt.id AS substitute_id, dt.name AS substitute_name,
            l.id AS lesson_id, l.day_of_week, t.id AS teacher_id, t.name AS teacher_name,
            s.id AS subject_id, s.name AS subject_name, c.id AS class_id, c.name AS class_name,
            r.id AS room_id, r.name AS room_name,
            ARRAY(SELECT period_number FROM lesson_periods WHERE lesson_id = l.id ORDER BY period_number) AS periods
            FROM proposals p
            LEFT JOIN proposal_changes ch ON ch.proposal_id = p.id
            LEFT JOIN lessons l ON l.id = ch.original_lesson_id
            LEFT JOIN teachers t ON t.id = l.teacher_id
            LEFT JOIN subjects s ON s.id = l.subject_id
            LEFT JOIN school_classes c ON c.id = l.school_class_id
            LEFT JOIN rooms r ON r.id = l.room_id
            LEFT JOIN teachers dt ON dt.id = ch.destination_teacher_id
            LEFT JOIN rooms dr ON dr.id = ch.destination_room_id
            """;
    private static final String SELECT = "SELECT " + PROPOSAL_ROWS;
    private static final String ORDER = " ORDER BY p.id, ch.position";
    private final ConnectionFactory connections;

    public JdbcProposalRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Proposal proposal) {
        Objects.requireNonNull(proposal, "proposal");
        try (Connection connection = connections.openConnection()) {
            connection.setAutoCommit(false);
            try {
                saveProposal(connection, proposal);
                connection.commit();
            } catch (SQLException | RuntimeException failure) {
                try {
                    connection.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save proposal.", failure);
        }
    }

    private void saveProposal(Connection connection, Proposal proposal) throws SQLException {
        String insert = "INSERT INTO proposals (id, creation_date, status) VALUES (?, ?, ?) ON CONFLICT (id) DO NOTHING";
        try (PreparedStatement statement = connection.prepareStatement(insert)) {
            statement.setString(1, proposal.getId());
            statement.setObject(2, proposal.getDate());
            statement.setString(3, proposal.getStatus().name());
            if (statement.executeUpdate() == 1) {
                writeChanges(connection, proposal);
                return;
            }
        }

        Proposal stored = loadForUpdate(connection, proposal.getId());
        boolean sameContent = stored.getDate().equals(proposal.getDate())
                && stored.getChanges().equals(proposal.getChanges());
        if (sameContent) {
            checkSources(stored, proposal);
        }
        if (stored.getStatus() != ProposalStatus.PENDING) {
            if (!sameContent || stored.getStatus() != proposal.getStatus()) {
                throw new IllegalStateException("Cannot replace a decided proposal.");
            }
            return;
        }
        if (!sameContent) {
            if (proposal.getStatus() != ProposalStatus.PENDING) {
                throw new IllegalStateException("Cannot change a proposal while deciding it.");
            }
            String remove = "DELETE FROM proposal_changes WHERE proposal_id = ?";
            try (PreparedStatement delete = connection.prepareStatement(remove)) {
                delete.setString(1, proposal.getId());
                delete.executeUpdate();
            }
            writeChanges(connection, proposal);
        }
        String sql = "UPDATE proposals SET creation_date = ?, status = ? WHERE id = ?";
        try (PreparedStatement update = connection.prepareStatement(sql)) {
            update.setObject(1, proposal.getDate());
            update.setString(2, proposal.getStatus().name());
            update.setString(3, proposal.getId());
            update.executeUpdate();
        }
    }

    private Proposal loadForUpdate(Connection connection, String id) throws SQLException {
        String sql = SELECT + " WHERE p.id = ?" + ORDER + " FOR UPDATE OF p";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("Proposal disappeared during save.");
                }
                return readProposal(rows, "proposal_id");
            }
        }
    }

    private void writeChanges(Connection connection, Proposal proposal) throws SQLException {
        String sql = """
                INSERT INTO proposal_changes (proposal_id, position, original_lesson_id, original_date,
                    priority, change_type, destination_date, destination_room_id,
                    destination_start_period, destination_teacher_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int position = 0;
            for (ChangeItem change : proposal.getChanges()) {
                statement.setString(1, proposal.getId());
                statement.setInt(2, position++);
                statement.setString(3, change.getLesson().getId());
                statement.setObject(4, change.getOriginalDate());
                statement.setString(5, change.getPriority().name());
                statement.setString(6, change.getType().name());
                boolean cancel = change.getType() == ChangeType.CANCEL;
                statement.setObject(7, cancel ? null : change.getProposedDate());
                statement.setString(8, cancel ? null : change.getProposedRoom().getId());
                statement.setObject(9, cancel ? null : change.getProposedStartingPeriod().getNumber());
                statement.setString(10, change.getType() == ChangeType.SUBSTITUTE
                        ? change.getProposedTeacher().getId() : null);
                statement.executeUpdate();
            }
        }
        // Lesson equality uses only the ID. Reject a stale weekly block before committing.
        checkSources(loadForUpdate(connection, proposal.getId()), proposal);
    }

    private void checkSources(Proposal saved, Proposal proposal) {
        if (saved.getChanges().size() != proposal.getChanges().size()) {
            throw new IllegalStateException("Incomplete proposal changes.");
        }
        for (int i = 0; i < saved.getChanges().size(); i++) {
            Lesson current = saved.getChanges().get(i).getLesson();
            Lesson original = proposal.getChanges().get(i).getLesson();
            if (!current.getTeacher().equals(original.getTeacher())
                    || !current.getSubject().equals(original.getSubject())
                    || !current.getSchoolClass().equals(original.getSchoolClass())
                    || !current.getRoom().equals(original.getRoom())
                    || !current.getPeriods().equals(original.getPeriods())) {
                throw new IllegalStateException("Source lesson has changed: " + original.getId());
            }
        }
    }

    @Override
    public Proposal findById(String id) {
        List<Proposal> matches = query(" WHERE p.id = ?", id);
        return matches.isEmpty() ? null : matches.getFirst();
    }

    @Override
    public List<Proposal> findAll() {
        return query("", null);
    }

    @Override
    public List<Proposal> findByStatus(ProposalStatus status) {
        return query(" WHERE p.status = ?", status == null ? null : status.name());
    }

    @Override
    public List<Proposal> findByCreationDate(LocalDate date) {
        return query(" WHERE p.creation_date = ?", date);
    }

    private List<Proposal> query(String filter, Object value) {
        List<Proposal> proposals = new ArrayList<>();
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(SELECT + filter + ORDER)) {
            if (!filter.isEmpty()) {
                statement.setObject(1, value);
            }
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    do {
                        proposals.add(readProposal(rows, "proposal_id"));
                    } while (!rows.isAfterLast());
                }
            }
            return proposals;
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load proposals.", failure);
        }
    }

    // Consume one proposal or notification group, leaving the cursor on the next group.
    static Proposal readProposal(ResultSet rows, String groupColumn) throws SQLException {
        String group = rows.getString(groupColumn);
        String id = rows.getString("proposal_id");
        LocalDate date = rows.getObject("creation_date", LocalDate.class);
        ProposalStatus status = ProposalStatus.valueOf(rows.getString("proposal_status"));
        List<ChangeItem> changes = new ArrayList<>();
        do {
            int position = rows.getInt("position");
            if (rows.wasNull() || position != changes.size()) {
                throw new SQLException("Missing change at position " + changes.size() + " for proposal " + id);
            }
            changes.add(readChange(rows));
        } while (rows.next() && group.equals(rows.getString(groupColumn)));
        Proposal proposal = new Proposal(id, date, changes);
        if (status == ProposalStatus.APPROVED) {
            proposal.approve();
        } else if (status == ProposalStatus.REJECTED) {
            proposal.reject();
        }
        return proposal;
    }

    private static ChangeItem readChange(ResultSet rows) throws SQLException {
        List<Period> periods = new ArrayList<>();
        try (ResultSet numbers = rows.getArray("periods").getResultSet()) {
            while (numbers.next()) {
                periods.add(new Period(numbers.getInt(2)));
            }
        }
        Lesson lesson = new Lesson(rows.getString("lesson_id"), DayOfWeek.of(rows.getInt("day_of_week")),
                new Teacher(rows.getString("teacher_id"), rows.getString("teacher_name")),
                new Subject(rows.getString("subject_id"), rows.getString("subject_name")),
                new SchoolClass(rows.getString("class_id"), rows.getString("class_name")),
                new Room(rows.getString("room_id"), rows.getString("room_name")), periods);
        AffectedLesson affected = new AffectedLesson(lesson, rows.getObject("original_date", LocalDate.class),
                LessonPriority.valueOf(rows.getString("priority")));
        ChangeType type = ChangeType.valueOf(rows.getString("change_type"));
        if (type == ChangeType.CANCEL) {
            return ChangeItem.cancel(affected);
        }
        LocalDate date = rows.getObject("destination_date", LocalDate.class);
        Room room = new Room(rows.getString("dest_room"), rows.getString("dest_room_name"));
        Period start = new Period(rows.getInt("destination_start_period"));
        if (type == ChangeType.MOVE) {
            return ChangeItem.move(affected, date, room, start);
        }
        Teacher substitute = new Teacher(rows.getString("substitute_id"), rows.getString("substitute_name"));
        return ChangeItem.substitute(affected, substitute, date, room, start);
    }
}
