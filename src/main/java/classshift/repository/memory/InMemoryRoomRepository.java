package classshift.repository.memory;

import classshift.model.Room;
import classshift.repository.RoomRepository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

public class InMemoryRoomRepository implements RoomRepository {
    private LinkedHashMap<String, Room> entries = new LinkedHashMap<>();

    @Override
    public void save(Room room) {
        Objects.requireNonNull(room, "room");
        entries.put(room.getId(), room);
    }

    @Override
    public Room findById(String id) {
        return entries.get(id);
    }

    @Override
    public List<Room> findAll() {
        return new ArrayList<>(entries.values());
    }
}
