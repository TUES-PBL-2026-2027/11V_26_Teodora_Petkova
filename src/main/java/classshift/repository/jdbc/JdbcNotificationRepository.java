package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.*;
import classshift.repository.NotificationRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcNotificationRepository implements NotificationRepository {
    private static final String SELECT = """
            SELECT n.id AS notification_id, n.status AS notification_status, n.student_id,
                   sc.id AS student_class_id, sc.name AS student_class_name,
            """ + JdbcProposalRepository.PROPOSAL_ROWS + """
            JOIN notifications n ON n.proposal_id = p.id
            JOIN students st ON st.school_email = n.student_id
            JOIN school_classes sc ON sc.id = st.school_class_id
            """;
    private final ConnectionFactory connections;

    public JdbcNotificationRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Notification notification) {
        Objects.requireNonNull(notification, "notification");
        String sql = """
                INSERT INTO notifications (id, proposal_id, student_id, status) VALUES (?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE SET status = EXCLUDED.status
                WHERE notifications.proposal_id = EXCLUDED.proposal_id
                  AND notifications.student_id = EXCLUDED.student_id
                  AND (notifications.status = 'PENDING' OR notifications.status = EXCLUDED.status)
                """;
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, notification.getId());
            statement.setString(2, notification.getProposal().getId());
            statement.setString(3, notification.getStudent().getSchoolEmail());
            statement.setString(4, notification.getStatus().name());
            if (statement.executeUpdate() == 0) {
                throw new IllegalStateException("Cannot reassign a notification or reverse its final status.");
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save notification.", failure);
        }
    }

    @Override
    public Notification findById(String id) {
        List<Notification> matches = query(" WHERE n.id = ?", id);
        return matches.isEmpty() ? null : matches.getFirst();
    }

    @Override
    public List<Notification> findAll() {
        return query("", null);
    }

    @Override
    public List<Notification> findByStudent(Student student) {
        return query(" WHERE n.student_id = ?", student == null ? null : student.getSchoolEmail());
    }

    @Override
    public List<Notification> findByProposal(Proposal proposal) {
        return query(" WHERE n.proposal_id = ?", proposal == null ? null : proposal.getId());
    }

    @Override
    public List<Notification> findByStatus(NotificationStatus status) {
        return query(" WHERE n.status = ?", status == null ? null : status.name());
    }

    private List<Notification> query(String filter, String value) {
        List<Notification> results = new ArrayList<>();
        String sql = SELECT + filter + " ORDER BY n.id, ch.position";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            if (!filter.isEmpty()) {
                statement.setString(1, value);
            }
            try (ResultSet rows = statement.executeQuery()) {
                if (rows.next()) {
                    do {
                        results.add(readNotification(rows));
                    } while (!rows.isAfterLast());
                }
            }
            return results;
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load notifications.", failure);
        }
    }

    private Notification readNotification(ResultSet rows) throws SQLException {
        String id = rows.getString("notification_id");
        NotificationStatus status = NotificationStatus.valueOf(rows.getString("notification_status"));
        SchoolClass group = new SchoolClass(rows.getString("student_class_id"), rows.getString("student_class_name"));
        Student student = new Student(rows.getString("student_id"), group);
        Proposal proposal = JdbcProposalRepository.readProposal(rows, "notification_id");
        Notification notification = new Notification(id, proposal, student);
        if (status == NotificationStatus.SENT) {
            notification.markAsSent();
        } else if (status == NotificationStatus.FAILED) {
            notification.markAsFailed();
        }
        return notification;
    }
}
