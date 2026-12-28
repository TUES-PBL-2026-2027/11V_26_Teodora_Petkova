package classshift.repository.jdbc;

import classshift.database.ConnectionFactory;
import classshift.database.DatabaseException;
import classshift.model.Room;
import classshift.repository.RoomRepository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class JdbcRoomRepository implements RoomRepository {
    private final ConnectionFactory connections;

    public JdbcRoomRepository(ConnectionFactory connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public void save(Room room) {
        Objects.requireNonNull(room, "room");
        String sql = "INSERT INTO rooms (id, name) VALUES (?, ?) "
                + "ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, room.getId());
            statement.setString(2, room.getName());
            statement.executeUpdate();
        } catch (SQLException failure) {
            throw new DatabaseException("Could not save room.", failure);
        }
    }

    @Override
    public Room findById(String id) {
        String sql = "SELECT id, name FROM rooms WHERE id = ?";
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, id);
            try (ResultSet rows = statement.executeQuery()) {
                return rows.next() ? readRoom(rows) : null;
            }
        } catch (SQLException failure) {
            throw new DatabaseException("Could not load room.", failure);
        }
    }

    @Override
    public List<Room> findAll() {
        String sql = "SELECT id, name FROM rooms ORDER BY id";
        List<Room> result = new ArrayList<>();
        try (Connection connection = connections.openConnection();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                result.add(readRoom(rows));
            }
            return result;
        } catch (SQLException failure) {
            throw new DatabaseException("Could not list rooms.", failure);
        }
    }

    private Room readRoom(ResultSet rows) throws SQLException {
        return new Room(rows.getString("id"), rows.getString("name"));
    }
}
